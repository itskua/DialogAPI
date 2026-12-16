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

import java.util.Locale;

@Name("DialogAPI Menu Exists")
@Description("Checks whether a DialogAPI menu with the given ID is loaded, whether from YAML or a registered script menu.")
@Since("1.0.0")
public class CondDialogMenuExists extends Condition {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.CONDITION, SyntaxInfo.builder(CondDialogMenuExists.class)
            .supplier(CondDialogMenuExists::new)
            .addPatterns(
                "[the] dialogapi menu %string% exists",
                "[the] dialogapi menu %string% (does not exist|doesn't exist)"
            )
            .build());
    }

    private Expression<String> menuId;
    private boolean negated;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        menuId = (Expression<String>) expressions[0];
        negated = matchedPattern == 1;
        return true;
    }

    @Override
    public boolean check(Event event) {
        if (!DialogAPI.isAvailable()) return negated;
        String id = menuId.getSingle(event);
        boolean exists = id != null && DialogAPI.engine().menuIds().contains(id.trim().toLowerCase(Locale.ROOT));
        return exists ^ negated;
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "dialogapi menu " + menuId.toString(event, debug) + (negated ? " does not exist" : " exists");
    }
}
