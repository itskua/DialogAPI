package dev.kowa.oathbound;

import dev.kowa.dialogapi.DialogAPI;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.oathbound.classes.*;
import dev.kowa.oathbound.ui.OathboundMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Lean Oathbound SMP Class Chooser consumer plugin powered entirely by {@link DialogAPI}. */
public final class OathboundPlugin extends JavaPlugin {

    private final ClassRegistry registry = new ClassRegistry();
    private final Map<UUID, OathboundMenu.Session> sessions = new ConcurrentHashMap<>();
    private PlayerClassStore store;
    private ClassGameplayManager gameplay;
    private AltarShowcaseManager showcase;
    private OathboundMenu menu;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        store = new PlayerClassStore(this); gameplay = new ClassGameplayManager(this, registry, store);
        showcase = new AltarShowcaseManager(this); menu = new OathboundMenu(registry);
        showcase.configureParticles(getConfig().getBoolean("showcase.animate-particles", true));

        DialogEngine engine = DialogAPI.engine();
        engine.registerAssets("oathbound", OathboundMenu::registerAssets);
        engine.seedMenuYaml(this, "menus/oathbound.yml", "oathbound.yml");
        engine.registerMenu(OathboundMenu.MENU_ID,
            ctx -> engine.renderYamlMenu(OathboundMenu.MENU_ID, menu.buildState(sessionFor(ctx.player()), renderCtx(ctx.player()))),
            this::handleUiClick, ctx -> menu.buildNativeFallback(sessionFor(ctx.player()), renderCtx(ctx.player())), p -> cleanupSession(p.getUniqueId()));
        engine.registerPrewarmer("oathbound", () -> menu.prewarm(engine, getConfig().getString("realm.title", "CHOOSE YOUR CLASS"), getConfig().getString("realm.subtitle", "SMP SURVIVAL PATHS")));
        if (engine.isPackReady()) engine.rebuildPack();

        Bukkit.getPluginManager().registerEvents(new OathboundListener(this), this);
        for (Player p : Bukkit.getOnlinePlayers()) { store.load(p); gameplay.applyCurrentClass(p); }
        getLogger().info("Oathbound v" + getPluginMeta().getVersion() + " enabled (powered by DialogAPI, 6 SMP classes).");
    }

    @Override public void onDisable() { if (showcase != null) showcase.stopAll(); sessions.clear(); }

    public void openClassChooser(Player p) {
        OathboundMenu.Session s = menu.newSession(store.getClassId(p));
        sessions.put(p.getUniqueId(), s); updateShowcase(p, registry.get(s.selectedId)); renderAndShow(p, s);
    }

    private OathboundMenu.Session sessionFor(Player p) { return sessions.computeIfAbsent(p.getUniqueId(), k -> menu.newSession(store.getClassId(p))); }

    private void handleUiClick(DialogEngine.ClickContext ctx) {
        Player p = ctx.player(); OathboundMenu.Session s = sessions.get(p.getUniqueId());
        if (s == null) return;
        long rem = store.remainingCooldownSeconds(p, getConfig().getInt("gameplay.switch-cooldown-minutes", 30));
        switch (menu.applyAction(s, ctx.action(), store.getClassId(p), rem)) {
            case SELECTED -> { ClassDefinition d = registry.get(s.selectedId); p.playSound(p.getLocation(), d.showcase().selectSoundKey(), 0.45f, d.showcase().selectPitch()); updateShowcase(p, d); }
            case TAB_CHANGED -> p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.45f, 1.15f);
            case ARMED -> p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.55f, 1.3f);
            case COOLDOWN, ALREADY_BOUND -> p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.75f);
            case CONFIRMED -> gameplay.swearOath(p, registry.get(s.selectedId), getConfig().getBoolean("gameplay.grant-starter-kit-once", true));
            case NONE -> {}
        }
        renderAndShow(p, s);
    }

    private OathboundMenu.RenderContext renderCtx(Player p) {
        return new OathboundMenu.RenderContext(getConfig().getString("realm.title", "CHOOSE YOUR CLASS"),
            getConfig().getString("realm.subtitle", "SMP SURVIVAL PATHS"), store.getClassId(p),
            store.remainingCooldownSeconds(p, getConfig().getInt("gameplay.switch-cooldown-minutes", 30)), store.hasClaimedStarterKit(p), store.getMastery(p));
    }

    private void renderAndShow(Player p, OathboundMenu.Session s) {
        DialogEngine e = DialogAPI.engine();
        e.open(p, OathboundMenu.MENU_ID, Map.of(), menu.resolveDialog(e, s, renderCtx(p), e.hasPackLoaded(p)));
    }

    private void updateShowcase(Player p, ClassDefinition def) {
        if (!getConfig().getBoolean("showcase.enabled", false) || def == null) return;
        World w = getConfig().getBoolean("showcase.fixed-altar.enabled", false) ? Bukkit.getWorld(getConfig().getString("showcase.fixed-altar.world", "world")) : null;
        Location fixed = w == null ? null : new Location(w, getConfig().getDouble("showcase.fixed-altar.x"), getConfig().getDouble("showcase.fixed-altar.y"),
            getConfig().getDouble("showcase.fixed-altar.z"), (float) getConfig().getDouble("showcase.fixed-altar.yaw"), (float) getConfig().getDouble("showcase.fixed-altar.pitch"));
        showcase.showOrUpdate(p, def, getConfig().getDouble("showcase.distance", 2.85), getConfig().getDouble("showcase.y-offset", -0.55), fixed);
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) { if (sender instanceof Player p) openClassChooser(p); else sender.sendMessage("Players only."); return true; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "cast" -> { if (sender instanceof Player p) gameplay.castActiveSkill(p); else sender.sendMessage("Players only."); }
            case "info" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); break; }
                ClassDefinition d = registry.get(store.getClassId(p));
                p.sendMessage(d == null ? Component.text("[Oathbound] No class chosen yet. Run /class!", NamedTextColor.YELLOW)
                    : Component.text("[Class] ", TextColor.color(d.accentRgb()), TextDecoration.BOLD).append(Component.text(d.name() + " (" + d.subtitle() + ")", TextColor.color(d.accentRgb()))));
            }
            case "pack" -> {
                DialogEngine.PackInfo info = DialogAPI.packInfo();
                if (sender instanceof Player p) { DialogAPI.sendPack(p); p.sendMessage(Component.text("[Oathbound] Sent UI pack via " + info.hostSummary() + " (" + shortSha(info.sha1Hex()) + "...)", TextColor.color(0x4CC9F0))); }
                else sender.sendMessage("Host: " + info.hostSummary() + " | SHA-1: " + info.sha1Hex());
            }
            case "reset" -> {
                if (!admin(sender)) break;
                Player t = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : (sender instanceof Player p ? p : null);
                if (t == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); break; }
                store.reset(t); gameplay.clearAttributes(t);
                sender.sendMessage(Component.text("[Oathbound] Reset class & cooldown for " + t.getName() + ".", NamedTextColor.GREEN));
            }
            case "reload" -> {
                if (!admin(sender)) break;
                reloadConfig(); showcase.stopAll(); showcase.configureParticles(getConfig().getBoolean("showcase.animate-particles", true));
                DialogAPI.engine().reloadAll(); DialogEngine.PackInfo info = DialogAPI.packInfo();
                sender.sendMessage(Component.text("[Oathbound] Reloaded via DialogAPI (" + info.hostSummary() + ", SHA-1: " + shortSha(info.sha1Hex()) + "...)", NamedTextColor.GREEN));
            }
            case "altar" -> {
                if (!admin(sender) || !(sender instanceof Player p)) break;
                if (args.length >= 2 && "clear".equalsIgnoreCase(args[1])) { getConfig().set("showcase.fixed-altar.enabled", false); saveConfig(); p.sendMessage(Component.text("[Oathbound] Cleared fixed altar.", NamedTextColor.YELLOW)); break; }
                Location l = p.getLocation();
                Map.of("enabled", true, "world", l.getWorld().getName(), "x", l.getX(), "y", l.getY(), "z", l.getZ(), "yaw", l.getYaw(), "pitch", l.getPitch())
                    .forEach((k, v) -> getConfig().set("showcase.fixed-altar." + k, v));
                saveConfig(); p.sendMessage(Component.text("[Oathbound] Fixed 3D Class Relic Altar set!", NamedTextColor.GREEN));
            }
            case "perf" -> {
                if (!admin(sender)) break;
                DialogEngine e = DialogAPI.engine(); DialogEngine.PackInfo info = e.packInfo(); long h = e.cacheHits(), m = e.cacheMisses();
                sender.sendMessage(Component.text("[Oathbound Perf] ", TextColor.color(0x4CC9F0), TextDecoration.BOLD)
                    .append(Component.text(String.format(Locale.ROOT, "Host: %s | Pack: %d files (%.1f KB) | Cache: %.1f%% hit (%d/%d) | Active UIs: %d",
                        info.hostSummary(), info.fileCount(), info.zipBytes() / 1024.0, (h + m) == 0 ? 100.0 : (h * 100.0 / (h + m)), h, m, e.activeSessionCount()), NamedTextColor.GRAY)));
            }
            default -> sender.sendMessage(Component.text("Usage: /class [cast|info|pack|reset|reload|altar|perf]", NamedTextColor.GRAY));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        if (args.length == 1) return (s.hasPermission("oathbound.admin") ? List.of("cast", "info", "pack", "reset", "reload", "altar", "perf") : List.of("cast", "info", "pack"))
            .stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (args.length == 2 && "altar".equalsIgnoreCase(args[0]) && s.hasPermission("oathbound.admin"))
            return List.of("set", "clear").stream().filter(x -> x.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        if (args.length == 2 && "reset".equalsIgnoreCase(args[0]) && s.hasPermission("oathbound.admin"))
            return Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        return List.of();
    }

    private static boolean admin(CommandSender s) { if (s.hasPermission("oathbound.admin")) return true; s.sendMessage(Component.text("No permission (oathbound.admin).", NamedTextColor.RED)); return false; }
    private static String shortSha(String s) { return s.length() > 10 ? s.substring(0, 10) : s; }
    public void cleanupSession(UUID id) { sessions.remove(id); showcase.despawn(id); }
    public void handlePlayerQuit(UUID id) { cleanupSession(id); store.evict(id); gameplay.evict(id); }
    public PlayerClassStore store() { return store; }
    public ClassGameplayManager gameplay() { return gameplay; }
}
