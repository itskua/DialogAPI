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
import java.util.Set;

/** Builds a compact vanilla dialog for players who declined the DialogAPI resource pack. */
final class NativeFallback {

    private NativeFallback() {}

    static Dialog build(ScriptMenu menu, DialogEngine.MenuContext ctx) {
        Map<String, Object> state = ctx.state();
        List<Component> bodyLines = new ArrayList<>();
        bodyLines.add(Component.text("Accept the server resource pack for the full custom UI.", TextColor.color(0x8A93A8)));
        for (ScriptMenu.Element element : menu.elements()) {
            if (bodyLines.size() >= 12) break;
            if (element instanceof ScriptMenu.TextElement text) {
                String resolved = YamlMenu.resolve(text.text(), state);
                if (resolved == null || resolved.isBlank()) continue;
                int rgb = YamlMenu.parseColor(text.color(), 0xF4F6FA, false);
                Component line = Component.text(resolved, TextColor.color(rgb));
                if (Boolean.TRUE.equals(text.bold())) line = line.decorate(TextDecoration.BOLD);
                bodyLines.add(line);
            }
        }
        Component body = Component.empty();
        for (int i = 0; i < bodyLines.size(); i++) {
            if (i > 0) body = body.appendNewline();
            body = body.append(bodyLines.get(i));
        }

        Set<String> actions = new LinkedHashSet<>();
        for (ScriptMenu.Element element : menu.elements()) {
            if (element instanceof ScriptMenu.HitboxElement hitbox) {
                String action = YamlMenu.resolve(hitbox.action(), state);
                if (action == null || action.isBlank() || "noop".equals(action) || "close".equals(action)) continue;
                actions.add(action);
            }
        }
        List<ActionButton> buttons = new ArrayList<>();
        for (String action : actions) {
            if (buttons.size() >= 12) break;
            buttons.add(button(Component.text(action), 140, action));
        }
        if (buttons.isEmpty()) buttons.add(button(Component.text("Close"), 120, "close"));

        Component title = Component.text(menu.id().toUpperCase(java.util.Locale.ROOT));
        DialogBase base = DialogBase.builder(title)
            .canCloseWithEscape(true)
            .pause(false)
            .afterAction(DialogBase.DialogAfterAction.NONE)
            .body(List.of(DialogBody.plainMessage(body, 320)))
            .build();
        return Dialog.create(f -> f.empty().base(base)
            .type(DialogType.multiAction(buttons).columns(2)
                .exitAction(button(Component.text("Close"), 120, "close")).build()));
    }

    private static ActionButton button(Component label, int width, String action) {
        return ActionButton.builder(label).width(width)
            .action(DialogAction.customClick(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag(action)))
            .build();
    }
}
