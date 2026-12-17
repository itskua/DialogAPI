# Java API guide

Build Paper 1.21.11 through 26.4 UI plugins on DialogAPI without writing resource pack builders, bitmap fonts, GLSL shaders, or HTTP servers.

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

### Maven (`pom.xml`)

Install `DialogAPI` into your local Maven repository once by running `mvn install` from the DialogAPI root, then depend on `dev.kowa:dialogapi:1.0.0` with `<scope>provided</scope>`, matching `oathbound/pom.xml`:

```xml
<repositories>
    <repository>
        <id>papermc</id>
        <url>https://repo.papermc.io/repository/maven-public/</url>
    </repository>
</repositories>

<dependencies>
    <dependency>
        <groupId>dev.kowa</groupId>
        <artifactId>dialogapi</artifactId>
        <version>1.0.0</version>
        <scope>provided</scope>
    </dependency>
    <dependency>
        <groupId>io.papermc.paper</groupId>
        <artifactId>paper-api</artifactId>
        <version>1.21.11-R0.1-SNAPSHOT</version>
        <scope>provided</scope>
    </dependency>
</dependencies>
```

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

| Type                            | Package                     | Role                                                                                                                                                                                            |
| ------------------------------- | --------------------------- | ----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| `DialogAPI`                     | `dev.kowa.dialogapi`        | Static facade over the active `DialogEngine`                                                                                                                                                    |
| `DialogEngine`                  | `dev.kowa.dialogapi.api`    | Core service for asset registration, menus, callbacks, `getOrCompile` and `pinDialog` caching, `packGeneration()`, pack host, and sessions                                                      |
| `DialogEngine.AssetRegistrar`   | `dev.kowa.dialogapi.api`    | Helper for registering icons, sprite sheets, standalone PNGs, hitboxes, bars, icon Y rows, and raw pack files                                                                                   |
| `DialogEngine.MenuContext`      | `dev.kowa.dialogapi.api`    | Record `(Player player, String menuId, Map<String, Object> state, SpriteAtlas atlas, boolean packLoaded)`                                                                                       |
| `DialogEngine.ClickContext`     | `dev.kowa.dialogapi.api`    | Record `(Player player, String menuId, String action, Map<String, Object> state, DialogEngine engine)`                                                                                          |
| `DialogEngine.PackInfo`         | `dev.kowa.dialogapi.api`    | Record `(String sha1Hex, byte[] sha1Bytes, int fileCount, int zipBytes, String hostId, String hostSummary, boolean ready)`                                                                      |
| `DialogEngine.MenuRenderer`     | `dev.kowa.dialogapi.api`    | Functional interface `PixelCanvas render(MenuContext ctx)`                                                                                                                                      |
| `DialogEngine.ClickHandler`     | `dev.kowa.dialogapi.api`    | Functional interface `void onClick(ClickContext ctx)`                                                                                                                                           |
| `DialogEngine.FallbackRenderer` | `dev.kowa.dialogapi.api`    | Functional interface `Dialog renderFallback(MenuContext ctx)`                                                                                                                                   |
| `DialogEngine.IndexedCache`     | `dev.kowa.dialogapi.api`    | Lock-free `AtomicReferenceArray<Dialog>` cache (`get`, `put`, `clear`) for fixed-slot menus                                                                                                     |
| `PixelCanvas`                   | `dev.kowa.dialogapi.canvas` | 2D pixel canvas (`1..992` by `1..360`), `drawSprite`, `drawBar(x, y, val, [total,] rgb)`, `drawText`, `drawMicro`, `addHitbox`, `allowedActions()`, `actionTag(action)`, `hitTest`, `compile()` |
| `SpriteAtlas`                   | `dev.kowa.dialogapi.pack`   | Sprite lookup (`get`, `getOrNull`, `allSprites`) and font/atlas registration                                                                                                                    |
| `DialogFonts`                   | `dev.kowa.dialogapi.pack`   | Text measurement and formatting (`measure`, `measureMicro`, `truncate`, `wrap`, `space`)                                                                                                        |

## Plugin walkthrough

### Step 1: register assets from your JAR

Register PNG files and sprite sheets during `onEnable()`. DialogAPI runs its initial pack build on tick 1 (`finalizeStartup`), so assets registered during `onEnable()` compile in that single startup build.

```java
DialogEngine engine = DialogAPI.engine();

engine.registerAssets("myshop", reg -> reg
    .iconSheet(MyShopPlugin.class, "/assets/shop_icons.png", 16, 16,
        "shop_sword", "shop_pickaxe", "shop_potion", "shop_emerald")
    .iconYs(44, 88, 132)
    .standalonePng(MyShopPlugin.class, "/assets/shop_panel.png", "shop_panel", 8)
    .bars(52)
    .hitbox("shop_buy_hit", 120, 22, 110)
);
```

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

When `engine.hasPackLoaded(player)` is `false`, `engine.open(player, menuId, state)` calls your `FallbackRenderer`. Use `PixelCanvas.CLICK_ACTION_KEY` (`dialogapi:ui_click`) with `PixelCanvas.actionTag(...)` on fallback `ActionButton` entries so both the pixel UI and the native fallback share one `ClickHandler`:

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

## Reference implementation: Oathbound

Read the two UI wiring classes in the `oathbound` module (`392` lines combined) as a working example:

* [`oathbound/src/main/java/dev/kowa/oathbound/OathboundPlugin.java`](../../oathbound/src/main/java/dev/kowa/oathbound/OathboundPlugin.java) calls `registerAssets`, `seedMenuYaml`, `registerMenu`, and `registerPrewarmer`, routes `select:<id>`, `right:overview`, `right:compare`, `oath:arm`, `oath:cooldown`, and `oath:confirm` clicks in `handleUiClick`, and opens cached dialogs via `engine.open(p, OathboundMenu.MENU_ID, Map.of(), ...)`.
* [`oathbound/src/main/java/dev/kowa/oathbound/ui/OathboundMenu.java`](../../oathbound/src/main/java/dev/kowa/oathbound/ui/OathboundMenu.java) registers two icon sheets (`crests.png` at 24 by 24 and `perks.png` at 16 by 16) and five panel PNGs (`cards_row_idle.png`, `card_active.png`, `panel_left.png`, `panel_right_overview.png`, `panel_right_compare.png`). It pre-warms 36 common chooser states into `DialogEngine.IndexedCache(36)`, uses `engine.getOrCompile(CacheKey, ...)` for bound and cooldown states, and builds a `DialogType.multiAction` fallback when `hasPackLoaded(player)` is `false`.
