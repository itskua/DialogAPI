package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.ThemePalette;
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
    private final String onColorSpec;
    private final String offColorSpec;
    private final YamlMenu.Val onChange;
    private final YamlMenu.Val tooltip;
    private final YamlMenu.Condition when;

    private ToggleWidget(String key, YamlMenu.Val label, boolean hasLabel, int x, int y, int width, int height,
                         YamlMenu.Val onLabel, YamlMenu.Val offLabel, String onColorSpec, String offColorSpec,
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
        this.onColorSpec = onColorSpec;
        this.offColorSpec = offColorSpec;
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

        String onColorSpec = colorSpec(m, "on-color");
        String offColorSpec = colorSpec(m, "off-color");

        YamlMenu.Val onChange = m.get("on-change") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "on-change", ""));
        YamlMenu.Val tooltip = m.get("tooltip") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "tooltip", ""));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));

        return new ToggleWidget(key, label, hasLabel, x, y, width, height, onLabel, offLabel,
            onColorSpec, offColorSpec, onChange, tooltip, when);
    }

    @Override public YamlMenu.Condition when() { return when; }

    private int pillWidth() { return Math.min(44, Math.max(32, width)); }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absY = baseOffsetY + y;
        int pillW = pillWidth();
        WidgetSupport.registerThemedBox(atlas, pillW, height, absY);
        WidgetSupport.registerHitbox(atlas, width, height, absY);
        WidgetSupport.bindIconYs(atlas, absY + (height - 8) / 2);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        boolean on = state != null && WidgetSupport.isTruthy(state.get(key));
        boolean shadow = theme.textShadow();
        int onColor = onColorSpec != null
            ? WidgetSupport.resolveColor(onColorSpec, theme, theme.success()) : theme.success();
        int offColor = offColorSpec != null
            ? WidgetSupport.resolveColor(offColorSpec, theme, theme.textDim()) : theme.textDim();
        int pillW = pillWidth();
        int pillX = x + width - pillW;
        int centerY = y + (height - 8) / 2;

        if (hasLabel) {
            String labelText = DialogFonts.truncateMicro(
                WidgetSupport.resolveText(label, state, player), Math.max(0, width - pillW - 8));
            if (!labelText.isEmpty() && WidgetSupport.yInBounds(root, target, centerY)) {
                target.drawMicro(labelText, x, centerY,
                    on ? theme.text() : theme.textSecondary(), shadow, PixelCanvas.Align.LEFT);
            }
        }

        if (on) {
            WidgetSupport.drawThemedBox(root, target, atlas, pillX, y, pillW, height,
                onColor, onColor, onColor);
            WidgetSupport.drawIconIfBound(root, target, atlas, "ico_dot", pillX + pillW - 12, centerY, theme.onAccent());
            String text = DialogFonts.truncateMicro(
                WidgetSupport.resolveText(onLabel, state, player), Math.max(0, pillW - 22));
            if (!text.isEmpty() && WidgetSupport.yInBounds(root, target, centerY)) {
                target.drawMicro(text, pillX + 5, centerY, theme.onAccent(), false, PixelCanvas.Align.LEFT);
            }
        } else {
            WidgetSupport.drawThemedBox(root, target, atlas, pillX, y, pillW, height,
                theme.recess(), theme.borderStrong(), theme.surfaceAlt());
            WidgetSupport.drawIconIfBound(root, target, atlas, "ico_dot", pillX + 4, centerY, offColor);
            String text = DialogFonts.truncateMicro(
                WidgetSupport.resolveText(offLabel, state, player), Math.max(0, pillW - 22));
            if (!text.isEmpty() && WidgetSupport.yInBounds(root, target, centerY)) {
                target.drawMicro(text, pillX + pillW - 5, centerY, theme.textMuted(),
                    shadow, PixelCanvas.Align.RIGHT);
            }
        }

        String action = WidgetSupport.combineActions("toggle_state:" + key,
            WidgetSupport.resolveText(onChange, state, player));
        Component tip = WidgetSupport.resolveTooltip(tooltip, state, player);
        WidgetSupport.addHitbox(root, target, atlas, x, y, width, height, action, tip);
    }
}
