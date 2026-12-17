package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * Compact page stepper widget ({@code type: pager}) with prev/center/next segments.
 * Prev/next buttons emit {@code step_state:<key>:<delta>:1:<total>} actions.
 */
public final class PagerWidget implements Widget {

    private final String key;
    private final YamlMenu.Val totalPages;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final String prevLabel;
    private final String nextLabel;
    private final int accent;
    private final YamlMenu.Val onChange;
    private final YamlMenu.Condition when;

    private PagerWidget(String key, YamlMenu.Val totalPages, int x, int y, int width, int height,
                        String prevLabel, String nextLabel, int accent, YamlMenu.Val onChange,
                        YamlMenu.Condition when) {
        this.key = key;
        this.totalPages = totalPages;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.prevLabel = prevLabel;
        this.nextLabel = nextLabel;
        this.accent = accent;
        this.onChange = onChange;
        this.when = when;
    }

    public static PagerWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("pager widget requires a mapping");
        String keyRaw = WidgetSupport.str(m, "key", null);
        if (keyRaw == null || keyRaw.isBlank()) {
            throw new IllegalArgumentException("pager widget requires a non-blank 'key'");
        }
        String key = keyRaw.trim();
        Object totalRaw = m.get("total-pages");
        if (totalRaw == null) totalRaw = m.get("total");
        YamlMenu.Val totalPages = WidgetSupport.valInt(totalRaw == null ? "1" : String.valueOf(totalRaw), 1);
        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(16, WidgetSupport.num(m, "width", 220));
        int height = Math.max(16, WidgetSupport.num(m, "height", 20));
        String prevLabel = WidgetSupport.str(m, "prev-label", "PREV");
        if (prevLabel == null || prevLabel.isBlank()) prevLabel = "PREV";
        String nextLabel = WidgetSupport.str(m, "next-label", "NEXT");
        if (nextLabel == null || nextLabel.isBlank()) nextLabel = "NEXT";
        int accent = WidgetSupport.color(m, "accent", DialogTheme.ACCENT_CYAN);
        Object onChangeRaw = m.get("on-change");
        YamlMenu.Val onChange = onChangeRaw == null ? null : WidgetSupport.valStr(String.valueOf(onChangeRaw));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));
        return new PagerWidget(key, totalPages, x, y, width, height, prevLabel, nextLabel,
            accent, onChange, when);
    }

    @Override
    public YamlMenu.Condition when() {
        return when;
    }

    private int buttonWidth() {
        return Math.min(64, Math.max(46, width / 4));
    }

    private String stepAction(int delta, int total, Map<String, Object> state, Player player) {
        String base = "step_state:" + key + ":" + delta + ":1:" + total;
        if (onChange == null) return base;
        String extra = WidgetSupport.resolveText(onChange, state, player).trim();
        return extra.isEmpty() ? base : base + ";" + extra;
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absY = baseOffsetY + y;
        int btnW = buttonWidth();
        int centerW = width - btnW * 2 - 8;
        WidgetSupport.registerRoundedBox(atlas, btnW, height,
            DialogTheme.SURFACE_ELEVATED, accent, DialogTheme.SHEEN, absY);
        WidgetSupport.registerRoundedBox(atlas, btnW, height,
            DialogTheme.SURFACE_RECESS, 0x1B2030, DialogTheme.SHEEN, absY);
        if (centerW > 0) {
            WidgetSupport.registerRoundedBox(atlas, centerW, height,
                DialogTheme.SURFACE_RECESS, DialogTheme.BORDER, DialogTheme.SHEEN, absY);
        }
        WidgetSupport.registerHitbox(atlas, btnW, height, absY);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        if (when != null && !when.test(state, player)) return;
        int total = Math.max(1, totalPages.asInt(state));
        int page = Math.clamp((int) Math.round(WidgetSupport.stateDouble(state, key, 1)), 1, total);
        boolean hasPrev = page > 1;
        boolean hasNext = page < total;
        int btnW = buttonWidth();
        int centerX = x + btnW + 4;
        int centerW = width - btnW * 2 - 8;
        int leftX = x;
        int rightX = x + width - btnW;
        int textY = y + (height - 8) / 2;

        if (centerW > 0) {
            WidgetSupport.drawRoundedBox(root, target, atlas, centerX, y, centerW, height,
                DialogTheme.SURFACE_RECESS, DialogTheme.BORDER);
            if (WidgetSupport.yInBounds(root, target, textY)) {
                String centerText = "PAGE " + page + " / " + total;
                String fitted = DialogFonts.truncateMicro(centerText, Math.max(0, centerW - 6));
                if (!fitted.isEmpty()) {
                    target.drawMicro(fitted, centerX + centerW / 2, textY,
                        DialogTheme.TEXT_SECONDARY, true, PixelCanvas.Align.CENTER);
                }
            }
        }

        String prevText = "◀ " + prevLabel;
        String nextText = nextLabel + " ▶";
        int leftLabelColor;
        if (hasPrev) {
            WidgetSupport.drawRoundedBox(root, target, atlas, leftX, y, btnW, height,
                DialogTheme.SURFACE_ELEVATED, accent);
            leftLabelColor = DialogTheme.TEXT_PRIMARY;
            if (WidgetSupport.yInBounds(root, target, textY)) {
                String fitted = DialogFonts.truncateMicro(prevText, Math.max(0, btnW - 6));
                if (!fitted.isEmpty()) {
                    target.drawMicro(fitted, leftX + btnW / 2, textY, leftLabelColor, true, PixelCanvas.Align.CENTER);
                }
            }
            WidgetSupport.addHitbox(root, target, atlas, leftX, y, btnW, height,
                stepAction(-1, total, state, player), null);
        } else {
            WidgetSupport.drawRoundedBox(root, target, atlas, leftX, y, btnW, height,
                DialogTheme.SURFACE_RECESS, 0x1B2030);
            leftLabelColor = DialogTheme.TEXT_DIM;
            if (WidgetSupport.yInBounds(root, target, textY)) {
                String fitted = DialogFonts.truncateMicro(prevText, Math.max(0, btnW - 6));
                if (!fitted.isEmpty()) {
                    target.drawMicro(fitted, leftX + btnW / 2, textY, leftLabelColor, true, PixelCanvas.Align.CENTER);
                }
            }
            WidgetSupport.addHitbox(root, target, atlas, leftX, y, btnW, height, "noop", null);
        }

        if (hasNext) {
            WidgetSupport.drawRoundedBox(root, target, atlas, rightX, y, btnW, height,
                DialogTheme.SURFACE_ELEVATED, accent);
            if (WidgetSupport.yInBounds(root, target, textY)) {
                String fitted = DialogFonts.truncateMicro(nextText, Math.max(0, btnW - 6));
                if (!fitted.isEmpty()) {
                    target.drawMicro(fitted, rightX + btnW / 2, textY, DialogTheme.TEXT_PRIMARY, true, PixelCanvas.Align.CENTER);
                }
            }
            WidgetSupport.addHitbox(root, target, atlas, rightX, y, btnW, height,
                stepAction(1, total, state, player), null);
        } else {
            WidgetSupport.drawRoundedBox(root, target, atlas, rightX, y, btnW, height,
                DialogTheme.SURFACE_RECESS, 0x1B2030);
            if (WidgetSupport.yInBounds(root, target, textY)) {
                String fitted = DialogFonts.truncateMicro(nextText, Math.max(0, btnW - 6));
                if (!fitted.isEmpty()) {
                    target.drawMicro(fitted, rightX + btnW / 2, textY, DialogTheme.TEXT_DIM, true, PixelCanvas.Align.CENTER);
                }
            }
            WidgetSupport.addHitbox(root, target, atlas, rightX, y, btnW, height, "noop", null);
        }
    }
}
