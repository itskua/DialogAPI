package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Horizontal equal-width tab bar widget ({@code type: tabs}).
 * Every tab emits a disjoint hitbox whose action sets {@code <key>} to the tab id.
 */
public final class TabsWidget implements Widget {

    private record Tab(String id, YamlMenu.Val label, String colorSpec, YamlMenu.Val tooltip) {}

    private final String key;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final int gap;
    private final List<Tab> tabs;
    private final String accentSpec;
    private final YamlMenu.Val onChange;
    private final YamlMenu.Condition when;

    private TabsWidget(String key, int x, int y, int width, int height, int gap, List<Tab> tabs,
                       String accentSpec, YamlMenu.Val onChange, YamlMenu.Condition when) {
        this.key = key;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.gap = gap;
        this.tabs = List.copyOf(tabs);
        this.accentSpec = accentSpec;
        this.onChange = onChange;
        this.when = when;
    }

    public static TabsWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("tabs widget requires a mapping");
        String keyRaw = WidgetSupport.str(m, "key", null);
        if (keyRaw == null || keyRaw.isBlank()) {
            throw new IllegalArgumentException("tabs widget requires a non-blank 'key'");
        }
        String key = keyRaw.trim();

        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(1, WidgetSupport.num(m, "width", 320));
        int height = Math.max(16, WidgetSupport.num(m, "height", 20));
        int gap = Math.max(0, WidgetSupport.num(m, "gap", 4));

        Object tabsRaw = m.get("tabs");
        if (!(tabsRaw instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("tabs widget requires a non-empty 'tabs' list");
        }
        List<Tab> tabs = new ArrayList<>(list.size());
        Set<String> seenIds = new HashSet<>();
        for (Object entry : list) {
            if (entry == null) throw new IllegalArgumentException("tabs entries must not be null");
            String id;
            String labelRaw;
            String colorSpec = null;
            YamlMenu.Val tooltip = null;
            if (entry instanceof Map<?, ?> tm) {
                String idRaw = WidgetSupport.str(tm, "id", null);
                if (idRaw == null || idRaw.isBlank()) {
                    throw new IllegalArgumentException("tabs entry requires a non-blank 'id'");
                }
                id = idRaw.trim();
                labelRaw = WidgetSupport.str(tm, "label", id);
                Object colorRaw = tm.get("color");
                if (colorRaw != null) {
                    colorSpec = String.valueOf(colorRaw);
                }
                Object tooltipRaw = tm.get("tooltip");
                if (tooltipRaw != null) {
                    tooltip = WidgetSupport.valStr(String.valueOf(tooltipRaw));
                }
            } else {
                id = String.valueOf(entry).trim();
                if (id.isEmpty()) throw new IllegalArgumentException("tabs entry id must not be blank");
                labelRaw = id;
            }
            if (labelRaw == null || labelRaw.isBlank()) labelRaw = id;
            if (!seenIds.add(id)) throw new IllegalArgumentException("Duplicate tab id: " + id);
            tabs.add(new Tab(id, WidgetSupport.valStr(labelRaw), colorSpec, tooltip));
        }

        Object accentRaw = m.get("accent");
        String accentSpec = accentRaw == null ? null : String.valueOf(accentRaw);
        Object onChangeRaw = m.get("on-change");
        YamlMenu.Val onChange = onChangeRaw == null ? null : WidgetSupport.valStr(String.valueOf(onChangeRaw));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));
        return new TabsWidget(key, x, y, width, height, gap, tabs, accentSpec, onChange, when);
    }

    @Override
    public YamlMenu.Condition when() {
        return when;
    }

    private int tabWidth() {
        int n = tabs.size();
        if (n <= 0) return 1;
        return Math.max(1, (width - gap * (n - 1)) / n);
    }

    private int tabX(int index, int tabW) {
        return x + index * (tabW + gap);
    }

    private int tabWidthAt(int index, int tabW) {
        if (index == tabs.size() - 1) {
            return Math.max(1, x + width - tabX(index, tabW));
        }
        return tabW;
    }

    private String tabAction(Tab tab, Map<String, Object> state, Player player) {
        String base = "set_state:" + key + "=" + tab.id();
        if (onChange == null) return base;
        String extra = WidgetSupport.resolveText(onChange, state, player).trim();
        return extra.isEmpty() ? base : base + ";" + extra;
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absY = baseOffsetY + y;
        int tabW = tabWidth();
        int iconY = baseOffsetY + y + (height - 8) / 2;
        for (int i = 0; i < tabs.size(); i++) {
            int tw = tabWidthAt(i, tabW);
            WidgetSupport.registerThemedBox(atlas, tw, height, absY);
            WidgetSupport.registerHitbox(atlas, tw, height, absY);
        }
        WidgetSupport.bindIconYs(atlas, iconY);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        if (when != null && !when.test(state, player)) return;
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        if (tabs.isEmpty()) return;
        String activeId = WidgetSupport.stateStr(state, key, tabs.get(0).id());
        int accentRgb = WidgetSupport.resolveColor(accentSpec, theme, theme.borderActive());
        boolean shadow = theme.textShadow();
        int tabW = tabWidth();
        int textY = y + (height - 8) / 2;
        int iconY = y + (height - 8) / 2;
        for (int i = 0; i < tabs.size(); i++) {
            Tab tab = tabs.get(i);
            int tx = tabX(i, tabW);
            int tw = tabWidthAt(i, tabW);
            int activeAccent = tab.colorSpec() == null
                ? accentRgb
                : WidgetSupport.resolveColor(tab.colorSpec(), theme, accentRgb);
            boolean active = tab.id().equals(activeId);
            String action = tabAction(tab, state, player);
            Component tooltip = WidgetSupport.resolveTooltip(tab.tooltip(), state, player);
            String label = WidgetSupport.resolveText(tab.label(), state, player);
            if (active) {
                WidgetSupport.drawThemedBox(root, target, atlas, tx, y, tw, height,
                    theme.elevated(), activeAccent, theme.sheen());
                WidgetSupport.drawIconIfBound(root, target, atlas, "ico_chev_right", tx + 4, iconY, activeAccent);
                int maxW = tw - 18;
                if (maxW > 0 && WidgetSupport.yInBounds(root, target, textY)) {
                    String fitted = DialogFonts.truncate(label, maxW, true);
                    if (!fitted.isEmpty()) {
                        target.drawText(fitted, tx + 14, textY, theme.text(), true, shadow, PixelCanvas.Align.LEFT);
                    }
                }
            } else {
                WidgetSupport.drawThemedBox(root, target, atlas, tx, y, tw, height,
                    theme.surfaceAlt(), theme.border(), theme.sheen());
                int maxW = tw - 8;
                if (maxW > 0 && WidgetSupport.yInBounds(root, target, textY)) {
                    String fitted = DialogFonts.truncate(label, maxW, false);
                    if (!fitted.isEmpty()) {
                        target.drawText(fitted, tx + tw / 2, textY, theme.textMuted(), false, shadow, PixelCanvas.Align.CENTER);
                    }
                }
            }
            WidgetSupport.addHitbox(root, target, atlas, tx, y, tw, height, action, tooltip);
        }
    }
}
