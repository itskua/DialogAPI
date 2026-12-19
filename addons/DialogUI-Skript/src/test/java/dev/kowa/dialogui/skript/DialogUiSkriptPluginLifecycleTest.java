package dev.kowa.dialogui.skript;

import dev.kowa.dialogui.DialogUI;
import dev.kowa.dialogui.api.DialogEngine;
import dev.kowa.dialogui.canvas.PixelCanvas;
import dev.kowa.dialogui.platform.DialogPlatform;
import dev.kowa.dialogui.skript.model.ScriptMenu;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Server;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.PluginManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class DialogUiSkriptPluginLifecycleTest {

    @AfterEach
    void resetStaticState() {
        DialogUI.bind(null);
        DialogSkriptService.uninstall();
    }

    @Test
    void skriptDisabledDoesNotInstallServiceOrRegisterAssets(@TempDir Path tmp) throws Exception {
        Fixture fx = new Fixture(tmp, false);
        DialogUiSkriptPlugin plugin = fx.plugin();

        plugin.onEnable();

        assertNull(DialogSkriptService.get(), "Service must not be installed when Skript is disabled");
        assertFalse(fx.engine.unregisterAssets(DialogSkriptService.ASSET_SOURCE_ID),
            "skript asset source must not be registered when Skript is disabled");
        assertEquals(1, fx.disableCalls.get(), "Plugin must request its own disable when Skript is disabled");
    }

    @Test
    void registrationFailureUnwindsServiceAndAssets(@TempDir Path tmp) throws Exception {
        Fixture fx = new Fixture(tmp, true);
        DialogUiSkriptPlugin plugin = fx.plugin();

        plugin.onEnable();

        assertNull(DialogSkriptService.get(), "Failed registration must uninstall the service");
        assertFalse(fx.engine.unregisterAssets(DialogSkriptService.ASSET_SOURCE_ID),
            "Failed Skript addon registration must unregister the dialogui_skript asset source");
        assertEquals(1, fx.disableCalls.get(), "Failed registration must disable the plugin");
        assertDoesNotThrow(plugin::onDisable, "onDisable after a failed onEnable must be safe");
    }

    @Test
    void onDisableUnregistersAssetSourceMenusAndService(@TempDir Path tmp) throws Exception {
        Fixture fx = new Fixture(tmp, false);
        DialogUiSkriptPlugin plugin = fx.plugin();

        DialogEngine engine = fx.engine;
        engine.registerAssets(plugin, DialogSkriptService.ASSET_SOURCE_ID, registrar -> {});
        DialogSkriptService service = DialogSkriptService.install(plugin);
        setPluginField(plugin, "service", service);
        ScriptMenu menu = new ScriptMenu("shop", 320, 160);
        menu.addRoundedBox("shop_bg", 300, 140, "#11141C", "#2B3246", "#1A2030");
        service.registerMenu(menu);

        CommandSender admin = (CommandSender) Proxy.newProxyInstance(CommandSender.class.getClassLoader(), new Class<?>[]{CommandSender.class}, (proxy, method, args) -> switch (method.getName()) {
            case "hasPermission" -> true;
            case "getName" -> "Admin";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "Admin";
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
        assertTrue(engine.canOpenViaCommand(admin, "shop"), "Menu should be registered before onDisable");

        plugin.onDisable();

        assertNull(DialogSkriptService.get(), "onDisable must uninstall the service");
        assertFalse(engine.canOpenViaCommand(admin, "shop"), "onDisable must unregister Skript menus");
        assertFalse(engine.unregisterAssets(DialogSkriptService.ASSET_SOURCE_ID),
            "onDisable must unregister the dialogui_skript asset source");
        assertTrue(service.menuIds().isEmpty(), "onDisable must clear service menu tracking");
    }

    private static void setPluginField(DialogUiSkriptPlugin plugin, String name, Object value) throws Exception {
        Field f = DialogUiSkriptPlugin.class.getDeclaredField(name);
        f.setAccessible(true);
        f.set(plugin, value);
    }

    private static final class Fixture {
        final AtomicInteger disableCalls = new AtomicInteger();
        final DialogUiSkriptPlugin plugin;
        final DialogEngine engine;

        Fixture(Path tmp, boolean skriptEnabled) throws Exception {
            Server server = server(skriptEnabled, disableCalls);
            this.plugin = allocatePlugin(server, tmp.resolve("skript-data"));
            Plugin owner = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getDataFolder" -> tmp.resolve("dialogui-data").toFile();
                case "getConfig" -> pluginConfig();
                case "getLogger" -> Logger.getLogger("DialogUiSkriptLifecycleTest");
                case "getName" -> "DialogUiEngineTestHost";
                case "isEnabled" -> true;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "DialogUiEngineTestHost";
                default -> TestRegistryAccess.defaultReturn(method.getReturnType());
            });
            this.engine = new DialogEngine(owner, new StubPlatform(), () -> 0L);
            DialogUI.bind(engine);
        }

        DialogUiSkriptPlugin plugin() { return plugin; }

        private static YamlConfiguration pluginConfig() {
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.set("pack.hosting", "none");
            cfg.set("cache.prewarm", false);
            cfg.set("clicks.min-interval-ms", 0);
            return cfg;
        }

        private static Server server(boolean skriptEnabled, AtomicInteger disableCalls) {
            PluginManager pluginManager = (PluginManager) Proxy.newProxyInstance(PluginManager.class.getClassLoader(), new Class<?>[]{PluginManager.class}, (proxy, method, args) -> switch (method.getName()) {
                case "isPluginEnabled" -> args != null && args.length == 1 && "Skript".equals(args[0]) && skriptEnabled;
                case "disablePlugin" -> { disableCalls.incrementAndGet(); yield null; }
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "TestPluginManager";
                default -> TestRegistryAccess.defaultReturn(method.getReturnType());
            });
            return (Server) Proxy.newProxyInstance(Server.class.getClassLoader(), new Class<?>[]{Server.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getPluginManager" -> pluginManager;
                case "getName" -> "TestServer";
                case "getLogger" -> Logger.getLogger("TestServer");
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "TestServer";
                default -> TestRegistryAccess.defaultReturn(method.getReturnType());
            });
        }

        private static DialogUiSkriptPlugin allocatePlugin(Server server, Path dataFolder) throws Exception {
            Field unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            unsafeField.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) unsafeField.get(null);
            DialogUiSkriptPlugin plugin = (DialogUiSkriptPlugin) unsafe.allocateInstance(DialogUiSkriptPlugin.class);
            setJavaPluginField(plugin, "server", server);
            setJavaPluginField(plugin, "logger", Logger.getLogger("DialogUiSkriptPluginLifecycleTest"));
            setJavaPluginField(plugin, "dataFolder", dataFolder.toFile());
            setJavaPluginField(plugin, "isEnabled", false);
            return plugin;
        }

        private static void setJavaPluginField(DialogUiSkriptPlugin plugin, String name, Object value) throws Exception {
            Class<?> type = plugin.getClass().getSuperclass();
            while (type != null) {
                try {
                    Field f = type.getDeclaredField(name);
                    f.setAccessible(true);
                    f.set(plugin, value);
                    return;
                } catch (NoSuchFieldException ignored) {
                    type = type.getSuperclass();
                }
            }
            throw new NoSuchFieldException(name);
        }
    }

    private static final class StubPlatform implements DialogPlatform {
        @Override public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) { return null; }
        @Override public void showDialog(Player player, Dialog dialog) {}
        @Override public void closeDialog(Player player) {}
        @Override public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {}
        @Override public String extractClickAction(PlayerCustomClickEvent event) { return null; }
    }
}
