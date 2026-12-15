package dev.kowa.oathbound.skilltree;

import java.util.List;

/**
 * Immutable skill-tree node on the constellation graph.
 * {@code branchIndex} is {@code 0..2} for branch nodes, {@code -1} for the root and synergy bridges.
 */
public record SkillNode(
    String id,
    String classId,
    String name,
    String description,
    String iconSpriteId,
    int branchIndex,
    int tier,
    int cost,
    boolean keystone,
    String slot,
    List<String> prerequisiteIds,
    List<String> anyOfPrerequisiteIds,
    int cx,
    int cy,
    SkillBonus bonus
) {
    public SkillNode {
        prerequisiteIds = prerequisiteIds == null ? List.of() : List.copyOf(prerequisiteIds);
        anyOfPrerequisiteIds = anyOfPrerequisiteIds == null ? List.of() : List.copyOf(anyOfPrerequisiteIds);
        bonus = bonus == null ? SkillBonus.ZERO : bonus;
        slot = slot == null ? "" : slot;
    }

    public boolean isRoot() { return tier == 0 || "root".equalsIgnoreCase(slot); }
    public boolean isSynergyBridge() { return branchIndex < 0 && !isRoot(); }
    public boolean isKeystone() { return keystone || tier == 4; }
    /** Alias for {@link #prerequisiteIds()}. */
    public List<String> prerequisites() { return prerequisiteIds; }
    public String icon() { return iconSpriteId; }
    public int branch() { return branchIndex; }
    public String displayName() { return name; }
    /** All parents for graph drawing: required prerequisites plus any-of parents. */
    public List<String> allParentIds() {
        if (anyOfPrerequisiteIds.isEmpty()) return prerequisiteIds;
        List<String> out = new java.util.ArrayList<>(prerequisiteIds.size() + anyOfPrerequisiteIds.size());
        out.addAll(prerequisiteIds);
        out.addAll(anyOfPrerequisiteIds);
        return List.copyOf(out);
    }
}
