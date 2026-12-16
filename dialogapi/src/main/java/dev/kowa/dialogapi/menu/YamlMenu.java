package dev.kowa.dialogapi.menu;

import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.animation.DialogAnimations.LoopMode;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.pack.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;

/** Pre-compiled declarative YAML menu loaded from {@code plugins/DialogAPI/menus/*.yml} (zero parsing on render). */
public final class YamlMenu {

    public record Condition(String key, boolean eq, String expected) {
        public boolean test(Map<String, Object> st) {
            Object v = st == null ? null : st.get(key);
            if (v instanceof Boolean b) return eq == (b ? "true".equalsIgnoreCase(expected) : "false".equalsIgnoreCase(expected));
            if (v instanceof String s) return eq == (expected.equals(s) || expected.equalsIgnoreCase(s));
            return eq == (v == null ? expected.isEmpty() : expected.equalsIgnoreCase(String.valueOf(v)));
        }
        static Condition parse(String expr) {
            if (expr == null || expr.isBlank()) return null;
            int idx = expr.indexOf("!=");
            if (idx > 0) return new Condition(expr.substring(0, idx).trim(), false, expr.substring(idx + 2).trim());
            idx = expr.indexOf("==");
            return new Condition(idx > 0 ? expr.substring(0, idx).trim() : expr.trim(), true, idx > 0 ? expr.substring(idx + 2).trim() : "true");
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

    public record InlineSprite(String id, PackIO.CachedPng cached) {}
    public sealed interface Element permits SpriteEl, TextEl, BarEl, HitboxEl { Condition when(); }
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
                         int[] tintFrames, int frameTicks, LoopMode loop) implements Element {
        public TextEl {
            tintFrames = tintFrames == null ? new int[0] : tintFrames.clone();
            frameTicks = Math.max(1, frameTicks);
            loop = loop == null ? LoopMode.LOOP : loop;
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
    public record HitboxEl(Val sprite, int w, int h, Val x, Val y, Val action, Condition when) implements Element {}

    private final String id;
    private final int width, height;
    private final boolean hideFooter;
    private final int refreshTicks;
    private final String permission;
    private final boolean commandOpenable;
    private final Map<String, Object> stateDefaults;
    private final List<InlineSprite> inlineSprites;
    private final Element[] elements;

    private YamlMenu(String id, int w, int h, boolean hideFooter, int refreshTicks, String permission, boolean commandOpenable,
                     Map<String, Object> def, List<InlineSprite> sp, Element[] els) {
        this.id = id; this.width = w; this.height = h; this.hideFooter = hideFooter; this.refreshTicks = refreshTicks;
        this.permission = permission; this.commandOpenable = commandOpenable;
        this.stateDefaults = def; this.inlineSprites = sp; this.elements = els;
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
            int w = num(m, "width", 16), h = num(m, "height", 16), ch = Math.max(8, h);
            if (w < 1 || w > 992 || h < 1 || h > SpriteAtlas.MAX_CANVAS_HEIGHT) throw new IllegalArgumentException("Invalid sprite size: " + w + "x" + h);
            BufferedImage img = "solid_rect".equalsIgnoreCase(str(m, "shape", "rounded_box"))
                ? PackIO.solidRect(w, h, parseColor(str(m, "fill", "#11141C"), 0xFF11141C, true))
                : PackIO.roundedBox(w, h, parseColor(str(m, "fill", "#11141C"), 0xFF11141C, true),
                    parseColor(str(m, "border", "#1F2534"), 0xFF1F2534, true), parseColor(str(m, "sheen", "#161A26"), 0xFF161A26, true));
            if (ch != h) { BufferedImage pad = new BufferedImage(w, ch, BufferedImage.TYPE_INT_ARGB); PackIO.blit(pad, img, 0, 0); img = pad; }
            sprites.add(new InlineSprite(str(m, "id", ""), new PackIO.CachedPng(img, PackIO.encodePng(img), SpriteAtlas.computeAdvance(img))));
        }
        List<Element> elems = new ArrayList<>();
        for (Map<?, ?> m : cfg.getMapList("elements")) {
            Condition c = Condition.parse(str(m, "when", null));
            Val y = Val.of(str(m, "y", "0"), 1, 0, false);
            if (!y.dyn() && (y.intVal() < 0 || y.intVal() >= mh)) throw new IllegalArgumentException("Element Y out of range: " + y.intVal());
            switch (str(m, "type", "sprite").toLowerCase(Locale.ROOT)) {
                case "sprite" -> {
                    List<String> frames = stringList(m, "frames");
                    int[] tintFrames = colorList(m, "tint-frames", "color-frames");
                    int frameTicks = Math.max(1, num(m, "frame-ticks", 10));
                    LoopMode loop = DialogAnimations.parseLoopMode(str(m, "loop", "loop"));
                    elems.add(new SpriteEl(Val.of(str(m, "sprite", ""), 0, 0, false), Val.of(str(m, "x", "0"), 1, 0, false), y,
                        Val.of(str(m, "tint", "#FFFFFF"), 2, 0xFFFFFF, false), c, frames, tintFrames, frameTicks, loop));
                }
                case "text" -> {
                    int[] tintFrames = colorList(m, "tint-frames", "color-frames");
                    int frameTicks = Math.max(1, num(m, "frame-ticks", 10));
                    LoopMode loop = DialogAnimations.parseLoopMode(str(m, "loop", "loop"));
                    elems.add(new TextEl(Val.of(str(m, "text", ""), 0, 0, false), Val.of(str(m, "x", "0"), 1, 0, false), y,
                        Val.of(str(m, "color", "#F4F6FA"), 2, 0xF4F6FA, false), PixelCanvas.Align.valueOf(str(m, "align", "left").toUpperCase(Locale.ROOT)),
                        bool(m, "micro", false), Val.of(str(m, "bold", "false"), 3, 0, false), Val.of(str(m, "shadow", "true"), 3, 0, true),
                        num(m, "max-width", 0), c, tintFrames, frameTicks, loop));
                }
                case "bar" -> {
                    Val total = Val.of(str(m, "total", "10"), 1, 10, false);
                    if (!total.dyn() && total.intVal() < 1) throw new IllegalArgumentException("Invalid bar total: " + total.raw());
                    elems.add(new BarEl(Val.of(str(m, "x", "0"), 1, 0, false), y, Val.of(str(m, "value", "0"), 1, 0, false), total, Val.of(str(m, "tint", "#FFFFFF"), 2, 0xFFFFFF, false), c));
                }
                case "hitbox" -> { int hw = num(m, "width", 0), hh = num(m, "height", 0); if (hw < 0 || hh < 0) throw new IllegalArgumentException("Invalid hitbox: " + hw + "x" + hh);
                    elems.add(new HitboxEl(Val.of(str(m, "sprite", hw > 0 && hh > 0 ? ("hit_" + hw + "x" + hh) : ""), 0, 0, false), hw, hh,
                        Val.of(str(m, "x", "0"), 1, 0, false), y, Val.of(str(m, "action", "noop"), 0, 0, false), c)); }
            }
        }
        Element[] elementArr = elems.toArray(Element[]::new);
        int rawRefresh = cfg.getInt("refresh-ticks", 0);
        int refresh = rawRefresh > 0 ? Math.max(5, rawRefresh) : 0;
        if (refresh == 0) {
            int minFrameTicks = Integer.MAX_VALUE;
            for (Element el : elementArr) {
                if (el instanceof SpriteEl s && s.animated()) minFrameTicks = Math.min(minFrameTicks, s.frameTicks());
                else if (el instanceof TextEl t && t.animated()) minFrameTicks = Math.min(minFrameTicks, t.frameTicks());
            }
            if (minFrameTicks != Integer.MAX_VALUE) refresh = Math.max(5, minFrameTicks);
        }
        String rawPermission = cfg.getString("permission", null);
        String permission = rawPermission == null || rawPermission.isBlank() ? null : rawPermission.trim();
        boolean commandOpenable = true;
        if (cfg.contains("command-openable")) commandOpenable = cfg.getBoolean("command-openable", true);
        else if (cfg.contains("public")) commandOpenable = cfg.getBoolean("public", true);
        return new YamlMenu(id.toLowerCase(Locale.ROOT), mw, mh, cfg.getBoolean("hide-footer", true), refresh,
            permission, commandOpenable, defaults, sprites, elementArr);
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
        for (InlineSprite sp : inlineSprites) if (!sp.id().isEmpty() && atlas.getOrNull(sp.id()) == null) atlas.registerStandalone(sp.id(), sp.cached());
        for (Element el : elements) {
            switch (el) {
                case SpriteEl s -> {
                    if (!s.y().dyn()) {
                        int y = s.y().intVal();
                        if (!s.frames().isEmpty()) {
                            for (String fid : s.frames()) atlas.bindSpriteY(fid, y);
                        } else if (!s.sprite().dyn()) {
                            atlas.bindSpriteY(s.sprite().raw(), y);
                        } else {
                            atlas.registerIconYs(y);
                        }
                    } else {
                        int y = Math.clamp(s.y().intVal(), 0, SpriteAtlas.MAX_CANVAS_HEIGHT - 1);
                        if (!s.frames().isEmpty()) {
                            for (String fid : s.frames()) atlas.bindSpriteY(fid, y);
                            atlas.registerIconYs(y);
                        } else {
                            atlas.registerIconYs(y);
                        }
                    }
                }
                case BarEl b -> { if (!b.y().dyn()) atlas.registerBars(b.y().intVal()); }
                case HitboxEl h -> {
                    int[] ys = h.y().dyn() ? new int[0] : new int[]{h.y().intVal()};
                    if (h.w() > 0 && h.h() > 0) atlas.registerHitbox(h.sprite().raw(), h.w(), h.h(), ys);
                    else if (ys.length > 0 && !h.sprite().dyn()) atlas.bindSpriteY(h.sprite().raw(), ys[0]);
                }
                case TextEl ignored -> {}
            }
        }
    }

    public PixelCanvas render(SpriteAtlas atlas, Map<String, Object> state) {
        PixelCanvas c = new PixelCanvas(atlas, width, height);
        long tick = state != null && state.get("tick") instanceof Number n ? n.longValue() : 0L;
        for (Element el : elements) {
            if (el.when() != null && !el.when().test(state)) continue;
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
                    SpriteAtlas.Sprite sp = atlas.getOrNull(spriteId);
                    if (sp != null) {
                        int tint = s.tintFrames().length > 0
                            ? DialogAnimations.cycleColor(s.tintFrames(), tick, s.frameTicks(), s.loop())
                            : s.tint().asCol(state);
                        c.drawSprite(sp, s.x().asInt(state), s.y().asInt(state), tint);
                    }
                }
                case BarEl b -> c.drawBar(b.x().asInt(state), b.y().asInt(state), b.value().asInt(state), b.totalInt(state), b.tint().asCol(state));
                case HitboxEl h -> { SpriteAtlas.Sprite sp = atlas.getOrNull(h.sprite().asStr(state)); if (sp != null) c.addHitbox(sp, h.x().asInt(state), h.y().asInt(state), h.action().asStr(state), null); }
                case TextEl t -> {
                    String txt = t.text().asStr(state);
                    if (txt.isEmpty()) continue;
                    boolean bold = t.bold().asBool(state);
                    if (t.maxW() > 0 && !t.micro()) txt = DialogFonts.truncate(txt, t.maxW(), bold);
                    int color = t.tintFrames().length > 0
                        ? DialogAnimations.cycleColor(t.tintFrames(), tick, t.frameTicks(), t.loop())
                        : t.color().asCol(state);
                    if (t.micro()) c.drawMicro(txt, t.x().asInt(state), t.y().asInt(state), color, t.shadow().asBool(state), t.align());
                    else c.drawText(txt, t.x().asInt(state), t.y().asInt(state), color, bold, t.shadow().asBool(state), t.align());
                }
            }
        }
        return c;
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
