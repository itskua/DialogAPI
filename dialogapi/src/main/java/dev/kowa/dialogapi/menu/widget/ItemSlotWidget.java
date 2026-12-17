package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.key.Key;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * RPG-styled item slot/card widget ({@code type: item_slot} and {@code type: item_grid}).
 * Compact squares ({@code width < 72}) render a centered item sprite with stack/badge overlays;
 * wider cards render a full item card with name, rarity/lore subtitle, badge, and stack count.
 */
public final class ItemSlotWidget implements Widget {

    private final int x;
    private final int y;
    private final int width;
    private final int height;
    private final Material material;
    private final YamlMenu.Val amount;
    private final YamlMenu.Val name;
    private final List<YamlMenu.Val> lore;
    private final String rarity;
    private final YamlMenu.Val badge;
    private final Key atlasKey;
    private final Key spriteKey;
    private final YamlMenu.Val action;
    private final YamlMenu.Condition when;

    private ItemSlotWidget(int x, int y, int width, int height, Material material, YamlMenu.Val amount,
                           YamlMenu.Val name, List<YamlMenu.Val> lore, String rarity, YamlMenu.Val badge,
                           Key atlasKey, Key spriteKey, YamlMenu.Val action, YamlMenu.Condition when) {
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.material = material;
        this.amount = amount;
        this.name = name;
        this.lore = lore == null ? List.of() : List.copyOf(lore);
        this.rarity = rarity;
        this.badge = badge;
        this.atlasKey = atlasKey;
        this.spriteKey = spriteKey;
        this.action = action;
        this.when = when;
    }

    public static ItemSlotWidget parseSlot(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("item_slot widget requires a mapping");
        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(24, WidgetSupport.num(m, "width", 36));
        int height = Math.max(24, WidgetSupport.num(m, "height", 36));

        Material material = WidgetSupport.parseMaterial(WidgetSupport.str(m, "material", null));
        YamlMenu.Val amount = WidgetSupport.valInt(WidgetSupport.str(m, "amount", "1"), 1);
        String prettyName = prettifyMaterial(material);
        YamlMenu.Val name = m.get("name") == null
            ? WidgetSupport.valStr(prettyName)
            : WidgetSupport.valStr(String.valueOf(m.get("name")));

        List<YamlMenu.Val> lore = List.of();
        Object loreRaw = m.get("lore");
        if (loreRaw != null) {
            List<YamlMenu.Val> lines = new ArrayList<>();
            if (loreRaw instanceof List<?> loreList) {
                for (Object line : loreList) {
                    if (line != null) lines.add(WidgetSupport.valStr(String.valueOf(line)));
                }
            } else {
                lines.add(WidgetSupport.valStr(String.valueOf(loreRaw)));
            }
            lore = List.copyOf(lines);
        }

        String rarity = WidgetSupport.str(m, "rarity", "common").trim().toLowerCase(Locale.ROOT);
        if (rarity.isEmpty()) rarity = "common";
        switch (rarity) {
            case "common", "uncommon", "rare", "epic", "legendary" -> {}
            default -> throw new IllegalArgumentException("Unknown item_slot rarity: " + rarity);
        }

        YamlMenu.Val badge = m.get("badge") == null
            ? null : WidgetSupport.valStr(String.valueOf(m.get("badge")));

        String materialKey = material.getKey().getKey();
        boolean block = safeIsBlock(material);
        String defaultAtlas = block ? "minecraft:blocks" : "minecraft:items";
        String defaultSprite = (block ? "minecraft:block/" : "minecraft:item/") + materialKey;
        String atlasRaw = WidgetSupport.str(m, "atlas", null);
        String spriteRaw = WidgetSupport.str(m, "sprite", null);
        String atlasStr = (atlasRaw == null || atlasRaw.isBlank()) ? defaultAtlas : normalizeKey(atlasRaw);
        String spriteStr = (spriteRaw == null || spriteRaw.isBlank()) ? defaultSprite : normalizeKey(spriteRaw);
        Key atlasKey;
        Key spriteKey;
        try {
            atlasKey = Key.key(atlasStr);
            spriteKey = Key.key(spriteStr);
        } catch (Exception ex) {
            throw new IllegalArgumentException("Invalid item_slot atlas/sprite key: " + atlasStr + " / " + spriteStr, ex);
        }

        YamlMenu.Val action = WidgetSupport.valStr(WidgetSupport.str(m, "action", "noop"));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));
        return new ItemSlotWidget(x, y, width, height, material, amount, name, lore, rarity, badge,
            atlasKey, spriteKey, action, when);
    }

    public static List<ItemSlotWidget> parseGrid(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("item_grid widget requires a mapping");
        int gridX = WidgetSupport.num(m, "x", 0);
        int gridY = WidgetSupport.num(m, "y", 0);
        int columns = WidgetSupport.num(m, "columns", 4);
        if (columns < 1) throw new IllegalArgumentException("item_grid columns must be >= 1: " + columns);
        int slotWidth = Math.max(24, WidgetSupport.num(m, "slot-width", 36));
        int slotHeight = Math.max(24, WidgetSupport.num(m, "slot-height", 36));
        int gapX = Math.max(0, WidgetSupport.num(m, "gap-x", 6));
        int gapY = Math.max(0, WidgetSupport.num(m, "gap-y", 6));

        Object slotsRaw = m.get("slots");
        if (!(slotsRaw instanceof List<?> slots) || slots.isEmpty()) {
            throw new IllegalArgumentException("item_grid widget requires a non-empty 'slots' list");
        }
        String gridWhen = WidgetSupport.str(m, "when", null);
        List<ItemSlotWidget> out = new ArrayList<>(slots.size());
        for (int i = 0; i < slots.size(); i++) {
            Object entry = slots.get(i);
            if (!(entry instanceof Map<?, ?> slotMap)) {
                throw new IllegalArgumentException("item_grid slots must be mappings");
            }
            LinkedHashMap<Object, Object> copy = new LinkedHashMap<>();
            for (Map.Entry<?, ?> e : slotMap.entrySet()) copy.put(e.getKey(), e.getValue());
            int col = i % columns;
            int row = i / columns;
            copy.put("x", gridX + col * (slotWidth + gapX));
            copy.put("y", gridY + row * (slotHeight + gapY));
            if (copy.get("width") == null) copy.put("width", slotWidth);
            if (copy.get("height") == null) copy.put("height", slotHeight);
            String slotWhen = copy.get("when") == null ? null : String.valueOf(copy.get("when"));
            String combined = combineConditions(gridWhen, slotWhen);
            if (combined == null) copy.remove("when");
            else copy.put("when", combined);
            out.add(parseSlot(copy, canvasHeight));
        }
        return List.copyOf(out);
    }

    private static String combineConditions(String outer, String inner) {
        boolean hasOuter = outer != null && !outer.isBlank();
        boolean hasInner = inner != null && !inner.isBlank();
        if (hasOuter && hasInner) return "(" + outer + ") && (" + inner + ")";
        if (hasOuter) return outer;
        if (hasInner) return inner;
        return null;
    }

    private static boolean safeIsBlock(Material material) {
        try {
            return material.isBlock();
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static String normalizeKey(String raw) {
        String trimmed = raw.trim();
        return trimmed.indexOf(':') < 0 ? "minecraft:" + trimmed : trimmed;
    }

    private static String prettifyMaterial(Material material) {
        String raw = material.getKey().getKey();
        if (raw == null || raw.isEmpty()) return material.name();
        StringBuilder sb = new StringBuilder(raw.length());
        boolean capitalize = true;
        for (int i = 0; i < raw.length(); i++) {
            char c = raw.charAt(i);
            if (c == '_') {
                sb.append(' ');
                capitalize = true;
            } else {
                sb.append(capitalize ? Character.toUpperCase(c) : c);
                capitalize = false;
            }
        }
        return sb.toString();
    }

    @Override
    public YamlMenu.Condition when() {
        return when;
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        int absY = baseOffsetY + y;
        WidgetSupport.registerRoundedBox(atlas, width, height,
            DialogTheme.SURFACE_RECESS, WidgetSupport.rarityColor(rarity),
            WidgetSupport.raritySheen(rarity), absY);
        WidgetSupport.registerHitbox(atlas, width, height, absY);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        if (when != null && !when.test(state, player)) return;
        int rarityColor = WidgetSupport.rarityColor(rarity);
        WidgetSupport.drawRoundedBox(root, target, atlas, x, y, width, height,
            DialogTheme.SURFACE_RECESS, rarityColor);

        int resolvedAmount = Math.max(1, amount.asInt(state));
        String resolvedName = WidgetSupport.resolveText(name, state, player);
        if (resolvedName == null || resolvedName.isBlank()) resolvedName = prettifyMaterial(material);
        List<String> resolvedLore = null;
        if (!lore.isEmpty()) {
            resolvedLore = new ArrayList<>(lore.size());
            for (YamlMenu.Val line : lore) resolvedLore.add(WidgetSupport.resolveText(line, state, player));
        }
        String badgeText = badge == null ? "" : WidgetSupport.resolveText(badge, state, player).trim();
        String actionStr = WidgetSupport.resolveText(action, state, player).trim();
        if (actionStr.isEmpty()) actionStr = "noop";
        ItemStack itemStack = WidgetSupport.buildItemStack(material, resolvedAmount, resolvedName, resolvedLore);

        int spriteY = y + (height - 8) / 2;
        if (width < 72) {
            int spriteX = x + (width - 8) / 2;
            if (WidgetSupport.yInBounds(root, target, spriteY)) {
                target.drawAtlasSprite(atlasKey, spriteKey, spriteX, spriteY);
            }
            if (!badgeText.isEmpty()) {
                int badgeY = y + 3;
                if (WidgetSupport.yInBounds(root, target, badgeY)) {
                    String fittedBadge = DialogFonts.truncateMicro(badgeText, Math.max(0, width - 6));
                    if (!fittedBadge.isEmpty()) {
                        target.drawMicro(fittedBadge, x + width - 3, badgeY, rarityColor, true, PixelCanvas.Align.RIGHT);
                    }
                }
            }
            if (resolvedAmount > 1) {
                int amountY = y + height - 8;
                if (WidgetSupport.yInBounds(root, target, amountY)) {
                    String amountText = DialogFonts.truncateMicro("x" + resolvedAmount, Math.max(0, width - 6));
                    if (!amountText.isEmpty()) {
                        target.drawMicro(amountText, x + width - 3, amountY,
                            DialogTheme.TEXT_PRIMARY, true, PixelCanvas.Align.RIGHT);
                    }
                }
            }
        } else {
            int spriteX = x + 8;
            if (WidgetSupport.yInBounds(root, target, spriteY)) {
                target.drawAtlasSprite(atlasKey, spriteKey, spriteX, spriteY);
            }

            int badgeReserve = 0;
            int nameY = y + 6;
            if (!badgeText.isEmpty()) {
                String fittedBadge = DialogFonts.truncateMicro(badgeText, Math.max(0, width - 30));
                int badgeW = DialogFonts.measureMicro(fittedBadge);
                if (badgeW > 0 && WidgetSupport.yInBounds(root, target, nameY)) {
                    target.drawMicro(fittedBadge, x + width - 8, nameY, rarityColor, true, PixelCanvas.Align.RIGHT);
                    badgeReserve = badgeW + 6;
                }
            }

            int nameMaxW = width - 22 - 8 - badgeReserve;
            if (nameMaxW > 0 && WidgetSupport.yInBounds(root, target, nameY)) {
                String fittedName = DialogFonts.truncate(resolvedName, nameMaxW, true);
                if (!fittedName.isEmpty()) {
                    target.drawText(fittedName, x + 22, nameY, rarityColor, true, true, PixelCanvas.Align.LEFT);
                }
            }

            String subtitle = "";
            if (resolvedLore != null) {
                for (String line : resolvedLore) {
                    if (line != null && !line.isBlank()) {
                        subtitle = line.trim();
                        break;
                    }
                }
            }
            if (subtitle.isEmpty()) subtitle = rarity;
            String stackText = resolvedAmount > 1 ? "x" + resolvedAmount : "";
            int stackW = 0;
            if (!stackText.isEmpty()) {
                String fittedStack = DialogFonts.truncateMicro(stackText, Math.max(0, width - 30));
                stackW = DialogFonts.measureMicro(fittedStack) + 4;
            }
            int subY = y + 18;
            if (WidgetSupport.yInBounds(root, target, subY)) {
                int subMaxW = width - 22 - 8 - stackW;
                if (subMaxW > 0) {
                    String fittedSub = DialogFonts.truncateMicro(subtitle, subMaxW);
                    if (!fittedSub.isEmpty()) {
                        target.drawMicro(fittedSub, x + 22, subY, DialogTheme.TEXT_MUTED, true, PixelCanvas.Align.LEFT);
                    }
                }
                if (!stackText.isEmpty()) {
                    String fittedStack = DialogFonts.truncateMicro(stackText, Math.max(0, width - 30));
                    if (!fittedStack.isEmpty()) {
                        target.drawMicro(fittedStack, x + width - 8, subY,
                            DialogTheme.TEXT_PRIMARY, true, PixelCanvas.Align.RIGHT);
                    }
                }
            }
        }

        WidgetSupport.addItemHitbox(root, target, atlas, x, y, width, height, actionStr, itemStack);
    }
}
