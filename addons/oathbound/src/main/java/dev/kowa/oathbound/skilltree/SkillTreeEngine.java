package dev.kowa.oathbound.skilltree;

import java.util.*;

/**
 * Pure, deterministic rules engine for Oathbound's branching skill trees.
 * All methods are side-effect free except the mutating {@link #unlock} and {@link #respec} helpers.
 */
public final class SkillTreeEngine {

    public enum NodeState { UNLOCKED, AVAILABLE, INSUFFICIENT_POINTS, LOCKED, BLOCKED }
    public enum UnlockResult { UNLOCKED, ALREADY_UNLOCKED, BLOCKED, LOCKED, INSUFFICIENT_POINTS, UNKNOWN_NODE }

    private SkillTreeEngine() {}

    public static boolean isUnlocked(SkillTreeDefinition def, Set<String> unlocked, String nodeId) {
        if (def == null || nodeId == null) return false;
        if (nodeId.equals(def.rootId())) return true;
        return unlocked != null && unlocked.contains(nodeId);
    }

    public static Set<String> effectiveUnlocked(SkillTreeDefinition def, Set<String> unlocked) {
        Set<String> out = new LinkedHashSet<>();
        if (unlocked != null) out.addAll(unlocked);
        if (def != null && !def.rootId().isEmpty()) out.add(def.rootId());
        return out;
    }

    public static int spentPoints(SkillTreeDefinition def, Set<String> unlocked) {
        if (def == null) return 0;
        int spent = 0;
        for (SkillNode n : def.nodes()) if (isUnlocked(def, unlocked, n.id())) spent += n.cost();
        return spent;
    }

    public static int availablePoints(SkillTreeDefinition def, Set<String> unlocked, int earnedPoints) {
        return Math.max(0, earnedPoints - spentPoints(def, unlocked));
    }

    /** Branches in which the player has unlocked at least one node, ordered ascending. */
    public static Set<Integer> activeBranches(SkillTreeDefinition def, Set<String> unlocked) {
        Set<Integer> out = new TreeSet<>();
        if (def == null) return out;
        for (SkillNode n : def.nodes()) {
            if (n.branchIndex() >= 0 && isUnlocked(def, unlocked, n.id())) out.add(n.branchIndex());
        }
        return out;
    }

    /** First branch containing an unlocked Tier 3 or Tier 4 node, or {@code -1} if none. */
    public static int primaryBranch(SkillTreeDefinition def, Set<String> unlocked) {
        if (def == null) return -1;
        for (SkillNode n : def.nodes()) {
            if (n.branchIndex() >= 0 && n.tier() >= 3 && isUnlocked(def, unlocked, n.id())) return n.branchIndex();
        }
        return -1;
    }

    /** True if the branch is locked out because two other branches are already active. */
    public static boolean isBranchBlocked(SkillTreeDefinition def, Set<String> unlocked, int branchIndex) {
        if (def == null || branchIndex < 0) return false;
        Set<Integer> active = activeBranches(def, unlocked);
        return active.size() >= 2 && !active.contains(branchIndex);
    }

    /** True if the node is locked out by branch-limit or deep-specialization exclusivity. */
    public static boolean isNodeBlocked(SkillTreeDefinition def, Set<String> unlocked, SkillNode node) {
        if (def == null || node == null) return false;
        if (isUnlocked(def, unlocked, node.id())) return false;
        int b = node.branchIndex();
        if (b < 0) return false;
        Set<Integer> active = activeBranches(def, unlocked);
        if (active.size() >= 2 && !active.contains(b)) return true;
        if (node.tier() >= 3) {
            int primary = primaryBranch(def, unlocked);
            if (primary >= 0 && primary != b) return true;
        }
        return false;
    }

    public static boolean prerequisitesMet(SkillTreeDefinition def, Set<String> unlocked, SkillNode node) {
        if (def == null || node == null) return false;
        for (String req : node.prerequisiteIds()) {
            if (!isUnlocked(def, unlocked, req)) return false;
        }
        if (!node.anyOfPrerequisiteIds().isEmpty()) {
            boolean any = false;
            for (String req : node.anyOfPrerequisiteIds()) {
                if (isUnlocked(def, unlocked, req)) { any = true; break; }
            }
            if (!any) return false;
        }
        return true;
    }

    public static NodeState state(SkillTreeDefinition def, Set<String> unlocked, int earnedPoints, String nodeId) {
        SkillNode node = def == null ? null : def.getNode(nodeId);
        if (node == null) return NodeState.LOCKED;
        if (isUnlocked(def, unlocked, node.id())) return NodeState.UNLOCKED;
        if (isNodeBlocked(def, unlocked, node)) return NodeState.BLOCKED;
        if (!prerequisitesMet(def, unlocked, node)) return NodeState.LOCKED;
        int avail = earnedPoints - spentPoints(def, unlocked);
        return avail >= node.cost() ? NodeState.AVAILABLE : NodeState.INSUFFICIENT_POINTS;
    }

    public static UnlockResult unlock(SkillTreeDefinition def, Set<String> unlocked, int earnedPoints, String nodeId) {
        SkillNode node = def == null ? null : def.getNode(nodeId);
        if (node == null || unlocked == null) return UnlockResult.UNKNOWN_NODE;
        if (node.isRoot() || node.id().equals(def.rootId())) return UnlockResult.ALREADY_UNLOCKED;
        NodeState st = state(def, unlocked, earnedPoints, nodeId);
        return switch (st) {
            case UNLOCKED -> UnlockResult.ALREADY_UNLOCKED;
            case BLOCKED -> UnlockResult.BLOCKED;
            case LOCKED -> UnlockResult.LOCKED;
            case INSUFFICIENT_POINTS -> UnlockResult.INSUFFICIENT_POINTS;
            case AVAILABLE -> { unlocked.add(node.id()); yield UnlockResult.UNLOCKED; }
        };
    }

    /** Clears all non-root unlocks, restoring the root only, and returns the refunded point total. */
    public static int respec(SkillTreeDefinition def, Set<String> unlocked) {
        if (unlocked == null) return 0;
        int refunded = spentPoints(def, unlocked);
        unlocked.clear();
        if (def != null && !def.rootId().isEmpty()) unlocked.add(def.rootId());
        return refunded;
    }

    public static SkillBonus aggregateBonus(SkillTreeDefinition def, Set<String> unlocked) {
        if (def == null) return SkillBonus.ZERO;
        SkillBonus out = SkillBonus.ZERO;
        for (SkillNode n : def.nodes()) {
            if (isUnlocked(def, unlocked, n.id())) out = out.plus(n.bonus());
        }
        return out;
    }
}
