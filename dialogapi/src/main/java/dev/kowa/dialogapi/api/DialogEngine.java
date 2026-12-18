package dev.kowa.dialogapi.api;

import dev.kowa.dialogapi.api.dialog.DialogInputSpec;
import dev.kowa.dialogapi.api.dialog.DialogTypeSpec;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.menu.layout.PartialExpander;
import dev.kowa.dialogapi.pack.*;
import dev.kowa.dialogapi.pack.host.*;
import dev.kowa.dialogapi.platform.DialogPlatform;
import dev.kowa.dialogapi.platform.PaperDialogPlatform;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.command.CommandSender;
import org.bukkit.command.defaults.BukkitCommand;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.awt.image.BufferedImage;
import java.io.*;
import java.lang.reflect.Method;
import java.math.BigDecimal;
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
    public record ClickContext(Player player, String menuId, String action, Map<String, Object> state, DialogEngine engine, Map<String, Object> inputs) {
        public ClickContext {
            inputs = inputs == null || inputs.isEmpty() ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(inputs));
        }
        public ClickContext(Player player, String menuId, String action, Map<String, Object> state, DialogEngine engine) {
            this(player, menuId, action, state, engine, Map.of());
        }
        public String inputText(String key) { return DialogClickEvent.textValue(inputs, key); }
        public Boolean inputBoolean(String key) { return DialogClickEvent.booleanValue(inputs, key); }
        public Float inputFloat(String key) { return DialogClickEvent.floatValue(inputs, key); }
        public Integer inputInt(String key) { return DialogClickEvent.intValue(inputs, key); }
    }
    public record PackInfo(String sha1Hex, byte[] sha1Bytes, int fileCount, int zipBytes, String hostId, String hostSummary, boolean ready) {}

    /** Safe fallback dialog plus the exact action strings its buttons are permitted to dispatch. */
    public record FallbackView(Dialog dialog, Set<String> allowedActions) {
        public FallbackView {
            allowedActions = allowedActions == null ? Set.of() : Set.copyOf(allowedActions);
        }
        public FallbackView(Dialog dialog) {
            this(dialog, Set.of());
        }
    }

    @FunctionalInterface public interface MenuRenderer { PixelCanvas render(MenuContext ctx); }
    @FunctionalInterface public interface FallbackRenderer {
        Dialog renderFallback(MenuContext ctx);
        default FallbackView renderFallbackView(MenuContext ctx) {
            return new FallbackView(renderFallback(ctx), Set.of());
        }
    }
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
        public AssetRegistrar standaloneScaled(String id, BufferedImage img, int displayHeight, int... ys) { atlas.registerStandaloneScaled(id, img, null, displayHeight, ys); return this; }
        public AssetRegistrar standaloneScaled(String id, BufferedImage img, double scale, int... ys) { atlas.registerStandaloneScaled(id, img, null, scale, ys); return this; }
        public AssetRegistrar standalonePngScaled(Class<?> anchor, String path, String id, int displayHeight, int... ys) { atlas.registerStandaloneScaled(id, PackIO.loadResourcePng(anchor, path), displayHeight, ys); return this; }
        public AssetRegistrar standalonePngScaled(Class<?> anchor, String path, String id, double scale, int... ys) { PackIO.CachedPng c = PackIO.loadResourcePng(anchor, path); atlas.registerStandaloneScaled(id, c.image(), c.rawPng(), scale, ys); return this; }
        public AssetRegistrar nineSlice(String id, BufferedImage src, int borderL, int borderT, int borderR, int borderB) { atlas.registerNineSlice(id, src, borderL, borderT, borderR, borderB); return this; }
        public AssetRegistrar nineSlice(String id, Class<?> anchor, String path, int borderL, int borderT, int borderR, int borderB) { atlas.registerNineSlice(id, PackIO.loadResourcePng(anchor, path).image(), borderL, borderT, borderR, borderB); return this; }
        public AssetRegistrar nineSliceBox(String id, BufferedImage src, int w, int h, int l, int t, int r, int b, int... ys) { atlas.registerStandalone(id, PackIO.nineSlice(src, w, h, l, t, r, b), null, ys); return this; }
        public AssetRegistrar nineSliceBox(String id, Class<?> anchor, String path, int w, int h, int l, int t, int r, int b, int... ys) { return nineSliceBox(id, PackIO.loadResourcePng(anchor, path).image(), w, h, l, t, r, b, ys); }
        public AssetRegistrar hitbox(String id, int w, int h, int... ys) { atlas.registerHitbox(id, w, h, ys); return this; }
        public AssetRegistrar bars(int... ys) { atlas.registerBars(ys); return this; }
        public AssetRegistrar iconYs(int... ys) { atlas.registerIconYs(ys); return this; }
        public AssetRegistrar iconYRange(int minY, int maxY) { atlas.registerIconYRange(minY, maxY); return this; }
        public AssetRegistrar rawFile(String path, byte[] bytes) { extraFiles.put(path, bytes); return this; }
    }

    private record RegisteredMenu(MenuRenderer renderer, ClickHandler click, FallbackRenderer fallback, Consumer<Player> onClose,
                                  int refreshTicks, Map<String, Object> stateDefaults, boolean hideFooter, MenuOptions options) {
        public RegisteredMenu(MenuRenderer renderer, ClickHandler click, FallbackRenderer fallback, Consumer<Player> onClose) {
            this(renderer, click, fallback, onClose, 0, Map.of(), true, MenuOptions.defaults());
        }
    }

    private record PackHostRegistration(Plugin owner, PackHostFactory factory) {}
    private record ActionRegistration(String prefix, String key, ActionHandler handler, Plugin owner) {}
    private record PlaceholderRegistration(String key, PlaceholderProvider provider, Plugin owner) {}
    private record HistoryEntry(String menuId, Map<String, Object> state, boolean live, int refreshTicks, Set<String> pinnedKeys) {}

    private static Map<String, Object> copyStateDefaults(Map<String, Object> defaults) {
        return defaults == null || defaults.isEmpty() ? Map.of() : Collections.unmodifiableMap(new LinkedHashMap<>(defaults));
    }
    private record ActiveSession(String menuId, Map<String, Object> state, Set<String> allowedActions, Player player,
                                 List<DialogInputSpec> inputSpecs, Set<String> pinnedKeys) {
        ActiveSession {
            inputSpecs = inputSpecs == null ? List.of() : List.copyOf(inputSpecs);
            pinnedKeys = pinnedKeys == null ? Set.of() : Set.copyOf(pinnedKeys);
        }
        ActiveSession(String menuId, Map<String, Object> state, Set<String> allowedActions, Player player, List<DialogInputSpec> inputSpecs) {
            this(menuId, state, allowedActions, player, inputSpecs, Set.of());
        }
        ActiveSession(String menuId, Map<String, Object> state, Set<String> allowedActions, Player player) {
            this(menuId, state, allowedActions, player, List.of(), Set.of());
        }
    }

    /**
     * Bounded per-player biome lookup cache keyed by {@code (worldUid, blockX, blockY, blockZ)}
     * so live refresh ticks do not repeatedly hammer chunk/biome lookups while a player stands still.
     */
    public static final class BiomeCache {
        private record Key(UUID worldId, String worldName, int x, int y, int z) {}
        private final Map<Key, String> cache = new ConcurrentHashMap<>();
        private static final int MAX_ENTRIES = 128;

        public String lookup(World world, Location loc) {
            if (world == null || loc == null) return "";
            UUID worldId = null;
            String worldName = null;
            try { worldId = world.getUID(); } catch (Throwable ignored) {}
            try { worldName = world.getName(); } catch (Throwable ignored) {}
            if (worldId == null && worldName == null) worldName = "@" + System.identityHashCode(world);
            Key key = new Key(worldId, worldName, loc.getBlockX(), loc.getBlockY(), loc.getBlockZ());
            String cached = cache.get(key);
            if (cached != null) return cached;
            if (cache.size() >= MAX_ENTRIES) cache.clear();
            String resolved = readBiome(world, loc);
            cache.put(key, resolved);
            return resolved;
        }

        private static String readBiome(World world, Location loc) {
            try {
                var biome = world.getBiome(loc);
                if (biome != null && biome.getKey() != null) return biome.getKey().getKey();
            } catch (Throwable ignored) {}
            return "";
        }

        public void clear() { cache.clear(); }
        public int size() { return cache.size(); }
    }

    /**
     * Pure-Java per-session live refresh scheduler and frame deduplicator, unit-testable without a Paper server.
     */
    public static final class LiveRefreshTracker {
        private int refreshTicks;
        private long frameTick;
        private long nextRefreshTick;
        private String lastSignature;
        private final long maxFrameTick;

        public LiveRefreshTracker(int refreshTicks) {
            this.refreshTicks = normalizeRefreshTicks(refreshTicks);
            this.nextRefreshTick = this.refreshTicks;
            this.maxFrameTick = -1L;
        }

        public LiveRefreshTracker(int refreshTicks, long nextRefreshTick, String lastSignature) {
            this.refreshTicks = normalizeRefreshTicks(refreshTicks);
            this.nextRefreshTick = nextRefreshTick;
            this.lastSignature = lastSignature;
            this.maxFrameTick = -1L;
        }

        private LiveRefreshTracker(int refreshTicks, long nextRefreshTick, String lastSignature, long maxFrameTick, boolean bounded) {
            this.refreshTicks = bounded ? normalizeEnterTicks(refreshTicks) : normalizeRefreshTicks(refreshTicks);
            this.nextRefreshTick = nextRefreshTick;
            this.lastSignature = lastSignature;
            this.maxFrameTick = bounded ? Math.clamp(maxFrameTick, 1L, 120L) : -1L;
        }

        /** Creates a bounded one-shot entrance refresh tracker that automatically stops at {@code maxFrameTick}. */
        public static LiveRefreshTracker oneShot(int enterTicks, long nextRefreshTick, String lastSignature, long maxFrameTick) {
            return new LiveRefreshTracker(enterTicks, nextRefreshTick, lastSignature, maxFrameTick, true);
        }

        public synchronized int refreshTicks() { return refreshTicks; }
        public synchronized long frameTick() { return frameTick; }
        public synchronized long nextRefreshTick() { return nextRefreshTick; }
        public synchronized String lastSignature() { return lastSignature; }
        public synchronized long maxFrameTick() { return maxFrameTick; }
        public synchronized boolean isOneShot() { return maxFrameTick >= 0L; }
        public synchronized boolean isFinished() { return maxFrameTick >= 0L && frameTick >= maxFrameTick; }
        public synchronized boolean isDue(long currentTick) { return !isFinished() && currentTick >= nextRefreshTick; }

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
    private final DialogPlatform platform;
    private final LongSupplier clickClock;
    private final Path menusDir, assetsDir, packDir, themesDir, partialsDir;
    private final ThemeRegistry themeRegistry = new ThemeRegistry();
    private volatile Map<String, List<Map<?, ?>>> globalPartials = Map.of();
    private final Map<String, Consumer<AssetRegistrar>> assets = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, Plugin> assetOwners = new ConcurrentHashMap<>();
    private volatile Map<String, YamlMenu> yamlMenus = Map.of();
    private final Map<String, RegisteredMenu> menus = new ConcurrentHashMap<>();
    private final Map<String, Plugin> menuOwners = new ConcurrentHashMap<>();
    private final Map<String, ClickHandler> callbacks = new ConcurrentHashMap<>();
    private final Map<String, Plugin> callbackOwners = new ConcurrentHashMap<>();
    private final Map<String, Runnable> prewarmers = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, Plugin> prewarmerOwners = new ConcurrentHashMap<>();
    private final Map<String, PackHostRegistration> packHostFactories = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, ActionRegistration> actionHandlers = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<String, PlaceholderRegistration> placeholders = Collections.synchronizedMap(new LinkedHashMap<>());
    private final Map<UUID, ActiveSession> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<HistoryEntry>> navHistory = new ConcurrentHashMap<>();
    private final Map<UUID, LiveRefreshTracker> liveSessions = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> packLoaded = new ConcurrentHashMap<>();
    private final Map<UUID, Long> lastClickNanos = new ConcurrentHashMap<>();
    private final Map<UUID, BiomeCache> biomeCaches = new ConcurrentHashMap<>();
    private final Map<UUID, DialogViewport> viewportCache = new ConcurrentHashMap<>();
    /** Explicit per-player theme ID, or sentinel {@code ""} meaning no personal override (avoids repeated PDC reads). */
    private final Map<UUID, String> themeCache = new ConcurrentHashMap<>();
    private final Map<String, String> registeredMenuCommands = new ConcurrentHashMap<>();
    private final List<Command> dynamicCommands = Collections.synchronizedList(new ArrayList<>());
    private static final Set<String> RESERVED_MENU_COMMANDS = Set.of("dialogapi", "dapi");
    private static final NamespacedKey VIEWPORT_PDC_KEY = createViewportKey();
    private static final NamespacedKey THEME_PDC_KEY = createThemeKey();
    private final ConcurrentHashMap<Object, Dialog> pinnedCache = new ConcurrentHashMap<>(64);
    private final ConcurrentHashMap<Object, Dialog> dialogCache = new ConcurrentHashMap<>(256);
    private volatile ConcurrentHashMap<String, Dialog> liveDialogCache = new ConcurrentHashMap<>(128);
    private final AtomicLong cacheHits = new AtomicLong(), cacheMisses = new AtomicLong(), packGeneration = new AtomicLong();
    private final AtomicLong liveTickClock = new AtomicLong();
    private final Set<UUID> refreshingLive = ConcurrentHashMap.newKeySet();
    private final Set<UUID> debugWireframePlayers = ConcurrentHashMap.newKeySet();

    public static final int MAX_HISTORY_DEPTH = 16;

    private volatile ResourcePackBuilder.BuiltPack builtPack;
    private volatile Path stagedZipPath;
    private volatile PackHost packHost;
    private volatile BukkitTask liveRefreshTask;
    private volatile int maxCacheEntries = 1024;
    private volatile boolean started;

    public DialogEngine(Plugin plugin) {
        this(plugin, PaperDialogPlatform.INSTANCE, System::nanoTime);
    }

    public DialogEngine(Plugin plugin, DialogPlatform platform) {
        this(plugin, platform, System::nanoTime);
    }

    public DialogEngine(Plugin plugin, DialogPlatform platform, LongSupplier clickClock) {
        this.plugin = plugin;
        this.platform = platform != null ? platform : PaperDialogPlatform.INSTANCE;
        this.clickClock = clickClock != null ? clickClock : System::nanoTime;
        Path data;
        try { data = plugin.getDataFolder().toPath(); }
        catch (Throwable ignored) { data = Path.of("plugins", "DialogAPI"); }
        menusDir = data.resolve("menus"); assetsDir = data.resolve("assets"); packDir = data.resolve("pack");
        themesDir = data.resolve("themes"); partialsDir = data.resolve("partials");
        registerBuiltInPackHosts();
        registerBuiltInActionTypes();
    }

    public DialogPlatform platform() { return platform; }

    private static NamespacedKey createViewportKey() {
        try { return new NamespacedKey("dialogapi", "viewport"); }
        catch (Throwable ignored) { return null; }
    }

    private static NamespacedKey createThemeKey() {
        try { return new NamespacedKey("dialogapi", "theme"); }
        catch (Throwable ignored) { return null; }
    }

    private static void persistTheme(Player player, String themeId) {
        if (player == null || themeId == null || THEME_PDC_KEY == null) return;
        try {
            player.getPersistentDataContainer().set(THEME_PDC_KEY, PersistentDataType.STRING, themeId);
        } catch (Throwable ignored) {
            // Proxy or headless players may not support persistent data containers.
        }
    }

    /** Updates the in-memory theme cache and persists it to the player without triggering a refresh. */
    private void cacheAndPersistTheme(Player player, ThemePalette palette) {
        if (player == null || palette == null) return;
        UUID uid = null;
        try { uid = player.getUniqueId(); } catch (Throwable ignored) {}
        if (uid != null) themeCache.put(uid, palette.id());
        persistTheme(player, palette.id());
    }

    /** Clears the player's persisted theme override and caches the "no personal override" sentinel. */
    private void clearPersistedTheme(Player player) {
        if (player == null) return;
        UUID uid = null;
        try { uid = player.getUniqueId(); } catch (Throwable ignored) {}
        if (uid != null) themeCache.put(uid, "");
        if (THEME_PDC_KEY == null) return;
        try {
            player.getPersistentDataContainer().remove(THEME_PDC_KEY);
        } catch (Throwable ignored) {
            // Proxy or headless players may not support persistent data containers.
        }
    }

    /** Returns the player's explicit persisted theme ID, or {@code null} when none is set. */
    private String playerThemeId(Player player) {
        if (player == null) return null;
        UUID uid;
        try { uid = player.getUniqueId(); } catch (Throwable ignored) { return null; }
        if (uid == null) return null;
        String cached = themeCache.get(uid);
        if (cached != null) return cached.isEmpty() ? null : cached;
        String parsed = null;
        if (THEME_PDC_KEY != null) {
            try {
                String raw = player.getPersistentDataContainer().get(THEME_PDC_KEY, PersistentDataType.STRING);
                if (raw != null && !raw.isBlank()) {
                    String normalized = ThemePalette.normalizeId(raw);
                    if (!normalized.isEmpty()) parsed = normalized;
                }
            } catch (Throwable ignored) {
                // Proxy or headless players may not support persistent data containers.
            }
        }
        String stored = parsed == null ? "" : parsed;
        themeCache.put(uid, stored);
        return stored.isEmpty() ? null : stored;
    }

    private static void persistViewport(Player player, DialogViewport viewport) {
        if (player == null || viewport == null || VIEWPORT_PDC_KEY == null) return;
        try {
            player.getPersistentDataContainer().set(VIEWPORT_PDC_KEY, PersistentDataType.STRING, viewport.id());
        } catch (Throwable ignored) {
            // Proxy or headless players may not support persistent data containers.
        }
    }

    /** Updates the in-memory viewport cache and persists it to the player without triggering a refresh. */
    private void cacheAndPersistViewport(Player player, DialogViewport viewport) {
        if (player == null) return;
        DialogViewport vp = viewport == null ? DialogViewport.defaultViewport() : viewport;
        UUID uid = null;
        try { uid = player.getUniqueId(); } catch (Throwable ignored) {}
        if (uid != null) viewportCache.put(uid, vp);
        persistViewport(player, vp);
    }

    /**
     * Returns the persisted viewport preset for {@code player} (defaults to {@link DialogViewport#COMPACT}).
     * Falls back to the in-memory cache and finally the default for null players.
     */
    public DialogViewport viewport(Player player) {
        if (player == null) return DialogViewport.defaultViewport();
        UUID uid;
        try { uid = player.getUniqueId(); } catch (Throwable ignored) { return DialogViewport.defaultViewport(); }
        if (uid == null) return DialogViewport.defaultViewport();
        DialogViewport cached = viewportCache.get(uid);
        if (cached != null) return cached;
        DialogViewport parsed = null;
        if (VIEWPORT_PDC_KEY != null) {
            try {
                String raw = player.getPersistentDataContainer().get(VIEWPORT_PDC_KEY, PersistentDataType.STRING);
                if (raw != null) parsed = DialogViewport.parse(raw);
            } catch (Throwable ignored) {
                // Proxy or headless players may not support persistent data containers.
            }
        }
        DialogViewport vp = parsed != null ? parsed : DialogViewport.defaultViewport();
        viewportCache.put(uid, vp);
        return vp;
    }

    /**
     * Sets and persists the viewport preset for {@code player}. When the player has an active
     * session, its {@code viewport} state is updated and the menu is immediately re-rendered.
     */
    public void setViewport(Player player, DialogViewport viewport) {
        if (player == null) return;
        DialogViewport vp = viewport == null ? DialogViewport.defaultViewport() : viewport;
        cacheAndPersistViewport(player, vp);
        ActiveSession session = null;
        try { session = sessions.get(player.getUniqueId()); } catch (Throwable ignored) {}
        if (session != null) {
            session.state().put("viewport", vp.id());
            refreshActive(player);
        }
    }

    /** Toggles the player's viewport preset, persists it, and returns the new preset. */
    public DialogViewport toggleViewport(Player player) {
        DialogViewport next = viewport(player).toggled();
        setViewport(player, next);
        return next;
    }

    /** Returns the registry of built-in and custom dialog themes. */
    public ThemeRegistry themes() { return themeRegistry; }

    /** Resolves the player's theme: their personal override if valid, otherwise the registry default. */
    public ThemePalette theme(Player player) {
        String override = playerThemeId(player);
        ThemePalette palette = override == null ? null : themeRegistry.getOrNull(override);
        return palette != null ? palette : themeRegistry.defaultTheme();
    }

    /** Resolves the player's theme for {@code menuId}, honoring menu-level themes and {@code theme-locked} menus. */
    public ThemePalette theme(Player player, String menuId) {
        String override = playerThemeId(player);
        String menuThemeId = null;
        boolean locked = false;
        if (menuId != null && !menuId.isBlank()) {
            YamlMenu menu = yamlMenus.get(menuId.trim().toLowerCase(Locale.ROOT));
            if (menu != null) {
                menuThemeId = menu.themeId();
                locked = menu.themeLocked();
            }
        }
        return themeRegistry.resolve(override, menuThemeId, locked);
    }

    /**
     * Validates, persists, and caches {@code themeId} for {@code player}. When the player has an active
     * session, its theme state is updated and the menu is re-rendered. Returns {@code false} for unknown themes.
     */
    public boolean setTheme(Player player, String themeId) {
        if (player == null) return false;
        ThemePalette resolved = themeRegistry.getOrNull(themeId);
        if (resolved == null) return false;
        cacheAndPersistTheme(player, resolved);
        ActiveSession session = null;
        try { session = sessions.get(player.getUniqueId()); } catch (Throwable ignored) {}
        if (session != null) {
            YamlMenu menu = yamlMenus.get(session.menuId());
            boolean locked = menu != null && menu.themeLocked();
            ThemePalette active = locked ? theme(player, session.menuId()) : resolved;
            session.state().put("theme", active.id());
            session.state().put(ThemePalette.STATE_KEY, active);
            refreshActive(player);
        }
        return true;
    }

    /** Clears the player's personal theme override, restoring the menu/default theme, and refreshes any active session. */
    public void resetTheme(Player player) {
        if (player == null) return;
        clearPersistedTheme(player);
        ActiveSession session = null;
        try { session = sessions.get(player.getUniqueId()); } catch (Throwable ignored) {}
        if (session != null) {
            ThemePalette resolved = theme(player, session.menuId());
            session.state().put("theme", resolved.id());
            session.state().put(ThemePalette.STATE_KEY, resolved);
            refreshActive(player);
        }
    }

    /** Returns {@code true} when the debug wireframe overlay is enabled for {@code p}. */
    public boolean isDebugWireframe(Player p) {
        if (p == null) return false;
        try { return debugWireframePlayers.contains(p.getUniqueId()); }
        catch (Throwable ignored) { return false; }
    }

    /** Enables or disables debug wireframe overlay for {@code p}, refreshing any active session immediately. */
    public void setDebugWireframe(Player p, boolean enabled) {
        if (p == null) return;
        UUID uid;
        try { uid = p.getUniqueId(); } catch (Throwable ignored) { return; }
        if (uid == null) return;
        if (enabled) debugWireframePlayers.add(uid); else debugWireframePlayers.remove(uid);
        if (sessions.get(uid) != null) refreshActive(p);
    }

    /** Toggles debug wireframe overlay for {@code p} and returns the new state. */
    public boolean toggleDebugWireframe(Player p) {
        if (p == null) return false;
        boolean next = !isDebugWireframe(p);
        setDebugWireframe(p, next);
        return next;
    }

    /** Enables debug wireframe for {@code p} without double-rendering, then opens {@code menuId}. */
    public void openDebug(Player p, String menuId) {
        if (p == null) throw new IllegalArgumentException("Player must not be null");
        UUID uid;
        try { uid = p.getUniqueId(); } catch (Throwable ignored) { uid = null; }
        if (uid != null) debugWireframePlayers.add(uid);
        open(p, menuId);
    }

    /** Returns an unmodifiable snapshot of dynamically registered YAML menu commands ({@code command -> menuId}). */
    public Map<String, String> registeredMenuCommands() {
        return Map.copyOf(registeredMenuCommands);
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

    private static String normalizeId(String id, String label) {
        if (id == null) throw new IllegalArgumentException(label + " must not be null");
        String key = id.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) throw new IllegalArgumentException(label + " must not be blank");
        return key;
    }

    private static boolean isNexoEnabled() {
        try { return Bukkit.getServer() != null && Bukkit.getPluginManager().isPluginEnabled("Nexo"); }
        catch (Throwable ignored) { return false; }
    }

    private void registerBuiltInPackHosts() {
        registerPackHost(null, "nexo", (p, ensure) -> new NexoPackHost(p, ensure));
        registerPackHost(null, "embedded", (p, ensure) -> new HttpPackHost(p, true, platform));
        registerPackHost(null, "external", (p, ensure) -> new HttpPackHost(p, false, platform));
        registerPackHost(null, "none", (p, ensure) -> PackHost.DisabledPackHost.INSTANCE);
    }

    public void registerPackHost(Plugin owner, String id, PackHostFactory factory) {
        String key = normalizeId(id, "pack host id");
        if (factory == null) throw new IllegalArgumentException("PackHostFactory must not be null");
        packHostFactories.put(key, new PackHostRegistration(owner, factory));
    }

    public void registerPackHost(String id, PackHostFactory factory) {
        registerPackHost(null, id, factory);
    }

    public boolean unregisterPackHost(String id) {
        if (id == null) return false;
        String key = id.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) return false;
        PackHostRegistration removed = packHostFactories.remove(key);
        if (removed != null) {
            PackHost active = packHost;
            if (active != null && key.equals(active.id())) {
                try { active.stop(); } catch (Throwable ignored) {}
                packHost = null;
            }
            return true;
        }
        return false;
    }

    public Set<String> packHostIds() {
        synchronized (packHostFactories) {
            return Collections.unmodifiableSet(new LinkedHashSet<>(packHostFactories.keySet()));
        }
    }

    private String resolveConfiguredPackHostId(String configuredMode) {
        String mode = configuredMode == null ? "auto" : configuredMode.trim().toLowerCase(Locale.ROOT);
        if (mode.isEmpty()) mode = "auto";
        boolean hasNexo = isNexoEnabled();
        synchronized (packHostFactories) {
            if ("auto".equals(mode)) {
                return hasNexo && packHostFactories.containsKey("nexo") ? "nexo" : (packHostFactories.containsKey("embedded") ? "embedded" : "none");
            }
            if ("nexo".equals(mode)) {
                if (hasNexo && packHostFactories.containsKey("nexo")) return "nexo";
                return packHostFactories.containsKey("embedded") ? "embedded" : "none";
            }
            if (packHostFactories.containsKey(mode)) return mode;
            return hasNexo && packHostFactories.containsKey("nexo") ? "nexo" : (packHostFactories.containsKey("embedded") ? "embedded" : "none");
        }
    }

    private PackHost createPackHost(String configuredMode) {
        String configured = configuredMode == null ? "auto" : configuredMode.trim().toLowerCase(Locale.ROOT);
        if (configured.isEmpty()) configured = "auto";
        String id = resolveConfiguredPackHostId(configured);
        if (plugin != null && "nexo".equals(id) && "auto".equals(configured)) {
            logger().info("Detected Nexo! Using Nexo as DialogAPI's pack host (embedded HTTP disabled).");
        } else if (plugin != null && "nexo".equals(configured) && !"nexo".equals(id)) {
            logger().warning("pack.hosting='nexo' but Nexo is absent; falling back to " + id + ".");
        }
        PackHostRegistration reg;
        synchronized (packHostFactories) {
            reg = packHostFactories.get(id);
            if (reg == null && !"embedded".equals(id)) reg = packHostFactories.get("embedded");
            if (reg == null) reg = packHostFactories.get("none");
        }
        if (reg == null) return null;
        try {
            return reg.factory().create(plugin, this::ensurePackStaged);
        } catch (Throwable ex) {
            logger().warning("Pack host '" + id + "' failed to initialize: " + ex.getMessage());
            return null;
        }
    }

    public void initAndAttachHost() {
        try {
            Files.createDirectories(menusDir); Files.createDirectories(assetsDir); Files.createDirectories(packDir);
            Files.createDirectories(themesDir); Files.createDirectories(partialsDir);
            try (Stream<Path> s = Files.list(menusDir)) { if (s.noneMatch(p -> p.getFileName().toString().endsWith(".yml"))) seedMenuYaml(plugin, "menus/welcome.yml", "welcome.yml"); }
        } catch (IOException ex) { logger().warning("Init folders failed: " + ex.getMessage()); }
        packHost = createPackHost(config().getString("pack.hosting", "auto"));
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
        unregisterYamlMenuCommands();
        liveSessions.clear();
        if (packHost != null) packHost.stop();
        sessions.clear(); navHistory.clear(); packLoaded.clear(); lastClickNanos.clear(); biomeCaches.clear();
        viewportCache.clear();
        themeCache.clear();
        debugWireframePlayers.clear();
        pinnedCache.clear(); dialogCache.clear(); liveDialogCache.clear();
    }
    public void registerAssets(String ns, Consumer<AssetRegistrar> c) { registerAssets(null, ns, c); }
    public void registerAssets(Plugin owner, String ns, Consumer<AssetRegistrar> c) {
        String key = normalizeId(ns, "asset source id");
        synchronized (assets) { assets.put(key, c); }
        if (owner != null) assetOwners.put(key, owner); else assetOwners.remove(key);
    }
    public boolean unregisterAssets(String sourceId) {
        if (sourceId == null) return false;
        String key = sourceId.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) return false;
        boolean removed;
        synchronized (assets) { removed = assets.remove(key) != null; }
        assetOwners.remove(key);
        return removed;
    }

    public void registerMenu(String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose) {
        registerMenu(null, id, r, h, f, onClose, Map.of(), true, MenuOptions.defaults());
    }
    public void registerMenu(String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter) {
        registerMenu(null, id, r, h, f, onClose, stateDefaults, hideFooter, MenuOptions.defaults());
    }
    public void registerMenu(String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, MenuOptions options) {
        registerMenu(null, id, r, h, f, onClose, Map.of(), true, options);
    }
    public void registerMenu(String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter, MenuOptions options) {
        registerMenu(null, id, r, h, f, onClose, stateDefaults, hideFooter, options);
    }
    public void registerMenu(Plugin owner, String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose) {
        registerMenu(owner, id, r, h, f, onClose, Map.of(), true, MenuOptions.defaults());
    }
    public void registerMenu(Plugin owner, String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, MenuOptions options) {
        registerMenu(owner, id, r, h, f, onClose, Map.of(), true, options);
    }
    public void registerMenu(Plugin owner, String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter) {
        registerMenu(owner, id, r, h, f, onClose, stateDefaults, hideFooter, MenuOptions.defaults());
    }
    public void registerMenu(Plugin owner, String id, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter, MenuOptions options) {
        String key = normalizeId(id, "menu id");
        MenuOptions opts = options == null ? MenuOptions.defaults() : options;
        menus.put(key, new RegisteredMenu(r, h, f, onClose, 0, copyStateDefaults(stateDefaults), hideFooter, opts));
        if (owner != null) menuOwners.put(key, owner); else menuOwners.remove(key);
    }

    public void registerLiveMenu(String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose) {
        registerLiveMenu(null, id, refreshTicks, r, h, f, onClose, Map.of(), true, MenuOptions.defaults());
    }
    public void registerLiveMenu(String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter) {
        registerLiveMenu(null, id, refreshTicks, r, h, f, onClose, stateDefaults, hideFooter, MenuOptions.defaults());
    }
    public void registerLiveMenu(String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, MenuOptions options) {
        registerLiveMenu(null, id, refreshTicks, r, h, f, onClose, Map.of(), true, options);
    }
    public void registerLiveMenu(String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter, MenuOptions options) {
        registerLiveMenu(null, id, refreshTicks, r, h, f, onClose, stateDefaults, hideFooter, options);
    }
    public void registerLiveMenu(Plugin owner, String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose) {
        registerLiveMenu(owner, id, refreshTicks, r, h, f, onClose, Map.of(), true, MenuOptions.defaults());
    }
    public void registerLiveMenu(Plugin owner, String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, MenuOptions options) {
        registerLiveMenu(owner, id, refreshTicks, r, h, f, onClose, Map.of(), true, options);
    }
    public void registerLiveMenu(Plugin owner, String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter) {
        registerLiveMenu(owner, id, refreshTicks, r, h, f, onClose, stateDefaults, hideFooter, MenuOptions.defaults());
    }
    public void registerLiveMenu(Plugin owner, String id, int refreshTicks, MenuRenderer r, ClickHandler h, FallbackRenderer f, Consumer<Player> onClose, Map<String, Object> stateDefaults, boolean hideFooter, MenuOptions options) {
        String key = normalizeId(id, "menu id");
        MenuOptions opts = options == null ? MenuOptions.defaults() : options;
        menus.put(key, new RegisteredMenu(r, h, f, onClose, normalizeRefreshTicks(refreshTicks), copyStateDefaults(stateDefaults), hideFooter, opts));
        if (owner != null) menuOwners.put(key, owner); else menuOwners.remove(key);
    }

    public void registerCallback(String id, ClickHandler h) { registerCallback(null, id, h); }
    public void registerCallback(Plugin owner, String id, ClickHandler h) {
        String key = normalizeId(id, "callback id");
        callbacks.put(key, h);
        if (owner != null) callbackOwners.put(key, owner); else callbackOwners.remove(key);
    }
    public boolean unregisterCallback(String id) {
        if (id == null) return false;
        String key = id.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) return false;
        boolean removed = callbacks.remove(key) != null;
        callbackOwners.remove(key);
        return removed;
    }

    public void registerPrewarmer(String ns, Runnable r) { registerPrewarmer(null, ns, r); }
    public void registerPrewarmer(Plugin owner, String ns, Runnable r) {
        String key = normalizeId(ns, "prewarmer id");
        synchronized (prewarmers) { prewarmers.put(key, r); }
        if (owner != null) prewarmerOwners.put(key, owner); else prewarmerOwners.remove(key);
    }
    public boolean unregisterPrewarmer(String id) {
        if (id == null) return false;
        String key = id.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) return false;
        boolean removed;
        synchronized (prewarmers) { removed = prewarmers.remove(key) != null; }
        prewarmerOwners.remove(key);
        return removed;
    }

    public boolean unregisterMenu(String id) {
        if (id == null) return false;
        String key = id.trim().toLowerCase(Locale.ROOT);
        if (key.isEmpty()) return false;
        List<Player> affected = new ArrayList<>();
        for (ActiveSession session : sessions.values()) {
            if (key.equals(session.menuId()) && session.player() != null) affected.add(session.player());
        }
        for (Player player : affected) {
            try { platform.closeDialog(player); } catch (Throwable ignored) {}
            cleanupSession(player);
        }
        boolean removed = menus.remove(key) != null;
        menuOwners.remove(key);
        Map<String, YamlMenu> current = yamlMenus;
        if (current.containsKey(key)) {
            Map<String, YamlMenu> copy = new LinkedHashMap<>(current);
            copy.remove(key);
            yamlMenus = Map.copyOf(copy);
            removed = true;
        }
        return removed;
    }

    /** Removes every menu, asset source, callback, prewarmer, pack host, and action handler owned by {@code owner}. */
    public int unregisterAll(Plugin owner) {
        if (owner == null) return 0;
        int removed = 0;
        List<String> menuIds = new ArrayList<>();
        for (Map.Entry<String, Plugin> e : menuOwners.entrySet()) {
            if (Objects.equals(owner, e.getValue())) menuIds.add(e.getKey());
        }
        for (String id : menuIds) if (unregisterMenu(id)) removed++;
        List<String> assetIds = new ArrayList<>();
        for (Map.Entry<String, Plugin> e : assetOwners.entrySet()) {
            if (Objects.equals(owner, e.getValue())) assetIds.add(e.getKey());
        }
        for (String id : assetIds) if (unregisterAssets(id)) removed++;
        List<String> callbackIds = new ArrayList<>();
        for (Map.Entry<String, Plugin> e : callbackOwners.entrySet()) {
            if (Objects.equals(owner, e.getValue())) callbackIds.add(e.getKey());
        }
        for (String id : callbackIds) if (unregisterCallback(id)) removed++;
        List<String> prewarmerIds = new ArrayList<>();
        for (Map.Entry<String, Plugin> e : prewarmerOwners.entrySet()) {
            if (Objects.equals(owner, e.getValue())) prewarmerIds.add(e.getKey());
        }
        for (String id : prewarmerIds) if (unregisterPrewarmer(id)) removed++;
        List<String> hostIds = new ArrayList<>();
        synchronized (packHostFactories) {
            for (Map.Entry<String, PackHostRegistration> e : packHostFactories.entrySet()) {
                if (Objects.equals(owner, e.getValue().owner())) hostIds.add(e.getKey());
            }
        }
        for (String id : hostIds) if (unregisterPackHost(id)) removed++;
        List<String> actionIds = new ArrayList<>();
        synchronized (actionHandlers) {
            for (Map.Entry<String, ActionRegistration> e : actionHandlers.entrySet()) {
                if (Objects.equals(owner, e.getValue().owner())) actionIds.add(e.getKey());
            }
        }
        for (String id : actionIds) if (unregisterActionType(id)) removed++;
        List<String> placeholderIds = new ArrayList<>();
        synchronized (placeholders) {
            for (Map.Entry<String, PlaceholderRegistration> e : placeholders.entrySet()) {
                if (Objects.equals(owner, e.getValue().owner())) placeholderIds.add(e.getKey());
            }
        }
        for (String id : placeholderIds) if (unregisterPlaceholder(id)) removed++;
        return removed;
    }

    public void registerPlaceholder(String key, PlaceholderProvider provider) {
        registerPlaceholder(null, key, provider);
    }

    public void registerPlaceholder(Plugin owner, String key, PlaceholderProvider provider) {
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Placeholder key must not be null or blank");
        if (provider == null) throw new IllegalArgumentException("PlaceholderProvider must not be null");
        String normalized = key.trim();
        placeholders.put(normalized, new PlaceholderRegistration(normalized, provider, owner));
    }

    public boolean unregisterPlaceholder(String key) {
        if (key == null || key.isBlank()) return false;
        return placeholders.remove(key.trim()) != null;
    }

    public Set<String> placeholderKeys() {
        synchronized (placeholders) {
            return Collections.unmodifiableSet(new LinkedHashSet<>(placeholders.keySet()));
        }
    }

    public void registerActionType(Plugin owner, String prefix, ActionHandler handler) {
        String key = actionTypeKey(prefix);
        if (handler == null) throw new IllegalArgumentException("ActionHandler must not be null");
        actionHandlers.put(key, new ActionRegistration(prefix.trim(), key, handler, owner));
    }
    public void registerActionType(String prefix, ActionHandler handler) { registerActionType(null, prefix, handler); }
    public boolean unregisterActionType(String prefix) {
        if (prefix == null || prefix.isBlank()) return false;
        return actionHandlers.remove(actionTypeKey(prefix)) != null;
    }
    public Set<String> actionTypeIds() {
        synchronized (actionHandlers) {
            return Collections.unmodifiableSet(new LinkedHashSet<>(actionHandlers.keySet()));
        }
    }

    private static String actionTypeKey(String prefix) {
        if (prefix == null) throw new IllegalArgumentException("Action prefix must not be null");
        String p = prefix.trim();
        if (p.endsWith(":")) p = p.substring(0, p.length() - 1);
        p = p.toLowerCase(Locale.ROOT);
        if (p.isEmpty()) throw new IllegalArgumentException("Action prefix must not be blank");
        return p;
    }

    private void registerBuiltInActionTypes() {
        registerActionType("close", (ctx, arg) -> { ctx.engine().close(ctx.player()); return ActionHandler.ActionResult.STOP; });
        registerActionType("back", (ctx, arg) -> { ctx.engine().popMenu(ctx.player()); return ActionHandler.ActionResult.STOP; });
        registerActionType("noop", (ctx, arg) -> ActionHandler.ActionResult.CONTINUE);
        registerActionType("open_menu", (ctx, arg) -> {
            String resolved = YamlMenu.resolve(arg, resolveScope(ctx));
            if (!resolved.isEmpty()) ctx.engine().open(ctx.player(), resolved);
            return ActionHandler.ActionResult.STOP;
        });
        registerActionType("open", (ctx, arg) -> {
            String resolved = YamlMenu.resolve(arg, resolveScope(ctx));
            if (!resolved.isEmpty()) ctx.engine().open(ctx.player(), resolved);
            return ActionHandler.ActionResult.STOP;
        });
        ActionHandler pushMenuHandler = (ctx, arg) -> {
            String resolved = resolveWithPapi(ctx, arg).trim();
            if (!resolved.isEmpty()) ctx.engine().pushMenu(ctx.player(), resolved);
            return ActionHandler.ActionResult.STOP;
        };
        registerActionType("push_menu", pushMenuHandler);
        registerActionType("push", pushMenuHandler);
        registerActionType("set_state", (ctx, arg) -> {
            int eq = arg.indexOf('=');
            if (eq > 0) {
                String key = arg.substring(0, eq).trim();
                if (!key.isEmpty()) {
                    ctx.state().put(key, YamlMenu.resolve(arg.substring(eq + 1).trim(), resolveScope(ctx)));
                    return ActionHandler.ActionResult.RERENDER;
                }
            }
            return ActionHandler.ActionResult.CONTINUE;
        });
        registerActionType("toggle_state", (ctx, arg) -> {
            String key = arg.trim();
            if (key.isEmpty()) return ActionHandler.ActionResult.CONTINUE;
            Object current = ctx.state().get(key);
            boolean value;
            if (current instanceof Boolean b) {
                value = b;
            } else {
                String raw = current == null ? "" : String.valueOf(current).trim();
                if ("true".equalsIgnoreCase(raw) || "1".equals(raw) || "yes".equalsIgnoreCase(raw) || "on".equalsIgnoreCase(raw)) value = true;
                else if ("false".equalsIgnoreCase(raw) || "0".equals(raw) || "no".equalsIgnoreCase(raw) || "off".equalsIgnoreCase(raw)) value = false;
                else value = Boolean.parseBoolean(raw);
            }
            ctx.state().put(key, !value);
            return ActionHandler.ActionResult.RERENDER;
        });
        registerActionType("step_state", (ctx, arg) -> {
            String resolved = YamlMenu.resolve(arg, resolveScope(ctx));
            if (resolved.isEmpty()) return ActionHandler.ActionResult.CONTINUE;
            String[] parts = resolved.split(":", -1);
            if (parts.length < 2) return ActionHandler.ActionResult.CONTINUE;
            String key = parts[0].trim();
            if (key.isEmpty()) return ActionHandler.ActionResult.CONTINUE;
            BigDecimal delta = parseDecimalOrNull(parts[1]);
            if (delta == null) return ActionHandler.ActionResult.CONTINUE;
            BigDecimal min = parts.length > 2 && !parts[2].trim().isEmpty() ? parseDecimalOrNull(parts[2]) : null;
            BigDecimal max = parts.length > 3 && !parts[3].trim().isEmpty() ? parseDecimalOrNull(parts[3]) : null;
            if (min != null && max != null && min.compareTo(max) > 0) {
                BigDecimal tmp = min; min = max; max = tmp;
            }
            Object currentObj = ctx.state().get(key);
            BigDecimal current = parseStateDecimal(currentObj);
            boolean currentIntegral = currentObj == null || (current != null && isWholeDecimal(current));
            BigDecimal base = current == null ? BigDecimal.ZERO : current;
            boolean allIntegral = isWholeDecimal(delta)
                && (min == null || isWholeDecimal(min))
                && (max == null || isWholeDecimal(max))
                && currentIntegral;
            BigDecimal value = base.add(delta);
            if (min != null && value.compareTo(min) < 0) value = min;
            if (max != null && value.compareTo(max) > 0) value = max;
            value = value.stripTrailingZeros();
            if (allIntegral) {
                try {
                    long whole = value.longValueExact();
                    if (whole >= Integer.MIN_VALUE && whole <= Integer.MAX_VALUE) ctx.state().put(key, (int) whole);
                    else ctx.state().put(key, whole);
                } catch (ArithmeticException ignored) {
                    double d = value.doubleValue();
                    if (!Double.isFinite(d)) return ActionHandler.ActionResult.CONTINUE;
                    ctx.state().put(key, d);
                }
            } else {
                double d = value.doubleValue();
                if (!Double.isFinite(d)) return ActionHandler.ActionResult.CONTINUE;
                ctx.state().put(key, d);
            }
            return ActionHandler.ActionResult.RERENDER;
        });
        registerActionType("clear_state", (ctx, arg) -> {
            String key = YamlMenu.resolve(arg, resolveScope(ctx)).trim();
            if (key.isEmpty()) return ActionHandler.ActionResult.CONTINUE;
            ctx.state().remove(key);
            return ActionHandler.ActionResult.RERENDER;
        });
        registerActionType("set_viewport", (ctx, arg) -> {
            String resolved = YamlMenu.resolve(arg, resolveScope(ctx));
            DialogViewport vp = DialogViewport.parseOrNull(resolved);
            if (vp == null) return ActionHandler.ActionResult.CONTINUE;
            cacheAndPersistViewport(ctx.player(), vp);
            ctx.state().put("viewport", vp.id());
            return ActionHandler.ActionResult.RERENDER;
        });
        registerActionType("toggle_viewport", (ctx, arg) -> {
            DialogViewport next = viewport(ctx.player()).toggled();
            cacheAndPersistViewport(ctx.player(), next);
            ctx.state().put("viewport", next.id());
            return ActionHandler.ActionResult.RERENDER;
        });
        registerActionType("set_theme", (ctx, arg) -> {
            String resolved = YamlMenu.resolve(arg, resolveScope(ctx));
            ThemePalette palette = themeRegistry.getOrNull(resolved);
            if (palette == null) return ActionHandler.ActionResult.CONTINUE;
            cacheAndPersistTheme(ctx.player(), palette);
            YamlMenu menu = ctx.menuId() == null ? null : yamlMenus.get(ctx.menuId());
            if (menu != null && menu.themeLocked()) {
                ThemePalette locked = theme(ctx.player(), ctx.menuId());
                ctx.state().put("theme", locked.id());
                ctx.state().put(ThemePalette.STATE_KEY, locked);
            } else {
                ctx.state().put("theme", palette.id());
                ctx.state().put(ThemePalette.STATE_KEY, palette);
            }
            return ActionHandler.ActionResult.RERENDER;
        });
        registerActionType("reset_theme", (ctx, arg) -> {
            clearPersistedTheme(ctx.player());
            ThemePalette resolved = theme(ctx.player(), ctx.menuId());
            ctx.state().put("theme", resolved.id());
            ctx.state().put(ThemePalette.STATE_KEY, resolved);
            return ActionHandler.ActionResult.RERENDER;
        });
        ActionHandler playerCommand = (ctx, arg) -> {
            String cmd = YamlMenu.resolve(arg, resolveScope(ctx));
            if (!cmd.isEmpty()) ctx.player().performCommand(DialogFonts.normalizeText(cmd));
            return ActionHandler.ActionResult.CONTINUE;
        };
        registerActionType("command", playerCommand);
        registerActionType("cmd", playerCommand);
        registerActionType("player_cmd", playerCommand);
        ActionHandler consoleCommand = (ctx, arg) -> {
            String cmd = YamlMenu.resolve(arg, resolveScope(ctx));
            if (!cmd.isEmpty()) {
                try {
                    if (Bukkit.getServer() != null) Bukkit.dispatchCommand(Bukkit.getConsoleSender(), DialogFonts.normalizeText(cmd));
                } catch (Throwable ignored) {}
            }
            return ActionHandler.ActionResult.CONTINUE;
        };
        registerActionType("console", consoleCommand);
        registerActionType("console_cmd", consoleCommand);
        registerActionType("callback", (ctx, arg) -> {
            ClickHandler cb = callbacks.get(arg.toLowerCase(Locale.ROOT));
            if (cb != null) cb.onClick(ctx);
            return ActionHandler.ActionResult.CONTINUE;
        });
        registerActionType("sound", (ctx, arg) -> {
            String resolved = resolveWithPapi(ctx, arg).trim();
            if (!resolved.isEmpty()) {
                try {
                    String key;
                    float volume = 1f, pitch = 1f;
                    if (containsWhitespace(resolved)) {
                        String[] parts = resolved.split("\\s+");
                        key = parts[0];
                        if (parts.length > 1) volume = parseFloatOr(parts[1], 1f);
                        if (parts.length > 2) pitch = parseFloatOr(parts[2], 1f);
                    } else {
                        String[] segs = resolved.split(":", -1);
                        int cut = segs.length;
                        List<Float> nums = new ArrayList<>(2);
                        while (cut > 1 && nums.size() < 2) {
                            Float parsed = tryParseFloat(segs[cut - 1]);
                            if (parsed == null) break;
                            nums.add(parsed);
                            cut--;
                        }
                        key = String.join(":", java.util.Arrays.copyOf(segs, cut));
                        if (nums.size() >= 2) {
                            pitch = nums.get(0);
                            volume = nums.get(1);
                        } else if (nums.size() == 1) {
                            volume = nums.get(0);
                        }
                    }
                    if (!key.isEmpty()) {
                        volume = clampFloat(volume, 0.0f, 2.0f);
                        pitch = clampFloat(pitch, 0.5f, 2.0f);
                        ctx.player().playSound(ctx.player().getLocation(), key, volume, pitch);
                    }
                } catch (Throwable ignored) {}
            }
            return ActionHandler.ActionResult.CONTINUE;
        });
        ActionHandler message = (ctx, arg) -> {
            String resolved = resolveWithPapi(ctx, arg);
            if (!resolved.isEmpty()) {
                try { ctx.player().sendMessage(parseMiniMessage(resolved)); } catch (Throwable ignored) {}
            }
            return ActionHandler.ActionResult.CONTINUE;
        };
        registerActionType("msg", message);
        registerActionType("message", message);
        registerActionType("actionbar", (ctx, arg) -> {
            String resolved = resolveWithPapi(ctx, arg);
            if (!resolved.isEmpty()) {
                try { ctx.player().sendActionBar(parseMiniMessage(resolved)); } catch (Throwable ignored) {}
            }
            return ActionHandler.ActionResult.CONTINUE;
        });
    }

    private static String resolveWithPapi(ClickContext ctx, String arg) {
        String resolved = YamlMenu.resolve(arg, resolveScope(ctx));
        return PlaceholderApiBridge.resolve(ctx.player(), resolved);
    }

    private static Component parseMiniMessage(String resolved) {
        try { return MiniMessage.miniMessage().deserialize(resolved); }
        catch (Throwable ignored) { return Component.text(resolved); }
    }

    private static boolean containsWhitespace(String s) {
        for (int i = 0; i < s.length(); i++) if (Character.isWhitespace(s.charAt(i))) return true;
        return false;
    }

    private static Float tryParseFloat(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        try {
            float f = Float.parseFloat(s);
            return Float.isFinite(f) ? f : null;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static float clampFloat(float value, float min, float max) {
        if (!Float.isFinite(value)) return min;
        return value < min ? min : (value > max ? max : value);
    }

    private static BigDecimal parseDecimalOrNull(String raw) {
        if (raw == null) return null;
        String s = raw.trim();
        if (s.isEmpty()) return null;
        try {
            BigDecimal bd = new BigDecimal(s);
            if (!Double.isFinite(bd.doubleValue())) return null;
            return bd;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static BigDecimal parseStateDecimal(Object value) {
        if (value == null) return null;
        if (value instanceof BigDecimal bd) return bd;
        if (value instanceof Number n) {
            try {
                if (n instanceof Integer || n instanceof Long || n instanceof Short || n instanceof Byte) {
                    return BigDecimal.valueOf(n.longValue());
                }
                double d = n.doubleValue();
                if (!Double.isFinite(d)) return null;
                return BigDecimal.valueOf(d).stripTrailingZeros();
            } catch (Throwable ignored) {
                return null;
            }
        }
        return parseDecimalOrNull(String.valueOf(value));
    }

    private static boolean isWholeDecimal(BigDecimal value) {
        return value != null && value.stripTrailingZeros().scale() <= 0;
    }

    private static Map<String, Object> resolveScope(ClickContext ctx) {
        if (ctx.inputs().isEmpty()) return ctx.state();
        Map<String, Object> scope = new LinkedHashMap<>();
        if (ctx.state() != null) scope.putAll(ctx.state());
        for (Map.Entry<String, Object> entry : ctx.inputs().entrySet()) {
            if (entry.getKey() != null) scope.put("input." + entry.getKey(), entry.getValue());
        }
        return scope;
    }

    private static float parseFloatOr(String raw, float def) {
        try {
            float f = Float.parseFloat(raw);
            return Float.isFinite(f) ? f : def;
        } catch (Exception ignored) { return def; }
    }

    private ActionRegistration findActionHandler(String act) {
        if (act == null || act.isEmpty()) return null;
        String lower = act.toLowerCase(Locale.ROOT);
        ActionRegistration best = null;
        int bestLen = -1;
        synchronized (actionHandlers) {
            for (ActionRegistration reg : actionHandlers.values()) {
                String key = reg.key();
                boolean exact = lower.equals(key);
                boolean colon = lower.length() > key.length() && lower.startsWith(key) && lower.charAt(key.length()) == ':';
                if (!exact && !colon) continue;
                if (key.length() > bestLen) { best = reg; bestLen = key.length(); }
            }
        }
        return best;
    }

    private static String actionArgument(ActionRegistration reg, String act) {
        String key = reg.key();
        if (act.length() > key.length() && act.charAt(key.length()) == ':') {
            return act.substring(key.length() + 1).trim();
        }
        return "";
    }

    public static int normalizeRefreshTicks(int rawRefreshTicks) {
        return rawRefreshTicks <= 0 ? 5 : Math.max(5, rawRefreshTicks);
    }

    /** Normalizes one-shot opening-reveal tick cadence into the bounded range {@code [2, 20]}. */
    public static int normalizeEnterTicks(int rawEnterTicks) {
        return rawEnterTicks <= 0 ? 2 : Math.clamp(rawEnterTicks, 2, 20);
    }

    /** Builds the refreshed built-in live placeholders from a player without throwing on headless/proxy players. */
    public static Map<String, Object> buildLivePlaceholders(Player player, long frameTick) {
        return buildLivePlaceholders(player, frameTick, null);
    }

    /** Builds live placeholders, using {@code cache} for the block biome lookup when supplied. */
    public static Map<String, Object> buildLivePlaceholders(Player player, long frameTick, BiomeCache cache) {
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
                            biome = cache != null ? cache.lookup(w, loc) : rawBiomeLookup(w, loc);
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

    private static String rawBiomeLookup(World world, Location loc) {
        try {
            var b = world.getBiome(loc);
            if (b != null && b.getKey() != null) return b.getKey().getKey();
        } catch (Throwable ignored) {}
        return "";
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
    public void open(Player p, Dialog dialog) { platform.showDialog(p, dialog); }
    public void open(Player p, String menuId, Map<String, Object> state, Dialog dialog) {
        UUID uid = p.getUniqueId();
        String id = menuId.toLowerCase(Locale.ROOT);
        Map<String, Object> sessionState = state == null ? new LinkedHashMap<>() : state;
        ThemePalette activeTheme = theme(p, id);
        try {
            sessionState.put("theme", activeTheme.id());
            sessionState.put(ThemePalette.STATE_KEY, activeTheme);
        } catch (UnsupportedOperationException ex) {
            sessionState = new LinkedHashMap<>(sessionState);
            sessionState.put("theme", activeTheme.id());
            sessionState.put(ThemePalette.STATE_KEY, activeTheme);
        }
        sessions.put(uid, new ActiveSession(id, sessionState, Set.of(), p, List.of()));
        if (liveSessions.remove(uid) != null) stopLiveTaskIfEmpty();
        platform.showDialog(p, dialog);
    }

    public void open(Player player, String menuId, Map<String, Object> initialState) {
        String id = normalizeId(menuId, "menu id");
        YamlMenu yaml = yamlMenus.get(id); RegisteredMenu reg = menus.get(id);
        if (yaml == null && reg == null) throw new IllegalArgumentException("Unknown DialogAPI menu: " + menuId);
        int refreshTicks = reg != null && reg.refreshTicks() > 0 ? reg.refreshTicks() : (yaml != null ? yaml.refreshTicks() : 0);
        if (refreshTicks > 0) {
            openInternal(player, id, yaml, reg, initialState, normalizeRefreshTicks(refreshTicks), true,
                initialState == null || initialState.isEmpty() ? Set.of() : Set.copyOf(initialState.keySet()), -1L);
        } else if (yaml != null && yaml.enterDurationTicks() > 0) {
            openInternal(player, id, yaml, reg, initialState, normalizeEnterTicks(yaml.enterTicks()), true,
                initialState == null || initialState.isEmpty() ? Set.of() : Set.copyOf(initialState.keySet()),
                yaml.enterDurationTicks());
        } else {
            openInternal(player, id, yaml, reg, initialState, 0, false);
        }
    }

    public void openLive(Player player, String menuId, Map<String, Object> initialState, int refreshTicks) {
        String id = normalizeId(menuId, "menu id");
        YamlMenu yaml = yamlMenus.get(id); RegisteredMenu reg = menus.get(id);
        if (yaml == null && reg == null) throw new IllegalArgumentException("Unknown DialogAPI menu: " + menuId);
        int fallbackRefresh = reg != null && reg.refreshTicks() > 0 ? reg.refreshTicks() : (yaml != null ? yaml.refreshTicks() : 0);
        int effRefresh = refreshTicks > 0 ? normalizeRefreshTicks(refreshTicks)
            : (fallbackRefresh > 0 ? normalizeRefreshTicks(fallbackRefresh) : 5);
        openInternal(player, id, yaml, reg, initialState, effRefresh, true);
    }

    public void openLive(Player player, String menuId) {
        openLive(player, menuId, null, 0);
    }

    public void openLive(Player player, String menuId, Map<String, Object> initialState) {
        openLive(player, menuId, initialState, 0);
    }

    public void pushMenu(Player p, String menuId) {
        pushMenu(p, menuId, null);
    }

    public void pushMenu(Player p, String menuId, Map<String, Object> state) {
        if (p == null) throw new IllegalArgumentException("Player must not be null");
        String id = normalizeId(menuId, "menu id");
        if (yamlMenus.get(id) == null && menus.get(id) == null) {
            throw new IllegalArgumentException("Unknown DialogAPI menu: " + menuId);
        }
        UUID uid = p.getUniqueId();
        ActiveSession current = sessions.get(uid);
        if (current != null) {
            LiveRefreshTracker tracker = liveSessions.get(uid);
            boolean continuousLive = tracker != null && !tracker.isOneShot();
            HistoryEntry entry = new HistoryEntry(current.menuId(), new LinkedHashMap<>(current.state()),
                continuousLive, continuousLive ? tracker.refreshTicks() : 0, current.pinnedKeys());
            Deque<HistoryEntry> deque = navHistory.computeIfAbsent(uid, k -> new ArrayDeque<>());
            synchronized (deque) {
                while (deque.size() >= MAX_HISTORY_DEPTH) deque.pollFirst();
                deque.addLast(entry);
            }
        }
        open(p, menuId, state);
    }

    public boolean popMenu(Player p) {
        if (p == null) return false;
        UUID uid = p.getUniqueId();
        Deque<HistoryEntry> deque = navHistory.get(uid);
        HistoryEntry entry = null;
        while (deque != null) {
            synchronized (deque) {
                entry = deque.pollLast();
                if (deque.isEmpty()) navHistory.remove(uid, deque);
            }
            if (entry == null) break;
            if (yamlMenus.get(entry.menuId()) != null || menus.get(entry.menuId()) != null) break;
            entry = null;
        }
        if (entry == null) {
            close(p);
            return false;
        }
        YamlMenu yaml = yamlMenus.get(entry.menuId());
        RegisteredMenu reg = menus.get(entry.menuId());
        Map<String, Object> restoredState = new LinkedHashMap<>(entry.state());
        if (!entry.pinnedKeys().contains("viewport")) restoredState.remove("viewport");
        if (!entry.pinnedKeys().contains("theme")) {
            restoredState.remove("theme");
            restoredState.remove(ThemePalette.STATE_KEY);
        }
        if (entry.live()) {
            openInternal(p, entry.menuId(), yaml, reg, restoredState, normalizeRefreshTicks(entry.refreshTicks()), true, entry.pinnedKeys());
        } else {
            int refreshTicks = reg != null && reg.refreshTicks() > 0 ? reg.refreshTicks() : (yaml != null ? yaml.refreshTicks() : 0);
            openInternal(p, entry.menuId(), yaml, reg, restoredState, refreshTicks > 0 ? normalizeRefreshTicks(refreshTicks) : 0, refreshTicks > 0, entry.pinnedKeys());
        }
        return true;
    }

    public void clearHistory(Player p) {
        if (p != null) navHistory.remove(p.getUniqueId());
    }

    public int historyDepth(Player p) {
        if (p == null) return 0;
        Deque<HistoryEntry> deque = navHistory.get(p.getUniqueId());
        if (deque == null) return 0;
        synchronized (deque) {
            return deque.size();
        }
    }

    private void applyCustomPlaceholders(Player player, Map<String, Object> state, Set<String> pinnedKeys) {
        List<PlaceholderRegistration> snapshot;
        synchronized (placeholders) {
            if (placeholders.isEmpty()) return;
            snapshot = new ArrayList<>(placeholders.values());
        }
        Map<String, Object> view = Collections.unmodifiableMap(state);
        for (PlaceholderRegistration reg : snapshot) {
            if (pinnedKeys != null && pinnedKeys.contains(reg.key())) continue;
            try {
                Object value = reg.provider().resolve(player, reg.key(), view);
                if (value != null) state.put(reg.key(), value);
            } catch (Throwable ignored) {}
        }
    }

    private void openInternal(Player player, String id, YamlMenu yaml, RegisteredMenu reg,
                              Map<String, Object> initialState, int refreshTicks, boolean live) {
        Set<String> pinnedKeys = initialState == null || initialState.isEmpty() ? Set.of() : Set.copyOf(initialState.keySet());
        openInternal(player, id, yaml, reg, initialState, refreshTicks, live, pinnedKeys);
    }

    private void openInternal(Player player, String id, YamlMenu yaml, RegisteredMenu reg,
                              Map<String, Object> initialState, int refreshTicks, boolean live, Set<String> pinnedKeys) {
        openInternal(player, id, yaml, reg, initialState, refreshTicks, live, pinnedKeys, -1L);
    }

    private void openInternal(Player player, String id, YamlMenu yaml, RegisteredMenu reg,
                              Map<String, Object> initialState, int refreshTicks, boolean live, Set<String> pinnedKeys,
                              long maxFrameTick) {
        Map<String, Object> state = new LinkedHashMap<>();
        if (yaml != null) state.putAll(yaml.stateDefaults());
        if (reg != null) state.putAll(reg.stateDefaults());
        BiomeCache biomeCache = new BiomeCache();
        if (live) state.putAll(buildLivePlaceholders(player, 0L, biomeCache));
        try { state.put("player", player.getName()); } catch (Throwable ignored) { state.put("player", ""); }
        state.put("viewport", viewport(player).id());
        if (initialState != null) state.putAll(initialState);
        Set<String> safePinned = pinnedKeys == null || pinnedKeys.isEmpty() ? Set.of() : Set.copyOf(pinnedKeys);
        applyCustomPlaceholders(player, state, safePinned);
        ThemePalette activeTheme = theme(player, id);
        state.put("theme", activeTheme.id());
        state.put(ThemePalette.STATE_KEY, activeTheme);
        if (!fireEvent(new DialogOpenEvent(player, id, state, this))) return;
        boolean loaded = hasPackLoaded(player);
        SpriteAtlas atlas = atlas();
        MenuContext ctx = new MenuContext(player, id, state, atlas, loaded, 0L);
        Dialog dialog;
        Set<String> allowed = Set.of();
        List<DialogInputSpec> inputSpecs = List.of();
        String signature;
        boolean javaRendered = reg != null && reg.renderer() != null;
        if (!loaded && reg != null && reg.fallback() != null) {
            FallbackView view = reg.fallback().renderFallbackView(ctx);
            dialog = view.dialog();
            allowed = view.allowedActions();
            signature = "fallback:" + String.valueOf(dialog);
        } else {
            PixelCanvas canvas = javaRendered ? reg.renderer().render(ctx) : (yaml != null ? yaml.render(atlas, state, player) : null);
            if (canvas == null) throw new IllegalArgumentException("Unknown DialogAPI menu: " + id);
            if (isDebugWireframe(player)) canvas.setDebugWireframe(true);
            Set<String> mergedAllowed = new HashSet<>(canvas.allowedActions());
            List<DialogInputSpec> mergedInputs = new ArrayList<>(canvas.inputs());
            Set<String> visited = new LinkedHashSet<>();
            visited.add(id);
            ChildDialogResolution childResolution = resolveChildDialogs(canvas, player, state, mergedAllowed, mergedInputs, visited);
            allowed = Set.copyOf(mergedAllowed);
            inputSpecs = mergedInputs;
            DialogViewport activeVp = DialogViewport.parse(String.valueOf(state.get("viewport")));
            boolean hide = (javaRendered ? reg.hideFooter() : (yaml != null && yaml.hideFooterFor(activeVp))) && hideFooterEnabled();
            signature = canvas.fastSignature();
            if (!childResolution.signature().isEmpty()) signature = signature + "|" + childResolution.signature();
            dialog = compileOrReuseLiveDialog(canvas, signature, hide, childResolution.dialogs());
        }
        UUID uid = player.getUniqueId();
        biomeCaches.put(uid, biomeCache);
        sessions.put(uid, new ActiveSession(id, state, allowed, player, inputSpecs, safePinned));
        if (live && refreshTicks > 0) {
            LiveRefreshTracker tracker = maxFrameTick > 0L
                ? LiveRefreshTracker.oneShot(refreshTicks, liveTickClock.get() + normalizeEnterTicks(refreshTicks), signature, maxFrameTick)
                : new LiveRefreshTracker(refreshTicks, liveTickClock.get() + refreshTicks, signature);
            liveSessions.put(uid, tracker);
            ensureLiveTask();
        } else {
            liveSessions.remove(uid);
            stopLiveTaskIfEmpty();
        }
        platform.showDialog(player, dialog);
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
            if (tracker.isFinished()) { liveSessions.remove(uid, tracker); continue; }
            if (!tracker.isDue(now)) continue;
            if (!refreshingLive.add(uid)) continue;
            try {
                refreshLiveSession(uid, session, tracker, now);
                if (tracker.isFinished()) liveSessions.remove(uid, tracker);
            } catch (Throwable ex) {
                try { logger().warning("Live refresh failed for " + session.menuId() + ": " + ex.getMessage()); } catch (Throwable ignored) {}
            } finally {
                refreshingLive.remove(uid);
            }
        }
        stopLiveTaskIfEmpty();
    }

    private boolean refreshLiveSession(UUID uid, ActiveSession session, LiveRefreshTracker tracker, long now) {
        long frameTick = tracker.beginRefresh(now);
        return renderLiveSession(uid, session, tracker, frameTick);
    }

    private boolean renderLiveSession(UUID uid, ActiveSession session, LiveRefreshTracker tracker, long frameTick) {
        Player player = session.player();
        Map<String, Object> state = session.state();
        String id = session.menuId();
        YamlMenu yaml = yamlMenus.get(id);
        RegisteredMenu reg = menus.get(id);
        if (yaml == null && reg == null) {
            close(player);
            return false;
        }
        boolean javaRendered = reg != null && reg.renderer() != null;
        BiomeCache biomeCache = biomeCaches.computeIfAbsent(uid, k -> new BiomeCache());
        state.putAll(buildLivePlaceholders(player, frameTick, biomeCache));
        applyCustomPlaceholders(player, state, session.pinnedKeys());
        ThemePalette activeTheme = theme(player, id);
        state.put("theme", activeTheme.id());
        state.put(ThemePalette.STATE_KEY, activeTheme);
        boolean loaded = hasPackLoaded(player);
        SpriteAtlas atlas = atlas();
        MenuContext ctx = new MenuContext(player, id, state, atlas, loaded, frameTick);
        if (!loaded && reg != null && reg.fallback() != null) {
            FallbackView view = reg.fallback().renderFallbackView(ctx);
            Dialog dialog = view.dialog();
            String signature = "fallback:" + String.valueOf(dialog);
            sessions.put(uid, new ActiveSession(id, state, view.allowedActions(), player, List.of(), session.pinnedKeys()));
            if (tracker.shouldEmit(signature)) {
                platform.showDialog(player, dialog);
            }
            return true;
        }
        if (!javaRendered && yaml == null) {
            close(player);
            return false;
        }
        PixelCanvas canvas = javaRendered ? reg.renderer().render(ctx) : yaml.render(atlas, state, player);
        if (canvas == null) {
            close(player);
            return false;
        }
        if (isDebugWireframe(player)) canvas.setDebugWireframe(true);
        Set<String> mergedAllowed = new HashSet<>(canvas.allowedActions());
        List<DialogInputSpec> mergedInputs = new ArrayList<>(canvas.inputs());
        Set<String> visited = new LinkedHashSet<>();
        visited.add(id);
        ChildDialogResolution childResolution = resolveChildDialogs(canvas, player, state, mergedAllowed, mergedInputs, visited);
        String signature = canvas.fastSignature();
        if (!childResolution.signature().isEmpty()) signature = signature + "|" + childResolution.signature();
        if (!tracker.shouldEmit(signature)) return true;
        Set<String> allowed = Set.copyOf(mergedAllowed);
        DialogViewport activeVp = DialogViewport.parse(String.valueOf(state.get("viewport")));
        boolean hide = (javaRendered ? reg.hideFooter() : (yaml != null && yaml.hideFooterFor(activeVp))) && hideFooterEnabled();
        Dialog dialog = compileOrReuseLiveDialog(canvas, signature, hide, childResolution.dialogs());
        sessions.put(uid, new ActiveSession(id, state, allowed, player, mergedInputs, session.pinnedKeys()));
        platform.showDialog(player, dialog);
        return true;
    }

    private Dialog compileOrReuseLiveDialog(PixelCanvas canvas, String signature, boolean hideFooter) {
        return compileOrReuseLiveDialog(canvas, signature, hideFooter, List.of());
    }

    private Dialog compileOrReuseLiveDialog(PixelCanvas canvas, String signature, boolean hideFooter, List<Dialog> resolvedChildDialogs) {
        String key = (hideFooter ? "H:" : "V:") + signature;
        Dialog cached = liveDialogCache.get(key);
        if (cached != null) {
            cacheHits.incrementAndGet();
            return cached;
        }
        cacheMisses.incrementAndGet();
        Dialog compiled = compileCanvas(canvas, hideFooter, resolvedChildDialogs);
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

    public void close(Player p) { platform.closeDialog(p); cleanupSession(p); }
    public void handlePlayerQuit(Player p) {
        UUID uid = p.getUniqueId();
        lastClickNanos.remove(uid);
        biomeCaches.remove(uid);
        viewportCache.remove(uid);
        themeCache.remove(uid);
        debugWireframePlayers.remove(uid);
        cleanupSession(p);
        packLoaded.remove(uid);
    }
    public void markPackLoaded(UUID id, boolean loaded) { packLoaded.put(id, loaded); }

    public void cleanupSession(Player p) {
        UUID uid = p.getUniqueId();
        ActiveSession prev = sessions.remove(uid);
        liveSessions.remove(uid);
        navHistory.remove(uid);
        biomeCaches.remove(uid);
        stopLiveTaskIfEmpty();
        if (prev != null) {
            fireEvent(new DialogCloseEvent(p, prev.menuId(), prev.state(), this));
            RegisteredMenu reg = menus.get(prev.menuId()); if (reg != null && reg.onClose() != null) reg.onClose().accept(p);
        }
    }

    private boolean allowClick(UUID uid) {
        long intervalMs;
        try { intervalMs = config().getLong("clicks.min-interval-ms", 50L); }
        catch (Throwable ignored) { intervalMs = 50L; }
        if (intervalMs <= 0) return true;
        long intervalNanos;
        try { intervalNanos = Math.multiplyExact(intervalMs, 1_000_000L); }
        catch (ArithmeticException ignored) { intervalNanos = Long.MAX_VALUE; }
        long now = clickClock.getAsLong();
        Long previous = lastClickNanos.get(uid);
        if (previous != null) {
            long elapsed = now - previous;
            if (elapsed >= 0 && elapsed < intervalNanos) return false;
        }
        lastClickNanos.put(uid, now);
        return true;
    }

    public void handleClickAction(Player p, String action) {
        handleClickAction(p, action, Map.of());
    }

    public void handleClickAction(Player p, String action, Map<String, Object> inputs) {
        if (p == null || action == null) return;
        Map<String, Object> safeInputs = inputs == null || inputs.isEmpty()
            ? Map.of()
            : Collections.unmodifiableMap(new LinkedHashMap<>(inputs));
        UUID uid = p.getUniqueId();
        ActiveSession session = sessions.get(uid);
        if ("close".equals(action)) {
            if (session != null && !fireEvent(new DialogClickEvent(p, session.menuId(), action, session.state(), this, safeInputs))) return;
            close(p);
            return;
        }
        if (session == null || "noop".equals(action)) return;
        if (!allowClick(uid)) return;
        if (!fireEvent(new DialogClickEvent(p, session.menuId(), action, session.state(), this, safeInputs))) return;
        RegisteredMenu reg = menus.get(session.menuId());
        ClickContext ctx = new ClickContext(p, session.menuId(), action, session.state(), this, safeInputs);
        if (reg != null && reg.click() != null) { reg.click().onClick(ctx); return; }
        if (!session.allowedActions().contains(action)) return;
        boolean rerender = false;
        for (String part : action.split(";")) {
            String act = part.trim();
            if (act.isEmpty() || "noop".equals(act)) continue;
            ActionRegistration handler = findActionHandler(act);
            if (handler == null) continue;
            String argument = actionArgument(handler, act);
            ActionHandler.ActionResult result = handler.handler().handle(ctx, argument);
            if (result == null) continue;
            if (result.rerender()) rerender = true;
            if (result.stop()) {
                if (result.rerender()) refreshActive(p);
                return;
            }
        }
        if (rerender) refreshActive(p);
    }

    public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) {
        return platform.compileCanvas(canvas, hideFooter);
    }

    public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter, List<Dialog> resolvedChildDialogs) {
        return platform.compileCanvas(canvas, hideFooter, resolvedChildDialogs);
    }

    private record ChildDialogResolution(List<Dialog> dialogs, String signature) {}

    /**
     * Resolves child YAML/registered menus referenced by a {@link DialogTypeSpec.DialogList} canvas into
     * compiled child dialogs, merging their allowed actions and inputs and guarding against cycles.
     */
    private ChildDialogResolution resolveChildDialogs(PixelCanvas canvas, Player player, Map<String, Object> state,
                                                      Set<String> mergedAllowed, List<DialogInputSpec> mergedInputs,
                                                      Set<String> visited) {
        if (!(canvas.dialogType() instanceof DialogTypeSpec.DialogList list) || list.menuIds().isEmpty()) {
            return new ChildDialogResolution(List.of(), "");
        }
        List<Dialog> resolved = new ArrayList<>();
        StringBuilder sig = new StringBuilder();
        SpriteAtlas childAtlas = atlas();
        boolean loaded = hasPackLoaded(player);
        boolean hideEnabled = hideFooterEnabled();
        String playerName = "";
        try { if (player != null && player.getName() != null) playerName = player.getName(); } catch (Throwable ignored) {}
        Object parentViewport = state == null ? null : state.get("viewport");
        String viewportId = parentViewport != null ? String.valueOf(parentViewport) : viewport(player).id();
        for (String childId : list.menuIds()) {
            if (childId == null || childId.isBlank()) continue;
            String cid = childId.trim().toLowerCase(Locale.ROOT);
            if (!visited.add(cid)) continue;
            try {
                YamlMenu childYaml = yamlMenus.get(cid);
                RegisteredMenu childReg = menus.get(cid);
                if (childYaml == null && childReg == null) continue;
                boolean childJava = childReg != null && childReg.renderer() != null;
                Map<String, Object> childState = new LinkedHashMap<>();
                if (childYaml != null) childState.putAll(childYaml.stateDefaults());
                if (childReg != null) childState.putAll(childReg.stateDefaults());
                childState.put("player", playerName);
                childState.put("viewport", viewportId);
                applyCustomPlaceholders(player, childState, Set.of());
                ThemePalette childTheme = theme(player, cid);
                childState.put("theme", childTheme.id());
                childState.put(ThemePalette.STATE_KEY, childTheme);
                MenuContext childCtx = new MenuContext(player, cid, childState, childAtlas, loaded, 0L);
                PixelCanvas childCanvas = childJava ? childReg.renderer().render(childCtx)
                    : (childYaml != null ? childYaml.render(childAtlas, childState, player) : null);
                if (childCanvas == null) continue;
                if (isDebugWireframe(player)) childCanvas.setDebugWireframe(true);
                if (childCanvas.externalTitle() == null) {
                    Component childTitle = childCanvas.title();
                    String plain = "";
                    if (childTitle != null) {
                        try { plain = PlainTextComponentSerializer.plainText().serialize(childTitle); }
                        catch (Throwable ignored) { plain = ""; }
                    }
                    childCanvas.setExternalTitle(plain != null && !plain.isBlank()
                        ? childTitle : Component.text(prettifyMenuId(cid)));
                }
                DialogViewport childVp = DialogViewport.parse(String.valueOf(childState.get("viewport")));
                boolean childHide = (childJava ? childReg.hideFooter() : (childYaml != null && childYaml.hideFooterFor(childVp))) && hideEnabled;
                Dialog childDialog = platform.compileCanvas(childCanvas, childHide, List.of());
                if (childDialog != null) resolved.add(childDialog);
                if (mergedAllowed != null) mergedAllowed.addAll(childCanvas.allowedActions());
                if (mergedInputs != null) {
                    for (DialogInputSpec input : childCanvas.inputs()) {
                        if (input == null) continue;
                        boolean dup = false;
                        for (DialogInputSpec existing : mergedInputs) {
                            if (existing != null && existing.key().equals(input.key())) { dup = true; break; }
                        }
                        if (!dup) mergedInputs.add(input);
                    }
                }
                sig.append(cid).append(childHide ? "H=" : "V=").append(childCanvas.fastSignature()).append(';');
            } catch (Throwable ex) {
                try { logger().warning("Failed resolving dialog_list child '" + cid + "': " + ex.getMessage()); }
                catch (Throwable ignored) {}
            }
        }
        return new ChildDialogResolution(List.copyOf(resolved), sig.toString());
    }

    private static String prettifyMenuId(String id) {
        if (id == null) return "";
        String[] parts = id.replace('-', ' ').replace('_', ' ').trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) sb.append(part.substring(1));
        }
        return sb.isEmpty() ? id : sb.toString();
    }

    public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {
        platform.setResourcePack(player, packId, url, sha1, prompt, required);
    }

    public String extractClickAction(PlayerCustomClickEvent event) {
        return platform.extractClickAction(event);
    }

    public Map<String, Object> extractClickInputs(Player player, PlayerCustomClickEvent event) {
        ActiveSession session = player == null ? null : sessions.get(player.getUniqueId());
        return platform.extractInputValues(event, session != null ? session.inputSpecs() : List.of());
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
        themeRegistry.loadDirectory(themesDir, log);
        themeRegistry.setDefaultTheme(cfg.getString("theme", "obsidian_cyan"));
        Map<String, List<Map<?, ?>>> partials = PartialExpander.loadPartialsDirectory(partialsDir, log);
        globalPartials = partials;
        Map<String, YamlMenu> loaded = new LinkedHashMap<>();
        if (Files.isDirectory(menusDir)) try (Stream<Path> walk = Files.list(menusDir)) {
            walk.filter(Files::isRegularFile).filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".yml")).sorted()
                .forEach(p -> { try { YamlMenu m = YamlMenu.load(p, partials); loaded.put(m.id(), m); }
                    catch (Exception ex) { log.warning("Failed loading " + p.getFileName() + ": " + ex.getMessage()); } });
        } catch (IOException ex) { log.warning("Failed scanning menus dir: " + ex.getMessage()); }
        yamlMenus = Map.copyOf(loaded);
        syncYamlMenuCommands(loaded.values());
        Map<String, byte[]> extra = new LinkedHashMap<>();
        List<Consumer<SpriteAtlas>> contribs = new ArrayList<>();
        synchronized (assets) { for (Consumer<AssetRegistrar> c : assets.values()) contribs.add(a -> c.accept(new AssetRegistrar(a, extra))); }
        for (YamlMenu m : loaded.values()) contribs.add(m::contributeToAtlas);

        builtPack = ResourcePackBuilder.build(new ResourcePackBuilder.Options(cfg.getBoolean("pack.disable-menu-blur", true),
            cfg.getBoolean("pack.transparent-menu-backdrop", true), cfg.getBoolean("pack.include-chrome-shaders", true)), assetsDir, contribs, extra);
        pinnedCache.clear(); dialogCache.clear(); liveDialogCache.clear(); packGeneration.incrementAndGet();
        try { stagedZipPath = ResourcePackBuilder.writeToDirectory(builtPack, packDir); } catch (IOException ex) { log.severe("Failed writing pack zip: " + ex.getMessage()); }

        String mode = cfg.getString("pack.hosting", "auto");
        String resolvedId = resolveConfiguredPackHostId(mode);
        if (packHost == null || !packHost.id().equals(resolvedId)) {
            if (packHost != null) packHost.stop();
            packHost = createPackHost(mode);
            if ((started || notifyHost) && packHost != null) packHost.start(builtPack, stagedZipPath);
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

    /** Applies a batch of state updates (null values remove keys) and performs a single re-render. */
    public boolean updateState(Player p, Map<String, Object> updates) {
        ActiveSession session = p == null ? null : sessions.get(p.getUniqueId());
        if (session == null) return false;
        if (updates != null) {
            for (Map.Entry<String, Object> entry : updates.entrySet()) {
                if (entry.getKey() == null) continue;
                if (entry.getValue() == null) session.state().remove(entry.getKey());
                else session.state().put(entry.getKey(), entry.getValue());
            }
        }
        return refreshActive(p);
    }

    /** Removes one session state key and immediately re-renders the active menu. */
    public boolean removeSessionState(Player p, String key) {
        ActiveSession session = p == null ? null : sessions.get(p.getUniqueId());
        if (session == null) return false;
        session.state().remove(key);
        return refreshActive(p);
    }

    /** Refreshes every active session whose menu id matches {@code menuId}; returns the number refreshed. */
    public int broadcastRefresh(String menuId) {
        if (menuId == null) return 0;
        String id = menuId.trim().toLowerCase(Locale.ROOT);
        if (id.isEmpty()) return 0;
        List<Player> players = new ArrayList<>();
        for (ActiveSession session : sessions.values()) {
            if (id.equals(session.menuId()) && session.player() != null) players.add(session.player());
        }
        int refreshed = 0;
        for (Player player : players) {
            if (refreshActive(player)) refreshed++;
        }
        return refreshed;
    }

    /** Re-renders and pushes the player's active menu with its current state. */
    public boolean refreshActive(Player p) {
        if (p == null) return false;
        UUID uid = p.getUniqueId();
        ActiveSession session = sessions.get(uid);
        if (session == null) return false;
        ThemePalette activeTheme = theme(p, session.menuId());
        session.state().put("theme", activeTheme.id());
        session.state().put(ThemePalette.STATE_KEY, activeTheme);
        LiveRefreshTracker tracker = liveSessions.get(uid);
        if (tracker != null) {
            // Preserve the current animation frame tick on state-triggered refreshes.
            return renderLiveSession(uid, session, tracker, tracker.frameTick());
        }
        String id = session.menuId();
        YamlMenu yaml = yamlMenus.get(id);
        RegisteredMenu reg = menus.get(id);
        if (yaml == null && reg == null) {
            close(p);
            return false;
        }
        boolean loaded = hasPackLoaded(p);
        SpriteAtlas atlas = atlas();
        applyCustomPlaceholders(p, session.state(), session.pinnedKeys());
        session.state().put("theme", activeTheme.id());
        session.state().put(ThemePalette.STATE_KEY, activeTheme);
        long preservedTick = session.state().get("tick") instanceof Number n ? n.longValue() : 0L;
        MenuContext ctx = new MenuContext(p, id, session.state(), atlas, loaded, preservedTick);
        Dialog dialog;
        Set<String> allowed;
        List<DialogInputSpec> inputSpecs = List.of();
        boolean javaRendered = reg != null && reg.renderer() != null;
        if (!loaded && reg != null && reg.fallback() != null) {
            FallbackView view = reg.fallback().renderFallbackView(ctx);
            dialog = view.dialog();
            allowed = view.allowedActions();
        } else {
            PixelCanvas canvas = javaRendered ? reg.renderer().render(ctx) : (yaml != null ? yaml.render(atlas, session.state(), p) : null);
            if (canvas == null) {
                close(p);
                return false;
            }
            if (isDebugWireframe(p)) canvas.setDebugWireframe(true);
            Set<String> mergedAllowed = new HashSet<>(canvas.allowedActions());
            List<DialogInputSpec> mergedInputs = new ArrayList<>(canvas.inputs());
            Set<String> visited = new LinkedHashSet<>();
            visited.add(id);
            ChildDialogResolution childResolution = resolveChildDialogs(canvas, p, session.state(), mergedAllowed, mergedInputs, visited);
            allowed = Set.copyOf(mergedAllowed);
            inputSpecs = mergedInputs;
            DialogViewport activeVp = DialogViewport.parse(String.valueOf(session.state().get("viewport")));
            boolean hide = (javaRendered ? reg.hideFooter() : (yaml != null && yaml.hideFooterFor(activeVp))) && hideFooterEnabled();
            String signature = canvas.fastSignature();
            if (!childResolution.signature().isEmpty()) signature = signature + "|" + childResolution.signature();
            dialog = compileOrReuseLiveDialog(canvas, signature, hide, childResolution.dialogs());
        }
        sessions.put(uid, new ActiveSession(id, session.state(), allowed, p, inputSpecs, session.pinnedKeys()));
        platform.showDialog(p, dialog);
        return true;
    }

    /** Returns {@code true} when {@code sender} may open {@code menuId} through {@code /dialogapi open}. */
    public boolean canOpenViaCommand(CommandSender sender, String menuId) {
        if (menuId == null) return false;
        String id = menuId.trim().toLowerCase(Locale.ROOT);
        if (id.isEmpty()) return false;
        YamlMenu yaml = yamlMenus.get(id);
        RegisteredMenu reg = menus.get(id);
        if (yaml == null && reg == null) return false;
        if (sender != null && sender.hasPermission("dialogapi.admin")) return true;
        MenuOptions options = reg != null
            ? reg.options()
            : MenuOptions.builder().permission(yaml.permission()).commandOpenable(yaml.commandOpenable()).build();
        if (!options.commandOpenable()) return false;
        String permission = options.permission();
        if (permission != null && !permission.isBlank()) {
            return sender != null && sender.hasPermission(permission);
        }
        return true;
    }

    private boolean unregisterYamlMenuCommands() {
        registeredMenuCommands.clear();
        try {
            List<Command> snapshot;
            synchronized (dynamicCommands) {
                snapshot = new ArrayList<>(dynamicCommands);
                dynamicCommands.clear();
            }
            if (snapshot.isEmpty()) return false;
            if (Bukkit.getServer() == null) return false;
            CommandMap commandMap = Bukkit.getCommandMap();
            Map<String, Command> known = commandMap.getKnownCommands();
            for (Command cmd : snapshot) {
                if (cmd == null) continue;
                try { cmd.unregister(commandMap); } catch (Throwable ignored) {}
                if (known != null) {
                    try {
                        List<String> stale = new ArrayList<>();
                        for (Map.Entry<String, Command> entry : known.entrySet()) {
                            if (entry.getValue() == cmd) stale.add(entry.getKey());
                        }
                        for (String name : stale) known.remove(name);
                    } catch (Throwable ignored) {}
                }
            }
            return true;
        } catch (Throwable ignored) {
            // Headless test servers have no CommandMap; nothing to unregister.
            return false;
        }
    }

    private static String normalizeMenuCommandName(String raw) {
        if (raw == null) return "";
        String name = raw.trim().toLowerCase(Locale.ROOT);
        while (name.startsWith("/")) name = name.substring(1);
        int space = name.indexOf(' ');
        if (space >= 0) name = name.substring(0, space);
        return name;
    }

    private void syncYamlMenuCommands(Collection<YamlMenu> menus) {
        boolean removedAny = unregisterYamlMenuCommands();
        List<Command> toRegister = new ArrayList<>();
        for (YamlMenu menu : menus) {
            if (menu == null) continue;
            String primaryRaw = normalizeMenuCommandName(menu.command());
            if (primaryRaw.isEmpty()) continue;
            List<String> validNames = new ArrayList<>();
            if (!RESERVED_MENU_COMMANDS.contains(primaryRaw) && !registeredMenuCommands.containsKey(primaryRaw)) {
                validNames.add(primaryRaw);
            }
            List<String> aliases = menu.aliases();
            if (aliases != null) {
                for (String aliasRaw : aliases) {
                    String alias = normalizeMenuCommandName(aliasRaw);
                    if (alias.isEmpty() || RESERVED_MENU_COMMANDS.contains(alias)) continue;
                    if (registeredMenuCommands.containsKey(alias) || validNames.contains(alias)) continue;
                    validNames.add(alias);
                }
            }
            if (validNames.isEmpty()) continue;
            for (String name : validNames) registeredMenuCommands.put(name, menu.id());
            if (Bukkit.getServer() == null) continue;
            String cmdName = validNames.get(0);
            List<String> cmdAliases = validNames.size() > 1 ? new ArrayList<>(validNames.subList(1, validNames.size())) : new ArrayList<>();
            String description = menu.commandDescription();
            String desc = description == null || description.isBlank() ? "Open the " + menu.id() + " DialogAPI menu" : description;
            String menuId = menu.id();
            BukkitCommand cmd = new BukkitCommand(cmdName, desc, "/" + cmdName, cmdAliases) {
                @Override
                public boolean execute(CommandSender sender, String commandLabel, String[] args) {
                    if (!(sender instanceof Player player)) {
                        sender.sendMessage(Component.text("[DialogAPI] This command can only be used by players.", NamedTextColor.RED));
                        return true;
                    }
                    if (!canOpenViaCommand(sender, menuId)) {
                        sender.sendMessage(Component.text("[DialogAPI] You do not have permission to open menu '" + menuId + "' via command.", NamedTextColor.RED));
                        return true;
                    }
                    try {
                        open(player, menuId);
                    } catch (IllegalArgumentException ex) {
                        sender.sendMessage(Component.text("[DialogAPI] " + ex.getMessage(), NamedTextColor.RED));
                    }
                    return true;
                }

                @Override
                public List<String> tabComplete(CommandSender sender, String alias, String[] args) {
                    return List.of();
                }
            };
            toRegister.add(cmd);
        }
        if (Bukkit.getServer() == null) return;
        if (toRegister.isEmpty()) {
            if (removedAny) syncServerCommands();
            return;
        }
        try {
            CommandMap commandMap = Bukkit.getCommandMap();
            for (Command cmd : toRegister) {
                commandMap.register("dialogapi", cmd);
                dynamicCommands.add(cmd);
            }
            syncServerCommands();
        } catch (Throwable ignored) {
            // Headless/proxy environments may lack a command map; name mappings remain available.
        }
    }

    private static void syncServerCommands() {
        try {
            if (Bukkit.getServer() == null) return;
            Object server = Bukkit.getServer();
            Method sync = server.getClass().getMethod("syncCommands");
            sync.setAccessible(true);
            sync.invoke(server);
        } catch (Throwable ignored) {
            // Command sync is best-effort; some server implementations do not expose syncCommands().
        }
    }

    public PackHost packHost() { return packHost; }
    public boolean hideFooterEnabled() { return config().getBoolean("pack.include-chrome-shaders", true); }
    public boolean hasPackLoaded(Player p) { return packLoaded.getOrDefault(p.getUniqueId(), packHost != null && packHost.defaultAssumedLoaded()); }
    public void sendPack(Player p) { if (packHost != null) packHost.sendToPlayer(p); }
    public boolean isPackReady() { return builtPack != null; }
    public SpriteAtlas atlas() { if (builtPack == null) ensurePackStaged(); return builtPack.atlas(); }
    public int cachedDialogCount() { return pinnedCache.size() + dialogCache.size() + liveDialogCache.size(); }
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
