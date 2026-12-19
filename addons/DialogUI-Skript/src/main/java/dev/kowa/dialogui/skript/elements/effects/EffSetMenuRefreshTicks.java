package dev.kowa.dialogui.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogui.skript.model.ScriptMenu;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Set DialogUI Menu Refresh Ticks")
@Description("Sets the live refresh interval in ticks for a Skript DialogUI menu builder. Zero disables explicit live refresh unless an element is animated.")
@Since("1.0.0")
public class EffSetMenuRefreshTicks extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSetMenuRefreshTicks.class)
            .supplier(EffSetMenuRefreshTicks::new)
            .addPattern("set [the] dialogui refresh[ ]ticks of %dialoguimenu% to %integer%")
            .build());
    }

    private Expression<ScriptMenu> menuExpr;
    private Expression<Integer> ticksExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        menuExpr = (Expression<ScriptMenu>) expressions[0];
        ticksExpr = (Expression<Integer>) expressions[1];
        return true;
    }

    @Override
    protected void execute(Event event) {
        ScriptMenu menu = menuExpr.getSingle(event);
        Integer ticks = ticksExpr.getSingle(event);
        if (menu == null || ticks == null) return;
        try {
            menu.setRefreshTicks(ticks);
        } catch (IllegalArgumentException ex) {
            error(ex.getMessage());
        }
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "set dialogui refresh ticks of " + menuExpr.toString(event, debug) + " to " + ticksExpr.toString(event, debug);
    }
}
