package dev.kowa.oathbound.skilltree;

import dev.kowa.dialogapi.menu.YamlMenu;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Loads all six Oathbound 21-node branching class skill trees from {@code /skilltrees.yml}. */
public final class SkillTreeRegistry {

    private static final String[] BONUS_KEYS = {
        "maxHealth", "attackDamage", "speedScalar", "armor", "armorToughness", "miningEfficiency",
        "blockReach", "safeFall", "sneakSpeed", "luck", "activeCooldownReductionSec",
        "activeDurationBonusSec", "activeRadiusBonus", "procChanceBonus", "xpMultiplierBonus", "thornsReflectPct"
    };

    private static volatile SkillTreeRegistry defaultInstanceRegistry;

    private final Map<String, SkillTreeDefinition> byId;

    public SkillTreeRegistry() {
        this(SkillTreeRegistry.class.getResourceAsStream("/skilltrees.yml"));
    }

    /** Shared read-only default registry parsed once from the bundled {@code /skilltrees.yml}. */
    public static SkillTreeRegistry defaultRegistry() {
        SkillTreeRegistry r = defaultInstanceRegistry;
        if (r == null) {
            synchronized (SkillTreeRegistry.class) {
                r = defaultInstanceRegistry;
                if (r == null) { r = new SkillTreeRegistry(); defaultInstanceRegistry = r; }
            }
        }
        return r;
    }

    public SkillTreeRegistry(InputStream in) {
        this(loadNodeMap(in));
    }

    public static SkillTreeRegistry fromReader(Reader reader) {
        return new SkillTreeRegistry(parse(YamlConfiguration.loadConfiguration(reader)));
    }

    private SkillTreeRegistry(Map<String, SkillTreeDefinition> map) {
        this.byId = Collections.unmodifiableMap(new LinkedHashMap<>(map));
    }

    private static Map<String, SkillTreeDefinition> loadNodeMap(InputStream in) {
        if (in == null) throw new IllegalStateException("Missing /skilltrees.yml");
        try (Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            return parse(YamlConfiguration.loadConfiguration(r));
        } catch (IOException ex) {
            throw new IllegalStateException("Failed reading /skilltrees.yml", ex);
        }
    }

    private static Map<String, SkillTreeDefinition> parse(YamlConfiguration cfg) {
        ConfigurationSection root = cfg.getConfigurationSection("classes");
        if (root == null) throw new IllegalStateException("Missing 'classes' in skilltrees.yml");
        Map<String, SkillTreeDefinition> out = new LinkedHashMap<>();
        for (String classId : root.getKeys(false)) {
            ConfigurationSection cs = root.getConfigurationSection(classId);
            if (cs == null) continue;
            int accent = YamlMenu.parseColor(cs.getString("accent"), 0xFFFFFF, false) & 0xFFFFFF;
            int secondary = YamlMenu.parseColor(cs.getString("secondary"), 0xFFFFFF, false) & 0xFFFFFF;
            List<SkillBranch> branches = new ArrayList<>();
            List<Map<?, ?>> bl = cs.getMapList("branches");
            for (int i = 0; i < bl.size(); i++) {
                Map<?, ?> m = bl.get(i);
                branches.add(new SkillBranch(i, str(m, "id"), str(m, "name"), str(m, "description"), str(m, "icon")));
            }
            List<SkillNode> nodes = new ArrayList<>();
            String rootId = "";
            for (Map<?, ?> m : cs.getMapList("nodes")) {
                SkillNode n = parseNode(classId, m);
                if (n.isRoot()) rootId = n.id();
                nodes.add(n);
            }
            out.put(classId, new SkillTreeDefinition(classId, cs.getString("name", classId), accent, secondary,
                cs.getString("crest", ""), rootId, branches, nodes));
        }
        return out;
    }

    private static SkillNode parseNode(String classId, Map<?, ?> m) {
        String id = str(m, "id");
        String name = str(m, "name");
        String desc = str(m, "description");
        String icon = str(m, "icon");
        int branch = num(m, "branch", -1);
        int tier = num(m, "tier", 0);
        String slot = str(m, "slot");
        int cost = num(m, "cost", tier == 0 ? 0 : (tier == 4 ? 2 : 1));
        boolean keystone = Boolean.parseBoolean(str(m, "keystone"));
        List<String> prereqs = stringList(m.get("prerequisites"));
        List<String> anyOf = stringList(m.get("any-of"));
        int cx = num(m, "cx", 0), cy = num(m, "cy", 0);
        SkillBonus bonus = parseBonus(m.get("bonus"));
        return new SkillNode(id, classId, name, desc, icon, branch, tier, cost, keystone, slot,
            prereqs, anyOf, cx, cy, bonus);
    }

    private static SkillBonus parseBonus(Object raw) {
        if (!(raw instanceof Map<?, ?> map)) return SkillBonus.ZERO;
        return new SkillBonus(
            dbl(map, BONUS_KEYS[0]), dbl(map, BONUS_KEYS[1]), dbl(map, BONUS_KEYS[2]), dbl(map, BONUS_KEYS[3]),
            dbl(map, BONUS_KEYS[4]), dbl(map, BONUS_KEYS[5]), dbl(map, BONUS_KEYS[6]), dbl(map, BONUS_KEYS[7]),
            dbl(map, BONUS_KEYS[8]), dbl(map, BONUS_KEYS[9]), dbl(map, BONUS_KEYS[10]), dbl(map, BONUS_KEYS[11]),
            dbl(map, BONUS_KEYS[12]), dbl(map, BONUS_KEYS[13]), dbl(map, BONUS_KEYS[14]), dbl(map, BONUS_KEYS[15]),
            str(map, "keystoneId")
        );
    }

    private static List<String> stringList(Object raw) {
        if (raw == null) return List.of();
        List<String> out = new ArrayList<>();
        if (raw instanceof Collection<?> c) {
            for (Object o : c) if (o != null && !String.valueOf(o).isBlank()) out.add(String.valueOf(o).trim());
        } else {
            String s = String.valueOf(raw).trim();
            if (!s.isEmpty() && !"[]".equals(s)) for (String p : s.split(",")) if (!p.isBlank()) out.add(p.trim());
        }
        return List.copyOf(out);
    }

    private static String str(Map<?, ?> m, String k) {
        Object v = m.get(k);
        return v == null ? "" : String.valueOf(v).trim();
    }

    private static int num(Map<?, ?> m, String k, int def) {
        Object v = m.get(k);
        if (v instanceof Number n) return n.intValue();
        if (v == null) return def;
        try { return Integer.parseInt(String.valueOf(v).trim()); } catch (Exception ex) { return def; }
    }

    private static double dbl(Map<?, ?> m, String k) {
        Object v = m.get(k);
        if (v instanceof Number n) return n.doubleValue();
        if (v == null) return 0.0;
        try { return Double.parseDouble(String.valueOf(v).trim()); } catch (Exception ex) { return 0.0; }
    }

    public List<SkillTreeDefinition> all() { return List.copyOf(byId.values()); }
    public SkillTreeDefinition get(String classId) { return classId == null ? null : byId.get(classId.toLowerCase(Locale.ROOT)); }
    public SkillTreeDefinition forClass(String classId) { return get(classId); }
    public SkillTreeDefinition definition(String classId) { return get(classId); }
    public List<String> ids() { return List.copyOf(byId.keySet()); }
    public Map<String, SkillTreeDefinition> map() { return byId; }
}
