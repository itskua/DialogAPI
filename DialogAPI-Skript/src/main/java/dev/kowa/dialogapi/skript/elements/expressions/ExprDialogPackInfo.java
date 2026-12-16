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

@Name("DialogAPI Pack Info")
@Description("Returns information about the active DialogAPI resource pack, including its SHA-1 hash, host summary, file count, and ZIP size in bytes.")
@Since("1.0.0")
public class ExprDialogPackInfo extends SimpleExpression<String> {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprDialogPackInfo.class, String.class)
            .supplier(ExprDialogPackInfo::new)
            .addPatterns(
                "[the] dialogapi [resource] pack sha1",
                "[the] dialogapi [resource] pack hash",
                "[the] dialogapi [resource] pack host",
                "[the] dialogapi [resource] pack host summary"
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
    protected String @Nullable [] get(Event event) {
        if (!DialogAPI.isAvailable()) return null;
        DialogEngine.PackInfo info = DialogAPI.packInfo();
        return switch (kind) {
            case 0, 1 -> new String[]{info.sha1Hex()};
            case 2 -> new String[]{info.hostId()};
            default -> new String[]{info.hostSummary()};
        };
    }

    @Override
    public boolean isSingle() { return true; }

    @Override
    public Class<? extends String> getReturnType() { return String.class; }

    @Override
    public String toString(@Nullable Event event, boolean debug) { return "dialogapi pack info"; }
}
