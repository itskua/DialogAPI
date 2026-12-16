package dev.kowa.dialogapi.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.Map;

/** Fired before a DialogAPI menu is rendered and shown to a player. Cancelling prevents the open. */
public final class DialogOpenEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String menuId;
    private final Map<String, Object> state;
    private final DialogEngine engine;
    private boolean cancelled;

    public DialogOpenEvent(Player player, String menuId, Map<String, Object> state, DialogEngine engine) {
        this.player = player;
        this.menuId = menuId;
        this.state = state;
        this.engine = engine;
    }

    public Player getPlayer() { return player; }
    public String getMenuId() { return menuId; }
    public Map<String, Object> getState() { return state; }
    public DialogEngine getEngine() { return engine; }

    @Override
    public boolean isCancelled() { return cancelled; }

    @Override
    public void setCancelled(boolean cancel) { this.cancelled = cancel; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
