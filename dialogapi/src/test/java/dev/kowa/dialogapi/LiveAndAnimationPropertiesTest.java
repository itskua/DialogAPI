package dev.kowa.dialogapi;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.animation.DialogAnimations.Easing;
import dev.kowa.dialogapi.animation.DialogAnimations.LoopMode;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.PackIO;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Property and lifecycle coverage for DialogAnimations, built-in sprites, animated YAML menus, tile grids, and live sessions. */
class LiveAndAnimationPropertiesTest {

    @Test
    void dialogAnimationsLoopingEasingColorsAndParsingAreBoundsSafe() {
        assertEquals(0, DialogAnimations.frameIndex(0, 0, 1, LoopMode.LOOP));
        assertEquals(0, DialogAnimations.frameIndex(999, 1, 1, LoopMode.PING_PONG));
        assertEquals(0, DialogAnimations.frameIndex(-50, 4, 2, LoopMode.ONCE));
        assertEquals(1, DialogAnimations.frameIndex(10, 3, 0, LoopMode.LOOP));
        assertEquals(2, DialogAnimations.frameIndex(3, 3, 1, LoopMode.ONCE));

        // LOOP
        assertEquals(0, DialogAnimations.frameIndex(0, 4, 2, LoopMode.LOOP));
        assertEquals(1, DialogAnimations.frameIndex(2, 4, 2, LoopMode.LOOP));
        assertEquals(3, DialogAnimations.frameIndex(6, 4, 2, LoopMode.LOOP));
        assertEquals(0, DialogAnimations.frameIndex(8, 4, 2, LoopMode.LOOP));

        // PING_PONG cycles 0,1,2,3,2,1,0,1,...
        int[] expectedPing = {0, 1, 2, 3, 2, 1, 0, 1, 2};
        for (int step = 0; step < expectedPing.length; step++) {
            assertEquals(expectedPing[step], DialogAnimations.frameIndex((long) step * 3L, 4, 3, LoopMode.PING_PONG), "ping step " + step);
        }

        // ONCE clamps at the last frame indefinitely
        assertEquals(0, DialogAnimations.frameIndex(0, 3, 1, LoopMode.ONCE));
        assertEquals(2, DialogAnimations.frameIndex(2, 3, 1, LoopMode.ONCE));
        assertEquals(2, DialogAnimations.frameIndex(1_000_000L, 3, 1, LoopMode.ONCE));

        // Easing bounds & monotonicity
        for (Easing easing : Easing.values()) {
            assertEquals(0.0, DialogAnimations.ease(-10.0, easing), 1e-12);
            assertEquals(1.0, DialogAnimations.ease(10.0, easing), 1e-12);
            double prev = 0.0;
            for (int i = 0; i <= 100; i++) {
                double v = DialogAnimations.ease(i / 100.0, easing);
                assertTrue(v >= 0.0 && v <= 1.0, "ease out of bounds");
                assertTrue(v >= prev - 1e-12, "ease must be monotonic for " + easing);
                prev = v;
            }
        }
        assertEquals(0.25, DialogAnimations.ease(0.25, Easing.LINEAR), 1e-12);
        assertEquals(0.5, DialogAnimations.ease(0.5, Easing.EASE_IN_OUT), 1e-12);

        // Color interpolation & pulse
        assertEquals(0x000000, DialogAnimations.lerpColor(0x000000, 0xFFFFFF, 0.0));
        assertEquals(0xFFFFFF, DialogAnimations.lerpColor(0x000000, 0xFFFFFF, 1.0));
        assertEquals(0x808080, DialogAnimations.lerpColor(0x000000, 0xFFFFFF, 0.5));
        assertEquals(0x123456, DialogAnimations.lerpColor(0x123456, 0xABCDEF, -5.0));
        assertEquals(0xABCDEF, DialogAnimations.lerpColor(0x123456, 0xABCDEF, 5.0));
        assertEquals(0xFF0000, DialogAnimations.pulseColor(0xFF0000, 0x00FF00, 0, 10));
        assertEquals(0xFF0000, DialogAnimations.pulseColor(0xFF0000, 0x00FF00, -100, 10));
        assertEquals(0x00FF00, DialogAnimations.pulseColor(0xFF0000, 0x00FF00, 5, 10));
        assertEquals(0xFF0000, DialogAnimations.pulseColor(0xFF0000, 0x00FF00, 2, 1));
        int mid = DialogAnimations.pulseColor(0xFF0000, 0x00FF00, 2, 8);
        assertTrue((mid & 0xFFFFFF) >= 0 && (mid & 0xFFFFFF) <= 0xFFFFFF);

        // Palette cycling
        int[] palette = {0x111111, 0x222222, 0x333333};
        assertEquals(0x111111, DialogAnimations.cycleColor(palette, 0, 2, LoopMode.LOOP));
        assertEquals(0x222222, DialogAnimations.cycleColor(palette, 2, 2, LoopMode.LOOP));
        assertEquals(0x333333, DialogAnimations.cycleColor(palette, 4, 2, LoopMode.PING_PONG));
        assertEquals(0x111111, DialogAnimations.cycleColor(palette, 6, 2, LoopMode.LOOP));
        assertEquals(0, DialogAnimations.cycleColor(null, 5, 1, LoopMode.LOOP));
        assertEquals(0, DialogAnimations.cycleColor(new int[0], 5, 1, LoopMode.LOOP));
        assertEquals(0x333333, DialogAnimations.cycleColor(palette, 555, 1, LoopMode.ONCE));

        assertEquals(LoopMode.LOOP, DialogAnimations.parseLoopMode(null));
        assertEquals(LoopMode.LOOP, DialogAnimations.parseLoopMode("garbage"));
        assertEquals(LoopMode.PING_PONG, DialogAnimations.parseLoopMode("PING_PONG"));
        assertEquals(LoopMode.PING_PONG, DialogAnimations.parseLoopMode("pingpong"));
        assertEquals(LoopMode.ONCE, DialogAnimations.parseLoopMode(" Once "));
    }

    @Test
    void spriteAtlasAnimatedStripAndBuiltInsArePackableAtEveryY() throws Exception {
        SpriteAtlas atlas = new SpriteAtlas();
        BufferedImage strip = new BufferedImage(16, 8, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 16; x++) for (int y = 0; y < 8; y++) strip.setRGB(x, y, x < 8 ? 0xFFFF0000 : 0xFF0000FF);
        List<String> ids = atlas.registerAnimatedStrip("anim_test", strip, 8, 8);
        assertEquals(List.of("anim_test_0", "anim_test_1"), ids);
        assertEquals(8, atlas.get("anim_test_0").width());
        assertEquals(0xFFFF0000, atlas.get("anim_test_0").image().getRGB(0, 0));
        assertEquals(0xFF0000FF, atlas.get("anim_test_1").image().getRGB(0, 0));

        // Top-to-bottom slicing as well as left-to-right
        BufferedImage grid = new BufferedImage(8, 16, BufferedImage.TYPE_INT_ARGB);
        for (int x = 0; x < 8; x++) for (int y = 0; y < 16; y++) grid.setRGB(x, y, y < 8 ? 0xFF00FF00 : 0xFFFFFF00);
        List<String> gridIds = atlas.registerAnimatedStrip("anim_grid", grid, 8, 8);
        assertEquals(List.of("anim_grid_0", "anim_grid_1"), gridIds);
        assertEquals(0xFF00FF00, atlas.get("anim_grid_0").image().getRGB(0, 0));
        assertEquals(0xFFFFFF00, atlas.get("anim_grid_1").image().getRGB(0, 0));

        // Standalone path for frames larger than 24x24
        List<String> big = atlas.registerAnimatedStrip("anim_big", PackIO.solidRect(64, 32, 0xFF112233), 32, 32);
        assertEquals(List.of("anim_big_0", "anim_big_1"), big);
        assertTrue(atlas.get("anim_big_0").standalone());

        assertThrows(IllegalArgumentException.class, () -> atlas.registerAnimatedStrip("bad_strip", null, 8, 8));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerAnimatedStrip("bad_strip", strip, 0, 8));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerAnimatedStrip("bad_strip", strip, 8, -1));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerAnimatedStrip("bad_strip", strip, 32, 8));

        // Built-ins exist, are <=8x8, valid PUA codepoints, and safe at every Y in [0, 359].
        List<Integer> allYs = new ArrayList<>();
        for (int y = 0; y < SpriteAtlas.MAX_CANVAS_HEIGHT; y++) allYs.add(y);
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null,
            List.of(a -> a.registerIconYs(allYs.stream().mapToInt(Integer::intValue).toArray())), Map.of());
        SpriteAtlas builtAtlas = built.atlas();
        List<String> required = List.of(
            "px_4", "px_6", "px_8",
            "ico_arrow_n", "ico_arrow_ne", "ico_arrow_e", "ico_arrow_se",
            "ico_arrow_s", "ico_arrow_sw", "ico_arrow_w", "ico_arrow_nw",
            "ico_pin", "ico_player", "ico_compass_tick",
            "ico_pulse_0", "ico_pulse_1", "ico_pulse_2",
            "ico_zoom_in", "ico_zoom_out", "ico_target"
        );
        for (String id : required) {
            SpriteAtlas.Sprite s = builtAtlas.getOrNull(id);
            assertNotNull(s, "Missing built-in sprite: " + id);
            assertTrue(s.width() >= 1 && s.width() <= 8 && s.height() >= 1 && s.height() <= 8, "Built-in must be <=8x8: " + id);
            assertTrue(s.codepoint() >= 0xE100 && s.codepoint() <= 0xF8FF, "Codepoint outside PUA bounds: " + id);
            assertEquals(4, builtAtlas.get("px_4").width());
            assertEquals(6, builtAtlas.get("px_6").width());
            assertEquals(8, builtAtlas.get("px_8").width());
        }
        Map<String, byte[]> entries = unzip(built.zipBytes());
        for (int y = 0; y < SpriteAtlas.MAX_CANVAS_HEIGHT; y++) {
            byte[] font = entries.get("assets/dialogapi/font/y" + y + ".json");
            assertNotNull(font, "Missing y" + y + ".json");
            JsonArray providers = JsonParser.parseString(new String(font, StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonArray("providers");
            for (JsonElement pe : providers) {
                JsonObject p = pe.getAsJsonObject();
                if (!"bitmap".equals(p.get("type").getAsString())) continue;
                int height = p.has("height") ? p.get("height").getAsInt() : 8;
                int ascent = p.get("ascent").getAsInt();
                assertTrue(ascent <= height, "ascent > height at y=" + y + " (ascent=" + ascent + ", height=" + height + ")");
            }
        }
    }

    @Test
    void yamlMenuAnimatedFramesTintsAndAutoRefreshTicksRenderCleanly() throws Exception {
        String yaml = """
            id: animated_ui
            width: 180
            height: 48
            elements:
              - type: sprite
                frames: [ico_pulse_0, ico_pulse_1, ico_pulse_2]
                frame-ticks: 2
                loop: loop
                x: 8
                y: 8
              - type: sprite
                sprite: px_8
                tint-frames: ["#FF0000", "#00FF00", "#0000FF"]
                frame-ticks: 3
                loop: ping_pong
                x: 20
                y: 8
              - type: text
                text: "LIVE"
                tint-frames: ["#111111", "#EEEEEE"]
                color-frames: ["#222222"]
                frame-ticks: 5
                loop: once
                x: 40
                y: 8
            """;
        YamlMenu menu = YamlMenu.load(new StringReader(yaml), "animated_ui");
        assertEquals(5, menu.refreshTicks(), "Auto refresh must be max(5, minFrameTicks)");
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(menu::contributeToAtlas), Map.of());
        CanvasAndFontPropertiesTest.FontSimulator sim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());

        Set<String> signatures = new LinkedHashSet<>();
        for (long tick = 0; tick <= 12; tick++) {
            Map<String, Object> state = new HashMap<>(menu.stateDefaults());
            state.put("tick", tick);
            PixelCanvas canvas = menu.render(built.atlas(), state);
            Component compiled = canvas.compile();
            sim.verifyCanvas(canvas, compiled);
            assertFalse(PlainTextComponentSerializer.plainText().serialize(compiled).contains(" "));
            signatures.add(GsonComponentSerializer.gson().serialize(compiled));
        }
        assertTrue(signatures.size() >= 4, "Animated frames/tints must produce multiple distinct rendered frames, got " + signatures.size());

        // All frames of animated sprite were bound at the element's Y row.
        for (String frame : List.of("ico_pulse_0", "ico_pulse_1", "ico_pulse_2")) {
            assertTrue(built.atlas().isBoundAtY(built.atlas().get(frame), 8), "Animated frame must be bound at y=8: " + frame);
        }

        // Explicit refresh-ticks clamps positive values to >=5; no animation defaults to 0.
        YamlMenu clampLow = YamlMenu.load(new StringReader("id: low\nrefresh-ticks: 2\nwidth: 40\nheight: 30\n"), "low");
        assertEquals(5, clampLow.refreshTicks());
        YamlMenu explicit = YamlMenu.load(new StringReader("id: exp\nrefresh-ticks: 17\nwidth: 40\nheight: 30\n"), "exp");
        assertEquals(17, explicit.refreshTicks());
        YamlMenu staticMenu = YamlMenu.load(new StringReader("id: st\nwidth: 40\nheight: 30\n"), "st");
        assertEquals(0, staticMenu.refreshTicks());
        YamlMenu slowAnimated = YamlMenu.load(new StringReader("""
            id: slow
            width: 60
            height: 30
            elements:
              - { type: sprite, frames: [ico_pulse_0, ico_pulse_1], frame-ticks: 20, x: 4, y: 4 }
            """), "slow");
        assertEquals(20, slowAnimated.refreshTicks());
        YamlMenu minFrame = YamlMenu.load(new StringReader("""
            id: minf
            width: 60
            height: 30
            elements:
              - { type: sprite, frames: [ico_pulse_0, ico_pulse_1], frame-ticks: 0, x: 4, y: 4 }
            """), "minf");
        assertEquals(5, minFrame.refreshTicks(), "frame-ticks < 1 clamps to 1, then refresh clamps to 5");
    }

    @Test
    void drawTileGridAndDashedLineConserveCursorAndEmitZeroAsciiSpaces() throws Exception {
        int maxY = 120;
        int[] ys = new int[maxY];
        for (int i = 0; i < maxY; i++) ys[i] = i;
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(a -> a.registerIconYs(ys)), Map.of());
        CanvasAndFontPropertiesTest.FontSimulator sim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());
        SpriteAtlas atlas = built.atlas();

        // Invalid argument guards
        PixelCanvas guard = new PixelCanvas(atlas, 100, 60);
        assertThrows(IllegalArgumentException.class, () -> guard.drawTileGrid(0, 0, 1, 1, 5, new int[]{0xFFFFFF}));
        assertThrows(IllegalArgumentException.class, () -> guard.drawTileGrid(0, 0, -1, 1, 4, new int[]{}));
        assertThrows(IllegalArgumentException.class, () -> guard.drawTileGrid(0, 0, 1, -1, 4, new int[]{}));
        assertThrows(IllegalArgumentException.class, () -> guard.drawTileGrid(0, 0, 2, 2, 4, new int[]{0xFFFFFF}));

        SplittableRandom rng = new SplittableRandom(0xD1A6A11E5L);
        int[] tileSizes = {4, 6, 8};
        for (int trial = 0; trial < 200; trial++) {
            int w = 200 + rng.nextInt(160);
            int h = 40 + rng.nextInt(maxY - 40);
            PixelCanvas c = new PixelCanvas(atlas, w, h);
            int tileSize = tileSizes[rng.nextInt(tileSizes.length)];
            int cols = rng.nextInt(13);
            int rows = rng.nextInt(16);
            int[] colors = new int[cols * rows];
            for (int i = 0; i < colors.length; i++) {
                colors[i] = rng.nextInt(5) == 0 ? -1 - rng.nextInt(100) : rng.nextInt(0x1000000);
            }
            int gx = -16 + rng.nextInt(48);
            int gy = -tileSize * 2 + rng.nextInt(h + tileSize);
            c.drawTileGrid(gx, gy, cols, rows, tileSize, colors);

            int x0 = -4 + rng.nextInt(w + 8), y0 = -10 + rng.nextInt(h + 20);
            int x1 = -4 + rng.nextInt(w + 8), y1 = -10 + rng.nextInt(h + 20);
            int dotSize = 1 + rng.nextInt(8);
            int stepPx = rng.nextInt(12);
            c.drawDashedLine(x0, y0, x1, y1, dotSize, stepPx, rng.nextInt(0x1000000));
            if (trial % 7 == 0) c.drawMarker("px_8", rng.nextInt(w), rng.nextInt(h + 10), rng.nextInt(0x1000000));

            Component compiled = c.compile();
            sim.verifyCanvas(c, compiled);
            assertFalse(PlainTextComponentSerializer.plainText().serialize(compiled).contains(" "), "ASCII space leaked in grid trial " + trial);
        }
    }

    @Test
    void livePlaceholdersSignaturesTrackerAndSessionLifecycle() {
        UUID pid = UUID.randomUUID();
        Player player = livePlayer(pid, "LiveTester", new AtomicInteger(), new AtomicInteger(), new AtomicInteger(), 42,
            new Location(null, 1.25, 64.0, -3.5, 90f, 0f));
        Map<String, Object> placeholders = DialogEngine.buildLivePlaceholders(player, 7L);
        assertEquals("LiveTester", placeholders.get("player"));
        assertEquals(42, placeholders.get("ping"));
        assertTrue(placeholders.containsKey("online"));
        assertTrue(placeholders.containsKey("world"));
        assertEquals(1, placeholders.get("x"));
        assertEquals(64, placeholders.get("y"));
        assertEquals(-4, placeholders.get("z"));
        assertTrue(placeholders.containsKey("biome"));
        assertEquals("W", placeholders.get("facing"));
        assertEquals(7L, placeholders.get("tick"));

        // Signature equality/inequality
        SpriteAtlas atlas = new SpriteAtlas();
        atlas.registerIcon("sig_px", PackIO.solidRect(8, 8, 0xFFFFFFFF));
        atlas.registerIconYs(0);
        PixelCanvas c1 = new PixelCanvas(atlas, 120, 30);
        c1.drawSprite("sig_px", 4, 0, 0xFFFFFF);
        c1.drawText("SIG", 20, 0, 0xF4F6FA, false, false, PixelCanvas.Align.LEFT);
        PixelCanvas c2 = new PixelCanvas(atlas, 120, 30);
        c2.drawSprite("sig_px", 4, 0, 0xFFFFFF);
        c2.drawText("SIG", 20, 0, 0xF4F6FA, false, false, PixelCanvas.Align.LEFT);
        PixelCanvas c3 = new PixelCanvas(atlas, 120, 30);
        c3.drawSprite("sig_px", 4, 0, 0xFF0000);
        c3.drawText("SIG", 20, 0, 0xF4F6FA, false, false, PixelCanvas.Align.LEFT);
        assertNotNull(DialogEngine.computeCanvasSignature(c1));
        assertEquals(DialogEngine.computeCanvasSignature(c1), DialogEngine.computeCanvasSignature(c2));
        assertNotEquals(DialogEngine.computeCanvasSignature(c1), DialogEngine.computeCanvasSignature(c3));

        // Tracker scheduling & dedup
        DialogEngine.LiveRefreshTracker tracker = new DialogEngine.LiveRefreshTracker(1);
        assertEquals(5, tracker.refreshTicks(), "positive refresh ticks clamp to >=5");
        assertEquals(5L, tracker.nextRefreshTick());
        assertFalse(tracker.isDue(4));
        assertTrue(tracker.isDue(5));
        assertEquals(1L, tracker.beginRefresh(5));
        assertEquals(10L, tracker.nextRefreshTick());
        assertFalse(tracker.isDue(9));
        assertTrue(tracker.shouldEmit("A"));
        assertFalse(tracker.shouldEmit("A"));
        assertTrue(tracker.shouldEmit("B"));
        assertEquals("B", tracker.lastSignature());
    }

    @Test
    void liveSessionFrameDeduplicationAndCloseQuitShutdownCleanup(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        AtomicInteger onClose = new AtomicInteger();
        fx.engine.registerLiveMenu("live_dyn", 1, ctx -> {
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 160, 40);
            long frame = ctx.frameTick() / 2;
            c.drawText("F" + frame, 8, 8, 0xF4F6FA, true, false, PixelCanvas.Align.LEFT);
            return c;
        }, null, null, p -> onClose.incrementAndGet());
        fx.engine.markPackLoaded(fx.pid, true);

        fx.engine.openLive(fx.player, "live_dyn", Map.of(), 1);
        assertEquals(1, fx.engine.activeSessionCount());
        assertEquals(1, fx.engine.activeLiveSessionCount());
        assertEquals(1, fx.showCount.get(), "Initial open shows dialog once");

        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertEquals(1, fx.showCount.get(), "Frame 0 at frameTick=1 is unchanged and must be deduplicated");

        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertEquals(2, fx.showCount.get(), "Frame 1 at frameTick=2 changed and must be pushed");

        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertEquals(2, fx.showCount.get(), "Repeated frame 1 at frameTick=3 must be skipped");

        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertEquals(3, fx.showCount.get(), "Frame 2 at frameTick=4 changed and must be pushed");

        // close() cleans up live tracking
        fx.engine.close(fx.player);
        assertEquals(0, fx.engine.activeSessionCount());
        assertEquals(0, fx.engine.activeLiveSessionCount());
        assertEquals(1, fx.closeCount.get());
        assertEquals(1, onClose.get());
        for (int i = 0; i < 15; i++) fx.engine.tickLiveSessions();
        assertEquals(3, fx.showCount.get(), "Closed session must not keep refreshing");

        // Quit cleans up live tracking
        fx.engine.markPackLoaded(fx.pid, true);
        fx.engine.openLive(fx.player, "live_dyn", Map.of(), 5);
        assertEquals(1, fx.engine.activeLiveSessionCount());
        for (int i = 0; i < 10; i++) fx.engine.tickLiveSessions();
        int beforeQuit = fx.showCount.get();
        fx.engine.handlePlayerQuit(fx.player);
        assertEquals(0, fx.engine.activeLiveSessionCount());
        assertEquals(0, fx.engine.activeSessionCount());
        for (int i = 0; i < 20; i++) fx.engine.tickLiveSessions();
        assertEquals(beforeQuit, fx.showCount.get());

        // Shutdown cleans everything
        fx.engine.markPackLoaded(fx.pid, true);
        fx.engine.openLive(fx.player, "live_dyn", Map.of(), 5);
        assertEquals(1, fx.engine.activeLiveSessionCount());
        fx.engine.shutdown();
        assertEquals(0, fx.engine.activeLiveSessionCount());
        assertEquals(0, fx.engine.activeSessionCount());
        assertFalse(fx.engine.isLiveRefreshTaskActive());
    }

    @Test
    void yamlMenuWithAnimationsAutoStartsLiveRefreshOnOpen(@TempDir Path tmpDir) throws Exception {
        Path menus = tmpDir.resolve("menus");
        Files.createDirectories(menus);
        Files.writeString(menus.resolve("auto_live.yml"), """
            id: auto_live
            width: 140
            height: 36
            elements:
              - type: sprite
                frames: [ico_pulse_0, ico_pulse_1, ico_pulse_2]
                frame-ticks: 2
                loop: loop
                x: 8
                y: 8
            """, StandardCharsets.UTF_8);
        Fixture fx = new Fixture(tmpDir);
        fx.engine.ensurePackStaged();
        fx.engine.markPackLoaded(fx.pid, true);

        fx.engine.open(fx.player, "auto_live", Map.of());
        assertEquals(1, fx.engine.activeSessionCount());
        assertEquals(1, fx.engine.activeLiveSessionCount(), "Animated YAML menu must auto-enable live refresh");
        assertEquals(1, fx.showCount.get());

        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertEquals(1, fx.showCount.get(), "frameTick=1 still displays frame 0 and must dedup");
        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertEquals(2, fx.showCount.get(), "frameTick=2 advances to frame 1 and pushes new dialog");

        fx.engine.close(fx.player);
        assertEquals(0, fx.engine.activeLiveSessionCount());
    }

    private static final class Fixture {
        final UUID pid = UUID.randomUUID();
        final DialogEngine engine;
        final AtomicInteger showCount = new AtomicInteger();
        final AtomicInteger closeCount = new AtomicInteger();
        final Player player;

        Fixture(Path tmpDir) {
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.set("pack.hosting", "none");
            cfg.set("pack.include-chrome-shaders", true);
            cfg.set("pack.disable-menu-blur", true);
            cfg.set("pack.transparent-menu-backdrop", true);
            cfg.set("cache.prewarm", false);
            Logger logger = Logger.getLogger("DialogEngineLiveTest");
            Plugin plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (p, m, a) -> switch (m.getName()) {
                case "getDataFolder" -> tmpDir.toFile();
                case "getConfig" -> cfg;
                case "getLogger" -> logger;
                default -> defaultValue(m.getReturnType());
            });
            this.engine = new DialogEngine(plugin);
            this.player = livePlayer(pid, "LiveTester", showCount, closeCount, new AtomicInteger(), 0,
                new Location(null, 0.5, 64.0, 0.5, 0f, 0f));
        }
    }

    private static Player livePlayer(UUID pid, String name, AtomicInteger showCount, AtomicInteger closeCount,
                                     AtomicInteger extra, int ping, Location location) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (p, m, a) -> switch (m.getName()) {
            case "getUniqueId" -> pid;
            case "getName" -> name;
            case "getPing" -> ping;
            case "getLocation" -> location;
            case "showDialog" -> { showCount.incrementAndGet(); yield null; }
            case "closeDialog" -> { closeCount.incrementAndGet(); yield null; }
            case "isOnline" -> true;
            default -> defaultValue(m.getReturnType());
        });
    }

    private static Object defaultValue(Class<?> type) {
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

    private static Map<String, byte[]> unzip(byte[] zipBytes) throws Exception {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null; ) files.put(e.getName(), zis.readAllBytes());
        }
        return files;
    }
}
