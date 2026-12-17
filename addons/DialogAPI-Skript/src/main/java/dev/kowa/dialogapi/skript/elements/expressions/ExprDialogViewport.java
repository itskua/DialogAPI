package dev.kowa.dialogapi.skript.elements.expressions;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.DialogAPI;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

import java.util.ArrayList;
import java.util.List;

@Name("DialogAPI Viewport")
@Description("Returns the DialogAPI viewport preset ID (compact or wide) for one or more players.")
@Since("2.0.0")
public class ExprDialogViewport extends SimpleExpression<String> {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprDialogViewport.class, String.class)
            .supplier(ExprDialogViewport::new)
            .addPatterns(
                "[the] dialogapi viewport [preset] of %players%",
                "%players%'s dialogapi viewport [preset]"
            )
            .build());
    }

    private Expression<Player> players;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        players = (Expression<Player>) expressions[0];
        return true;
    }

    @Override
    protected String[] get(Event event) {
        if (!DialogAPI.isAvailable()) return new String[0];
        List<String> ids = new ArrayList<>();
        for (Player player : players.getArray(event)) {
            ids.add(DialogAPI.engine().viewport(player).id());
        }
        return ids.toArray(String[]::new);
    }

    @Override
    public boolean isSingle() { return players == null || players.isSingle(); }

    @Override
    public Class<? extends String> getReturnType() { return String.class; }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "dialogapi viewport of " + players.toString(event, debug);
    }
}
