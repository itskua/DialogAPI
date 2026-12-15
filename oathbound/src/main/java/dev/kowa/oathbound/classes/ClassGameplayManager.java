package dev.kowa.oathbound.classes;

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

/** Applies Paper SMP attribute modifiers, one-time starter kits, and active skills for all six classes. */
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
    private final NamespacedKey[] modKeys = new NamespacedKey[ATTRS.length];
    private final Map<UUID, Long> skillCooldownEnd = new ConcurrentHashMap<>();

    public ClassGameplayManager(Plugin plugin, ClassRegistry registry, PlayerClassStore store) {
        this.registry = registry; this.store = store;
        for (int i = 0; i < KEYS.length; i++) modKeys[i] = new NamespacedKey(plugin, KEYS[i]);
    }

    public void swearOath(Player p, ClassDefinition def, boolean grantKitOnce) {
        store.setClassId(p, def.id());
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

    private void applyAttributes(Player p, ClassDefinition def) {
        clearAttributes(p); ClassDefinition.StatBonuses b = def.bonuses();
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
        int cd = switch (def.id()) {
            case "builder" -> { buff(p, PotionEffectType.HASTE, 240, 1, PotionEffectType.SLOW_FALLING, 240, 0, Sound.BLOCK_BEACON_POWER_SELECT, 0.7f, 1.3f, Particle.WAX_ON, 20); yield 20; }
            case "miner" -> { buff(p, PotionEffectType.HASTE, 300, 1, PotionEffectType.NIGHT_VISION, 300, 0, Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.9f, 1.15f, Particle.ELECTRIC_SPARK, 25); yield 22; }
            case "farmer" -> { castVerdantBloom(p); yield 18; }
            case "armorer" -> { buff(p, PotionEffectType.RESISTANCE, 160, 0, PotionEffectType.ABSORPTION, 160, 1, Sound.BLOCK_ANVIL_USE, 0.75f, 1.25f, Particle.CRIT, 24); yield 20; }
            case "trapper" -> {
                buff(p, PotionEffectType.INVISIBILITY, 100, 0, PotionEffectType.SPEED, 100, 1, Sound.ENTITY_ENDERMAN_TELEPORT, 0.7f, 1.35f, Particle.SMOKE, 30);
                for (Entity e : p.getNearbyEntities(5.0, 3.0, 5.0)) if (e instanceof LivingEntity t && !t.equals(p)) t.addPotionEffect(new PotionEffect(PotionEffectType.SLOWNESS, 100, 2));
                yield 16;
            }
            case "normal" -> {
                p.addPotionEffect(new PotionEffect(PotionEffectType.REGENERATION, 80, 0, true, false));
                p.setFoodLevel(Math.min(20, p.getFoodLevel() + 4)); p.setSaturation(Math.min(20f, p.getSaturation() + 4f));
                p.getWorld().playSound(p.getLocation(), Sound.ENTITY_PLAYER_LEVELUP, 0.55f, 1.4f);
                p.getWorld().spawnParticle(Particle.CLOUD, p.getLocation().add(0, 1, 0), 16, 0.5, 0.5, 0.5, 0.04);
                yield 30;
            }
            default -> 20;
        };
        skillCooldownEnd.put(p.getUniqueId(), now + cd * 1000L);
        store.incrementMastery(p);
        p.sendActionBar(Component.text(def.abilities().getFirst().name() + " activated", TextColor.color(def.accentRgb()), TextDecoration.BOLD));
    }

    private static void buff(Player p, PotionEffectType e1, int d1, int a1, PotionEffectType e2, int d2, int a2, Sound snd, float vol, float pitch, Particle pt, int count) {
        p.addPotionEffect(new PotionEffect(e1, d1, a1, true, false)); p.addPotionEffect(new PotionEffect(e2, d2, a2, true, false));
        p.getWorld().playSound(p.getLocation(), snd, vol, pitch); p.getWorld().spawnParticle(pt, p.getLocation().add(0, 1, 0), count, 0.65, 0.65, 0.65, 0.06);
    }

    private static void castVerdantBloom(Player p) {
        Location c = p.getLocation(); int grown = 0;
        for (int dx = -5; dx <= 5; dx++) for (int dy = -2; dy <= 2; dy++) for (int dz = -5; dz <= 5; dz++) {
            Block b = c.getBlock().getRelative(dx, dy, dz);
            if (isBloomCrop(b.getType()) && b.getBlockData() instanceof Ageable age && age.getAge() < age.getMaximumAge()) {
                age.setAge(Math.min(age.getMaximumAge(), age.getAge() + 2)); b.setBlockData(age);
                b.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, b.getLocation().add(0.5, 0.4, 0.5), 3, 0.2, 0.2, 0.2, 0); grown++;
            }
        }
        p.getWorld().playSound(c, Sound.ITEM_BONE_MEAL_USE, 1.0f, 1.0f);
        if (grown == 0) p.getWorld().spawnParticle(Particle.HAPPY_VILLAGER, c.clone().add(0, 0.8, 0), 22, 1.8, 0.5, 1.8, 0.02);
    }

    public void evict(UUID playerId) { skillCooldownEnd.remove(playerId); }
}
