package dev.kowa.dialogapi.skript;

import dev.kowa.dialogapi.DialogAPI;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.skript.model.ScriptAsset;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.logging.Level;

/** Runtime bridge between Skript-authored definitions and the active DialogAPI engine. */
public final class DialogSkriptService {

    public static final String ASSET_SOURCE_ID = "dialogapi_skript";

    public record RegisteredScriptMenu(ScriptMenu menu, YamlMenu yaml) {}

    private static DialogSkriptService instance;

    private final DialogApiSkriptPlugin plugin;
    private final Map<String, ScriptAsset> assets = new LinkedHashMap<>();
    private final Map<String, RegisteredScriptMenu> menus = new LinkedHashMap<>();
    private boolean rebuildScheduled;

    DialogSkriptService(DialogApiSkriptPlugin plugin) {
        this.plugin = plugin;
    }

    static DialogSkriptService install(DialogApiSkriptPlugin plugin) {
        instance = new DialogSkriptService(plugin);
        return instance;
    }

    static void uninstall() { instance = null; }

    public static DialogSkriptService get() { return instance; }

    synchronized Set<String> menuIds() { return new LinkedHashSet<>(menus.keySet()); }

    synchronized void clear() {
        assets.clear();
        menus.clear();
        rebuildScheduled = false;
    }

    /**
     * Resolves a script asset path within the script file's directory.
     * Rejects blank paths, escapes outside the script directory, absolute paths outside it,
     * and any symbolic link (including symlinked parent directories).
     */
    public static Path resolveAssetPath(Path scriptDirectory, String rawPath) {
        if (rawPath == null || rawPath.isBlank()) {
            throw new IllegalArgumentException("DialogAPI asset path must not be blank");
        }
        if (scriptDirectory == null) {
            throw new IllegalArgumentException("DialogAPI asset directory is unavailable for path: " + rawPath);
        }
        Path root = scriptDirectory.toAbsolutePath().normalize();
        if (Files.isSymbolicLink(root)) {
            throw new IllegalArgumentException("DialogAPI asset directory must not be a symbolic link: " + root);
        }
        Path raw;
        try {
            raw = Path.of(rawPath);
        } catch (InvalidPathException ex) {
            throw new IllegalArgumentException("Invalid DialogAPI asset path: " + rawPath, ex);
        }
        Path candidate = (raw.isAbsolute() ? raw : root.resolve(raw)).normalize();
        if (!candidate.startsWith(root) || candidate.equals(root)) {
            throw new IllegalArgumentException("DialogAPI asset path escapes allowed directory: " + rawPath);
        }
        Path current = root;
        for (Path part : root.relativize(candidate)) {
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) {
                throw new IllegalArgumentException("DialogAPI asset path must not traverse symbolic links: " + rawPath);
            }
        }
        try {
            Path realRoot = root.toRealPath();
            if (Files.exists(candidate, LinkOption.NOFOLLOW_LINKS)) {
                Path realCandidate = candidate.toRealPath();
                if (!realCandidate.startsWith(realRoot)) {
                    throw new IllegalArgumentException("DialogAPI asset path escapes allowed directory: " + rawPath);
                }
            }
        } catch (NoSuchFileException ignored) {
            // Non-existent files resolve structurally; callers check Files.isRegularFile.
        } catch (InvalidPathException ex) {
            throw new IllegalArgumentException("Invalid DialogAPI asset path: " + rawPath, ex);
        } catch (IOException ex) {
            throw new IllegalArgumentException("Could not validate DialogAPI asset path: " + rawPath, ex);
        }
        return candidate;
    }

    public synchronized void registerAsset(ScriptAsset asset) {
        assets.put(asset.key(), asset);
        schedulePackRebuild();
    }

    public synchronized void registerMenu(ScriptMenu menu) {
        YamlMenu yaml;
        try {
            yaml = menu.build();
        } catch (RuntimeException ex) {
            throw new IllegalArgumentException("Could not compile DialogAPI menu '" + menu.id() + "': " + ex.getMessage(), ex);
        }
        DialogEngine engine = DialogAPI.engine();
        DialogEngine.MenuRenderer renderer = ctx -> yaml.render(ctx.atlas(), ctx.state());
        DialogEngine.FallbackRenderer fallback = new NativeFallback(menu);
        if (yaml.refreshTicks() > 0) {
            engine.registerLiveMenu(plugin, menu.id(), yaml.refreshTicks(), renderer, null, fallback, null, menu.stateDefaults(), menu.hideFooter());
        } else {
            engine.registerMenu(plugin, menu.id(), renderer, null, fallback, null, menu.stateDefaults(), menu.hideFooter());
        }
        menus.put(menu.id(), new RegisteredScriptMenu(menu, yaml));
        schedulePackRebuild();
    }

    public synchronized RegisteredScriptMenu registeredMenu(String id) {
        return menus.get(id == null ? null : ScriptMenu.normalizeId(id));
    }

    public synchronized void contributeAssets(DialogEngine.AssetRegistrar registrar) {
        for (ScriptAsset asset : assets.values()) {
            try {
                asset.apply(registrar);
            } catch (Exception ex) {
                plugin.getLogger().warning("Failed registering script asset " + asset.key() + ": " + ex.getMessage());
            }
        }
        for (RegisteredScriptMenu registered : menus.values()) {
            try {
                registered.yaml().contributeToAtlas(registrar.atlas());
            } catch (RuntimeException ex) {
                plugin.getLogger().warning("Failed binding script menu " + registered.menu().id() + ": " + ex.getMessage());
            }
        }
    }

    public void schedulePackRebuild() {
        if (Bukkit.getServer() == null || !plugin.isEnabled()) return;
        if (rebuildScheduled) return;
        rebuildScheduled = true;
        try {
            Bukkit.getScheduler().runTask(plugin, () -> {
                rebuildScheduled = false;
                if (instance != this) return;
                try {
                    DialogEngine engine = DialogAPI.engine();
                    if (engine.isPackReady()) engine.rebuildPack();
                } catch (Throwable ex) {
                    plugin.getLogger().log(Level.WARNING, "Failed rebuilding DialogAPI pack for Skript assets", ex);
                }
            });
        } catch (Throwable ignored) {
            rebuildScheduled = false;
        }
    }

    public void open(Player player, String menuId, Map<String, Object> state) {
        DialogAPI.engine().open(player, menuId, state == null ? null : new LinkedHashMap<>(state));
    }

    public void close(Player player) {
        DialogAPI.engine().close(player);
    }

    public boolean refresh(Player player) {
        return DialogAPI.engine().refreshActive(player);
    }

    public boolean setState(Player player, String key, Object value) {
        return DialogAPI.engine().setSessionState(player, key, value);
    }

    public boolean removeState(Player player, String key) {
        return DialogAPI.engine().removeSessionState(player, key);
    }

    public static boolean validAssetFile(Path file) {
        return Files.isRegularFile(file);
    }
}
