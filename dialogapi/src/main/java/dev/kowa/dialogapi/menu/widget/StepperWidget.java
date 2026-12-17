package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import org.bukkit.entity.Player;

import java.util.Map;

/** Declarative numeric stepper widget with [-] / value / [+] controls and clamped bounds. */
public final class StepperWidget implements Widget {

    private final String key;
    private final boolean hasLabel;
    private final YamlMenu.Val label;
    private final int x, y, width, height;
    private final double min, max, step;
    private final boolean integerMode;
    private final YamlMenu.Val suffix;
    private final YamlMenu.Val onChange;
    private final String accentSpec;
    private final YamlMenu.Condition when;

    private StepperWidget(String key, boolean hasLabel, YamlMenu.Val label, int x, int y, int width, int height,
                          double min, double max, double step, boolean integerMode, YamlMenu.Val suffix,
                          YamlMenu.Val onChange, String accentSpec, YamlMenu.Condition when) {
        this.key = key;
        this.hasLabel = hasLabel;
        this.label = label;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.min = min;
        this.max = max;
        this.step = step;
        this.integerMode = integerMode;
        this.suffix = suffix;
        this.onChange = onChange;
        this.accentSpec = accentSpec;
        this.when = when;
    }

    private static String colorSpec(Map<?, ?> m, String key) {
        Object v = m.get(key);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private static boolean isWhole(double v) {
        return Double.isFinite(v) && Math.abs(v - Math.rint(v)) < 1e-9 && Math.abs(v) < 9.0e15;
    }

    public static StepperWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("Stepper widget configuration must not be null");
        String key = WidgetSupport.str(m, "key", null);
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Stepper widget requires a non-blank 'key'");
        key = key.trim();

        Object labelRaw = m.get("label");
        boolean hasLabel = labelRaw != null && !String.valueOf(labelRaw).isBlank();
        YamlMenu.Val label = labelRaw == null ? null : WidgetSupport.valStr(String.valueOf(labelRaw));

        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(1, WidgetSupport.num(m, "width", 120));
        int height = Math.max(16, WidgetSupport.num(m, "height", 20));

        double min = WidgetSupport.dbl(m, "min", 0.0d);
        double max = WidgetSupport.dbl(m, "max", 100.0d);
        if (min > max) {
            throw new IllegalArgumentException("Stepper widget '" + key + "' min must be <= max: " + min + " > " + max);
        }
        double step = WidgetSupport.dbl(m, "step", 1.0d);
        if (!Double.isFinite(step) || step <= 0.0d) {
            throw new IllegalArgumentException("Stepper widget '" + key + "' step must be > 0: " + step);
        }
        boolean integerMode = isWhole(min) && isWhole(max) && isWhole(step);

        YamlMenu.Val suffix = WidgetSupport.valStr(WidgetSupport.str(m, "suffix", ""));
        YamlMenu.Val onChange = m.get("on-change") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "on-change", ""));
        String accentSpec = colorSpec(m, "accent");
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));

        return new StepperWidget(key, hasLabel, label, x, y, width, height, min, max, step,
            integerMode, suffix, onChange, accentSpec, when);
    }

    @Override public YamlMenu.Condition when() { return when; }

    private boolean inlineLabel() { return hasLabel && width >= 110; }

    private int ctrlWidth() { return inlineLabel() ? Math.min(width, Math.max(76, width / 2)) : width; }

    private int ctrlX() { return inlineLabel() ? x + width - ctrlWidth() : x; }

    private int btnW() { return Math.min(20, Math.max(16, height)); }

    private int valueW() { return ctrlWidth() - btnW() * 2 - 4; }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absY = baseOffsetY + y;
        int btnW = btnW();
        int valueW = valueW();
        WidgetSupport.registerThemedBox(atlas, btnW, height, absY);
        WidgetSupport.registerHitbox(atlas, btnW, height, absY);
        if (valueW >= 1) {
            WidgetSupport.registerThemedBox(atlas, valueW, height, absY);
        }
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        int accent = accentSpec != null
            ? WidgetSupport.resolveColor(accentSpec, theme, theme.primary()) : theme.primary();
        boolean shadow = theme.textShadow();
        double current = Math.clamp(WidgetSupport.stateDouble(state, key, min), min, max);
        boolean atMin = current <= min + 1e-9;
        boolean atMax = current >= max - 1e-9;

        int ctrlX = ctrlX();
        int btnW = btnW();
        int valueW = valueW();
        int valueX = ctrlX + btnW + 2;
        int rightX = ctrlX + ctrlWidth() - btnW;
        int textY = y + (height - 8) / 2;

        if (inlineLabel()) {
            int labelW = Math.max(0, ctrlX - x - 6);
            String labelText = DialogFonts.truncateMicro(WidgetSupport.resolveText(label, state, player), labelW);
            if (!labelText.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
                target.drawMicro(labelText, x, textY, theme.textSecondary(), shadow, PixelCanvas.Align.LEFT);
            }
        }

        if (valueW >= 1) {
            WidgetSupport.drawThemedBox(root, target, atlas, valueX, y, valueW, height,
                theme.recess(), theme.border(), theme.surfaceAlt());
            String valueText = WidgetSupport.formatNumber(current, integerMode)
                + WidgetSupport.resolveText(suffix, state, player);
            String shown = DialogFonts.truncate(valueText, Math.max(0, valueW - 6), false);
            if (!shown.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
                target.drawText(shown, valueX + valueW / 2, textY, accent,
                    false, shadow, PixelCanvas.Align.CENTER);
            }
        }

        boolean leftEnabled = !atMin;
        WidgetSupport.drawThemedBox(root, target, atlas, ctrlX, y, btnW, height,
            leftEnabled ? theme.elevated() : theme.recess(),
            leftEnabled ? theme.borderStrong() : theme.border(),
            leftEnabled ? theme.sheen() : theme.surfaceAlt());
        if (WidgetSupport.yInBounds(root, target, textY)) {
            target.drawText("-", ctrlX + btnW / 2, textY,
                leftEnabled ? theme.text() : theme.textDim(),
                true, shadow, PixelCanvas.Align.CENTER);
        }

        boolean rightEnabled = !atMax;
        WidgetSupport.drawThemedBox(root, target, atlas, rightX, y, btnW, height,
            rightEnabled ? theme.elevated() : theme.recess(),
            rightEnabled ? theme.borderStrong() : theme.border(),
            rightEnabled ? theme.sheen() : theme.surfaceAlt());
        if (WidgetSupport.yInBounds(root, target, textY)) {
            target.drawText("+", rightX + btnW / 2, textY,
                rightEnabled ? theme.text() : theme.textDim(),
                true, shadow, PixelCanvas.Align.CENTER);
        }

        String resolvedOnChange = WidgetSupport.resolveText(onChange, state, player);
        String stepStr = WidgetSupport.formatNumber(step, integerMode);
        String minStr = WidgetSupport.formatNumber(min, integerMode);
        String maxStr = WidgetSupport.formatNumber(max, integerMode);
        String leftAction = "step_state:" + key + ":-" + stepStr + ":" + minStr + ":" + maxStr;
        String rightAction = "step_state:" + key + ":" + stepStr + ":" + minStr + ":" + maxStr;

        WidgetSupport.addHitbox(root, target, atlas, ctrlX, y, btnW, height,
            leftEnabled ? WidgetSupport.combineActions(leftAction, resolvedOnChange) : "noop", null);
        WidgetSupport.addHitbox(root, target, atlas, rightX, y, btnW, height,
            rightEnabled ? WidgetSupport.combineActions(rightAction, resolvedOnChange) : "noop", null);
    }
}
