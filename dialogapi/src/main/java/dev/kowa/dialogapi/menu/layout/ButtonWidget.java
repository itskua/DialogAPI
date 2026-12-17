package dev.kowa.dialogapi.menu.layout;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.menu.widget.Widget;
import dev.kowa.dialogapi.menu.widget.WidgetSupport;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;

/**
 * Declarative one-line themed clickable button ({@code type: button}).
 * Supports {@code primary}, {@code secondary} (default), {@code gold}, {@code success}, and
 * {@code danger} variants derived live from the active {@link ThemePalette}, plus an optional
 * {@code active:} condition expression that promotes secondary buttons to the active border style.
 */
public final class ButtonWidget implements Widget {

    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final YamlMenu.Val label;
    private final YamlMenu.Val action;
    private final String variant;
    private final YamlMenu.Condition activeCondition;
    private final String icon;
    private final boolean micro;
    private final YamlMenu.Val tooltip;
    private final YamlMenu.Condition when;

    private ButtonWidget(int x, int y, int width, int height, YamlMenu.Val label, YamlMenu.Val action,
                         String variant, YamlMenu.Condition activeCondition, String icon, boolean micro,
                         YamlMenu.Val tooltip, YamlMenu.Condition when) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.label = label;
        this.action = action;
        this.variant = variant;
        this.activeCondition = activeCondition;
        this.icon = icon;
        this.micro = micro;
        this.tooltip = tooltip;
        this.when = when;
    }

    /** Parses a {@code type: button} YAML element map. */
    public static ButtonWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("button widget requires a mapping");
        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(1, WidgetSupport.num(m, "width", 100));
        int height = Math.max(1, WidgetSupport.num(m, "height", 20));

        Object labelRaw = m.get("label");
        if (labelRaw == null) labelRaw = m.get("text");
        YamlMenu.Val label = WidgetSupport.valStr(labelRaw == null ? "" : String.valueOf(labelRaw));
        String actionRaw = WidgetSupport.str(m, "action", "noop");
        YamlMenu.Val action = WidgetSupport.valStr(actionRaw == null ? "noop" : actionRaw);
        String variant = normalizeVariant(WidgetSupport.str(m, "variant", "secondary"));

        String activeRaw = WidgetSupport.str(m, "active", null);
        YamlMenu.Condition activeCondition = activeRaw == null || activeRaw.isBlank()
            ? null : YamlMenu.Condition.parse(activeRaw);

        String iconRaw = WidgetSupport.str(m, "icon", null);
        String icon = iconRaw == null || iconRaw.isBlank() ? null : iconRaw.trim();

        Object microRaw = m.get("micro");
        boolean micro = microRaw != null ? WidgetSupport.bool(m, "micro", height <= 18) : height <= 18;

        YamlMenu.Val tooltip = m.get("tooltip") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "tooltip", ""));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));
        return new ButtonWidget(x, y, width, height, label, action, variant, activeCondition,
            icon, micro, tooltip, when);
    }

    private static String normalizeVariant(String raw) {
        if (raw == null) return "secondary";
        String v = raw.trim().toLowerCase(Locale.ROOT);
        return switch (v) {
            case "primary", "secondary", "gold", "success", "danger" -> v;
            default -> "secondary";
        };
    }

    @Override
    public YamlMenu.Condition when() {
        return when;
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight,
                                  ChildHost host) {
        int absY = baseOffsetY + y;
        WidgetSupport.registerThemedBox(atlas, width, height, absY);
        WidgetSupport.registerHitbox(atlas, width, height, absY);
        if (icon != null) {
            WidgetSupport.bindIconYs(atlas, absY + (height - 8) / 2);
        }
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        if (when != null && !when.test(state, player)) return;

        ThemePalette theme = WidgetSupport.resolveTheme(state);
        boolean active = activeCondition != null && activeCondition.test(state, player);

        int fillRgb;
        int borderRgb;
        int sheenRgb;
        int textRgb;
        boolean bold;
        boolean shadow;
        switch (variant) {
            case "primary" -> {
                fillRgb = theme.primary();
                borderRgb = theme.primary();
                sheenRgb = theme.primarySoft();
                textRgb = theme.onAccent();
                bold = true;
                shadow = false;
            }
            case "gold" -> {
                fillRgb = theme.gold();
                borderRgb = theme.gold();
                sheenRgb = theme.gold();
                textRgb = theme.onAccent();
                bold = true;
                shadow = false;
            }
            case "success" -> {
                fillRgb = theme.success();
                borderRgb = theme.success();
                sheenRgb = theme.success();
                textRgb = theme.onAccent();
                bold = true;
                shadow = false;
            }
            case "danger" -> {
                fillRgb = ThemePalette.blend(theme.recess(), theme.danger(), theme.light() ? 0.14 : 0.22);
                borderRgb = theme.danger();
                sheenRgb = theme.danger();
                textRgb = theme.danger();
                bold = true;
                shadow = theme.textShadow();
            }
            default -> {
                fillRgb = active
                    ? ThemePalette.blend(theme.elevated(), theme.primary(), theme.light() ? 0.14 : 0.20)
                    : theme.elevated();
                borderRgb = active ? theme.borderActive() : theme.borderStrong();
                sheenRgb = theme.sheen();
                textRgb = active ? theme.primary() : theme.text();
                bold = active;
                shadow = theme.textShadow();
            }
        }

        WidgetSupport.drawThemedBox(root, target, atlas, x, y, width, height,
            fillRgb, borderRgb, sheenRgb);

        int textY = y + (height - 8) / 2;
        int iconY = y + (height - 8) / 2;
        String labelText = WidgetSupport.resolveText(label, state, player);

        if (icon == null) {
            if (!labelText.isEmpty()) {
                int maxWidth = Math.max(0, width - 8);
                String fitted = micro
                    ? DialogFonts.truncateMicro(labelText, maxWidth)
                    : DialogFonts.truncate(labelText, maxWidth, bold);
                if (!fitted.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
                    if (micro) {
                        target.drawMicro(fitted, x + width / 2, textY, textRgb, shadow,
                            PixelCanvas.Align.CENTER);
                    } else {
                        target.drawText(fitted, x + width / 2, textY, textRgb, bold, shadow,
                            PixelCanvas.Align.CENTER);
                    }
                }
            }
        } else {
            int maxTextWidth = Math.max(0, width - 20);
            String fitted = labelText.isEmpty() ? "" : (micro
                ? DialogFonts.truncateMicro(labelText, maxTextWidth)
                : DialogFonts.truncate(labelText, maxTextWidth, bold));
            int textWidth = fitted.isEmpty() ? 0
                : (micro ? DialogFonts.measureMicro(fitted) : DialogFonts.measure(fitted, bold));
            int iconGap = fitted.isEmpty() ? 0 : 4;
            int contentWidth = 8 + iconGap + textWidth;
            int startX = x + (width - contentWidth) / 2;
            WidgetSupport.drawIconIfBound(root, target, atlas, icon, startX, iconY, textRgb);
            if (!fitted.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
                int labelX = startX + 8 + iconGap;
                if (micro) {
                    target.drawMicro(fitted, labelX, textY, textRgb, shadow, PixelCanvas.Align.LEFT);
                } else {
                    target.drawText(fitted, labelX, textY, textRgb, bold, shadow, PixelCanvas.Align.LEFT);
                }
            }
        }

        String actionId = WidgetSupport.resolveText(action, state, player);
        Component tip = resolveTooltip(tooltip, state, player);
        WidgetSupport.addHitbox(root, target, atlas, x, y, width, height, actionId, tip);
    }

    private static Component resolveTooltip(YamlMenu.Val val, Map<String, Object> state, Player player) {
        if (val == null) return null;
        String text = WidgetSupport.resolveText(val, state, player);
        if (text == null || text.isEmpty()) return null;
        int len = text.length();
        Component out = null;
        int start = 0;
        for (int i = 0; i <= len; i++) {
            if (i == len || text.charAt(i) == '\n') {
                String line = text.substring(start, i);
                if (line.endsWith("\r")) line = line.substring(0, line.length() - 1);
                Component part = Component.text(line);
                out = out == null ? part : out.append(Component.newline()).append(part);
                start = i + 1;
            }
        }
        return out;
    }
}
