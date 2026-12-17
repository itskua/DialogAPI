# Java API guide

Build Paper 1.21.11 through 26.4 UI plugins on DialogAPI without writing resource pack builders, bitmap fonts, GLSL shaders, or HTTP servers. The repository uses a single universal Java 21 build with Gradle 9.9.4, shared conventions in `build-logic/`, and the `gradle/libs.versions.toml` version catalog. Every JAR targets Paper 1.21.11 through 26.4 on Java 21 or newer.

## Project setup

### `plugin.yml`

Declare a hard dependency on `DialogAPI` so Paper enables DialogAPI before your plugin's `onEnable()` runs:

```yaml
name: MyShopPlugin
version: '1.0.0'
main: com.example.myshop.MyShopPlugin
api-version: '1.21.11'
depend: [DialogAPI]
```

### Gradle (`build.gradle.kts`)

The repository is a single universal Java 21 multi-project build. The core plugin lives in `dialogapi/`, and the official addon lives under `addons/DialogAPI-Skript/`. Addon modules in this repository apply `id("dialogapi.plugin-conventions")` and depend on the core module directly:

```kotlin
dependencies {
    compileOnly(projects.dialogapi)
}
```

`addons/DialogAPI-Skript/build.gradle.kts` uses that pattern.

The core module group is `dev.kowa.dialogapi`, and its Maven coordinates are `dev.kowa.dialogapi:dialogapi:<mod.version>`, for example `dev.kowa.dialogapi:dialogapi:2.2.0`. `:dialogapi` configures `maven-publish` with sources and javadoc JARs and POM metadata; install it into the local Maven repository with `./gradlew :dialogapi:publishToMavenLocal`. The JAR filename is `DialogAPI-2.2.0.jar`.

External consumers can depend on the local publication while compiling against Paper 1.21.11 on Java 21:

```kotlin
repositories {
    mavenLocal()
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.nexomc.com/releases")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

dependencies {
    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    compileOnly("dev.kowa.dialogapi:dialogapi:2.2.0")
}
```

The single universal JAR supports Paper 1.21.11 through 26.4 on Java 21 or newer. Keep `plugin.yml` `api-version: '1.21.11'` as the bundled plugins do. If your plugin calls Paper 26.3-only APIs, compile against `io.papermc.paper:paper-api:26.3.build.277-stable` while continuing to target Java 21. The repository's `testPaper26All` task runs the test suite on JDK 25 against Paper `26.3.build.277-stable` using the exact compiled Java 21 JAR, and `verifyAbi` verifies class file major version `65` and resolves all external references against the Paper 26.3 / Adventure 5.2.0 classpath.

## Obtaining `DialogEngine`

DialogAPI exposes `DialogEngine` through the static facade `dev.kowa.dialogapi.DialogAPI` and through Bukkit's `ServicesManager` at `ServicePriority.Normal`:

```java
import dev.kowa.dialogapi.DialogAPI;
import dev.kowa.dialogapi.api.DialogEngine;

// Static facade
DialogEngine engine = DialogAPI.engine();

// Bukkit ServicesManager
DialogEngine engine = Bukkit.getServicesManager().load(DialogEngine.class);
```

Check `DialogAPI.isAvailable()` first if your plugin uses `softdepend: [DialogAPI]` instead of `depend: [DialogAPI]`.

## Core public API

| Type | Package | Role |
| --- | --- | --- |
| `DialogAPI` | `dev.kowa.dialogapi` | Static facade over the active `DialogEngine`, with parity for live menus, batch state, SPIs, and unregister helpers |
| `DialogEngine` | `dev.kowa.dialogapi.api` | Core service for asset registration, menus, live menus with `registerLiveMenu` and `openLive`, callbacks, prewarmers, `MenuOptions` access control, `PackHost` and `ActionHandler` and `PlaceholderProvider` registries, `MAX_HISTORY_DEPTH = 16` navigation stack (`pushMenu`, `popMenu`, `clearHistory`, `historyDepth`), `updateState` and `broadcastRefresh`, `handleClickAction(Player, String, Map<String, Object>)` with click inputs, `extractClickInputs(Player, PlayerCustomClickEvent)`, debug wireframe (`isDebugWireframe`, `setDebugWireframe`, `toggleDebugWireframe`, `openDebug`), lifecycle cleanup, `getOrCompile` and `pinDialog` caching, `packGeneration()`, live placeholders, pack host, and sessions |
| `DialogEngine.AssetRegistrar` | `dev.kowa.dialogapi.api` | Helper for registering icons, sprite sheets, animated strips, standalone PNGs (including HiDPI scaled variants), 9-slice panels and pre-baked 9-slice boxes, hitboxes, bars, icon Y rows, icon Y ranges, and raw pack files |
| `DialogEngine.MenuContext` | `dev.kowa.dialogapi.api` | Record `(Player player, String menuId, Map<String, Object> state, SpriteAtlas atlas, boolean packLoaded, long frameTick)` with a 5-argument constructor that passes `0L` for `frameTick` |
| `DialogEngine.ClickContext` | `dev.kowa.dialogapi.api` | Record `(Player player, String menuId, String action, Map<String, Object> state, DialogEngine engine, Map<String, Object> inputs)` with a 5-argument constructor defaulting inputs to an empty map, plus `inputs()`, `inputText`, `inputBoolean`, `inputFloat`, and `inputInt` |
| `DialogEngine.PackInfo` | `dev.kowa.dialogapi.api` | Record `(String sha1Hex, byte[] sha1Bytes, int fileCount, int zipBytes, String hostId, String hostSummary, boolean ready)` |
| `DialogEngine.MenuRenderer` | `dev.kowa.dialogapi.api` | Functional interface `PixelCanvas render(MenuContext ctx)` |
| `DialogEngine.ClickHandler` | `dev.kowa.dialogapi.api` | Functional interface `void onClick(ClickContext ctx)` |
| `DialogEngine.FallbackRenderer` | `dev.kowa.dialogapi.api` | Functional interface `Dialog renderFallback(MenuContext ctx)` plus default `FallbackView renderFallbackView(MenuContext ctx)` for allowlisted fallback actions |
| `DialogEngine.FallbackView` | `dev.kowa.dialogapi.api` | Record `(Dialog dialog, Set<String> allowedActions)`; defensively copies the action allowlist and offers a dialog-only constructor with an empty allowlist |
| `DialogEngine.IndexedCache` | `dev.kowa.dialogapi.api` | Lock-free `AtomicReferenceArray<Dialog>` cache (`get`, `put`, `clear`) for fixed-slot menus |
| `MenuOptions` | `dev.kowa.dialogapi.api` | Per-menu access control (`permission`, `commandOpenable`) with `builder()`, `of(...)`, `defaults()`, `publicMenu(boolean)`, `withPermission(...)`, and `withCommandOpenable(...)` |
| `DialogViewport` | `dev.kowa.dialogapi.api` | Responsive viewport presets `COMPACT` (`348x224` Auto-safe default) and `WIDE` (`552x288` desktop mode) with `id()`, `safeWidth()`, `safeHeight()`, `maxPlainMessageWidth()`, `toggled()`, `defaultViewport()`, `parse(String)`, and `parseOrNull(String)` |
| `DialogEngine.viewport(Player)` / `setViewport` / `toggleViewport` | `dev.kowa.dialogapi.api` | Reads the persisted viewport for a player, switches it with immediate re-render of an active session, or toggles between `compact` and `wide` |
| `ThemePalette` | `dev.kowa.dialogapi.api` | Immutable themable color contract with six built-in palettes (`OBSIDIAN_CYAN`, `GILDED_AETHER`, `PARCHMENT_CODEX`, `NETHER_EMBER`, `EMERALD_GROVE`, `VANILLA_SLATE`), token names, `resolveToken`, `resolveColor`, `isTokenRef`, `blend`, `fromYaml`, `fromConfig`, and `fromState` |
| `ThemeRegistry` | `dev.kowa.dialogapi.api` | Thread-safe registry of built-in and custom palettes with `ids()`, `all()`, `getOrNull`, `getOrDefault`, `contains`, `register`, `unregister`, `setDefaultTheme`, `defaultTheme`, `loadDirectory`, and `resolve(playerThemeId, menuThemeId, themeLocked)` |
| `DialogEngine.themes()` / `theme` / `setTheme` / `resetTheme` | `dev.kowa.dialogapi.api` | Returns the `ThemeRegistry`, resolves the active `ThemePalette` for a player or menu (`theme(player, menuId)` honors `theme:` / `theme-locked:`), persists and refreshes a player's theme, or clears their override |
| `DialogEngine.registeredMenuCommands()` | `dev.kowa.dialogapi.api` | Returns an unmodifiable map of declarative YAML `command:`/`aliases:` labels to menu IDs currently registered by loaded menus |
| `ActionHandler` | `dev.kowa.dialogapi.api` | Extensible click-action SPI handled through `registerActionType(prefix, handler)` / `unregisterActionType(prefix)`, returning `ActionHandler.ActionResult` (`CONTINUE`, `RERENDER`, `STOP`, `RERENDER_AND_STOP`); `ClickContext` receives submitted input values |
| `DialogInputSpec` | `dev.kowa.dialogapi.api.dialog` | Sealed interface for native dialog inputs: `TextInput`, `NumberRangeInput`, `BooleanInput`, and `SingleOptionInput` (with `OptionEntry`), each with builders and `of(...)` factories |
| `ItemBodySpec` | `dev.kowa.dialogapi.api.dialog` | Record `(ItemStack item, Component description, int descriptionWidth, boolean showDecorations, boolean showTooltip, int width, int height)` with `of(ItemStack)` and `builder(ItemStack)` |
| `DialogButtonSpec` | `dev.kowa.dialogapi.api.dialog` | Record `(Component label, Component tooltip, int width, String actionId)` with `of(...)` factories and `builder(...)` for native submit/action footer buttons |
| `DialogTypeSpec` | `dev.kowa.dialogapi.api.dialog` | Sealed interface selecting the native dialog layout: records `Notice` (`Notice.INSTANCE`), `MultiAction`, `Confirmation`, `DialogList`, and `ServerLinks`, with clamping constructors and `of(...)` factories |
| `PackHost` / `PackHostFactory` | `dev.kowa.dialogapi.pack.host` | Pluggable pack hosting SPI registered through `DialogEngine.registerPackHost(id, factory)` and built-ins `nexo`, `embedded`, `external`, and `none` |
| `DialogPlatform` / `PaperDialogPlatform` | `dev.kowa.dialogapi.platform` | Internal seam isolating Paper dialog, resource-pack, and click-event calls; defaults to `PaperDialogPlatform.INSTANCE`, with `compileCanvas(PixelCanvas, boolean)` and default 3-arg `compileCanvas(PixelCanvas, boolean, List<Dialog> resolvedChildDialogs)` for `dialog_list` child dialogs, default `extractInputValues(PlayerCustomClickEvent, List<DialogInputSpec>)` and `PaperDialogPlatform.extractInputsFromView(DialogResponseView, List<DialogInputSpec>)` |
| `ShaderOverlayRegistry` / `ShaderOverlaySpec` | `dev.kowa.dialogapi.pack` | Internal seam for ordered shader overlay partitions; fresh registries start with `oath_v75` (`75..96`) and `oath_v97` (`97..104`) |
| `DialogAnimations` | `dev.kowa.dialogapi.animation` | Frame selection, easing, RGB interpolation, pulse colors, palette cycling, and loop mode parsing for live UI rendering |
| `PixelCanvas` | `dev.kowa.dialogapi.canvas` | 2D pixel canvas (`1..992` by `1..360`), `drawSprite`, `drawBar(x, y, val, [total,] rgb)`, `drawSmoothBar`, `drawNineSlice`, `drawTileGrid`, `drawDashedLine`, `drawMarker`, `drawSolidRect`, `drawBoxOutline`, `drawText`, `drawMicro`, `drawWrappedText`, `drawWrappedMicro`, `subCanvas(offsetX, offsetY)` with `PixelCanvas.SubCanvas`, `occludeRegion`, `clearHitboxes`, `drawPlayerHead`, `drawAtlasSprite`, `addHitbox`, `addItemHitbox`, `addUrlHitbox`, `addCopyHitbox`, `addSuggestHitbox`, `HitClick`, `validateHttpUrl`, `itemHoverEvent`, `addInput`, `addItemBody`, `addSubmitButton`, `inputs()`, `itemBodies()`, `submitButtons()`, `setDialogType`, `dialogType()`, `setTitle`, `title()`, `setExternalTitle`, `externalTitle()`, `setSubmitColumns`, `submitColumns()`, `setDebugWireframe`, `isDebugWireframe`, `allowedActions()`, `fastSignature()`, `actionTag(action)`, `hitTest`, `compile()`, and `OBJECT_ADVANCE = 8` |
| `SpriteAtlas` | `dev.kowa.dialogapi.pack` | Sprite lookup (`get`, `getOrNull`, `allSprites`), font/atlas registration, HiDPI scaled standalones (`registerStandaloneScaled`, `computeScaledAdvance`), 9-slice registration (`registerNineSlice`, `getNineSlice`, `getNineSliceOrNull`, `NineSlice`), and smooth bar strips (`registerSmoothBarIcons`) |
| `DialogFonts` | `dev.kowa.dialogapi.pack` | Text measurement and formatting (`measure`, `measureMicro`, `truncate`, `wrap`, `truncateMicro`, `wrapMicro`, `space`) |
| `PlaceholderProvider` | `dev.kowa.dialogapi.api` | Functional interface `Object resolve(Player player, String key, Map<String, Object> state)` registered with `registerPlaceholder` and rendered into session state on open, live refresh, and active refreshes |
| `ThemePalette` / `ThemeRegistry` | `dev.kowa.dialogapi.api` | Theme palette contract (`bg`, `surface`, `surfaceAlt`, `elevated`, `recess`, `sheen`, `border`, `borderStrong`, `borderActive`, `divider`, `text`, `textSecondary`, `textMuted`, `textDim`, `onAccent`, `primary`, `primarySoft`, `success`, `gold`, `epic`, `danger`) and thread-safe registry of built-in plus `plugins/DialogAPI/themes/*.yml` palettes |
| `PlaceholderApiBridge` | `dev.kowa.dialogapi.api` | Reflection-only optional bridge to PlaceholderAPI with `resolve(Player, String)`, `isAvailable()`, and `setTestResolver(BiFunction<Player, String, String>)`; zero compile-time PlaceholderAPI dependency |

## Core events and session helpers

DialogAPI also fires four Bukkit events in package `dev.kowa.dialogapi.api`:

| Event | When it fires | Key accessors |
| --- | --- | --- |
| `DialogClickEvent` | When a player clicks an action in any DialogAPI menu, before built-in actions or a registered `ClickHandler` runs | `getPlayer`, `getMenuId`, `getAction`, `getState`, `getEngine`, `getInputs`, `inputs`, `inputText`, `inputBoolean`, `inputFloat`, `inputInt`; implements `Cancellable` |
| `DialogOpenEvent` | Before a menu is rendered and shown to a player | `getPlayer`, `getMenuId`, `getState`, `getEngine`; implementing `Cancellable` prevents the open |
| `DialogCloseEvent` | When a player session is closed or cleaned up | `getPlayer`, `getMenuId`, `getState`, `getEngine` |
| `DialogPackStatusEvent` | After DialogAPI records a resource pack response for a player | `getPlayer`, `getStatus`, `isLoaded`, `getEngine` |

Cancelling `DialogClickEvent` stops both built-in YAML actions and a registered Java `ClickHandler`. Cancelling `DialogOpenEvent` stops the open before the session changes. Rapid non-close clicks are rate-limited per player by `clicks.min-interval-ms` in `config.yml` (default `50` ms); an exact `close` action always bypasses the limiter so ESC and close buttons are never dropped.

`DialogEngine` exposes session helpers for integrations such as the Skript addon and scoreboard or GUI plugins:

| Method | Behavior |
| --- | --- |
| `activeMenuId(Player)` | Returns the lower-case active menu ID, or `null` when the player has no session |
| `sessionState(Player)` | Returns a snapshot of the active session state map, or `null` when no session is active |
| `setSessionState(Player, String key, Object value)` | Writes one state key and immediately re-renders the active menu |
| `updateState(Player, Map<String, Object> updates)` | Applies a batch of state updates (null values remove keys) and performs a single re-render; returns `false` when no session is active |
| `removeSessionState(Player, String key)` | Removes one state key and immediately re-renders the active menu |
| `refreshActive(Player)` | Re-renders and pushes the active menu using its current state |
| `broadcastRefresh(String menuId)` | Refreshes every active session for the lower-case menu ID and returns the number refreshed |
| `canOpenViaCommand(CommandSender, String menuId)` | Returns `true` when the menu exists and the sender is allowed to open it through `/dialogapi open` |

### Navigation history

`DialogEngine` keeps a bounded per-player menu history stack with `public static final int MAX_HISTORY_DEPTH = 16`. `pushMenu` records the active session (menu ID, state snapshot, live flag, refresh interval, and pinned keys) before opening the target menu; when the stack reaches 16 entries the oldest entry is dropped. `popMenu` restores the most recent entry whose menu still exists, restoring its state and live refresh settings. `open(...)` does not push history; use `push_menu:<id>` / `back` actions or the Java API below. Closing a session or `handlePlayerQuit` clears that player's history.

| Method | Behavior |
| --- | --- |
| `pushMenu(Player p, String menuId)` | Pushes the current session onto the bounded history stack and opens `menuId` with `null` initial state |
| `pushMenu(Player p, String menuId, Map<String, Object> state)` | Same, passing initial state to the pushed menu; throws `IllegalArgumentException` for unknown target menus |
| `popMenu(Player p)` | Pops and restores the previous menu; skips entries whose menu no longer exists, closes the dialog and returns `false` when no valid entry remains, otherwise returns `true` |
| `clearHistory(Player p)` | Removes all stored history entries for the player |
| `historyDepth(Player p)` | Returns the number of history entries currently stored for the player (`0` when none) |

`DialogAPI` exposes static facade mirrors: `pushMenu(Player, String)`, `pushMenu(Player, String, Map<String, Object>)`, `popMenu(Player)`, `clearHistory(Player)`, and `historyDepth(Player)`.

The `registerMenu` and `registerLiveMenu` overloads that accept `Map<String, Object> stateDefaults`, `boolean hideFooter`, and/or `MenuOptions` let Java registrations use the same default state, footer, and access-control behavior as YAML menus. Existing overloads default to empty state defaults, `hideFooter = true`, and `MenuOptions.defaults()`.

`DialogAPI` exposes static facade methods for this state API (`activeMenuId`, `sessionState`, `setSessionState`, `updateState`, `removeSessionState`, `refreshActive`, `broadcastRefresh`, `openLive`, `reloadAll`, and `canOpenViaCommand`).

For script-authored menus, see the [Skript addon guide](SKRIPT.md).

### Themes and palette tokens

`DialogEngine` loads `plugins/DialogAPI/themes/*.yml` on startup/reload into `ThemeRegistry` (seeded with the six built-in palettes) and selects the default from `config.yml` `theme:` (`obsidian_cyan` by default). Player theme overrides are persisted in the player's persistent data container; menu top-level `theme:` sets a menu default, while `theme-locked: true` ignores player overrides for that menu. `{theme}` and `when: "theme == gilded_aether"` resolve from session state, and YAML `color`/`fill`/`border`/`sheen`/`tint` fields accept `$token` specs such as `$surface`, `$text`, `$primary`, `$border_active`, `$gold`, and `$danger`.

```java
DialogEngine engine = DialogAPI.engine();

// List built-in + custom theme IDs and resolve a player's active palette
for (String id : engine.themes().ids()) {
    System.out.println(id);
}
ThemePalette active = engine.theme(player);            // persisted player override or default
ThemePalette menuTheme = engine.theme(player, "shop"); // honors menu theme: / theme-locked:

// Persist and live-refresh a player's theme, or restore their default
if (!engine.setTheme(player, "emerald_grove")) {
    player.sendMessage("Unknown theme");
}
engine.resetTheme(player);

// Resolve a token or register a custom palette programmatically
int primary = active.resolveColor("$primary", active.primary());
int blended = ThemePalette.blend(active.recess(), active.danger(), 0.20d);
engine.themes().register(new ThemePalette("my_theme", "My Theme", false,
    0x0B0D12, 0x11141C, 0x141822, 0x181D29, 0x0D1017, 0x1E2433,
    0x252C3E, 0x2F3952, 0x4CC9F0, 0x22293B,
    0xF4F6FA, 0xC4CCE0, 0x8C96B2, 0x677290, 0x0B0D12,
    0x4CC9F0, 0x8EE2FB, 0x52D17B, 0xE8A855, 0xB987F5, 0xE06C75));
```

Custom YAML themes support `id:`, optional `extends:`, optional `display-name:` / `light:`, and any subset of token keys (top-level or under `tokens:`), using `#RRGGBB` or another `$token` reference.

## Native dialog inputs, item bodies, and submit buttons

Phase 2 adds native Paper dialog form controls in package `dev.kowa.dialogapi.api.dialog`. Attach them to a `PixelCanvas` with `addInput`, `addItemBody`, and `addSubmitButton`; the default `PaperDialogPlatform` emits them as Paper `DialogInput`, `DialogBody.item`, and footer `ActionButton` entries alongside the compiled pixel `plain_message` body.

### `DialogInputSpec`

`DialogInputSpec` is a sealed interface permitting four records: `TextInput`, `NumberRangeInput`, `BooleanInput`, and `SingleOptionInput`. Every input key is validated by `DialogInputSpec.validateKey(String key)`: it must be non-null and non-blank, match `^[A-Za-z0-9_]+$` (`DialogInputSpec.KEY_PATTERN`), and must not be the reserved key `"action"`. `PixelCanvas.addInput` also rejects duplicate keys across the canvas.

| Variant | Record components | Defaults, constraints, and factories |
| --- | --- | --- |
| `DialogInputSpec.TextInput` | `(String key, Component label, int width, String initial, int maxLength, boolean labelVisible, Integer multilineMaxLines, Integer multilineHeight)` | `width` in `[1, 1024]`, `maxLength >= 1`, `multilineMaxLines >= 1`, `multilineHeight` in `[1, 512]` or `null`; `label` null becomes `Component.empty()`, `initial` null becomes `""`. `TextInput.of(key, label)` uses width `200`, initial `""`, maxLength `32`, labelVisible `true`, no multiline options. `TextInput.builder(key, label)` exposes `width`, `initial`, `maxLength`, `labelVisible`, `multilineMaxLines`, and `multilineHeight` |
| `DialogInputSpec.NumberRangeInput` | `(String key, Component label, int width, float start, float end, Float step, Float initial, String labelFormat)` | `width` in `[1, 1024]`; `start` and `end` finite with `start <= end`; `step` `null` or finite `> 0`; `initial` `null` or within `[start, end]`; blank `labelFormat` defaults to `"options.generic_value"`. `NumberRangeInput.of(key, label, start, end)` uses width `200`, no step, no initial, and `options.generic_value`. `NumberRangeInput.builder(key, label, start, end)` exposes `width`, `start`, `end`, `step`, `initial`, and `labelFormat` |
| `DialogInputSpec.BooleanInput` | `(String key, Component label, boolean initial, String onTrue, String onFalse)` | `onTrue` and `onFalse` null default to `"true"` and `"false"`. `BooleanInput.of(key, label, initial)` uses those defaults; `BooleanInput.builder(key, label)` exposes `initial`, `onTrue`, and `onFalse` |
| `DialogInputSpec.SingleOptionInput` | `(String key, Component label, int width, boolean labelVisible, List<OptionEntry> entries)` | `width` in `[1, 1024]`; `entries` non-null, non-empty, no null entries, defensively copied, and at most one entry may have `initial = true`. `SingleOptionInput.OptionEntry(String id, Component display, boolean initial)` requires a non-blank `id` and defaults a null `display` to `Component.text(id)`. `SingleOptionInput.of(key, label, entries)` uses width `200` and labelVisible `true`; `builder(key, label, entries)` exposes `width`, `labelVisible`, and `entries` |

```java
import dev.kowa.dialogapi.api.dialog.DialogInputSpec;
import net.kyori.adventure.text.Component;
import java.util.List;

PixelCanvas c = new PixelCanvas(atlas, 360, 220);

c.addInput(DialogInputSpec.TextInput.builder("hero", Component.text("Hero name"))
    .width(220)
    .initial("Steve")
    .maxLength(24)
    .labelVisible(true)
    .build());
c.addInput(DialogInputSpec.TextInput.builder("notes", Component.text("Notes"))
    .width(260)
    .maxLength(200)
    .multilineMaxLines(4)
    .multilineHeight(72)
    .build());
c.addInput(DialogInputSpec.NumberRangeInput.builder("rating", Component.text("Rating"), 1f, 5f)
    .width(240)
    .step(1f)
    .initial(5f)
    .labelFormat("options.generic_value")
    .build());
c.addInput(DialogInputSpec.BooleanInput.builder("public", Component.text("Public"))
    .initial(true)
    .onTrue("YES")
    .onFalse("NO")
    .build());
c.addInput(DialogInputSpec.SingleOptionInput.builder("role", Component.text("Role"), List.of(
        new DialogInputSpec.SingleOptionInput.OptionEntry("builder", Component.text("Builder"), true),
        new DialogInputSpec.SingleOptionInput.OptionEntry("miner", Component.text("Miner"), false)))
    .width(220)
    .labelVisible(true)
    .build());
```

### `ItemBodySpec`

`ItemBodySpec` is a record `(ItemStack item, Component description, int descriptionWidth, boolean showDecorations, boolean showTooltip, int width, int height)` in `dev.kowa.dialogapi.api.dialog`. `item` must be non-null, `descriptionWidth` must be in `[1, 1024]`, and `width` and `height` must be in `[1, 256]`. `ItemBodySpec.of(item)` uses `description = null`, `descriptionWidth = 200`, `showDecorations = true`, `showTooltip = true`, and `16` by `16` dimensions; `builder(item)` exposes `description`, `descriptionWidth`, `showDecorations`, `showTooltip`, `width`, and `height`.

```java
import dev.kowa.dialogapi.api.dialog.ItemBodySpec;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

c.addItemBody(ItemBodySpec.builder(new ItemStack(Material.DIAMOND_SWORD))
    .description(Component.text("A trusty blade."))
    .descriptionWidth(200)
    .showDecorations(true)
    .showTooltip(true)
    .width(16)
    .height(16)
    .build());
```

### `DialogButtonSpec` and footer behavior

`DialogButtonSpec` is a record `(Component label, Component tooltip, int width, String actionId)` in `dev.kowa.dialogapi.api.dialog`. `label` must be non-null, `width` must be in `[1, 1024]`, and `actionId` must be non-blank. `DialogButtonSpec.of(Component label, String actionId)` and `DialogButtonSpec.of(String label, String actionId)` use `tooltip = null` and `width = 150`; `builder(label, actionId)` exposes `label`, `tooltip`, `width`, and `actionId`.

```java
import dev.kowa.dialogapi.api.dialog.DialogButtonSpec;

c.addSubmitButton(DialogButtonSpec.builder(Component.text("Submit feedback"), "callback:feedback_submit")
    .tooltip(Component.text("Save and close"))
    .width(160)
    .build());
```

Footer selection in `PaperDialogPlatform.compileCanvas`:

- With no submit buttons, the dialog uses `DialogType.notice(exit)`: a hidden `width = 2` exit button when `hideFooter` is `true` (hidden by the orthographic footer shader), or a visible 90px `"Close"` exit button when `hideFooter` is `false`.
- With exactly one submit button and `hideFooter = true`, the dialog uses `DialogType.notice(button)`, placing that button in the notice slot without `DialogType.multiAction`.
- With multiple submit buttons, or a single submit button when `hideFooter = false`, the dialog uses `DialogType.multiAction(buttons)` with `columns = min(buttonCount, 4)`. When `hideFooter` is `true`, `exitAction` is `null` so no 2px hidden-footer action button or hidden-footer shader path is involved; when `hideFooter` is `false`, `exitAction` is the visible 90px `"Close"` button.
- Submit button `actionId` values are registered in `PixelCanvas.allowedActions()` and dispatched through the custom `dialogapi:ui_click` click payload like any other canvas action.

### `PixelCanvas` wiring and accessors

| Method | Behavior |
| --- | --- |
| `PixelCanvas addInput(DialogInputSpec input)` | Rejects `null`, rejects duplicate input keys, appends the input spec, and returns `this` |
| `PixelCanvas addItemBody(ItemBodySpec itemBody)` | Rejects `null`, appends the item body spec, and returns `this` |
| `PixelCanvas addSubmitButton(DialogButtonSpec button)` | Rejects `null`, appends the submit button spec, and returns `this` |
| `List<DialogInputSpec> inputs()` | Returns an immutable copy of the attached input specs |
| `List<ItemBodySpec> itemBodies()` | Returns an immutable copy of the attached item body specs |
| `List<DialogButtonSpec> submitButtons()` | Returns an immutable copy of the attached submit button specs |

`allowedActions()` includes `"close"`, every custom hitbox action ID, every submit button `actionId`, and both confirmation button action IDs when the canvas uses `DialogTypeSpec.Confirmation`. `fastSignature()` deterministically covers inputs, item bodies, submit buttons, hitbox hovers and native clicks, player heads, atlas sprites, dialog type, title, and debug wireframe in addition to sprites and text.

```java
PixelCanvas form = new PixelCanvas(atlas, 360, 220);
form.addInput(DialogInputSpec.TextInput.of("hero", Component.text("Hero name")));
form.addItemBody(ItemBodySpec.of(new ItemStack(Material.DIAMOND)));
form.addSubmitButton(DialogButtonSpec.of("Submit", "callback:form_submit"));
```

### Native dialog types (`DialogTypeSpec`)

`PixelCanvas.setDialogType(DialogTypeSpec)` selects the native Paper dialog layout compiled by `PaperDialogPlatform`. Passing `null` resets to `DialogTypeSpec.Notice.INSTANCE`. `setTitle(Component)` sets the dialog header title (default `Component.empty()`), `setExternalTitle(Component)` sets the title shown for this canvas when embedded as a `dialog_list` child (nullable), and `setSubmitColumns(int columns)` sets a footer column preference (`0` = automatic, negatives throw `IllegalArgumentException`). All setters return `this` and invalidate the cached compiled dialog. Every setter has a matching getter (`dialogType()`, `title()`, `externalTitle()`, `submitColumns()`).

| Type | Components / defaults | Behavior |
| --- | --- | --- |
| `DialogTypeSpec.Notice` | `Notice.INSTANCE` | Standard notice dialog (default): no submit buttons uses hidden/visible exit; one submit button with `hideFooter` uses `DialogType.notice(button)` |
| `DialogTypeSpec.MultiAction` | `(int columns, Component exitLabel, int exitWidth)`; `columns == 0` keeps automatic columns (positive values clamp to `>= 1`); `exitWidth <= 0` becomes `90`, otherwise clamps `1..1024`. Factories `of(int columns)` and `of(int columns, Component exitLabel, int exitWidth)` | Multi-action footer from submit buttons. Columns resolve `columns > 0 ? columns : (submitColumns > 0 ? submitColumns : min(buttonCount, 4))`. With no submit buttons it compiles as a notice dialog. A non-null `exitLabel` adds a custom close button; otherwise `exitAction` is the visible exit when `hideFooter` is `false`, or `null` when hidden |
| `DialogTypeSpec.Confirmation` | `(DialogButtonSpec yes, DialogButtonSpec no)`; both must be non-null | Native `DialogType.confirmation(yes, no)` with both `actionId` values allowlisted. Confirm/cancel actions dispatch through `dialogapi:ui_click` like submit buttons |
| `DialogTypeSpec.DialogList` | `(List<String> menuIds, List<Dialog> externalDialogs, int columns, int buttonWidth, Component exitLabel, int exitWidth)`; `menuIds` are trimmed, lowercased, null-filtered, and deduplicated in order; `columns` defaults `2` (clamp `1..8`), `buttonWidth` defaults `150` (clamp `1..1024`), `exitWidth` defaults `90` (clamp `1..1024`). Factory `ofMenus(List<String> menuIds, int columns, int buttonWidth, Component exitLabel)` | Native `DialogType.dialogList` of loaded YAML/Java menus by ID plus any external `Dialog`s. When opened or refreshed by `DialogEngine`, listed menus are rendered and compiled as children with cycle protection; child allowed actions and inputs merge into the parent session, and child canvases without an external title get their `title` or a prettified menu ID. `exitLabel` creates a custom close button; otherwise the standard hidden/visible exit is used |
| `DialogTypeSpec.ServerLinks` | `(int columns, int buttonWidth, Component exitLabel, int exitWidth)`; `columns` defaults `2` (clamp `1..8`), `buttonWidth` defaults `150` (clamp `1..1024`), `exitWidth` defaults `90` (clamp `1..1024`). Factory `of(int columns, int buttonWidth, Component exitLabel)` | Native `DialogType.serverLinks(exit, columns, buttonWidth)`. `exitLabel` overrides the hidden/visible exit with a custom close button of width `exitWidth` |

`DialogEngine` exposes both 2-arg `compileCanvas(PixelCanvas, boolean hideFooter)` and 3-arg `compileCanvas(PixelCanvas, boolean hideFooter, List<Dialog> resolvedChildDialogs)`; the 3-arg method forwards pre-resolved child dialogs to `DialogPlatform.compileCanvas(PixelCanvas, boolean, List<Dialog>)`.

```java
// Confirmation dialog
c.setDialogType(new DialogTypeSpec.Confirmation(
    DialogButtonSpec.builder(Component.text("Delete"), "callback:delete_island").width(140).build(),
    DialogButtonSpec.of("Cancel", "close")));

// Dialog list of child menus (children resolved by the engine on open)
c.setTitle(Component.text("Server Hub"));
c.setDialogType(DialogTypeSpec.DialogList.ofMenus(List.of("welcome", "shop"), 2, 160, Component.text("Close")));

// Server links and multi-action variants
c.setDialogType(DialogTypeSpec.ServerLinks.of(2, 150, null));
c.setDialogType(DialogTypeSpec.MultiAction.of(3, Component.text("Close"), 90));
c.setSubmitColumns(3);
```

### Overlay occlusion, raster helpers, and debug wireframe

These `PixelCanvas` helpers back overlay widgets and debug tooling and are also forwarded by `PixelCanvas.SubCanvas`:

| Method | Behavior |
| --- | --- |
| `void occludeRegion(int rx, int ry, int rw, int rh)` | Removes text and object (`player_head` / `atlas_sprite`) draws intersecting the rectangle; sprite draws and hitboxes are untouched. Used by overlay panels/modals to hide content underneath |
| `void clearHitboxes()` | Clears all registered hitboxes and hit regions |
| `void drawSolidRect(int x, int y, int w, int h, int rgb)` | Draws a solid tinted rectangle by tiling the built-in `px_*` smooth strip sprites. Validates `y` (`IllegalArgumentException` when out of bounds); `w <= 0` or `h <= 0` is a no-op |
| `void drawBoxOutline(int x, int y, int w, int h, int rgb)` | Draws a crisp 1 px tinted perimeter using `px_1`; rows outside the canvas or with unbound `px_1` are skipped, so it never throws for unbound rows |
| `PixelCanvas setDebugWireframe(boolean enabled)` / `boolean isDebugWireframe()` | Enables or disables the canvas debug wireframe overlay (invalidating the compiled cache when changed). When enabled, `compile()` outlines every hitbox/hit region with 1 px edges cycled through `#4CC9F0`, `#E8A855`, `#52D17B`, `#E879F9`, and `#E06C75`, and adds a micro `x,y WxH` label for regions at least `18x10` px |

`DialogEngine` tracks wireframe state per player and applies it automatically to rendered canvases, live refreshes, and `dialog_list` children:

| Method | Behavior |
| --- | --- |
| `boolean isDebugWireframe(Player p)` | Returns `true` when debug wireframe is enabled for the player (`false` for `null`) |
| `void setDebugWireframe(Player p, boolean enabled)` | Enables/disables wireframe for the player and immediately refreshes their active session if one is open |
| `boolean toggleDebugWireframe(Player p)` | Toggles wireframe for the player, refreshes any active session, and returns the new state |
| `void openDebug(Player p, String menuId)` | Enables wireframe for the player without double-rendering, then opens `menuId` |

## Rendering primitives: smooth bars, 9-slice panels, wrapped text, and `SubCanvas`

### `PixelCanvas` Phase 3 methods

| Method | Behavior |
| --- | --- |
| `void drawSmoothBar(int x, int y, int width, int height, double progress, int fillRgb, int bgRgb)` | Draws an arbitrary-width tinted progress bar using the built-in smooth strip icons (`px_1`, `px_2`, `px_4`, `px_6`, `px_8`, and `px_<w>x<h>`). Rejects `width < 1`, `height < 1`, and out-of-range `y`. `progress` is clamped to `[0..1]` (NaN becomes `0`); fill width is `round(width * progress)`. When `bgRgb >= 0`, the unfilled remainder is drawn in `bgRgb`; pass a negative `bgRgb` for a transparent background |
| `void drawNineSlice(String nineSliceId, int x, int y, int width, int height, int tintRgb)` | Draws a registered 9-slice panel at `width x height` with multiplicative `tintRgb`: corners draw once, edges and center tile to fill the target span, and rows outside the canvas are clipped. Rejects `width < 1`, `height < 1`, out-of-range `y`, and unknown nine-slice IDs |
| `int drawWrappedText(String text, int x, int y, int maxWidth, int lineHeight, int maxLines, int rgb, boolean bold, boolean shadow, Align align)` | Wraps ASCII text with `DialogFonts.wrap(text, maxWidth, bold)` and draws up to `maxLines` lines at `y + i * lineHeight`; lines whose Y reaches the canvas bottom are skipped. Returns the number of lines drawn. Rejects `maxWidth <= 0`, `lineHeight <= 0`, and negative `y`; returns `0` for null/empty text, `maxLines <= 0`, or `y >= height` |
| `int drawWrappedMicro(String text, int x, int y, int maxWidth, int lineHeight, int maxLines, int rgb, boolean shadow, Align align)` | Wraps micro small-caps text with `DialogFonts.wrapMicro(text, maxWidth)` and draws up to `maxLines` lines at `y + i * lineHeight`, clipped to the canvas. Returns the number of lines drawn and validates arguments like `drawWrappedText` |
| `PixelCanvas.SubCanvas subCanvas(int offsetX, int offsetY)` | Returns a translation view over this canvas: every drawing and hitbox coordinate is offset by `(offsetX, offsetY)` and forwarded to the root canvas |

`PixelCanvas.SubCanvas` is a public static final class with constructor `SubCanvas(PixelCanvas root, int offsetX, int offsetY)` and accessors `root()`, `offsetX()`, `offsetY()`, `width()`, `height()`, and `subCanvas(int dx, int dy)` (which adds `dx`/`dy` to the current offset). It proxies `drawSprite`, `drawBar`, `drawSmoothBar`, `drawNineSlice`, `drawText`, `drawMicro`, `drawWrappedText`, `drawWrappedMicro`, `drawTileGrid`, `drawDashedLine`, `drawMarker`, `drawSolidRect`, `drawBoxOutline`, `occludeRegion`, `clearHitboxes`, all `drawPlayerHead` and `drawAtlasSprite` overloads, and the `addHitbox`, `addItemHitbox`, `addUrlHitbox`, `addCopyHitbox`, and `addSuggestHitbox` methods, translating coordinates and leaving the root canvas's dimensions unchanged. Nested `subCanvas(...)` calls compose offsets.

`DialogFonts` adds micro text formatting alongside the existing standard text helpers:

| Method | Behavior |
| --- | --- |
| `String truncateMicro(String text, int maxWidth)` | Normalizes micro small-caps text and truncates it to `maxWidth` pixels using `microCharAdvance`, appending `".."` only when it fits; returns `""` for `maxWidth <= 0` |
| `List<String> wrapMicro(String text, int maxWidth)` | Wraps normalized micro text to `maxWidth` pixels with `MICRO_SPACE = 3` between words; preserves explicit blank lines from `\n`, splits oversized words character by character, and throws for `maxWidth <= 0` |

```java
PixelCanvas c = new PixelCanvas(atlas, 360, 180);
c.drawNineSlice("panel_slice", 8, 8, 344, 164, 0xFFFFFF);
c.drawSmoothBar(24, 40, 200, 6, 0.75d, 0x52D17B, 0x1F2534);
int lines = c.drawWrappedText("A long description that wraps inside the panel.",
    24, 60, 200, 10, 4, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
c.drawWrappedMicro("MICRO CAPTION THAT WRAPS", 24, 110, 140, 7, 3, 0x7A839E, true, PixelCanvas.Align.LEFT);

PixelCanvas.SubCanvas card = c.subCanvas(120, 20);
card.drawSprite("shop_panel", 0, 0, 0xFFFFFF);
card.drawText("CARD", 8, 8, 0xF4F6FA, true, true, PixelCanvas.Align.LEFT);
```

## Hitbox interactions and `ObjectComponent`

### Hitbox tooltips, item hovers, and native client click actions

`PixelCanvas` supports three layers of hitbox interactivity: `dialogapi:ui_click` custom actions, tooltip hovers, and client-side native `ClickEvent`s.

| Method | Behavior |
| --- | --- |
| `void addHitbox(SpriteAtlas.Sprite s, int x, int y, String actionId, Component tooltip)` | Emits a hitbox glyph with `HitClick.Custom(actionId)` and, when `tooltip` is non-null, `HoverEvent.showText(tooltip)` |
| `void addItemHitbox(SpriteAtlas.Sprite s, int x, int y, String actionId, ItemStack hoverItem)` | Emits a hitbox glyph with `HitClick.Custom(actionId)` and `HoverEvent.showItem` built by `itemHoverEvent(hoverItem)`; rejects null sprite, action, or item and unbound sprites |
| `void addUrlHitbox(SpriteAtlas.Sprite s, int x, int y, String url, Component tooltip)` | Emits a hitbox glyph with `HitClick.OpenUrl(url)` (`ClickEvent.openUrl`) and optional text tooltip; validates `url` with `validateHttpUrl` |
| `void addCopyHitbox(SpriteAtlas.Sprite s, int x, int y, String copyText, Component tooltip)` | Emits a hitbox glyph with `HitClick.CopyToClipboard(copyText)` (`ClickEvent.copyToClipboard`) and optional text tooltip |
| `void addSuggestHitbox(SpriteAtlas.Sprite s, int x, int y, String command, Component tooltip)` | Emits a hitbox glyph with `HitClick.SuggestCommand(command)` (`ClickEvent.suggestCommand`) and optional text tooltip |
| `void addHitbox(SpriteAtlas.Sprite s, int x, int y, HitClick click, HoverEvent<?> hover)` | General form accepting any sealed `HitClick` variant and any `HoverEvent<?>` |

`PixelCanvas.HitClick` is a sealed interface permitting four records, each exposing `ClickEvent toClickEvent()`:

- `HitClick.Custom(String actionId)` — requires a non-null `actionId` and emits `ClickEvent.custom(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag(actionId))`.
- `HitClick.OpenUrl(String url)` — validates `url` with `PixelCanvas.validateHttpUrl(url)` and emits `ClickEvent.openUrl(url)`.
- `HitClick.CopyToClipboard(String text)` — requires non-null `text` and emits `ClickEvent.copyToClipboard(text)`.
- `HitClick.SuggestCommand(String command)` — requires non-null `command` and emits `ClickEvent.suggestCommand(command)`.

`PixelCanvas.validateHttpUrl(String url)` returns the trimmed URL or throws `IllegalArgumentException`. It rejects null, control characters (`<= 0x1F` and `0x7F`), blank URLs, whitespace or space characters remaining after trimming, malformed URIs, schemes other than `http` or `https` (case-insensitive; this rejects `javascript:`, `file:`, and `data:`), and URLs without a non-blank host. `PixelCanvas.itemHoverEvent(ItemStack item)` requires a non-null item and returns `HoverEvent<HoverEvent.ShowItem>`, preferring `item.asHoverEvent()` and falling back to `HoverEvent.showItem(Key.key(item.getType().getKey().asString()), Math.max(1, item.getAmount()))`.

```java
import dev.kowa.dialogapi.canvas.PixelCanvas;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.HoverEvent;
import org.bukkit.Material;
import org.bukkit.inventory.ItemStack;

SpriteAtlas.Sprite hit = atlas.get("hit_120x20");
HoverEvent<HoverEvent.ShowItem> diamondHover = PixelCanvas.itemHoverEvent(new ItemStack(Material.DIAMOND));

c.addHitbox(hit, 20, 40, new PixelCanvas.HitClick.Custom("buy:diamond"), diamondHover);
c.addItemHitbox(hit, 20, 64, "buy:diamond", new ItemStack(Material.DIAMOND));
c.addUrlHitbox(hit, 20, 88, "https://docs.papermc.io/", Component.text("Open Paper docs"));
c.addCopyHitbox(hit, 20, 112, "/dialogapi open shop", Component.text("Copy command"));
c.addSuggestHitbox(hit, 20, 136, "/dialogapi open shop", Component.text("Suggest command"));
```

### Player heads and atlas sprites

`PixelCanvas` renders live player heads and native client atlas sprites as Adventure `ObjectComponent`s (`Component.object(...)`). They are placed on line `y / DialogFonts.LINE_HEIGHT` and advance the cursor by the public constant `PixelCanvas.OBJECT_ADVANCE`, which equals `8` pixels; they require no DialogAPI bitmap glyph or resource-pack entries.

| Method | Behavior |
| --- | --- |
| `void drawPlayerHead(Player player, int x, int y, boolean hat)` | Rejects null player and out-of-range `y`; builds `ObjectContents.playerHead().hat(hat)`, applies `player.getPlayerProfile()` as the skin when available, otherwise falls back to the player UUID or trimmed player name |
| `void drawPlayerHead(UUID uuid, int x, int y, boolean hat)` | Rejects null UUID and out-of-range `y`; emits `ObjectContents.playerHead().id(uuid).hat(hat)` |
| `void drawPlayerHead(String playerName, int x, int y, boolean hat)` | Rejects null or blank names and out-of-range `y`; trims the name and emits `ObjectContents.playerHead().name(name).hat(hat)` |
| `void drawAtlasSprite(Key atlas, Key sprite, int x, int y)` | Rejects null `sprite` and out-of-range `y`; emits `ObjectContents.sprite(atlas, sprite)` when `atlas` is non-null, otherwise the default-atlas `ObjectContents.sprite(sprite)` |
| `void drawAtlasSprite(Key sprite, int x, int y)` | Overload that passes `null` for the atlas, selecting `SpriteObjectContents.DEFAULT_ATLAS` |

```java
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;

c.drawPlayerHead(player, 16, 16, true);
c.drawPlayerHead(player.getUniqueId(), 40, 16, false);
c.drawPlayerHead("Notch", 64, 16, true);
c.drawAtlasSprite(Key.key("minecraft:blocks"), Key.key("block/diamond_block"), 88, 16);
c.drawAtlasSprite(Key.key("item/diamond"), 112, 16);
```

## Reading submitted input values

When Paper delivers a `PlayerCustomClickEvent` from a dialog containing inputs, `DialogApiPlugin` extracts the submitted values with `DialogEngine.extractClickInputs(Player, PlayerCustomClickEvent)` and passes them to `DialogEngine.handleClickAction(Player, String, Map<String, Object>)`. `extractClickInputs` looks up the player's active session, reads its `List<DialogInputSpec>`, and delegates to `DialogPlatform.extractInputValues(PlayerCustomClickEvent, List<DialogInputSpec>)`. The `DialogPlatform` default returns an empty map for platforms without input support; `PaperDialogPlatform.extractInputValues` delegates to the public static `PaperDialogPlatform.extractInputsFromView(DialogResponseView view, List<DialogInputSpec> specs)`, which returns an unmodifiable map built from `view.getBoolean`, `view.getFloat`, and `view.getText`. Missing or malformed fields are skipped without aborting extraction of the remaining inputs.

The extracted map is exposed to both Java handlers and YAML action resolution:

- `DialogEngine.ClickContext` is a record `(Player player, String menuId, String action, Map<String, Object> state, DialogEngine engine, Map<String, Object> inputs)`. The 5-argument constructor `ClickContext(player, menuId, action, state, engine)` defaults inputs to `Map.of()`; the 6-argument constructor defensively copies non-empty inputs into an unmodifiable `LinkedHashMap`. It provides `inputs()`, `inputText(String key)`, `inputBoolean(String key)`, `inputFloat(String key)`, and `inputInt(String key)`.
- `DialogClickEvent` keeps its 5-argument constructor `(Player, String, String, Map<String, Object>, DialogEngine)` and adds the 6-argument constructor `(Player, String, String, Map<String, Object>, DialogEngine, Map<String, Object> inputs)`. It exposes both `getInputs()` and `inputs()`, plus `inputText`, `inputBoolean`, `inputFloat`, and `inputInt`. The inputs map is unmodifiable.
- YAML click actions resolve submitted inputs as `{input.<key>}` alongside session state; see the [YAML menus reference](MENUS_YAML_REFERENCE.md). Inputs do not mutate `session.state()` unless an action such as `set_state` explicitly writes them.

Typed helpers convert defensively and return `null` for missing or malformed values: text uses `String.valueOf` for non-string values; boolean accepts `Boolean`, numeric zero/non-zero, and strings `"true"`, `"1"`, `"false"`, `"0"` case-insensitively; float accepts finite numbers or parseable strings; int accepts integral types, rounds other finite numbers, and parses integer or float strings.

```java
// Java callback or ClickHandler
engine.registerCallback("feedback_submit", ctx -> {
    String hero = ctx.inputText("hero");
    Boolean isPublic = ctx.inputBoolean("public");
    Float rating = ctx.inputFloat("rating");
    Integer ratingInt = ctx.inputInt("rating");
    ctx.state().put("last_submission", hero + " / " + ratingInt + " / " + isPublic);
    ctx.engine().close(ctx.player());
});
```

```java
// Bukkit event listener
import dev.kowa.dialogapi.api.DialogClickEvent;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;

@EventHandler
public void onDialogClick(DialogClickEvent event) {
    if ("feedback_submit".equals(event.getAction())) {
        Map<String, Object> inputs = event.getInputs();
        String hero = event.inputText("hero");
        Integer rating = event.inputInt("rating");
    }
}
```

## Access control, SPIs, and lifecycle

### Per-menu access control

YAML menus support top-level `permission:` and `command-openable:` (alias `public:`), defaulting to `command-openable: true`. Java-registered menus take a `MenuOptions` argument:

```java
engine.registerMenu(
    "shop",
    renderer, clickHandler, fallback, onClose,
    MenuOptions.builder()
        .permission("myshop.use")
        .commandOpenable(true)
        .build());
```

`MenuOptions.defaults()` has no permission and `commandOpenable = false`, so Java menus are not accessible through `/dialogapi open` unless explicitly opted in. `DialogEngine.canOpenViaCommand(sender, menuId)` returns `true` when the menu exists and either the sender has `dialogapi.admin` or the menu is command-openable and the sender meets its `permission`. `/dialogapi open` and tab completion use this check.

### `PlaceholderProvider` SPI and optional PlaceholderAPI

`PlaceholderProvider` (`dev.kowa.dialogapi.api`) is a functional interface:

```java
@FunctionalInterface
public interface PlaceholderProvider {
    Object resolve(Player player, String key, Map<String, Object> state);
}
```

Register providers with `registerPlaceholder(String key, PlaceholderProvider provider)` or the owner-tracking overload `registerPlaceholder(Plugin owner, String key, PlaceholderProvider provider)`. The key is trimmed, must not be null or blank, and the provider must not be null; registering the same key again replaces it. Managed methods are:

| Method | Behavior |
| --- | --- |
| `void registerPlaceholder(String key, PlaceholderProvider provider)` | Registers a provider without an owner |
| `void registerPlaceholder(Plugin owner, String key, PlaceholderProvider provider)` | Registers a provider and records `owner` for `unregisterAll(owner)` |
| `boolean unregisterPlaceholder(String key)` | Removes a provider by trimmed key; returns whether one was removed |
| `Set<String> placeholderKeys()` | Returns an unmodifiable snapshot of registered placeholder keys in registration order |
| `int unregisterAll(Plugin owner)` | Removes every menu, asset source, callback, prewarmer, pack host, action type, and placeholder owned by `owner` |

On menu open, on every live refresh tick, and on state-triggered active refreshes, `DialogEngine.applyCustomPlaceholders` resolves each registered provider with `(player, key, unmodifiableStateView)` and writes any non-null result into session state under `key` so `{key}` works in YAML/Java renderers. Keys supplied as caller `initialState` are pinned and skipped, so explicit per-player state wins; provider exceptions are swallowed and do not break rendering. `DialogAPI` exposes static mirrors `registerPlaceholder(String, PlaceholderProvider)`, `registerPlaceholder(Plugin, String, PlaceholderProvider)`, and `unregisterPlaceholder(String)`; call `DialogAPI.engine().placeholderKeys()` to inspect keys.

```java
DialogAPI.registerPlaceholder(this, "balance", (player, key, state) ->
    economy.balance(player.getUniqueId()));
// YAML: text: "BALANCE: {balance}"
```

`PlaceholderApiBridge` (`dev.kowa.dialogapi.api`) provides optional PlaceholderAPI support with zero compile-time dependency on PlaceholderAPI classes (reflection only) and `plugin.yml` `softdepend: [Nexo, PlaceholderAPI]`:

| Method | Behavior |
| --- | --- |
| `String resolve(Player player, String text)` | Resolves `%placeholder%` tokens in `text` through a live PlaceholderAPI installation (or test resolver); returns the original text when text is null, contains no `%`, PlaceholderAPI is unavailable, or resolution fails |
| `boolean isAvailable()` | Returns `true` only when a live Bukkit server has the `PlaceholderAPI` plugin enabled |
| `void setTestResolver(BiFunction<Player, String, String> resolver)` | Installs a deterministic test resolver (pass `null` to clear) used instead of reflecting into PlaceholderAPI |

`PlaceholderApiBridge.resolve` runs on rendered YAML display strings (text, sprite IDs, tooltips, input labels/initials/options, item name/lore/description, submit labels/tooltips) and on click action arguments for built-in actions. In `when:` expressions, a `%papi%` token is evaluated as a `PapiOperand` via the same bridge, and string literals also resolve PlaceholderAPI tokens.

### `PackHost` SPI

`DialogEngine.registerPackHost(String id, PackHostFactory factory)` and `unregisterPackHost(String id)` manage pack hosts by normalized lower-case ID. The `Plugin owner` overload `registerPackHost(Plugin owner, String id, PackHostFactory factory)` records ownership for `unregisterAll(owner)`. The built-in hosts (`nexo`, `embedded`, `external`, and `none`) are registered in the same registry; `pack.hosting: auto` selects `nexo` when Nexo is enabled, otherwise `embedded`. A custom ID can be selected directly in `config.yml`.

### `ActionHandler` SPI

Click actions dispatch through registered `ActionHandler` implementations in `dev.kowa.dialogapi.api`. Register one with `engine.registerActionType("prefix", handler)` and remove it with `unregisterActionType("prefix")`; the `Plugin owner` overload participates in `unregisterAll(owner)`. The handler receives the `ClickContext` and the argument after `prefix:` and returns an `ActionHandler.ActionResult` (`CONTINUE`, `RERENDER`, `STOP`, `RERENDER_AND_STOP`). Built-in actions (`close`, `back`, `noop`, `open_menu`, `open`, `push_menu`, `push`, `set_state`, `toggle_state`, `step_state`, `clear_state`, `set_viewport`, `toggle_viewport`, `set_theme`, `reset_theme`, `command`, `cmd`, `player_cmd`, `console`, `console_cmd`, `callback`, `sound`, `msg`, `message`, and `actionbar`) use the same registry. `set_theme:<id>` validates the ID, persists the player's theme, writes `theme` into session state, and returns `RERENDER`; `reset_theme` clears the override and restores the menu/default theme.

The numeric state actions are shared by widgets and YAML action chains:

- `step_state:<key>:<delta>:<min>:<max>` resolves placeholders in the whole argument, splits on `:`, adds `<delta>` to numeric state `<key>`, clamps to optional `[min, max]` (bounds are swapped when `min > max`; omit a bound by leaving its field empty), and stores the result: integral delta/bounds/current value store an `int` (or `long`); otherwise a finite `double`. Returns `RERENDER` on success and `CONTINUE` for malformed arguments.
- `clear_state:<key>` resolves placeholders in `<key>`, removes that key from session state, and returns `RERENDER`.

### Lifecycle cleanup and owner tracking

Registration methods have `Plugin owner` overloads for menus, live menus, assets, callbacks, prewarmers, pack hosts, action types, and placeholders. Call `unregisterMenu(id)`, `unregisterAssets(sourceId)`, `unregisterCallback(id)`, `unregisterPrewarmer(id)`, `unregisterPackHost(id)`, `unregisterActionType(prefix)`, `unregisterPlaceholder(key)`, or `unregisterAll(Plugin owner)` (which removes every owned menu, asset source, callback, prewarmer, pack host, action type, and placeholder and returns the number removed). `unregisterMenu` also closes sessions viewing that menu and removes a matching YAML menu. Call `unregisterAll(this)` from `onDisable()`, or use owner overloads, so reloads never leave stale registrations.

`DialogAPI` mirrors these APIs as static methods while the engine is available.

## `DialogAnimations`

`DialogAnimations` provides deterministic frame and color math for live menus and Java renderers:

| Method | Behavior |
| --- | --- |
| `frameIndex(long tick, int frameCount, int ticksPerFrame, LoopMode mode)` | Returns a frame index in `[0, frameCount - 1]`. Negative ticks clamp to `0`, ticks per frame below `1` clamp to `1`, and `frameCount <= 1` returns `0` |
| `ease(double t, Easing easing)` | Clamps `t` to `[0, 1]` and applies `LINEAR`, `EASE_IN_OUT`, or `EASE_OUT` |
| `lerpColor(int rgbA, int rgbB, double t)` | Linearly interpolates two 24-bit RGB colors and returns `0x000000..0xFFFFFF` |
| `pulseColor(int rgbA, int rgbB, long tick, int periodTicks)` | Ping-pongs between two colors over `periodTicks` with `EASE_IN_OUT`; returns `rgbA` when `periodTicks <= 1` or both colors match |
| `cycleColor(int[] colors, long tick, int ticksPerFrame, LoopMode mode)` | Cycles a color palette with `frameIndex`; returns `0` for a null or empty array |
| `parseLoopMode(String raw)` | Parses `loop`, `ping_pong`, `pingpong`, `ping-pong`, and `once` case-insensitively and defaults to `LOOP` |

`LoopMode` values are `LOOP`, `PING_PONG`, and `ONCE`. `Easing` values are `LINEAR`, `EASE_IN_OUT`, and `EASE_OUT`.

## Plugin walkthrough

### Step 1: register assets from your JAR

Register PNG files and sprite sheets during `onEnable()`. DialogAPI runs its initial pack build on tick 1 (`finalizeStartup`), so assets registered during `onEnable()` compile in that single startup build.

```java
DialogEngine engine = DialogAPI.engine();

engine.registerAssets("myshop", reg -> reg
    .iconSheet(MyShopPlugin.class, "/assets/shop_icons.png", 16, 16,
        "shop_sword", "shop_pickaxe", "shop_potion", "shop_emerald")
    .animatedStrip("shop_coin_spin", MyShopPlugin.class, "/assets/coin_strip.png", 16, 16)
    .iconYs(44, 88, 132)
    .iconYRange(140, 180)
    .standalonePng(MyShopPlugin.class, "/assets/shop_panel.png", "shop_panel", 8)
    .bars(52)
    .hitbox("shop_buy_hit", 120, 22, 110)
);
```

`animatedStrip(...)` slices a strip PNG left to right and top to bottom into IDs such as `shop_coin_spin_0` and `shop_coin_spin_1` and returns the ordered list. `iconYRange(minY, maxY)` binds the icon sheets for every inclusive Y row in the range, which is useful when a Java renderer draws icons at dynamic Y coordinates.

### Step 2: seed a default YAML menu

Copy your plugin's bundled YAML layout into `plugins/DialogAPI/menus/` if the file does not exist yet so server admins can edit it without losing changes on restart:

```java
engine.seedMenuYaml(this, "menus/shop.yml", "shop.yml");
```

### Step 3: wire dynamic state and click handling

Choose between two integration styles depending on how much control your plugin needs.

#### Pattern A: YAML menu with named callbacks

Use YAML actions (`set_state`, `command`, `console`, `open_menu`, `close`) and attach Java logic only where needed with `callback:<id>`:

```java
// In plugins/DialogAPI/menus/shop.yml:
// - { type: hitbox, x: 20, y: 120, width: 110, height: 22, action: "callback:buy_vip" }

engine.registerCallback("buy_vip", ctx -> {
    Player p = ctx.player();
    // Deduct currency, grant item, then update state and re-render:
    ctx.state().put("status", "PURCHASED VIP CRATE!");
    ctx.engine().open(p, ctx.menuId(), ctx.state());
});
```

Open the menu with per-player initial state:

```java
DialogAPI.open(player, "shop", Map.of(
    "balance", "1,250 COINS",
    "tab", "featured"
));
```

Add top-level `refresh-ticks` to the YAML file to make a YAML menu live. DialogAPI then updates the built-in `{player}`, `{ping}`, `{online}`, `{world}`, `{x}`, `{y}`, `{z}`, `{biome}`, `{facing}`, and `{tick}` placeholders on each refresh and animates sprite `frames` and color frames.

#### Pattern B: full menu controller with `registerMenu`

For stateful menus, register a `MenuRenderer`, `ClickHandler`, `FallbackRenderer`, and `onClose` callback. Your `MenuRenderer` can render a seeded YAML file with `engine.renderYamlMenu(...)` or draw a `PixelCanvas` directly in Java:

```java
engine.registerMenu(
    "shop",
    ctx -> engine.renderYamlMenu("shop", buildShopState(ctx.player(), ctx.state())),
    ctx -> handleShopClick(ctx.player(), ctx.action()),
    ctx -> buildNativeShopFallback(ctx.player()),
    player -> cleanupShopSession(player.getUniqueId())
);
```

#### Live Java menus with `registerLiveMenu` and `openLive`

Use `registerLiveMenu` to attach a refresh interval in ticks to a Java menu, then open it with `openLive`:

```java
engine.registerLiveMenu(
    "radar",
    10,
    ctx -> {
        int frame = DialogAnimations.frameIndex(
            ctx.frameTick(), 3, 4, DialogAnimations.LoopMode.PING_PONG);
        int tint = DialogAnimations.pulseColor(0x4CC9F0, 0x52D17B, ctx.frameTick(), 40);
        PixelCanvas c = new PixelCanvas(ctx.atlas(), 320, 160);
        c.drawSprite("ico_pulse_" + frame, 16, 16, tint);
        c.drawText("PING " + ctx.state().getOrDefault("ping", 0) + " MS",
            32, 16, 0xF4F6FA, false, true, PixelCanvas.Align.LEFT);
        return c;
    },
    ctx -> handleRadarClick(ctx.player(), ctx.action()),
    ctx -> buildNativeRadarFallback(ctx.player()),
    player -> cleanupRadarSession(player.getUniqueId())
);

engine.openLive(player, "radar", Map.of("mode", "waypoints"), 10);
```

`registerLiveMenu(String, int, MenuRenderer, ClickHandler, FallbackRenderer, Consumer<Player>)` stores the refresh interval with the menu. `openLive(Player, String, Map<String, Object>, int)` starts live refresh and uses the registered or YAML refresh interval when its argument is not positive. Both paths normalize the interval to at least `5` ticks through `DialogEngine.normalizeRefreshTicks`. Before each render, DialogAPI writes `DialogEngine.buildLivePlaceholders(player, frameTick)` into session state and passes `frameTick` through `MenuContext.frameTick()`. DialogAPI sends a new dialog to the player only when the compiled component signature changes.

To render a `PixelCanvas` directly in Java without YAML:

```java
DialogEngine.MenuRenderer pureJavaRenderer = ctx -> {
    PixelCanvas c = new PixelCanvas(ctx.atlas(), 320, 160);
    c.drawSprite("shop_panel", 8, 8, 0xFFFFFF);
    c.drawText("ITEM SHOP", 24, 20, 0xF4F6FA, true, true, PixelCanvas.Align.LEFT);
    c.drawMicro("BALANCE: 1,250G", 296, 22, 0x52D17B, true, PixelCanvas.Align.RIGHT);
    c.drawBar(24, 52, 8, 10, 0x4CC9F0);
    c.addHitbox(ctx.atlas().get("shop_buy_hit"), 100, 110, "buy:emerald", null);
    return c;
};
```

#### Tile grids, dashed lines, and map markers

`PixelCanvas` includes map drawing methods that use the built-in tile, arrow, pin, player, pulse, compass, zoom, and target sprites:

```java
int[] tiles = new int[12 * 12];
Arrays.fill(tiles, 0x1A2030);
c.drawTileGrid(24, 40, 12, 12, 4, tiles);
c.drawDashedLine(30, 60, 120, 90, 4, 8, 0x4CC9F0);
c.drawMarker("ico_player", 80, 70, 0xFFFFFF);
```

| Method | Behavior |
| --- | --- |
| `drawTileGrid(int x, int y, int cols, int rows, int tileSize, int[] colors)` | Draws a row-major tile grid with `tileSize` equal to `4`, `6`, or `8`, using `px_4`, `px_6`, or `px_8`. Negative color entries are transparent sentinels. Rows outside the canvas are skipped. The `colors` array must contain at least `cols * rows` entries |
| `drawDashedLine(int x0, int y0, int x1, int y1, int dotSize, int stepPx, int rgb)` | Plots evenly spaced tinted dots along a segment. `dotSize` up to `4` uses `px_4`, up to `6` uses `px_6`, and larger values use `px_8`. Dots whose Y row is outside the canvas or unbound in the atlas are skipped |
| `drawMarker(String spriteId, int centerX, int centerY, int tintRgb)` | Draws a sprite centered on `(centerX, centerY)` when the sprite exists, its top row is inside the canvas, and the top row is bound in the atlas |

Bind the Y rows used by these methods with `AssetRegistrar.iconYs(...)` or `AssetRegistrar.iconYRange(minY, maxY)` during asset registration.

### Step 4: pre-warm and cache compiled dialogs

Every time `DialogEngine` builds or reloads the pack, it increments `packGeneration()`, clears both `dialogCache` and `pinnedCache`, and runs registered prewarmers when `cache.prewarm` is `true` in `config.yml`. Call `engine.pinDialog(key, dialog)` for pre-warmed dialogs that must remain outside dynamic cache-size eviction.

#### Keyed cache with `getOrCompile`

Use a Java `record` key for arbitrary state combinations:

```java
record ShopCacheKey(String tab, int selectedIndex, boolean canAfford, boolean hasPack) {}

Dialog dialog = engine.getOrCompile(
    new ShopCacheKey(tab, idx, canAfford, hasPack),
    () -> hasPack
        ? engine.compileCanvas(engine.renderYamlMenu("shop", state), engine.hideFooterEnabled())
        : buildNativeFallback(tab, idx)
);
engine.open(player, "shop", state, dialog);
```

#### Fixed-slot cache with `DialogEngine.IndexedCache`

For menus with a fixed set of common views, store pre-compiled dialogs in `IndexedCache`:

```java
private final DialogEngine.IndexedCache fastCache = new DialogEngine.IndexedCache(12);

// Register prewarmer during onEnable():
engine.registerPrewarmer("myshop", () -> {
    fastCache.clear();
    boolean hideFooter = engine.hideFooterEnabled();
    for (int slot = 0; slot < 12; slot++) {
        PixelCanvas canvas = engine.renderYamlMenu("shop", defaultStateForSlot(slot));
        fastCache.put(slot, engine.compileCanvas(canvas, hideFooter));
    }
});

// Cached open path:
public void openFast(Player player, int slot) {
    DialogEngine engine = DialogAPI.engine();
    if (engine.hasPackLoaded(player)) {
        Dialog cached = fastCache.get(slot);
        if (cached != null) {
            engine.recordCacheHit(true);
            engine.open(player, "shop", Map.of(), cached);
            return;
        }
        engine.recordCacheHit(false);
    }
    engine.open(player, "shop");
}
```

Use the 4-argument overload `engine.open(player, menuId, state, dialog)` rather than the 2-argument `engine.open(player, dialog)` when the dialog has clickable hitboxes. The 4-argument overload registers the player's `ActiveSession` so clicks route to your `ClickHandler`.

### Step 5: handle late plugin loading

At the end of your plugin's `onEnable()`, rebuild the pack if DialogAPI already finished its tick-1 startup, such as when loaded dynamically with a plugin manager:

```java
if (engine.isPackReady()) {
    engine.rebuildPack();
}
```

### Step 6: native text fallback when a player declines the pack

`HttpPackHost` sends the resource pack as optional (`required = false`), and `DialogApiPlugin.onPackStatus` records each player's load status (`SUCCESSFULLY_LOADED` versus `DECLINED`, `FAILED_DOWNLOAD`, `FAILED_RELOAD`, `INVALID_URL`, or `DISCARDED`).

When `engine.hasPackLoaded(player)` is `false`, `engine.open(player, menuId, state)` calls your `FallbackRenderer`. Use `PixelCanvas.CLICK_ACTION_KEY` (`dialogapi:ui_click`) with `PixelCanvas.actionTag(...)` on fallback `ActionButton` entries so both the pixel UI and the native fallback share one `ClickHandler`. Prefer implementing `renderFallbackView(MenuContext)` so the engine can allowlist exactly the actions rendered in the fallback dialog:

```java
import dev.kowa.dialogapi.canvas.PixelCanvas;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.*;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;

private Dialog buildNativeFallback(Player player) {
    DialogBase base = DialogBase.builder(Component.text("Item Shop", NamedTextColor.GOLD))
        .canCloseWithEscape(true)
        .pause(false)
        .afterAction(DialogBase.DialogAfterAction.NONE)
        .body(List.of(DialogBody.plainMessage(
            Component.text("Accept the server resource pack for the full custom UI.", NamedTextColor.GRAY), 320)))
        .build();

    ActionButton buyBtn = ActionButton.builder(Component.text("Buy Emerald", NamedTextColor.GREEN))
        .width(140)
        .action(DialogAction.customClick(
            PixelCanvas.CLICK_ACTION_KEY,
            PixelCanvas.actionTag("buy:emerald")))
        .build();

    ActionButton exitBtn = ActionButton.builder(Component.text("Close"))
        .width(120)
        .action(DialogAction.customClick(
            PixelCanvas.CLICK_ACTION_KEY,
            PixelCanvas.actionTag("close")))
        .build();

    return Dialog.create(f -> f.empty()
        .base(base)
        .type(DialogType.multiAction(List.of(buyBtn)).columns(2).exitAction(exitBtn).build()));
}
```

To restrict fallback buttons to the actions they actually render, override `renderFallbackView(MenuContext)`:

```java
import java.util.Set;

DialogEngine.FallbackRenderer fallback = new DialogEngine.FallbackRenderer() {
    @Override
    public Dialog renderFallback(DialogEngine.MenuContext ctx) {
        return buildNativeFallback(ctx.player());
    }

    @Override
    public DialogEngine.FallbackView renderFallbackView(DialogEngine.MenuContext ctx) {
        return new DialogEngine.FallbackView(
            buildNativeFallback(ctx.player()),
            Set.of("buy:emerald", "close"));
    }
};
```

`FallbackView` stores a defensive copy of `allowedActions`. While a player is viewing a fallback dialog, DialogAPI rejects any click action whose exact string is not in that set. Legacy `FallbackRenderer` lambdas that implement only `renderFallback` inherit the default `renderFallbackView` implementation with an empty allowlist, so undeclared actions are denied.

## Reference implementation: DialogAPI-Skript

The [Skript addon guide](SKRIPT.md) documents the `DialogAPI-Skript` module in `addons/DialogAPI-Skript/`, which builds and registers DialogAPI menus and assets from scripts. Its module wiring in [`addons/DialogAPI-Skript/build.gradle.kts`](../addons/DialogAPI-Skript/build.gradle.kts) uses the same `compileOnly(projects.dialogapi)` and `dialogapi.plugin-conventions` pattern available to companion plugins.

For pure-YAML examples covering menus, forms, responsive auto-layout, themes, reusable partials, and declarative commands, see the files in `dialogapi/examples/`.
