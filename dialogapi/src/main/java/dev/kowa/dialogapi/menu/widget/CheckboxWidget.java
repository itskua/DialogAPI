package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.DialogTheme;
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
    private final int color;
    private final YamlMenu.Val onChange;
    private final YamlMenu.Val tooltip;
    private final YamlMenu.Condition when;

    private CheckboxWidget(String key, YamlMenu.Val label, int x, int y, int width, int height,
                           int color, YamlMenu.Val onChange, YamlMenu.Val tooltip, YamlMenu.Condition when) {
        this.key = key;
        this.label = label;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.color = color;
        this.onChange = onChange;
        this.tooltip = tooltip;
        this.when = when;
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
        int color = WidgetSupport.color(m, "color", DialogTheme.ACCENT_CYAN);

        YamlMenu.Val onChange = m.get("on-change") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "on-change", ""));
        YamlMenu.Val tooltip = m.get("tooltip") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "tooltip", ""));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));

        return new CheckboxWidget(key, label, x, y, width, height, color, onChange, tooltip, when);
    }

    @Override public YamlMenu.Condition when() { return when; }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absBoxY = baseOffsetY + y + (height - 12) / 2;
        WidgetSupport.registerRoundedBox(atlas, 12, 12, 0x132838, color, 0x1B364C, absBoxY);
        WidgetSupport.registerRoundedBox(atlas, 12, 12, DialogTheme.SURFACE_RECESS,
            DialogTheme.BORDER_STRONG, DialogTheme.SURFACE_ALT, absBoxY);
        WidgetSupport.registerHitbox(atlas, width, height, baseOffsetY + y);
        WidgetSupport.bindIconYs(atlas, absBoxY + 2);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        boolean checked = state != null && WidgetSupport.isTruthy(state.get(key));
        int boxY = y + (height - 12) / 2;

        if (checked) {
            WidgetSupport.drawRoundedBox(root, target, atlas, x, boxY, 12, 12, 0x132838, color);
            WidgetSupport.drawIconIfBound(root, target, atlas, "ico_check", x + 2, boxY + 2, color);
        } else {
            WidgetSupport.drawRoundedBox(root, target, atlas, x, boxY, 12, 12,
                DialogTheme.SURFACE_RECESS, DialogTheme.BORDER_STRONG);
        }

        if (label != null) {
            String labelText = DialogFonts.truncate(
                WidgetSupport.resolveText(label, state, player), Math.max(0, width - 18), false);
            int textY = y + (height - 8) / 2;
            if (!labelText.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
                target.drawText(labelText, x + 17, textY,
                    checked ? DialogTheme.TEXT_PRIMARY : DialogTheme.TEXT_SECONDARY,
                    false, true, PixelCanvas.Align.LEFT);
            }
        }

        String action = WidgetSupport.combineActions("toggle_state:" + key,
            WidgetSupport.resolveText(onChange, state, player));
        Component tip = WidgetSupport.resolveTooltip(tooltip, state, player);
        WidgetSupport.addHitbox(root, target, atlas, x, y, width, height, action, tip);
    }
}
