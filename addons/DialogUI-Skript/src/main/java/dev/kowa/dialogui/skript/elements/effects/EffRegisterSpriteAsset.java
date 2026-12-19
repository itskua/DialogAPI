package dev.kowa.dialogui.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogui.skript.DialogSkriptService;
import dev.kowa.dialogui.skript.model.ScriptAsset;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

import java.nio.file.Files;
import java.nio.file.Path;

@Name("Register DialogUI Sprite Asset")
@Description("Registers a PNG file as a DialogUI sprite. Relative paths resolve from the script file's folder. Images up to 24x24 become icons; larger images become standalone sprites.")
@Since("1.0.0")
public class EffRegisterSpriteAsset extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffRegisterSpriteAsset.class)
            .supplier(EffRegisterSpriteAsset::new)
            .addPattern("register [a] dialogui sprite [named] %string% from [file] %string%")
            .build());
    }

    private Expression<String> idExpr, pathExpr;
    private @Nullable Path scriptDirectory;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        idExpr = (Expression<String>) expressions[0];
        pathExpr = (Expression<String>) expressions[1];
        scriptDirectory = EffectSupport.scriptDirectory(this);
        return true;
    }

    @Override
    protected void execute(Event event) {
        DialogSkriptService service = DialogSkriptService.get();
        if (service == null) { error("DialogUI-Skript is not enabled."); return; }
        String id = idExpr.getSingle(event), rawPath = pathExpr.getSingle(event);
        if (id == null || rawPath == null) return;
        Path file;
        try {
            file = DialogSkriptService.resolveAssetPath(scriptDirectory, rawPath);
        } catch (IllegalArgumentException ex) {
            error("Invalid DialogUI asset path: " + ex.getMessage());
            return;
        }
        if (!Files.isRegularFile(file)) { error("DialogUI asset file not found: " + file); return; }
        service.registerAsset(new ScriptAsset.Sprite(id.trim().toLowerCase(java.util.Locale.ROOT), file));
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "register dialogui sprite " + idExpr.toString(event, debug) + " from " + pathExpr.toString(event, debug);
    }
}
