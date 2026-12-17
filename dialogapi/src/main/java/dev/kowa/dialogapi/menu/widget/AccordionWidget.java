package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;

/**
 * Collapsible section container widget ({@code type: accordion}) that hosts pre-compiled child elements
 * inside a recessed body panel when its state key is truthy.
 */
public final class AccordionWidget implements Widget {

    private final String key;
    private final YamlMenu.Val title;
    private final YamlMenu.Val subtitle;
    private final int x;
    private final int y;
    private final int width;
    private final int headerHeight;
    private final int bodyHeight;
    private final String accentSpec;
    private final YamlMenu.Val onChange;
    private final YamlMenu.Condition when;
    private final List<YamlMenu.Element> children;

    private AccordionWidget(String key, YamlMenu.Val title, YamlMenu.Val subtitle, int x, int y, int width,
                            int headerHeight, int bodyHeight, String accentSpec, YamlMenu.Val onChange,
                            YamlMenu.Condition when, List<YamlMenu.Element> children) {
        this.key = key;
        this.title = title;
        this.subtitle = subtitle;
        this.x = x;
        this.y = y;
        this.width = width;
        this.headerHeight = headerHeight;
        this.bodyHeight = bodyHeight;
        this.accentSpec = accentSpec;
        this.onChange = onChange;
        this.when = when;
        this.children = children == null ? List.of() : List.copyOf(children);
    }

    public static AccordionWidget parse(Map<?, ?> m, int canvasHeight, List<YamlMenu.Element> children) {
        if (m == null) throw new IllegalArgumentException("accordion widget requires a mapping");
        String keyRaw = WidgetSupport.str(m, "key", null);
        if (keyRaw == null || keyRaw.isBlank()) {
            throw new IllegalArgumentException("accordion widget requires a non-blank 'key'");
        }
        String key = keyRaw.trim();
        YamlMenu.Val title = WidgetSupport.valStr(WidgetSupport.str(m, "title", "Section"));
        Object subtitleRaw = m.get("subtitle");
        YamlMenu.Val subtitle = subtitleRaw == null ? null : WidgetSupport.valStr(String.valueOf(subtitleRaw));
        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(16, WidgetSupport.num(m, "width", 320));
        int headerHeight = Math.max(16, WidgetSupport.num(m, "header-height", 20));
        int bodyHeight = Math.max(16, WidgetSupport.num(m, "body-height", 56));
        Object accentRaw = m.get("accent");
        String accentSpec = accentRaw == null ? null : String.valueOf(accentRaw);
        Object onChangeRaw = m.get("on-change");
        YamlMenu.Val onChange = onChangeRaw == null ? null : WidgetSupport.valStr(String.valueOf(onChangeRaw));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));
        return new AccordionWidget(key, title, subtitle, x, y, width, headerHeight, bodyHeight,
            accentSpec, onChange, when, children);
    }

    /** Exposes pre-compiled child elements so menu animation planning can inspect animated children. */
    public List<YamlMenu.Element> children() {
        return children;
    }

    @Override
    public YamlMenu.Condition when() {
        return when;
    }

    private String toggleAction(Map<String, Object> state, Player player) {
        String base = "toggle_state:" + key;
        if (onChange == null) return base;
        String extra = WidgetSupport.resolveText(onChange, state, player).trim();
        return extra.isEmpty() ? base : base + ";" + extra;
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        contributeToAtlas(atlas, 0, baseOffsetY, canvasWidth, canvasHeight, host);
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetX, int baseOffsetY,
                                  int canvasWidth, int canvasHeight, ChildHost host) {
        int absHeaderY = baseOffsetY + y;
        WidgetSupport.registerThemedBox(atlas, width, headerHeight, absHeaderY);
        WidgetSupport.registerHitbox(atlas, width, headerHeight, absHeaderY);
        WidgetSupport.bindIconYs(atlas, absHeaderY + (headerHeight - 8) / 2);
        WidgetSupport.registerThemedBox(atlas, width, bodyHeight, absHeaderY + headerHeight);
        int childBaseX = baseOffsetX + x;
        int childBaseY = baseOffsetY + y + headerHeight;
        for (YamlMenu.Element child : children) {
            host.contribute(atlas, child, childBaseX, childBaseY, canvasHeight);
        }
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        if (when != null && !when.test(state, player)) return;
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        int accentRgb = WidgetSupport.resolveColor(accentSpec, theme, theme.borderActive());
        boolean shadow = theme.textShadow();
        boolean expanded = WidgetSupport.isTruthy(state == null ? null : state.get(key));
        WidgetSupport.drawThemedBox(root, target, atlas, x, y, width, headerHeight,
            expanded ? theme.elevated() : theme.surface(),
            expanded ? accentRgb : theme.border(), theme.sheen());

        int iconY = y + (headerHeight - 8) / 2;
        WidgetSupport.drawIconIfBound(root, target, atlas,
            expanded ? "ico_chev_down" : "ico_chev_right",
            x + 6, iconY, expanded ? accentRgb : theme.textMuted());

        String indicator = expanded ? "OPEN" : "CLOSED";
        int indicatorY = y + (headerHeight - 6) / 2;
        int indicatorColor = expanded ? accentRgb : theme.textDim();
        int indicatorW = DialogFonts.measureMicro(indicator);
        if (WidgetSupport.yInBounds(root, target, indicatorY)) {
            target.drawMicro(indicator, x + width - 8, indicatorY, indicatorColor, shadow, PixelCanvas.Align.RIGHT);
        }

        String titleText = WidgetSupport.resolveText(title, state, player);
        String subText = subtitle == null ? "" : WidgetSupport.resolveText(subtitle, state, player).trim();
        int titleY = y + (headerHeight - 8) / 2;
        int maxContent = Math.max(0, width - 26 - indicatorW - 14);
        int subW = 0;
        if (!subText.isEmpty() && maxContent > 24) {
            subW = Math.min(DialogFonts.measureMicro(subText), Math.max(0, maxContent / 2));
            if (subW < 4) subW = 0;
        }
        int titleMaxW = Math.max(0, maxContent - (subW > 0 ? subW + 6 : 0));
        if (titleMaxW > 0 && WidgetSupport.yInBounds(root, target, titleY)) {
            String fittedTitle = DialogFonts.truncate(titleText, titleMaxW, true);
            if (!fittedTitle.isEmpty()) {
                target.drawText(fittedTitle, x + 18, titleY, theme.text(), true, shadow, PixelCanvas.Align.LEFT);
            }
        }
        if (subW > 0 && WidgetSupport.yInBounds(root, target, indicatorY)) {
            String fittedSub = DialogFonts.truncateMicro(subText, subW);
            if (!fittedSub.isEmpty()) {
                target.drawMicro(fittedSub, x + width - 8 - indicatorW - 6, indicatorY,
                    theme.textMuted(), shadow, PixelCanvas.Align.RIGHT);
            }
        }

        WidgetSupport.addHitbox(root, target, atlas, x, y, width, headerHeight, toggleAction(state, player), null);

        if (expanded) {
            WidgetSupport.drawThemedBox(root, target, atlas, x, y + headerHeight, width, bodyHeight,
                theme.surfaceAlt(), theme.border(), theme.sheen());
            PixelCanvas.SubCanvas bodyTarget = target.subCanvas(x, y + headerHeight);
            for (YamlMenu.Element child : children) {
                host.render(root, bodyTarget, atlas, state, player, tick, child);
            }
        }
    }
}
