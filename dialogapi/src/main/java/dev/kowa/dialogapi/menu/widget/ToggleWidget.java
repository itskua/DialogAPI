package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.Map;

/** Declarative ON/OFF pill toggle widget with interactive knob indicator and row hitbox. */
public final class ToggleWidget implements Widget {

    private final String key;
    private final YamlMenu.Val label;
    private final boolean hasLabel;
    private final int x, y, width, height;
    private final YamlMenu.Val onLabel;
    private final YamlMenu.Val offLabel;
    private final int onColor;
    private final int offColor;
    private final YamlMenu.Val onChange;
    private final YamlMenu.Val tooltip;
    private final YamlMenu.Condition when;

    private ToggleWidget(String key, YamlMenu.Val label, boolean hasLabel, int x, int y, int width, int height,
                         YamlMenu.Val onLabel, YamlMenu.Val offLabel, int onColor, int offColor,
                         YamlMenu.Val onChange, YamlMenu.Val tooltip, YamlMenu.Condition when) {
        this.key = key;
        this.label = label;
        this.hasLabel = hasLabel;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.onLabel = onLabel;
        this.offLabel = offLabel;
        this.onColor = onColor;
        this.offColor = offColor;
        this.onChange = onChange;
        this.tooltip = tooltip;
        this.when = when;
    }

    public static ToggleWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("Toggle widget configuration must not be null");
        String key = WidgetSupport.str(m, "key", null);
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Toggle widget requires a non-blank 'key'");
        key = key.trim();

        Object labelRaw = m.get("label");
        boolean hasLabel = labelRaw != null && !String.valueOf(labelRaw).isBlank();
        YamlMenu.Val label = labelRaw == null ? null : WidgetSupport.valStr(String.valueOf(labelRaw));

        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(32, WidgetSupport.num(m, "width", 128));
        int height = Math.max(14, WidgetSupport.num(m, "height", 18));

        String onRaw = WidgetSupport.str(m, "on-label", "ON");
        if (onRaw == null || onRaw.isBlank()) onRaw = "ON";
        String offRaw = WidgetSupport.str(m, "off-label", "OFF");
        if (offRaw == null || offRaw.isBlank()) offRaw = "OFF";
        YamlMenu.Val onLabel = WidgetSupport.valStr(onRaw);
        YamlMenu.Val offLabel = WidgetSupport.valStr(offRaw);

        int onColor = WidgetSupport.color(m, "on-color", DialogTheme.ACCENT_GREEN);
        int offColor = WidgetSupport.color(m, "off-color", DialogTheme.TEXT_DIM);

        YamlMenu.Val onChange = m.get("on-change") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "on-change", ""));
        YamlMenu.Val tooltip = m.get("tooltip") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "tooltip", ""));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));

        return new ToggleWidget(key, label, hasLabel, x, y, width, height, onLabel, offLabel,
            onColor, offColor, onChange, tooltip, when);
    }

    @Override public YamlMenu.Condition when() { return when; }

    private int pillWidth() { return Math.min(44, Math.max(32, width)); }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absY = baseOffsetY + y;
        int pillW = pillWidth();
        WidgetSupport.registerRoundedBox(atlas, pillW, height, 0x132A1E, onColor, 0x1A3A2A, absY);
        WidgetSupport.registerRoundedBox(atlas, pillW, height, DialogTheme.SURFACE_RECESS,
            DialogTheme.BORDER_STRONG, DialogTheme.SURFACE_ALT, absY);
        WidgetSupport.registerHitbox(atlas, width, height, absY);
        WidgetSupport.bindIconYs(atlas, absY + (height - 8) / 2);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        boolean on = state != null && WidgetSupport.isTruthy(state.get(key));
        int pillW = pillWidth();
        int pillX = x + width - pillW;
        int centerY = y + (height - 8) / 2;

        if (hasLabel) {
            String labelText = DialogFonts.truncateMicro(
                WidgetSupport.resolveText(label, state, player), Math.max(0, width - pillW - 8));
            if (!labelText.isEmpty() && WidgetSupport.yInBounds(root, target, centerY)) {
                target.drawMicro(labelText, x, centerY,
                    on ? DialogTheme.TEXT_PRIMARY : DialogTheme.TEXT_SECONDARY, true, PixelCanvas.Align.LEFT);
            }
        }

        if (on) {
            WidgetSupport.drawRoundedBox(root, target, atlas, pillX, y, pillW, height, 0x132A1E, onColor);
            WidgetSupport.drawIconIfBound(root, target, atlas, "ico_dot", pillX + pillW - 12, centerY, onColor);
            String text = DialogFonts.truncateMicro(
                WidgetSupport.resolveText(onLabel, state, player), Math.max(0, pillW - 22));
            if (!text.isEmpty() && WidgetSupport.yInBounds(root, target, centerY)) {
                target.drawMicro(text, pillX + 5, centerY, onColor, true, PixelCanvas.Align.LEFT);
            }
        } else {
            WidgetSupport.drawRoundedBox(root, target, atlas, pillX, y, pillW, height,
                DialogTheme.SURFACE_RECESS, DialogTheme.BORDER_STRONG);
            WidgetSupport.drawIconIfBound(root, target, atlas, "ico_dot", pillX + 4, centerY, offColor);
            String text = DialogFonts.truncateMicro(
                WidgetSupport.resolveText(offLabel, state, player), Math.max(0, pillW - 22));
            if (!text.isEmpty() && WidgetSupport.yInBounds(root, target, centerY)) {
                target.drawMicro(text, pillX + pillW - 5, centerY, DialogTheme.TEXT_MUTED,
                    true, PixelCanvas.Align.RIGHT);
            }
        }

        String action = WidgetSupport.combineActions("toggle_state:" + key,
            WidgetSupport.resolveText(onChange, state, player));
        Component tip = WidgetSupport.resolveTooltip(tooltip, state, player);
        WidgetSupport.addHitbox(root, target, atlas, x, y, width, height, action, tip);
    }
}
