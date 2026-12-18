# YAML menus reference

DialogAPI reads every `.yml` file placed directly in `plugins/DialogAPI/menus/` and compiles it once into a `YamlMenu` (`dev.kowa.dialogapi.menu.YamlMenu`). Coordinates, colors, conditions, inline sprites, and placeholder bindings are parsed at load and reload time.

Edit any file in `plugins/DialogAPI/menus/` and run `/dialogapi reload` to recompile the menu and rebuild the resource pack.

## File discovery and naming

- DialogAPI scans `plugins/DialogAPI/menus/*.yml` non-recursively in alphabetical order by filename.
- Each menu takes its ID from the top-level `id:` key in lowercase. If `id:` is omitted, DialogAPI uses the filename without `.yml` or `.yaml` in lowercase.
- If `plugins/DialogAPI/menus/` has no `.yml` files on startup, DialogAPI copies `welcome.yml` from `dialogapi/src/main/resources/menus/welcome.yml`.
- Optional custom theme palettes are loaded from `plugins/DialogAPI/themes/*.yml` (alphabetically), and reusable element partials from `plugins/DialogAPI/partials/*.yml`.
- Open any loaded menu with `/dialogapi open <id> [player]` or `DialogAPI.open(player, "<id>")`.

## Top-level schema

```yaml
id: my_menu              # Optional; defaults to filename without .yml in lowercase
width: 340               # Optional; default 680. Valid range: 1 to 992
height: 180              # Optional; default 340. Valid range: 1 to 360
theme: null              # Optional; menu default theme ID; omit to use the player's theme
theme-locked: false      # Optional; true ignores player theme overrides for this menu
responsive: false        # Optional; compile one elements: list into compact + wide plans
auto-height: false       # Optional; derive responsive breakpoint heights from content
compact-height: 232      # Optional; explicit responsive COMPACT height (<= 248 auto cap)
wide-height: 208         # Optional; explicit responsive WIDE height (<= 288)
hide-footer: true        # Optional; default true, requires pack.include-chrome-shaders: true
refresh-ticks: 0         # Optional; live refresh interval in ticks, minimum effective value 5
enter-ticks: 2           # Optional; one-shot opening-reveal cadence in ticks (2..20)
enter-duration: 0        # Optional; override auto-computed one-shot opening frame count
permission: null         # Optional; permission node required for /dialogapi open
command-openable: true   # Optional; alias public:, false hides the menu from /dialogapi open
command: null            # Optional; registers /<command> to open this menu
aliases: []              # Optional; extra labels for command:
command-description: ""  # Optional; help text shown for the registered command
dialog-type: notice      # Optional; notice, multi_action, confirmation, dialog_list, or server_links
title: ""                # Optional; dialog header title (default empty)
external-title: null     # Optional; title shown for this menu inside dialog_list entries

breakpoints:             # Optional; viewport-specific overrides
  compact:
    width: 348
    height: 224
  wide:
    width: 552
    height: 288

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

inputs:                  # Optional; native dialog input controls
  - { type: text, key: hero, label: "Hero name", initial: "{player}" }

items:                   # Optional; native item body descriptions
  - { material: diamond, amount: 1, description: "A native item body." }

submit:                  # Optional; native submit/action buttons (alias buttons:)
  - { label: "Submit", action: "close" }

templates:               # Optional; local reusable element lists for type: include
  header_bar:
    - { type: divider, color: "$divider" }

elements:                # Ordered list of elements/containers drawn back to front
  - type: sprite
    sprite: panel_bg
    x: 8
    y: 8
```

| Key | Type | Default | Constraints and notes |
| --- | --- | --- | --- |
| `id` | `string` | Filename stem | Lowercased on load |
| `width` | `int` | `680`, or the `compact:` breakpoint width | Must be between `1` and `992`, enforced by `PixelCanvas` |
| `height` | `int` | `340`, or the `compact:` breakpoint height | Must be between `1` and `360`, matching `SpriteAtlas.MAX_CANVAS_HEIGHT` |
| `theme` | `string` | None | Optional menu default theme ID. When omitted, the player's persisted theme (or `config.yml` `theme:`) applies. Player overrides win unless `theme-locked: true` |
| `theme-locked` | `boolean` | `false` | When `true`, ignores the player's personal theme override for this menu and uses `theme:` (or the default theme) instead |
| `responsive` | `boolean` | `false` | When `true` and `breakpoints:` is absent, compiles the single top-level `elements:` list twice at load time: `COMPACT` (`348px`) and `WIDE` (`552px`) using the auto-layout compiler. Existing explicit `breakpoints:` still take precedence |
| `auto-height` | `boolean` | `false` | In responsive mode (or a breakpoint whose layout uses containers without an explicit `height:`), derives height from the compiled content bottom with an 8 px margin, capped at `248` compact / `288` wide. Explicit `compact-height:` / `wide-height:` override this |
| `compact-height` | `int` | Auto | Explicit responsive `COMPACT` height (`1..360`). When omitted, height is derived from content (`contentBottom + 6`), capped at `264` |
| `wide-height` | `int` | Auto | Explicit responsive `WIDE` height (`1..360`). When omitted, height is derived from content (`contentBottom + 6`), capped at `288` |
| `templates` | `map` | `{}` | Local reusable element lists keyed by template name, expanded by `type: include` before layout compilation. Local templates take precedence over `partials/*.yml` |
| `hide-footer` | `boolean` | `true` | Hides Paper's mandatory dialog footer button when `pack.include-chrome-shaders` is `true`; when `false` or when chrome shaders are off, DialogAPI renders a 90px `"Close"` button |
| `refresh-ticks` | `int` | `0` | Live refresh interval in ticks. Positive values clamp to at least `5` through `DialogEngine.normalizeRefreshTicks`. When `0` or omitted, a menu with animated elements uses the smallest animated `frame-ticks` value, also clamped to at least `5` |
| `permission` | `string` | None | Permission node required to open the menu through `/dialogapi open`. Senders with `dialogapi.admin` bypass this check. Does not restrict programmatic opens from plugins or scripts |
| `command-openable` | `boolean` | `true` | Alias `public:`. When `false`, the menu is rejected by `/dialogapi open` and excluded from its tab completion unless the sender has `dialogapi.admin`. Java-registered menus default to `false` via `MenuOptions` |
| `command` | `string` | None | Optional player command name registered on load/reload and unregistered on reload/shutdown to open this menu. Leading `/` is stripped, names are lowercased, `dialogapi` and `dapi` are reserved, and the command enforces `permission:` and `command-openable:` through `canOpenViaCommand` |
| `aliases` | `list` or comma-separated `string` | `[]` | Optional extra command labels for `command:`; leading `/` is stripped, names are lowercased, and duplicates, reserved names, and labels already claimed by an earlier menu are skipped |
| `command-description` | `string` | Generated | Optional help description for the registered command; defaults to `Opens the <id> DialogAPI menu` |
| `breakpoints` | `map` | `{}` | Optional viewport-specific overrides keyed by `compact:` and `wide:` (defaults: `compact` `348x224`, `wide` `552x288`). Each section may set `width`, `height`, `hide-footer`, `elements`, `inputs`, `items`, and `submit`/`buttons`. The active viewport section wins; if missing, `compact:` is used as fallback, then the top-level layout |
| `state-defaults` | `map` | `{}` | Scalar key-value pairs copied into the player's session state before live placeholders, `{player}`, `{viewport}`, and any caller-supplied `initialState` |
| `sprites` | `list` | `[]` | Inline sprites registered into `SpriteAtlas`, including HiDPI scaled sprites (`display-height:`/`scale:`) and `shape: nine_slice` panels |
| `inputs` | `list` | `[]` | Native dialog input controls: `text`, `range`/`slider`/`number_range`, `boolean`/`toggle`, or `select`/`option`/`single_option` |
| `items` | `list` | `[]` | Native `ItemDialogBody` entries built from `material`, `amount`, item name/lore, description, and sizing options |
| `submit` | `list` | `[]` | Native footer submit/action buttons; alias `buttons:` is parsed after `submit:` |
| `dialog-type` | `string` | `notice` | Native Minecraft dialog type: `notice`, `multi_action`, `confirmation`, `dialog_list`, or `server_links`. See [Native dialog types](#native-dialog-types) for the type-specific keys `submit-columns:`, `yes:`/`no:`, `dialogs:`, `columns:`, `button-width:`, and `exit-label:` |
| `title` | `string` | `""` | Optional dialog header title |
| `external-title` | `string` | None | Optional title shown for this menu inside a `dialog_list:` child dialog. Child menus without one fall back to `title:` or a prettified menu ID |
| `submit-columns` | `int` | `0` (auto) | Optional column count for `multi_action` / multi-button footers when the dialog type itself does not specify columns; `0` lets the compiler choose `min(buttonCount, 4)` |
| `yes`, `no` | `map` | Required for `confirmation` | Confirmation buttons in the same shape as `submit:` entries (`label`, `action`, `width`, `tooltip`) |
| `dialogs` | `list` | `[]` | Menu IDs embedded as child dialogs for `dialog_list:`; resolved from loaded YAML and Java menus |
| `columns`, `button-width`, `exit-label` | `int` / `int` / `string` | `2`, `150`, none | Layout keys for `dialog_list:` and `server_links:`; `exit-label:` replaces the hidden/visible default exit button with a custom close button |
| `elements` | `list` | `[]` | Drawable and clickable entries: `sprite`, `text`, `bar`, `smooth_bar`, `nine_slice`, `repeat`, `hitbox`, `player_head`, `atlas_sprite`, layout containers (`column`, `row`, `grid`, `card`, `spacer`), themed primitives (`box`, `button`, `divider`), `include`, or any [declarative widget](#declarative-widgets) (`dropdown`, `toggle`, `stepper`, `segmented`, `checkbox`, `radio`, `tabs`, `accordion`, `pager`, `modal`, `toast`, `item_slot`, `item_grid`) |

## Live refresh

Set top-level `refresh-ticks` to a positive number to make a YAML menu live. DialogAPI clamps the interval to at least `5` ticks. When `refresh-ticks` is omitted or `0`, a menu with animated sprite or text elements uses the smallest animated `frame-ticks` value, also clamped to at least `5` ticks.

While a live menu is open, `DialogEngine` advances a frame tick on each refresh interval, writes the built-in live placeholders into session state, renders the menu, and compiles the frame. It sends a new dialog to the player only when the compiled component signature differs from the previous frame. Closing the dialog or quitting removes the live session. Java plugins can start a live menu with `DialogEngine.registerLiveMenu` and `DialogEngine.openLive`.

## Inline sprites

The `sprites:` list generates solid rectangles or chamfered panels directly in YAML without external PNG files. DialogAPI encodes each entry once at load time through `PackIO.encodePng` and registers it as a standalone sprite in `SpriteAtlas` unless an atlas sprite with the same `id` already exists.

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `id` | `string` | `""` | Unique sprite ID referenced by `type: sprite`, `type: nine_slice`, or `source:`; entries with an empty `id` are skipped |
| `shape` | `string` | `rounded_box` | `rounded_box` (1px clipped corners, 1px border, 1px top highlight), `solid_rect` (flat filled rectangle), or `nine_slice` (alias `nineslice`) for a scalable panel |
| `width` | `int` | `16` | Width in pixels (`1..992`). For `shape: nine_slice` this is the pre-baked base/first-bake width |
| `height` | `int` | `16` | Visible height in pixels (`1..360`); bottom-padded to `Math.max(8, height)` so `ascent <= height` holds. For `shape: nine_slice` this is the pre-baked base/first-bake height |
| `display-height` | `int` | None | Optional HiDPI display height in pixels (`1..360`). Registers the inline sprite as a scaled standalone with `cellHeight = Math.max(8, displayHeight)` and a scaled advance; overrides `scale:` when both are present |
| `scale` | `number` | None | Optional positive finite scale factor; `displayHeight = max(1, round(baseHeight * scale))` (must be `<= 360`). Mutually exclusive with `display-height` in precedence (`display-height` wins) |
| `fill` | `color` | `#11141C` | Interior fill color in `#RRGGBB`, `#AARRGGBB`, or `0xRRGGBB` format; 6-digit hex defaults to `0xFF` opaque alpha |
| `border` | `color` or `int` | `#1F2534` for boxes / `4` for nine-slice | For `rounded_box`: outer border color. For `nine_slice`: a numeric value sets the uniform slice border width (default `4`); a `#RRGGBB`/`0xRRGGBB` value is treated as a legacy border color and applied like `border-color` |
| `sheen` | `color` | `#161A26` | Top inner highlight strip at row `y == 1` for `rounded_box` and generated nine-slice bases |
| `slice-border` | `int` | `border` or `4` | `nine_slice` alias that sets the uniform border width |
| `border-left`, `border-top`, `border-right`, `border-bottom` | `int` | Uniform border | Per-side `nine_slice` border widths (`>= 0`), overriding the uniform border for that side |
| `border-color` | `color` | `#1F2534` | `nine_slice` border color for the generated 16x16 rounded-box base |
| `source` | `string` | None | Optional `nine_slice` source sprite ID already in `SpriteAtlas`; when absent or unresolved, DialogAPI uses the generated 16x16 `rounded_box` base. Without `source`, `border-left + border-right <= 16` and `border-top + border-bottom <= 16` are required |
| `register-slices` | `boolean` | `true` unless both `width` and `height` are explicitly set | For `shape: nine_slice`, registers the 9-slice slices under `id` in `SpriteAtlas` in addition to baking the `width x height` base sprite. Explicit `true` forces slice registration even when both dimensions are specified; explicit `false` suppresses it only when both `width` and `height` are present |

Define a neutral grayscale `rounded_box` such as `fill: "#B8B8B8"`, `border: "#F5F5F5"`, `sheen: "#DADADA"`, as in `welcome.yml`. You can then reuse that single sprite across buttons with different `tint:` values.

For `shape: nine_slice`, the generated base is `width x height` (default `16x16`) and is baked through `PackIO.nineSlice` as a standalone sprite under `id` (scaled when `display-height:`/`scale:` is set). With `register-slices: true`, DialogAPI also calls `SpriteAtlas.registerNineSlice` so `type: nine_slice` elements can stretch the same source to arbitrary sizes; pieced sprites are registered as icons when each slice is at most `24x24` and as standalones otherwise. Nine-slice bases default to `fill: "#11141C"`, `border-color: "#1F2534"`, `sheen: "#161A26"` when constructed from the template.

```yaml
sprites:
  - id: panel_slice
    shape: nine_slice
    source: panel_base      # optional existing sprite ID; falls back to generated base
    border: 4
    border-left: 4
    border-right: 4
    border-top: 4
    border-bottom: 4
    border-color: "#2B3246"
    fill: "#11141C"
    sheen: "#1A2030"
    register-slices: true
  - id: hi_res_logo
    shape: solid_rect
    width: 32
    height: 16
    display-height: 64   # equivalent to scale: 4
    fill: "#4CC9F0"
```

## Elements

DialogAPI evaluates elements in list order. `type: repeat` expands its nested `elements:` per item/slot into translated sub-canvases. Inside a compiled `PixelCanvas`, all `sprite`, `bar`, `smooth_bar`, `nine_slice`, and repeated sprite/bar draws emit first on line 0, followed by all `hitbox` regions on line 0, then `player_head` and `atlas_sprite` `ObjectComponent` draws on their `y / DialogFonts.LINE_HEIGHT` row with an 8 px advance, followed by `text` and wrapped text draws on their `y / 9` row with vertical font shift `y % 9`.

Every element accepts an optional `when:` condition (see [Conditional visibility](#conditional-visibility)).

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
| `max-width` | `int` | `0` | No | When greater than `0`, truncates single-line overflowing text via `DialogFonts.truncate` (or `DialogFonts.truncateMicro` when `micro: true`). When `wrap: true` and `max-width > 0`, acts as the wrap width instead |
| `wrap` | `boolean` | `false` | No | When `true` and `max-width > 0`, wraps text into multiple lines using `DialogFonts.wrap` (or `DialogFonts.wrapMicro` when `micro: true`). Wrapped text honors `align` per line |
| `line-height` | `int` | `10` (`7` when `micro: true`) | No | Vertical spacing in pixels between wrapped lines; must be `>= 1` |
| `max-lines` | `int` | `0` | No | Maximum number of wrapped lines drawn; must be `>= 0`, and `0` means no limit. Lines whose Y reaches the canvas `height` are skipped |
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
| `width` | `int` | None | Yes | Optional. When present on `type: bar`, switches the element to the smooth bar implementation (`parseSmoothBar(..., barAlias=true)`): defaults are width `80`, height `6`, total `10`, and tint/fill `#FFFFFF`; `value / total` drives the fill width. Omit `width:` to keep the classic 10-segment `bar_1..bar_10` bar |
| `when` | `string` | None | No | Conditional visibility expression |

The classic `type: bar` rendering is fully backwards-compatible: with no `width:` key it scales `value` onto 10 visual segments, draws `bar_1..bar_10`, binds those sprites at the static `y`, and treats a static `total` below `1` as a load error.

### Smooth bar elements

Draws a tintable, arbitrary-width and arbitrary-height progress bar using the built-in smooth strip icons (`px_1`, `px_2`, `px_4`, `px_6`, `px_8`, and `px_<w>x<h>`, which are 1 to 16 px wide and 1 to 8 px tall). `PixelCanvas.drawSmoothBar` greedily tiles fill and background rectangles with strip sprites and clamps the progress to `[0..1]`.

| Key | Type | Default | Dynamic `{...}` | Description |
| --- | --- | --- | --- | --- |
| `type` | `string` | Required | No | `"smooth_bar"` (or `type: bar` with `width:` set) |
| `x` | `int` | `0` | Yes | Left pixel coordinate |
| `y` | `int` | `0` | Yes | Top pixel coordinate; static `y` and `height` pre-bind the smooth strip icon rows |
| `width` | `int` | `80` | Yes | Bar width in pixels; static values must be `>= 1` |
| `height` | `int` | `6` | Yes | Bar height in pixels; static values must be `>= 1` |
| `value` | `int` | `0` | Yes | Progress numerator; progress is `value / total`, rounded to `round(width * clamp(progress, 0, 1))` fill pixels |
| `total` | `int` | `100` (`10` for the `type: bar` + `width:` alias) | Yes | Progress denominator; clamps to at least `1` at render time, and static values below `1` are rejected at load |
| `fill` | `color` | `#52D17B` | Yes | Filled bar color. For the `type: bar` + `width:` alias, `tint` is preferred first and then `fill`, defaulting to `#FFFFFF` |
| `tint` | `color` | `#52D17B` | Yes | Alias fallback for `fill` on `smooth_bar`; primary color key on the `type: bar` + `width:` alias |
| `bg` / `background` | `color` | None | Yes | Optional unfilled background color (`bg` is preferred over `background`). Omit it, or set `none`/`transparent`, to leave the unfilled remainder transparent |
| `when` | `string` | None | No | Conditional visibility expression |

```yaml
- { type: smooth_bar, x: 24, y: 40, width: 164, height: 6, value: "{health}", total: 100, fill: "#52D17B", bg: "#1F2534" }
- { type: bar, x: 24, y: 52, width: 164, height: 4, value: "{progress}", total: 100, tint: "#4CC9F0", bg: "none" }
```

### Nine-slice elements

Draws a registered 9-slice panel stretched to an arbitrary `width x height` through `PixelCanvas.drawNineSlice`. Register the source with inline `shape: nine_slice` (with `register-slices: true`) or Java `AssetRegistrar.nineSlice(...)`.

| Key | Type | Default | Dynamic `{...}` | Description |
| --- | --- | --- | --- | --- |
| `type` | `string` | Required | No | `"nine_slice"` (alias `"nineslice"`) |
| `sprite` | `string` | `""` | Yes | Nine-slice ID registered in `SpriteAtlas`; aliases `nine-slice:`, `nine_slice:`, and fallback `id:` are also accepted |
| `x` | `int` | `0` | Yes | Left pixel coordinate |
| `y` | `int` | `0` | Yes | Top pixel coordinate |
| `width` | `int` | `16` | Yes | Target panel width in pixels; static values must be `>= 1` |
| `height` | `int` | `16` | Yes | Target panel height in pixels; static values must be `>= 1` |
| `tint` | `color` | `#FFFFFF` | Yes | Multiplicative RGB color tint across all nine pieces |
| `when` | `string` | None | No | Conditional visibility expression |

When a static `y:` and `height:` are known, `YamlMenu.contributeToAtlas` binds the icon rows and each nine-slice piece row (`__tl`, `__t`, `__tr`, `__l`, `__c`, `__r`, `__bl`, `__b`, `__br`) for that range. Dynamic `y:` or `height:` registers `iconYs`/`iconYRange` for the span and binds statically named nine-slice pieces across it.

```yaml
- { type: nine_slice, sprite: panel_slice, x: 8, y: 8, width: 324, height: 164, tint: "#FFFFFF" }
```

### Repeat elements

`type: repeat` is a layout template: it evaluates its nested `elements:` once per item or count and translates each copy onto a grid using `PixelCanvas.SubCanvas`. Nested elements resolve `{as}`, `{index-as}`, and `<as>.<field>` (for map items) against a child state map copied from the parent render state.

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `type` | `string` | Required | Must be `"repeat"` |
| `items` | `list` or `string` | None | Optional data source. A YAML list is joined with commas; a scalar supports `{state}` resolution. At render, a state value that is a `Collection` or `Object[]` is iterated directly; other non-null values are split on commas with trimmed non-empty entries. When omitted or empty, `count:` drives the repetition |
| `count` | `int` | `0` | Fixed iteration count used when `items` is absent or empty; supports placeholders. At most `128` slots render (`MAX_REPEAT_ITEMS`) |
| `as` | `string` | `item` | Child state key bound to the current item (also exposes `as.field` keys for map items). Blank values fall back to `item` |
| `index-as` | `string` | `index` | Child state key bound to the zero-based absolute item index (`offset + slot`). Blank values fall back to `index` |
| `columns` | `int` | `1` | Number of grid columns; must be `>= 1` |
| `dx` | `int` | `0` | Horizontal offset added per column: `shiftX = offset-x + col * dx` |
| `dy` | `int` | `0` | Vertical offset added per row: `shiftY = offset-y + row * dy` |
| `offset-x` | `int` | `0` | Fixed horizontal translation applied to every rendered copy |
| `offset-y` | `int` | `0` | Fixed vertical translation applied to every rendered copy |
| `offset` | `int` | `0` | Dynamic starting item index for pagination (`max(0, offset)`); supports placeholders |
| `limit` | `int` | `128` | Maximum slots rendered per page; dynamic value clamped to `[0..128]`; `0` renders nothing |
| `when` | `string` | None | Conditional visibility expression evaluated before repeating |
| `elements` | `list` | `[]` | Nested element definitions rendered per slot; repeat nesting is limited to depth `4` (`MAX_REPEAT_DEPTH`) |

Each copy receives a child state map containing all parent keys plus `{as}` and `{index-as}`; map items also add `{as}.<key>` entries. The slot index uses `slot = 0..visible-1`, the bound state index is `index = offset + slot`, and grid coordinates are `col = slot % columns`, `row = slot / columns`.

```yaml
- type: repeat
  items: "{warp_list}"
  as: warp
  index-as: idx
  columns: 2
  dx: 164
  dy: 48
  offset: "{page_offset}"
  limit: 8
  offset-y: 64
  when: "warp_list != \"\" && page >= 0"
  elements:
    - { type: nine_slice, sprite: card_slice, x: 0, y: 0, width: 156, height: 42 }
    - { type: text, text: "{idx}. {warp.name}", x: 8, y: 6, color: "#F4F6FA", bold: true }
    - { type: hitbox, x: 0, y: 0, width: 156, height: 42, action: "push_menu:warp_detail;set_state:selected={warp.name}" }
```

**Atlas auto-binding and dynamic `y` notes.** During pack compilation, `contributeRepeat` predicts the rendered rows from static `limit`/`count` values (default `limit: 128`), `columns`, `offset-y`, and `dy`, and contributes nested elements at each predicted row shift. When `limit` or `count` is dynamic, it walks rows from `offset-y` while `dy > 0` up to the canvas height (or contributes once when `dy <= 0`). Child elements with dynamic `y` still register icon rows for their shifted positions, but standalone sprites larger than 24 px drawn at runtime-computed Y rows cannot be pre-bound from YAML alone: keep those rows static, branch with `when:`, or bind rows from Java with `AssetRegistrar.standalone(...)`, `iconYs(...)`, or `iconYRange(minY, maxY)`.

### Hitbox elements

Registers an invisible clickable rectangle backed by an alpha-1 (`0x01FFFFFF`) bitmap glyph. By default the glyph binds `ClickEvent.custom(dialogapi:ui_click, {action:"..."})`; `open_url:`, `copy:`, and `suggest:` actions instead bind native client `ClickEvent`s. Hitboxes can also carry a text tooltip or an item hover.

| Key | Type | Default | Dynamic `{...}` | Description |
| --- | --- | --- | :---: | --- |
| `type` | `string` | Required | No | Must be `"hitbox"` |
| `x` | `int` | `0` | Yes | Left pixel coordinate |
| `y` | `int` | `0` | Yes | Top pixel coordinate |
| `width` | `int` | `0` | No | Hitbox width in pixels; when `width > 0` and `height > 0`, DialogAPI creates or reuses an alpha-1 hitbox sprite |
| `height` | `int` | `0` | No | Hitbox height in pixels, bottom-padded to `Math.max(8, height)` in the font sheet |
| `sprite` | `string` | `hit_<w>x<h>` | Yes | Optional explicit sprite ID; defaults to `hit_<width>x<height>` when `width > 0` and `height > 0` |
| `action` | `string` | `noop` | Yes | Custom DialogAPI action string, or a native client action prefixed with `open_url:`, `copy:`, or `suggest:` |
| `tooltip` | `string` | None | Yes | Optional text tooltip emitted as a `HoverEvent.showText`; supports `{placeholders}` and multi-line `\n` content |
| `when` | `string` | None | No | Conditional visibility expression |

#### Tooltips

When `tooltip:` is present, DialogAPI builds a `HoverEvent.showText` component from the resolved string. Placeholders are resolved at render time, and `\n` line breaks (for example inside a YAML double-quoted string) become `Component.newline()` separators.

```yaml
- { type: hitbox, x: 20, y: 20, width: 120, height: 20, action: "open_url:https://docs.papermc.io/", tooltip: "OPEN PAPER DOCS" }
- { type: hitbox, x: 20, y: 44, width: 120, height: 20, action: "copy:/dialogapi open shop", tooltip: "COPY COMMAND\nTO CLIPBOARD" }
- { type: hitbox, x: 20, y: 68, width: 120, height: 20, action: "suggest:/dialogapi open shop", tooltip: "SUGGEST: {player}" }
```

#### Native client actions

Action prefixes are matched case-insensitively at render time and execute on the client through native Adventure `ClickEvent`s instead of dispatching a `dialogapi:ui_click` server action:

- `open_url:<url>` — emits `ClickEvent.openUrl(url)`. URLs are validated with strict `http://` or `https://` scheme checks: `javascript:`, `file:`, `data:`, control characters, embedded whitespace, malformed URIs, and missing hosts are rejected. Static `open_url:` values are validated when the YAML menu loads; dynamic values are validated when the hitbox is rendered.
- `copy:<text>` — emits `ClickEvent.copyToClipboard(text)`.
- `suggest:<command>` — emits `ClickEvent.suggestCommand(command)`.

Because these are handled client-side, they are not entered into the server-side `allowedActions()` whitelist and do not fire `DialogClickEvent`. Any other action string is a custom `dialogapi:ui_click` action and is registered in `allowedActions()`.

When two hitboxes overlap, both `PixelCanvas.hitTest(px, py)` and the Minecraft client match the hitbox declared later in the YAML file.

### Player head elements

Draws a live player head through Adventure `ObjectComponent` (`ObjectContents.playerHead()`) on line `y / DialogFonts.LINE_HEIGHT` with an `8` px advance. No DialogAPI bitmap glyph or resource-pack entry is required.

| Key | Type | Default | Dynamic `{...}` | Description |
| --- | --- | --- | :---: | --- |
| `type` | `string` | Required | No | Must be `"player_head"` |
| `player` | `string` | `{player}` | Yes | Player name used when `uuid` is blank or not a valid UUID |
| `uuid` | `string` | `""` | Yes | Optional UUID string; a valid UUID takes precedence over `player` |
| `hat` | `boolean` | `true` | Yes | Whether the outer hat layer is shown |
| `x` | `int` | `0` | Yes | Left pixel coordinate |
| `y` | `int` | `0` | Yes | Top pixel coordinate; selects the dialog line `y / 9` |
| `when` | `string` | None | No | Conditional visibility expression |

```yaml
- { type: player_head, x: 16, y: 16, hat: true }
- { type: player_head, uuid: "069a79f4-44e9-4726-a5be-fca90e38aaf5", x: 40, y: 16, hat: false }
- { type: player_head, player: "Notch", x: 64, y: 16, when: "show_badge" }
```

### Atlas sprite elements

Draws a native client atlas sprite through Adventure `ObjectComponent` (`ObjectContents.sprite(...)`) on line `y / DialogFonts.LINE_HEIGHT` with an `8` px advance. No DialogAPI bitmap glyph or resource-pack entry is required.

| Key | Type | Default | Dynamic `{...}` | Description |
| --- | --- | --- | :---: | --- |
| `type` | `string` | Required | No | Must be `"atlas_sprite"` |
| `atlas` | `string` | `""` | Yes | Optional namespaced atlas `Key` such as `minecraft:blocks`; when blank, the default atlas is used |
| `sprite` | `string` | Required | Yes | Namespaced sprite `Key` such as `minecraft:block/diamond_block` or `item/diamond`; static blank values are rejected at load |
| `x` | `int` | `0` | Yes | Left pixel coordinate |
| `y` | `int` | `0` | Yes | Top pixel coordinate; selects the dialog line `y / 9` |
| `when` | `string` | None | No | Conditional visibility expression |

```yaml
- { type: atlas_sprite, sprite: "item/diamond", x: 16, y: 16 }
- { type: atlas_sprite, atlas: "minecraft:blocks", sprite: "block/diamond_block", x: 40, y: 16, when: "premium" }
```

## Layout containers and responsive auto-layout

Layout containers are flattened into exact pixel-coordinate elements at menu load time, so rendering performs no layout math. A top-level container without `width:` fills from its `x` through the canvas edge; `padding` accepts an int, `[all]`, `[vertical, horizontal]`, `[top, horizontal, bottom]`, or `[top, right, bottom, left]`.

| Container | Keys | Behavior |
| --- | --- | --- |
| `column` (aliases `vstack`, `stack`) | `x`, `y`, `width`, `padding`, `gap` (default `6`), `when` | Stacks children vertically, each defaulting to the inner width |
| `row` (alias `hstack`) | `x`, `y`, `width`, `height`, `padding`, `gap` (default `6`), `align: top\|center`, `when` | Places children horizontally. Fixed `width:` children keep their size; remaining children flex-share the leftover width (optional numeric `flex:` weights) |
| `grid` | `x`, `y`, `width`, `padding`, `columns`, `columns-compact`, `columns-wide`, `gap`, `gap-x`, `gap-y`, `row-height`, `when` | Equal-width cells; `columns-compact` / `columns-wide` select column count by viewport (`columns` is fallback) |
| `card` | `x`, `y`, `width`, optional `height`, `padding` (default `8`), `gap`, `surface` (`$surface`), `border` (`$border`), `sheen` (`$sheen`), optional `title`, `subtitle`, `badge`, `action`, `tooltip`, `when` | Emits a themed `box`, optional header text, and stacked children. `title`/`subtitle`/`badge` render in a generated header row; `action`/`tooltip` apply to the card box hitbox |
| `spacer` | `width`, `height` (default `6`) | Empty gap inside a column/card; in a row, `width` (default `6`) reserves horizontal space |

With `responsive: true`, one `elements:` list produces both `compact` (348 px) and `wide` (552 px) plans. Use `compact-height:` / `wide-height:`, omit heights to auto-size from content, or set `auto-height: true` on breakpoint layouts. Grids switch columns via `columns-compact:` / `columns-wide:`, and `when: "viewport == compact"` can show or hide viewport-specific elements. No hand-duplicated `compact:` / `wide:` blocks are required.

```yaml
id: layout_demo
responsive: true
compact-height: 220
wide-height: 144
hide-footer: true

templates:
  header_bar:
    - type: row
      gap: 4
      align: center
      children:
        - { type: button, label: "< BACK", action: "back", width: 54, height: 18, micro: true }
        - { type: text, text: "{{title|DEMO}}", flex: 1, color: "$text", bold: true }
        - { type: button, label: "[X]", action: "close", width: 26, height: 18, micro: true }

elements:
  - type: column
    x: 0
    y: 4
    padding: [0, 4]
    gap: 0
    children:
      - type: card
        padding: [8, 10]
        gap: 5
        title: "AUTO-LAYOUT"
        badge: "v2.2"
        children:
          - { type: include, template: header_bar, params: { title: "LAYOUT LAB" } }
          - { type: divider, color: "$divider" }
          - type: grid
            columns-compact: 1
            columns-wide: 3
            gap: 5
            children:
              - { type: card, padding: 5, title: "COLUMNS", subtitle: "AUTO FLOW", badge: "3 COLS" }
              - { type: card, padding: 5, title: "FLEX ROWS", subtitle: "WEIGHTED", badge: "1FR" }
              - { type: card, padding: 5, title: "TEMPLATES" }
          - type: row
            gap: 5
            align: center
            children:
              - { type: button, label: "OPEN THEMES", action: "push_menu:demo_themes", variant: "primary", flex: 1, height: 18, micro: true }
              - { type: button, label: "CLOSE", action: "close", variant: "danger", flex: 1, height: 18, micro: true }
```

## Themed primitives

These primitives resolve `$token` / hex color specs live from the active theme and register their own deduplicated themed box/rule sprites.

### `box`

| Key | Default | Notes |
| --- | --- | --- |
| `x`, `y`, `width`, `height` | `0`, `0`, `100`, `20` | Position and size |
| `fill`, `border`, `sheen` | `$surface`, `$border`, `$sheen` | Any theme token, `#RRGGBB`, or `0xRRGGBB` |
| `action`, `tooltip`, `when` | None | Optional full-rect hitbox action/tooltip and visibility condition |

### `button`

| Key | Default | Notes |
| --- | --- | --- |
| `label` (alias `text`) | `""` | Dynamic text resolved with `{placeholders}` |
| `action` | `noop` | Click action chain (supports `{placeholders}`) |
| `variant` | `secondary` | `primary`, `secondary`, `gold`, `success`, or `danger`, derived from the active theme |
| `active` | None | Condition expression (`when:` syntax); promotes a `secondary` button to the active border style |
| `x`, `y`, `width`, `height` | `0`, `0`, `100`, `20` | Geometry |
| `icon`, `micro`, `tooltip`, `when` | None / `height <= 18` / None / None | Optional 8x8 themed icon sprite ID, micro-font label, tooltip, and visibility condition |

### `divider`

| Key | Default | Notes |
| --- | --- | --- |
| `x`, `y`, `width` | `0`, `0`, `320` | 1 px horizontal rule geometry |
| `color` | `$divider` | Theme token or hex color |
| `when` | None | Conditional visibility expression |

## Reusable templates and partials

Define local templates under top-level `templates:` (each an element list or a mapping containing `elements:`), or drop reusable `plugins/DialogAPI/partials/*.yml` files with an optional `id:` (defaults to the filename stem) and an `elements:` list. Expand either with `type: include`:

```yaml
- type: include
  template: stat_card      # aliases: partial, name
  params:                  # alias: with
    label: "COLUMNS"
    accent: "$primary"
  when: "viewport != compact"   # propagates to included children lacking their own when
  offset-x: 0
  offset-y: 0
```

- Placeholders `{{key}}` and `{{key|default}}` substitute inside strings, nested maps, and child element lists. A whole-string placeholder referencing a Number/Boolean parameter preserves its raw typed value.
- Local menu `templates:` take precedence over `partials/*.yml` names. Nested includes are supported up to depth `8`.
- Includes may appear at top level or inside layout `children:` / `elements:` lists; included elements participate in auto-layout exactly like inline elements (for example, three `stat_card` includes inside a `grid`).

```yaml
templates:
  stat_card:
    - type: card
      padding: 5
      gap: 3
      surface: "$surface_alt"
      title: "{{label|STAT}}"
      subtitle: "{{hint|AUTO-LAID OUT}}"
      badge: "{{value|0}}"
      children:
        - { type: box, height: 4, fill: "{{accent|$primary}}", border: "{{accent|$primary}}", sheen: "{{accent|$primary}}" }

elements:
  - type: grid
    columns-compact: 1
    columns-wide: 3
    gap: 5
    children:
      - { type: include, template: stat_card, params: { label: "COLUMNS", hint: "AUTO FLOW", value: "3 COLS", accent: "$primary" } }
      - { type: include, template: stat_card, params: { label: "FLEX ROWS", hint: "WEIGHTED", value: "1FR", accent: "$success" } }
      - { type: include, template: stat_card, params: { label: "TEMPLATES" } }
```

## Declarative widgets

Widgets are high-level, modular elements parsed once at menu load and rendered onto the same `PixelCanvas` pipeline as primitive elements. Every widget supports `when:` (the same condition AST) and `on-change:` (an action chain appended after its state mutation, for example `on-change: "sound:ui.button.click"`). They auto-register their deduplicated box sprites, hitboxes, and icon Y-rows during pack compilation—no manual inline sprites or hitboxes are required. Widgets read and write the session state key named by `key:`; pair them with `state-defaults:` for initial values.

### `dropdown`

Select control with a floating option panel. State key `<key>` holds the selected option ID; `__dd_<key>` tracks the open panel.

| Key | Default | Notes |
| --- | --- | --- |
| `key` | Required | Non-blank state key |
| `label` | None | Optional micro label rendered above the trigger; adds 8 px to the box offset |
| `x`, `y` | `0` | Top-left position |
| `width`, `height` | `140`, `28` with label / `20` without | Minimums `48` and `16` |
| `placeholder` | `Select...` | Shown when state does not match an option |
| `options` | Required | Non-empty list of strings or maps: `id` (required), `label`/`display` (default `id`), `color`, `icon` (sprite ID), `tooltip` |
| `direction` | `auto` | `auto`, `up`, or `down`; `auto` flips upward when the panel would overflow |
| `accent` | `#4CC9F0` | Border/highlight color |
| `tooltip` | None | Trigger tooltip (not shown while open) |
| `on-change` | None | Action chain appended after selection |

Selecting an option emits `set_state:<key>=<id>;set_state:__dd_<key>=false` plus `on-change`; clicking the backdrop closes the panel. The panel renders in the overlay pass at priority `10` (above all base elements, below `modal`), occludes text and object draws underneath, and replaces earlier hitboxes with backdrop + option hitboxes.

```yaml
- type: dropdown
  key: role
  label: "ROLE"
  x: 16
  y: 48
  width: 160
  placeholder: "Select a role..."
  options:
    - { id: builder, label: "Builder", icon: ico_diamond, color: "#4CC9F0", tooltip: "Structures and defenses" }
    - { id: miner, label: "Miner" }
    - farmer
```

### `toggle`

ON/OFF pill switch bound to a boolean state key; toggles with `toggle_state:<key>`.

| Key | Default | Notes |
| --- | --- | --- |
| `key` | Required | State key |
| `label` | None | Optional micro label on the left |
| `x`, `y` | `0` | Top-left position |
| `width`, `height` | `128`, `18` | Minimums `32` and `14`; pill is `clamp(width, 32, 44)` wide |
| `on-label`, `off-label` | `ON`, `OFF` | Micro labels inside the pill |
| `on-color`, `off-color` | `#52D17B`, `#677290` | Active border/indicator and inactive dot colors |
| `tooltip`, `on-change` | None | Optional tooltip and appended action chain |

```yaml
- { type: toggle, key: notifications, label: "NOTIFICATIONS", x: 16, y: 40, width: 160, on-label: "ON", off-label: "OFF", on-change: "sound:ui.button.click" }
```

### `stepper`

Numeric `-` / value / `+` control that clamps to `[min, max]` in state.

| Key | Default | Notes |
| --- | --- | --- |
| `key` | Required | Numeric state key |
| `label` | None | Optional micro label; rendered inline when `width >= 110` |
| `x`, `y` | `0` | Top-left position |
| `width`, `height` | `120`, `20` | Minimum height `16` |
| `min`, `max` | `0`, `100` | `min <= max` or load fails |
| `step` | `1` | Must be `> 0` |
| `suffix` | `""` | Text appended to the displayed value (e.g. `%`) |
| `accent` | `#4CC9F0` | Value text color |
| `on-change` | None | Appended action chain |

Buttons emit `step_state:<key>:<step>:<min>:<max>` (left negates `step`) and disable to `noop` at bounds. All-integer bounds/step keep integer state.

```yaml
- { type: stepper, key: quantity, label: "QUANTITY", x: 16, y: 64, width: 160, min: 1, max: 64, step: 1, suffix: "x", on-change: "callback:update_total" }
```

### `segmented`

Horizontal pill bar for single-choice selection; each segment sets `<key>` to its option ID.

| Key | Default | Notes |
| --- | --- | --- |
| `key` | Required | State key |
| `x`, `y`, `width`, `height` | `0`, `0`, `180`, `20` | Minimum height `16` |
| `gap` | `3` | Pixels between segments |
| `options` | Required | Non-empty list of strings or maps: `id`, `label`/`display`, `color`, `tooltip` |
| `accent` | `#4CC9F0` | Active border color fallback |
| `on-change` | None | Appended action chain |

Clicking a segment emits `set_state:<key>=<optionId>` plus `on-change`.

```yaml
- type: segmented
  key: sort
  x: 16
  y: 92
  width: 220
  options:
    - { id: name, label: "NAME" }
    - { id: price, label: "PRICE", color: "#E8A855" }
    - { id: rarity, label: "RARITY" }
```

### `checkbox`

Accessible 12x12 checkbox with label that toggles a boolean state key.

| Key | Default | Notes |
| --- | --- | --- |
| `key` | Required | State key |
| `label` | None | Optional text label to the right |
| `x`, `y`, `width`, `height` | `0`, `0`, `140`, `16` | Minimum height `12`; whole row is clickable |
| `color` | `#4CC9F0` | Checked border and check icon color |
| `tooltip`, `on-change` | None | Optional tooltip and appended action chain |

```yaml
- { type: checkbox, key: accept_rules, label: "I accept the server rules", x: 16, y: 120, width: 220, tooltip: "Required to continue" }
```

### `radio`

Single radio option (`value:` + optional `label:`) or a radio group (`options:`). Selected option is stored in `<key>`.

| Key | Default | Notes |
| --- | --- | --- |
| `key` | Required | State key |
| `value` | Required without `options` | Single-option value; selected when state equals it (case-insensitive) |
| `label` | `value` for single mode | Single-option label |
| `options` | None | Non-empty radio group: strings or maps `id`, `label`/`display`, `color`, `tooltip` |
| `x`, `y`, `width` | `0`, `0`, `140` | Group width; columns divide it |
| `height` / `item-height` | `16` (min `12`) | Row height (`height` for single mode, `item-height` for groups) |
| `gap`, `columns` | `4`, `1` | Group-only spacing and grid columns |
| `color` | `#4CC9F0` | Accent color |
| `tooltip` | None | Single-option tooltip or group fallback tooltip |
| `on-change` | None | Appended action chain |

```yaml
- type: radio
  key: difficulty
  x: 16
  y: 144
  width: 200
  columns: 2
  gap: 4
  options:
    - { id: casual, label: "Casual" }
    - { id: normal, label: "Normal", color: "#52D17B" }
    - { id: hard, label: "Hard", color: "#E8A855" }
    - { id: brutal, label: "Brutal", color: "#E06C75" }
```

### `tabs`

Equal-width horizontal tab bar. Active tab ID is read from `<key>` (defaulting to the first tab) and clicking a tab sets it.

| Key | Default | Notes |
| --- | --- | --- |
| `key` | Required | State key |
| `x`, `y`, `width`, `height` | `0`, `0`, `320`, `20` | Minimum height `16` |
| `gap` | `4` | Pixels between tabs |
| `tabs` | Required | Non-empty list of strings or maps: `id` (required, unique), `label` (default `id`), `color`, `tooltip` |
| `accent` | `#4CC9F0` | Active tab border fallback |
| `on-change` | None | Appended action chain |

```yaml
- type: tabs
  key: tab
  x: 16
  y: 16
  width: 300
  tabs:
    - { id: home, label: "HOME" }
    - { id: shop, label: "SHOP", color: "#E8A855" }
    - { id: info, label: "INFO" }
```

### `accordion`

Collapsible section container. Header click toggles `<key>`; when truthy the recessed body renders nested `elements:`.

| Key | Default | Notes |
| --- | --- | --- |
| `key` | Required | Expansion state key |
| `title` | `Section` | Header title |
| `subtitle` | None | Optional micro subtitle on the right |
| `x`, `y`, `width` | `0`, `0`, `320` | Position and width |
| `header-height`, `body-height` | `20`, `56` | Minimums `16`; body panel height when expanded |
| `accent` | `#4CC9F0` | Expanded border and chevron color |
| `on-change` | None | Appended action chain |
| `elements` | `[]` | Nested element/widget list rendered inside the body at `(x, y + header-height)` |

The header hitbox emits `toggle_state:<key>` plus `on-change`. Animated children participate in live refresh planning.

```yaml
- type: accordion
  key: adv_open
  title: "ADVANCED OPTIONS"
  subtitle: "3 SETTINGS"
  x: 16
  y: 160
  width: 300
  header-height: 20
  body-height: 72
  elements:
    - { type: toggle, key: pvp, label: "PvP MODE", x: 8, y: 8, width: 140 }
    - { type: toggle, key: hints, label: "HINTS", x: 8, y: 30, width: 140 }
```

### `pager`

Compact `PREV` / `PAGE x / y` / `NEXT` page stepper bound to a 1-based state key.

| Key | Default | Notes |
| --- | --- | --- |
| `key` | Required | Page state key (stored 1-based, clamped to `1..total`) |
| `x`, `y`, `width`, `height` | `0`, `0`, `220`, `20` | Minimum height `16` |
| `total-pages` / `total` | `1` | Total pages; supports placeholders |
| `prev-label`, `next-label` | `PREV`, `NEXT` | Micro button labels rendered with `◀` / `▶` arrows |
| `accent` | `#4CC9F0` | Enabled button border color |
| `on-change` | None | Appended action chain |

Prev/next emit `step_state:<key>:-1:1:<total>` and `step_state:<key>:1:1:<total>`; buttons disable to `noop` on the first/last page. Useful with `type: repeat` pagination plus `toggle_state`/`set_state` actions on detail hitboxes.

```yaml
- { type: pager, key: page, total-pages: "{total_pages}", x: 16, y: 200, width: 220, prev-label: "PREV", next-label: "NEXT", on-change: "callback:load_page" }
```

### `modal`

Centered, blocking confirmation overlay with a title, wrapped message, Cancel/Confirm buttons, and a backdrop dismiss hitbox. It renders in the overlay pass at priority `20` (above `dropdown`), occludes text and object draws beneath it, clears earlier hitboxes, and emits backdrop + button hitboxes.

| Key | Default | Notes |
| --- | --- | --- |
| `title` | `CONFIRM ACTION` | Header title |
| `message` | `""` | Body text wrapped to the modal width |
| `tone` | `info` | `info`, `success` (`success`/`ok`/`green`), `warn` (`warn`/`warning`/`gold`), or `danger` (`danger`/`error`/`red`) |
| `width` | `0` (auto) | Auto width is `min(canvasWidth >= 480 ? 336 : 284, max(180, canvasWidth - 32))` |
| `height` | `112` | Clamped to `min(140, canvasHeight - 24)` and centered |
| `confirm-label`, `confirm-action` | `CONFIRM`, `close` | Confirm button label and click action |
| `cancel-label`, `cancel-action` | `CANCEL`, `close` | Cancel button label, click action, and backdrop click action |
| `when` | None | Visibility condition |

```yaml
- type: modal
  when: confirm_delete
  title: "DELETE SAVE?"
  message: "This permanently removes your island. This cannot be undone."
  tone: danger
  width: 300
  height: 120
  confirm-label: "DELETE"
  confirm-action: "callback:delete_island;set_state:confirm_delete=false"
  cancel-label: "KEEP"
  cancel-action: "set_state:confirm_delete=false"
```

### `toast`

Inline notification banner with a tone icon and optional dismiss button.

| Key | Default | Notes |
| --- | --- | --- |
| `x`, `y`, `width`, `height` | `0`, `0`, `320`, `20` | Minimum height `16` |
| `text` | `""` | Banner text (supports `{placeholders}`) |
| `tone` | `info` | `info` (info icon), `success`/`ok`/`green` (check icon), `warn`/`warning`/`danger`/`error`/`red` (warning icon); drives the palette |
| `dismiss-action` | None | When present, shows a close icon with a 16x16 hitbox firing this action (blank resolves to `noop`) |
| `when` | None | Visibility condition |

```yaml
- { type: toast, x: 16, y: 228, width: 300, text: "Saved successfully!", tone: success, dismiss-action: "clear_state:toast" }
```

### `item_slot`

RPG item slot/card with rarity-colored rounded border, badge, stack overlay, and a native `minecraft:item` hover tooltip (built from the configured material, amount, name, and lore). Squares (`width < 72`) center the item icon; wider cards show icon, name, rarity/lore subtitle, badge, and stack count.

| Key | Default | Notes |
| --- | --- | --- |
| `material` | Required | Bukkit `Material` parsed at load; unknown materials fail load |
| `x`, `y` | `0` | Top-left position |
| `width`, `height` | `36`, `36` | Minimums `24` |
| `amount` | `1` | Stack size (supports placeholders); shown as `xN` when `> 1` |
| `name` | Prettified material name | Display name and hover item name |
| `lore` | None | Single string or list of lines; first line doubles as card subtitle; sent as hover item lore |
| `rarity` | `common` | `common`, `uncommon`, `rare`, `epic`, or `legendary`; sets border/sheen color (`#8C96B2`, `#52D17B`, `#4CC9F0`, `#B77CFF`, `#E8A855`). Unknown values fail load |
| `badge` | None | Optional micro badge text in the top-right corner |
| `atlas`, `sprite` | Auto from material | Native atlas/sprite keys; default atlas is `minecraft:blocks` for blocks and `minecraft:items` for items, with sprite `minecraft:block/<key>` or `minecraft:item/<key>` |
| `action` | `noop` | Hitbox action fired on click (supports placeholders) |
| `when` | None | Visibility condition |

```yaml
- type: item_slot
  material: diamond_sword
  x: 16
  y: 48
  width: 160
  height: 36
  amount: 1
  name: "Vanguard Blade"
  lore:
    - "A finely balanced blade."
    - "Damage: 12"
  rarity: epic
  badge: "EQUIPPED"
  action: "select_item:diamond_sword"
```

### `item_grid`

Row-major grid of `item_slot` cards. Each slot is positioned at `(x + col * (slot-width + gap-x), y + row * (slot-height + gap-y))`; per-slot `width`/`height` default to `slot-width`/`slot-height`, and the grid `when:` is ANDed with each slot's own `when:`.

| Key | Default | Notes |
| --- | --- | --- |
| `x`, `y` | `0` | Grid origin |
| `columns` | `4` | Must be `>= 1` |
| `slot-width`, `slot-height` | `36`, `36` | Minimums `24` |
| `gap-x`, `gap-y` | `6`, `6` | Spacing between slots |
| `slots` | Required | Non-empty list of `item_slot` mappings (all `item_slot` keys except computed `x`/`y` are supported) |
| `when` | None | Grid-level visibility condition combined with each slot's `when:` |

```yaml
- type: item_grid
  x: 16
  y: 100
  columns: 4
  slot-width: 36
  slot-height: 36
  gap-x: 6
  gap-y: 6
  slots:
    - { material: diamond, amount: 12, rarity: rare, name: "Diamond", action: "pick:diamond" }
    - { material: emerald, amount: 3, rarity: uncommon, badge: "NEW", action: "pick:emerald" }
    - { material: netherite_ingot, amount: 1, rarity: legendary, action: "pick:ingot" }
    - { material: golden_apple, amount: 5, rarity: epic, action: "pick:golden_apple" }
```

## Dialog inputs

The top-level `inputs:` list declares native Paper dialog input controls emitted through `DialogInputSpec` and `PaperDialogPlatform`. Every input requires a `key` matching `^[A-Za-z0-9_]+$`; the key `"action"` is reserved and rejected, and duplicate keys across `inputs:` are rejected when the canvas renders. Inputs are added in list order, and `when:` conditions are evaluated with the render state.

| Key | Input types | Default | Constraints and notes |
| --- | --- | --- | --- |
| `type` | all | Required | `text`, `range` / `slider` / `number_range`, `boolean` / `toggle`, or `select` / `option` / `single_option` (case-insensitive) |
| `key` | all | Required | Input key; must match `^[A-Za-z0-9_]+$`, must not be `"action"`, and must be unique within the menu |
| `label` | all | `key` | Input label; supports `{placeholders}` and multiline text |
| `when` | all | None | Conditional visibility expression evaluated before adding the input |
| `width` | text, range, select | `200` | Control width in pixels; must be in `[1, 1024]` |
| `initial` | text, range, boolean | text `""`, range none, boolean `false` | Initial value; text supports `{placeholders}`, range must resolve within `[start, end]` when present, boolean parses `true` / `false` |
| `max-length` | text | `32` | Maximum character count; must be `>= 1` |
| `label-visible` | text, select | `true` | Whether the input label is shown |
| `multiline` | text | None | Boolean or map. `multiline: true` sets multiline height `64`; a map accepts `max-lines` (`>= 1`) and `height` (`[1, 512]`). When `multiline` is omitted, flat `multiline-max-lines` and `multiline-height` keys are also parsed |
| `min` / `start` | range | `min` defaults to `0` (`start` is an alias) | Finite lower bound; `start <= end` required |
| `max` / `end` | range | `max` defaults to `100` (`end` is an alias) | Finite upper bound |
| `step` | range | None | Optional finite slider step; must be `> 0` |
| `label-format` | range | `options.generic_value` | Minecraft translation key used for the slider value label |
| `on-true` / `on-false` | boolean | `"true"` / `"false"` | Text returned for the enabled and disabled toggle states |
| `options` | select | Required | Non-empty list of option maps or strings. Map keys: `id` (required, non-blank), `display` (fallback `label`, default `id`, supports `{placeholders}` and multiline), and `initial` (boolean, default `false`). A bare string sets both `id` and display text. At most one option may have `initial: true` |

### Text and multiline inputs

```yaml
inputs:
  - type: text
    key: hero
    label: "Hero name"
    width: 240
    initial: "{player}"
    max-length: 24
    label-visible: true
  - type: text
    key: notes
    label: "Notes"
    width: 260
    max-length: 200
    multiline:
      max-lines: 4
      height: 72
```

### Number range and slider inputs

```yaml
inputs:
  - type: range
    key: rating
    label: "Rating"
    width: 240
    min: 1
    max: 5
    step: 1
    initial: 5
    label-format: "options.generic_value"
  - type: slider
    key: volume
    label: "Volume"
    start: 0
    end: 100
    step: 5
    initial: 50
```

### Boolean toggle inputs

```yaml
inputs:
  - type: toggle
    key: public
    label: "Public"
    initial: true
    on-true: "YES"
    on-false: "NO"
```

### Single-option selector inputs

```yaml
inputs:
  - type: select
    key: role
    label: "Role"
    width: 240
    label-visible: true
    options:
      - { id: builder, display: "Builder", initial: true }
      - { id: miner, display: "Miner", initial: false }
      - farmer
```

## Item bodies

The top-level `items:` list declares native item bodies emitted through `ItemBodySpec` and `DialogBody.item(...)`. Each entry is built on render, so placeholders in `name`, `lore`, and `description` resolve from session state, and `when:` is evaluated per render.

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `material` | `string` | Required | Bukkit `Material` name parsed with `Material.matchMaterial`; unknown materials are rejected at load |
| `amount` | `int` | `1` | Item stack amount; must be `>= 1` |
| `name` | `string` | None | Optional item display name; supports `{placeholders}` and multiline text |
| `lore` | `string` list or scalar | None | Optional item lore lines; each line supports `{placeholders}` and multiline text |
| `description` | `string` | None | Optional item body description component; supports `{placeholders}` and multiline `\n` |
| `description-width` | `int` | `200` | Wrap width for the description; must be in `[1, 1024]` |
| `show-tooltip` | `boolean` | `true` | Passed to `ItemDialogBody.showTooltip` |
| `show-decorations` | `boolean` | `true` | Passed to `ItemDialogBody.showDecorations` |
| `width` | `int` | `16` | Item body icon width; must be in `[1, 256]` |
| `height` | `int` | `16` | Item body icon height; must be in `[1, 256]` |
| `when` | `string` | None | Conditional visibility expression evaluated before adding the item body |

```yaml
items:
  - material: diamond
    amount: 2
    name: "Reward: {player}"
    lore:
      - "Granted for completing the survey."
      - "Value: 250 coins"
    description: "A stack of diamonds.\nCollected from the vault."
    description-width: 200
    show-tooltip: true
    show-decorations: true
    width: 16
    height: 16
    when: "public"
```

## Submit buttons

The top-level `submit:` list and its alias `buttons:` declare native footer action buttons emitted through `DialogButtonSpec`. Both sections are parsed and combined in order: all `submit:` entries first, then all `buttons:` entries.

| Key | Type | Default | Description |
| --- | --- | --- | --- |
| `label` | `string` | `"Submit"` | Button label component; supports `{placeholders}` and multiline text |
| `width` | `int` | `150` | Button width in pixels; must be in `[1, 1024]` |
| `action` | `string` | `"submit"` | Action ID included in `allowedActions()` and dispatched through `dialogapi:ui_click` when clicked; supports `{placeholders}`. Static blank values are rejected at load |
| `tooltip` | `string` | None | Optional button tooltip component; supports `{placeholders}` and multiline `\n` |
| `when` | `string` | None | Conditional visibility expression evaluated before adding the button |

Footer behavior in `PaperDialogPlatform.compileCanvas`:

- With no rendered submit buttons, the dialog uses `DialogType.notice(exit)`: a hidden `width = 2` exit button when `hide-footer: true` (discarded by the orthographic footer shader), or a visible 90px `"Close"` exit button when `hide-footer: false`.
- With exactly one rendered submit button and `hide-footer: true`, the dialog uses `DialogType.notice(button)`.
- With multiple rendered submit buttons, or with `hide-footer: false`, the dialog uses `DialogType.multiAction(buttons)` with `columns = min(buttonCount, 4)`. When `hide-footer: true`, `exitAction` is `null`, so the compiler avoids the 2px hidden-footer exit button and its shader path; when `hide-footer: false`, `exitAction` is the visible 90px `"Close"` button.
- Every submit button `action` is added to `PixelCanvas.allowedActions()`, so declarative YAML click action chains from submit buttons pass the same whitelist check as hitbox actions.

```yaml
submit:
  - label: "Submit"
    width: 160
    action: "callback:form_submit"
    tooltip: "Save your response"
  - label: "Cancel"
    width: 120
    action: "close"
    when: "inline_form"
```

## Native dialog types

Top-level `dialog-type:` selects the native Minecraft protocol dialog layout compiled from the menu. It defaults to `notice`. `title:` sets the dialog header title (default empty), and `external-title:` sets the title shown when this menu appears as a child of a `dialog_list:` (falling back to `title:` or a prettified menu ID).

| `dialog-type` | Keys | Behavior |
| --- | --- | --- |
| `notice` | none | Standard single-button notice dialog. Uses the default footer behavior above: hidden/visible close button, or a single submit button in the notice slot |
| `multi_action` | `submit-columns:` | Multi-action footer built from `submit:`/`buttons:`. `submit-columns:` sets the column count when greater than `0` (otherwise automatic `min(buttonCount, 4)`); with no submit buttons it compiles as a `notice` dialog |
| `confirmation` | `yes:`, `no:` | Confirmation dialog with two required buttons. Each is a submit-button map (`label`, `action`, `width`, `tooltip`). Both action IDs are allowlisted for clicks |
| `dialog_list` | `dialogs:`, `columns:`, `button-width:`, `exit-label:` | List of child dialogs. `dialogs:` lists loaded YAML or Java menu IDs; each child is rendered and compiled with cycle protection and contributes its allowed actions to the parent. `columns:` defaults to `2` and clamps to `1..8`; `button-width:` defaults to `150` and clamps to `1..1024` |
| `server_links` | `columns:`, `button-width:`, `exit-label:` | Native server-links dialog showing the server's registered links. `columns:` defaults to `2` (clamped `1..8`); `button-width:` defaults to `150` (clamped `1..1024`) |

For `dialog_list` and `server_links`, `exit-label:` creates a custom close button (label text, width `90` unless set in Java). Without `exit-label:`, the dialog uses the standard hidden/visible exit button based on `hide-footer:`. A custom exit button always fires the `close` action.

```yaml
# confirm_delete.yml — confirmation dialog
id: confirm_delete
dialog-type: confirmation
title: "Delete Island"
external-title: "Confirm deletion"
yes: { label: "Delete", action: "callback:delete_island", width: 140, tooltip: "Permanently delete" }
no: { label: "Cancel", action: "close", width: 140 }
```

```yaml
# hub.yml — native hub list of child menus
id: hub
dialog-type: dialog_list
title: "Server Hub"
dialogs: [welcome, shop, settings]
columns: 2
button-width: 160
exit-label: "Close Hub"
```

```yaml
# multi.yml — multi-action footer with explicit columns
id: multi
dialog-type: multi_action
submit-columns: 3
submit:
  - { label: "Shop", action: "open_menu:shop" }
  - { label: "Profile", action: "open_menu:profile" }
  - { label: "Close", action: "close" }
```

```yaml
# links.yml — native server links
id: links
dialog-type: server_links
title: "Community Links"
columns: 2
button-width: 150
exit-label: "Back"
```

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

## Themes and `$token` colors

DialogAPI v2.2 resolves semantic theme tokens live from the active `ThemePalette`. Six built-in palettes ship by default:

| Theme ID | Look |
| --- | --- |
| `obsidian_cyan` | Deep navy surfaces with cyan accents (default) |
| `gilded_aether` | Warm umber and gold accents |
| `parchment_codex` | Light parchment with ink and rust accents |
| `nether_ember` | Charcoal surfaces with orange embers |
| `emerald_grove` | Deep forest surfaces with mint-green accents |
| `vanilla_slate` | Neutral stone with blue accents |

Theme tokens are valid in any `color`, `fill`, `border`, `sheen`, or `tint` field:

- Surfaces: `$bg`, `$surface`, `$surface_alt`, `$elevated`, `$recess`, `$sheen`
- Borders and rules: `$border`, `$border_strong`, `$border_active`, `$divider`
- Text: `$text`, `$text_secondary`, `$text_muted`, `$text_dim`, `$on_accent`
- Semantic accents: `$primary`, `$primary_soft`, `$success`, `$gold`, `$epic`, `$danger`

Theme selection and state:

- Players switch their persisted theme with `/dialogapi theme <id>`, list IDs with `/dialogapi theme list`, and clear their override with `/dialogapi theme reset`. Targeting another player requires `dialogapi.admin`.
- Click actions `set_theme:<id>` and `reset_theme` update the player theme, write `theme` into session state, and re-render the active menu. `set_theme` returns `RERENDER` so chained actions such as `set_theme:gilded_aether;sound:ui.button.click:0.6:1.2` still run.
- Top-level menu `theme:` sets a default palette, and `theme-locked: true` ignores player overrides for that menu.
- `{theme}` resolves to the active theme ID, and conditions such as `when: "theme == gilded_aether"` work anywhere conditions are supported.
- The default theme for players without a personal override comes from `theme:` in `plugins/DialogAPI/config.yml` (`obsidian_cyan` by default).

Custom themes live in `plugins/DialogAPI/themes/*.yml` and load alphabetically on startup/reload. A file may override a built-in ID or define a new one, optionally extending another theme and overriding any subset of tokens (top-level or under `tokens:`):

```yaml
# plugins/DialogAPI/themes/royal_amethyst.yml
id: royal_amethyst
display-name: Royal Amethyst
extends: obsidian_cyan
light: false
primary: "#B987F5"
primary-soft: "#D9B8FF"
border-active: "#B987F5"
surface: "#15121F"
surface-alt: "#1C182B"
```

## Dynamic placeholders and colors

Any column marked **Dynamic `{...}`: Yes** interpolates values from the active session's `Map<String, Object>`.

- `DialogEngine.open(...)` sets `{player}` to `player.getName()` unless `initialState` overrides it. Keys from `state-defaults:` load first.
- `{viewport}` is always present in session state and resolves to `compact` or `wide`, matching the player's persisted viewport choice (default `compact`). Menu layouts can branch on it with `when:` or use top-level `breakpoints:` overrides.
- `{theme}` is written into session state on open and updates on theme actions; it resolves to the active theme ID such as `obsidian_cyan` or `gilded_aether`. Theme token specs (`$surface`, `$primary`, and the rest of the `$token` set above) resolve live in `color`, `fill`, `border`, `sheen`, and `tint` fields.
- Live menus write the built-in live placeholders into session state on open and on every refresh tick.
- An exact single placeholder such as `"{key}"` reads `Number` or `Boolean` values directly in `YamlMenu.Val` without string conversion.
- An interpolated string such as `"Welcome, {player}!"`, `"{b0}/10"`, or `"select:{c0_id}"` replaces every `{key}` token through `YamlMenu.resolve(...)`. Missing keys resolve to `""`.
- `YamlMenu.parseColor` accepts `#RRGGBB`, `#AARRGGBB` for inline sprite colors, `0xRRGGBB`, bare 6-digit hex strings like `"4CC9F0"`, and Java `Integer` RGB values passed in a state map.
- During YAML click action dispatch, submitted dialog input values are exposed to action placeholder resolution as `{input.<key>}` alongside session state. They are not copied into `session.state()` unless an action explicitly writes them, such as `set_state`.
- Java plugins can register custom `PlaceholderProvider` keys (`{key}`) with `DialogEngine.registerPlaceholder` / `DialogAPI.registerPlaceholder`; providers resolve on open, on every live refresh tick, and on state-triggered active refreshes, and write non-null results into session state (caller-supplied `initialState` keys stay pinned).
- **Optional PlaceholderAPI.** DialogAPI declares `softdepend: [Nexo, PlaceholderAPI]` in `plugin.yml` and bridges to PlaceholderAPI through reflection with no compile-time dependency. When PlaceholderAPI is installed and enabled, `%placeholder%` tokens resolve in rendered text, sprite IDs, tooltips, input labels/initials/options, item name/lore/description, submit labels/tooltips, and built-in click action arguments (`sound`, `msg`/`message`, `actionbar`, `push_menu`/`push`). In `when:` expressions, `%papi%` acts as a resolved operand and string literals resolve PlaceholderAPI tokens too. Without PlaceholderAPI, `%placeholder%` text is left unchanged.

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
| `{viewport}` | Active player viewport: `compact` (default) or `wide` |
| `{theme}` | Active theme preset ID, such as `obsidian_cyan` |

## Conditional visibility

Every element, input, item body, submit button, and repeat supports a `when:` clause. `YamlMenu.Condition.parse` compiles the expression once into an immutable AST at menu load/reload time; evaluation is regex-free and allocation-light. The legacy constructor `new YamlMenu.Condition(key, eq, expected)` remains supported and maps to a single equality/inequality comparison.

### `when:` AST syntax

| Syntax | Meaning | Example |
| --- | --- | --- |
| `key` | Truthy test on state `key` | `when: "has_bound"` |
| `!expr` | Logical negation (highest operator precedence; chainable) | `when: "!banned"` |
| `a && b` | Logical AND (higher precedence than `||`) | `when: "has_bound && !cooldown"` |
| `a \|\| b` | Logical OR (lowest precedence) | `when: "vip || staff"` |
| `(expr)` | Grouping; empty `()` and unbalanced parentheses are rejected | `when: "(rank == vip || rank == staff) && level >= 10"` |
| `lhs == rhs` | Equality: boolean-aware if `lhs` is a `Boolean` (only `true`/`false` strings match), else numeric equality when both sides parse as finite doubles, else case-insensitive string equality | `when: "tab == overview"` |
| `lhs != rhs` | Negated equality | `when: "tab != home"` |
| `lhs < rhs`, `<=`, `>`, `>=` | Numeric comparison; both operands must resolve to finite numbers or the result is `false` | `when: "level >= 10"` |
| `{key}` | Explicit state operand; missing/null state resolves to `""` in comparisons | `when: "{rank} == vip"` |
| `'text'` / `"text"` | Quoted string literal with `\\`, `\'`, `\"` escapes | `when: "tab == 'home page'"` |
| `123` / `-4.5` | Numeric literal (finite decimal, optional sign) | `when: "balance >= 100.5"` |
| `%papi%` | PlaceholderAPI operand resolved at evaluation time via `PlaceholderApiBridge` (left unchanged if PlaceholderAPI is unavailable) | `when: "%player_health% > 10"` |
| `true` / `false` | Boolean literals | `when: "public == true"` |

Operand rules:

- On the left of a comparison, a bare identifier is a state key lookup (`rank`), except `true`/`false` which are literals. On the right, a bare identifier is a literal string (`vip`); use `{key}` or `%papi%` on the right to dereference state or PlaceholderAPI.
- Bare identifiers accept letters, digits, `_`, `.`, `-`, and `:` and must start with a letter or `_`. Use `{key}` for keys containing other characters.
- `{key}` is a state lookup and resolves missing/null values to `""`. A bare state identifier compared with a string treats an absent key as equal to `""`, so `foo != bar` is `true` and `foo == bar` is `false`.
- String literals also pass through `PlaceholderApiBridge.resolve(player, text)` when evaluated.
- Truthy evaluation: `null` is false; `Boolean` uses its value; `Number` is true when finite and non-zero; non-empty collections/maps are true; strings are trimmed and false when empty, `"false"` (case-insensitive), or `"0"`.
- Equality with a `Boolean` left operand only accepts `true`/`false` on the right (a right `Boolean`, string, or null); any other value makes `==` false. Numeric equality compares finite doubles; otherwise string equality is case-insensitive.

### Parsing bounds (DoS protection)

To keep menu load and evaluation bounded, `Condition.parse` enforces:

| Bound | Constant | Limit |
| --- | --- | --- |
| Expression length | `Condition.MAX_EXPR_LENGTH` | `512` characters (rejects longer input before tokenizing) |
| Token count | `Condition.MAX_TOKENS` | `128` tokens (rejects the 129th token) |
| AST nesting depth | `Condition.MAX_AST_DEPTH` | `16` levels (checked in recursive-descent parse for parentheses, `!`, and boolean operators) |

Malformed syntax (unexpected characters, `=` without `==`, single `&`/`|`, unterminated strings/`{`/`%`, trailing tokens, missing right operand, non-finite numbers) throws `IllegalArgumentException`, causing the menu file to fail loading with a warning rather than rendering with a bad condition. Blank/null `when:` parses to `null` and is always visible.

```yaml
- { type: text, text: "ELITE REWARD", x: 20, y: 20, when: "(rank == vip || staff) && level >= 10 && !banned" }
- { type: hitbox, x: 20, y: 40, width: 120, height: 20, action: "claim", when: "balance >= 100 && %player_health% > 5" }
```

## Click actions

When a player clicks a hitbox, Paper fires `PlayerCustomClickEvent` with identifier `dialogapi:ui_click` and payload `{action:"<resolved-action>"}`.

If a Java plugin registered a `ClickHandler` through `engine.registerMenu(id, renderer, clickHandler, ...)`, `"close"` closes the dialog and `"noop"` does nothing. All other action strings go verbatim to that `ClickHandler`.

For declarative YAML menus without a custom `ClickHandler`, `DialogEngine.handleClickAction` first verifies the incoming action against the active session's `canvas.allowedActions()` whitelist so modified clients cannot forge `command:` or `console:` payloads that were not rendered on screen. The whitelist contains `"close"`, every custom hitbox action ID, and every rendered `submit:`/`buttons:` action ID; native hitbox actions (`open_url:`, `copy:`, `suggest:`) run client-side and do not enter this server dispatch path. Non-close clicks are also rate-limited per player by `clicks.min-interval-ms` in `config.yml` (default `50` ms); an exact `close` action always bypasses the limiter. Action strings then split on `;` and run each segment left to right:

| Action syntax | Behavior |
| --- | --- |
| `close` | Closes the dialog, removes the session, and stops further chained actions; always allowed even inside the click rate-limit window |
| `back` | Pops the player's bounded navigation history stack (`DialogEngine.popMenu`), restoring the previous menu and its saved state/live settings; closes the dialog if history is empty; stops further chained actions |
| `noop` | Does nothing |
| `open_menu:<menuId>` | Resolves `{placeholders}` in `<menuId>`, opens another DialogAPI menu by ID (does not push history), and stops further chained actions; alias `open:<menuId>` |
| `push_menu:<menuId>` | Resolves `{state}`, `{input.<key>}`, and `%papi%` placeholders in `<menuId>`, pushes the current menu/state onto the bounded history stack (max `16` entries), opens the target menu, and stops further chained actions; alias `push:<menuId>` |
| `set_state:<key>=<value>` | Resolves `{placeholders}` in `<value>`, puts the value into session state, and re-renders the menu after the chain finishes |
| `toggle_state:<key>` | Toggles the boolean value of `<key>` in session state and re-renders the menu after the chain finishes |
| `step_state:<key>:<delta>:<min>:<max>` | Resolves `{placeholders}` in the whole argument, splits on `:`, adds `<delta>` to numeric state `<key>`, clamps to optional `[min, max]` (swapped if `min > max`; empty fields omit a bound), and re-renders. Integral delta/bounds/state store an `int` (or `long`); otherwise a `double`. Invalid arguments are ignored |
| `clear_state:<key>` | Resolves `{placeholders}` in `<key>`, removes that key from session state, and re-renders the menu after the chain finishes |
| `set_viewport:<compact\|wide>` | Resolves `{placeholders}` in the argument, persists the player's viewport, updates `{viewport}` in session state, and re-renders. Invalid values are ignored |
| `toggle_viewport` | Switches the player between `compact` and `wide`, persists the choice, updates `{viewport}`, and re-renders |
| `set_theme:<id>` | Resolves `{placeholders}` in `<id>`, validates it against the theme registry, persists the player's theme, updates `{theme}` in session state, and re-renders. Invalid IDs return `CONTINUE`. On a `theme-locked` menu the locked theme stays active |
| `reset_theme` | Clears the player's persisted theme override, restores the menu/default theme, updates `{theme}` in session state, and re-renders |
| `command:<cmd>` | Resolves `{placeholders}` and runs `player.performCommand(<cmd>)`; omit the leading `/`. Aliases `cmd:` and `player_cmd:` |
| `console:<cmd>` | Resolves `{placeholders}` and runs `<cmd>` from the server console; alias `console_cmd:` |
| `sound:<key>[:<volume>[:<pitch>]]` | Resolves `{placeholders}` and `%papi%`, then plays sound `<key>` at the player's location. Volume defaults to `1` and clamps to `[0..2]`; pitch defaults to `1` and clamps to `[0.5..2]`. A space-separated form `sound:<key> <volume> <pitch>` is also accepted. Trailing numeric colon segments are parsed from the right, so namespaced keys such as `minecraft:block.note_block.pling` work |
| `message:<text>` / `msg:<text>` | Resolves `{state}`, `{input.<key>}`, and `%papi%`, then sends chat text deserialized with Adventure MiniMessage (falls back to plain text if parsing fails) |
| `actionbar:<text>` | Resolves `{state}`, `{input.<key>}`, and `%papi%`, then sends an action-bar message deserialized with Adventure MiniMessage |
| `callback:<id>` | Calls the Java `ClickHandler` registered via `DialogAPI.registerCallback("<id>", handler)`, case-insensitive |

Java plugins can register custom action prefixes with `DialogEngine.registerActionType(prefix, handler)`; the built-in actions above use the same `ActionHandler` registry.

### Navigation and UX action examples

```yaml
# Push a detail screen and play a click
action: "push_menu:shop_detail;sound:ui.button.click:1:1.2"

# Return to the previous menu (restores its saved state and live refresh)
action: "back"

# Feedback with sound and MiniMessage chat/actionbar output
action: "set_state:claimed=true;sound:entity.experience_orb.pickup:0.8:1.2;message:<green>Reward claimed!</green>;actionbar:<yellow>Daily reward saved</yellow>"
```

### `{input.<key>}` placeholders in click actions

When a dialog contains inputs, DialogAPI extracts their submitted values from `DialogResponseView` and exposes them to action placeholder resolution as `input.<key>` entries alongside session state (`DialogEngine.resolveScope`). The built-in actions `set_state`, `msg`/`message`, `actionbar`, `command`/`cmd`/`player_cmd`, `console`/`console_cmd`, `sound`, `push_menu`/`push`, and `open_menu`/`open` resolve placeholders against this combined scope. `message`/`msg`, `actionbar`, `sound`, and `push_menu`/`push` additionally resolve PlaceholderAPI `%placeholder%` tokens via `PlaceholderApiBridge`.

- Resolution happens at click dispatch time; input values are not automatically copied into `session.state()`.
- `session.state()` changes only when an action such as `set_state` explicitly writes a key (or through the Java session state API).
- The `allowedActions()` whitelist check still runs before declarative action chains dispatch, so only actions rendered on the canvas or registered submit buttons are accepted.

```yaml
# Store a submitted input value in session state
action: "set_state:hero={input.hero}"

# Send a message using submitted inputs
action: "msg:Thanks {input.hero}! Rating: {input.rating}"

# Run a player command using submitted inputs
action: "command:give {player} diamond {input.amount}"

# Run a console command using submitted inputs
action: "console:say {input.hero} submitted the form"

# Play a sound while resolving placeholders in the action argument
action: "sound:entity.experience_orb.pickup 1 1"

# Open the submitted destination menu
action: "open_menu:{input.destination}"
```

### Chaining examples

```yaml
# Update state and call a Java callback
action: "set_state:tab=shop;callback:refresh_prices"

# Run a player command and close the menu
action: "command:warp spawn;close"

# Run a console command using {player} and update status text
action: "console:give {player} bread 4;set_state:status=CLAIMED RATIONS!"

# Persist submitted inputs and close the dialog
action: "set_state:hero={input.hero};set_state:rating={input.rating};msg:Saved {input.hero};close"
```

## Debug wireframe

Requires `dialogapi.admin`:

- `/dialogapi debug` toggles the wireframe overlay for the sender.
- `/dialogapi debug on [player]` / `/dialogapi debug off [player]` enables or disables it for the target (default sender).
- `/dialogapi debug <menu> [player]` enables wireframe for the target (default sender) and opens the given menu.

While enabled, every Hitbox and widget hit region is outlined in the compiled canvas with 1 px edges cycled from `#4CC9F0`, `#E8A855`, `#52D17B`, `#E879F9`, and `#E06C75`; regions at least `18x10` px also emit a micro label `x,y WxH` inside the top-left corner. Wireframe is drawn after the normal canvas content, included in the frame signature, and persists across refreshes and child dialogs until disabled. Toggling it immediately refreshes the player's active session.

## Built-in sprites

DialogAPI bundles micro icons, tile sprites, map and radar icons, and ten bar sprites in every resource pack. All icons are 8 by 8 px and tintable unless noted. See [Custom assets and sprite atlas](CUSTOM_ASSETS.md) for sizes and atlas behavior.

| Sprite ID | Size | Notes |
| --- | --- | --- |
| `ico_close` | 8 by 8 px | White close cross icon, tintable |
| `ico_check` | 8 by 8 px | Checkmark icon, tintable |
| `ico_dot` | 8 by 8 px | White bullet dot icon, tintable |
| `ico_diamond` | 8 by 8 px | White diamond emblem icon, tintable |
| `ico_chev_down`, `ico_chev_up`, `ico_chev_right`, `ico_chev_left` | 8 by 8 px | Directional chevrons used by dropdown, accordion, tabs, segmented controls, and pagers |
| `ico_info`, `ico_warn` | 8 by 8 px | Info and warning glyphs used by toast and modal widgets |
| `px_1`, `px_2`, `px_4`, `px_6`, `px_8` | 1, 2, 4, 6, or 8 px square | Solid tintable pixel/bar strips; `px_4`, `px_6`, `px_8` are also used by tile grids and dashed lines |
| `px_<w>x<h>` | Width in `{1,2,4,8,16}` by height in `{1,2,4,6,8}`, excluding equal squares | Non-square solid tintable strips used by `smooth_bar` and `PixelCanvas.drawSmoothBar` to compose arbitrary-width/height bars |
| `ico_arrow_n`, `ico_arrow_ne`, `ico_arrow_e`, `ico_arrow_se`, `ico_arrow_s`, `ico_arrow_sw`, `ico_arrow_w`, `ico_arrow_nw` | 8 by 8 px | Compass direction arrows |
| `ico_pin`, `ico_player`, `ico_pulse_0`, `ico_pulse_1`, `ico_pulse_2` | 8 by 8 px | Map pin, player marker, and three-frame pulse sprites |
| `ico_compass_tick`, `ico_zoom_in`, `ico_zoom_out`, `ico_target` | 8 by 8 px | Compass tick, zoom controls, and target reticle |
| `bar_1` through `bar_10` | 7 to 79 by 8 px | Bound when a menu uses `type: bar` |

## Static and dynamic atlas bindings

During pack compilation, `YamlMenu.contributeToAtlas(SpriteAtlas)` inspects every element so DialogAPI emits only the `y<N>.json` bitmap fonts your menus reference:

- A static `y` with a static `sprite`, such as `sprite: my_panel, y: 12`, binds `my_panel` to `y12.json`.
- A static `y` with a dynamic `sprite`, such as `sprite: "{sel_crest}", y: 45`, registers `y = 45` in `iconYs` so every icon-bucket sprite (`<= 24x24`) can render at `y = 45`.
- A dynamic `y` like `y: "{row_y}"`, or a dynamic standalone sprite larger than 24 pixels, cannot be predicted from YAML alone. Place the sprite at fixed Y rows using `when:` branches, or bind the required Y rows from Java with `AssetRegistrar.standalone(...)`, `iconYs(...)`, or `iconYRange(minY, maxY)`.
- A static `y` and `height` on `type: nine_slice` registers icon rows for the vertical span and binds each statically named nine-slice piece (`<id>__tl` through `<id>__br`) across the range. `type: smooth_bar` registers the smooth strip icons and pre-binds the strip rows covered by its static `y` and `height`.
- `type: repeat` contributes each nested element at its predicted row shifts based on static `limit`/`count`, `columns`, `offset-y`, and `dy`. When `limit`/`count` is dynamic, it walks rows up to the canvas height while `dy > 0` (or contributes once when `dy <= 0`). Runtime-computed standalone sprite rows still need explicit binding from Java via `AssetRegistrar.standalone(...)`, `iconYs(...)`, or `iconYRange(minY, maxY)`, or static `when:` branches.
- `player_head` and `atlas_sprite` elements emit Adventure `ObjectComponent`s and need no `y<N>.json` bitmap font binding or DialogAPI sprite glyph.

## Focused pure-YAML examples

`dialogapi/examples/` contains small, single-purpose YAML menus you can copy into `plugins/DialogAPI/menus/`:

| File | Focus |
| --- | --- |
| `showcase_hub.yml` | Responsive navigation hub with viewport controls |
| `demo_themes.yml` | Live theme swatches with `$token` colors, `set_theme`/`reset_theme`, and click-driven preview widgets |
| `demo_layout.yml` | Single-list `responsive: true` auto-layout with `templates:`, `type: include`, flex rows, dividers, and cards |
| `demo_visuals.yml` | Inline sprites, animations, smooth bars, 9-slice panels, and wrapped text |
| `demo_form.yml` | Native `inputs:`, `items:`, and `submit:` buttons |
| `demo_settings.yml` | Toggle and selector settings backed by session state |
| `demo_widgets.yml` | All declarative widgets (`dropdown`, `stepper`, `segmented`, `checkbox`, `radio`, `tabs`, `accordion`, `pager`, `toast`, `toggle`) |
| `demo_overlays.yml` | `dropdown` and `modal` overlay z-ordering with backdrop occlusion |
| `demo_loadout.yml` | `item_slot` and `item_grid` rarity cards with native item hover tooltips |
| `demo_native_hub.yml` | Native `dialog_list:` hub with `title:` and `external-title:` |
| `demo_confirm.yml` | Native `confirmation:` dialog with `yes:`/`no:` buttons |
| `demo_links.yml` | Native `server_links:` dialog with columns and custom exit label |
| `class_selector.yml` | Class chooser with compact/wide breakpoints |
| `class_skills.yml` | Skill tree layout |
| `wayfinder.yml` | Live map and radar layout |
| `wayfinder_warps.yml` | Warp destination chooser with declarative commands |

## Complete example: server warps menu

Save this file to `plugins/DialogAPI/menus/warps.yml`, run `/dialogapi reload`, and open it with `/dialogapi open warps`:

```yaml
id: warps
command: warps
aliases: [warp]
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

## Complete example: native Paper feedback form

Save this file to `plugins/DialogAPI/menus/feedback.yml`, register a matching `form_submit` callback in Java (or use `action: "close"` on the submit button), run `/dialogapi reload`, and open it with `/dialogapi open feedback`:

```yaml
id: feedback
width: 380
height: 240
hide-footer: true

state-defaults:
  inline_form: true

sprites:
  - id: feedback_bg
    shape: rounded_box
    width: 364
    height: 224
    fill: "#11141C"
    border: "#2B3246"
    sheen: "#1A2030"

inputs:
  - type: text
    key: hero
    label: "Hero name"
    width: 240
    initial: "{player}"
    max-length: 24
  - type: range
    key: rating
    label: "Rating"
    min: 1
    max: 5
    step: 1
    initial: 5
  - type: toggle
    key: public
    label: "Public"
    initial: true
    on-true: "YES"
    on-false: "NO"
  - type: select
    key: role
    label: "Role"
    width: 240
    options:
      - { id: builder, display: "Builder", initial: true }
      - { id: miner, display: "Miner", initial: false }
      - farmer

items:
  - material: diamond
    amount: 1
    name: "Reward"
    description: "Shown as a native item body."
    description-width: 200
    show-tooltip: true
    show-decorations: true
    width: 16
    height: 16

submit:
  - label: "Submit feedback"
    width: 160
    action: "callback:form_submit"
    tooltip: "Save your response"
  - label: "Cancel"
    width: 120
    action: "close"
    when: "inline_form"

elements:
  - { type: sprite, sprite: feedback_bg, x: 8, y: 8 }
  - { type: text, text: "FEEDBACK", x: 20, y: 16, color: "#F4F6FA", bold: true }
  - { type: player_head, x: 16, y: 32, hat: true }
  - { type: atlas_sprite, atlas: "minecraft:blocks", sprite: "block/diamond_block", x: 40, y: 32 }
  - { type: hitbox, x: 16, y: 64, width: 140, height: 20, action: "open_url:https://docs.papermc.io/", tooltip: "OPEN PAPER DOCS" }
  - { type: hitbox, x: 168, y: 64, width: 140, height: 20, action: "copy:/dialogapi open feedback", tooltip: "COPY COMMAND\nTO CLIPBOARD" }
  - { type: hitbox, x: 16, y: 192, width: 348, height: 20, action: "suggest:/dialogapi open feedback", tooltip: "SUGGEST COMMAND IN CHAT" }
```
