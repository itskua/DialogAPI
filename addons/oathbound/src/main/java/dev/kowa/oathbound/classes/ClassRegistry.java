package dev.kowa.oathbound.classes;

import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.oathbound.classes.ClassDefinition.*;
import org.bukkit.*;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Loads all six Oathbound SMP survival classes cleanly from {@code classes.yml}. */
public final class ClassRegistry {

    private final Map<String, ClassDefinition> byId = new LinkedHashMap<>();
    private final List<ClassDefinition> ordered;

    public ClassRegistry() {
        InputStream in = ClassRegistry.class.getResourceAsStream("/classes.yml");
        if (in == null) throw new IllegalStateException("Missing /classes.yml");
        ConfigurationSection root = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)).getConfigurationSection("classes");
        if (root != null) for (String id : root.getKeys(false)) {
            ConfigurationSection s = root.getConfigurationSection(id);
            if (s != null) byId.put(id, parse(id, s));
        }
        ordered = List.copyOf(byId.values());
    }

    private static ClassDefinition parse(String id, ConfigurationSection s) {
        List<Integer> b = s.getIntegerList("bars");
        List<Double> bn = s.getDoubleList("bonuses");
        List<Ability> abs = s.getMapList("abilities").stream().map(m -> new Ability(
            str(m, "kind"), str(m, "name"), str(m, "icon"), str(m, "cooldown"), str(m, "line"), str(m, "summary"))).toList();
        List<KitEntry> kit = s.getMapList("kit").stream().map(m -> new KitEntry(
            Material.valueOf(str(m, "material")), ((Number) m.get("amount")).intValue(), str(m, "name"), str(m, "badge"))).toList();
        ConfigurationSection sh = s.getConfigurationSection("showcase");
        return new ClassDefinition(id, s.getString("name"), s.getString("short-tag"), s.getString("subtitle"), s.getString("role-label"),
            YamlMenu.parseColor(s.getString("accent"), 0xFFFFFF, false), YamlMenu.parseColor(s.getString("secondary"), 0xFFFFFF, false),
            s.getString("crest"), s.getString("tagline"), new StatBars(b.get(0), b.get(1), b.get(2), b.get(3), b.get(4)),
            new StatBonuses(bn.get(0), bn.get(1), bn.get(2), bn.get(3), bn.get(4), bn.get(5), bn.get(6), bn.get(7), bn.get(8), bn.get(9)),
            abs, kit, new ShowcaseTheme(Material.valueOf(sh.getString("relic")), Material.valueOf(sh.getString("pedestal")),
                Material.valueOf(sh.getString("accent")), Particle.valueOf(sh.getString("primary-particle")),
                Particle.valueOf(sh.getString("accent-particle")), sh.getString("sound"), (float) sh.getDouble("pitch", 1.0)));
    }

    private static String str(Map<?, ?> m, String k) { Object v = m.get(k); return v == null ? "" : String.valueOf(v); }
    public List<ClassDefinition> all() { return ordered; }
    public ClassDefinition get(String id) { return id == null ? null : byId.get(id); }
    public ClassDefinition first() { return ordered.getFirst(); }
    public int indexOf(String id) { for (int i = 0; i < ordered.size(); i++) if (ordered.get(i).id().equals(id)) return i; return 0; }
    public Map<String, ClassDefinition> map() { return Collections.unmodifiableMap(byId); }
}
