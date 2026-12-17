package dev.kowa.dialogapi;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.api.DialogViewport;
import dev.kowa.dialogapi.api.dialog.DialogTypeSpec;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.PackIO;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.dialogapi.platform.DialogPlatform;
import dev.kowa.dialogapi.platform.PaperDialogPlatform;
import io.papermc.paper.dialog.Dialog;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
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
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.logging.Logger;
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
        assertEquals("close", cHome.hitTest(325, 19), "Top-right close button hitbox");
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
        assertEquals("close", cGuide.hitTest(325, 19));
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
    void dialogThemeTokensAndResponsiveConstantsAreStable() {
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
        assertEquals(348, DialogTheme.COMPACT_WIDTH);
        assertEquals(224, DialogTheme.COMPACT_HEIGHT);
        assertEquals(552, DialogTheme.WIDE_WIDTH);
        assertEquals(288, DialogTheme.WIDE_HEIGHT);
        assertEquals(552, DialogTheme.SAFE_WIDTH);
        assertEquals(288, DialogTheme.SAFE_HEIGHT);
        assertEquals(24, DialogTheme.PLAIN_MESSAGE_PADDING);
        assertEquals("#0B0D12", DialogTheme.hex(DialogTheme.BG));
        assertEquals("#4CC9F0", DialogTheme.hex(DialogTheme.ACCENT_CYAN));
        assertEquals("#123456", DialogTheme.hex(0xFF123456));
        assertEquals("#FFFFFF", DialogTheme.hex(0xFFFFFF));
        assertEquals(0xFF4CC9F0, DialogTheme.argb(DialogTheme.ACCENT_CYAN));
        assertEquals(0xFF0B0D12, DialogTheme.argb(DialogTheme.BG));
        assertEquals(0xFFFFFFFF, DialogTheme.argb(0x00FFFFFF));
    }

    @Test
    void welcomeYamlResponsiveHitboxesAndZeroSpacesInBothViewports() throws Exception {
        YamlMenu welcome = YamlMenu.load(
            new InputStreamReader(getClass().getResourceAsStream("/menus/welcome.yml"), StandardCharsets.UTF_8), "welcome");
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(welcome::contributeToAtlas), Map.of());

        for (DialogViewport vp : List.of(DialogViewport.COMPACT, DialogViewport.WIDE)) {
            boolean compact = vp == DialogViewport.COMPACT;
            int width = compact ? 348 : 552;
            int height = compact ? 204 : 236;
            int toggleX = compact ? 252 : 456;
            int closeX = compact ? 316 : 520;
            int homeTabX = 14;
            int guideTabX = compact ? 178 : 280;
            int tabY = 40;
            int tabW = compact ? 156 : 258;
            int primaryX = 14;
            int primaryY = compact ? 148 : 184;
            int primaryW = compact ? 156 : 304;
            int secondaryX = compact ? 178 : 328;
            int secondaryY = primaryY;
            int secondaryW = compact ? 156 : 210;

            Map<String, Object> stHome = new HashMap<>(welcome.stateDefaults());
            stHome.put("player", "Kowa");
            stHome.put("viewport", vp.id());
            PixelCanvas home = welcome.render(built.atlas(), stHome);
            assertEquals(width, home.width(), vp.id() + " welcome width");
            assertEquals(height, home.height(), vp.id() + " welcome height");
            assertHitbox(home, toggleX, 10, 58, 18, "toggle_viewport", vp.id() + " toggle_viewport");
            assertHitbox(home, closeX, 10, 18, 18, "close", vp.id() + " close");
            assertHitbox(home, homeTabX, tabY, tabW, 18, "set_state:tab=home", vp.id() + " home tab");
            assertHitbox(home, guideTabX, tabY, tabW, 18, "set_state:tab=guide", vp.id() + " guide tab");
            assertHitbox(home, primaryX, primaryY, primaryW, 20, "set_state:tab=guide", vp.id() + " primary action");
            assertHitbox(home, secondaryX, secondaryY, secondaryW, 20, "close", vp.id() + " CLOSE MENU");

            Component compiledHome = home.compile();
            assertFalse(plainTextWithoutObjects(compiledHome).contains(" "),
                vp.id() + " welcome home must contain zero breakable ASCII spaces");
            String jsonHome = GsonComponentSerializer.gson().serialize(compiledHome);
            assertFalse(jsonHome.contains("hover_event"), vp.id() + " welcome home must emit zero hover_event");

            Map<String, Object> stGuide = new HashMap<>(stHome);
            stGuide.put("tab", "guide");
            PixelCanvas guide = welcome.render(built.atlas(), stGuide);
            assertEquals(width, guide.width(), vp.id() + " welcome guide width");
            assertEquals(height, guide.height(), vp.id() + " welcome guide height");
            assertHitbox(guide, toggleX, 10, 58, 18, "toggle_viewport", vp.id() + " guide toggle_viewport");
            assertHitbox(guide, closeX, 10, 18, 18, "close", vp.id() + " guide close");
            assertHitbox(guide, homeTabX, tabY, tabW, 18, "set_state:tab=home", vp.id() + " guide home tab");
            assertHitbox(guide, guideTabX, tabY, tabW, 18, "set_state:tab=guide", vp.id() + " guide guide tab");
            assertHitbox(guide, primaryX, primaryY, primaryW, 20, "set_state:tab=home", vp.id() + " guide primary action");
            assertHitbox(guide, secondaryX, secondaryY, secondaryW, 20, "close", vp.id() + " guide CLOSE MENU");
            assertNotEquals(home.fastSignature(), guide.fastSignature(), vp.id() + " tabs must render distinct canvases");

            Component compiledGuide = guide.compile();
            assertFalse(plainTextWithoutObjects(compiledGuide).contains(" "),
                vp.id() + " welcome guide must contain zero breakable ASCII spaces");
            String jsonGuide = GsonComponentSerializer.gson().serialize(compiledGuide);
            assertFalse(jsonGuide.contains("hover_event"), vp.id() + " welcome guide must emit zero hover_event");
        }
    }

    @Test
    void focusableTextWidgetPaddingHeadroomRegression() throws Exception {
        assertTrue(PaperDialogPlatform.PLAIN_MESSAGE_HEADROOM >= 24,
            "FocusableTextWidget internal 8px padding requires >= 24px plain-message headroom");

        int compactPlain = PaperDialogPlatform.plainMessageWidthFor(DialogViewport.COMPACT.safeWidth());
        assertTrue(compactPlain - 16 >= DialogViewport.COMPACT.safeWidth(),
            "Compact plain-message width minus 16px widget padding must cover canvas width");
        assertTrue(compactPlain <= 374, "Compact plain-message width must fit within 374 GUI px");
        assertTrue(compactPlain <= DialogViewport.COMPACT.maxPlainMessageWidth());

        int widePlain = PaperDialogPlatform.plainMessageWidthFor(DialogViewport.WIDE.safeWidth());
        assertTrue(widePlain - 16 >= DialogViewport.WIDE.safeWidth(),
            "Wide plain-message width minus 16px widget padding must cover canvas width");
        assertTrue(widePlain <= 588, "Wide plain-message width must fit within 588 GUI px");
        assertTrue(widePlain <= DialogViewport.WIDE.maxPlainMessageWidth());

        List<LoadedMenu> menus = loadAllNineMenus();
        ResourcePackBuilder.BuiltPack built = buildPack(menus);
        for (LoadedMenu lm : menus) {
            for (DialogViewport vp : List.of(DialogViewport.COMPACT, DialogViewport.WIDE)) {
                PixelCanvas canvas = renderMenu(lm, built, vp);
                int plainWidth = PaperDialogPlatform.plainMessageWidthFor(canvas.width());
                String label = lm.id() + "/" + vp.id();
                assertTrue(plainWidth - 16 >= canvas.width(),
                    label + " plainMessageWidth " + plainWidth + " minus 16 must be >= canvas width " + canvas.width());
                assertTrue(plainWidth <= vp.maxPlainMessageWidth(),
                    label + " plainMessageWidth " + plainWidth + " exceeds viewport max " + vp.maxPlainMessageWidth());
            }
        }
    }

    @Test
    void dialogViewportParsingAndEngineTransitions(@TempDir Path tmpDir) throws Exception {
        assertSame(DialogViewport.COMPACT, DialogViewport.defaultViewport());
        assertEquals("compact", DialogViewport.COMPACT.id());
        assertEquals(348, DialogViewport.COMPACT.safeWidth());
        assertEquals(224, DialogViewport.COMPACT.safeHeight());
        assertEquals(374, DialogViewport.COMPACT.maxPlainMessageWidth());
        assertEquals("wide", DialogViewport.WIDE.id());
        assertEquals(552, DialogViewport.WIDE.safeWidth());
        assertEquals(288, DialogViewport.WIDE.safeHeight());
        assertEquals(588, DialogViewport.WIDE.maxPlainMessageWidth());
        assertEquals(DialogViewport.WIDE, DialogViewport.COMPACT.toggled());
        assertEquals(DialogViewport.COMPACT, DialogViewport.WIDE.toggled());

        assertEquals(DialogViewport.COMPACT, DialogViewport.parse(null));
        assertEquals(DialogViewport.COMPACT, DialogViewport.parse(""));
        assertEquals(DialogViewport.COMPACT, DialogViewport.parse("   "));
        assertEquals(DialogViewport.COMPACT, DialogViewport.parse("compact"));
        assertEquals(DialogViewport.COMPACT, DialogViewport.parse("COMPACT"));
        assertEquals(DialogViewport.WIDE, DialogViewport.parse("wide"));
        assertEquals(DialogViewport.WIDE, DialogViewport.parse(" WIDE "));
        assertEquals(DialogViewport.WIDE, DialogViewport.parse("large"));
        assertEquals(DialogViewport.WIDE, DialogViewport.parse("desktop"));
        assertEquals(DialogViewport.WIDE, DialogViewport.parse("full"));
        assertEquals(DialogViewport.COMPACT, DialogViewport.parse("unknown"));
        assertNull(DialogViewport.parseOrNull(null));
        assertNull(DialogViewport.parseOrNull(""));
        assertNull(DialogViewport.parseOrNull("large"));
        assertNull(DialogViewport.parseOrNull("desktop"));
        assertNull(DialogViewport.parseOrNull("full"));
        assertNull(DialogViewport.parseOrNull("unknown"));
        assertEquals(DialogViewport.COMPACT, DialogViewport.parseOrNull("compact"));
        assertEquals(DialogViewport.COMPACT, DialogViewport.parseOrNull(" COMPACT "));
        assertEquals(DialogViewport.WIDE, DialogViewport.parseOrNull("wide"));
        assertEquals(DialogViewport.WIDE, DialogViewport.parseOrNull(" Wide "));

        EngineFixture fx = new EngineFixture(tmpDir);
        Path menusDir = tmpDir.resolve("menus");
        Files.createDirectories(menusDir);
        Files.writeString(menusDir.resolve("vp_menu.yml"), """
            id: vp_menu
            width: 348
            height: 204
            hide-footer: true
            breakpoints:
              compact:
                width: 348
                height: 204
                elements:
                  - { type: hitbox, x: 4, y: 4, width: 20, height: 10, action: "set_viewport:wide" }
                  - { type: hitbox, x: 30, y: 4, width: 20, height: 10, action: "toggle_viewport" }
                  - { type: text, text: "VP={viewport}", x: 4, y: 24 }
              wide:
                width: 552
                height: 236
                elements:
                  - { type: hitbox, x: 4, y: 4, width: 20, height: 10, action: "set_viewport:wide" }
                  - { type: hitbox, x: 30, y: 4, width: 20, height: 10, action: "toggle_viewport" }
                  - { type: text, text: "VP={viewport}", x: 4, y: 24 }
            """);
        fx.engine.reloadAll();
        assertTrue(fx.engine.menuIds().contains("vp_menu"), "vp_menu should load from temp menus dir");

        assertEquals(DialogViewport.COMPACT, fx.engine.viewport(fx.player));
        fx.engine.markPackLoaded(fx.pid, true);
        fx.engine.open(fx.player, "vp_menu", Map.of());
        assertEquals("compact", fx.engine.sessionState(fx.player).get("viewport"));
        assertEquals(348, fx.platform.lastCanvas.width());
        assertEquals(204, fx.platform.lastCanvas.height());
        assertTrue(plainTextWithoutObjects(fx.platform.lastCanvas.compile()).contains("VP=compact"));

        int showsBefore = fx.platform.shows;
        fx.engine.setViewport(fx.player, DialogViewport.WIDE);
        assertEquals(DialogViewport.WIDE, fx.engine.viewport(fx.player));
        assertEquals("wide", fx.engine.sessionState(fx.player).get("viewport"));
        assertEquals(showsBefore + 1, fx.platform.shows, "setViewport must re-render active session");
        assertEquals(552, fx.platform.lastCanvas.width());
        assertEquals(236, fx.platform.lastCanvas.height());
        assertTrue(plainTextWithoutObjects(fx.platform.lastCanvas.compile()).contains("VP=wide"));

        int showsBeforeToggle = fx.platform.shows;
        assertEquals(DialogViewport.COMPACT, fx.engine.toggleViewport(fx.player));
        assertEquals(DialogViewport.COMPACT, fx.engine.viewport(fx.player));
        assertEquals("compact", fx.engine.sessionState(fx.player).get("viewport"));
        assertEquals(showsBeforeToggle + 1, fx.platform.shows, "toggleViewport must re-render active session");
        assertEquals(348, fx.platform.lastCanvas.width());

        int compilesBeforeAction = fx.platform.compiles;
        fx.engine.handleClickAction(fx.player, "set_viewport:wide");
        assertEquals("wide", fx.engine.sessionState(fx.player).get("viewport"));
        assertEquals(DialogViewport.WIDE, fx.engine.viewport(fx.player));
        assertTrue(fx.platform.compiles > compilesBeforeAction, "set_viewport action must re-render");
        assertEquals(552, fx.platform.lastCanvas.width());
        assertTrue(plainTextWithoutObjects(fx.platform.lastCanvas.compile()).contains("VP=wide"));

        int compilesBeforeToggle = fx.platform.compiles;
        fx.engine.handleClickAction(fx.player, "toggle_viewport");
        assertEquals("compact", fx.engine.sessionState(fx.player).get("viewport"));
        assertEquals(DialogViewport.COMPACT, fx.engine.viewport(fx.player));
        assertTrue(fx.platform.compiles > compilesBeforeToggle, "toggle_viewport action must re-render");
        assertEquals(348, fx.platform.lastCanvas.width());
        assertTrue(plainTextWithoutObjects(fx.platform.lastCanvas.compile()).contains("VP=compact"));
    }

    @Test
    void yamlMenuCommandAliasesParseAndEngineRegistrationLifecycle(@TempDir Path tmpDir) throws Exception {
        assertCommandAndAliases("showcase_hub.yml", "showcase", List.of("demos", "hub"));
        assertCommandAndAliases("demo_form.yml", "feedback", List.of());
        assertCommandAndAliases("class_selector.yml", "classes", List.of("class", "rpg"));
        assertCommandAndAliases("class_skills.yml", "skills", List.of("skilltree"));
        assertCommandAndAliases("wayfinder.yml", "wayfinder", List.of("nav", "compass"));
        assertCommandAndAliases("wayfinder_warps.yml", "warps", List.of());

        EngineFixture fx = new EngineFixture(tmpDir);
        Path menusDir = tmpDir.resolve("menus");
        Files.createDirectories(menusDir);
        for (String name : List.of("showcase_hub.yml", "demo_form.yml", "class_selector.yml",
            "class_skills.yml", "wayfinder.yml", "wayfinder_warps.yml")) {
            Files.copy(exampleMenuPath(name), menusDir.resolve(name));
        }
        Files.writeString(menusDir.resolve("reserved_probe.yml"), """
            id: reserved_probe
            width: 120
            height: 40
            command: dialogapi
            aliases: [dapi, probealias]
            elements: []
            """);
        fx.engine.reloadAll();
        Map<String, String> registered = fx.engine.registeredMenuCommands();
        Map<String, String> expected = new LinkedHashMap<>();
        expected.put("showcase", "showcase_hub");
        expected.put("demos", "showcase_hub");
        expected.put("hub", "showcase_hub");
        expected.put("feedback", "demo_form");
        expected.put("classes", "class_selector");
        expected.put("class", "class_selector");
        expected.put("rpg", "class_selector");
        expected.put("skills", "class_skills");
        expected.put("skilltree", "class_skills");
        expected.put("wayfinder", "wayfinder");
        expected.put("nav", "wayfinder");
        expected.put("compass", "wayfinder");
        expected.put("warps", "wayfinder_warps");
        expected.put("probealias", "reserved_probe");
        assertEquals(expected, registered);
        assertFalse(registered.containsKey("dialogapi"), "Reserved /dialogapi must never be overwritten");
        assertFalse(registered.containsKey("dapi"), "Reserved /dapi must never be overwritten");
        assertTrue(fx.engine.menuIds().containsAll(new LinkedHashSet<>(expected.values())));

        fx.engine.shutdown();
        assertTrue(fx.engine.registeredMenuCommands().isEmpty(), "shutdown must clear dynamic menu commands");
    }

    @Test
    void pixelCanvasCompileCachingAndFastSignatureDeterminism() {
        SpriteAtlas atlas = new SpriteAtlas();
        atlas.registerIcon("cache_ico", PackIO.solidRect(8, 8, 0xFF4CC9F0));
        atlas.registerIconYs(24);
        PixelCanvas canvas = new PixelCanvas(atlas, 120, 48);
        canvas.drawSprite("cache_ico", 4, 24, 0xFFFFFF);
        canvas.drawText("cache me", 4, 8, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
        String sig1 = canvas.fastSignature();
        assertEquals(sig1, canvas.fastSignature(), "fastSignature must be deterministic");
        assertEquals(sig1, canvas.fastSignature(), "fastSignature must remain deterministic across repeated calls");
        assertFalse(sig1.isEmpty());

        PixelCanvas twin = new PixelCanvas(atlas, 120, 48);
        twin.drawSprite("cache_ico", 4, 24, 0xFFFFFF);
        twin.drawText("cache me", 4, 8, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
        assertEquals(sig1, twin.fastSignature(), "Identical draws on the same atlas must share a fastSignature");

        Component first = canvas.compile();
        Component second = canvas.compile();
        assertSame(first, second, "compile() must return its cached component without rebuilding");
        assertEquals(first, second);
        assertEquals(sig1, canvas.fastSignature(), "compile() must not mutate the canvas signature");

        canvas.drawSprite("cache_ico", 60, 24, 0xFF52D17B);
        String afterDrawSig = canvas.fastSignature();
        assertNotEquals(sig1, afterDrawSig, "A new draw must change fastSignature");
        assertEquals(afterDrawSig, canvas.fastSignature(), "fastSignature stays deterministic after a draw");
        Component afterDraw = canvas.compile();
        assertNotSame(first, afterDraw, "A new draw must invalidate the compile cache");
        assertNotEquals(GsonComponentSerializer.gson().serialize(first), GsonComponentSerializer.gson().serialize(afterDraw));
        assertSame(afterDraw, canvas.compile(), "compile() must cache the post-draw component again");
    }

    @Test
    void allNineMenusRenderInCompactAndWideWithLeanJsonAndCursorConservation() throws Exception {
        List<LoadedMenu> menus = loadAllNineMenus();
        assertEquals(9, menus.size(), "All nine shipped menus must be covered");
        ResourcePackBuilder.BuiltPack built = buildPack(menus);
        CanvasAndFontPropertiesTest.FontSimulator sim = CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());
        Set<String> strictBudgetMenus = Set.of("welcome", "showcase_hub", "demo_visuals", "demo_form", "demo_settings");
        for (LoadedMenu lm : menus) {
            for (DialogViewport vp : List.of(DialogViewport.COMPACT, DialogViewport.WIDE)) {
                String label = lm.id() + "/" + vp.id();
                PixelCanvas canvas = renderMenu(lm, built, vp);
                assertTrue(canvas.width() <= vp.safeWidth(), label + " width " + canvas.width() + " > " + vp.safeWidth());
                assertTrue(canvas.height() <= vp.safeHeight(), label + " height " + canvas.height() + " > " + vp.safeHeight());
                int plainWidth = PaperDialogPlatform.plainMessageWidthFor(canvas.width());
                assertTrue(plainWidth <= vp.maxPlainMessageWidth(),
                    label + " plainMessageWidth " + plainWidth + " > " + vp.maxPlainMessageWidth());
                assertTrue(plainWidth - 16 >= canvas.width(),
                    label + " plainMessageWidth " + plainWidth + " minus 16 < canvas width " + canvas.width());
                assertEquals(0, lm.menu().refreshTicks(), label + " must be click-driven with zero live refresh ticks");
                Component compiled = canvas.compile();
                String plain = plainTextWithoutObjects(compiled);
                assertFalse(plain.contains(" "), label + " compiled component contains breakable ASCII spaces");
                sim.verifyCanvas(canvas, compiled);
                String json = GsonComponentSerializer.gson().serialize(compiled);
                int jsonBytes = json.getBytes(StandardCharsets.UTF_8).length;
                assertTrue(jsonBytes <= 12_288, label + " JSON bytes " + jsonBytes + " exceeds 12,288");
                if (strictBudgetMenus.contains(lm.id())) {
                    assertTrue(jsonBytes < 10_240, label + " JSON bytes " + jsonBytes + " exceeds strict 10,240 budget");
                }
                assertTrue(canvas.allowedActions().contains("toggle_viewport"),
                    label + " must expose toggle_viewport in allowedActions");
            }
        }
    }

    @Test
    void unifiedAllExamplesPackIsUltraLeanAndPassesNexoReader(@TempDir Path tmpDir) throws Exception {
        List<LoadedMenu> menus = loadAllShippedMenus();
        List<Path> exampleFiles = exampleMenuFiles();
        assertFalse(exampleFiles.isEmpty(), "dialogapi/examples must contain shipped example menus");
        assertEquals(exampleFiles.size() + 1, menus.size(), "welcome + every examples/*.yml must be loaded");
        Set<String> ids = new LinkedHashSet<>();
        for (LoadedMenu lm : menus) ids.add(lm.id());
        assertTrue(ids.containsAll(Set.of(
            "welcome", "showcase_hub", "demo_widgets", "demo_overlays", "demo_loadout",
            "demo_native_hub", "demo_confirm", "demo_links")), "Missing expected shipped menus: " + ids);

        ResourcePackBuilder.BuiltPack built = buildPack(menus);
        Map<String, byte[]> entries = unzip(built.zipBytes());

        Path tmpZip = tmpDir.resolve("dialogapi-all-examples.zip");
        Files.write(tmpZip, built.zipBytes());
        ResourcePack parsed = MinecraftResourcePackReader.minecraft().readFromZipFile(tmpZip);
        assertNotNull(parsed.packMeta());
        assertEquals(75, parsed.packMeta().formats().min().major());
        assertEquals(104, parsed.packMeta().formats().max().major());
        assertTrue(parsed.unknownFiles().isEmpty(),
            "Root unknownFiles must be empty, got " + parsed.unknownFiles().keySet());
        assertEquals(2, parsed.overlays().size(), "Both shader overlays must remain intact");
        Set<String> overlayDirs = new LinkedHashSet<>();
        for (Overlay ov : parsed.overlays()) {
            overlayDirs.add(ov.directory());
            assertEquals(4, ov.unknownFiles().size(),
                "Each overlay must contain its 4 exact shaders: " + ov.directory());
        }
        assertEquals(Set.of("oath_v75", "oath_v97"), overlayDirs);
        for (String ov : List.of("oath_v75", "oath_v97")) {
            assertTrue(entries.containsKey(ov + "/assets/minecraft/shaders/post/box_blur.fsh"), ov + " box_blur.fsh");
            assertTrue(entries.containsKey(ov + "/assets/minecraft/shaders/core/gui.fsh"), ov + " gui.fsh");
            assertTrue(entries.containsKey(ov + "/assets/minecraft/shaders/core/position_tex_color.vsh"), ov + " position_tex_color.vsh");
            assertTrue(entries.containsKey(ov + "/assets/minecraft/shaders/core/position_tex_color.fsh"), ov + " position_tex_color.fsh");
        }
        assertFalse(entries.containsKey("assets/minecraft/shaders/post/box_blur.fsh"));
        assertFalse(entries.containsKey("assets/minecraft/shaders/core/gui.fsh"));

        assertTrue(entries.size() <= 450,
            "Unified all-menus pack must stay ultra-lean (<=450 files), got " + entries.size()
                + " (" + packBreakdown(entries) + ")");
        assertTrue(built.fileCount() <= 450,
            "BuiltPack.fileCount must stay ultra-lean (<=450), got " + built.fileCount());
    }

    @Test
    void allShippedMenusRenderInCompactAndWideWithZeroSpacesLeanJsonAndSafeWidths() throws Exception {
        List<LoadedMenu> menus = loadAllShippedMenus();
        ResourcePackBuilder.BuiltPack built = buildPack(menus);
        for (LoadedMenu lm : menus) {
            for (DialogViewport vp : List.of(DialogViewport.COMPACT, DialogViewport.WIDE)) {
                String label = lm.id() + "/" + vp.id();
                PixelCanvas canvas = renderMenu(lm, built, vp);
                assertTrue(canvas.width() > 0 && canvas.width() <= vp.safeWidth(),
                    label + " width " + canvas.width() + " outside [1," + vp.safeWidth() + "]");
                assertTrue(canvas.height() > 0 && canvas.height() <= vp.safeHeight(),
                    label + " height " + canvas.height() + " outside [1," + vp.safeHeight() + "]");
                assertEquals(canvas.width() + 24, PaperDialogPlatform.plainMessageWidthFor(canvas.width()),
                    label + " plainMessageWidthFor must equal canvas.width() + 24");
                Component compiled = canvas.compile();
                // PlainTextComponentSerializer renders ObjectComponent placeholders like "[Kowa head]" with
                // spaces; the compiled TextComponent content itself must contain zero breakable ASCII spaces.
                String plain = plainTextWithoutObjects(compiled);
                assertFalse(plain.contains(" "), label + " compiled plain_message contains breakable ASCII spaces");
                assertFalse(plain.contains("\r") || plain.contains("\t"), label + " compiled plain_message contains CR/TAB");
                String json = GsonComponentSerializer.gson().serialize(compiled);
                JsonParser.parseString(json);
                int jsonBytes = json.getBytes(StandardCharsets.UTF_8).length;
                assertTrue(jsonBytes <= 12_288, label + " JSON bytes " + jsonBytes + " exceeds 12,288");
            }
        }
    }

    @Test
    void demoWidgetsInteractiveStatesDriveHitboxesAndVisuals() throws Exception {
        LoadedMenu widgets = loadExampleMenu("demo_widgets.yml");
        ResourcePackBuilder.BuiltPack built = buildPack(List.of(widgets));

        PixelCanvas closed = renderMenuState(widgets, built, DialogViewport.COMPACT, Map.of());
        assertEquals("set_state:__dd_biome_preset=true", closed.hitTest(92, 58),
            "Closed dropdown trigger must open the option panel");
        assertEquals("toggle_state:hud_enabled", closed.hitTest(250, 52), "Toggle row hitbox");
        assertEquals("toggle_state:sound_fx", closed.hitTest(250, 84), "sound_fx checkbox hitbox");
        assertEquals("toggle_state:auto_save", closed.hitTest(250, 116), "auto_save checkbox hitbox");
        assertEquals("set_state:difficulty=peaceful", closed.hitTest(30, 100), "Segmented option 0");
        assertEquals("set_state:difficulty=normal", closed.hitTest(80, 100), "Segmented option 1");
        assertEquals("set_state:difficulty=hard", closed.hitTest(140, 100), "Segmented option 2");
        assertEquals("step_state:particle_density:-20:0:100", closed.hitTest(100, 134), "Stepper decrement");
        assertEquals("step_state:particle_density:20:0:100", closed.hitTest(160, 134), "Stepper increment");
        assertEquals("set_state:notif_mode=toast", closed.hitTest(250, 160), "Radio option toast");
        assertEquals("set_state:notif_mode=chat", closed.hitTest(250, 182), "Radio option chat");

        PixelCanvas open = renderMenuState(widgets, built, DialogViewport.COMPACT,
            Map.of("__dd_biome_preset", true));
        assertNotEquals(closed.fastSignature(), open.fastSignature(),
            "Open dropdown must render a distinct canvas");
        String dismiss = "set_state:__dd_biome_preset=false";
        assertEquals(dismiss, open.hitTest(5, 5), "Dropdown top backdrop dismiss");
        assertEquals(dismiss, open.hitTest(5, 100), "Dropdown left backdrop dismiss");
        assertEquals(dismiss, open.hitTest(340, 100), "Dropdown right backdrop dismiss");
        assertEquals(dismiss, open.hitTest(200, 210), "Dropdown bottom backdrop dismiss");
        assertEquals(dismiss, open.hitTest(92, 58), "Open trigger is covered by backdrop dismiss");
        assertEquals("set_state:biome_preset=plains;set_state:__dd_biome_preset=false",
            open.hitTest(100, 81), "Open dropdown row 0");
        assertEquals("set_state:biome_preset=nether;set_state:__dd_biome_preset=false",
            open.hitTest(100, 97), "Open dropdown row 1");
        assertEquals("set_state:biome_preset=end;set_state:__dd_biome_preset=false",
            open.hitTest(100, 113), "Open dropdown row 2");
        assertEquals("set_state:biome_preset=deep_dark;set_state:__dd_biome_preset=false",
            open.hitTest(100, 129), "Open dropdown row 3");
        assertFalse(open.allowedActions().contains("toggle_state:hud_enabled"),
            "Open dropdown overlay must isolate underlying base hitboxes");

        PixelCanvas zero = renderMenuState(widgets, built, DialogViewport.COMPACT,
            Map.of("particle_density", 0));
        assertEquals("noop", zero.hitTest(100, 134), "Stepper decrement disabled at min bound");
        assertEquals("step_state:particle_density:20:0:100", zero.hitTest(160, 134),
            "Stepper increment enabled at min bound");
        PixelCanvas hundred = renderMenuState(widgets, built, DialogViewport.COMPACT,
            Map.of("particle_density", 100));
        assertEquals("step_state:particle_density:-20:0:100", hundred.hitTest(100, 134),
            "Stepper decrement enabled at max bound");
        assertEquals("noop", hundred.hitTest(160, 134), "Stepper increment disabled at max bound");
        assertTrue(hasExactTextDraw(zero, "0%"), "Stepper clamps display to min 0%");
        assertTrue(hasExactTextDraw(hundred, "100%"), "Stepper display reaches max 100%");
        assertNotEquals(zero.fastSignature(), hundred.fastSignature(), "Stepper bounds alter visuals");
        PixelCanvas clampedLow = renderMenuState(widgets, built, DialogViewport.COMPACT,
            Map.of("particle_density", -50));
        assertEquals("noop", clampedLow.hitTest(100, 134), "Below-min state clamps decrement to disabled");
        PixelCanvas clampedHigh = renderMenuState(widgets, built, DialogViewport.COMPACT,
            Map.of("particle_density", 250));
        assertEquals("noop", clampedHigh.hitTest(160, 134), "Above-max state clamps increment to disabled");
        assertTrue(hasExactTextDraw(clampedHigh, "100%"), "Above-max state displays 100%");

        LinkedHashSet<String> stateSignatures = new LinkedHashSet<>();
        stateSignatures.add(closed.fastSignature());
        Map<String, StateVariant> variants = new LinkedHashMap<>();
        variants.put("hud off", new StateVariant(Map.of("hud_enabled", false), "toggle_state:hud_enabled", 250, 52));
        variants.put("sound off", new StateVariant(Map.of("sound_fx", false), "toggle_state:sound_fx", 250, 84));
        variants.put("auto on", new StateVariant(Map.of("auto_save", true), "toggle_state:auto_save", 250, 116));
        variants.put("difficulty hard", new StateVariant(Map.of("difficulty", "hard"), "set_state:difficulty=hard", 140, 100));
        variants.put("radio chat", new StateVariant(Map.of("notif_mode", "chat"), "set_state:notif_mode=chat", 250, 182));
        variants.put("radio off", new StateVariant(Map.of("notif_mode", "off"), "set_state:notif_mode=off", 250, 204));
        for (Map.Entry<String, StateVariant> e : variants.entrySet()) {
            StateVariant v = e.getValue();
            PixelCanvas canvas = renderMenuState(widgets, built, DialogViewport.COMPACT, v.state());
            assertEquals(v.action(), canvas.hitTest(v.x(), v.y()), e.getKey() + " hitbox");
            assertTrue(stateSignatures.add(canvas.fastSignature()),
                e.getKey() + " must render a distinct visual signature");
        }
        assertEquals("set_state:notif_mode=off", closed.hitTest(250, 204), "Radio option off");
    }

    private record StateVariant(Map<String, Object> state, String action, int x, int y) {}

    @Test
    void demoOverlaysAccordionAndConfirmModalStates() throws Exception {
        LoadedMenu overlays = loadExampleMenu("demo_overlays.yml");
        ResourcePackBuilder.BuiltPack built = buildPack(List.of(overlays));

        PixelCanvas base = renderMenuState(overlays, built, DialogViewport.COMPACT, Map.of());
        assertEquals("set_state:section=general", base.hitTest(50, 50), "Tabs first tab");
        assertEquals("set_state:section=audio", base.hitTest(150, 50), "Tabs second tab");
        assertEquals("set_state:section=alerts", base.hitTest(300, 50), "Tabs third tab");
        assertEquals("toggle_state:acc_open", base.hitTest(100, 104), "Collapsed accordion header");
        assertNull(base.hitTest(100, 146), "Collapsed accordion must not expose body child hitbox");
        assertEquals("set_state:toast_visible=false", base.hitTest(325, 75), "Toast dismiss hitbox");
        assertEquals("set_state:confirm_open=true", base.hitTest(50, 183), "Reset profile modal trigger");
        assertTrue(hasTextDrawContaining(base, "PAGE 1: OVERLAY PRIMITIVES"), "Base canvas draws page content");
        assertTrue(hasTextDrawContaining(base, "TIP: CLICK TABS"), "Base canvas draws toast text");

        PixelCanvas accOpen = renderMenuState(overlays, built, DialogViewport.COMPACT,
            Map.of("acc_open", true));
        assertNotEquals(base.fastSignature(), accOpen.fastSignature(), "Expanded accordion must render a distinct canvas");
        assertEquals("toggle_state:acc_open", accOpen.hitTest(100, 104), "Expanded accordion header");
        assertEquals("toggle_state:adv_mode", accOpen.hitTest(100, 146), "Expanded accordion body child toggle");
        assertTrue(accOpen.allowedActions().contains("toggle_state:adv_mode"));

        PixelCanvas confirmOpen = renderMenuState(overlays, built, DialogViewport.COMPACT,
            Map.of("confirm_open", true));
        assertNotEquals(base.fastSignature(), confirmOpen.fastSignature(), "Modal must render a distinct canvas");
        assertNotEquals(accOpen.fastSignature(), confirmOpen.fastSignature(), "Modal must differ from expanded accordion");
        String cancel = "set_state:confirm_open=false";
        String confirm = "set_state:confirm_open=false;set_state:page=1;set_state:acc_open=false;"
            + "set_state:toast_visible=true;set_state:toast_msg=PROFILE RESET COMPLETE";
        assertEquals(confirm, confirmOpen.hitTest(250, 148), "Modal confirm button hitbox");
        assertEquals(cancel, confirmOpen.hitTest(100, 148), "Modal cancel button hitbox");
        assertEquals(cancel, confirmOpen.hitTest(5, 5), "Modal top backdrop dismiss");
        assertEquals(cancel, confirmOpen.hitTest(5, 100), "Modal left backdrop dismiss");
        assertEquals(cancel, confirmOpen.hitTest(340, 100), "Modal right backdrop dismiss");
        assertEquals(cancel, confirmOpen.hitTest(200, 200), "Modal bottom backdrop dismiss");
        assertNull(confirmOpen.hitTest(200, 110), "Modal body interior has no stray underlying hitbox");
        assertTrue(confirmOpen.allowedActions().contains(cancel), "Modal cancel action must be allowed");
        assertTrue(confirmOpen.allowedActions().contains(confirm), "Modal confirm action must be allowed");
        assertFalse(confirmOpen.allowedActions().contains("toggle_state:acc_open"),
            "Modal overlay must clear underlying accordion hitbox");
        assertFalse(confirmOpen.allowedActions().contains("set_state:confirm_open=true"),
            "Modal overlay must clear underlying reset trigger hitbox");
        assertFalse(hasTextDrawContaining(confirmOpen, "PAGE 1: OVERLAY PRIMITIVES"),
            "Modal overlay occlusion must remove underlying page text");
        assertFalse(hasTextDrawContaining(confirmOpen, "TIP: CLICK TABS"),
            "Modal overlay occlusion must remove underlying toast text");
    }

    @Test
    void demoLoadoutRendersBothViewportsWithNativeShowItemHovers() throws Exception {
        LoadedMenu loadout = loadExampleMenu("demo_loadout.yml");
        ResourcePackBuilder.BuiltPack built = buildPack(List.of(loadout));
        String featuredAction = "set_state:selected_item=ASTRAL BLADE;set_state:selected_rarity=LEGENDARY";
        for (DialogViewport vp : List.of(DialogViewport.COMPACT, DialogViewport.WIDE)) {
            PixelCanvas canvas = renderMenuState(loadout, built, vp, Map.of());
            assertEquals(vp == DialogViewport.COMPACT ? 348 : 552, canvas.width(),
                vp.id() + " demo_loadout width");
            assertEquals(vp == DialogViewport.COMPACT ? 224 : 256, canvas.height(),
                vp.id() + " demo_loadout height");
            assertEquals(featuredAction, canvas.hitTest(50, 50),
                vp.id() + " featured equipped slot hitbox");
            assertTrue(canvas.allowedActions().contains(featuredAction));
            Component compiled = canvas.compile();
            String json = GsonComponentSerializer.gson().serialize(compiled);
            JsonParser.parseString(json);
            assertTrue(json.contains("\"action\":\"show_item\""),
                vp.id() + " demo_loadout JSON must contain native show_item hovers");
            assertTrue(json.contains("minecraft:netherite_sword")
                    && json.contains("minecraft:diamond_chestplate")
                    && json.contains("minecraft:iron_ingot"),
                vp.id() + " demo_loadout JSON must serialize native item ids");
        }
    }

    @Test
    void demoNativeDialogTypeSpecsForExampleMenus() throws Exception {
        LoadedMenu hub = loadExampleMenu("demo_native_hub.yml");
        LoadedMenu confirm = loadExampleMenu("demo_confirm.yml");
        LoadedMenu links = loadExampleMenu("demo_links.yml");
        assertEquals("dialog_list", hub.menu().dialogType(), "demo_native_hub dialogType()");
        assertEquals("confirmation", confirm.menu().dialogType(), "demo_confirm dialogType()");
        assertEquals("server_links", links.menu().dialogType(), "demo_links dialogType()");

        ResourcePackBuilder.BuiltPack built = buildPack(List.of(hub, confirm, links));
        for (DialogViewport vp : List.of(DialogViewport.COMPACT, DialogViewport.WIDE)) {
            PixelCanvas hubCanvas = renderMenuState(hub, built, vp, Map.of());
            DialogTypeSpec.DialogList list = assertInstanceOf(DialogTypeSpec.DialogList.class, hubCanvas.dialogType(),
                vp.id() + " demo_native_hub must expose DialogTypeSpec.DialogList");
            assertEquals(List.of("demo_confirm", "demo_links", "demo_form"), list.menuIds());
            assertEquals(2, list.columns());
            assertEquals(150, list.buttonWidth());
            assertEquals("Close", plainTextWithoutObjects(list.exitLabel()));
            assertEquals("Native Minecraft Dialogs", plainTextWithoutObjects(hubCanvas.title()));
            assertEquals("Native Dialogs Hub", plainTextWithoutObjects(hubCanvas.externalTitle()));

            PixelCanvas confirmCanvas = renderMenuState(confirm, built, vp, Map.of());
            DialogTypeSpec.Confirmation confirmation = assertInstanceOf(DialogTypeSpec.Confirmation.class,
                confirmCanvas.dialogType(), vp.id() + " demo_confirm must expose DialogTypeSpec.Confirmation");
            assertEquals("Confirm Teleport", plainTextWithoutObjects(confirmation.yes().label()));
            assertEquals(130, confirmation.yes().width());
            assertEquals("sound:minecraft:entity.experience_orb.pickup:0.7:1.2;"
                    + "message:<green>Teleport confirmed!</green>;close",
                confirmation.yes().actionId());
            assertEquals("Cancel", plainTextWithoutObjects(confirmation.no().label()));
            assertEquals(110, confirmation.no().width());
            assertEquals("message:<gray>Cancelled.</gray>;close", confirmation.no().actionId());
            assertEquals("Confirm Teleport", plainTextWithoutObjects(confirmCanvas.title()));
            assertEquals("Confirmation Dialog", plainTextWithoutObjects(confirmCanvas.externalTitle()));

            PixelCanvas linksCanvas = renderMenuState(links, built, vp, Map.of());
            DialogTypeSpec.ServerLinks serverLinks = assertInstanceOf(DialogTypeSpec.ServerLinks.class,
                linksCanvas.dialogType(), vp.id() + " demo_links must expose DialogTypeSpec.ServerLinks");
            assertEquals(2, serverLinks.columns());
            assertEquals(150, serverLinks.buttonWidth());
            assertEquals("Close", plainTextWithoutObjects(serverLinks.exitLabel()));
            assertEquals("Server Links", plainTextWithoutObjects(linksCanvas.title()));
            assertEquals("Server Links Screen", plainTextWithoutObjects(linksCanvas.externalTitle()));
        }
    }

    @Test
    void showcaseHubTabsRenderDistinctCanvasesAndExposeAllSeparatedDemos() throws Exception {
        LoadedMenu hub = loadExampleMenu("showcase_hub.yml");
        ResourcePackBuilder.BuiltPack built = buildPack(List.of(hub));
        String[] coreTargets = {
            "push_menu:demo_visuals", "push_menu:demo_form",
            "push_menu:demo_settings", "push_menu:class_selector"
        };
        String[] widgetTargets = {
            "push_menu:demo_widgets", "push_menu:demo_overlays",
            "push_menu:demo_loadout", "push_menu:demo_native_hub"
        };
        for (DialogViewport vp : List.of(DialogViewport.COMPACT, DialogViewport.WIDE)) {
            PixelCanvas core = renderMenuState(hub, built, vp, Map.of("hub_tab", "core"));
            PixelCanvas widgets = renderMenuState(hub, built, vp, Map.of("hub_tab", "widgets"));
            PixelCanvas v22 = renderMenuState(hub, built, vp, Map.of("hub_tab", "v22"));
            assertNotEquals(core.fastSignature(), widgets.fastSignature(),
                vp.id() + " hub_tab=core and hub_tab=widgets must render distinct canvases");
            assertNotEquals(widgets.fastSignature(), v22.fastSignature(),
                vp.id() + " hub_tab=widgets and hub_tab=v22 must render distinct canvases");
            int midTabX = vp == DialogViewport.COMPACT ? 174 : 276;
            int rightTabX = vp == DialogViewport.COMPACT ? 300 : 480;
            assertEquals("set_state:hub_tab=core", core.hitTest(50, 47), vp.id() + " core tab hitbox");
            assertEquals("set_state:hub_tab=widgets", core.hitTest(midTabX, 47), vp.id() + " widgets tab hitbox");
            assertEquals("set_state:hub_tab=v22", core.hitTest(rightTabX, 47), vp.id() + " v22 tab hitbox");
            Set<String> coreActions = core.allowedActions();
            Set<String> widgetActions = widgets.allowedActions();
            Set<String> v22Actions = v22.allowedActions();
            assertTrue(coreActions.containsAll(Set.of(
                "push_menu:demo_visuals", "push_menu:demo_form", "push_menu:demo_settings",
                "push_menu:class_selector", "push_menu:wayfinder", "close")),
                vp.id() + " core tab allowedActions: " + coreActions);
            assertTrue(widgetActions.containsAll(Set.of(
                "push_menu:demo_widgets", "push_menu:demo_overlays", "push_menu:demo_loadout",
                "push_menu:demo_native_hub", "push_menu:wayfinder", "close")),
                vp.id() + " widgets tab allowedActions: " + widgetActions);
            assertTrue(v22Actions.containsAll(Set.of(
                "push_menu:demo_themes", "push_menu:demo_layout", "push_menu:wayfinder", "close")),
                vp.id() + " v22 tab allowedActions: " + v22Actions);
            for (String action : coreTargets) {
                assertFalse(widgetActions.contains(action),
                    vp.id() + " widgets tab must not expose core demo " + action);
            }
            for (String action : widgetTargets) {
                assertFalse(coreActions.contains(action),
                    vp.id() + " core tab must not expose widgets demo " + action);
            }
            int[][] cardCenters = vp == DialogViewport.COMPACT
                ? new int[][]{{92, 90}, {256, 90}, {92, 152}, {256, 152}}
                : new int[][]{{142, 102}, {409, 102}, {142, 182}, {409, 182}};
            for (int i = 0; i < cardCenters.length; i++) {
                assertEquals(coreTargets[i], core.hitTest(cardCenters[i][0], cardCenters[i][1]),
                    vp.id() + " core card " + i + " hitbox");
                assertEquals(widgetTargets[i], widgets.hitTest(cardCenters[i][0], cardCenters[i][1]),
                    vp.id() + " widgets card " + i + " hitbox");
            }
        }
    }

    private static String packBreakdown(Map<String, byte[]> entries) {
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (String name : entries.keySet()) {
            String group;
            if (name.startsWith("assets/dialogapi/font/y")) group = "font/y*.json";
            else if (name.startsWith("assets/dialogapi/font/")) group = "font/t|m|space";
            else if (name.startsWith("assets/dialogapi/textures/gui/")) group = "textures/gui";
            else if (name.startsWith("assets/dialogapi/textures/font/")) group = "textures/font";
            else if (name.startsWith("assets/dialogapi/textures/")) group = "textures/other";
            else if (name.startsWith("oath_v75/")) group = "overlay/v75";
            else if (name.startsWith("oath_v97/")) group = "overlay/v97";
            else if (name.startsWith("assets/minecraft/lang/")) group = "locale";
            else if (name.startsWith("assets/minecraft/shaders/")) group = "shaders/root";
            else group = "root/other";
            counts.merge(group, 1, Integer::sum);
        }
        return counts.toString();
    }

    private static boolean hasExactTextDraw(PixelCanvas canvas, String text) {
        for (PixelCanvas.TextDraw td : canvas.textDraws()) if (td.text().equals(text)) return true;
        return false;
    }

    private static boolean hasTextDrawContaining(PixelCanvas canvas, String needle) {
        for (PixelCanvas.TextDraw td : canvas.textDraws()) if (td.text().contains(needle)) return true;
        return false;
    }

    private static List<Path> exampleMenuFiles() throws Exception {
        for (Path candidate : List.of(Path.of("examples"), Path.of("dialogapi", "examples"))) {
            if (Files.isDirectory(candidate)) {
                try (var stream = Files.list(candidate)) {
                    return stream
                        .filter(p -> Files.isRegularFile(p) && p.getFileName().toString().endsWith(".yml"))
                        .sorted()
                        .toList();
                }
            }
        }
        throw new AssertionError("Missing examples directory (cwd=" + Path.of("").toAbsolutePath() + ")");
    }

    private static List<LoadedMenu> loadAllShippedMenus() throws Exception {
        List<LoadedMenu> menus = new ArrayList<>();
        YamlMenu welcome = YamlMenu.load(
            new InputStreamReader(DialogApiEngineTest.class.getResourceAsStream("/menus/welcome.yml"), StandardCharsets.UTF_8), "welcome");
        menus.add(new LoadedMenu(welcome.id(), welcome));
        for (Path file : exampleMenuFiles()) {
            YamlMenu menu = YamlMenu.load(file);
            menus.add(new LoadedMenu(menu.id(), menu));
        }
        return List.copyOf(menus);
    }

    private static LoadedMenu loadExampleMenu(String file) throws Exception {
        YamlMenu menu = YamlMenu.load(exampleMenuPath(file));
        return new LoadedMenu(menu.id(), menu);
    }

    private static PixelCanvas renderMenuState(LoadedMenu lm, ResourcePackBuilder.BuiltPack built,
                                               DialogViewport vp, Map<String, Object> overrides) {
        Map<String, Object> state = new HashMap<>(lm.menu().stateDefaults());
        state.put("player", "Kowa");
        state.put("viewport", vp.id());
        if (overrides != null) state.putAll(overrides);
        return lm.menu().render(built.atlas(), state);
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

    @Test
    void popMenuPreservesLivePersistedViewportAfterTogglingInsideSubMenu(@TempDir Path tmpDir) throws Exception {
        EngineFixture fx = new EngineFixture(tmpDir);
        Path menusDir = tmpDir.resolve("menus");
        Files.createDirectories(menusDir);
        Files.writeString(menusDir.resolve("parent_vp.yml"), """
            id: parent_vp
            breakpoints:
              compact:
                width: 348
                height: 120
                elements:
                  - { type: text, text: "PARENT-COMPACT", x: 10, y: 10 }
                  - { type: hitbox, x: 10, y: 30, width: 80, height: 18, action: "push_menu:child_vp" }
              wide:
                width: 552
                height: 160
                elements:
                  - { type: text, text: "PARENT-WIDE", x: 10, y: 10 }
                  - { type: hitbox, x: 10, y: 30, width: 80, height: 18, action: "push_menu:child_vp" }
            """);
        Files.writeString(menusDir.resolve("child_vp.yml"), """
            id: child_vp
            breakpoints:
              compact:
                width: 348
                height: 120
                elements:
                  - { type: hitbox, x: 10, y: 10, width: 60, height: 18, action: "toggle_viewport" }
                  - { type: hitbox, x: 80, y: 10, width: 60, height: 18, action: "back" }
              wide:
                width: 552
                height: 160
                elements:
                  - { type: hitbox, x: 10, y: 10, width: 60, height: 18, action: "toggle_viewport" }
                  - { type: hitbox, x: 80, y: 10, width: 60, height: 18, action: "back" }
            """);
        fx.engine.rebuildPack();
        fx.engine.markPackLoaded(fx.pid, true);

        fx.engine.open(fx.player, "parent_vp");
        assertEquals(348, fx.platform.lastCanvas.width(), "Parent opens in default compact viewport");

        fx.engine.handleClickAction(fx.player, "push_menu:child_vp");
        assertEquals("child_vp", fx.engine.activeMenuId(fx.player));
        assertEquals(348, fx.platform.lastCanvas.width());

        fx.engine.handleClickAction(fx.player, "toggle_viewport");
        assertEquals(DialogViewport.WIDE, fx.engine.viewport(fx.player));
        assertEquals(552, fx.platform.lastCanvas.width(), "Child switched to wide");

        fx.engine.handleClickAction(fx.player, "back");
        assertEquals("parent_vp", fx.engine.activeMenuId(fx.player));
        assertEquals(552, fx.platform.lastCanvas.width(),
            "Popping back to parent must reflect the player's updated persisted WIDE viewport, not stale history compact");
        assertEquals("wide", fx.engine.sessionState(fx.player).get("viewport"));
    }

    private record LoadedMenu(String id, YamlMenu menu) {}

    private static List<LoadedMenu> loadAllNineMenus() throws Exception {
        List<LoadedMenu> menus = new ArrayList<>();
        YamlMenu welcome = YamlMenu.load(
            new InputStreamReader(DialogApiEngineTest.class.getResourceAsStream("/menus/welcome.yml"), StandardCharsets.UTF_8), "welcome");
        menus.add(new LoadedMenu(welcome.id(), welcome));
        for (String name : List.of("showcase_hub.yml", "demo_visuals.yml", "demo_form.yml", "demo_settings.yml",
            "class_selector.yml", "class_skills.yml", "wayfinder.yml", "wayfinder_warps.yml")) {
            YamlMenu menu = YamlMenu.load(exampleMenuPath(name));
            menus.add(new LoadedMenu(menu.id(), menu));
        }
        return List.copyOf(menus);
    }

    private static ResourcePackBuilder.BuiltPack buildPack(List<LoadedMenu> menus) {
        List<Consumer<SpriteAtlas>> contributors = new ArrayList<>();
        for (LoadedMenu lm : menus) contributors.add(lm.menu()::contributeToAtlas);
        return ResourcePackBuilder.build(ResourcePackBuilder.Options.defaults(), null, contributors, Map.of());
    }

    private static PixelCanvas renderMenu(LoadedMenu lm, ResourcePackBuilder.BuiltPack built, DialogViewport vp) {
        Map<String, Object> state = new HashMap<>(lm.menu().stateDefaults());
        state.put("player", "Kowa");
        state.put("viewport", vp.id());
        return lm.menu().render(built.atlas(), state);
    }

    private static void assertHitbox(PixelCanvas canvas, int x, int y, int w, int h, String expected, String label) {
        assertEquals(expected, canvas.hitTest(x, y), label + " top-left");
        assertEquals(expected, canvas.hitTest(x + w - 1, y), label + " top-right");
        assertEquals(expected, canvas.hitTest(x, y + h - 1), label + " bottom-left");
        assertEquals(expected, canvas.hitTest(x + w - 1, y + h - 1), label + " bottom-right");
        assertEquals(expected, canvas.hitTest(x + w / 2, y + h / 2), label + " center");
        if (x > 0) assertNull(canvas.hitTest(x - 1, y), label + " left outside");
        assertNull(canvas.hitTest(x + w, y), label + " right outside");
        if (y > 0) assertNull(canvas.hitTest(x, y - 1), label + " top outside");
        assertNull(canvas.hitTest(x, y + h), label + " bottom outside");
    }

    private static void assertCommandAndAliases(String file, String command, List<String> aliases) throws Exception {
        YamlMenu menu = YamlMenu.load(exampleMenuPath(file));
        assertEquals(command, menu.command(), file + " command");
        assertEquals(aliases, menu.aliases(), file + " aliases");
    }

    private static final class EngineFixture {
        final Path tmpDir;
        final YamlConfiguration cfg = new YamlConfiguration();
        final AtomicLong clock = new AtomicLong();
        final Plugin plugin;
        final CapturingPlatform platform = new CapturingPlatform();
        final DialogEngine engine;
        final Player player;
        final UUID pid = UUID.randomUUID();

        EngineFixture(Path tmpDir) {
            this.tmpDir = tmpDir;
            cfg.set("pack.hosting", "none");
            cfg.set("pack.disable-menu-blur", true);
            cfg.set("pack.transparent-menu-backdrop", true);
            cfg.set("pack.include-chrome-shaders", true);
            cfg.set("cache.prewarm", false);
            cfg.set("clicks.min-interval-ms", 0);
            Logger logger = Logger.getLogger("DialogApiEngineTest");
            plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getDataFolder" -> tmpDir.toFile();
                case "getConfig" -> cfg;
                case "getLogger" -> logger;
                case "getName" -> "DialogApiEngineTestPlugin";
                case "isEnabled" -> true;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "DialogApiEngineTestPlugin";
                default -> defaultValue(method.getReturnType());
            });
            engine = new DialogEngine(plugin, platform, clock::get);
            player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getUniqueId" -> pid;
                case "getName" -> "Tester";
                case "isOnline" -> true;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "Tester";
                default -> defaultValue(method.getReturnType());
            });
        }
    }

    private static final class CapturingPlatform implements DialogPlatform {
        PixelCanvas lastCanvas;
        int compiles, shows, closes;

        @Override public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) {
            compiles++;
            lastCanvas = canvas;
            return null;
        }
        @Override public void showDialog(Player player, Dialog dialog) { shows++; }
        @Override public void closeDialog(Player player) { closes++; }
        @Override public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {}
        @Override public String extractClickAction(io.papermc.paper.event.player.PlayerCustomClickEvent event) { return null; }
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
        Map<String, byte[]> map = new HashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null; ) map.put(e.getName(), zis.readAllBytes());
        }
        return map;
    }
}
