package dev.kowa.dialogapi;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.PlaceholderApiBridge;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.PackIO;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.dialogapi.platform.DialogPlatform;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Logger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Phase 3 Wave 3A comprehensive unit/integration tests for HiDPI sprites, 9-slice, smooth bars, wrapped text, SubCanvas, history, placeholders, condition AST, UX actions, and repeat templating. */
class Phase3AuthoringTest {

    // ---------- 1. HiDPI / scaled sprites ----------

    @Test
    void hiDpiScaledSpritesExactAdvanceMathRegistrarAndYaml(@TempDir Path tmpDir) throws Exception {
        BufferedImage parityImg = PackIO.roundedBox(32, 32, 0xFF112233, 0xFF445566, 0xFF223344);
        BufferedImage down2 = PackIO.roundedBox(64, 32, 0xFF112233, 0xFF445566, 0xFF223344);
        BufferedImage up2 = PackIO.roundedBox(16, 8, 0xFF112233, 0xFF445566, 0xFF223344);
        BufferedImage sparse = sparseImage(30, 10, 10);
        BufferedImage nonInt = PackIO.roundedBox(40, 30, 0xFF112233, 0xFF445566, 0xFF223344);
        BufferedImage wideSrc = PackIO.roundedBox(400, 32, 0xFF112233, 0xFF445566, 0xFF223344);
        BufferedImage wideDisp = PackIO.roundedBox(400, 32, 0xFF112233, 0xFF445566, 0xFF223344);
        BufferedImage tall = PackIO.roundedBox(64, 400, 0xFF112233, 0xFF445566, 0xFF223344);
        BufferedImage transparent = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        BufferedImage tinyH = PackIO.solidRect(16, 4, 0xFF44AAFF);

        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(a -> {
                a.registerStandaloneScaled("h_parity", parityImg, null, 32, 0);
                a.registerStandaloneScaled("h_down2", down2, null, 16, 0);
                a.registerStandaloneScaled("h_up2", up2, null, 16, 0);
                a.registerStandaloneScaled("h_sparse", sparse, null, 10, 0);
                a.registerStandaloneScaled("h_nonint", nonInt, null, 17, 0);
                a.registerStandaloneScaled("h_wide_src", wideSrc, null, 16, 0);
                a.registerStandaloneScaled("h_wide_disp", wideDisp, null, 64, 0);
                a.registerStandaloneScaled("h_tall", tall, null, 40, 0);
                a.registerStandaloneScaled("h_transparent", transparent, null, 16, 0);
                a.registerStandaloneScaled("h_tiny", tinyH, null, 3, 0);
            }), Map.of());
        SpriteAtlas atlas = built.atlas();

        SpriteAtlas.Sprite parity = atlas.get("h_parity");
        assertEquals(32, parity.width());
        assertEquals(32, parity.height());
        assertEquals(32, parity.cellHeight());
        assertEquals(SpriteAtlas.computeAdvance(parityImg), parity.advance(), "1:1 scaled sprite must match unscaled advance");
        assertEquals(expectedScaledAdvance(parityImg, 32), parity.advance());

        SpriteAtlas.Sprite down = atlas.get("h_down2");
        assertEquals(32, down.width());
        assertEquals(16, down.height());
        assertEquals(16, down.cellHeight());
        assertEquals(33, down.advance(), "2x downscale of full-width 64px source is (int)(0.5 + 64*0.5) + 1 = 33");
        assertEquals(expectedScaledAdvance(down2, 16), down.advance());

        SpriteAtlas.Sprite up = atlas.get("h_up2");
        assertEquals(32, up.width());
        assertEquals(16, up.height());
        assertEquals(16, up.cellHeight());
        assertEquals(33, up.advance(), "0.5x source -> 2x upscale of full-width 16px source is 33");
        assertEquals(expectedScaledAdvance(up2, 16), up.advance());

        SpriteAtlas.Sprite transparentSprite = atlas.get("h_transparent");
        assertEquals(1, transparentSprite.advance(), "Fully transparent sprite must have advance 1");
        assertEquals(1, expectedScaledAdvance(transparent, 16));

        SpriteAtlas.Sprite sparseSprite = atlas.get("h_sparse");
        assertEquals(30, sparseSprite.width());
        assertEquals(10, sparseSprite.height());
        assertEquals(11, sparseSprite.advance(), "10 opaque columns at scale 1 -> (int)(0.5 + 10) + 1 = 11");
        assertEquals(expectedScaledAdvance(sparse, 10), sparseSprite.advance());

        SpriteAtlas.Sprite nonIntSprite = atlas.get("h_nonint");
        assertEquals(23, nonIntSprite.width());
        assertEquals(17, nonIntSprite.height());
        assertEquals(24, nonIntSprite.advance(), "Non-integer ratio rounds with Mojang's formula");
        assertEquals(expectedScaledAdvance(nonInt, 17), nonIntSprite.advance());

        SpriteAtlas.Sprite wideSrcSprite = atlas.get("h_wide_src");
        assertEquals(200, wideSrcSprite.width());
        assertEquals(16, wideSrcSprite.height());
        assertEquals(16, wideSrcSprite.cellHeight());
        assertEquals(2, wideSrcSprite.sliceCols(), "400px source width requires multi-column slicing");
        assertEquals(201, wideSrcSprite.advance());
        assertEquals(expectedScaledAdvance(wideSrc, 16), wideSrcSprite.advance());

        SpriteAtlas.Sprite wideDispSprite = atlas.get("h_wide_disp");
        assertEquals(800, wideDispSprite.width());
        assertEquals(64, wideDispSprite.height());
        assertEquals(64, wideDispSprite.cellHeight());
        assertEquals(4, wideDispSprite.sliceCols(), "800px display width requires 4 glyph columns");
        assertEquals(801, wideDispSprite.advance());
        assertEquals(expectedScaledAdvance(wideDisp, 64), wideDispSprite.advance());

        SpriteAtlas.Sprite tallSprite = atlas.get("h_tall");
        assertEquals(41, tallSprite.image().getWidth());
        assertEquals(256, tallSprite.image().getHeight(), "Tall >256px source must be downsampled to 256px height");
        assertEquals(40, tallSprite.height());
        assertEquals(40, tallSprite.cellHeight());
        assertEquals(6, tallSprite.width());
        assertEquals(expectedScaledAdvance(tallSprite.image(), 40), tallSprite.advance());

        SpriteAtlas.Sprite tinySprite = atlas.get("h_tiny");
        assertEquals(3, tinySprite.height(), "Requested displayHeight remains the logical height");
        assertEquals(8, tinySprite.cellHeight(), "displayHeight < 8 must clamp cellHeight to 8");
        assertEquals(32, tinySprite.width());
        assertEquals(33, tinySprite.advance(), "Clamped cellHeight=8 produces scale 2 on a 4px-tall source");
        assertEquals(expectedScaledAdvance(tinyH, 8), tinySprite.advance());

        // Verify provider JSON height/ascent and the full font simulator over all scaled sprites.
        Map<String, byte[]> files = unzip(built.zipBytes());
        JsonObject y0 = JsonParser.parseString(new String(files.get("assets/dialogapi/font/y0.json"), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject tinyProvider = null;
        for (JsonElement pe : y0.getAsJsonArray("providers")) {
            JsonObject p = pe.getAsJsonObject();
            if ("bitmap".equals(p.get("type").getAsString()) && "dialogapi:gui/h_tiny.png".equals(p.get("file").getAsString())) tinyProvider = p;
        }
        assertNotNull(tinyProvider, "tiny sprite provider missing from y0.json");
        assertEquals(8, tinyProvider.get("height").getAsInt());
        assertTrue(tinyProvider.get("ascent").getAsInt() <= tinyProvider.get("height").getAsInt(), "INV-06: ascent must be <= height");

        PixelCanvas scaledCanvas = new PixelCanvas(atlas, 992, 80);
        String[] scaledIds = {"h_parity", "h_down2", "h_up2", "h_sparse", "h_nonint", "h_wide_src", "h_wide_disp", "h_tall", "h_transparent", "h_tiny"};
        for (String id : scaledIds) scaledCanvas.drawSprite(id, 0, 0, 0xFFFFFF);
        CanvasAndFontPropertiesTest.FontSimulator sim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());
        sim.verifyCanvas(scaledCanvas, scaledCanvas.compile());

        // Invalid scales / display heights rejected.
        SpriteAtlas bad = new SpriteAtlas();
        BufferedImage ok = PackIO.solidRect(16, 16, 0xFFFFFFFF);
        assertThrows(IllegalArgumentException.class, () -> bad.registerStandaloneScaled("bad_s0", ok, null, 0.0d));
        assertThrows(IllegalArgumentException.class, () -> bad.registerStandaloneScaled("bad_sn", ok, null, -2.0d));
        assertThrows(IllegalArgumentException.class, () -> bad.registerStandaloneScaled("bad_snan", ok, null, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> bad.registerStandaloneScaled("bad_sinf", ok, null, Double.POSITIVE_INFINITY));
        for (int badDh : new int[]{0, -1, -100, 361, 1000}) {
            assertThrows(IllegalArgumentException.class, () -> bad.registerStandaloneScaled("bad_dh_" + badDh, ok, null, badDh));
        }
        assertThrows(IllegalArgumentException.class, () -> bad.registerStandaloneScaled("bad_null", null, null, 16));
        assertThrows(IllegalArgumentException.class, () -> bad.registerStandaloneScaled("bad_cached", (PackIO.CachedPng) null, 16));

        // AssetRegistrar.standaloneScaled & standalonePngScaled
        SpriteAtlas regAtlas = new SpriteAtlas();
        DialogEngine.AssetRegistrar registrar = new DialogEngine.AssetRegistrar(regAtlas, new LinkedHashMap<>());
        BufferedImage card = PackIO.roundedBox(24, 12, 0xFF112233, 0xFF445566, 0xFF223344);
        assertSame(registrar, registrar.standaloneScaled("ar_dh", card, 24, 0));
        assertSame(registrar, registrar.standaloneScaled("ar_scale", card, 2.0, 0));
        assertSame(registrar, registrar.standalonePngScaled(DialogFonts.class, "/assets/micro_caps.png", "ar_png_dh", 16, 0));
        assertSame(registrar, registrar.standalonePngScaled(DialogFonts.class, "/assets/micro_caps.png", "ar_png_scale", 0.5, 0));
        assertEquals(24, regAtlas.get("ar_dh").height());
        assertEquals(48, regAtlas.get("ar_dh").width());
        assertEquals(24, regAtlas.get("ar_scale").height());
        assertEquals(48, regAtlas.get("ar_scale").width());
        assertEquals(16, regAtlas.get("ar_png_dh").height());
        assertEquals(16, regAtlas.get("ar_png_dh").cellHeight());
        assertEquals(64, regAtlas.get("ar_png_dh").width());
        assertEquals(16, regAtlas.get("ar_png_scale").height());
        assertEquals(64, regAtlas.get("ar_png_scale").width());
        assertTrue(regAtlas.isBoundAtY(regAtlas.get("ar_dh"), 0));
        assertTrue(regAtlas.isBoundAtY(regAtlas.get("ar_png_scale"), 0));

        // YAML inline sprites with display-height and scale
        YamlMenu inlineMenu = YamlMenu.load(new StringReader("""
            id: inline_hidpi
            width: 160
            height: 80
            sprites:
              - id: y_dh
                width: 16
                height: 8
                shape: rounded_box
                fill: "#112233"
                border: "#445566"
                sheen: "#223344"
                display-height: 24
              - id: y_scale
                width: 12
                height: 6
                shape: solid_rect
                fill: "#AA0000"
                scale: 2
            elements:
              - { type: sprite, sprite: y_dh, x: 8, y: 4 }
              - { type: sprite, sprite: y_scale, x: 60, y: 4 }
            """), "inline_hidpi");
        SpriteAtlas inlineAtlas = new SpriteAtlas();
        inlineMenu.contributeToAtlas(inlineAtlas);
        SpriteAtlas.Sprite ydh = inlineAtlas.get("y_dh");
        assertEquals(24, ydh.height());
        assertEquals(24, ydh.cellHeight());
        assertEquals(48, ydh.width());
        assertEquals(expectedScaledAdvance(ydh.image(), 24), ydh.advance());
        SpriteAtlas.Sprite ysc = inlineAtlas.get("y_scale");
        assertEquals(16, ysc.height());
        assertEquals(16, ysc.cellHeight());
        assertEquals(24, ysc.width());
        assertEquals(expectedScaledAdvance(ysc.image(), 16), ysc.advance());
        ResourcePackBuilder.BuiltPack inlineBuilt = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(inlineMenu::contributeToAtlas), Map.of());
        PixelCanvas inlineCanvas = inlineMenu.render(inlineBuilt.atlas(), Map.of());
        CanvasAndFontPropertiesTest.FontSimulator inlineSim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(inlineBuilt.zipBytes());
        inlineSim.verifyCanvas(inlineCanvas, inlineCanvas.compile());

        for (String badYaml : new String[]{
            "id: bad_dh0\nwidth: 100\nheight: 60\nsprites:\n  - id: x\n    display-height: 0\n",
            "id: bad_dh361\nwidth: 100\nheight: 60\nsprites:\n  - id: x\n    display-height: 361\n",
            "id: bad_sc0\nwidth: 100\nheight: 60\nsprites:\n  - id: x\n    scale: 0\n",
            "id: bad_scneg\nwidth: 100\nheight: 60\nsprites:\n  - id: x\n    scale: -1\n",
            "id: bad_scnan\nwidth: 100\nheight: 60\nsprites:\n  - id: x\n    scale: \"NaN\"\n",
            "id: bad_scbig\nwidth: 100\nheight: 60\nsprites:\n  - id: x\n    width: 16\n    height: 8\n    scale: 100\n"
        }) {
            assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader(badYaml), "bad_inline"), "Invalid inline scaling accepted:\n" + badYaml);
        }
    }

    // ---------- 2. 9-slice panels ----------

    @Test
    void nineSlicePixelFidelityRegistrationAndYaml(@TempDir Path tmpDir) throws Exception {
        BufferedImage src = patternedSource(12, 12);
        int L = 2, T = 3, R = 4, B = 2;
        int sw = 12, sh = 12, midW = sw - L - R, midH = sh - T - B;

        // Pixel-exact PackIO.nineSlice: corners 1:1, edges tiled, center tiled.
        int tw = 30, th = 25;
        BufferedImage out = PackIO.nineSlice(src, tw, th, L, T, R, B);
        assertEquals(tw, out.getWidth());
        assertEquals(th, out.getHeight());
        for (int y = 0; y < th; y++) {
            for (int x = 0; x < tw; x++) {
                int expected;
                if (x < L && y < T) expected = src.getRGB(x, y);
                else if (x >= tw - R && y < T) expected = src.getRGB(sw - R + (x - (tw - R)), y);
                else if (x < L && y >= th - B) expected = src.getRGB(x, sh - B + (y - (th - B)));
                else if (x >= tw - R && y >= th - B) expected = src.getRGB(sw - R + (x - (tw - R)), sh - B + (y - (th - B)));
                else if (y < T) expected = src.getRGB(L + ((x - L) % midW), y);
                else if (y >= th - B) expected = src.getRGB(L + ((x - L) % midW), sh - B + (y - (th - B)));
                else if (x < L) expected = src.getRGB(x, T + ((y - T) % midH));
                else if (x >= tw - R) expected = src.getRGB(sw - R + (x - (tw - R)), T + ((y - T) % midH));
                else expected = src.getRGB(L + ((x - L) % midW), T + ((y - T) % midH));
                assertEquals(expected, out.getRGB(x, y), "nineSlice pixel mismatch at " + x + "," + y);
            }
        }

        // Tight target dimensions smaller than border sums are handled without throwing.
        BufferedImage tight = assertDoesNotThrow(() -> PackIO.nineSlice(src, 4, 3, L, T, R, B));
        assertEquals(4, tight.getWidth());
        assertEquals(3, tight.getHeight());
        // dl=2, dr=2, dt=3, db=0
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 4; x++) {
                int expected = x < 2 ? src.getRGB(x, y) : src.getRGB(sw - 2 + (x - 2), y);
                assertEquals(expected, tight.getRGB(x, y), "tight nineSlice pixel mismatch at " + x + "," + y);
            }
        }
        BufferedImage one = assertDoesNotThrow(() -> PackIO.nineSlice(src, 1, 1, L, T, R, B));
        assertEquals(1, one.getWidth());
        assertEquals(1, one.getHeight());
        assertEquals(src.getRGB(0, 0), one.getRGB(0, 0));
        assertDoesNotThrow(() -> PackIO.nineSlice(src, 1, 10, L, T, R, B));
        assertDoesNotThrow(() -> PackIO.nineSlice(src, 10, 1, L, T, R, B));

        // Invalid PackIO.nineSlice borders / targets rejected.
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(null, 10, 10, 1, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(src, 0, 10, 1, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(src, 10, 0, 1, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(src, 10, 10, -1, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(src, 10, 10, 1, -1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(src, 10, 10, 1, 1, -1, 1));
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(src, 10, 10, 1, 1, 1, -1));
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(src, 10, 10, 7, 0, 7, 0));
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(src, 10, 10, 0, 8, 0, 8));
        BufferedImage onePx = PackIO.solidRect(1, 1, 0xFFFFFFFF);
        assertThrows(IllegalArgumentException.class, () -> PackIO.nineSlice(onePx, 4, 4, 1, 1, 1, 1));

        // SpriteAtlas.registerNineSlice + AssetRegistrar.nineSlice/nineSliceBox
        SpriteAtlas atlas = new SpriteAtlas();
        SpriteAtlas.NineSlice ns = atlas.registerNineSlice("ns_a", src, L, T, R, B);
        assertEquals(L, ns.borderL());
        assertEquals(T, ns.borderT());
        assertEquals(R, ns.borderR());
        assertEquals(B, ns.borderB());
        assertSame(ns, atlas.getNineSlice("ns_a"));
        assertSame(ns, atlas.getNineSliceOrNull("ns_a"));
        assertEquals(2, ns.tl().width());
        assertEquals(3, ns.tl().height());
        assertEquals(6, ns.t().width());
        assertEquals(3, ns.t().height());
        assertEquals(4, ns.tr().width());
        assertEquals(2, ns.l().width());
        assertEquals(7, ns.l().height());
        assertEquals(6, ns.c().width());
        assertEquals(7, ns.c().height());
        assertEquals(4, ns.r().width());
        assertEquals(2, ns.bl().height());
        assertEquals(6, ns.b().width());
        assertEquals(4, ns.br().width());
        assertEquals(2, ns.br().height());
        assertTrue(ns.tl().glyph().length() == 1);
        assertThrows(IllegalArgumentException.class, () -> atlas.registerNineSlice("ns_a", src, L, T, R, B), "Duplicate nine-slice id must be rejected");
        assertThrows(IllegalArgumentException.class, () -> atlas.registerNineSlice("ns_null", null, 1, 1, 1, 1));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerNineSlice("ns_bad", src, 7, 0, 7, 0));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerNineSlice("ns_bad2", src, -1, 0, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> atlas.getNineSlice("missing"));
        assertNull(atlas.getNineSliceOrNull("missing"));

        SpriteAtlas regAtlas = new SpriteAtlas();
        DialogEngine.AssetRegistrar reg = new DialogEngine.AssetRegistrar(regAtlas, new LinkedHashMap<>());
        assertSame(reg, reg.nineSlice("ar_ns", src, L, T, R, B));
        assertNotNull(regAtlas.getNineSlice("ar_ns"));
        assertSame(reg, reg.nineSlice("ar_ns_png", DialogFonts.class, "/assets/micro_caps.png", 4, 4, 4, 4));
        assertEquals(4, regAtlas.getNineSlice("ar_ns_png").borderL());
        assertNotNull(regAtlas.getNineSlice("ar_ns_png").c());
        assertSame(reg, reg.nineSliceBox("ar_box", src, 32, 20, L, T, R, B, 5, 9));
        SpriteAtlas.Sprite box = regAtlas.get("ar_box");
        assertEquals(32, box.width());
        assertEquals(20, box.height());
        assertTrue(box.standalone());
        assertTrue(regAtlas.isBoundAtY(box, 5));
        assertTrue(regAtlas.isBoundAtY(box, 9));
        BufferedImage expectedBox = PackIO.nineSlice(src, 32, 20, L, T, R, B);
        for (int y = 0; y < 20; y++) for (int x = 0; x < 32; x++) {
            assertEquals(expectedBox.getRGB(x, y), box.image().getRGB(x, y), "AssetRegistrar.nineSliceBox pixel mismatch at " + x + "," + y);
        }
        assertSame(reg, reg.nineSliceBox("ar_box_png", DialogFonts.class, "/assets/micro_caps.png", 24, 16, 4, 4, 4, 4, 3));
        assertTrue(regAtlas.isBoundAtY(regAtlas.get("ar_box_png"), 3));

        // YAML shape: nine_slice standalone baked
        YamlMenu bakedMenu = YamlMenu.load(new StringReader("""
            id: ns_baked
            width: 120
            height: 60
            sprites:
              - id: ns_panel
                shape: nine_slice
                width: 32
                height: 24
                border: 4
                fill: "#112233"
                sheen: "#161A26"
                border-color: "#445566"
            elements:
              - { type: sprite, sprite: ns_panel, x: 8, y: 8 }
            """), "ns_baked");
        SpriteAtlas bakedAtlas = new SpriteAtlas();
        bakedMenu.contributeToAtlas(bakedAtlas);
        SpriteAtlas.Sprite baked = bakedAtlas.get("ns_panel");
        assertTrue(baked.standalone());
        assertEquals(32, baked.width());
        assertEquals(24, baked.height());
        assertNull(bakedAtlas.getNineSliceOrNull("ns_panel"), "width+height specified without register-slices must not register a dynamic nine-slice");
        BufferedImage base16 = PackIO.roundedBox(16, 16, 0xFF112233, 0xFF445566, 0xFF161A26);
        BufferedImage expectedBaked = PackIO.nineSlice(base16, 32, 24, 4, 4, 4, 4);
        for (int y = 0; y < 24; y++) for (int x = 0; x < 32; x++) {
            assertEquals(expectedBaked.getRGB(x, y), baked.image().getRGB(x, y), "YAML baked nine-slice pixel mismatch at " + x + "," + y);
        }

        // YAML shape: nine_slice with source + register-slices true + type: nine_slice element
        YamlMenu sourceMenu = YamlMenu.load(new StringReader("""
            id: ns_source
            width: 160
            height: 90
            sprites:
              - id: ns_src
                shape: rounded_box
                width: 24
                height: 24
                fill: "#223344"
                border: "#556677"
                sheen: "#334455"
              - id: ns_sliced
                shape: nine_slice
                source: ns_src
                border-left: 6
                border-top: 6
                border-right: 6
                border-bottom: 6
                width: 48
                height: 36
                register-slices: true
            elements:
              - { type: nine_slice, sprite: ns_sliced, x: 8, y: 8, width: 48, height: 36, tint: "#FF8844" }
            """), "ns_source");
        ResourcePackBuilder.BuiltPack sourceBuilt = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(sourceMenu::contributeToAtlas), Map.of());
        SpriteAtlas sourceAtlas = sourceBuilt.atlas();
        SpriteAtlas.Sprite slicedBaked = sourceAtlas.get("ns_sliced");
        assertEquals(48, slicedBaked.width());
        assertEquals(36, slicedBaked.height());
        assertTrue(slicedBaked.standalone());
        SpriteAtlas.NineSlice sliced = sourceAtlas.getNineSlice("ns_sliced");
        assertEquals(6, sliced.borderL());
        assertEquals(6, sliced.borderT());
        assertEquals(6, sliced.borderR());
        assertEquals(6, sliced.borderB());
        assertEquals(12, sliced.c().width());
        assertEquals(12, sliced.c().height());
        BufferedImage sourceBase = sourceAtlas.get("ns_src").image();
        BufferedImage expectedSliced = PackIO.nineSlice(sourceBase, 48, 36, 6, 6, 6, 6);
        for (int y = 0; y < 36; y++) for (int x = 0; x < 48; x++) {
            assertEquals(expectedSliced.getRGB(x, y), slicedBaked.image().getRGB(x, y), "YAML source nine-slice pixel mismatch at " + x + "," + y);
        }
        PixelCanvas sourceCanvas = sourceMenu.render(sourceAtlas, Map.of());
        CanvasAndFontPropertiesTest.FontSimulator sourceSim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(sourceBuilt.zipBytes());
        sourceSim.verifyCanvas(sourceCanvas, sourceCanvas.compile());
        CanvasAndFontPropertiesTest.assertNoRedundantNonRootStyleDefaults(GsonComponentSerializer.gson().serialize(sourceCanvas.compile()));

        // Auto register-slices when width/height omitted
        YamlMenu autoMenu = YamlMenu.load(new StringReader("""
            id: ns_auto_menu
            width: 120
            height: 60
            sprites:
              - { id: ns_src2, width: 20, height: 20 }
              - { id: ns_auto, shape: nine_slice, source: ns_src2, border: 5 }
            """), "ns_auto_menu");
        SpriteAtlas autoAtlas = new SpriteAtlas();
        autoMenu.contributeToAtlas(autoAtlas);
        assertNotNull(autoAtlas.getOrNull("ns_auto"));
        assertEquals(16, autoAtlas.get("ns_auto").width());
        assertEquals(16, autoAtlas.get("ns_auto").height());
        assertNotNull(autoAtlas.getNineSliceOrNull("ns_auto"));
        assertEquals(5, autoAtlas.getNineSlice("ns_auto").borderL());

        // Invalid YAML nine-slice borders rejected at load
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader(
            "id: bad_ns\nwidth: 100\nheight: 60\nsprites:\n  - { id: x, shape: nine_slice, border-left: 10, border-right: 10 }\n"), "bad_ns"));
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader(
            "id: bad_ns2\nwidth: 100\nheight: 60\nsprites:\n  - { id: x, shape: nine_slice, border: -1 }\n"), "bad_ns2"));
    }

    @Test
    void nineSliceDrawBoundsUnboundYAndFontSimulation() throws Exception {
        BufferedImage src = patternedSource(12, 12);
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(a -> {
                a.registerNineSlice("panel", src, 4, 4, 4, 4);
                a.registerIconYRange(0, 79);
            }), Map.of());
        SpriteAtlas atlas = built.atlas();
        PixelCanvas canvas = new PixelCanvas(atlas, 140, 80);
        assertDoesNotThrow(() -> {
            canvas.drawNineSlice("panel", 8, 6, 3, 4, 0xFFFFFF);      // tight < borderL+borderR and borderT+borderB
            canvas.drawNineSlice("panel", 20, 6, 4, 3, 0xFF00FF);
            canvas.drawNineSlice("panel", 40, 6, 80, 30, 0x00FF00);
            canvas.drawNineSlice("panel", 8, 44, 100, 30, 0x0000FF);
            canvas.drawNineSlice("panel", 116, 44, 2, 2, 0xFFFF00);
        });
        CanvasAndFontPropertiesTest.FontSimulator sim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());
        sim.verifyCanvas(canvas, canvas.compile());
        CanvasAndFontPropertiesTest.assertNoRedundantNonRootStyleDefaults(GsonComponentSerializer.gson().serialize(canvas.compile()));

        // Bounds rejection
        assertThrows(IllegalArgumentException.class, () -> canvas.drawNineSlice("panel", 0, -1, 20, 20, 0xFFFFFF));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawNineSlice("panel", 0, 80, 20, 20, 0xFFFFFF));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawNineSlice("panel", 0, 0, 0, 20, 0xFFFFFF));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawNineSlice("panel", 0, 0, 20, 0, 0xFFFFFF));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawNineSlice("missing", 0, 10, 20, 20, 0xFFFFFF));

        // Unbound Y rejection
        SpriteAtlas unboundAtlas = new SpriteAtlas();
        unboundAtlas.registerNineSlice("panel2", src, 4, 4, 4, 4);
        PixelCanvas unboundCanvas = new PixelCanvas(unboundAtlas, 100, 60);
        assertThrows(IllegalArgumentException.class, () -> unboundCanvas.drawNineSlice("panel2", 10, 10, 20, 20, 0xFFFFFF),
            "drawNineSlice must reject unbound piece Y coordinates");
    }

    // ---------- 3. Smooth progress bars ----------

    @Test
    void smoothProgressBarsEdgeCasesClampingAndYaml(@TempDir Path tmpDir) throws Exception {
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(a -> {
                a.registerSmoothBarIcons();
                a.registerIconYRange(0, 39);
            }), Map.of());
        SpriteAtlas atlas = built.atlas();
        CanvasAndFontPropertiesTest.FontSimulator sim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());

        PixelCanvas probe = new PixelCanvas(atlas, 160, 20);
        assertThrows(IllegalArgumentException.class, () -> probe.drawSmoothBar(0, 0, 0, 4, 0.5, 0xFFFFFF, 0x000000));
        assertThrows(IllegalArgumentException.class, () -> probe.drawSmoothBar(0, 0, -1, 4, 0.5, 0xFFFFFF, 0x000000));
        assertThrows(IllegalArgumentException.class, () -> probe.drawSmoothBar(0, 0, 10, 0, 0.5, 0xFFFFFF, 0x000000));
        assertThrows(IllegalArgumentException.class, () -> probe.drawSmoothBar(0, 0, 10, -1, 0.5, 0xFFFFFF, 0x000000));
        assertThrows(IllegalArgumentException.class, () -> probe.drawSmoothBar(0, -1, 10, 4, 0.5, 0xFFFFFF, 0x000000));
        assertThrows(IllegalArgumentException.class, () -> probe.drawSmoothBar(0, 20, 10, 4, 0.5, 0xFFFFFF, 0x000000));

        SpriteAtlas unboundAtlas = new SpriteAtlas();
        unboundAtlas.registerSmoothBarIcons();
        unboundAtlas.registerIconYs(0, 1);
        PixelCanvas unboundCanvas = new PixelCanvas(unboundAtlas, 100, 20);
        assertThrows(IllegalArgumentException.class, () -> unboundCanvas.drawSmoothBar(0, 5, 10, 2, 0.5, 0xFFFFFF, 0x000000));
        assertThrows(IllegalArgumentException.class, () -> unboundCanvas.drawSmoothBar(0, 5, 10, 2, 0.0, 0xFFFFFF, -1),
            "Zero-fill transparent-background smooth bar must still reject unbound Y");

        // Progress clamping: <0 and NaN -> 0, >1 -> 1
        String sigZero = smoothBarSignature(atlas, 0.0);
        assertEquals(sigZero, smoothBarSignature(atlas, -0.5));
        assertEquals(sigZero, smoothBarSignature(atlas, -100.0));
        assertEquals(sigZero, smoothBarSignature(atlas, Double.NaN));
        String sigOne = smoothBarSignature(atlas, 1.0);
        assertEquals(sigOne, smoothBarSignature(atlas, 1.5));
        assertEquals(sigOne, smoothBarSignature(atlas, 100.0));
        assertNotEquals(sigZero, sigOne);

        // Background skipped when bgRgb < 0
        PixelCanvas fillOnly = new PixelCanvas(atlas, 160, 20);
        fillOnly.drawSmoothBar(4, 4, 64, 6, 0.5, 0xFF0000, -1);
        PixelCanvas withBg = new PixelCanvas(atlas, 160, 20);
        withBg.drawSmoothBar(4, 4, 64, 6, 0.5, 0xFF0000, 0x000000);
        assertTrue(countSpriteGlyphs(fillOnly.compile()) < countSpriteGlyphs(withBg.compile()),
            "bgRgb < 0 must skip background sprite draws");
        PixelCanvas zeroNoBg = new PixelCanvas(atlas, 160, 20);
        zeroNoBg.drawSmoothBar(4, 4, 64, 6, 0.0, 0xFF0000, -1);
        assertEquals(new PixelCanvas(atlas, 160, 20).fastSignature(), zeroNoBg.fastSignature(),
            "Zero progress with no background must emit no sprite draws");
        sim.verifyCanvas(fillOnly, fillOnly.compile());
        sim.verifyCanvas(withBg, withBg.compile());

        // Arbitrary widths and heights across 1..250 / 1..12
        int[] widths = {1, 3, 17, 63, 100, 155};
        int[] heights = {1, 2, 4, 5, 6, 8, 10};
        for (int w : widths) {
            for (int h : heights) {
                PixelCanvas c = new PixelCanvas(atlas, 170, 16);
                c.drawSmoothBar(2, 2, w, h, ((w + h) % 11) / 10.0, 0xFF8800, 0x112233);
                Component compiled = c.compile();
                sim.verifyCanvas(c, compiled);
                CanvasAndFontPropertiesTest.assertNoRedundantNonRootStyleDefaults(GsonComponentSerializer.gson().serialize(compiled));
            }
        }

        // YAML type: smooth_bar (fill/tint/bg/background/when) and type: bar width vs legacy 10-segment bar
        YamlMenu menu = YamlMenu.load(new StringReader("""
            id: sbars
            width: 220
            height: 120
            elements:
              - { type: smooth_bar, x: 6, y: 4, width: 100, height: 6, value: 50, total: 100, fill: "#FF0000", bg: "#000000" }
              - { type: smooth_bar, x: 6, y: 14, width: 63, height: 4, value: 80, total: 100, tint: "#00FF00", background: "#111111", when: "show == true" }
              - { type: smooth_bar, x: 6, y: 22, width: 30, height: 2, value: 10, total: 100, bg: none, when: "show == false" }
              - { type: smooth_bar, x: 6, y: 30, width: 50, height: 5, value: 25, total: 100 }
              - { type: bar, x: 6, y: 40, width: 100, height: 6, value: 5, total: 10, tint: "#ABCDEF", bg: "#222222" }
              - { type: bar, x: 6, y: 50, value: 5, total: 10, tint: "#52D17B" }
            """), "sbars");
        ResourcePackBuilder.BuiltPack yamlBuilt = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(menu::contributeToAtlas), Map.of());
        SpriteAtlas yamlAtlas = yamlBuilt.atlas();
        CanvasAndFontPropertiesTest.FontSimulator yamlSim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(yamlBuilt.zipBytes());

        PixelCanvas renderedTrue = menu.render(yamlAtlas, Map.of("show", true));
        PixelCanvas expectedTrue = new PixelCanvas(yamlAtlas, 220, 120);
        expectedTrue.drawSmoothBar(6, 4, 100, 6, 0.5, 0xFF0000, 0x000000);
        expectedTrue.drawSmoothBar(6, 14, 63, 4, 0.8, 0x00FF00, 0x111111);
        expectedTrue.drawSmoothBar(6, 30, 50, 5, 0.25, 0x52D17B, -1);
        expectedTrue.drawSmoothBar(6, 40, 100, 6, 0.5, 0xABCDEF, 0x222222);
        expectedTrue.drawBar(6, 50, 5, 10, 0x52D17B);
        assertEquals(expectedTrue.fastSignature(), renderedTrue.fastSignature(), "YAML smooth_bar/bar rendering mismatch (show=true)");
        yamlSim.verifyCanvas(renderedTrue, renderedTrue.compile());

        PixelCanvas renderedFalse = menu.render(yamlAtlas, Map.of("show", false));
        PixelCanvas expectedFalse = new PixelCanvas(yamlAtlas, 220, 120);
        expectedFalse.drawSmoothBar(6, 4, 100, 6, 0.5, 0xFF0000, 0x000000);
        expectedFalse.drawSmoothBar(6, 22, 30, 2, 0.1, 0x52D17B, -1);
        expectedFalse.drawSmoothBar(6, 30, 50, 5, 0.25, 0x52D17B, -1);
        expectedFalse.drawSmoothBar(6, 40, 100, 6, 0.5, 0xABCDEF, 0x222222);
        expectedFalse.drawBar(6, 50, 5, 10, 0x52D17B);
        assertEquals(expectedFalse.fastSignature(), renderedFalse.fastSignature(), "YAML smooth_bar when=false rendering mismatch");
        yamlSim.verifyCanvas(renderedFalse, renderedFalse.compile());

        for (String badYaml : new String[]{
            "id: bad_sb1\nwidth: 100\nheight: 50\nelements:\n  - { type: smooth_bar, x: 0, y: 0, width: 0, height: 4 }\n",
            "id: bad_sb2\nwidth: 100\nheight: 50\nelements:\n  - { type: smooth_bar, x: 0, y: 0, width: 10, height: 0 }\n",
            "id: bad_sb3\nwidth: 100\nheight: 50\nelements:\n  - { type: smooth_bar, x: 0, y: 0, width: 10, height: 4, total: 0 }\n",
            "id: bad_sb4\nwidth: 100\nheight: 50\nelements:\n  - { type: bar, x: 0, y: 0, width: 0, height: 4 }\n",
            "id: bad_sb5\nwidth: 100\nheight: 50\nelements:\n  - { type: bar, x: 0, y: 0, value: 5, total: 0 }\n"
        }) {
            assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader(badYaml), "bad_sb"), "Invalid smooth/bar YAML accepted:\n" + badYaml);
        }
    }

    // ---------- 4. Wrapped text & micro truncation ----------

    @Test
    void wrappedTextAndMicroTruncationEdgeCasesAndYaml(@TempDir Path tmpDir) throws Exception {
        assertEquals("", DialogFonts.truncateMicro(null, 50));
        assertEquals("", DialogFonts.truncateMicro("ABC", 0));
        assertEquals("", DialogFonts.truncateMicro("ABC", -5));
        assertEquals("ABC", DialogFonts.truncateMicro("abc", 100));
        String trunc = DialogFonts.truncateMicro("ABCDEFGHIJKLMNOPQRSTUVWXYZ", 12);
        assertTrue(DialogFonts.measureMicro(trunc) <= 12);
        assertTrue(trunc.endsWith(".."));
        assertEquals(trunc, DialogFonts.truncateMicro(trunc, 12));
        assertEquals(List.of("ABC", "", "DEF"), DialogFonts.wrapMicro("abc\n\ndef", 40));
        assertEquals(List.of("ABC DEF"), DialogFonts.wrapMicro("abc def", 100));
        List<String> longWord = DialogFonts.wrapMicro("A".repeat(200), 20);
        assertTrue(longWord.size() > 1);
        for (String line : longWord) assertTrue(DialogFonts.measureMicro(line) <= 20);
        assertEquals(List.of(), DialogFonts.wrapMicro(null, 20));
        assertThrows(IllegalArgumentException.class, () -> DialogFonts.wrapMicro("abc", 0));
        assertThrows(IllegalArgumentException.class, () -> DialogFonts.wrapMicro("abc", -1));

        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(), Map.of());
        SpriteAtlas atlas = built.atlas();
        CanvasAndFontPropertiesTest.FontSimulator sim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());

        // drawWrappedText returns line counts, respects maxLines, stops safely before height
        String text = "one two three four five six seven eight nine ten";
        List<String> expectedLines = DialogFonts.wrap(text, 50, false);
        assertTrue(expectedLines.size() > 2);
        PixelCanvas c = new PixelCanvas(atlas, 200, 60);
        int drawn = c.drawWrappedText(text, 10, 5, 50, 10, 2, 0xFFAABB, false, true, PixelCanvas.Align.LEFT);
        assertEquals(2, drawn);
        PixelCanvas expected = new PixelCanvas(atlas, 200, 60);
        for (int i = 0; i < 2; i++) expected.drawText(expectedLines.get(i), 10, 5 + i * 10, 0xFFAABB, false, true, PixelCanvas.Align.LEFT);
        assertEquals(expected.fastSignature(), c.fastSignature());
        sim.verifyCanvas(c, c.compile());

        PixelCanvas limit = new PixelCanvas(atlas, 200, 20);
        int drawnLimit = limit.drawWrappedText("alpha beta gamma delta epsilon zeta", 4, 12, 20, 9, 10, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
        assertEquals(1, drawnLimit, "Wrapped text must stop before y >= canvas height");
        PixelCanvas yBeyond = new PixelCanvas(atlas, 200, 20);
        assertEquals(0, yBeyond.drawWrappedText("abc", 4, 20, 50, 9, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT));
        assertEquals(0, yBeyond.drawWrappedText("abc", 4, 25, 50, 9, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT));
        assertEquals(0, yBeyond.drawWrappedText("abc", 4, 4, 50, 9, 0, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT));
        assertEquals(0, yBeyond.drawWrappedText("", 4, 4, 50, 9, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT));
        assertEquals(0, yBeyond.drawWrappedText(null, 4, 4, 50, 9, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT));
        assertThrows(IllegalArgumentException.class, () -> yBeyond.drawWrappedText("abc", 4, 4, 0, 9, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT));
        assertThrows(IllegalArgumentException.class, () -> yBeyond.drawWrappedText("abc", 4, 4, 50, 0, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT));
        assertThrows(IllegalArgumentException.class, () -> yBeyond.drawWrappedText("abc", 4, -1, 50, 9, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT));

        // drawWrappedMicro
        String mtext = "HELLO WORLD THIS IS A LONG MICRO TEXT LINE";
        List<String> mlines = DialogFonts.wrapMicro(mtext, 40);
        assertTrue(mlines.size() > 2);
        PixelCanvas mc = new PixelCanvas(atlas, 200, 60);
        int mdrawn = mc.drawWrappedMicro(mtext, 10, 5, 40, 7, 2, 0xFFAABB, true, PixelCanvas.Align.LEFT);
        assertEquals(2, mdrawn);
        PixelCanvas mexp = new PixelCanvas(atlas, 200, 60);
        for (int i = 0; i < 2; i++) mexp.drawMicro(mlines.get(i), 10, 5 + i * 7, 0xFFAABB, true, PixelCanvas.Align.LEFT);
        assertEquals(mexp.fastSignature(), mc.fastSignature());
        sim.verifyCanvas(mc, mc.compile());

        PixelCanvas mlimit = new PixelCanvas(atlas, 200, 14);
        int md2 = mlimit.drawWrappedMicro(mtext, 4, 8, 30, 7, 10, 0xFFFFFF, false, PixelCanvas.Align.LEFT);
        assertEquals(1, md2, "Wrapped micro must stop before y >= canvas height");
        PixelCanvas myBeyond = new PixelCanvas(atlas, 200, 20);
        assertEquals(0, myBeyond.drawWrappedMicro("ABC", 4, 20, 30, 7, 2, 0xFFFFFF, false, PixelCanvas.Align.LEFT));
        assertEquals(0, myBeyond.drawWrappedMicro("ABC", 4, 4, 30, 7, 0, 0xFFFFFF, false, PixelCanvas.Align.LEFT));
        assertEquals(0, myBeyond.drawWrappedMicro("", 4, 4, 30, 7, 2, 0xFFFFFF, false, PixelCanvas.Align.LEFT));
        assertEquals(0, myBeyond.drawWrappedMicro(null, 4, 4, 30, 7, 2, 0xFFFFFF, false, PixelCanvas.Align.LEFT));
        assertThrows(IllegalArgumentException.class, () -> myBeyond.drawWrappedMicro("ABC", 4, 4, 0, 7, 2, 0xFFFFFF, false, PixelCanvas.Align.LEFT));
        assertThrows(IllegalArgumentException.class, () -> myBeyond.drawWrappedMicro("ABC", 4, 4, 30, 0, 2, 0xFFFFFF, false, PixelCanvas.Align.LEFT));
        assertThrows(IllegalArgumentException.class, () -> myBeyond.drawWrappedMicro("ABC", 4, -1, 30, 7, 2, 0xFFFFFF, false, PixelCanvas.Align.LEFT));

        // YAML type: text wrap + line-height + max-lines; micro max-width truncation
        YamlMenu menu = YamlMenu.load(new StringReader("""
            id: wraptext
            width: 240
            height: 100
            elements:
              - type: text
                text: "alpha beta gamma delta epsilon zeta eta theta iota kappa"
                x: 8
                y: 6
                max-width: 80
                wrap: true
                line-height: 12
                max-lines: 3
              - type: text
                text: "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
                x: 8
                y: 50
                micro: true
                max-width: 10
              - type: text
                text: "lowercase micro text to wrap"
                x: 8
                y: 66
                micro: true
                wrap: true
                max-width: 40
                line-height: 7
                max-lines: 2
            """), "wraptext");
        ResourcePackBuilder.BuiltPack yamlBuilt = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(menu::contributeToAtlas), Map.of());
        SpriteAtlas yamlAtlas = yamlBuilt.atlas();
        PixelCanvas rendered = menu.render(yamlAtlas, Map.of());
        PixelCanvas yamlExpected = new PixelCanvas(yamlAtlas, 240, 100);
        String t1 = "alpha beta gamma delta epsilon zeta eta theta iota kappa";
        List<String> l1 = DialogFonts.wrap(t1, 80, false);
        for (int i = 0; i < Math.min(3, l1.size()); i++) {
            yamlExpected.drawText(l1.get(i), 8, 6 + i * 12, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        }
        yamlExpected.drawMicro(DialogFonts.truncateMicro("ABCDEFGHIJKLMNOPQRSTUVWXYZ", 10), 8, 50, 0xF4F6FA, true, PixelCanvas.Align.LEFT);
        List<String> l3 = DialogFonts.wrapMicro("lowercase micro text to wrap", 40);
        for (int i = 0; i < Math.min(2, l3.size()); i++) {
            yamlExpected.drawMicro(l3.get(i), 8, 66 + i * 7, 0xF4F6FA, true, PixelCanvas.Align.LEFT);
        }
        assertEquals(yamlExpected.fastSignature(), rendered.fastSignature(), "YAML wrapped/truncated text rendering mismatch");
        CanvasAndFontPropertiesTest.FontSimulator yamlSim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(yamlBuilt.zipBytes());
        yamlSim.verifyCanvas(rendered, rendered.compile());
        CanvasAndFontPropertiesTest.assertNoRedundantNonRootStyleDefaults(GsonComponentSerializer.gson().serialize(rendered.compile()));

        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader(
            "id: bad_wrap\nwidth: 100\nheight: 60\nelements:\n  - { type: text, text: hi, x: 0, y: 0, wrap: true, line-height: 0 }\n"), "bad_wrap"));
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader(
            "id: bad_wrap2\nwidth: 100\nheight: 60\nelements:\n  - { type: text, text: hi, x: 0, y: 0, wrap: true, max-lines: -1 }\n"), "bad_wrap2"));
    }

    // ---------- 5. Composable SubCanvas ----------

    @Test
    void subCanvasTranslationParityNestedOffsetsAndSignatureSensitivity() throws Exception {
        BufferedImage nineSrc = PackIO.roundedBox(16, 16, 0xFF112233, 0xFF445566, 0xFF223344);
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(a -> {
                a.registerNineSlice("ns", nineSrc, 4, 4, 4, 4);
                a.registerHitbox("hb", 32, 12, 0, 20);
                a.registerStandalone("spr", PackIO.roundedBox(24, 12, 0xFF334455, 0xFF556677, 0xFF223344), null, 0, 20);
                a.registerSmoothBarIcons();
                a.registerIconYRange(0, 80);
                a.registerBars(0, 20);
            }), Map.of());
        SpriteAtlas atlas = built.atlas();
        Player headPlayer = headPlayer(UUID.nameUUIDFromBytes("sub-head".getBytes(StandardCharsets.UTF_8)), "HeadPlayer");
        UUID headUuid = UUID.nameUUIDFromBytes("sub-uuid".getBytes(StandardCharsets.UTF_8));

        PixelCanvas direct = new PixelCanvas(atlas, 240, 160);
        PixelCanvas via = new PixelCanvas(atlas, 240, 160);
        PixelCanvas.SubCanvas outer = via.subCanvas(10, 10);
        PixelCanvas.SubCanvas inner = outer.subCanvas(5, 10); // total offset (15, 20)
        assertEquals(15, inner.offsetX());
        assertEquals(20, inner.offsetY());
        assertSame(via, inner.root());
        assertEquals(240, inner.width());
        assertEquals(160, inner.height());
        PixelCanvas.SubCanvas deep = inner.subCanvas(3, 4);
        assertEquals(18, deep.offsetX());
        assertEquals(24, deep.offsetY());

        direct.drawSprite("spr", 15 + 4, 20, 0xAABBCC);
        inner.drawSprite("spr", 4, 0, 0xAABBCC);
        direct.drawBar(15 + 60, 20, 7, 10, 0x52D17B);
        inner.drawBar(60, 0, 7, 10, 0x52D17B);
        direct.drawSmoothBar(15 + 90, 24, 40, 6, 0.5, 0xFF8800, 0x112233);
        inner.drawSmoothBar(90, 4, 40, 6, 0.5, 0xFF8800, 0x112233);
        direct.drawNineSlice("ns", 15 + 140, 20, 32, 24, 0xFFFFFF);
        inner.drawNineSlice("ns", 140, 0, 32, 24, 0xFFFFFF);
        direct.drawWrappedText("wrap me now", 25, 30, 50, 9, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
        inner.drawWrappedText("wrap me now", 10, 10, 50, 9, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
        direct.drawWrappedMicro("micro wrap", 25, 65, 40, 7, 2, 0xFFFFFF, false, PixelCanvas.Align.LEFT);
        inner.drawWrappedMicro("micro wrap", 10, 45, 40, 7, 2, 0xFFFFFF, false, PixelCanvas.Align.LEFT);
        direct.addHitbox(atlas.get("hb"), 15 + 30, 20, "act_hit", Component.text("Tip"));
        inner.addHitbox(atlas.get("hb"), 30, 0, "act_hit", Component.text("Tip"));
        direct.drawPlayerHead(headUuid, 175, 20, true);
        inner.drawPlayerHead(headUuid, 160, 0, true);
        direct.drawPlayerHead("Steve", 205, 30, false);
        inner.drawPlayerHead("Steve", 190, 10, false);
        direct.drawPlayerHead(headPlayer, 175, 40, true);
        inner.drawPlayerHead(headPlayer, 160, 20, true);
        direct.drawAtlasSprite(Key.key("minecraft", "block/stone"), 165, 20);
        inner.drawAtlasSprite(Key.key("minecraft", "block/stone"), 150, 0);
        direct.drawAtlasSprite(Key.key("custom", "atlas"), Key.key("custom", "gem"), 165, 40);
        inner.drawAtlasSprite(Key.key("custom", "atlas"), Key.key("custom", "gem"), 150, 20);

        assertEquals(direct.fastSignature(), via.fastSignature(), "Nested SubCanvas translation must match direct absolute draws");
        assertEquals(GsonComponentSerializer.gson().serialize(direct.compile()), GsonComponentSerializer.gson().serialize(via.compile()),
            "Nested SubCanvas compiled output must match direct absolute draws");

        assertEquals("act_hit", direct.hitTest(15 + 30 + 1, 20 + 1));
        assertEquals("act_hit", via.hitTest(15 + 30 + 1, 20 + 1));
        assertEquals("act_hit", via.hitTest(15 + 30 + 31, 20 + 11));
        assertNull(via.hitTest(15 + 30 - 1, 20 + 1));
        assertNull(via.hitTest(15 + 30 + 32, 20 + 1));
        assertNull(via.hitTest(2, 2));

        CanvasAndFontPropertiesTest.FontSimulator sim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());
        sim.verifyCanvas(via, via.compile());
        CanvasAndFontPropertiesTest.assertNoRedundantNonRootStyleDefaults(GsonComponentSerializer.gson().serialize(via.compile()));

        // fastSignature sensitivity for every SubCanvas-translated primitive
        UUID sigHead = UUID.nameUUIDFromBytes("sub-sig".getBytes(StandardCharsets.UTF_8));
        java.util.function.BiConsumer<PixelCanvas.SubCanvas, Integer> paint = (sc, mode) -> {
            sc.drawSprite("spr", 4, 0, mode == 1 ? 0x00FF00 : 0xFFFFFF);
            sc.drawSmoothBar(40, 4, 40, 6, mode == 2 ? 0.75 : 0.5, 0xFF8800, 0x112233);
            sc.drawNineSlice("ns", 100, 0, mode == 3 ? 40 : 32, 24, 0xFFFFFF);
            sc.drawWrappedText(mode == 4 ? "changed" : "wrap", 6, 30, 60, 9, 2, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
            sc.drawWrappedMicro(mode == 5 ? "changed micro" : "micro", 6, 55, 55, 7, 2, 0xFFFFFF, false, PixelCanvas.Align.LEFT);
            sc.addHitbox(atlas.get("hb"), 30, 0, mode == 6 ? "act2" : "act", Component.text("Tip"));
            sc.drawPlayerHead(sigHead, 140, 0, mode != 7);
            sc.drawAtlasSprite(mode == 8 ? Key.key("minecraft", "block/dirt") : Key.key("minecraft", "block/stone"), 170, 0);
        };
        java.util.function.Consumer<PixelCanvas> basePainter = canvas -> paint.accept(canvas.subCanvas(0, 0), 0);
        String baseSig = signatureOf(atlas, basePainter);
        assertEquals(baseSig, signatureOf(atlas, canvas -> paint.accept(canvas.subCanvas(3, 5).subCanvas(-3, -5), 0)));
        assertEquals(baseSig, signatureOf(atlas, basePainter));
        for (int mode = 1; mode <= 8; mode++) {
            final int m = mode;
            assertNotEquals(baseSig, signatureOf(atlas, canvas -> paint.accept(canvas.subCanvas(0, 0), m)),
                "fastSignature must change when SubCanvas primitive mode " + mode + " changes");
        }
    }

    // ---------- 6. Menu navigation stack ----------

    @Test
    void menuNavigationStackFacadeAndYamlActions(@TempDir Path tmpDir) throws Exception {
        Fixture fx = new Fixture(tmpDir);
        fx.engine.reloadAll();
        fx.engine.markPackLoaded(fx.pid, true);
        for (int i = 0; i <= 20; i++) {
            fx.engine.registerMenu("m" + i, ctx -> new PixelCanvas(ctx.atlas(), 120, 40), null, null, null,
                Map.of("menu", "m" + i), true);
        }
        Player p = fx.player;

        // Basic push/pop restores exact ID and shallow-copied state
        fx.engine.open(p, "m0", Map.of("x", "1"));
        assertEquals("m0", fx.engine.activeMenuId(p));
        assertEquals("1", fx.engine.sessionState(p).get("x"));
        fx.engine.pushMenu(p, "m1", Map.of("y", "2"));
        assertEquals("m1", fx.engine.activeMenuId(p));
        assertEquals(1, fx.engine.historyDepth(p));
        assertEquals("2", fx.engine.sessionState(p).get("y"));
        assertTrue(fx.engine.setSessionState(p, "x", "hacked"));
        assertTrue(fx.engine.setSessionState(p, "y", "mutated"));
        assertTrue(fx.engine.popMenu(p));
        assertEquals("m0", fx.engine.activeMenuId(p));
        assertEquals(0, fx.engine.historyDepth(p));
        Map<String, Object> restored = fx.engine.sessionState(p);
        assertEquals("1", restored.get("x"), "Snapshot must preserve state captured at push time");
        assertFalse(restored.containsKey("y"), "Pushed menu state must not leak into previous menu after pop");
        fx.engine.close(p);

        // Dynamic placeholder keys are not accidentally pinned after pop
        AtomicInteger score = new AtomicInteger(100);
        fx.engine.registerPlaceholder("score", (pl, key, st) -> score.get());
        fx.engine.open(p, "m0", Map.of());
        assertEquals(Integer.valueOf(100), fx.engine.sessionState(p).get("score"));
        fx.engine.pushMenu(p, "m1", null);
        assertEquals(1, fx.engine.historyDepth(p));
        score.set(200);
        assertTrue(fx.engine.popMenu(p));
        assertEquals("m0", fx.engine.activeMenuId(p));
        assertEquals(Integer.valueOf(200), fx.engine.sessionState(p).get("score"),
            "Dynamic placeholder keys must be refreshed after pop rather than pinned");
        fx.engine.close(p);

        // Max depth 16 drops oldest entries cleanly
        fx.engine.open(p, "m0", Map.of());
        for (int i = 1; i <= 20; i++) fx.engine.pushMenu(p, "m" + i);
        assertEquals("m20", fx.engine.activeMenuId(p));
        assertEquals(DialogEngine.MAX_HISTORY_DEPTH, fx.engine.historyDepth(p));
        assertEquals(16, fx.engine.historyDepth(p));
        for (int expected = 19; expected >= 4; expected--) {
            assertTrue(fx.engine.popMenu(p), "Expected history pop to restore m" + expected);
            assertEquals("m" + expected, fx.engine.activeMenuId(p));
        }
        assertEquals(0, fx.engine.historyDepth(p));
        assertEquals("m4", fx.engine.activeMenuId(p));

        // popMenu on empty stack closes dialog and returns false
        int closesBefore = fx.platform.closes;
        assertFalse(fx.engine.popMenu(p));
        assertEquals(closesBefore + 1, fx.platform.closes);
        assertNull(fx.engine.activeMenuId(p));
        assertEquals(0, fx.engine.historyDepth(p));

        // clearHistory leaves current session active
        fx.engine.open(p, "m0", Map.of("k", "v"));
        fx.engine.pushMenu(p, "m1", null);
        assertEquals(1, fx.engine.historyDepth(p));
        fx.engine.clearHistory(p);
        assertEquals(0, fx.engine.historyDepth(p));
        assertEquals("m1", fx.engine.activeMenuId(p));
        assertFalse(fx.engine.popMenu(p));
        assertNull(fx.engine.activeMenuId(p));

        // Unknown menu push throws without mutating stack
        fx.engine.open(p, "m0", Map.of("x", "1"));
        fx.engine.pushMenu(p, "m1", null);
        assertEquals(1, fx.engine.historyDepth(p));
        assertThrows(IllegalArgumentException.class, () -> fx.engine.pushMenu(p, "does_not_exist"));
        assertEquals(1, fx.engine.historyDepth(p), "Unknown push must not mutate history stack");
        assertEquals("m1", fx.engine.activeMenuId(p), "Unknown push must not change active session");
        assertThrows(IllegalArgumentException.class, () -> fx.engine.pushMenu(null, "m2"));
        assertThrows(IllegalArgumentException.class, () -> fx.engine.pushMenu(p, "   "));
        assertEquals(1, fx.engine.historyDepth(p));
        assertTrue(fx.engine.popMenu(p));
        assertEquals("m0", fx.engine.activeMenuId(p));

        // close() clears history
        fx.engine.open(p, "m0", null);
        fx.engine.pushMenu(p, "m1", null);
        assertEquals(1, fx.engine.historyDepth(p));
        fx.engine.close(p);
        assertEquals(0, fx.engine.historyDepth(p));
        assertNull(fx.engine.activeMenuId(p));

        // handlePlayerQuit() clears history + packLoaded
        fx.engine.markPackLoaded(fx.pid, true);
        fx.engine.open(p, "m0", null);
        fx.engine.pushMenu(p, "m1", null);
        assertEquals(1, fx.engine.historyDepth(p));
        fx.engine.handlePlayerQuit(p);
        assertEquals(0, fx.engine.historyDepth(p));
        assertNull(fx.engine.activeMenuId(p));

        // DialogAPI static facade delegates navigation methods
        DialogAPI.bind(fx.engine);
        try {
            DialogAPI.open(p, "m0", Map.of("s", "1"));
            DialogAPI.pushMenu(p, "m1", Map.of("t", "2"));
            assertEquals(1, DialogAPI.historyDepth(p));
            assertEquals("m1", DialogAPI.activeMenuId(p));
            assertTrue(DialogAPI.popMenu(p));
            assertEquals("m0", DialogAPI.activeMenuId(p));
            assertEquals("1", DialogAPI.sessionState(p).get("s"));
            DialogAPI.pushMenu(p, "m1");
            DialogAPI.clearHistory(p);
            assertEquals(0, DialogAPI.historyDepth(p));
            DialogAPI.close(p);
            assertNull(DialogAPI.activeMenuId(p));
        } finally {
            DialogAPI.bind(null);
        }

        // YAML push_menu:<id>, push:<id>, back actions end-to-end via handleClickAction
        writeMenu(fx, "push_src.yml", """
            id: push_src
            width: 120
            height: 40
            elements:
              - { type: hitbox, x: 0, y: 0, width: 32, height: 16, action: "push_menu:push_dst" }
              - { type: hitbox, x: 32, y: 0, width: 32, height: 16, action: "push:push_dst" }
            """);
        writeMenu(fx, "push_dst.yml", """
            id: push_dst
            width: 120
            height: 40
            elements:
              - { type: hitbox, x: 0, y: 0, width: 32, height: 16, action: "back" }
            """);
        fx.engine.reloadAll();
        fx.engine.markPackLoaded(fx.pid, true);
        fx.engine.open(p, "push_src", Map.of());
        assertTrue(fx.platform.lastCanvas.allowedActions().contains("push_menu:push_dst"));
        assertTrue(fx.platform.lastCanvas.allowedActions().contains("push:push_dst"));
        fx.engine.handleClickAction(p, "push_menu:push_dst");
        assertEquals("push_dst", fx.engine.activeMenuId(p));
        assertEquals(1, fx.engine.historyDepth(p));
        assertTrue(fx.platform.lastCanvas.allowedActions().contains("back"));
        fx.engine.handleClickAction(p, "back");
        assertEquals("push_src", fx.engine.activeMenuId(p));
        assertEquals(0, fx.engine.historyDepth(p));
        fx.engine.handleClickAction(p, "push:push_dst");
        assertEquals("push_dst", fx.engine.activeMenuId(p));
        assertEquals(1, fx.engine.historyDepth(p));
        fx.engine.handleClickAction(p, "back");
        assertEquals("push_src", fx.engine.activeMenuId(p));
        assertEquals(0, fx.engine.historyDepth(p));

        // shutdown() clears history cleanly
        fx.engine.pushMenu(p, "push_dst", null);
        assertEquals(1, fx.engine.historyDepth(p));
        fx.engine.shutdown();
        assertEquals(0, fx.engine.historyDepth(p));
        assertNull(fx.engine.activeMenuId(p));
    }

    // ---------- 7. PlaceholderProvider SPI + soft PlaceholderAPI ----------

    @Test
    void placeholderProviderSpiIsolationPinningAndLiveResolution(@TempDir Path tmpDir) throws Exception {
        Fixture fx = new Fixture(tmpDir);
        writeMenu(fx, "ph_static.yml", """
            id: ph_static
            width: 200
            height: 60
            elements:
              - { type: text, text: "{greeting}", x: 8, y: 6 }
            """);
        writeMenu(fx, "ph_live.yml", """
            id: ph_live
            width: 200
            height: 60
            elements:
              - { type: text, text: "Count {counter}", x: 8, y: 6 }
            """);
        writeMenu(fx, "ph_fault.yml", """
            id: ph_fault
            width: 200
            height: 60
            elements:
              - { type: text, text: "OK {ok}", x: 8, y: 6 }
            """);
        fx.engine.reloadAll();
        fx.engine.markPackLoaded(fx.pid, true);

        AtomicReference<Player> seenPlayer = new AtomicReference<>();
        AtomicReference<String> seenKey = new AtomicReference<>();
        AtomicReference<Map<String, Object>> seenState = new AtomicReference<>();
        fx.engine.registerPlaceholder("greeting", (player, key, state) -> {
            seenPlayer.set(player);
            seenKey.set(key);
            seenState.set(state == null ? null : new LinkedHashMap<>(state));
            return "Hello " + player.getName();
        });

        // Static render state resolution
        fx.engine.open(fx.player, "ph_static", Map.of());
        assertEquals("Hello Tester", fx.engine.sessionState(fx.player).get("greeting"));
        assertSame(fx.player, seenPlayer.get());
        assertEquals("greeting", seenKey.get());
        assertNotNull(seenState.get());
        assertTrue(seenState.get().containsKey("player"));
        String staticJson = GsonComponentSerializer.gson().serialize(fx.platform.lastCanvas.compile());
        assertTrue(staticJson.contains("Hello"));
        assertTrue(staticJson.contains("Tester"));

        // Explicit caller initialState keys must NOT be clobbered
        fx.engine.open(fx.player, "ph_static", Map.of("greeting", "Explicit"));
        assertEquals("Explicit", fx.engine.sessionState(fx.player).get("greeting"),
            "Explicit caller initialState must win over custom placeholders");
        String explicitJson = GsonComponentSerializer.gson().serialize(fx.platform.lastCanvas.compile());
        assertTrue(explicitJson.contains("Explicit"));
        assertFalse(explicitJson.contains("Hello"));

        // Live render state updates on refresh tick
        AtomicInteger counter = new AtomicInteger(1);
        fx.engine.registerPlaceholder("counter", (player, key, state) -> counter.get());
        fx.engine.openLive(fx.player, "ph_live", Map.of(), 5);
        assertEquals("ph_live", fx.engine.activeMenuId(fx.player));
        assertEquals(1, fx.engine.activeLiveSessionCount());
        assertEquals(Integer.valueOf(1), fx.engine.sessionState(fx.player).get("counter"));
        assertTrue(GsonComponentSerializer.gson().serialize(fx.platform.lastCanvas.compile()).contains("1"));
        counter.set(7);
        int showsBefore = fx.platform.shows;
        for (int i = 0; i < 5; i++) fx.engine.tickLiveSessions();
        assertTrue(fx.platform.shows > showsBefore, "Live tick must push updated frame for changed custom placeholder");
        assertEquals(Integer.valueOf(7), fx.engine.sessionState(fx.player).get("counter"));
        String liveJson = GsonComponentSerializer.gson().serialize(fx.platform.lastCanvas.compile());
        assertTrue(liveJson.contains("7"));
        fx.engine.close(fx.player);
        assertEquals(0, fx.engine.activeLiveSessionCount());

        // Faulty provider isolated safely, healthy providers still resolve
        fx.engine.registerPlaceholder("boom", (player, key, state) -> { throw new IllegalStateException("provider failure"); });
        fx.engine.registerPlaceholder("ok", (player, key, state) -> "OK");
        assertDoesNotThrow(() -> fx.engine.open(fx.player, "ph_fault", Map.of()));
        assertEquals("OK", fx.engine.sessionState(fx.player).get("ok"));
        assertFalse(fx.engine.sessionState(fx.player).containsKey("boom"));
        assertTrue(GsonComponentSerializer.gson().serialize(fx.platform.lastCanvas.compile()).contains("OK"));

        // unregisterPlaceholder & validation
        assertTrue(fx.engine.unregisterPlaceholder("ok"));
        assertFalse(fx.engine.unregisterPlaceholder("ok"));
        assertFalse(fx.engine.unregisterPlaceholder(null));
        assertFalse(fx.engine.unregisterPlaceholder("   "));
        assertFalse(fx.engine.placeholderKeys().contains("ok"));
        assertThrows(IllegalArgumentException.class, () -> fx.engine.registerPlaceholder("  ", (player, key, state) -> "x"));
        assertThrows(IllegalArgumentException.class, () -> fx.engine.registerPlaceholder(null, (player, key, state) -> "x"));
        assertThrows(IllegalArgumentException.class, () -> fx.engine.registerPlaceholder("nonnull", null));

        // unregisterAll(Plugin) owner cleanup removes only owned placeholders
        Plugin ownerOne = pluginStub("OwnerOne");
        Plugin ownerTwo = pluginStub("OwnerTwo");
        fx.engine.registerPlaceholder(ownerOne, "owned_a", (player, key, state) -> "A");
        fx.engine.registerPlaceholder(ownerOne, "owned_b", (player, key, state) -> "B");
        fx.engine.registerPlaceholder(ownerTwo, "other", (player, key, state) -> "O");
        fx.engine.registerPlaceholder("free", (player, key, state) -> "F");
        assertTrue(fx.engine.placeholderKeys().containsAll(List.of("owned_a", "owned_b", "other", "free")));
        int removed = fx.engine.unregisterAll(ownerOne);
        assertTrue(removed >= 2);
        Set<String> keysAfter = fx.engine.placeholderKeys();
        assertFalse(keysAfter.contains("owned_a"));
        assertFalse(keysAfter.contains("owned_b"));
        assertTrue(keysAfter.contains("other"));
        assertTrue(keysAfter.contains("free"));
        assertTrue(fx.engine.unregisterAll(ownerTwo) >= 1);
        assertFalse(fx.engine.placeholderKeys().contains("other"));
        assertTrue(fx.engine.placeholderKeys().contains("free"));
    }

    @Test
    void placeholderApiBridgeSoftNoopAndTestResolverInYaml(@TempDir Path tmpDir) throws Exception {
        Fixture fx = new Fixture(tmpDir);
        assertFalse(PlaceholderApiBridge.isAvailable(), "PlaceholderAPI must be absent in headless test JVM");
        assertEquals("Hi %player_name%", PlaceholderApiBridge.resolve(fx.player, "Hi %player_name%"));
        assertEquals("Hi %player_name%", PlaceholderApiBridge.resolve(null, "Hi %player_name%"));
        assertNull(PlaceholderApiBridge.resolve(fx.player, null));
        assertEquals("plain", PlaceholderApiBridge.resolve(fx.player, "plain"));

        writeMenu(fx, "papi_test.yml", """
            id: papi_test
            width: 220
            height: 120
            state-defaults:
              who: Tester
            elements:
              - type: text
                text: "Hi %papi_name% rank %papi_rank%"
                x: 6
                y: 4
              - type: hitbox
                x: 6
                y: 20
                width: 48
                height: 16
                action: noop
                tooltip: "Tip %papi_name% lvl %papi_level%"
              - type: text
                text: VISIBLE_PAPI
                x: 6
                y: 50
                when: "%papi_level% >= 40 && %papi_name% == 'Tester'"
              - type: text
                text: HIDDEN_PAPI
                x: 6
                y: 60
                when: "%papi_level% < 10"
              - type: text
                text: STATE_EQ_PAPI
                x: 6
                y: 70
                when: "who == '%papi_name%'"
            """);

        try {
            PlaceholderApiBridge.setTestResolver((player, text) -> text
                .replace("%papi_name%", player == null ? "Nobody" : player.getName())
                .replace("%papi_level%", "42")
                .replace("%papi_rank%", "VIP"));
            fx.engine.reloadAll();
            fx.engine.markPackLoaded(fx.pid, true);
            assertEquals("X Tester", PlaceholderApiBridge.resolve(fx.player, "X %papi_name%"));
            assertEquals("X Nobody", PlaceholderApiBridge.resolve(null, "X %papi_name%"));

            fx.engine.open(fx.player, "papi_test", Map.of());
            PixelCanvas canvas = fx.platform.lastCanvas;
            assertNotNull(canvas);
            Component compiled = canvas.compile();
            String json = GsonComponentSerializer.gson().serialize(compiled);
            assertTrue(json.contains("Hi"));
            assertTrue(json.contains("Tester"));
            assertTrue(json.contains("VIP"), "YAML text must resolve %papi_*% placeholders");
            assertTrue(json.contains("VISIBLE_PAPI"), "PAPI placeholder condition should evaluate true");
            assertTrue(json.contains("STATE_EQ_PAPI"), "State equality against PAPI literal should evaluate true");
            assertFalse(json.contains("HIDDEN_PAPI"), "False PAPI condition element must be skipped");
            List<String> hoverTexts = collectHoverTexts(compiled);
            assertTrue(hoverTexts.stream().anyMatch(t -> t.equals("Tip Tester lvl 42")),
                "YAML tooltip must resolve PAPI placeholders, got: " + hoverTexts);

            // Faulty resolver must be safely isolated
            PlaceholderApiBridge.setTestResolver((player, text) -> { throw new IllegalStateException("bad resolver"); });
            assertEquals("Keep %papi_name%", PlaceholderApiBridge.resolve(fx.player, "Keep %papi_name%"));
        } finally {
            PlaceholderApiBridge.setTestResolver(null);
        }
        assertEquals("Keep %papi_name%", PlaceholderApiBridge.resolve(fx.player, "Keep %papi_name%"),
            "Test resolver must be reset to null");
    }

    // ---------- 8. Richer YAML when: AST & UX actions ----------

    @Test
    void conditionAstPrecedenceComparisonsLegacyAndGuards() {
        assertNull(YamlMenu.Condition.parse(null));
        assertNull(YamlMenu.Condition.parse("   "));
        assertNull(YamlMenu.Condition.parse(""));

        YamlMenu.Condition eq = YamlMenu.Condition.parse("tab == 'home'");
        assertNotNull(eq);
        assertTrue(eq.test(Map.of("tab", "home")));
        assertTrue(eq.test(Map.of("tab", "HOME")), "String equality is case-insensitive");
        assertFalse(eq.test(Map.of("tab", "guide")));
        assertFalse(eq.test(Map.of()));
        assertEquals("tab", eq.key());
        assertTrue(eq.eq());
        assertEquals("home", eq.expected());

        YamlMenu.Condition neq = YamlMenu.Condition.parse("tab != 'home'");
        assertNotNull(neq);
        assertTrue(neq.test(Map.of("tab", "guide")));
        assertFalse(neq.test(Map.of("tab", "HOME")));

        YamlMenu.Condition range = YamlMenu.Condition.parse("level >= 10 && level < 20");
        assertNotNull(range);
        assertTrue(range.test(Map.of("level", 15)));
        assertTrue(range.test(Map.of("level", 10)));
        assertFalse(range.test(Map.of("level", 20)));
        assertFalse(range.test(Map.of("level", 9)));
        assertFalse(range.test(Map.of("level", "abc")), "Non-numeric comparisons must safely return false");
        assertFalse(range.test(Map.of()));

        YamlMenu.Condition negDec = YamlMenu.Condition.parse("temp < -5.5 && delta >= -0.25");
        assertNotNull(negDec);
        assertTrue(negDec.test(Map.of("temp", -10, "delta", 0.0)));
        assertTrue(negDec.test(Map.of("temp", -5.6, "delta", -0.25)));
        assertFalse(negDec.test(Map.of("temp", -5.5, "delta", 0.0)));
        assertFalse(negDec.test(Map.of("temp", -10, "delta", -0.3)));

        YamlMenu.Condition eqNum = YamlMenu.Condition.parse("x == 5");
        assertTrue(eqNum.test(Map.of("x", 5)));
        assertTrue(eqNum.test(Map.of("x", "5")));
        assertTrue(eqNum.test(Map.of("x", 5.0)));
        assertFalse(eqNum.test(Map.of("x", 5.5)));
        assertFalse(eqNum.test(Map.of("x", "abc")));

        YamlMenu.Condition neNum = YamlMenu.Condition.parse("x != 3");
        assertFalse(neNum.test(Map.of("x", 3)));
        assertTrue(neNum.test(Map.of("x", 4)));
        assertTrue(neNum.test(Map.of("x", "abc")));

        YamlMenu.Condition nonNumLt = YamlMenu.Condition.parse("level < 5");
        assertFalse(nonNumLt.test(Map.of("level", "abc")));
        assertFalse(nonNumLt.test(Map.of()));
        assertTrue(nonNumLt.test(Map.of("level", 4.9)));
        YamlMenu.Condition lte = YamlMenu.Condition.parse("level <= 10");
        assertTrue(lte.test(Map.of("level", 10)));
        assertTrue(lte.test(Map.of("level", 9.5)));
        assertFalse(lte.test(Map.of("level", 10.1)));
        assertFalse(lte.test(Map.of("level", "abc")));
        YamlMenu.Condition gt = YamlMenu.Condition.parse("level > 2.5");
        assertTrue(gt.test(Map.of("level", 2.6)));
        assertFalse(gt.test(Map.of("level", 2.5)));
        assertFalse(gt.test(Map.of("level", "abc")));

        YamlMenu.Condition boolTrue = YamlMenu.Condition.parse("flag == true");
        assertTrue(boolTrue.test(Map.of("flag", Boolean.TRUE)));
        assertTrue(boolTrue.test(Map.of("flag", "TRUE")));
        assertTrue(boolTrue.test(Map.of("flag", "true")));
        assertFalse(boolTrue.test(Map.of("flag", Boolean.FALSE)));
        assertFalse(boolTrue.test(Map.of("flag", "false")));
        assertFalse(boolTrue.test(Map.of()));

        YamlMenu.Condition boolFalse = YamlMenu.Condition.parse("flag == false");
        assertTrue(boolFalse.test(Map.of("flag", Boolean.FALSE)));
        assertTrue(boolFalse.test(Map.of("flag", "FALSE")));
        assertFalse(boolFalse.test(Map.of("flag", Boolean.TRUE)));
        assertFalse(boolFalse.test(Map.of("flag", "yes")));

        YamlMenu.Condition boolNe = YamlMenu.Condition.parse("flag != false");
        assertTrue(boolNe.test(Map.of("flag", Boolean.TRUE)));
        assertFalse(boolNe.test(Map.of("flag", Boolean.FALSE)));

        // Backwards-compatible constructor + BUG-11 Boolean.FALSE != "foo"
        YamlMenu.Condition legacy = new YamlMenu.Condition("flag", true, "foo");
        assertEquals("flag", legacy.key());
        assertTrue(legacy.eq());
        assertEquals("foo", legacy.expected());
        assertFalse(legacy.test(Map.of("flag", false)), "Boolean false must NOT match 'foo'");
        assertTrue(new YamlMenu.Condition("flag", true, "false").test(Map.of("flag", false)));
        assertFalse(new YamlMenu.Condition("flag", false, "false").test(Map.of("flag", false)));
        assertTrue(new YamlMenu.Condition("flag", false, "false").test(Map.of("flag", true)));
        assertTrue(new YamlMenu.Condition("tab", true, "HOME").test(Map.of("tab", "home")));

        // Bare truthy keys
        YamlMenu.Condition hasBound = YamlMenu.Condition.parse("has_bound");
        assertNotNull(hasBound);
        assertTrue(hasBound.test(Map.of("has_bound", Boolean.TRUE)));
        assertTrue(hasBound.test(Map.of("has_bound", "yes")));
        assertTrue(hasBound.test(Map.of("has_bound", 1)));
        assertTrue(hasBound.test(Map.of("has_bound", List.of("a"))));
        assertFalse(hasBound.test(Map.of("has_bound", Boolean.FALSE)));
        assertFalse(hasBound.test(Map.of("has_bound", "false")));
        assertFalse(hasBound.test(Map.of("has_bound", "0")));
        assertFalse(hasBound.test(Map.of("has_bound", "")));
        assertFalse(hasBound.test(Map.of("has_bound", 0)));
        assertFalse(hasBound.test(Map.of("has_bound", List.of())));
        assertFalse(hasBound.test(Map.of("has_bound", Map.of())));
        assertFalse(hasBound.test(Map.of()));
        assertEquals("has_bound", hasBound.key());
        assertTrue(hasBound.eq());
        assertEquals("true", hasBound.expected());

        YamlMenu.Condition notHas = YamlMenu.Condition.parse("!has_bound");
        assertNotNull(notHas);
        assertTrue(notHas.test(Map.of()));
        assertFalse(notHas.test(Map.of("has_bound", true)));
        assertNull(notHas.key());
        assertFalse(notHas.eq());

        // Precedence && binds tighter than ||
        YamlMenu.Condition prec = YamlMenu.Condition.parse("a || b && c");
        assertTrue(prec.test(Map.of("a", true, "b", false, "c", false)));
        assertFalse(prec.test(Map.of("a", false, "b", true, "c", false)));
        assertTrue(prec.test(Map.of("a", false, "b", true, "c", true)));
        YamlMenu.Condition paren = YamlMenu.Condition.parse("(a || b) && c");
        assertFalse(paren.test(Map.of("a", true, "b", false, "c", false)));
        assertTrue(paren.test(Map.of("a", false, "b", true, "c", true)));

        // Nested parentheses, unary !, double negation, braces
        YamlMenu.Condition nested = YamlMenu.Condition.parse("!(a && (b || !c))");
        assertFalse(nested.test(Map.of("a", true, "b", false, "c", false)));
        assertTrue(nested.test(Map.of("a", true, "b", false, "c", true)));
        assertTrue(YamlMenu.Condition.parse("!!a").test(Map.of("a", true)));
        assertFalse(YamlMenu.Condition.parse("!!a").test(Map.of("a", false)));
        YamlMenu.Condition braces = YamlMenu.Condition.parse("{level} >= 10 && {name} == 'Kowa'");
        assertTrue(braces.test(Map.of("level", 12, "name", "kowa")));
        assertFalse(braces.test(Map.of("level", 2, "name", "kowa")));
        assertFalse(braces.test(Map.of()));

        // Malformed / DoS guards
        List<String> malformed = List.of(
            "(a && b", "a && (b", "a && b)", "((a)", "()", "a && ()",
            "a &&", "a ||", "a ==", "a =", "!", "a && || b", "a | b", "a & b",
            "a == 'x", "{a", "a >", "a ** b", "a == 'x' extra"
        );
        for (String expr : malformed) {
            assertThrows(IllegalArgumentException.class, () -> YamlMenu.Condition.parse(expr),
                "Malformed condition must throw IllegalArgumentException: " + expr);
        }
        assertEquals(512, YamlMenu.Condition.MAX_EXPR_LENGTH);
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.Condition.parse("a".repeat(513)),
            "Conditions over 512 chars must be rejected");
        String sixteen = "(".repeat(16) + "a" + ")".repeat(16);
        YamlMenu.Condition nested16 = assertDoesNotThrow(() -> YamlMenu.Condition.parse(sixteen));
        assertNotNull(nested16);
        assertTrue(nested16.test(Map.of("a", true)));
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.Condition.parse("(".repeat(17) + "a" + ")".repeat(17)),
            "Conditions over 16 nesting depth must be rejected");
        assertNotNull(YamlMenu.Condition.parse("!".repeat(16) + "a"));
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.Condition.parse("!".repeat(17) + "a"));

        // Malformed YAML when: rejected at load time
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader("""
            id: bad_cond
            width: 120
            height: 40
            elements:
              - { type: text, text: hi, x: 0, y: 0, when: "(a && b" }
            """), "bad_cond"));
    }

    @Test
    void uxActionsSoundMessageAndActionbar(@TempDir Path tmpDir) throws Exception {
        Fixture fx = new Fixture(tmpDir);
        fx.engine.registerAssets("ux_assets", a -> a.hitbox("ux_hit", 16, 16, 0));
        fx.engine.reloadAll();
        fx.engine.markPackLoaded(fx.pid, true);

        String soundColon = "sound:minecraft:ui.button.click:3.5:0.1";
        String soundSpace = "sound:block.note_block.pling 0.5 1.5";
        String soundClampLow = "sound:block.anvil.land:-1:9";
        String msgAction = "message:<green>Hello {who} %papi_name%</green>";
        String msgShortAction = "msg:<bold>Msg {who} %papi_name%</bold>";
        String actionbarAction = "actionbar:<yellow>Stamina {player} %papi_name%</yellow>";

        fx.engine.registerMenu("ux", ctx -> {
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 220, 80);
            SpriteAtlas.Sprite hit = ctx.atlas().get("ux_hit");
            c.addHitbox(hit, 0, 0, soundColon, null);
            c.addHitbox(hit, 16, 0, soundSpace, null);
            c.addHitbox(hit, 32, 0, soundClampLow, null);
            c.addHitbox(hit, 48, 0, msgAction, null);
            c.addHitbox(hit, 64, 0, msgShortAction, null);
            c.addHitbox(hit, 80, 0, actionbarAction, null);
            return c;
        }, null, null, null, Map.of("who", "World"), true);
        fx.engine.open(fx.player, "ux", Map.of("who", "Alice"));
        PixelCanvas canvas = fx.platform.lastCanvas;
        assertNotNull(canvas);
        assertTrue(canvas.allowedActions().containsAll(List.of(soundColon, soundSpace, soundClampLow, msgAction, msgShortAction, actionbarAction)),
            "allowedActions missing UX action literals: " + canvas.allowedActions());

        try {
            PlaceholderApiBridge.setTestResolver((player, text) -> text.replace("%papi_name%", "PAPI_Alice"));
            fx.sounds.clear();
            fx.messages.clear();
            fx.actionbars.clear();

            fx.engine.handleClickAction(fx.player, soundColon);
            assertEquals(1, fx.sounds.size());
            assertEquals("minecraft:ui.button.click", fx.sounds.get(0).key());
            assertEquals(2.0f, fx.sounds.get(0).volume(), 1e-6f, "Volume 3.5 must clamp to 2.0");
            assertEquals(0.5f, fx.sounds.get(0).pitch(), 1e-6f, "Pitch 0.1 must clamp to 0.5");

            fx.engine.handleClickAction(fx.player, soundSpace);
            assertEquals(2, fx.sounds.size());
            SoundCall space = fx.sounds.get(1);
            assertEquals("block.note_block.pling", space.key());
            assertEquals(0.5f, space.volume(), 1e-6f);
            assertEquals(1.5f, space.pitch(), 1e-6f);

            fx.engine.handleClickAction(fx.player, soundClampLow);
            assertEquals(3, fx.sounds.size());
            SoundCall low = fx.sounds.get(2);
            assertEquals("block.anvil.land", low.key());
            assertEquals(0.0f, low.volume(), 1e-6f, "Negative volume must clamp to 0.0");
            assertEquals(2.0f, low.pitch(), 1e-6f, "Pitch 9 must clamp to 2.0");

            fx.engine.handleClickAction(fx.player, msgAction);
            assertEquals(1, fx.messages.size());
            Component message = fx.messages.get(0);
            assertEquals("Hello Alice PAPI_Alice", plain(message));
            assertTrue(hasColor(message, NamedTextColor.GREEN), "MiniMessage <green> tag must be applied");
            assertFalse(GsonComponentSerializer.gson().serialize(message).contains("<green>"));

            fx.engine.handleClickAction(fx.player, msgShortAction);
            assertEquals(2, fx.messages.size());
            Component shortMessage = fx.messages.get(1);
            assertEquals("Msg Alice PAPI_Alice", plain(shortMessage));
            assertTrue(hasBold(shortMessage), "MiniMessage <bold> tag must be applied");

            fx.engine.handleClickAction(fx.player, actionbarAction);
            assertEquals(1, fx.actionbars.size());
            Component actionbar = fx.actionbars.get(0);
            assertEquals("Stamina Tester PAPI_Alice", plain(actionbar));
            assertTrue(hasColor(actionbar, NamedTextColor.YELLOW), "MiniMessage <yellow> tag must be applied to actionbar");
        } finally {
            PlaceholderApiBridge.setTestResolver(null);
        }
    }

    // ---------- 9. YAML repeat templating ----------

    @Test
    void repeatTemplatingPaginationWhenAndAtlasBinding(@TempDir Path tmpDir) throws Exception {
        Fixture fx = new Fixture(tmpDir);
        writeMenu(fx, "rep_list.yml", """
            id: rep_list
            width: 220
            height: 160
            elements:
              - type: repeat
                items: "{list}"
                columns: 2
                dx: 80
                dy: 14
                offset-x: 8
                offset-y: 10
                elements:
                  - { type: text, text: "{index}:{item}", x: 0, y: 0 }
            """);
        writeMenu(fx, "rep_maps.yml", """
            id: rep_maps
            width: 240
            height: 160
            elements:
              - type: repeat
                items: "{list}"
                columns: 2
                dx: 110
                dy: 20
                offset-x: 10
                offset-y: 10
                elements:
                  - { type: text, text: "{item.name}:{item.cost}", x: 0, y: 0 }
            """);
        writeMenu(fx, "rep_count.yml", """
            id: rep_count
            width: 220
            height: 180
            elements:
              - type: repeat
                count: 5
                columns: 3
                dx: 60
                dy: 30
                offset-x: 10
                offset-y: 12
                elements:
                  - { type: text, text: "C{index}", x: 0, y: 0 }
            """);
        writeMenu(fx, "rep_page.yml", """
            id: rep_page
            width: 220
            height: 160
            elements:
              - type: repeat
                items: "{list}"
                columns: 1
                dx: 0
                dy: 12
                offset-x: 8
                offset-y: 8
                offset: "{offset}"
                limit: "{limit}"
                elements:
                  - { type: text, text: "{index}:{item}", x: 0, y: 0 }
            """);
        writeMenu(fx, "rep_cap.yml", """
            id: rep_cap
            width: 200
            height: 60
            elements:
              - type: repeat
                items: "{list}"
                limit: 500
                columns: 1
                dx: 0
                dy: 0
                elements:
                  - { type: hitbox, x: 0, y: 0, width: 16, height: 16, action: "pick:{item}" }
            """);
        writeMenu(fx, "rep_when.yml", """
            id: rep_when
            width: 220
            height: 120
            elements:
              - type: repeat
                items: "a,b,c"
                when: "show_outer == true"
                columns: 1
                dx: 0
                dy: 14
                offset-x: 6
                offset-y: 6
                elements:
                  - { type: text, text: "ITEM_{item}", x: 0, y: 0, when: "{item} != 'b'" }
                  - { type: text, text: "SECOND_{item}", x: 60, y: 0 }
            """);
        writeMenu(fx, "rep_grid.yml", """
            id: rep_grid
            width: 240
            height: 140
            sprites:
              - id: rep_cell
                shape: solid_rect
                width: 16
                height: 16
                fill: "#3366CC"
            elements:
              - type: repeat
                items: "{list}"
                columns: 2
                dx: 100
                dy: 30
                offset-x: 10
                offset-y: 10
                elements:
                  - { type: sprite, sprite: rep_cell, x: 0, y: 0, tint: "#FFFFFF" }
                  - { type: bar, x: 20, y: 4, value: 5, total: 10, tint: "#52D17B" }
                  - { type: smooth_bar, x: 60, y: 6, width: 24, height: 6, value: 50, total: 100, fill: "#FFAA00", bg: "#222222" }
                  - type: hitbox
                    x: 0
                    y: 0
                    width: 32
                    height: 16
                    action: "cell:{index}"
                    tooltip: "Cell {item}"
            """);
        fx.engine.reloadAll();
        fx.engine.markPackLoaded(fx.pid, true);
        SpriteAtlas atlas = fx.engine.atlas();

        // List<String>
        Map<String, Object> listState = Map.of("list", List.of("alpha", "beta", "gamma", "delta"));
        PixelCanvas listCanvas = openForCanvas(fx, "rep_list", listState);
        PixelCanvas listExpected = new PixelCanvas(atlas, 220, 160);
        listExpected.drawText("0:alpha", 8, 10, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        listExpected.drawText("1:beta", 88, 10, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        listExpected.drawText("2:gamma", 8, 24, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        listExpected.drawText("3:delta", 88, 24, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        assertEquals(listExpected.fastSignature(), listCanvas.fastSignature(), "repeat List<String> templating mismatch");

        // Comma-separated string
        PixelCanvas commaCanvas = openForCanvas(fx, "rep_list", Map.of("list", "one, two , three"));
        PixelCanvas commaExpected = new PixelCanvas(atlas, 220, 160);
        commaExpected.drawText("0:one", 8, 10, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        commaExpected.drawText("1:two", 88, 10, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        commaExpected.drawText("2:three", 8, 24, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        assertEquals(commaExpected.fastSignature(), commaCanvas.fastSignature(), "repeat comma-separated string templating mismatch");

        // List<Map<String,Object>> with {item.name}/{item.cost}
        Map<String, Object> mapState = Map.of("list", List.of(
            Map.of("name", "Ruby", "cost", 10),
            Map.of("name", "Gold", "cost", 5),
            Map.of("name", "Iron", "cost", 2)
        ));
        PixelCanvas mapCanvas = openForCanvas(fx, "rep_maps", mapState);
        PixelCanvas mapExpected = new PixelCanvas(atlas, 240, 160);
        mapExpected.drawText("Ruby:10", 10, 10, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        mapExpected.drawText("Gold:5", 120, 10, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        mapExpected.drawText("Iron:2", 10, 30, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        assertEquals(mapExpected.fastSignature(), mapCanvas.fastSignature(), "repeat List<Map> {item.x} templating mismatch");

        // count: mode with columns/dx/dy/offset-x/offset-y
        PixelCanvas countCanvas = openForCanvas(fx, "rep_count", Map.of());
        PixelCanvas countExpected = new PixelCanvas(atlas, 220, 180);
        countExpected.drawText("C0", 10, 12, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        countExpected.drawText("C1", 70, 12, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        countExpected.drawText("C2", 130, 12, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        countExpected.drawText("C3", 10, 42, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        countExpected.drawText("C4", 70, 42, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        assertEquals(countExpected.fastSignature(), countCanvas.fastSignature(), "repeat count grid mismatch");

        // Dynamic pagination offset/limit
        Map<String, Object> pageState = Map.of(
            "list", List.of("i0", "i1", "i2", "i3", "i4", "i5"),
            "offset", 2, "limit", 3);
        PixelCanvas pageCanvas = openForCanvas(fx, "rep_page", pageState);
        PixelCanvas pageExpected = new PixelCanvas(atlas, 220, 160);
        pageExpected.drawText("2:i2", 8, 8, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        pageExpected.drawText("3:i3", 8, 20, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        pageExpected.drawText("4:i4", 8, 32, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        assertEquals(pageExpected.fastSignature(), pageCanvas.fastSignature(), "repeat dynamic pagination mismatch");

        // Negative offset clamps to 0; limit 0 / offset past end produce empty canvas
        PixelCanvas negOffset = openForCanvas(fx, "rep_page", Map.of("list", List.of("i0", "i1", "i2"), "offset", -5, "limit", 2));
        PixelCanvas negExpected = new PixelCanvas(atlas, 220, 160);
        negExpected.drawText("0:i0", 8, 8, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        negExpected.drawText("1:i1", 8, 20, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        assertEquals(negExpected.fastSignature(), negOffset.fastSignature());
        String emptySig = new PixelCanvas(atlas, 220, 160).fastSignature();
        assertEquals(emptySig, openForCanvas(fx, "rep_page", Map.of("list", List.of("i0", "i1"), "offset", 0, "limit", 0)).fastSignature());
        assertEquals(emptySig, openForCanvas(fx, "rep_page", Map.of("list", List.of("i0", "i1"), "offset", 100, "limit", 10)).fastSignature());

        // Safe cap at 128 items
        List<String> bigList = new ArrayList<>();
        for (int i = 0; i < 200; i++) bigList.add("i" + i);
        PixelCanvas capCanvas = openForCanvas(fx, "rep_cap", Map.of("list", bigList));
        Set<String> capActions = capCanvas.allowedActions();
        long pickCount = capActions.stream().filter(a -> a.startsWith("pick:")).count();
        assertEquals(128, pickCount, "repeat must cap rendered items at MAX_REPEAT_ITEMS=128");
        assertTrue(capActions.contains("pick:i0"));
        assertTrue(capActions.contains("pick:i127"));
        assertFalse(capActions.contains("pick:i128"));
        assertFalse(capActions.contains("pick:i199"));

        // when: on outer repeat and inner nested elements
        PixelCanvas hiddenRepeat = openForCanvas(fx, "rep_when", Map.of("show_outer", false));
        assertEquals(new PixelCanvas(atlas, 220, 120).fastSignature(), hiddenRepeat.fastSignature(),
            "Outer repeat when:false must skip all rows");
        PixelCanvas shownRepeat = openForCanvas(fx, "rep_when", Map.of("show_outer", true));
        PixelCanvas whenExpected = new PixelCanvas(atlas, 220, 120);
        whenExpected.drawText("ITEM_a", 6, 6, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        whenExpected.drawText("SECOND_a", 66, 6, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        whenExpected.drawText("SECOND_b", 66, 20, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        whenExpected.drawText("ITEM_c", 6, 34, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        whenExpected.drawText("SECOND_c", 66, 34, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        assertEquals(whenExpected.fastSignature(), shownRepeat.fastSignature(), "repeat inner when: filtering mismatch");

        // Multi-row grid with sprites/bars/smooth bars/hitboxes: contributeToAtlas must bind every repeated row
        YamlMenu gridMenu = YamlMenu.load(Files.newBufferedReader(tmpDir.resolve("menus/rep_grid.yml")), "rep_grid");
        ResourcePackBuilder.BuiltPack gridBuilt = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(gridMenu::contributeToAtlas), Map.of());
        PixelCanvas gridCanvas = gridMenu.render(gridBuilt.atlas(), Map.of("list", List.of("A", "B", "C", "D", "E", "F")));
        Component gridCompiled = gridCanvas.compile();
        CanvasAndFontPropertiesTest.FontSimulator gridSim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(gridBuilt.zipBytes());
        gridSim.verifyCanvas(gridCanvas, gridCompiled);
        CanvasAndFontPropertiesTest.assertNoRedundantNonRootStyleDefaults(GsonComponentSerializer.gson().serialize(gridCompiled));
        Set<String> gridActions = gridCanvas.allowedActions();
        for (int i = 0; i < 6; i++) assertTrue(gridActions.contains("cell:" + i), "Missing repeated hitbox action cell:" + i);
        assertFalse(gridActions.contains("cell:6"));
        PixelCanvas gridFewer = gridMenu.render(gridBuilt.atlas(), Map.of("list", List.of("A", "B")));
        assertNotEquals(gridCanvas.fastSignature(), gridFewer.fastSignature());
    }

    // ---------- helpers ----------

    private static int expectedScaledAdvance(BufferedImage img, int cellHeight) {
        int rightmost = -1;
        for (int x = img.getWidth() - 1; x >= 0 && rightmost < 0; x--) {
            for (int y = 0; y < img.getHeight(); y++) {
                if ((img.getRGB(x, y) >>> 24) != 0) { rightmost = x; break; }
            }
        }
        int actualWidth = rightmost + 1;
        if (actualWidth == 0) return 1;
        double scale = (double) cellHeight / (double) img.getHeight();
        return Math.max(1, (int) (0.5d + actualWidth * scale) + 1);
    }

    private static BufferedImage sparseImage(int w, int h, int opaqueWidth) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < Math.min(w, opaqueWidth); x++) img.setRGB(x, y, 0xFFFFFFFF);
        return img;
    }

    private static BufferedImage patternedSource(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            img.setRGB(x, y, 0xFF000000 | (y << 12) | (x << 4) | ((x + y) & 0xF));
        }
        return img;
    }

    private static String smoothBarSignature(SpriteAtlas atlas, double progress) {
        PixelCanvas c = new PixelCanvas(atlas, 120, 20);
        c.drawSmoothBar(4, 4, 63, 4, progress, 0x11AAFF, 0x202020);
        return c.fastSignature();
    }

    private static String signatureOf(SpriteAtlas atlas, java.util.function.Consumer<PixelCanvas> painter) {
        PixelCanvas c = new PixelCanvas(atlas, 240, 120);
        painter.accept(c);
        return c.fastSignature();
    }

    private static int countSpriteGlyphs(Component root) {
        int[] count = {0};
        walkComponents(root, c -> {
            if (c instanceof TextComponent tc) {
                String s = tc.content();
                for (int i = 0; i < s.length(); i++) {
                    char ch = s.charAt(i);
                    if (ch >= 0xE100 && ch <= 0xF8FF) count[0]++;
                }
            }
        });
        return count[0];
    }

    private static void walkComponents(Component comp, java.util.function.Consumer<Component> visit) {
        visit.accept(comp);
        for (Component child : comp.children()) walkComponents(child, visit);
    }

    private static List<String> collectHoverTexts(Component root) {
        List<String> out = new ArrayList<>();
        walkComponents(root, c -> {
            HoverEvent<?> hover = c.style().hoverEvent();
            if (hover != null) {
                Object value = hover.value();
                if (value instanceof Component hc) out.add(PlainTextComponentSerializer.plainText().serialize(hc));
                else if (value != null) out.add(String.valueOf(value));
            }
        });
        return out;
    }

    private static boolean hasColor(Component root, TextColor color) {
        boolean[] found = {false};
        walkComponents(root, c -> {
            TextColor actual = c.style().color();
            if (Objects.equals(actual, color)) found[0] = true;
        });
        return found[0];
    }

    private static boolean hasBold(Component root) {
        boolean[] found = {false};
        walkComponents(root, c -> {
            if (c.style().decoration(TextDecoration.BOLD) == TextDecoration.State.TRUE) found[0] = true;
        });
        return found[0];
    }

    private static String plain(Component c) {
        return PlainTextComponentSerializer.plainText().serialize(c);
    }

    private static Map<String, byte[]> unzip(byte[] zipBytes) throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null; ) files.put(e.getName(), zis.readAllBytes());
        }
        return files;
    }

    private static void writeMenu(Fixture fx, String fileName, String yaml) throws Exception {
        Path menus = fx.tmpDir.resolve("menus");
        Files.createDirectories(menus);
        Files.writeString(menus.resolve(fileName), yaml);
    }

    private static PixelCanvas openForCanvas(Fixture fx, String menuId, Map<String, Object> state) {
        fx.engine.open(fx.player, menuId, state);
        PixelCanvas c = fx.platform.lastCanvas;
        assertNotNull(c, "No canvas captured for menu " + menuId);
        return c;
    }

    private static Player headPlayer(UUID id, String name) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getUniqueId" -> id;
            case "getName" -> name;
            case "getPlayerProfile" -> null;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> name;
            default -> defaultReturn(method.getReturnType());
        });
    }

    private static Plugin pluginStub(String name) {
        return (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getName" -> name;
            case "isEnabled" -> true;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> name;
            default -> defaultReturn(method.getReturnType());
        });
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

    private record SoundCall(String key, float volume, float pitch) {}

    private static final class CapturingPlatform implements DialogPlatform {
        int compiles, shows, closes;
        PixelCanvas lastCanvas;
        Dialog lastDialog;
        Player lastShownPlayer;

        @Override public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) {
            compiles++;
            lastCanvas = canvas;
            return null;
        }
        @Override public void showDialog(Player player, Dialog dialog) {
            shows++;
            lastShownPlayer = player;
            lastDialog = dialog;
        }
        @Override public void closeDialog(Player player) { closes++; }
        @Override public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {}
        @Override public String extractClickAction(PlayerCustomClickEvent event) { return null; }
    }

    private static final class Fixture {
        final Path tmpDir;
        final YamlConfiguration cfg = new YamlConfiguration();
        final AtomicLong clock = new AtomicLong();
        final Plugin plugin;
        final CapturingPlatform platform = new CapturingPlatform();
        final DialogEngine engine;
        final UUID pid = UUID.randomUUID();
        final List<String> commands = new ArrayList<>();
        final List<Component> messages = new ArrayList<>();
        final List<Component> actionbars = new ArrayList<>();
        final List<SoundCall> sounds = new ArrayList<>();
        final Player player;

        Fixture(Path tmpDir) {
            this.tmpDir = tmpDir;
            cfg.set("pack.hosting", "none");
            cfg.set("pack.disable-menu-blur", true);
            cfg.set("pack.transparent-menu-backdrop", true);
            cfg.set("pack.include-chrome-shaders", true);
            cfg.set("cache.prewarm", false);
            cfg.set("clicks.min-interval-ms", 0);
            Logger logger = Logger.getLogger("Phase3AuthoringTest");
            plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getDataFolder" -> tmpDir.toFile();
                case "getConfig" -> cfg;
                case "getLogger" -> logger;
                case "getName" -> "Phase3TestPlugin";
                case "isEnabled" -> true;
                case "reloadConfig" -> null;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "Phase3TestPlugin";
                default -> defaultReturn(method.getReturnType());
            });
            engine = new DialogEngine(plugin, platform, clock::get);
            player = fakePlayer(pid, "Tester", commands, messages, actionbars, sounds);
        }
    }

    private static Player fakePlayer(UUID id, String name, List<String> commands, List<Component> messages,
                                     List<Component> actionbars, List<SoundCall> sounds) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getUniqueId" -> id;
            case "getName" -> name;
            case "getPlayerProfile" -> null;
            case "performCommand" -> { commands.add(String.valueOf(args[0])); yield true; }
            case "sendMessage" -> {
                if (args != null) for (Object a : args) if (a instanceof Component c) messages.add(c);
                yield null;
            }
            case "sendActionBar" -> {
                if (args != null && args.length > 0 && args[0] instanceof Component c) actionbars.add(c);
                yield null;
            }
            case "playSound" -> {
                if (args != null && args.length >= 4 && args[1] instanceof String key) {
                    sounds.add(new SoundCall(key, ((Number) args[2]).floatValue(), ((Number) args[3]).floatValue()));
                }
                yield null;
            }
            case "getLocation" -> null;
            case "isOnline" -> true;
            case "getPing" -> 0;
            case "hasPermission" -> true;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> name;
            default -> defaultReturn(method.getReturnType());
        });
    }
}
