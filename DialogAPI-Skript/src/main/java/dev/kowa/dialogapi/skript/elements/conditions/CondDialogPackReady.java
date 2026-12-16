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

@Name("DialogAPI Pack Ready")
@Description("Checks whether the DialogAPI resource pack has finished building.")
@Since("1.0.0")
public class CondDialogPackReady extends Condition {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.CONDITION, SyntaxInfo.builder(CondDialogPackReady.class)
            .supplier(CondDialogPackReady::new)
            .addPatterns(
                "[the] dialogapi [resource] pack is ready",
                "[the] dialogapi [resource] pack is (not ready|unready)"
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
        return (DialogAPI.isAvailable() && DialogAPI.isPackReady()) ^ negated;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "dialogapi resource pack is " + (negated ? "not " : "") + "ready";
    }
}
