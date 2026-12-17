package dev.kowa.dialogapi;

import dev.kowa.dialogapi.api.DialogViewport;
import dev.kowa.dialogapi.api.ThemePalette;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.menu.layout.LayoutCompiler;
import dev.kowa.dialogapi.menu.layout.PartialExpander;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.dialogapi.platform.PaperDialogPlatform;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** Wave 4A tests for partial expansion, responsive auto-layout compilation, and themed layout primitives. */
class DialogLayoutAndPartialsTest {

    // ---------- PartialExpander ----------

    @Test
    void partialsDirectoryLocalTemplatesParamsWithAliasesAndTypedSubstitution(@TempDir Path tmpDir) throws Exception {
        Path partialsDir = tmpDir.resolve("partials");
        Files.createDirectories(partialsDir);
        Files.writeString(partialsDir.resolve("badge.yml"), """
            id: badge
            elements:
              - type: text
                text: "{{label|Global}}"
                x: "{{x|4}}"
                y: "{{y|6}}"
            """);
        Files.writeString(partialsDir.resolve("pill.yml"), """
            elements:
              - type: box
                width: 40
                height: 12
            """);

        Map<String, List<Map<?, ?>>> global =
            PartialExpander.loadPartialsDirectory(partialsDir, Logger.getLogger("DialogLayoutAndPartialsTest"));
        assertEquals(Set.of("badge", "pill"), global.keySet(),
            "Global partials must load by declared id and filename fallback");
        assertEquals(1, global.get("badge").size());
        assertEquals("text", global.get("badge").get(0).get("type"));
        assertEquals(1, global.get("pill").size());
        assertEquals("box", global.get("pill").get(0).get("type"));

        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(new StringReader("""
            templates:
              greeting:
                elements:
                  - type: text
                    text: "Hello {{name|friend}}"
                    x: "{{x}}"
                    y: "{{y}}"
                    width: "{{w|120}}"
                    enabled: "{{enabled}}"
                    fallback: "{{unset|Default}}"
                    combined: "{{name}}/{{x}}"
              panel:
                - type: box
                  width: 80
                  height: 20
                - type: include
                  template: greeting
                  params:
                    name: "{{who}}"
                    x: "{{x}}"
                    y: "{{y}}"
                    enabled: "{{enabled}}"
            elements:
              - type: include
                template: panel
                with:
                  who: Ada
                  x: 12
                  y: 34
                  enabled: true
              - type: include
                partial: badge
                with:
                  label: GlobalBadge
                  x: 50
                  y: 60
              - type: include
                template: pill
            """));

        Map<String, List<Map<?, ?>>> local = PartialExpander.parseLocalTemplates(cfg.getConfigurationSection("templates"));
        assertEquals(Set.of("greeting", "panel"), local.keySet());
        List<Map<?, ?>> expanded = PartialExpander.expand(cfg.getMapList("elements"), local, global);
        assertEquals(4, expanded.size(), "Panel(box+greeting) + global badge + local include of global pill");

        Map<?, ?> box = expanded.get(0);
        assertEquals("box", box.get("type"));
        assertEquals(80, num(box, "width"));

        Map<?, ?> text = expanded.get(1);
        assertEquals("text", text.get("type"));
        assertEquals("Hello Ada", text.get("text"), "Nested include params propagate through panel into greeting");
        assertEquals(12, text.get("x"), "Whole-string numeric param must preserve Integer type");
        assertEquals(34, text.get("y"), "Whole-string numeric param must preserve Integer type");
        assertEquals("120", text.get("width"), "Missing numeric param with default resolves to the default");
        assertEquals(Boolean.TRUE, text.get("enabled"), "Whole-string boolean param must preserve Boolean type");
        assertEquals("Default", text.get("fallback"), "{{param|default}} substitution must apply default when absent");
        assertEquals("Ada/12", text.get("combined"), "Embedded placeholders become strings");

        Map<?, ?> badge = expanded.get(2);
        assertEquals("text", badge.get("type"));
        assertEquals("GlobalBadge", badge.get("text"));
        assertEquals(50, badge.get("x"));
        assertEquals(60, badge.get("y"));

        Map<?, ?> pill = expanded.get(3);
        assertEquals("box", pill.get("type"));
        assertEquals(40, num(pill, "width"));
        assertEquals(12, num(pill, "height"));
    }

    @Test
    void nestedIncludesExpandInsideColumnRowGridAndCardChildren() throws Exception {
        YamlConfiguration cfg = YamlConfiguration.loadConfiguration(new StringReader("""
            templates:
              leaf:
                elements:
                  - type: text
                    text: "{{label}}"
            elements:
              - type: column
                children:
                  - { type: include, template: leaf, params: { label: in-column } }
              - type: row
                children:
                  - { type: include, template: leaf, params: { label: in-row } }
              - type: grid
                columns-compact: 1
                children:
                  - { type: include, template: leaf, params: { label: in-grid } }
              - type: card
                title: Card
                children:
                  - { type: include, template: leaf, params: { label: in-card } }
            """));
        Map<String, List<Map<?, ?>>> local = PartialExpander.parseLocalTemplates(cfg.getConfigurationSection("templates"));
        List<Map<?, ?>> expanded = PartialExpander.expand(cfg.getMapList("elements"), local, Map.of());
        assertEquals(4, expanded.size());

        assertExpandedChildText(expanded.get(0), "column", "in-column");
        assertExpandedChildText(expanded.get(1), "row", "in-row");
        assertExpandedChildText(expanded.get(2), "grid", "in-grid");
        assertExpandedChildText(expanded.get(3), "card", "in-card");
    }

    private static void assertExpandedChildText(Map<?, ?> container, String type, String expectedText) {
        assertEquals(type, container.get("type"));
        Object rawChildren = container.get("children");
        assertInstanceOf(List.class, rawChildren, type + " children must be a list");
        List<?> children = (List<?>) rawChildren;
        assertEquals(1, children.size(), type + " include should expand to one leaf child");
        Map<?, ?> child = assertInstanceOf(Map.class, children.get(0));
        assertEquals("text", child.get("type"), type + " include must be replaced by leaf element");
        assertEquals(expectedText, child.get("text"));
    }

    @Test
    void includeCycleDepthLimitAndMissingTemplateThrow() {
        assertEquals(8, PartialExpander.MAX_INCLUDE_DEPTH);

        YamlConfiguration cycleCfg = YamlConfiguration.loadConfiguration(new StringReader("""
            templates:
              loop:
                - { type: include, template: loop }
            elements:
              - { type: include, template: loop }
            """));
        Map<String, List<Map<?, ?>>> cycleLocal =
            PartialExpander.parseLocalTemplates(cycleCfg.getConfigurationSection("templates"));
        IllegalArgumentException cycleEx = assertThrows(IllegalArgumentException.class,
            () -> PartialExpander.expand(cycleCfg.getMapList("elements"), cycleLocal, Map.of()));
        assertTrue(cycleEx.getMessage() != null && cycleEx.getMessage().contains("depth"),
            "Cycle must abort via MAX_INCLUDE_DEPTH: " + cycleEx.getMessage());

        // Exact nesting boundary: 8 include expansions succeed; 9 exceed MAX_INCLUDE_DEPTH.
        Map<String, List<Map<?, ?>>> boundary = new LinkedHashMap<>();
        for (int i = 0; i < 7; i++) {
            boundary.put("t" + i, List.of(map("type", "include", "template", "t" + (i + 1))));
        }
        boundary.put("t7", List.of(map("type", "text", "text", "ok")));
        List<Map<?, ?>> ok = PartialExpander.expand(
            List.of(map("type", "include", "template", "t0")), boundary, Map.of());
        assertEquals(1, ok.size());
        assertEquals("ok", ok.get(0).get("text"));

        Map<String, List<Map<?, ?>>> tooDeep = new LinkedHashMap<>(boundary);
        tooDeep.put("t7", List.of(map("type", "include", "template", "t8")));
        tooDeep.put("t8", List.of(map("type", "text", "text", "never")));
        assertThrows(IllegalArgumentException.class, () -> PartialExpander.expand(
            List.of(map("type", "include", "template", "t0")), tooDeep, Map.of()));

        YamlConfiguration missingCfg = YamlConfiguration.loadConfiguration(new StringReader("""
            elements:
              - { type: include, template: ghost }
            """));
        IllegalArgumentException missingEx = assertThrows(IllegalArgumentException.class,
            () -> PartialExpander.expand(missingCfg.getMapList("elements"), Map.of(), Map.of()));
        assertTrue(missingEx.getMessage() != null && missingEx.getMessage().contains("ghost"),
            "Missing template error should identify template name: " + missingEx.getMessage());

        assertThrows(IllegalArgumentException.class,
            () -> PartialExpander.expand(List.of(map("type", "include")), Map.of(), Map.of()));
    }

    // ---------- LayoutCompiler ----------

    @Test
    void columnStacksVerticallyWithPaddingGapAndSpacer() {
        Map<String, Object> column = map(
            "type", "column",
            "x", 10,
            "y", 20,
            "width", 200,
            "padding", 5,
            "gap", 4,
            "children", List.of(
                map("type", "button", "label", "A", "action", "a", "height", 20),
                map("type", "spacer", "height", 12),
                map("type", "button", "label", "B", "action", "b", "height", 18)));

        LayoutCompiler.CompiledLayout out = LayoutCompiler.compile(
            List.of(column), 348, 224, DialogViewport.COMPACT);
        assertEquals(2, out.elements().size(), "Spacer must not emit an element");

        Map<?, ?> first = out.elements().get(0);
        assertEquals(15, num(first, "x"), "x + padding.left");
        assertEquals(25, num(first, "y"), "y + padding.top");
        assertEquals(190, num(first, "width"), "width - left - right padding");
        assertEquals(20, num(first, "height"));

        Map<?, ?> second = out.elements().get(1);
        assertEquals(15, num(second, "x"));
        // y(20) + pad.top(5) + child(20) + gap(4) + spacer(12) + gap(4) = 65
        assertEquals(65, num(second, "y"), "Spacer + surrounding gaps advance the column cursor");
        assertEquals(190, num(second, "width"));
        assertEquals(18, num(second, "height"));

        assertEquals(83, out.contentBottomY(), "65 + 18 = 83");
    }

    @Test
    void rowFlexDistributionConservesExactWidthFlushRightAndAlignsCenter() {
        Map<String, Object> row = map(
            "type", "row",
            "x", 10,
            "y", 20,
            "width", 200,
            "height", 40,
            "padding", List.of(4, 0, 4, 0),
            "gap", 4,
            "align", "center",
            "children", List.of(
                map("type", "button", "label", "Fixed", "width", 40, "height", 10),
                map("type", "button", "label", "Flex1", "flex", 1, "height", 20),
                map("type", "button", "label", "Flex2", "flex", 2, "height", 10)));

        LayoutCompiler.CompiledLayout out = LayoutCompiler.compile(
            List.of(row), 348, 224, DialogViewport.COMPACT);
        assertEquals(3, out.elements().size());

        int[] expectedX = {10, 54, 109};
        int[] expectedWidth = {40, 51, 101};
        int[] expectedY = {35, 30, 35};
        int[] expectedHeight = {10, 20, 10};
        for (int i = 0; i < 3; i++) {
            Map<?, ?> child = out.elements().get(i);
            assertEquals(expectedX[i], num(child, "x"), "row child " + i + " x");
            assertEquals(expectedWidth[i], num(child, "width"), "row child " + i + " width");
            assertEquals(expectedY[i], num(child, "y"), "row child " + i + " centered y");
            assertEquals(expectedHeight[i], num(child, "height"), "row child " + i + " height");
        }

        int totalWidth = expectedWidth[0] + expectedWidth[1] + expectedWidth[2];
        int lastRight = expectedX[2] + expectedWidth[2];
        assertEquals(200, totalWidth + 2 * 4, "Flex widths + gaps must exactly equal row width");
        assertEquals(10 + 200, lastRight, "Last flex child must be flush right with zero 1px drift");
        assertEquals(210, lastRight);
    }

    @Test
    void responsiveGridUsesOneColumnCompactAndThreeColumnsWideWithZeroOverflow() {
        List<Map<?, ?>> children = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            children.add(map("type", "button", "label", "Cell" + i, "action", "cell_" + i));
        }
        Map<String, Object> grid = map(
            "type", "grid",
            "x", 8,
            "y", 10,
            "padding", 0,
            "gap", 6,
            "columns-compact", 1,
            "columns-wide", 3,
            "children", children);

        LayoutCompiler.CompiledLayout compact = LayoutCompiler.compile(
            List.of(grid), 348, 224, DialogViewport.COMPACT);
        assertEquals(6, compact.elements().size());
        int[] compactY = {10, 36, 62, 88, 114, 140};
        for (int i = 0; i < 6; i++) {
            Map<?, ?> el = compact.elements().get(i);
            assertEquals(8, num(el, "x"), "compact single column x");
            assertEquals(340, num(el, "width"), "compact single column width");
            assertEquals(compactY[i], num(el, "y"), "compact row " + i + " y");
            assertEquals(20, num(el, "height"));
            assertTrue(num(el, "x") + num(el, "width") <= 348,
                "compact grid child must not overflow 348px viewport");
        }

        LayoutCompiler.CompiledLayout wide = LayoutCompiler.compile(
            List.of(grid), 552, 288, DialogViewport.WIDE);
        assertEquals(6, wide.elements().size());
        int[] wideX = {8, 192, 375};
        int[] wideWidth = {178, 177, 177};
        int[] wideY = {10, 10, 10, 36, 36, 36};
        for (int i = 0; i < 6; i++) {
            Map<?, ?> el = wide.elements().get(i);
            int col = i % 3;
            assertEquals(wideX[col], num(el, "x"), "wide grid child " + i + " x");
            assertEquals(wideWidth[col], num(el, "width"), "wide grid child " + i + " width");
            assertEquals(wideY[i], num(el, "y"), "wide grid child " + i + " y");
            assertTrue(num(el, "x") + num(el, "width") <= 552,
                "wide grid child must not overflow 552px viewport");
        }
    }

    @Test
    void cardAutoHeightWrapsHeaderChildrenAndEmitsClickableHitbox() throws Exception {
        Map<String, Object> card = map(
            "type", "card",
            "x", 10,
            "y", 12,
            "width", 240,
            "padding", 8,
            "gap", 6,
            "title", "Title",
            "subtitle", "Subtitle",
            "action", "card_click",
            "tooltip", "Tip",
            "children", List.of(
                map("type", "text", "text", "Body"),
                map("type", "button", "label", "Go", "action", "go", "height", 20)));

        LayoutCompiler.CompiledLayout out = LayoutCompiler.compile(
            List.of(card), 348, 224, DialogViewport.COMPACT);
        assertEquals(5, out.elements().size(), "box + title + subtitle + text + button");
        assertEquals(88, out.contentBottomY(), "card box bottom y=12+76");

        Map<?, ?> box = out.elements().get(0);
        assertEquals("box", box.get("type"));
        assertEquals(10, num(box, "x"));
        assertEquals(12, num(box, "y"));
        assertEquals(240, num(box, "width"));
        assertEquals(76, num(box, "height"), "8 top + 18 header + 6 gap + 10 text + 6 gap + 20 button + 8 bottom");
        assertEquals("$surface", box.get("fill"));
        assertEquals("$border", box.get("border"));
        assertEquals("$sheen", box.get("sheen"));
        assertEquals("card_click", box.get("action"));
        assertEquals("Tip", box.get("tooltip"));

        Map<?, ?> title = out.elements().get(1);
        assertEquals("text", title.get("type"));
        assertEquals("Title", title.get("text"));
        assertEquals(18, num(title, "x"));
        assertEquals(20, num(title, "y"));
        assertEquals(224, num(title, "width"));
        assertEquals(10, num(title, "height"));
        assertEquals("$text", title.get("color"));
        assertEquals(Boolean.TRUE, title.get("bold"));

        Map<?, ?> subtitle = out.elements().get(2);
        assertEquals("Subtitle", subtitle.get("text"));
        assertEquals(18, num(subtitle, "x"));
        assertEquals(30, num(subtitle, "y"));
        assertEquals(224, num(subtitle, "width"));
        assertEquals(8, num(subtitle, "height"));
        assertEquals("$text_muted", subtitle.get("color"));
        assertEquals(Boolean.TRUE, subtitle.get("micro"));

        Map<?, ?> body = out.elements().get(3);
        assertEquals("Body", body.get("text"));
        assertEquals(18, num(body, "x"));
        assertEquals(44, num(body, "y"));
        assertEquals(224, num(body, "width"));
        assertEquals(10, num(body, "height"));

        Map<?, ?> button = out.elements().get(4);
        assertEquals("button", button.get("type"));
        assertEquals("Go", button.get("label"));
        assertEquals(18, num(button, "x"));
        assertEquals(60, num(button, "y"));
        assertEquals(224, num(button, "width"));
        assertEquals(20, num(button, "height"));

        // Round-trip through YamlMenu to verify the card action emits a real clickable hitbox.
        YamlMenu menu = YamlMenu.load(new StringReader("""
            id: card_hit
            width: 200
            height: 100
            elements:
              - type: card
                x: 10
                y: 10
                width: 180
                title: Hit
                action: card_click
                children:
                  - { type: text, text: Body }
            """), "card_hit");
        SpriteAtlas atlas = new SpriteAtlas();
        menu.contributeToAtlas(atlas);
        PixelCanvas canvas = menu.render(atlas, Map.of());
        assertEquals("card_click", canvas.hitTest(15, 15), "Card action must create a full-rect hitbox");
        assertTrue(canvas.allowedActions().contains("card_click"));
    }

    // ---------- End-to-end responsive YAML with themes ----------

    @Test
    void responsiveYamlWithPartialsLayoutsThemesAndButtonsRendersSafelyInBothViewports() throws Exception {
        YamlMenu menu = YamlMenu.load(new StringReader("""
            id: responsive_showcase
            responsive: true
            templates:
              footer:
                - type: divider
                  color: "$divider"
                - type: button
                  label: "{{label|Confirm}}"
                  action: "{{action|confirm}}"
                  variant: primary
            elements:
              - type: column
                x: 8
                y: 8
                padding: 8
                gap: 6
                children:
                  - type: card
                    title: Welcome
                    subtitle: Demo
                    action: card_action
                    children:
                      - type: divider
                        color: "$divider"
                      - type: text
                        text: Body
                        color: "$text_muted"
                  - type: row
                    gap: 4
                    align: center
                    children:
                      - { type: button, label: Primary, action: primary_action, variant: primary, flex: 1 }
                      - { type: button, label: Secondary, action: secondary_action, variant: secondary, flex: 1 }
                  - type: grid
                    columns-compact: 1
                    columns-wide: 3
                    gap: 6
                    children:
                      - { type: box, fill: "$surface", border: "$border", sheen: "$sheen", height: 22, action: box_one }
                      - { type: box, fill: "$surface_alt", border: "$border_strong", sheen: "$sheen", height: 22, action: box_two }
                      - { type: box, fill: "$elevated", border: "$border_active", sheen: "$sheen", height: 22, action: box_three }
                  - type: include
                    template: footer
                    with:
                      label: Apply
                      action: apply_action
            """), "responsive_showcase");

        assertTrue(menu.responsive(), "responsive: true without explicit breakpoints must compile compact+wide plans");
        assertEquals(Set.of("compact", "wide"), menu.breakpointIds());
        assertEquals(348, menu.widthFor(DialogViewport.COMPACT));
        assertEquals(552, menu.widthFor(DialogViewport.WIDE));

        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(menu::contributeToAtlas), Map.of());

        Set<String> actions = Set.of(
            "card_action", "primary_action", "secondary_action",
            "box_one", "box_two", "box_three", "apply_action");

        for (DialogViewport vp : List.of(DialogViewport.COMPACT, DialogViewport.WIDE)) {
            int maxPlainWidth = vp == DialogViewport.COMPACT ? 374 : 588;
            for (ThemePalette theme : List.of(ThemePalette.OBSIDIAN_CYAN, ThemePalette.PARCHMENT_CODEX)) {
                Map<String, Object> state = new HashMap<>();
                state.put("viewport", vp.id());
                state.put("theme", theme.id());
                state.put(ThemePalette.STATE_KEY, theme);

                PixelCanvas canvas = menu.render(built.atlas(), state);
                String label = vp.id() + "/" + theme.id();
                assertEquals(vp.safeWidth(), canvas.width(), label + " canvas width");
                assertTrue(PaperDialogPlatform.plainMessageWidthFor(canvas.width()) <= maxPlainWidth,
                    label + " plain message width must stay inside safe viewport limit " + maxPlainWidth);
                assertTrue(canvas.height() > 0 && canvas.height() <= 288, label + " canvas height sane");

                Component compiled = canvas.compile();
                String plain = PlainTextComponentSerializer.plainText().serialize(compiled);
                assertFalse(plain.contains(" "), label + " compiled text must contain zero ASCII spaces");
                assertFalse(plain.contains("\r") || plain.contains("\t"), label + " compiled text must not contain CR/TAB");

                Set<String> allowed = canvas.allowedActions();
                for (String action : actions) {
                    assertTrue(allowed.contains(action), label + " missing allowed action " + action);
                }
                assertEquals("primary_action", canvas.hitTest(20, 84),
                    label + " row primary button hitbox must be registered at its layout position");
                assertEquals("card_action", canvas.hitTest(20, 20),
                    label + " card action hitbox must cover the card padding area");
            }
        }
    }

    // ---------- helpers ----------

    private static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) {
            m.put(String.valueOf(kv[i]), kv[i + 1]);
        }
        return m;
    }

    private static int num(Map<?, ?> m, String key) {
        Object v = m.get(key);
        if (v instanceof Number n) return n.intValue();
        return Integer.parseInt(String.valueOf(v));
    }
}
