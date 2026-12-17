package dev.kowa.dialogapi.skript;

import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.dialogapi.platform.DialogPlatform;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.PlainMessageDialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import io.papermc.paper.registry.data.dialog.type.MultiActionType;
import io.papermc.paper.registry.data.dialog.type.NoticeType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class NativeFallbackTest {

    @Test
    void renderFallbackViewEvaluatesConditionsAndReturnsExactAllowedActions() {
        ScriptMenu menu = new ScriptMenu("fallback", 320, 160);
        menu.addTextElement(new ScriptMenu.TextElement("Visible header", "10", "10", "#FFFFFF", "left",
            false, null, null, null, null, null, null, "tab == shop"));
        menu.addTextElement(new ScriptMenu.TextElement("Hidden header", "10", "20", "#FFFFFF", "left",
            false, null, null, null, null, null, null, "tab != shop"));
        menu.addHitboxElement(new ScriptMenu.HitboxElement("10", "30", 50, 20, "set_state:allowed=yes", null, "tab == shop"));
        menu.addHitboxElement(new ScriptMenu.HitboxElement("10", "60", 50, 20, "set_state:allowed=hidden", null, "tab != shop"));
        menu.addHitboxElement(new ScriptMenu.HitboxElement("10", "90", 50, 20, "close", null, null));
        menu.addHitboxElement(new ScriptMenu.HitboxElement("10", "120", 50, 20, "noop", null, null));

        DialogEngine.MenuContext ctx = new DialogEngine.MenuContext(null, "fallback",
            Map.of("tab", "shop"), new SpriteAtlas(), false);
        DialogEngine.FallbackView view = NativeFallback.renderFallbackView(menu, ctx);

        assertEquals(Set.of("set_state:allowed=yes"), view.allowedActions());
        assertNotNull(view.dialog());

        TestInlinedRegistryBuilderProvider provider = TestInlinedRegistryBuilderProvider.get();
        DialogBase base = provider.lastBase;
        assertNotNull(base);
        assertEquals("FALLBACK", PlainTextComponentSerializer.plainText().serialize(base.title()));
        String bodyText = PlainTextComponentSerializer.plainText().serialize(
            ((PlainMessageDialogBody) base.body().get(0)).contents());
        assertTrue(bodyText.contains("Visible header"));
        assertFalse(bodyText.contains("Hidden header"));

        MultiActionType multi = assertInstanceOf(MultiActionType.class, provider.lastType);
        assertEquals(List.of("set_state:allowed=yes"), actionsOf(multi.actions()));
        assertEquals("close", actionOf(multi.exitAction()));
        assertEquals(1, closeButtonCount(multi), "Multi-action fallback must have exactly one Close button");
    }

    @Test
    void fallbackWithNoVisibleActionsUsesSingleCloseNotice() {
        ScriptMenu menu = new ScriptMenu("empty_fallback", 320, 160);
        menu.addHitboxElement(new ScriptMenu.HitboxElement("10", "30", 50, 20, "set_state:allowed=hidden", null, "tab == shop"));
        menu.addHitboxElement(new ScriptMenu.HitboxElement("10", "60", 50, 20, "close", null, null));

        DialogEngine.MenuContext ctx = new DialogEngine.MenuContext(null, "empty_fallback",
            Map.of("tab", "other"), new SpriteAtlas(), false);
        DialogEngine.FallbackView view = NativeFallback.renderFallbackView(menu, ctx);

        assertTrue(view.allowedActions().isEmpty());
        assertNotNull(view.dialog());

        NoticeType notice = assertInstanceOf(NoticeType.class, TestInlinedRegistryBuilderProvider.get().lastType);
        assertEquals("close", actionOf(notice.action()));
        assertEquals(1, closeButtonCount(notice), "Empty fallback must have exactly one Close button");
    }

    @Test
    void engineAllowsDeclaredFallbackActionAndRejectsHiddenSpoofedAction(@TempDir Path tmp) {
        YamlConfiguration cfg = new YamlConfiguration();
        cfg.set("pack.hosting", "none");
        cfg.set("cache.prewarm", false);
        cfg.set("clicks.min-interval-ms", 0);
        Plugin plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getDataFolder" -> tmp.toFile();
            case "getConfig" -> cfg;
            case "getLogger" -> java.util.logging.Logger.getLogger("NativeFallbackTest");
            case "getName" -> "NativeFallbackTestPlugin";
            case "isEnabled" -> true;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "NativeFallbackTestPlugin";
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
        StubPlatform platform = new StubPlatform();
        DialogEngine engine = new DialogEngine(plugin, platform, () -> 0L);

        ScriptMenu menu = new ScriptMenu("fallback_engine", 300, 120);
        menu.addHitboxElement(new ScriptMenu.HitboxElement("10", "30", 80, 20, "set_state:allowed=yes", null, "tab == shop"));
        menu.addHitboxElement(new ScriptMenu.HitboxElement("10", "60", 80, 20, "set_state:allowed=hidden", null, "tab != shop"));
        engine.registerMenu("fallback_engine",
            ctx -> new PixelCanvas(ctx.atlas(), 300, 120),
            null, new NativeFallback(menu), null, menu.stateDefaults(), menu.hideFooter());

        UUID pid = UUID.randomUUID();
        Player player = fakePlayer(pid, "Tester");
        engine.markPackLoaded(pid, false);
        engine.open(player, "fallback_engine", Map.of("tab", "shop"));
        assertEquals(1, platform.shows);

        engine.handleClickAction(player, "set_state:allowed=yes");
        assertEquals("yes", engine.sessionState(player).get("allowed"), "Declared fallback action must be allowed");

        engine.handleClickAction(player, "set_state:allowed=hidden");
        assertEquals("yes", engine.sessionState(player).get("allowed"), "Hidden/spoofed fallback action must be rejected");

        engine.handleClickAction(player, "close");
        assertEquals(1, platform.closes, "close must never be blocked on fallback dialogs");
        assertNull(engine.activeMenuId(player));
    }

    private static List<String> actionsOf(List<ActionButton> buttons) {
        List<String> out = new ArrayList<>();
        for (ActionButton button : buttons) out.add(actionOf(button));
        return out;
    }

    private static String actionOf(ActionButton button) {
        DialogAction action = button.action();
        if (action instanceof DialogAction.CustomClickAction custom && custom.additions() != null) {
            return PixelCanvas.decodeSnbtAction(custom.additions().string());
        }
        return null;
    }

    private static int closeButtonCount(io.papermc.paper.registry.data.dialog.type.DialogType type) {
        int count = 0;
        if (type instanceof MultiActionType multi) {
            for (ActionButton button : multi.actions()) if ("close".equals(actionOf(button))) count++;
            if (multi.exitAction() != null && "close".equals(actionOf(multi.exitAction()))) count++;
        } else if (type instanceof NoticeType notice) {
            if (notice.action() != null && "close".equals(actionOf(notice.action()))) count++;
        }
        return count;
    }

    private static Player fakePlayer(UUID pid, String name) {
        AtomicInteger shows = new AtomicInteger();
        AtomicInteger closes = new AtomicInteger();
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getUniqueId" -> pid;
            case "getName" -> name;
            case "showDialog" -> { shows.incrementAndGet(); yield null; }
            case "closeDialog" -> { closes.incrementAndGet(); yield null; }
            case "isOnline" -> true;
            case "hasPermission" -> false;
            case "getPing" -> 0;
            case "getLocation" -> new Location(null, 0.5, 64, 0.5, 0f, 0f);
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> name;
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
    }

    private static final class StubPlatform implements DialogPlatform {
        int shows;
        int closes;

        @Override public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) {
            throw new AssertionError("Fallback path must not compile a canvas");
        }
        @Override public void showDialog(Player player, Dialog dialog) { shows++; }
        @Override public void closeDialog(Player player) { closes++; }
        @Override public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {}
        @Override public String extractClickAction(PlayerCustomClickEvent event) { return null; }
    }
}
