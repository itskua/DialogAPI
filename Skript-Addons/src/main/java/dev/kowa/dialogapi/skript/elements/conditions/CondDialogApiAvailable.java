package dev.kowa.dialogapi.skript.elements.conditions;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Condition;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.DialogAPI;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("DialogAPI Available")
@Description("Checks whether the DialogAPI engine is loaded and available.")
@Since("1.0.0")
public class CondDialogApiAvailable extends Condition {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.CONDITION, SyntaxInfo.builder(CondDialogApiAvailable.class)
            .supplier(CondDialogApiAvailable::new)
            .addPatterns(
                "[the] dialogapi [plugin] is (available|loaded)",
                "[the] dialogapi [plugin] is (not available|unavailable|not loaded)"
            )
            .build());
    }

    private boolean negated;

    @Override
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        negated = matchedPattern == 1;
        return true;
    }

    @Override
    public boolean check(Event event) {
        return DialogAPI.isAvailable() ^ negated;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "dialogapi is " + (negated ? "not " : "") + "available";
    }
}
