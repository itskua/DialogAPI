package dev.kowa.dialogapi.platform;

import dev.kowa.dialogapi.api.dialog.DialogInputSpec;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Thin seam isolating Paper-version-sensitive dialog, resource-pack, and click-event calls
 * so the core engine remains unit-testable without a Paper server.
 */
public interface DialogPlatform {

    /** Compiles a canvas into a Paper dialog using the platform's footer-button policy. */
    Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter);

    /** Compiles a canvas into a Paper dialog with pre-resolved child dialogs for dialog_list layouts. */
    default Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter, List<Dialog> resolvedChildDialogs) {
        return compileCanvas(canvas, hideFooter);
    }

    /** Shows a dialog to a player. */
    void showDialog(Player player, Dialog dialog);

    /** Closes the player's currently open dialog. */
    void closeDialog(Player player);

    /** Sends a resource pack to a player using the platform's resource-pack API. */
    void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required);

    /** Extracts the DialogAPI click action from a Paper custom click event, or {@code null}. */
    String extractClickAction(PlayerCustomClickEvent event);

    /**
     * Extracts submitted dialog input values from a Paper custom click event for the given input specs.
     * The default implementation returns an empty map for platforms that do not support dialog inputs.
     */
    default Map<String, Object> extractInputValues(PlayerCustomClickEvent event, List<DialogInputSpec> specs) {
        return Map.of();
    }
}
