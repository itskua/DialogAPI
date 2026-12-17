package dev.kowa.dialogapi.pack;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Objects;

/**
 * Ordered registry of versioned shader overlay specifications. A fresh instance is pre-populated
 * with DialogAPI's built-in 1.21.11/26.4 partitions ({@code oath_v75} and {@code oath_v97}).
 */
public final class ShaderOverlayRegistry {

    public static final ShaderOverlaySpec OVERLAY_V75 = new ShaderOverlaySpec(
        "oath_v75", 75, 96, "shaders/v75/");
    public static final ShaderOverlaySpec OVERLAY_V97 = new ShaderOverlaySpec(
        "oath_v97", 97, 104, "shaders/v97/");

    /** Immutable ordered snapshot of the built-in overlay specs. */
    public static final List<ShaderOverlaySpec> BUILT_INS = List.of(OVERLAY_V75, OVERLAY_V97);

    private final List<ShaderOverlaySpec> specs = new ArrayList<>(BUILT_INS);

    public ShaderOverlayRegistry() {}

    public ShaderOverlayRegistry(Collection<ShaderOverlaySpec> initialSpecs) {
        specs.clear();
        if (initialSpecs != null) {
            for (ShaderOverlaySpec spec : initialSpecs) register(spec);
        }
    }

    /** Returns a new mutable registry pre-populated with the built-in overlay specs. */
    public static ShaderOverlayRegistry defaults() {
        return new ShaderOverlayRegistry();
    }

    /** Returns the immutable built-in overlay specs in canonical order. */
    public static List<ShaderOverlaySpec> builtIns() {
        return BUILT_INS;
    }

    /** Returns an immutable ordered snapshot of the currently registered specs. */
    public synchronized List<ShaderOverlaySpec> specs() {
        return List.copyOf(specs);
    }

    /** Registers a spec, replacing an existing spec with the same directory in place. */
    public synchronized ShaderOverlayRegistry register(ShaderOverlaySpec spec) {
        Objects.requireNonNull(spec, "spec");
        for (int i = 0; i < specs.size(); i++) {
            if (specs.get(i).directory().equals(spec.directory())) {
                specs.set(i, spec);
                return this;
            }
        }
        specs.add(spec);
        return this;
    }

    /** Removes the spec with the given overlay directory. */
    public synchronized boolean unregister(String directory) {
        if (directory == null) return false;
        return specs.removeIf(spec -> spec.directory().equals(directory));
    }

    /** Removes every spec from this registry. */
    public synchronized void clear() {
        specs.clear();
    }

    /** Finds the first ordered spec whose format range covers {@code packFormat}. */
    public synchronized ShaderOverlaySpec findForFormat(int packFormat) {
        for (ShaderOverlaySpec spec : specs) {
            if (spec.matches(packFormat)) return spec;
        }
        return null;
    }
}
