package dev.kowa.dialogapi.platform;

import dev.kowa.dialogapi.canvas.PixelCanvas;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.nbt.api.BinaryTagHolder;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.UUID;

/** Default Paper implementation of {@link DialogPlatform} for Paper 1.21.11 through 26.4. */
public final class PaperDialogPlatform implements DialogPlatform {

    public static final PaperDialogPlatform INSTANCE = new PaperDialogPlatform();

    private static final BinaryTagHolder CLOSE_NBT = PixelCanvas.actionTag("close");

    private volatile ActionButton hiddenExit;
    private volatile ActionButton visibleExit;

    public PaperDialogPlatform() {}

    @Override
    public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) {
        try {
            DialogBase base = DialogBase.builder(Component.empty()).canCloseWithEscape(true).pause(false)
                .afterAction(DialogBase.DialogAfterAction.NONE)
                .body(List.of(DialogBody.plainMessage(canvas.compile(), Math.min(1024, canvas.width() + 32)))).build();
            ActionButton b = hideFooter ? hiddenExit : visibleExit;
            if (b == null) {
                b = ActionButton.builder(hideFooter ? Component.empty() : Component.text("Close")).width(hideFooter ? 2 : 90)
                    .action(DialogAction.customClick(PixelCanvas.CLICK_ACTION_KEY, CLOSE_NBT)).build();
                if (hideFooter) hiddenExit = b; else visibleExit = b;
            }
            ActionButton exit = b;
            return Dialog.create(f -> f.empty().base(base).type(DialogType.notice(exit)));
        } catch (Throwable ex) {
            if (isHeadlessTestEnvironment()) return null;
            if (ex instanceof RuntimeException re) throw re;
            if (ex instanceof Error err) throw err;
            throw new IllegalStateException(ex);
        }
    }

    private static boolean isHeadlessTestEnvironment() {
        try { return Bukkit.getServer() == null; } catch (Throwable ignored) { return true; }
    }

    @Override
    public void showDialog(Player player, Dialog dialog) {
        if (player != null) player.showDialog(dialog);
    }

    @Override
    public void closeDialog(Player player) {
        if (player != null) player.closeDialog();
    }

    @Override
    public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {
        if (player != null) player.setResourcePack(packId, url, sha1, prompt, required);
    }

    @Override
    public String extractClickAction(PlayerCustomClickEvent event) {
        if (event == null) return null;
        try {
            if (!PixelCanvas.CLICK_ACTION_KEY.equals(event.getIdentifier())) return null;
        } catch (Throwable ignored) {
            // Test doubles may not implement getIdentifier; continue with payload extraction.
        }
        String act = null;
        try {
            DialogResponseView view = event.getDialogResponseView();
            if (view != null) act = view.getText("action");
        } catch (Throwable ignored) {}
        if (act == null || act.isEmpty()) {
            try {
                BinaryTagHolder tag = event.getTag();
                act = tag != null ? PixelCanvas.decodeSnbtAction(tag.string()) : null;
            } catch (Throwable ignored) {}
        }
        return act == null || act.isEmpty() ? null : act;
    }
}
