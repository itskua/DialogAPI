package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Declarative dropdown select widget with a floating, occlusion-isolated option panel overlay. */
public final class DropdownWidget implements Widget {

    private static final int ROW_H = 16;
    private static final int PANEL_PAD = 3;

    private record Option(String id, YamlMenu.Val label, String colorSpec,
                          String iconId, YamlMenu.Val tooltip) {}

    private final String key;
    private final boolean hasLabel;
    private final YamlMenu.Val label;
    private final int x, y, width, height;
    private final YamlMenu.Val placeholder;
    private final List<Option> options;
    private final YamlMenu.Val onChange;
    private final String direction;
    private final String accentSpec;
    private final YamlMenu.Val tooltip;
    private final YamlMenu.Condition when;

    private DropdownWidget(String key, boolean hasLabel, YamlMenu.Val label, int x, int y, int width, int height,
                           YamlMenu.Val placeholder, List<Option> options, YamlMenu.Val onChange, String direction,
                           String accentSpec, YamlMenu.Val tooltip, YamlMenu.Condition when) {
        this.key = key;
        this.hasLabel = hasLabel;
        this.label = label;
        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        this.placeholder = placeholder;
        this.options = List.copyOf(options);
        this.onChange = onChange;
        this.direction = direction;
        this.accentSpec = accentSpec;
        this.tooltip = tooltip;
        this.when = when;
    }

    private static String colorSpec(Map<?, ?> m, String key) {
        Object v = m.get(key);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    public static DropdownWidget parse(Map<?, ?> m, int canvasHeight) {
        if (m == null) throw new IllegalArgumentException("Dropdown widget configuration must not be null");
        String key = WidgetSupport.str(m, "key", null);
        if (key == null || key.isBlank()) throw new IllegalArgumentException("Dropdown widget requires a non-blank 'key'");
        key = key.trim();

        Object labelRaw = m.get("label");
        boolean hasLabel = labelRaw != null && !String.valueOf(labelRaw).isBlank();
        YamlMenu.Val label = labelRaw == null ? null : WidgetSupport.valStr(String.valueOf(labelRaw));

        int x = WidgetSupport.num(m, "x", 0);
        int y = WidgetSupport.num(m, "y", 0);
        int width = Math.max(48, WidgetSupport.num(m, "width", 140));
        int height = Math.max(16, WidgetSupport.num(m, "height", hasLabel ? 28 : 20));
        String accentSpec = colorSpec(m, "accent");

        YamlMenu.Val placeholder = WidgetSupport.valStr(WidgetSupport.str(m, "placeholder", "Select..."));

        Object rawOptions = m.get("options");
        if (!(rawOptions instanceof List<?> list) || list.isEmpty()) {
            throw new IllegalArgumentException("Dropdown widget '" + key + "' requires a non-empty 'options' list");
        }
        List<Option> options = new ArrayList<>(list.size());
        int index = 0;
        for (Object o : list) {
            if (o == null) throw new IllegalArgumentException("Dropdown option #" + index + " must not be null");
            String id;
            YamlMenu.Val optLabel;
            String optColorSpec = null;
            String iconId = null;
            YamlMenu.Val tip = null;
            if (o instanceof Map<?, ?> om) {
                id = WidgetSupport.str(om, "id", null);
                if (id == null || id.isBlank()) {
                    throw new IllegalArgumentException("Dropdown option #" + index + " requires a non-blank 'id'");
                }
                id = id.trim();
                Object labelValRaw = om.get("label");
                if (labelValRaw == null) labelValRaw = om.get("display");
                optLabel = WidgetSupport.valStr(labelValRaw == null ? id : String.valueOf(labelValRaw));
                optColorSpec = colorSpec(om, "color");
                Object iconRaw = om.get("icon");
                if (iconRaw != null) {
                    String icon = String.valueOf(iconRaw).trim();
                    if (!icon.isEmpty()) iconId = icon;
                }
                Object tipRaw = om.get("tooltip");
                if (tipRaw != null && !String.valueOf(tipRaw).isBlank()) {
                    tip = WidgetSupport.valStr(String.valueOf(tipRaw));
                }
            } else if (o instanceof String s) {
                if (s.isBlank()) {
                    throw new IllegalArgumentException("Dropdown option #" + index + " id must not be blank");
                }
                id = s.trim();
                optLabel = WidgetSupport.valStr(s);
            } else {
                throw new IllegalArgumentException("Dropdown option must be a map or string: " + o);
            }
            options.add(new Option(id, optLabel, optColorSpec, iconId, tip));
            index++;
        }

        String dir = WidgetSupport.str(m, "direction", "auto");
        dir = dir == null ? "auto" : dir.trim().toLowerCase(Locale.ROOT);
        if (!dir.equals("up") && !dir.equals("down")) dir = "auto";

        YamlMenu.Val onChange = m.get("on-change") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "on-change", ""));
        YamlMenu.Val tooltip = m.get("tooltip") == null
            ? null : WidgetSupport.valStr(WidgetSupport.str(m, "tooltip", ""));
        YamlMenu.Condition when = YamlMenu.Condition.parse(WidgetSupport.str(m, "when", null));

        return new DropdownWidget(key, hasLabel, label, x, y, width, height, placeholder, options,
            onChange, dir, accentSpec, tooltip, when);
    }

    @Override public YamlMenu.Condition when() { return when; }

    @Override public int overlayPriority() { return 10; }

    private String openKey() { return "__dd_" + key; }

    private int boxY() { return hasLabel ? y + 8 : y; }

    private int boxH() { return hasLabel ? Math.max(8, height - 8) : height; }

    private int panelHeight() { return options.size() * ROW_H + PANEL_PAD * 2; }

    /** Computes the floating panel top Y for the configured direction and available canvas height. */
    public int panelY(int triggerY, int triggerH, int panelH, int canvasH) {
        int upY = triggerY - 2 - panelH;
        int downY = Math.min(canvasH - panelH - 2, triggerY + triggerH + 2);
        boolean openUp = "up".equals(direction)
            || ("auto".equals(direction) && triggerY + triggerH + 2 + panelH > canvasH - 4 && upY >= 4);
        int chosen = openUp ? upY : downY;
        return Math.max(2, chosen);
    }

    private int panelAbsY(int baseOffsetY, int canvasHeight) {
        return panelY(baseOffsetY + boxY(), boxH(), panelHeight(), canvasHeight);
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host) {
        contributeToAtlas(atlas, 0, baseOffsetY, canvasWidth, canvasHeight, host);
    }

    @Override
    public void contributeToAtlas(SpriteAtlas atlas, int baseOffsetX, int baseOffsetY,
                                  int canvasWidth, int canvasHeight, ChildHost host) {
        int boxY = boxY();
        int boxH = boxH();
        int absBoxY = baseOffsetY + boxY;
        WidgetSupport.registerThemedBox(atlas, width, boxH, absBoxY);
        WidgetSupport.registerHitbox(atlas, width, boxH, absBoxY);
        WidgetSupport.bindIconYs(atlas, absBoxY + (boxH - 8) / 2);

        int panelH = panelHeight();
        int absPanelY = panelAbsY(baseOffsetY, canvasHeight);
        WidgetSupport.registerThemedBox(atlas, width, panelH, absPanelY);

        int hlW = Math.max(1, width - 6);
        int hlH = Math.max(1, ROW_H - 2);
        int rowHitW = Math.max(1, width - 4);
        for (int i = 0; i < options.size(); i++) {
            int absRowY = absPanelY + PANEL_PAD + i * ROW_H;
            WidgetSupport.registerThemedBox(atlas, hlW, hlH, absRowY + 1);
            WidgetSupport.registerHitbox(atlas, rowHitW, ROW_H, absRowY);
            WidgetSupport.bindIconYs(atlas, absRowY + 4);
        }
        WidgetSupport.registerBackdropHitboxes(atlas, canvasWidth, canvasHeight, baseOffsetX + x, absPanelY, width, panelH);
    }

    @Override
    public void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                           Map<String, Object> state, Player player, long tick, ChildHost host) {
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        String openKey = openKey();
        boolean open = state != null && WidgetSupport.isTruthy(state.get(openKey));
        boolean shadow = theme.textShadow();
        int accent = accentSpec != null
            ? WidgetSupport.resolveColor(accentSpec, theme, theme.borderActive()) : theme.borderActive();
        int boxY = boxY();
        int boxH = boxH();

        if (hasLabel) {
            String labelText = DialogFonts.truncateMicro(WidgetSupport.resolveText(label, state, player), width);
            if (!labelText.isEmpty() && WidgetSupport.yInBounds(root, target, y)) {
                target.drawMicro(labelText, x, y, theme.textMuted(), shadow, PixelCanvas.Align.LEFT);
            }
        }

        WidgetSupport.drawThemedBox(root, target, atlas, x, boxY, width, boxH,
            theme.elevated(), open ? accent : theme.borderStrong(), theme.sheen());

        Option selected = null;
        if (state != null) {
            Object rawCurrent = state.get(key);
            if (rawCurrent != null) {
                String current = String.valueOf(rawCurrent);
                for (Option opt : options) {
                    if (opt.id().equals(current)) { selected = opt; break; }
                }
            }
        }

        String display;
        int textColor;
        String triggerIcon = null;
        int selectedColor = selected != null && selected.colorSpec() != null
            ? WidgetSupport.resolveColor(selected.colorSpec(), theme, accent) : 0;
        if (selected != null) {
            display = WidgetSupport.resolveText(selected.label(), state, player);
            textColor = selected.colorSpec() != null ? selectedColor : theme.text();
            triggerIcon = selected.iconId();
        } else {
            display = WidgetSupport.resolveText(placeholder, state, player);
            textColor = theme.textMuted();
        }

        int textY = boxY + (boxH - 8) / 2;
        int textX = x + 8;
        int maxW = Math.max(0, width - 24);
        if (triggerIcon != null) {
            WidgetSupport.drawIconIfBound(root, target, atlas, triggerIcon, x + 6, textY,
                selected.colorSpec() != null ? selectedColor : theme.textSecondary());
            textX = x + 17;
            maxW = Math.max(0, width - 33);
        }
        String shown = DialogFonts.truncate(display, maxW, false);
        if (!shown.isEmpty() && WidgetSupport.yInBounds(root, target, textY)) {
            target.drawText(shown, textX, textY, textColor, false, shadow, PixelCanvas.Align.LEFT);
        }

        WidgetSupport.drawIconIfBound(root, target, atlas, open ? "ico_chev_up" : "ico_chev_down",
            x + width - 13, textY, open ? accent : theme.textMuted());

        if (!open) {
            Component tip = WidgetSupport.resolveTooltip(tooltip, state, player);
            WidgetSupport.addHitbox(root, target, atlas, x, boxY, width, boxH,
                "set_state:" + openKey + "=true", tip);
        }
    }

    @Override
    public void renderOverlay(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                              Map<String, Object> state, Player player, long tick, ChildHost host) {
        ThemePalette theme = WidgetSupport.resolveTheme(state);
        String openKey = openKey();
        if (state == null || !WidgetSupport.isTruthy(state.get(openKey))) return;

        boolean shadow = theme.textShadow();
        int accent = accentSpec != null
            ? WidgetSupport.resolveColor(accentSpec, theme, theme.borderActive()) : theme.borderActive();
        int panelH = panelHeight();
        int pY = panelAbsY(target.offsetY(), root.height()) - target.offsetY();
        int absPanelX = target.offsetX() + x;
        int absPanelY = target.offsetY() + pY;

        root.occludeRegion(absPanelX, absPanelY, width, panelH);
        root.clearHitboxes();
        WidgetSupport.emitBackdropHitboxes(root, atlas, absPanelX, absPanelY, width, panelH,
            "set_state:" + openKey + "=false", null);

        WidgetSupport.drawThemedBox(root, target, atlas, x, pY, width, panelH,
            theme.elevated(), accent, theme.sheen());

        String resolvedOnChange = WidgetSupport.resolveText(onChange, state, player);
        String current = null;
        Object rawCurrent = state.get(key);
        if (rawCurrent != null) current = String.valueOf(rawCurrent);

        int hlW = Math.max(1, width - 6);
        int hlH = Math.max(1, ROW_H - 2);
        int rowHitW = Math.max(1, width - 4);
        for (int i = 0; i < options.size(); i++) {
            Option opt = options.get(i);
            int rowY = pY + PANEL_PAD + i * ROW_H;
            boolean selected = current != null && opt.id().equals(current);
            int optColor = opt.colorSpec() != null
                ? WidgetSupport.resolveColor(opt.colorSpec(), theme, accent) : 0;

            if (selected) {
                int rowFill = ThemePalette.blend(theme.recess(), accent, theme.light() ? 0.16d : 0.22d);
                int rowSheen = ThemePalette.blend(theme.recess(), accent, theme.light() ? 0.20d : 0.22d);
                WidgetSupport.drawThemedBox(root, target, atlas, x + 3, rowY + 1, hlW, hlH,
                    rowFill, theme.borderStrong(), rowSheen);
                WidgetSupport.drawIconIfBound(root, target, atlas, "ico_check", x + 6, rowY + 4, accent);
            } else if (opt.iconId() != null) {
                WidgetSupport.drawIconIfBound(root, target, atlas, opt.iconId(), x + 6, rowY + 4,
                    opt.colorSpec() != null ? optColor : theme.textSecondary());
            }

            String optText = WidgetSupport.resolveText(opt.label(), state, player);
            String shown = DialogFonts.truncate(optText, Math.max(0, width - 22), false);
            int textColor = opt.colorSpec() != null ? optColor
                : (selected ? theme.text() : theme.textSecondary());
            if (!shown.isEmpty() && WidgetSupport.yInBounds(root, target, rowY + 4)) {
                target.drawText(shown, x + 17, rowY + 4, textColor, false, shadow, PixelCanvas.Align.LEFT);
            }

            String action = WidgetSupport.combineActions(
                "set_state:" + key + "=" + opt.id() + ";set_state:" + openKey + "=false",
                resolvedOnChange);
            Component tip = WidgetSupport.resolveTooltip(opt.tooltip(), state, player);
            WidgetSupport.addHitbox(root, target, atlas, x + 2, rowY, rowHitW, ROW_H, action, tip);
        }
    }
}
