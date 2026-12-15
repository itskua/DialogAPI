package dev.kowa.oathbound.classes;

import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.persistence.*;
import org.bukkit.plugin.Plugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Consolidated write-through PDC cache (single UUID map entry per player, quit-evicted). */
public final class PlayerClassStore {

    private record State(String classId, long switchedAtMs, boolean kitClaimed, int mastery) {}

    private final NamespacedKey kClass, kSwitch, kKit, kMastery;
    private final Map<UUID, State> cache = new ConcurrentHashMap<>();

    public PlayerClassStore(Plugin p) {
        kClass = new NamespacedKey(p, "class_id"); kSwitch = new NamespacedKey(p, "switched_at_ms");
        kKit = new NamespacedKey(p, "kit_claimed"); kMastery = new NamespacedKey(p, "class_mastery");
    }

    public void load(Player p) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        cache.put(p.getUniqueId(), new State(pdc.get(kClass, PersistentDataType.STRING),
            pdc.getOrDefault(kSwitch, PersistentDataType.LONG, 0L),
            pdc.getOrDefault(kKit, PersistentDataType.BYTE, (byte) 0) == 1,
            Math.clamp(pdc.getOrDefault(kMastery, PersistentDataType.INTEGER, 0), 0, 10)));
    }

    public void evict(UUID uuid) { cache.remove(uuid); }
    public String getCachedClassId(UUID uuid) { State s = cache.get(uuid); return s == null ? null : s.classId(); }
    private State state(Player p) { State s = cache.get(p.getUniqueId()); if (s == null) { load(p); s = cache.get(p.getUniqueId()); } return s; }
    public String getClassId(Player p) { return state(p).classId(); }
    public boolean hasClaimedStarterKit(Player p) { return state(p).kitClaimed(); }
    public int getMastery(Player p) { return state(p).mastery(); }

    public void setClassId(Player p, String classId) {
        long now = System.currentTimeMillis();
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        pdc.set(kClass, PersistentDataType.STRING, classId); pdc.set(kSwitch, PersistentDataType.LONG, now);
        State prev = state(p);
        int m = pdc.has(kMastery, PersistentDataType.INTEGER) ? prev.mastery() : 1;
        if (!pdc.has(kMastery, PersistentDataType.INTEGER)) pdc.set(kMastery, PersistentDataType.INTEGER, 1);
        cache.put(p.getUniqueId(), new State(classId, now, prev.kitClaimed(), m));
    }

    public void reset(Player p) {
        PersistentDataContainer pdc = p.getPersistentDataContainer();
        pdc.remove(kClass); pdc.remove(kSwitch); pdc.remove(kMastery);
        cache.put(p.getUniqueId(), new State(null, 0L, state(p).kitClaimed(), 0));
    }

    public long remainingCooldownSeconds(Player p, int cooldownMinutes) {
        State st = cooldownMinutes <= 0 ? null : state(p);
        if (st == null || st.classId() == null || st.switchedAtMs() <= 0) return 0;
        long elapsed = Math.max(0L, System.currentTimeMillis() - st.switchedAtMs());
        return Math.max(0L, (cooldownMinutes * 60_000L - elapsed + 999L) / 1000L);
    }

    public void markStarterKitClaimed(Player p) {
        p.getPersistentDataContainer().set(kKit, PersistentDataType.BYTE, (byte) 1);
        State s = state(p); cache.put(p.getUniqueId(), new State(s.classId(), s.switchedAtMs(), true, s.mastery()));
    }

    public void incrementMastery(Player p) {
        State s = state(p);
        if (s.mastery() >= 10) return;
        p.getPersistentDataContainer().set(kMastery, PersistentDataType.INTEGER, s.mastery() + 1);
        cache.put(p.getUniqueId(), new State(s.classId(), s.switchedAtMs(), s.kitClaimed(), s.mastery() + 1));
    }
}
