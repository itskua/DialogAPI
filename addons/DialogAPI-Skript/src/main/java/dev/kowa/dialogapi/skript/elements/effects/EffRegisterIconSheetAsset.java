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
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

@Name("Register DialogAPI Icon Sheet Asset")
@Description("Registers a PNG icon sheet as a DialogAPI sprite sheet. Relative paths resolve from the script file's folder.")
@Since("1.0.0")
public class EffRegisterIconSheetAsset extends Effect {

    public static void register(SyntaxRegistry registry) {
        registry.register(SyntaxRegistry.EFFECT, SyntaxInfo.builder(EffRegisterIconSheetAsset.class)
            .supplier(EffRegisterIconSheetAsset::new)
            .addPattern("register [a] dialogapi icon sheet from [file] %string% with cell size %integer% x %integer% named %strings%")
            .build());
    }

    private Expression<String> pathExpr, namesExpr;
    private Expression<Integer> cellWidthExpr, cellHeightExpr;
    private @Nullable Path scriptDirectory;

    @Override
    @SuppressWarnings("unchecked")
    public boolean init(Expression<?>[] expressions, int matchedPattern, Kleenean isDelayed, ParseResult parseResult) {
        pathExpr = (Expression<String>) expressions[0];
        cellWidthExpr = (Expression<Integer>) expressions[1];
        cellHeightExpr = (Expression<Integer>) expressions[2];
        namesExpr = (Expression<String>) expressions[3];
        scriptDirectory = EffectSupport.scriptDirectory(this);
        return true;
    }

    @Override
    protected void execute(Event event) {
        DialogSkriptService service = DialogSkriptService.get();
        if (service == null) { error("DialogAPI-skript is not enabled."); return; }
        String rawPath = pathExpr.getSingle(event);
        Integer cellWidth = cellWidthExpr.getSingle(event), cellHeight = cellHeightExpr.getSingle(event);
        String[] names = namesExpr.getArray(event);
        if (rawPath == null || cellWidth == null || cellHeight == null || names.length == 0) return;
        if (cellWidth < 1 || cellWidth > 24 || cellHeight < 1 || cellHeight > 24) {
            error("Icon sheet cell size must be between 1 and 24, got: " + cellWidth + "x" + cellHeight);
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
        List<String> ids = Arrays.stream(names).map(name -> name.trim().toLowerCase(Locale.ROOT)).toList();
        service.registerAsset(new ScriptAsset.IconSheet(file, cellWidth, cellHeight, ids));
    }

    @Override
    public String toString(@Nullable Event event, boolean debug) {
        return "register dialogapi icon sheet from " + pathExpr.toString(event, debug);
    }
}
