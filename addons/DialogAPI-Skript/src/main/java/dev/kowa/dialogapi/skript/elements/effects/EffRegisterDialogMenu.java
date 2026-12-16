package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.skript.DialogSkriptService;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Register DialogAPI Menu")
@Description("Compiles a Skript DialogAPI menu builder and registers it with DialogAPI. Re-registering the same ID replaces the previous script menu.")
@Since("1.0.0")
public class EffRegisterDialogMenu extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffRegisterDialogMenu.class)
            .supplier(EffRegisterDialogMenu::new)
            .addPattern("register [the] dialogapi menu %dialogapimenu%")
            .build());
    }

    private Expression<ScriptMenu> menuExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        menuExpr = (Expression<ScriptMenu>) expressions[0];
        return true;
    }

    @Override
    protected void execute(Event event) {
        DialogSkriptService service = DialogSkriptService.get();
        if (service == null) { error("DialogAPI-skript is not enabled."); return; }
        ScriptMenu menu = menuExpr.getSingle(event);
        if (menu == null) return;
        try {
            service.registerMenu(menu);
        } catch (IllegalArgumentException ex) {
            error(ex.getMessage());
        }
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "register dialogapi menu " + menuExpr.toString(event, debug);
    }
}
