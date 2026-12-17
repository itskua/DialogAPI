package dev.kowa.dialogapi.skript;

import dev.kowa.dialogapi.DialogAPI;
import dev.kowa.dialogapi.api.DialogEngine;
import org.bukkit.plugin.java.JavaPlugin;
import org.skriptlang.skript.addon.SkriptAddon;

import java.util.logging.Level;

/** Paper plugin entry point for the DialogAPI Skript addon. */
public final class DialogApiSkriptPlugin extends JavaPlugin {

    private DialogSkriptService service;

    @Override
    public void onEnable() {
        if (!DialogAPI.isAvailable()) {
            getLogger().severe("DialogAPI is not available. Disabling DialogAPI-skript.");
            disableSelf();
            return;
        }
        if (!isSkriptEnabled()) {
            getLogger().severe("Skript is not enabled. Disabling DialogAPI-skript.");
            disableSelf();
            return;
        }
        service = DialogSkriptService.install(this);
        DialogAPI.engine().registerAssets(this, DialogSkriptService.ASSET_SOURCE_ID, service::contributeAssets);
        try {
            SkriptAddon addon = ch.njol.skript.Skript.instance().registerAddon(getClass(), getName());
            addon.loadModules(new DialogSkriptModule());
        } catch (Throwable ex) {
            getLogger().log(Level.SEVERE, "Failed to register DialogAPI-skript syntax", ex);
            cleanupRegistrations();
            disableSelf();
            return;
        }
        if (DialogAPI.engine().isPackReady()) DialogAPI.engine().rebuildPack();
        getLogger().info("DialogAPI-skript enabled (DialogAPI pack host: " + DialogAPI.packInfo().hostSummary() + ").");
    }

    @Override
    public void onDisable() {
        cleanupRegistrations();
    }

    private boolean isSkriptEnabled() {
        try {
            return getServer() != null && getServer().getPluginManager() != null
                && getServer().getPluginManager().isPluginEnabled("Skript");
        } catch (Throwable ignored) {
            return false;
        }
    }

    private void disableSelf() {
        try {
            getServer().getPluginManager().disablePlugin(this);
        } catch (Throwable ex) {
            getLogger().log(Level.SEVERE, "Failed to disable DialogAPI-skript", ex);
        }
    }

    private void cleanupRegistrations() {
        DialogSkriptService svc = service;
        service = null;
        if (DialogAPI.isAvailable()) {
            DialogEngine engine = DialogAPI.engine();
            if (svc != null) {
                for (String id : svc.menuIds()) engine.unregisterMenu(id);
            }
            engine.unregisterAssets(DialogSkriptService.ASSET_SOURCE_ID);
            engine.unregisterAll(this);
        }
        if (svc != null) svc.clear();
        DialogSkriptService.uninstall();
    }
}
