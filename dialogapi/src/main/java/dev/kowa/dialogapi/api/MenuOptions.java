package dev.kowa.dialogapi.api;

/**
 * Per-menu access-control options. Java-registered menus default to
 * {@code commandOpenable = false} and no permission so they cannot be opened through
 * {@code /dialogapi open <menu>} unless explicitly opted in.
 */
public final class MenuOptions {

    private static final MenuOptions DEFAULTS = new MenuOptions(null, false);

    private final String permission;
    private final boolean commandOpenable;

    private MenuOptions(String permission, boolean commandOpenable) {
        this.permission = permission;
        this.commandOpenable = commandOpenable;
    }

    public static MenuOptions of(String permission, boolean commandOpenable) {
        return new MenuOptions(normalizePermission(permission), commandOpenable);
    }

    /** Default Java-registered menu options: no permission, not command-openable. */
    public static MenuOptions defaults() {
        return DEFAULTS;
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Required permission node for command opening, or {@code null} when unrestricted. */
    public String permission() {
        return permission;
    }

    public boolean commandOpenable() {
        return commandOpenable;
    }

    public boolean isCommandOpenable() {
        return commandOpenable;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) return true;
        if (!(other instanceof MenuOptions that)) return false;
        return commandOpenable == that.commandOpenable && java.util.Objects.equals(permission, that.permission);
    }

    @Override
    public int hashCode() {
        return java.util.Objects.hash(permission, commandOpenable);
    }

    @Override
    public String toString() {
        return "MenuOptions[permission=" + permission + ", commandOpenable=" + commandOpenable + "]";
    }

    public MenuOptions withPermission(String permission) {
        return new MenuOptions(normalizePermission(permission), commandOpenable);
    }

    public MenuOptions withCommandOpenable(boolean commandOpenable) {
        return new MenuOptions(permission, commandOpenable);
    }

    private static String normalizePermission(String raw) {
        if (raw == null) return null;
        String trimmed = raw.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }

    public static final class Builder {
        private String permission;
        private boolean commandOpenable;

        private Builder() {}

        public Builder permission(String permission) {
            this.permission = normalizePermission(permission);
            return this;
        }

        public Builder commandOpenable(boolean commandOpenable) {
            this.commandOpenable = commandOpenable;
            return this;
        }

        /** Alias matching the YAML {@code public:} option. */
        public Builder publicMenu(boolean commandOpenable) {
            return commandOpenable(commandOpenable);
        }

        public MenuOptions build() {
            return new MenuOptions(permission, commandOpenable);
        }
    }
}
