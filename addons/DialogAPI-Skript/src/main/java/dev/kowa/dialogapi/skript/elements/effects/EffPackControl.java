package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.DialogAPI;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Rebuild or Reload DialogAPI")
@Description("Rebuilds the DialogAPI resource pack and menus, or reloads the full DialogAPI configuration and pack.")
@Since("1.0.0")
public class EffPackControl extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffPackControl.class)
            .supplier(EffPackControl::new)
            .addPatterns(
                "rebuild [the] dialogapi [resource] pack",
                "reload [the] dialogapi [menus and pack]"
            )
            .build());
    }

    private boolean reloadAll;

    @Override
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        reloadAll = matchedPattern == 1;
        return true;
    }

    @Override
    protected void execute(Event event) {
        if (!DialogAPI.isAvailable()) { error("DialogAPI is not available."); return; }
        if (reloadAll) DialogAPI.engine().reloadAll();
        else DialogAPI.rebuildPack();
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return reloadAll ? "reload dialogapi menus and pack" : "rebuild dialogapi resource pack";
    }
}
