# Custom assets and sprite atlas

DialogAPI converts PNG files from `plugins/DialogAPI/assets/` and plugin JARs into bitmap font glyphs inside its resource pack. You do not need to write font JSON, assign unicode codepoints, or pack sprite sheets manually.

## Dropping custom PNG files into `plugins/DialogAPI/assets/`

Place any `.png` file into `plugins/DialogAPI/assets/`, including subdirectories. During pack compilation, `SpriteAtlas.loadDirectoryAssets(Path)` walks the folder recursively in sorted order:

1. **Sprite ID derivation.** DialogAPI strips `.png` from the relative path, replaces path separators with `_`, and lowercases the result.
   * `plugins/DialogAPI/assets/shop_banner.png` becomes `shop_banner`.
   * `plugins/DialogAPI/assets/icons/coin.png` becomes `icons_coin`.
2. **Duplicate ID handling.** If an ID is already registered, such as one of the four built-in `ico_*` icons, DialogAPI skips the directory file with the same ID.
3. **Bucket classification.** Images with `width <= 24` and `height <= 24` go into the packed icon buckets (`8x8`, `16x16`, or `24x24`). Larger images register as standalone sprites at `assets/dialogapi/textures/gui/<id>.png`.
4.  **YAML usage.** Reference the sprite ID in any `plugins/DialogAPI/menus/*.yml` file:

    ```yaml
    elements:
      - { type: sprite, sprite: shop_banner, x: 10, y: 12 }
      - { type: sprite, sprite: icons_coin, x: 80, y: 16 }
    ```

    When `y` is static, `YamlMenu.contributeToAtlas` binds `shop_banner` to `y12.json` and `icons_coin` to `y16.json`.

## Registering sprites and sheets from a plugin JAR

Plugins register bundled PNG files and sprite sheets during `onEnable()` with `DialogEngine.registerAssets(namespace, consumer)` and `DialogEngine.AssetRegistrar`:

| Method                                                       | Purpose                                                                                                                |
| ------------------------------------------------------------ | ---------------------------------------------------------------------------------------------------------------------- |
| `icon(id, BufferedImage)`                                    | Register one icon (`1..24` by `1..24` px) into the 8, 16, or 24px bucket                                               |
| `iconSheet(anchorClass, resourcePath, cellW, cellH, ids...)` | Slice a grid PNG from the JAR row by row (`cols = width / cellW`) into named icon IDs                                  |
| `standalone(id, BufferedImage, int... ys)`                   | Register an in-memory `BufferedImage` as a standalone texture and bind it to `ys`                                      |
| `standalonePng(anchorClass, resourcePath, id, int... ys)`    | Load a cached PNG from the JAR via `PackIO.loadResourcePng`, reusing raw bytes when `height >= 8`, and bind it to `ys` |
| `hitbox(id, width, height, int... ys)`                       | Register or reuse an alpha-1 clickable region sprite and bind it to `ys`                                               |
| `bars(int... ys)`                                            | Bind the built-in `bar_1..bar_10` sprites to `ys`                                                                      |
| `iconYs(int... ys)`                                          | Emit the packed icon sheets (`sprites_8/16/24.png`) at the given `ys`                                                  |
| `rawFile(packPath, byte[])`                                  | Write an arbitrary raw file into the resource pack ZIP                                                                 |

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

1. DialogAPI built-in icons (`micro_icons.png`, 32 by 8 pixels, sliced into `ico_close`, `ico_check`, `ico_dot`, and `ico_diamond`).
2. Drop-in files from `plugins/DialogAPI/assets/**/*.png`.
3. Registered plugin `AssetRegistrar` contributors in registration order.
4. Loaded `YamlMenu` contributors for inline `sprites:` entries and automatic Y bindings.

## How `SpriteAtlas` compiles fonts and sheets

### Icon buckets and standalone sprites

| Kind              | Trigger                                                      | Pack texture path                               | Details                                                                                                                                                                                     |
| ----------------- | ------------------------------------------------------------ | ----------------------------------------------- | ------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- |
| 8px icon bucket   | `w <= 8 && h <= 8`                                           | `assets/dialogapi/textures/font/sprites_8.png`  | 16 columns per row, top-left aligned in 8 by 8 cells; `SHEET_PNG_CACHE` keys on sprite IDs, dimensions, CRC32, and a 64-bit FNV-1a pixel digest so edited drop-in PNGs invalidate on reload |
| 16px icon bucket  | `w <= 16 && h <= 16`                                         | `assets/dialogapi/textures/font/sprites_16.png` | 16 columns per row, top-left aligned in 16 by 16 cells, content-addressed in `SHEET_PNG_CACHE`                                                                                              |
| 24px icon bucket  | `w <= 24 && h <= 24`                                         | `assets/dialogapi/textures/font/sprites_24.png` | 16 columns per row, top-left aligned in 24 by 24 cells, content-addressed in `SHEET_PNG_CACHE`                                                                                              |
| Standalone sprite | Larger than 24px, inline YAML sprite, `bar_1..10`, or hitbox | `assets/dialogapi/textures/gui/<id>.png`        | Single-glyph bitmap provider with `cellHeight = Math.max(8, h)`; raw PNG bytes are reused without re-encoding when `h >= 8`                                                                 |

Packing all 8px, 16px, and 24px icons into three atlas sheets limits pack file count and font provider entries.

### Sparse Y-row bitmap fonts

Minecraft places every sprite on line 0 of the dialog `Component` using a font keyed to its exact vertical coordinate `dialogapi:y<N>` where `0 <= N < 360`.

* DialogAPI writes `assets/dialogapi/font/y<N>.json` only for Y rows referenced by `iconYs` or `standaloneByY`. Unused rows produce no files.
* Each `y<N>.json` lists `DialogFonts.spaceProviderJson()` first, active icon bucket providers (`sprites_8.png`, `sprites_16.png`, `sprites_24.png`) if `N` is in `iconYs`, and any standalone sprites bound to row `N`.
* Every bitmap provider in `y<N>.json` sets `"ascent": 7 - N`. Since icon cells (`8`, `16`, `24`) and standalone sprites (`Math.max(8, h)`) always have `height >= 8` and `N >= 0`, `ascent <= 7 < height` holds for every bitmap font provider in the pack.

### Pixel advance calculation

`SpriteAtlas.computeAdvance(BufferedImage)` matches Minecraft's bitmap glyph scanner. It scans from column `width - 1` downward for the first pixel with non-zero alpha (`(argb >>> 24) != 0`) and returns `x + 2`, or `1` for an empty image. `PixelCanvas` uses this advance to track its horizontal cursor.

If a sprite has transparent right-side margin, its advance ends at its rightmost non-transparent pixel plus 2. `PixelCanvas` emits `DialogFonts.space(dx)` between draws to keep neighboring elements aligned.

## Alpha-1 hitboxes

Clickable regions (`type: hitbox` in YAML or `AssetRegistrar.hitbox(...)` in Java) use solid rectangles filled with ARGB `0x01FFFFFF` (alpha 1 out of 255, white RGB).

Minecraft's bitmap font loader trims transparent (`alpha == 0`) columns when measuring glyph widths. An all-zero image would collapse to 1 pixel and fail to capture clicks across the button. Alpha 1 stays invisible on screen while reporting the full `width + 1` advance and `Math.max(8, height)` clickable rectangle.

`SpriteAtlas` caches encoded hitbox PNGs by `(width, height)` in `HITBOX_CACHE` (`ConcurrentHashMap<Long, CachedPng>`).

## Engine limits and constraints

| Limit                  | Exact value                 | Source or reason                                                                                                               |
| ---------------------- | --------------------------- | ------------------------------------------------------------------------------------------------------------------------------ |
| Canvas width           | `1` to `992` px             | Enforced by `PixelCanvas` constructor to stay within Paper's 1024px `plain_message` width (`Math.min(1024, width + 32)`)       |
| Canvas height          | `1` to `360` px             | `SpriteAtlas.MAX_CANVAS_HEIGHT = 360`, covering `y0.json` through `y359.json`                                                  |
| SpaceFont lookup table | `-1024` to `+1024` px       | Precomputed `SPACE_TABLE` in `DialogFonts`                                                                                     |
| SpaceFont hard limit   | `-2047` to `+2047` px       | 11-bit binary decomposition (`U+E000..U+E00A` positive, `U+E020..U+E02A` negative)                                             |
| Sprite codepoints      | `U+E100` to `U+F8FF`        | BMP Private Use Area (`nextCodepoint` starts at `0xE100`, up to 6,144 unique sprites per atlas)                                |
| Minimum bitmap height  | `8` px                      | Standalone sprites and hitboxes with `h < 8` pad downward to 8px so `ascent <= height` holds                                   |
| Text line grid         | `9` px (`t0..t8`, `m0..m8`) | `DialogFonts.LINE_HEIGHT = 9`; any Y splits into line `y / 9` and font shift `y % 9`                                           |
| ZIP entry compression  | `ZipEntry.STORED` for PNGs  | `PackIO.toZip()` stores `.png` entries uncompressed because PNGs are already zlib-deflated, and deflates JSON and GLSL entries |

## Reload workflow

After adding, replacing, or editing PNG files in `plugins/DialogAPI/assets/` or menus in `plugins/DialogAPI/menus/`:

1. Run `/dialogapi reload` with `dialogapi.admin` permission. DialogAPI reloads `plugins/DialogAPI/config.yml`, re-scans `menus/*.yml` and `assets/**/*.png`, writes `plugins/DialogAPI/pack/<sha1>.zip` and `dialogapi-pack.zip`, clears the dialog caches, re-runs registered prewarmers if `cache.prewarm` is `true`, and notifies the active `PackHost`.
   * In Nexo mode, DialogAPI calls `PackGenerator.regeneratePack()` so Nexo rebuilds and uploads the merged pack.
   * In embedded HTTP mode, `HttpPackHost` hot-swaps its in-memory pack snapshot.
2. Players run `/dialogapi pack` or reconnect to download the new pack hash. Because content-addressed URLs include the 40-character SHA-1 (`/{sha1}.zip`), clients never serve stale cached textures.
