package dev.kowa.dialogapi.platform;

import dev.kowa.dialogapi.canvas.PixelCanvas;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.UUID;

/**
 * Thin seam isolating Paper-version-sensitive dialog, resource-pack, and click-event calls
 * so the core engine remains unit-testable without a Paper server.
 */
public interface DialogPlatform {

    /** Compiles a canvas into a Paper dialog using the platform's footer-button policy. */
    Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter);

    /** Shows a dialog to a player. */
    void showDialog(Player player, Dialog dialog);

    /** Closes the player's currently open dialog. */
    void closeDialog(Player player);

    /** Sends a resource pack to a player using the platform's resource-pack API. */
    void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required);

    /** Extracts the DialogAPI click action from a Paper custom click event, or {@code null}. */
    String extractClickAction(PlayerCustomClickEvent event);
}
