package dev.kowa.dialogapi;

import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.DialogPackStatusEvent;
import dev.kowa.dialogapi.api.DialogViewport;
import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import io.papermc.paper.connection.PlayerGameConnection;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.nbt.api.BinaryTagHolder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.*;
import org.bukkit.Bukkit;
import org.bukkit.command.*;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.event.player.*;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.plugin.java.JavaPlugin;

import java.util.*;

/** Standalone Paper 1.21.11-26.4 Dialog UI Engine plugin, event bridge, and {@code /dialogapi} ({@code /dapi}) command. */
public final class DialogApiPlugin extends JavaPlugin implements Listener {

    private DialogEngine engine;
    private java.util.function.Supplier<? extends Collection<? extends Player>> onlinePlayersSupplier = () -> Bukkit.getOnlinePlayers();

    private DialogEngine engineForCommands() {
        DialogEngine e = engine;
        if (e != null) return e;
        try { return DialogAPI.isAvailable() ? DialogAPI.engine() : null; } catch (Throwable ignored) { return null; }
    }

    void setOnlinePlayersSupplier(java.util.function.Supplier<? extends Collection<? extends Player>> supplier) {
        this.onlinePlayersSupplier = supplier != null ? supplier : () -> Bukkit.getOnlinePlayers();
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        engine = new DialogEngine(this);
        engine.initAndAttachHost();
        DialogAPI.bind(engine);
        Bukkit.getServicesManager().register(DialogEngine.class, engine, this, ServicePriority.Normal);
        Bukkit.getPluginManager().registerEvents(this, this);
        Bukkit.getScheduler().runTask(this, engine::finalizeStartup);
    }

    @Override
    public void onDisable() {
        if (engine != null) engine.shutdown();
        DialogAPI.bind(null);
    }

    @EventHandler
    public void onCustomClick(PlayerCustomClickEvent e) {
        if (!PixelCanvas.CLICK_ACTION_KEY.equals(e.getIdentifier()) || !(e.getCommonConnection() instanceof PlayerGameConnection conn)) return;
        DialogEngine eng = engineForCommands();
        if (eng == null) return;
        String act = eng.extractClickAction(e);
        if (act == null || act.isEmpty()) return;
        Player p = conn.getPlayer();
        Map<String, Object> inputs = eng.extractClickInputs(p, e);
        String finalAct = act;
        if (Bukkit.isPrimaryThread()) eng.handleClickAction(p, finalAct, inputs);
        else Bukkit.getScheduler().runTask(this, () -> eng.handleClickAction(p, finalAct, inputs));
    }

    @EventHandler
    public void onPackStatus(PlayerResourcePackStatusEvent e) {
        if (engine.packHost() != null && !engine.packHost().matchesPackUuid(e.getID())) return;
        switch (e.getStatus()) {
            case SUCCESSFULLY_LOADED -> { engine.markPackLoaded(e.getPlayer().getUniqueId(), true); Bukkit.getPluginManager().callEvent(new DialogPackStatusEvent(e.getPlayer(), e.getStatus(), true, engine)); }
            case DECLINED, FAILED_DOWNLOAD, FAILED_RELOAD, INVALID_URL, DISCARDED -> { engine.markPackLoaded(e.getPlayer().getUniqueId(), false); Bukkit.getPluginManager().callEvent(new DialogPackStatusEvent(e.getPlayer(), e.getStatus(), false, engine)); }
            default -> {}
        }
    }

    @EventHandler public void onJoin(PlayerJoinEvent e) {
        if (getConfig().getBoolean("pack.send-on-join", true) && engine.packHost() != null && !engine.packHost().sendsOnJoinExternally()) engine.sendPack(e.getPlayer());
    }

    @EventHandler public void onQuit(PlayerQuitEvent e) { engine.handlePlayerQuit(e.getPlayer()); }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        DialogEngine eng = engineForCommands();
        if (eng == null) { sender.sendMessage(Component.text("[DialogAPI] Engine is not initialized.", NamedTextColor.RED)); return true; }
        if (args.length == 0) { sender.sendMessage(Component.text("Usage: /dialogapi <open|view|theme|debug|list|reload|pack|perf>", NamedTextColor.GRAY)); return true; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "view" -> {
                if (args.length < 2) {
                    if (sender instanceof Player p) {
                        DialogViewport current = eng.viewport(p);
                        sender.sendMessage(Component.text("[DialogAPI] Current viewport: " + current.id() + " (" + current.safeWidth() + "px). Usage: /dialogapi view <compact|wide>", NamedTextColor.GRAY));
                    } else {
                        sender.sendMessage(Component.text("Usage: /dialogapi view <compact|wide>", NamedTextColor.GRAY));
                    }
                    return true;
                }
                DialogViewport vp = DialogViewport.parseOrNull(args[1]);
                if (vp == null) {
                    sender.sendMessage(Component.text("Usage: /dialogapi view <compact|wide>", NamedTextColor.RED));
                    return true;
                }
                if (!(sender instanceof Player p)) {
                    sender.sendMessage(Component.text("Only players can change their dialog viewport.", NamedTextColor.RED));
                    return true;
                }
                eng.setViewport(p, vp);
                sender.sendMessage(Component.text("Viewport set to " + vp.id() + " (" + vp.safeWidth() + "px).", NamedTextColor.GREEN));
            }
            case "theme" -> {
                if (args.length == 1) {
                    String available = String.join(", ", eng.themes().ids());
                    if (sender instanceof Player p) {
                        ThemePalette current = eng.theme(p);
                        sender.sendMessage(Component.text("[DialogAPI] Current theme: " + current.id() + " (" + current.displayName() + "). Available: " + available, NamedTextColor.GRAY));
                    } else {
                        sender.sendMessage(Component.text("[DialogAPI] Available themes: " + available + ". Usage: /dialogapi theme <id|list|reset> [player]", NamedTextColor.GRAY));
                    }
                    return true;
                }
                String sub = args[1].trim();
                String lowerSub = sub.toLowerCase(Locale.ROOT);
                if ("list".equals(lowerSub)) {
                    List<String> entries = new ArrayList<>();
                    for (ThemePalette palette : eng.themes().all()) entries.add(palette.id() + " (" + palette.displayName() + ")");
                    sender.sendMessage(Component.text("[DialogAPI] Themes (" + entries.size() + "): " + String.join(", ", entries), NamedTextColor.GRAY));
                    return true;
                }
                if ("reset".equals(lowerSub)) {
                    if (args.length >= 3 && !admin(sender)) return true;
                    Player target = resolveDebugTarget(sender, args.length >= 3 ? args[2] : null);
                    if (target == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); return true; }
                    eng.resetTheme(target);
                    sender.sendMessage(Component.text("[DialogAPI] Reset theme to default for " + target.getName() + " (" + eng.theme(target).id() + ").", NamedTextColor.GREEN));
                    return true;
                }
                if (args.length >= 3 && !admin(sender)) return true;
                Player target = resolveDebugTarget(sender, args.length >= 3 ? args[2] : null);
                if (target == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); return true; }
                if (!eng.setTheme(target, sub)) {
                    sender.sendMessage(Component.text("[DialogAPI] Unknown theme '" + sub + "'. Valid themes: " + String.join(", ", eng.themes().ids()), NamedTextColor.RED));
                    return true;
                }
                ThemePalette applied = eng.themes().getOrNull(sub);
                sender.sendMessage(Component.text("[DialogAPI] Theme set to " + (applied != null ? applied.id() + " (" + applied.displayName() + ")" : sub) + " for " + target.getName() + ".", NamedTextColor.GREEN));
                return true;
            }
            case "debug" -> {
                if (!admin(sender)) return true;
                if (args.length == 1) {
                    if (sender instanceof Player p) {
                        boolean enabled = eng.toggleDebugWireframe(p);
                        sender.sendMessage(Component.text("[DialogAPI] Debug wireframe " + (enabled ? "enabled" : "disabled") + ".",
                            enabled ? NamedTextColor.GREEN : NamedTextColor.GRAY));
                    } else {
                        sender.sendMessage(Component.text("Usage: /dialogapi debug [on|off|<menu>] [player]", NamedTextColor.GRAY));
                    }
                    return true;
                }
                String second = args[1].trim();
                String lower = second.toLowerCase(Locale.ROOT);
                if ("on".equals(lower) || "off".equals(lower)) {
                    boolean enabled = "on".equals(lower);
                    Player target = resolveDebugTarget(sender, args.length >= 3 ? args[2] : null);
                    if (target == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); return true; }
                    eng.setDebugWireframe(target, enabled);
                    sender.sendMessage(Component.text("[DialogAPI] Debug wireframe " + (enabled ? "enabled" : "disabled")
                        + " for " + target.getName() + ".", enabled ? NamedTextColor.GREEN : NamedTextColor.GRAY));
                    return true;
                }
                Player target = resolveDebugTarget(sender, args.length >= 3 ? args[2] : null);
                if (target == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); return true; }
                String menuId = second;
                if (eng.menuIds().contains(menuId.toLowerCase(Locale.ROOT)) && !eng.canOpenViaCommand(sender, menuId)) {
                    sender.sendMessage(Component.text("[DialogAPI] You do not have permission to open menu '" + args[1] + "' via command.", NamedTextColor.RED));
                    return true;
                }
                try {
                    eng.openDebug(target, menuId);
                    sender.sendMessage(Component.text("[DialogAPI] Debug wireframe enabled and opened menu '" + args[1] + "' for " + target.getName() + ".", NamedTextColor.GREEN));
                } catch (IllegalArgumentException ex) {
                    sender.sendMessage(Component.text("[DialogAPI] " + ex.getMessage(), NamedTextColor.RED));
                }
            }
            case "open" -> {
                if (args.length < 2) { sender.sendMessage(Component.text("Usage: /dialogapi open <menu> [player]", NamedTextColor.RED)); return true; }
                if (args.length >= 3 && !admin(sender)) return true;
                String menuId = args[1].trim().toLowerCase(Locale.ROOT);
                if (eng.menuIds().contains(menuId) && !eng.canOpenViaCommand(sender, menuId)) {
                    sender.sendMessage(Component.text("[DialogAPI] You do not have permission to open menu '" + args[1] + "' via command.", NamedTextColor.RED));
                    return true;
                }
                Player t = args.length >= 3 ? Bukkit.getPlayerExact(args[2]) : (sender instanceof Player p ? p : null);
                if (t == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); return true; }
                try { eng.open(t, args[1]); } catch (IllegalArgumentException ex) { sender.sendMessage(Component.text("[DialogAPI] " + ex.getMessage(), NamedTextColor.RED)); }
            }
            case "list" -> sender.sendMessage(Component.text("[DialogAPI] ", TextColor.color(0x4CC9F0), TextDecoration.BOLD)
                .append(Component.text("Menus (" + eng.menuIds().size() + "): " + String.join(", ", eng.menuIds()), NamedTextColor.GRAY)));
            case "reload" -> {
                if (!admin(sender)) return true;
                long t0 = System.nanoTime(); eng.reloadAll(); DialogEngine.PackInfo info = eng.packInfo();
                sender.sendMessage(Component.text(String.format(Locale.ROOT, "[DialogAPI] Reloaded %d menus & pack in %.1fms via %s (SHA-1 %s...)",
                    eng.menuIds().size(), (System.nanoTime() - t0) / 1e6, info.hostSummary(), shortSha(info.sha1Hex())), NamedTextColor.GREEN));
            }
            case "pack" -> {
                DialogEngine.PackInfo info = eng.packInfo();
                if (sender instanceof Player p) { eng.sendPack(p); p.sendMessage(Component.text("[DialogAPI] Sent pack via " + info.hostSummary() + " (" + shortSha(info.sha1Hex()) + "...)", TextColor.color(0x4CC9F0))); }
                else sender.sendMessage("Host: " + info.hostSummary() + " | SHA-1: " + info.sha1Hex() + " | Files: " + info.fileCount());
            }
            case "perf" -> {
                if (!admin(sender)) return true;
                DialogEngine.PackInfo info = eng.packInfo(); long h = eng.cacheHits(), m = eng.cacheMisses();
                sender.sendMessage(Component.text("[DialogAPI Perf] ", TextColor.color(0x4CC9F0), TextDecoration.BOLD)
                    .append(Component.text(String.format(Locale.ROOT, "Host: %s | Pack: %d files (%.1f KB) | Cache: %d (%.1f%%: %d/%d) | Menus: %d | Sprites: %d | Active: %d",
                        info.hostSummary(), info.fileCount(), info.zipBytes() / 1024.0, eng.cachedDialogCount(),
                        (h + m) == 0 ? 100.0 : (h * 100.0 / (h + m)), h, m, eng.menuIds().size(), eng.atlas().allSprites().size(), eng.activeSessionCount()), NamedTextColor.GRAY)));
            }
            default -> sender.sendMessage(Component.text("Usage: /dialogapi <open|view|theme|debug|list|reload|pack|perf>", NamedTextColor.GRAY));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        if (args.length == 1) return (s.hasPermission("dialogapi.admin") ? List.of("open", "view", "theme", "debug", "list", "reload", "pack", "perf") : List.of("open", "view", "theme", "list", "pack"))
            .stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (args.length == 2 && "view".equalsIgnoreCase(args[0])) {
            return filterByPrefix(List.of("compact", "wide"), args[1]);
        }
        DialogEngine eng = engineForCommands();
        if (args.length == 2 && "theme".equalsIgnoreCase(args[0])) {
            List<String> options = new ArrayList<>();
            options.add("list");
            options.add("reset");
            if (eng != null) options.addAll(eng.themes().ids());
            return filterByPrefix(options, args[1]);
        }
        if (args.length == 3 && "theme".equalsIgnoreCase(args[0]) && s.hasPermission("dialogapi.admin")) {
            return filterByPrefix(onlinePlayerNames(), args[2]);
        }
        if (args.length == 2 && "debug".equalsIgnoreCase(args[0])) {
            if (!s.hasPermission("dialogapi.admin")) return List.of();
            List<String> options = new ArrayList<>();
            options.add("on");
            options.add("off");
            if (eng != null) options.addAll(eng.menuIds());
            return filterByPrefix(options, args[1]);
        }
        if (args.length == 3 && "debug".equalsIgnoreCase(args[0])) {
            if (!s.hasPermission("dialogapi.admin")) return List.of();
            return filterByPrefix(onlinePlayerNames(), args[2]);
        }
        if (args.length == 2 && "open".equalsIgnoreCase(args[0])) {
            if (eng == null) return List.of();
            return eng.menuIds().stream()
                .filter(x -> x.startsWith(args[1].toLowerCase(Locale.ROOT)))
                .filter(x -> eng.canOpenViaCommand(s, x))
                .toList();
        }
        if (args.length == 3 && "open".equalsIgnoreCase(args[0]) && s.hasPermission("dialogapi.admin")) {
            return filterByPrefix(onlinePlayerNames(), args[2]);
        }
        return List.of();
    }

    private List<String> onlinePlayerNames() {
        List<String> names = new ArrayList<>();
        try {
            Collection<? extends Player> online = onlinePlayersSupplier != null ? onlinePlayersSupplier.get() : null;
            if (online != null) for (Player p : online) if (p != null && p.getName() != null) names.add(p.getName());
        } catch (Throwable ignored) {}
        return names;
    }

    private Player resolveDebugTarget(CommandSender sender, String playerName) {
        if (playerName != null && !playerName.isBlank()) {
            try {
                Player exact = Bukkit.getPlayerExact(playerName);
                if (exact != null) return exact;
            } catch (Throwable ignored) {}
            try {
                Collection<? extends Player> online = onlinePlayersSupplier != null ? onlinePlayersSupplier.get() : null;
                if (online != null) {
                    for (Player p : online) {
                        if (p != null && p.getName() != null && p.getName().equalsIgnoreCase(playerName)) return p;
                    }
                }
            } catch (Throwable ignored) {}
            return null;
        }
        return sender instanceof Player p ? p : null;
    }

    /** Case-insensitive prefix filter used for player-name tab completion. */
    static List<String> filterByPrefix(Collection<String> values, String prefix) {
        if (values == null) return List.of();
        String p = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        List<String> out = new ArrayList<>();
        for (String value : values) {
            if (value != null && value.toLowerCase(Locale.ROOT).startsWith(p)) out.add(value);
        }
        return out;
    }

    private static boolean admin(CommandSender s) { if (s.hasPermission("dialogapi.admin")) return true; s.sendMessage(Component.text("No permission (dialogapi.admin).", NamedTextColor.RED)); return false; }
    private static String shortSha(String s) { return s.length() > 10 ? s.substring(0, 10) : s; }
}
