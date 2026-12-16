package dev.kowa.dialogapi.skript;

import dev.kowa.dialogapi.DialogAPI;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.skript.model.ScriptAsset;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Level;

/** Runtime bridge between Skript-authored definitions and the active DialogAPI engine. */
public final class DialogSkriptService {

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

    public static Path resolveAssetPath(Path scriptDirectory, String rawPath) {
        Path path = Path.of(rawPath);
        if (!path.isAbsolute() && scriptDirectory != null) path = scriptDirectory.resolve(path);
        return path.toAbsolutePath().normalize();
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
        DialogEngine.FallbackRenderer fallback = ctx -> NativeFallback.build(menu, ctx);
        if (yaml.refreshTicks() > 0) {
            engine.registerLiveMenu(menu.id(), yaml.refreshTicks(), renderer, null, fallback, null, menu.stateDefaults(), menu.hideFooter());
        } else {
            engine.registerMenu(menu.id(), renderer, null, fallback, null, menu.stateDefaults(), menu.hideFooter());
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
