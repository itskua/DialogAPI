package dev.kowa.wayfinder;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.wayfinder.map.TerrainSampler;
import dev.kowa.wayfinder.map.WayfinderMenu;
import dev.kowa.wayfinder.map.WaypointStore;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Color;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.unnamed.creative.ResourcePack;
import team.unnamed.creative.overlay.Overlay;
import team.unnamed.creative.serialize.minecraft.MinecraftResourcePackReader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Property, UI, pack, action-reducer, and terrain-sampler tests for the standalone Wayfinder map plugin. */
class WayfinderMapPropertiesTest {

    private static ResourcePackBuilder.BuiltPack built;
    private static FontSimulator fontSim;

    @BeforeAll
    static void buildOnce() throws Exception {
        built = buildWayfinderPack();
        fontSim = FontSimulator.fromPackZip(built.zipBytes());
    }

    private static ResourcePackBuilder.BuiltPack buildWayfinderPack() {
        return ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null,
            List.of(atlas -> WayfinderMenu.registerAssets(new DialogEngine.AssetRegistrar(atlas, new HashMap<>()))),
            Map.of()
        );
    }

    @Test
    void resourcePackBuildsDeterministicallyPassesMojangAndNexoReader() throws Exception {
        ResourcePackBuilder.BuiltPack second = buildWayfinderPack();
        assertEquals(built.sha1Hex(), second.sha1Hex(), "Wayfinder pack SHA-1 must be deterministic");

        // Every sprite codepoint is inside the PUA range and panel sprites are bound at exact Y rows.
        assertTrue(built.atlas().allSprites().size() >= 30);
        for (SpriteAtlas.Sprite s : built.atlas().allSprites().values()) {
            assertTrue(s.codepoint() >= 0xE100 && s.codepoint() <= 0xF8FF, "PUA out of bounds for " + s.id());
            assertTrue(s.advance() >= 1);
        }
        for (String panel : List.of("wf_topbar", "wf_left_panel", "wf_map_frame", "wf_right_panel", "wf_bottom_bar",
            "wf_btn_sm", "wf_btn_md", "wf_pill_status", "wf_hit_close", "wf_hit_sector_0_0", "wf_hit_sector_4_2", "wf_hit_slot_0", "wf_hit_slot_6",
            "wf_hit_pan_n", "wf_hit_pan_center", "wf_hit_zoom_1", "wf_hit_zoom_4", "wf_hit_track_spawn", "wf_hit_track_personal",
            "wf_hit_track_clear", "wf_hit_waypoint_set", "wf_hit_waypoint_clear")) {
            assertNotNull(built.atlas().getOrNull(panel), "Missing Wayfinder asset: " + panel);
        }

        // Regression test: Wayfinder assets must coexist cleanly with other plugins (e.g. Oathbound)
        // that define unprefixed hitboxes such as 18x18 hit_close.
        ResourcePackBuilder.BuiltPack combined = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null,
            List.of(
                atlas -> {
                    var reg = new DialogEngine.AssetRegistrar(atlas, new HashMap<>());
                    reg.hitbox("hit_close", 18, 18, 12);
                },
                atlas -> WayfinderMenu.registerAssets(new DialogEngine.AssetRegistrar(atlas, new HashMap<>()))
            ),
            Map.of()
        );
        assertNotNull(combined.atlas().getOrNull("hit_close"));
        assertNotNull(combined.atlas().getOrNull("wf_hit_close"));
        for (String builtin : List.of("px_4", "px_6", "px_8", "ico_arrow_n", "ico_arrow_ne", "ico_arrow_e", "ico_arrow_se",
            "ico_arrow_s", "ico_arrow_sw", "ico_arrow_w", "ico_arrow_nw", "ico_pin", "ico_player", "ico_compass_tick",
            "ico_pulse_0", "ico_pulse_1", "ico_pulse_2", "ico_target", "ico_dot", "ico_close")) {
            assertNotNull(built.atlas().getOrNull(builtin), "Missing DialogAPI built-in sprite: " + builtin);
        }
        assertTrue(built.atlas().isBoundAtY(built.atlas().get("wf_topbar"), 4));
        assertTrue(built.atlas().isBoundAtY(built.atlas().get("wf_map_frame"), 61));
        assertTrue(built.atlas().isBoundAtY(built.atlas().get("wf_left_panel"), 66));
        assertTrue(built.atlas().isBoundAtY(built.atlas().get("wf_right_panel"), 66));
        assertTrue(built.atlas().isBoundAtY(built.atlas().get("wf_bottom_bar"), 276));
        assertTrue(built.atlas().isBoundAtY(built.atlas().get("px_6"), WayfinderMenu.MAP_Y));
        assertTrue(built.atlas().isBoundAtY(built.atlas().get("px_6"), WayfinderMenu.MAP_Y + WayfinderMenu.MAP_ROWS * WayfinderMenu.TILE_SIZE - 1));

        Map<String, byte[]> entries = unzip(built.zipBytes());
        for (var e : entries.entrySet()) {
            if (!e.getKey().startsWith("assets/dialogapi/font/") || !e.getKey().endsWith(".json")) continue;
            JsonArray providers = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonArray("providers");
            for (JsonElement pe : providers) {
                JsonObject p = pe.getAsJsonObject();
                if (!"bitmap".equals(p.get("type").getAsString())) continue;
                int height = p.has("height") ? p.get("height").getAsInt() : 8;
                int ascent = p.get("ascent").getAsInt();
                assertTrue(ascent <= height, "Mojang ascent>height in " + e.getKey() + ": " + ascent + " > " + height);
            }
        }

        // Nexo / unnamed-creative compatibility of the Wayfinder pack.
        Path tmpZip = Files.createTempFile("dialogapi-wayfinder-nexo-", ".zip");
        try {
            Files.write(tmpZip, built.zipBytes());
            ResourcePack parsed = MinecraftResourcePackReader.minecraft().readFromZipFile(tmpZip);
            assertNotNull(parsed.packMeta());
            assertEquals(75, parsed.packMeta().formats().min().major());
            assertEquals(104, parsed.packMeta().formats().max().major());
            assertEquals(2, parsed.overlays().size());
            assertTrue(parsed.unknownFiles().isEmpty());
            for (Overlay ov : parsed.overlays()) assertEquals(4, ov.unknownFiles().size());
        } finally {
            Files.deleteIfExists(tmpZip);
        }
    }

    @Test
    void renderCanvasAcrossZoomsPansPlayersTrackingAndAnimationTicksConservesPackCursor() throws Exception {
        WayfinderMenu menu = new WayfinderMenu();
        WayfinderMenu.Snapshot solo = snapshot(false);
        WayfinderMenu.Snapshot crowded = snapshot(true);
        List<WayfinderMenu.Snapshot> snaps = List.of(solo, crowded);
        Set<String> actionChecks = new HashSet<>();

        int checked = 0;
        for (int zoom : new int[]{1, 2, 4}) {
            for (int[] pan : new int[][]{{0, 0}, {37, -52}}) {
                for (WayfinderMenu.Snapshot snap : snaps) {
                    for (WayfinderMenu.TrackMode mode : WayfinderMenu.TrackMode.values()) {
                        if (mode == WayfinderMenu.TrackMode.NONE) {
                            for (int extraMode = 0; extraMode < 1; extraMode++) {
                                WayfinderMenu.Session s = new WayfinderMenu.Session(zoom);
                                s.panX = pan[0];
                                s.panZ = pan[1];
                                s.trackMode = WayfinderMenu.TrackMode.NONE;
                                checkRender(menu, s, snap, 0L, actionChecks);
                                checked++;
                            }
                        } else if (mode == WayfinderMenu.TrackMode.PLAYER) {
                            WayfinderMenu.Session s = new WayfinderMenu.Session(zoom);
                            s.panX = pan[0];
                            s.panZ = pan[1];
                            s.trackMode = WayfinderMenu.TrackMode.PLAYER;
                            s.trackedPlayerId = snap.nearbyPlayers().isEmpty() ? UUID.randomUUID() : snap.nearbyPlayers().get(0).uuid();
                            checkRender(menu, s, snap, 0L, actionChecks);
                            checked++;
                        } else {
                            WayfinderMenu.Session s = new WayfinderMenu.Session(zoom);
                            s.panX = pan[0];
                            s.panZ = pan[1];
                            s.trackMode = mode;
                            if (mode == WayfinderMenu.TrackMode.PIN) {
                                s.pinX = 12;
                                s.pinZ = -34;
                            }
                            checkRender(menu, s, snap, 0L, actionChecks);
                            checked++;
                        }
                    }
                }
            }
        }
        assertTrue(checked >= 60);

        // Exact hit-test verification on a representative rendered canvas.
        WayfinderMenu.Session s = new WayfinderMenu.Session(2);
        PixelCanvas canvas = menu.renderCanvas(built.atlas(), s, crowded, 5L);
        assertEquals("close", canvas.hitTest(660, 15));
        assertEquals("pan:n", canvas.hitTest(20, 290));
        assertEquals("pan:s", canvas.hitTest(68, 290));
        assertEquals("pan:e", canvas.hitTest(116, 290));
        assertEquals("pan:w", canvas.hitTest(164, 290));
        assertEquals("pan:center", canvas.hitTest(212, 290));
        assertEquals("zoom:1", canvas.hitTest(270, 290));
        assertEquals("zoom:2", canvas.hitTest(318, 290));
        assertEquals("zoom:4", canvas.hitTest(366, 290));
        assertEquals("sector:2:1", canvas.hitTest(WayfinderMenu.MAP_CENTER_X, WayfinderMenu.MAP_CENTER_Y));
        assertEquals("sector:0:0", canvas.hitTest(WayfinderMenu.MAP_X + 2, WayfinderMenu.MAP_Y + 2));
        assertEquals("sector:4:2", canvas.hitTest(WayfinderMenu.MAP_X + WayfinderMenu.MAP_WIDTH - 2, WayfinderMenu.MAP_Y + WayfinderMenu.MAP_HEIGHT - 2));
        assertEquals("track:slot:0", canvas.hitTest(50, 100));
        assertEquals("track:slot:6", canvas.hitTest(50, 232));
        assertEquals("track:spawn", canvas.hitTest(520, 135));
        assertEquals("track:personal", canvas.hitTest(600, 135));
        assertEquals("track:clear", canvas.hitTest(520, 215));
        assertEquals("waypoint:set", canvas.hitTest(520, 240));
        assertEquals("waypoint:clear", canvas.hitTest(600, 240));

        Set<String> allowed = canvas.allowedActions();
        assertTrue(allowed.contains("close"));
        for (int r = 0; r < WayfinderMenu.SECTOR_ROWS; r++) {
            for (int c = 0; c < WayfinderMenu.SECTOR_COLS; c++) assertTrue(allowed.contains("sector:" + c + ":" + r));
        }
        for (int i = 0; i < 7; i++) assertTrue(allowed.contains("track:slot:" + i));
        for (String act : List.of("pan:n", "pan:s", "pan:e", "pan:w", "pan:center", "zoom:1", "zoom:2", "zoom:4",
            "track:spawn", "track:personal", "track:clear", "waypoint:set", "waypoint:clear")) {
            assertTrue(allowed.contains(act), "Missing allowed action " + act);
        }

        // Animation tick sweep: frames must visibly change while staying invariant-clean.
        for (boolean withTracking : new boolean[]{false, true}) {
            WayfinderMenu.Session animSession = new WayfinderMenu.Session(2);
            animSession.trackMode = withTracking ? WayfinderMenu.TrackMode.SPAWN : WayfinderMenu.TrackMode.NONE;
            Set<String> signatures = new LinkedHashSet<>();
            for (long tick = 0; tick <= 25; tick++) {
                PixelCanvas c = menu.renderCanvas(built.atlas(), animSession, withTracking ? crowded : solo, tick);
                Component compiled = c.compile();
                String json = GsonComponentSerializer.gson().serialize(compiled);
                assertFalse(json.contains("hover_event"), "hover_event forbidden at tick " + tick);
                String plain = PlainTextComponentSerializer.plainText().serialize(compiled);
                assertFalse(plain.contains(" "), "ASCII space leaked at tick " + tick);
                fontSim.verifyCanvas(c, compiled);
                signatures.add(json);
                if (withTracking) assertTrue(plain.contains("ONLINE") || plain.contains("X"));
            }
            assertTrue(signatures.size() >= 4, "Animated live frames must change across ticks, got " + signatures.size());
        }

        // Text/behavior spot checks over inverted raw terrain (all void) and weird strings.
        int[] voidTiles = new int[WayfinderMenu.MAP_COLS * WayfinderMenu.MAP_ROWS];
        Arrays.fill(voidTiles, -1);
        WayfinderMenu.Session weird = new WayfinderMenu.Session(3);
        weird.feedback = "LIVE \n\tUPDATE";
        WayfinderMenu.Snapshot weirdSnap = new WayfinderMenu.Snapshot(null, null, Integer.MAX_VALUE, -64, Integer.MIN_VALUE, -725f,
            null, -5, -2, -10, -123456L, 0, 0, null, null, voidTiles);
        checkRender(menu, weird, weirdSnap, 3L, actionChecks);
    }

    private static void checkRender(WayfinderMenu menu, WayfinderMenu.Session s, WayfinderMenu.Snapshot snap, long tick, Set<String> seen) {
        PixelCanvas c = menu.renderCanvas(built.atlas(), s, snap, tick);
        Component compiled = c.compile();
        String json = GsonComponentSerializer.gson().serialize(compiled);
        assertFalse(json.contains("hover_event"), "hover_event forbidden");
        String plain = PlainTextComponentSerializer.plainText().serialize(compiled);
        assertFalse(plain.contains(" "), "Breakable ASCII space found");
        fontSim.verifyCanvas(c, compiled);
        seen.addAll(c.allowedActions());
    }

    @Test
    void applyActionPanZoomSectorProjectionTrackingAndClearing() {
        WayfinderMenu menu = new WayfinderMenu();
        WayfinderMenu.Snapshot snap = snapshot(true);
        WayfinderMenu.Session s = new WayfinderMenu.Session();
        assertEquals(2, s.zoom);
        assertEquals(WayfinderMenu.TrackMode.NONE, s.trackMode);

        // Panning / centering
        assertEquals(WayfinderMenu.ActionResult.PANNED, menu.applyAction(s, "pan:n", snap));
        assertEquals(-WayfinderMenu.PAN_STEP, s.panZ);
        assertEquals(0, s.panX);
        menu.applyAction(s, "pan:s", snap);
        assertEquals(0, s.panZ);
        menu.applyAction(s, "pan:e", snap);
        assertEquals(WayfinderMenu.PAN_STEP, s.panX);
        menu.applyAction(s, "pan:w", snap);
        assertEquals(0, s.panX);
        s.panX = 42;
        s.panZ = -17;
        assertEquals(WayfinderMenu.ActionResult.CENTERED, menu.applyAction(s, "pan:center", snap));
        assertEquals(0, s.panX);
        assertEquals(0, s.panZ);

        // Zooming (only 1/2/4 valid)
        assertEquals(WayfinderMenu.ActionResult.ZOOMED, menu.applyAction(s, "zoom:1", snap));
        assertEquals(1, s.zoom);
        menu.applyAction(s, "zoom:4", snap);
        assertEquals(4, s.zoom);
        menu.applyAction(s, "zoom:2", snap);
        assertEquals(2, s.zoom);
        assertEquals(WayfinderMenu.ActionResult.NONE, menu.applyAction(s, "zoom:3", snap));
        assertEquals(2, s.zoom);

        // Every sector maps to the projected world coordinate and pins/tracks it.
        s.panX = 0;
        s.panZ = 0;
        Set<Long> pins = new HashSet<>();
        for (int r = 0; r < WayfinderMenu.SECTOR_ROWS; r++) {
            for (int c = 0; c < WayfinderMenu.SECTOR_COLS; c++) {
                s.trackMode = WayfinderMenu.TrackMode.NONE;
                WayfinderMenu.ActionResult res = menu.applyAction(s, "sector:" + c + ":" + r, snap);
                assertEquals(WayfinderMenu.ActionResult.PINNED, res);
                assertEquals(WayfinderMenu.TrackMode.PIN, s.trackMode);
                assertEquals(WayfinderMenu.sectorToWorldX(c, snap.playerX(), s.zoom), s.pinX);
                assertEquals(WayfinderMenu.sectorToWorldZ(r, snap.playerZ(), s.zoom), s.pinZ);
                assertArrayEquals(new int[]{s.pinX, s.pinZ}, WayfinderMenu.targetWorld(s, snap));
                pins.add((((long) s.pinX) << 32) ^ (s.pinZ & 0xFFFFFFFFL));
            }
        }
        assertEquals(15, pins.size(), "All 15 map sectors must project to distinct world coordinates");

        // Center sector with pan offset tracks the panned map center.
        s.zoom = 2;
        s.panX = 16;
        s.panZ = -8;
        menu.applyAction(s, "sector:2:1", snap);
        assertEquals(snap.playerX() + 16, s.pinX);
        assertEquals(snap.playerZ() - 8, s.pinZ);

        // Sector hitboxes actually project like the map projection helper.
        s.zoom = 2;
        s.panX = 0;
        s.panZ = 0;
        menu.applyAction(s, "sector:3:2", snap);
        int px = WayfinderMenu.MAP_X + (3 * WayfinderMenu.SECTOR_W) + WayfinderMenu.SECTOR_W / 2;
        int py = WayfinderMenu.MAP_Y + (2 * WayfinderMenu.SECTOR_H) + WayfinderMenu.SECTOR_H / 2;
        assertTrue(Math.abs(WayfinderMenu.mapToWorldX(px, snap.playerX(), 2) - s.pinX) <= 1);
        assertTrue(Math.abs(WayfinderMenu.mapToWorldZ(py, snap.playerZ(), 2) - s.pinZ) <= 1);

        // Tracking nearby player slots uses closest-first sorting contract.
        WayfinderMenu.NearbyEntry closest = WayfinderMenu.sortedNearby(snap).get(0);
        assertEquals(WayfinderMenu.ActionResult.TRACKED, menu.applyAction(s, "track:slot:0", snap));
        assertEquals(WayfinderMenu.TrackMode.PLAYER, s.trackMode);
        assertEquals(closest.uuid(), s.trackedPlayerId);
        assertEquals(WayfinderMenu.ActionResult.NONE, menu.applyAction(s, "track:slot:999", snap));
        assertEquals(WayfinderMenu.ActionResult.NONE, menu.applyAction(s, "track:slot:-1", snap));
        assertEquals(WayfinderMenu.ActionResult.NONE, menu.applyAction(s, "track:slot:abc", snap));

        // Spawn / personal / clear
        assertEquals(WayfinderMenu.ActionResult.TRACKED, menu.applyAction(s, "track:spawn", snap));
        assertEquals(WayfinderMenu.TrackMode.SPAWN, s.trackMode);
        assertArrayEquals(new int[]{snap.spawnX(), snap.spawnZ()}, WayfinderMenu.targetWorld(s, snap));
        assertEquals(WayfinderMenu.ActionResult.TRACKED, menu.applyAction(s, "track:personal", snap));
        assertEquals(WayfinderMenu.TrackMode.PERSONAL, s.trackMode);
        assertEquals(WayfinderMenu.ActionResult.CLEARED, menu.applyAction(s, "track:clear", snap));
        assertEquals(WayfinderMenu.TrackMode.NONE, s.trackMode);
        assertNull(s.trackedPlayerId);
        assertNull(s.pinX);
        assertNull(s.pinZ);
        assertNull(WayfinderMenu.targetWorld(s, snap));

        // Waypoint actions update feedback and untrack a cleared personal waypoint.
        menu.applyAction(s, "track:personal", snap);
        assertEquals(WayfinderMenu.ActionResult.WAYPOINT_SET, menu.applyAction(s, "waypoint:set", snap));
        assertTrue(s.feedback.contains("SAVED"));
        assertEquals(WayfinderMenu.ActionResult.WAYPOINT_CLEARED, menu.applyAction(s, "waypoint:clear", snap));
        assertTrue(s.feedback.contains("CLEARED"));
        assertEquals(WayfinderMenu.TrackMode.NONE, s.trackMode);
        assertEquals(WayfinderMenu.ActionResult.NONE, menu.applyAction(s, "bogus", snap));
        assertEquals(WayfinderMenu.ActionResult.NONE, menu.applyAction(null, "pan:n", snap));
    }

    @Test
    void terrainSamplerSlopeDirectionUnloadedSentinelCacheHitsAndBounds() throws Exception {
        // Slope shading +14% / -14% and level passthrough.
        assertEquals(0x808080, TerrainSampler.shadeBySlope(0x808080, 64, 64));
        assertEquals(0x929292, TerrainSampler.shadeBySlope(0x808080, 65, 64));
        assertEquals(0x6E6E6E, TerrainSampler.shadeBySlope(0x808080, 63, 64));
        assertEquals(0xFFFFFF, TerrainSampler.shadeBySlope(0xFFFFFF, 90, 80));
        assertEquals(0x000000, TerrainSampler.shadeBySlope(0x000000, 50, 60));
        assertEquals(0x00FF00, TerrainSampler.shadeBySlope(0x00FF00, 10, 10));
        assertNotEquals(TerrainSampler.shadeBySlope(0x336699, 70, 69), 0x336699);
        assertNotEquals(TerrainSampler.shadeBySlope(0x336699, 70, 71), 0x336699);

        // Pure grid sampling: projection, north-neighbour slope, and unloaded sentinel.
        Map<Long, TerrainSampler.Column> columns = new HashMap<>();
        putColumn(columns, 0, 0, 0x4488CC, 80);
        putColumn(columns, 0, -1, 0x4488CC, 70);   // north of (0,0) is lower -> brighten
        putColumn(columns, 1, 0, 0x224466, 60);
        putColumn(columns, -1, 0, 0x224466, 50);
        putColumn(columns, -1, -1, 0x224466, 55);
        TerrainSampler.ColumnSource src = (wx, wz) -> columns.getOrDefault(key(wx, wz), TerrainSampler.Column.UNLOADED);
        int[] grid = TerrainSampler.sampleGrid(src, 0, 0, 3, 2, 1);
        assertEquals(6, grid.length);
        // Grid covers x=-1..1, z=-1..0.
        assertEquals(0x224466, grid[0]);
        assertEquals(0x4488CC, grid[1]);
        assertEquals(TerrainSampler.VOID_RGB, grid[2]);
        assertEquals(TerrainSampler.shadeBySlope(0x224466, 50, 55), grid[3]);
        assertEquals(TerrainSampler.shadeBySlope(0x4488CC, 80, 70), grid[4]);
        assertEquals(0x224466, grid[5]);
        int[] zero = TerrainSampler.sampleGrid(src, 0, 0, 0, 4, 2);
        assertEquals(0, zero.length);
        int[] nullSource = TerrainSampler.sampleGrid(null, 0, 0, 2, 2, 2);
        assertTrue(Arrays.stream(nullSource).allMatch(v -> v == TerrainSampler.VOID_RGB));

        // Live world sampler: unloaded chunks never read blocks and return void.
        AtomicInteger blockReads = new AtomicInteger();
        Set<Long> loadedChunks = new HashSet<>();
        World world = fakeWorld(blockReads, loadedChunks);
        TerrainSampler sampler = new TerrainSampler(16, 3000L);
        assertEquals(TerrainSampler.Column.UNLOADED, sampler.worldColumn(world, 50, 50));
        assertEquals(0, blockReads.get(), "Unloaded chunk must NEVER call getHighestBlockAt");
        assertTrue(Arrays.stream(sampler.sampleWorld(world, 500, 500, 5, 4, 2))
            .allMatch(v -> v == TerrainSampler.VOID_RGB));
        assertEquals(0, blockReads.get(), "Unloaded terrain grid must never load blocks");

        // Loaded chunk returns map colour and cached columns avoid repeated block reads.
        loadedChunks.add(chunkKey(0, 0));
        TerrainSampler.Column loaded = sampler.worldColumn(world, 3, 4);
        assertTrue(loaded.loaded());
        assertEquals(Color.fromRGB(0x33, 0x66, 0x99).asRGB() & 0xFFFFFF, loaded.rgb());
        int afterFirst = blockReads.get();
        assertTrue(afterFirst >= 1);
        TerrainSampler.Column cached = sampler.worldColumn(world, 3, 4);
        assertEquals(loaded, cached);
        assertEquals(afterFirst, blockReads.get(), "Second read within TTL must hit the cache");
        int[] worldGrid = sampler.sampleWorld(world, 4, 4, 2, 2, 1);
        assertEquals(4, worldGrid.length);
        assertTrue(Arrays.stream(worldGrid).allMatch(v -> v != TerrainSampler.VOID_RGB));

        // Bounded cache: cleared when full.
        TerrainSampler bounded = new TerrainSampler(2, 3000L);
        bounded.worldColumn(world, 0, 0);
        bounded.worldColumn(world, 1, 0);
        assertEquals(2, bounded.cacheSize());
        bounded.worldColumn(world, 2, 0);
        assertTrue(bounded.cacheSize() <= 2, "Cache must stay bounded");
        assertEquals(1, bounded.cacheSize());

        // TTL expiry forces a fresh read.
        AtomicInteger expiryReads = new AtomicInteger();
        Set<Long> expiryChunks = new HashSet<>();
        expiryChunks.add(chunkKey(0, 0));
        World expiryWorld = fakeWorld(expiryReads, expiryChunks);
        TerrainSampler shortTtl = new TerrainSampler(8, 1L);
        shortTtl.worldColumn(expiryWorld, 1, 1);
        int firstReads = expiryReads.get();
        Thread.sleep(10L);
        shortTtl.worldColumn(expiryWorld, 1, 1);
        assertTrue(expiryReads.get() > firstReads, "Expired cache entries must re-read the world");
        assertDoesNotThrow(() -> shortTtl.worldColumn(null, 0, 0));
        assertEquals(TerrainSampler.Column.UNLOADED, shortTtl.worldColumn(null, 0, 0));
    }

    private static void putColumn(Map<Long, TerrainSampler.Column> map, int x, int z, int rgb, int height) {
        map.put(key(x, z), new TerrainSampler.Column(rgb, height, true));
    }

    private static long key(int x, int z) {
        return (((long) x) << 32) ^ (z & 0xFFFFFFFFL);
    }

    private static long chunkKey(int cx, int cz) {
        return (((long) cx) << 32) ^ (cz & 0xFFFFFFFFL);
    }

    private static World fakeWorld(AtomicInteger reads, Set<Long> loadedChunks) {
        UUID worldId = UUID.nameUUIDFromBytes("wayfinder-test-world".getBytes(StandardCharsets.UTF_8));
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class}, (proxy, method, args) -> {
            return switch (method.getName()) {
                case "isChunkLoaded" -> {
                    if (args != null && args.length == 2 && args[0] instanceof Integer cx && args[1] instanceof Integer cz) {
                        yield loadedChunks.contains(chunkKey(cx, cz));
                    }
                    yield false;
                }
                case "getHighestBlockAt" -> {
                    int wx = (Integer) args[0];
                    int wz = (Integer) args[1];
                    reads.incrementAndGet();
                    int height = 64 + Math.floorMod(wx * 3 + wz, 12);
                    BlockData data = (BlockData) Proxy.newProxyInstance(BlockData.class.getClassLoader(), new Class<?>[]{BlockData.class},
                        (dp, dm, da) -> "getMapColor".equals(dm.getName()) ? Color.fromRGB(0x33, 0x66, 0x99) : defaultValue(dm.getReturnType()));
                    yield (Block) Proxy.newProxyInstance(Block.class.getClassLoader(), new Class<?>[]{Block.class},
                        (bp, bm, ba) -> switch (bm.getName()) {
                            case "getY" -> height;
                            case "getBlockData" -> data;
                            default -> defaultValue(bm.getReturnType());
                        });
                }
                case "getUID" -> { yield worldId; }
                case "getName" -> { yield "world"; }
                default -> defaultValue(method.getReturnType());
            };
        });
    }

    @Test
    void compassDistanceAndClockFormattingAcrossYawRange() {
        Set<String> valid = Set.of("N", "NE", "E", "SE", "S", "SW", "W", "NW");
        assertEquals("S", WayfinderMenu.formatCompass(0f));
        assertEquals("SW", WayfinderMenu.formatCompass(45f));
        assertEquals("W", WayfinderMenu.formatCompass(90f));
        assertEquals("NW", WayfinderMenu.formatCompass(135f));
        assertEquals("N", WayfinderMenu.formatCompass(180f));
        assertEquals("NE", WayfinderMenu.formatCompass(225f));
        assertEquals("E", WayfinderMenu.formatCompass(270f));
        assertEquals("SE", WayfinderMenu.formatCompass(315f));
        assertEquals("E", WayfinderMenu.formatCompass(-90f));
        assertEquals("N", WayfinderMenu.formatCompass(-180f));
        assertEquals(WayfinderMenu.formatCompass(0f), WayfinderMenu.formatCompass(360f));
        assertEquals(WayfinderMenu.formatCompass(45f), WayfinderMenu.formatCompass(405f));

        // Every integer yaw in 0..360 maps to a valid compass label and transitions smoothly.
        int changes = 0;
        String prev = WayfinderMenu.formatCompass(0f);
        for (int yaw = 0; yaw <= 360; yaw++) {
            String label = WayfinderMenu.formatCompass(yaw);
            assertTrue(valid.contains(label), "Invalid compass label at yaw " + yaw + ": " + label);
            if (!label.equals(prev)) changes++;
            prev = label;
        }
        assertEquals(8, changes, "8 cardinal/intercardinal transitions over 360 degrees");

        assertEquals("N", WayfinderMenu.bearingFor(0, -10));
        assertEquals("E", WayfinderMenu.bearingFor(10, 0));
        assertEquals("S", WayfinderMenu.bearingFor(0, 10));
        assertEquals("W", WayfinderMenu.bearingFor(-10, 0));
        assertEquals("ico_arrow_n", WayfinderMenu.arrowSpriteForYaw(180f));
        assertEquals("ico_arrow_s", WayfinderMenu.arrowSpriteForYaw(0f));
        assertEquals("ico_arrow_e", WayfinderMenu.arrowSpriteForYaw(-90f));
        assertEquals("ico_arrow_w", WayfinderMenu.arrowSpriteForYaw(90f));
        assertEquals("ico_arrow_ne", WayfinderMenu.arrowSpriteForBearing("NE", 0, 0));
        assertEquals("ico_arrow_sw", WayfinderMenu.arrowSpriteForBearing("sw", 0, 0));

        assertEquals("0 M", WayfinderMenu.formatDistance(0));
        assertEquals("142 M", WayfinderMenu.formatDistance(142.4));
        assertEquals("142 M", WayfinderMenu.formatDistance(-142.4));
        assertEquals("999 M", WayfinderMenu.formatDistance(999));
        assertEquals("1.0 KM", WayfinderMenu.formatDistance(1000));
        assertEquals("1.4 KM", WayfinderMenu.formatDistance(1425));
        assertEquals("0 M", WayfinderMenu.formatDistance(Double.NaN));

        assertEquals("06:00", WayfinderMenu.formatClock(0));
        assertEquals("12:00", WayfinderMenu.formatClock(6000));
        assertEquals("18:00", WayfinderMenu.formatClock(12000));
        assertEquals("00:00", WayfinderMenu.formatClock(18000));
        assertEquals("06:00", WayfinderMenu.formatClock(24000));
        assertEquals("06:00", WayfinderMenu.formatClock(-24000));
        assertEquals("07:00", WayfinderMenu.formatClock(1000));
        assertEquals("06:01", WayfinderMenu.formatClock(17));
    }

    @Test
    void waypointSanitizationAndNativeFallbackSmoke() {
        assertEquals("My Base", WaypointStore.sanitizeName("  My Base  "));
        assertEquals("WAYPOINT", WaypointStore.sanitizeName(null));
        assertEquals("WAYPOINT", WaypointStore.sanitizeName("   \n\t "));
        String longName = WaypointStore.sanitizeName("ABCDEFGHIJKLMNOPQRSTUVWXYZ012345");
        assertTrue(longName.length() <= WaypointStore.MAX_NAME_LENGTH);
        assertEquals("A\u2219B-C", WaypointStore.sanitizeName("A\u00b7B\u2014C"));
        assertEquals(WaypointStore.sanitizeName("TEST"), WaypointStore.sanitizeName("TEST\n"));
    }

    private static WayfinderMenu.Snapshot snapshot(boolean withPlayers) {
        int[] tiles = new int[WayfinderMenu.MAP_COLS * WayfinderMenu.MAP_ROWS];
        for (int i = 0; i < tiles.length; i++) {
            tiles[i] = ((i * 37) & 0x7F) << 16 | ((i * 17) & 0xFF) << 8 | ((i * 11) & 0x3F);
        }
        WaypointStore.Waypoint personal = new WaypointStore.Waypoint("world", 25, 64, -40, "BASE CAMP");
        List<WayfinderMenu.NearbyEntry> nearby = new ArrayList<>();
        if (withPlayers) {
            String[] names = {"Aria", "Bram", "Cora", "Dax", "Elin", "Finn", "Gale", "Hana", "Ivo", "Juno"};
            String[] bearings = {"N", "NE", "E", "SE", "S", "SW", "W", "NW", "N", "E"};
            for (int i = 0; i < 10; i++) {
                double dist = i == 9 ? 1425.0 : 42.0 + i * 133.0;
                double angle = Math.toRadians(i * 36.0);
                int x = 10 + (int) Math.round(Math.cos(angle) * dist);
                int z = -20 + (int) Math.round(Math.sin(angle) * dist);
                nearby.add(new WayfinderMenu.NearbyEntry(UUID.nameUUIDFromBytes(("p" + i).getBytes(StandardCharsets.UTF_8)),
                    names[i], x, z, dist, bearings[i]));
            }
            // Intentionally unsorted: sorting contract is closest-first by distance.
            Collections.reverse(nearby);
        }
        return new WayfinderMenu.Snapshot("WAYFINDER", "world", 10, 64, -20, 135f, "PLAINS",
            12, 11, 42, 6000L, 0, 0, personal, withPlayers ? List.copyOf(nearby) : List.of(), tiles);
    }

    private static Map<String, byte[]> unzip(byte[] zipBytes) throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null; ) files.put(e.getName(), zis.readAllBytes());
        }
        return files;
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == byte.class) return (byte) 716;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 123L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        if (type == char.class) return (char) 0;
        return null;
    }

    /** Full Minecraft font-engine JSON simulator verifying glyph existence, ascent<=height, zero spaces, and cursor conservation. */
    static final class FontSimulator {
        private final Map<String, Map<Character, Integer>> fontAdvances;

        private FontSimulator(Map<String, Map<Character, Integer>> fontAdvances) {
            this.fontAdvances = fontAdvances;
        }

        static FontSimulator fromPackZip(byte[] zipBytes) throws Exception {
            Map<String, byte[]> files = unzip(zipBytes);
            Map<String, BufferedImage> textures = new HashMap<>();
            for (var e : files.entrySet()) {
                if (e.getKey().startsWith("assets/dialogapi/textures/") && e.getKey().endsWith(".png")) {
                    String texRef = "dialogapi:" + e.getKey().substring("assets/dialogapi/textures/".length());
                    textures.put(texRef, ImageIO.read(new ByteArrayInputStream(e.getValue())));
                }
            }
            Map<String, Map<Character, Integer>> fonts = new HashMap<>();
            for (var e : files.entrySet()) {
                if (!e.getKey().startsWith("assets/dialogapi/font/") || !e.getKey().endsWith(".json")) continue;
                String fontKey = "dialogapi:" + e.getKey().substring("assets/dialogapi/font/".length(), e.getKey().length() - 5);
                Map<Character, Integer> adv = new HashMap<>();
                JsonArray providers = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("providers");
                for (JsonElement pe : providers) {
                    JsonObject p = pe.getAsJsonObject();
                    String type = p.get("type").getAsString();
                    if ("space".equals(type)) {
                        for (var ae : p.getAsJsonObject("advances").entrySet()) {
                            adv.putIfAbsent(ae.getKey().charAt(0), ae.getValue().getAsInt());
                        }
                    } else if ("bitmap".equals(type)) {
                        int height = p.has("height") ? p.get("height").getAsInt() : 8;
                        int ascent = p.get("ascent").getAsInt();
                        assertTrue(ascent <= height, "Mojang crash: ascent " + ascent + " > height " + height + " in " + fontKey);
                        String file = p.get("file").getAsString();
                        JsonArray rows = p.getAsJsonArray("chars");
                        if ("minecraft:font/ascii.png".equals(file)) {
                            for (JsonElement re : rows) {
                                String row = re.getAsString();
                                for (int i = 0; i < row.length(); i++) {
                                    char ch = row.charAt(i);
                                    if (ch != 0) adv.putIfAbsent(ch, DialogFonts.charWidth(ch, false));
                                }
                            }
                        } else {
                            BufferedImage sheet = textures.get(file);
                            assertNotNull(sheet, "Missing bitmap texture " + file + " referenced by " + fontKey);
                            int numRows = rows.size();
                            int numCols = rows.get(0).getAsString().length();
                            assertEquals(0, sheet.getWidth() % numCols,
                                "Bitmap width must divide evenly by chars cols in " + fontKey + " (" + file + ")");
                            assertEquals(0, sheet.getHeight() % numRows,
                                "Bitmap height must divide evenly by chars rows in " + fontKey + " (" + file + ")");
                            int cellW = sheet.getWidth() / numCols, cellH = sheet.getHeight() / numRows;
                            assertTrue(cellW <= SpriteAtlas.MAX_GLYPH_CELL && cellH <= SpriteAtlas.MAX_GLYPH_CELL,
                                "Bitmap glyph cell exceeds Mojang/Nexo 256x256 limit in " + fontKey + " (" + file + "): " + cellW + "x" + cellH);
                            for (int r = 0; r < numRows; r++) {
                                String row = rows.get(r).getAsString();
                                for (int c = 0; c < row.length(); c++) {
                                    char ch = row.charAt(c);
                                    if (ch == 0) continue;
                                    BufferedImage cell = sheet.getSubimage(c * cellW, r * cellH, cellW, cellH);
                                    adv.putIfAbsent(ch, SpriteAtlas.computeAdvance(cell));
                                }
                            }
                        }
                    }
                }
                fonts.put(fontKey, adv);
            }
            return new FontSimulator(fonts);
        }

        void verifyCanvas(PixelCanvas canvas, Component compiled) {
            String plain = PlainTextComponentSerializer.plainText().serialize(compiled);
            assertFalse(plain.contains(" "), "Compiled plain_message must contain zero breakable ASCII spaces");
            assertFalse(plain.contains("\r") || plain.contains("\t"), "Compiled plain_message must contain zero \\r or \\t");

            int expectedLines = Math.max(0, (canvas.height() - 1) / DialogFonts.LINE_HEIGHT) + 1;
            List<Integer> lineCursors = new ArrayList<>();
            List<Boolean> lineNonEmpty = new ArrayList<>();
            lineCursors.add(0);
            lineNonEmpty.add(false);
            walk(compiled, null, false, lineCursors, lineNonEmpty);

            assertEquals(expectedLines, lineCursors.size(), "Line count mismatch");
            for (int i = 0; i < lineCursors.size(); i++) {
                if (lineNonEmpty.get(i)) {
                    assertEquals(canvas.width(), lineCursors.get(i),
                        "Cursor conservation violated on line " + i + ": expected " + canvas.width() + ", got " + lineCursors.get(i));
                }
            }
        }

        private void walk(Component comp, String inheritedFont, boolean inheritedBold, List<Integer> cursors, List<Boolean> nonEmpty) {
            String font = comp.style().font() != null ? comp.style().font().asString() : inheritedFont;
            boolean bold = comp.style().decoration(TextDecoration.BOLD) == TextDecoration.State.TRUE
                || (comp.style().decoration(TextDecoration.BOLD) == TextDecoration.State.NOT_SET && inheritedBold);
            if (comp instanceof TextComponent tc && !tc.content().isEmpty()) {
                String text = tc.content();
                for (int i = 0; i < text.length(); i++) {
                    char ch = text.charAt(i);
                    if (ch == '\n') {
                        cursors.add(0);
                        nonEmpty.add(false);
                        continue;
                    }
                    assertNotNull(font, "Text emitted with null font: " + text);
                    Map<Character, Integer> glyphs = fontAdvances.get(font);
                    assertNotNull(glyphs, "Referenced font not present in pack ZIP: " + font);
                    Integer adv = glyphs.get(ch);
                    assertNotNull(adv, String.format("Missing glyph (TOFU!) U+%04X ('%s') in font %s", (int) ch, ch, font));
                    int delta = adv + (bold && ch != ' ' && (ch < 0xE000 || ch > 0xE03F) ? 1 : 0);
                    int idx = cursors.size() - 1;
                    cursors.set(idx, cursors.get(idx) + delta);
                    nonEmpty.set(idx, true);
                }
            }
            for (Component child : comp.children()) walk(child, font, bold, cursors, nonEmpty);
        }
    }
}
