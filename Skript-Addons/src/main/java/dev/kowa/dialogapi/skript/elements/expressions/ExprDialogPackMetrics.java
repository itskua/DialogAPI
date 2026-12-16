package dev.kowa.dialogapi.skript.elements.expressions;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.DialogAPI;
import dev.kowa.dialogapi.api.DialogEngine;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("DialogAPI Pack Size")
@Description("Returns the number of files or the ZIP size in bytes of the active DialogAPI resource pack.")
@Since("1.0.0")
public class ExprDialogPackMetrics extends SimpleExpression<Number> {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprDialogPackMetrics.class, Number.class)
            .supplier(ExprDialogPackMetrics::new)
            .addPatterns(
                "[the] dialogapi [resource] pack size [in bytes]",
                "[the] dialogapi [resource] pack zip size [in bytes]",
                "[the] dialogapi [resource] pack file count"
            )
            .build());
    }

    private int kind;

    @Override
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        kind = matchedPattern;
        return true;
    }

    @Override
    protected Number @Nullable [] get(Event event) {
        if (!DialogAPI.isAvailable()) return null;
        DialogEngine.PackInfo info = DialogAPI.packInfo();
        return new Number[]{kind == 2 ? info.fileCount() : info.zipBytes()};
    }

    @Override
    public boolean isSingle() { return true; }

    @Override
    public Class<? extends Number> getReturnType() { return Number.class; }

    @Override
    public String toString(@Nullable Event event, boolean debug) { return "dialogapi pack size"; }
}
