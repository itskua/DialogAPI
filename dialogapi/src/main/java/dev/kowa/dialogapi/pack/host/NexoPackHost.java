package dev.kowa.dialogapi.pack.host;

import com.nexomc.nexo.NexoPlugin;
import com.nexomc.nexo.api.NexoPack;
import com.nexomc.nexo.api.events.resourcepack.*;
import com.nexomc.nexo.pack.PackGenerator;
import com.nexomc.nexo.pack.server.NexoPackServer;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.resource.ResourcePackInfo;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.event.*;
import org.bukkit.plugin.Plugin;
import team.unnamed.creative.ResourcePack;
import team.unnamed.creative.base.Writable;
import team.unnamed.creative.lang.Language;
import team.unnamed.creative.metadata.*;
import team.unnamed.creative.metadata.overlays.*;
import team.unnamed.creative.metadata.pack.*;
import team.unnamed.creative.resources.MergeStrategy;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.*;

/** Automatic Nexo 1.30+ pack hook preserving Nexo metadata, {@code pack.png}, languages, and deduplicated overlays. */
public final class NexoPackHost implements PackHost, Listener {

    private final Plugin plugin;
    private final Supplier<Path> ensurePackBuilt;
    private volatile ResourcePackBuilder.BuiltPack builtPack;
    private volatile Path stagedZipPath;
    private volatile String lastNexoHash;
    private final AtomicBoolean registered = new AtomicBoolean(false), merged = new AtomicBoolean(false);

    public NexoPackHost(Plugin plugin, Supplier<Path> ensurePackBuilt) { this.plugin = plugin; this.ensurePackBuilt = ensurePackBuilt; }

    @Override public String id() { return "nexo"; }
    @Override public boolean sendsOnJoinExternally() { return true; }
    @Override public boolean defaultAssumedLoaded() { return true; }
    public boolean isRegistered() { return registered.get(); }
    @Override public void stop() { if (registered.compareAndSet(true, false)) HandlerList.unregisterAll(this); }
    @Override public void sendToPlayer(Player p) { try { NexoPack.sendPack(p); } catch (Throwable ex) { warn("[Nexo] sendPack failed: " + ex.getMessage()); } }

    @Override
    public void start(ResourcePackBuilder.BuiltPack pack, Path zip) {
        builtPack = pack; stagedZipPath = zip;
        if (plugin != null && Bukkit.getServer() != null && registered.compareAndSet(false, true)) Bukkit.getPluginManager().registerEvents(this, plugin);
        triggerRegenerate(false);
    }

    @Override
    public void onPackRebuilt(ResourcePackBuilder.BuiltPack pack, Path zip) {
        builtPack = pack; stagedZipPath = zip; merged.set(false); triggerRegenerate(true);
    }

    private void triggerRegenerate(boolean force) {
        try { PackGenerator gen = NexoPlugin.instance().packGeneratorOrNull(); if (gen != null && (force || (gen.builtPack() != null && !merged.get()))) gen.regeneratePack(); }
        catch (Throwable ex) { warn("[Nexo] PackGenerator failed: " + ex.getMessage()); }
    }

    @Override
    public boolean matchesPackUuid(UUID packId) {
        if (packId == null) return true;
        try { NexoPackServer s = NexoPlugin.instance().packServer(); ResourcePackInfo info = s != null ? s.packInfo() : null; if (info != null && info.id() != null) return info.id().equals(packId); }
        catch (Throwable ignored) {}
        return true;
    }

    @Override
    public String statusSummary() {
        String state = merged.get() ? "merged" : "pending merge";
        return (lastNexoHash != null && lastNexoHash.length() >= 8) ? "Nexo (" + state + ", hash " + lastNexoHash.substring(0, 8) + ")" : "Nexo (" + state + ")";
    }

    @EventHandler(priority = EventPriority.HIGH)
    public void onNexoPostPackGenerate(NexoPostPackGenerateEvent event) {
        Path zip = stagedZipPath;
        if (zip == null || !Files.isRegularFile(zip)) {
            ResourcePackBuilder.BuiltPack bp = builtPack;
            if (bp != null && zip != null) { try { Files.createDirectories(zip.getParent()); Files.write(zip, bp.zipBytes()); } catch (Exception ignored) {} }
            else if (ensurePackBuilt != null && Bukkit.getServer() != null && Bukkit.isPrimaryThread()) zip = stagedZipPath = ensurePackBuilt.get();
        }
        if (zip == null || !Files.isRegularFile(zip)) return;
        Path finalZip = zip;
        boolean ok = mergePreservingMetadata(event.getResourcePack(), null, () -> event.addResourcePack(finalZip.toFile()));
        merged.set(ok);
        if (ok && plugin != null) plugin.getLogger().info("[Nexo] Merged unified DialogAPI pack ("
            + (builtPack != null ? builtPack.fileCount() + " files, SHA-1 " + builtPack.sha1Hex().substring(0, 10) : finalZip.getFileName()) + ").");
    }

    public static void mergeInto(ResourcePack target, ResourcePack incoming, MergeStrategy strategy) {
        mergePreservingMetadata(target, incoming.overlaysMeta(), () -> { target.merge(incoming, strategy); return true; });
    }

    public static boolean mergePreservingMetadata(ResourcePack target, OverlaysMeta incomingOv, BooleanSupplier mergeOp) {
        Metadata prevMeta = target.metadata(); Writable prevIcon = target.icon();
        Map<Key, Map<String, String>> prevLangs = new LinkedHashMap<>();
        for (Language l : target.languages()) prevLangs.put(l.key(), new LinkedHashMap<>(l.translations()));
        if (!mergeOp.getAsBoolean()) return false;
        if (prevIcon != null) target.icon(prevIcon);
        Map<Class<? extends MetadataPart>, MetadataPart> parts = new LinkedHashMap<>();
        Map<String, OverlayEntry> overlays = new LinkedHashMap<>();
        for (int pass = 0; pass < 2; pass++) {
            Metadata m = pass == 0 ? prevMeta : target.metadata();
            if (m != null) for (MetadataPart p : m.parts()) {
                if (p instanceof OverlaysMeta om) om.entries().forEach(e -> overlays.putIfAbsent(e.directory(), e));
                else if (pass == 0) parts.put(p.type(), p); else parts.putIfAbsent(p.type(), p);
            }
        }
        if (incomingOv != null) incomingOv.entries().forEach(e -> overlays.putIfAbsent(e.directory(), e));
        addOverlayIfPresent(target, overlays, ResourcePackBuilder.OVERLAY_V75, ResourcePackBuilder.MIN_PACK_FORMAT, ResourcePackBuilder.MAX_V75_FORMAT);
        addOverlayIfPresent(target, overlays, ResourcePackBuilder.OVERLAY_V97, ResourcePackBuilder.MIN_V97_FORMAT, ResourcePackBuilder.MAX_PACK_FORMAT);
        if (!overlays.isEmpty()) parts.put(OverlaysMeta.class, OverlaysMeta.of(new ArrayList<>(overlays.values())));
        if (!parts.isEmpty()) target.metadata(Metadata.metadata().parts(parts.values()).build());
        prevLangs.forEach((k, base) -> { Language cur = target.language(k); if (cur != null) cur.translations().forEach(base::putIfAbsent); target.language(Language.language(k, base)); });
        return true;
    }

    private static void addOverlayIfPresent(ResourcePack target, Map<String, OverlayEntry> ov, String dir, int min, int max) {
        if (target.overlay(dir) != null) ov.putIfAbsent(dir, OverlayEntry.of(PackFormat.format(FormatVersion.of(min), FormatVersion.of(max)), dir));
    }

    private void warn(String msg) { if (plugin != null) plugin.getLogger().warning(msg); }
    @EventHandler public void onNexoPackFinished(NexoPackFinishedEvent e) { lastNexoHash = e.getHash(); }
    @EventHandler public void onNexoPackUpload(NexoPackUploadEvent e) { lastNexoHash = e.getHash(); }
}
