package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.Map;

/** Declarative accessible checkbox widget with a high-contrast 12x12 sprite box and toggle hitbox. */
public final class CheckboxWidget implements Widget {

    private final String key;
    private final YamlMenu.Val label;
    private final int x, y, width, height;
    private final String colorSpec;
    private final YamlMenu.Val onChange;
    private final YamlMenu.Val tooltip;
    private final YamlMenu.Condition when;

    private CheckboxWidget(String key, YamlMenu.Val label, int x, int y, int width, int height,
                           String colorSpec, YamlMenu.Val onChange, YamlMenu.Val tooltip, YamlMenu.Condition when) {
        this.key = key;
        this.label = label;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.colorSpec = colorSpec;
        this.onChange = onChange;
        this.tooltip = tooltip;
        this.when = when;
    }

    private static String colorSpec(Map<?, ?> m, String key) {
        Object v = m.get(key);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    public static CheckboxWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("Checkbox widget configuration must not be null");
        String key = WidgetSupport.str(m, "key", null);
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Checkbox widget requires a non-blank 'key'");
        key = key.trim();

        Object labelRaw = m.get("label");
        YamlMenu.Val label = labelRaw == null ? null : WidgetSupport.valStr(String.valueOf(labelRaw));

        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(1, WidgetSupport.num(m, "width", 140));
        int height = Math.max(12, WidgetSupport.num(m, "height", 16));
        String colorSpecRaw = colorSpec(m, "color");

        YamlMenu.Val onChange = m.get("on-change") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "on-change", ""));
        YamlMenu.Val tooltip = m.get("tooltip") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "tooltip", ""));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));

        return new CheckboxWidget(key, label, x, y, width, height, colorSpecRaw, onChange, tooltip, when);
    }

    @Override public YamlMenu.Condition when() { return when; }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absBoxY = baseOffsetY + y + (height - 12) / 2;
        WidgetSupport.registerThemedBox(atlas, 12, 12, absBoxY);
        WidgetSupport.registerHitbox(atlas, width, height, baseOffsetY + y);
        WidgetSupport.bindIconYs(atlas, absBoxY + 2);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        boolean checked = state != null && WidgetSupport.isTruthy(state.get(key));
        boolean shadow = theme.textShadow();
        int color = colorSpec != null
            ? WidgetSupport.resolveColor(colorSpec, theme, theme.primary()) : theme.primary();
        int boxY = y + (height - 12) / 2;

        if (checked) {
            int fill = ThemePalette.blend(theme.recess(), color, theme.light() ? 0.16d : 0.22d);
            int sheen = ThemePalette.blend(theme.recess(), color, theme.light() ? 0.20d : 0.22d);
            WidgetSupport.drawThemedBox(root, target, atlas, x, boxY, 12, 12, fill, color, sheen);
            WidgetSupport.drawIconIfBound(root, target, atlas, "ico_check", x + 2, boxY + 2, color);
        } else {
            WidgetSupport.drawThemedBox(root, target, atlas, x, boxY, 12, 12,
                theme.recess(), theme.borderStrong(), theme.surfaceAlt());
        }

        if (label != null) {
            String labelText = DialogFonts.truncate(
                WidgetSupport.resolveText(label, state, player), Math.max(0, width - 18), false);
            int textY = y + (height - 8) / 2;
            if (!labelText.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
                target.drawText(labelText, x + 17, textY,
                    checked ? theme.text() : theme.textSecondary(),
                    false, shadow, PixelCanvas.Align.LEFT);
            }
        }

        String action = WidgetSupport.combineActions("toggle_state:" + key,
            WidgetSupport.resolveText(onChange, state, player));
        Component tip = WidgetSupport.resolveTooltip(tooltip, state, player);
        WidgetSupport.addHitbox(root, target, atlas, x, y, width, height, action, tip);
    }
}
