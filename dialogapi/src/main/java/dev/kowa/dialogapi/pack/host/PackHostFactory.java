package dev.kowa.dialogapi.pack.host;

import org.bukkit.plugin.Plugin;

import java.nio.file.Path;
import java.util.function.Supplier;

/** Factory for a pluggable {@link PackHost}, registered on {@code DialogEngine} by normalized host id. */
@FunctionalInterface
public interface PackHostFactory {

    /**
     * Creates a pack host instance.
     *
     * @param plugin the DialogAPI plugin instance (may be {@code null} in standalone tests)
     * @param ensurePackBuilt lazily builds and stages the resource pack when invoked
     */
    PackHost create(Plugin plugin, Supplier<Path> ensurePackBuilt);
}
