package dev.kowa.dialogapi.menu.layout;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.menu.widget.Widget;
import dev.kowa.dialogapi.menu.widget.WidgetSupport;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * Themed horizontal separator rule widget ({@code type: divider}).
 * Renders a content-addressed deduplicated 1px rule using a theme token or explicit color spec.
 */
public final class DividerWidget implements Widget {

    private final int x;
    private final int y;
    private final int width;
    private final String colorSpec;
    private final YamlMenu.Condition when;

    private DividerWidget(int x, int y, int width, String colorSpec, YamlMenu.Condition when) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.colorSpec = colorSpec;
        this.when = when;
    }

    /** Parses a {@code type: divider} YAML element map. */
    public static DividerWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("divider widget requires a mapping");
        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(1, WidgetSupport.num(m, "width", 320));
        String rawColor = WidgetSupport.str(m, "color", "$divider");
        String colorSpec = rawColor == null || rawColor.isBlank() ? "$divider" : rawColor.trim();
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));
        return new DividerWidget(x, y, width, colorSpec, when);
    }

    @Override
    public YamlMenu.Condition when() {
        return when;
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight,
                                  ChildHost host) {
        WidgetSupport.registerThemedRule(atlas, width, baseOffsetY + y);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        if (when != null && !when.test(state, player)) return;
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        int colorRgb = WidgetSupport.resolveColor(colorSpec, theme, theme.divider());
        WidgetSupport.drawThemedRule(root, target, atlas, x, y, width, colorRgb);
    }
}
