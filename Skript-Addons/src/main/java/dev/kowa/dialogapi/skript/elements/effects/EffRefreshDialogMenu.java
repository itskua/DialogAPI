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

@Name("Refresh DialogAPI Menu")
@Description("Re-renders and pushes the active DialogAPI menu for one or more players using their current session state.")
@Since("1.0.0")
public class EffRefreshDialogMenu extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffRefreshDialogMenu.class)
            .supplier(EffRefreshDialogMenu::new)
            .addPattern("refresh [the] dialogapi menu [of] %players%")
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
        for (Player player : playersExpr.getArray(event)) service.refresh(player);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "refresh dialogapi menu of " + playersExpr.toString(event, debug);
    }
}
