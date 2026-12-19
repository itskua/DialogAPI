package dev.kowa.dialogui.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogui.DialogUI;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

@Name("Rebuild or Reload DialogUI")
@Description("Rebuilds the DialogUI resource pack and menus, or reloads the full DialogUI configuration and pack.")
@Since("1.0.0")
public class EffPackControl extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffPackControl.class)
            .supplier(EffPackControl::new)
            .addPatterns(
                "rebuild [the] dialogui [resource] pack",
                "reload [the] dialogui [menus and pack]"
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
        if (!DialogUI.isAvailable()) { error("DialogUI is not available."); return; }
        if (reloadAll) DialogUI.engine().reloadAll();
        else DialogUI.rebuildPack();
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return reloadAll ? "reload dialogui menus and pack" : "rebuild dialogui resource pack";
    }
}
