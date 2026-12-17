package dev.kowa.dialogapi;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.PackIO;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import team.unnamed.creative.ResourcePack;
import team.unnamed.creative.overlay.Overlay;
import team.unnamed.creative.serialize.minecraft.MinecraftResourcePackReader;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

class DialogApiEngineTest {

    @Test
    void unifiedPackBuildsDeterministicallyAndPassesNexoCreativeReader(@TempDir Path tmpDir) throws Exception {
        // Drop a custom PNG into plugins/DialogAPI/assets/ and a custom menu into menus/
        Path assetsDir = tmpDir.resolve("assets");
        Files.createDirectories(assetsDir);
        BufferedImage customBanner = PackIO.roundedBox(64, 24, 0xFF223344, 0xFF6688AA, 0xFF334455);
        Files.write(assetsDir.resolve("custom_banner.png"), PackIO.encodePng(customBanner));
        BufferedImage customIcon = PackIO.solidRect(16, 16, 0xFF52D17B);
        Files.write(assetsDir.resolve("star_icon.png"), PackIO.encodePng(customIcon));

        YamlMenu welcome = YamlMenu.load(
            new InputStreamReader(getClass().getResourceAsStream("/menus/welcome.yml"), StandardCharsets.UTF_8), "welcome");
        YamlMenu customMenu = YamlMenu.load(new StringReader("""
            id: custom_shop
            width: 220
            height: 120
            elements:
              - { type: sprite, sprite: custom_banner, x: 10, y: 12 }
              - { type: sprite, sprite: star_icon, x: 80, y: 16 }
              - { type: bar, x: 10, y: 50, value: "{lvl}", tint: "#52D17B" }
              - { type: hitbox, x: 10, y: 12, width: 64, height: 24, action: "callback:buy_vip" }
            """), "custom_shop");

        ResourcePackBuilder.BuiltPack a = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), assetsDir,
            List.of(welcome::contributeToAtlas, customMenu::contributeToAtlas), Map.of());
        ResourcePackBuilder.BuiltPack b = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), assetsDir,
            List.of(welcome::contributeToAtlas, customMenu::contributeToAtlas), Map.of());

        assertEquals(a.sha1Hex(), b.sha1Hex(), "Pack ZIP SHA-1 must be deterministic");

        // pack.mcmeta MUST be first ZIP entry for streaming Nexo/Creative overlay parsing
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(a.zipBytes()))) {
            ZipEntry first = zis.getNextEntry();
            assertNotNull(first);
            assertEquals("pack.mcmeta", first.getName(), "pack.mcmeta must be first ZIP entry");
        }

        Map<String, byte[]> entries = unzip(a.zipBytes());
        assertTrue(entries.containsKey("assets/dialogapi/textures/gui/custom_banner.png"));
        assertTrue(entries.containsKey("assets/dialogapi/font/y12.json"), "Drop-in PNG must auto-bind to YAML menu y=12");
        assertTrue(entries.containsKey("assets/dialogapi/font/y16.json"), "Drop-in icon must auto-bind to YAML menu y=16");
        assertTrue(entries.containsKey("assets/dialogapi/font/y50.json"), "Bar element must auto-bind bar_1..bar_10 to y=50");
        assertNotNull(a.atlas().get("custom_banner"));
        assertNotNull(a.atlas().get("star_icon"));

        // Verify valid PNG decoding via standard ImageIO on our fast pure-Java PNG encoder output
        BufferedImage decoded = ImageIO.read(new ByteArrayInputStream(entries.get("assets/dialogapi/textures/gui/custom_banner.png")));
        assertNotNull(decoded);
        assertEquals(64, decoded.getWidth());
        assertEquals(24, decoded.getHeight());

        // Verify pack.mcmeta min_format=75, max_format=104, zero deprecated keys
        JsonObject meta = JsonParser.parseString(new String(entries.get("pack.mcmeta"), StandardCharsets.UTF_8)).getAsJsonObject();
        JsonObject pack = meta.getAsJsonObject("pack");
        assertEquals(75, pack.get("min_format").getAsInt());
        assertEquals(104, pack.get("max_format").getAsInt());
        assertFalse(pack.has("supported_formats"));

        JsonArray overlays = meta.getAsJsonObject("overlays").getAsJsonArray("entries");
        assertEquals(2, overlays.size());
        assertEquals("oath_v75", overlays.get(0).getAsJsonObject().get("directory").getAsString());
        assertEquals(75, overlays.get(0).getAsJsonObject().get("min_format").getAsInt());
        assertEquals(96, overlays.get(0).getAsJsonObject().get("max_format").getAsInt());
        assertFalse(overlays.get(0).getAsJsonObject().has("formats"));
        assertEquals("oath_v97", overlays.get(1).getAsJsonObject().get("directory").getAsString());
        assertEquals(97, overlays.get(1).getAsJsonObject().get("min_format").getAsInt());
        assertEquals(104, overlays.get(1).getAsJsonObject().get("max_format").getAsInt());
        assertFalse(overlays.get(1).getAsJsonObject().has("formats"));

        // Verify root has NO version-specific shaders and BOTH overlays have all 4 exact shaders
        assertFalse(entries.containsKey("assets/minecraft/shaders/post/box_blur.fsh"));
        assertFalse(entries.containsKey("assets/minecraft/shaders/core/gui.fsh"));
        for (String ov : new String[]{"oath_v75", "oath_v97"}) {
            assertTrue(entries.containsKey(ov + "/assets/minecraft/shaders/post/box_blur.fsh"));
            assertTrue(entries.containsKey(ov + "/assets/minecraft/shaders/core/gui.fsh"));
            assertTrue(entries.containsKey(ov + "/assets/minecraft/shaders/core/position_tex_color.vsh"));
            assertTrue(entries.containsKey(ov + "/assets/minecraft/shaders/core/position_tex_color.fsh"));
        }
        String v75Blur = new String(entries.get("oath_v75/assets/minecraft/shaders/post/box_blur.fsh"), StandardCharsets.UTF_8);
        assertTrue(v75Blur.contains("#moj_import <minecraft:globals.glsl>"));
        assertFalse(v75Blur.contains("GL_ARB_separate_shader_objects"));
        String v75Gui = new String(entries.get("oath_v75/assets/minecraft/shaders/core/gui.fsh"), StandardCharsets.UTF_8);
        assertTrue(v75Gui.indexOf("ColorModulator") < v75Gui.indexOf("TextureMat"));

        String v97Blur = new String(entries.get("oath_v97/assets/minecraft/shaders/post/box_blur.fsh"), StandardCharsets.UTF_8);
        assertTrue(v97Blur.contains("#include <minecraft:globals.glsl>"));
        assertTrue(v97Blur.contains("GL_ARB_separate_shader_objects"));
        String v97Gui = new String(entries.get("oath_v97/assets/minecraft/shaders/core/gui.fsh"), StandardCharsets.UTF_8);
        assertTrue(v97Gui.indexOf("TextureMat") < v97Gui.indexOf("ColorModulator"));

        // Verify Nexo's bundled unnamed-creative reader parses our ZIP & both shader overlays cleanly
        Path tmpZip = tmpDir.resolve("dialogapi-nexo.zip");
        Files.write(tmpZip, a.zipBytes());
        ResourcePack nexoParsed = MinecraftResourcePackReader.minecraft().readFromZipFile(tmpZip);
        assertNotNull(nexoParsed.packMeta());
        assertEquals(75, nexoParsed.packMeta().formats().min().major());
        assertEquals(104, nexoParsed.packMeta().formats().max().major());
        assertEquals(2, nexoParsed.overlays().size());
        assertTrue(nexoParsed.unknownFiles().isEmpty(), "Root unknownFiles must be empty, got " + nexoParsed.unknownFiles().keySet());
        for (Overlay ov : nexoParsed.overlays()) {
            assertEquals(4, ov.unknownFiles().size(), "Each overlay must have 4 shaders: " + ov.directory());
        }

        // Verify ascent <= height on every bitmap font provider
        for (var e : entries.entrySet()) {
            if (!e.getKey().endsWith(".json") || !e.getKey().contains("/font/")) continue;
            JsonArray providers = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8))
                .getAsJsonObject().getAsJsonArray("providers");
            for (JsonElement pe : providers) {
                JsonObject p = pe.getAsJsonObject();
                if ("bitmap".equals(p.get("type").getAsString())) {
                    int h = p.has("height") ? p.get("height").getAsInt() : 8;
                    assertTrue(p.get("ascent").getAsInt() <= h, "ascent > height in " + e.getKey());
                }
            }
        }

        // Verify welcome.yml renders cleanly with conditional tabs, hitboxes, zero spaces, zero hover_event
        Map<String, Object> stHome = new HashMap<>(welcome.stateDefaults());
        stHome.put("player", "Kowa");
        PixelCanvas cHome = welcome.render(a.atlas(), stHome);
        assertEquals("set_state:tab=home", cHome.hitTest(100, 50), "Overview tab hitbox must request tab=home");
        assertEquals("set_state:tab=guide", cHome.hitTest(200, 50), "Quick Guide tab hitbox must request tab=guide");
        assertEquals("set_state:tab=guide", cHome.hitTest(102, 160), "Home primary action must advance to guide");
        assertEquals("close", cHome.hitTest(350, 20), "Top-right close button hitbox");
        assertEquals("close", cHome.hitTest(278, 160), "Bottom CLOSE MENU hitbox");
        Component compiled = cHome.compile();
        String plain = PlainTextComponentSerializer.plainText().serialize(compiled);
        assertFalse(plain.contains(" "), "Compiled plain_message must contain zero breakable ASCII spaces");
        String json = GsonComponentSerializer.gson().serialize(compiled);
        assertFalse(json.contains("hover_event"), "welcome.yml must emit zero hover_event");

        Map<String, Object> stGuide = new HashMap<>(welcome.stateDefaults());
        stGuide.put("tab", "guide");
        stGuide.put("player", "Kowa");
        PixelCanvas cGuide = welcome.render(a.atlas(), stGuide);
        assertNotEquals(cHome.fastSignature(), cGuide.fastSignature(), "tab=guide must render a distinct canvas");
        assertEquals("set_state:tab=home", cGuide.hitTest(100, 50));
        assertEquals("set_state:tab=guide", cGuide.hitTest(200, 50));
        assertEquals("set_state:tab=home", cGuide.hitTest(102, 160), "Guide primary action must return to overview");
        assertEquals("close", cGuide.hitTest(350, 20));
        Component compiledGuide = cGuide.compile();
        String plainGuide = PlainTextComponentSerializer.plainText().serialize(compiledGuide);
        assertFalse(plainGuide.contains(" "), "Guide plain_message must contain zero breakable ASCII spaces");
        String jsonGuide = GsonComponentSerializer.gson().serialize(compiledGuide);
        assertFalse(jsonGuide.contains("hover_event"), "welcome.yml guide tab must emit zero hover_event");

        // Verify custom_shop hitbox & bar rendering
        PixelCanvas cShop = customMenu.render(a.atlas(), Map.of("lvl", 7));
        assertEquals("callback:buy_vip", cShop.hitTest(30, 20));
        assertFalse(PlainTextComponentSerializer.plainText().serialize(cShop.compile()).contains(" "));
    }

    @Test
    void dialogThemeTokensAndExampleMenusRenderWithCursorConservation() throws Exception {
        // DialogTheme token integrity
        assertEquals(0x0B0D12, DialogTheme.BG);
        assertEquals(0x11141C, DialogTheme.SURFACE);
        assertEquals(0x141822, DialogTheme.SURFACE_ALT);
        assertEquals(0x181D29, DialogTheme.SURFACE_ELEVATED);
        assertEquals(0x0D1017, DialogTheme.SURFACE_RECESS);
        assertEquals(0x1E2433, DialogTheme.SHEEN);
        assertEquals(0x252C3E, DialogTheme.BORDER);
        assertEquals(0x2F3952, DialogTheme.BORDER_STRONG);
        assertEquals(0x4CC9F0, DialogTheme.BORDER_ACTIVE);
        assertEquals(0x22293B, DialogTheme.DIVIDER);
        assertEquals(0xF4F6FA, DialogTheme.TEXT_PRIMARY);
        assertEquals(0xC4CCE0, DialogTheme.TEXT_SECONDARY);
        assertEquals(0x8C96B2, DialogTheme.TEXT_MUTED);
        assertEquals(0x677290, DialogTheme.TEXT_DIM);
        assertEquals(0x0B0D12, DialogTheme.TEXT_ON_ACCENT);
        assertEquals(0x4CC9F0, DialogTheme.ACCENT_CYAN);
        assertEquals(0x8EE2FB, DialogTheme.ACCENT_CYAN_SOFT);
        assertEquals(0x52D17B, DialogTheme.ACCENT_GREEN);
        assertEquals(0x8CE8A8, DialogTheme.ACCENT_GREEN_SOFT);
        assertEquals(0xE8A855, DialogTheme.ACCENT_GOLD);
        assertEquals(0xF5C97B, DialogTheme.ACCENT_GOLD_SOFT);
        assertEquals(0xE06C75, DialogTheme.ACCENT_RED);
        assertEquals(0x8E3A44, DialogTheme.ACCENT_RED_DARK);
        assertEquals(0xA85560, DialogTheme.ACCENT_RED_MUTED);
        assertEquals(4, DialogTheme.SPACE_XS);
        assertEquals(8, DialogTheme.SPACE_SM);
        assertEquals(12, DialogTheme.SPACE_MD);
        assertEquals(16, DialogTheme.SPACE_LG);
        assertEquals(18, DialogTheme.BTN_H_SM);
        assertEquals(20, DialogTheme.BTN_H_MD);
        assertEquals(24, DialogTheme.BTN_H_LG);
        assertEquals(18, DialogTheme.CLOSE_BTN_SIZE);
        assertEquals("#0B0D12", DialogTheme.hex(DialogTheme.BG));
        assertEquals("#4CC9F0", DialogTheme.hex(DialogTheme.ACCENT_CYAN));
        assertEquals("#123456", DialogTheme.hex(0xFF123456));
        assertEquals("#FFFFFF", DialogTheme.hex(0xFFFFFF));
        assertEquals(0xFF4CC9F0, DialogTheme.argb(DialogTheme.ACCENT_CYAN));
        assertEquals(0xFF0B0D12, DialogTheme.argb(DialogTheme.BG));
        assertEquals(0xFFFFFFFF, DialogTheme.argb(0x00FFFFFF));

        // Examples: loading + rendering + cursor conservation + zero spaces
        YamlMenu showcase = YamlMenu.load(exampleMenuPath("rework_showcase.yml"));
        YamlMenu sub = YamlMenu.load(exampleMenuPath("rework_sub.yml"));
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null,
            List.of(showcase::contributeToAtlas, sub::contributeToAtlas), Map.of());
        CanvasAndFontPropertiesTest.FontSimulator sim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());

        Map<String, Object> stShowcase = new HashMap<>(showcase.stateDefaults());
        stShowcase.put("player", "Kowa");
        PixelCanvas showcaseCanvas = showcase.render(built.atlas(), stShowcase);
        Component showcaseCompiled = showcaseCanvas.compile();
        String showcasePlain = plainTextWithoutObjects(showcaseCompiled);
        assertFalse(showcasePlain.contains(" "), "rework_showcase must contain zero breakable ASCII spaces");
        sim.verifyCanvas(showcaseCanvas, showcaseCompiled);
        assertEquals("push_menu:rework_sub", showcaseCanvas.hitTest(594, 22));
        assertEquals("close", showcaseCanvas.hitTest(650, 20));
        assertEquals("set_state:load=4", showcaseCanvas.hitTest(390, 80));
        assertEquals("set_state:load=9;message:<green>Slider state updated</green>", showcaseCanvas.hitTest(420, 80));
        assertEquals("set_state:tab=ALPHA", showcaseCanvas.hitTest(30, 190));
        assertEquals("set_state:tab=ZETA", showcaseCanvas.hitTest(460, 240));

        Map<String, Object> stShowcaseSubmitted = new HashMap<>(stShowcase);
        stShowcaseSubmitted.put("submitted", true);
        stShowcaseSubmitted.put("hero_val", "Aria");
        stShowcaseSubmitted.put("load", 4);
        PixelCanvas submittedCanvas = showcase.render(built.atlas(), stShowcaseSubmitted);
        Component submittedCompiled = submittedCanvas.compile();
        assertFalse(plainTextWithoutObjects(submittedCompiled).contains(" "));
        sim.verifyCanvas(submittedCanvas, submittedCompiled);

        Map<String, Object> stSub = new HashMap<>(sub.stateDefaults());
        PixelCanvas subCanvas = sub.render(built.atlas(), stSub);
        Component subCompiled = subCanvas.compile();
        String subPlain = plainTextWithoutObjects(subCompiled);
        assertFalse(subPlain.contains(" "), "rework_sub must contain zero breakable ASCII spaces");
        sim.verifyCanvas(subCanvas, subCompiled);
        assertEquals("back", subCanvas.hitTest(47, 22));
        assertEquals("close", subCanvas.hitTest(433, 22));
        assertEquals("set_state:sfx=off;set_state:feedback=UI CLICK SFX MUTED", subCanvas.hitTest(187, 77));
        assertEquals("back", subCanvas.hitTest(122, 215));
        assertEquals("push_menu:rework_sub", showcaseCanvas.hitTest(330, 115));
    }

    private static String plainTextWithoutObjects(Component component) {
        StringBuilder sb = new StringBuilder();
        appendPlainWithoutObjects(component, sb);
        return sb.toString();
    }

    private static void appendPlainWithoutObjects(Component component, StringBuilder sb) {
        if (component instanceof TextComponent text) sb.append(text.content());
        for (Component child : component.children()) appendPlainWithoutObjects(child, sb);
    }

    private static Path exampleMenuPath(String name) {
        for (Path candidate : List.of(Path.of("examples", name), Path.of("dialogapi", "examples", name))) {
            if (Files.isRegularFile(candidate)) return candidate;
        }
        throw new AssertionError("Missing example menu " + name + " (cwd=" + Path.of("").toAbsolutePath() + ")");
    }

    @Test
    void spaceFontLookupTableMatchesExactBinaryOffsets() {
        assertEquals("", DialogFonts.space(0));
        for (int dx = -1024; dx <= 1024; dx++) {
            String s = DialogFonts.space(dx);
            int sum = 0;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c >= 0xE000 && c < 0xE020) sum += 1 << (c - 0xE000);
                else if (c >= 0xE020 && c < 0xE040) sum -= 1 << (c - 0xE020);
                else fail("Unexpected space glyph: " + (int) c);
            }
            assertEquals(dx, sum, "SpaceFont sum mismatch for dx=" + dx);
        }
        assertSame(DialogFonts.space(128), DialogFonts.space(128), "Table must return cached String with zero allocation");
    }

    @Test
    void embeddedHttpPackHostServesZeroCopyZipWithEtag304AndHead() throws Exception {
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(), Map.of());
        dev.kowa.dialogapi.pack.host.HttpPackHost host = new dev.kowa.dialogapi.pack.host.HttpPackHost(null, true);
        host.startStandalone(built, "127.0.0.1", 0);
        try {
            java.net.http.HttpClient client = java.net.http.HttpClient.newHttpClient();
            String base = "http://127.0.0.1:" + host.boundPort();
            java.net.URI packUri = java.net.URI.create(base + "/" + built.sha1Hex() + ".zip");

            var get = client.send(java.net.http.HttpRequest.newBuilder(packUri).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.ofByteArray());
            assertEquals(200, get.statusCode());
            assertArrayEquals(built.zipBytes(), get.body());
            String etag = get.headers().firstValue("ETag").orElse("");
            assertEquals("\"" + built.sha1Hex() + "\"", etag);

            var notMod = client.send(java.net.http.HttpRequest.newBuilder(packUri).header("If-None-Match", etag).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.discarding());
            assertEquals(304, notMod.statusCode());

            var head = client.send(java.net.http.HttpRequest.newBuilder(packUri).method("HEAD", java.net.http.HttpRequest.BodyPublishers.noBody()).build(),
                java.net.http.HttpResponse.BodyHandlers.discarding());
            assertEquals(200, head.statusCode());

            var missing = client.send(java.net.http.HttpRequest.newBuilder(java.net.URI.create(base + "/nope.zip")).GET().build(),
                java.net.http.HttpResponse.BodyHandlers.discarding());
            assertEquals(404, missing.statusCode());
        } finally {
            host.stop();
        }
    }

    @Test
    void securityHardeningRejectsTraversalZipSlipPixelBombsAndOversizedSnbt(@TempDir Path tmpDir) throws Exception {
        PackIO pack = new PackIO();
        for (String badPath : List.of("", " ", "/etc/passwd", "../escape.txt", "assets/../evil.json", "assets\\win.png", "assets/a\0b.png")) {
            assertThrows(IllegalArgumentException.class, () -> pack.put(badPath, "x"), "PackIO must reject unsafe ZIP path: " + badPath);
        }

        dev.kowa.dialogapi.pack.SpriteAtlas atlas = new dev.kowa.dialogapi.pack.SpriteAtlas();
        BufferedImage px = PackIO.solidRect(8, 8, 0xFFFFFFFF);
        for (String badId : List.of("", " ", "../evil", "a/b", "bad\"quote", "bad\\slash", "UPPER_CASE", "has space")) {
            assertThrows(IllegalArgumentException.class, () -> atlas.registerIcon(badId, px), "SpriteAtlas must reject unsafe sprite id: " + badId);
        }
        assertThrows(IllegalArgumentException.class, () -> atlas.registerHitbox("bomb_w", 993, 10, 0));
        assertThrows(IllegalArgumentException.class, () -> atlas.registerHitbox("bomb_h", 10, 361, 0));

        // Symlink inside assetsDir pointing to a secret file outside must never be loaded into the public pack
        Path outside = tmpDir.resolve("secret.png");
        Files.write(outside, PackIO.encodePng(px));
        Path assetsDir = tmpDir.resolve("assets");
        Files.createDirectories(assetsDir);
        try {
            Files.createSymbolicLink(assetsDir.resolve("leaked_link.png"), outside);
            atlas.loadDirectoryAssets(assetsDir);
            assertNull(atlas.getOrNull("leaked_link"), "Symlinked asset must be ignored");
        } catch (UnsupportedOperationException | SecurityException ignored) {
            // Filesystems without symlink support skip the symlink assertion
        }

        // Oversized SNBT action payloads (> 4096 chars) must be rejected in O(1)
        String huge = "{action:\"" + "a".repeat(5000) + "\"}";
        assertNull(PixelCanvas.decodeSnbtAction(huge), "Oversized SNBT click payload must return null");
        assertEquals("select:builder", PixelCanvas.decodeSnbtAction("{action:\"select:builder\"}"));
    }

    private static Map<String, byte[]> unzip(byte[] zipBytes) throws Exception {
        Map<String, byte[]> map = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null; ) map.put(e.getName(), zis.readAllBytes());
        }
        return map;
    }
}
