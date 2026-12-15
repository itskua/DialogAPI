package dev.kowa.dialogapi.pack.host;

import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import java.nio.file.Path;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Supplier;

/** Pluggable resource-pack hosting strategy ({@code auto}, {@code nexo}, {@code embedded}, {@code external}, {@code none}). */
public interface PackHost {

    String id();
    String statusSummary();
    default boolean sendsOnJoinExternally() { return false; }
    default boolean defaultAssumedLoaded() { return false; }
    default void start(ResourcePackBuilder.BuiltPack bp, Path zip) {}
    default void onPackRebuilt(ResourcePackBuilder.BuiltPack bp, Path zip) { start(bp, zip); }
    default void stop() {}
    default void sendToPlayer(Player player) {}
    default boolean matchesPackUuid(UUID packId) { return true; }

    static String resolveId(String configuredMode) {
        String mode = configuredMode == null ? "auto" : configuredMode.trim().toLowerCase(Locale.ROOT);
        boolean hasNexo = Bukkit.getServer() != null && Bukkit.getPluginManager().isPluginEnabled("Nexo");
        return switch (mode) {
            case "embedded", "external", "none" -> mode;
            default -> hasNexo ? "nexo" : "embedded";
        };
    }

    static PackHost resolve(Plugin plugin, String configuredMode, Supplier<Path> ensurePackBuilt) {
        String mode = configuredMode == null ? "auto" : configuredMode.trim().toLowerCase(Locale.ROOT);
        String id = resolveId(mode);
        if (plugin != null && "nexo".equals(id) && "auto".equals(mode)) {
            plugin.getLogger().info("Detected Nexo! Using Nexo as DialogAPI's pack host (embedded HTTP disabled).");
        } else if (plugin != null && "nexo".equals(mode) && !"nexo".equals(id)) {
            plugin.getLogger().warning("pack.hosting='nexo' but Nexo is absent; falling back to embedded HTTP.");
        }
        return switch (id) {
            case "nexo" -> new NexoPackHost(plugin, ensurePackBuilt);
            case "external" -> new HttpPackHost(plugin, false);
            case "none" -> DisabledPackHost.INSTANCE;
            default -> new HttpPackHost(plugin, true);
        };
    }

    enum DisabledPackHost implements PackHost {
        INSTANCE;
        @Override public String id() { return "none"; }
        @Override public boolean sendsOnJoinExternally() { return true; }
        @Override public boolean defaultAssumedLoaded() { return true; }
        @Override public boolean matchesPackUuid(UUID packId) { return false; }
        @Override public String statusSummary() { return "Manual (pack.hosting=none)"; }
    }
}
