package dev.kowa.oathbound.skilltree;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * PDC-backed write-through skill-tree cache (single UUID map entry per player, quit-evicted).
 * Stores per-class unlocked node sets (compact string) and total earned skill points.
 */
public final class PlayerSkillStore {

    public static final int STARTER_POINTS = 5;
    public static final int MAX_EARNED_POINTS = 12;

    private record State(boolean initialized, int earnedPoints, Map<String, Set<String>> unlockedByClass) {}

    private final SkillTreeRegistry trees;
    private final NamespacedKey kPoints, kUnlocked;
    private final Map<UUID, State> cache = new ConcurrentHashMap<>();

    public PlayerSkillStore(Plugin plugin) {
        this(plugin, new SkillTreeRegistry());
    }

    public PlayerSkillStore(Plugin plugin, SkillTreeRegistry trees) {
        this.trees = trees == null ? new SkillTreeRegistry() : trees;
        this.kPoints = new NamespacedKey(plugin, "skill_points");
        this.kUnlocked = new NamespacedKey(plugin, "skill_unlocked");
    }

    public synchronized void load(Player p) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        if (pdc == null) { cache.put(p.getUniqueId(), new State(false, 0, new LinkedHashMap<>())); return; }
        Integer pts = pdc.get(kPoints, PersistentDataType.INTEGER);
        boolean initialized = pts != null;
        int earned = pts == null ? 0 : Math.clamp(pts, 0, MAX_EARNED_POINTS);
        String raw = pdc.get(kUnlocked, PersistentDataType.STRING);
        Map<String, Set<String>> map = decode(raw);
        cache.put(p.getUniqueId(), new State(initialized, earned, map));
    }

    public synchronized void evict(UUID uuid) { cache.remove(uuid); }

    private State state(Player p) {
        State s = cache.get(p.getUniqueId());
        if (s == null) { load(p); s = cache.get(p.getUniqueId()); }
        return s;
    }

    private void persist(Player p, State st) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        if (pdc != null) {
            if (st.initialized()) pdc.set(kPoints, PersistentDataType.INTEGER, st.earnedPoints());
            pdc.set(kUnlocked, PersistentDataType.STRING, encode(st.unlockedByClass()));
        }
        cache.put(p.getUniqueId(), st);
    }

    private static Map<String, Set<String>> copyMap(Map<String, Set<String>> src) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        if (src != null) for (Map.Entry<String, Set<String>> e : src.entrySet()) {
            if (e.getKey() == null || e.getValue() == null) continue;
            out.put(e.getKey(), new LinkedHashSet<>(e.getValue()));
        }
        return out;
    }

    public synchronized int getEarnedPoints(Player p) { return state(p).earnedPoints(); }
    public synchronized int getPoints(Player p) { return getEarnedPoints(p); }
    public synchronized Set<String> getUnlockedNodes(Player p, String classId) { return getUnlocked(p, classId); }
    public synchronized int respec(Player p, String classId) { return resetUnlocked(p, classId); }

    public synchronized int getSpentPoints(Player p, String classId) {
        SkillTreeDefinition def = trees.get(classId);
        return def == null ? 0 : SkillTreeEngine.spentPoints(def, getUnlocked(p, classId));
    }

    public synchronized int getAvailablePoints(Player p, String classId) {
        return Math.max(0, getEarnedPoints(p) - getSpentPoints(p, classId));
    }

    public synchronized Set<String> getUnlocked(Player p, String classId) {
        State st = state(p);
        Set<String> out = new LinkedHashSet<>(st.unlockedByClass().getOrDefault(classId, Set.of()));
        SkillTreeDefinition def = trees.get(classId);
        if (def != null && !def.rootId().isEmpty()) out.add(def.rootId());
        return Collections.unmodifiableSet(out);
    }

    /** Auto-unlocks the root for {@code classId} and grants the 5 free starter points on the very first bind. */
    public synchronized void bindClass(Player p, String classId, String rootId) {
        State st = state(p);
        boolean initialized = st.initialized();
        int earned = st.earnedPoints();
        if (!initialized) { initialized = true; earned = STARTER_POINTS; }
        Map<String, Set<String>> map = copyMap(st.unlockedByClass());
        Set<String> set = map.computeIfAbsent(classId, k -> new LinkedHashSet<>());
        if (rootId != null && !rootId.isEmpty()) set.add(rootId);
        persist(p, new State(true, earned, map));
    }

    public synchronized boolean unlock(Player p, String classId, String nodeId) {
        if (classId == null || nodeId == null) return false;
        State st = state(p);
        Map<String, Set<String>> map = copyMap(st.unlockedByClass());
        Set<String> set = map.computeIfAbsent(classId, k -> new LinkedHashSet<>());
        boolean added = set.add(nodeId);
        if (added) persist(p, new State(st.initialized(), st.earnedPoints(), map));
        return added;
    }

    public synchronized void setUnlocked(Player p, String classId, Set<String> ids) {
        if (classId == null) return;
        State st = state(p);
        Map<String, Set<String>> map = copyMap(st.unlockedByClass());
        map.put(classId, new LinkedHashSet<>(ids == null ? Set.of() : ids));
        persist(p, new State(st.initialized(), st.earnedPoints(), map));
    }

    /** Clears all non-root unlocks for the class and returns the number of refunded points. */
    public synchronized int resetUnlocked(Player p, String classId) {
        if (classId == null) return 0;
        SkillTreeDefinition def = trees.get(classId);
        State st = state(p);
        Set<String> before = new LinkedHashSet<>(st.unlockedByClass().getOrDefault(classId, Set.of()));
        if (def != null && !def.rootId().isEmpty()) before.add(def.rootId());
        int refunded = def == null ? 0 : SkillTreeEngine.spentPoints(def, before);
        Map<String, Set<String>> map = copyMap(st.unlockedByClass());
        Set<String> rootOnly = new LinkedHashSet<>();
        if (def != null && !def.rootId().isEmpty()) rootOnly.add(def.rootId());
        map.put(classId, rootOnly);
        persist(p, new State(st.initialized(), st.earnedPoints(), map));
        return refunded;
    }

    public synchronized boolean awardPoint(Player p) {
        State st = state(p);
        if (!st.initialized() || st.earnedPoints() >= MAX_EARNED_POINTS) return false;
        persist(p, new State(true, st.earnedPoints() + 1, copyMap(st.unlockedByClass())));
        return true;
    }

    /** Adds (or subtracts, if negative) earned points, clamped to [0, MAX_EARNED_POINTS]. */
    public synchronized boolean grantPoints(Player p, int delta) {
        State st = state(p);
        int next = Math.clamp(st.earnedPoints() + delta, 0, MAX_EARNED_POINTS);
        boolean changed = !st.initialized() || next != st.earnedPoints();
        if (changed) persist(p, new State(true, next, copyMap(st.unlockedByClass())));
        return changed;
    }

    public synchronized void setEarnedPoints(Player p, int points) {
        State st = state(p);
        persist(p, new State(true, Math.clamp(points, 0, MAX_EARNED_POINTS), copyMap(st.unlockedByClass())));
    }

    public synchronized void resetAll(Player p) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        if (pdc != null) { pdc.remove(kPoints); pdc.remove(kUnlocked); }
        cache.put(p.getUniqueId(), new State(false, 0, new LinkedHashMap<>()));
    }

    public synchronized SkillBonus aggregateBonus(Player p, String classId) {
        SkillTreeDefinition def = trees.get(classId);
        return def == null ? SkillBonus.ZERO : SkillTreeEngine.aggregateBonus(def, getUnlocked(p, classId));
    }

    public synchronized Map<String, Set<String>> snapshot(Player p) {
        Map<String, Set<String>> map = copyMap(state(p).unlockedByClass());
        Map<String, Set<String>> out = new LinkedHashMap<>();
        map.forEach((k, v) -> out.put(k, Collections.unmodifiableSet(v)));
        return Collections.unmodifiableMap(out);
    }

    public SkillTreeRegistry registry() { return trees; }

    public static String encode(Map<String, Set<String>> map) {
        if (map == null || map.isEmpty()) return "";
        StringBuilder sb = new StringBuilder(64);
        for (String classId : new TreeSet<>(map.keySet())) {
            Set<String> ids = map.get(classId);
            if (classId == null || ids == null || ids.isEmpty()) continue;
            List<String> valid = new ArrayList<>();
            for (String id : ids) if (id != null && !id.isEmpty()) valid.add(id);
            if (valid.isEmpty()) continue;
            Collections.sort(valid);
            if (!sb.isEmpty()) sb.append(';');
            sb.append(classId).append('=');
            boolean first = true;
            for (String id : valid) {
                if (!first) sb.append(',');
                sb.append(id);
                first = false;
            }
        }
        return sb.toString();
    }

    public static Map<String, Set<String>> decode(String raw) {
        Map<String, Set<String>> out = new LinkedHashMap<>();
        if (raw == null || raw.isBlank()) return out;
        for (String part : raw.split(";")) {
            int eq = part.indexOf('=');
            if (eq <= 0) continue;
            String cls = part.substring(0, eq).trim();
            if (cls.isEmpty()) continue;
            Set<String> set = out.computeIfAbsent(cls, k -> new LinkedHashSet<>());
            String rest = part.substring(eq + 1).trim();
            if (rest.isEmpty()) continue;
            for (String id : rest.split(",")) {
                String t = id.trim();
                if (!t.isEmpty()) set.add(t);
            }
        }
        return out;
    }
}
