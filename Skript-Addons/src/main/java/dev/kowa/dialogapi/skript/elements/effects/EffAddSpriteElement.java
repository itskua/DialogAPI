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

import java.util.Arrays;
import java.util.List;

@Name("Add DialogAPI Sprite Element")
@Description("Adds a sprite draw element to a Skript DialogAPI menu builder, with optional tint, animation frames, tint frames, frame ticks, loop mode, and condition.")
@Since("1.0.0")
public class EffAddSpriteElement extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffAddSpriteElement.class)
            .supplier(EffAddSpriteElement::new)
            .addPattern("add [a] dialogapi sprite %string% to %dialogapimenu% at x %object% and y %object% [with tint %-string%] [with frames %-strings%] [with tint[ ]frames %-strings%] [with frame[ ]ticks %-integer%] [with loop %-string%] [when %-string%]")
            .build());
    }

    private Expression<String> spriteExpr;
    private Expression<ScriptMenu> menuExpr;
    private Expression<?> xExpr, yExpr;
    private Expression<String> tintExpr, framesExpr, tintFramesExpr, loopExpr, whenExpr;
    private Expression<Integer> frameTicksExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        spriteExpr = (Expression<String>) expressions[0];
        menuExpr = (Expression<ScriptMenu>) expressions[1];
        xExpr = LiteralUtils.defendExpression(expressions[2]);
        yExpr = LiteralUtils.defendExpression(expressions[3]);
        tintExpr = (Expression<String>) expressions[4];
        framesExpr = (Expression<String>) expressions[5];
        tintFramesExpr = (Expression<String>) expressions[6];
        frameTicksExpr = (Expression<Integer>) expressions[7];
        loopExpr = (Expression<String>) expressions[8];
        whenExpr = (Expression<String>) expressions[9];
        return LiteralUtils.canInitSafely(xExpr, yExpr);
    }

    @Override
    protected void execute(Event event) {
        ScriptMenu menu = menuExpr.getSingle(event);
        String sprite = spriteExpr.getSingle(event);
        String x = EffectSupport.text(xExpr, event), y = EffectSupport.text(yExpr, event);
        if (menu == null || sprite == null || x == null || y == null) return;
        try {
            menu.addSpriteElement(new ScriptMenu.SpriteElement(sprite, x, y,
                tintExpr == null ? null : tintExpr.getSingle(event),
                list(framesExpr, event),
                list(tintFramesExpr, event),
                frameTicksExpr == null ? null : frameTicksExpr.getSingle(event),
                loopExpr == null ? null : loopExpr.getSingle(event),
                whenExpr == null ? null : whenExpr.getSingle(event)));
        } catch (IllegalArgumentException ex) {
            error(ex.getMessage());
        }
    }

    private static @Nullable List<String> list(@Nullable Expression<String> expression, Event event) {
        if (expression == null) return null;
        String[] values = expression.getArray(event);
        return values.length == 0 ? null : Arrays.asList(values);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "add dialogapi sprite " + spriteExpr.toString(event, debug) + " to " + menuExpr.toString(event, debug);
    }
}
