package dev.kowa.oathbound;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.oathbound.ui.OathboundAssets;
import dev.kowa.oathbound.ui.OathboundMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import team.unnamed.creative.ResourcePack;
import team.unnamed.creative.overlay.Overlay;
import team.unnamed.creative.serialize.minecraft.MinecraftResourcePackReader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Verification suite for all Oathbound {@code /class} live animation strips ({@code ob_anim_*},
 * {@code ob_btn_skilltree*}) and {@code /skilltree} UI panels, animated node frames, micro icons,
 * and 36 hand-crafted class skill icons ({@code st_*}).
 */
class OathboundAssetsPropertiesTest {

    private static ResourcePackBuilder.BuiltPack built;

    @BeforeAll
    static void buildUnifiedPack() {
        YamlMenu yaml = YamlMenu.load(new InputStreamReader(
            OathboundAssetsPropertiesTest.class.getResourceAsStream("/menus/oathbound.yml"), StandardCharsets.UTF_8), "oathbound");
        built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null,
            List.of(
                atlas -> OathboundMenu.registerAssets(new DialogEngine.AssetRegistrar(atlas, new HashMap<>())),
                yaml::contributeToAtlas
            ),
            Map.of()
        );
    }

    @Test
    void allClassAnimationsSkillTreePanelsFramesMicroIconsAnd36SkillIconsRegisteredAndBound() {
        SpriteAtlas atlas = built.atlas();

        // 1. Existing /class assets remain intact
        for (String legacy : List.of(
            "cards_row_idle", "card_active", "panel_left", "panel_right_overview", "panel_right_compare",
            "crest_builder", "crest_miner", "crest_farmer", "crest_armorer", "crest_trapper", "crest_normal",
            "perk_builder_active", "perk_miner_passive", "perk_farmer_smp", "perk_armorer_active", "perk_trapper_passive", "perk_normal_smp")) {
            assertNotNull(atlas.getOrNull(legacy), "Missing legacy Oathbound sprite: " + legacy);
        }

        // 2. Part A: /class live animation strips & Skill Tree header pill
        assertStrip(atlas, OathboundAssets.ANIM_CARD_ACTIVE, 104, 66, true, OathboundAssets.CLASS_CARD_Y);
        assertStrip(atlas, OathboundAssets.ANIM_CTA, 244, 24, true, OathboundAssets.CLASS_CTA_Y);
        assertStrip(atlas, OathboundAssets.ANIM_CREST_AURA, 24, 24, false, OathboundAssets.CLASS_CREST_CARD_Y, OathboundAssets.CLASS_CREST_DETAIL_Y);
        assertStrip(atlas, OathboundAssets.ANIM_SPARK, 8, 8, false, 9, 14, 198, 74, 326);
        assertStrip(atlas, OathboundAssets.ANIM_STRIPE, 8, 27, true, OathboundAssets.CLASS_STRIPE_Y);
        assertStandalone(atlas, OathboundAssets.BTN_SKILLTREE, 96, 18, OathboundAssets.CLASS_SKILLTREE_BTN_Y);
        assertStrip(atlas, OathboundAssets.ANIM_BTN_SKILLTREE, 96, 18, true, OathboundAssets.CLASS_SKILLTREE_BTN_Y);

        // 3. Part B: /skilltree panels & buttons
        assertStandalone(atlas, OathboundAssets.ST_HEADER, 664, 28, OathboundAssets.ST_HEADER_Y);
        assertStandalone(atlas, OathboundAssets.ST_BRANCH_BAR, 664, 32, OathboundAssets.ST_BRANCH_BAR_Y);
        assertStandalone(atlas, OathboundAssets.ST_BRANCH_ACTIVE, 212, 28, OathboundAssets.ST_BRANCH_BAY_Y);
        assertStandalone(atlas, OathboundAssets.ST_GRAPH_PANEL, 448, 252, OathboundAssets.ST_GRAPH_Y);
        assertStandalone(atlas, OathboundAssets.ST_INSPECTOR_PANEL, 208, 252, OathboundAssets.ST_INSPECTOR_Y);
        assertStandalone(atlas, OathboundAssets.ST_PILL_POINTS, 116, 18, OathboundAssets.ST_POINTS_Y);
        assertStandalone(atlas, OathboundAssets.ST_BTN_SM, 70, 18, OathboundAssets.ST_BTN_SM_Y);
        assertStandalone(atlas, OathboundAssets.ST_BTN_CTA_IDLE, 184, 24, OathboundAssets.ST_INSP_CTA_Y);
        assertStrip(atlas, OathboundAssets.ST_BTN_CTA_ANIM, 184, 24, true, OathboundAssets.ST_INSP_CTA_Y);

        // 4. Part B: 24x24 static & animated node/keystone frames
        for (String id : OathboundAssets.ST_STATIC_NODE_FRAMES) {
            SpriteAtlas.Sprite sp = atlas.getOrNull(id);
            assertNotNull(sp, "Missing node frame: " + id);
            assertFalse(sp.standalone());
            assertEquals(24, sp.width());
            assertEquals(24, sp.height());
            assertTrue(atlas.isBoundAtY(sp, OathboundAssets.ST_ICON_Y_MIN));
            assertTrue(atlas.isBoundAtY(sp, OathboundAssets.ST_ICON_Y_MAX));
        }
        for (String prefix : List.of(
            OathboundAssets.ST_NODE_AVAIL_ANIM,
            OathboundAssets.ST_NODE_UNLOCKED_ANIM,
            OathboundAssets.ST_NODE_SELECTED_ANIM,
            OathboundAssets.ST_KEYSTONE_AVAIL_ANIM,
            OathboundAssets.ST_KEYSTONE_UNLOCKED_ANIM)) {
            assertStrip(atlas, prefix, 24, 24, false, 74, 132, 207, 282, 326);
        }

        // 5. Part B: 8x8 micro UI icons & animated connector pulse bead
        assertEquals(11, OathboundAssets.ST_MICRO_ICONS.size());
        for (String id : OathboundAssets.ST_MICRO_ICONS) {
            SpriteAtlas.Sprite sp = atlas.getOrNull(id);
            assertNotNull(sp, "Missing micro icon: " + id);
            assertFalse(sp.standalone());
            assertEquals(8, sp.width());
            assertEquals(8, sp.height());
            assertTrue(atlas.isBoundAtY(sp, 9));
            assertTrue(atlas.isBoundAtY(sp, 14));
            assertTrue(atlas.isBoundAtY(sp, 207));
        }
        assertStrip(atlas, OathboundAssets.ST_LINK_ACTIVE_ANIM, 8, 8, false, 74, 150, 207, 326);

        // 6. Part B: ALL 36 16x16 class skill icons (6 per class)
        assertEquals(36, OathboundAssets.ALL_SKILL_ICONS.size());
        for (String cls : List.of("builder", "miner", "farmer", "armorer", "trapper", "normal")) {
            List<String> clsIcons = OathboundAssets.skillIconsForClass(cls);
            assertEquals(6, clsIcons.size(), "Class must expose 6 skill icons: " + cls);
            for (String id : clsIcons) {
                SpriteAtlas.Sprite sp = atlas.getOrNull(id);
                assertNotNull(sp, "Missing skill icon: " + id);
                assertFalse(sp.standalone());
                assertEquals(16, sp.width());
                assertEquals(16, sp.height());
                assertTrue(sp.codepoint() >= 0xE100 && sp.codepoint() <= 0xF8FF);
                assertTrue(atlas.isBoundAtY(sp, 44), id + " must be bound in branch bar at y=44");
                assertTrue(atlas.isBoundAtY(sp, 74), id + " must be bound at graph min y=74");
                assertTrue(atlas.isBoundAtY(sp, 326), id + " must be bound at graph max y=326");
            }
        }

        // 7. Required iconYs & full iconYRange(74, 326) coverage
        SpriteAtlas.Sprite spark = atlas.get(OathboundAssets.frame(OathboundAssets.ANIM_SPARK, 0));
        for (int y : new int[]{6, 9, 10, 14, 44, 45, 48, 130, 198, 245, 292, 244, 260, 290}) {
            assertTrue(atlas.isBoundAtY(spark, y), "Icon must be bound at y=" + y);
        }
        for (int y = 74; y <= 326; y++) {
            assertTrue(atlas.isBoundAtY(spark, y), "Icon must be bound across graph range at y=" + y);
        }
    }

    @Test
    void everyPackPngObeysMojangAndNexo256CellLimitPassesNexoReaderAndAdvanceParity() throws Exception {
        Map<String, byte[]> files = unzip(built.zipBytes());
        Map<String, BufferedImage> textures = new LinkedHashMap<>();

        // 1. Every PNG in the pack must decode cleanly and satisfy height <= 256
        for (var e : files.entrySet()) {
            if (!e.getKey().endsWith(".png")) continue;
            BufferedImage img = ImageIO.read(new ByteArrayInputStream(e.getValue()));
            assertNotNull(img, "Corrupt PNG in pack: " + e.getKey());
            assertTrue(img.getHeight() <= SpriteAtlas.MAX_GLYPH_CELL,
                "PNG height exceeds 256px Mojang/Nexo limit: " + e.getKey() + " (" + img.getWidth() + "x" + img.getHeight() + ")");
            if (e.getKey().startsWith("assets/dialogapi/textures/")) {
                textures.put("dialogapi:" + e.getKey().substring("assets/dialogapi/textures/".length()), img);
            }
        }

        // 2. Every bitmap font provider cell must satisfy width % cols == 0, cellW <= 256, cellH <= 256, sheet.height <= 256, ascent <= height
        int bitmapProvidersChecked = 0;
        for (var e : files.entrySet()) {
            if (!e.getKey().startsWith("assets/dialogapi/font/") || !e.getKey().endsWith(".json")) continue;
            JsonArray providers = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonArray("providers");
            for (JsonElement pe : providers) {
                JsonObject p = pe.getAsJsonObject();
                if (!"bitmap".equals(p.get("type").getAsString())) continue;
                int height = p.has("height") ? p.get("height").getAsInt() : 8;
                int ascent = p.get("ascent").getAsInt();
                assertTrue(ascent <= height, "ascent > height in " + e.getKey() + ": " + ascent + " > " + height);
                String file = p.get("file").getAsString();
                if ("minecraft:font/ascii.png".equals(file)) continue;
                BufferedImage sheet = textures.get(file);
                assertNotNull(sheet, "Missing texture " + file + " referenced by " + e.getKey());
                JsonArray rows = p.getAsJsonArray("chars");
                int numRows = rows.size();
                int numCols = rows.get(0).getAsString().length();
                assertEquals(0, sheet.getWidth() % numCols,
                    "Bitmap width must divide evenly by cols for " + file + " (" + sheet.getWidth() + " % " + numCols + ")");
                assertEquals(0, sheet.getHeight() % numRows,
                    "Bitmap height must divide evenly by rows for " + file + " (" + sheet.getHeight() + " % " + numRows + ")");
                int cellW = sheet.getWidth() / numCols;
                int cellH = sheet.getHeight() / numRows;
                assertTrue(cellW <= SpriteAtlas.MAX_GLYPH_CELL,
                    "Bitmap glyph cellW > 256 for " + file + ": " + cellW);
                assertTrue(cellH <= SpriteAtlas.MAX_GLYPH_CELL,
                    "Bitmap glyph cellH > 256 for " + file + ": " + cellH);
                assertTrue(sheet.getHeight() <= SpriteAtlas.MAX_GLYPH_CELL,
                    "Bitmap sheet height > 256 for " + file + ": " + sheet.getHeight());
                bitmapProvidersChecked++;
            }
        }
        assertTrue(bitmapProvidersChecked > 250, "Expected extensive bitmap font providers checked, got " + bitmapProvidersChecked);

        // 3. Exact computeAdvance(decoded) == sp.advance() parity for EVERY sprite in the atlas
        for (SpriteAtlas.Sprite sp : built.atlas().allSprites().values()) {
            BufferedImage decoded = sp.standalone() ? ImageIO.read(new ByteArrayInputStream(sp.png())) : sp.image();
            assertNotNull(decoded, "Null image for sprite " + sp.id());
            assertEquals(SpriteAtlas.computeAdvance(decoded), sp.advance(),
                "Exact computeAdvance mismatch for sprite " + sp.id());
        }

        // 4. Nexo MinecraftResourcePackReader parses the unified pack cleanly with 0 errors
        Path tmpZip = Files.createTempFile("oathbound-assets-nexo-", ".zip");
        try {
            Files.write(tmpZip, built.zipBytes());
            ResourcePack parsed = MinecraftResourcePackReader.minecraft().readFromZipFile(tmpZip);
            assertNotNull(parsed.packMeta());
            assertEquals(75, parsed.packMeta().formats().min().major());
            assertEquals(104, parsed.packMeta().formats().max().major());
            assertEquals(2, parsed.overlays().size());
            assertTrue(parsed.unknownFiles().isEmpty(), "Pack must have zero root unknown files");
            for (Overlay ov : parsed.overlays()) assertEquals(4, ov.unknownFiles().size());
        } finally {
            Files.deleteIfExists(tmpZip);
        }
    }

    @Test
    void animatedClassOverlaysAndFullSkillTreeCanvasConserveCursorAcrossAllFrames() throws Exception {
        SpriteAtlas atlas = built.atlas();
        Map<String, Map<Character, Integer>> fontAdvances = loadFontAdvances(built.zipBytes());

        for (int f = 0; f < OathboundAssets.ANIM_FRAMES; f++) {
            // 1. Compose animated /class overlay test frame
            PixelCanvas classCanvas = new PixelCanvas(atlas, OathboundAssets.CANVAS_WIDTH, OathboundAssets.CANVAS_HEIGHT);
            classCanvas.drawSprite(OathboundAssets.BTN_SKILLTREE, OathboundAssets.CLASS_SKILLTREE_BTN_X, OathboundAssets.CLASS_SKILLTREE_BTN_Y, 0xFFFFFF);
            classCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_BTN_SKILLTREE, f), OathboundAssets.CLASS_SKILLTREE_BTN_X, OathboundAssets.CLASS_SKILLTREE_BTN_Y, OathboundAssets.ACCENT_MINER);
            classCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_SPARK, f), 10, 9, OathboundAssets.ACCENT_MINER);
            classCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_CARD_ACTIVE, f), 120, OathboundAssets.CLASS_CARD_Y, OathboundAssets.ACCENT_MINER);
            classCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_CREST_AURA, f), 160, OathboundAssets.CLASS_CREST_CARD_Y, OathboundAssets.ACCENT_MINER);
            classCanvas.drawSprite("crest_miner", 160, OathboundAssets.CLASS_CREST_CARD_Y, 0xFFFFFF);
            classCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_CREST_AURA, f), OathboundAssets.CLASS_CREST_DETAIL_X, OathboundAssets.CLASS_CREST_DETAIL_Y, OathboundAssets.ACCENT_MINER);
            classCanvas.drawSprite("crest_miner", OathboundAssets.CLASS_CREST_DETAIL_X, OathboundAssets.CLASS_CREST_DETAIL_Y, 0xFFFFFF);
            classCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_STRIPE, f), OathboundAssets.CLASS_STRIPE_X, OathboundAssets.CLASS_STRIPE_Y, OathboundAssets.ACCENT_MINER);
            classCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ANIM_CTA, f), OathboundAssets.CLASS_CTA_X, OathboundAssets.CLASS_CTA_Y, OathboundAssets.ACCENT_MINER);
            verifyCanvas(classCanvas, classCanvas.compile(), fontAdvances);

            // 2. Compose full 680x340 /skilltree constellation canvas using all panels, frames, beads & icons
            PixelCanvas stCanvas = new PixelCanvas(atlas, OathboundAssets.CANVAS_WIDTH, OathboundAssets.CANVAS_HEIGHT);
            stCanvas.drawSprite(OathboundAssets.ST_HEADER, OathboundAssets.ST_HEADER_X, OathboundAssets.ST_HEADER_Y, 0xFFFFFF);
            stCanvas.drawSprite("crest_miner", OathboundAssets.ST_HEADER_CREST_X, OathboundAssets.ST_HEADER_CREST_Y, 0xFFFFFF);
            stCanvas.drawSprite(OathboundAssets.ST_PILL_POINTS, OathboundAssets.ST_POINTS_X, OathboundAssets.ST_POINTS_Y, 0xFFFFFF);
            stCanvas.drawSprite(OathboundAssets.ST_ICO_STAR, OathboundAssets.ST_POINTS_X + 6, 14, OathboundAssets.ACCENT_BUILDER);
            stCanvas.drawSprite(OathboundAssets.ST_BTN_SM, OathboundAssets.ST_BTN_CLASS_X, OathboundAssets.ST_BTN_SM_Y, 0xFFFFFF);
            stCanvas.drawSprite(OathboundAssets.ST_BTN_SM, OathboundAssets.ST_BTN_RESPEC_X, OathboundAssets.ST_BTN_SM_Y, 0xFFFFFF);
            stCanvas.drawSprite(OathboundAssets.ST_ICO_RESPEC, OathboundAssets.ST_BTN_RESPEC_X + 6, 14, OathboundAssets.RGB_NEGATIVE);

            stCanvas.drawSprite(OathboundAssets.ST_BRANCH_BAR, OathboundAssets.ST_BRANCH_BAR_X, OathboundAssets.ST_BRANCH_BAR_Y, 0xFFFFFF);
            stCanvas.drawSprite(OathboundAssets.ST_BRANCH_ACTIVE, OathboundAssets.branchBayX(0), OathboundAssets.ST_BRANCH_BAY_Y, OathboundAssets.ACCENT_MINER);
            stCanvas.drawSprite(OathboundAssets.ST_ICO_M_VEIN, OathboundAssets.branchBayX(0) + OathboundAssets.ST_BRANCH_ICON_OFFSET_X, 44, 0xFFFFFF);

            stCanvas.drawSprite(OathboundAssets.ST_GRAPH_PANEL, OathboundAssets.ST_GRAPH_X, OathboundAssets.ST_GRAPH_Y, 0xFFFFFF);
            stCanvas.drawSprite(OathboundAssets.ST_INSPECTOR_PANEL, OathboundAssets.ST_INSPECTOR_X, OathboundAssets.ST_INSPECTOR_Y, 0xFFFFFF);
            stCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ST_BTN_CTA_ANIM, f), OathboundAssets.ST_INSP_CTA_X, OathboundAssets.ST_INSP_CTA_Y, OathboundAssets.ACCENT_MINER);

            // Connector beads + root keystone + sample nodes across all 3 lanes
            stCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ST_LINK_ACTIVE_ANIM, f), 92, 166, OathboundAssets.ACCENT_MINER);
            stCanvas.drawSprite(OathboundAssets.ST_LINK_LOCKED, 92, 203, OathboundAssets.RGB_TEXT_DIM);
            stCanvas.drawSprite(OathboundAssets.ST_LINK_BLOCKED, 92, 240, OathboundAssets.RGB_NEGATIVE);

            int rootX = OathboundAssets.tierCenterX(0) - 12;
            int rootY = OathboundAssets.laneCenterY(1) - 12;
            stCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ST_KEYSTONE_UNLOCKED_ANIM, f), rootX, rootY, OathboundAssets.ACCENT_MINER);
            stCanvas.drawSprite(OathboundAssets.ST_ICO_M_CORE, rootX + 4, rootY + 4, 0xFFFFFF);

            int n1X = OathboundAssets.tierCenterX(1) - 12;
            int n1Y = OathboundAssets.laneCenterY(0) - 12;
            stCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ST_NODE_UNLOCKED_ANIM, f), n1X, n1Y, OathboundAssets.ACCENT_MINER);
            stCanvas.drawSprite(OathboundAssets.ST_ICO_M_VEIN, n1X + 4, n1Y + 4, 0xFFFFFF);
            stCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ST_NODE_SELECTED_ANIM, f), n1X, n1Y, 0xFFFFFF);

            int n2X = OathboundAssets.tierCenterX(2) - 12;
            int n2Y = OathboundAssets.laneCenterY(0) - OathboundAssets.ST_LANE_SPLIT_OFFSET_Y - 12;
            stCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ST_NODE_AVAIL_ANIM, f), n2X, n2Y, OathboundAssets.ACCENT_MINER);
            stCanvas.drawSprite(OathboundAssets.ST_ICO_M_DEEP, n2X + 4, n2Y + 4, 0xFFFFFF);

            int ksX = OathboundAssets.tierCenterX(4) - 12;
            int ksY = OathboundAssets.laneCenterY(2) - 12;
            stCanvas.drawSprite(OathboundAssets.ST_KEYSTONE_BLOCKED, ksX, ksY, 0xFFFFFF);
            stCanvas.drawSprite(OathboundAssets.ST_ICO_M_CROWN, ksX + 4, ksY + 4, 0xFFFFFF);

            stCanvas.drawSprite(OathboundAssets.frame(OathboundAssets.ST_KEYSTONE_AVAIL_ANIM, f),
                OathboundAssets.ST_INSP_NODE_FRAME_X, OathboundAssets.ST_INSP_NODE_FRAME_Y, OathboundAssets.ACCENT_MINER);
            stCanvas.drawSprite(OathboundAssets.ST_ICO_M_CROWN,
                OathboundAssets.ST_INSP_NODE_ICON_X, OathboundAssets.ST_INSP_NODE_ICON_Y, 0xFFFFFF);

            verifyCanvas(stCanvas, stCanvas.compile(), fontAdvances);
        }
    }

    private static void assertStandalone(SpriteAtlas atlas, String id, int w, int h, int expectedY) {
        SpriteAtlas.Sprite sp = atlas.getOrNull(id);
        assertNotNull(sp, "Missing standalone sprite: " + id);
        assertTrue(sp.standalone(), "Expected standalone sprite: " + id);
        assertEquals(w, sp.width(), "Width mismatch for " + id);
        assertEquals(h, sp.height(), "Height mismatch for " + id);
        assertTrue(h <= SpriteAtlas.MAX_GLYPH_CELL, "Height > 256 for " + id);
        assertTrue(atlas.isBoundAtY(sp, expectedY), id + " must be bound at y=" + expectedY);
    }

    private static void assertStrip(SpriteAtlas atlas, String prefix, int w, int h, boolean expectStandalone, int... expectedYs) {
        List<String> ids = OathboundAssets.frames(prefix);
        assertEquals(OathboundAssets.ANIM_FRAMES, ids.size());
        for (int i = 0; i < ids.size(); i++) {
            String id = ids.get(i);
            assertEquals(id, OathboundAssets.frame(prefix, i));
            SpriteAtlas.Sprite sp = atlas.getOrNull(id);
            assertNotNull(sp, "Missing animation frame: " + id);
            assertEquals(expectStandalone, sp.standalone(), "Standalone flag mismatch for " + id);
            assertEquals(w, sp.width(), "Frame width mismatch for " + id);
            assertEquals(h, sp.height(), "Frame height mismatch for " + id);
            for (int y : expectedYs) {
                assertTrue(atlas.isBoundAtY(sp, y), "Frame " + id + " must be bound at y=" + y);
            }
        }
    }

    private static Map<String, byte[]> unzip(byte[] zipBytes) throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null; ) files.put(e.getName(), zis.readAllBytes());
        }
        return files;
    }

    private static Map<String, Map<Character, Integer>> loadFontAdvances(byte[] zipBytes) throws Exception {
        Map<String, byte[]> files = unzip(zipBytes);
        Map<String, BufferedImage> textures = new HashMap<>();
        for (var e : files.entrySet()) {
            if (e.getKey().startsWith("assets/dialogapi/textures/") && e.getKey().endsWith(".png")) {
                textures.put("dialogapi:" + e.getKey().substring("assets/dialogapi/textures/".length()),
                    ImageIO.read(new ByteArrayInputStream(e.getValue())));
            }
        }
        Map<String, Map<Character, Integer>> fonts = new HashMap<>();
        for (var e : files.entrySet()) {
            if (!e.getKey().startsWith("assets/dialogapi/font/") || !e.getKey().endsWith(".json")) continue;
            String key = "dialogapi:" + e.getKey().substring("assets/dialogapi/font/".length(), e.getKey().length() - 5);
            Map<Character, Integer> adv = new HashMap<>();
            JsonArray providers = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonArray("providers");
            for (JsonElement pe : providers) {
                JsonObject p = pe.getAsJsonObject();
                String type = p.get("type").getAsString();
                if ("space".equals(type)) {
                    for (var ae : p.getAsJsonObject("advances").entrySet()) adv.putIfAbsent(ae.getKey().charAt(0), ae.getValue().getAsInt());
                } else if ("bitmap".equals(type)) {
                    String file = p.get("file").getAsString();
                    JsonArray rows = p.getAsJsonArray("chars");
                    if ("minecraft:font/ascii.png".equals(file)) {
                        for (JsonElement re : rows) {
                            String row = re.getAsString();
                            for (int i = 0; i < row.length(); i++) if (row.charAt(i) != 0) adv.putIfAbsent(row.charAt(i), DialogFonts.charWidth(row.charAt(i), false));
                        }
                    } else {
                        BufferedImage sheet = textures.get(file);
                        int nr = rows.size(), nc = rows.get(0).getAsString().length();
                        int cw = sheet.getWidth() / nc, ch = sheet.getHeight() / nr;
                        for (int r = 0; r < nr; r++) {
                            String row = rows.get(r).getAsString();
                            for (int c = 0; c < nc; c++) {
                                char chChar = row.charAt(c);
                                if (chChar != 0) adv.putIfAbsent(chChar, SpriteAtlas.computeAdvance(sheet.getSubimage(c * cw, r * ch, cw, ch)));
                            }
                        }
                    }
                }
            }
            fonts.put(key, adv);
        }
        return fonts;
    }

    private static void verifyCanvas(PixelCanvas canvas, Component compiled, Map<String, Map<Character, Integer>> fontAdvances) {
        String json = GsonComponentSerializer.gson().serialize(compiled);
        assertFalse(json.contains("hover_event"), "hover_event forbidden");
        String plain = PlainTextComponentSerializer.plainText().serialize(compiled);
        assertFalse(plain.contains(" "), "Zero ASCII spaces allowed in plain_message");
        List<Integer> cursors = new ArrayList<>();
        List<Boolean> nonEmpty = new ArrayList<>();
        cursors.add(0);
        nonEmpty.add(false);
        walk(compiled, null, false, fontAdvances, cursors, nonEmpty);
        assertEquals((canvas.height() - 1) / DialogFonts.LINE_HEIGHT + 1, cursors.size());
        for (int i = 0; i < cursors.size(); i++) {
            if (nonEmpty.get(i)) assertEquals(canvas.width(), cursors.get(i), "Cursor mismatch on line " + i);
        }
    }

    private static void walk(Component c, String inheritedFont, boolean inheritedBold, Map<String, Map<Character, Integer>> fonts,
                             List<Integer> cursors, List<Boolean> nonEmpty) {
        String font = c.style().font() != null ? c.style().font().asString() : inheritedFont;
        TextDecoration.State bs = c.style().decoration(TextDecoration.BOLD);
        boolean bold = bs == TextDecoration.State.TRUE || (bs == TextDecoration.State.NOT_SET && inheritedBold);
        if (c instanceof TextComponent tc && !tc.content().isEmpty()) {
            String s = tc.content();
            for (int i = 0; i < s.length(); i++) {
                char ch = s.charAt(i);
                if (ch == '\n') { cursors.add(0); nonEmpty.add(false); continue; }
                Map<Character, Integer> map = fonts.get(font);
                assertNotNull(map, "Unknown font: " + font);
                Integer adv = map.get(ch);
                assertNotNull(adv, String.format("TOFU! Missing glyph U+%04X in %s", (int) ch, font));
                int delta = adv + (bold && ch != ' ' && (ch < 0xE000 || ch > 0xE03F) ? 1 : 0);
                int idx = cursors.size() - 1;
                cursors.set(idx, cursors.get(idx) + delta);
                nonEmpty.set(idx, true);
            }
        }
        for (Component child : c.children()) walk(child, font, bold, fonts, cursors, nonEmpty);
    }
}
