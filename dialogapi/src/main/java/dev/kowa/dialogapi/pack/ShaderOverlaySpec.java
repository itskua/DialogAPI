package dev.kowa.dialogapi.pack;

import java.util.Objects;

/**
 * Describes one versioned resource-pack overlay partition and the classpath resource prefix
 * holding its shader sources (for example {@code "oath_v75"} + {@code "shaders/v75/"}).
 */
public record ShaderOverlaySpec(String directory, int minFormat, int maxFormat, String resourcePrefix) {

    public ShaderOverlaySpec {
        if (directory == null || directory.isBlank()) {
            throw new IllegalArgumentException("Overlay directory must be non-blank");
        }
        if (directory.indexOf('/') >= 0 || directory.indexOf('\\') >= 0 || directory.indexOf('\0') >= 0
            || directory.contains("..") || directory.startsWith(".")) {
            throw new IllegalArgumentException("Invalid overlay directory: " + directory);
        }
        if (resourcePrefix == null || resourcePrefix.isBlank()) {
            throw new IllegalArgumentException("Overlay resourcePrefix must be non-blank");
        }
        if (resourcePrefix.startsWith("/") || resourcePrefix.indexOf('\\') >= 0 || resourcePrefix.indexOf('\0') >= 0
            || resourcePrefix.contains("..")) {
            throw new IllegalArgumentException("Invalid overlay resourcePrefix: " + resourcePrefix);
        }
        if (minFormat < 1) {
            throw new IllegalArgumentException("Overlay minFormat must be >= 1: " + minFormat);
        }
        if (minFormat > maxFormat) {
            throw new IllegalArgumentException("Overlay minFormat " + minFormat + " > maxFormat " + maxFormat);
        }
    }

    /** Returns {@code true} when {@code packFormat} belongs to this overlay partition. */
    public boolean matches(int packFormat) {
        return packFormat >= minFormat && packFormat <= maxFormat;
    }

    /** Resolves a shader path relative to this overlay's classpath resource prefix. */
    public String resourcePath(String relativePath) {
        String rel = Objects.requireNonNull(relativePath, "relativePath");
        String prefix = resourcePrefix.endsWith("/") ? resourcePrefix : resourcePrefix + "/";
        return prefix + rel;
    }
}
