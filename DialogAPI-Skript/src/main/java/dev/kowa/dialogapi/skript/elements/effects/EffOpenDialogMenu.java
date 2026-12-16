package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.Skript;
import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.KeyProviderExpression;
import ch.njol.skript.lang.KeyedValue;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.skript.DialogSkriptService;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

@Name("Open DialogAPI Menu")
@Description("Opens a DialogAPI menu for one or more players, optionally supplying per-player session state from a keyed list variable such as {_state::*}.")
@Since("1.0.0")
public class EffOpenDialogMenu extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffOpenDialogMenu.class)
            .supplier(EffOpenDialogMenu::new)
            .addPattern("open [the] dialogapi menu %string% to %players% [with state %-objects%]")
            .build());
    }

    private Expression<String> menuIdExpr;
    private Expression<Player> playersExpr;
    private Expression<?> stateExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        menuIdExpr = (Expression<String>) expressions[0];
        playersExpr = (Expression<Player>) expressions[1];
        stateExpr = expressions[2];
        if (stateExpr != null && !KeyProviderExpression.canReturnKeys(stateExpr)) {
            Skript.error("The menu state must be a keyed expression such as a list variable {_state::*} or keyed {_list::*}.");
            return false;
        }
        return true;
    }

    @Override
    @SuppressWarnings({"unchecked", "rawtypes"})
    protected void execute(Event event) {
        DialogSkriptService service = DialogSkriptService.get();
        if (service == null) { error("DialogAPI-skript is not enabled."); return; }
        String menuId = menuIdExpr.getSingle(event);
        if (menuId == null) return;
        Map<String, Object> state = null;
        if (stateExpr != null) {
            state = new LinkedHashMap<>();
            Iterator<KeyedValue<?>> iterator = (Iterator) ((KeyProviderExpression<?>) stateExpr).keyedIterator(event);
            while (iterator.hasNext()) {
                KeyedValue<?> value = iterator.next();
                state.put(value.key(), value.value());
            }
        }
        for (Player player : playersExpr.getArray(event)) {
            try {
                service.open(player, menuId, state);
            } catch (IllegalArgumentException ex) {
                error(ex.getMessage());
                return;
            }
        }
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "open dialogapi menu " + menuIdExpr.toString(event, debug) + " to " + playersExpr.toString(event, debug);
    }
}
