package dev.kowa.oathbound.classes;

import dev.kowa.oathbound.skilltree.PlayerSkillStore;
import dev.kowa.oathbound.skilltree.SkillBonus;
import dev.kowa.oathbound.skilltree.SkillTreeDefinition;
import dev.kowa.oathbound.skilltree.SkillTreeEngine;
import dev.kowa.oathbound.skilltree.SkillTreeRegistry;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import net.kyori.adventure.title.Title;
import org.bukkit.*;
import org.bukkit.attribute.*;
import org.bukkit.block.Block;
import org.bukkit.block.data.Ageable;
import org.bukkit.entity.*;
import org.bukkit.inventory.*;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.bukkit.potion.*;

import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Applies Paper SMP attribute modifiers (class base + skill-tree bonuses), starter kits, and active skills for all six classes. */
public final class ClassGameplayManager {

    public static final Set<Material> BLOOM_CROPS = EnumSet.of(
        Material.WHEAT, Material.CARROTS, Material.POTATOES, Material.BEETROOTS, Material.NETHER_WART,
        Material.COCOA, Material.SWEET_BERRY_BUSH, Material.MELON_STEM, Material.PUMPKIN_STEM, Material.TORCHFLOWER_CROP, Material.PITCHER_CROP);
    public static boolean isBloomCrop(Material m) { return m != null && BLOOM_CROPS.contains(m); }

    private static final Attribute[] ATTRS = {
        Attribute.MAX_HEALTH, Attribute.ATTACK_DAMAGE, Attribute.MOVEMENT_SPEED, Attribute.ARMOR, Attribute.ARMOR_TOUGHNESS,
        Attribute.MINING_EFFICIENCY, Attribute.BLOCK_INTERACTION_RANGE, Attribute.SAFE_FALL_DISTANCE, Attribute.SNEAKING_SPEED, Attribute.LUCK
    };
    private static final String[] KEYS = {
        "class_max_health", "class_attack_damage", "class_move_speed", "class_armor", "class_armor_toughness",
        "class_mining_efficiency", "class_block_reach", "class_safe_fall", "class_sneak_speed", "class_luck"
    };

    private final ClassRegistry registry;
    private final PlayerClassStore store;
    private final SkillTreeRegistry skillTrees;
    private final PlayerSkillStore skillStore;
    private final NamespacedKey[] modKeys = new NamespacedKey[ATTRS.length];
    private final Map<UUID, Long> skillCooldownEnd = new ConcurrentHashMap<>();

    public ClassGameplayManager(Plugin plugin, ClassRegistry registry, PlayerClassStore store) {
        this(plugin, registry, store, new SkillTreeRegistry());
    }

    public ClassGameplayManager(Plugin plugin, ClassRegistry registry, PlayerClassStore store, SkillTreeRegistry skillTrees) {
        this(plugin, registry, store, skillTrees, new PlayerSkillStore(plugin, skillTrees));
    }

    public ClassGameplayManager(Plugin plugin, ClassRegistry registry, PlayerClassStore store,
                                SkillTreeRegistry skillTrees, PlayerSkillStore skillStore) {
        this.registry = registry; this.store = store;
        this.skillTrees = skillTrees == null ? new SkillTreeRegistry() : skillTrees;
        this.skillStore = skillStore;
        for (int i = 0; i < KEYS.length; i++) modKeys[i] = new NamespacedKey(plugin, KEYS[i]);
    }

    public void swearOath(Player p, ClassDefinition def, boolean grantKitOnce) {
        store.setClassId(p, def.id());
        if (skillStore != null) {
            SkillTreeDefinition tree = skillTrees.get(def.id());
            if (tree != null) skillStore.bindClass(p, def.id(), tree.rootId());
        }
        applyAttributes(p, def);
        if (grantKitOnce && !store.hasClaimedStarterKit(p)) {
            for (ClassDefinition.KitEntry e : def.starterKit()) {
                ItemStack stack = new ItemStack(e.material(), e.amount());
                ItemMeta meta = stack.getItemMeta();
                if (meta != null) { meta.displayName(Component.text(e.displayName(), TextColor.color(def.accentRgb())).decoration(TextDecoration.ITALIC, false)); stack.setItemMeta(meta); }
                p.getInventory().addItem(stack).values().forEach(rem -> p.getWorld().dropItemNaturally(p.getLocation(), rem));
            }
            store.markStarterKitClaimed(p);
        }
        Location loc = p.getLocation().add(0, 1.0, 0);
        p.getWorld().spawnParticle(def.showcase().primaryParticle(), loc, 26, 0.6, 0.7, 0.6, 0.05);
        p.playSound(loc, Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.75f, 1.08f);
        p.playSound(loc, def.showcase().selectSoundKey(), 0.8f, def.showcase().selectPitch());
        p.showTitle(Title.title(Component.text(def.name().toUpperCase(), TextColor.color(def.accentRgb()), TextDecoration.BOLD),
            Component.text(def.subtitle(), TextColor.color(0xC8D0E0)), Title.Times.times(Duration.ofMillis(200), Duration.ofMillis(1800), Duration.ofMillis(500))));
        p.sendMessage(Component.text("[Class] ", TextColor.color(def.accentRgb()), TextDecoration.BOLD)
            .append(Component.text("Selected ", NamedTextColor.GRAY)).append(Component.text(def.name(), TextColor.color(def.accentRgb()), TextDecoration.BOLD))
            .append(Component.text(". Press Shift+F or /class cast to use ", NamedTextColor.GRAY)).append(Component.text(def.abilities().getFirst().name(), NamedTextColor.WHITE)));
    }

    public void applyCurrentClass(Player p) {
        ClassDefinition def = registry.get(store.getClassId(p));
        if (def == null) clearAttributes(p); else applyAttributes(p, def);
    }

    public void clearAttributes(Player p) {
        for (int i = 0; i < ATTRS.length; i++) { AttributeInstance inst = p.getAttribute(ATTRS[i]); if (inst != null) inst.removeModifier(modKeys[i]); }
        clampHealth(p);
    }

    /** Aggregated skill-tree bonus for the given class (unlocked nodes only, root cost/bonus zero). */
    public SkillBonus activeSkillBonus(Player p, String classId) {
        if (skillStore == null || classId == null) return SkillBonus.ZERO;
        SkillTreeDefinition def = skillTrees.get(classId);
        if (def == null) return SkillBonus.ZERO;
        return SkillTreeEngine.aggregateBonus(def, skillStore.getUnlocked(p, classId));
    }

    public ClassDefinition.StatBonuses effectiveBonuses(Player p, ClassDefinition def) {
        return combineBonuses(def.bonuses(), activeSkillBonus(p, def.id()));
    }

    /** Pure aggregation helper: base class stat bonuses + summed skill-tree stat bonuses. */
    public static ClassDefinition.StatBonuses combineBonuses(ClassDefinition.StatBonuses base, SkillBonus b) {
        if (base == null) base = ClassDefinition.StatBonuses.ZERO;
        if (b == null) return base;
        return new ClassDefinition.StatBonuses(
            base.maxHealthDelta() + b.maxHealth(), base.attackDamageDelta() + b.attackDamage(),
            base.speedScalar() + b.speedScalar(), base.armorDelta() + b.armor(),
            base.armorToughness() + b.armorToughness(), base.miningEfficiency() + b.miningEfficiency(),
            base.blockReachDelta() + b.blockReach(), base.safeFallDelta() + b.safeFall(),
            base.sneakingSpeed() + b.sneakSpeed(), base.luckDelta() + b.luck()
        );
    }

    public void applyAttributes(Player p, ClassDefinition def) {
        clearAttributes(p); ClassDefinition.StatBonuses b = effectiveBonuses(p, def);
        double[] vals = {b.maxHealthDelta(), b.attackDamageDelta(), b.speedScalar(), b.armorDelta(), b.armorToughness(),
            b.miningEfficiency(), b.blockReachDelta(), b.safeFallDelta(), b.sneakingSpeed(), b.luckDelta()};
        for (int i = 0; i < ATTRS.length; i++) {
            if (Math.abs(vals[i]) < 1e-6) continue;
            AttributeInstance inst = p.getAttribute(ATTRS[i]);
            if (inst != null) inst.addTransientModifier(new AttributeModifier(modKeys[i], vals[i], i == 2 ? AttributeModifier.Operation.MULTIPLY_SCALAR_1 : AttributeModifier.Operation.ADD_NUMBER, EquipmentSlotGroup.ANY));
        }
        clampHealth(p);
    }

    private static void clampHealth(Player p) { AttributeInstance hp = p.getAttribute(Attribute.MAX_HEALTH); if (hp != null && p.getHealth() > hp.getValue()) p.setHealth(hp.getValue()); }

    public void castActiveSkill(Player p) {
        ClassDefinition def = registry.get(store.getClassId(p));
        if (def == null) { p.sendActionBar(Component.text("Choose a class first with /class", NamedTextColor.RED)); return; }
        long now = System.currentTimeMillis(), until = skillCooldownEnd.getOrDefault(p.getUniqueId(), 0L);
        if (now < until) {
            p.sendActionBar(Component.text(def.abilities().getFirst().name() + " ready in " + ((until - now + 999L) / 1000L) + "s", NamedTextColor.GRAY));
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.75f); return;
        }
        SkillBonus bonus = activeSkillBonus(p, def.id());
        int durBonus = (int) Math.round(Math.max(0.0, bonus.activeDurationBonusSec()) * 20.0);
        int radiusBonus = (int) Math.round(Math.max(0.0, bonus.activeRadiusBonus()));
        int baseCd = switch (def.id()) {
            case "builder" -> {
                int dur = 240 + durBonus;
                int hasteAmp = 1;
                buff(p, PotionEffectType.HASTE, dur, hasteAmp, PotionEffectType.SLOW_FALLING, dur, 0, Sound.BLOCK_BEACON_POWER_SELECT, 0.7f, 1.3f, Particle.WAX_ON, 20);
                if (bonus.isKeystone("builder_sky_keystone"))
                    p.addPotionEffect(new PotionEffect(PotionEffectType.JUMP_BOOST, dur, 1, true, false));
                yield 20;
            }
            case "miner" -> {
                int dur = 300 + durBonus;
                int hasteAmp = bonus.isKeystone("miner_vein_keystone") ? 2 : 1;
                buff(p, PotionEffectType.HASTE, dur, hasteAmp, PotionEffectType.NIGHT_VISION, dur, 0, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.15f, Particle.ELECTRIC_SPARK, 25);
                yield 22;
            }
            case "farmer" -> {
                castVerdantBloom(p, 5 + radiusBonus, bonus.isKeystone("farmer_bloom_keystone"));
                yield 18;
            }
            case "armorer" -> {
                int dur = 160 + durBonus;
                int absorbAmp = bonus.isKeystone("armorer_sentinel_keystone") ? 2 : 1;
                buff(p, PotionEffectType.RESISTANCE, dur, 0, PotionEffectType.ABSORPTION, dur, absorbAmp, Sound.BLOCK_ANVIL_USE, 0.75f, 1.25f, Particle.CRIT, 24);
                yield 20;
            }
            case "trapper" -> {
                int dur = 100 + durBonus;
                buff(p, PotionEffectType.INVISIBILITY, dur, 0, PotionEffectType.SPEED, dur, 1, Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.35f, Particle.SMOKE, 30);
                int radius = 5 + radiusBonus;
                boolean web = bonus.isKeystone("trapper_sabo_keystone");
                for (Entity e : p.getNearbyEntities(radius, 3.0, radius)) if (e instanceof LivingEntity t && !t.equals(p)) {
                    t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, dur, 2));
                    if (web) t.addPotionEffect(new PotionEffect(PotionEffectType.WEAKNESS, dur, 1));
                }
                yield 16;
            }
            case "normal" -> {
                int dur = 80 + durBonus;
                int regenAmp = bonus.isKeystone("normal_survivor_keystone") ? 1 : 0;
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, dur, regenAmp, true, false));
                p.setFoodLevel(Math.min(20, p.getFoodLevel() + 4)); p.setSaturation(Math.min(20f, p.getSaturation() + 4f));
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.4f);
                p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1, 0), 16, 0.5, 0.5, 0.5, 0.04);
                yield 30;
            }
            default -> 20;
        };
        int cd = Math.max(5, (int) Math.round(baseCd - bonus.activeCooldownReductionSec()));
        skillCooldownEnd.put(p.getUniqueId(), now + cd * 1000L);
        int masteryBefore = store.getMastery(p);
        store.incrementMastery(p);
        if (store.getMastery(p) > masteryBefore && skillStore != null) {
            if (skillStore.awardPoint(p)) {
                int earned = skillStore.getEarnedPoints(p);
                p.sendMessage(Component.text("[Skill Tree] ", TextColor.color(def.accentRgb()), TextDecoration.BOLD)
                    .append(Component.text("+1 Skill Point earned (" + earned + "/" + PlayerSkillStore.MAX_EARNED_POINTS + "). Open /skilltree.", NamedTextColor.GRAY)));
            }
        }
        p.sendActionBar(Component.text(def.abilities().getFirst().name() + " activated", TextColor.color(def.accentRgb()), TextDecoration.BOLD));
    }

    private static void buff(Player p, PotionEffectType e1, int d1, int a1, PotionEffectType e2, int d2, int a2, Sound snd, float vol, float pitch, Particle pt, int count) {
        p.addPotionEffect(new PotionEffect(e1, d1, a1, true, false)); p.addPotionEffect(new PotionEffect(e2, d2, a2, true, false));
        p.getWorld().playSound(p.getLocation(), snd, vol, pitch); p.getWorld().spawnParticle(pt, p.getLocation().add(0, 1, 0), count, 0.65, 0.65, 0.65, 0.06);
    }

    private static void castVerdantBloom(Player p, int radius, boolean instantMaturity) {
        Location c = p.getLocation(); int grown = 0;
        int r = Math.max(1, radius);
        for (int dx = -r; dx <= r; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -r; dz <= r; dz++) {
            Block b = c.getBlock().getRelative(dx, dy, dz);
            if (isBloomCrop(b.getType()) && b.getBlockData() instanceof Ageable age && age.getAge() < age.getMaximumAge()) {
                age.setAge(instantMaturity ? age.getMaximumAge() : Math.min(age.getMaximumAge(), age.getAge() + 2));
                b.setBlockData(age);
                b.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, b.getLocation().add(0.5, 0.4, 0.5), 3, 0.2, 0.2, 0.2, 0); grown++;
            }
        }
        p.getWorld().playSound(c, Sound.ITEM_BONE_MEAL_USE, 1.0f, 1.0f);
        if (grown == 0) p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, c.clone().add(0, 0.8, 0), 22, 1.8, 0.5, 1.8, 0.02);
    }

    public SkillTreeRegistry skillTrees() { return skillTrees; }
    public PlayerSkillStore skillStore() { return skillStore; }
    public void evict(UUID playerId) { skillCooldownEnd.remove(playerId); }
}
