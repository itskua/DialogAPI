package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import org.bukkit.entity.Player;

import java.util.Locale;
import java.util.Map;

/**
 * Centered blocking confirmation modal widget ({@code type: modal}).
 * Renders in the overlay pass at priority {@code 20}, occludes text underneath, clears underlying hitboxes,
 * and emits disjoint backdrop + action hitboxes.
 */
public final class ModalWidget implements Widget {

    private final YamlMenu.Condition when;
    private final YamlMenu.Val title;
    private final YamlMenu.Val message;
    private final String tone;
    private final int configuredWidth;
    private final int configuredHeight;
    private final YamlMenu.Val confirmLabel;
    private final YamlMenu.Val confirmAction;
    private final YamlMenu.Val cancelLabel;
    private final YamlMenu.Val cancelAction;

    private ModalWidget(YamlMenu.Condition when, YamlMenu.Val title, YamlMenu.Val message, String tone,
                        int configuredWidth, int configuredHeight, YamlMenu.Val confirmLabel,
                        YamlMenu.Val confirmAction, YamlMenu.Val cancelLabel, YamlMenu.Val cancelAction) {
        this.when = when;
        this.title = title;
        this.message = message;
        this.tone = tone;
        this.configuredWidth = configuredWidth;
        this.configuredHeight = configuredHeight;
        this.confirmLabel = confirmLabel;
        this.confirmAction = confirmAction;
        this.cancelLabel = cancelLabel;
        this.cancelAction = cancelAction;
    }

    public static ModalWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("modal widget requires a mapping");
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));
        YamlMenu.Val title = WidgetSupport.valStr(WidgetSupport.str(m, "title", "CONFIRM ACTION"));
        YamlMenu.Val message = WidgetSupport.valStr(WidgetSupport.str(m, "message", ""));
        String tone = normalizeTone(WidgetSupport.str(m, "tone", "info"));
        int width = Math.max(0, WidgetSupport.num(m, "width", 0));
        int height = WidgetSupport.num(m, "height", 112);
        if (height <= 0) height = 112;
        YamlMenu.Val confirmLabel = WidgetSupport.valStr(WidgetSupport.str(m, "confirm-label", "CONFIRM"));
        YamlMenu.Val confirmAction = WidgetSupport.valStr(WidgetSupport.str(m, "confirm-action", "close"));
        YamlMenu.Val cancelLabel = WidgetSupport.valStr(WidgetSupport.str(m, "cancel-label", "CANCEL"));
        YamlMenu.Val cancelAction = WidgetSupport.valStr(WidgetSupport.str(m, "cancel-action", "close"));
        return new ModalWidget(when, title, message, tone, width, height,
            confirmLabel, confirmAction, cancelLabel, cancelAction);
    }

    private static String normalizeTone(String raw) {
        if (raw == null) return "info";
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "warn", "warning", "gold" -> "warn";
            case "danger", "error", "red" -> "danger";
            case "success", "ok", "green" -> "success";
            default -> "info";
        };
    }

    private String toneIcon() {
        return switch (tone) {
            case "warn", "danger" -> "ico_warn";
            case "success" -> "ico_check";
            default -> "ico_info";
        };
    }

    private static String nonBlankNoop(String value) {
        if (value == null) return "noop";
        String trimmed = value.trim();
        return trimmed.isEmpty() ? "noop" : trimmed;
    }

    @Override
    public YamlMenu.Condition when() {
        return when;
    }

    @Override
    public int overlayPriority() {
        return 20;
    }

    /** Computes the centered modal rectangle {@code {mx, my, mw, mh}} for the given canvas size. */
    public int[] bounds(int canvasW, int canvasH) {
        int maxW = Math.max(1, canvasW - 8);
        int mw = configuredWidth > 0
            ? Math.min(configuredWidth, canvasW)
            : Math.min(maxW, Math.min(canvasW >= 480 ? 336 : 284, Math.max(180, canvasW - 32)));
        int maxH = Math.min(140, canvasH - 24);
        if (maxH < 1) maxH = 1;
        int mh = Math.min(configuredHeight, maxH);
        if (mh < 1) mh = 1;
        int mx = Math.max(0, (canvasW - mw) / 2);
        int my = Math.max(0, (canvasH - mh) / 2);
        return new int[]{mx, my, mw, mh};
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int[] b = bounds(canvasWidth, canvasHeight);
        int mx = b[0], my = b[1], mw = b[2], mh = b[3];
        WidgetSupport.TonePalette palette = WidgetSupport.tonePalette(tone);
        WidgetSupport.registerRoundedBox(atlas, mw, mh,
            DialogTheme.SURFACE_ALT, palette.border(), DialogTheme.SHEEN, my);
        int headerW = Math.max(0, mw - 8);
        if (headerW > 0) {
            WidgetSupport.registerRoundedBox(atlas, headerW, 20,
                palette.fill(), palette.border(), palette.sheen(), my + 4);
        }
        WidgetSupport.bindIconYs(atlas, my + 10);

        int btnGap = 10;
        int btnW = (mw - 24 - btnGap) / 2;
        int btnH = 20;
        int btnY = my + mh - btnH - 10;
        if (btnW > 0) {
            WidgetSupport.registerRoundedBox(atlas, btnW, btnH,
                DialogTheme.SURFACE_ELEVATED, DialogTheme.BORDER_STRONG, DialogTheme.SHEEN, btnY);
            WidgetSupport.registerRoundedBox(atlas, btnW, btnH,
                palette.fill(), palette.accent(), palette.sheen(), btnY);
            WidgetSupport.registerHitbox(atlas, btnW, btnH, btnY);
        }
        WidgetSupport.registerBackdropHitboxes(atlas, canvasWidth, canvasHeight, mx, my, mw, mh);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        // Pure overlay widget.
    }

    @Override
    public void renderOverlay(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                              Map<String, Object> state, Player player, long tick, ChildHost host) {
        if (when != null && !when.test(state, player)) return;
        int canvasW = root.width();
        int canvasH = root.height();
        int[] b = bounds(canvasW, canvasH);
        int mx = b[0], my = b[1], mw = b[2], mh = b[3];
        PixelCanvas.SubCanvas view = (target.offsetX() == 0 && target.offsetY() == 0)
            ? target : target.root().subCanvas(0, 0);

        root.occludeRegion(mx, my, mw, mh);
        root.clearHitboxes();

        String cancelAct = nonBlankNoop(WidgetSupport.resolveText(cancelAction, state, player));
        String confirmAct = nonBlankNoop(WidgetSupport.resolveText(confirmAction, state, player));
        WidgetSupport.emitBackdropHitboxes(root, atlas, mx, my, mw, mh, cancelAct, null);

        WidgetSupport.TonePalette palette = WidgetSupport.tonePalette(tone);
        WidgetSupport.drawRoundedBox(root, view, atlas, mx, my, mw, mh,
            DialogTheme.SURFACE_ALT, palette.border());
        int headerW = Math.max(0, mw - 8);
        if (headerW > 0) {
            WidgetSupport.drawRoundedBox(root, view, atlas, mx + 4, my + 4, headerW, 20,
                palette.fill(), palette.border());
        }
        WidgetSupport.drawIconIfBound(root, view, atlas, toneIcon(), mx + 12, my + 10, palette.accent());

        String titleText = WidgetSupport.resolveText(title, state, player);
        int titleMaxW = Math.max(0, mw - 40);
        if (titleMaxW > 0 && WidgetSupport.yInBounds(root, view, my + 10)) {
            String fittedTitle = DialogFonts.truncate(titleText, titleMaxW, true);
            if (!fittedTitle.isEmpty()) {
                root.drawText(fittedTitle, mx + 28, my + 10, DialogTheme.TEXT_PRIMARY, true, true, PixelCanvas.Align.LEFT);
            }
        }

        String messageText = WidgetSupport.resolveText(message, state, player);
        if (!messageText.isEmpty()) {
            int messageW = mw - 24;
            int messageY = my + 32;
            int maxLines = Math.max(1, (mh - 68) / 10);
            if (messageW > 0 && messageY >= 0 && messageY < root.height()) {
                root.drawWrappedText(messageText, mx + 12, messageY, messageW, 10, maxLines,
                    DialogTheme.TEXT_SECONDARY, false, true, PixelCanvas.Align.LEFT);
            }
        }

        int btnGap = 10;
        int btnW = (mw - 24 - btnGap) / 2;
        int btnH = 20;
        int btnY = my + mh - btnH - 10;
        if (btnW > 0) {
            int cancelX = mx + 12;
            int confirmX = cancelX + btnW + btnGap;
            WidgetSupport.drawRoundedBox(root, view, atlas, cancelX, btnY, btnW, btnH,
                DialogTheme.SURFACE_ELEVATED, DialogTheme.BORDER_STRONG);
            WidgetSupport.drawRoundedBox(root, view, atlas, confirmX, btnY, btnW, btnH,
                palette.fill(), palette.accent());

            int labelY = btnY + (btnH - 8) / 2;
            int labelMaxW = Math.max(0, btnW - 6);
            if (labelMaxW > 0 && WidgetSupport.yInBounds(root, view, labelY)) {
                String cancelText = DialogFonts.truncate(
                    WidgetSupport.resolveText(cancelLabel, state, player), labelMaxW, false);
                if (!cancelText.isEmpty()) {
                    root.drawText(cancelText, cancelX + btnW / 2, labelY,
                        DialogTheme.TEXT_SECONDARY, false, true, PixelCanvas.Align.CENTER);
                }
                String confirmText = DialogFonts.truncate(
                    WidgetSupport.resolveText(confirmLabel, state, player), labelMaxW, true);
                if (!confirmText.isEmpty()) {
                    root.drawText(confirmText, confirmX + btnW / 2, labelY,
                        DialogTheme.TEXT_PRIMARY, true, true, PixelCanvas.Align.CENTER);
                }
            }

            WidgetSupport.addRootHitbox(root, atlas, cancelX, btnY, btnW, btnH, cancelAct, null);
            WidgetSupport.addRootHitbox(root, atlas, confirmX, btnY, btnW, btnH, confirmAct, null);
        }
    }
}
