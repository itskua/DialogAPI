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

@Name("Send DialogAPI Resource Pack")
@Description("Sends the current DialogAPI resource pack to one or more players through the active pack host.")
@Since("1.0.0")
public class EffSendDialogPack extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffSendDialogPack.class)
            .supplier(EffSendDialogPack::new)
            .addPattern("send [the] dialogapi [resource] pack to %players%")
            .build());
    }

    private Expression<Player> playersExpr;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        playersExpr = (Expression<Player>) expressions[0];
        return true;
    }

    @Override
    protected void execute(Event event) {
        if (!DialogAPI.isAvailable()) { error("DialogAPI is not available."); return; }
        for (Player player : playersExpr.getArray(event)) DialogAPI.sendPack(player);
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "send dialogapi resource pack to " + playersExpr.toString(event, debug);
    }
}
