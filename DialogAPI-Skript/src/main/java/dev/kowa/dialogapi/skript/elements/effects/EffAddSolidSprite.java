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

@Name("Add DialogAPI Solid Rect Sprite")
@Description("Adds an inline solid_rect sprite to a Skript DialogAPI menu builder.")
@Since("1.0.0")
public class EffAddSolidSprite extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffAddSolidSprite.class)
            .supplier(EffAddSolidSprite::new)
            .addPattern("add [a] dialogapi solid[ ]rect [sprite] %string% to %dialogapimenu% with [a] size [of] %integer% x %integer% [with fill %-string%]")
            .build());
    }

    private Expression<String> idExpr;
    private Expression<ScriptMenu> menuExpr;
    private Expression<Integer> widthExpr, heightExpr;
    private Expression<String> fillExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        idExpr = (Expression<String>) expressions[0];
        menuExpr = (Expression<ScriptMenu>) expressions[1];
        widthExpr = (Expression<Integer>) expressions[2];
        heightExpr = (Expression<Integer>) expressions[3];
        fillExpr = (Expression<String>) expressions[4];
        return true;
    }

    @Override
    protected void execute(Event event) {
        ScriptMenu menu = menuExpr.getSingle(event);
        String id = idExpr.getSingle(event);
        Integer width = widthExpr.getSingle(event), height = heightExpr.getSingle(event);
        if (menu == null || id == null || width == null || height == null) return;
        try {
            menu.addSolidRect(id, width, height, fillExpr == null ? null : fillExpr.getSingle(event));
        } catch (IllegalArgumentException ex) {
            error(ex.getMessage());
        }
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "add dialogapi solid rect " + idExpr.toString(event, debug) + " to " + menuExpr.toString(event, debug);
    }
}
