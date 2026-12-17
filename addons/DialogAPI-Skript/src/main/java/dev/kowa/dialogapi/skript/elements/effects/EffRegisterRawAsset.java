package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Effect;
import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SkriptParser.ParseResult;
import ch.njol.util.Kleenean;
import dev.kowa.dialogapi.pack.PackIO;
import dev.kowa.dialogapi.skript.DialogSkriptService;
import dev.kowa.dialogapi.skript.model.ScriptAsset;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.registration.SyntaxInfo;
import org.skriptlang.skript.registration.SyntaxRegistry;

import java.nio.file.Files;
import java.nio.file.Path;

@Name("Register DialogAPI Raw Pack File")
@Description("Copies a local file into the DialogAPI resource pack at an explicit pack path such as assets/minecraft/textures/gui/custom.png. Relative source paths resolve from the script file's folder.")
@Since("1.0.0")
public class EffRegisterRawAsset extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffRegisterRawAsset.class)
            .supplier(EffRegisterRawAsset::new)
            .addPattern("register [a] dialogapi raw file %string% from [file] %string%")
            .build());
    }

    private Expression<String> packPathExpr, sourcePathExpr;
    private @Nullable Path scriptDirectory;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        packPathExpr = (Expression<String>) expressions[0];
        sourcePathExpr = (Expression<String>) expressions[1];
        scriptDirectory = EffectSupport.scriptDirectory(this);
        return true;
    }

    @Override
    protected void execute(Event event) {
        DialogSkriptService service = DialogSkriptService.get();
        if (service == null) { error("DialogAPI-skript is not enabled."); return; }
        String packPath = packPathExpr.getSingle(event), rawSource = sourcePathExpr.getSingle(event);
        if (packPath == null || rawSource == null) return;
        String validated;
        try {
            validated = PackIO.validateZipPath(packPath);
        } catch (RuntimeException ex) {
            error("Invalid DialogAPI pack path: " + ex.getMessage());
            return;
        }
        Path file;
        try {
            file = DialogSkriptService.resolveAssetPath(scriptDirectory, rawSource);
        } catch (IllegalArgumentException ex) {
            error("Invalid DialogAPI asset path: " + ex.getMessage());
            return;
        }
        if (!Files.isRegularFile(file)) { error("DialogAPI asset file not found: " + file); return; }
        service.registerAsset(new ScriptAsset.RawFile(validated, file));
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "register dialogapi raw file " + packPathExpr.toString(event, debug) + " from " + sourcePathExpr.toString(event, debug);
    }
}
