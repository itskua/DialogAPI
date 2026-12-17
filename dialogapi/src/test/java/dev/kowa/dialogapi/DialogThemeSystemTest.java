package dev.kowa.dialogapi;

import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.api.ThemeRegistry;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.dialogapi.platform.DialogPlatform;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** Wave 4A tests for the Theme System, zero-bloat tintable surfaces, and engine theme lifecycle. */
class DialogThemeSystemTest {

    // ---------- Built-in themes & WCAG contrast invariant ----------

    @Test
    void allSixBuiltInThemesPresentAndPassWcagContrastInvariant() {
        assertEquals(6, ThemePalette.BUILT_INS.size());
        Set<String> ids = new LinkedHashSet<>();
        for (ThemePalette theme : ThemePalette.BUILT_INS) ids.add(theme.id());
        assertEquals(Set.of(
            "obsidian_cyan", "gilded_aether", "parchment_codex",
            "nether_ember", "emerald_grove", "vanilla_slate"), ids);

        int lightCount = 0;
        for (ThemePalette theme : ThemePalette.BUILT_INS) {
            assertSame(theme, ThemePalette.builtInOrNull(theme.id()), "builtInOrNull must round-trip " + theme.id());
            if (theme.light()) {
                lightCount++;
                assertEquals("parchment_codex", theme.id(), "Only parchment_codex is light");
                assertFalse(theme.textShadow(), "Light theme must disable text shadow");
            } else {
                assertTrue(theme.textShadow(), "Dark theme must enable text shadow: " + theme.id());
            }

            double textSurface = contrastRatio(theme.text(), theme.surface());
            assertTrue(textSurface >= 4.5d,
                theme.id() + " text/surface contrast " + textSurface + " must be >= 4.5:1");
            double onAccentPrimary = contrastRatio(theme.onAccent(), theme.primary());
            assertTrue(onAccentPrimary >= 4.5d,
                theme.id() + " onAccent/primary contrast " + onAccentPrimary + " must be >= 4.5:1");
        }
        assertEquals(1, lightCount, "Exactly one built-in light theme");
        assertTrue(ThemePalette.PARCHMENT_CODEX.light());
        assertFalse(ThemePalette.PARCHMENT_CODEX.textShadow());
        for (ThemePalette dark : List.of(ThemePalette.OBSIDIAN_CYAN, ThemePalette.GILDED_AETHER,
            ThemePalette.NETHER_EMBER, ThemePalette.EMERALD_GROVE, ThemePalette.VANILLA_SLATE)) {
            assertFalse(dark.light(), dark.id() + " must be dark");
            assertTrue(dark.textShadow(), dark.id() + " must use text shadow");
        }
    }

    private static double relativeLuminance(int rgb) {
        double r = linearColor(((rgb >>> 16) & 0xFF) / 255.0d);
        double g = linearColor(((rgb >>> 8) & 0xFF) / 255.0d);
        double b = linearColor((rgb & 0xFF) / 255.0d);
        return 0.2126d * r + 0.7152d * g + 0.0722d * b;
    }

    private static double linearColor(double channel) {
        return channel <= 0.04045d
            ? channel / 12.92d
            : Math.pow((channel + 0.055d) / 1.055d, 2.4d);
    }

    private static double contrastRatio(int a, int b) {
        double la = relativeLuminance(a);
        double lb = relativeLuminance(b);
        double lighter = Math.max(la, lb);
        double darker = Math.min(la, lb);
        return (lighter + 0.05d) / (darker + 0.05d);
    }

    // ---------- Token & color resolution ----------

    @Test
    void tokenAndColorResolutionHandlesAliasesHexAndFallbacks() {
        ThemePalette p = ThemePalette.OBSIDIAN_CYAN;
        int fallback = 0x123456;

        assertEquals(p.primary(), p.resolveColor("$primary", fallback));
        assertEquals(p.gold(), p.resolveColor("${gold}", fallback));
        assertEquals(p.textMuted(), p.resolveColor("$text_muted", fallback));
        assertEquals(p.danger(), p.resolveColor("$danger", fallback));

        // Canonical aliases.
        assertEquals(p.primary(), p.resolveColor("$accent", fallback));
        assertEquals(p.gold(), p.resolveColor("$special", fallback));
        assertEquals(p.textMuted(), p.resolveColor("$muted", fallback));
        assertEquals(p.danger(), p.resolveColor("$error", fallback));
        assertEquals(p.elevated(), p.resolveColor("$surface_elevated", fallback));

        assertEquals(p.primary(), p.resolveToken("primary", 0));
        assertEquals(p.textMuted(), p.resolveToken("${text_muted}", 0));
        assertEquals(p.gold(), p.resolveToken("$special", 0));

        assertEquals(0xABCDEF, p.resolveColor("#ABCDEF", fallback));
        assertEquals(0x0A0B0C, p.resolveColor("0x0a0b0c", fallback));
        assertEquals(0xABCDEF, p.resolveColor("  #abcdef  ", fallback));

        assertEquals(fallback, p.resolveColor("$not_a_real_token", fallback));
        assertEquals(0x654321, p.resolveToken("nope", 0x654321));
        assertEquals(fallback, p.resolveColor("#nothex", fallback));
        assertTrue(ThemePalette.isTokenRef("$primary"));
        assertFalse(ThemePalette.isTokenRef("#FFFFFF"));
        assertEquals("gilded_aether", ThemePalette.normalizeId(" Gilded-Aether "));
    }

    // ---------- Custom theme YAML loading & extends inheritance ----------

    @Test
    void customThemeDirectoryLoadingExtendsInheritanceLightAutoDetectAndBuiltInProtection(@TempDir Path tmpDir) throws Exception {
        Path themesDir = tmpDir.resolve("themes");
        Files.createDirectories(themesDir);
        Files.writeString(themesDir.resolve("custom_aurora.yml"), """
            id: custom_aurora
            extends: gilded_aether
            primary: "#12ABEF"
            gold: "0x34CD56"
            """);
        Files.writeString(themesDir.resolve("sunlit_fork.yml"), """
            id: sunlit_fork
            extends: gilded_aether
            surface: "#E8DFC8"
            """);
        Files.writeString(themesDir.resolve("broken.yml"), "id: [unclosed\n");

        ThemeRegistry registry = new ThemeRegistry();
        Logger logger = Logger.getLogger("DialogThemeSystemTest");
        int loaded = registry.loadDirectory(themesDir, logger);
        assertEquals(2, loaded, "Malformed YAML must be skipped while both valid custom themes load");

        for (String builtIn : List.of(
            "obsidian_cyan", "gilded_aether", "parchment_codex",
            "nether_ember", "emerald_grove", "vanilla_slate")) {
            assertTrue(registry.contains(builtIn), "Built-in theme must remain present: " + builtIn);
        }

        ThemePalette custom = registry.getOrNull("custom_aurora");
        assertNotNull(custom, "Custom theme extending gilded_aether must load");
        assertEquals("custom_aurora", custom.id());
        assertEquals(0x12ABEF, custom.primary(), "Overridden primary token");
        assertEquals(0x34CD56, custom.gold(), "Overridden gold token");
        // Unspecified tokens inherit from gilded_aether.
        assertEquals(ThemePalette.GILDED_AETHER.bg(), custom.bg());
        assertEquals(ThemePalette.GILDED_AETHER.surface(), custom.surface());
        assertEquals(ThemePalette.GILDED_AETHER.surfaceAlt(), custom.surfaceAlt());
        assertEquals(ThemePalette.GILDED_AETHER.elevated(), custom.elevated());
        assertEquals(ThemePalette.GILDED_AETHER.recess(), custom.recess());
        assertEquals(ThemePalette.GILDED_AETHER.border(), custom.border());
        assertEquals(ThemePalette.GILDED_AETHER.divider(), custom.divider());
        assertEquals(ThemePalette.GILDED_AETHER.text(), custom.text());
        assertEquals(ThemePalette.GILDED_AETHER.textMuted(), custom.textMuted());
        assertEquals(ThemePalette.GILDED_AETHER.epic(), custom.epic());
        assertEquals(ThemePalette.GILDED_AETHER.danger(), custom.danger());
        assertFalse(custom.light(), "Dark inherited surface must auto-detect as dark");
        assertTrue(custom.textShadow());

        ThemePalette sunlit = registry.getOrNull("sunlit_fork");
        assertNotNull(sunlit);
        assertEquals(0xE8DFC8, sunlit.surface());
        assertTrue(sunlit.light(), "Light surface without explicit 'light' key must auto-detect as light");
        assertFalse(sunlit.textShadow());
        assertEquals(ThemePalette.GILDED_AETHER.primary(), sunlit.primary(), "Unspecified token inherited");

        // Built-in IDs are protected from unregister; custom IDs can be removed.
        assertFalse(registry.unregister("gilded_aether"), "Built-in theme must not be unregisterable");
        assertTrue(registry.contains("gilded_aether"));
        assertFalse(registry.unregister("obsidian_cyan"));
        assertTrue(registry.unregister("custom_aurora"));
        assertFalse(registry.contains("custom_aurora"));
        assertFalse(registry.unregister("custom_aurora"));
    }

    // ---------- 3-level resolution cascade ----------

    @Test
    void resolveCascadeHonorsPlayerMenuLockAndServerDefault() {
        ThemeRegistry registry = new ThemeRegistry();
        registry.setDefaultTheme("emerald_grove");

        assertEquals("emerald_grove", registry.resolve(null, null, false).id());
        assertEquals("emerald_grove", registry.resolve("", "  ", false).id());
        assertEquals("nether_ember", registry.resolve(null, "nether_ember", false).id(),
            "Menu override applies when no player override");
        assertEquals("vanilla_slate", registry.resolve("vanilla_slate", "nether_ember", false).id(),
            "Player override beats menu theme when unlocked");
        assertEquals("nether_ember", registry.resolve("vanilla_slate", "nether_ember", true).id(),
            "themeLocked=true must override player preference in favor of menu theme");
        assertEquals("emerald_grove", registry.resolve("vanilla_slate", null, true).id(),
            "Locked menu with no theme falls back to server default");
        assertEquals("emerald_grove", registry.resolve("missing_player", "missing_menu", false).id(),
            "Unknown IDs fall back to server default");
        assertEquals("vanilla_slate", registry.resolve("vanilla_slate", "missing_menu", false).id(),
            "Valid player override survives unknown menu theme");
        assertEquals("obsidian_cyan", new ThemeRegistry().resolve(null, null, false).id());
    }

    // ---------- Zero-pack-bloat invariant across all 6 built-in themes ----------

    @Test
    void themedWidgetsRegisterZeroAdditionalSpritesAndRenderDistinctValidThemes() throws Exception {
        YamlMenu menu = YamlMenu.load(new StringReader("""
            id: themed_zero_bloat
            width: 340
            height: 260
            elements:
              - { type: box, x: 10, y: 8, width: 320, height: 40 }
              - { type: button, label: Action, action: primary_action, variant: primary, x: 10, y: 56, width: 150, height: 20 }
              - { type: divider, x: 10, y: 84, width: 320 }
              - { type: toggle, key: flag, label: Flag, x: 10, y: 94, width: 150, height: 18 }
              - { type: stepper, key: lvl, x: 170, y: 94, width: 150, height: 20, min: 1, max: 5, step: 1 }
              - type: tabs
                key: tab
                x: 10
                y: 124
                width: 320
                height: 20
                tabs:
                  - { id: one, label: One }
                  - { id: two, label: Two }
              - { type: toast, text: Notice, tone: info, x: 10, y: 154, width: 320, height: 22 }
              - { type: item_slot, material: DIAMOND, name: Gem, rarity: rare, x: 10, y: 184, width: 160, height: 36 }
            """), "themed_zero_bloat");

        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(menu::contributeToAtlas), Map.of());
        SpriteAtlas atlas = built.atlas();
        // Explicitly contribute once more (idempotent) before taking the baseline sprite count.
        menu.contributeToAtlas(atlas);
        int baselineSprites = atlas.allSprites().size();
        assertTrue(baselineSprites > 0, "Themed widgets must register their tintable masks once at pack time");

        CanvasAndFontPropertiesTest.FontSimulator sim =
            CanvasAndFontPropertiesTest.FontSimulator.fromPackZip(built.zipBytes());
        Set<String> signatures = new LinkedHashSet<>();

        for (ThemePalette theme : ThemePalette.BUILT_INS) {
            Map<String, Object> state = new HashMap<>();
            state.put("viewport", "compact");
            state.put("theme", theme.id());
            state.put(ThemePalette.STATE_KEY, theme);
            state.put("flag", false);
            state.put("lvl", 2);
            state.put("tab", "one");

            PixelCanvas canvas = menu.render(atlas, state);
            assertEquals(baselineSprites, atlas.allSprites().size(),
                "Rendering " + theme.id() + " must not register any additional sprites");

            Component compiled = canvas.compile();
            String plain = PlainTextComponentSerializer.plainText().serialize(compiled);
            assertFalse(plain.contains(" "), theme.id() + " plain text must contain zero ASCII spaces");
            assertFalse(plain.contains("\r") || plain.contains("\t"),
                theme.id() + " plain text must contain zero CR/TAB");
            String json = GsonComponentSerializer.gson().serialize(compiled);
            assertFalse(json.contains(" "), theme.id() + " compiled JSON must contain zero ASCII spaces");
            sim.verifyCanvas(canvas, compiled);

            String sig = canvas.fastSignature();
            assertTrue(signatures.add(sig),
                "Theme " + theme.id() + " must produce a distinct canvas fastSignature (no dialogCache collision)");
        }
        assertEquals(6, signatures.size(), "All six built-in themes must render distinct signatures");
        assertEquals(baselineSprites, atlas.allSprites().size(),
            "All six theme renders combined must register zero additional sprites");
    }

    // ---------- Engine theme session / PDC / popMenu lifecycle ----------

    @Test
    void engineThemeApiClickActionsLockedMenuAndPopMenuLifecycle(@TempDir Path tmpDir) throws Exception {
        Fixture fx = new Fixture(tmpDir);
        fx.writeMenu("theme_menu.yml", """
            id: theme_menu
            width: 200
            height: 70
            elements:
              - { type: box, x: 10, y: 10, width: 180, height: 20, action: "set_theme:nether_ember" }
              - { type: box, x: 10, y: 40, width: 180, height: 20, action: "reset_theme" }
            """);
        fx.writeMenu("sub_menu.yml", """
            id: sub_menu
            width: 200
            height: 40
            elements:
              - { type: box, x: 10, y: 10, width: 180, height: 20, action: "set_theme:vanilla_slate" }
            """);
        fx.writeMenu("locked_menu.yml", """
            id: locked_menu
            theme: gilded_aether
            theme-locked: true
            width: 200
            height: 70
            elements:
              - { type: box, x: 10, y: 10, width: 180, height: 20, action: "set_theme:nether_ember" }
              - { type: box, x: 10, y: 40, width: 180, height: 20, action: "reset_theme" }
            """);
        fx.loadMenus();
        fx.engine.markPackLoaded(fx.pid, true);

        // Unknown themes are rejected; valid themes persist and update without an active session.
        assertEquals("obsidian_cyan", fx.engine.theme(fx.player).id());
        assertFalse(fx.engine.setTheme(fx.player, "does_not_exist"));
        assertEquals("obsidian_cyan", fx.engine.theme(fx.player).id());

        // API setTheme/resetTheme with an active session.
        fx.engine.open(fx.player, "theme_menu", Map.of());
        PixelCanvas defaultCanvas = fx.platform.lastCanvas;
        assertNotNull(defaultCanvas);
        String sigDefault = defaultCanvas.fastSignature();
        assertEquals("obsidian_cyan", fx.engine.sessionState(fx.player).get("theme"));
        assertEquals(ThemePalette.OBSIDIAN_CYAN, fx.engine.sessionState(fx.player).get(ThemePalette.STATE_KEY));

        assertTrue(fx.engine.setTheme(fx.player, "emerald_grove"));
        assertEquals("emerald_grove", fx.engine.sessionState(fx.player).get("theme"));
        assertEquals(ThemePalette.EMERALD_GROVE, fx.engine.sessionState(fx.player).get(ThemePalette.STATE_KEY));
        assertNotEquals(sigDefault, fx.platform.lastCanvas.fastSignature(), "setTheme must refresh visuals");
        assertEquals("emerald_grove", fx.engine.theme(fx.player).id());

        fx.engine.resetTheme(fx.player);
        assertEquals("obsidian_cyan", fx.engine.sessionState(fx.player).get("theme"));
        assertEquals(sigDefault, fx.platform.lastCanvas.fastSignature(), "resetTheme must restore default visuals");

        // Click action set_theme:<id> then reset_theme.
        assertEquals("set_theme:nether_ember", fx.platform.lastCanvas.hitTest(20, 15));
        fx.engine.handleClickAction(fx.player, "set_theme:nether_ember");
        assertEquals("nether_ember", fx.engine.sessionState(fx.player).get("theme"));
        assertEquals(ThemePalette.NETHER_EMBER, fx.engine.sessionState(fx.player).get(ThemePalette.STATE_KEY));
        assertNotEquals(sigDefault, fx.platform.lastCanvas.fastSignature());
        assertEquals("nether_ember", fx.engine.theme(fx.player).id());

        assertEquals("reset_theme", fx.platform.lastCanvas.hitTest(20, 45));
        fx.engine.handleClickAction(fx.player, "reset_theme");
        assertEquals("obsidian_cyan", fx.engine.sessionState(fx.player).get("theme"));
        assertEquals(sigDefault, fx.platform.lastCanvas.fastSignature());

        // theme-locked menu ignores the player's personal override.
        fx.engine.open(fx.player, "locked_menu", Map.of());
        String sigLocked = fx.platform.lastCanvas.fastSignature();
        assertEquals("gilded_aether", fx.engine.sessionState(fx.player).get("theme"));
        assertEquals(ThemePalette.GILDED_AETHER, fx.engine.sessionState(fx.player).get(ThemePalette.STATE_KEY));
        assertEquals("gilded_aether", fx.engine.theme(fx.player, "locked_menu").id());

        assertTrue(fx.engine.setTheme(fx.player, "emerald_grove"));
        assertEquals("gilded_aether", fx.engine.sessionState(fx.player).get("theme"),
            "theme-locked menu must keep its menu theme");
        assertEquals(sigLocked, fx.platform.lastCanvas.fastSignature());
        assertEquals("emerald_grove", fx.engine.theme(fx.player).id(),
            "Personal preference is still stored for unlocked menus");
        assertEquals("gilded_aether", fx.engine.theme(fx.player, "locked_menu").id());

        // Click actions on a locked menu cannot change its rendered theme.
        fx.engine.handleClickAction(fx.player, "reset_theme");
        assertEquals("gilded_aether", fx.engine.sessionState(fx.player).get("theme"));
        fx.engine.handleClickAction(fx.player, "set_theme:nether_ember");
        assertEquals("gilded_aether", fx.engine.sessionState(fx.player).get("theme"));
        assertEquals(sigLocked, fx.platform.lastCanvas.fastSignature());
        assertEquals("nether_ember", fx.engine.theme(fx.player).id());

        // Live theme change inside a sub-menu must survive popMenu back to the parent.
        fx.engine.resetTheme(fx.player);
        fx.engine.open(fx.player, "theme_menu", Map.of());
        String sigMenuDefault = fx.platform.lastCanvas.fastSignature();
        fx.engine.pushMenu(fx.player, "sub_menu");
        assertEquals("sub_menu", fx.engine.activeMenuId(fx.player));
        assertEquals("obsidian_cyan", fx.engine.sessionState(fx.player).get("theme"));

        assertEquals("set_theme:vanilla_slate", fx.platform.lastCanvas.hitTest(20, 15));
        fx.engine.handleClickAction(fx.player, "set_theme:vanilla_slate");
        assertEquals("vanilla_slate", fx.engine.sessionState(fx.player).get("theme"));
        assertNotEquals(sigMenuDefault, fx.platform.lastCanvas.fastSignature());

        assertTrue(fx.engine.popMenu(fx.player));
        assertEquals("theme_menu", fx.engine.activeMenuId(fx.player));
        assertEquals("vanilla_slate", fx.engine.sessionState(fx.player).get("theme"),
            "popMenu must preserve live theme changed inside sub-menu");
        assertEquals(ThemePalette.VANILLA_SLATE, fx.engine.sessionState(fx.player).get(ThemePalette.STATE_KEY));
        assertNotEquals(sigMenuDefault, fx.platform.lastCanvas.fastSignature());
        PixelCanvas expectedVanilla = fx.engine.renderYamlMenu("theme_menu", Map.of(
            "theme", "vanilla_slate",
            ThemePalette.STATE_KEY, ThemePalette.VANILLA_SLATE));
        assertEquals(expectedVanilla.fastSignature(), fx.platform.lastCanvas.fastSignature(),
            "Restored parent menu must render with the live sub-menu theme");
        assertEquals("vanilla_slate", fx.engine.theme(fx.player).id());

        // PDC persistence is readable by a fresh engine instance and cleared by resetTheme.
        assertTrue(fx.pdcStore.values().contains("vanilla_slate"), "Theme id must be persisted in player PDC");
        DialogEngine freshEngine = new DialogEngine(fx.plugin, fx.platform, fx.clock::get);
        assertEquals("vanilla_slate", freshEngine.theme(fx.player).id(),
            "Fresh engine must read persisted theme from player PDC");
        freshEngine.resetTheme(fx.player);
        DialogEngine afterReset = new DialogEngine(fx.plugin, fx.platform, fx.clock::get);
        assertEquals("obsidian_cyan", afterReset.theme(fx.player).id(),
            "resetTheme must remove the PDC override");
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

    private static final class Platform implements DialogPlatform {
        PixelCanvas lastCanvas;
        int compiles, shows, closes;

        @Override public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) {
            compiles++;
            lastCanvas = canvas;
            return null;
        }
        @Override public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter, List<Dialog> resolvedChildDialogs) {
            return compileCanvas(canvas, hideFooter);
        }
        @Override public void showDialog(Player player, Dialog dialog) { shows++; }
        @Override public void closeDialog(Player player) { closes++; }
        @Override public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {}
        @Override public String extractClickAction(PlayerCustomClickEvent event) { return null; }
    }

    private static final class Fixture {
        final Path tmpDir;
        final YamlConfiguration cfg = new YamlConfiguration();
        final AtomicLong clock = new AtomicLong();
        final Plugin plugin;
        final Platform platform = new Platform();
        final dev.kowa.dialogapi.api.DialogEngine engine;
        final UUID pid = UUID.randomUUID();
        final Map<Object, Object> pdcStore = new HashMap<>();
        final Player player;

        Fixture(Path tmpDir) {
            this.tmpDir = tmpDir;
            cfg.set("pack.hosting", "none");
            cfg.set("pack.disable-menu-blur", true);
            cfg.set("pack.transparent-menu-backdrop", true);
            cfg.set("pack.include-chrome-shaders", true);
            cfg.set("cache.prewarm", false);
            cfg.set("clicks.min-interval-ms", 0);
            Logger logger = Logger.getLogger("DialogThemeSystemTest");
            plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getDataFolder" -> tmpDir.toFile();
                case "getConfig" -> cfg;
                case "getLogger" -> logger;
                case "getName" -> "DialogThemeSystemTestPlugin";
                case "isEnabled" -> true;
                case "reloadConfig" -> null;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "DialogThemeSystemTestPlugin";
                default -> defaultValue(method.getReturnType());
            });
            engine = new dev.kowa.dialogapi.api.DialogEngine(plugin, platform, clock::get);
            player = fakePlayer(pid, "Tester", true, pdcStore);
        }

        void writeMenu(String file, String yaml) throws Exception {
            Path dir = tmpDir.resolve("menus");
            Files.createDirectories(dir);
            Files.writeString(dir.resolve(file), yaml);
        }

        void loadMenus() {
            engine.rebuildPack();
        }
    }

    private static Player fakePlayer(UUID id, String name, boolean admin, Map<Object, Object> pdcStore) {
        PersistentDataContainer pdc = (PersistentDataContainer) Proxy.newProxyInstance(
            PersistentDataContainer.class.getClassLoader(), new Class<?>[]{PersistentDataContainer.class},
            (proxy, method, args) -> switch (method.getName()) {
                case "set" -> { pdcStore.put(args[0], args[2]); yield null; }
                case "get" -> pdcStore.get(args[0]);
                case "remove" -> { pdcStore.remove(args[0]); yield null; }
                case "has" -> pdcStore.containsKey(args[0]);
                case "isEmpty" -> pdcStore.isEmpty();
                case "getKeys" -> Set.copyOf(pdcStore.keySet());
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "FakePDC";
                default -> defaultValue(method.getReturnType());
            });
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getUniqueId" -> id;
            case "getName" -> name;
            case "isOnline" -> true;
            case "hasPermission" -> admin;
            case "getPersistentDataContainer" -> pdc;
            case "sendMessage" -> null;
            case "getPing" -> 0;
            case "getLocation" -> null;
            case "getPlayerProfile" -> null;
            case "performCommand" -> true;
            case "showDialog" -> null;
            case "closeDialog" -> null;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> name;
            default -> defaultValue(method.getReturnType());
        });
    }
}
