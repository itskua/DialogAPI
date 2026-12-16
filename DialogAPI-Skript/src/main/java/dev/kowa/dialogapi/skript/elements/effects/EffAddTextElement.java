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

@Name("Add DialogAPI Text Element")
@Description("Adds a text draw element to a Skript DialogAPI menu builder, with alignment, micro/small-caps, bold, shadow, max width, color frames, and conditions.")
@Since("1.0.0")
public class EffAddTextElement extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffAddTextElement.class)
            .supplier(EffAddTextElement::new)
            .addPattern("add [a] dialogapi text %string% to %dialogapimenu% at x %object% and y %object% [with color %-string%] [:with align left] [:with align center] [:with align right] [:with micro] [:with bold] [:without shadow] [with max width %-integer%] [with tint[ ]frames %-strings%] [with frame[ ]ticks %-integer%] [with loop %-string%] [when %-string%]")
            .build());
    }

    private Expression<String> textExpr;
    private Expression<?> xExpr, yExpr;
    private Expression<String> colorExpr;
    private Expression<ScriptMenu> menuExpr;
    private Expression<Integer> maxWidthExpr, frameTicksExpr;
    private Expression<String> tintFramesExpr, loopExpr, whenExpr;
    private @Nullable String align;
    private boolean micro, bold, noShadow;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        textExpr = (Expression<String>) expressions[0];
        menuExpr = (Expression<ScriptMenu>) expressions[1];
        xExpr = LiteralUtils.defendExpression(expressions[2]);
        yExpr = LiteralUtils.defendExpression(expressions[3]);
        colorExpr = (Expression<String>) expressions[4];
        maxWidthExpr = (Expression<Integer>) expressions[5];
        tintFramesExpr = (Expression<String>) expressions[6];
        frameTicksExpr = (Expression<Integer>) expressions[7];
        loopExpr = (Expression<String>) expressions[8];
        whenExpr = (Expression<String>) expressions[9];
        if (!LiteralUtils.canInitSafely(xExpr, yExpr)) return false;
        micro = parseResult.hasTag("with micro");
        bold = parseResult.hasTag("with bold");
        noShadow = parseResult.hasTag("without shadow");
        align = parseResult.hasTag("with align center") ? "center"
            : (parseResult.hasTag("with align right") ? "right"
            : (parseResult.hasTag("with align left") ? "left" : null));
        return true;
    }

    @Override
    protected void execute(Event event) {
        ScriptMenu menu = menuExpr.getSingle(event);
        String text = textExpr.getSingle(event);
        String x = EffectSupport.text(xExpr, event), y = EffectSupport.text(yExpr, event);
        if (menu == null || text == null || x == null || y == null) return;
        try {
            menu.addTextElement(new ScriptMenu.TextElement(text, x, y,
                colorExpr == null ? null : colorExpr.getSingle(event),
                align,
                micro,
                bold ? Boolean.TRUE : null,
                noShadow ? Boolean.FALSE : null,
                maxWidthExpr == null ? null : maxWidthExpr.getSingle(event),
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
        return "add dialogapi text " + textExpr.toString(event, debug) + " to " + menuExpr.toString(event, debug);
    }
}
