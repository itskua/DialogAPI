package dev.kowa.dialogapi;

import com.google.gson.*;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.*;
import dev.kowa.dialogapi.pack.host.NexoPackHost;
import dev.kowa.dialogapi.pack.host.PackHost;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ObjectComponent;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.function.UnaryOperator;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Deterministic property-based verification for SpaceFont, PixelCanvas cursor conservation, hit-test soundness,
 * style-default stripping, SpriteAtlas/YamlMenu bounds & fuzzing, PNG pixel-vs-advance parity, truncate/wrap bounds,
 * SNBT round-trip, SHEET_PNG_CACHE invalidation, and pack host lifecycle (PT-03, PT-09, PT-10, PT-11, PT-14).
 */
class CanvasAndFontPropertiesTest {

    @Test
    void pt09_exhaustiveSpaceFontCompletenessMinimalityAndOverflowRejection() {
        assertEquals("", DialogFonts.space(0));
        for (int dx = -2047; dx <= 2047; dx++) {
            String enc = DialogFonts.space(dx);
            int sum = 0, prevBit = 99;
            for (int i = 0; i < enc.length(); i++) {
                char c = enc.charAt(i);
                int bit;
                if (dx > 0) {
                    assertTrue(c >= 0xE000 && c < 0xE00B, "Expected positive space glyph for dx=" + dx);
                    bit = c - 0xE000; sum += 1 << bit;
                } else {
                    assertTrue(c >= 0xE020 && c < 0xE02B, "Expected negative space glyph for dx=" + dx);
                    bit = c - 0xE020; sum -= 1 << bit;
                }
                assertTrue(bit < prevBit, "Bits must be strictly descending without duplicates for dx=" + dx);
                prevBit = bit;
            }
            assertEquals(dx, sum, "Decoded advance mismatch for dx=" + dx);
            assertEquals(Integer.bitCount(Math.abs(dx)), enc.length(), "Non-minimal encoding for dx=" + dx);
            if (dx >= -1024 && dx <= 1024) {
                assertSame(enc, DialogFonts.space(dx), "Lookup table must return cached String for dx=" + dx);
            }
        }
        for (int bad : new int[]{Integer.MIN_VALUE, Integer.MIN_VALUE + 1, -4096, -2048, 2048, 4096, Integer.MAX_VALUE}) {
            assertThrows(IllegalArgumentException.class, () -> DialogFonts.space(bad),
                "SpaceFont must reject out-of-range dx=" + bad);
        }
    }

    @Test
    void pt10_and_pt03_minecraftFontEngineCursorConservationAndZeroRedundantStyles() throws Exception {
        YamlMenu welcome = YamlMenu.load(
            new InputStreamReader(getClass().getResourceAsStream("/menus/welcome.yml"), StandardCharsets.UTF_8), "welcome");
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(
                welcome::contributeToAtlas,
                atlas -> {
                    atlas.registerIcon("fuzz_i8", PackIO.solidRect(8, 8, 0xFFFF0000));
                    atlas.registerIcon("fuzz_i16", PackIO.solidRect(14, 15, 0xFF00FF00));
                    atlas.registerIcon("fuzz_i24", PackIO.solidRect(20, 22, 0xFF0000FF));
                    atlas.registerStandalone("fuzz_panel", PackIO.roundedBox(96, 32, 0xFF112233, 0xFF445566, 0xFF223344), null, 0, 12, 40, 100);
                    atlas.registerHitbox("fuzz_hit", 48, 16, 0, 24, 60);
                    atlas.registerIconYs(0, 8, 16, 24, 32, 48, 64, 96, 128);
                    atlas.registerBars(10, 50, 90);
                }
            ), Map.of());

        FontSimulator sim = FontSimulator.fromPackZip(built.zipBytes());

        // 1. Verify welcome.yml with adversarial player names (em-dash, middle dot, control chars, emoji, PUA, placeholder)
        String[] adversarialPlayers = {
            "Kowa", "Hero—One", "Dot·Name", "Line\nBreak\r\tTab", "Emoji🔥User", "Pua\uE000Inject", "{status}"
        };
        for (String tab : List.of("home", "guide")) {
            for (String player : adversarialPlayers) {
                Map<String, Object> st = new LinkedHashMap<>(welcome.stateDefaults());
                st.put("tab", tab);
                st.put("player", player);
                PixelCanvas c = welcome.render(built.atlas(), st);
                Component compiled = c.compile();
                sim.verifyCanvas(c, compiled);
                assertNoRedundantNonRootStyleDefaults(GsonComponentSerializer.gson().serialize(compiled));
            }
        }

        // 2. Fuzz 1,000 seeded randomized PixelCanvas instances
        SplittableRandom rng = new SplittableRandom(0xD1A106A91L);
        int[] validIconYs = {0, 8, 16, 24, 32, 48, 64, 96, 128};
        int[] validPanelYs = {0, 12, 40, 100};
        int[] validHitYs = {0, 24, 60};
        int[] validBarYs = {10, 50, 90};
        String[] iconIds = {"ico_close", "ico_check", "ico_dot", "ico_diamond", "fuzz_i8", "fuzz_i16", "fuzz_i24"};
        String sampleAlphabet = "ABCabc019 .,-:+/!?·—–•★☆◀▶\n\r\t🔥\uE000";

        for (int trial = 0; trial < 1000; trial++) {
            int w = 120 + rng.nextInt(560);
            int h = 140 + rng.nextInt(221); // [140..360] so all bound Ys fit
            PixelCanvas c = new PixelCanvas(built.atlas(), w, h);

            int nSprites = 1 + rng.nextInt(8);
            for (int i = 0; i < nSprites; i++) {
                if (rng.nextBoolean()) {
                    c.drawSprite(iconIds[rng.nextInt(iconIds.length)], rng.nextInt(w - 24), validIconYs[rng.nextInt(validIconYs.length)],
                        rng.nextBoolean() ? 0xFFFFFF : rng.nextInt(0x1000000));
                } else {
                    c.drawSprite("fuzz_panel", rng.nextInt(w - 96), validPanelYs[rng.nextInt(validPanelYs.length)],
                        rng.nextBoolean() ? 0xFFFFFF : rng.nextInt(0x1000000));
                }
            }
            int barTotal = 1 + rng.nextInt(30);
            c.drawBar(rng.nextInt(w - 80), validBarYs[rng.nextInt(validBarYs.length)], rng.nextInt(barTotal + 3), barTotal, rng.nextInt(0x1000000));
            c.addHitbox(built.atlas().get("fuzz_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                "act:\"" + trial + "\\x\"", null);

            int nTexts = 1 + rng.nextInt(10);
            for (int i = 0; i < nTexts; i++) {
                String txt = randomString(rng, sampleAlphabet, 1 + rng.nextInt(24));
                int x = 10 + rng.nextInt(w - 20);
                int y = rng.nextInt(h);
                int rgb = rng.nextInt(3) == 0 ? 0xFFFFFF : rng.nextInt(0x1000000);
                PixelCanvas.Align align = PixelCanvas.Align.values()[rng.nextInt(3)];
                boolean shadow = rng.nextBoolean();
                if (rng.nextBoolean()) c.drawMicro(txt, x, y, rgb, shadow, align);
                else c.drawText(txt, x, y, rgb, rng.nextBoolean(), shadow, align);
            }

            Component compiled = c.compile();
            sim.verifyCanvas(c, compiled);
            assertNoRedundantNonRootStyleDefaults(GsonComponentSerializer.gson().serialize(compiled));
        }

        // 3. Last-painter-wins hitTest soundness across 1,000 randomized overlapping hitbox layouts
        SpriteAtlas.Sprite hit = built.atlas().get("fuzz_hit");
        for (int trial = 0; trial < 1000; trial++) {
            PixelCanvas c = new PixelCanvas(built.atlas(), 300, 120);
            List<int[]> boxes = new ArrayList<>();
            int count = 2 + rng.nextInt(6);
            for (int i = 0; i < count; i++) {
                int bx = rng.nextInt(200), by = validHitYs[rng.nextInt(validHitYs.length)];
                c.addHitbox(hit, bx, by, "a_" + i, null);
                boxes.add(new int[]{bx, by, hit.width(), hit.height()});
            }
            for (int q = 0; q < 5; q++) {
                int px = rng.nextInt(300), py = rng.nextInt(120);
                String expected = null;
                for (int i = boxes.size() - 1; i >= 0; i--) {
                    int[] b = boxes.get(i);
                    if (px >= b[0] && px < b[0] + b[2] && py >= b[1] && py < b[1] + b[3]) { expected = "a_" + i; break; }
                }
                assertEquals(expected, c.hitTest(px, py), "Last-painter-wins hitTest mismatch at (" + px + "," + py + ")");
            }
        }
    }

    @Test
    void pt15_phase2ObjectComponentsItemHoversAndNativeClicksPreserveInvariants() throws Exception {
        YamlMenu welcome = YamlMenu.load(
            new InputStreamReader(getClass().getResourceAsStream("/menus/welcome.yml"), StandardCharsets.UTF_8), "welcome");
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(
                welcome::contributeToAtlas,
                atlas -> {
                    atlas.registerIcon("p15_icon", PackIO.solidRect(8, 8, 0xFFFF0000));
                    atlas.registerStandalone("p15_panel", PackIO.roundedBox(96, 32, 0xFF112233, 0xFF445566, 0xFF223344), null, 0, 12, 40, 100);
                    atlas.registerHitbox("p15_hit", 48, 16, 0, 24, 60);
                    atlas.registerIconYs(0, 8, 16, 24, 32, 48, 64, 96, 128);
                    atlas.registerBars(10, 50, 90);
                }
            ), Map.of());
        FontSimulator sim = FontSimulator.fromPackZip(built.zipBytes());

        int[] validIconYs = {0, 8, 16, 24, 32, 48, 64, 96, 128};
        int[] validPanelYs = {0, 12, 40, 100};
        int[] validHitYs = {0, 24, 60};
        int[] validBarYs = {10, 50, 90};
        Material[] itemMaterials = {Material.STONE, Material.DIAMOND, Material.IRON_INGOT, Material.DIRT};
        String[] playerNames = {"Kowa", "Hero123", "Tester_1"};
        Key[] spriteKeys = {
            Key.key("minecraft", "block/stone"),
            Key.key("dialogapi", "p15_icon"),
            Key.key("custom", "gem")
        };
        Key[] atlasKeys = {Key.key("minecraft", "blocks"), Key.key("custom", "atlas")};
        String sampleAlphabet = "ABCabc019 .,-:+/!?·—–•★☆\n\r\t\uE000";
        List<Player> stubPlayers = new ArrayList<>();
        for (int i = 0; i < playerNames.length; i++) {
            stubPlayers.add(stubPlayer(UUID.nameUUIDFromBytes(("p15-" + i).getBytes(StandardCharsets.UTF_8)), playerNames[i]));
        }

        SplittableRandom rng = new SplittableRandom(0x7A2E0B1E5L);
        for (int trial = 0; trial < 500; trial++) {
            int w = 200 + rng.nextInt(481);
            int h = 140 + rng.nextInt(221);
            PixelCanvas c = new PixelCanvas(built.atlas(), w, h);

            int nSprites = 1 + rng.nextInt(4);
            for (int i = 0; i < nSprites; i++) {
                if (rng.nextBoolean()) {
                    c.drawSprite("p15_icon", rng.nextInt(w - 8), validIconYs[rng.nextInt(validIconYs.length)],
                        rng.nextBoolean() ? 0xFFFFFF : rng.nextInt(0x1000000));
                } else {
                    c.drawSprite("p15_panel", rng.nextInt(w - 96), validPanelYs[rng.nextInt(validPanelYs.length)],
                        rng.nextBoolean() ? 0xFFFFFF : rng.nextInt(0x1000000));
                }
            }
            int barTotal = 1 + rng.nextInt(20);
            c.drawBar(rng.nextInt(w - 80), validBarYs[rng.nextInt(validBarYs.length)],
                rng.nextInt(barTotal + 3), barTotal, rng.nextInt(0x1000000));

            int nTexts = 1 + rng.nextInt(5);
            for (int i = 0; i < nTexts; i++) {
                String txt = randomString(rng, sampleAlphabet, 1 + rng.nextInt(18));
                int x = 10 + rng.nextInt(w - 20);
                int y = rng.nextInt(h);
                int rgb = rng.nextInt(3) == 0 ? 0xFFFFFF : rng.nextInt(0x1000000);
                PixelCanvas.Align align = PixelCanvas.Align.values()[rng.nextInt(3)];
                boolean shadow = rng.nextBoolean();
                int kind = rng.nextInt(3);
                if (kind == 0) c.drawMicro(txt, x, y, rgb, shadow, align);
                else c.drawText(txt, x, y, rgb, kind == 2, shadow, align);
            }

            int hitY = validHitYs[rng.nextInt(validHitYs.length)];
            int hitX = rng.nextInt(w - 48);
            c.addHitbox(built.atlas().get("p15_hit"), hitX, hitY, "custom_act_" + trial,
                rng.nextBoolean() ? Component.text("Tip " + trial + "\nLine 2") : null);
            c.addItemHitbox(built.atlas().get("p15_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                "item_act_" + trial, new StubItemStack(itemMaterials[rng.nextInt(itemMaterials.length)], 1 + rng.nextInt(16)));
            c.addUrlHitbox(built.atlas().get("p15_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                rng.nextBoolean() ? "https://example.com/page/" + trial : "http://example.com/a?b=" + trial,
                rng.nextBoolean() ? Component.text("Open") : null);
            c.addCopyHitbox(built.atlas().get("p15_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                "copy-" + trial + " " + rng.nextInt(100), rng.nextBoolean() ? Component.text("Copy") : null);
            c.addSuggestHitbox(built.atlas().get("p15_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                "/cmd " + trial, rng.nextBoolean() ? Component.text("Suggest") : null);

            UUID headUuid = UUID.nameUUIDFromBytes(("head-" + trial).getBytes(StandardCharsets.UTF_8));
            c.drawPlayerHead(headUuid, rng.nextInt(w - 8), rng.nextInt(h), rng.nextBoolean());
            c.drawPlayerHead(playerNames[rng.nextInt(playerNames.length)], rng.nextInt(w - 8), rng.nextInt(h), rng.nextBoolean());
            Player p = stubPlayers.get(rng.nextInt(stubPlayers.size()));
            c.drawPlayerHead(p, rng.nextInt(w - 8), rng.nextInt(h), rng.nextBoolean());
            c.drawAtlasSprite(spriteKeys[rng.nextInt(spriteKeys.length)], rng.nextInt(w - 8), rng.nextInt(h));
            c.drawAtlasSprite(atlasKeys[rng.nextInt(atlasKeys.length)], spriteKeys[rng.nextInt(spriteKeys.length)],
                rng.nextInt(w - 8), rng.nextInt(h));

            int extraOps = 3 + rng.nextInt(6);
            for (int i = 0; i < extraOps; i++) {
                switch (rng.nextInt(11)) {
                    case 0 -> c.drawSprite("p15_icon", rng.nextInt(w - 8), validIconYs[rng.nextInt(validIconYs.length)], rng.nextInt(0x1000000));
                    case 1 -> c.drawBar(rng.nextInt(w - 80), validBarYs[rng.nextInt(validBarYs.length)], rng.nextInt(12), 10, rng.nextInt(0x1000000));
                    case 2 -> c.drawText(randomString(rng, sampleAlphabet, 1 + rng.nextInt(16)), rng.nextInt(w - 8), rng.nextInt(h),
                        rng.nextInt(0x1000000), rng.nextBoolean(), rng.nextBoolean(), PixelCanvas.Align.values()[rng.nextInt(3)]);
                    case 3 -> c.drawMicro(randomString(rng, sampleAlphabet, 1 + rng.nextInt(12)), rng.nextInt(w - 8), rng.nextInt(h),
                        rng.nextInt(0x1000000), rng.nextBoolean(), PixelCanvas.Align.values()[rng.nextInt(3)]);
                    case 4 -> c.addHitbox(built.atlas().get("p15_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                        "extra_" + trial + "_" + i, rng.nextBoolean() ? Component.text("Extra " + i) : null);
                    case 5 -> c.addItemHitbox(built.atlas().get("p15_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                        "extra_item_" + i, new StubItemStack(itemMaterials[rng.nextInt(itemMaterials.length)], 1 + rng.nextInt(8)));
                    case 6 -> c.addUrlHitbox(built.atlas().get("p15_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                        "https://docs.papermc.io/paper", null);
                    case 7 -> c.addCopyHitbox(built.atlas().get("p15_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                        "copy-extra-" + i, null);
                    case 8 -> c.addSuggestHitbox(built.atlas().get("p15_hit"), rng.nextInt(w - 48), validHitYs[rng.nextInt(validHitYs.length)],
                        "/suggest " + i, null);
                    case 9 -> c.drawPlayerHead(UUID.randomUUID(), rng.nextInt(w - 8), rng.nextInt(h), rng.nextBoolean());
                    default -> c.drawAtlasSprite(atlasKeys[rng.nextInt(atlasKeys.length)], spriteKeys[rng.nextInt(spriteKeys.length)],
                        rng.nextInt(w - 8), rng.nextInt(h));
                }
            }

            Component compiled = c.compile();
            sim.verifyCanvas(c, compiled);
            assertNoRedundantNonRootStyleDefaults(GsonComponentSerializer.gson().serialize(compiled));
        }
    }

    @Test
    void pt10_boundsGuardsAndYamlMenuFuzzing() {
        SpriteAtlas atlas = new SpriteAtlas();

        // Icon size bounds [1..24]
        assertThrows(IllegalArgumentException.class, () -> atlas.registerIcon("bad_w", PackIO.solidRect(25, 16, 0xFFFFFFFF)));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerIcon("bad_h", PackIO.solidRect(16, 25, 0xFFFFFFFF)));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerIcon("bad_null", null));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerIcon("   ", PackIO.solidRect(8, 8, 0xFFFFFFFF)));

        // Duplicate sprite IDs rejected without leaking orphan codepoints
        SpriteAtlas.Sprite ok = atlas.registerIcon("dup_icon", PackIO.solidRect(8, 8, 0xFFFFFFFF));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerIcon("dup_icon", PackIO.solidRect(8, 8, 0xFFFFFFFF)));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerStandalone("dup_icon", PackIO.solidRect(16, 16, 0xFFFFFFFF), null, 0));
        SpriteAtlas.Sprite next = atlas.registerIcon("after_dup", PackIO.solidRect(8, 8, 0xFFFFFFFF));
        assertEquals(ok.codepoint() + 1, next.codepoint(), "Rejected duplicate must not leak an orphan codepoint");

        // Hitbox bounds & conflicting dimensions
        atlas.registerHitbox("hb_same", 20, 12, 10);
        atlas.registerHitbox("hb_same", 20, 12, 20);
        assertThrows(IllegalArgumentException.class, () -> atlas.registerHitbox("hb_same", 24, 12, 30));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerHitbox("hb_zero", 0, 12, 10));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerHitbox("hb_neg", 12, -1, 10));

        // Y bounds [0, MAX_CANVAS_HEIGHT)
        for (int badY : new int[]{Integer.MIN_VALUE, -1, SpriteAtlas.MAX_CANVAS_HEIGHT, SpriteAtlas.MAX_CANVAS_HEIGHT + 10, Integer.MAX_VALUE}) {
            assertThrows(IllegalArgumentException.class, () -> atlas.registerIconYs(badY));
            assertThrows(IllegalArgumentException.class, () -> atlas.bindStandaloneToY(ok, badY));
            assertThrows(IllegalArgumentException.class, () -> atlas.bindSpriteY("dup_icon", badY));
            assertThrows(IllegalArgumentException.class, () -> SpriteAtlas.spriteFontKey(badY));
            assertThrows(IllegalArgumentException.class, () -> atlas.registerBars(badY));
            assertThrows(IllegalArgumentException.class, () -> atlas.registerHitbox("hb_bad_y", 10, 10, badY));
        }

        // Shift bounds [0, 8]
        for (int badShift : new int[]{Integer.MIN_VALUE, -1, 9, 10, Integer.MAX_VALUE}) {
            assertThrows(IllegalArgumentException.class, () -> DialogFonts.textKey(badShift));
            assertThrows(IllegalArgumentException.class, () -> DialogFonts.microKey(badShift));
            assertThrows(IllegalArgumentException.class, () -> DialogFonts.textFontJson(badShift));
            assertThrows(IllegalArgumentException.class, () -> DialogFonts.microFontJson(badShift));
        }

        // PixelCanvas sprite, bar & hitbox Y-bounds + Y-binding + bar total validation
        atlas.registerIconYs(10);
        atlas.registerBars(20);
        PixelCanvas canvas = new PixelCanvas(atlas, 100, 50);
        assertDoesNotThrow(() -> canvas.drawSprite(ok, 0, 10, 0xFFFFFF));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawSprite(ok, 0, 12, 0xFFFFFF), "Unbound Y must throw");
        assertThrows(IllegalArgumentException.class, () -> canvas.drawSprite(ok, 0, -1, 0xFFFFFF), "Negative Y must throw");
        assertThrows(IllegalArgumentException.class, () -> canvas.drawSprite(ok, 0, 50, 0xFFFFFF), "Y >= height must throw");
        assertThrows(IllegalArgumentException.class, () -> canvas.addHitbox(atlas.get("hb_same"), 0, 15, "act", null), "Unbound hitbox Y must throw");
        assertThrows(IllegalArgumentException.class, () -> canvas.addHitbox(atlas.get("hb_same"), 0, -1, "act", null));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawBar(0, 20, 5, 0, 0xFFFFFF), "Bar total <= 0 must throw");
        assertThrows(IllegalArgumentException.class, () -> canvas.drawBar(0, 20, 5, -10, 0xFFFFFF));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawText("hi", 0, -1, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawMicro("hi", 0, 50, 0xFFFFFF, false, PixelCanvas.Align.LEFT));

        // Verify drawBar scales filled/total accurately (e.g., 50/100 == 5/10 -> bar_5)
        PixelCanvas barA = new PixelCanvas(atlas, 100, 50); barA.drawBar(4, 20, 50, 100, 0x52D17B);
        PixelCanvas barB = new PixelCanvas(atlas, 100, 50); barB.drawBar(4, 20, 5, 10, 0x52D17B);
        assertEquals(GsonComponentSerializer.gson().serialize(barB.compile()), GsonComponentSerializer.gson().serialize(barA.compile()));

        // PUA overflow past U+F8FF (0xE100..0xF8FF = 6,144 codepoints)
        SpriteAtlas full = new SpriteAtlas();
        BufferedImage px = PackIO.solidRect(8, 8, 0xFFFFFFFF);
        for (int i = 0; i < (0xF8FF - 0xE100 + 1); i++) full.registerIcon("p_" + i, px);
        assertThrows(IllegalStateException.class, () -> full.registerIcon("overflow", px), "PUA overflow past U+F8FF must throw");

        // YamlMenu bounds, Condition & Val edge cases, single-pass placeholder safety
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader("id: bad\nwidth: 0\nheight: 100\n"), "bad"));
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader("id: bad\nwidth: 1000\nheight: 100\n"), "bad"));
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader("id: bad\nwidth: 100\nheight: 400\n"), "bad"));
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader("id: bad\nwidth: 100\nheight: 80\nelements:\n  - { type: bar, x: 0, y: 10, value: 5, total: 0 }\n"), "bad"));
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader("id: bad\nwidth: 100\nheight: 80\nelements:\n  - { type: text, text: hi, x: 0, y: 90 }\n"), "bad"));

        // Condition boolean vs non-boolean literal (BUG-11)
        YamlMenu.Condition cond = new YamlMenu.Condition("flag", true, "foo");
        assertFalse(cond.test(Map.of("flag", false)), "Boolean false must NOT match 'foo'");
        assertTrue(new YamlMenu.Condition("flag", true, "false").test(Map.of("flag", false)));

        // Val single-placeholder parsing when trailing brace exists: "{a}}" -> resolved(a) + "}" (BUG-11)
        YamlMenu braceMenu = YamlMenu.load(new StringReader("""
            id: braces
            width: 200
            height: 60
            elements:
              - { type: text, text: "{a}}", x: 10, y: 10 }
            """), "braces");
        PixelCanvas bc = braceMenu.render(atlas, Map.of("a", "HI"));
        assertEquals("HI}", PlainTextComponentSerializer.plainText().serialize(bc.compile()).replaceAll("[\uE000-\uE03F\\n]", ""));
        assertEquals("{secret}", YamlMenu.resolve("{player}", Map.of("player", "{secret}", "secret", "TOP_SECRET")));

        // Seeded YAML menu fuzzing across 1,000 random valid declarative menus
        SplittableRandom rng = new SplittableRandom(0x7A31F022L);
        for (int i = 0; i < 1000; i++) {
            int mw = 100 + rng.nextInt(500), mh = 60 + rng.nextInt(280);
            int ty = rng.nextInt(mh), by = rng.nextInt(mh), total = 1 + rng.nextInt(20), val = rng.nextInt(total + 5);
            String yml = "id: fuzz_" + i + "\nwidth: " + mw + "\nheight: " + mh + "\nelements:\n"
                + "  - { type: text, text: \"Hi {user}—{val}\", x: 10, y: " + ty + ", max-width: " + (20 + rng.nextInt(80)) + " }\n"
                + "  - { type: bar, x: 10, y: " + by + ", value: \"" + val + "\", total: " + total + ", tint: \"#52D17B\" }\n";
            YamlMenu m = YamlMenu.load(new StringReader(yml), "fuzz_" + i);
            SpriteAtlas a = new SpriteAtlas();
            m.contributeToAtlas(a);
            PixelCanvas rendered = m.render(a, Map.of("user", "P·" + i + "\n\t", "val", val));
            String plain = PlainTextComponentSerializer.plainText().serialize(rendered.compile());
            assertFalse(plain.contains(" "), "YAML fuzz produced breakable ASCII space at i=" + i);
            assertFalse(plain.contains("\r") || plain.contains("\t"));
        }
    }

    @Test
    void pt11_pngPixelVsAdvanceParityNormalizationAndTruncateWrapFuzzing() throws Exception {
        // 1. Exact PNG pixel-vs-advance parity for micro_caps.png
        BufferedImage micro = ImageIO.read(new ByteArrayInputStream(DialogFonts.microSheetPng()));
        assertNotNull(micro);
        String microChars = "ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789+-/%:.,!?()[]|'\"&·★☆◀▶<>";
        for (int i = 0; i < microChars.length(); i++) {
            char ch = microChars.charAt(i);
            BufferedImage cell = micro.getSubimage((i % 16) * 8, (i / 16) * 8, 8, 8);
            int expectedAdv = SpriteAtlas.computeAdvance(cell);
            assertEquals(expectedAdv, DialogFonts.microCharAdvance(ch), "micro_caps advance mismatch for '" + ch + "'");
        }

        // 2. Exact normalization mappings (BUG-04): · -> ∙, — -> -, – -> -, strip \n/\r/\t
        assertEquals("A\u2219B-C-D", DialogFonts.normalizeText("A\u00b7B\u2014C\u2013D\n\r\t"));
        assertEquals(DialogFonts.measure("A\u00b7B\u2014C\u2013D\n\r\t", false), DialogFonts.measure("A\u2219B-C-D", false));
        assertEquals(DialogFonts.measure("A\u00b7B\u2014C\u2013D\n\r\t", true), DialogFonts.measure("A\u2219B-C-D", true));
        assertEquals(List.of("line1", "", "line2"), DialogFonts.wrap("line1\n\nline2", 100, false), "wrap must preserve blank lines");

        // 3. Exact PNG pixel-vs-advance parity for all sprites in built pack
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(a -> {
                a.registerIcon("custom_3x5", PackIO.solidRect(3, 5, 0xFF112233));
                a.registerStandalone("custom_box", PackIO.roundedBox(41, 13, 0xFF112233, 0xFF445566, 0xFF223344), null, 4);
                for (int wide : new int[]{255, 256, 257, 310, 324, 382, 512, 513, 664, 672, 992}) {
                    a.registerStandalone("wide_" + wide, PackIO.roundedBox(wide, 16, 0xFF112233, 0xFF445566, 0xFF223344), null, 4);
                }
                // Wide sprite with transparent right half (tests trailing space adjustment).
                BufferedImage sparse = new BufferedImage(360, 16, BufferedImage.TYPE_INT_ARGB);
                for (int py = 0; py < 16; py++) for (int px = 0; px < 120; px++) sparse.setRGB(px, py, 0xFF44AAFF);
                a.registerStandalone("wide_sparse", sparse, null, 4);
                a.registerHitbox("hb_wide_320", 320, 18, 30);
                a.registerBars(20);
                a.registerHitbox("hb_37x11", 37, 11, 30);
                a.registerIconYs(4);
            }), Map.of());
        for (SpriteAtlas.Sprite sp : built.atlas().allSprites().values()) {
            BufferedImage decoded = sp.standalone() ? ImageIO.read(new ByteArrayInputStream(sp.png())) : sp.image();
            assertEquals(SpriteAtlas.computeAdvance(decoded), sp.advance(), "Advance mismatch for sprite " + sp.id());
        }
        // Verify every wide sprite + wide hitbox passes FontSimulator (<=256px glyph cell + exact cursor conservation).
        FontSimulator wideSim = FontSimulator.fromPackZip(built.zipBytes());
        PixelCanvas wideCanvas = new PixelCanvas(built.atlas(), 992, 64);
        for (int wide : new int[]{255, 256, 257, 310, 324, 382, 512, 513, 664, 672, 992}) {
            wideCanvas.drawSprite("wide_" + wide, 0, 4, 0xFFFFFF);
        }
        wideCanvas.drawSprite("wide_sparse", 10, 4, 0xFFFFFF);
        wideCanvas.addHitbox(built.atlas().get("hb_wide_320"), 20, 30, "wide_click", null);
        wideSim.verifyCanvas(wideCanvas, wideCanvas.compile());

        // 4. Fuzz truncate(s, maxW, bold) over 2,000 seeded random strings and ALL maxW in [0..80]
        SplittableRandom rng = new SplittableRandom(0x7120CA7EL);
        String alpha = "ABCWXYZabcwxyz0123456789 @~i!.,-·—–\n\r\t🔥\uE000";
        for (int i = 0; i < 2000; i++) {
            String s = randomString(rng, alpha, rng.nextInt(40));
            int maxW = rng.nextInt(81);
            boolean bold = rng.nextBoolean();
            String res = DialogFonts.truncate(s, maxW, bold);
            assertTrue(DialogFonts.measure(res, bold) <= maxW,
                "truncate exceeded maxW=" + maxW + " bold=" + bold + " res='" + res + "' width=" + DialogFonts.measure(res, bold));
            assertEquals(DialogFonts.normalizeText(res), res, "truncate must return normalized text");
            assertEquals(res, DialogFonts.truncate(res, maxW, bold), "truncate must be idempotent");
        }
        for (int maxW = 0; maxW <= 6; maxW++) {
            for (boolean bold : new boolean[]{false, true}) {
                String res = DialogFonts.truncate("ABCDEFGH", maxW, bold);
                assertTrue(DialogFonts.measure(res, bold) <= maxW);
            }
        }

        // 5. Fuzz wrap(s, maxW, bold) over 1,500 seeded random strings including unbreakable super-long words
        int[] widths = {8, 12, 20, 40, 120, 312};
        for (int i = 0; i < 1500; i++) {
            String s = randomString(rng, alpha, rng.nextInt(80));
            if (i % 5 == 0) s = "SUPERCALIFRAGILISTICEXPIALIDOCIOUS" + s;
            int maxW = widths[rng.nextInt(widths.length)];
            boolean bold = rng.nextBoolean();
            List<String> lines = DialogFonts.wrap(s, maxW, bold);
            for (String line : lines) {
                assertTrue(DialogFonts.measure(line, bold) <= maxW,
                    "wrap line exceeded maxW=" + maxW + " bold=" + bold + " line='" + line + "' w=" + DialogFonts.measure(line, bold));
                assertFalse(line.contains("\n") || line.contains("\r") || line.contains("\t"));
            }
        }
        assertThrows(IllegalArgumentException.class, () -> DialogFonts.wrap("abc", 0, false));
    }

    @Test
    void pt14_snbtRoundTripFuzzingPackHostLifecycleSheetCacheInvalidationAndWhitelist(@TempDir Path tmpDir) throws Exception {
        // 1. SNBT click action round-trip fuzzing (2,000 random strings + adversarial escapes & compound spoofing)
        List<String> fixedCases = List.of(
            "", "close", "select:builder", "say \"hello\"", "path\\to\\file",
            "\"\\\"\\\\\"\\", "a\\nb", "a\nb\rc", "{action:\"nested\"}", "quotes\"\"\"and\\\\\\backslashes"
        );
        for (String s : fixedCases) {
            String snbt = PixelCanvas.encodeSnbtAction(s);
            assertEquals(s, PixelCanvas.decodeSnbtAction(snbt), "SNBT round-trip failed for: " + s);
            ClickEvent.Payload.Custom payload = (ClickEvent.Payload.Custom) PixelCanvas.clickEventFor(s).payload();
            assertEquals(s, PixelCanvas.decodeSnbtAction(payload.nbt().string()));
        }
        assertEquals("real", PixelCanvas.decodeSnbtAction("{other:\"foo,action:\\\"fake\\\"\",action:\"real\"}"),
            "SNBT parser must skip fake action inside another quoted value");
        assertEquals("a'b", PixelCanvas.decodeSnbtAction("{'action':'a\\'b'}"), "SNBT parser must handle single-quoted keys/values");

        SplittableRandom rng = new SplittableRandom(0x50B7F022L);
        String snbtAlpha = "abcXYZ019:\"'\\{};\n\r ";
        for (int i = 0; i < 2000; i++) {
            String s = randomString(rng, snbtAlpha, rng.nextInt(48));
            assertEquals(s, PixelCanvas.decodeSnbtAction(PixelCanvas.encodeSnbtAction(s)), "SNBT fuzz failed at i=" + i);
        }

        // 2. DisabledPackHost & NexoPackHost constructor non-registration guard (PR #1 regression + BUG-13)
        assertFalse(PackHost.DisabledPackHost.INSTANCE.matchesPackUuid(UUID.randomUUID()));
        assertFalse(PackHost.DisabledPackHost.INSTANCE.matchesPackUuid(null));
        assertTrue(PackHost.DisabledPackHost.INSTANCE.sendsOnJoinExternally());
        assertTrue(PackHost.DisabledPackHost.INSTANCE.defaultAssumedLoaded());

        NexoPackHost nexoHost = new NexoPackHost(null, null);
        assertEquals("nexo", nexoHost.id());
        assertFalse(nexoHost.isRegistered(), "NexoPackHost constructor MUST NOT register Bukkit listeners");
        assertTrue(nexoHost.sendsOnJoinExternally());
        assertTrue(nexoHost.defaultAssumedLoaded());
        assertEquals("none", PackHost.resolveId("none"));
        assertEquals("external", PackHost.resolveId("external"));
        assertEquals("embedded", PackHost.resolveId("auto")); // Nexo absent in headless test JVM

        // 3. Declarative YAML menu allowedActions whitelist rejects forged console/command actions (BUG-06)
        YamlMenu welcome = YamlMenu.load(
            new InputStreamReader(getClass().getResourceAsStream("/menus/welcome.yml"), StandardCharsets.UTF_8), "welcome");
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(welcome::contributeToAtlas), Map.of());
        PixelCanvas canvas = welcome.render(built.atlas(), Map.of("tab", "home", "player", "Attacker", "status", "OK"));
        Set<String> allowed = canvas.allowedActions();
        assertTrue(allowed.contains("close"));
        assertTrue(allowed.contains("set_state:tab=guide"));
        assertFalse(allowed.contains("console:op Attacker"), "Forged console command must never be in allowedActions");
        assertFalse(allowed.contains("command:gamemode creative"), "Forged player command must never be in allowedActions");

        // 4. Live DialogEngine forged-action rejection & quit cleanup
        Plugin stubPlugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class},
            (p, m, a) -> "getDataFolder".equals(m.getName()) ? tmpDir.toFile() : null);
        DialogEngine engine = new DialogEngine(stubPlugin);
        UUID pid = UUID.randomUUID();
        Player stubPlayer = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (p, m, a) -> switch (m.getName()) {
            case "getUniqueId" -> pid;
            case "getName" -> "Tester";
            default -> null;
        });
        engine.markPackLoaded(pid, true);
        assertTrue(engine.hasPackLoaded(stubPlayer));
        engine.open(stubPlayer, "welcome", Map.of(), null);
        assertEquals(1, engine.activeSessionCount());
        assertDoesNotThrow(() -> engine.handleClickAction(stubPlayer, "console:op Attacker"));
        assertDoesNotThrow(() -> engine.handleClickAction(stubPlayer, "command:gamemode creative"));
        engine.handlePlayerQuit(stubPlayer);
        assertEquals(0, engine.activeSessionCount());
        assertFalse(engine.hasPackLoaded(stubPlayer));

        // 5. SpriteAtlas SHEET_PNG_CACHE content-addressing on edited drop-in <= 24x24 PNG (PR #1 regression)
        Path assetsDir = tmpDir.resolve("dropin_assets");
        Files.createDirectories(assetsDir);
        Path iconFile = assetsDir.resolve("custom_gem.png");
        Files.write(iconFile, PackIO.encodePng(PackIO.solidRect(16, 16, 0xFFFF0000)));
        ResourcePackBuilder.BuiltPack p1 = ResourcePackBuilder.build(ResourcePackBuilder.Options.defaults(), assetsDir,
            List.of(a -> a.registerIconYs(0)), Map.of());
        // Overwrite drop-in PNG with different pixels under the EXACT SAME filename/sprite ID
        Files.write(iconFile, PackIO.encodePng(PackIO.solidRect(16, 16, 0xFF0000FF)));
        ResourcePackBuilder.BuiltPack p2 = ResourcePackBuilder.build(ResourcePackBuilder.Options.defaults(), assetsDir,
            List.of(a -> a.registerIconYs(0)), Map.of());
        assertNotEquals(p1.sha1Hex(), p2.sha1Hex(), "Edited drop-in <=24x24 PNG with same ID must invalidate SHEET_PNG_CACHE");
    }

    private static String randomString(SplittableRandom rng, String alphabet, int len) {
        StringBuilder sb = new StringBuilder(len);
        for (int i = 0; i < len; i++) sb.append(alphabet.charAt(rng.nextInt(alphabet.length())));
        return sb.toString();
    }

    private static boolean isSpaceGlyph(char ch) { return ch >= 0xE000 && ch <= 0xE03F; }

    private static boolean containsSpaceGlyph(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) if (isSpaceGlyph(text.charAt(i))) return true;
        return false;
    }

    /**
     * True when a clickable/hoverable text run has space-font glyphs fused into it. Multi-column wide sprite glyphs
     * internally stitch their 256px-wide slices with negative space-font offsets and are the sole permitted case.
     */
    private static boolean containsFusedSpaceGlyph(String text) {
        if (!containsSpaceGlyph(text)) return false;
        int spriteGlyphs = 0;
        for (int i = 0; i < text.length(); i++) {
            char ch = text.charAt(i);
            if (isSpaceGlyph(ch)) continue;
            if (ch >= 0xE100 && ch <= 0xF8FF) { spriteGlyphs++; continue; }
            return true;
        }
        return spriteGlyphs < 2;
    }

    private static Player stubPlayer(UUID id, String name) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (p, m, a) -> switch (m.getName()) {
            case "getUniqueId" -> id;
            case "getName" -> name;
            case "getPlayerProfile" -> null;
            case "hashCode" -> System.identityHashCode(p);
            case "equals" -> p == a[0];
            case "toString" -> name;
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

    /** Headless ItemStack test double that forces PixelCanvas.itemHoverEvent() fallback extraction via Material/amount. */
    static final class StubItemStack extends ItemStack {
        private Material material;
        private int amount;

        StubItemStack(Material material, int amount) {
            super();
            this.material = material;
            this.amount = amount;
        }

        @Override public Material getType() { return material; }
        @Override public void setType(Material type) { this.material = type; }
        @Override public int getAmount() { return amount; }
        @Override public void setAmount(int amount) { this.amount = amount; }
        @Override public int getMaxStackSize() { return 64; }
        @Override public ItemMeta getItemMeta() { return null; }
        @Override public boolean hasItemMeta() { return false; }
        @Override public boolean setItemMeta(ItemMeta meta) { return false; }
        @Override public ItemStack clone() { return new StubItemStack(material, amount); }
        @Override public String toString() { return "StubItemStack{type=" + material + ", amount=" + amount + "}"; }
        @Override public int hashCode() { return Objects.hash(material, amount); }
        @Override public boolean equals(Object o) {
            return o instanceof StubItemStack other && material == other.material && amount == other.amount;
        }
        @Override public HoverEvent<HoverEvent.ShowItem> asHoverEvent(UnaryOperator<HoverEvent.ShowItem> op) {
            return null;
        }
    }

    static void assertNoRedundantNonRootStyleDefaults(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (root.has("extra")) for (JsonElement child : root.getAsJsonArray("extra")) checkNonRootNode(child);
    }

    private static void checkNonRootNode(JsonElement el) {
        if (!el.isJsonObject()) return;
        JsonObject obj = el.getAsJsonObject();
        if (obj.has("color")) assertNotEquals("white", obj.get("color").getAsString(), "Redundant color:white on non-root node: " + obj);
        if (obj.has("bold")) assertTrue(obj.get("bold").getAsBoolean(), "Redundant bold:false on non-root node: " + obj);
        if (obj.has("italic")) assertTrue(obj.get("italic").getAsBoolean(), "Redundant italic:false on non-root node: " + obj);
        if (obj.has("shadow_color")) assertNotEquals(0, obj.get("shadow_color").getAsInt(), "Redundant shadow_color:0 on non-root node: " + obj);
        if (obj.has("extra")) for (JsonElement c : obj.getAsJsonArray("extra")) checkNonRootNode(c);
    }

    /** Full Minecraft font-engine JSON simulator verifying every glyph existence, ascent<=height, zero spaces, and exact cursor conservation. */
    static final class FontSimulator {
        private final Map<String, Map<Character, Integer>> fontAdvances;

        private FontSimulator(Map<String, Map<Character, Integer>> fontAdvances) { this.fontAdvances = fontAdvances; }

        static FontSimulator fromPackZip(byte[] zipBytes) throws Exception {
            Map<String, byte[]> files = new LinkedHashMap<>();
            try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
                for (ZipEntry e; (e = zis.getNextEntry()) != null; ) files.put(e.getName(), zis.readAllBytes());
            }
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

        private static String plainTextExcludingObjects(Component comp) {
            StringBuilder sb = new StringBuilder();
            appendPlainExcludingObjects(comp, sb);
            return sb.toString();
        }

        private static void appendPlainExcludingObjects(Component comp, StringBuilder sb) {
            if (comp instanceof TextComponent tc) sb.append(tc.content());
            for (Component child : comp.children()) appendPlainExcludingObjects(child, sb);
        }

        void verifyCanvas(PixelCanvas canvas, Component compiled) {
            String plain = plainTextExcludingObjects(compiled);
            assertFalse(plain.contains(" "), "Compiled plain_message must contain zero breakable ASCII spaces: " + plain);
            assertFalse(plain.contains("\r") || plain.contains("\t"), "Compiled plain_message must contain zero \\r or \\t");

            assertInvariant05(compiled, false);

            int expectedLines = Math.max(0, (canvas.height() - 1) / DialogFonts.LINE_HEIGHT) + 1;
            List<Integer> lineCursors = new ArrayList<>();
            List<Boolean> lineNonEmpty = new ArrayList<>();
            lineCursors.add(0); lineNonEmpty.add(false);
            walk(compiled, null, false, false, lineCursors, lineNonEmpty);

            assertEquals(expectedLines, lineCursors.size(), "Line count mismatch");
            for (int i = 0; i < lineCursors.size(); i++) {
                if (lineNonEmpty.get(i)) {
                    assertEquals(canvas.width(), lineCursors.get(i),
                        "Cursor conservation violated on line " + i + ": expected " + canvas.width() + ", got " + lineCursors.get(i));
                }
            }
        }

        /** INV-05: clickable/hoverable text runs and ObjectComponents must never fuse space-font glyphs or children. */
        static void assertInvariant05(Component comp, boolean inheritedClickHover) {
            boolean clickHover = inheritedClickHover || comp.style().clickEvent() != null || comp.style().hoverEvent() != null;
            if (comp instanceof TextComponent tc && clickHover) {
                assertFalse(containsFusedSpaceGlyph(tc.content()),
                    "INV-05 violated: ClickEvent/HoverEvent component contains fused space-font glyphs: " + tc.content());
            }
            if (comp instanceof ObjectComponent oc) {
                assertTrue(oc.children().isEmpty(), "INV-05 violated: ObjectComponent must not contain children");
                assertFalse(containsSpaceGlyph(String.valueOf(oc.contents())),
                    "INV-05 violated: ObjectComponent contents contain space-font glyphs");
                assertFalse(containsSpaceGlyph(PlainTextComponentSerializer.plainText().serialize(oc)),
                    "INV-05 violated: ObjectComponent serialized text contains space-font glyphs");
            }
            for (Component child : comp.children()) assertInvariant05(child, clickHover);
        }

        private void walk(Component comp, String inheritedFont, boolean inheritedBold, boolean inheritedClickHover,
                          List<Integer> cursors, List<Boolean> nonEmpty) {
            String font = comp.style().font() != null ? comp.style().font().asString() : inheritedFont;
            boolean bold = comp.style().decoration(net.kyori.adventure.text.format.TextDecoration.BOLD)
                == net.kyori.adventure.text.format.TextDecoration.State.TRUE || (comp.style().decoration(net.kyori.adventure.text.format.TextDecoration.BOLD)
                == net.kyori.adventure.text.format.TextDecoration.State.NOT_SET && inheritedBold);
            boolean clickHover = inheritedClickHover || comp.style().clickEvent() != null || comp.style().hoverEvent() != null;
            if (comp instanceof TextComponent tc && !tc.content().isEmpty()) {
                String text = tc.content();
                if (clickHover) assertFalse(containsFusedSpaceGlyph(text), "INV-05 violated: space glyph fused into click/hover component: " + text);
                for (int i = 0; i < text.length(); i++) {
                    char ch = text.charAt(i);
                    if (ch == '\n') { cursors.add(0); nonEmpty.add(false); continue; }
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
            if (comp instanceof ObjectComponent oc) {
                assertTrue(oc.children().isEmpty(), "INV-05 violated: ObjectComponent must not contain children");
                assertFalse(containsSpaceGlyph(String.valueOf(oc.contents())), "INV-05 violated: ObjectComponent contains space glyphs");
                int idx = cursors.size() - 1;
                cursors.set(idx, cursors.get(idx) + PixelCanvas.OBJECT_ADVANCE);
                nonEmpty.set(idx, true);
            }
            for (Component child : comp.children()) walk(child, font, bold, clickHover, cursors, nonEmpty);
        }
    }
}
