package dev.kowa.dialogapi.skript;

import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ScriptMenuCompileTest {

    @Test
    void builderCompilesToYamlMenuAndRendersElements() {
        ScriptMenu menu = new ScriptMenu("Shop", 320, 160);
        assertDoesNotThrow(() -> menu.setRefreshTicks(10));
        menu.setHideFooter(false);
        menu.setStateDefault("tab", "featured");
        assertDoesNotThrow(() -> menu.addRoundedBox("shop_bg", 300, 140, "#11141C", "#2B3246", "#1A2030"));
        assertDoesNotThrow(() -> menu.addSolidRect("shop_line", 120, 2, "#4CC9F0"));
        menu.addSpriteElement(new ScriptMenu.SpriteElement("shop_bg", "8", "8", null, null, null, null, null, null));
        menu.addSpriteElement(new ScriptMenu.SpriteElement("shop_line", "16", "80", "#4CC9F0", null, null, null, null, null));
        menu.addTextElement(new ScriptMenu.TextElement("Hello, {player}!", "160", "26", "#F4F6FA", "center",
            false, Boolean.TRUE, null, null, null, null, null, null));
        menu.addTextElement(new ScriptMenu.TextElement("MICRO LABEL", "160", "44", "#7A839E", "center",
            true, null, null, null, null, null, null, "tab == featured"));
        menu.addBarElement(new ScriptMenu.BarElement("24", "52", "{lvl}", 10, "#52D17B", null));
        menu.addHitboxElement(new ScriptMenu.HitboxElement("100", "100", 110, 20, "buy:vip", null, null));
        menu.addHitboxElement(new ScriptMenu.HitboxElement("20", "100", 70, 20, "close", null, "tab == featured"));

        YamlMenu yaml = menu.build();
        assertEquals("shop", yaml.id());
        assertEquals(320, menu.width());
        assertEquals(160, menu.height());
        assertFalse(yaml.hideFooter());
        assertEquals(10, yaml.refreshTicks());
        assertEquals("featured", yaml.stateDefaults().get("tab"));

        ResourcePackBuilder.BuiltPack pack = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(yaml::contributeToAtlas), Map.of());
        PixelCanvas canvas = yaml.render(pack.atlas(), Map.of("player", "Kowa", "lvl", 7, "tab", "featured"));
        assertEquals("buy:vip", canvas.hitTest(120, 108));
        assertEquals("close", canvas.hitTest(30, 108));
        canvas.compile();
    }

    @Test
    void animatedSpriteCompilesWithLoopAndTicks() {
        ScriptMenu menu = new ScriptMenu("animated", 200, 100);
        menu.setRefreshTicks(0);
        menu.addRoundedBox("pulse_a", 20, 20, "#11141C", "#2B3246", "#1A2030");
        menu.addRoundedBox("pulse_b", 20, 20, "#223344", "#4CC9F0", "#334455");
        menu.addSpriteElement(new ScriptMenu.SpriteElement("pulse_a", "10", "10", null,
            List.of("pulse_a", "pulse_b"), List.of("#4CC9F0", "#52D17B"), 2, "ping_pong", null));
        YamlMenu yaml = menu.build();
        assertEquals("animated", yaml.id());
        assertEquals(5, yaml.refreshTicks(), "Animated menus without explicit refresh ticks inherit the smallest frame-ticks value, clamped to 5");
        ResourcePackBuilder.BuiltPack pack = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(yaml::contributeToAtlas), Map.of());
        assertNotNull(yaml.render(pack.atlas(), Map.of("tick", 1)).compile());
        assertNotNull(yaml.render(pack.atlas(), Map.of("tick", 3)).compile());
    }

    @Test
    void assetPathsResolveFromScriptDirectory() {
        Path base = Path.of("/tmp/scripts/shop");
        assertEquals(Path.of("/tmp/scripts/shop/assets/bg.png").toAbsolutePath().normalize(),
            DialogSkriptService.resolveAssetPath(base, "assets/bg.png"));
        assertEquals(Path.of("/tmp/other/bg.png").toAbsolutePath().normalize(),
            DialogSkriptService.resolveAssetPath(base, "/tmp/other/bg.png"));
        assertEquals(Path.of("/tmp/scripts/shop/bg.png").toAbsolutePath().normalize(),
            DialogSkriptService.resolveAssetPath(base, "./bg.png"));
    }
}
