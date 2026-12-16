package dev.kowa.oathbound.classes;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.entity.*;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;
import org.bukkit.util.Transformation;
import org.bukkit.util.Vector;
import org.joml.AxisAngle4f;
import org.joml.Vector3f;

import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Player-private 3D Class Relic Altar with a lazy 2-tick animation ticker (zero idle TPS cost). */
public final class AltarShowcaseManager {

    private final Plugin plugin;
    private final Map<UUID, Instance> active = new ConcurrentHashMap<>();
    private BukkitTask task;
    private boolean animateParticles = true;

    private static final class Instance {
        final UUID playerId; final Location baseLoc;
        final BlockDisplay pedestal, core; final ItemDisplay relic; final TextDisplay banner;
        ClassDefinition current; float angleRad, spinBoost; int tick;
        Instance(UUID id, Location loc, BlockDisplay p, BlockDisplay c, ItemDisplay r, TextDisplay b, ClassDefinition d) {
            playerId = id; baseLoc = loc; pedestal = p; core = c; relic = r; banner = b; current = d;
        }
        boolean isAliveFor(Player p) { return isShowcaseValid(p, baseLoc.getWorld(), pedestal, core, relic, banner); }
    }

    public static boolean isShowcaseValid(Player p, World altarWorld, Display... displays) {
        if (p == null || !p.isOnline() || !Objects.equals(p.getWorld(), altarWorld)) return false;
        for (Display d : displays) if (d == null || !d.isValid()) return false;
        return true;
    }

    public AltarShowcaseManager(Plugin plugin) { this.plugin = plugin; }
    public void configureParticles(boolean enabled) { this.animateParticles = enabled; }

    private void ensureTicker() {
        if (task != null && !task.isCancelled()) return;
        task = Bukkit.getScheduler().runTaskTimer(plugin, () -> {
            if (active.isEmpty()) { task.cancel(); task = null; return; }
            for (Instance i : active.values()) {
                Player p = Bukkit.getPlayer(i.playerId);
                if (!i.isAliveFor(p)) { despawn(i.playerId); continue; }
                i.tick++; i.angleRad += 0.08f + i.spinBoost; i.spinBoost *= 0.86f;
                float bob = (float) Math.sin(i.tick * 0.14) * 0.08f;
                i.relic.setInterpolationDelay(0); i.relic.setInterpolationDuration(2);
                i.relic.setTransformation(new Transformation(new Vector3f(0f, 0.72f + bob, 0f),
                    new AxisAngle4f(i.angleRad, 0f, 1f, 0f), new Vector3f(0.95f, 0.95f, 0.95f), new AxisAngle4f(0.22f, 0f, 0f, 1f)));
                if (animateParticles && i.tick % 3 == 0) {
                    double a = i.angleRad * 1.6;
                    p.spawnParticle(i.current.showcase().primaryParticle(), i.baseLoc.clone().add(Math.cos(a) * 0.55, 0.55 + bob, Math.sin(a) * 0.55), 1, 0.02, 0.02, 0.02, 0.01);
                }
            }
        }, 1L, 2L);
    }

    public void showOrUpdate(Player player, ClassDefinition def, double dist, double yOff, Location fixedAltar) {
        Instance ex = active.get(player.getUniqueId());
        if (ex != null && ex.isAliveFor(player) && (fixedAltar == null || Objects.equals(fixedAltar.getWorld(), ex.baseLoc.getWorld()))) { applyTheme(player, ex, def); return; }
        despawn(player.getUniqueId());
        Location loc = (fixedAltar != null && Objects.equals(player.getWorld(), fixedAltar.getWorld())) ? fixedAltar.clone() : frontOf(player, dist, yOff);
        BlockDisplay ped = spawn(loc, BlockDisplay.class, false, new Vector3f(-0.42f, -0.32f, -0.42f), new Vector3f(0.84f, 0.28f, 0.84f));
        BlockDisplay core = spawn(loc, BlockDisplay.class, true, new Vector3f(-0.30f, -0.05f, -0.30f), new Vector3f(0.60f, 0.14f, 0.60f));
        ItemDisplay relic = loc.getWorld().spawn(loc, ItemDisplay.class, d -> { init(d, true); d.setItemDisplayTransform(ItemDisplay.ItemDisplayTransform.FIXED); });
        TextDisplay banner = loc.getWorld().spawn(loc.clone().add(0, 1.38, 0), TextDisplay.class, d -> {
            init(d, false); d.setBillboard(Display.Billboard.CENTER); d.setBackgroundColor(Color.fromARGB(0, 0, 0, 0)); d.setShadowed(true);
            d.setTransformation(new Transformation(new Vector3f(), new AxisAngle4f(), new Vector3f(0.75f, 0.75f, 0.75f), new AxisAngle4f()));
        });
        for (Display d : new Display[]{ped, core, relic, banner}) player.showEntity(plugin, d);
        Instance inst = new Instance(player.getUniqueId(), loc, ped, core, relic, banner, def);
        active.put(player.getUniqueId(), inst);
        applyTheme(player, inst, def);
        ensureTicker();
    }

    private static Location frontOf(Player p, double dist, double yOff) {
        Location eye = p.getEyeLocation(); Vector dir = eye.getDirection().setY(0);
        Location loc = eye.clone().add((dir.lengthSquared() < 0.001 ? new Vector(0, 0, 1) : dir.normalize()).multiply(dist)).add(0, yOff, 0);
        loc.setYaw(eye.getYaw() + 180f); loc.setPitch(0f); return loc;
    }

    private static <T extends Display> T spawn(Location loc, Class<T> cls, boolean glow, Vector3f tr, Vector3f sc) {
        return loc.getWorld().spawn(loc, cls, d -> { init(d, glow); d.setTransformation(new Transformation(tr, new AxisAngle4f(), sc, new AxisAngle4f())); });
    }

    private static void init(Display d, boolean glow) { d.setVisibleByDefault(false); d.setPersistent(false); d.setBrightness(new Display.Brightness(15, 15)); if (glow) d.setGlowing(true); }

    private static void applyTheme(Player p, Instance i, ClassDefinition def) {
        i.current = def; i.spinBoost = 0.42f;
        ClassDefinition.ShowcaseTheme t = def.showcase(); Color glow = Color.fromRGB(def.accentRgb());
        i.pedestal.setBlock(t.pedestalBlock().createBlockData()); i.core.setBlock(t.accentBlock().createBlockData()); i.core.setGlowColorOverride(glow);
        i.relic.setItemStack(new ItemStack(t.relicItem())); i.relic.setGlowColorOverride(glow);
        i.banner.text(Component.text("✦ " + def.name().toUpperCase() + " ✦", TextColor.color(def.accentRgb()), TextDecoration.BOLD));
        p.playSound(i.baseLoc, t.selectSoundKey(), 0.55f, t.selectPitch());
        p.spawnParticle(t.primaryParticle(), i.baseLoc.clone().add(0, 0.7, 0), 14, 0.35, 0.35, 0.35, 0.04);
    }

    public void despawn(UUID id) {
        Instance i = active.remove(id);
        if (i == null) return;
        for (Display d : new Display[]{i.pedestal, i.core, i.relic, i.banner}) if (d != null && d.isValid()) d.remove();
        if (active.isEmpty() && task != null) { task.cancel(); task = null; }
    }

    public void stopAll() {
        if (task != null) { task.cancel(); task = null; }
        for (UUID id : active.keySet().toArray(UUID[]::new)) despawn(id);
    }
}
