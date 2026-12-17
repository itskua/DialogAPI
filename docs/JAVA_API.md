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

The repository is a single universal Java 21 multi-project build. The core plugin lives in `dialogapi/`, and the official addons live under `addons/DialogAPI-Skript/`, `addons/oathbound/`, and `addons/wayfinder/`. Addon modules in this repository apply `id("dialogapi.plugin-conventions")` and depend on the core module directly:

```kotlin
dependencies {
    compileOnly(projects.dialogapi)
}
```

`addons/oathbound/build.gradle.kts`, `addons/wayfinder/build.gradle.kts`, and `addons/DialogAPI-Skript/build.gradle.kts` use that pattern.

The core module group is `dev.kowa.dialogapi`, and its Maven coordinates are `dev.kowa.dialogapi:dialogapi:<mod.version>`, for example `dev.kowa.dialogapi:dialogapi:1.0.0`. `:dialogapi` configures `maven-publish` with sources and javadoc JARs and POM metadata; install it into the local Maven repository with `./gradlew :dialogapi:publishToMavenLocal`. The JAR filename is `DialogAPI-1.0.0.jar`.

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
    compileOnly("dev.kowa.dialogapi:dialogapi:1.0.0")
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
| `DialogEngine` | `dev.kowa.dialogapi.api` | Core service for asset registration, menus, live menus with `registerLiveMenu` and `openLive`, callbacks, prewarmers, `MenuOptions` access control, `PackHost` and `ActionHandler` registries, `updateState` and `broadcastRefresh`, lifecycle cleanup, `getOrCompile` and `pinDialog` caching, `packGeneration()`, live placeholders, pack host, and sessions |
| `DialogEngine.AssetRegistrar` | `dev.kowa.dialogapi.api` | Helper for registering icons, sprite sheets, animated strips, standalone PNGs, hitboxes, bars, icon Y rows, icon Y ranges, and raw pack files |
| `DialogEngine.MenuContext` | `dev.kowa.dialogapi.api` | Record `(Player player, String menuId, Map<String, Object> state, SpriteAtlas atlas, boolean packLoaded, long frameTick)` with a 5-argument constructor that passes `0L` for `frameTick` |
| `DialogEngine.ClickContext` | `dev.kowa.dialogapi.api` | Record `(Player player, String menuId, String action, Map<String, Object> state, DialogEngine engine)` |
| `DialogEngine.PackInfo` | `dev.kowa.dialogapi.api` | Record `(String sha1Hex, byte[] sha1Bytes, int fileCount, int zipBytes, String hostId, String hostSummary, boolean ready)` |
| `DialogEngine.MenuRenderer` | `dev.kowa.dialogapi.api` | Functional interface `PixelCanvas render(MenuContext ctx)` |
| `DialogEngine.ClickHandler` | `dev.kowa.dialogapi.api` | Functional interface `void onClick(ClickContext ctx)` |
| `DialogEngine.FallbackRenderer` | `dev.kowa.dialogapi.api` | Functional interface `Dialog renderFallback(MenuContext ctx)` plus default `FallbackView renderFallbackView(MenuContext ctx)` for allowlisted fallback actions |
| `DialogEngine.FallbackView` | `dev.kowa.dialogapi.api` | Record `(Dialog dialog, Set<String> allowedActions)`; defensively copies the action allowlist and offers a dialog-only constructor with an empty allowlist |
| `DialogEngine.IndexedCache` | `dev.kowa.dialogapi.api` | Lock-free `AtomicReferenceArray<Dialog>` cache (`get`, `put`, `clear`) for fixed-slot menus |
| `MenuOptions` | `dev.kowa.dialogapi.api` | Per-menu access control (`permission`, `commandOpenable`) with `builder()`, `of(...)`, `defaults()`, `publicMenu(boolean)`, `withPermission(...)`, and `withCommandOpenable(...)` |
| `ActionHandler` | `dev.kowa.dialogapi.api` | Extensible click-action SPI handled through `registerActionType(prefix, handler)` / `unregisterActionType(prefix)`, returning `ActionHandler.ActionResult` (`CONTINUE`, `RERENDER`, `STOP`, `RERENDER_AND_STOP`) |
| `PackHost` / `PackHostFactory` | `dev.kowa.dialogapi.pack.host` | Pluggable pack hosting SPI registered through `DialogEngine.registerPackHost(id, factory)` and built-ins `nexo`, `embedded`, `external`, and `none` |
| `DialogPlatform` / `PaperDialogPlatform` | `dev.kowa.dialogapi.platform` | Internal seam isolating Paper dialog, resource-pack, and click-event calls; defaults to `PaperDialogPlatform.INSTANCE` |
| `ShaderOverlayRegistry` / `ShaderOverlaySpec` | `dev.kowa.dialogapi.pack` | Internal seam for ordered shader overlay partitions; fresh registries start with `oath_v75` (`75..96`) and `oath_v97` (`97..104`) |
| `DialogAnimations` | `dev.kowa.dialogapi.animation` | Frame selection, easing, RGB interpolation, pulse colors, palette cycling, and loop mode parsing for live UI rendering |
| `PixelCanvas` | `dev.kowa.dialogapi.canvas` | 2D pixel canvas (`1..992` by `1..360`), `drawSprite`, `drawBar(x, y, val, [total,] rgb)`, `drawTileGrid`, `drawDashedLine`, `drawMarker`, `drawText`, `drawMicro`, `addHitbox`, `allowedActions()`, `actionTag(action)`, `hitTest`, `compile()` |
| `SpriteAtlas` | `dev.kowa.dialogapi.pack` | Sprite lookup (`get`, `getOrNull`, `allSprites`) and font/atlas registration |
| `DialogFonts` | `dev.kowa.dialogapi.pack` | Text measurement and formatting (`measure`, `measureMicro`, `truncate`, `wrap`, `space`) |

## Core events and session helpers

DialogAPI also fires four Bukkit events in package `dev.kowa.dialogapi.api`:

| Event | When it fires | Key accessors |
| --- | --- | --- |
| `DialogClickEvent` | When a player clicks an action in any DialogAPI menu, before built-in actions or a registered `ClickHandler` runs | `getPlayer`, `getMenuId`, `getAction`, `getState`, `getEngine`; implements `Cancellable` |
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

The `registerMenu` and `registerLiveMenu` overloads that accept `Map<String, Object> stateDefaults`, `boolean hideFooter`, and/or `MenuOptions` let Java registrations use the same default state, footer, and access-control behavior as YAML menus. Existing overloads default to empty state defaults, `hideFooter = true`, and `MenuOptions.defaults()`.

`DialogAPI` exposes static facade methods for this state API (`activeMenuId`, `sessionState`, `setSessionState`, `updateState`, `removeSessionState`, `refreshActive`, `broadcastRefresh`, `openLive`, `reloadAll`, and `canOpenViaCommand`).

For script-authored menus, see the [Skript addon guide](SKRIPT.md).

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

### `PackHost` SPI

`DialogEngine.registerPackHost(String id, PackHostFactory factory)` and `unregisterPackHost(String id)` manage pack hosts by normalized lower-case ID. The `Plugin owner` overload `registerPackHost(Plugin owner, String id, PackHostFactory factory)` records ownership for `unregisterAll(owner)`. The built-in hosts (`nexo`, `embedded`, `external`, and `none`) are registered in the same registry; `pack.hosting: auto` selects `nexo` when Nexo is enabled, otherwise `embedded`. A custom ID can be selected directly in `config.yml`.

### `ActionHandler` SPI

Click actions dispatch through registered `ActionHandler` implementations in `dev.kowa.dialogapi.api`. Register one with `engine.registerActionType("prefix", handler)` and remove it with `unregisterActionType("prefix")`; the `Plugin owner` overload participates in `unregisterAll(owner)`. The handler receives the `ClickContext` and the argument after `prefix:` and returns an `ActionHandler.ActionResult` (`CONTINUE`, `RERENDER`, `STOP`, `RERENDER_AND_STOP`). Built-in actions (`close`, `noop`, `open_menu`, `open`, `set_state`, `toggle_state`, `command`, `cmd`, `player_cmd`, `console`, `console_cmd`, `callback`, `sound`, `msg`, and `message`) use the same registry.

### Lifecycle cleanup and owner tracking

Registration methods have `Plugin owner` overloads for menus, live menus, assets, callbacks, prewarmers, pack hosts, and action types. Call `unregisterMenu(id)`, `unregisterAssets(sourceId)`, `unregisterCallback(id)`, `unregisterPrewarmer(id)`, `unregisterPackHost(id)`, `unregisterActionType(prefix)`, or `unregisterAll(Plugin owner)` (which removes every owned menu, asset source, callback, prewarmer, pack host, and action type and returns the number removed). `unregisterMenu` also closes sessions viewing that menu and removes a matching YAML menu. Call `unregisterAll(this)` from `onDisable()`, or use owner overloads, so reloads never leave stale registrations.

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

## Reference implementations: Oathbound and Wayfinder

Two plugins in this repository use DialogAPI as reference implementations under `addons/`: Oathbound and Wayfinder. The [Skript addon guide](SKRIPT.md) documents the `DialogAPI-Skript` module in `addons/DialogAPI-Skript/`.

- Oathbound is a survival class chooser. Read [`addons/oathbound/src/main/java/dev/kowa/oathbound/OathboundPlugin.java`](../addons/oathbound/src/main/java/dev/kowa/oathbound/OathboundPlugin.java) and [`addons/oathbound/src/main/java/dev/kowa/oathbound/ui/OathboundMenu.java`](../addons/oathbound/src/main/java/dev/kowa/oathbound/ui/OathboundMenu.java). `OathboundPlugin` calls `registerAssets`, `seedMenuYaml`, `registerMenu`, and `registerPrewarmer`, routes `select:<id>`, `right:overview`, `right:compare`, `oath:arm`, `oath:cooldown`, `oath:confirm`, and `open:skilltree` clicks in `handleUiClick`, and opens cached dialogs via `engine.open(p, OathboundMenu.MENU_ID, Map.of(), ...)`. `OathboundMenu` registers two icon sheets (`crests.png` at 24 by 24 and `perks.png` at 16 by 16) and five panel PNGs (`cards_row_idle.png`, `card_active.png`, `panel_left.png`, `panel_right_overview.png`, `panel_right_compare.png`). It pre-warms 36 common chooser states into `DialogEngine.IndexedCache(36)`, uses `engine.getOrCompile(CacheKey, ...)` for bound and cooldown states, and builds a `DialogType.multiAction` fallback when `hasPackLoaded(player)` is `false`.
- Wayfinder is a separate live interactive world map and radar plugin. The `addons/wayfinder/` module uses `DialogEngine.registerLiveMenu` and `openLive` for live redraws, `DialogAnimations` for pulse and marker frames, `PixelCanvas.drawTileGrid`, `drawDashedLine`, and `drawMarker` for map rendering, and the built-in tile and map sprites described in [Custom assets and sprite atlas](CUSTOM_ASSETS.md). Its module wiring in [`addons/wayfinder/build.gradle.kts`](../addons/wayfinder/build.gradle.kts) uses the same `compileOnly(projects.dialogapi)` and `dialogapi.plugin-conventions` pattern as Oathbound.
