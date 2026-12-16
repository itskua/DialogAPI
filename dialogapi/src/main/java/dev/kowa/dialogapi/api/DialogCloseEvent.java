package dev.kowa.dialogapi.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.Map;

/** Fired when a DialogAPI session is closed or cleaned up for a player. */
public final class DialogCloseEvent extends Event {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String menuId;
    private final Map<String, Object> state;
    private final DialogEngine engine;

    public DialogCloseEvent(Player player, String menuId, Map<String, Object> state, DialogEngine engine) {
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
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
