package dev.kowa.dialogapi.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;
import org.bukkit.event.player.PlayerResourcePackStatusEvent;

/** Fired after DialogAPI records a player's response to the DialogAPI resource pack. */
public final class DialogPackStatusEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final PlayerResourcePackStatusEvent.Status status;
    private final boolean loaded;
    private final DialogEngine engine;

    public DialogPackStatusEvent(Player player, PlayerResourcePackStatusEvent.Status status, boolean loaded, DialogEngine engine) {
        this.player = player;
        this.status = status;
        this.loaded = loaded;
        this.engine = engine;
    }

    public Player getPlayer() { return player; }
    public PlayerResourcePackStatusEvent.Status getStatus() { return status; }
    public boolean isLoaded() { return loaded; }
    public DialogEngine getEngine() { return engine; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
