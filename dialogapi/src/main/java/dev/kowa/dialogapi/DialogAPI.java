package dev.kowa.dialogapi;

import dev.kowa.dialogapi.api.DialogEngine;
import io.papermc.paper.dialog.Dialog;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.util.Map;
import java.util.function.Consumer;

/** Static facade over the active {@link DialogEngine} service. */
public final class DialogAPI {

    private static volatile DialogEngine instance;

    private DialogAPI() {}

    public static void bind(DialogEngine engine) { instance = engine; }
    public static boolean isAvailable() { return instance != null; }

    public static DialogEngine engine() {
        DialogEngine e = instance;
        if (e == null) throw new IllegalStateException("DialogAPI is not initialized yet.");
        return e;
    }

    public static void registerAssets(String ns, Consumer<DialogEngine.AssetRegistrar> c) { engine().registerAssets(ns, c); }
    public static void registerMenu(String id, DialogEngine.MenuRenderer r, DialogEngine.ClickHandler h, DialogEngine.FallbackRenderer f) { engine().registerMenu(id, r, h, f, null); }
    public static void registerCallback(String id, DialogEngine.ClickHandler h) { engine().registerCallback(id, h); }
    public static void seedMenuYaml(Plugin owner, String res, String file) { engine().seedMenuYaml(owner, res, file); }
    public static void open(Player p, String menuId) { engine().open(p, menuId); }
    public static void open(Player p, String menuId, Map<String, Object> state) { engine().open(p, menuId, state); }
    public static void open(Player p, Dialog dialog) { engine().open(p, dialog); }
    public static void close(Player p) { engine().close(p); }
    public static void rebuildPack() { engine().rebuildPack(); }
    public static boolean hasPackLoaded(Player p) { return engine().hasPackLoaded(p); }
    public static void sendPack(Player p) { engine().sendPack(p); }
    public static boolean isPackReady() { return engine().isPackReady(); }
    public static DialogEngine.PackInfo packInfo() { return engine().packInfo(); }
}
