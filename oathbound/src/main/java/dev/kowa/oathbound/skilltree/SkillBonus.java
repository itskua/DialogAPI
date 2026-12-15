package dev.kowa.oathbound.skilltree;

import dev.kowa.oathbound.classes.ClassDefinition;

/**
 * Immutable aggregate of gameplay modifiers granted by unlocked skill-tree nodes.
 * Sums cleanly with {@link #plus(SkillBonus)} and converts to Paper attribute deltas via
 * {@link #toStatBonuses()}.
 */
public record SkillBonus(
    double maxHealth,
    double attackDamage,
    double speedScalar,
    double armor,
    double armorToughness,
    double miningEfficiency,
    double blockReach,
    double safeFall,
    double sneakSpeed,
    double luck,
    double activeCooldownReductionSec,
    double activeDurationBonusSec,
    double activeRadiusBonus,
    double procChanceBonus,
    double xpMultiplierBonus,
    double thornsReflectPct,
    String keystoneId
) {
    public static final SkillBonus ZERO = new SkillBonus(0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, "");

    public SkillBonus {
        keystoneId = keystoneId == null ? "" : keystoneId.trim();
    }

    public SkillBonus plus(SkillBonus o) {
        if (o == null) return this;
        String ks = !keystoneId.isEmpty() ? keystoneId : o.keystoneId;
        return new SkillBonus(
            maxHealth + o.maxHealth, attackDamage + o.attackDamage,
            speedScalar + o.speedScalar, armor + o.armor, armorToughness + o.armorToughness,
            miningEfficiency + o.miningEfficiency, blockReach + o.blockReach, safeFall + o.safeFall,
            sneakSpeed + o.sneakSpeed, luck + o.luck,
            activeCooldownReductionSec + o.activeCooldownReductionSec,
            activeDurationBonusSec + o.activeDurationBonusSec,
            activeRadiusBonus + o.activeRadiusBonus,
            procChanceBonus + o.procChanceBonus,
            xpMultiplierBonus + o.xpMultiplierBonus,
            thornsReflectPct + o.thornsReflectPct,
            ks
        );
    }

    public boolean hasKeystone() { return !keystoneId.isEmpty(); }
    public boolean isKeystone(String id) { return id != null && !id.isEmpty() && keystoneId.equals(id); }

    public ClassDefinition.StatBonuses toStatBonuses() {
        return new ClassDefinition.StatBonuses(
            maxHealth, attackDamage, speedScalar, armor, armorToughness,
            miningEfficiency, blockReach, safeFall, sneakSpeed, luck
        );
    }

    public static SkillBonus sum(Iterable<SkillBonus> bonuses) {
        SkillBonus out = ZERO;
        if (bonuses != null) for (SkillBonus b : bonuses) if (b != null) out = out.plus(b);
        return out;
    }
}
