package dev.kowa.dialogapi.menu.layout;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.menu.widget.Widget;
import dev.kowa.dialogapi.menu.widget.WidgetSupport;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * Themed rounded panel/box widget ({@code type: box}) whose fill, border, and sheen resolve from
 * the active {@link ThemePalette} using declarative color specs ({@code $token}, {@code #RRGGBB},
 * or {@code 0xRRGGBB}). Optionally acts as a full-rect clickable hitbox with tooltip.
 */
public final class ThemedBoxWidget implements Widget {

    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final String fillSpec;
    private final String borderSpec;
    private final String sheenSpec;
    private final YamlMenu.Val action;
    private final YamlMenu.Val tooltip;
    private final YamlMenu.Condition when;

    private ThemedBoxWidget(int x, int y, int width, int height,
                            String fillSpec, String borderSpec, String sheenSpec,
                            YamlMenu.Val action, YamlMenu.Val tooltip, YamlMenu.Condition when) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.fillSpec = fillSpec;
        this.borderSpec = borderSpec;
        this.sheenSpec = sheenSpec;
        this.action = action;
        this.tooltip = tooltip;
        this.when = when;
    }

    /** Parses a {@code type: box} YAML element map. */
    public static ThemedBoxWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("box widget requires a mapping");
        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(1, WidgetSupport.num(m, "width", 100));
        int height = Math.max(1, WidgetSupport.num(m, "height", 20));
        String fillSpec = colorSpec(m, "fill", "$surface");
        String borderSpec = colorSpec(m, "border", "$border");
        String sheenSpec = colorSpec(m, "sheen", "$sheen");
        YamlMenu.Val action = m.get("action") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "action", ""));
        YamlMenu.Val tooltip = m.get("tooltip") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "tooltip", ""));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));
        return new ThemedBoxWidget(x, y, width, height, fillSpec, borderSpec, sheenSpec,
            action, tooltip, when);
    }

    private static String colorSpec(Map<?, ?> m, String key, String def) {
        String raw = WidgetSupport.str(m, key, def);
        return raw == null || raw.isBlank() ? def : raw.trim();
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
        if (action != null) {
            WidgetSupport.registerHitbox(atlas, width, height, absY);
        }
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        if (when != null && !when.test(state, player)) return;
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        int fillRgb = WidgetSupport.resolveColor(fillSpec, theme, theme.surface());
        int borderRgb = WidgetSupport.resolveColor(borderSpec, theme, theme.border());
        int sheenRgb = WidgetSupport.resolveColor(sheenSpec, theme, theme.sheen());
        WidgetSupport.drawThemedBox(root, target, atlas, x, y, width, height, fillRgb, borderRgb, sheenRgb);

        if (action != null) {
            String actionId = WidgetSupport.resolveText(action, state, player);
            Component tip = resolveTooltip(tooltip, state, player);
            WidgetSupport.addHitbox(root, target, atlas, x, y, width, height, actionId, tip);
        }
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
