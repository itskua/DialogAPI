package dev.kowa.dialogapi;

import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.DialogPackStatusEvent;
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
        DialogResponseView view = e.getDialogResponseView();
        String act = view != null ? view.getText("action") : null;
        if (act == null || act.isEmpty()) { BinaryTagHolder tag = e.getTag(); act = tag != null ? PixelCanvas.decodeSnbtAction(tag.string()) : null; }
        if (act == null || act.isEmpty()) return;
        Player p = conn.getPlayer(); String finalAct = act;
        if (Bukkit.isPrimaryThread()) engine.handleClickAction(p, finalAct); else Bukkit.getScheduler().runTask(this, () -> engine.handleClickAction(p, finalAct));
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
        if (args.length == 0) { sender.sendMessage(Component.text("Usage: /dialogapi <open|list|reload|pack|perf>", NamedTextColor.GRAY)); return true; }
        switch (args[0].toLowerCase(Locale.ROOT)) {
            case "open" -> {
                if (args.length < 2) { sender.sendMessage(Component.text("Usage: /dialogapi open <menu> [player]", NamedTextColor.RED)); return true; }
                if (args.length >= 3 && !admin(sender)) return true;
                Player t = args.length >= 3 ? Bukkit.getPlayerExact(args[2]) : (sender instanceof Player p ? p : null);
                if (t == null) { sender.sendMessage(Component.text("Player not found.", NamedTextColor.RED)); return true; }
                try { engine.open(t, args[1]); } catch (IllegalArgumentException ex) { sender.sendMessage(Component.text("[DialogAPI] " + ex.getMessage(), NamedTextColor.RED)); }
            }
            case "list" -> sender.sendMessage(Component.text("[DialogAPI] ", TextColor.color(0x4CC9F0), TextDecoration.BOLD)
                .append(Component.text("Menus (" + engine.menuIds().size() + "): " + String.join(", ", engine.menuIds()), NamedTextColor.GRAY)));
            case "reload" -> {
                if (!admin(sender)) return true;
                long t0 = System.nanoTime(); engine.reloadAll(); DialogEngine.PackInfo info = engine.packInfo();
                sender.sendMessage(Component.text(String.format(Locale.ROOT, "[DialogAPI] Reloaded %d menus & pack in %.1fms via %s (SHA-1 %s...)",
                    engine.menuIds().size(), (System.nanoTime() - t0) / 1e6, info.hostSummary(), shortSha(info.sha1Hex())), NamedTextColor.GREEN));
            }
            case "pack" -> {
                DialogEngine.PackInfo info = engine.packInfo();
                if (sender instanceof Player p) { engine.sendPack(p); p.sendMessage(Component.text("[DialogAPI] Sent pack via " + info.hostSummary() + " (" + shortSha(info.sha1Hex()) + "...)", TextColor.color(0x4CC9F0))); }
                else sender.sendMessage("Host: " + info.hostSummary() + " | SHA-1: " + info.sha1Hex() + " | Files: " + info.fileCount());
            }
            case "perf" -> {
                if (!admin(sender)) return true;
                DialogEngine.PackInfo info = engine.packInfo(); long h = engine.cacheHits(), m = engine.cacheMisses();
                sender.sendMessage(Component.text("[DialogAPI Perf] ", TextColor.color(0x4CC9F0), TextDecoration.BOLD)
                    .append(Component.text(String.format(Locale.ROOT, "Host: %s | Pack: %d files (%.1f KB) | Cache: %d (%.1f%%: %d/%d) | Menus: %d | Sprites: %d | Active: %d",
                        info.hostSummary(), info.fileCount(), info.zipBytes() / 1024.0, engine.cachedDialogCount(),
                        (h + m) == 0 ? 100.0 : (h * 100.0 / (h + m)), h, m, engine.menuIds().size(), engine.atlas().allSprites().size(), engine.activeSessionCount()), NamedTextColor.GRAY)));
            }
            default -> sender.sendMessage(Component.text("Usage: /dialogapi <open|list|reload|pack|perf>", NamedTextColor.GRAY));
        }
        return true;
    }

    @Override
    public List<String> onTabComplete(CommandSender s, Command c, String a, String[] args) {
        if (args.length == 1) return (s.hasPermission("dialogapi.admin") ? List.of("open", "list", "reload", "pack", "perf") : List.of("open", "list", "pack"))
            .stream().filter(x -> x.startsWith(args[0].toLowerCase(Locale.ROOT))).toList();
        if (args.length == 2 && "open".equalsIgnoreCase(args[0])) return engine.menuIds().stream().filter(x -> x.startsWith(args[1].toLowerCase(Locale.ROOT))).toList();
        if (args.length == 3 && "open".equalsIgnoreCase(args[0]) && s.hasPermission("dialogapi.admin")) return Bukkit.getOnlinePlayers().stream().map(Player::getName).toList();
        return List.of();
    }

    private static boolean admin(CommandSender s) { if (s.hasPermission("dialogapi.admin")) return true; s.sendMessage(Component.text("No permission (dialogapi.admin).", NamedTextColor.RED)); return false; }
    private static String shortSha(String s) { return s.length() > 10 ? s.substring(0, 10) : s; }
}
