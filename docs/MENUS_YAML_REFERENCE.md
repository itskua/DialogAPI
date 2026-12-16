# YAML menus reference

DialogAPI reads every `.yml` file placed directly in `plugins/DialogAPI/menus/` and compiles it once into a `YamlMenu` (`dev.kowa.dialogapi.menu.YamlMenu`). Coordinates, colors, conditions, inline sprites, and placeholder bindings are parsed at load and reload time.

Edit any file in `plugins/DialogAPI/menus/` and run `/dialogapi reload` to recompile the menu and rebuild the resource pack.

## File discovery and naming

- DialogAPI scans `plugins/DialogAPI/menus/*.yml` non-recursively in alphabetical order by filename.
- Each menu takes its ID from the top-level `id:` key in lowercase. If `id:` is omitted, DialogAPI uses the filename without `.yml` or `.yaml` in lowercase.
- If `plugins/DialogAPI/menus/` has no `.yml` files on startup, DialogAPI copies `welcome.yml` from `dialogapi/src/main/resources/menus/welcome.yml`.
- Open any loaded menu with `/dialogapi open <id> [player]` or `DialogAPI.open(player, "<id>")`.

## Top-level schema

```yaml
id: my_menu              # Optional; defaults to filename without .yml in lowercase
width: 340               # Optional; default 680. Valid range: 1 to 992
height: 180              # Optional; default 340. Valid range: 1 to 360
hide-footer: true        # Optional; default true, requires pack.include-chrome-shaders: true
refresh-ticks: 0         # Optional; live refresh interval in ticks, minimum effective value 5
permission: null         # Optional; permission node required for /dialogapi open
command-openable: true   # Optional; alias public:, false hides the menu from /dialogapi open

state-defaults:          # Optional; initial key-value pairs copied on every open
  tab: home
  page: 1

sprites:                 # Optional; inline generated sprites
  - id: panel_bg
    shape: rounded_box
    width: 324
    height: 164
    fill: "#11141C"
    border: "#1F2534"
    sheen: "#161A26"

elements:                # Ordered list of elements drawn back to front
  - type: sprite
    sprite: panel_bg
    x: 8
    y: 8
```

| Key | Type | Default | Constraints and notes |
| --- | --- | --- | --- |
| `id` | `string` | Filename stem | Lowercased on load |
| `width` | `int` | `680` | Must be between `1` and `992`, enforced by `PixelCanvas` |
| `height` | `int` | `340` | Must be between `1` and `360`, matching `SpriteAtlas.MAX_CANVAS_HEIGHT` |
| `hide-footer` | `boolean` | `true` | Hides Paper's mandatory dialog footer button when `pack.include-chrome-shaders` is `true`; when `false` or when chrome shaders are off, DialogAPI renders a 90px `"Close"` button |
| `refresh-ticks` | `int` | `0` | Live refresh interval in ticks. Positive values clamp to at least `5` through `DialogEngine.normalizeRefreshTicks`. When `0` or omitted, a menu with animated elements uses the smallest animated `frame-ticks` value, also clamped to at least `5` |
| `permission` | `string` | None | Permission node required to open the menu through `/dialogapi open`. Senders with `dialogapi.admin` bypass this check. Does not restrict programmatic opens from plugins or scripts |
| `command-openable` | `boolean` | `true` | Alias `public:`. When `false`, the menu is rejected by `/dialogapi open` and excluded from its tab completion unless the sender has `dialogapi.admin`. Java-registered menus default to `false` via `MenuOptions` |
| `state-defaults` | `map` | `{}` | Scalar key-value pairs copied into the player's session state before live placeholders, `{player}`, and any caller-supplied `initialState` |
| `sprites` | `list` | `[]` | Inline standalone sprites registered into `SpriteAtlas` |
| `elements` | `list` | `[]` | Drawable and clickable entries: `sprite`, `text`, `bar`, or `hitbox` |

## Live refresh

Set top-level `refresh-ticks` to a positive number to make a YAML menu live. DialogAPI clamps the interval to at least `5` ticks. When `refresh-ticks` is omitted or `0`, a menu with animated sprite or text elements uses the smallest animated `frame-ticks` value, also clamped to at least `5` ticks.

While a live menu is open, `DialogEngine` advances a frame tick on each refresh interval, writes the built-in live placeholders into session state, renders the menu, and compiles the frame. It sends a new dialog to the player only when the compiled component signature differs from the previous frame. Closing the dialog or quitting removes the live session. Java plugins can start a live menu with `DialogEngine.registerLiveMenu` and `DialogEngine.openLive`.

## Inline sprites

The `sprites:` list generates solid rectangles or chamfered panels directly in YAML without external PNG files. DialogAPI encodes each entry once at load time through `PackIO.encodePng` and registers it as a standalone sprite in `SpriteAtlas` unless an atlas sprite with the same `id` already exists.

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `id` | `string` | `""` | Unique sprite ID referenced by `type: sprite` elements; entries with an empty `id` are skipped |
| `shape` | `string` | `rounded_box` | Either `rounded_box` with 1px clipped corners, a 1px border, and a 1px top highlight row, or `solid_rect` for a flat filled rectangle |
| `width` | `int` | `16` | Width in pixels |
| `height` | `int` | `16` | Visible height in pixels; bottom-padded to `Math.max(8, height)` so `ascent <= height` holds |
| `fill` | `color` | `#11141C` | Interior fill color in `#RRGGBB`, `#AARRGGBB`, or `0xRRGGBB` format; 6-digit hex defaults to `0xFF` opaque alpha |
| `border` | `color` | `#1F2534` | Outer border and inner corner pixel color for `rounded_box` |
| `sheen` | `color` | `#161A26` | Top inner highlight strip at row `y == 1` for `rounded_box` |

Define a neutral grayscale `rounded_box` such as `fill: "#B8B8B8"`, `border: "#F5F5F5"`, `sheen: "#DADADA"`, as in `welcome.yml` and `oathbound.yml`. You can then reuse that single sprite across buttons with different `tint:` values.

## Elements

DialogAPI evaluates elements in list order. Inside a compiled `PixelCanvas`, all `sprite` and `bar` draws emit first on line 0, followed by all `hitbox` regions on line 0, followed by `text` draws on their `y / 9` row with vertical font shift `y % 9`.

Every element accepts an optional `when:` condition.

### Sprite elements

Draws any registered sprite, including inline `sprites:` entries, built-in icons, drop-in PNG files from `plugins/DialogAPI/assets/`, and plugin-registered sprites.

| Key | Type | Default | Dynamic `{...}` | Description |
| --- | --- | --- | :---: | --- |
| `type` | `string` | `sprite` | No | `"sprite"`, also the default when `type` is omitted |
| `sprite` | `string` | `""` | Yes | Sprite ID in `SpriteAtlas`; skipped if missing |
| `x` | `int` | `0` | Yes | Left pixel coordinate on the canvas |
| `y` | `int` | `0` | Yes | Top pixel coordinate from `0` through `359` |
| `tint` | `color` | `#FFFFFF` | Yes | Multiplicative RGB color tint; `#FFFFFF` emits no child color style. Ignored when `tint-frames` or `color-frames` is set |
| `frames` | `string` list or comma-separated string | None | Yes | Ordered sprite IDs played as animation frames; the selected frame ID may contain `{...}` and resolves at render |
| `tint-frames` | `color` list or comma-separated string | None | No | Ordered tint colors cycled by frame tick; overrides `tint` |
| `color-frames` | `color` list or comma-separated string | None | No | Alias for `tint-frames` |
| `frame-ticks` | `int` | `10` | No | Ticks each animation frame stays visible; values below `1` clamp to `1` |
| `loop` | `enum` | `loop` | No | Animation playback mode: `loop`, `ping_pong`, or `once`, case-insensitive |
| `when` | `string` | None | No | Conditional visibility expression |

### Text elements

Draws pixel-positioned text using Minecraft's ASCII font (`t0..t8`) or DialogAPI's 5px uppercase micro small-caps font (`m0..m8`). Spaces emit as non-breaking SpaceFont advances so dialog lines never word-wrap.

| Key | Type | Default | Dynamic `{...}` | Description |
| --- | --- | --- | :---: | --- |
| `type` | `string` | Required | No | Must be `"text"` |
| `text` | `string` | `""` | Yes | Text string; empty strings are skipped |
| `x` | `int` | `0` | Yes | Anchor X coordinate: left edge for `left`, horizontal center for `center`, right edge for `right` |
| `y` | `int` | `0` | Yes | Top pixel coordinate from `0` through `height - 1` |
| `color` | `color` | `#F4F6FA` | Yes | RGB text color. Ignored when `tint-frames` or `color-frames` is set |
| `align` | `enum` | `left` | No | `left`, `center`, or `right`, case-insensitive |
| `micro` | `boolean` | `false` | No | When `true`, uses the small-caps font (`m0..m8`), uppercased, covering `A-Z 0-9 +-/%:.,!?()[]\|'"&·★☆◀▶<>`; em dash and en dash normalize to `-`, and `•` and `∙` normalize to `·` |
| `bold` | `boolean` | `false` | Yes | Bold decoration for standard text, ignored when `micro: true` |
| `shadow` | `boolean` | `true` | Yes | Drop shadow (`0xA805060A`) when `true`, flat text (`ShadowColor.none()`) when `false` |
| `max-width` | `int` | `0` | No | When greater than `0` and `micro` is `false`, truncates overflowing text via `DialogFonts.truncate` |
| `tint-frames` | `color` list or comma-separated string | None | No | Ordered text colors cycled by frame tick; overrides `color` |
| `color-frames` | `color` list or comma-separated string | None | No | Alias for `tint-frames` |
| `frame-ticks` | `int` | `10` | No | Ticks each color frame stays visible; values below `1` clamp to `1` |
| `loop` | `enum` | `loop` | No | Color animation playback mode: `loop`, `ping_pong`, or `once`, case-insensitive |
| `when` | `string` | None | No | Conditional visibility expression |

### Bar elements

Draws a 10-segment progress bar using pre-baked sprites `bar_1` through `bar_10`. Each segment is 7 by 4 pixels with a 1px gap, for a width of `segments * 8 - 1` pixels and a cell height of 8 pixels.

| Key | Type | Default | Dynamic `{...}` | Description |
| --- | --- | --- | :---: | --- |
| `type` | `string` | Required | No | Must be `"bar"` |
| `x` | `int` | `0` | Yes | Left pixel coordinate |
| `y` | `int` | `0` | Yes | Top pixel coordinate; a static `y` binds `bar_1..bar_10` to `y<N>.json` |
| `value` | `int` | `0` | Yes | Filled units from `0` through `total`, scaled onto `0..10` visual segments; `0` draws nothing |
| `total` | `int` | `10` | Yes | Optional maximum scale used to normalize `value` onto the 10-segment bar. Supports placeholders and expressions and clamps to at least `1` at render time; static values below `1` are rejected at load |
| `tint` | `color` | `#FFFFFF` | Yes | Multiplicative RGB color tint for filled segments |
| `when` | `string` | None | No | Conditional visibility expression |

### Hitbox elements

Registers an invisible clickable rectangle backed by an alpha-1 (`0x01FFFFFF`) bitmap glyph bound to `ClickEvent.custom(dialogapi:ui_click, {action:"..."})`.

| Key | Type | Default | Dynamic `{...}` | Description |
| --- | --- | --- | :---: | --- |
| `type` | `string` | Required | No | Must be `"hitbox"` |
| `x` | `int` | `0` | Yes | Left pixel coordinate |
| `y` | `int` | `0` | Yes | Top pixel coordinate |
| `width` | `int` | `0` | No | Hitbox width in pixels; when `width > 0` and `height > 0`, DialogAPI creates or reuses an alpha-1 hitbox sprite |
| `height` | `int` | `0` | No | Hitbox height in pixels, bottom-padded to `Math.max(8, height)` in the font sheet |
| `sprite` | `string` | `hit_<w>x<h>` | Yes | Optional explicit sprite ID; defaults to `hit_<width>x<height>` when `width > 0` and `height > 0` |
| `action` | `string` | `noop` | Yes | Action string dispatched on click |
| `when` | `string` | None | No | Conditional visibility expression |

When two hitboxes overlap, both `PixelCanvas.hitTest(px, py)` and the Minecraft client match the hitbox declared later in the YAML file.

## Animations

Sprite and text elements animate from YAML when the menu is live. Sprite elements support frame lists and tint frames, and text elements support color frames.

| Key | Elements | Type | Default | Behavior |
| --- | --- | --- | --- | --- |
| `frames` | sprite | YAML list or comma-separated string | None | Ordered sprite IDs played as frames. Sprite elements with `frames` use the selected frame ID instead of `sprite` |
| `tint-frames` | sprite, text | YAML list or comma-separated string | None | Ordered colors cycled by frame tick. Overrides `tint` on sprites and `color` on text |
| `color-frames` | sprite, text | YAML list or comma-separated string | None | Alias for `tint-frames` |
| `frame-ticks` | sprite, text | `int` | `10` | Ticks each frame stays visible. Values below `1` clamp to `1` |
| `loop` | sprite, text | `enum` | `loop` | `loop` repeats frames in order, `ping_pong` reverses direction at each end, and `once` holds the final frame. Case-insensitive, and `pingpong` and `ping-pong` also map to `ping_pong` |

```yaml
- type: sprite
  sprite: ico_pulse_0
  frames: [ico_pulse_0, ico_pulse_1, ico_pulse_2]
  x: 40
  y: 40
  frame-ticks: 4
  loop: ping_pong

- type: text
  text: "LIVE"
  x: 64
  y: 40
  color-frames: ["#4CC9F0", "#52D17B"]
  frame-ticks: 10
  loop: loop
```

Animated elements turn on live refresh when the menu omits `refresh-ticks`, using the smallest animated `frame-ticks` value with a minimum interval of `5` ticks. Explicit `refresh-ticks` controls the refresh interval for both animated and non-animated elements. Animation frames advance with the `{tick}` live placeholder value.

## Dynamic placeholders and colors

Any column marked **Dynamic `{...}`: Yes** interpolates values from the active session's `Map<String, Object>`.

- `DialogEngine.open(...)` sets `{player}` to `player.getName()` unless `initialState` overrides it. Keys from `state-defaults:` load first.
- Live menus write the built-in live placeholders into session state on open and on every refresh tick.
- An exact single placeholder such as `"{key}"` reads `Number` or `Boolean` values directly in `YamlMenu.Val` without string conversion.
- An interpolated string such as `"Welcome, {player}!"`, `"{b0}/10"`, or `"select:{c0_id}"` replaces every `{key}` token through `YamlMenu.resolve(...)`. Missing keys resolve to `""`.
- `YamlMenu.parseColor` accepts `#RRGGBB`, `#AARRGGBB` for inline sprite colors, `0xRRGGBB`, bare 6-digit hex strings like `"4CC9F0"`, and Java `Integer` RGB values passed in a state map.

### Built-in live placeholders

`DialogEngine.buildLivePlaceholders(Player, long)` fills these keys for live menus. Missing values fall back to `""` or `0` so proxy and headless players do not throw.

| Placeholder | Value |
| --- | --- |
| `{player}` | Player name |
| `{ping}` | Player latency in milliseconds |
| `{online}` | Online player count |
| `{world}` | Current world name |
| `{x}`, `{y}`, `{z}` | Current block coordinates |
| `{biome}` | Biome key such as `plains` |
| `{facing}` | Cardinal facing: `N`, `NE`, `E`, `SE`, `S`, `SW`, `W`, or `NW` |
| `{tick}` | Live frame tick counter, starting at `0` on open and incrementing on each refresh |

## Conditional visibility

Every element supports a `when:` clause parsed once by `YamlMenu.Condition.parse`:

| Syntax | Meaning | Example |
| --- | --- | --- |
| `key == value` | True when state `key` equals `value`, case-insensitive for strings and exact for booleans | `when: "tab == overview"` |
| `key != value` | True when state `key` does not equal `value` | `when: "tab != home"` |
| `key` | Shorthand for `key == true` | `when: "has_bound"` |

An absent or null `key` compares equal to `""`, so `foo != bar` evaluates to `true` and `foo == bar` evaluates to `false`. Each `when:` clause holds one comparison. For multi-branch controls like Oathbound's four-state button (`bound`, `cooldown`, `armed`, `ready`), store the active state in a single key such as `cta_state`.

## Click actions

When a player clicks a hitbox, Paper fires `PlayerCustomClickEvent` with identifier `dialogapi:ui_click` and payload `{action:"<resolved-action>"}`.

If a Java plugin registered a `ClickHandler` through `engine.registerMenu(id, renderer, clickHandler, ...)`, `"close"` closes the dialog and `"noop"` does nothing. All other action strings go verbatim to that `ClickHandler`.

For declarative YAML menus without a custom `ClickHandler`, `DialogEngine.handleClickAction` first verifies the incoming action against the active session's `canvas.allowedActions()` whitelist so modified clients cannot forge `command:` or `console:` payloads that were not rendered on screen. Non-close clicks are also rate-limited per player by `clicks.min-interval-ms` in `config.yml` (default `50` ms); an exact `close` action always bypasses the limiter. Action strings then split on `;` and run each segment left to right:

| Action syntax | Behavior |
| --- | --- |
| `close` | Closes the dialog, removes the session, and stops further chained actions; always allowed even inside the click rate-limit window |
| `noop` | Does nothing |
| `open_menu:<menuId>` | Opens another DialogAPI menu by ID and stops further chained actions; alias `open:<menuId>` |
| `set_state:<key>=<value>` | Resolves `{placeholders}` in `<value>`, puts the value into session state, and re-renders the menu after the chain finishes |
| `toggle_state:<key>` | Toggles the boolean value of `<key>` in session state and re-renders the menu after the chain finishes |
| `command:<cmd>` | Resolves `{placeholders}` and runs `player.performCommand(<cmd>)`; omit the leading `/`. Aliases `cmd:` and `player_cmd:` |
| `console:<cmd>` | Resolves `{placeholders}` and runs `<cmd>` from the server console; alias `console_cmd:` |
| `sound:<soundId> [volume] [pitch]` | Resolves `{placeholders}` and plays the sound at the player's location; volume and pitch default to `1` |
| `msg:<message>` | Resolves `{placeholders}` and sends a chat message to the player; alias `message:<message>` |
| `callback:<id>` | Calls the Java `ClickHandler` registered via `DialogAPI.registerCallback("<id>", handler)`, case-insensitive |

Java plugins can register custom action prefixes with `DialogEngine.registerActionType(prefix, handler)`; the built-in actions above use the same `ActionHandler` registry.

### Chaining examples

```yaml
# Update state and call a Java callback
action: "set_state:tab=shop;callback:refresh_prices"

# Run a player command and close the menu
action: "command:warp spawn;close"

# Run a console command using {player} and update status text
action: "console:give {player} bread 4;set_state:status=CLAIMED RATIONS!"
```

## Built-in sprites

DialogAPI bundles micro icons, tile sprites, map and radar icons, and ten bar sprites in every resource pack. All icons are 8 by 8 px and tintable unless noted. See [Custom assets and sprite atlas](CUSTOM_ASSETS.md) for sizes and atlas behavior.

| Sprite ID | Size | Notes |
| --- | --- | --- |
| `ico_close` | 8 by 8 px | White close cross icon, tintable |
| `ico_check` | 8 by 8 px | Checkmark icon, tintable |
| `ico_dot` | 8 by 8 px | White bullet dot icon, tintable |
| `ico_diamond` | 8 by 8 px | White diamond emblem icon, tintable |
| `px_4`, `px_6`, `px_8` | 4, 6, or 8 px square | Solid tintable tile sprites used by tile grids and dashed lines |
| `ico_arrow_n`, `ico_arrow_ne`, `ico_arrow_e`, `ico_arrow_se`, `ico_arrow_s`, `ico_arrow_sw`, `ico_arrow_w`, `ico_arrow_nw` | 8 by 8 px | Compass direction arrows |
| `ico_pin`, `ico_player`, `ico_pulse_0`, `ico_pulse_1`, `ico_pulse_2` | 8 by 8 px | Map pin, player marker, and three-frame pulse sprites |
| `ico_compass_tick`, `ico_zoom_in`, `ico_zoom_out`, `ico_target` | 8 by 8 px | Compass tick, zoom controls, and target reticle |
| `bar_1` through `bar_10` | 7 to 79 by 8 px | Bound when a menu uses `type: bar` |

## Static and dynamic atlas bindings

During pack compilation, `YamlMenu.contributeToAtlas(SpriteAtlas)` inspects every element so DialogAPI emits only the `y<N>.json` bitmap fonts your menus reference:

- A static `y` with a static `sprite`, such as `sprite: my_panel, y: 12`, binds `my_panel` to `y12.json`.
- A static `y` with a dynamic `sprite`, such as `sprite: "{sel_crest}", y: 45`, registers `y = 45` in `iconYs` so every icon-bucket sprite (`<= 24x24`) can render at `y = 45`.
- A dynamic `y` like `y: "{row_y}"`, or a dynamic standalone sprite larger than 24 pixels, cannot be predicted from YAML alone. Place the sprite at fixed Y rows using `when:` branches, or bind the required Y rows from Java with `AssetRegistrar.standalone(...)`, `iconYs(...)`, or `iconYRange(minY, maxY)`.

## Complete example: server warps menu

Save this file to `plugins/DialogAPI/menus/warps.yml`, run `/dialogapi reload`, and open it with `/dialogapi open warps`:

```yaml
id: warps
width: 380
height: 210
hide-footer: true

state-defaults:
  category: hub
  status: "SELECT A DESTINATION TO TELEPORT"
  load_level: 7

sprites:
  - id: warp_frame
    shape: rounded_box
    width: 364
    height: 194
    fill: "#11141C"
    border: "#252C3E"
    sheen: "#1A2030"
  - id: warp_rule
    shape: solid_rect
    width: 344
    height: 1
    fill: "#202535"
  - id: warp_tab_on
    shape: rounded_box
    width: 108
    height: 18
    fill: "#565656"
    border: "#E6E6E6"
    sheen: "#787878"
  - id: warp_tab_off
    shape: rounded_box
    width: 108
    height: 18
    fill: "#181D29"
    border: "#2B3246"
    sheen: "#1E2433"
  - id: warp_card
    shape: rounded_box
    width: 164
    height: 44
    fill: "#161B27"
    border: "#2B3246"
    sheen: "#1F2637"
  - id: warp_close_bg
    shape: rounded_box
    width: 18
    height: 18
    fill: "#181D29"
    border: "#2B3246"
    sheen: "#1E2433"

elements:
  # Background frame and header
  - { type: sprite, sprite: warp_frame, x: 8, y: 8 }
  - { type: sprite, sprite: ico_diamond, x: 20, y: 20, tint: "#4CC9F0" }
  - { type: text, text: "SERVER WARPS", x: 33, y: 19, color: "#F4F6FA", bold: true }
  - { type: text, text: "TRAVELER: {player}", x: 326, y: 21, align: right, color: "#7A839E", micro: true }
  - { type: sprite, sprite: warp_close_bg, x: 342, y: 15 }
  - { type: sprite, sprite: ico_close, x: 347, y: 20 }
  - { type: hitbox, x: 342, y: 15, width: 18, height: 18, action: "close" }
  - { type: sprite, sprite: warp_rule, x: 18, y: 38 }

  # Category tabs
  - { type: sprite, sprite: warp_tab_on, x: 18, y: 46, tint: "#4CC9F0", when: "category == hub" }
  - { type: sprite, sprite: warp_tab_off, x: 18, y: 46, when: "category != hub" }
  - { type: text, text: "HUB & SHOPS", x: 72, y: 52, align: center, color: "#F4F6FA", micro: true }
  - { type: hitbox, x: 18, y: 46, width: 108, height: 18, action: "set_state:category=hub;set_state:status=SAFE ZONE DESTINATIONS" }

  - { type: sprite, sprite: warp_tab_on, x: 134, y: 46, tint: "#E8A855", when: "category == worlds" }
  - { type: sprite, sprite: warp_tab_off, x: 134, y: 46, when: "category != worlds" }
  - { type: text, text: "RESOURCE WORLDS", x: 188, y: 52, align: center, color: "#F4F6FA", micro: true }
  - { type: hitbox, x: 134, y: 46, width: 108, height: 18, action: "set_state:category=worlds;set_state:status=PVP & RESOURCE GATHERING" }

  # Tab 1: Hub and shops
  - { type: sprite, sprite: warp_card, x: 18, y: 74, when: "category == hub" }
  - { type: sprite, sprite: ico_dot, x: 28, y: 84, tint: "#4CC9F0", when: "category == hub" }
  - { type: text, text: "Spawn Plaza", x: 40, y: 83, color: "#F4F6FA", bold: true, when: "category == hub" }
  - { type: text, text: "CENTRAL HUB & PORTALS", x: 40, y: 98, color: "#7A839E", micro: true, when: "category == hub" }
  - { type: hitbox, x: 18, y: 74, width: 164, height: 44, action: "command:warp spawn;close", when: "category == hub" }

  - { type: sprite, sprite: warp_card, x: 198, y: 74, when: "category == hub" }
  - { type: sprite, sprite: ico_dot, x: 208, y: 84, tint: "#52D17B", when: "category == hub" }
  - { type: text, text: "Market Square", x: 220, y: 83, color: "#F4F6FA", bold: true, when: "category == hub" }
  - { type: text, text: "PLAYER SHOPS & AUCTIONS", x: 220, y: 98, color: "#7A839E", micro: true, when: "category == hub" }
  - { type: hitbox, x: 198, y: 74, width: 164, height: 44, action: "command:warp market;close", when: "category == hub" }

  - { type: sprite, sprite: warp_card, x: 18, y: 126, when: "category == hub" }
  - { type: sprite, sprite: ico_dot, x: 28, y: 136, tint: "#A77BFF", when: "category == hub" }
  - { type: text, text: "Class Altar", x: 40, y: 135, color: "#F4F6FA", bold: true, when: "category == hub" }
  - { type: text, text: "OPEN WELCOME MENU", x: 40, y: 150, color: "#7A839E", micro: true, when: "category == hub" }
  - { type: hitbox, x: 18, y: 126, width: 164, height: 44, action: "open_menu:welcome", when: "category == hub" }

  # Tab 2: Resource worlds
  - { type: sprite, sprite: warp_card, x: 18, y: 74, when: "category == worlds" }
  - { type: sprite, sprite: ico_dot, x: 28, y: 84, tint: "#E8A855", when: "category == worlds" }
  - { type: text, text: "Mining Realm", x: 40, y: 83, color: "#F4F6FA", bold: true, when: "category == worlds" }
  - { type: text, text: "RESETS MONTHLY · NO GRIEF", x: 40, y: 98, color: "#7A839E", micro: true, when: "category == worlds" }
  - { type: hitbox, x: 18, y: 74, width: 164, height: 44, action: "command:warp mining;close", when: "category == worlds" }

  - { type: sprite, sprite: warp_card, x: 198, y: 74, when: "category == worlds" }
  - { type: sprite, sprite: ico_dot, x: 208, y: 84, tint: "#E06C75", when: "category == worlds" }
  - { type: text, text: "Nether Wastes", x: 220, y: 83, color: "#F4F6FA", bold: true, when: "category == worlds" }
  - { type: text, text: "HIGH DANGER · FORTRESSES", x: 220, y: 98, color: "#7A839E", micro: true, when: "category == worlds" }
  - { type: hitbox, x: 198, y: 74, width: 164, height: 44, action: "command:warp nether;close", when: "category == worlds" }

  # Footer bar and status line
  - { type: text, text: "SERVER CAPACITY", x: 18, y: 182, color: "#7A839E", micro: true }
  - { type: bar, x: 102, y: 181, value: "{load_level}", tint: "#52D17B" }
  - { type: text, text: "{status}", x: 362, y: 182, align: right, color: "#7A839E", micro: true }
```
