package dev.kowa.dialogapi.api.dialog;

import net.kyori.adventure.text.Component;
import org.bukkit.inventory.ItemStack;

/** Declarative specification of an item body displayed inside a dialog. */
public record ItemBodySpec(
    ItemStack item,
    Component description,
    int descriptionWidth,
    boolean showDecorations,
    boolean showTooltip,
    int width,
    int height
) {

    public ItemBodySpec {
        if (item == null) {
            throw new IllegalArgumentException("ItemBodySpec item must not be null");
        }
        if (descriptionWidth < 1 || descriptionWidth > 1024) {
            throw new IllegalArgumentException("ItemBodySpec descriptionWidth must be in [1,1024]: " + descriptionWidth);
        }
        if (width < 1 || width > 256) {
            throw new IllegalArgumentException("ItemBodySpec width must be in [1,256]: " + width);
        }
        if (height < 1 || height > 256) {
            throw new IllegalArgumentException("ItemBodySpec height must be in [1,256]: " + height);
        }
    }

    public static ItemBodySpec of(ItemStack item) {
        return new ItemBodySpec(item, null, 200, true, true, 16, 16);
    }

    public static Builder builder(ItemStack item) {
        return new Builder(item);
    }

    public static final class Builder {
        private final ItemStack item;
        private Component description = null;
        private int descriptionWidth = 200;
        private boolean showDecorations = true;
        private boolean showTooltip = true;
        private int width = 16;
        private int height = 16;

        private Builder(ItemStack item) {
            this.item = item;
        }

        public Builder description(Component description) {
            this.description = description;
            return this;
        }

        public Builder descriptionWidth(int descriptionWidth) {
            this.descriptionWidth = descriptionWidth;
            return this;
        }

        public Builder showDecorations(boolean showDecorations) {
            this.showDecorations = showDecorations;
            return this;
        }

        public Builder showTooltip(boolean showTooltip) {
            this.showTooltip = showTooltip;
            return this;
        }

        public Builder width(int width) {
            this.width = width;
            return this;
        }

        public Builder height(int height) {
            this.height = height;
            return this;
        }

        public ItemBodySpec build() {
            return new ItemBodySpec(item, description, descriptionWidth, showDecorations, showTooltip, width, height);
        }
    }
}
