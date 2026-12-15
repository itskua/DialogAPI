package dev.kowa.wayfinder;

import dev.kowa.dialogapi.DialogAPI;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.wayfinder.map.TerrainSampler;
import dev.kowa.wayfinder.map.WayfinderMenu;
import dev.kowa.wayfinder.map.WaypointStore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Standalone Wayfinder live interactive world map & radar consumer plugin powered by DialogAPI. */
public final class WayfinderPlugin extends JavaPlugin {

    private static final int DEFAULT_REFRESH_TICKS = 10;

    private record CachedBiome(UUID worldId, int bx, int bz, String biomeName) {}

    private final Map<UUID, WayfinderMenu.Session> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, CachedBiome> biomeCache = new ConcurrentHashMap<>();
    private WaypointStore waypointStore;
    private TerrainSampler terrainSampler;
    private WayfinderMenu menu;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        waypointStore = new WaypointStore(this);
        terrainSampler = new TerrainSampler(4096, 3000L);
        menu = new WayfinderMenu();

        DialogEngine engine = DialogAPI.engine();
        engine.registerAssets("wayfinder", WayfinderMenu::registerAssets);
        registerLiveMenu(engine);
        if (engine.isPackReady()) engine.rebuildPack();

        Bukkit.getPluginManager().registerEvents(new WayfinderListener(this), this);
        getLogger().info("Wayfinder v" + getPluginMeta().getVersion() + " enabled (powered by DialogAPI).");
    }

    @Override
    public void onDisable() {
        sessions.clear();
        biomeCache.clear();
    }

    private void registerLiveMenu(DialogEngine engine) {
        int refreshTicks = Math.max(5, getConfig().getInt("map.refresh-ticks", DEFAULT_REFRESH_TICKS));
        engine.registerLiveMenu(WayfinderMenu.MENU_ID, refreshTicks,
            ctx -> {
                WayfinderMenu.Session session = sessionFor(ctx.player());
                return menu.renderCanvas(ctx.atlas(), session, snapshotFor(ctx.player(), session), ctx.frameTick());
            },
            this::handleUiClick,
            ctx -> {
                WayfinderMenu.Session session = sessionFor(ctx.player());
                return menu.buildNativeFallback(session, snapshotFor(ctx.player(), session));
            },
            player -> sessions.remove(player.getUniqueId()));
    }

    private WayfinderMenu.Session sessionFor(Player player) {
        return sessions.computeIfAbsent(player.getUniqueId(), id -> menu.newSession(defaultZoom()));
    }

    private int defaultZoom() {
        return WayfinderMenu.clampZoom(getConfig().getInt("map.default-zoom", 2));
    }

    public void openMap(Player player) {
        sessions.put(player.getUniqueId(), menu.newSession(defaultZoom()));
        DialogAPI.engine().open(player, WayfinderMenu.MENU_ID);
    }

    private void handleUiClick(DialogEngine.ClickContext ctx) {
        Player player = ctx.player();
        WayfinderMenu.Session session = sessionFor(player);
        String action = ctx.action();
        if (action == null || action.isBlank()) return;
        switch (action) {
            case "waypoint:set" -> {
                WaypointStore.Waypoint existing = waypointStore.load(player);
                String name = existing != null ? existing.name() : "WAYPOINT";
                waypointStore.save(player, name);
            }
            case "waypoint:clear" -> waypointStore.clear(player);
            default -> { }
        }
        WayfinderMenu.Snapshot snap = snapshotFor(player, session);
        menu.applyAction(session, action, snap);
        try {
            DialogAPI.engine().open(player, WayfinderMenu.MENU_ID);
        } catch (Throwable ignored) {}
    }

    private WayfinderMenu.Snapshot snapshotFor(Player player, WayfinderMenu.Session session) {
        Location loc = player.getLocation();
        World world = loc != null && loc.getWorld() != null ? loc.getWorld() : player.getWorld();
        int px = loc != null ? loc.getBlockX() : 0;
        int py = loc != null ? loc.getBlockY() : 0;
        int pz = loc != null ? loc.getBlockZ() : 0;
        float yaw = loc != null ? loc.getYaw() : 0f;

        String realmTitle = getConfig().getString("realm.title", "WAYFINDER");
        String worldName = world != null && world.getName() != null ? world.getName() : "WORLD";
        String biomeName = "UNKNOWN";
        if (world != null && loc != null) {
            UUID worldIdForBiome = safeWorldId(world);
            CachedBiome cb = biomeCache.get(player.getUniqueId());
            if (cb != null && cb.worldId().equals(worldIdForBiome) && cb.bx() == px && cb.bz() == pz) {
                biomeName = cb.biomeName();
            } else {
                try {
                    var biome = world.getBiome(loc);
                    if (biome != null && biome.getKey() != null) {
                        biomeName = biome.getKey().getKey().replace('_', ' ').toUpperCase(Locale.ROOT);
                    }
                    biomeCache.put(player.getUniqueId(), new CachedBiome(worldIdForBiome, px, pz, biomeName));
                } catch (Throwable ignored) {}
            }
        }

        int onlineCount = 1;
        try {
            onlineCount = Math.max(1, Bukkit.getOnlinePlayers().size());
        } catch (Throwable ignored) {}

        int worldPlayerCount = 1;
        boolean showOthers = getConfig().getBoolean("map.show-other-players", true);
        List<WayfinderMenu.NearbyEntry> nearby = new ArrayList<>();
        try {
            UUID selfId = player.getUniqueId();
            UUID worldId = world != null ? safeWorldId(world) : null;
            for (Player other : Bukkit.getOnlinePlayers()) {
                if (other == null || selfId.equals(other.getUniqueId())) continue;
                World otherWorld = other.getWorld();
                if (worldId == null || otherWorld == null || !worldId.equals(safeWorldId(otherWorld))) continue;
                worldPlayerCount++;
                if (!showOthers) continue;
                Location ol = other.getLocation();
                if (ol == null) continue;
                double dx = ol.getX() - (loc != null ? loc.getX() : 0.0);
                double dz = ol.getZ() - (loc != null ? loc.getZ() : 0.0);
                double dist = Math.hypot(dx, dz);
                nearby.add(new WayfinderMenu.NearbyEntry(other.getUniqueId(), other.getName(),
                    ol.getBlockX(), ol.getBlockZ(), dist, WayfinderMenu.bearingFor(dx, dz)));
            }
        } catch (Throwable ignored) {}
        nearby.sort(java.util.Comparator.comparingDouble(WayfinderMenu.NearbyEntry::distanceBlocks)
            .thenComparing(e -> e.name() == null ? "" : e.name(), String.CASE_INSENSITIVE_ORDER));

        int pingMs = 0;
        try {
            pingMs = player.getPing();
        } catch (Throwable ignored) {}
        long worldTimeTicks = 0L;
        try {
            if (world != null) worldTimeTicks = world.getTime();
        } catch (Throwable ignored) {}
        int spawnX = px;
        int spawnZ = pz;
        try {
            if (world != null) {
                Location spawn = world.getSpawnLocation();
                if (spawn != null) {
                    spawnX = spawn.getBlockX();
                    spawnZ = spawn.getBlockZ();
                }
            }
        } catch (Throwable ignored) {}

        WaypointStore.Waypoint personalWaypoint = null;
        try {
            personalWaypoint = waypointStore.load(player);
        } catch (Throwable ignored) {}

        int[] terrainTiles = null;
        if (world != null) {
            try {
                terrainTiles = terrainSampler.sampleWorld(world, px + session.panX, pz + session.panZ,
                    WayfinderMenu.MAP_COLS, WayfinderMenu.MAP_ROWS, WayfinderMenu.clampZoom(session.zoom), session.mapLayer);
            } catch (Throwable ignored) {}
        }
        if (terrainTiles == null || terrainTiles.length < WayfinderMenu.MAP_COLS * WayfinderMenu.MAP_ROWS) {
            terrainTiles = new int[WayfinderMenu.MAP_COLS * WayfinderMenu.MAP_ROWS];
            Arrays.fill(terrainTiles, TerrainSampler.VOID_RGB);
        }

        return new WayfinderMenu.Snapshot(realmTitle, worldName, px, py, pz, yaw, biomeName,
            onlineCount, worldPlayerCount, pingMs, worldTimeTicks, spawnX, spawnZ, personalWaypoint,
            List.copyOf(nearby), terrainTiles);
    }

    private static UUID safeWorldId(World world) {
        try {
            UUID uid = world.getUID();
            if (uid != null) return uid;
        } catch (Throwable ignored) {}
        return UUID.nameUUIDFromBytes(("wayfinder-world:" + world.getName()).getBytes(java.nio.charset.StandardCharsets.UTF_8));
    }

    public void handlePlayerQuit(Player player) {
        if (player == null) return;
        sessions.remove(player.getUniqueId());
        biomeCache.remove(player.getUniqueId());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            if (!(sender instanceof Player player)) {
                sender.sendMessage(Component.text("Players only.", NamedTextColor.RED));
                return true;
            }
            openMap(player);
            return true;
        }

        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "waypoint" -> {
                if (!(sender instanceof Player player)) {
                    sender.sendMessage(Component.text("Players only.", NamedTextColor.RED));
                    return true;
                }
                if (args.length < 2) {
                    sender.sendMessage(Component.text("Usage: /map waypoint <set [name]|clear>", NamedTextColor.GRAY));
                    return true;
                }
                if ("set".equalsIgnoreCase(args[1])) {
                    String rawName = args.length >= 3 ? String.join(" ", Arrays.copyOfRange(args, 2, args.length)) : "WAYPOINT";
                    String name = DialogFonts.normalizeText(rawName);
                    if (name.length() > WaypointStore.MAX_NAME_LENGTH) name = name.substring(0, WaypointStore.MAX_NAME_LENGTH);
                    WaypointStore.Waypoint wp = waypointStore.save(player, name);
                    player.sendMessage(Component.text("[Wayfinder] ", TextColor.color(WayfinderMenu.RGB_ACCENT), TextDecoration.BOLD)
                        .append(Component.text("Personal waypoint saved: " + wp.name() + " (X " + wp.x() + " Y " + wp.y() + " Z " + wp.z() + ")",
                            NamedTextColor.GRAY)));
                } else if ("clear".equalsIgnoreCase(args[1])) {
                    waypointStore.clear(player);
                    WayfinderMenu.Session s = sessions.get(player.getUniqueId());
                    if (s != null && s.trackMode == WayfinderMenu.TrackMode.PERSONAL) {
                        s.trackMode = WayfinderMenu.TrackMode.NONE;
                        s.trackedPlayerId = null;
                    }
                    player.sendMessage(Component.text("[Wayfinder] Personal waypoint cleared.", NamedTextColor.YELLOW));
                } else {
                    sender.sendMessage(Component.text("Usage: /map waypoint <set [name]|clear>", NamedTextColor.GRAY));
                }
            }
            case "reload" -> {
                if (!admin(sender)) return true;
                reloadConfig();
                DialogEngine engine = DialogAPI.engine();
                registerLiveMenu(engine);
                engine.reloadAll();
                DialogEngine.PackInfo info = engine.packInfo();
                sender.sendMessage(Component.text("[Wayfinder] Reloaded config & DialogAPI pack via " + info.hostSummary()
                    + " (SHA-1 " + shortSha(info.sha1Hex()) + "...)", NamedTextColor.GREEN));
            }
            default -> sender.sendMessage(Component.text("Usage: /map [waypoint set [name]|waypoint clear|reload]", NamedTextColor.GRAY));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            String prefix = args[0].toLowerCase(Locale.ROOT);
            List<String> base = new ArrayList<>();
            base.add("waypoint");
            if (sender.hasPermission("wayfinder.admin")) base.add("reload");
            return base.stream().filter(x -> x.startsWith(prefix)).toList();
        }
        if (args.length == 2 && "waypoint".equalsIgnoreCase(args[0])) {
            String prefix = args[1].toLowerCase(Locale.ROOT);
            return List.of("set", "clear").stream().filter(x -> x.startsWith(prefix)).toList();
        }
        return List.of();
    }

    private static boolean admin(CommandSender sender) {
        if (sender.hasPermission("wayfinder.admin")) return true;
        sender.sendMessage(Component.text("No permission (wayfinder.admin).", NamedTextColor.RED));
        return false;
    }

    private static String shortSha(String sha) {
        if (sha == null) return "unknown";
        return sha.length() > 10 ? sha.substring(0, 10) : sha;
    }
}
