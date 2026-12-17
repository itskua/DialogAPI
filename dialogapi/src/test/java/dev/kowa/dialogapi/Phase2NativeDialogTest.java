package dev.kowa.dialogapi;

import dev.kowa.dialogapi.api.DialogClickEvent;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.dialog.DialogButtonSpec;
import dev.kowa.dialogapi.api.dialog.DialogInputSpec;
import dev.kowa.dialogapi.api.dialog.ItemBodySpec;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.PackIO;
import dev.kowa.dialogapi.pack.ResourcePackBuilder;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import dev.kowa.dialogapi.platform.DialogPlatform;
import dev.kowa.dialogapi.platform.PaperDialogPlatform;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.dialog.DialogResponseView;
import io.papermc.paper.event.player.PlayerCustomClickEvent;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.nbt.api.BinaryTagHolder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.ObjectComponent;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.event.HoverEvent;
import net.kyori.adventure.text.object.ObjectContents;
import net.kyori.adventure.text.object.PlayerHeadObjectContents;
import net.kyori.adventure.text.object.SpriteObjectContents;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.StringReader;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Consumer;
import java.util.function.UnaryOperator;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

/** Wave 3A regression/property tests for Phase 2 native dialogs, inputs, item bodies, click inputs, hitbox interactivity, and object components. */
class Phase2NativeDialogTest {

    // ---------- 1. DialogInputSpec ----------

    @Test
    void dialogInputSpecConstructionAndValidation() {
        // TextInput canonical, of(...), builder(...)
        Component label = Component.text("Bio");
        DialogInputSpec.TextInput text = new DialogInputSpec.TextInput("bio", label, 220, "hello", 64, false, 3, 80);
        assertEquals("bio", text.key());
        assertEquals(label, text.label());
        assertEquals(220, text.width());
        assertEquals("hello", text.initial());
        assertEquals(64, text.maxLength());
        assertFalse(text.labelVisible());
        assertEquals(3, text.multilineMaxLines());
        assertEquals(80, text.multilineHeight());

        DialogInputSpec.TextInput textDefaults = DialogInputSpec.TextInput.of("name", null);
        assertEquals("name", textDefaults.key());
        assertEquals(Component.empty(), textDefaults.label());
        assertEquals(200, textDefaults.width());
        assertEquals("", textDefaults.initial());
        assertEquals(32, textDefaults.maxLength());
        assertTrue(textDefaults.labelVisible());
        assertNull(textDefaults.multilineMaxLines());
        assertNull(textDefaults.multilineHeight());

        DialogInputSpec.TextInput textBuilt = DialogInputSpec.TextInput.builder("notes", Component.text("Notes"))
            .width(300).initial("start").maxLength(100).labelVisible(false)
            .multilineMaxLines(4).multilineHeight(96).build();
        assertEquals(300, textBuilt.width());
        assertEquals("start", textBuilt.initial());
        assertEquals(100, textBuilt.maxLength());
        assertFalse(textBuilt.labelVisible());
        assertEquals(4, textBuilt.multilineMaxLines());
        assertEquals(96, textBuilt.multilineHeight());

        // NumberRangeInput canonical, of(...), builder(...)
        DialogInputSpec.NumberRangeInput range = new DialogInputSpec.NumberRangeInput("level", Component.text("Level"), 180, 1f, 9f, 0.5f, 5.5f, "mco.level");
        assertEquals("level", range.key());
        assertEquals(180, range.width());
        assertEquals(1f, range.start());
        assertEquals(9f, range.end());
        assertEquals(0.5f, range.step());
        assertEquals(5.5f, range.initial());
        assertEquals("mco.level", range.labelFormat());
        DialogInputSpec.NumberRangeInput rangeDefaults = DialogInputSpec.NumberRangeInput.of("amount", null, 0f, 10f);
        assertEquals(200, rangeDefaults.width());
        assertNull(rangeDefaults.step());
        assertNull(rangeDefaults.initial());
        assertEquals("options.generic_value", rangeDefaults.labelFormat());
        DialogInputSpec.NumberRangeInput rangeBuilt = DialogInputSpec.NumberRangeInput.builder("rating", Component.text("Rating"), 0f, 10f)
            .width(240).step(0.25f).initial(4.5f).labelFormat("custom.format").build();
        assertEquals(240, rangeBuilt.width());
        assertEquals(0.25f, rangeBuilt.step());
        assertEquals(4.5f, rangeBuilt.initial());
        assertEquals("custom.format", rangeBuilt.labelFormat());
        DialogInputSpec.NumberRangeInput rangeBlankFormat = new DialogInputSpec.NumberRangeInput("rn", null, 200, 0f, 1f, null, null, "   ");
        assertEquals("options.generic_value", rangeBlankFormat.labelFormat());
        assertEquals(Component.empty(), rangeBlankFormat.label());

        // BooleanInput canonical, of(...), builder(...)
        DialogInputSpec.BooleanInput bool = new DialogInputSpec.BooleanInput("vip", Component.text("VIP"), true, "YES", "NO");
        assertEquals("vip", bool.key());
        assertTrue(bool.initial());
        assertEquals("YES", bool.onTrue());
        assertEquals("NO", bool.onFalse());
        DialogInputSpec.BooleanInput boolDefaults = DialogInputSpec.BooleanInput.of("flag", null, false);
        assertEquals("true", boolDefaults.onTrue());
        assertEquals("false", boolDefaults.onFalse());
        assertEquals(Component.empty(), boolDefaults.label());
        DialogInputSpec.BooleanInput boolBuilt = DialogInputSpec.BooleanInput.builder("flag", Component.text("Flag"))
            .initial(true).onTrue("On").onFalse("Off").build();
        assertTrue(boolBuilt.initial());
        assertEquals("On", boolBuilt.onTrue());
        assertEquals("Off", boolBuilt.onFalse());
        DialogInputSpec.BooleanInput boolNullLabels = new DialogInputSpec.BooleanInput("flag2", null, true, null, null);
        assertEquals("true", boolNullLabels.onTrue());
        assertEquals("false", boolNullLabels.onFalse());

        // SingleOptionInput canonical, of(...), builder(...)
        List<DialogInputSpec.SingleOptionInput.OptionEntry> entries = new ArrayList<>(List.of(
            new DialogInputSpec.SingleOptionInput.OptionEntry("a", Component.text("Alpha"), false),
            new DialogInputSpec.SingleOptionInput.OptionEntry("b", Component.text("Beta"), true)
        ));
        DialogInputSpec.SingleOptionInput select = new DialogInputSpec.SingleOptionInput("color", Component.text("Color"), 210, false, entries);
        entries.clear(); // constructor must defensively copy
        assertEquals(2, select.entries().size());
        assertEquals("a", select.entries().get(0).id());
        assertEquals("Alpha", plain(select.entries().get(0).display()));
        assertEquals(210, select.width());
        assertFalse(select.labelVisible());
        assertThrows(UnsupportedOperationException.class, () -> select.entries().add(
            new DialogInputSpec.SingleOptionInput.OptionEntry("c", null, false)));
        DialogInputSpec.SingleOptionInput selectOf = DialogInputSpec.SingleOptionInput.of("size", null,
            List.of(new DialogInputSpec.SingleOptionInput.OptionEntry("s", null, true)));
        assertEquals(200, selectOf.width());
        assertTrue(selectOf.labelVisible());
        assertEquals("s", plain(selectOf.entries().get(0).display()));
        assertEquals(Component.empty(), selectOf.label());
        DialogInputSpec.SingleOptionInput selectBuilt = DialogInputSpec.SingleOptionInput.builder("size", Component.text("Size"),
                List.of(new DialogInputSpec.SingleOptionInput.OptionEntry("m", Component.text("Medium"), true)))
            .width(160).labelVisible(false).build();
        assertEquals(160, selectBuilt.width());
        assertFalse(selectBuilt.labelVisible());
        assertEquals("Medium", plain(selectBuilt.entries().get(0).display()));

        // Key validation failures
        for (String badKey : new String[]{null, "", "   ", "foo-bar", "a b", "{x}", "action"}) {
            assertThrows(IllegalArgumentException.class, () -> DialogInputSpec.validateKey(badKey), "Bad key accepted: " + badKey);
            assertThrows(IllegalArgumentException.class, () -> DialogInputSpec.TextInput.of(badKey, Component.text("x")));
            assertThrows(IllegalArgumentException.class, () -> DialogInputSpec.NumberRangeInput.of(badKey, Component.text("x"), 0f, 1f));
            assertThrows(IllegalArgumentException.class, () -> DialogInputSpec.BooleanInput.of(badKey, Component.text("x"), false));
            assertThrows(IllegalArgumentException.class, () -> DialogInputSpec.SingleOptionInput.of(badKey, Component.text("x"),
                List.of(new DialogInputSpec.SingleOptionInput.OptionEntry("a", null, true))));
        }
        assertEquals("Action", DialogInputSpec.validateKey("Action"), "Key validation is case-sensitive for the reserved 'action' key");

        // TextInput validation failures
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.TextInput("k", null, 0, "", 1, true, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.TextInput("k", null, 1025, "", 1, true, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.TextInput("k", null, 200, "", 0, true, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.TextInput("k", null, 200, "", -5, true, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.TextInput("k", null, 200, "", 32, true, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.TextInput("k", null, 200, "", 32, true, null, 0));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.TextInput("k", null, 200, "", 32, true, null, 513));

        // NumberRangeInput validation failures
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 0, 0f, 1f, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 1025, 0f, 1f, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, Float.NaN, 1f, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, 0f, Float.POSITIVE_INFINITY, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, 10f, 5f, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, 0f, 10f, 0f, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, 0f, 10f, -1f, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, 0f, 10f, Float.NaN, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, 0f, 10f, Float.POSITIVE_INFINITY, null, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, 0f, 10f, null, -0.1f, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, 0f, 10f, null, 10.1f, null));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.NumberRangeInput("k", null, 200, 0f, 10f, null, Float.NaN, null));
        assertDoesNotThrow(() -> new DialogInputSpec.NumberRangeInput("k", null, 200, 5f, 5f, null, 5f, null));

        // SingleOptionInput validation failures
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.SingleOptionInput.OptionEntry(null, null, false));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.SingleOptionInput.OptionEntry("   ", null, false));
        assertThrows(IllegalArgumentException.class, () -> DialogInputSpec.SingleOptionInput.of("k", null, List.of()));
        assertThrows(IllegalArgumentException.class, () -> DialogInputSpec.SingleOptionInput.of("k", null, null));
        assertThrows(IllegalArgumentException.class, () -> DialogInputSpec.SingleOptionInput.of("k", null,
            java.util.Arrays.asList((DialogInputSpec.SingleOptionInput.OptionEntry) null)));
        assertThrows(IllegalArgumentException.class, () -> DialogInputSpec.SingleOptionInput.of("k", null, List.of(
            new DialogInputSpec.SingleOptionInput.OptionEntry("a", null, true),
            new DialogInputSpec.SingleOptionInput.OptionEntry("b", null, true))));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.SingleOptionInput("k", null, 0, true,
            List.of(new DialogInputSpec.SingleOptionInput.OptionEntry("a", null, false))));
        assertThrows(IllegalArgumentException.class, () -> new DialogInputSpec.SingleOptionInput("k", null, 1025, true,
            List.of(new DialogInputSpec.SingleOptionInput.OptionEntry("a", null, false))));

        // PixelCanvas duplicate input key rejection and null guards
        SpriteAtlas atlas = new SpriteAtlas();
        PixelCanvas canvas = new PixelCanvas(atlas, 100, 40);
        canvas.addInput(DialogInputSpec.TextInput.of("name", Component.text("Name")));
        assertThrows(IllegalArgumentException.class,
            () -> canvas.addInput(DialogInputSpec.SingleOptionInput.of("name", Component.text("Other"),
                List.of(new DialogInputSpec.SingleOptionInput.OptionEntry("a", null, true)))));
        assertThrows(IllegalArgumentException.class, () -> canvas.addInput(null));
        assertThrows(IllegalArgumentException.class, () -> canvas.addItemBody(null));
        assertThrows(IllegalArgumentException.class, () -> canvas.addSubmitButton(null));
    }

    // ---------- 2. ItemBodySpec / DialogButtonSpec / allowedActions ----------

    @Test
    void itemBodyAndButtonSpecsAndAllowedActionsWhitelist() {
        ItemStack diamond = new StubItemStack(Material.DIAMOND, 2);
        ItemBodySpec defaults = ItemBodySpec.of(diamond);
        assertEquals(diamond, defaults.item());
        assertNull(defaults.description());
        assertEquals(200, defaults.descriptionWidth());
        assertTrue(defaults.showDecorations());
        assertTrue(defaults.showTooltip());
        assertEquals(16, defaults.width());
        assertEquals(16, defaults.height());

        ItemBodySpec body = ItemBodySpec.builder(diamond)
            .description(Component.text("Shiny"))
            .descriptionWidth(150)
            .showDecorations(false)
            .showTooltip(false)
            .width(24)
            .height(32).build();
        assertEquals(Component.text("Shiny"), body.description());
        assertEquals(150, body.descriptionWidth());
        assertFalse(body.showDecorations());
        assertFalse(body.showTooltip());
        assertEquals(24, body.width());
        assertEquals(32, body.height());

        assertThrows(IllegalArgumentException.class, () -> ItemBodySpec.of(null));
        assertThrows(IllegalArgumentException.class, () -> ItemBodySpec.builder(null).build());
        assertThrows(IllegalArgumentException.class, () -> new ItemBodySpec(diamond, null, 0, true, true, 16, 16));
        assertThrows(IllegalArgumentException.class, () -> new ItemBodySpec(diamond, null, 1025, true, true, 16, 16));
        assertThrows(IllegalArgumentException.class, () -> new ItemBodySpec(diamond, null, 200, true, true, 0, 16));
        assertThrows(IllegalArgumentException.class, () -> new ItemBodySpec(diamond, null, 200, true, true, 257, 16));
        assertThrows(IllegalArgumentException.class, () -> new ItemBodySpec(diamond, null, 200, true, true, 16, 0));
        assertThrows(IllegalArgumentException.class, () -> new ItemBodySpec(diamond, null, 200, true, true, 16, 257));
        assertThrows(IllegalArgumentException.class, () -> ItemBodySpec.builder(diamond).descriptionWidth(0).build());
        assertThrows(IllegalArgumentException.class, () -> ItemBodySpec.builder(diamond).width(257).build());
        assertThrows(IllegalArgumentException.class, () -> ItemBodySpec.builder(diamond).height(0).build());

        DialogButtonSpec btn = DialogButtonSpec.of(Component.text("Submit"), "submit:form");
        assertEquals("Submit", plain(btn.label()));
        assertNull(btn.tooltip());
        assertEquals(150, btn.width());
        assertEquals("submit:form", btn.actionId());
        DialogButtonSpec btnStr = DialogButtonSpec.of("Apply", "apply");
        assertEquals("Apply", plain(btnStr.label()));
        assertEquals("apply", btnStr.actionId());
        DialogButtonSpec built = DialogButtonSpec.builder(Component.text("Go"), "go:run")
            .label(Component.text("Go!")).tooltip(Component.text("Tip")).width(120).actionId("go:run2").build();
        assertEquals("Go!", plain(built.label()));
        assertEquals("Tip", plain(built.tooltip()));
        assertEquals(120, built.width());
        assertEquals("go:run2", built.actionId());

        assertThrows(IllegalArgumentException.class, () -> new DialogButtonSpec(null, null, 150, "go"));
        assertThrows(IllegalArgumentException.class, () -> DialogButtonSpec.of((Component) null, "go"));
        assertThrows(IllegalArgumentException.class, () -> DialogButtonSpec.of((String) null, "go"));
        assertThrows(IllegalArgumentException.class, () -> DialogButtonSpec.of("Go", null));
        assertThrows(IllegalArgumentException.class, () -> DialogButtonSpec.of("Go", "   "));
        assertThrows(IllegalArgumentException.class, () -> new DialogButtonSpec(Component.text("Go"), null, 0, "go"));
        assertThrows(IllegalArgumentException.class, () -> new DialogButtonSpec(Component.text("Go"), null, 1025, "go"));
        assertThrows(IllegalArgumentException.class, () -> DialogButtonSpec.builder(null, "go").build());
        assertThrows(IllegalArgumentException.class, () -> DialogButtonSpec.builder(Component.text("Go"), "").build());

        // allowedActions includes close + custom hitboxes + submit buttons, but never native URL/copy/suggest payloads
        SpriteAtlas atlas = new SpriteAtlas();
        atlas.registerHitbox("hit", 40, 16, 0);
        SpriteAtlas.Sprite hit = atlas.get("hit");
        PixelCanvas canvas = new PixelCanvas(atlas, 160, 40);
        canvas.addHitbox(hit, 0, 0, "custom:one", null);
        canvas.addHitbox(hit, 10, 0, "custom:two", Component.text("Tip"));
        canvas.addItemHitbox(hit, 20, 0, "item:click", new StubItemStack(Material.DIAMOND, 3));
        canvas.addUrlHitbox(hit, 30, 0, "https://example.com/url", null);
        canvas.addCopyHitbox(hit, 40, 0, "COPY_PAYLOAD", null);
        canvas.addSuggestHitbox(hit, 50, 0, "SUGGEST_PAYLOAD", null);
        canvas.addSubmitButton(DialogButtonSpec.of("Submit", "submit:one"));
        canvas.addSubmitButton(DialogButtonSpec.builder(Component.text("Second"), "submit:two").build());

        Set<String> allowed = canvas.allowedActions();
        assertTrue(allowed.containsAll(Set.of("close", "custom:one", "custom:two", "item:click", "submit:one", "submit:two")),
            "allowedActions missing expected entries: " + allowed);
        assertFalse(allowed.contains("https://example.com/url"));
        assertFalse(allowed.contains("COPY_PAYLOAD"));
        assertFalse(allowed.contains("SUGGEST_PAYLOAD"));
        assertFalse(allowed.contains("open_url:https://example.com/url"));
        assertFalse(allowed.contains("copy:COPY_PAYLOAD"));
        assertFalse(allowed.contains("suggest:SUGGEST_PAYLOAD"));
        assertEquals(6, allowed.size());
    }

    // ---------- 3. PaperDialogPlatform response extraction ----------

    @Test
    void paperDialogPlatformResponseExtractionAndClickEventStubs() {
        Map<String, String> texts = new HashMap<>();
        texts.put("name", "Alice");
        texts.put("sel", "b");
        texts.put("numText", " 7.25 ");
        texts.put("boolTextTrue", "YES");
        texts.put("boolTextFalse", "NO");
        texts.put("boolTextRaw", "TRUE");
        texts.put("boolBad", "maybe");
        texts.put("numBad", "not-a-number");
        texts.put("numNaN", "NaN");
        texts.put("textFromFloat", null);
        texts.put("textFromBool", null);
        texts.put("badText", "ignored");
        texts.put("action", "set_state:x=1");

        Map<String, Boolean> bools = new HashMap<>();
        bools.put("boolDirect", Boolean.TRUE);
        bools.put("boolTextTrue", null);
        bools.put("boolTextFalse", null);
        bools.put("boolTextRaw", null);
        bools.put("boolBad", null);
        bools.put("textFromBool", Boolean.FALSE);
        bools.put("badBool", Boolean.TRUE);

        Map<String, Float> floats = new HashMap<>();
        floats.put("numDirect", 3.5f);
        floats.put("numText", null);
        floats.put("numBad", null);
        floats.put("numNaN", null);
        floats.put("textFromFloat", 4.5f);

        DialogResponseView view = responseView(texts, bools, floats, Set.of("badText", "badBool"));

        List<DialogInputSpec> specs = java.util.Arrays.asList(
            DialogInputSpec.TextInput.of("name", Component.text("Name")),
            DialogInputSpec.SingleOptionInput.of("sel", Component.text("Sel"), List.of(
                new DialogInputSpec.SingleOptionInput.OptionEntry("a", null, false),
                new DialogInputSpec.SingleOptionInput.OptionEntry("b", null, true))),
            DialogInputSpec.NumberRangeInput.of("numDirect", Component.text("N1"), 0f, 10f),
            DialogInputSpec.NumberRangeInput.of("numText", Component.text("N2"), 0f, 10f),
            DialogInputSpec.NumberRangeInput.of("numBad", Component.text("N3"), 0f, 10f),
            DialogInputSpec.NumberRangeInput.of("numNaN", Component.text("N4"), 0f, 10f),
            DialogInputSpec.BooleanInput.of("boolDirect", Component.text("B1"), false),
            new DialogInputSpec.BooleanInput("boolTextTrue", Component.text("B2"), false, "YES", "NO"),
            new DialogInputSpec.BooleanInput("boolTextFalse", Component.text("B3"), false, "YES", "NO"),
            new DialogInputSpec.BooleanInput("boolTextRaw", Component.text("B4"), false, "YES", "NO"),
            new DialogInputSpec.BooleanInput("boolBad", Component.text("B5"), false, "YES", "NO"),
            DialogInputSpec.TextInput.of("textFromFloat", Component.text("T1")),
            DialogInputSpec.TextInput.of("textFromBool", Component.text("T2")),
            DialogInputSpec.TextInput.of("missingKey", Component.text("Missing")),
            null,
            DialogInputSpec.BooleanInput.of("badBool", Component.text("Throwing"), false),
            DialogInputSpec.TextInput.of("badText", Component.text("Throwing text"))
        );

        Map<String, Object> result = PaperDialogPlatform.extractInputsFromView(view, specs);
        assertEquals("Alice", result.get("name"));
        assertEquals("b", result.get("sel"));
        assertEquals(3.5f, result.get("numDirect"));
        assertEquals(7.25f, result.get("numText"));
        assertFalse(result.containsKey("numBad"));
        assertFalse(result.containsKey("numNaN"));
        assertEquals(Boolean.TRUE, result.get("boolDirect"));
        assertEquals(Boolean.TRUE, result.get("boolTextTrue"));
        assertEquals(Boolean.FALSE, result.get("boolTextFalse"));
        assertEquals(Boolean.TRUE, result.get("boolTextRaw"));
        assertFalse(result.containsKey("boolBad"));
        assertEquals("4.5", result.get("textFromFloat"));
        assertEquals("false", result.get("textFromBool"));
        assertFalse(result.containsKey("missingKey"));
        assertFalse(result.containsKey("badBool"));
        assertFalse(result.containsKey("badText"));
        assertThrows(UnsupportedOperationException.class, () -> result.put("x", "y"), "Returned input map must be unmodifiable");
        assertThrows(UnsupportedOperationException.class, () -> result.remove("name"));

        assertTrue(PaperDialogPlatform.extractInputsFromView(null, specs).isEmpty());
        assertTrue(PaperDialogPlatform.extractInputsFromView(view, null).isEmpty());
        assertTrue(PaperDialogPlatform.extractInputsFromView(view, List.of()).isEmpty());

        // PlayerCustomClickEvent stubs (identifier/payload fallback and input extraction)
        PlayerCustomClickEvent clickEvent = clickEvent(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag("tag_action"), view, false);
        assertEquals("set_state:x=1", PaperDialogPlatform.INSTANCE.extractClickAction(clickEvent));
        Map<String, Object> viaInstance = PaperDialogPlatform.INSTANCE.extractInputValues(clickEvent, specs);
        assertEquals("Alice", viaInstance.get("name"));
        assertEquals(3.5f, viaInstance.get("numDirect"));
        assertTrue(PaperDialogPlatform.INSTANCE.extractInputValues(null, specs).isEmpty());
        assertTrue(PaperDialogPlatform.INSTANCE.extractInputValues(clickEvent, List.of()).isEmpty());

        PlayerCustomClickEvent wrongId = clickEvent(Key.key("other", "id"), PixelCanvas.actionTag("ignored"), view, false);
        assertNull(PaperDialogPlatform.INSTANCE.extractClickAction(wrongId));

        Map<String, String> noActionTexts = new HashMap<>();
        noActionTexts.put("action", "");
        PlayerCustomClickEvent tagFallback = clickEvent(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag("custom:from_tag"),
            responseView(noActionTexts, Map.of(), Map.of(), Set.of()), false);
        assertEquals("custom:from_tag", PaperDialogPlatform.INSTANCE.extractClickAction(tagFallback));

        PlayerCustomClickEvent throwingView = clickEvent(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag("tag_only"), view, true);
        assertTrue(PaperDialogPlatform.INSTANCE.extractInputValues(throwingView, specs).isEmpty());
    }

    // ---------- 4. DialogEngine custom platform flow + headless PaperDialogPlatform compilation ----------

    @Test
    void customPlatformEngineInputFlowAndHeadlessPaperCompile(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        fx.engine.markPackLoaded(fx.pid, true);

        ItemStack diamond = new StubItemStack(Material.DIAMOND, 3);
        DialogInputSpec.TextInput nameInput = DialogInputSpec.TextInput.of("name", Component.text("Name"));
        DialogInputSpec.BooleanInput vipInput = DialogInputSpec.BooleanInput.of("vip", Component.text("VIP"), false);
        List<DialogEngine.ClickContext> callbackCtxs = new ArrayList<>();
        fx.engine.registerCallback("form_submit", ctx -> callbackCtxs.add(ctx));

        fx.engine.registerMenu("native_form", ctx -> {
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 200, 60);
            c.drawText("FORM", 4, 4, 0xFFFFFF, false, false, PixelCanvas.Align.LEFT);
            c.addInput(nameInput);
            c.addInput(vipInput);
            c.addItemBody(ItemBodySpec.builder(diamond).description(Component.text("A gem")).width(20).height(20).build());
            c.addSubmitButton(DialogButtonSpec.builder(Component.text("Apply"), "callback:form_submit")
                .tooltip(Component.text("Submit")).build());
            return c;
        }, null, null, null, Map.of(), false);

        fx.engine.open(fx.player, "native_form", Map.of("label", "one"));
        assertEquals(1, fx.platform.compiles);
        assertEquals(1, fx.platform.shows);
        assertNotNull(fx.platform.lastCanvas);
        assertEquals(2, fx.platform.lastCanvas.inputs().size());
        assertEquals(nameInput, fx.platform.lastCanvas.inputs().get(0));
        assertEquals(vipInput, fx.platform.lastCanvas.inputs().get(1));
        assertEquals(1, fx.platform.lastCanvas.itemBodies().size());
        assertEquals("A gem", plain(fx.platform.lastCanvas.itemBodies().get(0).description()));
        assertEquals(1, fx.platform.lastCanvas.submitButtons().size());
        assertEquals("callback:form_submit", fx.platform.lastCanvas.submitButtons().get(0).actionId());
        assertFalse(fx.platform.lastHideFooter);
        assertTrue(fx.platform.lastCanvas.allowedActions().contains("callback:form_submit"));

        assertTrue(fx.engine.refreshActive(fx.player));
        assertEquals(2, fx.platform.compiles);
        assertEquals(2, fx.platform.lastCanvas.inputs().size());

        Map<String, String> texts = new HashMap<>();
        texts.put("name", "Ada");
        Map<String, Boolean> bools = new HashMap<>();
        bools.put("vip", Boolean.TRUE);
        DialogResponseView view = responseView(texts, bools, Map.of(), Set.of());
        PlayerCustomClickEvent event = clickEvent(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag("callback:form_submit"), view, false);

        Map<String, Object> extracted = fx.engine.extractClickInputs(fx.player, event);
        assertEquals("Ada", extracted.get("name"));
        assertEquals(Boolean.TRUE, extracted.get("vip"));
        assertNotNull(fx.platform.lastSpecs);
        assertEquals(2, fx.platform.lastSpecs.size());
        assertEquals("name", fx.platform.lastSpecs.get(0).key());
        assertEquals("vip", fx.platform.lastSpecs.get(1).key());

        Player other = fakePlayer(UUID.randomUUID(), "Other", new ArrayList<>(), new ArrayList<>());
        assertTrue(fx.engine.extractClickInputs(other, event).isEmpty(), "No active session must extract with empty specs");
        assertTrue(fx.platform.lastSpecs.isEmpty());

        fx.engine.handleClickAction(fx.player, "callback:form_submit", extracted);
        assertEquals(1, callbackCtxs.size());
        DialogEngine.ClickContext clickCtx = callbackCtxs.get(0);
        assertEquals("Ada", clickCtx.inputText("name"));
        assertEquals(Boolean.TRUE, clickCtx.inputBoolean("vip"));
        assertEquals("Ada", clickCtx.inputs().get("name"));

        // PaperDialogPlatform.compileCanvas must not throw in headless mode for any footer/input/item-body combination.
        SpriteAtlas atlas = new SpriteAtlas();
        PixelCanvas full = new PixelCanvas(atlas, 200, 60);
        full.addInput(DialogInputSpec.TextInput.builder("bio", Component.text("Bio")).multilineMaxLines(3).multilineHeight(64).build());
        full.addInput(DialogInputSpec.NumberRangeInput.builder("age", Component.text("Age"), 0f, 100f).step(1f).initial(20f).build());
        full.addInput(DialogInputSpec.BooleanInput.builder("vip", Component.text("VIP")).initial(true).onTrue("Yes").onFalse("No").build());
        full.addInput(DialogInputSpec.SingleOptionInput.builder("color", Component.text("Color"),
            List.of(new DialogInputSpec.SingleOptionInput.OptionEntry("red", Component.text("Red"), true),
                new DialogInputSpec.SingleOptionInput.OptionEntry("blue", Component.text("Blue"), false))).build());
        full.addItemBody(ItemBodySpec.builder(diamond).description(Component.text("Item description")).build());
        assertDoesNotThrow(() -> PaperDialogPlatform.INSTANCE.compileCanvas(full, true));
        assertDoesNotThrow(() -> PaperDialogPlatform.INSTANCE.compileCanvas(full, false));
        full.addSubmitButton(DialogButtonSpec.of("Submit", "submit:one"));
        assertDoesNotThrow(() -> PaperDialogPlatform.INSTANCE.compileCanvas(full, true));
        assertDoesNotThrow(() -> PaperDialogPlatform.INSTANCE.compileCanvas(full, false));
        full.addSubmitButton(DialogButtonSpec.builder(Component.text("Second"), "submit:two").tooltip(Component.text("Tip")).build());
        assertDoesNotThrow(() -> PaperDialogPlatform.INSTANCE.compileCanvas(full, true));
        assertDoesNotThrow(() -> PaperDialogPlatform.INSTANCE.compileCanvas(full, false));
    }

    // ---------- 5. Backwards-compatible ClickContext / DialogClickEvent + coercions ----------

    @Test
    void clickContextAndClickEventBackwardsCompatibilityAndCoercions(@TempDir Path tmpDir) {
        Fixture fx = new Fixture(tmpDir);
        Map<String, Object> state = new HashMap<>();
        state.put("k", "v");

        DialogEngine.ClickContext legacyCtx = new DialogEngine.ClickContext(fx.player, "menu", "act", state, fx.engine);
        assertEquals(fx.player, legacyCtx.player());
        assertEquals("menu", legacyCtx.menuId());
        assertEquals("act", legacyCtx.action());
        assertEquals(state, legacyCtx.state());
        assertSame(fx.engine, legacyCtx.engine());
        assertTrue(legacyCtx.inputs().isEmpty());
        assertNull(legacyCtx.inputText("missing"));
        assertNull(legacyCtx.inputBoolean("missing"));
        assertNull(legacyCtx.inputFloat("missing"));
        assertNull(legacyCtx.inputInt("missing"));
        assertThrows(UnsupportedOperationException.class, () -> legacyCtx.inputs().put("x", "y"));

        Map<String, Object> inputs = new LinkedHashMap<>();
        inputs.put("text", "hello");
        inputs.put("numText", 42);
        inputs.put("boolTrue", true);
        inputs.put("boolNumOne", 1);
        inputs.put("boolNumZero", 0.0);
        inputs.put("boolStrTrue", " TRUE ");
        inputs.put("boolStrFalse", "0");
        inputs.put("boolBad", "yes");
        inputs.put("floatNum", 3);
        inputs.put("floatStr", " 2.5 ");
        inputs.put("floatBad", "nope");
        inputs.put("floatNaN", Double.NaN);
        inputs.put("intLong", 5L);
        inputs.put("intFloat", 3.7f);
        inputs.put("intStr", " 42 ");
        inputs.put("intFloatStr", "3.7");
        inputs.put("intBad", "abc");
        inputs.put("intNaN", Float.NaN);
        inputs.put("nullVal", null);

        DialogEngine.ClickContext ctx = new DialogEngine.ClickContext(fx.player, "menu", "act", state, fx.engine, inputs);
        assertThrows(UnsupportedOperationException.class, () -> ctx.inputs().put("new", 1));
        inputs.put("text", "mutated");
        inputs.put("newKey", "new");
        assertEquals("hello", ctx.inputText("text"), "ClickContext must defensively copy inputs");
        assertFalse(ctx.inputs().containsKey("newKey"));
        assertEquals("hello", ctx.inputText("text"));
        assertEquals("42", ctx.inputText("numText"));
        assertEquals("true", ctx.inputText("boolTrue"));
        assertNull(ctx.inputText("nullVal"));
        assertNull(ctx.inputText(null));
        assertNull(ctx.inputText("missing"));

        assertEquals(Boolean.TRUE, ctx.inputBoolean("boolTrue"));
        assertEquals(Boolean.TRUE, ctx.inputBoolean("boolNumOne"));
        assertEquals(Boolean.FALSE, ctx.inputBoolean("boolNumZero"));
        assertEquals(Boolean.TRUE, ctx.inputBoolean("boolStrTrue"));
        assertEquals(Boolean.FALSE, ctx.inputBoolean("boolStrFalse"));
        assertNull(ctx.inputBoolean("boolBad"));
        assertNull(ctx.inputBoolean("missing"));
        assertNull(ctx.inputBoolean(null));

        assertEquals(3.0f, ctx.inputFloat("floatNum"));
        assertEquals(2.5f, ctx.inputFloat("floatStr"));
        assertNull(ctx.inputFloat("floatBad"));
        assertNull(ctx.inputFloat("floatNaN"));
        assertNull(ctx.inputFloat("text"));
        assertNull(ctx.inputFloat("missing"));
        assertNull(ctx.inputFloat(null));

        assertEquals(Integer.valueOf(5), ctx.inputInt("intLong"));
        assertEquals(Integer.valueOf(4), ctx.inputInt("intFloat"));
        assertEquals(Integer.valueOf(42), ctx.inputInt("intStr"));
        assertEquals(Integer.valueOf(4), ctx.inputInt("intFloatStr"));
        assertEquals(Integer.valueOf(3), ctx.inputInt("floatNum"));
        assertNull(ctx.inputInt("intBad"));
        assertNull(ctx.inputInt("intNaN"));
        assertNull(ctx.inputInt("boolTrue"));
        assertNull(ctx.inputInt("missing"));
        assertNull(ctx.inputInt(null));

        assertTrue(new DialogEngine.ClickContext(fx.player, "menu", "act", state, fx.engine, null).inputs().isEmpty());

        // DialogClickEvent 5-arg and 6-arg constructors
        DialogClickEvent legacyEvent = new DialogClickEvent(fx.player, "menu", "act", state, fx.engine);
        assertEquals(fx.player, legacyEvent.getPlayer());
        assertEquals("menu", legacyEvent.getMenuId());
        assertEquals("act", legacyEvent.getAction());
        assertEquals(state, legacyEvent.getState());
        assertSame(fx.engine, legacyEvent.getEngine());
        assertTrue(legacyEvent.getInputs().isEmpty());
        assertTrue(legacyEvent.inputs().isEmpty());
        assertNull(legacyEvent.inputText("x"));
        assertNull(legacyEvent.inputBoolean("x"));
        assertNull(legacyEvent.inputFloat("x"));
        assertNull(legacyEvent.inputInt("x"));
        assertFalse(legacyEvent.isCancelled());
        legacyEvent.setCancelled(true);
        assertTrue(legacyEvent.isCancelled());
        assertNotNull(DialogClickEvent.getHandlerList());

        Map<String, Object> eventInputs = new LinkedHashMap<>();
        eventInputs.put("text", "hello");
        eventInputs.put("boolStrTrue", " TRUE ");
        eventInputs.put("floatStr", " 2.5 ");
        eventInputs.put("intFloat", 3.7f);
        eventInputs.put("intStr", " 12 ");
        DialogClickEvent event = new DialogClickEvent(fx.player, "menu", "act", state, fx.engine, eventInputs);
        assertThrows(UnsupportedOperationException.class, () -> event.getInputs().put("x", "y"));
        eventInputs.put("text", "mutated");
        assertEquals("hello", event.getInputs().get("text"));
        assertEquals("hello", event.inputs().get("text"));
        assertEquals("hello", event.inputText("text"));
        assertEquals(Boolean.TRUE, event.inputBoolean("boolStrTrue"));
        assertEquals(2.5f, event.inputFloat("floatStr"));
        assertEquals(Integer.valueOf(4), event.inputInt("intFloat"));
        assertEquals(Integer.valueOf(12), event.inputInt("intStr"));
        assertNull(event.inputText("missing"));
        assertTrue(new DialogClickEvent(fx.player, "menu", "act", state, fx.engine, null).inputs().isEmpty());
    }

    // ---------- 6. YAML inputs/items/buttons parsing & validation ----------

    @Test
    void yamlInputsItemsButtonsParsingAndValidation() {
        String formYaml = """
            id: form_parse
            width: 260
            height: 120
            inputs:
              - type: text
                key: name
                label: "Hello {player}"
                width: 220
                initial: "start-{player}"
                max-length: 40
                label-visible: false
                multiline:
                  max-lines: 3
                  height: 60
                when: "show_text == true"
              - type: range
                key: age
                label: Age
                width: 180
                min: 1
                max: 99
                step: 2.5
                initial: "{age_init}"
                label-format: "mco.age"
              - type: toggle
                key: flag
                label: Flag
                initial: "{flag_init}"
                on-true: "Y"
                on-false: "N"
              - type: select
                key: color
                label: Color
                width: 210
                label-visible: true
                options:
                  - id: red
                    display: "Red {player}"
                    initial: true
                  - blue
                when: "show_select == true"
            items:
              - material: DIAMOND
                amount: 3
                name: "Gem {player}"
                lore:
                  - "L1 {player}"
                  - "L2"
                description: "Desc {player}"
                description-width: 140
                show-tooltip: false
                show-decorations: false
                width: 24
                height: 20
                when: "show_item == true"
            submit:
              - label: "Apply {player}"
                width: 140
                action: "callback:apply"
                tooltip: "Tip {player}"
                when: "show_submit == true"
            buttons:
              - label: "Cancel"
                action: "close"
                when: "show_cancel == true"
            """;
        YamlMenu menu = YamlMenu.load(new StringReader(formYaml), "form_parse");
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(menu::contributeToAtlas), Map.of());
        Map<String, Object> state = new HashMap<>();
        state.put("player", "Alice");
        state.put("show_text", true);
        state.put("show_select", true);
        state.put("show_item", true);
        state.put("show_submit", true);
        state.put("show_cancel", true);
        state.put("age_init", "25");
        state.put("flag_init", true);
        PixelCanvas canvas = menu.render(built.atlas(), state);

        assertEquals(4, canvas.inputs().size());
        DialogInputSpec.TextInput ti = assertInstanceOf(DialogInputSpec.TextInput.class, canvas.inputs().get(0));
        assertEquals("name", ti.key());
        assertEquals("Hello Alice", plain(ti.label()));
        assertEquals(220, ti.width());
        assertEquals("start-Alice", ti.initial());
        assertEquals(40, ti.maxLength());
        assertFalse(ti.labelVisible());
        assertEquals(3, ti.multilineMaxLines());
        assertEquals(60, ti.multilineHeight());

        DialogInputSpec.NumberRangeInput ri = assertInstanceOf(DialogInputSpec.NumberRangeInput.class, canvas.inputs().get(1));
        assertEquals("age", ri.key());
        assertEquals("Age", plain(ri.label()));
        assertEquals(180, ri.width());
        assertEquals(1f, ri.start());
        assertEquals(99f, ri.end());
        assertEquals(2.5f, ri.step());
        assertEquals(25f, ri.initial());
        assertEquals("mco.age", ri.labelFormat());

        DialogInputSpec.BooleanInput bi = assertInstanceOf(DialogInputSpec.BooleanInput.class, canvas.inputs().get(2));
        assertEquals("flag", bi.key());
        assertTrue(bi.initial());
        assertEquals("Y", bi.onTrue());
        assertEquals("N", bi.onFalse());

        DialogInputSpec.SingleOptionInput si = assertInstanceOf(DialogInputSpec.SingleOptionInput.class, canvas.inputs().get(3));
        assertEquals("color", si.key());
        assertEquals(210, si.width());
        assertTrue(si.labelVisible());
        assertEquals(2, si.entries().size());
        assertEquals("red", si.entries().get(0).id());
        assertEquals("Red Alice", plain(si.entries().get(0).display()));
        assertTrue(si.entries().get(0).initial());
        assertEquals("blue", si.entries().get(1).id());
        assertEquals("blue", plain(si.entries().get(1).display()));
        assertFalse(si.entries().get(1).initial());

        assertEquals(1, canvas.itemBodies().size());
        ItemBodySpec item = canvas.itemBodies().get(0);
        assertEquals(Material.DIAMOND, item.item().getType());
        assertEquals(3, item.item().getAmount());
        assertEquals("Desc Alice", plain(item.description()));
        assertEquals(140, item.descriptionWidth());
        assertFalse(item.showTooltip());
        assertFalse(item.showDecorations());
        assertEquals(24, item.width());
        assertEquals(20, item.height());

        assertEquals(2, canvas.submitButtons().size());
        DialogButtonSpec submitBtn = canvas.submitButtons().get(0);
        assertEquals("Apply Alice", plain(submitBtn.label()));
        assertEquals(140, submitBtn.width());
        assertEquals("callback:apply", submitBtn.actionId());
        assertEquals("Tip Alice", plain(submitBtn.tooltip()));
        DialogButtonSpec cancelBtn = canvas.submitButtons().get(1);
        assertEquals("Cancel", plain(cancelBtn.label()));
        assertEquals(150, cancelBtn.width());
        assertEquals("close", cancelBtn.actionId());

        // Conditions hide text input, select, item, submit and cancel when false; range and toggle remain.
        Map<String, Object> hidden = new HashMap<>(state);
        hidden.put("show_text", false);
        hidden.put("show_select", false);
        hidden.put("show_item", false);
        hidden.put("show_submit", false);
        hidden.put("show_cancel", false);
        PixelCanvas hiddenCanvas = menu.render(built.atlas(), hidden);
        assertEquals(2, hiddenCanvas.inputs().size());
        assertTrue(hiddenCanvas.itemBodies().isEmpty());
        assertTrue(hiddenCanvas.submitButtons().isEmpty());

        // YAML validation failures
        assertYamlLoadThrows("""
            id: bad
            width: 100
            height: 50
            inputs:
              - { type: bogus, key: x }
            """);
        for (String badKey : new String[]{"foo-bar", "a b", "{x}", "action"}) {
            assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: text, key: \"" + badKey + "\" }\n");
        }
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: text }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: text, key: x, width: 0 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: text, key: x, width: 1025 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: text, key: x, max-length: 0 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: text, key: x, multiline-max-lines: 0 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: text, key: x, multiline-height: 513 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: range, key: x, min: 10, max: 5 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: range, key: x, min: 0, max: 10, step: 0 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: range, key: x, width: 0 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: select, key: x }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - { type: select, key: x, options: [] }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - type: select\n    key: x\n    options:\n      - id: a\n        initial: true\n      - id: b\n        initial: true\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\ninputs:\n  - type: select\n    key: x\n    options:\n      - { display: NoId }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\nitems:\n  - { description: no material }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\nitems:\n  - { material: NOT_A_REAL_MATERIAL }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\nitems:\n  - { material: DIAMOND, amount: 0 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\nitems:\n  - { material: DIAMOND, description-width: 0 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\nitems:\n  - { material: DIAMOND, width: 257 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\nitems:\n  - { material: DIAMOND, height: 0 }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\nsubmit:\n  - { label: Go, action: \"   \" }\n");
        assertYamlLoadThrows("id: bad\nwidth: 100\nheight: 50\nbuttons:\n  - { label: Go, width: 0 }\n");

        // Duplicate YAML input keys are rejected when the canvas adds them at render time.
        YamlMenu dup = YamlMenu.load(new StringReader("""
            id: dup
            width: 100
            height: 50
            inputs:
              - { type: text, key: dup }
              - { type: text, key: dup }
            """), "dup");
        ResourcePackBuilder.BuiltPack dupBuilt = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(dup::contributeToAtlas), Map.of());
        assertThrows(IllegalArgumentException.class, () -> dup.render(dupBuilt.atlas(), Map.of()));
    }

    // ---------- 7. End-to-end YAML click inputs & whitelist ----------

    @Test
    void yamlInputPlaceholderResolutionWhitelistAndStateIsolation(@TempDir Path tmpDir) throws Exception {
        Fixture fx = new Fixture(tmpDir);
        Path menusDir = tmpDir.resolve("menus");
        Files.createDirectories(menusDir);
        Files.writeString(menusDir.resolve("form.yml"), """
            id: form
            width: 220
            height: 120
            inputs:
              - { type: text, key: hero, label: Hero }
              - { type: range, key: amount, label: Amount, min: 1, max: 64, step: 1, initial: 1 }
              - { type: boolean, key: vip, label: VIP, on-true: "Y", on-false: "N" }
              - type: select
                key: color
                label: Color
                options:
                  - { id: red, display: Red, initial: true }
                  - { id: blue, display: Blue }
            items:
              - material: DIAMOND
                amount: 2
                description: "Reward for {player}"
            submit:
              - label: Apply
                action: "set_state:hero={input.hero};set_state:summary={player}:{input.amount}:{input.vip};command:give {player} diamond {input.amount};msg:Thanks {input.hero} color={input.color}"
            elements:
              - type: hitbox
                x: 4
                y: 4
                width: 48
                height: 16
                action: "set_state:clicked={input.hero}"
                tooltip: "Click"
            """);
        fx.engine.reloadAll();
        fx.engine.markPackLoaded(fx.pid, true);
        fx.engine.open(fx.player, "form", Map.of("player", "Tester"));
        assertEquals(1, fx.platform.shows);
        PixelCanvas canvas = fx.platform.lastCanvas;
        assertNotNull(canvas);
        assertEquals(4, canvas.inputs().size());
        assertEquals(1, canvas.itemBodies().size());
        assertEquals(1, canvas.submitButtons().size());
        assertTrue(canvas.allowedActions().contains("close"));
        assertTrue(canvas.allowedActions().contains("set_state:clicked={input.hero}"),
            "Direct literal {input.*} in hitbox action must survive render time: " + canvas.allowedActions());
        String submitAction = canvas.submitButtons().get(0).actionId();
        assertEquals(
            "set_state:hero={input.hero};set_state:summary=Tester:{input.amount}:{input.vip};command:give Tester diamond {input.amount};msg:Thanks {input.hero} color={input.color}",
            submitAction,
            "Direct literal {input.*} in submit action must survive render time while {player} resolves");
        assertTrue(canvas.allowedActions().contains(submitAction));

        Map<String, String> texts = new HashMap<>();
        texts.put("hero", "Alice");
        texts.put("color", "blue");
        Map<String, Boolean> bools = new HashMap<>();
        bools.put("vip", Boolean.TRUE);
        Map<String, Float> floats = new HashMap<>();
        floats.put("amount", 5f);
        DialogResponseView view = responseView(texts, bools, floats, Set.of());
        PlayerCustomClickEvent event = clickEvent(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag(submitAction), view, false);
        Map<String, Object> extracted = fx.engine.extractClickInputs(fx.player, event);
        assertEquals("Alice", extracted.get("hero"));
        assertEquals(5f, extracted.get("amount"));
        assertEquals(Boolean.TRUE, extracted.get("vip"));
        assertEquals("blue", extracted.get("color"));

        fx.engine.handleClickAction(fx.player, submitAction, extracted);
        Map<String, Object> sessionState = fx.engine.sessionState(fx.player);
        assertEquals("Alice", sessionState.get("hero"));
        assertEquals("Tester:5.0:true", sessionState.get("summary"));
        assertFalse(sessionState.keySet().stream().anyMatch(k -> k.startsWith("input.")),
            "Session state must not be polluted with input.* keys: " + sessionState.keySet());
        assertFalse(sessionState.containsKey("input.hero"));
        assertTrue(fx.commands.contains("give Tester diamond 5.0"), "Expected resolved command, got: " + fx.commands);
        assertTrue(fx.messages.stream().map(Phase2NativeDialogTest::plain).anyMatch(m -> m.equals("Thanks Alice color=blue")),
            "Expected resolved message, got: " + fx.messages.stream().map(Phase2NativeDialogTest::plain).toList());

        // Forged actions remain blocked by allowedActions even when inputs are supplied.
        fx.engine.handleClickAction(fx.player, "set_state:hero=HACKED", extracted);
        assertEquals("Alice", fx.engine.sessionState(fx.player).get("hero"));
        fx.engine.handleClickAction(fx.player, "command:op Hacker", extracted);
        assertTrue(fx.commands.stream().noneMatch(c -> c.contains("Hacker")));
        fx.engine.handleClickAction(fx.player, "console:op Hacker", extracted);
        assertTrue(fx.commands.stream().noneMatch(c -> c.contains("Hacker")));

        // Java canvas actionIds containing literal {input.<key>} also resolve through ClickContext / handleClickAction.
        fx.engine.registerMenu("java_inputs", ctx -> {
            PixelCanvas c = new PixelCanvas(ctx.atlas(), 160, 40);
            c.addInput(DialogInputSpec.TextInput.of("hero", Component.text("Hero")));
            c.addHitbox(ctx.atlas().get("hit_48x16"), 4, 4,
                "set_state:java_hero={input.hero};msg:Java {input.hero}", null);
            return c;
        }, null, null, null);
        fx.engine.reloadAll();
        fx.engine.markPackLoaded(fx.pid, true);
        fx.engine.open(fx.player, "java_inputs", Map.of());
        fx.messages.clear();
        fx.engine.handleClickAction(fx.player, "set_state:java_hero={input.hero};msg:Java {input.hero}", Map.of("hero", "Bob"));
        assertEquals("Bob", fx.engine.sessionState(fx.player).get("java_hero"));
        assertTrue(fx.messages.stream().map(Phase2NativeDialogTest::plain).anyMatch(m -> m.equals("Java Bob")));
    }

    // ---------- 8. Hitboxes, tooltips, native clicks, URL validation ----------

    @Test
    void hitboxTooltipsNativeClicksUrlValidationAndYamlHitboxes() {
        // Strict URL validation
        assertEquals("http://example.com/a?b=1", PixelCanvas.validateHttpUrl("http://example.com/a?b=1"));
        assertEquals("https://docs.papermc.io/paper", PixelCanvas.validateHttpUrl("https://docs.papermc.io/paper"));
        for (String bad : new String[]{null, "", "   ", "javascript:alert(1)", "file:///etc/passwd",
            "data:text/html,hi", "ftp://example.com", "https://bad host", "https://example.com\nfoo",
            "http://", "https://example.com\tfoo"}) {
            assertThrows(IllegalArgumentException.class, () -> PixelCanvas.validateHttpUrl(bad), "Unsafe URL accepted: " + bad);
        }
        assertThrows(IllegalArgumentException.class, () -> new PixelCanvas.HitClick.OpenUrl("javascript:alert(1)"));
        assertThrows(IllegalArgumentException.class, () -> new PixelCanvas.HitClick.Custom(null));
        assertThrows(IllegalArgumentException.class, () -> new PixelCanvas.HitClick.CopyToClipboard(null));
        assertThrows(IllegalArgumentException.class, () -> new PixelCanvas.HitClick.SuggestCommand(null));
        assertEquals("https://example.com/ok", new PixelCanvas.HitClick.OpenUrl("https://example.com/ok").url());

        // Java API hitboxes + tooltips + item hover
        SpriteAtlas atlas = new SpriteAtlas();
        atlas.registerHitbox("hb", 32, 16, 0);
        SpriteAtlas.Sprite hit = atlas.get("hb");
        PixelCanvas canvas = new PixelCanvas(atlas, 200, 40);
        canvas.addHitbox(hit, 4, 0, "custom_action", Component.text("Tip line 1").append(Component.newline()).append(Component.text("line 2")));
        canvas.addItemHitbox(hit, 30, 0, "item_action", new StubItemStack(Material.DIAMOND, 7));
        canvas.addUrlHitbox(hit, 60, 0, "https://docs.papermc.io/paper", Component.text("Open docs"));
        canvas.addCopyHitbox(hit, 90, 0, "/dialogapi open shop", null);
        canvas.addSuggestHitbox(hit, 120, 0, "/dialogapi open shop", null);

        List<Styled> styled = collectStyled(canvas.compile());
        Styled custom = findCustom(styled, "custom_action");
        assertNotNull(custom.hover());
        assertEquals(HoverEvent.Action.SHOW_TEXT, custom.hover().action());
        assertEquals("Tip line 1\nline 2", plain(assertInstanceOf(Component.class, custom.hover().value())));

        Styled item = findCustom(styled, "item_action");
        assertNotNull(item.hover());
        assertEquals(HoverEvent.Action.SHOW_ITEM, item.hover().action());
        HoverEvent.ShowItem showItem = assertInstanceOf(HoverEvent.ShowItem.class, item.hover().value());
        assertEquals(Key.key("minecraft:diamond"), showItem.item());
        assertEquals(7, showItem.count());

        Styled url = findByClickAction(styled, "open_url");
        assertEquals("https://docs.papermc.io/paper", payloadText(url.click()));
        assertNotNull(url.hover());
        assertEquals(HoverEvent.Action.SHOW_TEXT, url.hover().action());
        assertEquals("Open docs", plain(assertInstanceOf(Component.class, url.hover().value())));

        Styled copy = findByClickAction(styled, "copy_to_clipboard");
        assertEquals("/dialogapi open shop", payloadText(copy.click()));
        assertNull(copy.hover());

        Styled suggest = findByClickAction(styled, "suggest_command");
        assertEquals("/dialogapi open shop", payloadText(suggest.click()));
        assertNull(suggest.hover());

        // YAML hitboxes: multi-line tooltips with placeholders, open_url / copy / suggest native actions
        YamlMenu menu = YamlMenu.load(new StringReader("""
            id: hits
            width: 200
            height: 60
            elements:
              - type: hitbox
                x: 4
                y: 0
                width: 48
                height: 16
                action: "set_state:go"
                tooltip: |
                  Line {player}
                  Second {value}
              - type: hitbox
                x: 60
                y: 0
                width: 48
                height: 16
                action: "open_url:https://docs.papermc.io/paper?x=1"
                tooltip: "Docs"
              - type: hitbox
                x: 4
                y: 24
                width: 48
                height: 16
                action: "copy:/dialogapi open shop"
              - type: hitbox
                x: 60
                y: 24
                width: 48
                height: 16
                action: "suggest:/dialogapi open {target}"
            """), "hits");
        ResourcePackBuilder.BuiltPack built = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(menu::contributeToAtlas), Map.of());
        PixelCanvas rendered = menu.render(built.atlas(), Map.of("player", "Alice", "value", 7, "target", "shop"));
        List<Styled> yamlStyled = collectStyled(rendered.compile());
        Styled yCustom = findCustom(yamlStyled, "set_state:go");
        assertNotNull(yCustom.hover());
        assertEquals(HoverEvent.Action.SHOW_TEXT, yCustom.hover().action());
        String tip = plain(assertInstanceOf(Component.class, yCustom.hover().value()));
        assertTrue(tip.contains("Line Alice") && tip.contains("Second 7"), "Tooltip placeholders not resolved: " + tip);
        Styled yUrl = findByClickAction(yamlStyled, "open_url");
        assertEquals("https://docs.papermc.io/paper?x=1", payloadText(yUrl.click()));
        assertNotNull(yUrl.hover());
        assertEquals("Docs", plain(assertInstanceOf(Component.class, yUrl.hover().value())));
        Styled yCopy = findByClickAction(yamlStyled, "copy_to_clipboard");
        assertEquals("/dialogapi open shop", payloadText(yCopy.click()));
        Styled ySuggest = findByClickAction(yamlStyled, "suggest_command");
        assertEquals("/dialogapi open shop", payloadText(ySuggest.click()));

        // Load-time unsafe open_url scheme rejection
        String[] badActions = {
            "open_url:javascript:alert(1)", "open_url:file:///etc/passwd", "open_url:data:text/html,hi",
            "open_url:ftp://example.com", "open_url:", "open_url:   ", "open_url:https://bad host",
            "open_url:https://example.com\\nfoo", "open_url:http://"
        };
        for (String action : badActions) {
            String yaml = "id: bad_url\nwidth: 100\nheight: 40\nelements:\n  - { type: hitbox, x: 4, y: 4, width: 48, height: 16, action: \"" + action + "\" }\n";
            assertYamlLoadThrows(yaml);
        }

        // Render-time unsafe dynamic open_url scheme rejection
        YamlMenu dynamic = YamlMenu.load(new StringReader("""
            id: dyn_url
            width: 100
            height: 40
            elements:
              - type: hitbox
                x: 4
                y: 4
                width: 48
                height: 16
                action: "open_url:{url}"
            """), "dyn_url");
        ResourcePackBuilder.BuiltPack dynBuilt = ResourcePackBuilder.build(
            ResourcePackBuilder.Options.defaults(), null, List.of(dynamic::contributeToAtlas), Map.of());
        assertDoesNotThrow(() -> dynamic.render(dynBuilt.atlas(), Map.of("url", "https://example.com/a?b=1")));
        for (String bad : new String[]{"javascript:alert(1)", "file:///etc/passwd", "data:text/html,hi",
            "ftp://example.com", "", "   ", "https://bad host", "https://example.com\nfoo", "http://"}) {
            assertThrows(IllegalArgumentException.class, () -> dynamic.render(dynBuilt.atlas(), Map.of("url", bad)),
                "Render-time unsafe URL accepted: " + bad);
        }
    }

    // ---------- 9. Player heads & native atlas sprites ----------

    @Test
    void playerHeadsAndAtlasSpritesJavaAndYaml() {
        SpriteAtlas atlas = new SpriteAtlas();
        PixelCanvas canvas = new PixelCanvas(atlas, 200, 64);
        UUID id = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        UUID playerId = UUID.randomUUID();
        Player stub = fakePlayer(playerId, "Hero", new ArrayList<>(), new ArrayList<>());
        Key sprite = Key.key("minecraft", "block/stone");
        Key customAtlas = Key.key("custom", "atlas");
        Key customSprite = Key.key("custom", "gem");

        canvas.drawPlayerHead(id, 10, 2, true);
        canvas.drawPlayerHead("Notch", 20, 11, false);
        canvas.drawPlayerHead(stub, 30, 20, true);
        canvas.drawAtlasSprite(sprite, 40, 31);
        canvas.drawAtlasSprite(customAtlas, customSprite, 50, 40);

        List<ObjectAt> objects = collectObjectDraws(canvas.compile());
        assertEquals(5, objects.size());

        ObjectAt idHead = findObject(objects, oc -> oc.contents() instanceof PlayerHeadObjectContents ph && id.equals(ph.id()));
        assertEquals(2 / DialogFonts.LINE_HEIGHT, idHead.line());
        PlayerHeadObjectContents idContents = (PlayerHeadObjectContents) idHead.component().contents();
        assertTrue(idContents.hat());
        assertEquals(id, idContents.id());

        ObjectAt nameHead = findObject(objects, oc -> oc.contents() instanceof PlayerHeadObjectContents ph && "Notch".equals(ph.name()));
        assertEquals(11 / DialogFonts.LINE_HEIGHT, nameHead.line());
        PlayerHeadObjectContents nameContents = (PlayerHeadObjectContents) nameHead.component().contents();
        assertFalse(nameContents.hat());
        assertEquals("Notch", nameContents.name());

        ObjectAt playerHead = findObject(objects, oc -> oc.contents() instanceof PlayerHeadObjectContents ph && playerId.equals(ph.id()));
        assertEquals(20 / DialogFonts.LINE_HEIGHT, playerHead.line());
        PlayerHeadObjectContents playerContents = (PlayerHeadObjectContents) playerHead.component().contents();
        assertTrue(playerContents.hat());
        assertEquals(playerId, playerContents.id());

        ObjectAt defaultSprite = findObject(objects, oc -> oc.contents() instanceof SpriteObjectContents sc && sprite.equals(sc.sprite()));
        assertEquals(31 / DialogFonts.LINE_HEIGHT, defaultSprite.line());
        SpriteObjectContents defaultSpriteContents = (SpriteObjectContents) defaultSprite.component().contents();
        assertEquals(SpriteObjectContents.DEFAULT_ATLAS, defaultSpriteContents.atlas());
        assertEquals(sprite, defaultSpriteContents.sprite());

        ObjectAt customSpriteObj = findObject(objects, oc -> oc.contents() instanceof SpriteObjectContents sc && customSprite.equals(sc.sprite()));
        assertEquals(40 / DialogFonts.LINE_HEIGHT, customSpriteObj.line());
        SpriteObjectContents customSpriteContents = (SpriteObjectContents) customSpriteObj.component().contents();
        assertEquals(customAtlas, customSpriteContents.atlas());
        assertEquals(customSprite, customSpriteContents.sprite());

        assertThrows(IllegalArgumentException.class, () -> canvas.drawPlayerHead((UUID) null, 0, 0, true));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawPlayerHead("   ", 0, 0, true));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawPlayerHead((Player) null, 0, 0, true));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawAtlasSprite((Key) null, 0, 0));
        assertThrows(IllegalArgumentException.class, () -> canvas.drawPlayerHead(id, 0, 64, true));

        // YAML player_head & atlas_sprite
        YamlMenu menu = YamlMenu.load(new StringReader("""
            id: heads
            width: 220
            height: 80
            elements:
              - { type: player_head, player: "{target}", x: 4, y: 2 }
              - { type: player_head, uuid: "123e4567-e89b-12d3-a456-426614174000", hat: false, x: 20, y: 12 }
              - { type: player_head, player: "Ignored", uuid: "not-a-uuid", x: 40, y: 22 }
              - { type: player_head, player: "Hidden", when: "show_hidden == true", x: 60, y: 32 }
              - { type: atlas_sprite, sprite: "minecraft:block/stone", x: 80, y: 4 }
              - { type: atlas_sprite, atlas: "custom:atlas", sprite: "custom:gem", x: 100, y: 14, when: "show_hidden == true" }
            """), "heads");
        PixelCanvas rendered = menu.render(new SpriteAtlas(), Map.of("target", "Alice", "show_hidden", true));
        List<ObjectAt> yamlObjects = collectObjectDraws(rendered.compile());
        assertEquals(6, yamlObjects.size());

        ObjectAt alice = findObject(yamlObjects, oc -> oc.contents() instanceof PlayerHeadObjectContents ph && "Alice".equals(ph.name()));
        assertEquals(2 / DialogFonts.LINE_HEIGHT, alice.line());
        assertTrue(((PlayerHeadObjectContents) alice.component().contents()).hat());
        ObjectAt uuidHead = findObject(yamlObjects, oc -> oc.contents() instanceof PlayerHeadObjectContents ph && id.equals(ph.id()));
        assertEquals(12 / DialogFonts.LINE_HEIGHT, uuidHead.line());
        assertFalse(((PlayerHeadObjectContents) uuidHead.component().contents()).hat());
        ObjectAt ignored = findObject(yamlObjects, oc -> oc.contents() instanceof PlayerHeadObjectContents ph && "Ignored".equals(ph.name()));
        assertEquals(22 / DialogFonts.LINE_HEIGHT, ignored.line());
        ObjectAt hiddenHead = findObject(yamlObjects, oc -> oc.contents() instanceof PlayerHeadObjectContents ph && "Hidden".equals(ph.name()));
        assertEquals(32 / DialogFonts.LINE_HEIGHT, hiddenHead.line());
        ObjectAt yamlDefaultSprite = findObject(yamlObjects, oc -> oc.contents() instanceof SpriteObjectContents sc
            && sc.sprite().equals(Key.key("minecraft", "block/stone")));
        assertEquals(4 / DialogFonts.LINE_HEIGHT, yamlDefaultSprite.line());
        assertEquals(SpriteObjectContents.DEFAULT_ATLAS, ((SpriteObjectContents) yamlDefaultSprite.component().contents()).atlas());
        ObjectAt yamlCustomSprite = findObject(yamlObjects, oc -> oc.contents() instanceof SpriteObjectContents sc
            && sc.sprite().equals(Key.key("custom", "gem")));
        assertEquals(14 / DialogFonts.LINE_HEIGHT, yamlCustomSprite.line());
        assertEquals(Key.key("custom", "atlas"), ((SpriteObjectContents) yamlCustomSprite.component().contents()).atlas());

        PixelCanvas hidden = menu.render(new SpriteAtlas(), Map.of("target", "Alice", "show_hidden", false));
        assertEquals(4, collectObjectDraws(hidden.compile()).size(), "when: false must skip player_head and atlas_sprite elements");

        assertYamlLoadThrows("""
            id: bad_sprite
            width: 100
            height: 40
            elements:
              - { type: atlas_sprite, sprite: "   " }
            """);
    }

    // ---------- 10. PixelCanvas.fastSignature() full Phase 2 sensitivity ----------

    @Test
    void fastSignatureDistinctForAllPhase2Properties() {
        SpriteAtlas atlas = new SpriteAtlas();
        atlas.registerHitbox("sig_hit", 32, 16, 0);
        SpriteAtlas.Sprite hit = atlas.get("sig_hit");
        ItemStack diamond1 = new StubItemStack(Material.DIAMOND, 1);

        assertEquals(sig(atlas, c -> {}), sig(atlas, c -> {}), "Identical canvases must share a deterministic signature");

        // Inputs: addition and every individual field
        DialogInputSpec.TextInput textBase = new DialogInputSpec.TextInput("name", Component.text("Name"), 200, "init", 32, true, 2, 40);
        assertSigDiff(atlas, "add text input", c -> {}, c -> c.addInput(DialogInputSpec.TextInput.of("name", Component.text("Name"))));
        assertSigDiff(atlas, "text key", c -> c.addInput(textBase), c -> c.addInput(new DialogInputSpec.TextInput("other", Component.text("Name"), 200, "init", 32, true, 2, 40)));
        assertSigDiff(atlas, "text label", c -> c.addInput(textBase), c -> c.addInput(new DialogInputSpec.TextInput("name", Component.text("Other"), 200, "init", 32, true, 2, 40)));
        assertSigDiff(atlas, "text width", c -> c.addInput(textBase), c -> c.addInput(new DialogInputSpec.TextInput("name", Component.text("Name"), 240, "init", 32, true, 2, 40)));
        assertSigDiff(atlas, "text initial", c -> c.addInput(textBase), c -> c.addInput(new DialogInputSpec.TextInput("name", Component.text("Name"), 200, "changed", 32, true, 2, 40)));
        assertSigDiff(atlas, "text maxLength", c -> c.addInput(textBase), c -> c.addInput(new DialogInputSpec.TextInput("name", Component.text("Name"), 200, "init", 64, true, 2, 40)));
        assertSigDiff(atlas, "text labelVisible", c -> c.addInput(textBase), c -> c.addInput(new DialogInputSpec.TextInput("name", Component.text("Name"), 200, "init", 32, false, 2, 40)));
        assertSigDiff(atlas, "text multilineMaxLines", c -> c.addInput(textBase), c -> c.addInput(new DialogInputSpec.TextInput("name", Component.text("Name"), 200, "init", 32, true, 3, 40)));
        assertSigDiff(atlas, "text multilineHeight", c -> c.addInput(textBase), c -> c.addInput(new DialogInputSpec.TextInput("name", Component.text("Name"), 200, "init", 32, true, 2, 80)));
        assertSigDiff(atlas, "text multiline null vs set", c -> c.addInput(DialogInputSpec.TextInput.of("name", Component.text("Name"))), c -> c.addInput(textBase));

        DialogInputSpec.NumberRangeInput rangeBase = new DialogInputSpec.NumberRangeInput("num", Component.text("Num"), 200, 0f, 100f, 1f, 50f, "fmt");
        assertSigDiff(atlas, "add range input", c -> {}, c -> c.addInput(DialogInputSpec.NumberRangeInput.of("num", Component.text("Num"), 0f, 100f)));
        assertSigDiff(atlas, "range key", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num2", Component.text("Num"), 200, 0f, 100f, 1f, 50f, "fmt")));
        assertSigDiff(atlas, "range label", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num", Component.text("Other"), 200, 0f, 100f, 1f, 50f, "fmt")));
        assertSigDiff(atlas, "range width", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num", Component.text("Num"), 240, 0f, 100f, 1f, 50f, "fmt")));
        assertSigDiff(atlas, "range start", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num", Component.text("Num"), 200, 5f, 100f, 1f, 50f, "fmt")));
        assertSigDiff(atlas, "range end", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num", Component.text("Num"), 200, 0f, 90f, 1f, 50f, "fmt")));
        assertSigDiff(atlas, "range step", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num", Component.text("Num"), 200, 0f, 100f, 2f, 50f, "fmt")));
        assertSigDiff(atlas, "range step null", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num", Component.text("Num"), 200, 0f, 100f, null, 50f, "fmt")));
        assertSigDiff(atlas, "range initial", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num", Component.text("Num"), 200, 0f, 100f, 1f, 40f, "fmt")));
        assertSigDiff(atlas, "range initial null", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num", Component.text("Num"), 200, 0f, 100f, 1f, null, "fmt")));
        assertSigDiff(atlas, "range labelFormat", c -> c.addInput(rangeBase), c -> c.addInput(new DialogInputSpec.NumberRangeInput("num", Component.text("Num"), 200, 0f, 100f, 1f, 50f, "other")));

        DialogInputSpec.BooleanInput boolBase = new DialogInputSpec.BooleanInput("flag", Component.text("Flag"), false, "Yes", "No");
        assertSigDiff(atlas, "add boolean input", c -> {}, c -> c.addInput(DialogInputSpec.BooleanInput.of("flag", Component.text("Flag"), false)));
        assertSigDiff(atlas, "boolean key", c -> c.addInput(boolBase), c -> c.addInput(new DialogInputSpec.BooleanInput("flag2", Component.text("Flag"), false, "Yes", "No")));
        assertSigDiff(atlas, "boolean label", c -> c.addInput(boolBase), c -> c.addInput(new DialogInputSpec.BooleanInput("flag", Component.text("Other"), false, "Yes", "No")));
        assertSigDiff(atlas, "boolean initial", c -> c.addInput(boolBase), c -> c.addInput(new DialogInputSpec.BooleanInput("flag", Component.text("Flag"), true, "Yes", "No")));
        assertSigDiff(atlas, "boolean onTrue", c -> c.addInput(boolBase), c -> c.addInput(new DialogInputSpec.BooleanInput("flag", Component.text("Flag"), false, "ON", "No")));
        assertSigDiff(atlas, "boolean onFalse", c -> c.addInput(boolBase), c -> c.addInput(new DialogInputSpec.BooleanInput("flag", Component.text("Flag"), false, "Yes", "OFF")));

        List<DialogInputSpec.SingleOptionInput.OptionEntry> selEntries = List.of(
            new DialogInputSpec.SingleOptionInput.OptionEntry("a", Component.text("A"), false),
            new DialogInputSpec.SingleOptionInput.OptionEntry("b", Component.text("B"), true));
        DialogInputSpec.SingleOptionInput selBase = new DialogInputSpec.SingleOptionInput("pick", Component.text("Pick"), 200, true, selEntries);
        assertSigDiff(atlas, "add select input", c -> {}, c -> c.addInput(DialogInputSpec.SingleOptionInput.of("pick", Component.text("Pick"), selEntries)));
        assertSigDiff(atlas, "select key", c -> c.addInput(selBase), c -> c.addInput(new DialogInputSpec.SingleOptionInput("pick2", Component.text("Pick"), 200, true, selEntries)));
        assertSigDiff(atlas, "select label", c -> c.addInput(selBase), c -> c.addInput(new DialogInputSpec.SingleOptionInput("pick", Component.text("Other"), 200, true, selEntries)));
        assertSigDiff(atlas, "select width", c -> c.addInput(selBase), c -> c.addInput(new DialogInputSpec.SingleOptionInput("pick", Component.text("Pick"), 240, true, selEntries)));
        assertSigDiff(atlas, "select labelVisible", c -> c.addInput(selBase), c -> c.addInput(new DialogInputSpec.SingleOptionInput("pick", Component.text("Pick"), 200, false, selEntries)));
        assertSigDiff(atlas, "select entries ids", c -> c.addInput(selBase), c -> c.addInput(new DialogInputSpec.SingleOptionInput("pick", Component.text("Pick"), 200, true, List.of(
            new DialogInputSpec.SingleOptionInput.OptionEntry("a", Component.text("A"), false),
            new DialogInputSpec.SingleOptionInput.OptionEntry("c", Component.text("B"), true)))));
        assertSigDiff(atlas, "select entries initial", c -> c.addInput(selBase), c -> c.addInput(new DialogInputSpec.SingleOptionInput("pick", Component.text("Pick"), 200, true, List.of(
            new DialogInputSpec.SingleOptionInput.OptionEntry("a", Component.text("A"), true),
            new DialogInputSpec.SingleOptionInput.OptionEntry("b", Component.text("B"), false)))));
        assertSigDiff(atlas, "select entries display", c -> c.addInput(selBase), c -> c.addInput(new DialogInputSpec.SingleOptionInput("pick", Component.text("Pick"), 200, true, List.of(
            new DialogInputSpec.SingleOptionInput.OptionEntry("a", Component.text("Alpha"), false),
            new DialogInputSpec.SingleOptionInput.OptionEntry("b", Component.text("B"), true)))));

        // Item bodies
        ItemBodySpec itemBase = new ItemBodySpec(diamond1, Component.text("Desc"), 200, true, true, 16, 16);
        assertSigDiff(atlas, "add item body", c -> {}, c -> c.addItemBody(ItemBodySpec.of(diamond1)));
        assertSigDiff(atlas, "item material", c -> c.addItemBody(itemBase), c -> c.addItemBody(new ItemBodySpec(new StubItemStack(Material.STONE, 1), Component.text("Desc"), 200, true, true, 16, 16)));
        assertSigDiff(atlas, "item amount", c -> c.addItemBody(itemBase), c -> c.addItemBody(new ItemBodySpec(new StubItemStack(Material.DIAMOND, 2), Component.text("Desc"), 200, true, true, 16, 16)));
        assertSigDiff(atlas, "item description", c -> c.addItemBody(itemBase), c -> c.addItemBody(new ItemBodySpec(diamond1, Component.text("Other"), 200, true, true, 16, 16)));
        assertSigDiff(atlas, "item description null", c -> c.addItemBody(itemBase), c -> c.addItemBody(new ItemBodySpec(diamond1, null, 200, true, true, 16, 16)));
        assertSigDiff(atlas, "item descriptionWidth", c -> c.addItemBody(itemBase), c -> c.addItemBody(new ItemBodySpec(diamond1, Component.text("Desc"), 150, true, true, 16, 16)));
        assertSigDiff(atlas, "item showDecorations", c -> c.addItemBody(itemBase), c -> c.addItemBody(new ItemBodySpec(diamond1, Component.text("Desc"), 200, false, true, 16, 16)));
        assertSigDiff(atlas, "item showTooltip", c -> c.addItemBody(itemBase), c -> c.addItemBody(new ItemBodySpec(diamond1, Component.text("Desc"), 200, true, false, 16, 16)));
        assertSigDiff(atlas, "item width", c -> c.addItemBody(itemBase), c -> c.addItemBody(new ItemBodySpec(diamond1, Component.text("Desc"), 200, true, true, 24, 16)));
        assertSigDiff(atlas, "item height", c -> c.addItemBody(itemBase), c -> c.addItemBody(new ItemBodySpec(diamond1, Component.text("Desc"), 200, true, true, 16, 24)));

        // Submit buttons
        DialogButtonSpec buttonBase = new DialogButtonSpec(Component.text("Apply"), Component.text("Tip"), 150, "submit");
        assertSigDiff(atlas, "add submit button", c -> {}, c -> c.addSubmitButton(DialogButtonSpec.of("Apply", "submit")));
        assertSigDiff(atlas, "button label", c -> c.addSubmitButton(buttonBase), c -> c.addSubmitButton(new DialogButtonSpec(Component.text("Other"), Component.text("Tip"), 150, "submit")));
        assertSigDiff(atlas, "button tooltip", c -> c.addSubmitButton(buttonBase), c -> c.addSubmitButton(new DialogButtonSpec(Component.text("Apply"), Component.text("Other"), 150, "submit")));
        assertSigDiff(atlas, "button tooltip null", c -> c.addSubmitButton(buttonBase), c -> c.addSubmitButton(new DialogButtonSpec(Component.text("Apply"), null, 150, "submit")));
        assertSigDiff(atlas, "button width", c -> c.addSubmitButton(buttonBase), c -> c.addSubmitButton(new DialogButtonSpec(Component.text("Apply"), Component.text("Tip"), 120, "submit")));
        assertSigDiff(atlas, "button actionId", c -> c.addSubmitButton(buttonBase), c -> c.addSubmitButton(new DialogButtonSpec(Component.text("Apply"), Component.text("Tip"), 150, "submit2")));

        // Hitboxes: tooltip text vs item hover vs native click types/targets
        assertSigDiff(atlas, "add hitbox", c -> {}, c -> c.addHitbox(hit, 4, 0, "act", null));
        assertSigDiff(atlas, "hitbox action", c -> c.addHitbox(hit, 4, 0, "act", null), c -> c.addHitbox(hit, 4, 0, "act2", null));
        assertSigDiff(atlas, "hitbox tooltip vs none", c -> c.addHitbox(hit, 4, 0, "act", null), c -> c.addHitbox(hit, 4, 0, "act", Component.text("Tip")));
        assertSigDiff(atlas, "hitbox tooltip text", c -> c.addHitbox(hit, 4, 0, "act", Component.text("Tip")), c -> c.addHitbox(hit, 4, 0, "act", Component.text("Other")));
        assertSigDiff(atlas, "hitbox tooltip vs item hover", c -> c.addHitbox(hit, 4, 0, "act", Component.text("Tip")), c -> c.addItemHitbox(hit, 4, 0, "act", diamond1));
        assertSigDiff(atlas, "item hover material", c -> c.addItemHitbox(hit, 4, 0, "act", diamond1), c -> c.addItemHitbox(hit, 4, 0, "act", new StubItemStack(Material.STONE, 1)));
        assertSigDiff(atlas, "item hover count", c -> c.addItemHitbox(hit, 4, 0, "act", diamond1), c -> c.addItemHitbox(hit, 4, 0, "act", new StubItemStack(Material.DIAMOND, 2)));
        assertSigDiff(atlas, "item hover action", c -> c.addItemHitbox(hit, 4, 0, "act", diamond1), c -> c.addItemHitbox(hit, 4, 0, "act2", diamond1));

        assertSigDiff(atlas, "native open_url vs copy", c -> c.addUrlHitbox(hit, 4, 0, "https://example.com/a", null), c -> c.addCopyHitbox(hit, 4, 0, "https://example.com/a", null));
        assertSigDiff(atlas, "native copy vs suggest", c -> c.addCopyHitbox(hit, 4, 0, "/go", null), c -> c.addSuggestHitbox(hit, 4, 0, "/go", null));
        assertSigDiff(atlas, "native suggest vs custom", c -> c.addSuggestHitbox(hit, 4, 0, "/go", null), c -> c.addHitbox(hit, 4, 0, "/go", null));
        assertSigDiff(atlas, "native url target", c -> c.addUrlHitbox(hit, 4, 0, "https://example.com/a", null), c -> c.addUrlHitbox(hit, 4, 0, "https://example.com/b", null));
        assertSigDiff(atlas, "native copy target", c -> c.addCopyHitbox(hit, 4, 0, "/go", null), c -> c.addCopyHitbox(hit, 4, 0, "/other", null));
        assertSigDiff(atlas, "native suggest target", c -> c.addSuggestHitbox(hit, 4, 0, "/go", null), c -> c.addSuggestHitbox(hit, 4, 0, "/other", null));
        assertSigDiff(atlas, "native url tooltip", c -> c.addUrlHitbox(hit, 4, 0, "https://example.com/a", null), c -> c.addUrlHitbox(hit, 4, 0, "https://example.com/a", Component.text("Tip")));

        // Object components: player heads and atlas sprites
        UUID uuid1 = UUID.fromString("123e4567-e89b-12d3-a456-426614174000");
        UUID uuid2 = UUID.fromString("123e4567-e89b-12d3-a456-426614174001");
        assertSigDiff(atlas, "add player head", c -> {}, c -> c.drawPlayerHead(uuid1, 4, 2, true));
        assertSigDiff(atlas, "player head uuid", c -> c.drawPlayerHead(uuid1, 4, 2, true), c -> c.drawPlayerHead(uuid2, 4, 2, true));
        assertSigDiff(atlas, "player head name", c -> c.drawPlayerHead("Alice", 4, 2, true), c -> c.drawPlayerHead("Bob", 4, 2, true));
        assertSigDiff(atlas, "player head hat", c -> c.drawPlayerHead(uuid1, 4, 2, true), c -> c.drawPlayerHead(uuid1, 4, 2, false));
        assertSigDiff(atlas, "player head x", c -> c.drawPlayerHead(uuid1, 4, 2, true), c -> c.drawPlayerHead(uuid1, 5, 2, true));
        assertSigDiff(atlas, "player head y", c -> c.drawPlayerHead(uuid1, 4, 2, true), c -> c.drawPlayerHead(uuid1, 4, 3, true));
        assertSigDiff(atlas, "player head uuid vs name", c -> c.drawPlayerHead(uuid1, 4, 2, true), c -> c.drawPlayerHead("Alice", 4, 2, true));

        Key sprite1 = Key.key("minecraft", "block/stone");
        Key sprite2 = Key.key("minecraft", "block/dirt");
        Key atlas1 = Key.key("custom", "atlas");
        Key atlas2 = Key.key("custom", "other_atlas");
        assertSigDiff(atlas, "add atlas sprite", c -> {}, c -> c.drawAtlasSprite(sprite1, 4, 2));
        assertSigDiff(atlas, "atlas sprite key", c -> c.drawAtlasSprite(sprite1, 4, 2), c -> c.drawAtlasSprite(sprite2, 4, 2));
        assertSigDiff(atlas, "atlas sprite custom atlas", c -> c.drawAtlasSprite(sprite1, 4, 2), c -> c.drawAtlasSprite(atlas1, sprite1, 4, 2));
        assertSigDiff(atlas, "atlas sprite custom atlas key", c -> c.drawAtlasSprite(atlas1, sprite1, 4, 2), c -> c.drawAtlasSprite(atlas2, sprite1, 4, 2));
        assertSigDiff(atlas, "atlas sprite x", c -> c.drawAtlasSprite(sprite1, 4, 2), c -> c.drawAtlasSprite(sprite1, 5, 2));
        assertSigDiff(atlas, "atlas sprite y", c -> c.drawAtlasSprite(sprite1, 4, 2), c -> c.drawAtlasSprite(sprite1, 4, 3));
    }

    // ---------- helpers ----------

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static void assertYamlLoadThrows(String yaml) {
        assertThrows(IllegalArgumentException.class, () -> YamlMenu.load(new StringReader(yaml), "bad"), "Expected YAML load rejection for:\n" + yaml);
    }

    private static String sig(SpriteAtlas atlas, Consumer<PixelCanvas> mutator) {
        PixelCanvas canvas = new PixelCanvas(atlas, 200, 40);
        mutator.accept(canvas);
        return canvas.fastSignature();
    }

    private static void assertSigDiff(SpriteAtlas atlas, String label, Consumer<PixelCanvas> a, Consumer<PixelCanvas> b) {
        String sa = sig(atlas, a);
        String sb = sig(atlas, b);
        assertNotEquals(sa, sb, "fastSignature collision for: " + label);
        assertEquals(sa, sig(atlas, a), "fastSignature must be deterministic for: " + label);
        assertEquals(sb, sig(atlas, b), "fastSignature must be deterministic for: " + label);
    }

    private static DialogResponseView responseView(Map<String, String> texts, Map<String, Boolean> bools,
                                                   Map<String, Float> floats, Set<String> throwingKeys) {
        return (DialogResponseView) Proxy.newProxyInstance(DialogResponseView.class.getClassLoader(), new Class<?>[]{DialogResponseView.class},
            (proxy, method, args) -> {
                String key = args != null && args.length == 1 && args[0] != null ? String.valueOf(args[0]) : null;
                if (key != null && throwingKeys != null && throwingKeys.contains(key)) {
                    throw new IllegalStateException("Throwing dialog response field: " + key);
                }
                return switch (method.getName()) {
                    case "getText" -> texts.get(key);
                    case "getBoolean" -> bools.get(key);
                    case "getFloat" -> floats.get(key);
                    case "payload" -> null;
                    case "toString" -> "FakeDialogResponseView";
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "equals" -> proxy == args[0];
                    default -> defaultValue(method.getReturnType());
                };
            });
    }

    private static PlayerCustomClickEvent clickEvent(Key identifier, BinaryTagHolder tag, DialogResponseView view, boolean throwOnView) {
        return new PlayerCustomClickEvent(identifier, null) {
            @Override public BinaryTagHolder getTag() { return tag; }
            @Override public DialogResponseView getDialogResponseView() {
                if (throwOnView) throw new IllegalStateException("No dialog response view");
                return view;
            }
        };
    }

    private static Player fakePlayer(UUID id, String name, List<String> commands, List<Component> messages) {
        return (Player) Proxy.newProxyInstance(Player.class.getClassLoader(), new Class<?>[]{Player.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getUniqueId" -> id;
            case "getName" -> name;
            case "getPlayerProfile" -> null;
            case "performCommand" -> { commands.add(String.valueOf(args[0])); yield true; }
            case "sendMessage" -> {
                if (args != null) for (Object a : args) if (a instanceof Component c) messages.add(c);
                yield null;
            }
            case "isOnline" -> true;
            case "getPing" -> 0;
            case "getLocation" -> null;
            case "hasPermission" -> true;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> name;
            default -> defaultValue(method.getReturnType());
        });
    }

    private static Object defaultValue(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        return null;
    }

    /** Headless ItemStack test double (works on Paper 1.21.11 and 26.3 test runtimes). */
    private static final class StubItemStack extends ItemStack {
        private Material material;
        private int amount;

        StubItemStack(Material material, int amount) {
            super();
            this.material = material;
            this.amount = amount;
        }

        @Override public Material getType() { return material; }
        @Override public void setType(Material type) { this.material = type; }
        @Override public int getAmount() { return amount; }
        @Override public void setAmount(int amount) { this.amount = amount; }
        @Override public int getMaxStackSize() { return 64; }
        @Override public ItemMeta getItemMeta() { return null; }
        @Override public boolean hasItemMeta() { return false; }
        @Override public boolean setItemMeta(ItemMeta meta) { return false; }
        @Override public ItemStack clone() { return new StubItemStack(material, amount); }
        @Override public String toString() { return "StubItemStack{type=" + material + ", amount=" + amount + "}"; }
        @Override public int hashCode() { return java.util.Objects.hash(material, amount); }
        @Override public boolean equals(Object o) { return o instanceof StubItemStack other && material == other.material && amount == other.amount; }
        @Override public HoverEvent<HoverEvent.ShowItem> asHoverEvent(UnaryOperator<HoverEvent.ShowItem> op) { return null; }
    }

    private record ObjectAt(int line, ObjectComponent component) {}

    private static List<ObjectAt> collectObjectDraws(Component root) {
        List<ObjectAt> out = new ArrayList<>();
        walkObjects(root, new int[]{0}, out);
        return out;
    }

    private static void walkObjects(Component comp, int[] line, List<ObjectAt> out) {
        if (comp instanceof TextComponent tc) {
            String text = tc.content();
            for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '\n') line[0]++;
        }
        if (comp instanceof ObjectComponent oc) out.add(new ObjectAt(line[0], oc));
        for (Component child : comp.children()) walkObjects(child, line, out);
    }

    private static ObjectAt findObject(List<ObjectAt> objects, java.util.function.Predicate<ObjectComponent> predicate) {
        for (ObjectAt oa : objects) if (predicate.test(oa.component())) return oa;
        fail("No matching ObjectComponent found; objects=" + objects.stream().map(o -> String.valueOf(o.component().contents())).toList());
        return null;
    }

    private record Styled(TextComponent component, ClickEvent click, HoverEvent<?> hover) {}

    private static List<Styled> collectStyled(Component root) {
        List<Styled> out = new ArrayList<>();
        walkStyled(root, out);
        return out;
    }

    private static void walkStyled(Component comp, List<Styled> out) {
        if (comp instanceof TextComponent tc) {
            ClickEvent click = tc.style().clickEvent();
            HoverEvent<?> hover = tc.style().hoverEvent();
            if ((click != null || hover != null) && !tc.content().isEmpty()) out.add(new Styled(tc, click, hover));
        }
        for (Component child : comp.children()) walkStyled(child, out);
    }

    private static Styled findCustom(List<Styled> styled, String action) {
        for (Styled s : styled) {
            if (s.click() != null && s.click().payload() instanceof ClickEvent.Payload.Custom custom) {
                String decoded = PixelCanvas.decodeSnbtAction(custom.nbt().string());
                if (action.equals(decoded)) return s;
            }
        }
        fail("No custom click action found for: " + action);
        return null;
    }

    private static Styled findByClickAction(List<Styled> styled, String actionName) {
        for (Styled s : styled) {
            if (s.click() != null && actionName.equals(s.click().action().toString())) return s;
        }
        fail("No click component found with action: " + actionName + " (found " +
            styled.stream().filter(s -> s.click() != null).map(s -> s.click().action().toString()).toList() + ")");
        return null;
    }

    private static String payloadText(ClickEvent click) {
        return assertInstanceOf(ClickEvent.Payload.Text.class, click.payload()).value();
    }

    private static final class CapturingPlatform implements DialogPlatform {
        int compiles, shows, closes;
        PixelCanvas lastCanvas;
        boolean lastHideFooter;
        final List<PixelCanvas> canvases = new ArrayList<>();
        Player lastShownPlayer;
        Dialog lastDialog;
        List<DialogInputSpec> lastSpecs;
        Map<String, Object> lastExtracted = Map.of();

        @Override public Dialog compileCanvas(PixelCanvas canvas, boolean hideFooter) {
            compiles++;
            lastCanvas = canvas;
            lastHideFooter = hideFooter;
            canvases.add(canvas);
            return null;
        }
        @Override public void showDialog(Player player, Dialog dialog) {
            shows++;
            lastShownPlayer = player;
            lastDialog = dialog;
        }
        @Override public void closeDialog(Player player) { closes++; }
        @Override public void setResourcePack(Player player, UUID packId, String url, byte[] sha1, Component prompt, boolean required) {}
        @Override public String extractClickAction(PlayerCustomClickEvent event) {
            return PaperDialogPlatform.INSTANCE.extractClickAction(event);
        }
        @Override public Map<String, Object> extractInputValues(PlayerCustomClickEvent event, List<DialogInputSpec> specs) {
            lastSpecs = specs == null ? List.of() : specs;
            Map<String, Object> extracted = PaperDialogPlatform.extractInputsFromView(
                event == null ? null : event.getDialogResponseView(), specs);
            lastExtracted = extracted;
            return extracted;
        }
    }

    private static final class Fixture {
        final Path tmpDir;
        final YamlConfiguration cfg = new YamlConfiguration();
        final AtomicLong clock = new AtomicLong();
        final Plugin plugin;
        final CapturingPlatform platform = new CapturingPlatform();
        final DialogEngine engine;
        final UUID pid = UUID.randomUUID();
        final List<String> commands = new ArrayList<>();
        final List<Component> messages = new ArrayList<>();
        final Player player;

        Fixture(Path tmpDir) {
            this.tmpDir = tmpDir;
            cfg.set("pack.hosting", "none");
            cfg.set("pack.disable-menu-blur", true);
            cfg.set("pack.transparent-menu-backdrop", true);
            cfg.set("pack.include-chrome-shaders", true);
            cfg.set("cache.prewarm", false);
            cfg.set("clicks.min-interval-ms", 0);
            Logger logger = Logger.getLogger("Phase2NativeDialogTest");
            plugin = (Plugin) Proxy.newProxyInstance(Plugin.class.getClassLoader(), new Class<?>[]{Plugin.class}, (proxy, method, args) -> switch (method.getName()) {
                case "getDataFolder" -> tmpDir.toFile();
                case "getConfig" -> cfg;
                case "getLogger" -> logger;
                case "getName" -> "Phase2TestPlugin";
                case "isEnabled" -> true;
                case "reloadConfig" -> null;
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "Phase2TestPlugin";
                default -> defaultValue(method.getReturnType());
            });
            engine = new DialogEngine(plugin, platform, clock::get);
            player = fakePlayer(pid, "Tester", commands, messages);
        }
    }
}
