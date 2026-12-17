package dev.kowa.oathbound.classes;

import org.bukkit.Material;
import org.bukkit.Particle;

import java.util.List;

/** Immutable definition of an Oathbound SMP survival class loaded from {@code classes.yml}. */
public record ClassDefinition(
    String id, String name, String shortTag, String subtitle, String roleLabel,
    int accentRgb, int secondaryRgb, String crestSpriteId, String tagline,
    StatBars bars, StatBonuses bonuses, List<Ability> abilities, List<KitEntry> starterKit, ShowcaseTheme showcase
) {
    public record StatBars(int building, int gathering, int combat, int survival, int utility) {
        public int[] asArray() { return new int[]{building, gathering, combat, survival, utility}; }
    }

    public record StatBonuses(
        double maxHealthDelta, double attackDamageDelta, double speedScalar, double armorDelta,
        double armorToughness, double miningEfficiency, double blockReachDelta,
        double safeFallDelta, double sneakingSpeed, double luckDelta
    ) {
        public static final StatBonuses ZERO = new StatBonuses(0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    }

    public record Ability(String kindTag, String name, String iconSpriteId, String cooldownLabel, String cardLine, String summary) {}

    public record KitEntry(Material material, int amount, String displayName, String badgeTag) {}

    public record ShowcaseTheme(Material relicItem, Material pedestalBlock, Material accentBlock,
                                Particle primaryParticle, Particle accentParticle, String selectSoundKey, float selectPitch) {}
}
