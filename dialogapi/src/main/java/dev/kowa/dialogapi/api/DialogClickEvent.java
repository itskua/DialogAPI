package dev.kowa.dialogapi.api;

import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Fired when a player clicks an action in any DialogAPI menu, before built-in or registered handlers run. */
public final class DialogClickEvent extends Event implements Cancellable {

    private static final HandlerList HANDLERS = new HandlerList();

    private final Player player;
    private final String menuId;
    private final String action;
    private final Map<String, Object> state;
    private final DialogEngine engine;
    private final Map<String, Object> inputs;
    private boolean cancelled;

    public DialogClickEvent(Player player, String menuId, String action, Map<String, Object> state, DialogEngine engine) {
        this(player, menuId, action, state, engine, Map.of());
    }

    public DialogClickEvent(Player player, String menuId, String action, Map<String, Object> state, DialogEngine engine, Map<String, Object> inputs) {
        this.player = player;
        this.menuId = menuId;
        this.action = action;
        this.state = state;
        this.engine = engine;
        this.inputs = inputs == null || inputs.isEmpty()
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(inputs));
    }

    public Player getPlayer() { return player; }
    public String getMenuId() { return menuId; }
    public String getAction() { return action; }
    public Map<String, Object> getState() { return state; }
    public DialogEngine getEngine() { return engine; }
    public Map<String, Object> getInputs() { return inputs; }
    public Map<String, Object> inputs() { return inputs; }

    public String inputText(String key) { return textValue(inputs, key); }
    public Boolean inputBoolean(String key) { return booleanValue(inputs, key); }
    public Float inputFloat(String key) { return floatValue(inputs, key); }
    public Integer inputInt(String key) { return intValue(inputs, key); }

    static String textValue(Map<String, Object> map, String key) {
        if (map == null || key == null) return null;
        Object value = map.get(key);
        if (value == null) return null;
        return value instanceof String s ? s : String.valueOf(value);
    }

    static Boolean booleanValue(Map<String, Object> map, String key) {
        if (map == null || key == null) return null;
        Object value = map.get(key);
        if (value == null) return null;
        if (value instanceof Boolean b) return b;
        if (value instanceof Number n) return n.doubleValue() != 0.0;
        if (value instanceof String s) {
            String norm = s.trim().toLowerCase(Locale.ROOT);
            if ("true".equals(norm) || "1".equals(norm)) return Boolean.TRUE;
            if ("false".equals(norm) || "0".equals(norm)) return Boolean.FALSE;
        }
        return null;
    }

    static Float floatValue(Map<String, Object> map, String key) {
        if (map == null || key == null) return null;
        Object value = map.get(key);
        if (value == null) return null;
        if (value instanceof Number n) {
            float f = n.floatValue();
            return Float.isFinite(f) ? f : null;
        }
        if (value instanceof String s) {
            try {
                float f = Float.parseFloat(s.trim());
                return Float.isFinite(f) ? f : null;
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    static Integer intValue(Map<String, Object> map, String key) {
        if (map == null || key == null) return null;
        Object value = map.get(key);
        if (value == null) return null;
        if (value instanceof Integer || value instanceof Long || value instanceof Short || value instanceof Byte) {
            return ((Number) value).intValue();
        }
        if (value instanceof Number n) {
            float f = n.floatValue();
            return Float.isFinite(f) ? Math.round(f) : null;
        }
        if (value instanceof String s) {
            String trimmed = s.trim();
            try {
                return Integer.parseInt(trimmed);
            } catch (NumberFormatException ignored) {
                try {
                    float f = Float.parseFloat(trimmed);
                    return Float.isFinite(f) ? Math.round(f) : null;
                } catch (NumberFormatException ignored2) {
                    return null;
                }
            }
        }
        return null;
    }

    @Override
    public boolean isCancelled() { return cancelled; }

    @Override
    public void setCancelled(boolean cancel) { this.cancelled = cancel; }

    @Override
    public HandlerList getHandlers() { return HANDLERS; }

    public static HandlerList getHandlerList() { return HANDLERS; }
}
