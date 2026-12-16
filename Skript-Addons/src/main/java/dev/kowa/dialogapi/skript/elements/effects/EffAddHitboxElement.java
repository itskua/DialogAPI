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

@Name("Add DialogAPI Hitbox Element")
@Description("Adds a clickable hitbox element to a Skript DialogAPI menu builder.")
@Since("1.0.0")
public class EffAddHitboxElement extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffAddHitboxElement.class)
            .supplier(EffAddHitboxElement::new)
            .addPattern("add [a] dialogapi hitbox to %dialogapimenu% at x %object% and y %object% with size %integer% x %integer% [with action %-string%] [with sprite %-string%] [when %-string%]")
            .build());
    }

    private Expression<ScriptMenu> menuExpr;
    private Expression<?> xExpr, yExpr;
    private Expression<String> actionExpr, spriteExpr, whenExpr;
    private Expression<Integer> widthExpr, heightExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        menuExpr = (Expression<ScriptMenu>) expressions[0];
        xExpr = LiteralUtils.defendExpression(expressions[1]);
        yExpr = LiteralUtils.defendExpression(expressions[2]);
        widthExpr = (Expression<Integer>) expressions[3];
        heightExpr = (Expression<Integer>) expressions[4];
        actionExpr = (Expression<String>) expressions[5];
        spriteExpr = (Expression<String>) expressions[6];
        whenExpr = (Expression<String>) expressions[7];
        return LiteralUtils.canInitSafely(xExpr, yExpr);
    }

    @Override
    protected void execute(Event event) {
        ScriptMenu menu = menuExpr.getSingle(event);
        String x = EffectSupport.text(xExpr, event), y = EffectSupport.text(yExpr, event);
        Integer width = widthExpr.getSingle(event), height = heightExpr.getSingle(event);
        if (menu == null || x == null || y == null || width == null || height == null) return;
        try {
            menu.addHitboxElement(new ScriptMenu.HitboxElement(x, y, width, height,
                actionExpr == null ? null : actionExpr.getSingle(event),
                spriteExpr == null ? null : spriteExpr.getSingle(event),
                whenExpr == null ? null : whenExpr.getSingle(event)));
        } catch (IllegalArgumentException ex) {
            error(ex.getMessage());
        }
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "add dialogapi hitbox to " + menuExpr.toString(event, debug);
    }
}
