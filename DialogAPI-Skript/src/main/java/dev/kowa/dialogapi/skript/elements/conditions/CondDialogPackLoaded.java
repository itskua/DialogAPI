package dev.kowa.dialogapi.skript.elements.conditions;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Condition;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.DialogAPI;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("DialogAPI Pack Loaded")
@Description("Checks whether one or more players have loaded the DialogAPI resource pack.")
@Since("1.0.0")
public class CondDialogPackLoaded extends Condition {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.CONDITION, SyntaxInfo.builder(CondDialogPackLoaded.class)
            .supplier(CondDialogPackLoaded::new)
            .addPatterns(
                "[the] dialogapi [resource] pack is loaded for %players%",
                "[the] dialogapi [resource] pack is (not loaded|unloaded) for %players%"
            )
            .build());
    }

    private Expression<Player> players;
    private boolean negated;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        players = (Expression<Player>) expressions[0];
        negated = matchedPattern == 1;
        return true;
    }

    @Override
    public boolean check(Event event) {
        Player[] targets = players.getArray(event);
        if (targets.length == 0) return false;
        if (!DialogAPI.isAvailable()) return false;
        for (Player player : targets) {
            if (DialogAPI.hasPackLoaded(player) == negated) return false;
        }
        return true;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "dialogapi resource pack is " + (negated ? "not " : "") + "loaded for " + players.toString(event, debug);
    }
}
