package dev.kowa.oathbound;

import dev.kowa.oathbound.skilltree.SkillBonus;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.bukkit.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.entity.*;
import org.bukkit.event.*;
import org.bukkit.event.block.*;
import org.bukkit.event.entity.EntityDamageByEntityEvent;
import org.bukkit.event.entity.EntityDeathEvent;
import org.bukkit.event.player.*;
import org.bukkit.inventory.ItemStack;

import java.util.*;
import java.util.concurrent.ThreadLocalRandom;

/** Zero-allocation SMP gameplay listener using precomputed {@link EnumSet}/{@link EnumMap} tables and cached UUID lookups. */
public final class OathboundListener implements Listener {

    private static final Material[] TRAPPER_LOOT = {Material.REDSTONE, Material.GUNPOWDER, Material.STRING, Material.SLIME_BALL};
    private static final Map<Material, Material> ORE_DROPS = new EnumMap<>(Material.class), CROP_DROPS = new EnumMap<>(Material.class);
    static {
        putPairs(ORE_DROPS, Material.COAL_ORE, Material.COAL, Material.DEEPSLATE_COAL_ORE, Material.COAL,
            Material.IRON_ORE, Material.RAW_IRON, Material.DEEPSLATE_IRON_ORE, Material.RAW_IRON,
            Material.COPPER_ORE, Material.RAW_COPPER, Material.DEEPSLATE_COPPER_ORE, Material.RAW_COPPER,
            Material.GOLD_ORE, Material.RAW_GOLD, Material.DEEPSLATE_GOLD_ORE, Material.RAW_GOLD, Material.NETHER_GOLD_ORE, Material.RAW_GOLD,
            Material.REDSTONE_ORE, Material.REDSTONE, Material.DEEPSLATE_REDSTONE_ORE, Material.REDSTONE,
            Material.LAPIS_ORE, Material.LAPIS_LAZULI, Material.DEEPSLATE_LAPIS_ORE, Material.LAPIS_LAZULI,
            Material.DIAMOND_ORE, Material.DIAMOND, Material.DEEPSLATE_DIAMOND_ORE, Material.DIAMOND,
            Material.EMERALD_ORE, Material.EMERALD, Material.DEEPSLATE_EMERALD_ORE, Material.EMERALD, Material.NETHER_QUARTZ_ORE, Material.QUARTZ);
        putPairs(CROP_DROPS, Material.WHEAT, Material.WHEAT, Material.CARROTS, Material.CARROT,
            Material.POTATOES, Material.POTATO, Material.BEETROOTS, Material.BEETROOT, Material.NETHER_WART, Material.NETHER_WART);
    }

    private static final ThreadLocal<Boolean> REFLECT_GUARD = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private final OathboundPlugin plugin;
    private final Set<Material> buildingMats = EnumSet.noneOf(Material.class), armorMats = EnumSet.noneOf(Material.class);

    public OathboundListener(OathboundPlugin plugin) {
        this.plugin = plugin;
        for (Material m : Material.values()) {
            String n = m.name();
            if (m.isBlock() && (Tag.PLANKS.isTagged(m) || Tag.STONE_BRICKS.isTagged(m) || Tag.TERRACOTTA.isTagged(m)
                || Tag.WOOL.isTagged(m) || Tag.SLABS.isTagged(m) || Tag.STAIRS.isTagged(m) || n.endsWith("_CONCRETE")
                || n.endsWith("_GLASS") || n.equals("GLASS") || n.equals("BRICKS") || n.equals("COBBLESTONE")
                || n.equals("STONE") || n.equals("DEEPSLATE_BRICKS") || n.equals("DEEPSLATE_TILES") || n.equals("SCAFFOLDING"))) buildingMats.add(m);
            if (n.endsWith("_HELMET") || n.endsWith("_CHESTPLATE") || n.endsWith("_LEGGINGS") || n.endsWith("_BOOTS") || n.equals("SHIELD")) armorMats.add(m);
        }
    }

    private static void putPairs(Map<Material, Material> m, Material... kv) { for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]); }
    public static boolean hasSilkTouch(ItemStack tool) { return tool != null && tool.containsEnchantment(Enchantment.SILK_TOUCH); }
    public static Material resolveMinerBonus(Material block, boolean dropItems, boolean silkTouch) { return (!dropItems || silkTouch) ? null : ORE_DROPS.get(block); }
    public static void refundPlacedBlock(Player p, ItemStack item) {
        if (!p.isOnline()) return;
        p.getInventory().addItem(item).values().forEach(rem -> p.getWorld().dropItemNaturally(p.getLocation(), rem));
        p.playSound(p.getLocation(), "minecraft:entity.item.pickup", 0.25f, 1.6f);
    }

    @EventHandler
    public void onJoin(PlayerJoinEvent e) {
        Player p = e.getPlayer();
        plugin.store().load(p); plugin.skillStore().load(p);
        String bound = plugin.store().getClassId(p);
        if (bound != null) {
            var def = plugin.skillTrees().get(bound);
            if (def != null) plugin.skillStore().bindClass(p, bound, def.rootId());
        }
        plugin.gameplay().applyCurrentClass(p);
        if (plugin.getConfig().getBoolean("gameplay.prompt-on-first-join", true) && plugin.store().getCachedClassId(p.getUniqueId()) == null) {
            Bukkit.getScheduler().runTaskLater(plugin, () -> {
                if (p.isOnline() && plugin.store().getCachedClassId(p.getUniqueId()) == null) plugin.openClassChooser(p);
            }, Math.max(20L, plugin.getConfig().getLong("gameplay.first-join-delay-ticks", 40L)));
        }
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { plugin.handlePlayerQuit(e.getPlayer().getUniqueId()); }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSneakSwap(PlayerSwapHandItemsEvent e) {
        Player p = e.getPlayer();
        if (!plugin.getConfig().getBoolean("gameplay.cast-on-sneak-swap", true) || !p.isSneaking() || plugin.store().getCachedClassId(p.getUniqueId()) == null) return;
        e.setCancelled(true); plugin.gameplay().castActiveSkill(p);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockPlace(BlockPlaceEvent e) {
        Player p = e.getPlayer(); Material placed = e.getBlockPlaced().getType();
        if (p.getGameMode() != GameMode.CREATIVE && "builder".equals(plugin.store().getCachedClassId(p.getUniqueId()))
            && buildingMats.contains(placed) && ThreadLocalRandom.current().nextDouble() < procChance(0.20, p, "builder"))
            Bukkit.getScheduler().runTask(plugin, () -> refundPlacedBlock(p, new ItemStack(placed, 1)));
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onBlockBreak(BlockBreakEvent e) {
        Player p = e.getPlayer(); if (p.getGameMode() == GameMode.CREATIVE) return;
        String cls = plugin.store().getCachedClassId(p.getUniqueId()); if (cls == null) return;
        Block b = e.getBlock();
        if ("miner".equals(cls)) {
            Material bonus = resolveMinerBonus(b.getType(), e.isDropItems(), hasSilkTouch(p.getInventory().getItemInMainHand()));
            if (bonus != null && ThreadLocalRandom.current().nextDouble() < procChance(0.30, p, cls)) {
                b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), new ItemStack(bonus, 1));
                p.playSound(b.getLocation(), Sound.ENTITY_EXPERIENCE_ORB_PICKUP, 0.35f, 1.5f);
            }
        } else if ("farmer".equals(cls)) {
            Material bonus = CROP_DROPS.get(b.getType());
            if (bonus != null && e.isDropItems() && b.getBlockData() instanceof Ageable age && age.getAge() >= age.getMaximumAge() && ThreadLocalRandom.current().nextDouble() < procChance(0.50, p, cls)) {
                b.getWorld().dropItemNaturally(b.getLocation().add(0.5, 0.5, 0.5), new ItemStack(bonus, 1));
                SkillBonus sb = plugin.gameplay().activeSkillBonus(p, cls);
                p.giveExp(Math.max(2, (int) Math.round(2.0 * (1.0 + Math.max(0.0, sb.xpMultiplierBonus())))));
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onArmorDamage(PlayerItemDamageEvent e) {
        if ("armorer".equals(plugin.store().getCachedClassId(e.getPlayer().getUniqueId())) && armorMats.contains(e.getItem().getType())
            && ThreadLocalRandom.current().nextDouble() < procChance(0.25, e.getPlayer(), "armorer")) e.setCancelled(true);
    }

    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onMobKill(EntityDeathEvent e) {
        if (!(e.getEntity() instanceof Monster) || e.getEntity().getKiller() == null) return;
        Player k = e.getEntity().getKiller();
        if ("trapper".equals(plugin.store().getCachedClassId(k.getUniqueId())) && ThreadLocalRandom.current().nextDouble() < procChance(0.30, k, "trapper")) {
            Material drop = TRAPPER_LOOT[ThreadLocalRandom.current().nextInt(TRAPPER_LOOT.length)];
            e.getDrops().add(new ItemStack(drop, 1));
            k.sendActionBar(Component.text("Salvaged +1 " + drop.name().toLowerCase().replace('_', ' '), TextColor.color(0xA77BFF)));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onExpChange(PlayerExpChangeEvent e) {
        Player p = e.getPlayer();
        if (e.getAmount() > 0 && "normal".equals(plugin.store().getCachedClassId(p.getUniqueId()))) {
            SkillBonus sb = plugin.gameplay().activeSkillBonus(p, "normal");
            double mult = Math.max(0.0, 0.15 + sb.xpMultiplierBonus());
            e.setAmount(e.getAmount() + Math.max(1, (int) Math.round(e.getAmount() * mult)));
        }
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onThornsReflect(EntityDamageByEntityEvent e) {
        if (!(e.getEntity() instanceof Player victim)) return;
        if (!(e.getDamager() instanceof LivingEntity attacker) || attacker.equals(victim)) return;
        if (!"armorer".equals(plugin.store().getCachedClassId(victim.getUniqueId()))) return;
        SkillBonus sb = plugin.gameplay().activeSkillBonus(victim, "armorer");
        double pct = sb.thornsReflectPct();
        if (pct <= 0.0 || Boolean.TRUE.equals(REFLECT_GUARD.get())) return;
        double reflected = e.getDamage() * pct;
        if (reflected < 0.5) return;
        REFLECT_GUARD.set(Boolean.TRUE);
        try {
            attacker.damage(reflected, victim);
            victim.getWorld().spawnParticle(Particle.CRIT, attacker.getLocation().add(0, 1.0, 0), 8, 0.35, 0.4, 0.35, 0.05);
            victim.playSound(victim.getLocation(), Sound.ITEM_SHIELD_BLOCK, 0.4f, 1.35f);
        } catch (Throwable ignored) {
        } finally {
            REFLECT_GUARD.set(Boolean.FALSE);
        }
    }

    @EventHandler
    public void onLevelMilestone(PlayerLevelChangeEvent e) {
        if (e.getNewLevel() <= e.getOldLevel()) return;
        Player p = e.getPlayer();
        if (plugin.store().getCachedClassId(p.getUniqueId()) == null) return;
        int crossed = e.getNewLevel() / 5 - e.getOldLevel() / 5;
        for (int i = 0; i < crossed; i++) {
            if (plugin.skillStore().awardPoint(p)) {
                int earned = plugin.skillStore().getEarnedPoints(p);
                p.sendActionBar(Component.text("+1 SKILL POINT (" + earned + "/" + plugin.skillStore().MAX_EARNED_POINTS + ") - /skilltree", TextColor.color(0xE8A855)));
            }
        }
    }

    private double procChance(double base, Player p, String classId) {
        SkillBonus sb = plugin.gameplay().activeSkillBonus(p, classId);
        return Math.clamp(base + Math.max(0.0, sb.procChanceBonus()), 0.0, 0.95);
    }
}
