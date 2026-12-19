package dev.kowa.dialogui.skript.elements.conditions;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Condition;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogui.DialogUI;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("DialogUI Available")
@Description("Checks whether the DialogUI engine is loaded and available.")
@Since("1.0.0")
public class CondDialogUiAvailable extends Condition {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.CONDITION, SyntaxInfo.builder(CondDialogUiAvailable.class)
            .supplier(CondDialogUiAvailable::new)
            .addPatterns(
                "[the] dialogui [plugin] is (available|loaded)",
                "[the] dialogui [plugin] is (not available|unavailable|not loaded)"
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
        return DialogUI.isAvailable() ^ negated;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "dialogui is " + (negated ? "not " : "") + "available";
    }
}
