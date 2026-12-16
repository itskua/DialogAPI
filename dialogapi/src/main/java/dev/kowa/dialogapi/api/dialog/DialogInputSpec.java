package dev.kowa.dialogapi.api.dialog;

import net.kyori.adventure.text.Component;

import java.util.List;
import java.util.regex.Pattern;

/** Declarative specification of a dialog input control. */
public sealed interface DialogInputSpec
    permits DialogInputSpec.TextInput,
            DialogInputSpec.NumberRangeInput,
            DialogInputSpec.BooleanInput,
            DialogInputSpec.SingleOptionInput {

    Pattern KEY_PATTERN = Pattern.compile("^[A-Za-z0-9_]+$");

    String key();

    Component label();

    /**
     * Validates an input key and returns it unchanged.
     *
     * @throws IllegalArgumentException when the key is null, blank, not matching {@code ^[A-Za-z0-9_]+$},
     *                                  or reserved as {@code action}
     */
    static String validateKey(String key) {
        if (key == null || key.isBlank()) {
            throw new IllegalArgumentException("Input key must not be null or blank");
        }
        if (!KEY_PATTERN.matcher(key).matches()) {
            throw new IllegalArgumentException("Input key must match ^[A-Za-z0-9_]+$: " + key);
        }
        if ("action".equals(key)) {
            throw new IllegalArgumentException("Input key 'action' is reserved");
        }
        return key;
    }

    /** Single-line or multiline text input. */
    record TextInput(
        String key,
        Component label,
        int width,
        String initial,
        int maxLength,
        boolean labelVisible,
        Integer multilineMaxLines,
        Integer multilineHeight
    ) implements DialogInputSpec {

        public TextInput {
            validateKey(key);
            label = label == null ? Component.empty() : label;
            if (width < 1 || width > 1024) {
                throw new IllegalArgumentException("TextInput width must be in [1,1024]: " + width);
            }
            initial = initial == null ? "" : initial;
            if (maxLength < 1) {
                throw new IllegalArgumentException("TextInput maxLength must be >= 1: " + maxLength);
            }
            if (multilineMaxLines != null && multilineMaxLines < 1) {
                throw new IllegalArgumentException("TextInput multilineMaxLines must be >= 1: " + multilineMaxLines);
            }
            if (multilineHeight != null && (multilineHeight < 1 || multilineHeight > 512)) {
                throw new IllegalArgumentException("TextInput multilineHeight must be in [1,512]: " + multilineHeight);
            }
        }

        public static TextInput of(String key, Component label) {
            return new TextInput(key, label, 200, "", 32, true, null, null);
        }

        public static Builder builder(String key, Component label) {
            return new Builder(key, label);
        }

        public static final class Builder {
            private final String key;
            private final Component label;
            private int width = 200;
            private String initial = "";
            private int maxLength = 32;
            private boolean labelVisible = true;
            private Integer multilineMaxLines = null;
            private Integer multilineHeight = null;

            private Builder(String key, Component label) {
                this.key = key;
                this.label = label;
            }

            public Builder width(int width) {
                this.width = width;
                return this;
            }

            public Builder initial(String initial) {
                this.initial = initial;
                return this;
            }

            public Builder maxLength(int maxLength) {
                this.maxLength = maxLength;
                return this;
            }

            public Builder labelVisible(boolean labelVisible) {
                this.labelVisible = labelVisible;
                return this;
            }

            public Builder multilineMaxLines(Integer multilineMaxLines) {
                this.multilineMaxLines = multilineMaxLines;
                return this;
            }

            public Builder multilineHeight(Integer multilineHeight) {
                this.multilineHeight = multilineHeight;
                return this;
            }

            public TextInput build() {
                return new TextInput(key, label, width, initial, maxLength, labelVisible, multilineMaxLines, multilineHeight);
            }
        }
    }

    /** Numeric slider input. */
    record NumberRangeInput(
        String key,
        Component label,
        int width,
        float start,
        float end,
        Float step,
        Float initial,
        String labelFormat
    ) implements DialogInputSpec {

        public NumberRangeInput {
            validateKey(key);
            label = label == null ? Component.empty() : label;
            if (width < 1 || width > 1024) {
                throw new IllegalArgumentException("NumberRangeInput width must be in [1,1024]: " + width);
            }
            if (!Float.isFinite(start)) {
                throw new IllegalArgumentException("NumberRangeInput start must be finite: " + start);
            }
            if (!Float.isFinite(end)) {
                throw new IllegalArgumentException("NumberRangeInput end must be finite: " + end);
            }
            if (start > end) {
                throw new IllegalArgumentException("NumberRangeInput start must be <= end: " + start + " > " + end);
            }
            if (step != null && (!Float.isFinite(step) || step <= 0f)) {
                throw new IllegalArgumentException("NumberRangeInput step must be finite and > 0: " + step);
            }
            if (initial != null && (!Float.isFinite(initial) || initial < start || initial > end)) {
                throw new IllegalArgumentException("NumberRangeInput initial must be within [start,end]: " + initial);
            }
            labelFormat = (labelFormat == null || labelFormat.isBlank()) ? "options.generic_value" : labelFormat;
        }

        public static NumberRangeInput of(String key, Component label, float start, float end) {
            return new NumberRangeInput(key, label, 200, start, end, null, null, "options.generic_value");
        }

        public static Builder builder(String key, Component label, float start, float end) {
            return new Builder(key, label, start, end);
        }

        public static final class Builder {
            private final String key;
            private final Component label;
            private int width = 200;
            private float start;
            private float end;
            private Float step = null;
            private Float initial = null;
            private String labelFormat = "options.generic_value";

            private Builder(String key, Component label, float start, float end) {
                this.key = key;
                this.label = label;
                this.start = start;
                this.end = end;
            }

            public Builder width(int width) {
                this.width = width;
                return this;
            }

            public Builder start(float start) {
                this.start = start;
                return this;
            }

            public Builder end(float end) {
                this.end = end;
                return this;
            }

            public Builder step(Float step) {
                this.step = step;
                return this;
            }

            public Builder initial(Float initial) {
                this.initial = initial;
                return this;
            }

            public Builder labelFormat(String labelFormat) {
                this.labelFormat = labelFormat;
                return this;
            }

            public NumberRangeInput build() {
                return new NumberRangeInput(key, label, width, start, end, step, initial, labelFormat);
            }
        }
    }

    /** Boolean toggle input. */
    record BooleanInput(
        String key,
        Component label,
        boolean initial,
        String onTrue,
        String onFalse
    ) implements DialogInputSpec {

        public BooleanInput {
            validateKey(key);
            label = label == null ? Component.empty() : label;
            onTrue = onTrue == null ? "true" : onTrue;
            onFalse = onFalse == null ? "false" : onFalse;
        }

        public static BooleanInput of(String key, Component label, boolean initial) {
            return new BooleanInput(key, label, initial, "true", "false");
        }

        public static Builder builder(String key, Component label) {
            return new Builder(key, label);
        }

        public static final class Builder {
            private final String key;
            private final Component label;
            private boolean initial = false;
            private String onTrue = "true";
            private String onFalse = "false";

            private Builder(String key, Component label) {
                this.key = key;
                this.label = label;
            }

            public Builder initial(boolean initial) {
                this.initial = initial;
                return this;
            }

            public Builder onTrue(String onTrue) {
                this.onTrue = onTrue;
                return this;
            }

            public Builder onFalse(String onFalse) {
                this.onFalse = onFalse;
                return this;
            }

            public BooleanInput build() {
                return new BooleanInput(key, label, initial, onTrue, onFalse);
            }
        }
    }

    /** Single-select option list input. */
    record SingleOptionInput(
        String key,
        Component label,
        int width,
        boolean labelVisible,
        List<OptionEntry> entries
    ) implements DialogInputSpec {

        public record OptionEntry(String id, Component display, boolean initial) {
            public OptionEntry {
                if (id == null || id.isBlank()) {
                    throw new IllegalArgumentException("OptionEntry id must not be null or blank");
                }
                display = display == null ? Component.text(id) : display;
            }
        }

        public SingleOptionInput {
            validateKey(key);
            label = label == null ? Component.empty() : label;
            if (width < 1 || width > 1024) {
                throw new IllegalArgumentException("SingleOptionInput width must be in [1,1024]: " + width);
            }
            if (entries == null || entries.isEmpty()) {
                throw new IllegalArgumentException("SingleOptionInput entries must not be null or empty");
            }
            int initialCount = 0;
            for (OptionEntry entry : entries) {
                if (entry == null) {
                    throw new IllegalArgumentException("SingleOptionInput entries must not contain null");
                }
                if (entry.initial()) initialCount++;
            }
            if (initialCount > 1) {
                throw new IllegalArgumentException("SingleOptionInput may have at most one initial entry: " + initialCount);
            }
            entries = List.copyOf(entries);
        }

        public static SingleOptionInput of(String key, Component label, List<OptionEntry> entries) {
            return new SingleOptionInput(key, label, 200, true, entries);
        }

        public static Builder builder(String key, Component label, List<OptionEntry> entries) {
            return new Builder(key, label, entries);
        }

        public static final class Builder {
            private final String key;
            private final Component label;
            private int width = 200;
            private boolean labelVisible = true;
            private List<OptionEntry> entries;

            private Builder(String key, Component label, List<OptionEntry> entries) {
                this.key = key;
                this.label = label;
                this.entries = entries;
            }

            public Builder width(int width) {
                this.width = width;
                return this;
            }

            public Builder labelVisible(boolean labelVisible) {
                this.labelVisible = labelVisible;
                return this;
            }

            public Builder entries(List<OptionEntry> entries) {
                this.entries = entries;
                return this;
            }

            public SingleOptionInput build() {
                return new SingleOptionInput(key, label, width, labelVisible, entries);
            }
        }
    }
}
