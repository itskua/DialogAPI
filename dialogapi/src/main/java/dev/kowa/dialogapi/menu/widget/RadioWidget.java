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

/** Declarative accessible radio widget supporting both a single radio and grid-arranged radio groups. */
public final class RadioWidget implements Widget {

    private record Option(String id, YamlMenu.Val label, String colorSpec,
                          YamlMenu.Val tooltip) {}

    private final String key;
    private final boolean multi;
    private final int x, y, width;
    private final int itemHeight;
    private final int gap;
    private final int columns;
    private final List<Option> options;
    private final String accentSpec;
    private final YamlMenu.Val onChange;
    private final YamlMenu.Condition when;

    private RadioWidget(String key, boolean multi, int x, int y, int width, int itemHeight, int gap, int columns,
                        List<Option> options, String accentSpec, YamlMenu.Val onChange, YamlMenu.Condition when) {
        this.key = key;
        this.multi = multi;
        this.x = x;
        this.y = y;
        this.width = width;
        this.itemHeight = itemHeight;
        this.gap = gap;
        this.columns = columns;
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

    public static RadioWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("Radio widget configuration must not be null");
        String key = WidgetSupport.str(m, "key", null);
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Radio widget requires a non-blank 'key'");
        key = key.trim();

        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(1, WidgetSupport.num(m, "width", 140));
        String accentSpec = colorSpec(m, "color");

        YamlMenu.Val topTooltip = m.get("tooltip") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "tooltip", ""));

        Object rawOptions = m.get("options");
        boolean multi = rawOptions != null;
        int itemHeight;
        int gap;
        int columns;
        List<Option> options;

        if (multi) {
            if (!(rawOptions instanceof List<?> list) || list.isEmpty()) {
                throw new IllegalArgumentException("Radio widget '" + key + "' requires a non-empty 'options' list");
            }
            itemHeight = Math.max(12, WidgetSupport.num(m, "item-height", 16));
            gap = Math.max(0, WidgetSupport.num(m, "gap", 4));
            columns = Math.max(1, WidgetSupport.num(m, "columns", 1));
            options = new ArrayList<>(list.size());
            int index = 0;
            for (Object o : list) {
                if (o == null) throw new IllegalArgumentException("Radio option #" + index + " must not be null");
                String id;
                YamlMenu.Val optLabel;
                String optColorSpec = null;
                YamlMenu.Val tip = null;
                if (o instanceof Map<?, ?> om) {
                    id = WidgetSupport.str(om, "id", null);
                    if (id == null || id.isBlank()) {
                        throw new IllegalArgumentException("Radio option #" + index + " requires a non-blank 'id'");
                    }
                    id = id.trim();
                    Object labelRaw = om.get("label");
                    if (labelRaw == null) labelRaw = om.get("display");
                    optLabel = WidgetSupport.valStr(labelRaw == null ? id : String.valueOf(labelRaw));
                    optColorSpec = colorSpec(om, "color");
                    Object tipRaw = om.get("tooltip");
                    if (tipRaw != null && !String.valueOf(tipRaw).isBlank()) {
                        tip = WidgetSupport.valStr(String.valueOf(tipRaw));
                    } else if (m.get("tooltip") != null) {
                        tip = topTooltip;
                    }
                } else if (o instanceof String s) {
                    if (s.isBlank()) {
                        throw new IllegalArgumentException("Radio option #" + index + " id must not be blank");
                    }
                    id = s.trim();
                    optLabel = WidgetSupport.valStr(s);
                    if (m.get("tooltip") != null) tip = topTooltip;
                } else {
                    throw new IllegalArgumentException("Radio option must be a map or string: " + o);
                }
                options.add(new Option(id, optLabel, optColorSpec, tip));
                index++;
            }
        } else {
            String value = WidgetSupport.str(m, "value", null);
            if (value == null || value.isBlank()) {
                throw new IllegalArgumentException("Radio widget '" + key + "' requires a non-blank 'value' or 'options'");
            }
            value = value.trim();
            itemHeight = Math.max(12, WidgetSupport.num(m, "height", 16));
            gap = 0;
            columns = 1;
            Object labelRaw = m.get("label");
            YamlMenu.Val label = WidgetSupport.valStr(labelRaw == null ? value : String.valueOf(labelRaw));
            options = new ArrayList<>(1);
            options.add(new Option(value, label, null, topTooltip));
        }

        YamlMenu.Val onChange = m.get("on-change") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "on-change", ""));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));

        return new RadioWidget(key, multi, x, y, width, itemHeight, gap, columns, options,
            accentSpec, onChange, when);
    }

    @Override public YamlMenu.Condition when() { return when; }

    private int colBaseWidth() { return Math.max(0, (width - gap * (columns - 1)) / columns); }

    private int colX(int col) { return x + col * (colBaseWidth() + gap); }

    private int colWidth(int col) {
        if (col == columns - 1) return width - (columns - 1) * (colBaseWidth() + gap);
        return colBaseWidth();
    }

    private int itemX(int index) { return multi ? colX(index % columns) : x; }

    private int itemY(int index) { return y + (multi ? (index / columns) : 0) * (itemHeight + gap); }

    private int itemWidth(int index) { return multi ? colWidth(index % columns) : width; }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        for (int i = 0; i < options.size(); i++) {
            int iy = itemY(i);
            int iw = itemWidth(i);
            if (iw < 1) continue;
            int absBoxY = baseOffsetY + iy + (itemHeight - 12) / 2;
            WidgetSupport.registerThemedBox(atlas, 12, 12, absBoxY);
            WidgetSupport.registerHitbox(atlas, iw, itemHeight, baseOffsetY + iy);
            WidgetSupport.bindIconYs(atlas, absBoxY + 2);
        }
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

        for (int i = 0; i < options.size(); i++) {
            Option opt = options.get(i);
            int ix = itemX(i);
            int iy = itemY(i);
            int iw = itemWidth(i);
            if (iw < 1) continue;
            boolean selected = current != null && current.equalsIgnoreCase(opt.id());
            int optColor = opt.colorSpec() != null
                ? WidgetSupport.resolveColor(opt.colorSpec(), theme, accent) : accent;
            int boxY = iy + (itemHeight - 12) / 2;

            if (selected) {
                int fill = ThemePalette.blend(theme.recess(), optColor, theme.light() ? 0.16d : 0.22d);
                int sheen = ThemePalette.blend(theme.recess(), optColor, theme.light() ? 0.20d : 0.22d);
                WidgetSupport.drawThemedBox(root, target, atlas, ix, boxY, 12, 12, fill, optColor, sheen);
                WidgetSupport.drawIconIfBound(root, target, atlas, "ico_dot", ix + 2, boxY + 2, optColor);
            } else {
                WidgetSupport.drawThemedBox(root, target, atlas, ix, boxY, 12, 12,
                    theme.recess(), theme.borderStrong(), theme.surfaceAlt());
            }

            String labelText = DialogFonts.truncate(
                WidgetSupport.resolveText(opt.label(), state, player), Math.max(0, iw - 18), false);
            int textY = iy + (itemHeight - 8) / 2;
            if (!labelText.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
                target.drawText(labelText, ix + 17, textY,
                    selected ? theme.text() : theme.textSecondary(),
                    false, shadow, PixelCanvas.Align.LEFT);
            }

            String action = WidgetSupport.combineActions("set_state:" + key + "=" + opt.id(), resolvedOnChange);
            Component tip = WidgetSupport.resolveTooltip(opt.tooltip(), state, player);
            WidgetSupport.addHitbox(root, target, atlas, ix, iy, iw, itemHeight, action, tip);
        }
    }
}
