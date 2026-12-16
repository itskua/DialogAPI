package dev.kowa.dialogapi.skript;

import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Builds a compact vanilla dialog for players who declined the DialogAPI resource pack. */
final class NativeFallback implements DialogEngine.FallbackRenderer {

    private final ScriptMenu menu;

    NativeFallback(ScriptMenu menu) {
        this.menu = Objects.requireNonNull(menu, "menu");
    }

    static Dialog build(ScriptMenu menu, DialogEngine.MenuContext ctx) {
        return renderFallbackView(menu, ctx).dialog();
    }

    static DialogEngine.FallbackView renderFallbackView(ScriptMenu menu, DialogEngine.MenuContext ctx) {
        return new NativeFallback(menu).renderFallbackView(ctx);
    }

    @Override
    public Dialog renderFallback(DialogEngine.MenuContext ctx) {
        return renderFallbackView(ctx).dialog();
    }

    @Override
    public DialogEngine.FallbackView renderFallbackView(DialogEngine.MenuContext ctx) {
        Map<String, Object> state = ctx == null || ctx.state() == null ? Map.of() : ctx.state();
        List<Component> bodyLines = new ArrayList<>();
        bodyLines.add(Component.text("Accept the server resource pack for the full custom UI.", TextColor.color(0x8A93A8)));
        for (ScriptMenu.Element element : menu.elements()) {
            if (bodyLines.size() >= 12) break;
            if (!(element instanceof ScriptMenu.TextElement text)) continue;
            if (!conditionVisible(text.when(), state)) continue;
            String resolved = YamlMenu.resolve(text.text(), state);
            if (resolved == null || resolved.isBlank()) continue;
            int rgb = YamlMenu.parseColor(text.color(), 0xF4F6FA, false);
            Component line = Component.text(resolved, TextColor.color(rgb));
            if (Boolean.TRUE.equals(text.bold())) line = line.decorate(TextDecoration.BOLD);
            bodyLines.add(line);
        }
        Component body = Component.empty();
        for (int i = 0; i < bodyLines.size(); i++) {
            if (i > 0) body = body.appendNewline();
            body = body.append(bodyLines.get(i));
        }

        Set<String> allowedActions = new LinkedHashSet<>();
        List<ActionButton> buttons = new ArrayList<>();
        for (ScriptMenu.Element element : menu.elements()) {
            if (!(element instanceof ScriptMenu.HitboxElement hitbox)) continue;
            if (!conditionVisible(hitbox.when(), state)) continue;
            String action = YamlMenu.resolve(hitbox.action(), state);
            if (action == null || action.isBlank() || "noop".equals(action) || "close".equals(action)) continue;
            if (buttons.size() >= 12) break;
            if (!allowedActions.add(action)) continue;
            buttons.add(button(Component.text(action), 140, action));
        }

        ActionButton closeButton = button(Component.text("Close"), 120, "close");
        Component title = Component.text(menu.id().toUpperCase(java.util.Locale.ROOT));
        DialogBase base = DialogBase.builder(title)
            .canCloseWithEscape(true)
            .pause(false)
            .afterAction(DialogBase.DialogAfterAction.NONE)
            .body(List.of(DialogBody.plainMessage(body, 320)))
            .build();
        Dialog dialog = Dialog.create(f -> f.empty().base(base).type(buttons.isEmpty()
            ? DialogType.notice(closeButton)
            : DialogType.multiAction(buttons).columns(2).exitAction(closeButton).build()));
        return new DialogEngine.FallbackView(dialog, allowedActions);
    }

    private static boolean conditionVisible(String when, Map<String, Object> state) {
        if (when == null || when.isBlank()) return true;
        YamlMenu.Condition condition = parseCondition(when);
        return condition == null || condition.test(state);
    }

    /** Mirrors {@code YamlMenu.Condition.parse} so script fallbacks honor the same {@code when:} syntax. */
    private static YamlMenu.Condition parseCondition(String expr) {
        if (expr == null || expr.isBlank()) return null;
        int idx = expr.indexOf("!=");
        if (idx > 0) return new YamlMenu.Condition(expr.substring(0, idx).trim(), false, expr.substring(idx + 2).trim());
        idx = expr.indexOf("==");
        return new YamlMenu.Condition(idx > 0 ? expr.substring(0, idx).trim() : expr.trim(), true,
            idx > 0 ? expr.substring(idx + 2).trim() : "true");
    }

    private static ActionButton button(Component label, int width, String action) {
        return ActionButton.builder(label).width(width)
            .action(DialogAction.customClick(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag(action)))
            .build();
    }
}
