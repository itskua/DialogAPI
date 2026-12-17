package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.DialogAPI;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Set DialogAPI Theme")
@Description("Sets or resets the DialogAPI theme preset for one or more players.")
@Since("2.2.0")
public class EffSetDialogTheme extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSetDialogTheme.class)
            .supplier(EffSetDialogTheme::new)
            .addPatterns(
                "(set|switch|change) [the] dialogapi theme [preset] of %players% to %string%",
                "(set|switch|change) %players%'s dialogapi theme [preset] to %string%",
                "reset [the] dialogapi theme [preset] of %players%",
                "reset %players%'s dialogapi theme [preset]"
            )
            .build());
    }

    private Expression<Player> playersExpr;
    private Expression<String> themeIdExpr;
    private boolean reset;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        playersExpr = (Expression<Player>) expressions[0];
        reset = matchedPattern >= 2;
        if (!reset) themeIdExpr = (Expression<String>) expressions[1];
        return true;
    }

    @Override
    protected void execute(Event event) {
        if (!DialogAPI.isAvailable()) { error("DialogAPI is not available."); return; }
        if (reset) {
            for (Player player : playersExpr.getArray(event)) DialogAPI.engine().resetTheme(player);
            return;
        }
        String themeId = themeIdExpr.getSingle(event);
        if (themeId == null || themeId.isBlank()) return;
        for (Player player : playersExpr.getArray(event)) DialogAPI.engine().setTheme(player, themeId);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        if (reset) return "reset dialogapi theme of " + playersExpr.toString(event, debug);
        return "set dialogapi theme of " + playersExpr.toString(event, debug) + " to " + themeIdExpr.toString(event, debug);
    }
}
