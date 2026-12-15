package dev.kowa.oathbound;

import dev.kowa.dialogapi.DialogAPI;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.oathbound.classes.*;
import dev.kowa.oathbound.skilltree.PlayerSkillStore;
import dev.kowa.oathbound.skilltree.SkillNode;
import dev.kowa.oathbound.skilltree.SkillTreeDefinition;
import dev.kowa.oathbound.skilltree.SkillTreeEngine;
import dev.kowa.oathbound.skilltree.SkillTreeRegistry;
import dev.kowa.oathbound.ui.OathboundAssets;
import dev.kowa.oathbound.ui.OathboundMenu;
import dev.kowa.oathbound.ui.SkillTreeMenu;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.*;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Oathbound SMP Class Chooser + branching 6-class Skill Tree plugin powered entirely by {@link DialogAPI}. */
public final class OathboundPlugin extends JavaPlugin {

    private static final int LIVE_REFRESH_TICKS = 5;
    private static final int WARN = 0xE8A855, POS = 0x52D17B, NEG = 0xE06C75, MUTED = 0x7A839E;

    private final ClassRegistry registry = new ClassRegistry();
    private final SkillTreeRegistry skillTrees = new SkillTreeRegistry();
    private final Map<UUID, OathboundMenu.Session> sessions = new ConcurrentHashMap<>();
    private final Map<UUID, SkillTreeMenu.Session> skillSessions = new ConcurrentHashMap<>();
    private PlayerClassStore store;
    private PlayerSkillStore skillStore;
    private ClassGameplayManager gameplay;
    private AltarShowcaseManager showcase;
    private OathboundMenu menu;
    private SkillTreeMenu skillTreeMenu;

    @Override
    public void onEnable() {
        saveDefaultConfig();
        store = new PlayerClassStore(this);
        skillStore = new PlayerSkillStore(this, skillTrees);
        gameplay = new ClassGameplayManager(this, registry, store, skillTrees, skillStore);
        showcase = new AltarShowcaseManager(this);
        menu = new OathboundMenu(registry);
        skillTreeMenu = new SkillTreeMenu(skillTrees);
        showcase.configureParticles(getConfig().getBoolean("showcase.animate-particles", true));

        DialogEngine engine = DialogAPI.engine();
        engine.registerAssets("oathbound", OathboundAssets::registerAll);
        upgradeOathboundYaml();
        engine.seedMenuYaml(this, "menus/oathbound.yml", "oathbound.yml");

        engine.registerLiveMenu(OathboundMenu.MENU_ID, LIVE_REFRESH_TICKS,
            ctx -> menu.renderAnimatedCanvas(ctx.atlas(), sessionFor(ctx.player()), renderCtx(ctx.player()), ctx.frameTick()),
            this::handleUiClick,
            ctx -> menu.buildNativeFallback(sessionFor(ctx.player()), renderCtx(ctx.player())),
            p -> cleanupAll(p.getUniqueId()));

        engine.registerLiveMenu(SkillTreeMenu.MENU_ID, LIVE_REFRESH_TICKS,
            ctx -> {
                Player p = ctx.player();
                SkillTreeDefinition def = currentSkillDef(p);
                if (def == null) return menu.renderAnimatedCanvas(ctx.atlas(), sessionFor(p), renderCtx(p), ctx.frameTick());
                SkillTreeMenu.Session s = skillSessionFor(p, def);
                return skillTreeMenu.renderCanvas(ctx.atlas(), def, s, skillStore.getUnlocked(p, def.classId()),
                    skillStore.getEarnedPoints(p), ctx.frameTick());
            },
            this::handleSkillTreeClick,
            ctx -> {
                Player p = ctx.player();
                SkillTreeDefinition def = currentSkillDef(p);
                if (def == null) return menu.buildNativeFallback(sessionFor(p), renderCtx(p));
                return skillTreeMenu.buildNativeFallback(def, skillSessionFor(p, def),
                    skillStore.getUnlocked(p, def.classId()), skillStore.getEarnedPoints(p));
            },
            p -> cleanupAll(p.getUniqueId()));

        engine.registerPrewarmer("oathbound", () -> menu.prewarm(engine,
            getConfig().getString("realm.title", "CHOOSE YOUR CLASS"),
            getConfig().getString("realm.subtitle", "SMP SURVIVAL PATHS")));
        if (engine.isPackReady()) engine.rebuildPack();

        Bukkit.getPluginManager().registerEvents(new OathboundListener(this), this);
        for (Player p : Bukkit.getOnlinePlayers()) {
            store.load(p); skillStore.load(p);
            String cls = store.getClassId(p);
            if (cls != null) {
                SkillTreeDefinition def = skillTrees.get(cls);
                if (def != null) skillStore.bindClass(p, cls, def.rootId());
            }
            gameplay.applyCurrentClass(p);
        }
        getLogger().info("Oathbound v" + getPluginMeta().getVersion() + " enabled (powered by DialogAPI, 6 SMP classes, 126 skill nodes).");
    }

    @Override public void onDisable() { if (showcase != null) showcase.stopAll(); sessions.clear(); skillSessions.clear(); }

    private void upgradeOathboundYaml() {
        try {
            org.bukkit.plugin.Plugin api = Bukkit.getPluginManager().getPlugin("DialogAPI");
            Path menusDir = (api != null ? api.getDataFolder().toPath() : getDataFolder().toPath()).resolve("menus");
            Path target = menusDir.resolve("oathbound.yml");
            Files.createDirectories(menusDir);
            boolean needsUpgrade = !Files.exists(target);
            if (!needsUpgrade) {
                String existing = Files.readString(target, StandardCharsets.UTF_8);
                needsUpgrade = !existing.contains("ob_anim_spark_0");
            }
            if (needsUpgrade) {
                try (InputStream in = getResource("menus/oathbound.yml")) {
                    if (in != null) Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
                }
            }
        } catch (Exception ex) {
            getLogger().warning("Could not refresh oathbound.yml: " + ex.getMessage());
        }
    }

    public void openClassChooser(Player p) {
        OathboundMenu.Session s = menu.newSession(store.getClassId(p));
        sessions.put(p.getUniqueId(), s);
        updateShowcase(p, registry.get(s.selectedId));
        showClass(p);
    }

    public void openClassChooserWithFeedback(Player p, String msg, int rgb) {
        OathboundMenu.Session s = menu.newSession(store.getClassId(p));
        s.customFeedback(msg, rgb);
        sessions.put(p.getUniqueId(), s);
        updateShowcase(p, registry.get(s.selectedId));
        showClass(p);
    }

    public void openSkillTree(Player p) {
        SkillTreeDefinition def = currentSkillDef(p);
        if (def == null) {
            p.sendMessage(Component.text("[Skill Tree] Choose a class first with /class!", NamedTextColor.YELLOW));
            openClassChooserWithFeedback(p, "CHOOSE A CLASS FIRST TO OPEN SKILL TREE", WARN);
            return;
        }
        skillStore.bindClass(p, def.classId(), def.rootId());
        skillSessionFor(p, def);
        showSkillTree(p);
    }

    private OathboundMenu.Session sessionFor(Player p) {
        return sessions.computeIfAbsent(p.getUniqueId(), k -> menu.newSession(store.getClassId(p)));
    }

    private SkillTreeDefinition currentSkillDef(Player p) {
        String cls = store.getClassId(p);
        return cls == null ? null : skillTrees.get(cls);
    }

    private SkillTreeMenu.Session skillSessionFor(Player p, SkillTreeDefinition def) {
        SkillTreeMenu.Session s = skillSessions.get(p.getUniqueId());
        if (s == null || s.selectedNodeId == null || def.getNode(s.selectedNodeId) == null) {
            s = skillTreeMenu.newSession(def.classId());
            skillSessions.put(p.getUniqueId(), s);
        }
        return s;
    }

    private void showClass(Player p) {
        DialogAPI.engine().openLive(p, OathboundMenu.MENU_ID, Map.of(), LIVE_REFRESH_TICKS);
    }

    private void showSkillTree(Player p) {
        DialogAPI.engine().openLive(p, SkillTreeMenu.MENU_ID, Map.of(), LIVE_REFRESH_TICKS);
    }

    private void handleUiClick(DialogEngine.ClickContext ctx) {
        Player p = ctx.player(); OathboundMenu.Session s = sessions.get(p.getUniqueId());
        if (s == null) return;
        if ("open:skilltree".equals(ctx.action())) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.6f, 1.35f);
            p.playSound(p.getLocation(), Sound.ITEM_BOOK_PAGE_TURN, 0.45f, 1.2f);
            openSkillTree(p);
            return;
        }
        long rem = store.remainingCooldownSeconds(p, getConfig().getInt("gameplay.switch-cooldown-minutes", 30));
        switch (menu.applyAction(s, ctx.action(), store.getClassId(p), rem)) {
            case SELECTED -> { ClassDefinition d = registry.get(s.selectedId); p.playSound(p.getLocation(), d.showcase().selectSoundKey(), 0.45f, d.showcase().selectPitch()); updateShowcase(p, d); }
            case TAB_CHANGED -> p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.45f, 1.15f);
            case ARMED -> p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.55f, 1.3f);
            case COOLDOWN, ALREADY_BOUND -> p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.75f);
            case CONFIRMED -> gameplay.swearOath(p, registry.get(s.selectedId), getConfig().getBoolean("gameplay.grant-starter-kit-once", true));
            case NONE -> {}
        }
        showClass(p);
    }

    private void handleSkillTreeClick(DialogEngine.ClickContext ctx) {
        Player p = ctx.player();
        String action = ctx.action();
        if (action == null) return;
        if ("open:class".equals(action)) {
            p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.55f, 1.25f);
            openClassChooser(p);
            return;
        }
        SkillTreeDefinition def = currentSkillDef(p);
        if (def == null) { openSkillTree(p); return; }
        String clsId = def.classId();
        SkillTreeMenu.Session s = skillSessionFor(p, def);
        if ("close".equals(action)) { DialogAPI.engine().close(p); return; }
        if ("st:respec".equals(action)) {
            handleRespec(p, s, def);
            showSkillTree(p);
            return;
        }
        if (action.startsWith("node:")) {
            SkillNode node = def.getNode(action.substring(5));
            if (node != null) {
                s.selectNode(def, node.id());
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.35f, 1.15f);
            }
            showSkillTree(p);
            return;
        }
        if (action.startsWith("st:branch:")) {
            try {
                int idx = Integer.parseInt(action.substring("st:branch:".length()));
                skillTreeMenu.selectBranchNode(def, s, skillStore.getUnlocked(p, clsId), skillStore.getEarnedPoints(p), idx);
                p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.4f, 1.1f);
            } catch (NumberFormatException ignored) {
            }
            showSkillTree(p);
            return;
        }
        if ("st:unlock".equals(action)) {
            handleUnlock(p, s, def);
            showSkillTree(p);
            return;
        }
        showSkillTree(p);
    }

    private void handleUnlock(Player p, SkillTreeMenu.Session s, SkillTreeDefinition def) {
        SkillNode node = def.getNode(s.selectedNodeId);
        if (node == null) return;
        String clsId = def.classId();
        Set<String> unlocked = new LinkedHashSet<>(skillStore.getUnlocked(p, clsId));
        int earned = skillStore.getEarnedPoints(p);
        SkillTreeEngine.UnlockResult result = SkillTreeEngine.unlock(def, unlocked, earned, node.id());
        switch (result) {
            case UNLOCKED -> {
                skillStore.setUnlocked(p, clsId, unlocked);
                gameplay.applyCurrentClass(p);
                s.customFeedback("UNLOCKED: " + node.name().toUpperCase(Locale.ROOT), POS);
                p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_PLING, 0.7f, 1.35f);
                if (node.keystone() || node.tier() == 4) {
                    p.playSound(p.getLocation(), Sound.UI_TOAST_CHALLENGE_COMPLETE, 0.65f, 1.1f);
                    p.sendMessage(Component.text("[Skill Tree] ", TextColor.color(def.accentRgb()), TextDecoration.BOLD)
                        .append(Component.text("Keystone unlocked: " + node.name(), NamedTextColor.GOLD)));
                }
            }
            case ALREADY_UNLOCKED -> { s.customFeedback("ALREADY UNLOCKED", MUTED); p.playSound(p.getLocation(), Sound.UI_BUTTON_CLICK, 0.35f, 1.0f); }
            case BLOCKED -> { s.customFeedback("PATH LOCKED", NEG); p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.75f); }
            case LOCKED -> { s.customFeedback("PREREQUISITES NOT MET", WARN); p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.8f); }
            case INSUFFICIENT_POINTS -> { s.customFeedback("NOT ENOUGH POINTS", WARN); p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.85f); }
            default -> s.customFeedback("CANNOT UNLOCK", NEG);
        }
    }

    private void handleRespec(Player p, SkillTreeMenu.Session s, SkillTreeDefinition def) {
        if (!s.respecArmed) {
            s.armRespec();
            s.customFeedback("RESPEC ARMED: CLICK AGAIN TO CONFIRM", WARN);
            p.playSound(p.getLocation(), Sound.BLOCK_NOTE_BLOCK_BASS, 0.5f, 0.9f);
            return;
        }
        int refunded = skillStore.resetUnlocked(p, def.classId());
        s.clearRespecArm();
        s.selectedNodeId = def.rootId();
        s.customFeedback("RESPEC COMPLETE: +" + refunded + " PTS", POS);
        gameplay.applyCurrentClass(p);
        p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.15f);
        p.sendMessage(Component.text("[Skill Tree] ", TextColor.color(def.accentRgb()), TextDecoration.BOLD)
            .append(Component.text("Respec complete: refunded " + refunded + " points.", NamedTextColor.GRAY)));
    }

    private OathboundMenu.RenderContext renderCtx(Player p) {
        String cls = store.getClassId(p);
        int skillPts = cls == null ? 0 : skillStore.getAvailablePoints(p, cls);
        return new OathboundMenu.RenderContext(getConfig().getString("realm.title", "CHOOSE YOUR CLASS"),
            getConfig().getString("realm.subtitle", "SMP SURVIVAL PATHS"), cls,
            store.remainingCooldownSeconds(p, getConfig().getInt("gameplay.switch-cooldown-minutes", 30)),
            store.hasClaimedStarterKit(p), store.getMastery(p), skillPts);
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
        if ("skilltree".equalsIgnoreCase(command.getName())) { handleSkillTreeCommand(sender, args); return true; }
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

    private void handleSkillTreeCommand(CommandSender sender, String[] args) {
        if (args.length == 0) {
            if (sender instanceof Player p) openSkillTree(p); else sender.sendMessage("Players only.");
            return;
        }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "respec" -> {
                if (!(sender instanceof Player p)) { sender.sendMessage("Players only."); break; }
                SkillTreeDefinition def = currentSkillDef(p);
                if (def == null) { p.sendMessage(Component.text("[Skill Tree] Choose a class first with /class!", NamedTextColor.YELLOW)); break; }
                int refunded = skillStore.resetUnlocked(p, def.classId());
                SkillTreeMenu.Session s = skillSessionFor(p, def);
                s.clearRespecArm();
                s.selectedNodeId = def.rootId();
                s.customFeedback("RESPEC COMPLETE: +" + refunded + " PTS", POS);
                gameplay.applyCurrentClass(p);
                p.playSound(p.getLocation(), Sound.BLOCK_AMETHYST_BLOCK_CHIME, 0.7f, 1.15f);
                p.sendMessage(Component.text("[Skill Tree] Respec complete: refunded " + refunded + " points.", NamedTextColor.GREEN));
            }
            case "points" -> {
                if (!admin(sender)) break;
                if (args.length < 3) { sender.sendMessage(Component.text("Usage: /skilltree points <player> <amount>", NamedTextColor.GRAY)); break; }
                Player t = Bukkit.getPlayerExact(args[1]);
                if (t == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); break; }
                int amount;
                try { amount = Integer.parseInt(args[2]); } catch (NumberFormatException ex) { sender.sendMessage(Component.text("Invalid amount: " + args[2], NamedTextColor.RED)); break; }
                skillStore.grantPoints(t, amount);
                sender.sendMessage(Component.text("[Oathbound] Granted " + amount + " skill points to " + t.getName() + " (now " + skillStore.getEarnedPoints(t) + ").", NamedTextColor.GREEN));
            }
            case "reset" -> {
                if (!admin(sender)) break;
                Player t = args.length >= 2 ? Bukkit.getPlayerExact(args[1]) : (sender instanceof Player p ? p : null);
                if (t == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); break; }
                skillStore.resetAll(t);
                SkillTreeDefinition def = currentSkillDef(t);
                if (def != null) skillSessionFor(t, def).selectedNodeId = def.rootId();
                gameplay.applyCurrentClass(t);
                sender.sendMessage(Component.text("[Oathbound] Reset skill tree progress for " + t.getName() + ".", NamedTextColor.GREEN));
            }
            default -> sender.sendMessage(Component.text("Usage: /skilltree [respec|points <player> <amount>|reset [player]]", NamedTextColor.GRAY));
        }
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        if ("skilltree".equalsIgnoreCase(c.getName())) {
            if (args.length == 1) return List.of("respec", "points", "reset").stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
            if (args.length == 2 && ("points".equalsIgnoreCase(args[0]) || "reset".equalsIgnoreCase(args[0])))
                return Bukkit.getOnlinePlayers().stream().map(Player::getName).filter(n -> n.toLowerCase(Locale.ROOT).startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
            return List.of();
        }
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
    public void cleanupSkillSession(UUID id) { skillSessions.remove(id); }
    private void cleanupAll(UUID id) { cleanupSession(id); cleanupSkillSession(id); }
    public void handlePlayerQuit(UUID id) { cleanupAll(id); store.evict(id); skillStore.evict(id); gameplay.evict(id); }
    public PlayerClassStore store() { return store; }
    public PlayerSkillStore skillStore() { return skillStore; }
    public SkillTreeRegistry skillTrees() { return skillTrees; }
    public ClassGameplayManager gameplay() { return gameplay; }
    public SkillTreeMenu skillTreeMenu() { return skillTreeMenu; }
}
