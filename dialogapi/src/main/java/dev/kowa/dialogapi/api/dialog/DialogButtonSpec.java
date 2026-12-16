package dev.kowa.dialogapi.api.dialog;

import net.kyori.adventure.text.Component;

/** Declarative specification of a dialog submission/action button. */
public record DialogButtonSpec(Component label, Component tooltip, int width, String actionId) {

    public DialogButtonSpec {
        if (label == null) {
            throw new IllegalArgumentException("DialogButtonSpec label must not be null");
        }
        if (width < 1 || width > 1024) {
            throw new IllegalArgumentException("DialogButtonSpec width must be in [1,1024]: " + width);
        }
        if (actionId == null || actionId.isBlank()) {
            throw new IllegalArgumentException("DialogButtonSpec actionId must not be null or blank");
        }
    }

    public static DialogButtonSpec of(Component label, String actionId) {
        return new DialogButtonSpec(label, null, 150, actionId);
    }

    public static DialogButtonSpec of(String label, String actionId) {
        if (label == null) {
            throw new IllegalArgumentException("DialogButtonSpec label must not be null");
        }
        return new DialogButtonSpec(Component.text(label), null, 150, actionId);
    }

    public static Builder builder(Component label, String actionId) {
        return new Builder(label, actionId);
    }

    public static final class Builder {
        private Component label;
        private Component tooltip = null;
        private int width = 150;
        private String actionId;

        private Builder(Component label, String actionId) {
            this.label = label;
            this.actionId = actionId;
        }

        public Builder label(Component label) {
            this.label = label;
            return this;
        }

        public Builder tooltip(Component tooltip) {
            this.tooltip = tooltip;
            return this;
        }

        public Builder width(int width) {
            this.width = width;
            return this;
        }

        public Builder actionId(String actionId) {
            this.actionId = actionId;
            return this;
        }

        public DialogButtonSpec build() {
            return new DialogButtonSpec(label, tooltip, width, actionId);
        }
    }
}
