package dev.kowa.dialogui.skript.elements.expressions;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.skript.lang.util.SimpleExpression;
import ch.njol.util.Kleenean;
import dev.kowa.dialogui.DialogUI;
import dev.kowa.dialogui.api.DialogEngine;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("DialogUI Pack Info")
@Description("Returns information about the active DialogUI resource pack, including its SHA-1 hash, host summary, file count, and ZIP size in bytes.")
@Since("1.0.0")
public class ExprDialogPackInfo extends SimpleExpression<String> {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EXPRESSION, SyntaxInfo.Expression.builder(ExprDialogPackInfo.class, String.class)
            .supplier(ExprDialogPackInfo::new)
            .addPatterns(
                "[the] dialogui [resource] pack sha1",
                "[the] dialogui [resource] pack hash",
                "[the] dialogui [resource] pack host",
                "[the] dialogui [resource] pack host summary"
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
        if (!DialogUI.isAvailable()) return null;
        DialogEngine.PackInfo info = DialogUI.packInfo();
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
    public String toString(@Nullable Event event, boolean debug) { return "dialogui pack info"; }
}
