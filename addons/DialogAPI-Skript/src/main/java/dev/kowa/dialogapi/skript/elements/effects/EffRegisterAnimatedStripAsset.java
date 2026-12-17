package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.skript.DialogSkriptService;
import dev.kowa.dialogapi.skript.model.ScriptAsset;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

@Name("Register DialogAPI Animated Strip Asset")
@Description("Registers a horizontal or grid strip PNG as numbered animation frames <prefix>_0, <prefix>_1, and so on. Relative paths resolve from the script file's folder.")
@Since("1.0.0")
public class EffRegisterAnimatedStripAsset extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffRegisterAnimatedStripAsset.class)
            .supplier(EffRegisterAnimatedStripAsset::new)
            .addPattern("register [a] dialogapi animated strip [named] %string% from [file] %string% with frame size %integer% x %integer%")
            .build());
    }

    private Expression<String> prefixExpr, pathExpr;
    private Expression<Integer> frameWidthExpr, frameHeightExpr;
    private @Nullable Path scriptDirectory;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        prefixExpr = (Expression<String>) expressions[0];
        pathExpr = (Expression<String>) expressions[1];
        frameWidthExpr = (Expression<Integer>) expressions[2];
        frameHeightExpr = (Expression<Integer>) expressions[3];
        scriptDirectory = EffectSupport.scriptDirectory(this);
        return true;
    }

    @Override
    protected void execute(Event event) {
        DialogSkriptService service = DialogSkriptService.get();
        if (service == null) { error("DialogAPI-skript is not enabled."); return; }
        String prefix = prefixExpr.getSingle(event), rawPath = pathExpr.getSingle(event);
        Integer frameWidth = frameWidthExpr.getSingle(event), frameHeight = frameHeightExpr.getSingle(event);
        if (prefix == null || rawPath == null || frameWidth == null || frameHeight == null) return;
        if (frameWidth < 1 || frameHeight < 1) {
            error("Animated strip frame size must be positive, got: " + frameWidth + "x" + frameHeight);
            return;
        }
        Path file;
        try {
            file = DialogSkriptService.resolveAssetPath(scriptDirectory, rawPath);
        } catch (IllegalArgumentException ex) {
            error("Invalid DialogAPI asset path: " + ex.getMessage());
            return;
        }
        if (!Files.isRegularFile(file)) { error("DialogAPI asset file not found: " + file); return; }
        service.registerAsset(new ScriptAsset.AnimatedStrip(prefix.trim().toLowerCase(Locale.ROOT), file, frameWidth, frameHeight));
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "register dialogapi animated strip " + prefixExpr.toString(event, debug) + " from " + pathExpr.toString(event, debug);
    }
}
