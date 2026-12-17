package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.skript.DialogSkriptService;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Close DialogAPI Menu")
@Description("Closes the active DialogAPI dialog session for one or more players.")
@Since("1.0.0")
public class EffCloseDialogMenu extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffCloseDialogMenu.class)
            .supplier(EffCloseDialogMenu::new)
            .addPatterns(
                "close [the] dialogapi menu [of] %players%",
                "close [the] dialogapi dialog [of] %players%"
            )
            .build());
    }

    private Expression<Player> playersExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        playersExpr = (Expression<Player>) expressions[0];
        return true;
    }

    @Override
    protected void execute(Event event) {
        DialogSkriptService service = DialogSkriptService.get();
        if (service == null) { error("DialogAPI-skript is not enabled."); return; }
        for (Player player : playersExpr.getArray(event)) service.close(player);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "close dialogapi menu of " + playersExpr.toString(event, debug);
    }
}
