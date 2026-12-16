package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.util.LiteralUtils;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Add DialogAPI Bar Element")
@Description("Adds a 10-segment progress bar element to a Skript DialogAPI menu builder.")
@Since("1.0.0")
public class EffAddBarElement extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffAddBarElement.class)
            .supplier(EffAddBarElement::new)
            .addPattern("add [a] dialogapi bar to %dialogapimenu% at x %object% and y %object% with value %string% [out of %-integer%] [with tint %-string%] [when %-string%]")
            .build());
    }

    private Expression<ScriptMenu> menuExpr;
    private Expression<?> xExpr, yExpr;
    private Expression<String> valueExpr, tintExpr, whenExpr;
    private Expression<Integer> totalExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        menuExpr = (Expression<ScriptMenu>) expressions[0];
        xExpr = LiteralUtils.defendExpression(expressions[1]);
        yExpr = LiteralUtils.defendExpression(expressions[2]);
        valueExpr = (Expression<String>) expressions[3];
        totalExpr = (Expression<Integer>) expressions[4];
        tintExpr = (Expression<String>) expressions[5];
        whenExpr = (Expression<String>) expressions[6];
        return LiteralUtils.canInitSafely(xExpr, yExpr);
    }

    @Override
    protected void execute(Event event) {
        ScriptMenu menu = menuExpr.getSingle(event);
        String x = EffectSupport.text(xExpr, event), y = EffectSupport.text(yExpr, event), value = valueExpr.getSingle(event);
        if (menu == null || x == null || y == null || value == null) return;
        try {
            menu.addBarElement(new ScriptMenu.BarElement(x, y, value,
                totalExpr == null ? null : totalExpr.getSingle(event),
                tintExpr == null ? null : tintExpr.getSingle(event),
                whenExpr == null ? null : whenExpr.getSingle(event)));
        } catch (IllegalArgumentException ex) {
            error(ex.getMessage());
        }
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "add dialogapi bar to " + menuExpr.toString(event, debug);
    }
}
