package dev.kowa.dialogapi.menu;

import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.animation.DialogAnimations.LoopMode;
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
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;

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
    public sealed interface Element permits SpriteEl, TextEl, BarEl, HitboxEl, PlayerHeadEl, AtlasSpriteEl { Condition when(); }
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
    public record HitboxEl(Val sprite, int w, int h, Val x, Val y, Val action, Condition when, Val tooltip) implements Element {
        public HitboxEl(Val sprite, int w, int h, Val x, Val y, Val action, Condition when) {
            this(sprite, w, h, x, y, action, when, null);
        }
    }
    public record PlayerHeadEl(Val player, Val uuid, Val hat, Val x, Val y, Condition when) implements Element {}
    public record AtlasSpriteEl(Val atlas, Val sprite, Val x, Val y, Condition when) implements Element {}

    private interface InputDef {
        Condition when();
        DialogInputSpec build(Map<String, Object> state);
    }

    private record TextInputDef(String key, Val label, int width, Val initial, int maxLength,
                                boolean labelVisible, Integer multilineMaxLines, Integer multilineHeight,
                                Condition when) implements InputDef {
        @Override public DialogInputSpec build(Map<String, Object> state) {
            return new DialogInputSpec.TextInput(key, componentOf(label, state), width, initial.asStr(state),
                maxLength, labelVisible, multilineMaxLines, multilineHeight);
        }
    }

    private record RangeInputDef(String key, Val label, int width, float start, float end, Float step,
                                 Val initial, String labelFormat, Condition when) implements InputDef {
        @Override public DialogInputSpec build(Map<String, Object> state) {
            Float resolvedInitial = initial == null ? null : parseNullableFloat(initial.asStr(state));
            return new DialogInputSpec.NumberRangeInput(key, componentOf(label, state), width, start, end,
                step, resolvedInitial, labelFormat);
        }
    }

    private record BoolInputDef(String key, Val label, Val initial, String onTrue, String onFalse,
                                Condition when) implements InputDef {
        @Override public DialogInputSpec build(Map<String, Object> state) {
            return new DialogInputSpec.BooleanInput(key, componentOf(label, state), initial.asBool(state),
                onTrue, onFalse);
        }
    }

    private record OptionDef(String id, Val display, boolean initial) {}

    private record SelectInputDef(String key, Val label, int width, boolean labelVisible,
                                  List<OptionDef> options, Condition when) implements InputDef {
        @Override public DialogInputSpec build(Map<String, Object> state) {
            List<DialogInputSpec.SingleOptionInput.OptionEntry> entries = new ArrayList<>(options.size());
            for (OptionDef option : options) {
                Component display = parseMultilineComponent(option.display().asStr(state));
                entries.add(new DialogInputSpec.SingleOptionInput.OptionEntry(option.id(), display, option.initial()));
            }
            return new DialogInputSpec.SingleOptionInput(key, componentOf(label, state), width, labelVisible, entries);
        }
    }

    private record ItemBodyDef(Material material, int amount, Val name, List<Val> lore, Val description,
                               int descriptionWidth, boolean showTooltip, boolean showDecorations,
                               int width, int height, Condition when) {
        ItemBodySpec build(Map<String, Object> state) {
            ItemStack item = createItemStack(material, amount);
            if (name != null || lore != null) applyItemMeta(item, name, lore, state);
            Component desc = description == null ? null : parseMultilineComponent(description.asStr(state));
            return new ItemBodySpec(item, desc, descriptionWidth, showDecorations, showTooltip, width, height);
        }
    }

    private record ButtonDef(Val label, int width, Val action, Val tooltip, Condition when) {
        DialogButtonSpec build(Map<String, Object> state) {
            Component tip = tooltip == null ? null : parseMultilineComponent(tooltip.asStr(state));
            return new DialogButtonSpec(componentOf(label, state), tip, width, resolveAction(action, state));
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
            }
        }
        Element[] elementArr = elems.toArray(Element[]::new);
        List<InputDef> inputDefs = List.copyOf(parseInputDefs(cfg));
        List<ItemBodyDef> itemDefs = List.copyOf(parseItemDefs(cfg));
        List<ButtonDef> buttonDefs = List.copyOf(parseButtonDefs(cfg));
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
            permission, commandOpenable, defaults, sprites, elementArr, inputDefs, itemDefs, buttonDefs);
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

    private static Component componentOf(Val val, Map<String, Object> state) {
        if (val == null) return Component.empty();
        Component parsed = parseMultilineComponent(val.asStr(state));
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

    private static void applyItemMeta(ItemStack item, Val name, List<Val> lore, Map<String, Object> state) {
        try { if (Bukkit.getServer() == null) return; } catch (Throwable ignored) { return; }
        try {
            ItemMeta meta = item.getItemMeta();
            if (meta == null) return;
            boolean changed = false;
            if (name != null) {
                Component displayName = parseMultilineComponent(name.asStr(state));
                if (displayName != null) { meta.displayName(displayName); changed = true; }
            }
            if (lore != null) {
                List<Component> lines = new ArrayList<>(lore.size());
                for (Val lineVal : lore) {
                    Component line = parseMultilineComponent(lineVal.asStr(state));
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
                case PlayerHeadEl ignored -> {}
                case AtlasSpriteEl ignored -> {}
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
                case HitboxEl h -> {
                    SpriteAtlas.Sprite sp = atlas.getOrNull(h.sprite().asStr(state));
                    if (sp != null) {
                        int hx = h.x().asInt(state), hy = h.y().asInt(state);
                        String actionStr = resolveAction(h.action(), state);
                        Component tooltip = h.tooltip() == null ? null : parseMultilineComponent(h.tooltip().asStr(state));
                        if (actionStr.length() >= 9 && actionStr.regionMatches(true, 0, "open_url:", 0, 9)) {
                            c.addUrlHitbox(sp, hx, hy, actionStr.substring(9), tooltip);
                        } else if (actionStr.length() >= 5 && actionStr.regionMatches(true, 0, "copy:", 0, 5)) {
                            c.addCopyHitbox(sp, hx, hy, actionStr.substring(5), tooltip);
                        } else if (actionStr.length() >= 8 && actionStr.regionMatches(true, 0, "suggest:", 0, 8)) {
                            c.addSuggestHitbox(sp, hx, hy, actionStr.substring(8), tooltip);
                        } else {
                            c.addHitbox(sp, hx, hy, actionStr, tooltip);
                        }
                    }
                }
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
                case PlayerHeadEl ph -> {
                    int rx = ph.x().asInt(state), ry = ph.y().asInt(state);
                    boolean hat = ph.hat().asBool(state);
                    String rawUuid = ph.uuid().asStr(state).trim();
                    if (!rawUuid.isEmpty()) {
                        try {
                            UUID parsed = UUID.fromString(rawUuid);
                            c.drawPlayerHead(parsed, rx, ry, hat);
                            continue;
                        } catch (IllegalArgumentException ignored) {}
                    }
                    String playerName = ph.player().asStr(state).trim();
                    if (!playerName.isEmpty()) c.drawPlayerHead(playerName, rx, ry, hat);
                }
                case AtlasSpriteEl as -> {
                    String spriteStr = as.sprite().asStr(state).trim();
                    if (spriteStr.isEmpty()) continue;
                    Key spriteKey = Key.key(spriteStr);
                    String atlasStr = as.atlas().asStr(state).trim();
                    int ax = as.x().asInt(state), ay = as.y().asInt(state);
                    if (!atlasStr.isEmpty()) c.drawAtlasSprite(Key.key(atlasStr), spriteKey, ax, ay);
                    else c.drawAtlasSprite(spriteKey, ax, ay);
                }
            }
        }
        for (InputDef def : inputDefs) {
            if (def.when() != null && !def.when().test(state)) continue;
            c.addInput(def.build(state));
        }
        for (ItemBodyDef def : itemDefs) {
            if (def.when() != null && !def.when().test(state)) continue;
            c.addItemBody(def.build(state));
        }
        for (ButtonDef def : buttonDefs) {
            if (def.when() != null && !def.when().test(state)) continue;
            c.addSubmitButton(def.build(state));
        }
        return c;
    }

    private static String resolveAction(Val action, Map<String, Object> st) {
        if (action == null) return "";
        if (!action.dyn()) return action.raw();
        return resolvePreservingInputs(action.raw(), st);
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
