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
 * Inline notification banner widget ({@code type: toast}) with tone icon and optional dismiss button.
 */
public final class ToastWidget implements Widget {

    private final YamlMenu.Condition when;
    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final YamlMenu.Val text;
    private final String tone;
    private final YamlMenu.Val dismissAction;

    private ToastWidget(YamlMenu.Condition when, int x, int y, int width, int height,
                        YamlMenu.Val text, String tone, YamlMenu.Val dismissAction) {
        this.when = when;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.text = text;
        this.tone = tone;
        this.dismissAction = dismissAction;
    }

    public static ToastWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("toast widget requires a mapping");
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));
        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(16, WidgetSupport.num(m, "width", 320));
        int height = Math.max(16, WidgetSupport.num(m, "height", 20));
        YamlMenu.Val text = WidgetSupport.valStr(WidgetSupport.str(m, "text", ""));
        String tone = WidgetSupport.str(m, "tone", "info").trim().toLowerCase(Locale.ROOT);
        if (tone.isEmpty()) tone = "info";
        Object dismissRaw = m.get("dismiss-action");
        YamlMenu.Val dismissAction = dismissRaw == null ? null : WidgetSupport.valStr(String.valueOf(dismissRaw));
        return new ToastWidget(when, x, y, width, height, text, tone, dismissAction);
    }

    @Override
    public YamlMenu.Condition when() {
        return when;
    }

    private String toneIcon() {
        return switch (tone) {
            case "success", "ok", "green" -> "ico_check";
            case "warn", "warning", "danger", "error", "red" -> "ico_warn";
            default -> "ico_info";
        };
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absY = baseOffsetY + y;
        WidgetSupport.TonePalette palette = WidgetSupport.tonePalette(tone);
        WidgetSupport.registerRoundedBox(atlas, width, height,
            palette.fill(), palette.accent(), palette.sheen(), absY);
        WidgetSupport.bindIconYs(atlas, absY + (height - 8) / 2);
        if (dismissAction != null) {
            WidgetSupport.registerHitbox(atlas, 16, 16, absY + (height - 16) / 2);
        }
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        if (when != null && !when.test(state, player)) return;
        WidgetSupport.TonePalette palette = WidgetSupport.tonePalette(tone);
        WidgetSupport.drawRoundedBox(root, target, atlas, x, y, width, height,
            palette.fill(), palette.accent());

        int iconY = y + (height - 8) / 2;
        WidgetSupport.drawIconIfBound(root, target, atlas, toneIcon(), x + 6, iconY, palette.accent());

        int textY = y + (height - 8) / 2;
        int rightPad = dismissAction != null ? 18 : 8;
        int maxW = width - 18 - rightPad;
        if (maxW > 0 && WidgetSupport.yInBounds(root, target, textY)) {
            String message = WidgetSupport.resolveText(text, state, player);
            String fitted = DialogFonts.truncate(message, maxW, false);
            if (!fitted.isEmpty()) {
                target.drawText(fitted, x + 18, textY, palette.text(), false, true, PixelCanvas.Align.LEFT);
            }
        }

        if (dismissAction != null) {
            WidgetSupport.drawIconIfBound(root, target, atlas, "ico_close", x + width - 14, iconY,
                DialogTheme.TEXT_MUTED);
            String action = WidgetSupport.resolveText(dismissAction, state, player).trim();
            if (action.isEmpty()) action = "noop";
            WidgetSupport.addHitbox(root, target, atlas, x + width - 16, y + (height - 16) / 2,
                16, 16, action, null);
        }
    }
}
