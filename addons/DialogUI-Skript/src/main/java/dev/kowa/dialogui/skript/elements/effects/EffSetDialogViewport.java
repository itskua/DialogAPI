package dev.kowa.dialogui.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogui.DialogUI;
import dev.kowa.dialogui.api.DialogViewport;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Set DialogUI Viewport")
@Description("Sets or toggles the DialogUI viewport preset (compact or wide) for one or more players.")
@Since("2.0.0")
public class EffSetDialogViewport extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSetDialogViewport.class)
            .supplier(EffSetDialogViewport::new)
            .addPatterns(
                "set [the] dialogui viewport [preset] of %players% to %string%",
                "toggle [the] dialogui viewport [preset] of %players%"
            )
            .build());
    }

    private Expression<Player> playersExpr;
    private Expression<String> viewportExpr;
    private boolean toggle;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        playersExpr = (Expression<Player>) expressions[0];
        toggle = matchedPattern == 1;
        if (!toggle) viewportExpr = (Expression<String>) expressions[1];
        return true;
    }

    @Override
    protected void execute(Event event) {
        if (!DialogUI.isAvailable()) { error("DialogUI is not available."); return; }
        if (toggle) {
            for (Player player : playersExpr.getArray(event)) DialogUI.engine().toggleViewport(player);
            return;
        }
        String raw = viewportExpr.getSingle(event);
        if (raw == null) return;
        DialogViewport viewport = DialogViewport.parseOrNull(raw);
        if (viewport == null) {
            error("Invalid dialogui viewport preset '" + raw + "'. Expected 'compact' or 'wide'.");
            return;
        }
        for (Player player : playersExpr.getArray(event)) DialogUI.engine().setViewport(player, viewport);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        if (toggle) return "toggle dialogui viewport of " + playersExpr.toString(event, debug);
        return "set dialogui viewport of " + playersExpr.toString(event, debug) + " to " + viewportExpr.toString(event, debug);
    }
}
