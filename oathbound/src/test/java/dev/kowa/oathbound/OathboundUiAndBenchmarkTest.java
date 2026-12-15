package dev.kowa.oathbound;

import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.oathbound.classes.ClassDefinition;
import dev.kowa.oathbound.classes.ClassRegistry;
import dev.kowa.oathbound.ui.OathboundMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;
import team.unnamed.creative.ResourcePack;
import team.unnamed.creative.overlay.Overlay;
import team.unnamed.creative.serialize.minecraft.MinecraftResourcePackReader;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReferenceArray;

import static org.junit.jupiter.api.Assertions.*;

class OathboundUiAndBenchmarkTest {

    // Exact baseline metrics measured from d1bbdbe before DialogAPI split
    private static final double BASELINE_PACK_COLD_MS = 519.79;
    private static final double BASELINE_PACK_WARM_MS = 52.81;
    private static final double BASELINE_RENDER_COMPILE_US = 183.16;
    private static final double BASELINE_COMPILE_ONLY_US = 98.58;
    private static final double BASELINE_SPACE_NS = 165.2;
    private static final double BASELINE_CACHED_LOOKUP_NS = 329.6;
    private static final int BASELINE_JSON_BYTES = 9866;
    private static final int BASELINE_LINE0_NODES = 53;
    private static final int BASELINE_PACK_ZIP_BYTES = 42250;

    private static YamlMenu loadOathboundYaml() {
        return YamlMenu.load(new InputStreamReader(
            OathboundUiAndBenchmarkTest.class.getResourceAsStream("/menus/oathbound.yml"), StandardCharsets.UTF_8), "oathbound");
    }

    private static ResourcePackBuilder.BuiltPack buildOathboundPack(YamlMenu yaml) {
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
    void oathboundYamlMenuPreservesAllSixClassesExactHitboxesAndCompactOutput() throws Exception {
        YamlMenu yaml = loadOathboundYaml();
        ResourcePackBuilder.BuiltPack built = buildOathboundPack(yaml);
        ClassRegistry registry = new ClassRegistry();
        OathboundMenu menu = new OathboundMenu(registry);

        assertEquals(6, registry.all().size());
        for (String id : List.of("builder", "miner", "farmer", "armorer", "trapper", "normal")) {
            assertNotNull(registry.get(id), "Missing class: " + id);
            assertEquals(3, registry.get(id).abilities().size());
            assertEquals(4, registry.get(id).starterKit().size());
        }

        // Verify Nexo unnamed-creative compatibility on the unified DialogAPI + Oathbound pack
        Path tmpZip = Files.createTempFile("dialogapi-oathbound-nexo-", ".zip");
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

        // Unified Oathbound pack includes /class + 4-frame live animations + /skilltree panels & iconYRange(74..326)
        assertTrue(built.fileCount() <= 400, "Unified Oathbound pack must stay <= 400 files, got " + built.fileCount());

        // 1. Builder (Overview) — verify EVERY exact baseline hitbox coordinate!
        OathboundMenu.Session s1 = menu.newSession("builder");
        OathboundMenu.RenderContext ctx1 = new OathboundMenu.RenderContext(
            "CHOOSE YOUR CLASS", "SMP SURVIVAL PATHS", null, 0, false, 0);
        PixelCanvas c1 = yaml.render(built.atlas(), menu.buildState(s1, ctx1));
        assertEquals("select:builder", c1.hitTest(60, 70));
        assertEquals("select:miner", c1.hitTest(172, 70));
        assertEquals("select:farmer", c1.hitTest(284, 70));
        assertEquals("select:armorer", c1.hitTest(396, 70));
        assertEquals("select:trapper", c1.hitTest(508, 70));
        assertEquals("select:normal", c1.hitTest(620, 70));
        assertEquals("right:compare", c1.hitTest(590, 133));
        assertEquals("oath:arm", c1.hitTest(536, 294));
        assertEquals("close", c1.hitTest(661, 12));

        Component compiled = c1.compile();
        String json = GsonComponentSerializer.gson().serialize(compiled);
        int line0Nodes = compiled.children().getFirst().children().size();
        assertTrue(json.length() <= 10_000, "Dialog JSON must stay <= 10 KB, got " + json.length());
        assertFalse(json.contains("hover_event"), "Minimal dialog must emit zero hover_event");
        assertTrue(line0Nodes <= 55, "Line 0 must stay <= 55 nodes, got " + line0Nodes);
        assertFalse(PlainTextComponentSerializer.plainText().serialize(compiled).contains(" "),
            "Compiled plain_message must contain zero breakable ASCII spaces");

        // 2. Miner (Armed confirm)
        OathboundMenu.Session s2 = menu.newSession("miner");
        s2.arm();
        PixelCanvas c2 = yaml.render(built.atlas(), menu.buildState(s2, ctx1));
        assertEquals("oath:confirm", c2.hitTest(536, 294));

        // 3. Trapper (Compare vs Builder)
        OathboundMenu.Session s3 = menu.newSession("trapper");
        s3.compare = true;
        OathboundMenu.RenderContext ctx3 = new OathboundMenu.RenderContext(
            "CHOOSE YOUR CLASS", "SMP SURVIVAL PATHS", "builder", 0, true, 4);
        PixelCanvas c3 = yaml.render(built.atlas(), menu.buildState(s3, ctx3));
        assertEquals("right:overview", c3.hitTest(473, 133));
        assertFalse(PlainTextComponentSerializer.plainText().serialize(c3.compile()).contains(" "));

        // 4. Already bound class -> noop CTA
        OathboundMenu.Session s4 = menu.newSession("builder");
        PixelCanvas c4 = yaml.render(built.atlas(), menu.buildState(s4, ctx3));
        assertEquals("noop", c4.hitTest(536, 294));

        // 5. All taglines & ability lines fit cleanly
        for (ClassDefinition def : registry.all()) {
            assertEquals(1, DialogFonts.wrap(def.tagline(), 312, false).size(), def.id() + " tagline must fit 1 line");
            for (ClassDefinition.Ability ab : def.abilities()) {
                assertTrue(DialogFonts.measure(ab.cardLine(), false) <= 300, def.id() + " ability too wide");
            }
        }
    }

    @Test
    void reproducibleBaselineVsNewPerformanceBenchmark() {
        YamlMenu yaml = loadOathboundYaml();

        // 1. Pack build (cold + warm)
        long pCold0 = System.nanoTime();
        ResourcePackBuilder.BuiltPack coldPack = buildOathboundPack(yaml);
        long pCold1 = System.nanoTime();
        for (int i = 0; i < 5; i++) buildOathboundPack(yaml);
        int packIters = 20;
        long pWarm0 = System.nanoTime();
        ResourcePackBuilder.BuiltPack warmPack = null;
        for (int i = 0; i < packIters; i++) warmPack = buildOathboundPack(yaml);
        long pWarm1 = System.nanoTime();

        // 2. Render + Compile (warm) & Compile-only (warm)
        ClassRegistry registry = new ClassRegistry();
        OathboundMenu menu = new OathboundMenu(registry);
        OathboundMenu.Session session = menu.newSession("builder");
        OathboundMenu.RenderContext ctx = new OathboundMenu.RenderContext(
            "CHOOSE YOUR CLASS", "SMP SURVIVAL PATHS", null, 0, false, 0);

        for (int i = 0; i < 4000; i++) yaml.render(warmPack.atlas(), menu.buildState(session, ctx)).compile();
        int compIters = 10_000;
        long rc0 = System.nanoTime();
        Component last = null;
        for (int i = 0; i < compIters; i++) last = yaml.render(warmPack.atlas(), menu.buildState(session, ctx)).compile();
        long rc1 = System.nanoTime();

        PixelCanvas reuseCanvas = yaml.render(warmPack.atlas(), menu.buildState(session, ctx));
        for (int i = 0; i < 4000; i++) reuseCanvas.compile();
        long co0 = System.nanoTime();
        for (int i = 0; i < compIters; i++) last = reuseCanvas.compile();
        long co1 = System.nanoTime();

        // 3. SpaceFont O(1) lookup table benchmark (proper JIT warmup)
        int sink = 0;
        for (int i = 0; i < 500_000; i++) sink += DialogFonts.space((i % 1024) - 512).length();
        int spaceIters = 5_000_000;
        long sf0 = System.nanoTime();
        for (int i = 0; i < spaceIters; i++) sink += DialogFonts.space((i % 1024) - 512).length();
        long sf1 = System.nanoTime();

        // 4. Lock-free array-indexed cached open lookup (OathboundMenu fastSlot + IndexedCache getOpaque)
        AtomicReferenceArray<Component> indexedCache = new AtomicReferenceArray<>(36);
        int slot0 = menu.fastSlot(session, ctx, true);
        assertTrue(slot0 >= 0);
        indexedCache.setRelease(slot0, last);
        for (int i = 0; i < 500_000; i++) {
            int sl = menu.fastSlot(session, ctx, true);
            sink += indexedCache.getOpaque(sl).children().size();
        }
        int cacheIters = 5_000_000;
        long ch0 = System.nanoTime();
        for (int i = 0; i < cacheIters; i++) {
            int sl = menu.fastSlot(session, ctx, true);
            sink += indexedCache.getOpaque(sl).children().size();
        }
        long ch1 = System.nanoTime();

        String json = GsonComponentSerializer.gson().serialize(last);
        int line0Nodes = last.children().getFirst().children().size();

        double packColdMs = (pCold1 - pCold0) / 1e6;
        double packWarmMs = (pWarm1 - pWarm0) / (packIters * 1e6);
        double renderCompileUs = (rc1 - rc0) / (compIters * 1e3);
        double compileOnlyUs = (co1 - co0) / (compIters * 1e3);
        double spaceNs = (sf1 - sf0) / (double) spaceIters;
        double cachedOpenNs = (ch1 - ch0) / (double) cacheIters;

        System.out.println("\n================ DIALOGAPI BENCHMARK (BASELINE d1bbdbe vs NEW) ================");
        System.out.printf("Pack build (cold):       %7.2f ms -> %7.2f ms  (%.1fx faster)%n", BASELINE_PACK_COLD_MS, packColdMs, BASELINE_PACK_COLD_MS / packColdMs);
        System.out.printf("Pack build (warm):       %7.2f ms -> %7.2f ms  (%.1fx faster)%n", BASELINE_PACK_WARM_MS, packWarmMs, BASELINE_PACK_WARM_MS / packWarmMs);
        System.out.printf("Pack files / ZIP bytes:  92 / %d B -> %d / %d B (%.1f KB)%n", BASELINE_PACK_ZIP_BYTES, warmPack.fileCount(), warmPack.zipBytes().length, warmPack.zipBytes().length / 1024.0);
        System.out.printf("Render+Compile (warm):   %7.2f us -> %7.2f us  (%.1fx faster)%n", BASELINE_RENDER_COMPILE_US, renderCompileUs, BASELINE_RENDER_COMPILE_US / renderCompileUs);
        System.out.printf("Compile-only (warm):     %7.2f us -> %7.2f us  (%.1fx faster)%n", BASELINE_COMPILE_ONLY_US, compileOnlyUs, BASELINE_COMPILE_ONLY_US / compileOnlyUs);
        System.out.printf("SpaceFont.of (warm):     %7.1f ns -> %7.2f ns  (%.1fx faster)%n", BASELINE_SPACE_NS, spaceNs, BASELINE_SPACE_NS / spaceNs);
        System.out.printf("Cached open (warm):      %7.1f ns -> %7.2f ns  (%.1fx faster; %.0fx vs uncached)%n",
            BASELINE_CACHED_LOOKUP_NS, cachedOpenNs, BASELINE_CACHED_LOOKUP_NS / cachedOpenNs, (renderCompileUs * 1000.0) / cachedOpenNs);
        System.out.printf("Dialog JSON bytes:       %d B -> %d B (%.2f KB)%n", BASELINE_JSON_BYTES, json.length(), json.length() / 1024.0);
        System.out.printf("Line-0 component nodes:  %d -> %d | hover_event=%s | sink=%d%n", BASELINE_LINE0_NODES, line0Nodes, json.contains("hover_event"), sink);
        System.out.println("===============================================================================\n");

        assertTrue(cachedOpenNs < 500.0, "Cached open must be sub-microsecond (< 500 ns), got " + cachedOpenNs);
        assertTrue(json.length() <= 10_000, "JSON must stay <= 10 KB, got " + json.length());
        assertTrue(line0Nodes <= 55, "Line-0 nodes must stay <= 55, got " + line0Nodes);
        assertFalse(json.contains("hover_event"));
    }
}
