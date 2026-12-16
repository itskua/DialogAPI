package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Set DialogAPI Menu Hide Footer")
@Description("Sets whether a Skript DialogAPI menu hides the native Paper dialog footer button.")
@Since("1.0.0")
public class EffSetMenuHideFooter extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSetMenuHideFooter.class)
            .supplier(EffSetMenuHideFooter::new)
            .addPattern("set [the] dialogapi hide[ ]footer of %dialogapimenu% to %boolean%")
            .build());
    }

    private Expression<ScriptMenu> menuExpr;
    private Expression<Boolean> hideExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        menuExpr = (Expression<ScriptMenu>) expressions[0];
        hideExpr = (Expression<Boolean>) expressions[1];
        return true;
    }

    @Override
    protected void execute(Event event) {
        ScriptMenu menu = menuExpr.getSingle(event);
        Boolean hide = hideExpr.getSingle(event);
        if (menu != null && hide != null) menu.setHideFooter(hide);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "set dialogapi hide footer of " + menuExpr.toString(event, debug) + " to " + hideExpr.toString(event, debug);
    }
}
