package dev.kowa.dialogapi.api;

import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.*;
import dev.kowa.dialogapi.pack.host.PackHost;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.*;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.nbt.api.BinaryTagHolder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.*;
import java.util.function.*;
import java.util.logging.Logger;
import java.util.stream.Stream;

/** Core public service for DialogAPI consumer plugins ({@code depend: [DialogAPI]}). */
public final class DialogEngine {

    public record MenuContext(Player player, String menuId, Map<String, Object> state, SpriteAtlas atlas, boolean packLoaded, long frameTick) {
        public MenuContext(Player player, String menuId, Map<String, Object> state, SpriteAtlas atlas, boolean packLoaded) {
            this(player, menuId, state, atlas, packLoaded, 0L);
        }
    }
    public record ClickContext(Player player, String menuId, String action, Map<String, Object> state, DialogEngine engine) {}
    public record PackInfo(String sha1Hex, byte[] sha1Bytes, int fileCount, int zipBytes, String hostId, String hostSummary, boolean ready) {}

    @FunctionalInterface public interface MenuRenderer { PixelCanvas render(MenuContext ctx); }
    @FunctionalInterface public interface FallbackRenderer { Dialog renderFallback(MenuContext ctx); }
    @FunctionalInterface public interface ClickHandler { void onClick(ClickContext ctx); }

    /** Lock-free O(1) array-indexed dialog cache for fixed-slot menus (~2-5 ns lookup, zero allocation). */
    public static final class IndexedCache {
        private volatile AtomicReferenceArray<Dialog> slots;
        public IndexedCache(int size) { this.slots = new AtomicReferenceArray<>(size); }
        public Dialog get(int slot) { return slots.getOpaque(slot); }
        public void put(int slot, Dialog dialog) { slots.setRelease(slot, dialog); }
        public void clear() { this.slots = new AtomicReferenceArray<>(slots.length()); }
    }

    /** Fluent helper passed to plugin asset contributors during unified pack compilation. */
    public static final class AssetRegistrar {
        private final SpriteAtlas atlas;
        private final Map<String, byte[]> extraFiles;
        public AssetRegistrar(SpriteAtlas atlas, Map<String, byte[]> extra) { this.atlas = atlas; this.extraFiles = extra; }
        public SpriteAtlas atlas() { return atlas; }
        public AssetRegistrar icon(String id, BufferedImage img) { atlas.registerIcon(id, img); return this; }
        public AssetRegistrar iconSheet(Class<?> anchor, String path, int cw, int ch, String... ids) { atlas.registerIconSheet(PackIO.loadResourcePng(anchor, path).image(), cw, ch, ids); return this; }
        public AssetRegistrar animatedStrip(String idPrefix, Class<?> anchor, String resourcePath, int frameW, int frameH) { atlas.registerAnimatedStrip(idPrefix, PackIO.loadResourcePng(anchor, resourcePath).image(), frameW, frameH); return this; }
        public AssetRegistrar standalone(String id, BufferedImage img, int... ys) { atlas.registerStandalone(id, img, null, ys); return this; }
        public AssetRegistrar standalonePng(Class<?> anchor, String path, String id, int... ys) { atlas.registerStandalone(id, PackIO.loadResourcePng(anchor, path), ys); return this; }
        public AssetRegistrar hitbox(String id, int w, int h, int... ys) { atlas.registerHitbox(id, w, h, ys); return this; }
        public AssetRegistrar bars(int... ys) { atlas.registerBars(ys); return this; }
        public AssetRegistrar iconYs(int... ys) { atlas.registerIconYs(ys); return this; }
        public AssetRegistrar iconYRange(int minY, int maxY) { atlas.registerIconYRange(minY, maxY); return this; }
        public AssetRegistrar rawFile(String path, byte[] bytes) { extraFiles.put(path, bytes); return this; }
    }

    private static final BinaryTagHolder CLOSE_NBT = PixelCanvas.actionTag("close");
    private record RegisteredMenu(MenuRenderer renderer, ClickHandler click, FallbackRenderer fallback, Consumer<Player> onClose, int refreshTicks, Map<String, Object> stateDefaults, boolean hideFooter) {
        public RegisteredMenu(MenuRenderer renderer, ClickHandler click, FallbackRenderer fallback, Consumer<Player> onClose) {
            this(renderer, click, fallback, onClose, 0, Map.of(), true);
        }
    }

    private static Map<String, Object> copyStateDefaults(Map<String, Object> defaults) {
        return defaults == null || defaults.isEmpty() ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(defaults));
    }
    private record ActiveSession(String menuId, Map<String, Object> state, Set<String> allowedActions, Player player) {}

    /**
     * Pure-Java per-session live refresh scheduler and frame deduplicator, unit-testable without a Paper server.
     */
    public static final class LiveRefreshTracker {
        private int refreshTicks;
        private long frameTick;
        private long nextRefreshTick;
        private String lastSignature;

        public LiveRefreshTracker(int refreshTicks) {
            this.refreshTicks = normalizeRefreshTicks(refreshTicks);
            this.nextRefreshTick = this.refreshTicks;
        }

        public LiveRefreshTracker(int refreshTicks, long nextRefreshTick, String lastSignature) {
            this.refreshTicks = normalizeRefreshTicks(refreshTicks);
            this.nextRefreshTick = nextRefreshTick;
            this.lastSignature = lastSignature;
        }

        public synchronized int refreshTicks() { return refreshTicks; }
        public synchronized long frameTick() { return frameTick; }
        public synchronized long nextRefreshTick() { return nextRefreshTick; }
        public synchronized String lastSignature() { return lastSignature; }
        public synchronized boolean isDue(long currentTick) { return currentTick >= nextRefreshTick; }

        public synchronized long beginRefresh(long currentTick) {
            frameTick++;
            nextRefreshTick = currentTick + refreshTicks;
            return frameTick;
        }

        public synchronized void scheduleNext(long currentTick) {
            nextRefreshTick = currentTick + refreshTicks;
        }

        public synchronized boolean shouldEmit(String signature) {
            if (Objects.equals(signature, lastSignature)) return false;
            lastSignature = signature;
            return true;
        }

        public synchronized boolean recordsSignature(String signature) {
            return shouldEmit(signature);
        }
    }

    private final Plugin plugin;
    private final Path menusDir, assetsDir, packDir;
    private final Map<String, Consumer<AssetRegistrar>> assets = Collections.synchronizedMap(new LinkedHashMap<>());
    private volatile Map<String, YamlMenu> yamlMenus = Map.of();
    private final Map<String, RegisteredMenu> menus = new ConcurrentHashMap<>();
    private final Map<String, ClickHandler> callbacks = new ConcurrentHashMap<>();
    private final Map<String, Runnable> prewarmers = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<UUID, ActiveSession> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, LiveRefreshTracker> liveSessions = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> packLoaded = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Object, Dialog> pinnedCache = new ConcurrentHashMap<>(64);
    private final ConcurrentHashMap<Object, Dialog> dialogCache = new ConcurrentHashMap<>(256);
    private final ConcurrentHashMap<String, Dialog> liveDialogCache = new ConcurrentHashMap<>(128);
    private final AtomicLong cacheHits = new AtomicLong(), cacheMisses = new AtomicLong(), packGeneration = new AtomicLong();
    private final AtomicLong liveTickClock = new AtomicLong();
    private final Set<UUID> refreshingLive = ConcurrentHashMap.newKeySet();

    private volatile ResourcePackBuilder.BuiltPack builtPack;
    private volatile Path stagedZipPath;
    private volatile PackHost packHost;
    private volatile ActionButton hiddenExit, visibleExit;
    private volatile BukkitTask liveRefreshTask;
    private volatile int maxCacheEntries = 1024;
    private volatile boolean started;

    public DialogEngine(Plugin plugin) {
        this.plugin = plugin;
        Path data = plugin.getDataFolder().toPath();
        menusDir = data.resolve("menus"); assetsDir = data.resolve("assets"); packDir = data.resolve("pack");
    }

    private FileConfiguration config() {
        try { FileConfiguration c = plugin.getConfig(); if (c != null) return c; } catch (Throwable ignored) {}
        return new YamlConfiguration();
    }

    private Logger logger() {
        try { Logger l = plugin.getLogger(); if (l != null) return l; } catch (Throwable ignored) {}
        return Logger.getLogger("DialogAPI");
    }

    private static boolean fireEvent(org.bukkit.event.Event event) {
        try {
            if (Bukkit.getServer() == null) return true;
            Bukkit.getPluginManager().callEvent(event);
            return !(event instanceof org.bukkit.event.Cancellable c) || !c.isCancelled();
        } catch (Throwable ignored) {
            return true;
        }
    }

    public void initAndAttachHost() {
        try {
            Files.createDirectories(menusDir); Files.createDirectories(assetsDir); Files.createDirectories(packDir);
            try (Stream<Path> s = Files.list(menusDir)) { if (s.noneMatch(p -> p.getFileName().toString().endsWith(".yml"))) seedMenuYaml(plugin, "menus/welcome.yml", "welcome.yml"); }
        } catch (IOException ex) { logger().warning("Init folders failed: " + ex.getMessage()); }
        packHost = PackHost.resolve(plugin, config().getString("pack.hosting", "auto"), this::ensurePackStaged);
    }

    public synchronized Path ensurePackStaged() { if (stagedZipPath == null || !Files.isRegularFile(stagedZipPath)) rebuildInternal(false); return stagedZipPath; }

    public synchronized void finalizeStartup() {
        if (started) return;
        rebuildInternal(false); started = true;
        if (packHost != null && builtPack != null) packHost.start(builtPack, stagedZipPath);
        String version = "?";
        try { version = plugin.getPluginMeta().getVersion(); } catch (Throwable ignored) {}
        logger().info("DialogAPI v" + version + " ready (host="
            + (packHost != null ? packHost.statusSummary() : "none") + ", " + builtPack.fileCount() + " files, "
            + (builtPack.zipBytes().length / 1024) + " KB ZIP, " + yamlMenus.size() + " menus, SHA-1 " + builtPack.sha1Hex().substring(0, 10) + ")");
    }

    public synchronized void shutdown() {
        cancelLiveTask();
        liveSessions.clear();
        if (packHost != null) packHost.stop();
        sessions.clear(); packLoaded.clear(); pinnedCache.clear(); dialogCache.clear(); liveDialogCache.clear();
    }
    public void registerAssets(String ns, Consumer<AssetRegistrar> c) { assets.put(ns.toLowerCase(Locale.ROOT), c); }
    public void registerMenu(String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose) {
        registerMenu(id, r, h, f, onClose, Map.of(), true);
    }
    public void registerMenu(String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter) {
        menus.put(id.toLowerCase(Locale.ROOT), new RegisteredMenu(r, h, f, onClose, 0, copyStateDefaults(stateDefaults), hideFooter));
    }
    public void registerLiveMenu(String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose) {
        registerLiveMenu(id, refreshTicks, r, h, f, onClose, Map.of(), true);
    }
    public void registerLiveMenu(String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter) {
        menus.put(id.toLowerCase(Locale.ROOT), new RegisteredMenu(r, h, f, onClose, normalizeRefreshTicks(refreshTicks), copyStateDefaults(stateDefaults), hideFooter));
    }
    public void registerCallback(String id, ClickHandler h) { callbacks.put(id.toLowerCase(Locale.ROOT), h); }
    public void registerPrewarmer(String ns, Runnable r) { prewarmers.put(ns.toLowerCase(Locale.ROOT), r); }

    public static int normalizeRefreshTicks(int rawRefreshTicks) {
        return rawRefreshTicks <= 0 ? 5 : Math.max(5, rawRefreshTicks);
    }

    /** Builds the refreshed built-in live placeholders from a player without throwing on headless/proxy players. */
    public static Map<String, Object> buildLivePlaceholders(Player player, long frameTick) {
        Map<String, Object> out = new LinkedHashMap<>();
        String name = "";
        int ping = 0;
        String worldName = "", biome = "", facing = "";
        int bx = 0, by = 0, bz = 0;
        if (player != null) {
            try { Object n = player.getName(); if (n != null) name = String.valueOf(n); } catch (Throwable ignored) {}
            try { ping = player.getPing(); } catch (Throwable ignored) {}
            try {
                Location loc = player.getLocation();
                if (loc != null) {
                    bx = loc.getBlockX(); by = loc.getBlockY(); bz = loc.getBlockZ();
                    facing = cardinalFacing(loc.getYaw());
                    try {
                        World w = loc.getWorld();
                        if (w != null) {
                            try { Object n = w.getName(); if (n != null) worldName = String.valueOf(n); } catch (Throwable ignored) {}
                            try {
                                var b = w.getBiome(loc);
                                if (b != null && b.getKey() != null) biome = b.getKey().getKey();
                            } catch (Throwable ignored) {}
                        }
                    } catch (Throwable ignored) {}
                }
            } catch (Throwable ignored) {}
        }
        int online;
        try { online = Bukkit.getOnlinePlayers().size(); }
        catch (Throwable ignored) { online = player != null ? 1 : 0; }
        out.put("player", name);
        out.put("ping", ping);
        out.put("online", online);
        out.put("world", worldName);
        out.put("x", bx);
        out.put("y", by);
        out.put("z", bz);
        out.put("biome", biome);
        out.put("facing", facing);
        out.put("tick", frameTick);
        return out;
    }

    public static Map<String, Object> buildLivePlaceholders(Player player) { return buildLivePlaceholders(player, 0L); }

    private static String cardinalFacing(float yaw) {
        String[] dirs = {"S", "SW", "W", "NW", "N", "NE", "E", "SE"};
        float norm = ((yaw % 360f) + 360f) % 360f;
        int idx = Math.floorMod(Math.round(norm / 45f), 8);
        return dirs[idx];
    }

    /** Serializes a compiled Adventure component into a deterministic frame signature string. */
    public static String computeFrameSignature(Component component) {
        if (component == null) return "";
        try { return GsonComponentSerializer.gson().serialize(component); }
        catch (Throwable ex) { return String.valueOf(component); }
    }

    /** Compiles a canvas and returns its deterministic frame signature for live deduplication. */
    public static String computeCanvasSignature(PixelCanvas canvas) {
        if (canvas == null) return "";
        return computeFrameSignature(canvas.compile());
    }

    public void seedMenuYaml(Plugin owner, String resPath, String fileName) {
        if (fileName == null || fileName.isBlank() || fileName.indexOf('/') >= 0 || fileName.indexOf('\\') >= 0
            || fileName.indexOf('\0') >= 0 || fileName.contains("..")) {
            throw new IllegalArgumentException("Invalid menu file name: " + fileName);
        }
        Path base = menusDir.toAbsolutePath().normalize();
        Path dest = base.resolve(fileName).normalize();
        if (!dest.startsWith(base) || dest.equals(base)) throw new IllegalArgumentException("Menu path escapes menus directory: " + fileName);
        if (Files.exists(dest)) return;
        try (InputStream in = owner.getResource(resPath)) { Files.createDirectories(menusDir); if (in != null) Files.copy(in, dest); }
        catch (IOException ex) { logger().warning("Could not seed " + fileName + ": " + ex.getMessage()); }
    }

    public void open(Player p, String menuId) { open(p, menuId, null); }
    public void open(Player p, Dialog dialog) { p.showDialog(dialog); }
    public void open(Player p, String menuId, Map<String, Object> state, Dialog dialog) {
        UUID uid = p.getUniqueId();
        sessions.put(uid, new ActiveSession(menuId.toLowerCase(Locale.ROOT), state, Set.of(), p));
        if (liveSessions.remove(uid) != null) stopLiveTaskIfEmpty();
        p.showDialog(dialog);
    }

    public void open(Player player, String menuId, Map<String, Object> initialState) {
        String id = menuId.toLowerCase(Locale.ROOT);
        YamlMenu yaml = yamlMenus.get(id); RegisteredMenu reg = menus.get(id);
        if (yaml == null && reg == null) throw new IllegalArgumentException("Unknown DialogAPI menu: " + menuId);
        int refreshTicks = reg != null && reg.refreshTicks() > 0 ? reg.refreshTicks() : (yaml != null ? yaml.refreshTicks() : 0);
        openInternal(player, id, yaml, reg, initialState, refreshTicks > 0 ? normalizeRefreshTicks(refreshTicks) : 0, refreshTicks > 0);
    }

    public void openLive(Player player, String menuId, Map<String, Object> initialState, int refreshTicks) {
        String id = menuId.toLowerCase(Locale.ROOT);
        YamlMenu yaml = yamlMenus.get(id); RegisteredMenu reg = menus.get(id);
        if (yaml == null && reg == null) throw new IllegalArgumentException("Unknown DialogAPI menu: " + menuId);
        int fallbackRefresh = reg != null && reg.refreshTicks() > 0 ? reg.refreshTicks() : (yaml != null ? yaml.refreshTicks() : 0);
        int effRefresh = refreshTicks > 0 ? normalizeRefreshTicks(refreshTicks)
            : (fallbackRefresh > 0 ? normalizeRefreshTicks(fallbackRefresh) : 5);
        openInternal(player, id, yaml, reg, initialState, effRefresh, true);
    }

    private void openInternal(Player player, String id, YamlMenu yaml, RegisteredMenu reg,
                              Map<String, Object> initialState, int refreshTicks, boolean live) {
        Map<String, Object> state = new LinkedHashMap<>();
        if (yaml != null) state.putAll(yaml.stateDefaults());
        if (reg != null) state.putAll(reg.stateDefaults());
        if (live) state.putAll(buildLivePlaceholders(player, 0L));
        try { state.put("player", player.getName()); } catch (Throwable ignored) { state.put("player", ""); }
        if (initialState != null) state.putAll(initialState);
        if (!fireEvent(new DialogOpenEvent(player, id, state, this))) return;
        boolean loaded = hasPackLoaded(player);
        SpriteAtlas atlas = atlas();
        MenuContext ctx = new MenuContext(player, id, state, atlas, loaded, 0L);
        Dialog dialog;
        Set<String> allowed = Set.of();
        String signature;
        if (!loaded && reg != null && reg.fallback() != null) {
            dialog = reg.fallback().renderFallback(ctx);
            signature = "fallback:" + String.valueOf(dialog);
        } else {
            PixelCanvas canvas = (reg != null && reg.renderer() != null) ? reg.renderer().render(ctx) : yaml.render(atlas, state);
            allowed = canvas.allowedActions();
            boolean hide = (reg != null && reg.renderer() != null ? reg.hideFooter() : (yaml != null && yaml.hideFooter())) && hideFooterEnabled();
            signature = canvas.fastSignature();
            dialog = compileOrReuseLiveDialog(canvas, signature, hide);
        }
        UUID uid = player.getUniqueId();
        sessions.put(uid, new ActiveSession(id, state, allowed, player));
        if (live && refreshTicks > 0) {
            LiveRefreshTracker tracker = new LiveRefreshTracker(refreshTicks, liveTickClock.get() + refreshTicks, signature);
            liveSessions.put(uid, tracker);
            ensureLiveTask();
        } else {
            liveSessions.remove(uid);
            stopLiveTaskIfEmpty();
        }
        player.showDialog(dialog);
    }

    /** Advances all active live sessions by one scheduler tick, rendering and pushing only changed frames. */
    public void tickLiveSessions() {
        long now = liveTickClock.incrementAndGet();
        if (liveSessions.isEmpty()) { stopLiveTaskIfEmpty(); return; }
        for (Map.Entry<UUID, LiveRefreshTracker> entry : liveSessions.entrySet()) {
            UUID uid = entry.getKey();
            LiveRefreshTracker tracker = entry.getValue();
            ActiveSession session = sessions.get(uid);
            if (session == null) { liveSessions.remove(uid, tracker); continue; }
            if (!tracker.isDue(now)) continue;
            if (!refreshingLive.add(uid)) continue;
            try {
                refreshLiveSession(uid, session, tracker, now);
            } catch (Throwable ex) {
                try { logger().warning("Live refresh failed for " + session.menuId() + ": " + ex.getMessage()); } catch (Throwable ignored) {}
            } finally {
                refreshingLive.remove(uid);
            }
        }
        stopLiveTaskIfEmpty();
    }

    private void refreshLiveSession(UUID uid, ActiveSession session, LiveRefreshTracker tracker, long now) {
        long frameTick = tracker.beginRefresh(now);
        Player player = session.player();
        Map<String, Object> state = session.state();
        String id = session.menuId();
        YamlMenu yaml = yamlMenus.get(id);
        RegisteredMenu reg = menus.get(id);
        boolean javaRendered = reg != null && reg.renderer() != null;
        if (javaRendered) {
            state.put("tick", frameTick);
        } else {
            state.putAll(buildLivePlaceholders(player, frameTick));
        }
        boolean loaded = hasPackLoaded(player);
        SpriteAtlas atlas = atlas();
        MenuContext ctx = new MenuContext(player, id, state, atlas, loaded, frameTick);
        if (!loaded && reg != null && reg.fallback() != null) {
            Dialog dialog = reg.fallback().renderFallback(ctx);
            String signature = "fallback:" + String.valueOf(dialog);
            if (tracker.shouldEmit(signature)) {
                sessions.put(uid, new ActiveSession(id, state, session.allowedActions(), player));
                player.showDialog(dialog);
            }
            return;
        }
        PixelCanvas canvas = javaRendered ? reg.renderer().render(ctx) : yaml.render(atlas, state);
        String signature = canvas.fastSignature();
        if (!tracker.shouldEmit(signature)) return;
        Set<String> allowed = canvas.allowedActions();
        boolean hide = (javaRendered ? reg.hideFooter() : (yaml != null && yaml.hideFooter())) && hideFooterEnabled();
        Dialog dialog = compileOrReuseLiveDialog(canvas, signature, hide);
        sessions.put(uid, new ActiveSession(id, state, allowed, player));
        player.showDialog(dialog);
    }

    private Dialog compileOrReuseLiveDialog(PixelCanvas canvas, String signature, boolean hideFooter) {
        String key = (hideFooter ? "H:" : "V:") + signature;
        Dialog cached = liveDialogCache.get(key);
        if (cached != null) {
            cacheHits.incrementAndGet();
            return cached;
        }
        cacheMisses.incrementAndGet();
        Dialog compiled = compileCanvas(canvas, hideFooter);
        if (compiled != null) {
            if (liveDialogCache.size() >= Math.max(256, maxCacheEntries)) liveDialogCache.clear();
            liveDialogCache.put(key, compiled);
        }
        return compiled;
    }

    private synchronized void ensureLiveTask() {
        if (liveRefreshTask != null) return;
        try {
            liveRefreshTask = Bukkit.getScheduler().runTaskTimer(plugin, this::tickLiveSessions, 1L, 1L);
        } catch (Throwable ignored) {
            liveRefreshTask = null;
        }
    }

    private synchronized void stopLiveTaskIfEmpty() {
        if (!liveSessions.isEmpty()) return;
        cancelLiveTask();
    }

    private synchronized void cancelLiveTask() {
        BukkitTask task = liveRefreshTask;
        liveRefreshTask = null;
        if (task != null) {
            try { task.cancel(); } catch (Throwable ignored) {}
        }
    }

    public void close(Player p) { p.closeDialog(); cleanupSession(p); }
    public void handlePlayerQuit(Player p) { cleanupSession(p); packLoaded.remove(p.getUniqueId()); }
    public void markPackLoaded(UUID id, boolean loaded) { packLoaded.put(id, loaded); }

    public void cleanupSession(Player p) {
        UUID uid = p.getUniqueId();
        ActiveSession prev = sessions.remove(uid);
        liveSessions.remove(uid);
        stopLiveTaskIfEmpty();
        if (prev != null) {
            fireEvent(new DialogCloseEvent(p, prev.menuId(), prev.state(), this));
            RegisteredMenu reg = menus.get(prev.menuId()); if (reg != null && reg.onClose() != null) reg.onClose().accept(p);
        }
    }

    public void handleClickAction(Player p, String action) {
        ActiveSession session = sessions.get(p.getUniqueId());
        if ("close".equals(action)) {
            if (session != null && !fireEvent(new DialogClickEvent(p, session.menuId(), action, session.state(), this))) return;
            close(p);
            return;
        }
        if (session == null || "noop".equals(action)) return;
        if (!fireEvent(new DialogClickEvent(p, session.menuId(), action, session.state(), this))) return;
        RegisteredMenu reg = menus.get(session.menuId());
        ClickContext ctx = new ClickContext(p, session.menuId(), action, session.state(), this);
        if (reg != null && reg.click() != null) { reg.click().onClick(ctx); return; }
        if (!session.allowedActions().contains(action)) return;
        boolean rerender = false;
        for (String part : action.split(";")) {
            String act = part.trim();
            if (act.isEmpty() || "noop".equals(act)) continue;
            if ("close".equals(act)) { close(p); return; }
            if (act.startsWith("open_menu:") || act.startsWith("open:")) { open(p, act.substring(act.indexOf(':') + 1).trim()); return; }
            if (act.startsWith("set_state:")) {
                int eq = act.indexOf('=');
                if (eq > 10) { ctx.state().put(act.substring(10, eq).trim(), YamlMenu.resolve(act.substring(eq + 1).trim(), ctx.state())); rerender = true; }
            } else if (act.startsWith("command:")) p.performCommand(DialogFonts.normalizeText(YamlMenu.resolve(act.substring(8).trim(), ctx.state())));
            else if (act.startsWith("console:")) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), DialogFonts.normalizeText(YamlMenu.resolve(act.substring(8).trim(), ctx.state())));
            else if (act.startsWith("callback:")) { ClickHandler cb = callbacks.get(act.substring(9).trim().toLowerCase(Locale.ROOT)); if (cb != null) cb.onClick(ctx); }
        }
        if (rerender) open(p, ctx.menuId(), ctx.state());
    }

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

    public PixelCanvas renderYamlMenu(String menuId, Map<String, Object> state) {
        YamlMenu m = yamlMenus.get(menuId.toLowerCase(Locale.ROOT));
        if (m == null) throw new IllegalArgumentException("Unknown YAML menu: " + menuId);
        return m.render(atlas(), state);
    }

    public void pinDialog(Object key, Dialog dialog) { pinnedCache.put(key, dialog); }

    public Dialog getOrCompile(Object key, Supplier<Dialog> compiler) {
        Dialog cached = pinnedCache.getOrDefault(key, dialogCache.get(key));
        if (cached != null) { cacheHits.incrementAndGet(); return cached; }
        cacheMisses.incrementAndGet();
        if (dialogCache.size() >= maxCacheEntries) dialogCache.clear();
        return dialogCache.computeIfAbsent(key, k -> compiler.get());
    }

    public synchronized void rebuildPack() { rebuildInternal(true); }
    public synchronized void reloadAll() { plugin.reloadConfig(); rebuildInternal(true); }

    private void rebuildInternal(boolean notifyHost) {
        FileConfiguration cfg = config();
        Logger log = logger();
        maxCacheEntries = Math.max(64, cfg.getInt("cache.max-entries", 1024));
        Map<String, YamlMenu> loaded = new LinkedHashMap<>();
        if (Files.isDirectory(menusDir)) try (Stream<Path> walk = Files.list(menusDir)) {
            walk.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".yml")).sorted()
                .forEach(p -> { try { YamlMenu m = YamlMenu.load(p); loaded.put(m.id(), m); }
                    catch (Exception ex) { log.warning("Failed loading " + p.getFileName() + ": " + ex.getMessage()); } });
        } catch (IOException ex) { log.warning("Failed scanning menus dir: " + ex.getMessage()); }
        yamlMenus = Map.copyOf(loaded);
        Map<String, byte[]> extra = new LinkedHashMap<>();
        List<Consumer<SpriteAtlas>> contribs = new ArrayList<>();
        synchronized (assets) { for (Consumer<AssetRegistrar> c : assets.values()) contribs.add(a -> c.accept(new AssetRegistrar(a, extra))); }
        for (YamlMenu m : loaded.values()) contribs.add(m::contributeToAtlas);

        builtPack = ResourcePackBuilder.build(new ResourcePackBuilder.Options(cfg.getBoolean("pack.disable-menu-blur", true),
            cfg.getBoolean("pack.transparent-menu-backdrop", true), cfg.getBoolean("pack.include-chrome-shaders", true)), assetsDir, contribs, extra);
        pinnedCache.clear(); dialogCache.clear(); liveDialogCache.clear(); packGeneration.incrementAndGet();
        try { stagedZipPath = ResourcePackBuilder.writeToDirectory(builtPack, packDir); } catch (IOException ex) { log.severe("Failed writing pack zip: " + ex.getMessage()); }

        String mode = cfg.getString("pack.hosting", "auto");
        if (packHost == null || !packHost.id().equals(PackHost.resolveId(mode))) {
            if (packHost != null) packHost.stop();
            packHost = PackHost.resolve(plugin, mode, this::ensurePackStaged);
            if (started || notifyHost) packHost.start(builtPack, stagedZipPath);
        } else if (notifyHost) packHost.onPackRebuilt(builtPack, stagedZipPath);

        if (cfg.getBoolean("cache.prewarm", true)) synchronized (prewarmers) {
            for (Runnable r : prewarmers.values()) try { r.run(); } catch (Throwable ex) { log.warning("Prewarmer: " + ex.getMessage()); }
        }
    }

    /** Returns the lower-case id of the menu the player currently has an active DialogAPI session for, or null. */
    public String activeMenuId(Player p) {
        ActiveSession session = p == null ? null : sessions.get(p.getUniqueId());
        return session == null ? null : session.menuId();
    }

    /** Returns a snapshot of the player's active session state, or null when no session is active. */
    public Map<String, Object> sessionState(Player p) {
        ActiveSession session = p == null ? null : sessions.get(p.getUniqueId());
        return session == null ? null : new LinkedHashMap<>(session.state());
    }

    /** Updates one session state key and immediately re-renders the active menu. */
    public boolean setSessionState(Player p, String key, Object value) {
        ActiveSession session = p == null ? null : sessions.get(p.getUniqueId());
        if (session == null) return false;
        session.state().put(key, value);
        return refreshActive(p);
    }

    /** Removes one session state key and immediately re-renders the active menu. */
    public boolean removeSessionState(Player p, String key) {
        ActiveSession session = p == null ? null : sessions.get(p.getUniqueId());
        if (session == null) return false;
        session.state().remove(key);
        return refreshActive(p);
    }

    /** Re-renders and pushes the player's active menu with its current state. */
    public boolean refreshActive(Player p) {
        if (p == null) return false;
        UUID uid = p.getUniqueId();
        ActiveSession session = sessions.get(uid);
        if (session == null) return false;
        LiveRefreshTracker tracker = liveSessions.get(uid);
        if (tracker != null) {
            refreshLiveSession(uid, session, tracker, liveTickClock.get());
            return true;
        }
        String id = session.menuId();
        YamlMenu yaml = yamlMenus.get(id);
        RegisteredMenu reg = menus.get(id);
        boolean loaded = hasPackLoaded(p);
        SpriteAtlas atlas = atlas();
        MenuContext ctx = new MenuContext(p, id, session.state(), atlas, loaded, 0L);
        Dialog dialog;
        Set<String> allowed;
        if (!loaded && reg != null && reg.fallback() != null) {
            dialog = reg.fallback().renderFallback(ctx);
            allowed = session.allowedActions();
        } else {
            PixelCanvas canvas = (reg != null && reg.renderer() != null) ? reg.renderer().render(ctx) : yaml.render(atlas, session.state());
            allowed = canvas.allowedActions();
            boolean hide = (reg != null && reg.renderer() != null ? reg.hideFooter() : (yaml != null && yaml.hideFooter())) && hideFooterEnabled();
            dialog = compileCanvas(canvas, hide);
        }
        sessions.put(uid, new ActiveSession(id, session.state(), allowed, p));
        p.showDialog(dialog);
        return true;
    }

    public PackHost packHost() { return packHost; }
    public boolean hideFooterEnabled() { return config().getBoolean("pack.include-chrome-shaders", true); }
    public boolean hasPackLoaded(Player p) { return packLoaded.getOrDefault(p.getUniqueId(), packHost != null && packHost.defaultAssumedLoaded()); }
    public void sendPack(Player p) { if (packHost != null) packHost.sendToPlayer(p); }
    public boolean isPackReady() { return builtPack != null; }
    public SpriteAtlas atlas() { if (builtPack == null) ensurePackStaged(); return builtPack.atlas(); }
    public int cachedDialogCount() { return pinnedCache.size() + dialogCache.size(); }
    public long cacheHits() { return cacheHits.get(); }
    public long cacheMisses() { return cacheMisses.get(); }
    public long packGeneration() { return packGeneration.get(); }
    public int activeSessionCount() { return sessions.size(); }
    public int activeLiveSessionCount() { return liveSessions.size(); }
    public boolean isLiveRefreshTaskActive() { return liveRefreshTask != null; }
    public void recordCacheHit(boolean hit) { if (hit) cacheHits.incrementAndGet(); else cacheMisses.incrementAndGet(); }
    public Set<String> menuIds() { Set<String> s = new LinkedHashSet<>(yamlMenus.keySet()); s.addAll(menus.keySet()); return Collections.unmodifiableSet(s); }
    public PackInfo packInfo() {
        ResourcePackBuilder.BuiltPack bp = builtPack; PackHost h = packHost;
        return bp == null ? new PackInfo("", new byte[0], 0, 0, "none", "uninitialized", false)
            : new PackInfo(bp.sha1Hex(), bp.sha1Bytes(), bp.fileCount(), bp.zipBytes().length, h != null ? h.id() : "none", h != null ? h.statusSummary() : "none", true);
    }
}
