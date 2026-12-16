package dev.kowa.dialogapi.skript.elements.expressions;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.DialogAPI;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("DialogAPI Menu IDs")
@Description("Returns the IDs of every menu known to DialogAPI, including YAML files and registered script menus.")
@Since("1.0.0")
public class ExprDialogMenuIds extends SimpleExpression<String> {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprDialogMenuIds.class, String.class)
            .supplier(ExprDialogMenuIds::new)
            .addPatterns("[the] dialogapi menu ids", "[all [of] the] dialogapi menus")
            .build());
    }

    @Override
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        return true;
    }

    @Override
    protected String[] get(Event event) {
        if (!DialogAPI.isAvailable()) return new String[0];
        return DialogAPI.engine().menuIds().toArray(String[]::new);
    }

    @Override
    public boolean isSingle() { return false; }

    @Override
    public Class<? extends String> getReturnType() { return String.class; }

    @Override
    public String toString(@Nullable Event event, boolean debug) { return "dialogapi menu ids"; }
}
