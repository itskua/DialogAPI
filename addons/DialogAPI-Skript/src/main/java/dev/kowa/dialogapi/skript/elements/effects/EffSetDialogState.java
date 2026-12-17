package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.util.LiteralUtils;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.skript.DialogSkriptService;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Set DialogAPI Session State")
@Description("Sets a state key in the active DialogAPI session of one or more players and re-renders their menu.")
@Since("1.0.0")
public class EffSetDialogState extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSetDialogState.class)
            .supplier(EffSetDialogState::new)
            .addPattern("set [the] dialogapi state %string% of %players% to %object%")
            .build());
    }

    private Expression<String> keyExpr;
    private Expression<Player> playersExpr;
    private Expression<?> valueExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        keyExpr = (Expression<String>) expressions[0];
        playersExpr = (Expression<Player>) expressions[1];
        valueExpr = LiteralUtils.defendExpression(expressions[2]);
        return LiteralUtils.canInitSafely(valueExpr);
    }

    @Override
    protected void execute(Event event) {
        DialogSkriptService service = DialogSkriptService.get();
        if (service == null) { error("DialogAPI-skript is not enabled."); return; }
        String key = keyExpr.getSingle(event);
        Object value = valueExpr.getSingle(event);
        if (key == null || value == null) return;
        for (Player player : playersExpr.getArray(event)) service.setState(player, key, value);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "set dialogapi state " + keyExpr.toString(event, debug) + " of " + playersExpr.toString(event, debug);
    }
}
