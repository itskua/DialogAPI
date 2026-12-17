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

@Name("Set DialogAPI Menu State Default")
@Description("Sets a default session state key on a Skript DialogAPI menu builder.")
@Since("1.0.0")
public class EffSetMenuStateDefault extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSetMenuStateDefault.class)
            .supplier(EffSetMenuStateDefault::new)
            .addPattern("set [the] dialogapi [state] default %string% of %dialogapimenu% to %object%")
            .build());
    }

    private Expression<String> keyExpr;
    private Expression<ScriptMenu> menuExpr;
    private Expression<?> valueExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        keyExpr = (Expression<String>) expressions[0];
        menuExpr = (Expression<ScriptMenu>) expressions[1];
        valueExpr = LiteralUtils.defendExpression(expressions[2]);
        return LiteralUtils.canInitSafely(valueExpr);
    }

    @Override
    protected void execute(Event event) {
        String key = keyExpr.getSingle(event);
        ScriptMenu menu = menuExpr.getSingle(event);
        Object value = valueExpr.getSingle(event);
        if (key == null || menu == null || value == null) return;
        try {
            menu.setStateDefault(key, value);
        } catch (IllegalArgumentException ex) {
            error(ex.getMessage());
        }
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "set dialogapi state default " + keyExpr.toString(event, debug) + " of " + menuExpr.toString(event, debug);
    }
}
