# Custom assets and sprite atlas

DialogAPI converts PNG files from `plugins/DialogAPI/assets/` and plugin JARs into bitmap font glyphs inside its resource pack. You do not need to write font JSON, assign unicode codepoints, or pack sprite sheets manually.

## Dropping custom PNG files into `plugins/DialogAPI/assets/`

Place any `.png` file into `plugins/DialogAPI/assets/`, including subdirectories. During pack compilation, `SpriteAtlas.loadDirectoryAssets(Path)` walks the folder recursively in sorted order, skipping symbolic links:

1. **Sprite ID derivation.** DialogAPI strips `.png` from the relative path, replaces path separators with `_`, and lowercases the result.
   - `plugins/DialogAPI/assets/shop_banner.png` becomes `shop_banner`.
   - `plugins/DialogAPI/assets/icons/coin.png` becomes `icons_coin`.
2. **Duplicate ID handling.** If an ID is already registered, such as one of the built-in `ico_*` or `px_*` sprites, DialogAPI skips the directory file with the same ID.
3. **Bucket classification.** Images with `width <= 24` and `height <= 24` go into the packed icon buckets (`8x8`, `16x16`, or `24x24`). Larger images register as standalone sprites at `assets/dialogapi/textures/gui/<id>.png`.
4. **YAML usage.** Reference the sprite ID in any `plugins/DialogAPI/menus/*.yml` file:
   ```yaml
   elements:
     - { type: sprite, sprite: shop_banner, x: 10, y: 12 }
     - { type: sprite, sprite: icons_coin, x: 80, y: 16 }
   ```
   When `y` is static, `YamlMenu.contributeToAtlas` binds `shop_banner` to `y12.json` and `icons_coin` to `y16.json`.

## Registering sprites and sheets from a plugin JAR

Plugins register bundled PNG files and sprite sheets during `onEnable()` with `DialogEngine.registerAssets(namespace, consumer)` and `DialogEngine.AssetRegistrar`:

| Method | Purpose |
| --- | --- |
| `icon(id, BufferedImage)` | Register one icon (`1..24` by `1..24` px) into the 8, 16, or 24px bucket |
| `iconSheet(anchorClass, resourcePath, cellW, cellH, ids...)` | Slice a grid PNG from the JAR row by row (`cols = width / cellW`) into named icon IDs |
| `animatedStrip(idPrefix, anchorClass, resourcePath, frameW, frameH)` | Slice a strip PNG in the JAR into `<idPrefix>_0`, `<idPrefix>_1`, and so on in left-to-right, top-to-bottom cell order; frames up to 24 by 24 px register as icons and larger frames register as standalones |
| `standalone(id, BufferedImage, int... ys)` | Register an in-memory `BufferedImage` as a standalone texture and bind it to `ys` |
| `standalonePng(anchorClass, resourcePath, id, int... ys)` | Load a cached PNG from the JAR via `PackIO.loadResourcePng`, reusing raw bytes when `height >= 8`, and bind it to `ys` |
| `standaloneScaled(id, BufferedImage, int displayHeight, int... ys)` | Register an in-memory image as a HiDPI scaled standalone (display height `1..360`, `cellHeight = max(8, displayHeight)`) and bind it to `ys` |
| `standaloneScaled(id, BufferedImage, double scale, int... ys)` | Same, deriving `displayHeight = max(1, round(imageHeight * scale))` from a positive finite scale |
| `standalonePngScaled(anchorClass, resourcePath, id, int displayHeight, int... ys)` | Load a cached PNG from the JAR and register it as a scaled standalone |
| `standalonePngScaled(anchorClass, resourcePath, id, double scale, int... ys)` | Load a cached PNG from the JAR and register it as a scaled standalone using a scale factor |
| `nineSlice(id, BufferedImage src, int borderL, int borderT, int borderR, int borderB)` | Register a 9-slice definition from an in-memory source image, creating nine piece sprites `<id>__tl` through `<id>__br` |
| `nineSlice(id, anchorClass, resourcePath, int borderL, int borderT, int borderR, int borderB)` | Load a PNG from the JAR and register it as a 9-slice definition |
| `nineSliceBox(id, BufferedImage src, int w, int h, int l, int t, int r, int b, int... ys)` | Pre-bake `PackIO.nineSlice(src, w, h, l, t, r, b)` and register it as a standalone sprite bound to `ys` |
| `nineSliceBox(id, anchorClass, resourcePath, int w, int h, int l, int t, int r, int b, int... ys)` | Load a PNG from the JAR, pre-bake the packed 9-slice at `w x h`, and register it as a standalone sprite |
| `hitbox(id, width, height, int... ys)` | Register or reuse an alpha-1 clickable region sprite and bind it to `ys` |
| `bars(int... ys)` | Bind the built-in `bar_1..bar_10` sprites to `ys` |
| `iconYs(int... ys)` | Emit the packed icon sheets (`sprites_8/16/24.png`) at the given `ys` |
| `iconYRange(minY, maxY)` | Emit the packed icon sheets for every inclusive Y row from `minY` through `maxY`; rejects values outside `0..359` and `minY > maxY` |
| `rawFile(packPath, byte[])` | Write an arbitrary raw file into the resource pack ZIP |

`animatedStrip` returns the ordered frame IDs from `SpriteAtlas.registerAnimatedStrip` and throws when the frame size is not positive, the strip is smaller than one frame, or the ID prefix is blank. Use the returned IDs in a YAML element's `frames:` list to animate the sequence.

`iconYRange(minY, maxY)` registers every Y row between `minY` and `maxY` inclusive in the icon sheet providers. Use it when a Java renderer draws icon sprites at dynamic Y coordinates across a known band of the canvas instead of listing each row in `iconYs(...)`.

### Example from Oathbound

```java
public static void registerAssets(DialogEngine.AssetRegistrar reg) {
    reg.iconSheet(OathboundMenu.class, "/assets/crests.png", 24, 24,
        "crest_builder", "crest_miner", "crest_farmer", "crest_armorer", "crest_trapper", "crest_normal")
       .iconSheet(OathboundMenu.class, "/assets/perks.png", 16, 16,
        "perk_builder_active", "perk_miner_active", "perk_farmer_active", "perk_armorer_active", "perk_trapper_active", "perk_normal_active",
        "perk_builder_passive", "perk_miner_passive", "perk_farmer_passive", "perk_armorer_passive", "perk_trapper_passive", "perk_normal_passive",
        "perk_builder_smp", "perk_miner_smp", "perk_farmer_smp", "perk_armorer_smp", "perk_trapper_smp", "perk_normal_smp")
       .iconYs(9, 44, 45, 130, 198, 245, 292, 244, 260, 290)
       .standalonePng(OathboundMenu.class, "/assets/cards_row_idle.png", "cards_row_idle", 38)
       .standalonePng(OathboundMenu.class, "/assets/card_active.png", "card_active", 38)
       .standalonePng(OathboundMenu.class, "/assets/panel_left.png", "panel_left", 114)
       .standalonePng(OathboundMenu.class, "/assets/panel_right_overview.png", "panel_right_overview", 114)
       .standalonePng(OathboundMenu.class, "/assets/panel_right_compare.png", "panel_right_compare", 114);
}
```

`ResourcePackBuilder.build(...)` loads assets in this order:

1. DialogAPI built-in sprites: micro icons (`micro_icons.png`, 32 by 8 pixels, sliced into `ico_close`, `ico_check`, `ico_dot`, and `ico_diamond`), tile/smooth-bar sprites (`px_4`, `px_6`, `px_8` plus `SpriteAtlas.registerSmoothBarIcons()` strips), and map, radar, and UI icons (`ico_arrow_*`, `ico_pin`, `ico_player`, `ico_pulse_0..2`, `ico_compass_tick`, `ico_zoom_in`, `ico_zoom_out`, `ico_target`).
2. Drop-in files from `plugins/DialogAPI/assets/**/*.png`.
3. Registered plugin `AssetRegistrar` contributors in registration order.
4. Loaded `YamlMenu` contributors for inline `sprites:` entries and automatic Y bindings.

## How `SpriteAtlas` compiles fonts and sheets

### Icon buckets and standalone sprites

| Kind | Trigger | Pack texture path | Details |
| --- | --- | --- | --- |
| 8px icon bucket | `w <= 8 && h <= 8` | `assets/dialogapi/textures/font/sprites_8.png` | 16 columns per row, top-left aligned in 8 by 8 cells; `SHEET_PNG_CACHE` keys on sprite IDs, dimensions, CRC32, and a 64-bit FNV-1a pixel digest so edited drop-in PNGs invalidate on reload |
| 16px icon bucket | `w <= 16 && h <= 16` | `assets/dialogapi/textures/font/sprites_16.png` | 16 columns per row, top-left aligned in 16 by 16 cells, content-addressed in `SHEET_PNG_CACHE` |
| 24px icon bucket | `w <= 24 && h <= 24` | `assets/dialogapi/textures/font/sprites_24.png` | 16 columns per row, top-left aligned in 24 by 24 cells, content-addressed in `SHEET_PNG_CACHE` |
| Standalone sprite | Larger than 24px, inline YAML sprite, `bar_1..10`, or hitbox | `assets/dialogapi/textures/gui/<id>.png` | Single-glyph (or multi-slice for wide sources) bitmap provider with `cellHeight = Math.max(8, h)`; raw PNG bytes are reused without re-encoding when `h >= 8` and no padding/downsampling/slicing occurs |
| Scaled standalone | `registerStandaloneScaled(...)` / YAML `display-height:` or `scale:` | `assets/dialogapi/textures/gui/<id>.png` | HiDPI sprite rendered at `displayHeight` with `cellHeight = Math.max(8, displayHeight)` and a scaled bitmap advance; wide sources split into `ceil(max(sourceWidth, displayWidth) / 256)` slices |
| 9-slice piece | `registerNineSlice(...)` / inline `shape: nine_slice` with `register-slices: true` | Packed icon sheet if piece `<= 24x24`, else `gui/<id>__<piece>.png` | Nine pieces named `<id>__tl`, `__t`, `__tr`, `__l`, `__c`, `__r`, `__bl`, `__b`, `__br` |

Packing all 8px, 16px, and 24px icons into three atlas sheets limits pack file count and font provider entries.

### Built-in tile, map, and pulse sprites

`ResourcePackBuilder` registers these built-in sprites in every pack. All are white and tintable unless noted.

| Sprite ID | Size | Purpose |
| --- | --- | --- |
| `px_1`, `px_2`, `px_4`, `px_6`, `px_8` | 1, 2, 4, 6, or 8 px square | Solid tintable pixels used by smooth bars, tile grids, dashed lines, and compact UI blocks |
| `px_<w>x<h>` | Width `{1,2,4,8,16}` x height `{1,2,4,6,8}`, excluding equal squares | Non-square solid tintable smooth-bar strips registered by `SpriteAtlas.registerSmoothBarIcons()` |
| `ico_arrow_n`, `ico_arrow_ne`, `ico_arrow_e`, `ico_arrow_se`, `ico_arrow_s`, `ico_arrow_sw`, `ico_arrow_w`, `ico_arrow_nw` | 8 by 8 px | Eight compass direction arrows for map and radar markers |
| `ico_pin` | 8 by 8 px | Waypoint pin marker |
| `ico_player` | 8 by 8 px | Player position marker |
| `ico_pulse_0`, `ico_pulse_1`, `ico_pulse_2` | 8 by 8 px | Three-frame radar or waypoint pulse sequence |
| `ico_compass_tick` | 8 by 8 px | Compass tick mark |
| `ico_zoom_in`, `ico_zoom_out` | 8 by 8 px | Map zoom controls |
| `ico_target` | 8 by 8 px | Target reticle for centered map coordinates |

### Sparse Y-row bitmap fonts

Minecraft places every sprite on line 0 of the dialog `Component` using a font keyed to its exact vertical coordinate `dialogapi:y<N>` where `0 <= N < 360`.

- DialogAPI writes `assets/dialogapi/font/y<N>.json` only for Y rows referenced by `iconYs` or `standaloneByY`. Unused rows produce no files.
- Each `y<N>.json` lists `DialogFonts.spaceProviderJson()` first, active icon bucket providers (`sprites_8.png`, `sprites_16.png`, `sprites_24.png`) if `N` is in `iconYs`, and any standalone sprites bound to row `N`.
- Every bitmap provider in `y<N>.json` sets `"ascent": 7 - N`. Since icon cells (`8`, `16`, `24`) and standalone sprites (`Math.max(8, h)`) always have `height >= 8` and `N >= 0`, `ascent <= 7 < height` holds for every bitmap font provider in the pack.

### Pixel advance calculation

`SpriteAtlas.computeAdvance(BufferedImage)` matches Minecraft's bitmap glyph scanner. It scans from column `width - 1` downward for the first pixel with non-zero alpha (`(argb >>> 24) != 0`) and returns `x + 2`, or `1` for an empty image. `PixelCanvas` uses this advance to track its horizontal cursor.

If a sprite has transparent right-side margin, its advance ends at its rightmost non-transparent pixel plus 2. `PixelCanvas` emits `DialogFonts.space(dx)` between draws to keep neighboring elements aligned.

### HiDPI / scaled sprites

Scaled sprites let one source PNG render at a larger display height, matching Mojang's `BitmapProvider` scaling formula while keeping pack textures compact. Register them through `SpriteAtlas`:

- `registerStandaloneScaled(String id, PackIO.CachedPng c, int displayHeight, int... ys)`
- `registerStandaloneScaled(String id, BufferedImage img, byte[] rawPng, int displayHeight, int... ys)`
- `registerStandaloneScaled(String id, BufferedImage img, byte[] rawPng, double scale, int... ys)` — validates a positive finite `scale` and computes `displayHeight = max(1, round(img.getHeight() * scale))`

Rules enforced by the implementation:

1. `displayHeight` must be in `[1, 360]`; `cellHeight = Math.max(8, displayHeight)` so `INV-06` (`ascent <= height`) holds for every Y row. The emitted `Sprite` records logical `width = displayWidth`, `height = displayHeight`, and `cellHeight = cellH`.
2. If the source is taller than `MAX_GLYPH_CELL = 256` px, it is bilinearly downsampled to height `256` preserving aspect ratio before provider metadata is computed (source raw PNG reuse is disabled in that case).
3. `scale = cellHeight / srcHeight`, and `displayWidth = max(1, round(srcWidth * scale))` must be `<= 992` (`MAX_GLYPH_CELL` for source is 256; display width cap is the canvas width cap). The provider `height` is `cellHeight`, so the client scales the bitmap by `cellHeight / srcHeight`.
4. **Scaled advance (`SpriteAtlas.computeScaledAdvance(BufferedImage img, int cellHeight)`).** Scan from the right edge for the rightmost column with a non-zero alpha pixel to get `actualWidth = rightmost + 1`. If `actualWidth == 0`, the advance is `1`. Otherwise:
   $$\texttt{advance} = \max\!\left(1,\; \left\lfloor 0.5 + \texttt{actualWidth} \cdot \frac{\texttt{cellHeight}}{\texttt{img.height}} \right\rfloor + 1\right).$$
   This matches Mojang's `BitmapProvider` scaled glyph advance, including the `+1` pixel glyph spacing after the scaled rightmost opaque column; `PixelCanvas` relies on this exact value for horizontal cursor conservation.
5. **Wide scaled standalones.** When `srcWidth > 256` or `displayWidth > 256`, the image is split into `cols = max(ceil(srcWidth / 256), ceil(displayWidth / 256))` column slices with `cellW = ceil(srcWidth / cols)` and bottom/right padded to `cols * cellW`. Each slice uses a consecutive PUA codepoint and contributes its own `computeScaledAdvance(...)`. Between slices, the glyph string emits `DialogFonts.space(target - pos)` where `target = round((c + 1) * cellW * (cellHeight / srcHeight))` (clamped into the binary SpaceFont range `[-2047, +2047]`), and a final space jump reaches the total `advance`. Each PUA codepoint is bound in the same `y<N>.json` provider with `"height": cellHeight`.
6. Inline YAML sprites accept `display-height:` or `scale:` and route through `registerStandaloneScaled(...)`; `AssetRegistrar.standaloneScaled(...)` and `standalonePngScaled(...)` expose the same behavior for plugin assets.

### 9-slice panels

9-slice panels scale a small source image to arbitrary target sizes without stretching corners:

- **Compositing (`PackIO.nineSlice`).** `nineSlice(BufferedImage src, int targetW, int targetH, int borderL, int borderT, int borderR, int borderB)` validates non-null `src` (`>= 1x1`), `targetW >= 1`, `targetH >= 1`, non-negative borders, and `borderL + borderR <= src.width`, `borderT + borderB <= src.height`. Corners copy 1:1 (shrinking to fit the target when `targetW`/`targetH` is smaller than the borders), edges repeat/tile modulo their source middle dimension, and the center tiles modulo the source middle. The returned image is exactly `targetW x targetH` ARGB.
- **Atlas slices (`SpriteAtlas.registerNineSlice`).** `registerNineSlice(String id, BufferedImage src, int borderL, int borderT, int borderR, int borderB)` validates the sprite ID, rejects duplicate nine-slice IDs, validates borders (`>= 0`, sums within source), slices the source into 9 pieces, and registers piece sprites named `<id>__tl`, `<id>__t`, `<id>__tr`, `<id>__l`, `<id>__c`, `<id>__r`, `<id>__bl`, `<id>__b`, `<id>__br`. Pieces at most `24x24` px register into the packed icon buckets (`<= 24px`, 8/16/24 cells); larger pieces register as standalones. The `SpriteAtlas.NineSlice` record stores `(id, borderL, borderT, borderR, borderB, tl, t, tr, l, c, r, bl, b, br)` and is retrieved with `getNineSlice(id)` (throws for unknown IDs) or `getNineSliceOrNull(id)`. Zero-width or zero-height edge/center pieces (for example when a border consumes the full axis) are represented by `null` pieces.
- **Runtime tiling (`PixelCanvas.drawNineSlice`).** `drawNineSlice(id, x, y, width, height, tintRgb)` uses the registered `NineSlice`: it tiles the center over `(width - borderL - borderR) x (height - borderT - borderB)` with edge clamping on the final tile, tiles top/bottom edges horizontally and left/right edges vertically, and draws each corner once. Rows outside the canvas are skipped, and the pieces are ordinary sprite draws tracked by `PixelCanvas` (cursor conservation still applies because every piece has its own computed advance and the canvas moves the cursor with SpaceFont jumps).
- **Registrar helpers.** `AssetRegistrar.nineSlice(id, src, l, t, r, b)` and `nineSlice(id, anchorClass, path, l, t, r, b)` register live slices for `type: nine_slice` / `PixelCanvas.drawNineSlice`. `nineSliceBox(id, src, w, h, l, t, r, b, ys...)` (and the JAR PNG overload) pre-bakes a fixed-size 9-slice through `PackIO.nineSlice` and registers it as a standalone sprite, useful when the target size is known at pack build time.

```java
engine.registerAssets("myshop", reg -> reg
    .nineSlice("panel_slice", MyShopPlugin.class, "/assets/panel.png", 4, 4, 4, 4)
    .nineSliceBox("card_156x42", MyShopPlugin.class, "/assets/panel.png", 156, 42, 4, 4, 4, 4, 20)
    .standalonePngScaled(MyShopPlugin.class, "/assets/logo.png", "logo_2x", 64, 12)
);
// JSON-free YAML usage: type: nine_slice with sprite: panel_slice
```

Inline `sprites:` entries with `shape: nine_slice` generate a 16x16 `rounded_box` base (or use an existing `source:` sprite ID), bake the `width x height` base through `PackIO.nineSlice`, and register live slices by default unless both `width` and `height` are explicitly specified (override with `register-slices:`).

### Built-in smooth bar pixel strips

`SpriteAtlas.registerSmoothBarIcons()` (called by `ResourcePackBuilder` and by YAML smooth-bar contribution) registers tintable white icon strips:

- `px_1`, `px_2`, `px_4`, `px_6`, `px_8` (square solid pixels)
- `px_<w>x<h>` for every width in `{1, 2, 4, 8, 16}` and height in `{1, 2, 4, 6, 8}` except equal squares (`w == h`), e.g. `px_16x8`, `px_8x2`, `px_1x6`

All are `<= 24x24` and therefore pack into the standard icon buckets (`8`, `16`, or `24` cell). `PixelCanvas.drawSmoothBar(x, y, width, height, progress, fillRgb, bgRgb)` greedily decomposes fill and background rectangles into strip sizes choosing the largest fitting height from `{8, 6, 4, 2, 1}` and width from `{16, 8, 4, 2, 1}` (up to 16x8 px per strip), tinting each strip and skipping rows outside the canvas. This allows any width/height progress bar without pre-baking a sprite per size. When `fillW == 0` and `bgRgb < 0`, the method checks that `px_1` is bound at `y` so an empty transparent bar still reports unbound rows.

## Alpha-1 hitboxes

Clickable regions (`type: hitbox` in YAML or `AssetRegistrar.hitbox(...)` in Java) use solid rectangles filled with ARGB `0x01FFFFFF` (alpha 1 out of 255, white RGB).

Minecraft's bitmap font loader trims transparent (`alpha == 0`) columns when measuring glyph widths. An all-zero image would collapse to 1 pixel and fail to capture clicks across the button. Alpha 1 stays invisible on screen while reporting the full `width + 1` advance and `Math.max(8, height)` clickable rectangle.

`SpriteAtlas` caches encoded hitbox PNGs by `(width, height)` in `HITBOX_CACHE` (`ConcurrentHashMap<Long, CachedPng>`).

## Engine limits and constraints

| Limit | Exact value | Source or reason |
| --- | --- | --- |
| Canvas width | `1` to `992` px | Enforced by `PixelCanvas` constructor to stay within Paper's 1024px `plain_message` width (`Math.min(1024, width + 32)`) |
| Canvas height | `1` to `360` px | `SpriteAtlas.MAX_CANVAS_HEIGHT = 360`, covering `y0.json` through `y359.json` |
| SpaceFont lookup table | `-1024` to `+1024` px | Precomputed `SPACE_TABLE` in `DialogFonts` |
| SpaceFont hard limit | `-2047` to `+2047` px | 11-bit binary decomposition (`U+E000..U+E00A` positive, `U+E020..U+E02A` negative) |
| Sprite codepoints | `U+E100` to `U+F8FF` | BMP Private Use Area (`nextCodepoint` starts at `0xE100`, up to 6,144 unique sprites per atlas) |
| Minimum bitmap height | `8` px | Standalone sprites, scaled sprites (`cellHeight = max(8, displayHeight)`), 9-slice pieces, and hitboxes with `h < 8` pad downward to 8px so `ascent <= height` holds |
| Standalone source downsample | `MAX_GLYPH_CELL = 256` px | Scaled standalone sources taller than `256` px downsample to height `256` preserving aspect ratio before slicing |
| Scaled display height | `1` to `360` px | `registerStandaloneScaled` / YAML `display-height`/`scale`; also capped by `MAX_CANVAS_HEIGHT` |
| Scaled display width | `992` px | Scaled standalone `displayWidth` must not exceed `992`; wide sources split into `256`-px column slices |
| Nine-slice source borders | `0 <= border <= source edge` | Non-negative, `borderL + borderR <= src.width` and `borderT + borderB <= src.height`; inline generated bases are `16x16` when no `source:` is used |
| Text line grid | `9` px (`t0..t8`, `m0..m8`) | `DialogFonts.LINE_HEIGHT = 9`; any Y splits into line `y / 9` and font shift `y % 9` |
| ZIP entry compression | `ZipEntry.STORED` for PNGs | `PackIO.toZip()` stores `.png` entries uncompressed because PNGs are already zlib-deflated, and deflates JSON and GLSL entries |

## Reload workflow

After adding, replacing, or editing PNG files in `plugins/DialogAPI/assets/` or menus in `plugins/DialogAPI/menus/`:

1. Run `/dialogapi reload` with `dialogapi.admin` permission. DialogAPI reloads `plugins/DialogAPI/config.yml`, re-scans `menus/*.yml` and `assets/**/*.png`, writes `plugins/DialogAPI/pack/<sha1>.zip` and `dialogapi-pack.zip` (pruning stale `<40-hex>.zip` archives in `plugins/DialogAPI/pack/`), clears the dialog caches, re-runs registered prewarmers if `cache.prewarm` is `true`, and notifies the active `PackHost`.
   - In Nexo mode, DialogAPI calls `PackGenerator.regeneratePack()` so Nexo rebuilds and uploads the merged pack.
   - In embedded HTTP mode, `HttpPackHost` hot-swaps its in-memory pack snapshot.
2. Players run `/dialogapi pack` or reconnect to download the new pack hash. Because content-addressed URLs include the 40-character SHA-1 (`/{sha1}.zip`), clients never serve stale cached textures.
