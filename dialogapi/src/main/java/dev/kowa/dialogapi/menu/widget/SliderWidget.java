package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * Declarative themed horizontal canvas slider widget with a smooth filled track, thumb knob,
 * optional inline label and value readout, and contiguous clickable step hitboxes.
 */
public final class SliderWidget implements Widget {

    private static final int TRACK_INNER_H = 6;
    private static final int TRACK_OUTER_H = TRACK_INNER_H + 2;
    private static final int KNOB_W = 6;

    private final String key;
    private final boolean hasLabel;
    private final YamlMenu.Val label;
    private final int x, y, width, height;
    private final double min, max, step;
    private final int segments;
    private final boolean integerMode;
    private final boolean showValue;
    private final YamlMenu.Val suffix;
    private final YamlMenu.Val onChange;
    private final String accentSpec;
    private final String trackBgSpec;
    private final YamlMenu.Condition when;

    private SliderWidget(String key, boolean hasLabel, YamlMenu.Val label, int x, int y, int width, int height,
                         double min, double max, double step, int segments, boolean integerMode,
                         boolean showValue, YamlMenu.Val suffix, YamlMenu.Val onChange,
                         String accentSpec, String trackBgSpec, YamlMenu.Condition when) {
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
        this.segments = segments;
        this.integerMode = integerMode;
        this.showValue = showValue;
        this.suffix = suffix;
        this.onChange = onChange;
        this.accentSpec = accentSpec;
        this.trackBgSpec = trackBgSpec;
        this.when = when;
    }

    private static String colorSpec(Map<?, ?> m, String primaryKey, String fallbackKey) {
        Object v = m.get(primaryKey);
        if (v == null && fallbackKey != null) v = m.get(fallbackKey);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private static boolean isWhole(double v) {
        return Double.isFinite(v) && Math.abs(v - Math.rint(v)) < 1e-9 && Math.abs(v) < 9.0e15;
    }

    public static SliderWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("Slider widget configuration must not be null");
        String key = WidgetSupport.str(m, "key", null);
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Slider widget requires a non-blank 'key'");
        key = key.trim();

        Object labelRaw = m.get("label");
        boolean hasLabel = labelRaw != null && !String.valueOf(labelRaw).isBlank();
        YamlMenu.Val label = labelRaw == null ? null : WidgetSupport.valStr(String.valueOf(labelRaw));

        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(32, WidgetSupport.num(m, "width", 140));
        int height = Math.max(14, WidgetSupport.num(m, "height", 18));

        double min = WidgetSupport.dbl(m, "min", 0.0d);
        double max = WidgetSupport.dbl(m, "max", 100.0d);
        if (min >= max) {
            throw new IllegalArgumentException("Slider widget '" + key + "' min must be < max: " + min + " >= " + max);
        }
        double step = WidgetSupport.dbl(m, "step", 10.0d);
        if (!Double.isFinite(step) || step <= 0.0d) {
            throw new IllegalArgumentException("Slider widget '" + key + "' step must be > 0: " + step);
        }
        boolean integerMode = isWhole(min) && isWhole(max) && isWhole(step);
        int autoSegments = Math.clamp((int) Math.round((max - min) / step) + 1, 2, 16);
        int segments = m.get("segments") == null
            ? autoSegments
            : Math.clamp(WidgetSupport.num(m, "segments", autoSegments), 2, 20);

        boolean showValue = WidgetSupport.bool(m, "show-value", true);
        YamlMenu.Val suffix = WidgetSupport.valStr(WidgetSupport.str(m, "suffix", ""));
        YamlMenu.Val onChange = m.get("on-change") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "on-change", ""));
        String accentSpec = colorSpec(m, "accent", "fill");
        String trackBgSpec = colorSpec(m, "track-bg", "bg");
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));

        return new SliderWidget(key, hasLabel, label, x, y, width, height, min, max, step, segments,
            integerMode, showValue, suffix, onChange, accentSpec, trackBgSpec, when);
    }

    @Override public YamlMenu.Condition when() { return when; }
    public String key() { return key; }
    public int segments() { return segments; }

    private boolean inlineLabel() { return hasLabel && width >= 110; }
    private int labelAreaW() { return inlineLabel() ? Math.min(84, Math.max(44, (int) Math.round(width * 0.36d))) : 0; }
    private int valueAreaW() { return showValue && (width - labelAreaW() >= 68) ? 32 : 0; }
    private int trackX() { return x + labelAreaW(); }
    private int trackW() { return Math.max(16, width - labelAreaW() - valueAreaW()); }
    private int trackOuterY() { return y + (height - TRACK_OUTER_H) / 2; }
    private int knobH() { return Math.min(height - 2, 12); }
    private int knobY() { return y + (height - knobH()) / 2; }

    private int effectiveSegments(int trackW) {
        return Math.max(2, Math.min(segments, Math.max(2, trackW / 4)));
    }

    private double valueForSegment(int idx, int segCount) {
        if (idx <= 0) return min;
        if (idx >= segCount - 1) return max;
        double raw = min + ((max - min) * idx) / (double) (segCount - 1);
        double snapped = min + Math.round((raw - min) / step) * step;
        return Math.clamp(snapped, min, max);
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absY = baseOffsetY + y;
        int tw = trackW();
        int absTrackOuterY = baseOffsetY + trackOuterY();
        int absTrackInnerY = absTrackOuterY + 1;
        int absKnobY = baseOffsetY + knobY();

        atlas.registerSmoothBarIcons();
        if (absTrackInnerY >= 0 && absTrackInnerY < SpriteAtlas.MAX_CANVAS_HEIGHT) {
            atlas.registerIconYs(absTrackInnerY);
        }

        WidgetSupport.registerThemedBox(atlas, tw, TRACK_OUTER_H, absTrackOuterY);
        WidgetSupport.registerThemedBox(atlas, KNOB_W, knobH(), absKnobY);

        int segCount = effectiveSegments(tw);
        int prevEnd = 0;
        for (int i = 0; i < segCount; i++) {
            int nextEnd = (int) Math.round(((double) (i + 1) * tw) / segCount);
            int sw = Math.max(1, nextEnd - prevEnd);
            WidgetSupport.registerHitbox(atlas, sw, height, absY);
            prevEnd = nextEnd;
        }
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        boolean shadow = theme.textShadow();
        int accent = accentSpec != null
            ? WidgetSupport.resolveColor(accentSpec, theme, theme.primary()) : theme.primary();
        int trackBg = trackBgSpec != null
            ? WidgetSupport.resolveColor(trackBgSpec, theme, theme.recess()) : theme.recess();

        double current = Math.clamp(WidgetSupport.stateDouble(state, key, min), min, max);
        double ratio = Math.clamp((current - min) / (max - min), 0.0d, 1.0d);

        int tx = trackX();
        int tw = trackW();
        int outerY = trackOuterY();
        int innerY = outerY + 1;
        int textY = y + (height - 8) / 2;

        if (inlineLabel()) {
            int maxLblW = Math.max(0, labelAreaW() - 6);
            String labelText = DialogFonts.truncateMicro(WidgetSupport.resolveText(label, state, player), maxLblW);
            if (!labelText.isEmpty() && WidgetSupport.yInBounds(root, target, textY + 1)) {
                target.drawMicro(labelText, x, textY + 1, theme.textSecondary(), shadow, PixelCanvas.Align.LEFT);
            }
        }

        // Outer track border + smooth filled inner bar.
        WidgetSupport.drawThemedBox(root, target, atlas, tx, outerY, tw, TRACK_OUTER_H,
            trackBg, theme.borderStrong(), trackBg);
        int innerW = Math.max(1, tw - 2);
        if (WidgetSupport.yInBounds(root, target, innerY)) {
            target.drawSmoothBar(tx + 1, innerY, innerW, TRACK_INNER_H, ratio, accent, trackBg);
        }

        // Thumb knob indicator positioned proportionally along the track.
        int knobRange = Math.max(0, tw - KNOB_W);
        int knobX = tx + (int) Math.round(ratio * knobRange);
        WidgetSupport.drawThemedBox(root, target, atlas, knobX, knobY(), KNOB_W, knobH(),
            theme.elevated(), accent, theme.sheen());

        int valArea = valueAreaW();
        String suffixText = WidgetSupport.resolveText(suffix, state, player);
        if (valArea > 0 && WidgetSupport.yInBounds(root, target, textY)) {
            String valueText = WidgetSupport.formatNumber(current, integerMode) + suffixText;
            String shown = DialogFonts.truncateMicro(valueText, Math.max(0, valArea - 4));
            if (!shown.isEmpty()) {
                target.drawMicro(shown, x + width, textY + 1, accent, shadow, PixelCanvas.Align.RIGHT);
            }
        }

        String resolvedOnChange = WidgetSupport.resolveText(onChange, state, player);
        int segCount = effectiveSegments(tw);
        int prevEnd = 0;
        for (int i = 0; i < segCount; i++) {
            int nextEnd = (int) Math.round(((double) (i + 1) * tw) / segCount);
            int sw = Math.max(1, nextEnd - prevEnd);
            double segVal = valueForSegment(i, segCount);
            String valStr = WidgetSupport.formatNumber(segVal, integerMode);
            String action = WidgetSupport.combineActions("set_state:" + key + "=" + valStr, resolvedOnChange);
            Component tip = Component.text(valStr + suffixText);
            WidgetSupport.addHitbox(root, target, atlas, tx + prevEnd, y, sw, height, action, tip);
            prevEnd = nextEnd;
        }
    }
}
