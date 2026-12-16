package dev.kowa.dialogapi;

import dev.kowa.dialogapi.api.ActionHandler;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.MenuOptions;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.PackIO;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.ShaderOverlayRegistry;
import dev.kowa.dialogapi.pack.ShaderOverlaySpec;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.dialogapi.pack.host.HttpPackHost;
import dev.kowa.dialogapi.pack.host.PackHost;
import dev.kowa.dialogapi.pack.host.PackHostFactory;
import dev.kowa.dialogapi.platform.DialogPlatform;
import dev.kowa.dialogapi.platform.PaperDialogPlatform;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.text.Component;
import org.bukkit.Location;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Biome;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Wave 2A core rework regression/property tests: seams, SPIs, security, lifecycle, and verified bug fixes. */
class CoreReworkTest {

    // ---------- 1. PixelCanvas.fastSignature() full Y range ----------

    @Test
    void fastSignatureNeverCollidesAcrossFullHeightIncludingYBeyond255() {
        SpriteAtlas atlas = new SpriteAtlas();
        atlas.registerIcon("sig_icon", PackIO.solidRect(8, 8, 0xFFFFFFFF));
        int[] allYs = new int[SpriteAtlas.MAX_CANVAS_HEIGHT];
        for (int i = 0; i < allYs.length; i++) allYs[i] = i;
        atlas.registerIconYs(allYs);
        SpriteAtlas.Sprite sprite = atlas.get("sig_icon");

        assertNotEquals(signatureAt(atlas, sprite, 10), signatureAt(atlas, sprite, 266),
            "y=10 and y=266 must not collide via an 8-bit Y mask");
        assertNotEquals(signatureAt(atlas, sprite, 0), signatureAt(atlas, sprite, 256));
        assertNotEquals(signatureAt(atlas, sprite, 255), signatureAt(atlas, sprite, 256));

        Set<String> signatures = new LinkedHashSet<>();
        for (int y = 0; y < SpriteAtlas.MAX_CANVAS_HEIGHT; y++) {
            signatures.add(signatureAt(atlas, sprite, y));
        }
        assertEquals(SpriteAtlas.MAX_CANVAS_HEIGHT, signatures.size(), "Every Y in 0..359 must have a distinct signature");
    }

    private static DialogApiPlugin allocatePlugin() {
        try {
            java.lang.reflect.Field f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
            f.setAccessible(true);
            sun.misc.Unsafe unsafe = (sun.misc.Unsafe) f.get(null);
            return (DialogApiPlugin) unsafe.allocateInstance(DialogApiPlugin.class);
        } catch (Exception ex) {
            throw new AssertionError("Could not allocate headless DialogApiPlugin", ex);
        }
    }

    private static String signatureAt(SpriteAtlas atlas, SpriteAtlas.Sprite sprite, int y) {
        PixelCanvas c = new PixelCanvas(atlas, 120, SpriteAtlas.MAX_CANVAS_HEIGHT);
        c.drawSprite(sprite, 4, y, 0xFFFFFF);
        return c.fastSignature();
    }

    // ---------- 2. ShaderOverlayRegistry / Spec / deterministic ZIP / pruning ----------

    @Test
    void shaderOverlayRegistrySpecAndDeterministicPackSha1Preserved(@TempDir Path tmpDir) throws Exception {
        assertThrows(IllegalArgumentException.class, () -> new ShaderOverlaySpec(" ", 75, 96, "shaders/v75/"));
        assertThrows(IllegalArgumentException.class, () -> new ShaderOverlaySpec("oath", 75, 96, ""));
        assertThrows(IllegalArgumentException.class, () -> new ShaderOverlaySpec("oath", 96, 75, "shaders/v75/"));
        assertThrows(IllegalArgumentException.class, () -> new ShaderOverlaySpec("../bad", 75, 96, "shaders/v75/"));

        ShaderOverlaySpec v75 = ShaderOverlayRegistry.OVERLAY_V75;
        ShaderOverlaySpec v97 = ShaderOverlayRegistry.OVERLAY_V97;
        assertEquals("oath_v75", v75.directory());
        assertEquals(75, v75.minFormat());
        assertEquals(96, v75.maxFormat());
        assertEquals("shaders/v75/", v75.resourcePrefix());
        assertEquals("oath_v97", v97.directory());
        assertEquals(97, v97.minFormat());
        assertEquals(104, v97.maxFormat());
        assertTrue(v75.matches(75) && v75.matches(96) && !v75.matches(74) && !v75.matches(97));
        assertTrue(v97.matches(97) && v97.matches(104) && !v97.matches(96) && !v97.matches(105));

        ShaderOverlayRegistry registry = ShaderOverlayRegistry.defaults();
        assertEquals(List.of(v75, v97), registry.specs());
        assertEquals(v75, registry.findForFormat(75));
        assertEquals(v97, registry.findForFormat(104));
        assertNull(registry.findForFormat(74));
        assertNull(registry.findForFormat(105));
        assertThrows(UnsupportedOperationException.class, () -> registry.specs().add(v75));

        assertTrue(registry.unregister("oath_v97"));
        registry.register(new ShaderOverlaySpec("custom_v97", 97, 104, "shaders/v97/"));
        assertEquals("custom_v97", registry.specs().get(1).directory());
        assertTrue(registry.unregister("custom_v97"));
        assertFalse(registry.unregister("custom_v97"));
        registry.register(v97);
        assertEquals(List.of(v75, v97), registry.specs());

        ResourcePackBuilder.BuiltPack a = ResourcePackBuilder.build(ResourcePackBuilder.Options.defaults(), null, List.of(), Map.of());
        ResourcePackBuilder.BuiltPack b = ResourcePackBuilder.build(ResourcePackBuilder.Options.defaults(), null, List.of(), Map.of());
        ResourcePackBuilder.BuiltPack c = ResourcePackBuilder.build(ResourcePackBuilder.Options.defaults(), null, List.of(), Map.of(),
            ShaderOverlayRegistry.defaults());
        assertEquals(a.sha1Hex(), b.sha1Hex());
        assertEquals(a.sha1Hex(), c.sha1Hex(), "Registry-backed pack build must preserve exact deterministic SHA-1");
        assertArrayEquals(a.zipBytes(), c.zipBytes());

        Map<String, byte[]> entries = unzip(a.zipBytes());
        String mcmeta = new String(entries.get("pack.mcmeta"), StandardCharsets.UTF_8);
        assertEquals("{\"pack\":{\"min_format\":75,\"max_format\":104,\"description\":\"DialogAPI Universal UI Pack (1.21.11-26.4)\"},"
            + "\"overlays\":{\"entries\":[{\"min_format\":75,\"max_format\":96,\"directory\":\"oath_v75\"},"
            + "{\"min_format\":97,\"max_format\":104,\"directory\":\"oath_v97\"}]}}", mcmeta);
        assertTrue(entries.containsKey("oath_v75/assets/minecraft/shaders/core/gui.fsh"));
        assertTrue(entries.containsKey("oath_v97/assets/minecraft/shaders/core/gui.fsh"));

        ShaderOverlayRegistry custom = new ShaderOverlayRegistry();
        assertTrue(custom.unregister("oath_v75"));
        custom.register(new ShaderOverlaySpec("custom_v75", 75, 96, "shaders/v75/"));
        ResourcePackBuilder.BuiltPack customBuilt = ResourcePackBuilder.build(ResourcePackBuilder.Options.defaults(), null, List.of(), Map.of(), custom);
        Map<String, byte[]> customEntries = unzip(customBuilt.zipBytes());
        assertTrue(customEntries.containsKey("custom_v75/assets/minecraft/shaders/core/gui.fsh"));
        assertFalse(customEntries.containsKey("oath_v75/assets/minecraft/shaders/core/gui.fsh"));
        String customMeta = new String(customEntries.get("pack.mcmeta"), StandardCharsets.UTF_8);
        assertTrue(customMeta.contains("\"directory\":\"custom_v75\""));
        assertTrue(customMeta.contains("\"directory\":\"oath_v97\""));

        Path packDir = tmpDir.resolve("pack");
        Files.createDirectories(packDir);
        Path staleLower = packDir.resolve("0123456789abcdef0123456789abcdef01234567.zip");
        Path staleUpper = packDir.resolve("ABCDEF0123456789ABCDEF0123456789ABCDEF01.zip");
        Path unrelated = packDir.resolve("notes.txt");
        Path nonShaZip = packDir.resolve("my-backup.zip");
        Files.writeString(staleLower, "stale");
        Files.writeString(staleUpper, "stale");
        Files.writeString(unrelated, "keep");
        Files.writeString(nonShaZip, "keep");
        Path written = ResourcePackBuilder.writeToDirectory(a, packDir);
        assertEquals(packDir.resolve(a.sha1Hex() + ".zip"), written);
        assertTrue(Files.isRegularFile(written));
        assertTrue(Files.isRegularFile(packDir.resolve("dialogapi-pack.zip")));
        assertArrayEquals(a.zipBytes(), Files.readAllBytes(packDir.resolve("dialogapi-pack.zip")));
        assertFalse(Files.exists(staleLower), "Stale 40-hex pack zip must be pruned");
        assertFalse(Files.exists(staleUpper), "Stale 40-hex pack zip must be pruned");
        assertTrue(Files.exists(unrelated), "Unrelated non-hex files must be preserved");
        assertTrue(Files.exists(nonShaZip), "Non-hex zip names must be preserved");
    }

    // ---------- 3. DialogPlatform seam ----------

    @Test
    void dialogPlatformSeamDrivesOpenRefreshCloseAndDelegates(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        assertInstanceOf(PaperDialogPlatform.class, new DialogEngine(fx.plugin).platform(),
            "Default constructor must use PaperDialogPlatform.INSTANCE");

        fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
        fx.engine.registerMenu("seam_menu", ctx -> {
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 80, 24);
            c.drawText(String.valueOf(ctx.state().get("label")), 2, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
            return c;
        }, null, null, null);
        int baselineShows = fx.platform.shows;
        fx.engine.open(fx.player, "seam_menu", Map.of("label", "one"));
        assertEquals(1, fx.platform.compiles);
        assertEquals(baselineShows + 1, fx.platform.shows);

        assertTrue(fx.engine.setSessionState(fx.player, "label", "two"));
        assertEquals(2, fx.platform.compiles);
        assertEquals(baselineShows + 2, fx.platform.shows);

        fx.engine.close(fx.player);
        assertEquals(1, fx.platform.closes);

        UUID packId = UUID.randomUUID();
        fx.engine.setResourcePack(fx.player, packId, "http://example.invalid/pack.zip", new byte[]{1, 2, 3}, Component.text("prompt"), true);
        assertEquals(1, fx.platform.packSends);
        assertSame(fx.player, fx.platform.lastPackPlayer);

        fx.platform.extractedAction = "seam:action";
        assertEquals("seam:action", fx.engine.extractClickAction(null));
    }

    // ---------- 4. PackHost SPI ----------

    @Test
    void packHostSpiRegistersBuiltInsCustomFactoriesAndOwnerCleanup(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        Set<String> builtIns = fx.engine.packHostIds();
        assertTrue(builtIns.containsAll(Set.of("nexo", "embedded", "external", "none")), "Built-in hosts must be registered: " + builtIns);

        FakePackHost host = new FakePackHost("myhost");
        fx.engine.registerPackHost("MyHost", (plugin, ensure) -> host);
        assertTrue(fx.engine.packHostIds().contains("myhost"));
        fx.cfg.set("pack.hosting", "MyHost");
        fx.engine.initAndAttachHost();
        assertSame(host, fx.engine.packHost(), "Configured custom host must resolve through the PackHost registry");
        assertTrue(fx.engine.unregisterPackHost("MYHOST"));
        assertEquals(1, host.stops);
        assertNull(fx.engine.packHost());
        assertFalse(fx.engine.packHostIds().contains("myhost"));
        assertFalse(fx.engine.unregisterPackHost("myhost"));

        Plugin owner = fixturePluginOwner();
        FakePackHost ownedHost = new FakePackHost("owned_host");
        fx.engine.registerPackHost(owner, "owned_host", (plugin, ensure) -> ownedHost);
        assertTrue(fx.engine.packHostIds().contains("owned_host"));
        fx.engine.unregisterAll(owner);
        assertFalse(fx.engine.packHostIds().contains("owned_host"));
        assertTrue(fx.engine.packHostIds().containsAll(Set.of("nexo", "embedded", "external", "none")));
    }

    // ---------- 5. ActionHandler SPI & built-ins ----------

    @Test
    void actionHandlerSpiBuiltinsAndChainsRunThroughRegistry(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        assertTrue(fx.engine.actionTypeIds().containsAll(Set.of(
            "close", "noop", "open_menu", "open", "set_state", "toggle_state",
            "command", "cmd", "player_cmd", "console", "console_cmd", "callback", "sound", "msg", "message")));

        fx.engine.registerAssets("probe", reg -> reg.hitbox("hit_probe", 120, 20, 4));
        fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
        AtomicReference<String> customArg = new AtomicReference<>();
        AtomicInteger customCalls = new AtomicInteger();
        fx.engine.registerActionType("CustomType:", (ctx, argument) -> {
            customCalls.incrementAndGet();
            customArg.set(argument);
            return ActionHandler.ActionResult.CONTINUE;
        });
        assertTrue(fx.engine.actionTypeIds().contains("customtype"));

        AtomicInteger callbackCalls = new AtomicInteger();
        fx.engine.registerCallback("OnChain", ctx -> callbackCalls.incrementAndGet());
        fx.engine.registerMenu("act_menu", ctx -> {
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 160, 40);
            String action = String.valueOf(ctx.state().getOrDefault("action", "CustomType:hello world"));
            c.addHitbox(ctx.atlas().get("hit_probe"), 4, 4, action, null);
            c.drawText(String.valueOf(ctx.state().getOrDefault("label", "init")), 4, 20, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
            return c;
        }, null, null, null);

        fx.engine.open(fx.player, "act_menu", Map.of("action", "CustomType:hello world"));
        fx.engine.handleClickAction(fx.player, "CustomType:hello world");
        assertEquals(1, customCalls.get());
        assertEquals("hello world", customArg.get());
        assertTrue(fx.engine.unregisterActionType("CUSTOMTYPE"));
        fx.engine.handleClickAction(fx.player, "CustomType:hello world");
        assertEquals(1, customCalls.get(), "Unregistered action type must no longer be handled");

        // Built-in chain: set_state + callback, then toggle_state through the registry.
        fx.engine.registerMenu("chain_menu", ctx -> {
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 160, 40);
            c.addHitbox(ctx.atlas().get("hit_probe"), 4, 4, "set_state:label=updated;callback:onchain", null);
            c.addHitbox(ctx.atlas().get("hit_probe"), 4, 4, "toggle_state:flag", null);
            c.drawText(String.valueOf(ctx.state().getOrDefault("label", "")), 4, 20, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
            return c;
        }, null, null, null);
        fx.engine.open(fx.player, "chain_menu", Map.of("label", "old", "flag", false));
        int showsBefore = fx.platform.shows;
        fx.engine.handleClickAction(fx.player, "set_state:label=updated;callback:onchain");
        assertEquals("updated", fx.engine.sessionState(fx.player).get("label"));
        assertEquals(1, callbackCalls.get());
        assertEquals(showsBefore + 1, fx.platform.shows, "set_state should re-render once in place");
        fx.engine.handleClickAction(fx.player, "toggle_state:flag");
        assertEquals(true, fx.engine.sessionState(fx.player).get("flag"));
    }

    @Test
    void setStateOnLiveMenuPreservesFrameTickAndDoesNotResetSession(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
        fx.engine.registerAssets("probe", reg -> reg.hitbox("hit_probe", 120, 20, 4));
        List<Long> seenFrameTicks = new ArrayList<>();
        fx.engine.registerLiveMenu("live_set", 5, ctx -> {
            seenFrameTicks.add(ctx.frameTick());
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 160, 40);
            c.addHitbox(ctx.atlas().get("hit_probe"), 4, 4, "set_state:tab=guide", null);
            c.drawText(String.valueOf(ctx.state().get("tab")), 4, 20, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
            return c;
        }, null, null, null);

        fx.engine.openLive(fx.player, "live_set", Map.of("tab", "home"), 5);
        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertEquals(1L, fx.engine.activeLiveSessionCount() == 1 ? seenFrameTicks.get(seenFrameTicks.size() - 1) : -1L,
            "After one live refresh interval the renderer should observe frameTick=1");
        int showsBefore = fx.platform.shows;
        fx.engine.handleClickAction(fx.player, "set_state:tab=guide");
        assertEquals("guide", fx.engine.sessionState(fx.player).get("tab"));
        assertEquals(1L, seenFrameTicks.get(seenFrameTicks.size() - 1),
            "set_state refreshActive must preserve the active live session's current frameTick instead of resetting to 0");
        assertEquals(showsBefore + 1, fx.platform.shows, "set_state must re-render in place once");
        assertEquals(1, fx.engine.activeSessionCount());
        assertEquals(1, fx.engine.activeLiveSessionCount());
    }

    // ---------- 6. Lifecycle cleanup ----------

    @Test
    void lifecycleUnregisterMethodsAndOwnerCleanup(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        Plugin owner = fixturePluginOwner();

        fx.engine.registerMenu("keep_menu", ctx -> new PixelCanvas(ctx.atlas(), 60, 24), null, null, null);
        fx.engine.registerMenu(owner, "owned_menu", ctx -> new PixelCanvas(ctx.atlas(), 60, 24), null, null, null);
        assertEquals(true, fx.engine.unregisterMenu("OWNED_MENU"));
        assertFalse(fx.engine.unregisterMenu("owned_menu"));
        assertTrue(fx.engine.menuIds().contains("keep_menu"));
        assertFalse(fx.engine.menuIds().contains("owned_menu"));

        fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
        fx.engine.registerLiveMenu(owner, "owned_live", 5, ctx -> new PixelCanvas(ctx.atlas(), 60, 24), null, null, null);
        fx.engine.openLive(fx.player, "owned_live", Map.of(), 5);
        assertEquals(1, fx.engine.activeLiveSessionCount());
        int closeBefore = fx.platform.closes;
        assertTrue(fx.engine.unregisterMenu("owned_live"));
        assertEquals(0, fx.engine.activeSessionCount());
        assertEquals(0, fx.engine.activeLiveSessionCount());
        assertEquals(closeBefore + 1, fx.platform.closes, "Unregistering an active menu must close its dialog/session");

        fx.engine.registerAssets(owner, "owned_assets", reg -> {});
        fx.engine.registerAssets(owner, "owned_assets2", reg -> {});
        fx.engine.registerCallback(owner, "owned_cb", ctx -> {});
        fx.engine.registerPrewarmer(owner, "owned_pre", () -> {});
        fx.engine.registerPackHost(owner, "owned_host2", (plugin, ensure) -> new FakePackHost("owned_host2"));
        fx.engine.registerActionType(owner, "owned_action:", (ctx, arg) -> ActionHandler.ActionResult.CONTINUE);
        fx.engine.registerMenu(owner, "owned_menu2", ctx -> new PixelCanvas(ctx.atlas(), 60, 24), null, null, null);
        int removed = fx.engine.unregisterAll(owner);
        assertTrue(removed >= 6);
        assertFalse(fx.engine.menuIds().contains("owned_menu2"));
        assertTrue(fx.engine.menuIds().contains("keep_menu"));
        assertFalse(fx.engine.packHostIds().contains("owned_host2"));
        assertFalse(fx.engine.actionTypeIds().contains("owned_action"));
        assertFalse(fx.engine.unregisterAssets("owned_assets"));
        assertFalse(fx.engine.unregisterAssets("owned_assets2"));
        assertFalse(fx.engine.unregisterCallback("owned_cb"));
        assertFalse(fx.engine.unregisterPrewarmer("owned_pre"));
        assertTrue(fx.engine.actionTypeIds().contains("close"), "Owner cleanup must not remove built-in actions");
        assertTrue(fx.engine.packHostIds().contains("embedded"), "Owner cleanup must not remove built-in pack hosts");

        fx.engine.registerAssets("direct_assets", reg -> {});
        assertTrue(fx.engine.unregisterAssets("DIRECT_ASSETS"));
        fx.engine.registerCallback("direct_cb", ctx -> {});
        assertTrue(fx.engine.unregisterCallback("direct_cb"));
        fx.engine.registerPrewarmer("direct_pre", () -> {});
        assertTrue(fx.engine.unregisterPrewarmer("direct_pre"));
    }

    // ---------- 7. Batch state + broadcast refresh ----------

    @Test
    void updateStateReRendersOnceAndBroadcastRefreshesMatchingSessions(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        AtomicInteger renders = new AtomicInteger();
        fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
        fx.engine.registerMenu("batch_menu", ctx -> {
            renders.incrementAndGet();
            return new PixelCanvas(ctx.atlas(), 80, 24);
        }, null, null, null);
        UUID pid2 = UUID.randomUUID();
        Player second = fakePlayer(pid2, "Second", new AtomicInteger(), new AtomicInteger(), 0, new Location(null, 0, 64, 0, 0, 0));
        fx.engine.markPackLoaded(pid2, true);

        fx.engine.open(fx.player, "batch_menu", Map.of("old", "v"));
        assertEquals(1, renders.get());
        Map<String, Object> updates = new LinkedHashMap<>();
        updates.put("a", 1);
        updates.put("b", "two");
        assertTrue(fx.engine.updateState(fx.player, updates));
        assertEquals(2, renders.get(), "updateState must apply all keys with a single re-render");
        Map<String, Object> st = fx.engine.sessionState(fx.player);
        assertEquals(1, st.get("a"));
        assertEquals("two", st.get("b"));
        assertTrue(fx.engine.updateState(fx.player, Collections.singletonMap("a", null)));
        assertEquals(3, renders.get());
        assertFalse(fx.engine.sessionState(fx.player).containsKey("a"));

        fx.engine.open(second, "batch_menu", Map.of());
        assertEquals(4, renders.get());
        assertEquals(2, fx.engine.broadcastRefresh("BATCH_MENU"));
        assertEquals(6, renders.get());
        assertEquals(0, fx.engine.broadcastRefresh("missing_menu"));
    }

    // ---------- 8. FallbackView action allowlisting ----------

    @Test
    void fallbackViewAllowlistsDeclaredActionsOnly(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        Dialog dummy = dummyDialog();
        DialogEngine.FallbackRenderer fallback = new DialogEngine.FallbackRenderer() {
            @Override public Dialog renderFallback(DialogEngine.MenuContext ctx) {
                throw new AssertionError("renderFallbackView should be called");
            }
            @Override public DialogEngine.FallbackView renderFallbackView(DialogEngine.MenuContext ctx) {
                return new DialogEngine.FallbackView(dummy, Set.of("set_state:allowed=yes", "callback:fb_cb"));
            }
        };
        AtomicInteger fallbackCallbacks = new AtomicInteger();
        fx.engine.registerCallback("fb_cb", ctx -> fallbackCallbacks.incrementAndGet());
        fx.engine.registerMenu("fallback_menu", ctx -> { throw new AssertionError("canvas renderer must not run while pack unloaded"); },
            null, fallback, null);

        fx.engine.markPackLoaded(fx.player.getUniqueId(), false);
        fx.engine.open(fx.player, "fallback_menu", Map.of("allowed", "no"));
        assertEquals(1, fx.platform.shows);
        assertSame(dummy, fx.platform.lastDialog);

        fx.engine.handleClickAction(fx.player, "set_state:allowed=yes");
        assertEquals("yes", fx.engine.sessionState(fx.player).get("allowed"));
        fx.engine.handleClickAction(fx.player, "set_state:allowed=hacked");
        assertEquals("yes", fx.engine.sessionState(fx.player).get("allowed"), "Undeclared fallback action must be blocked");
        fx.engine.handleClickAction(fx.player, "callback:fb_cb");
        assertEquals(1, fallbackCallbacks.get());

        // Default interface method yields empty allowlist for legacy lambdas.
        DialogEngine.FallbackRenderer legacy = ctx -> dummy;
        assertTrue(legacy.renderFallbackView(new DialogEngine.MenuContext(fx.player, "m", Map.of(),
            new SpriteAtlas(), false)).allowedActions().isEmpty());
        Set<String> mutable = new LinkedHashSet<>(List.of("a"));
        DialogEngine.FallbackView view = new DialogEngine.FallbackView(dummy, mutable);
        mutable.add("b");
        assertEquals(Set.of("a"), view.allowedActions(), "FallbackView must defensively copy allowedActions");
    }

    // ---------- 9. Menu permission and command-openable ----------

    @Test
    void menuYamlPermissionCommandOpenableDefaultsAndCommandEnforcement(@TempDir Path tmpDir) throws Exception {
        YamlMenu defaultYaml = YamlMenu.load(new StringReader("id: y_def\nwidth: 40\nheight: 20\n"), "y_def");
        assertTrue(defaultYaml.commandOpenable(), "YAML menus default to command-openable true");
        assertNull(defaultYaml.permission());
        YamlMenu publicFalse = YamlMenu.load(new StringReader("id: y_pub\nwidth: 40\nheight: 20\npublic: false\n"), "y_pub");
        assertFalse(publicFalse.commandOpenable());
        YamlMenu cmdFalse = YamlMenu.load(new StringReader("id: y_cmd\nwidth: 40\nheight: 20\ncommand-openable: false\n"), "y_cmd");
        assertFalse(cmdFalse.commandOpenable());
        YamlMenu permYaml = YamlMenu.load(new StringReader("id: y_perm\nwidth: 40\nheight: 20\ncommand-openable: true\npermission: shop.use\n"), "y_perm");
        assertTrue(permYaml.commandOpenable());
        assertEquals("shop.use", permYaml.permission());

        Fixture fx = new Fixture(tmpDir);
        Path menusDir = tmpDir.resolve("menus");
        Files.createDirectories(menusDir);
        Files.writeString(menusDir.resolve("y_default.yml"), "id: y_default\nwidth: 40\nheight: 20\n");
        Files.writeString(menusDir.resolve("y_private.yml"), "id: y_private\nwidth: 40\nheight: 20\npublic: false\n");
        Files.writeString(menusDir.resolve("y_perm.yml"), "id: y_perm\nwidth: 40\nheight: 20\npermission: shop.use\n");
        fx.engine.reloadAll();
        fx.engine.registerMenu("java_default", ctx -> new PixelCanvas(ctx.atlas(), 40, 20), null, null, null);
        fx.engine.registerMenu("java_open", ctx -> new PixelCanvas(ctx.atlas(), 40, 20), null, null, null,
            MenuOptions.builder().commandOpenable(true).build());
        fx.engine.registerMenu("java_perm", ctx -> new PixelCanvas(ctx.atlas(), 40, 20), null, null, null,
            MenuOptions.builder().commandOpenable(true).permission("shop.use").build());

        assertFalse(MenuOptions.defaults().commandOpenable(), "Java menus default to command-openable false");
        assertNull(MenuOptions.defaults().permission());

        CommandSender user = fakeSender(false, Set.of());
        CommandSender shopUser = fakeSender(false, Set.of("shop.use"));
        CommandSender admin = fakeSender(true, Set.of());

        assertTrue(fx.engine.canOpenViaCommand(user, "y_default"));
        assertFalse(fx.engine.canOpenViaCommand(user, "y_private"));
        assertFalse(fx.engine.canOpenViaCommand(shopUser, "y_private"));
        assertFalse(fx.engine.canOpenViaCommand(user, "y_perm"));
        assertTrue(fx.engine.canOpenViaCommand(shopUser, "y_perm"));
        assertFalse(fx.engine.canOpenViaCommand(user, "java_default"));
        assertTrue(fx.engine.canOpenViaCommand(user, "java_open"));
        assertFalse(fx.engine.canOpenViaCommand(user, "java_perm"));
        assertTrue(fx.engine.canOpenViaCommand(shopUser, "java_perm"));
        assertTrue(fx.engine.canOpenViaCommand(admin, "java_default"));
        assertTrue(fx.engine.canOpenViaCommand(admin, "y_perm"));
        assertFalse(fx.engine.canOpenViaCommand(user, "does_not_exist"));
    }

    // ---------- 10. Per-player click rate limiting ----------

    @Test
    void clickRateLimitingDropsRapidNonCloseClicksButAlwaysAllowsClose(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        fx.cfg.set("clicks.min-interval-ms", 50);
        fx.clock.set(0L * 1_000_000L);
        fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
        AtomicInteger clicks = new AtomicInteger();
        fx.engine.registerMenu("rate_menu", ctx -> new PixelCanvas(ctx.atlas(), 80, 24), ctx -> clicks.incrementAndGet(), null, null);
        fx.engine.open(fx.player, "rate_menu", Map.of());

        fx.engine.handleClickAction(fx.player, "action_unique_1");
        assertEquals(1, clicks.get(), "First click must always be accepted");
        fx.clock.set(10L * 1_000_000L);
        fx.engine.handleClickAction(fx.player, "action_unique_2");
        assertEquals(1, clicks.get(), "Click inside min-interval-ms must be dropped");
        fx.clock.set(50L * 1_000_000L);
        fx.engine.handleClickAction(fx.player, "action_unique_3");
        assertEquals(2, clicks.get(), "Click at/after interval must be accepted");

        // close is ALWAYS permitted even within the rate-limit window
        fx.clock.set(51L * 1_000_000L);
        fx.engine.handleClickAction(fx.player, "close");
        assertEquals(1, fx.platform.closes);
        assertNull(fx.engine.activeMenuId(fx.player));

        fx.engine.open(fx.player, "rate_menu", Map.of());
        fx.clock.set(52L * 1_000_000L);
        fx.engine.handleClickAction(fx.player, "action_unique_4");
        assertEquals(2, clicks.get(), "Rate limit still applies after reopen within interval");
        fx.clock.set(53L * 1_000_000L);
        fx.engine.handleClickAction(fx.player, "close");
        assertEquals(2, fx.platform.closes, "close must bypass the rate limit");

        // Quit cleans up the last-click map entry
        fx.engine.open(fx.player, "rate_menu", Map.of());
        fx.clock.set(120L * 1_000_000L);
        fx.engine.handleClickAction(fx.player, "action_unique_5");
        assertEquals(3, clicks.get());
        fx.engine.handlePlayerQuit(fx.player);
        fx.clock.set(121L * 1_000_000L);
        fx.engine.open(fx.player, "rate_menu", Map.of());
        fx.engine.handleClickAction(fx.player, "action_unique_6");
        assertEquals(4, clicks.get(), "Player quit must clear the stored click timestamp");

        // <= 0 disables rate limiting
        fx.cfg.set("clicks.min-interval-ms", 0);
        fx.clock.set(1000L * 1_000_000L);
        fx.engine.handleClickAction(fx.player, "action_unique_7");
        fx.clock.set(1001L * 1_000_000L);
        fx.engine.handleClickAction(fx.player, "action_unique_8");
        assertEquals(6, clicks.get());
    }

    // ---------- 11. Live placeholders + biome cache ----------

    @Test
    void liveJavaMenuUpdatesPlaceholdersAndCachesBiomeLookups(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        AtomicInteger biomeLookups = new AtomicInteger();
        UUID worldId = UUID.randomUUID();
        World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getUID" -> worldId;
            case "getName" -> "world";
            case "getBiome" -> {
                biomeLookups.incrementAndGet();
                Biome biome = (Biome) Proxy.newProxyInstance(Biome.class.getClassLoader(), new Class<?>[]{Biome.class}, (bp, bm, ba) -> {
                    if ("getKey".equals(bm.getName())) return null;
                    return defaultReturn(bm.getReturnType());
                });
                yield biome;
            }
            default -> defaultReturn(method.getReturnType());
        });
        Location loc = new Location(world, 1.5, 64.0, 2.5, 0f, 0f);
        AtomicReference<Location> locRef = new AtomicReference<>(loc);
        UUID pid = UUID.randomUUID();
        Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getUniqueId" -> pid;
            case "getName" -> "Mover";
            case "getPing" -> 21;
            case "getLocation" -> locRef.get();
            case "isOnline" -> true;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "Mover";
            default -> defaultReturn(method.getReturnType());
        });
        fx.engine.markPackLoaded(pid, true);
        List<Object> seenX = new ArrayList<>();
        fx.engine.registerLiveMenu("java_live", 5, ctx -> {
            seenX.add(ctx.state().get("x"));
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 80, 24);
            c.drawText("X=" + ctx.state().get("x"), 2, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
            return c;
        }, null, null, null);

        fx.engine.openLive(player, "java_live", Map.of(), 5);
        assertEquals(1, biomeLookups.get());
        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertEquals(1, biomeLookups.get(), "Unchanged block coordinates must reuse the cached biome lookup");
        assertEquals(List.of(1, 1), seenX, "Java live placeholders must refresh on live ticks");

        loc.setX(10.5);
        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertEquals(2, biomeLookups.get(), "Moving to a new block column must refresh the cached biome");
        assertEquals(List.of(1, 1, 10), seenX, "Java live menu must observe updated x placeholder");
    }

    // ---------- 12. Deleted YAML menu during reload ----------

    @Test
    void deletingOpenYamlMenuDuringReloadCleansUpWithoutNpe(@TempDir Path tmpDir) throws Exception {
        Fixture fx = new Fixture(tmpDir);
        Path menusDir = tmpDir.resolve("menus");
        Files.createDirectories(menusDir);
        Path menuFile = menusDir.resolve("vanishing.yml");
        String yaml = """
            id: vanishing
            width: 100
            height: 40
            refresh-ticks: 5
            elements:
              - { type: text, text: "ALIVE", x: 4, y: 4 }
            """;
        Files.writeString(menuFile, yaml);
        fx.engine.reloadAll();
        fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
        fx.engine.openLive(fx.player, "vanishing", Map.of(), 5);
        assertEquals(1, fx.engine.activeLiveSessionCount());
        Files.delete(menuFile);
        fx.engine.reloadAll();
        assertFalse(fx.engine.refreshActive(fx.player));
        assertEquals(0, fx.engine.activeSessionCount());
        assertEquals(0, fx.engine.activeLiveSessionCount());
        assertEquals(1, fx.platform.closes);

        Files.writeString(menuFile, yaml);
        fx.engine.reloadAll();
        fx.engine.openLive(fx.player, "vanishing", Map.of(), 5);
        assertEquals(1, fx.engine.activeLiveSessionCount());
        Files.delete(menuFile);
        fx.engine.reloadAll();
        assertDoesNotThrow(() -> {
            for (int i = 0; i < 10; i++) fx.engine.tickLiveSessions();
        });
        assertEquals(0, fx.engine.activeSessionCount());
        assertEquals(0, fx.engine.activeLiveSessionCount());
        assertEquals(2, fx.platform.closes);
    }

    // ---------- 13. YamlMenu.BarEl dynamic total Val ----------

    @Test
    void yamlBarElementSupportsDynamicTotalValAndClampsToAtLeastOne() {
        YamlMenu menu = YamlMenu.load(new StringReader("""
            id: dyn_bar
            width: 100
            height: 30
            elements:
              - { type: bar, x: 4, y: 8, value: "{cur}", total: "{max}", tint: "#FFFFFF" }
            """), "dyn_bar");
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(menu::contributeToAtlas), Map.of());
        PixelCanvas clamped = assertDoesNotThrow(() -> menu.render(built.atlas(), Map.of("cur", 1, "max", 0)));
        PixelCanvas negative = assertDoesNotThrow(() -> menu.render(built.atlas(), Map.of("cur", 1, "max", -5)));
        PixelCanvas one = menu.render(built.atlas(), Map.of("cur", 1, "max", 1));
        PixelCanvas ten = menu.render(built.atlas(), Map.of("cur", 5, "max", 10));
        assertEquals(one.fastSignature(), clamped.fastSignature(), "total <= 0 must clamp to 1 at render time");
        assertEquals(one.fastSignature(), negative.fastSignature());
        assertNotEquals(one.fastSignature(), ten.fastSignature(), "Dynamic total must affect rendered bar width/fill");
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader("""
            id: bad_bar
            width: 100
            height: 30
            elements:
              - { type: bar, x: 4, y: 8, value: 5, total: 0 }
            """), "bad_bar"));
    }

    // ---------- 14. cachedDialogCount includes liveDialogCache ----------

    @Test
    void cachedDialogCountIncludesLiveDialogCache(@TempDir Path tmpDir) throws Exception {
        Fixture fx = new Fixture(tmpDir);
        fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
        fx.engine.registerLiveMenu("cache_live", 5, ctx -> {
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 80, 24);
            c.drawText("CACHE", 2, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
            return c;
        }, null, null, null);
        assertEquals(0, fx.engine.cachedDialogCount());
        // A real Dialog cannot be constructed headless (Dialog's static init requires Paper RegistryAccess),
        // so replace the live cache with a same-type map reporting one entry to verify the count formula.
        java.util.concurrent.ConcurrentHashMap<String, Dialog> oneEntry = new java.util.concurrent.ConcurrentHashMap<>() {
            @Override public int size() { return 1; }
        };
        java.lang.reflect.Field field = DialogEngine.class.getDeclaredField("liveDialogCache");
        field.setAccessible(true);
        field.set(fx.engine, oneEntry);
        assertEquals(1, fx.engine.cachedDialogCount(), "liveDialogCache entries must be included in cachedDialogCount()");
        fx.engine.openLive(fx.player, "cache_live", Map.of(), 5);
        assertEquals(1, fx.engine.activeLiveSessionCount());
    }

    // ---------- 15. DialogApiPlugin tab completion ----------

    @Test
    void pluginTabCompletionFiltersMenusAndPlayerNamePrefixes(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
        fx.engine.registerMenu("java_open", ctx -> new PixelCanvas(ctx.atlas(), 40, 20), null, null, null,
            MenuOptions.builder().commandOpenable(true).build());
        fx.engine.registerMenu("java_hidden", ctx -> new PixelCanvas(ctx.atlas(), 40, 20), null, null, null);
        DialogAPI.bind(fx.engine);
        try {
            DialogApiPlugin plugin = allocatePlugin();
            Player alice = fakePlayer(UUID.randomUUID(), "Alice", new AtomicInteger(), new AtomicInteger(), 0, new Location(null, 0, 64, 0, 0, 0));
            Player albert = fakePlayer(UUID.randomUUID(), "albert", new AtomicInteger(), new AtomicInteger(), 0, new Location(null, 0, 64, 0, 0, 0));
            Player bob = fakePlayer(UUID.randomUUID(), "Bob", new AtomicInteger(), new AtomicInteger(), 0, new Location(null, 0, 64, 0, 0, 0));
            plugin.setOnlinePlayersSupplier(() -> List.of(alice, albert, bob));

            CommandSender user = fakeSender(false, Set.of());
            CommandSender admin = fakeSender(true, Set.of());
            List<String> userMenus = plugin.onTabComplete(user, null, null, new String[]{"open", "java_"});
            assertEquals(List.of("java_open"), userMenus);
            List<String> allAdminMenus = plugin.onTabComplete(admin, null, null, new String[]{"open", "java_"});
            assertTrue(allAdminMenus.containsAll(List.of("java_open", "java_hidden")));
            assertEquals(List.of("Alice", "albert"), plugin.onTabComplete(admin, null, null, new String[]{"open", "java_open", "al"}),
                "Player names must be prefix-filtered case-insensitively");
            assertEquals(List.of("Bob"), plugin.onTabComplete(admin, null, null, new String[]{"open", "java_open", "bo"}));
            assertTrue(plugin.onTabComplete(admin, null, null, new String[]{"open", "java_open", "zzz"}).isEmpty());
            assertTrue(plugin.onTabComplete(user, null, null, new String[]{"open", "java_open", "al"}).isEmpty());
        } finally {
            DialogAPI.bind(null);
        }
    }

    @Test
    void dialogApiStaticFacadeMirrorsEngineSurface(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        DialogAPI.bind(fx.engine);
        try {
            DialogAPI.registerAssets("facade_assets", reg -> {});
            DialogAPI.registerAssets("facade_assets_owner", reg -> {});
            DialogAPI.registerMenu("facade_menu", ctx -> new PixelCanvas(ctx.atlas(), 60, 24), null, null);
            DialogAPI.registerLiveMenu("facade_live", 5, ctx -> new PixelCanvas(ctx.atlas(), 60, 24), null, null, null);
            DialogAPI.registerCallback("facade_cb", ctx -> {});
            DialogAPI.registerPrewarmer("facade_pre", () -> {});
            DialogAPI.registerPackHost("facade_host", (p, e) -> new FakePackHost("facade_host"));
            DialogAPI.registerActionType("facade_action:", (ctx, arg) -> ActionHandler.ActionResult.CONTINUE);
            fx.engine.markPackLoaded(fx.player.getUniqueId(), true);
            DialogAPI.open(fx.player, "facade_menu");
            assertEquals("facade_menu", DialogAPI.activeMenuId(fx.player));
            assertTrue(DialogAPI.sessionState(fx.player).containsKey("player"));
            assertTrue(DialogAPI.setSessionState(fx.player, "k", "v"));
            assertTrue(DialogAPI.updateState(fx.player, Map.of("k2", "v2")));
            assertTrue(DialogAPI.removeSessionState(fx.player, "k"));
            assertTrue(DialogAPI.refreshActive(fx.player));
            assertEquals(1, DialogAPI.broadcastRefresh("facade_menu"));
            DialogAPI.close(fx.player);
            assertEquals(0, DialogAPI.broadcastRefresh("facade_menu"));
            DialogAPI.openLive(fx.player, "facade_live", Map.of(), 5);
            assertEquals("facade_live", DialogAPI.activeMenuId(fx.player));
            DialogAPI.openLive(fx.player, "facade_live");
            DialogAPI.openLive(fx.player, "facade_live", Map.of());
            DialogAPI.close(fx.player);
            assertTrue(DialogAPI.unregisterActionType("facade_action"));
            assertTrue(DialogAPI.unregisterPackHost("facade_host"));
            assertTrue(DialogAPI.unregisterCallback("facade_cb"));
            assertTrue(DialogAPI.unregisterPrewarmer("facade_pre"));
            assertTrue(DialogAPI.unregisterAssets("facade_assets"));
            assertTrue(DialogAPI.unregisterMenu("facade_menu"));
            assertTrue(DialogAPI.canOpenViaCommand(fakeSender(true, Set.of()), "facade_live"));
        } finally {
            DialogAPI.bind(null);
        }
    }

    // ---------- test helpers ----------

    private static final class FakePlatform implements DialogPlatform {
        int compiles, shows, closes, packSends, extracts;
        Player lastPackPlayer;
        Player lastShownPlayer;
        Dialog lastDialog;
        String extractedAction;

        @Override public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) {
            compiles++;
            return dummyDialog();
        }
        @Override public void showDialog(Player player, Dialog dialog) {
            shows++;
            lastShownPlayer = player;
            lastDialog = dialog;
        }
        @Override public void closeDialog(Player player) { closes++; }
        @Override public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {
            packSends++;
            lastPackPlayer = player;
        }
        @Override public String extractClickAction(PlayerCustomClickEvent event) {
            extracts++;
            return extractedAction;
        }
    }

    private static final class FakePackHost implements PackHost {
        private final String id;
        int stops;
        FakePackHost(String id) { this.id = id; }
        @Override public String id() { return id; }
        @Override public String statusSummary() { return "Fake (" + id + ")"; }
        @Override public void stop() { stops++; }
    }

    private static final class Fixture {
        final Path tmpDir;
        final YamlConfiguration cfg = new YamlConfiguration();
        final AtomicLong clock = new AtomicLong();
        final Plugin plugin;
        final FakePlatform platform = new FakePlatform();
        final DialogEngine engine;
        final Player player;
        final UUID pid = UUID.randomUUID();

        Fixture(Path tmpDir) {
            this.tmpDir = tmpDir;
            cfg.set("pack.hosting", "none");
            cfg.set("pack.disable-menu-blur", true);
            cfg.set("pack.transparent-menu-backdrop", true);
            cfg.set("pack.include-chrome-shaders", true);
            cfg.set("cache.prewarm", false);
            cfg.set("clicks.min-interval-ms", 0);
            Logger logger = Logger.getLogger("CoreReworkTest");
            plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getDataFolder" -> tmpDir.toFile();
                case "getConfig" -> cfg;
                case "getLogger" -> logger;
                case "getName" -> "CoreReworkPlugin";
                case "isEnabled" -> true;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "CoreReworkPlugin";
                default -> defaultReturn(method.getReturnType());
            });
            engine = new DialogEngine(plugin, platform, clock::get);
            player = fakePlayer(pid, "Tester", new AtomicInteger(), new AtomicInteger(), 10, new Location(null, 0.5, 64, 0.5, 0f, 0f));
        }
    }

    /** Separate fixture owner instance used for ownership/unregisterAll tests. */
    private static Plugin fixturePluginOwner() {
        return (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (proxy, method, args) ->
            switch (method.getName()) {
                case "getName" -> "OwnedPlugin";
                case "isEnabled" -> true;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "OwnedPlugin";
                default -> defaultReturn(method.getReturnType());
            });
    }

    private static Player fakePlayer(UUID pid, String name, AtomicInteger show, AtomicInteger close, int ping, Location location) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getUniqueId" -> pid;
            case "getName" -> name;
            case "getPing" -> ping;
            case "getLocation" -> location;
            case "showDialog" -> { show.incrementAndGet(); yield null; }
            case "closeDialog" -> { close.incrementAndGet(); yield null; }
            case "isOnline" -> true;
            case "hasPermission" -> args != null && args.length == 1 && args[0] instanceof String s && Set.of("dialogapi.admin").contains(s);
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> name;
            default -> defaultReturn(method.getReturnType());
        });
    }

    private static CommandSender fakeSender(boolean admin, Set<String> permissions) {
        return (CommandSender) Proxy.newProxyInstance(CommandSender.class.getClassLoader(), new Class<?>[]{CommandSender.class}, (proxy, method, args) -> switch (method.getName()) {
            case "hasPermission" -> admin || (args != null && args.length == 1 && args[0] instanceof String s && permissions.contains(s));
            case "getName" -> "Sender";
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "Sender";
            default -> defaultReturn(method.getReturnType());
        });
    }

    private static Dialog dummyDialog() {
        // Dialog has a static initializer that requires a Paper server RegistryAccess,
        // so headless tests treat dialogs as opaque nullable handles.
        return null;
    }

    private static Object defaultReturn(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        return null;
    }

    private static Map<String, byte[]> unzip(byte[] zipBytes) {
        try {
            Map<String, byte[]> map = new LinkedHashMap<>();
            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
                for (ZipEntry e; (e = zis.getNextEntry()) != null; ) map.put(e.getName(), zis.readAllBytes());
            }
            return map;
        } catch (Exception ex) {
            throw new AssertionError(ex);
        }
    }
}
