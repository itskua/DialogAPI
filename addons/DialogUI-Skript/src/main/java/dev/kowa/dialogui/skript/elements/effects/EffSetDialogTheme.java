package dev.kowa.dialogui.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogui.DialogUI;
import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Set DialogUI Theme")
@Description("Sets or resets the DialogUI theme preset for one or more players.")
@Since("2.2.0")
public class EffSetDialogTheme extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSetDialogTheme.class)
            .supplier(EffSetDialogTheme::new)
            .addPatterns(
                "(set|switch|change) [the] dialogui theme [preset] of %players% to %string%",
                "(set|switch|change) %players%'s dialogui theme [preset] to %string%",
                "reset [the] dialogui theme [preset] of %players%",
                "reset %players%'s dialogui theme [preset]"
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
        if (!DialogUI.isAvailable()) { error("DialogUI is not available."); return; }
        if (reset) {
            for (Player player : playersExpr.getArray(event)) DialogUI.engine().resetTheme(player);
            return;
        }
        String themeId = themeIdExpr.getSingle(event);
        if (themeId == null || themeId.isBlank()) return;
        for (Player player : playersExpr.getArray(event)) DialogUI.engine().setTheme(player, themeId);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        if (reset) return "reset dialogui theme of " + playersExpr.toString(event, debug);
        return "set dialogui theme of " + playersExpr.toString(event, debug) + " to " + themeIdExpr.toString(event, debug);
    }
}
