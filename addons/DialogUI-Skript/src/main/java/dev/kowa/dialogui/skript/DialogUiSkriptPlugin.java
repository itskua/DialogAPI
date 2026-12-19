package dev.kowa.dialogui.skript;

import dev.kowa.dialogui.DialogUI;
import dev.kowa.dialogui.api.DialogEngine;
import org.bukkit.plugin.java.JavaPlugin;
import org.skriptlang.skript.addon.SkriptAddon;

import java.util.logging.Level;

/** Paper plugin entry point for the DialogUI Skript addon. */
public final class DialogUiSkriptPlugin extends JavaPlugin {

    private DialogSkriptService service;

    @Override
    public void onEnable() {
        if (!DialogUI.isAvailable()) {
            getLogger().severe("DialogUI is not available. Disabling DialogUI-Skript.");
            disableSelf();
            return;
        }
        if (!isSkriptEnabled()) {
            getLogger().severe("Skript is not enabled. Disabling DialogUI-Skript.");
            disableSelf();
            return;
        }
        service = DialogSkriptService.install(this);
        DialogUI.engine().registerAssets(this, DialogSkriptService.ASSET_SOURCE_ID, service::contributeAssets);
        try {
            SkriptAddon addon = ch.njol.skript.Skript.instance().registerAddon(getClass(), getName());
            addon.loadModules(new DialogSkriptModule());
        } catch (Throwable ex) {
            getLogger().log(Level.SEVERE, "Failed to register DialogUI-Skript syntax", ex);
            cleanupRegistrations();
            disableSelf();
            return;
        }
        if (DialogUI.engine().isPackReady()) DialogUI.engine().rebuildPack();
        getLogger().info("DialogUI-Skript enabled (DialogUI pack host: " + DialogUI.packInfo().hostSummary() + ").");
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
            getLogger().log(Level.SEVERE, "Failed to disable DialogUI-Skript", ex);
        }
    }

    private void cleanupRegistrations() {
        DialogSkriptService svc = service;
        service = null;
        if (DialogUI.isAvailable()) {
            DialogEngine engine = DialogUI.engine();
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
