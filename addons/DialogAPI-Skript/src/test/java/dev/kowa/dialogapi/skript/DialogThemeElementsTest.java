package dev.kowa.dialogapi.skript;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import ch.njol.skript.lang.Expression;
import dev.kowa.dialogapi.skript.elements.effects.EffSetDialogTheme;
import dev.kowa.dialogapi.skript.elements.expressions.ExprDialogTheme;
import dev.kowa.dialogapi.skript.elements.expressions.ExprDialogThemes;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class DialogThemeElementsTest {

    @Test
    void elementsDeclareDocumentationMetadata() {
        assertNotNull(ExprDialogTheme.class.getAnnotation(Name.class));
        assertNotNull(ExprDialogTheme.class.getAnnotation(Description.class));
        assertNotNull(ExprDialogTheme.class.getAnnotation(Since.class));
        assertNotNull(ExprDialogThemes.class.getAnnotation(Name.class));
        assertNotNull(ExprDialogThemes.class.getAnnotation(Description.class));
        assertNotNull(ExprDialogThemes.class.getAnnotation(Since.class));
        assertNotNull(EffSetDialogTheme.class.getAnnotation(Name.class));
        assertNotNull(EffSetDialogTheme.class.getAnnotation(Description.class));
        assertNotNull(EffSetDialogTheme.class.getAnnotation(Since.class));
    }

    @Test
    void themeExpressionUsesSinglePlayerErgonomics() throws Exception {
        ExprDialogTheme expr = new ExprDialogTheme();
        assertTrue(expr.isSingle(), "Uninitialised expression should behave as single");

        Field players = ExprDialogTheme.class.getDeclaredField("players");
        players.setAccessible(true);

        players.set(expr, playerExpression(true));
        assertTrue(expr.isSingle(), "Single-player expression should be single");

        players.set(expr, playerExpression(false));
        assertFalse(expr.isSingle(), "Multi-player expression should not be single");
    }

    @Test
    void themesExpressionIsNotSingle() {
        assertFalse(new ExprDialogThemes().isSingle());
    }

    @Test
    void moduleRegistersThemeElementsAndPatterns() throws IOException {
        String module = classConstantStrings(DialogSkriptModule.class);
        assertTrue(module.contains("ExprDialogTheme"), "DialogSkriptModule must register ExprDialogTheme");
        assertTrue(module.contains("ExprDialogThemes"), "DialogSkriptModule must register ExprDialogThemes");
        assertTrue(module.contains("EffSetDialogTheme"), "DialogSkriptModule must register EffSetDialogTheme");

        String themeExpr = classConstantStrings(ExprDialogTheme.class);
        assertTrue(themeExpr.contains("[the] dialogapi theme [preset] of %players%"));
        assertTrue(themeExpr.contains("%players%'s dialogapi theme [preset]"));
        assertTrue(themeExpr.contains("theme"));
        assertTrue(themeExpr.contains("id"));

        String themesExpr = classConstantStrings(ExprDialogThemes.class);
        assertTrue(themesExpr.contains("[all] [available] dialogapi themes"));
        assertTrue(themesExpr.contains("[the] registered dialogapi themes"));
        assertTrue(themesExpr.contains("themes"));
        assertTrue(themesExpr.contains("ids"));

        String effect = classConstantStrings(EffSetDialogTheme.class);
        assertTrue(effect.contains("(set|switch|change) [the] dialogapi theme [preset] of %players% to %string%"));
        assertTrue(effect.contains("(set|switch|change) %players%'s dialogapi theme [preset] to %string%"));
        assertTrue(effect.contains("reset [the] dialogapi theme [preset] of %players%"));
        assertTrue(effect.contains("reset %players%'s dialogapi theme [preset]"));
        assertTrue(effect.contains("setTheme"));
        assertTrue(effect.contains("resetTheme"));
    }

    @SuppressWarnings("unchecked")
    private static Expression<org.bukkit.entity.Player> playerExpression(boolean single) {
        return (Expression<org.bukkit.entity.Player>) Proxy.newProxyInstance(
            Expression.class.getClassLoader(),
            new Class<?>[]{Expression.class},
            (proxy, method, args) -> {
                if (method.getName().equals("isSingle")) return single;
                Class<?> returnType = method.getReturnType();
                if (returnType == boolean.class) return false;
                return null;
            });
    }

    private static String classConstantStrings(Class<?> type) throws IOException {
        String resource = "/" + type.getName().replace('.', '/') + ".class";
        try (InputStream in = type.getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled class resource " + resource);
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }
}
