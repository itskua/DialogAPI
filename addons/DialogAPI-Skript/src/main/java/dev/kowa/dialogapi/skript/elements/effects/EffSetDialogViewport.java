package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.DialogAPI;
import dev.kowa.dialogapi.api.DialogViewport;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Set DialogAPI Viewport")
@Description("Sets or toggles the DialogAPI viewport preset (compact or wide) for one or more players.")
@Since("2.0.0")
public class EffSetDialogViewport extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSetDialogViewport.class)
            .supplier(EffSetDialogViewport::new)
            .addPatterns(
                "set [the] dialogapi viewport [preset] of %players% to %string%",
                "toggle [the] dialogapi viewport [preset] of %players%"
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
        if (!DialogAPI.isAvailable()) { error("DialogAPI is not available."); return; }
        if (toggle) {
            for (Player player : playersExpr.getArray(event)) DialogAPI.engine().toggleViewport(player);
            return;
        }
        String raw = viewportExpr.getSingle(event);
        if (raw == null) return;
        DialogViewport viewport = DialogViewport.parseOrNull(raw);
        if (viewport == null) {
            error("Invalid dialogapi viewport preset '" + raw + "'. Expected 'compact' or 'wide'.");
            return;
        }
        for (Player player : playersExpr.getArray(event)) DialogAPI.engine().setViewport(player, viewport);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        if (toggle) return "toggle dialogapi viewport of " + playersExpr.toString(event, debug);
        return "set dialogapi viewport of " + playersExpr.toString(event, debug) + " to " + viewportExpr.toString(event, debug);
    }
}
