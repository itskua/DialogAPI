package dev.kowa.dialogapi.skript.elements.effects;

import ch.njol.skript.lang.Expression;
import ch.njol.skript.lang.SyntaxElement;
import org.bukkit.event.Event;
import org.jetbrains.annotations.Nullable;
import org.skriptlang.skript.lang.script.Script;

import java.io.File;
import java.nio.file.Path;

final class EffectSupport {

    private EffectSupport() {}

    static @Nullable String text(@Nullable Expression<?> expression, Event event) {
        if (expression == null) return null;
        Object value = expression.getSingle(event);
        return value == null ? null : String.valueOf(value);
    }

    static @Nullable Path scriptDirectory(SyntaxElement element) {
        try {
            Script script = element.getParser().getCurrentScript();
            File file = script.getConfig().getFile();
            return file == null ? null : file.toPath().toAbsolutePath().getParent();
        } catch (Throwable ignored) {
            return null;
        }
    }
}
