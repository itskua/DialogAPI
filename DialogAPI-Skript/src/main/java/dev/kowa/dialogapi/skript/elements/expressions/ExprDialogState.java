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
import java.util.Map;

@Name("DialogAPI Session State")
@Description("Reads a key from the active DialogAPI session state of one or more players.")
@Since("1.0.0")
public class ExprDialogState extends SimpleExpression<Object> {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprDialogState.class, Object.class)
            .supplier(ExprDialogState::new)
            .addPatterns(
                "[the] dialogapi state %string% of %players%",
                "%players%'s dialogapi state %string%"
            )
            .build());
    }

    private Expression<String> keyExpr;
    private Expression<Player> players;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        if (matchedPattern == 0) {
            keyExpr = (Expression<String>) expressions[0];
            players = (Expression<Player>) expressions[1];
        } else {
            players = (Expression<Player>) expressions[0];
            keyExpr = (Expression<String>) expressions[1];
        }
        return true;
    }

    @Override
    protected Object @Nullable [] get(Event event) {
        if (!DialogAPI.isAvailable()) return null;
        String key = keyExpr.getSingle(event);
        if (key == null) return null;
        List<Object> values = new ArrayList<>();
        for (Player player : players.getArray(event)) {
            Map<String, Object> state = DialogAPI.engine().sessionState(player);
            if (state != null && state.containsKey(key)) {
                Object value = state.get(key);
                if (value != null) values.add(value);
            }
        }
        return values.toArray();
    }

    @Override
    public boolean isSingle() { return false; }

    @Override
    public Class<?> getReturnType() { return Object.class; }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "dialogapi state " + keyExpr.toString(event, debug) + " of " + players.toString(event, debug);
    }
}
