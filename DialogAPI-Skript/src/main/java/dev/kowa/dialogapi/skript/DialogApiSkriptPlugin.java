package dev.kowa.dialogapi.skript;

import dev.kowa.dialogapi.DialogAPI;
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
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        service = DialogSkriptService.install(this);
        DialogAPI.engine().registerAssets("dialogapi_skript", service::contributeAssets);
        try {
            SkriptAddon addon = ch.njol.skript.Skript.instance().registerAddon(getClass(), getName());
            addon.loadModules(new DialogSkriptModule());
        } catch (Throwable ex) {
            getLogger().log(Level.SEVERE, "Failed to register DialogAPI-skript syntax", ex);
            getServer().getPluginManager().disablePlugin(this);
            return;
        }
        if (DialogAPI.engine().isPackReady()) DialogAPI.engine().rebuildPack();
        getLogger().info("DialogAPI-skript enabled (DialogAPI pack host: " + DialogAPI.packInfo().hostSummary() + ").");
    }

    @Override
    public void onDisable() {
        DialogSkriptService.uninstall();
        service = null;
    }
}
