# Skript addon guide

DialogAPI-Skript is the Skript addon for DialogAPI. It lives in `addons/DialogAPI-Skript/` and lets a `.sk` script build a menu and its sprites, text, bars, hitboxes, animations, conditions, and assets, then register that menu with DialogAPI and open it for players. Script-authored menus compile to the same `YamlMenu` pipeline used by `plugins/DialogAPI/menus/*.yml`, so elements, placeholders, live refresh, animations, built-in click actions, and state work the same way as YAML menus.

The repository ships one universal Java 21 JAR for the addon:

- `DialogAPI-Skript-2.2.0.jar` for Paper 1.21.11 through 26.4 on Java 21 or newer

## Requirements

| Requirement | Version |
| --- | --- |
| DialogAPI | Same version universal JAR (`DialogAPI-2.2.0.jar`) |
| Skript | 2.17+ (tested with 2.17.2) |
| Server | Paper 1.21.11 through 26.4 on Java 21 or newer |

Skript 2.17.2 supports Paper 1.21.5 through 26.3. On Paper 26.4, use a newer Skript build that supports 26.4; Skript 2.17.2 itself fails to enable on Paper 26.4 before any addon loads.

Install `DialogAPI-2.2.0.jar`, `DialogAPI-Skript-2.2.0.jar`, and the Skript JAR in `plugins/`. `plugin.yml` declares `depend: [DialogAPI, Skript]`, so Paper enables both before DialogAPI-Skript.

## Quick start

Place this script in `plugins/Skript/scripts/shop.sk`:

```applescript
on load:
    set {_shop} to a new dialogapi menu named "shop" with width 320 and height 160
    set dialogapi refresh ticks of {_shop} to 10
    set dialogapi state default "tab" of {_shop} to "featured"
    set dialogapi state default "balance" of {_shop} to "1,250"

    add dialogapi rounded box sprite "shop_bg" to {_shop} with size 304 x 144 with fill "#11141C" with border "#2B3246" with sheen "#1A2030"
    add dialogapi rounded box sprite "shop_btn" to {_shop} with size 120 x 22 with fill "#B8B8B8" with border "#F5F5F5" with sheen "#DADADA"

    add dialogapi sprite "shop_bg" to {_shop} at x 8 and y 8
    add dialogapi text "ITEM SHOP" to {_shop} at x 160 and y 20 with color "#F4F6FA" with align center with bold
    add dialogapi text "BALANCE: {balance} COINS" to {_shop} at x 160 and y 38 with color "#52D17B" with align center with micro
    add dialogapi bar to {_shop} at x 24 and y 58 with value "{level}" out of 10 with tint "#4CC9F0"
    add dialogapi sprite "shop_btn" to {_shop} at x 100 and y 86 with tint "#4CC9F0"
    add dialogapi text "BUY VIP" to {_shop} at x 160 and y 91 with color "#0B0D12" with align center with bold without shadow
    add dialogapi hitbox to {_shop} at x 100 and y 86 with size 120 x 22 with action "buy:vip"

    register dialogapi menu {_shop}

command /shop:
    trigger:
        set {_state::tab} to "featured"
        set {_state::level} to 7
        open dialogapi menu "shop" to player with state {_state::*}

on dialogapi click:
    if event-menu is "shop":
        if event-action is "buy:vip":
            set dialogapi state "tab" of event-player to "vip"
            send "Purchased VIP!" to event-player
```

Paths passed to asset effects resolve from the folder of the `.sk` file that contains the effect. Absolute or relative paths are accepted only when they stay within allowed script/asset directories; `..` traversal segments and symbolic links are rejected.

## Menu builders

Create a mutable `dialogapimenu` builder:

```applescript
set {_menu} to a new dialogapi menu named "shop"
set {_menu} to a new dialogapi menu named "shop" with width 320 and height 160
```

Without explicit dimensions the builder uses DialogAPI's `680 x 340` default. Width is clamped to `1..992` and height to `1..360`.

| Effect | Description |
| --- | --- |
| `set dialogapi refresh ticks of %dialogapimenu% to %integer%` | Sets the live refresh interval in ticks. `0` leaves animation-derived refresh enabled. |
| `set dialogapi hide footer of %dialogapimenu% to %boolean%` | Sets the YAML `hide-footer` flag. Default is `true`. |
| `set dialogapi state default %string% of %dialogapimenu% to %object%` | Sets a `state-defaults` key. |
| `register dialogapi menu %dialogapimenu%` | Compiles the builder to a DialogAPI menu and registers it. Re-registering the same ID replaces the previous script menu. |

Example:

```applescript
set {_menu} to a new dialogapi menu named "shop" with width 320 and height 160
set dialogapi refresh ticks of {_menu} to 10
set dialogapi hide footer of {_menu} to false
set dialogapi state default "tab" of {_menu} to "featured"
register dialogapi menu {_menu}
```

## Inline sprites

Inline sprites generate PNGs at compile time without external files. They use the same colors, shapes, and defaults as YAML inline sprites.

```applescript
add dialogapi rounded box sprite "panel" to {_menu} with size 300 x 140 with fill "#11141C" with border "#2B3246" with sheen "#1A2030"
add dialogapi solid rect "line" to {_menu} with size 200 x 2 with fill "#4CC9F0"
```

- `with size WIDTH x HEIGHT` is required.
- `with fill`, `with border`, and `with sheen` are optional and use DialogAPI's defaults when omitted.

## Elements

Element coordinates and values accept placeholders such as `{player}`, `{tick}`, or custom state keys. Quote text that contains spaces or special characters.

### Sprite elements

```applescript
add dialogapi sprite "panel" to {_menu} at x 8 and y 8
add dialogapi sprite "coin_0" to {_menu} at x 40 and y 20 with tint "#4CC9F0" with frames "coin_0", "coin_1" with tint frames "#4CC9F0", "#52D17B" with frame ticks 4 with loop ping_pong when "tab == home"
```

Optional clauses:

- `with tint %string%`
- `with frames %strings%`
- `with tint frames %strings%` or `with tintframes %strings%`
- `with frame ticks %integer%`
- `with loop %string%` (`loop`, `ping_pong`, or `once`)
- `when %string%`

### Text elements

```applescript
add dialogapi text "Hello, {player}!" to {_menu} at x 160 and y 26 with color "#F4F6FA" with align center with bold
add dialogapi text "{title}" to {_menu} at x 160 and y 44 with color "#4CC9F0" with align center with micro
add dialogapi text "STATUS" to {_menu} at x 160 and y 60 with color "#52D17B" with align center without shadow with max width 160
```

Optional clauses:

- `with color %string%`
- `with align left`, `with align center`, or `with align right`
- `with micro` for the 5px uppercase small-caps font
- `with bold`
- `without shadow`
- `with max width %integer%`
- `with tint frames %strings%`
- `with frame ticks %integer%`
- `with loop %string%`
- `when %string%`

### Bar elements

```applescript
add dialogapi bar to {_menu} at x 24 and y 52 with value "{level}" out of 10 with tint "#52D17B"
```

Optional clauses: `out of %integer%` (default `10`), `with tint %string%`, and `when %string%`.

### Hitbox elements

```applescript
add dialogapi hitbox to {_menu} at x 100 and y 100 with size 110 x 20 with action "buy:vip"
```

Optional clauses: `with action %string%` (default `noop`), `with sprite %string%`, and `when %string%`. Hitbox width must be `1..992` and height `1..360`.

## Script assets

Register PNG files and raw pack files from a script. Asset registration schedules one DialogAPI pack rebuild for the next tick when the pack is already built, or is picked up by DialogAPI's initial tick-1 pack build.

```applescript
register dialogapi sprite named "shop_panel" from file "assets/shop_panel.png"
register dialogapi icon sheet from file "assets/icons.png" with cell size 16 x 16 named "icon_sword", "icon_shield", "icon_potion"
register dialogapi animated strip named "coin" from file "assets/coin_strip.png" with frame size 16 x 16
register dialogapi raw file "assets/minecraft/textures/gui/custom.png" from file "assets/custom.png"
```

- `sprite`: images up to `24 x 24` register as icons; larger images register as standalone sprites. Sprite IDs must use lowercase letters, digits, underscores, hyphens, or dots.
- `icon sheet`: cell width and height must be `1..24`. Names map left to right, then top to bottom.
- `animated strip`: frames become `<name>_0`, `<name>_1`, and so on, sliced left to right then top to bottom.
- `raw file`: the first path is the destination inside the resource pack; the second is the local source file. Destination paths are validated with `PackIO.validateZipPath` so they cannot escape the resource pack root.
- PNGs dropped into `plugins/DialogAPI/assets/` are still loaded automatically by DialogAPI and need no script registration.

### Asset path safety

DialogAPI-Skript confines script asset path resolution to allowed script/asset directories. Relative paths resolve from the folder of the `.sk` file that contains the effect; absolute paths are accepted only inside allowed asset directories. Paths containing `..` traversal segments or resolving through symbolic links are rejected, and invalid paths fail registration with an error instead of being written into the pack.

## Opening, closing, and state

```applescript
open dialogapi menu "shop" to player
open dialogapi menu "shop" to all players with state {_state::*}
open dialogapi menu "existing_yaml_menu" to player with state {_state::*}

close dialogapi menu of player
refresh dialogapi menu of player

set dialogapi state "tab" of player to "vip"
delete dialogapi state "tab" of player
```

- `open dialogapi menu` works for both script-registered menus and YAML menus from `plugins/DialogAPI/menus/`.
- `with state` requires a keyed expression. A list variable such as `{_state::*}` or `keyed {_state::*}` works; `set {_state::tab} to "vip"` then `with state {_state::*}` passes `tab -> vip`.
- `set dialogapi state` and `delete dialogapi state` update the player's active session and immediately re-render the menu when one is open.
- `refresh dialogapi menu of player` re-renders the active menu using its current state.

### Viewports

DialogAPI viewports can be read and changed from scripts. Setting or toggling persists the choice and immediately re-renders each player's active menu:

```applescript
set dialogapi viewport of player to "wide"
set the dialogapi viewport preset of all players to "compact"
toggle dialogapi viewport of player
if dialogapi viewport of player is "wide":
    send "Wide desktop layout active." to player
if player's dialogapi viewport preset is "compact":
    send "Compact Auto-safe layout active." to player
```

Syntax:

- Expression: `[the] dialogapi viewport [preset] of %players%` or `%players%'s dialogapi viewport [preset]` — returns each player's persisted viewport ID, `compact` or `wide`.
- Effect: `set [the] dialogapi viewport [preset] of %players% to %string%` — sets the viewport for every matched player. Invalid values error with `Expected 'compact' or 'wide'`.
- Effect: `toggle [the] dialogapi viewport [preset] of %players%` — switches each matched player between `compact` and `wide`.

### Themes

DialogAPI's built-in and custom theme presets can be read and changed from scripts. Setting or resetting persists the choice and immediately re-renders each player's active menu:

```applescript
set dialogapi theme of player to "gilded_aether"
set player's dialogapi theme preset to "emerald_grove"
reset dialogapi theme of player
if dialogapi theme of player is "parchment_codex":
    send "Parchment Codex active." to player
send "Available themes: %join all available dialogapi themes with ", "%" to player
```

Syntax:

- Expression: `[the] dialogapi theme [preset] of %players%` or `%players%'s dialogapi theme [preset]` — returns each player's active theme preset ID (their persisted override or the default).
- Expression: `[all] [available] dialogapi themes` or `[the] registered dialogapi themes` — returns every registered theme ID, including custom `themes/*.yml` palettes.
- Effect: `(set|switch|change) [the] dialogapi theme [preset] of %players% to %string%` or `(set|switch|change) %players%'s dialogapi theme [preset] to %string%` — switches matched players to a registered theme.
- Effect: `reset [the] dialogapi theme [preset] of %players%` or `reset %players%'s dialogapi theme [preset]` — clears the persisted override and restores the default/menu theme.

## Events

### Click

```applescript
on dialogapi click:
    if event-menu is "shop":
        if event-action is "buy:vip":
            set dialogapi state "tab" of event-player to "vip"
            refresh dialogapi menu of event-player
```

- `event-player`: the clicking player.
- `event-menu`: the menu ID.
- `event-action`: the clicked action string.
- Read session state with `dialogapi state "key" of event-player`.
- `cancel event` prevents the click from reaching DialogAPI's built-in actions or a registered Java click handler.
- Built-in action strings still run after the Skript event unless cancelled: `close`, `back`, `command:<command>`, `console:<command>`, `open_menu:<id>`, `push_menu:<id>`, `set_state:key=value`, `toggle_state:<key>`, `step_state:<key>:<delta>:<min>:<max>`, `clear_state:<key>`, `set_viewport:<compact|wide>`, `toggle_viewport`, `sound:<key>[:<volume>[:<pitch>]]`, `msg:<message>`, `message:<message>`, `actionbar:<message>`, and `callback:<id>`.
- Rapid repeated non-close clicks are rate-limited per player by `clicks.min-interval-ms` in `plugins/DialogAPI/config.yml` (default `50` ms). An exact `close` action always bypasses the limiter and is never dropped by rate limiting.
- The click event also fires for YAML menus and for Java menus registered with DialogAPI.

### Open and close

```applescript
on dialogapi open:
    if event-menu is "shop":
        log "Opening shop for %event-player%"

on dialogapi close:
    log "Closed %event-menu% for %event-player%"
```

`on dialogapi open` fires before the menu is rendered and shown. It exposes `event-player` and `event-menu`, and `cancel event` prevents the menu from opening. `on dialogapi close` fires when a DialogAPI session is closed or cleaned up.

### Pack status

```applescript
on dialogapi pack status:
    if event-status is "successfully_loaded":
        send "DialogAPI UI pack loaded!" to event-player
    else if event-status is "declined":
        send "You declined the UI pack; native fallback dialogs will be used." to event-player
```

- `event-player`: the player whose pack status changed.
- `event-status`: lowercase status name such as `successfully_loaded`, `declined`, `failed_download`, `failed_reload`, `invalid_url`, or `discarded`.
- `event-loaded`: `true` when the status is `successfully_loaded`, `false` for decline or failure statuses.

## Conditions

```applescript
if dialogapi is available:
    ...
if dialogapi is not available:
    ...
if dialogapi resource pack is ready:
    ...
if dialogapi resource pack is not ready:
    ...
if dialogapi resource pack is loaded for player:
    ...
if dialogapi resource pack is not loaded for player:
    ...
if dialogapi menu "shop" exists:
    ...
if dialogapi menu "shop" does not exist:
    ...
```

## Expressions

| Expression | Returns |
| --- | --- |
| `dialogapi menu ids` or `dialogapi menus` | All menu IDs known to DialogAPI, including YAML and script menus |
| `dialogapi active menu of %players%` | Active menu ID for each player with an open session |
| `dialogapi state %string% of %players%` | Session state value for each player |
| `[the] dialogapi viewport [preset] of %players%` / `%players%'s dialogapi viewport [preset]` | Persisted viewport ID (`compact` or `wide`) for each player |
| `[the] dialogapi theme [preset] of %players%` / `%players%'s dialogapi theme [preset]` | Active theme preset ID for each player |
| `[all] [available] dialogapi themes` / `[the] registered dialogapi themes` | All registered theme preset IDs, including custom `themes/*.yml` themes |
| `dialogapi resource pack sha1` or `dialogapi resource pack hash` | Pack SHA-1 hex string |
| `dialogapi resource pack host` | Pack host ID such as `embedded`, `nexo`, `http`, or `none` |
| `dialogapi resource pack host summary` | Human-readable host status |
| `dialogapi resource pack size` or `dialogapi resource pack size in bytes` | Pack ZIP size in bytes |
| `dialogapi resource pack file count` | Number of files in the pack |

Pack control effects:

```applescript
send dialogapi pack to player
rebuild dialogapi pack
reload dialogapi
```

## Live menus and placeholders

Menus with a positive `refresh ticks` value, or with animated elements and no explicit refresh interval, run as live menus. DialogAPI writes built-in placeholders into session state on every refresh: `{player}`, `{ping}`, `{online}`, `{world}`, `{x}`, `{y}`, `{z}`, `{biome}`, `{facing}`, `{tick}`, and `{viewport}`. Custom keys come from the menu's state defaults, the `with state` map passed on open, and `set dialogapi state`.

Skript effects do not need to run every tick for placeholders to update. Use `on dialogapi click` to react to actions and update state, then call `set dialogapi state` or `refresh dialogapi menu`.

## Native fallback and resource pack

Players who decline the DialogAPI resource pack receive a compact vanilla fallback dialog built from the script menu's text elements and hitbox actions. `NativeFallback` evaluates each element's `when:` condition before rendering text and hitbox actions and enforces the fallback dialog's action allowlist, so undeclared or forged actions are ignored. `NativeFallback` delegates condition parsing to `YamlMenu.Condition.parse(...)`, so script-authored menus gain the same compound/numeric `when:` AST expressions available to YAML menus (`&&`, `||`, `!`, parentheses, `==`, `!=`, `<`, `<=`, `>`, `>=`, truthy keys, `{key}`, and `%papi%`). Built-in navigation and UX actions (`back`, `push_menu:<id>`, `sound:`, `actionbar:`, `message:`/`msg:`) and `PlaceholderProvider` / optional PlaceholderAPI placeholders work seamlessly with script-authored menus because they share the same `YamlMenu`, `DialogEngine.ActionHandler`, and action/placeholder resolution pipeline. The full pixel UI still requires the pack. Use `send dialogapi pack to player` to resend it, and listen to `on dialogapi pack status` to react to the player's response.

## Disable and unload lifecycle

When DialogAPI-Skript is disabled or scripts are unloaded, pending pack rebuilds are cancelled and the addon unregisters its asset source, script menus, callbacks, and prewarmers from DialogAPI. Script reloads and plugin disables do not leave stale registrations behind.

## Troubleshooting

- **`Can't understand this condition/effect`**: check that quotes are present around text containing spaces or punctuation, and use the exact syntax shown above. Coordinates use `at x 10 and y 20`; theme expressions use `dialogapi theme of player` and `set dialogapi theme of player to "gilded_aether"`.
- **PNG asset error**: confirm the file exists relative to the `.sk` file, stays inside an allowed asset directory, is not a `..` traversal or symbolic link, is a valid PNG, and is not larger than the DialogAPI atlas limits. Check the server log for the `DialogAPI-Skript` warning with the resolved path.
- **Sprite not rendering**: confirm the sprite ID matches the registered ID, and that a static or dynamic element `y` row caused DialogAPI to bind the sprite. If you dropped a PNG into `plugins/DialogAPI/assets/`, its ID is the relative path with `/` replaced by `_` and the extension removed.
- **Menu missing after reload**: `register dialogapi menu` runs during `on load`. Put menu construction inside `on load:` so `/skript reload` registers it again.
- **Pack rebuild**: registering a script asset or menu schedules a pack rebuild on the next tick. Inspect the result with `dialogapi resource pack file count`, `dialogapi resource pack sha1`, and `/dialogapi perf`.

## Limits

Script menus compile to DialogAPI's YAML menu schema, so they cover inline sprites, PNG sprites, icon sheets, animated strips, sprite elements, text elements, bars, hitboxes, animations, conditions (including the compound `when:` AST), state defaults, live placeholders, and built-in click actions. Java-only `PixelCanvas` drawing calls such as `drawTileGrid`, `drawDashedLine`, and `drawMarker`, custom Java `MenuRenderer` callbacks, and prewarmer callbacks are not exposed as Skript syntax in this version.
