package dev.kowa.dialogapi;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.menu.layout.LayoutCompiler;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.PackIO;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.dialogapi.platform.DialogPlatform;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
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
import java.util.*;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for 2x scaled display fonts, clipped camera viewports, Graph/SkillTree widget,
 * one-shot entrance reveal & typewriter animations, Canvas SliderWidget, and showcase examples.
 */
class RpgUiCapabilitiesTest {

    // ---- 1. Scaled Display Fonts ----

    @Test
    void largeDisplayFontsEmittedInPackAndMeasuredAccurately() throws Exception {
        assertEquals(DialogFonts.LARGE_SPACE, DialogFonts.largeCharWidth(' ', false));
        assertTrue(DialogFonts.largeCharWidth('A', false) > DialogFonts.charWidth('A', false));
        assertEquals(DialogFonts.largeCharWidth('A', false) + 1, DialogFonts.largeCharWidth('A', true));
        assertEquals(0, DialogFonts.measureLarge(null, false));
        assertEquals("", DialogFonts.truncateLarge("HELLO", 0, false));

        String trunc = DialogFonts.truncateLarge("OBSIDIAN CITADEL ASCENSION", 80, true);
        assertTrue(DialogFonts.measureLarge(trunc, true) <= 80);
        assertEquals(trunc, DialogFonts.truncateLarge(trunc, 80, true));

        List<String> wrapped = DialogFonts.wrapLarge("SKILL ASCENSION TREE OVERVIEW", 96, false);
        assertTrue(wrapped.size() >= 2);
        for (String line : wrapped) {
            assertTrue(DialogFonts.measureLarge(line, false) <= 96, "Line exceeded maxWidth: " + line);
        }

        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(), Map.of());
        Map<String, String> entries = readTextZipEntries(built.zipBytes());
        for (int s = 0; s < DialogFonts.LINE_HEIGHT; s++) {
            String path = "assets/dialogapi/font/l" + s + ".json";
            assertTrue(entries.containsKey(path), "Missing large font JSON: " + path);
            JsonObject obj = JsonParser.parseString(entries.get(path)).getAsJsonObject();
            JsonObject bmp = obj.getAsJsonArray("providers").get(2).getAsJsonObject();
            assertEquals(DialogFonts.LARGE_HEIGHT, bmp.get("height").getAsInt());
            assertEquals(7 - s, bmp.get("ascent").getAsInt());
        }
    }

    @Test
    void canvasLargeTextCompilesToLargeFontKeysAndDiffersInSignature() {
        SpriteAtlas atlas = new SpriteAtlas();
        PixelCanvas cNormal = new PixelCanvas(atlas, 240, 48);
        cNormal.drawText("TITLE", 10, 4, 0xF4F6FA, true, true, PixelCanvas.Align.LEFT);

        PixelCanvas cLarge = new PixelCanvas(atlas, 240, 48);
        cLarge.drawLargeText("TITLE", 10, 4, 0xF4F6FA, true, true, PixelCanvas.Align.LEFT);

        assertNotEquals(cNormal.fastSignature(), cLarge.fastSignature(), "Large text must change fastSignature");
        String json = GsonComponentSerializer.gson().serialize(cLarge.compile());
        assertTrue(json.contains("dialogapi:l4"), "Expected dialogapi:l4 font key in compiled JSON: " + json);

        // Occlusion should remove large text intersecting its 16px-tall bounding box.
        cLarge.occludeRegion(10, 14, 20, 4);
        assertTrue(cLarge.textDraws().isEmpty(), "Large text at y=4 (height 16) should be occluded at y=14");

        // LayoutCompiler should reserve 18px for large single-line text.
        Map<String, Object> largeEl = Map.of("type", "text", "text", "HEADING", "large", true);
        assertEquals(18, LayoutCompiler.estimateHeight(largeEl, 200, null));
    }

    // ---- 2. Clipped Camera Viewport ----

    @Test
    void pixelCanvasViewportProjectsAndStrictlyClipsAllPrimitives() {
        SpriteAtlas atlas = new SpriteAtlas();
        atlas.registerSmoothBarIcons();
        atlas.registerIcon("node_ico", PackIO.solidRect(8, 8, 0xFFFFFFFF));
        atlas.registerIconYRange(0, 99);
        atlas.registerHitbox("hit_16x16", 16, 16, range(0, 99));

        PixelCanvas canvas = new PixelCanvas(atlas, 200, 100);
        PixelCanvas.Viewport vp = canvas.viewport(20, 10, 100, 60, 10.0d, -5.0d, 1.5d);
        assertFalse(vp.isEmpty());
        // World (10, -5) is at camera center => screen center (20 + 50, 10 + 30) = (70, 40)
        assertEquals(70, vp.screenX(10.0d));
        assertEquals(40, vp.screenY(-5.0d));

        // Draw inside viewport -> emitted
        vp.drawWorldSpriteCentered("node_ico", 10.0d, -5.0d, 0x4CC9F0);
        vp.addWorldHitboxCentered(atlas.get("hit_16x16"), 10.0d, -5.0d, "in_bounds", Component.text("IN"));
        vp.drawWorldMicro("OK", 10.0d, 4.0d, 0xFFFFFF, true, PixelCanvas.Align.CENTER);
        vp.drawWorldDashedLine(-200.0d, -5.0d, 200.0d, -5.0d, 2, 6, 0xE8A855);
        vp.drawWorldCircleRing(10.0d, -5.0d, 25.0d, 1, 6, 0x4CC9F0);
        vp.drawClippedSolidRect(0, 0, 200, 100, 0x11141C);

        // Draw far outside viewport -> silently clipped, zero exceptions
        int hitsBefore = canvas.hitRegions().size();
        int textsBefore = canvas.textDraws().size();
        vp.drawWorldSpriteCentered("node_ico", 500.0d, 500.0d, 0xFFFFFF);
        vp.addWorldHitboxCentered(atlas.get("hit_16x16"), -500.0d, 0.0d, "out_bounds", Component.text("OUT"));
        vp.drawWorldMicro("CLIPPED", 500.0d, 500.0d, 0xFFFFFF, true, PixelCanvas.Align.CENTER);

        assertEquals(hitsBefore, canvas.hitRegions().size());
        assertEquals(textsBefore, canvas.textDraws().size());
        assertFalse(canvas.allowedActions().contains("out_bounds"));
        assertTrue(canvas.allowedActions().contains("in_bounds"));

        // Every sprite draw must reside strictly inside the clip rect [20..120) x [10..70)
        for (PixelCanvas.SpriteDraw sd : canvas.spriteDraws()) {
            assertTrue(sd.x() >= 20 && sd.x() + sd.sprite().width() <= 120, "Sprite X escaped clip: " + sd);
            assertTrue(sd.y() >= 10 && sd.y() + sd.sprite().height() <= 70, "Sprite Y escaped clip: " + sd);
        }

        assertThrows(IllegalArgumentException.class, () -> canvas.viewport(0, 0, 10, 10, 0, 0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> canvas.viewport(0, 0, 10, 10, Double.NaN, 0, 1.0));
    }

    // ---- 3. Graph / SkillTree Widget ----

    @Test
    void graphWidgetSupportsPanZoomRecenterSelectionAndClipping(@TempDir Path tmpDir) throws Exception {
        String yaml = """
            id: test_graph
            width: 260
            height: 170
            state-defaults:
              cam_x: 0
              cam_y: 0
              zoom: 1
              selected: core
              tier1: 0
            elements:
              - type: skill_tree
                x: 8
                y: 8
                width: 244
                height: 154
                cam-x-key: cam_x
                cam-y-key: cam_y
                zoom-key: zoom
                selected-key: selected
                pan-step: 30
                nodes:
                  - { id: core, x: 0, y: 0, status: core, label: "CORE" }
                  - { id: north, x: 0, y: -36, unlocked-when: "tier1 >= 1", available-when: "tier1 == 0", label: "N1" }
                  - { id: far_east, x: 140, y: 0, locked-when: "tier1 == 0", available-when: "tier1 >= 1", label: "FAR" }
                edges:
                  - { from: core, to: north }
                  - { from: core, to: far_east }
            """;

        EngineFixture fx = new EngineFixture(tmpDir);
        Path menusDir = tmpDir.resolve("menus");
        Files.createDirectories(menusDir);
        Files.writeString(menusDir.resolve("test_graph.yml"), yaml);
        fx.engine.reloadAll();

        Player p = fakePlayer(UUID.randomUUID(), "Tester");
        fx.engine.open(p, "test_graph");
        PixelCanvas initial = fx.lastCanvas;
        assertNotNull(initial);
        assertTrue(initial.allowedActions().contains("set_state:selected=core"));
        assertTrue(initial.allowedActions().contains("set_state:selected=north"));
        assertFalse(initial.allowedActions().contains("set_state:selected=far_east"),
            "Node at worldX=140 must be clipped outside viewport at cam_x=0");
        assertTrue(initial.allowedActions().contains("step_state:cam_x:30:-164:164"), "Pan-right toolbar action expected");
        assertTrue(initial.allowedActions().contains("step_state:zoom:-1:0:2"), "Zoom-out toolbar action expected");

        // Pan east enough to bring far_east into view (cam_x = 90)
        for (int i = 0; i < 3; i++) {
            fx.click(p, "step_state:cam_x:30:-164:164");
        }
        assertEquals(90, fx.engine.sessionState(p).get("cam_x"));
        assertTrue(fx.lastCanvas.allowedActions().contains("set_state:selected=far_east"),
            "After panning east, far_east node must become visible and clickable");

        // Click far_east node to select it
        fx.click(p, "set_state:selected=far_east");
        assertEquals("far_east", fx.engine.sessionState(p).get("selected"));

        // Recenter toolbar action resets camera and zoom
        fx.click(p, "set_state:cam_x=0;set_state:cam_y=0;set_state:zoom=1");
        assertEquals("0", String.valueOf(fx.engine.sessionState(p).get("cam_x")));
        assertEquals("1", String.valueOf(fx.engine.sessionState(p).get("zoom")));
        fx.engine.shutdown();
    }

    // ---- 4. One-Shot Entrance Reveal & Typewriter ----

    @Test
    void oneShotEntranceAndTypewriterRevealThenAutoStopAndPreserveStateOnClick(@TempDir Path tmpDir) throws Exception {
        assertEquals("", DialogAnimations.typewriter("Hello", 0, 2, 2));
        assertEquals("He", DialogAnimations.typewriter("Hello", 2, 2, 2));
        assertEquals("Hell", DialogAnimations.typewriter("Hello", 3, 2, 2));
        assertEquals("Hello", DialogAnimations.typewriter("Hello", 4, 2, 2));
        assertEquals(4, DialogAnimations.typewriterFrames(5, 2, 2));
        assertEquals(0.0, DialogAnimations.enterProgress(1, 2, 4, DialogAnimations.Easing.LINEAR));
        assertEquals(0.5, DialogAnimations.enterProgress(4, 2, 4, DialogAnimations.Easing.LINEAR), 1e-6);
        assertEquals(1.0, DialogAnimations.enterProgress(9, 2, 4, DialogAnimations.Easing.LINEAR));

        String yaml = """
            id: test_intro
            width: 240
            height: 100
            enter-ticks: 2
            state-defaults:
              clicked: "no"
            elements:
              - { type: text, text: "HEADER", x: 10, y: 10 }
              - { type: text, enter-delay: 1, typewriter: 3, text: "HELLO!", x: 10, y: 30 }
              - { type: button, enter-delay: 2, x: 10, y: 60, width: 80, height: 18, label: "GO", action: "set_state:clicked=yes" }
            """;
        EngineFixture fx = new EngineFixture(tmpDir);
        Path menusDir = tmpDir.resolve("menus");
        Files.createDirectories(menusDir);
        Files.writeString(menusDir.resolve("test_intro.yml"), yaml);
        fx.engine.reloadAll();

        Player p = fakePlayer(UUID.randomUUID(), "IntroTester");
        fx.engine.open(p, "test_intro");
        // Tick 0: only HEADER visible; typewriter & button hidden
        assertTrue(texts(fx.lastCanvas).contains("HEADER"));
        assertFalse(texts(fx.lastCanvas).contains("HEL"));
        assertFalse(fx.lastCanvas.allowedActions().contains("set_state:clicked=yes"));
        assertEquals(1, fx.engine.activeLiveSessionCount(), "One-shot intro should start a temporary live tracker");

        // Advance 2 scheduler ticks -> frameTick = 1 ("HEL" visible, button still hidden)
        fx.engine.tickLiveSessions();
        fx.engine.tickLiveSessions();
        assertTrue(texts(fx.lastCanvas).contains("HEL"), "Frame 1 should reveal first 3 chars: " + texts(fx.lastCanvas));
        assertFalse(fx.lastCanvas.allowedActions().contains("set_state:clicked=yes"));

        // Advance 2 more scheduler ticks -> frameTick = 2 ("HELLO!" complete, button revealed, tracker auto-stops!)
        fx.engine.tickLiveSessions();
        fx.engine.tickLiveSessions();
        assertTrue(texts(fx.lastCanvas).contains("HELLO!"), "Frame 2 should reveal full text: " + texts(fx.lastCanvas));
        assertTrue(fx.lastCanvas.allowedActions().contains("set_state:clicked=yes"));
        assertEquals(0, fx.engine.activeLiveSessionCount(), "One-shot intro must auto-stop once finished");

        // Clicking after intro stops must keep all elements revealed (no regression to tick=0)
        fx.click(p, "set_state:clicked=yes");
        assertEquals("yes", fx.engine.sessionState(p).get("clicked"));
        assertTrue(texts(fx.lastCanvas).contains("HELLO!"), "Click refresh must keep intro settled");
        assertTrue(fx.lastCanvas.allowedActions().contains("set_state:clicked=yes"));
        fx.engine.shutdown();
    }

    // ---- 5. Canvas SliderWidget ----

    @Test
    void sliderWidgetEmitsContiguousSegmentHitboxesAndUpdatesState(@TempDir Path tmpDir) throws Exception {
        String yaml = """
            id: test_slider
            width: 240
            height: 80
            state-defaults:
              vol: 50
              changed: "no"
            elements:
              - type: slider
                key: vol
                label: "BGM"
                x: 10
                y: 20
                width: 220
                height: 20
                min: 0
                max: 100
                step: 25
                suffix: "%"
                accent: "$gold"
                on-change: "set_state:changed=yes"
            """;
        EngineFixture fx = new EngineFixture(tmpDir);
        Path menusDir = tmpDir.resolve("menus");
        Files.createDirectories(menusDir);
        Files.writeString(menusDir.resolve("test_slider.yml"), yaml);
        fx.engine.reloadAll();

        Player p = fakePlayer(UUID.randomUUID(), "SliderTester");
        fx.engine.open(p, "test_slider");
        PixelCanvas c = fx.lastCanvas;
        assertTrue(c.allowedActions().contains("set_state:vol=0;set_state:changed=yes"));
        assertTrue(c.allowedActions().contains("set_state:vol=50;set_state:changed=yes"));
        assertTrue(c.allowedActions().contains("set_state:vol=100;set_state:changed=yes"));
        assertTrue(texts(c).contains("50%"));

        fx.click(p, "set_state:vol=100;set_state:changed=yes");
        assertEquals("100", String.valueOf(fx.engine.sessionState(p).get("vol")));
        assertEquals("yes", fx.engine.sessionState(p).get("changed"));
        assertTrue(texts(fx.lastCanvas).contains("100%"));
        fx.engine.shutdown();
    }

    // ---- 6. End-to-End Showcase Examples ----

    @Test
    void shippedSkillTreeAndRpgQuestExamplesLoadRenderAndStayLean(@TempDir Path tmpDir) throws Exception {
        Path skillFile = exampleMenuPath("demo_skill_tree.yml");
        Path questFile = exampleMenuPath("demo_rpg_quest.yml");

        YamlMenu skillMenu = YamlMenu.load(skillFile);
        YamlMenu questMenu = YamlMenu.load(questFile);
        assertEquals("ascension", skillMenu.command());
        assertEquals("questboard", questMenu.command());
        assertTrue(skillMenu.enterDurationTicks() > 0);
        assertTrue(questMenu.enterDurationTicks() > 0);

        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null,
            List.of(skillMenu::contributeToAtlas, questMenu::contributeToAtlas), Map.of());
        assertTrue(built.fileCount() <= 350, "Examples pack must stay lean, got " + built.fileCount());

        for (String vp : List.of("compact", "wide")) {
            Map<String, Object> skillState = new LinkedHashMap<>(skillMenu.stateDefaults());
            skillState.put("viewport", vp);
            skillState.put("tick", 20L);
            PixelCanvas sc = skillMenu.render(built.atlas(), skillState);
            assertNotNull(sc.compile());
            assertTrue(sc.allowedActions().stream().anyMatch(a -> a.startsWith("set_state:selected=blade_1")));

            Map<String, Object> questState = new LinkedHashMap<>(questMenu.stateDefaults());
            questState.put("viewport", vp);
            questState.put("tick", 40L);
            PixelCanvas qcBrief = questMenu.render(built.atlas(), questState);
            assertNotNull(qcBrief.compile());
            assertTrue(qcBrief.allowedActions().contains("set_state:tab=options"));

            questState.put("tab", "options");
            PixelCanvas qcOpt = questMenu.render(built.atlas(), questState);
            assertNotNull(qcOpt.compile());
            assertTrue(qcOpt.allowedActions().stream().anyMatch(a -> a.startsWith("set_state:bgm_vol=")));
        }
    }

    // ---- Helpers ----

    private static int[] range(int min, int max) {
        int[] out = new int[max - min + 1];
        for (int i = 0; i < out.length; i++) out[i] = min + i;
        return out;
    }

    private static List<String> texts(PixelCanvas canvas) {
        List<String> out = new ArrayList<>();
        for (PixelCanvas.TextDraw td : canvas.textDraws()) out.add(td.text());
        return out;
    }

    private static Map<String, String> readTextZipEntries(byte[] zipBytes) throws Exception {
        Map<String, String> out = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            ZipEntry e;
            while ((e = zis.getNextEntry()) != null) {
                if (e.getName().endsWith(".json")) {
                    out.put(e.getName(), new String(zis.readAllBytes(), StandardCharsets.UTF_8));
                }
            }
        }
        return out;
    }

    private static Path exampleMenuPath(String name) {
        for (Path candidate : List.of(Path.of("examples", name), Path.of("dialogapi", "examples", name))) {
            if (Files.isRegularFile(candidate)) return candidate;
        }
        throw new AssertionError("Missing example file: " + name);
    }

    private static Player fakePlayer(UUID uid, String name) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "getUniqueId" -> uid;
                case "getName" -> name;
                case "hasPermission" -> true;
                case "isOnline" -> true;
                case "getPing" -> 12;
                case "hashCode" -> uid.hashCode();
                case "equals" -> proxy == args[0];
                case "toString" -> "FakePlayer(" + name + ")";
                default -> {
                    Class<?> rt = method.getReturnType();
                    if (rt == boolean.class) yield false;
                    if (rt == int.class) yield 0;
                    if (rt == long.class) yield 0L;
                    if (rt == float.class) yield 0f;
                    if (rt == double.class) yield 0d;
                    yield null;
                }
            });
    }

    private static final class EngineFixture {
        final DialogEngine engine;
        final AtomicLong clock = new AtomicLong(1_000_000_000L);
        volatile PixelCanvas lastCanvas;

        EngineFixture(Path dataDir) {
            YamlConfiguration cfg = new YamlConfiguration();
            cfg.set("pack.hosting", "none");
            cfg.set("cache.prewarm", false);
            cfg.set("clicks.min-interval-ms", 0);
            Plugin plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getDataFolder" -> dataDir.toFile();
                    case "getConfig" -> cfg;
                    case "getLogger" -> Logger.getLogger("RpgUiTest");
                    case "getName" -> "DialogAPI";
                    case "isEnabled" -> true;
                    default -> null;
                });
            DialogPlatform platform = new DialogPlatform() {
                @Override public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) {
                    lastCanvas = canvas;
                    canvas.compile();
                    return null;
                }
                @Override public void showDialog(Player player, Dialog dialog) {}
                @Override public void closeDialog(Player player) {}
                @Override public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {}
                @Override public String extractClickAction(PlayerCustomClickEvent event) { return null; }
            };
            this.engine = new DialogEngine(plugin, platform, clock::get);
        }

        void click(Player player, String action) {
            clock.addAndGet(500_000_000L);
            engine.handleClickAction(player, action);
        }
    }
}
