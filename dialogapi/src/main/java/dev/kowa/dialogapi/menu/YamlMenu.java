package dev.kowa.dialogapi.menu;

import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.animation.DialogAnimations.LoopMode;
import dev.kowa.dialogapi.api.PlaceholderApiBridge;
import dev.kowa.dialogapi.api.dialog.DialogButtonSpec;
import dev.kowa.dialogapi.api.dialog.DialogInputSpec;
import dev.kowa.dialogapi.api.dialog.ItemBodySpec;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.pack.*;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Pre-compiled declarative YAML menu loaded from {@code plugins/DialogAPI/menus/*.yml} (zero parsing on render). */
public final class YamlMenu {

    public static final int MAX_REPEAT_ITEMS = 128;
    private static final int MAX_REPEAT_DEPTH = 4;

    /**
     * Pre-compiled immutable {@code when:} condition AST. Parsing (lexer + recursive-descent parser)
     * runs once at YAML load time; evaluation is regex-free and allocation-light.
     */
    public static final class Condition {
        public static final int MAX_EXPR_LENGTH = 512;
        public static final int MAX_TOKENS = 128;
        public static final int MAX_AST_DEPTH = 16;

        private sealed interface Node permits OrNode, AndNode, NotNode, CompareNode, TruthyNode {
            boolean eval(Map<String, Object> state, Player player);
        }
        private sealed interface Operand permits StateOperand, LiteralOperand, PapiOperand {
            Object resolve(Map<String, Object> state, Player player);
        }
        private record StateOperand(String key, boolean brace) implements Operand {
            @Override public Object resolve(Map<String, Object> state, Player player) {
                Object v = state == null ? null : state.get(key);
                if (v == null && brace) return "";
                return v;
            }
        }
        private record LiteralOperand(Object value) implements Operand {
            @Override public Object resolve(Map<String, Object> state, Player player) {
                if (value instanceof String s) return PlaceholderApiBridge.resolve(player, s);
                return value;
            }
        }
        private record PapiOperand(String raw) implements Operand {
            @Override public Object resolve(Map<String, Object> state, Player player) {
                return PlaceholderApiBridge.resolve(player, raw);
            }
        }
        private record OrNode(List<Node> terms) implements Node {
            OrNode { terms = List.copyOf(terms); }
            @Override public boolean eval(Map<String, Object> state, Player player) {
                for (Node n : terms) if (n.eval(state, player)) return true;
                return false;
            }
            @Override public String toString() {
                StringBuilder sb = new StringBuilder("(");
                for (int i = 0; i < terms.size(); i++) { if (i > 0) sb.append(" || "); sb.append(terms.get(i)); }
                return sb.append(')').toString();
            }
        }
        private record AndNode(List<Node> terms) implements Node {
            AndNode { terms = List.copyOf(terms); }
            @Override public boolean eval(Map<String, Object> state, Player player) {
                for (Node n : terms) if (!n.eval(state, player)) return false;
                return true;
            }
            @Override public String toString() {
                StringBuilder sb = new StringBuilder("(");
                for (int i = 0; i < terms.size(); i++) { if (i > 0) sb.append(" && "); sb.append(terms.get(i)); }
                return sb.append(')').toString();
            }
        }
        private record NotNode(Node inner) implements Node {
            @Override public boolean eval(Map<String, Object> state, Player player) { return !inner.eval(state, player); }
            @Override public String toString() { return "!" + inner; }
        }
        private enum CompareOp {
            EQ, NEQ, LT, LTE, GT, GTE;
            static CompareOp fromToken(String token) {
                return switch (token) {
                    case "==" -> EQ;
                    case "!=" -> NEQ;
                    case "<" -> LT;
                    case "<=" -> LTE;
                    case ">" -> GT;
                    case ">=" -> GTE;
                    default -> throw new IllegalArgumentException("Unknown comparison operator: " + token);
                };
            }
        }
        private record CompareNode(Operand lhs, CompareOp op, Operand rhs) implements Node {
            @Override public boolean eval(Map<String, Object> state, Player player) {
                Object left = lhs.resolve(state, player);
                Object right = rhs.resolve(state, player);
                return switch (op) {
                    case EQ -> valuesEqual(left, right);
                    case NEQ -> !valuesEqual(left, right);
                    case LT, LTE, GT, GTE -> {
                        Double a = toFiniteDouble(left), b = toFiniteDouble(right);
                        if (a == null || b == null) yield false;
                        yield switch (op) {
                            case LT -> a < b;
                            case LTE -> a <= b;
                            case GT -> a > b;
                            case GTE -> a >= b;
                            default -> false;
                        };
                    }
                };
            }
            @Override public String toString() {
                return operandString(lhs) + " " + switch (op) {
                    case EQ -> "=="; case NEQ -> "!="; case LT -> "<"; case LTE -> "<="; case GT -> ">"; case GTE -> ">=";
                } + " " + operandString(rhs);
            }
        }
        private record TruthyNode(Operand operand) implements Node {
            @Override public boolean eval(Map<String, Object> state, Player player) {
                return truthy(operand.resolve(state, player));
            }
            @Override public String toString() { return operandString(operand); }
        }

        private record Legacy(String key, boolean eq, String expected) {}

        private final Node root;
        private final String key;
        private final boolean eq;
        private final String expected;

        public Condition(String key, boolean eq, String expected) {
            String literal = expected == null ? "" : expected;
            this.root = new CompareNode(new StateOperand(key, false), eq ? CompareOp.EQ : CompareOp.NEQ, new LiteralOperand(literal));
            this.key = key;
            this.eq = eq;
            this.expected = expected;
        }

        private Condition(Node root, Legacy legacy) {
            this.root = root;
            this.key = legacy.key();
            this.eq = legacy.eq();
            this.expected = legacy.expected();
        }

        public String key() { return key; }
        public boolean eq() { return eq; }
        public String expected() { return expected; }

        public boolean test(Map<String, Object> st) { return test(st, null); }

        public boolean test(Map<String, Object> st, Player player) { return root.eval(st, player); }

        public static Condition parse(String expr) {
            if (expr == null || expr.isBlank()) return null;
            if (expr.length() > MAX_EXPR_LENGTH) {
                throw new IllegalArgumentException("Condition expression exceeds max length " + MAX_EXPR_LENGTH + ": " + expr.length());
            }
            List<Token> tokens = tokenize(expr);
            if (tokens.isEmpty()) return null;
            Parser parser = new Parser(tokens);
            Node root = parser.parseOr(0);
            if (!parser.atEnd()) {
                throw new IllegalArgumentException("Unexpected trailing token '" + parser.peek().text + "' in condition: " + expr);
            }
            return new Condition(root, deriveLegacy(root));
        }

        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof Condition other)) return false;
            return Objects.equals(root, other.root);
        }
        @Override public int hashCode() { return Objects.hashCode(root); }
        @Override public String toString() { return root == null ? "true" : root.toString(); }

        private static Legacy deriveLegacy(Node root) {
            if (root instanceof CompareNode c && (c.op == CompareOp.EQ || c.op == CompareOp.NEQ)
                && c.lhs instanceof StateOperand so && c.rhs instanceof LiteralOperand lo) {
                String k = so.brace() ? "{" + so.key() + "}" : so.key();
                return new Legacy(k, c.op == CompareOp.EQ, literalDisplay(lo.value()));
            }
            if (root instanceof TruthyNode t && t.operand instanceof StateOperand so) {
                String k = so.brace() ? "{" + so.key() + "}" : so.key();
                return new Legacy(k, true, "true");
            }
            return new Legacy(null, false, null);
        }

        private static String literalDisplay(Object value) {
            if (value == null) return "";
            if (value instanceof Double d && Double.isFinite(d) && d == Math.rint(d) && Math.abs(d) < 9.0e15) {
                return String.valueOf(d.longValue());
            }
            return String.valueOf(value);
        }

        private static String operandString(Operand op) {
            if (op instanceof StateOperand so) return so.brace() ? "{" + so.key() + "}" : so.key();
            if (op instanceof LiteralOperand lo) {
                Object v = lo.value();
                if (v instanceof Double d) return literalDisplay(d);
                if (v instanceof String s) return "'" + s.replace("\\", "\\\\").replace("'", "\\'") + "'";
                return String.valueOf(v);
            }
            if (op instanceof PapiOperand po) return po.raw();
            return String.valueOf(op);
        }

        private static boolean truthy(Object v) {
            if (v == null) return false;
            if (v instanceof Boolean b) return b;
            if (v instanceof Number n) {
                double d = n.doubleValue();
                return Double.isFinite(d) && d != 0.0d;
            }
            if (v instanceof Collection<?> c) return !c.isEmpty();
            if (v instanceof Map<?, ?> m) return !m.isEmpty();
            String s = String.valueOf(v).trim();
            if (s.isEmpty()) return false;
            if (s.equalsIgnoreCase("false") || s.equals("0")) return false;
            return true;
        }

        private static Double toFiniteDouble(Object v) {
            if (v == null) return null;
            if (v instanceof Number n) {
                double d = n.doubleValue();
                return Double.isFinite(d) ? d : null;
            }
            String s = String.valueOf(v).trim();
            if (s.isEmpty()) return null;
            try {
                double d = Double.parseDouble(s);
                return Double.isFinite(d) ? d : null;
            } catch (NumberFormatException ex) {
                return null;
            }
        }

        private static String valueToString(Object v) {
            if (v == null) return "";
            if (v instanceof String s) return s;
            if (v instanceof Double d) return literalDisplay(d);
            return String.valueOf(v);
        }

        private static boolean valuesEqual(Object lhs, Object rhs) {
            if (lhs instanceof Boolean b) {
                String rs;
                if (rhs instanceof Boolean rb) rs = rb ? "true" : "false";
                else if (rhs instanceof String s) rs = s;
                else if (rhs == null) rs = "";
                else rs = String.valueOf(rhs);
                if (!rs.equalsIgnoreCase("true") && !rs.equalsIgnoreCase("false")) return false;
                return b.booleanValue() == Boolean.parseBoolean(rs.toLowerCase(Locale.ROOT));
            }
            Double ld = toFiniteDouble(lhs);
            Double rd = toFiniteDouble(rhs);
            if (ld != null && rd != null) return Double.compare(ld, rd) == 0;
            return valueToString(lhs).equalsIgnoreCase(valueToString(rhs));
        }

        private enum TokenType { LPAREN, RPAREN, OR, AND, NOT, OP, IDENT, STRING, NUMBER, BRACE, PAPI }
        private record Token(TokenType type, String text, Object value) {}

        private static List<Token> tokenize(String expr) {
            List<Token> tokens = new ArrayList<>();
            int len = expr.length();
            int i = 0;
            while (i < len) {
                char c = expr.charAt(i);
                if (Character.isWhitespace(c)) { i++; continue; }
                Token token;
                if (c == '(') { token = new Token(TokenType.LPAREN, "(", null); i++; }
                else if (c == ')') { token = new Token(TokenType.RPAREN, ")", null); i++; }
                else if (c == '|') {
                    if (i + 1 < len && expr.charAt(i + 1) == '|') { token = new Token(TokenType.OR, "||", null); i += 2; }
                    else throw new IllegalArgumentException("Unexpected character '|' in condition: " + expr);
                } else if (c == '&') {
                    if (i + 1 < len && expr.charAt(i + 1) == '&') { token = new Token(TokenType.AND, "&&", null); i += 2; }
                    else throw new IllegalArgumentException("Unexpected character '&' in condition: " + expr);
                } else if (c == '=') {
                    if (i + 1 < len && expr.charAt(i + 1) == '=') { token = new Token(TokenType.OP, "==", null); i += 2; }
                    else throw new IllegalArgumentException("Unexpected character '=' in condition: " + expr);
                } else if (c == '!' && i + 1 < len && expr.charAt(i + 1) == '=') {
                    token = new Token(TokenType.OP, "!=", null); i += 2;
                } else if (c == '!') {
                    token = new Token(TokenType.NOT, "!", null); i++;
                } else if (c == '<' || c == '>') {
                    if (i + 1 < len && expr.charAt(i + 1) == '=') {
                        token = new Token(TokenType.OP, c + "=", null); i += 2;
                    } else {
                        token = new Token(TokenType.OP, String.valueOf(c), null); i++;
                    }
                } else if (c == '\'' || c == '"') {
                    char quote = c;
                    i++;
                    StringBuilder sb = new StringBuilder();
                    boolean closed = false;
                    while (i < len) {
                        char ch = expr.charAt(i++);
                        if (ch == '\\') {
                            if (i >= len) throw new IllegalArgumentException("Unterminated string literal in condition: " + expr);
                            char esc = expr.charAt(i++);
                            switch (esc) {
                                case '\\' -> sb.append('\\');
                                case '\'' -> sb.append('\'');
                                case '"' -> sb.append('"');
                                default -> sb.append(esc);
                            }
                        } else if (ch == quote) {
                            closed = true;
                            break;
                        } else {
                            sb.append(ch);
                        }
                    }
                    if (!closed) throw new IllegalArgumentException("Unterminated string literal in condition: " + expr);
                    token = new Token(TokenType.STRING, sb.toString(), sb.toString());
                } else if (c == '{') {
                    int close = expr.indexOf('}', i + 1);
                    if (close < 0) throw new IllegalArgumentException("Unterminated placeholder '{' in condition: " + expr);
                    String key = expr.substring(i + 1, close);
                    token = new Token(TokenType.BRACE, "{" + key + "}", key);
                    i = close + 1;
                } else if (c == '%') {
                    int close = expr.indexOf('%', i + 1);
                    if (close < 0) {
                        token = new Token(TokenType.PAPI, expr.substring(i), expr.substring(i));
                        i = len;
                    } else {
                        String raw = expr.substring(i, close + 1);
                        token = new Token(TokenType.PAPI, raw, raw);
                        i = close + 1;
                    }
                } else if (Character.isDigit(c) || ((c == '-' || c == '+') && i + 1 < len && Character.isDigit(expr.charAt(i + 1)))) {
                    int start = i;
                    if (c == '-' || c == '+') i++;
                    while (i < len && Character.isDigit(expr.charAt(i))) i++;
                    if (i < len && expr.charAt(i) == '.') {
                        i++;
                        while (i < len && Character.isDigit(expr.charAt(i))) i++;
                    }
                    String raw = expr.substring(start, i);
                    double value;
                    try { value = Double.parseDouble(raw); }
                    catch (NumberFormatException ex) { throw new IllegalArgumentException("Invalid number '" + raw + "' in condition: " + expr); }
                    if (!Double.isFinite(value)) throw new IllegalArgumentException("Non-finite number '" + raw + "' in condition: " + expr);
                    token = new Token(TokenType.NUMBER, raw, value);
                } else if (Character.isLetter(c) || c == '_') {
                    int start = i;
                    i++;
                    while (i < len) {
                        char ch = expr.charAt(i);
                        if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '.' || ch == '-' || ch == ':') i++;
                        else break;
                    }
                    String raw = expr.substring(start, i);
                    token = new Token(TokenType.IDENT, raw, raw);
                } else {
                    throw new IllegalArgumentException("Unexpected character '" + c + "' in condition: " + expr);
                }
                if (tokens.size() >= MAX_TOKENS) {
                    throw new IllegalArgumentException("Condition expression exceeds max token count " + MAX_TOKENS);
                }
                tokens.add(token);
            }
            return tokens;
        }

        private static final class Parser {
            private final List<Token> tokens;
            private int index;

            Parser(List<Token> tokens) { this.tokens = tokens; }

            boolean atEnd() { return index >= tokens.size(); }
            Token peek() { return atEnd() ? null : tokens.get(index); }
            Token advance() { return tokens.get(index++); }
            boolean match(TokenType type) {
                if (!atEnd() && tokens.get(index).type() == type) { index++; return true; }
                return false;
            }
            void checkDepth(int depth) {
                if (depth > MAX_AST_DEPTH) throw new IllegalArgumentException("Condition expression exceeds max nesting depth " + MAX_AST_DEPTH);
            }
            Node parseOr(int depth) {
                checkDepth(depth);
                List<Node> terms = new ArrayList<>();
                terms.add(parseAnd(depth));
                while (match(TokenType.OR)) terms.add(parseAnd(depth));
                return terms.size() == 1 ? terms.get(0) : new OrNode(terms);
            }
            Node parseAnd(int depth) {
                checkDepth(depth);
                List<Node> terms = new ArrayList<>();
                terms.add(parseUnary(depth));
                while (match(TokenType.AND)) terms.add(parseUnary(depth));
                return terms.size() == 1 ? terms.get(0) : new AndNode(terms);
            }
            Node parseUnary(int depth) {
                checkDepth(depth);
                if (match(TokenType.NOT)) return new NotNode(parseUnary(depth + 1));
                return parsePrimary(depth);
            }
            Node parsePrimary(int depth) {
                checkDepth(depth);
                Token t = peek();
                if (t == null) throw new IllegalArgumentException("Unexpected end of condition expression");
                if (t.type == TokenType.LPAREN) {
                    advance();
                    if (peek() != null && peek().type == TokenType.RPAREN) {
                        throw new IllegalArgumentException("Empty parentheses in condition expression");
                    }
                    Node inner = parseOr(depth + 1);
                    if (!match(TokenType.RPAREN)) {
                        throw new IllegalArgumentException("Unbalanced parentheses in condition expression");
                    }
                    return inner;
                }
                if (!isOperandStart(t)) {
                    throw new IllegalArgumentException("Unexpected token '" + t.text + "' in condition expression");
                }
                Operand first = parseOperand(false);
                Token next = peek();
                if (next != null && next.type == TokenType.OP) {
                    advance();
                    CompareOp op = CompareOp.fromToken(next.text);
                    Token rhsTok = peek();
                    if (rhsTok == null || !isOperandStart(rhsTok)) {
                        throw new IllegalArgumentException("Expected right operand after '" + next.text + "' in condition expression");
                    }
                    Operand second = parseOperand(true);
                    return new CompareNode(first, op, second);
                }
                return new TruthyNode(first);
            }
            boolean isOperandStart(Token t) {
                return t != null && switch (t.type) {
                    case IDENT, STRING, NUMBER, BRACE, PAPI -> true;
                    default -> false;
                };
            }
            Operand parseOperand(boolean rhs) {
                Token t = advance();
                return switch (t.type) {
                    case IDENT -> {
                        String raw = t.text;
                        if (raw.equalsIgnoreCase("true") || raw.equalsIgnoreCase("false")) {
                            yield new LiteralOperand(raw.toLowerCase(Locale.ROOT));
                        }
                        yield rhs ? new LiteralOperand(raw) : new StateOperand(raw, false);
                    }
                    case STRING -> new LiteralOperand(t.value);
                    case NUMBER -> new LiteralOperand(t.value);
                    case BRACE -> new StateOperand(String.valueOf(t.value), true);
                    case PAPI -> new PapiOperand(String.valueOf(t.value));
                    default -> throw new IllegalArgumentException("Expected operand but found '" + t.text + "' in condition expression");
                };
            }
        }
    }

    /** Pre-parsed static/dynamic value binding eliminating runtime String/regex parsing on hot renders. */
    public record Val(String raw, String key, boolean dyn, int intVal, boolean boolVal) {
        static Val of(String raw, int kind, int defInt, boolean defBool) {
            String k = (raw != null && raw.length() > 2 && raw.charAt(0) == '{' && raw.indexOf('}', 1) == raw.length() - 1 && raw.indexOf('{', 1) < 0)
                ? raw.substring(1, raw.length() - 1) : null;
            boolean d = k != null || (raw != null && raw.indexOf('{') >= 0);
            if (d || kind == 0) return new Val(raw == null ? "" : raw, k, d, defInt, defBool);
            if (kind == 1) { try { return new Val(raw, null, false, Integer.parseInt(raw.trim()), false); } catch (Exception e) { return new Val(raw, null, false, defInt, false); } }
            if (kind == 2) return new Val(raw, null, false, parseColor(raw, defInt, false), false);
            return new Val(raw, null, false, 0, raw == null || raw.isBlank() ? defBool : Boolean.parseBoolean(raw.trim()));
        }
        public int asInt(Map<String, Object> st) {
            if (!dyn) return intVal;
            if (key != null && st != null && st.get(key) instanceof Number n) return n.intValue();
            try { return Integer.parseInt(asStr(st).trim()); } catch (Exception e) { return intVal; }
        }
        public int asCol(Map<String, Object> st) {
            if (!dyn) return intVal;
            if (key != null && st != null && st.get(key) instanceof Number n) return n.intValue() & 0xFFFFFF;
            return parseColor(asStr(st), intVal, false);
        }
        public boolean asBool(Map<String, Object> st) {
            if (!dyn) return boolVal;
            if (key != null && st != null && st.get(key) instanceof Boolean b) return b;
            String s = asStr(st).trim();
            return s.isEmpty() ? boolVal : Boolean.parseBoolean(s);
        }
        public String asStr(Map<String, Object> st) {
            if (!dyn) return raw;
            if (key != null) { Object v = st == null ? null : st.get(key); return v == null ? "" : String.valueOf(v); }
            return resolve(raw, st);
        }
    }

    public record InlineSprite(String id, PackIO.CachedPng cached, int displayHeight,
                               boolean nineSlice, String source,
                               int borderL, int borderT, int borderR, int borderB,
                               int bakeWidth, int bakeHeight, boolean registerSlices) {
        public InlineSprite(String id, PackIO.CachedPng cached) {
            this(id, cached, 0, false, null, 0, 0, 0, 0, 0, 0, false);
        }
        public InlineSprite(String id, PackIO.CachedPng cached, int displayHeight) {
            this(id, cached, displayHeight, false, null, 0, 0, 0, 0, 0, 0, false);
        }
    }
    public sealed interface Element permits SpriteEl, TextEl, BarEl, HitboxEl, PlayerHeadEl, AtlasSpriteEl, SmoothBarEl, NineSliceEl, RepeatEl { Condition when(); }
    public record SpriteEl(Val sprite, Val x, Val y, Val tint, Condition when,
                           List<String> frames, int[] tintFrames, int frameTicks, LoopMode loop) implements Element {
        public SpriteEl {
            frames = frames == null ? List.of() : List.copyOf(frames);
            tintFrames = tintFrames == null ? new int[0] : tintFrames.clone();
            frameTicks = Math.max(1, frameTicks);
            loop = loop == null ? LoopMode.LOOP : loop;
        }
        public SpriteEl(Val sprite, Val x, Val y, Val tint, Condition when) {
            this(sprite, x, y, tint, when, List.of(), new int[0], 10, LoopMode.LOOP);
        }
        public boolean animated() { return !frames.isEmpty() || tintFrames.length > 0; }
    }
    public record TextEl(Val text, Val x, Val y, Val color, PixelCanvas.Align align, boolean micro, Val bold, Val shadow, int maxW, Condition when,
                         int[] tintFrames, int frameTicks, LoopMode loop,
                         boolean wrap, int lineHeight, int maxLines) implements Element {
        public TextEl {
            tintFrames = tintFrames == null ? new int[0] : tintFrames.clone();
            frameTicks = Math.max(1, frameTicks);
            loop = loop == null ? LoopMode.LOOP : loop;
            lineHeight = Math.max(1, lineHeight);
            maxLines = Math.max(0, maxLines);
        }
        public TextEl(Val text, Val x, Val y, Val color, PixelCanvas.Align align, boolean micro, Val bold, Val shadow, int maxW, Condition when,
                      int[] tintFrames, int frameTicks, LoopMode loop) {
            this(text, x, y, color, align, micro, bold, shadow, maxW, when, tintFrames, frameTicks, loop,
                false, micro ? 7 : 10, 0);
        }
        public TextEl(Val text, Val x, Val y, Val color, PixelCanvas.Align align, boolean micro, Val bold, Val shadow, int maxW, Condition when) {
            this(text, x, y, color, align, micro, bold, shadow, maxW, when, new int[0], 10, LoopMode.LOOP);
        }
        public boolean animated() { return tintFrames.length > 0; }
    }
    public record BarEl(Val x, Val y, Val value, Val total, Val tint, Condition when) implements Element {
        public BarEl(Val x, Val y, Val value, int total, Val tint, Condition when) {
            this(x, y, value, Val.of(String.valueOf(total), 1, total, false), tint, when);
        }
        /** Resolves the dynamic total, clamping invalid values below 1 to 1 to avoid division by zero. */
        public int totalInt(Map<String, Object> state) {
            return Math.max(1, total.asInt(state));
        }
    }
    public record HitboxEl(Val sprite, int w, int h, Val x, Val y, Val action, Condition when, Val tooltip) implements Element {
        public HitboxEl(Val sprite, int w, int h, Val x, Val y, Val action, Condition when) {
            this(sprite, w, h, x, y, action, when, null);
        }
    }
    public record PlayerHeadEl(Val player, Val uuid, Val hat, Val x, Val y, Condition when) implements Element {}
    public record AtlasSpriteEl(Val atlas, Val sprite, Val x, Val y, Condition when) implements Element {}
    public record SmoothBarEl(Val x, Val y, Val width, Val height, Val value, Val total, Val fill, Val bg, boolean hasBg, Condition when) implements Element {
        public int totalInt(Map<String, Object> state) { return Math.max(1, total.asInt(state)); }
    }
    public record NineSliceEl(Val sprite, Val x, Val y, Val width, Val height, Val tint, Condition when) implements Element {}
    public record RepeatEl(Val items, Val count, String as, String indexAs, int columns, int dx, int dy,
                           int offsetX, int offsetY, Val offset, Val limit, Condition when, List<Element> elements) implements Element {
        public RepeatEl {
            as = as == null || as.isBlank() ? "item" : as;
            indexAs = indexAs == null || indexAs.isBlank() ? "index" : indexAs;
            if (columns < 1) throw new IllegalArgumentException("repeat columns must be >= 1: " + columns);
            elements = elements == null ? List.of() : List.copyOf(elements);
        }
    }

    private interface InputDef {
        Condition when();
        DialogInputSpec build(Map<String, Object> state, Player player);
    }

    private record TextInputDef(String key, Val label, int width, Val initial, int maxLength,
                                boolean labelVisible, Integer multilineMaxLines, Integer multilineHeight,
                                Condition when) implements InputDef {
        @Override public DialogInputSpec build(Map<String, Object> state, Player player) {
            return new DialogInputSpec.TextInput(key, componentOf(label, state, player), width,
                applyPapi(initial.asStr(state), player), maxLength, labelVisible, multilineMaxLines, multilineHeight);
        }
    }

    private record RangeInputDef(String key, Val label, int width, float start, float end, Float step,
                                 Val initial, String labelFormat, Condition when) implements InputDef {
        @Override public DialogInputSpec build(Map<String, Object> state, Player player) {
            Float resolvedInitial = initial == null ? null : parseNullableFloat(applyPapi(initial.asStr(state), player));
            return new DialogInputSpec.NumberRangeInput(key, componentOf(label, state, player), width, start, end,
                step, resolvedInitial, labelFormat);
        }
    }

    private record BoolInputDef(String key, Val label, Val initial, String onTrue, String onFalse,
                                Condition when) implements InputDef {
        @Override public DialogInputSpec build(Map<String, Object> state, Player player) {
            return new DialogInputSpec.BooleanInput(key, componentOf(label, state, player), resolveBool(initial, state, player),
                onTrue, onFalse);
        }
    }

    private record OptionDef(String id, Val display, boolean initial) {}

    private record SelectInputDef(String key, Val label, int width, boolean labelVisible,
                                  List<OptionDef> options, Condition when) implements InputDef {
        @Override public DialogInputSpec build(Map<String, Object> state, Player player) {
            List<DialogInputSpec.SingleOptionInput.OptionEntry> entries = new ArrayList<>(options.size());
            for (OptionDef option : options) {
                Component display = parseMultilineComponent(applyPapi(option.display().asStr(state), player));
                entries.add(new DialogInputSpec.SingleOptionInput.OptionEntry(option.id(), display, option.initial()));
            }
            return new DialogInputSpec.SingleOptionInput(key, componentOf(label, state, player), width, labelVisible, entries);
        }
    }

    private record ItemBodyDef(Material material, int amount, Val name, List<Val> lore, Val description,
                               int descriptionWidth, boolean showTooltip, boolean showDecorations,
                               int width, int height, Condition when) {
        ItemBodySpec build(Map<String, Object> state, Player player) {
            ItemStack item = createItemStack(material, amount);
            if (name != null || lore != null) applyItemMeta(item, name, lore, state, player);
            Component desc = description == null ? null : parseMultilineComponent(applyPapi(description.asStr(state), player));
            return new ItemBodySpec(item, desc, descriptionWidth, showDecorations, showTooltip, width, height);
        }
    }

    private record ButtonDef(Val label, int width, Val action, Val tooltip, Condition when) {
        DialogButtonSpec build(Map<String, Object> state, Player player) {
            Component tip = tooltip == null ? null : parseMultilineComponent(applyPapi(tooltip.asStr(state), player));
            return new DialogButtonSpec(componentOf(label, state, player), tip, width, resolveAction(action, state, player));
        }
    }

    private final String id;
    private final int width, height;
    private final boolean hideFooter;
    private final int refreshTicks;
    private final String permission;
    private final boolean commandOpenable;
    private final Map<String, Object> stateDefaults;
    private final List<InlineSprite> inlineSprites;
    private final Element[] elements;
    private final List<InputDef> inputDefs;
    private final List<ItemBodyDef> itemDefs;
    private final List<ButtonDef> buttonDefs;

    private YamlMenu(String id, int w, int h, boolean hideFooter, int refreshTicks, String permission, boolean commandOpenable,
                     Map<String, Object> def, List<InlineSprite> sp, Element[] els,
                     List<InputDef> inputDefs, List<ItemBodyDef> itemDefs, List<ButtonDef> buttonDefs) {
        this.id = id; this.width = w; this.height = h; this.hideFooter = hideFooter; this.refreshTicks = refreshTicks;
        this.permission = permission; this.commandOpenable = commandOpenable;
        this.stateDefaults = def; this.inlineSprites = sp; this.elements = els;
        this.inputDefs = inputDefs; this.itemDefs = itemDefs; this.buttonDefs = buttonDefs;
    }

    public String id() { return id; }
    public boolean hideFooter() { return hideFooter; }
    public int refreshTicks() { return refreshTicks; }
    public String permission() { return permission; }
    public boolean commandOpenable() { return commandOpenable; }
    public boolean isCommandOpenable() { return commandOpenable; }
    public boolean publicMenu() { return commandOpenable; }
    public boolean isPublic() { return commandOpenable; }
    public Map<String, Object> stateDefaults() { return stateDefaults; }

    public static YamlMenu load(Path file) throws IOException {
        try (Reader r = Files.newBufferedReader(file)) { return load(r, file.getFileName().toString().replaceFirst("\\.ya?ml$", "").toLowerCase(Locale.ROOT)); }
    }

    public static YamlMenu load(Reader reader, String fallbackId) {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(reader);
        int mw = cfg.getInt("width", 680), mh = cfg.getInt("height", 340);
        if (mw < 1 || mw > 992 || mh < 1 || mh > SpriteAtlas.MAX_CANVAS_HEIGHT) throw new IllegalArgumentException("Invalid menu size: " + mw + "x" + mh);
        String rawId = cfg.getString("id", fallbackId), id = (rawId == null || rawId.isBlank()) ? fallbackId : rawId;
        Map<String, Object> defaults = new LinkedHashMap<>();
        ConfigurationSection sec = cfg.getConfigurationSection("state-defaults");
        if (sec != null) for (String k : sec.getKeys(false)) defaults.put(k, sec.get(k));

        List<InlineSprite> sprites = new ArrayList<>();
        for (Map<?, ?> m : cfg.getMapList("sprites")) {
            String shape = str(m, "shape", "rounded_box");
            boolean isNine = "nine_slice".equalsIgnoreCase(shape) || "nineslice".equalsIgnoreCase(shape);
            String spriteId = str(m, "id", "");
            if (isNine) {
                int bw = num(m, "width", 16), bh = num(m, "height", 16);
                if (bw < 1 || bw > 992 || bh < 1 || bh > SpriteAtlas.MAX_CANVAS_HEIGHT)
                    throw new IllegalArgumentException("Invalid sprite size: " + bw + "x" + bh);
                String borderRaw = m.get("border") == null ? null : String.valueOf(m.get("border")).trim();
                boolean borderIsColor = borderRaw != null && !borderRaw.isEmpty()
                    && (borderRaw.startsWith("#") || borderRaw.startsWith("0x") || borderRaw.startsWith("0X"));
                String borderColorStr = m.get("border-color") == null ? null : String.valueOf(m.get("border-color")).trim();
                int uniform = 4;
                if (borderRaw != null && !borderRaw.isEmpty()) {
                    if (borderIsColor) {
                        if (borderColorStr == null || borderColorStr.isEmpty()) borderColorStr = borderRaw;
                    } else {
                        uniform = parseInt(borderRaw, 4);
                    }
                }
                if (m.get("slice-border") != null) uniform = num(m, "slice-border", uniform);
                int fill = parseColor(str(m, "fill", "#11141C"), 0xFF11141C, true);
                int sheen = parseColor(str(m, "sheen", "#161A26"), 0xFF161A26, true);
                int borderColor = parseColor(borderColorStr != null ? borderColorStr : "#1F2534", 0xFF1F2534, true);
                int bl = m.get("border-left") != null ? num(m, "border-left", uniform) : uniform;
                int bt = m.get("border-top") != null ? num(m, "border-top", uniform) : uniform;
                int br = m.get("border-right") != null ? num(m, "border-right", uniform) : uniform;
                int bb = m.get("border-bottom") != null ? num(m, "border-bottom", uniform) : uniform;
                if (bl < 0 || bt < 0 || br < 0 || bb < 0) throw new IllegalArgumentException("Invalid nine-slice borders");
                String source = str(m, "source", null);
                if (source != null && source.isBlank()) source = null;
                if (source == null && ((long) bl + br > 16 || (long) bt + bb > 16))
                    throw new IllegalArgumentException("nine-slice borders exceed 16x16 base template: " + bl + "," + bt + "," + br + "," + bb);
                BufferedImage base = PackIO.roundedBox(16, 16, fill, borderColor, sheen);
                PackIO.CachedPng cached = new PackIO.CachedPng(base, PackIO.encodePng(base), SpriteAtlas.computeAdvance(base));
                boolean widthSpecified = m.containsKey("width") && m.get("width") != null;
                boolean heightSpecified = m.containsKey("height") && m.get("height") != null;
                boolean registerSlices = bool(m, "register-slices", false) || !(widthSpecified && heightSpecified);
                int displayHeight = parseInlineDisplayHeight(m, bh);
                sprites.add(new InlineSprite(spriteId, cached, displayHeight, true, source, bl, bt, br, bb, bw, bh, registerSlices));
            } else {
                int w = num(m, "width", 16), h = num(m, "height", 16), ch = Math.max(8, h);
                if (w < 1 || w > 992 || h < 1 || h > SpriteAtlas.MAX_CANVAS_HEIGHT) throw new IllegalArgumentException("Invalid sprite size: " + w + "x" + h);
                BufferedImage img = "solid_rect".equalsIgnoreCase(shape)
                    ? PackIO.solidRect(w, h, parseColor(str(m, "fill", "#11141C"), 0xFF11141C, true))
                    : PackIO.roundedBox(w, h, parseColor(str(m, "fill", "#11141C"), 0xFF11141C, true),
                        parseColor(str(m, "border", "#1F2534"), 0xFF1F2534, true), parseColor(str(m, "sheen", "#161A26"), 0xFF161A26, true));
                if (ch != h) { BufferedImage pad = new BufferedImage(w, ch, BufferedImage.TYPE_INT_ARGB); PackIO.blit(pad, img, 0, 0); img = pad; }
                int displayHeight = parseInlineDisplayHeight(m, ch);
                sprites.add(new InlineSprite(spriteId, new PackIO.CachedPng(img, PackIO.encodePng(img), SpriteAtlas.computeAdvance(img)), displayHeight));
            }
        }
        List<Element> elems = parseElements(cfg.getMapList("elements"), mh, 0);
        Element[] elementArr = elems.toArray(Element[]::new);
        List<InputDef> inputDefs = List.copyOf(parseInputDefs(cfg));
        List<ItemBodyDef> itemDefs = List.copyOf(parseItemDefs(cfg));
        List<ButtonDef> buttonDefs = List.copyOf(parseButtonDefs(cfg));
        int rawRefresh = cfg.getInt("refresh-ticks", 0);
        int refresh = rawRefresh > 0 ? Math.max(5, rawRefresh) : 0;
        if (refresh == 0) {
            int minFrameTicks = minAnimatedFrameTicks(elementArr);
            if (minFrameTicks != Integer.MAX_VALUE) refresh = Math.max(5, minFrameTicks);
        }
        String rawPermission = cfg.getString("permission", null);
        String permission = rawPermission == null || rawPermission.isBlank() ? null : rawPermission.trim();
        boolean commandOpenable = true;
        if (cfg.contains("command-openable")) commandOpenable = cfg.getBoolean("command-openable", true);
        else if (cfg.contains("public")) commandOpenable = cfg.getBoolean("public", true);
        return new YamlMenu(id.toLowerCase(Locale.ROOT), mw, mh, cfg.getBoolean("hide-footer", true), refresh,
            permission, commandOpenable, defaults, sprites, elementArr, inputDefs, itemDefs, buttonDefs);
    }

    private static List<Element> parseElements(List<Map<?, ?>> list, int mh, int depth) {
        if (depth > MAX_REPEAT_DEPTH) {
            throw new IllegalArgumentException("repeat nesting exceeds max depth " + MAX_REPEAT_DEPTH);
        }
        List<Element> elems = new ArrayList<>();
        for (Map<?, ?> m : list) {
            Condition c = Condition.parse(str(m, "when", null));
            Val xVal = Val.of(str(m, "x", "0"), 1, 0, false);
            Val y = Val.of(str(m, "y", "0"), 1, 0, false);
            if (!y.dyn() && (y.intVal() < 0 || y.intVal() >= mh)) throw new IllegalArgumentException("Element Y out of range: " + y.intVal());
            switch (str(m, "type", "sprite").toLowerCase(Locale.ROOT)) {
                case "sprite" -> {
                    List<String> frames = stringList(m, "frames");
                    int[] tintFrames = colorList(m, "tint-frames", "color-frames");
                    int frameTicks = Math.max(1, num(m, "frame-ticks", 10));
                    LoopMode loop = DialogAnimations.parseLoopMode(str(m, "loop", "loop"));
                    elems.add(new SpriteEl(Val.of(str(m, "sprite", ""), 0, 0, false), xVal, y,
                        Val.of(str(m, "tint", "#FFFFFF"), 2, 0xFFFFFF, false), c, frames, tintFrames, frameTicks, loop));
                }
                case "text" -> {
                    int[] tintFrames = colorList(m, "tint-frames", "color-frames");
                    int frameTicks = Math.max(1, num(m, "frame-ticks", 10));
                    LoopMode loop = DialogAnimations.parseLoopMode(str(m, "loop", "loop"));
                    boolean micro = bool(m, "micro", false);
                    int lineHeight = num(m, "line-height", micro ? 7 : 10);
                    if (lineHeight < 1) throw new IllegalArgumentException("Text line-height must be >= 1: " + lineHeight);
                    int maxLines = num(m, "max-lines", 0);
                    if (maxLines < 0) throw new IllegalArgumentException("Text max-lines must be >= 0: " + maxLines);
                    elems.add(new TextEl(Val.of(str(m, "text", ""), 0, 0, false), xVal, y,
                        Val.of(str(m, "color", "#F4F6FA"), 2, 0xF4F6FA, false), PixelCanvas.Align.valueOf(str(m, "align", "left").toUpperCase(Locale.ROOT)),
                        micro, Val.of(str(m, "bold", "false"), 3, 0, false), Val.of(str(m, "shadow", "true"), 3, 0, true),
                        num(m, "max-width", 0), c, tintFrames, frameTicks, loop,
                        bool(m, "wrap", false), lineHeight, maxLines));
                }
                case "bar" -> {
                    if (m.get("width") != null) {
                        elems.add(parseSmoothBar(m, xVal, y, c, true));
                    } else {
                        Val total = Val.of(str(m, "total", "10"), 1, 10, false);
                        if (!total.dyn() && total.intVal() < 1) throw new IllegalArgumentException("Invalid bar total: " + total.raw());
                        elems.add(new BarEl(xVal, y, Val.of(str(m, "value", "0"), 1, 0, false), total, Val.of(str(m, "tint", "#FFFFFF"), 2, 0xFFFFFF, false), c));
                    }
                }
                case "smooth_bar" -> elems.add(parseSmoothBar(m, xVal, y, c, false));
                case "nine_slice", "nineslice" -> {
                    String spriteRaw = str(m, "sprite", null);
                    if (spriteRaw == null || spriteRaw.isBlank()) spriteRaw = str(m, "nine-slice", null);
                    if (spriteRaw == null || spriteRaw.isBlank()) spriteRaw = str(m, "nine_slice", null);
                    if (spriteRaw == null || spriteRaw.isBlank()) spriteRaw = str(m, "id", "");
                    Val nsWidth = Val.of(str(m, "width", "16"), 1, 16, false);
                    Val nsHeight = Val.of(str(m, "height", "16"), 1, 16, false);
                    if (!nsWidth.dyn() && nsWidth.intVal() < 1) throw new IllegalArgumentException("Invalid nine-slice width: " + nsWidth.raw());
                    if (!nsHeight.dyn() && nsHeight.intVal() < 1) throw new IllegalArgumentException("Invalid nine-slice height: " + nsHeight.raw());
                    elems.add(new NineSliceEl(Val.of(spriteRaw, 0, 0, false), xVal, y, nsWidth, nsHeight,
                        Val.of(str(m, "tint", "#FFFFFF"), 2, 0xFFFFFF, false), c));
                }
                case "hitbox" -> { int hw = num(m, "width", 0), hh = num(m, "height", 0); if (hw < 0 || hh < 0) throw new IllegalArgumentException("Invalid hitbox: " + hw + "x" + hh);
                    Val action = Val.of(str(m, "action", "noop"), 0, 0, false);
                    if (!action.dyn() && action.raw().length() >= 9 && action.raw().regionMatches(true, 0, "open_url:", 0, 9)) {
                        PixelCanvas.validateHttpUrl(action.raw().substring(9));
                    }
                    Val tooltip = m.get("tooltip") == null ? null : Val.of(str(m, "tooltip", ""), 0, 0, false);
                    elems.add(new HitboxEl(Val.of(str(m, "sprite", hw > 0 && hh > 0 ? ("hit_" + hw + "x" + hh) : ""), 0, 0, false), hw, hh,
                        Val.of(str(m, "x", "0"), 1, 0, false), y, action, c, tooltip)); }
                case "player_head" -> {
                    elems.add(new PlayerHeadEl(
                        Val.of(str(m, "player", "{player}"), 0, 0, false),
                        Val.of(str(m, "uuid", ""), 0, 0, false),
                        Val.of(str(m, "hat", "true"), 3, 0, true),
                        Val.of(str(m, "x", "0"), 1, 0, false), y, c));
                }
                case "atlas_sprite" -> {
                    Val sprite = Val.of(str(m, "sprite", ""), 0, 0, false);
                    if (!sprite.dyn() && sprite.raw().trim().isEmpty()) {
                        throw new IllegalArgumentException("Atlas sprite element requires a non-blank 'sprite'");
                    }
                    elems.add(new AtlasSpriteEl(
                        Val.of(str(m, "atlas", ""), 0, 0, false), sprite,
                        Val.of(str(m, "x", "0"), 1, 0, false), y, c));
                }
                case "repeat" -> {
                    Val items = null;
                    Object itemsRaw = m.get("items");
                    if (itemsRaw != null) {
                        if (itemsRaw instanceof List<?> il) {
                            StringBuilder sb = new StringBuilder();
                            boolean first = true;
                            for (Object o : il) {
                                if (o == null) continue;
                                if (!first) sb.append(',');
                                sb.append(o);
                                first = false;
                            }
                            items = Val.of(sb.toString(), 0, 0, false);
                        } else {
                            items = Val.of(String.valueOf(itemsRaw), 0, 0, false);
                        }
                    }
                    Val count = Val.of(str(m, "count", "0"), 1, 0, false);
                    String as = str(m, "as", "item");
                    if (as == null || as.isBlank()) as = "item";
                    String indexAs = str(m, "index-as", "index");
                    if (indexAs == null || indexAs.isBlank()) indexAs = "index";
                    int columns = num(m, "columns", 1);
                    if (columns < 1) throw new IllegalArgumentException("repeat columns must be >= 1: " + columns);
                    int dx = num(m, "dx", 0);
                    int dy = num(m, "dy", 0);
                    int offsetX = num(m, "offset-x", 0);
                    int offsetY = num(m, "offset-y", 0);
                    Val offset = Val.of(str(m, "offset", "0"), 1, 0, false);
                    Val limit = Val.of(str(m, "limit", String.valueOf(MAX_REPEAT_ITEMS)), 1, MAX_REPEAT_ITEMS, false);
                    Object childRaw = m.get("elements");
                    List<Map<?, ?>> childMaps = new ArrayList<>();
                    if (childRaw instanceof List<?> childList) {
                        for (Object o : childList) {
                            if (o instanceof Map<?, ?> mm) childMaps.add(mm);
                            else throw new IllegalArgumentException("repeat elements must be maps");
                        }
                    } else if (childRaw != null) {
                        throw new IllegalArgumentException("repeat elements must be a list");
                    }
                    List<Element> childEls = parseElements(childMaps, mh, depth + 1);
                    elems.add(new RepeatEl(items, count, as, indexAs, columns, dx, dy, offsetX, offsetY,
                        offset, limit, c, childEls));
                }
            }
        }
        return elems;
    }

    private static int minAnimatedFrameTicks(Element[] elements) {
        int min = Integer.MAX_VALUE;
        for (Element el : elements) {
            if (el instanceof SpriteEl s && s.animated()) min = Math.min(min, s.frameTicks());
            else if (el instanceof TextEl t && t.animated()) min = Math.min(min, t.frameTicks());
            else if (el instanceof RepeatEl r) min = Math.min(min, minAnimatedFrameTicks(r.elements().toArray(Element[]::new)));
        }
        return min;
    }

    private static List<InputDef> parseInputDefs(YamlConfiguration cfg) {
        List<InputDef> defs = new ArrayList<>();
        for (Map<?, ?> m : cfg.getMapList("inputs")) {
            String type = str(m, "type", "").trim().toLowerCase(Locale.ROOT);
            String key = str(m, "key", null);
            DialogInputSpec.validateKey(key);
            Condition when = Condition.parse(str(m, "when", null));
            switch (type) {
                case "text" -> {
                    Val label = Val.of(str(m, "label", key), 0, 0, false);
                    int width = num(m, "width", 200);
                    if (width < 1 || width > 1024) throw new IllegalArgumentException("TextInput width must be in [1,1024]: " + width);
                    Val initial = Val.of(str(m, "initial", ""), 0, 0, false);
                    int maxLength = num(m, "max-length", 32);
                    if (maxLength < 1) throw new IllegalArgumentException("TextInput maxLength must be >= 1: " + maxLength);
                    boolean labelVisible = bool(m, "label-visible", true);
                    Integer multilineMaxLines = null, multilineHeight = null;
                    if (m.containsKey("multiline")) {
                        Object mv = m.get("multiline");
                        if (mv instanceof Boolean b) {
                            if (b) multilineHeight = 64;
                        } else if (mv instanceof Map<?, ?> mm) {
                            multilineMaxLines = optInt(mm, "max-lines");
                            multilineHeight = optInt(mm, "height");
                        } else if (mv != null && Boolean.parseBoolean(String.valueOf(mv).trim())) {
                            multilineHeight = 64;
                        }
                    } else {
                        multilineMaxLines = optInt(m, "multiline-max-lines");
                        multilineHeight = optInt(m, "multiline-height");
                    }
                    if (multilineMaxLines != null && multilineMaxLines < 1) {
                        throw new IllegalArgumentException("TextInput multilineMaxLines must be >= 1: " + multilineMaxLines);
                    }
                    if (multilineHeight != null && (multilineHeight < 1 || multilineHeight > 512)) {
                        throw new IllegalArgumentException("TextInput multilineHeight must be in [1,512]: " + multilineHeight);
                    }
                    defs.add(new TextInputDef(key, label, width, initial, maxLength, labelVisible,
                        multilineMaxLines, multilineHeight, when));
                }
                case "range", "slider", "number_range" -> {
                    Val label = Val.of(str(m, "label", key), 0, 0, false);
                    int width = num(m, "width", 200);
                    if (width < 1 || width > 1024) throw new IllegalArgumentException("NumberRangeInput width must be in [1,1024]: " + width);
                    float start = floatField(m, "min", "start", 0f);
                    float end = floatField(m, "max", "end", 100f);
                    if (!Float.isFinite(start) || !Float.isFinite(end) || start > end) {
                        throw new IllegalArgumentException("NumberRangeInput start must be <= end: " + start + " > " + end);
                    }
                    Float step = optFloatField(m, "step");
                    if (step != null && (!Float.isFinite(step) || step <= 0f)) {
                        throw new IllegalArgumentException("NumberRangeInput step must be finite and > 0: " + step);
                    }
                    Val initial = m.get("initial") == null ? null : Val.of(str(m, "initial", ""), 0, 0, false);
                    String labelFormat = str(m, "label-format", "options.generic_value");
                    if (labelFormat == null || labelFormat.isBlank()) labelFormat = "options.generic_value";
                    defs.add(new RangeInputDef(key, label, width, start, end, step, initial, labelFormat, when));
                }
                case "boolean", "toggle" -> {
                    Val label = Val.of(str(m, "label", key), 0, 0, false);
                    Val initial = Val.of(str(m, "initial", "false"), 3, 0, false);
                    String onTrue = str(m, "on-true", "true");
                    String onFalse = str(m, "on-false", "false");
                    defs.add(new BoolInputDef(key, label, initial, onTrue, onFalse, when));
                }
                case "select", "option", "single_option" -> {
                    Val label = Val.of(str(m, "label", key), 0, 0, false);
                    int width = num(m, "width", 200);
                    if (width < 1 || width > 1024) throw new IllegalArgumentException("SingleOptionInput width must be in [1,1024]: " + width);
                    boolean labelVisible = bool(m, "label-visible", true);
                    Object optsRaw = m.get("options");
                    if (!(optsRaw instanceof List<?> optsList) || optsList.isEmpty()) {
                        throw new IllegalArgumentException("Select input '" + key + "' requires a non-empty 'options' list");
                    }
                    List<OptionDef> options = new ArrayList<>(optsList.size());
                    int initialCount = 0;
                    for (Object o : optsList) {
                        if (o == null) throw new IllegalArgumentException("Select input '" + key + "' option must not be null");
                        String id;
                        Val display;
                        boolean initial;
                        if (o instanceof Map<?, ?> om) {
                            id = str(om, "id", null);
                            if (id == null || id.isBlank()) {
                                throw new IllegalArgumentException("Select input option requires a non-blank 'id'");
                            }
                            Object displayRaw = om.get("display");
                            if (displayRaw == null) displayRaw = om.get("label");
                            display = Val.of(displayRaw == null ? id : String.valueOf(displayRaw), 0, 0, false);
                            initial = bool(om, "initial", false);
                        } else if (o instanceof String s) {
                            id = s;
                            if (id.isBlank()) throw new IllegalArgumentException("Select input option id must not be blank");
                            display = Val.of(id, 0, 0, false);
                            initial = false;
                        } else {
                            throw new IllegalArgumentException("Select input option must be a map or string: " + o);
                        }
                        if (initial) initialCount++;
                        options.add(new OptionDef(id, display, initial));
                    }
                    if (initialCount > 1) {
                        throw new IllegalArgumentException("Select input '" + key + "' may have at most one initial entry: " + initialCount);
                    }
                    defs.add(new SelectInputDef(key, label, width, labelVisible, List.copyOf(options), when));
                }
                default -> throw new IllegalArgumentException("Unknown input type: " + type);
            }
        }
        return defs;
    }

    private static List<ItemBodyDef> parseItemDefs(YamlConfiguration cfg) {
        List<ItemBodyDef> defs = new ArrayList<>();
        for (Map<?, ?> m : cfg.getMapList("items")) {
            String rawMaterial = str(m, "material", null);
            if (rawMaterial == null || rawMaterial.isBlank()) {
                throw new IllegalArgumentException("Item body requires a non-blank 'material'");
            }
            Material material = Material.matchMaterial(rawMaterial.trim());
            if (material == null) throw new IllegalArgumentException("Unknown item material: " + rawMaterial);
            int amount = num(m, "amount", 1);
            if (amount < 1) throw new IllegalArgumentException("Item body amount must be >= 1: " + amount);
            Val name = m.get("name") == null ? null : Val.of(str(m, "name", ""), 0, 0, false);
            List<Val> lore = null;
            Object loreRaw = m.get("lore");
            if (loreRaw != null) {
                List<Val> lines = new ArrayList<>();
                if (loreRaw instanceof List<?> list) {
                    for (Object o : list) if (o != null) lines.add(Val.of(String.valueOf(o), 0, 0, false));
                } else {
                    lines.add(Val.of(String.valueOf(loreRaw), 0, 0, false));
                }
                lore = List.copyOf(lines);
            }
            Val description = m.get("description") == null ? null : Val.of(str(m, "description", ""), 0, 0, false);
            int descriptionWidth = num(m, "description-width", 200);
            if (descriptionWidth < 1 || descriptionWidth > 1024) {
                throw new IllegalArgumentException("ItemBodySpec descriptionWidth must be in [1,1024]: " + descriptionWidth);
            }
            boolean showTooltip = bool(m, "show-tooltip", true);
            boolean showDecorations = bool(m, "show-decorations", true);
            int width = num(m, "width", 16), height = num(m, "height", 16);
            if (width < 1 || width > 256) throw new IllegalArgumentException("ItemBodySpec width must be in [1,256]: " + width);
            if (height < 1 || height > 256) throw new IllegalArgumentException("ItemBodySpec height must be in [1,256]: " + height);
            Condition when = Condition.parse(str(m, "when", null));
            defs.add(new ItemBodyDef(material, amount, name, lore, description, descriptionWidth,
                showTooltip, showDecorations, width, height, when));
        }
        return defs;
    }

    private static List<ButtonDef> parseButtonDefs(YamlConfiguration cfg) {
        List<ButtonDef> defs = new ArrayList<>();
        for (String section : List.of("submit", "buttons")) {
            for (Map<?, ?> m : cfg.getMapList(section)) {
                Val label = Val.of(str(m, "label", "Submit"), 0, 0, false);
                int width = num(m, "width", 150);
                if (width < 1 || width > 1024) throw new IllegalArgumentException("DialogButtonSpec width must be in [1,1024]: " + width);
                Val action = Val.of(str(m, "action", "submit"), 0, 0, false);
                if (!action.dyn() && action.raw().trim().isEmpty()) {
                    throw new IllegalArgumentException("DialogButtonSpec actionId must not be null or blank");
                }
                Val tooltip = m.get("tooltip") == null ? null : Val.of(str(m, "tooltip", ""), 0, 0, false);
                Condition when = Condition.parse(str(m, "when", null));
                defs.add(new ButtonDef(label, width, action, tooltip, when));
            }
        }
        return defs;
    }

    private static int parseInlineDisplayHeight(Map<?, ?> m, int baseHeight) {
        if (m.get("display-height") != null) {
            int dh = num(m, "display-height", 0);
            if (dh < 1 || dh > SpriteAtlas.MAX_CANVAS_HEIGHT)
                throw new IllegalArgumentException("Invalid sprite display-height: " + dh);
            return dh;
        }
        if (m.get("scale") != null) {
            Object v = m.get("scale");
            double scale;
            if (v instanceof Number n) scale = n.doubleValue();
            else {
                try { scale = Double.parseDouble(String.valueOf(v).trim()); }
                catch (NumberFormatException ex) { throw new IllegalArgumentException("Invalid sprite scale: " + v); }
            }
            if (!Double.isFinite(scale) || scale <= 0.0d)
                throw new IllegalArgumentException("Invalid sprite scale: " + scale);
            int dh = Math.max(1, (int) Math.round(baseHeight * scale));
            if (dh > SpriteAtlas.MAX_CANVAS_HEIGHT)
                throw new IllegalArgumentException("Scaled sprite display height exceeds max: " + dh);
            return dh;
        }
        return 0;
    }

    private static SmoothBarEl parseSmoothBar(Map<?, ?> m, Val x, Val y, Condition when, boolean barAlias) {
        Val width = Val.of(str(m, "width", "80"), 1, 80, false);
        Val height = Val.of(str(m, "height", "6"), 1, 6, false);
        if (!width.dyn() && width.intVal() < 1) throw new IllegalArgumentException("Invalid smooth bar width: " + width.raw());
        if (!height.dyn() && height.intVal() < 1) throw new IllegalArgumentException("Invalid smooth bar height: " + height.raw());
        Val value = Val.of(str(m, "value", "0"), 1, 0, false);
        int defTotal = barAlias ? 10 : 100;
        Val total = Val.of(str(m, "total", String.valueOf(defTotal)), 1, defTotal, false);
        if (!total.dyn() && total.intVal() < 1) throw new IllegalArgumentException("Invalid bar total: " + total.raw());
        String fillRaw;
        if (barAlias) {
            fillRaw = m.get("tint") != null ? str(m, "tint", "#FFFFFF")
                : (m.get("fill") != null ? str(m, "fill", "#FFFFFF") : "#FFFFFF");
        } else {
            fillRaw = m.get("fill") != null ? str(m, "fill", "#52D17B")
                : (m.get("tint") != null ? str(m, "tint", "#52D17B") : "#52D17B");
        }
        Val fill = Val.of(fillRaw, 2, barAlias ? 0xFFFFFF : 0x52D17B, false);
        Object bgRaw = m.get("bg") != null ? m.get("bg") : m.get("background");
        boolean hasBg = false;
        Val bg = null;
        if (bgRaw != null) {
            String s = String.valueOf(bgRaw).trim();
            if (!s.isEmpty() && !"none".equalsIgnoreCase(s) && !"transparent".equalsIgnoreCase(s)) {
                hasBg = true;
                bg = Val.of(s, 2, 0, false);
            }
        }
        return new SmoothBarEl(x, y, width, height, value, total, fill, bg, hasBg, when);
    }

    private static final int[] SMOOTH_HEIGHTS = {8, 6, 4, 2, 1};
    private static int smoothSlice(int rem) {
        for (int s : SMOOTH_HEIGHTS) if (s <= rem) return s;
        return 1;
    }

    private static void bindNineSlicePieces(SpriteAtlas atlas, SpriteAtlas.NineSlice ns, int minY, int maxY) {
        if (ns == null || minY > maxY) return;
        SpriteAtlas.Sprite[] pieces = {ns.tl(), ns.t(), ns.tr(), ns.l(), ns.c(), ns.r(), ns.bl(), ns.b(), ns.br()};
        for (SpriteAtlas.Sprite p : pieces) {
            if (p == null) continue;
            for (int yy = minY; yy <= maxY; yy++) atlas.bindSpriteY(p.id(), yy);
        }
    }

    private static String applyPapi(String text, Player player) {
        return PlaceholderApiBridge.resolve(player, text);
    }

    private static boolean resolveBool(Val val, Map<String, Object> state, Player player) {
        if (!val.dyn()) return val.boolVal();
        if (val.key() != null && state != null && state.get(val.key()) instanceof Boolean b) return b;
        String s = applyPapi(val.asStr(state), player).trim();
        return s.isEmpty() ? val.boolVal() : Boolean.parseBoolean(s);
    }

    private static Component componentOf(Val val, Map<String, Object> state, Player player) {
        if (val == null) return Component.empty();
        Component parsed = parseMultilineComponent(applyPapi(val.asStr(state), player));
        return parsed == null ? Component.empty() : parsed;
    }

    private static Component parseMultilineComponent(String text) {
        if (text == null || text.isEmpty()) return null;
        String normalized = text.replace("\r\n", "\n").replace('\r', '\n');
        if (normalized.indexOf('\n') < 0) return Component.text(normalized);
        String[] lines = normalized.split("\n", -1);
        Component out = Component.text(lines[0]);
        for (int i = 1; i < lines.length; i++) out = out.append(Component.newline()).append(Component.text(lines[i]));
        return out;
    }

    private static Integer optInt(Map<?, ?> m, String key) {
        Object v = m.get(key);
        if (v == null) return null;
        if (v instanceof Number n) return n.intValue();
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return null;
        return parseInt(s, 0);
    }

    private static float floatField(Map<?, ?> m, String primary, String alternative, float def) {
        Object v = m.get(primary);
        if (v == null) v = m.get(alternative);
        if (v == null) return def;
        if (v instanceof Number n) return n.floatValue();
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return def;
        try { return Float.parseFloat(s); } catch (NumberFormatException ex) { return def; }
    }

    private static Float optFloatField(Map<?, ?> m, String key) {
        Object v = m.get(key);
        if (v == null) return null;
        if (v instanceof Number n) return n.floatValue();
        String s = String.valueOf(v).trim();
        if (s.isEmpty()) return null;
        try { return Float.parseFloat(s); } catch (NumberFormatException ex) { return null; }
    }

    private static Float parseNullableFloat(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        try { return Float.parseFloat(s); } catch (NumberFormatException ex) { return null; }
    }

    private static ItemStack createItemStack(Material material, int amount) {
        boolean serverAvailable;
        try { serverAvailable = Bukkit.getServer() != null; } catch (Throwable ignored) { serverAvailable = false; }
        if (serverAvailable) {
            try {
                return new ItemStack(material, amount);
            } catch (IllegalArgumentException ex) {
                throw ex;
            } catch (Throwable ignored) {}
        }
        return new HeadlessItemStack(material, amount);
    }

    private static void applyItemMeta(ItemStack item, Val name, List<Val> lore, Map<String, Object> state, Player player) {
        try { if (Bukkit.getServer() == null) return; } catch (Throwable ignored) { return; }
        try {
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return;
            boolean changed = false;
            if (name != null) {
                Component displayName = parseMultilineComponent(applyPapi(name.asStr(state), player));
                if (displayName != null) { meta.displayName(displayName); changed = true; }
            }
            if (lore != null) {
                List<Component> lines = new ArrayList<>(lore.size());
                for (Val lineVal : lore) {
                    Component line = parseMultilineComponent(applyPapi(lineVal.asStr(state), player));
                    lines.add(line == null ? Component.empty() : line);
                }
                meta.lore(lines);
                changed = true;
            }
            if (changed) item.setItemMeta(meta);
        } catch (Throwable ignored) {}
    }

    private static final class HeadlessItemStack extends ItemStack {
        private Material material;
        private int amount;

        HeadlessItemStack(Material material, int amount) {
            super();
            this.material = material;
            this.amount = amount;
        }

        @Override public Material getType() { return material; }
        @Override public void setType(Material type) { this.material = type; }
        @Override public int getAmount() { return amount; }
        @Override public void setAmount(int amount) { this.amount = amount; }
        @Override public int getMaxStackSize() { return 64; }
        @Override public ItemMeta getItemMeta() { return null; }
        @Override public boolean hasItemMeta() { return false; }
        @Override public boolean setItemMeta(ItemMeta itemMeta) { return false; }
        @Override public ItemStack clone() { return new HeadlessItemStack(material, amount); }
        @Override public String toString() { return "ItemStack{type=" + material + ", amount=" + amount + "}"; }
        @Override public int hashCode() { return Objects.hash(material, amount); }
        @Override public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof HeadlessItemStack other)) return false;
            return material == other.material && amount == other.amount;
        }
        @Override public HoverEvent<HoverEvent.ShowItem> asHoverEvent(java.util.function.UnaryOperator<HoverEvent.ShowItem> op) {
            HoverEvent.ShowItem showItem = HoverEvent.ShowItem.showItem(Key.key(material.getKey().asString()), amount);
            return HoverEvent.showItem(op == null ? showItem : op.apply(showItem));
        }
    }

    private static List<String> stringList(Map<?, ?> m, String key) {
        Object v = m.get(key);
        if (v == null) return List.of();
        List<String> out = new ArrayList<>();
        if (v instanceof List<?> list) {
            for (Object o : list) if (o != null) { String s = String.valueOf(o).trim(); if (!s.isEmpty()) out.add(s); }
        } else {
            String s = String.valueOf(v).trim();
            if (!s.isEmpty()) for (String part : s.split(",")) { String p = part.trim(); if (!p.isEmpty()) out.add(p); }
        }
        return out;
    }

    private static int[] colorList(Map<?, ?> m, String... keys) {
        Object v = null;
        for (String key : keys) { v = m.get(key); if (v != null) break; }
        if (v == null) return new int[0];
        List<Integer> colors = new ArrayList<>();
        if (v instanceof List<?> list) {
            for (Object o : list) if (o != null) colors.add(parseColor(String.valueOf(o), 0xFFFFFF, false) & 0xFFFFFF);
        } else {
            String s = String.valueOf(v).trim();
            if (!s.isEmpty()) for (String part : s.split(",")) {
                String p = part.trim();
                if (!p.isEmpty()) colors.add(parseColor(p, 0xFFFFFF, false) & 0xFFFFFF);
            }
        }
        int[] out = new int[colors.size()];
        for (int i = 0; i < out.length; i++) out[i] = colors.get(i);
        return out;
    }

    public void contributeToAtlas(SpriteAtlas atlas) {
        for (InlineSprite sp : inlineSprites) {
            if (sp.id().isEmpty() || sp.nineSlice() || atlas.getOrNull(sp.id()) != null) continue;
            if (sp.displayHeight() > 0) atlas.registerStandaloneScaled(sp.id(), sp.cached(), sp.displayHeight());
            else atlas.registerStandalone(sp.id(), sp.cached());
        }
        for (InlineSprite sp : inlineSprites) {
            if (sp.id().isEmpty() || !sp.nineSlice()) continue;
            BufferedImage base = null;
            if (sp.source() != null) {
                SpriteAtlas.Sprite srcSprite = atlas.getOrNull(sp.source());
                if (srcSprite != null) base = srcSprite.image();
            }
            if (base == null && sp.cached() != null) base = sp.cached().image();
            if (base == null) continue;
            if (sp.bakeWidth() > 0 && sp.bakeHeight() > 0 && atlas.getOrNull(sp.id()) == null) {
                BufferedImage baked = PackIO.nineSlice(base, sp.bakeWidth(), sp.bakeHeight(),
                    sp.borderL(), sp.borderT(), sp.borderR(), sp.borderB());
                if (sp.displayHeight() > 0) atlas.registerStandaloneScaled(sp.id(), baked, null, sp.displayHeight());
                else atlas.registerStandalone(sp.id(), baked, null);
            }
            if (sp.registerSlices() && atlas.getNineSliceOrNull(sp.id()) == null) {
                atlas.registerNineSlice(sp.id(), base, sp.borderL(), sp.borderT(), sp.borderR(), sp.borderB());
            }
        }
        for (Element el : elements) contributeElement(atlas, el, 0);
    }

    private static int clampInt(long value, int min, int max) {
        if (value < min) return min;
        if (value > max) return max;
        return (int) value;
    }

    private void contributeElement(SpriteAtlas atlas, Element el, int baseOffsetY) {
        if (el == null) return;
        int maxBound = SpriteAtlas.MAX_CANVAS_HEIGHT - 1;
        switch (el) {
            case SpriteEl s -> {
                if (!s.y().dyn()) {
                    long rawY = (long) s.y().intVal() + (long) baseOffsetY;
                    if (rawY < 0 || rawY > maxBound) return;
                    int y = (int) rawY;
                    if (!s.frames().isEmpty()) {
                        for (String fid : s.frames()) atlas.bindSpriteY(fid, y);
                    } else if (!s.sprite().dyn()) {
                        atlas.bindSpriteY(s.sprite().raw(), y);
                    } else {
                        atlas.registerIconYs(y);
                    }
                } else {
                    int y = clampInt((long) baseOffsetY + (long) s.y().intVal(), 0, maxBound);
                    if (!s.frames().isEmpty()) {
                        for (String fid : s.frames()) atlas.bindSpriteY(fid, y);
                        atlas.registerIconYs(y);
                    } else {
                        atlas.registerIconYs(y);
                    }
                }
            }
            case BarEl b -> {
                if (!b.y().dyn()) {
                    long rawY = (long) b.y().intVal() + (long) baseOffsetY;
                    if (rawY >= 0 && rawY <= maxBound) atlas.registerBars((int) rawY);
                }
            }
            case SmoothBarEl sb -> {
                atlas.registerSmoothBarIcons();
                if (!sb.y().dyn()) {
                    long rawY0 = (long) sb.y().intVal() + (long) baseOffsetY;
                    if (rawY0 > maxBound) return;
                    if (!sb.height().dyn()) {
                        int rem = Math.max(1, sb.height().intVal());
                        int cur = (int) rawY0;
                        while (rem > 0 && cur <= maxBound) {
                            if (cur >= 0) atlas.registerIconYs(cur);
                            int sh = smoothSlice(rem);
                            cur += sh; rem -= sh;
                        }
                    } else {
                        int minY = clampInt(rawY0, 0, maxBound);
                        int maxY = clampInt((long) baseOffsetY + (long) height - 1L, 0, maxBound);
                        if (minY <= maxY) atlas.registerIconYRange(minY, maxY);
                    }
                } else {
                    int minY = clampInt(baseOffsetY, 0, maxBound);
                    int maxY = clampInt((long) baseOffsetY + (long) Math.max(0, height - 1), 0, maxBound);
                    if (minY <= maxY) atlas.registerIconYRange(minY, maxY);
                }
            }
            case NineSliceEl nsEl -> {
                long minY, maxY;
                if (!nsEl.y().dyn()) {
                    long y0 = (long) nsEl.y().intVal() + (long) baseOffsetY;
                    if (!nsEl.height().dyn()) {
                        int h = Math.max(1, nsEl.height().intVal());
                        minY = y0;
                        maxY = Math.min((long) maxBound, y0 + (long) h - 1L);
                    } else {
                        minY = y0;
                        maxY = Math.min((long) maxBound, (long) baseOffsetY + (long) height - 1L);
                    }
                } else {
                    minY = baseOffsetY;
                    maxY = Math.min((long) maxBound, (long) baseOffsetY + (long) height - 1L);
                }
                long clampedMin = Math.max(0L, minY);
                long clampedMax = Math.min((long) maxBound, maxY);
                if (clampedMin <= clampedMax) {
                    int min = (int) clampedMin, max = (int) clampedMax;
                    atlas.registerIconYRange(min, max);
                    if (!nsEl.sprite().dyn()) {
                        SpriteAtlas.NineSlice ns = atlas.getNineSliceOrNull(nsEl.sprite().raw());
                        bindNineSlicePieces(atlas, ns, min, max);
                    }
                }
            }
            case HitboxEl h -> {
                int[] ys;
                if (h.y().dyn()) {
                    ys = new int[0];
                } else {
                    long rawY = (long) h.y().intVal() + (long) baseOffsetY;
                    if (rawY < 0 || rawY > maxBound) return;
                    ys = new int[]{(int) rawY};
                }
                if (h.w() > 0 && h.h() > 0) atlas.registerHitbox(h.sprite().raw(), h.w(), h.h(), ys);
                else if (ys.length > 0 && !h.sprite().dyn()) atlas.bindSpriteY(h.sprite().raw(), ys[0]);
            }
            case TextEl ignored -> {}
            case PlayerHeadEl ignored -> {}
            case AtlasSpriteEl ignored -> {}
            case RepeatEl r -> contributeRepeat(atlas, r, baseOffsetY);
        }
    }

    private void contributeRepeat(SpriteAtlas atlas, RepeatEl r, int baseOffsetY) {
        int limit = -1;
        if (r.limit() != null && !r.limit().dyn() && r.limit().intVal() > 0) {
            limit = Math.min(r.limit().intVal(), MAX_REPEAT_ITEMS);
        }
        int count = -1;
        if (r.count() != null && !r.count().dyn() && r.count().intVal() > 0) {
            count = Math.min(r.count().intVal(), MAX_REPEAT_ITEMS);
        }
        int slots = 0;
        if (limit > 0) {
            slots = limit;
            if (count > 0) slots = Math.min(slots, count);
        } else if (count > 0) {
            slots = count;
        }
        int columns = Math.max(1, r.columns());
        if (slots > 0) {
            int rows = Math.max(1, (slots + columns - 1) / columns);
            for (int row = 0; row < rows; row++) {
                long rawShift = (long) baseOffsetY + (long) r.offsetY() + (long) row * (long) r.dy();
                if (rawShift < -SpriteAtlas.MAX_CANVAS_HEIGHT || rawShift >= SpriteAtlas.MAX_CANVAS_HEIGHT) {
                    if (r.dy() > 0 && rawShift >= height) break;
                    continue;
                }
                int shiftY = (int) rawShift;
                if (shiftY < 0 || shiftY >= height) {
                    if (r.dy() > 0 && shiftY >= height) break;
                    continue;
                }
                for (Element child : r.elements()) contributeElement(atlas, child, shiftY);
            }
        } else if (r.dy() > 0) {
            long startShift = (long) baseOffsetY + (long) r.offsetY();
            long firstRow = startShift >= 0 ? 0L : ((-startShift) + r.dy() - 1L) / r.dy();
            int maxRows = SpriteAtlas.MAX_CANVAS_HEIGHT + 1;
            for (int i = 0; i < maxRows; i++) {
                long row = firstRow + i;
                long rawShift = startShift + row * (long) r.dy();
                if (rawShift >= height) break;
                if (rawShift < 0) continue;
                int shiftY = (int) rawShift;
                if (shiftY < 0 || shiftY >= height) continue;
                for (Element child : r.elements()) contributeElement(atlas, child, shiftY);
            }
        } else {
            long rawShift = (long) baseOffsetY + (long) r.offsetY();
            if (rawShift >= 0 && rawShift < height) {
                int shiftY = (int) rawShift;
                for (Element child : r.elements()) contributeElement(atlas, child, shiftY);
            }
        }
    }

    public PixelCanvas render(SpriteAtlas atlas, Map<String, Object> state) {
        return render(atlas, state, null);
    }

    public PixelCanvas render(SpriteAtlas atlas, Map<String, Object> state, Player player) {
        PixelCanvas c = new PixelCanvas(atlas, width, height);
        long tick = state != null && state.get("tick") instanceof Number n ? n.longValue() : 0L;
        PixelCanvas.SubCanvas rootView = c.subCanvas(0, 0);
        for (Element el : elements) {
            renderElement(c, rootView, atlas, state, player, tick, el);
        }
        for (InputDef def : inputDefs) {
            if (def.when() != null && !def.when().test(state, player)) continue;
            c.addInput(def.build(state, player));
        }
        for (ItemBodyDef def : itemDefs) {
            if (def.when() != null && !def.when().test(state, player)) continue;
            c.addItemBody(def.build(state, player));
        }
        for (ButtonDef def : buttonDefs) {
            if (def.when() != null && !def.when().test(state, player)) continue;
            c.addSubmitButton(def.build(state, player));
        }
        return c;
    }

    private static boolean yInBounds(PixelCanvas root, PixelCanvas.SubCanvas target, int y) {
        long ty = (long) target.offsetY() + (long) y;
        return ty >= 0 && ty < root.height();
    }

    private void renderElement(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                               Map<String, Object> state, Player player, long tick, Element el) {
        if (el == null) return;
        if (el.when() != null && !el.when().test(state, player)) return;
        switch (el) {
            case SpriteEl s -> {
                String spriteId;
                if (!s.frames().isEmpty()) {
                    int idx = DialogAnimations.frameIndex(tick, s.frames().size(), s.frameTicks(), s.loop());
                    spriteId = s.frames().get(idx);
                    if (spriteId.indexOf('{') >= 0) spriteId = resolve(spriteId, state);
                } else {
                    spriteId = s.sprite().asStr(state);
                }
                spriteId = applyPapi(spriteId, player);
                SpriteAtlas.Sprite sp = atlas.getOrNull(spriteId);
                if (sp != null) {
                    int sy = s.y().asInt(state);
                    if (!yInBounds(root, target, sy)) return;
                    int tint = s.tintFrames().length > 0
                        ? DialogAnimations.cycleColor(s.tintFrames(), tick, s.frameTicks(), s.loop())
                        : s.tint().asCol(state);
                    target.drawSprite(sp, s.x().asInt(state), sy, tint);
                }
            }
            case BarEl b -> {
                int by = b.y().asInt(state);
                if (!yInBounds(root, target, by)) return;
                target.drawBar(b.x().asInt(state), by, b.value().asInt(state), b.totalInt(state), b.tint().asCol(state));
            }
            case SmoothBarEl sb -> {
                int sy = sb.y().asInt(state);
                if (!yInBounds(root, target, sy)) return;
                int total = sb.totalInt(state);
                double progress = (double) sb.value().asInt(state) / (double) total;
                int bg = sb.hasBg() && sb.bg() != null ? sb.bg().asCol(state) : -1;
                target.drawSmoothBar(sb.x().asInt(state), sy, sb.width().asInt(state), sb.height().asInt(state),
                    progress, sb.fill().asCol(state), bg);
            }
            case NineSliceEl ns -> {
                String nsId = applyPapi(ns.sprite().asStr(state), player).trim();
                if (nsId.isEmpty()) return;
                int ny = ns.y().asInt(state);
                if (!yInBounds(root, target, ny)) return;
                target.drawNineSlice(nsId, ns.x().asInt(state), ny,
                    ns.width().asInt(state), ns.height().asInt(state), ns.tint().asCol(state));
            }
            case HitboxEl h -> {
                SpriteAtlas.Sprite sp = atlas.getOrNull(applyPapi(h.sprite().asStr(state), player));
                if (sp != null) {
                    int hx = h.x().asInt(state), hy = h.y().asInt(state);
                    if (!yInBounds(root, target, hy)) return;
                    String actionStr = resolveAction(h.action(), state, player);
                    Component tooltip = h.tooltip() == null ? null : parseMultilineComponent(applyPapi(h.tooltip().asStr(state), player));
                    if (actionStr.length() >= 9 && actionStr.regionMatches(true, 0, "open_url:", 0, 9)) {
                        target.addUrlHitbox(sp, hx, hy, actionStr.substring(9), tooltip);
                    } else if (actionStr.length() >= 5 && actionStr.regionMatches(true, 0, "copy:", 0, 5)) {
                        target.addCopyHitbox(sp, hx, hy, actionStr.substring(5), tooltip);
                    } else if (actionStr.length() >= 8 && actionStr.regionMatches(true, 0, "suggest:", 0, 8)) {
                        target.addSuggestHitbox(sp, hx, hy, actionStr.substring(8), tooltip);
                    } else {
                        target.addHitbox(sp, hx, hy, actionStr, tooltip);
                    }
                }
            }
            case TextEl t -> {
                String txt = applyPapi(t.text().asStr(state), player);
                if (txt.isEmpty()) return;
                int ty = t.y().asInt(state);
                if (!yInBounds(root, target, ty)) return;
                boolean bold = t.bold().asBool(state);
                boolean shadow = t.shadow().asBool(state);
                int color = t.tintFrames().length > 0
                    ? DialogAnimations.cycleColor(t.tintFrames(), tick, t.frameTicks(), t.loop())
                    : t.color().asCol(state);
                int tx = t.x().asInt(state);
                if (t.wrap() && t.maxW() > 0) {
                    int maxLines = t.maxLines() > 0 ? t.maxLines() : Integer.MAX_VALUE;
                    if (t.micro()) target.drawWrappedMicro(txt, tx, ty, t.maxW(), t.lineHeight(), maxLines, color, shadow, t.align());
                    else target.drawWrappedText(txt, tx, ty, t.maxW(), t.lineHeight(), maxLines, color, bold, shadow, t.align());
                } else {
                    if (t.maxW() > 0) txt = t.micro()
                        ? DialogFonts.truncateMicro(txt, t.maxW())
                        : DialogFonts.truncate(txt, t.maxW(), bold);
                    if (t.micro()) target.drawMicro(txt, tx, ty, color, shadow, t.align());
                    else target.drawText(txt, tx, ty, color, bold, shadow, t.align());
                }
            }
            case PlayerHeadEl ph -> {
                int ry = ph.y().asInt(state);
                if (!yInBounds(root, target, ry)) return;
                int rx = ph.x().asInt(state);
                boolean hat = ph.hat().asBool(state);
                String rawUuid = applyPapi(ph.uuid().asStr(state), player).trim();
                if (!rawUuid.isEmpty()) {
                    try {
                        UUID parsed = UUID.fromString(rawUuid);
                        target.drawPlayerHead(parsed, rx, ry, hat);
                        return;
                    } catch (IllegalArgumentException ignored) {}
                }
                String playerName = applyPapi(ph.player().asStr(state), player).trim();
                if (!playerName.isEmpty()) target.drawPlayerHead(playerName, rx, ry, hat);
            }
            case AtlasSpriteEl as -> {
                int ay = as.y().asInt(state);
                if (!yInBounds(root, target, ay)) return;
                String spriteStr = applyPapi(as.sprite().asStr(state), player).trim();
                if (spriteStr.isEmpty()) return;
                Key spriteKey = Key.key(spriteStr);
                String atlasStr = applyPapi(as.atlas().asStr(state), player).trim();
                int ax = as.x().asInt(state);
                if (!atlasStr.isEmpty()) target.drawAtlasSprite(Key.key(atlasStr), spriteKey, ax, ay);
                else target.drawAtlasSprite(spriteKey, ax, ay);
            }
            case RepeatEl r -> renderRepeat(root, target, atlas, state, player, tick, r);
        }
    }

    private void renderRepeat(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                              Map<String, Object> state, Player player, long tick, RepeatEl r) {
        Map<String, Object> safeState = state != null ? state : Map.of();
        int start = Math.max(0, r.offset() == null ? 0 : r.offset().asInt(safeState));
        int limitValue = r.limit() == null ? MAX_REPEAT_ITEMS : r.limit().asInt(safeState);
        int max = Math.clamp(limitValue, 0, MAX_REPEAT_ITEMS);
        if (max <= 0) return;
        int columns = Math.max(1, r.columns());
        List<Object> items = null;
        int total;
        if (r.items() != null && r.items().raw() != null && !r.items().raw().isEmpty()) {
            items = resolveRepeatItems(r.items(), safeState, player);
            total = items.size();
        } else {
            int n = r.count() == null ? 0 : r.count().asInt(safeState);
            total = Math.max(0, n);
        }
        if (total <= 0 || start >= total) return;
        int visible = Math.min(max, total - start);
        for (int slot = 0; slot < visible; slot++) {
            int idx = start + slot;
            Object item = items != null ? items.get(idx) : idx;
            int col = slot % columns;
            int row = slot / columns;
            long rawShiftX = (long) r.offsetX() + (long) col * (long) r.dx();
            long rawShiftY = (long) r.offsetY() + (long) row * (long) r.dy();
            if (rawShiftX < Integer.MIN_VALUE || rawShiftX > Integer.MAX_VALUE) continue;
            if (rawShiftY < Integer.MIN_VALUE || rawShiftY > Integer.MAX_VALUE) continue;
            int shiftX = (int) rawShiftX;
            int shiftY = (int) rawShiftY;
            Map<String, Object> childState = new LinkedHashMap<>(safeState);
            childState.put(r.as(), item);
            childState.put(r.indexAs(), idx);
            if (item instanceof Map<?, ?> map) {
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    if (entry.getKey() != null) childState.put(r.as() + "." + entry.getKey(), entry.getValue());
                }
            }
            PixelCanvas.SubCanvas childTarget = target.subCanvas(shiftX, shiftY);
            for (Element child : r.elements()) {
                renderElement(root, childTarget, atlas, childState, player, tick, child);
            }
        }
    }

    private static List<Object> resolveRepeatItems(Val items, Map<String, Object> state, Player player) {
        List<Object> out = new ArrayList<>();
        if (items.key() != null && state != null) {
            Object raw = state.get(items.key());
            if (raw instanceof Collection<?> col) {
                out.addAll(col);
            } else if (raw instanceof Object[] arr) {
                out.addAll(Arrays.asList(arr));
            } else if (raw != null) {
                appendCommaSplit(String.valueOf(raw), out);
            }
        } else {
            appendCommaSplit(applyPapi(items.asStr(state), player), out);
        }
        return out;
    }

    private static void appendCommaSplit(String raw, List<Object> out) {
        if (raw == null || raw.isEmpty()) return;
        for (String part : raw.split(",", -1)) {
            String trimmed = part.trim();
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
    }

    private static String resolveAction(Val action, Map<String, Object> st, Player player) {
        if (action == null) return "";
        if (!action.dyn()) return applyPapi(action.raw(), player);
        return applyPapi(resolvePreservingInputs(action.raw(), st), player);
    }

    private static String resolvePreservingInputs(String expr, Map<String, Object> st) {
        if (expr == null || expr.indexOf('{') < 0) return expr == null ? "" : expr;
        StringBuilder sb = new StringBuilder(expr.length() + 16);
        for (int i = 0; i < expr.length(); ) {
            int o = expr.indexOf('{', i);
            if (o < 0) { sb.append(expr, i, expr.length()); break; }
            sb.append(expr, i, o);
            int cl = expr.indexOf('}', o + 1);
            if (cl < 0) { sb.append(expr, o, expr.length()); break; }
            String key = expr.substring(o + 1, cl);
            Object v = st == null ? null : st.get(key);
            if (v != null) sb.append(v);
            else if (key.startsWith("input.")) sb.append(expr, o, cl + 1);
            i = cl + 1;
        }
        return sb.toString();
    }

    public static String resolve(String expr, Map<String, Object> st) {
        if (expr == null || st == null || expr.indexOf('{') < 0) return expr == null ? "" : expr;
        StringBuilder sb = new StringBuilder(expr.length() + 16);
        for (int i = 0; i < expr.length(); ) {
            int o = expr.indexOf('{', i);
            if (o < 0) { sb.append(expr, i, expr.length()); break; }
            sb.append(expr, i, o);
            int cl = expr.indexOf('}', o + 1);
            if (cl < 0) { sb.append(expr, o, expr.length()); break; }
            Object v = st.get(expr.substring(o + 1, cl));
            if (v != null) sb.append(v);
            i = cl + 1;
        }
        return sb.toString();
    }

    public static int parseColor(String s, int def, boolean alpha) {
        if (s == null || s.isBlank()) return def;
        int start = 0, end = s.length();
        while (start < end && s.charAt(start) <= ' ') start++;
        while (end > start && s.charAt(end - 1) <= ' ') end--;
        if (start < end && s.charAt(start) == '#') start++;
        else if (start + 1 < end && s.charAt(start) == '0' && (s.charAt(start + 1) == 'x' || s.charAt(start + 1) == 'X')) start += 2;
        if (start >= end) return def;
        try {
            long v = Long.parseLong(s, start, end, 16);
            return (int) (alpha ? ((end - start) <= 6 ? (0xFF000000L | (v & 0xFFFFFFL)) : v) : (v & 0xFFFFFFL));
        } catch (NumberFormatException ex) { return def; }
    }

    private static String str(Map<?, ?> m, String k, String def) { Object v = m.get(k); return v == null ? def : String.valueOf(v); }
    private static int num(Map<?, ?> m, String k, int def) {
        Object v = m.get(k); return v instanceof Number n ? n.intValue() : (v == null ? def : parseInt(String.valueOf(v), def));
    }
    private static int parseInt(String s, int def) { try { return Integer.parseInt(s.trim()); } catch (Exception e) { return def; } }
    private static boolean bool(Map<?, ?> m, String k, boolean def) { Object v = m.get(k); return v instanceof Boolean b ? b : (v == null ? def : Boolean.parseBoolean(String.valueOf(v))); }
}
