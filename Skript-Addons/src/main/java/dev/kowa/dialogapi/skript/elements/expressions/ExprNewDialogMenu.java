package dev.kowa.dialogapi.skript.elements.expressions;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Example;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.skript.model.ScriptMenu;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("New DialogAPI Menu")
@Description("Creates a new mutable DialogAPI menu builder. Add sprites, text, bars, and hitboxes, then register it with DialogAPI.")
@Example("set {_menu} to a new dialogapi menu named \"shop\" with width 320 and height 160")
@Since("1.0.0")
public class ExprNewDialogMenu extends SimpleExpression<ScriptMenu> {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprNewDialogMenu.class, ScriptMenu.class)
            .supplier(ExprNewDialogMenu::new)
            .addPatterns(
                "[a] new dialogapi menu named %string%",
                "[a] new dialogapi menu named %string% with width %integer% and height %integer%"
            )
            .build());
    }

    private Expression<String> idExpr;
    private Expression<Integer> widthExpr;
    private Expression<Integer> heightExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        idExpr = (Expression<String>) expressions[0];
        if (matchedPattern == 1) {
            widthExpr = (Expression<Integer>) expressions[1];
            heightExpr = (Expression<Integer>) expressions[2];
        }
        return true;
    }

    @Override
    protected ScriptMenu @Nullable [] get(Event event) {
        String id = idExpr.getSingle(event);
        if (id == null) return null;
        int width = widthExpr != null ? widthExpr.getSingle(event) : 680;
        int height = heightExpr != null ? heightExpr.getSingle(event) : 340;
        try {
            return new ScriptMenu[]{new ScriptMenu(id, width, height)};
        } catch (IllegalArgumentException ex) {
            error(ex.getMessage());
            return null;
        }
    }

    @Override
    public boolean isSingle() { return true; }

    @Override
    public Class<? extends ScriptMenu> getReturnType() { return ScriptMenu.class; }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "new dialogapi menu named " + idExpr.toString(event, debug);
    }
}
