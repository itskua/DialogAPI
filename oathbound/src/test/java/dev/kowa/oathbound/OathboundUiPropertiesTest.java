package dev.kowa.oathbound;

import com.google.gson.*;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.oathbound.classes.ClassDefinition;
import dev.kowa.oathbound.classes.ClassRegistry;
import dev.kowa.oathbound.ui.OathboundMenu;
import io.papermc.paper.dialog.Dialog;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Exhaustive & seeded property tests over ALL Oathbound UI states:
 * anti-explosion budgets (PT-01), zero hover_event (PT-02), zero redundant Adventure style defaults (PT-03),
 * full Minecraft font-engine cursor conservation (PT-10), PNG pixel-vs-advance parity (PT-11),
 * and cache key injectivity across 2,000+ states + pre-warmed eviction immunity (PT-12).
 */
class OathboundUiPropertiesTest {

    private static YamlMenu loadYaml() {
        return YamlMenu.load(new InputStreamReader(
            OathboundUiPropertiesTest.class.getResourceAsStream("/menus/oathbound.yml"), StandardCharsets.UTF_8), "oathbound");
    }

    private static ResourcePackBuilder.BuiltPack buildPack(YamlMenu yaml) {
        return ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null,
            List.of(
                atlas -> OathboundMenu.registerAssets(new DialogEngine.AssetRegistrar(atlas, new HashMap<>())),
                yaml::contributeToAtlas
            ),
            Map.of()
        );
    }

    @Test
    void pt01_pt02_pt03_pt10_exhaustiveOathboundStatesBudgetHoverStyleAndCursorConservation() throws Exception {
        YamlMenu yaml = loadYaml();
        ResourcePackBuilder.BuiltPack built = buildPack(yaml);
        ClassRegistry registry = new ClassRegistry();
        OathboundMenu menu = new OathboundMenu(registry);

        // Unified Oathbound pack includes /class + 4-frame live animations + /skilltree panels & iconYRange(74..326)
        assertTrue(built.fileCount() <= 400, "Pack files must be <= 400, got " + built.fileCount());
        for (String hb : List.of("hit_close", "hit_card", "hit_tab", "hit_cta")) {
            SpriteAtlas.Sprite sp = built.atlas().get(hb);
            assertEquals(1, sp.glyph().length(), "Hitbox " + hb + " must be a single glyph");
        }

        Map<String, Map<Character, Integer>> fontAdvances = loadFontAdvances(built.zipBytes());

        List<ClassDefinition> all = registry.all();
        String[] boundChoices = {null, "builder", "normal"};
        long[] cooldownChoices = {0L, 45L, 60L, 61L, 1800L};
        int checkedStates = 0;

        for (ClassDefinition sel : all) {
            for (boolean compare : new boolean[]{false, true}) {
                for (int variant = 0; variant <= 3; variant++) {
                    for (String boundId : boundChoices) {
                        for (long cd : cooldownChoices) {
                            for (boolean kitClaimed : new boolean[]{false, true}) {
                                OathboundMenu.Session s = menu.newSession(sel.id());
                                s.compare = compare;
                                if (variant == 1) s.select(registry.indexOf(sel.id()), sel);
                                else if (variant == 2) s.arm();
                                else if (variant == 3) s.customFeedback("COOLDOWN: " + cd + "S REMAINING", 0xE8A855);

                                OathboundMenu.RenderContext ctx = new OathboundMenu.RenderContext(
                                    "CHOOSE YOUR CLASS", "SMP SURVIVAL PATHS", boundId, cd, kitClaimed, 3);
                                PixelCanvas canvas = yaml.render(built.atlas(), menu.buildState(s, ctx));
                                Component compiled = canvas.compile();
                                String json = GsonComponentSerializer.gson().serialize(compiled);

                                // PT-01: anti-explosion packet (< 10 KB) & line-0 node (<= 55) budgets
                                assertTrue(json.length() < 10_240, "JSON >= 10KB (" + json.length() + ") for " + sel.id());
                                int line0Nodes = compiled.children().getFirst().children().size();
                                assertTrue(line0Nodes <= 55, "Line-0 nodes > 55 (" + line0Nodes + ") for " + sel.id());

                                // PT-02: zero hover_event
                                assertFalse(json.contains("hover_event"), "hover_event forbidden in " + sel.id());

                                // PT-03: zero redundant Adventure style defaults on non-root nodes
                                assertNoRedundantDefaults(json);

                                // PT-10: full Minecraft font-engine simulation (zero tofu, zero spaces, exact cursor==680)
                                verifyCursorAndGlyphs(canvas, compiled, fontAdvances);

                                checkedStates++;
                            }
                        }
                    }
                }
            }
        }
        assertEquals(6 * 2 * 4 * 3 * 5 * 2, checkedStates);
    }

    @Test
    void pt11_oathboundPngPixelVsAdvanceParity() throws Exception {
        YamlMenu yaml = loadYaml();
        ResourcePackBuilder.BuiltPack built = buildPack(yaml);
        for (SpriteAtlas.Sprite sp : built.atlas().allSprites().values()) {
            BufferedImage img = sp.standalone() ? ImageIO.read(new ByteArrayInputStream(sp.png())) : sp.image();
            assertNotNull(img, "Null PNG for sprite " + sp.id());
            assertEquals(SpriteAtlas.computeAdvance(img), sp.advance(),
                "Pixel-vs-advance mismatch for Oathbound sprite " + sp.id());
        }
    }

    @Test
    void pt12_cacheKeyInjectivityOver2000StatesAndPrewarmEvictionImmunity(@TempDir Path tmpDir) {
        YamlMenu yaml = loadYaml();
        ResourcePackBuilder.BuiltPack built = buildPack(yaml);
        ClassRegistry registry = new ClassRegistry();
        OathboundMenu menu = new OathboundMenu(registry);

        // 1. Explicit cooldownBucket formula & counterexample assertions (BUG-02)
        assertEquals(0L, OathboundMenu.cooldownBucket(-5));
        assertEquals(0L, OathboundMenu.cooldownBucket(0));
        assertEquals(1L, OathboundMenu.cooldownBucket(1));
        assertEquals(45L, OathboundMenu.cooldownBucket(45));
        assertEquals(59L, OathboundMenu.cooldownBucket(59));
        assertEquals(61L, OathboundMenu.cooldownBucket(60));  // 1M
        assertEquals(62L, OathboundMenu.cooldownBucket(61));  // 2M
        assertEquals(62L, OathboundMenu.cooldownBucket(120)); // 2M
        assertEquals(63L, OathboundMenu.cooldownBucket(121)); // 3M

        OathboundMenu.Session sBase = menu.newSession("builder");
        OathboundMenu.RenderContext ctx0 = new OathboundMenu.RenderContext("TITLE", "SUB", "miner", 0, false, 0);
        OathboundMenu.RenderContext ctx45 = new OathboundMenu.RenderContext("TITLE", "SUB", "miner", 45, false, 0);
        OathboundMenu.RenderContext ctx60 = new OathboundMenu.RenderContext("TITLE", "SUB", "miner", 60, false, 0);
        OathboundMenu.RenderContext ctx61 = new OathboundMenu.RenderContext("TITLE", "SUB", "miner", 61, false, 0);
        assertNotEquals(menu.cacheKey(sBase, ctx0, true, true), menu.cacheKey(sBase, ctx45, true, true));
        assertNotEquals(menu.cacheKey(sBase, ctx60, true, true), menu.cacheKey(sBase, ctx61, true, true));

        OathboundMenu.Session sColA = menu.newSession("builder"); sColA.customFeedback("SAME MSG", 0x52D17B);
        OathboundMenu.Session sColB = menu.newSession("builder"); sColB.customFeedback("SAME MSG", 0xE06C75);
        assertNotEquals(menu.cacheKey(sColA, ctx0, true, true), menu.cacheKey(sColB, ctx0, true, true));

        OathboundMenu.RenderContext ctxTitleB = new OathboundMenu.RenderContext("OTHER TITLE", "SUB", "miner", 0, false, 0);
        OathboundMenu.RenderContext ctxSubB = new OathboundMenu.RenderContext("TITLE", "OTHER SUB", "miner", 0, false, 0);
        assertNotEquals(menu.cacheKey(sBase, ctx0, true, true), menu.cacheKey(sBase, ctxTitleB, true, true));
        assertNotEquals(menu.cacheKey(sBase, ctx0, true, true), menu.cacheKey(sBase, ctxSubB, true, true));

        OathboundMenu.Session sPipe1 = menu.newSession("builder"); sPipe1.customFeedback("A|B", 0xFFFFFF);
        OathboundMenu.RenderContext ctxPipe1 = new OathboundMenu.RenderContext("C", "D", null, 0, false, 0);
        OathboundMenu.Session sPipe2 = menu.newSession("builder"); sPipe2.customFeedback("A", 0xFFFFFF);
        OathboundMenu.RenderContext ctxPipe2 = new OathboundMenu.RenderContext("B|C", "D", null, 0, false, 0);
        assertNotEquals(menu.cacheKey(sPipe1, ctxPipe1, true, true), menu.cacheKey(sPipe2, ctxPipe2, true, true));

        // 2. Seeded randomized injectivity property test across 2,400 states:
        //    compiledOutput(a) != compiledOutput(b)  ==>  cacheKey(a) != cacheKey(b)  (and fastSlot(a) != fastSlot(b) if >= 0)
        SplittableRandom rng = new SplittableRandom(0xCACE1E55L);
        List<ClassDefinition> all = registry.all();
        String[] titles = {"CHOOSE YOUR CLASS", "REALM CLASSES", "A|B"};
        String[] subs = {"SMP SURVIVAL PATHS", "SEASON 2", "B|C"};
        String[] bounds = {null, "builder", "miner", "normal", "unknown_old"};
        long[] cds = {0, 1, 2, 45, 59, 60, 61, 119, 120, 121, 1800};
        String[] feedbacks = {OathboundMenu.DEFAULT_FEEDBACK, OathboundMenu.ARMED_FEEDBACK, "MSG", "A|B"};
        int[] fbCols = {0x7A839E, 0xE8A855, 0x52D17B, 0xE06C75};

        Map<OathboundMenu.CacheKey, String> seenByKey = new HashMap<>();
        Map<Integer, String> seenBySlot = new HashMap<>();

        for (int i = 0; i < 2400; i++) {
            ClassDefinition sel = all.get(rng.nextInt(all.size()));
            OathboundMenu.Session s = menu.newSession(sel.id());
            s.compare = rng.nextBoolean();
            int mode = rng.nextInt(4);
            if (mode == 1) s.select(registry.indexOf(sel.id()), sel);
            else if (mode == 2) s.arm();
            else if (mode == 3) s.customFeedback(feedbacks[rng.nextInt(feedbacks.length)], fbCols[rng.nextInt(fbCols.length)]);

            OathboundMenu.RenderContext ctx = new OathboundMenu.RenderContext(
                titles[rng.nextInt(titles.length)], subs[rng.nextInt(subs.length)],
                bounds[rng.nextInt(bounds.length)], cds[rng.nextInt(cds.length)],
                rng.nextBoolean(), rng.nextInt(11));
            boolean hasPack = rng.nextBoolean();
            boolean hideFooter = rng.nextBoolean();

            String canonical = canonicalRender(yaml, built.atlas(), menu, s, ctx, hasPack, hideFooter);
            OathboundMenu.CacheKey key = menu.cacheKey(s, ctx, hasPack, hideFooter);
            String prev = seenByKey.putIfAbsent(key, canonical);
            if (prev != null) {
                assertEquals(prev, canonical, "CacheKey collision between states producing DIFFERENT compiled UI! key=" + key);
            }

            if (titles[0].equals(ctx.realmTitle()) && subs[0].equals(ctx.realmSubtitle()) && hideFooter) {
                int slot = menu.fastSlot(s, ctx, hasPack);
                if (slot >= 0) {
                    String prevSlot = seenBySlot.putIfAbsent(slot, canonical);
                    if (prevSlot != null) assertEquals(prevSlot, canonical, "fastSlot collision at slot=" + slot);
                }
            }
        }

        // 3. Pre-warmed / pinned entries are NEVER evicted by cooldown/feedback cache thrash
        Plugin stubPlugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class},
            (p, m, a) -> "getDataFolder".equals(m.getName()) ? tmpDir.toFile() : null);
        DialogEngine engine = new DialogEngine(stubPlugin);
        DialogEngine.IndexedCache fast = new DialogEngine.IndexedCache(36);
        List<Dialog> pinnedDialogs = new ArrayList<>();
        for (int i = 0; i < 36; i++) {
            Dialog d = dummyDialog("core_" + i);
            fast.put(i, d);
            engine.pinDialog("pinned_" + i, d);
            pinnedDialogs.add(d);
        }
        for (int i = 0; i < 2500; i++) {
            int id = i;
            engine.getOrCompile("thrash_cd_" + id, () -> dummyDialog("thrash_" + id));
        }
        AtomicInteger recompiles = new AtomicInteger();
        for (int i = 0; i < 36; i++) {
            assertSame(pinnedDialogs.get(i), fast.get(i), "IndexedCache core slot " + i + " must survive cache thrash");
            Dialog got = engine.getOrCompile("pinned_" + i, () -> { recompiles.incrementAndGet(); return dummyDialog("rebuilt"); });
            assertSame(pinnedDialogs.get(i), got, "Pinned DialogEngine entry " + i + " must survive cache thrash");
        }
        assertEquals(0, recompiles.get(), "Zero pinned entries should be recompiled after thrash");
    }

    private static Dialog dummyDialog(String tag) {
        return (Dialog) Proxy.newProxyInstance(Dialog.class.getClassLoader(), new Class<?>[]{Dialog.class},
            (p, m, a) -> "toString".equals(m.getName()) ? tag : ("hashCode".equals(m.getName()) ? System.identityHashCode(p) : ("equals".equals(m.getName()) ? p == a[0] : null)));
    }

    private static String canonicalRender(YamlMenu yaml, SpriteAtlas atlas, OathboundMenu menu,
                                          OathboundMenu.Session s, OathboundMenu.RenderContext ctx, boolean hasPack, boolean hideFooter) {
        if (hasPack) {
            return "P|" + hideFooter + "|" + GsonComponentSerializer.gson().serialize(yaml.render(atlas, menu.buildState(s, ctx)).compile());
        }
        OathboundMenu.FallbackModel fb = menu.buildFallbackModel(s, ctx);
        StringBuilder sb = new StringBuilder("F|")
            .append(GsonComponentSerializer.gson().serialize(fb.title())).append('|')
            .append(GsonComponentSerializer.gson().serialize(fb.body()));
        for (OathboundMenu.FallbackButton b : fb.buttons()) {
            sb.append('|').append(GsonComponentSerializer.gson().serialize(b.label())).append(':').append(b.width()).append(':').append(b.action());
        }
        return sb.toString();
    }

    private static void assertNoRedundantDefaults(String json) {
        JsonObject root = JsonParser.parseString(json).getAsJsonObject();
        if (root.has("extra")) for (JsonElement c : root.getAsJsonArray("extra")) checkNode(c);
    }

    private static void checkNode(JsonElement el) {
        if (!el.isJsonObject()) return;
        JsonObject o = el.getAsJsonObject();
        if (o.has("color")) assertNotEquals("white", o.get("color").getAsString(), "Redundant color:white: " + o);
        if (o.has("bold")) assertTrue(o.get("bold").getAsBoolean(), "Redundant bold:false: " + o);
        if (o.has("italic")) assertTrue(o.get("italic").getAsBoolean(), "Redundant italic:false: " + o);
        if (o.has("shadow_color")) assertNotEquals(0, o.get("shadow_color").getAsInt(), "Redundant shadow_color:0: " + o);
        if (o.has("extra")) for (JsonElement c : o.getAsJsonArray("extra")) checkNode(c);
    }

    private static Map<String, Map<Character, Integer>> loadFontAdvances(byte[] zipBytes) throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (ZipInputStream zis = new ZipInputStream(new ByteArrayInputStream(zipBytes))) {
            for (ZipEntry e; (e = zis.getNextEntry()) != null; ) files.put(e.getName(), zis.readAllBytes());
        }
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
                    int h = p.has("height") ? p.get("height").getAsInt() : 8;
                    int asc = p.get("ascent").getAsInt();
                    assertTrue(asc <= h, "ascent > height in " + key);
                    String file = p.get("file").getAsString();
                    JsonArray rows = p.getAsJsonArray("chars");
                    if ("minecraft:font/ascii.png".equals(file)) {
                        for (JsonElement re : rows) {
                            String row = re.getAsString();
                            for (int i = 0; i < row.length(); i++) if (row.charAt(i) != 0) adv.putIfAbsent(row.charAt(i), DialogFonts.charWidth(row.charAt(i), false));
                        }
                    } else {
                        BufferedImage sheet = textures.get(file);
                        assertNotNull(sheet, "Missing texture " + file);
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

    private static void verifyCursorAndGlyphs(PixelCanvas canvas, Component compiled, Map<String, Map<Character, Integer>> fontAdvances) {
        String plain = PlainTextComponentSerializer.plainText().serialize(compiled);
        assertFalse(plain.contains(" "), "Zero ASCII spaces allowed in plain_message");
        List<Integer> cursors = new ArrayList<>(); List<Boolean> nonEmpty = new ArrayList<>();
        cursors.add(0); nonEmpty.add(false);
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
                assertNotNull(adv, String.format("TOFU! Missing glyph U+%04X ('%s') in %s", (int) ch, ch, font));
                int delta = adv + (bold && ch != ' ' && (ch < 0xE000 || ch > 0xE03F) ? 1 : 0);
                int idx = cursors.size() - 1;
                cursors.set(idx, cursors.get(idx) + delta);
                nonEmpty.set(idx, true);
            }
        }
        for (Component child : c.children()) walk(child, font, bold, fonts, cursors, nonEmpty);
    }
}
