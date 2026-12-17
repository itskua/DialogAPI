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

@Name("DialogAPI Theme")
@Description("Returns the active DialogAPI theme preset ID for one or more players.")
@Since("2.2.0")
public class ExprDialogTheme extends SimpleExpression<String> {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprDialogTheme.class, String.class)
            .supplier(ExprDialogTheme::new)
            .addPatterns(
                "[the] dialogapi theme [preset] of %players%",
                "%players%'s dialogapi theme [preset]"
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
            ids.add(DialogAPI.engine().theme(player).id());
        }
        return ids.toArray(String[]::new);
    }

    @Override
    public boolean isSingle() { return players == null || players.isSingle(); }

    @Override
    public Class<? extends String> getReturnType() { return String.class; }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "dialogapi theme of " + players.toString(event, debug);
    }
}
