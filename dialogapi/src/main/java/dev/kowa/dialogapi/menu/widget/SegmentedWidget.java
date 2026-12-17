package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Declarative segmented single-choice pill bar with pixel-exact segment widths. */
public final class SegmentedWidget implements Widget {

    private record Option(String id, YamlMenu.Val label, String colorSpec,
                          YamlMenu.Val tooltip) {}

    private final String key;
    private final int x, y, width, height, gap;
    private final List<Option> options;
    private final String accentSpec;
    private final YamlMenu.Val onChange;
    private final YamlMenu.Condition when;

    private SegmentedWidget(String key, int x, int y, int width, int height, int gap, List<Option> options,
                            String accentSpec, YamlMenu.Val onChange, YamlMenu.Condition when) {
        this.key = key;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.gap = gap;
        this.options = List.copyOf(options);
        this.accentSpec = accentSpec;
        this.onChange = onChange;
        this.when = when;
    }

    private static String colorSpec(Map<?, ?> m, String key) {
        Object v = m.get(key);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    public static SegmentedWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("Segmented widget configuration must not be null");
        String key = WidgetSupport.str(m, "key", null);
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Segmented widget requires a non-blank 'key'");
        key = key.trim();

        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(1, WidgetSupport.num(m, "width", 180));
        int height = Math.max(16, WidgetSupport.num(m, "height", 20));
        int gap = Math.max(0, WidgetSupport.num(m, "gap", 3));
        String accentSpec = colorSpec(m, "accent");

        Object rawOptions = m.get("options");
        if (!(rawOptions instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("Segmented widget '" + key + "' requires a non-empty 'options' list");
        }
        List<Option> options = new ArrayList<>(list.size());
        int index = 0;
        for (Object o : list) {
            if (o == null) throw new IllegalArgumentException("Segmented option #" + index + " must not be null");
            String id;
            YamlMenu.Val optLabel;
            String optColorSpec = null;
            YamlMenu.Val tip = null;
            if (o instanceof Map<?, ?> om) {
                id = WidgetSupport.str(om, "id", null);
                if (id == null || id.isBlank()) {
                    throw new IllegalArgumentException("Segmented option #" + index + " requires a non-blank 'id'");
                }
                id = id.trim();
                Object labelRaw = om.get("label");
                if (labelRaw == null) labelRaw = om.get("display");
                optLabel = WidgetSupport.valStr(labelRaw == null ? id : String.valueOf(labelRaw));
                optColorSpec = colorSpec(om, "color");
                Object tipRaw = om.get("tooltip");
                if (tipRaw != null && !String.valueOf(tipRaw).isBlank()) {
                    tip = WidgetSupport.valStr(String.valueOf(tipRaw));
                }
            } else if (o instanceof String s) {
                if (s.isBlank()) {
                    throw new IllegalArgumentException("Segmented option #" + index + " id must not be blank");
                }
                id = s.trim();
                optLabel = WidgetSupport.valStr(s);
            } else {
                throw new IllegalArgumentException("Segmented option must be a map or string: " + o);
            }
            options.add(new Option(id, optLabel, optColorSpec, tip));
            index++;
        }

        YamlMenu.Val onChange = m.get("on-change") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "on-change", ""));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));

        return new SegmentedWidget(key, x, y, width, height, gap, options, accentSpec, onChange, when);
    }

    @Override public YamlMenu.Condition when() { return when; }

    private int segBaseWidth() {
        int n = options.size();
        return Math.max(0, (width - gap * (n - 1)) / n);
    }

    private int segX(int i) { return x + i * (segBaseWidth() + gap); }

    private int segWidth(int i) {
        int n = options.size();
        if (i == n - 1) return width - (n - 1) * (segBaseWidth() + gap);
        return segBaseWidth();
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absY = baseOffsetY + y;
        for (int i = 0; i < options.size(); i++) {
            int w = segWidth(i);
            if (w < 1) continue;
            WidgetSupport.registerThemedBox(atlas, w, height, absY);
            WidgetSupport.registerHitbox(atlas, w, height, absY);
        }
        WidgetSupport.bindIconYs(atlas, absY + (height - 8) / 2);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        String current = null;
        if (state != null) {
            Object rawCurrent = state.get(key);
            if (rawCurrent != null) current = String.valueOf(rawCurrent);
        }
        int accent = accentSpec != null
            ? WidgetSupport.resolveColor(accentSpec, theme, theme.primary()) : theme.primary();
        boolean shadow = theme.textShadow();
        String resolvedOnChange = WidgetSupport.resolveText(onChange, state, player);
        int textY = y + (height - 8) / 2;

        for (int i = 0; i < options.size(); i++) {
            int w = segWidth(i);
            if (w < 1) continue;
            int sx = segX(i);
            Option opt = options.get(i);
            boolean active = current != null && current.equalsIgnoreCase(opt.id());
            boolean hasColor = opt.colorSpec() != null;
            int optColor = hasColor
                ? WidgetSupport.resolveColor(opt.colorSpec(), theme, accent) : accent;
            String labelText = WidgetSupport.resolveText(opt.label(), state, player);

            if (active) {
                int activeFill = ThemePalette.blend(theme.recess(), optColor, theme.light() ? 0.16d : 0.22d);
                int activeSheen = ThemePalette.blend(theme.recess(), optColor, theme.light() ? 0.20d : 0.22d);
                WidgetSupport.drawThemedBox(root, target, atlas, sx, y, w, height,
                    activeFill, optColor, activeSheen);
                int maxW;
                int centerX;
                if (w >= 24) {
                    WidgetSupport.drawIconIfBound(root, target, atlas, "ico_chev_right", sx + 4, textY, optColor);
                    int areaX = sx + 14;
                    int areaW = Math.max(0, w - 18);
                    maxW = areaW;
                    centerX = areaX + areaW / 2;
                } else {
                    maxW = Math.max(0, w - 6);
                    centerX = sx + w / 2;
                }
                String shown = DialogFonts.truncate(labelText, maxW, true);
                if (!shown.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
                    target.drawText(shown, centerX, textY,
                        hasColor ? optColor : theme.text(),
                        true, shadow, PixelCanvas.Align.CENTER);
                }
            } else {
                WidgetSupport.drawThemedBox(root, target, atlas, sx, y, w, height,
                    theme.recess(), theme.border(), theme.surfaceAlt());
                String shown = DialogFonts.truncate(labelText, Math.max(0, w - 6), false);
                if (!shown.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
                    target.drawText(shown, sx + w / 2, textY, theme.textSecondary(),
                        false, shadow, PixelCanvas.Align.CENTER);
                }
            }

            String action = WidgetSupport.combineActions("set_state:" + key + "=" + opt.id(), resolvedOnChange);
            Component tip = WidgetSupport.resolveTooltip(opt.tooltip(), state, player);
            WidgetSupport.addHitbox(root, target, atlas, sx, y, w, height, action, tip);
        }
    }
}
