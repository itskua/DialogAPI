package dev.kowa.wayfinder;

import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerQuitEvent;

/** Minimal listener that releases per-player map sessions on quit. */
public final class WayfinderListener implements Listener {

    private final WayfinderPlugin plugin;

    public WayfinderListener(WayfinderPlugin plugin) {
        this.plugin = plugin;
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        plugin.handlePlayerQuit(event.getPlayer());
    }
}
