package dev.kowa.dialogapi.skript;

import ch.njol.skript.doc.Description;
import ch.njol.skript.doc.Name;
import ch.njol.skript.doc.Since;
import dev.kowa.dialogapi.api.DialogViewport;
import dev.kowa.dialogapi.skript.elements.effects.EffSetDialogViewport;
import dev.kowa.dialogapi.skript.elements.expressions.ExprDialogViewport;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

class DialogViewportElementsTest {

    @Test
    void parsesOnlySupportedViewportPresets() {
        assertEquals(DialogViewport.COMPACT, DialogViewport.parseOrNull("compact"));
        assertEquals(DialogViewport.COMPACT, DialogViewport.parseOrNull("  COMPACT  "));
        assertEquals(DialogViewport.WIDE, DialogViewport.parseOrNull("wide"));
        assertEquals(DialogViewport.WIDE, DialogViewport.parseOrNull("Wide"));
        assertEquals("compact", DialogViewport.COMPACT.id());
        assertEquals("wide", DialogViewport.WIDE.id());
        assertNull(DialogViewport.parseOrNull("large"));
        assertNull(DialogViewport.parseOrNull("invalid"));
        assertNull(DialogViewport.parseOrNull(""));
        assertNull(DialogViewport.parseOrNull(null));
    }

    @Test
    void elementsDeclareDocumentationMetadata() {
        assertNotNull(ExprDialogViewport.class.getAnnotation(Name.class));
        assertNotNull(ExprDialogViewport.class.getAnnotation(Description.class));
        assertNotNull(ExprDialogViewport.class.getAnnotation(Since.class));
        assertNotNull(EffSetDialogViewport.class.getAnnotation(Name.class));
        assertNotNull(EffSetDialogViewport.class.getAnnotation(Description.class));
        assertNotNull(EffSetDialogViewport.class.getAnnotation(Since.class));
    }

    @Test
    void moduleRegistersViewportElementsAndPatterns() throws IOException {
        String module = classConstantStrings(DialogSkriptModule.class);
        assertTrue(module.contains("ExprDialogViewport"), "DialogSkriptModule must register ExprDialogViewport");
        assertTrue(module.contains("EffSetDialogViewport"), "DialogSkriptModule must register EffSetDialogViewport");

        String expr = classConstantStrings(ExprDialogViewport.class);
        assertTrue(expr.contains("[the] dialogapi viewport [preset] of %players%"));
        assertTrue(expr.contains("%players%'s dialogapi viewport [preset]"));

        String eff = classConstantStrings(EffSetDialogViewport.class);
        assertTrue(eff.contains("set [the] dialogapi viewport [preset] of %players% to %string%"));
        assertTrue(eff.contains("toggle [the] dialogapi viewport [preset] of %players%"));
    }

    private static String classConstantStrings(Class<?> type) throws IOException {
        String resource = "/" + type.getName().replace('.', '/') + ".class";
        try (InputStream in = type.getResourceAsStream(resource)) {
            assertNotNull(in, "Missing compiled class resource " + resource);
            return new String(in.readAllBytes(), StandardCharsets.ISO_8859_1);
        }
    }
}
