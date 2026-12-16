package dev.kowa.wayfinder.map;

import dev.kowa.dialogapi.pack.DialogFonts;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

/** Per-player personal waypoint persistence backed by the player's {@link PersistentDataContainer}. */
public final class WaypointStore {

    public static final int MAX_NAME_LENGTH = 20;

    public record Waypoint(String world, int x, int y, int z, String name) {}

    private final NamespacedKey worldKey;
    private final NamespacedKey xKey;
    private final NamespacedKey yKey;
    private final NamespacedKey zKey;
    private final NamespacedKey nameKey;

    public WaypointStore(Plugin plugin) {
        this.worldKey = new NamespacedKey(plugin, "waypoint_world");
        this.xKey = new NamespacedKey(plugin, "waypoint_x");
        this.yKey = new NamespacedKey(plugin, "waypoint_y");
        this.zKey = new NamespacedKey(plugin, "waypoint_z");
        this.nameKey = new NamespacedKey(plugin, "waypoint_name");
    }

    public static String sanitizeName(String raw) {
        String normalized = DialogFonts.normalizeText(raw == null ? "" : raw).trim();
        if (normalized.length() > MAX_NAME_LENGTH) normalized = normalized.substring(0, MAX_NAME_LENGTH).trim();
        if (normalized.isEmpty()) normalized = "WAYPOINT";
        return normalized;
    }

    public Waypoint save(Player player, String rawName) {
        if (player == null) return null;
        Location loc = player.getLocation();
        World world = loc != null && loc.getWorld() != null ? loc.getWorld() : player.getWorld();
        String worldName = world != null && world.getName() != null ? world.getName() : "world";
        int x = loc != null ? loc.getBlockX() : 0;
        int y = loc != null ? loc.getBlockY() : 0;
        int z = loc != null ? loc.getBlockZ() : 0;
        String name = sanitizeName(rawName);
        Waypoint waypoint = new Waypoint(worldName, x, y, z, name);
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.set(worldKey, PersistentDataType.STRING, waypoint.world());
        pdc.set(xKey, PersistentDataType.INTEGER, waypoint.x());
        pdc.set(yKey, PersistentDataType.INTEGER, waypoint.y());
        pdc.set(zKey, PersistentDataType.INTEGER, waypoint.z());
        pdc.set(nameKey, PersistentDataType.STRING, waypoint.name());
        return waypoint;
    }

    public Waypoint load(Player player) {
        if (player == null) return null;
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        if (!pdc.has(worldKey, PersistentDataType.STRING)
            || !pdc.has(xKey, PersistentDataType.INTEGER)
            || !pdc.has(yKey, PersistentDataType.INTEGER)
            || !pdc.has(zKey, PersistentDataType.INTEGER)) {
            return null;
        }
        String world = pdc.get(worldKey, PersistentDataType.STRING);
        Integer x = pdc.get(xKey, PersistentDataType.INTEGER);
        Integer y = pdc.get(yKey, PersistentDataType.INTEGER);
        Integer z = pdc.get(zKey, PersistentDataType.INTEGER);
        if (world == null || x == null || y == null || z == null) return null;
        String rawName = pdc.get(nameKey, PersistentDataType.STRING);
        return new Waypoint(world, x, y, z, sanitizeName(rawName));
    }

    public void clear(Player player) {
        if (player == null) return;
        PersistentDataContainer pdc = player.getPersistentDataContainer();
        pdc.remove(worldKey);
        pdc.remove(xKey);
        pdc.remove(yKey);
        pdc.remove(zKey);
        pdc.remove(nameKey);
    }
}
