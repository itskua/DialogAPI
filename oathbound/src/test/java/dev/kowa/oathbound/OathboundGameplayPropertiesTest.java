package dev.kowa.oathbound;

import dev.kowa.oathbound.classes.*;
import dev.kowa.oathbound.ui.OathboundMenu;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.PlayerInventory;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Deterministic lifecycle & gameplay regression property tests for Oathbound (PT-14):
 * Silk Touch & !dropItems ore dupe guard, fallback/arm/confirm already-bound & cooldown guards,
 * classes.yml em-dash cleanliness, PDC stale-cache eviction & clock skew, unknown class ID safety,
 * Builder refund offline & overflow drop, showcase entity/world validity, crop-only Verdant Bloom, and quit cleanup.
 */
class OathboundGameplayPropertiesTest {

    @Test
    void pt14_minerSilkTouchAndDropItemsGuardPreventsInfiniteOreDupe() {
        List<Material> ores = List.of(
            Material.COAL_ORE, Material.DEEPSLATE_COAL_ORE,
            Material.IRON_ORE, Material.DEEPSLATE_IRON_ORE,
            Material.COPPER_ORE, Material.DEEPSLATE_COPPER_ORE,
            Material.GOLD_ORE, Material.DEEPSLATE_GOLD_ORE, Material.NETHER_GOLD_ORE,
            Material.REDSTONE_ORE, Material.DEEPSLATE_REDSTONE_ORE,
            Material.LAPIS_ORE, Material.DEEPSLATE_LAPIS_ORE,
            Material.DIAMOND_ORE, Material.DEEPSLATE_DIAMOND_ORE,
            Material.EMERALD_ORE, Material.DEEPSLATE_EMERALD_ORE,
            Material.NETHER_QUARTZ_ORE
        );
        for (Material ore : ores) {
            assertNull(OathboundListener.resolveMinerBonus(ore, true, true),
                "Silk Touch MUST suppress bonus drop on " + ore);
            assertNull(OathboundListener.resolveMinerBonus(ore, false, false),
                "dropItems=false MUST suppress bonus drop on " + ore);
            assertNotNull(OathboundListener.resolveMinerBonus(ore, true, false),
                "Normal break with dropItems=true must grant bonus drop on " + ore);
        }
        assertNull(OathboundListener.resolveMinerBonus(Material.STONE, true, false));
        assertNull(OathboundListener.resolveMinerBonus(Material.DIAMOND_BLOCK, true, false));
        assertFalse(OathboundListener.hasSilkTouch(null));

        ItemStack silkTool = new ItemStack() {
            @Override public boolean containsEnchantment(org.bukkit.enchantments.Enchantment ench) {
                return ench == org.bukkit.enchantments.Enchantment.SILK_TOUCH;
            }
        };
        ItemStack fortuneTool = new ItemStack() {
            @Override public boolean containsEnchantment(org.bukkit.enchantments.Enchantment ench) {
                return ench == org.bukkit.enchantments.Enchantment.FORTUNE;
            }
        };
        assertTrue(OathboundListener.hasSilkTouch(silkTool));
        assertFalse(OathboundListener.hasSilkTouch(fortuneTool));
        assertNull(OathboundListener.resolveMinerBonus(Material.DIAMOND_ORE, true, OathboundListener.hasSilkTouch(silkTool)));
        assertEquals(Material.DIAMOND, OathboundListener.resolveMinerBonus(Material.DIAMOND_ORE, true, OathboundListener.hasSilkTouch(fortuneTool)));
    }

    @Test
    void pt14_classesYmlContainsZeroUnsupportedEmDashes() {
        ClassRegistry registry = new ClassRegistry();
        for (ClassDefinition def : registry.all()) {
            assertFalse(def.tagline().contains("\u2014"), "classes.yml tagline must not contain U+2014 em-dash: " + def.id());
            assertFalse(def.subtitle().contains("\u2014"));
            for (ClassDefinition.Ability ab : def.abilities()) {
                assertFalse(ab.cardLine().contains("\u2014"));
                assertFalse(ab.summary().contains("\u2014"), "classes.yml summary must not contain U+2014 em-dash: " + def.id());
            }
        }
    }

    @Test
    void pt14_fallbackAndActionHandlerRejectAlreadyBoundAndCooldown() {
        ClassRegistry registry = new ClassRegistry();
        OathboundMenu menu = new OathboundMenu(registry);

        for (ClassDefinition def : registry.all()) {
            // 1. Already bound -> fallback shows CURRENT CLASS (noop); arm & confirm rejected
            OathboundMenu.Session sBound = menu.newSession(def.id());
            OathboundMenu.RenderContext ctxBound = new OathboundMenu.RenderContext("TITLE", "SUB", def.id(), 0, true, 2);
            OathboundMenu.FallbackModel fbBound = menu.buildFallbackModel(sBound, ctxBound);
            OathboundMenu.FallbackButton ctaBound = fbBound.buttons().getLast();
            assertEquals("CURRENT CLASS", PlainTextComponentSerializer.plainText().serialize(ctaBound.label()));
            assertEquals("noop", ctaBound.action());

            assertEquals(OathboundMenu.ActionResult.ALREADY_BOUND, menu.applyAction(sBound, "oath:arm", def.id(), 0));
            assertFalse(sBound.armed, "arm must not arm an already-bound class");
            sBound.armed = true;
            assertEquals(OathboundMenu.ActionResult.ALREADY_BOUND, menu.applyAction(sBound, "oath:confirm", def.id(), 0));
            assertFalse(sBound.armed, "confirm must reject an already-bound class");

            // 2. On cooldown -> fallback shows COOLDOWN (oath:cooldown); arm & confirm rejected
            String otherBound = def.id().equals("builder") ? "miner" : "builder";
            OathboundMenu.Session sCd = menu.newSession(def.id());
            OathboundMenu.RenderContext ctxCd = new OathboundMenu.RenderContext("TITLE", "SUB", otherBound, 45, true, 2);
            OathboundMenu.FallbackModel fbCd = menu.buildFallbackModel(sCd, ctxCd);
            OathboundMenu.FallbackButton ctaCd = fbCd.buttons().getLast();
            assertEquals("COOLDOWN: 45S", PlainTextComponentSerializer.plainText().serialize(ctaCd.label()));
            assertEquals("oath:cooldown", ctaCd.action());

            assertEquals(OathboundMenu.ActionResult.COOLDOWN, menu.applyAction(sCd, "oath:arm", otherBound, 45));
            assertFalse(sCd.armed);
            sCd.armed = true;
            assertEquals(OathboundMenu.ActionResult.COOLDOWN, menu.applyAction(sCd, "oath:confirm", otherBound, 45));
            assertFalse(sCd.armed);

            // 3. Ready (not bound, no cooldown) -> arm then confirm succeeds
            OathboundMenu.Session sReady = menu.newSession(def.id());
            OathboundMenu.RenderContext ctxReady = new OathboundMenu.RenderContext("TITLE", "SUB", null, 0, false, 0);
            assertEquals("oath:arm", menu.buildFallbackModel(sReady, ctxReady).buttons().getLast().action());
            assertEquals(OathboundMenu.ActionResult.ARMED, menu.applyAction(sReady, "oath:arm", null, 0));
            assertTrue(sReady.armed);
            assertEquals("oath:confirm", menu.buildFallbackModel(sReady, ctxReady).buttons().getLast().action());
            assertEquals(OathboundMenu.ActionResult.CONFIRMED, menu.applyAction(sReady, "oath:confirm", null, 0));
            assertFalse(sReady.armed);
        }
    }

    @Test
    void pt14_unknownPdcClassIdGuardNoNpe() {
        ClassRegistry registry = new ClassRegistry();
        OathboundMenu menu = new OathboundMenu(registry);

        assertNull(registry.get(null));
        assertNull(registry.get("removed_paladin"));

        OathboundMenu.Session s = menu.newSession("removed_paladin");
        assertEquals(registry.first().id(), s.selectedId, "Unknown initial class must safely fall back to first valid class");
        assertEquals(0, s.selectedIndex);

        OathboundMenu.RenderContext ctxUnknownBound = new OathboundMenu.RenderContext("TITLE", "SUB", "removed_paladin", 0, false, 0);
        Map<String, Object> state = assertDoesNotThrow(() -> menu.buildState(s, ctxUnknownBound));
        assertEquals(Boolean.FALSE, state.get("has_bound"));
        assertDoesNotThrow(() -> menu.buildFallbackModel(s, ctxUnknownBound));
    }

    @Test
    void pt14_pdcStaleCacheEvictionAndQuitCleanup() {
        Plugin stubPlugin = proxyPlugin("oathbound");
        PlayerClassStore store = new PlayerClassStore(stubPlugin);
        Map<NamespacedKey, Object> pdcMap = new HashMap<>();
        PersistentDataContainer pdc = proxyPdc(pdcMap);
        UUID playerId = UUID.randomUUID();
        Player player = proxyPlayer(playerId, pdc, true, null, null);

        store.setClassId(player, "miner");
        assertEquals("miner", store.getClassId(player));
        assertTrue(store.remainingCooldownSeconds(player, 30) > 1700);
        assertEquals(1, store.getMastery(player));

        pdcMap.remove(new NamespacedKey(stubPlugin, "switched_at_ms"));
        store.load(player);
        assertEquals(0L, store.remainingCooldownSeconds(player, 30),
            "Stale switchedAtMs MUST be evicted on load() when absent from PDC");

        pdcMap.remove(new NamespacedKey(stubPlugin, "class_id"));
        pdcMap.remove(new NamespacedKey(stubPlugin, "class_mastery"));
        store.load(player);
        assertNull(store.getCachedClassId(playerId), "Stale classId MUST be evicted on load() when absent from PDC");
        assertEquals(0, store.getMastery(player));

        store.setClassId(player, "builder");
        pdcMap.put(new NamespacedKey(stubPlugin, "switched_at_ms"), System.currentTimeMillis() + 600_000L);
        store.load(player);
        assertTrue(store.remainingCooldownSeconds(player, 30) <= 1800L, "Future timestamp must not inflate cooldown past 30m");

        store.evict(playerId);
        assertNull(store.getCachedClassId(playerId));

        ClassGameplayManager gm = new ClassGameplayManager(stubPlugin, new ClassRegistry(), store);
        assertDoesNotThrow(() -> gm.evict(playerId));
    }

    @Test
    void pt14_builderRefundOfflineGuardAndOverflowDrop() {
        AtomicInteger invAdds = new AtomicInteger();
        AtomicInteger worldDrops = new AtomicInteger();
        World world = (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class}, (p, m, a) -> {
            if ("dropItemNaturally".equals(m.getName())) { worldDrops.incrementAndGet(); return null; }
            return null;
        });
        ItemStack dummyItem = new ItemStack() {};
        PlayerInventory fullInv = (PlayerInventory) Proxy.newProxyInstance(PlayerInventory.class.getClassLoader(), new Class<?>[]{PlayerInventory.class}, (p, m, a) -> {
            if ("addItem".equals(m.getName())) {
                invAdds.incrementAndGet();
                HashMap<Integer, ItemStack> overflow = new HashMap<>();
                overflow.put(0, dummyItem);
                return overflow;
            }
            return null;
        });

        Player offline = proxyPlayer(UUID.randomUUID(), null, false, world, fullInv);
        OathboundListener.refundPlacedBlock(offline, dummyItem);
        assertEquals(0, invAdds.get(), "Offline player must not receive inventory refund");
        assertEquals(0, worldDrops.get(), "Offline player must not drop overflow items");

        Player online = proxyPlayer(UUID.randomUUID(), null, true, world, fullInv);
        OathboundListener.refundPlacedBlock(online, dummyItem);
        assertEquals(1, invAdds.get());
        assertEquals(1, worldDrops.get(), "Overflow item on full inventory must drop naturally in player world");
    }

    @Test
    void pt14_showcaseChecksAllDisplayEntitiesAndWorldEquality() {
        World overworld = proxyWorld("world");
        World nether = proxyWorld("world_nether");
        AtomicBoolean pOnline = new AtomicBoolean(true);
        World[] pWorld = {overworld};
        Player player = (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (p, m, a) -> switch (m.getName()) {
            case "isOnline" -> pOnline.get();
            case "getWorld" -> pWorld[0];
            default -> null;
        });

        AtomicBoolean pedValid = new AtomicBoolean(true), coreValid = new AtomicBoolean(true),
            relicValid = new AtomicBoolean(true), bannerValid = new AtomicBoolean(true);
        Display ped = proxyDisplay(BlockDisplay.class, pedValid);
        Display core = proxyDisplay(BlockDisplay.class, coreValid);
        Display relic = proxyDisplay(ItemDisplay.class, relicValid);
        Display banner = proxyDisplay(TextDisplay.class, bannerValid);

        assertTrue(AltarShowcaseManager.isShowcaseValid(player, overworld, ped, core, relic, banner));

        pedValid.set(false);
        assertFalse(AltarShowcaseManager.isShowcaseValid(player, overworld, ped, core, relic, banner));
        pedValid.set(true); coreValid.set(false);
        assertFalse(AltarShowcaseManager.isShowcaseValid(player, overworld, ped, core, relic, banner));
        coreValid.set(true); bannerValid.set(false);
        assertFalse(AltarShowcaseManager.isShowcaseValid(player, overworld, ped, core, relic, banner));
        bannerValid.set(true); relicValid.set(false);
        assertFalse(AltarShowcaseManager.isShowcaseValid(player, overworld, ped, core, relic, banner));
        relicValid.set(true);

        pWorld[0] = nether;
        assertFalse(AltarShowcaseManager.isShowcaseValid(player, overworld, ped, core, relic, banner));
        pWorld[0] = overworld;

        pOnline.set(false);
        assertFalse(AltarShowcaseManager.isShowcaseValid(player, overworld, ped, core, relic, banner));
    }

    @Test
    void pt14_verdantBloomRestrictedStrictlyToCropsNeverFireOrFrostedIce() {
        for (Material forbidden : List.of(
            Material.FIRE, Material.FROSTED_ICE, Material.CACTUS, Material.SUGAR_CANE,
            Material.KELP, Material.BAMBOO, Material.CHORUS_FLOWER, Material.TWISTING_VINES,
            Material.WEEPING_VINES, Material.CAVE_VINES, Material.STONE, Material.AIR)) {
            assertFalse(ClassGameplayManager.isBloomCrop(forbidden),
                "Verdant Bloom MUST NOT accelerate non-crop block " + forbidden);
        }
        assertFalse(ClassGameplayManager.isBloomCrop(null));

        for (Material crop : List.of(
            Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS,
            Material.NETHER_WART, Material.COCOA, Material.SWEET_BERRY_BUSH,
            Material.MELON_STEM, Material.PUMPKIN_STEM, Material.TORCHFLOWER_CROP, Material.PITCHER_CROP)) {
            assertTrue(ClassGameplayManager.isBloomCrop(crop), "Expected valid crop: " + crop);
        }
    }

    private static Plugin proxyPlugin(String name) {
        return (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (p, m, a) -> switch (m.getName()) {
            case "getName" -> name;
            case "namespace" -> name.toLowerCase(Locale.ROOT);
            default -> null;
        });
    }

    private static World proxyWorld(String name) {
        return (World) Proxy.newProxyInstance(World.class.getClassLoader(), new Class<?>[]{World.class}, (p, m, a) -> switch (m.getName()) {
            case "getName" -> name;
            case "equals" -> p == a[0];
            case "hashCode" -> System.identityHashCode(p);
            default -> null;
        });
    }

    private static Display proxyDisplay(Class<? extends Display> iface, AtomicBoolean valid) {
        return (Display) Proxy.newProxyInstance(iface.getClassLoader(), new Class<?>[]{iface},
            (p, m, a) -> "isValid".equals(m.getName()) ? valid.get() : null);
    }

    private static PersistentDataContainer proxyPdc(Map<NamespacedKey, Object> map) {
        return (PersistentDataContainer) Proxy.newProxyInstance(PersistentDataContainer.class.getClassLoader(),
            new Class<?>[]{PersistentDataContainer.class}, (p, m, a) -> switch (m.getName()) {
                case "get" -> map.get(a[0]);
                case "getOrDefault" -> map.getOrDefault(a[0], a[2]);
                case "set" -> { map.put((NamespacedKey) a[0], a[2]); yield null; }
                case "remove" -> { map.remove(a[0]); yield null; }
                case "has" -> map.containsKey(a[0]);
                default -> null;
            });
    }

    private static Player proxyPlayer(UUID id, PersistentDataContainer pdc, boolean online, World world, PlayerInventory inv) {
        Location loc = new Location(world, 0, 64, 0);
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (p, m, a) -> switch (m.getName()) {
            case "getUniqueId" -> id;
            case "getPersistentDataContainer" -> pdc;
            case "isOnline" -> online;
            case "getWorld" -> world;
            case "getLocation" -> loc;
            case "getInventory" -> inv;
            case "playSound" -> null;
            default -> null;
        });
    }
}
