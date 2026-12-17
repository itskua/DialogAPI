# Multi-version shaders

DialogAPI ships one universal Java 21 JAR per plugin that targets Paper 1.21.11 through 26.4 on Java 21 or newer. The repository builds with Gradle 9.9.4, shared conventions in `build-logic/`, and `gradle/libs.versions.toml`; every class compiles with the JDK 21 toolchain at class file major version `65`.

`./gradlew testAll testPaper26All verifyAbi stageDist --no-daemon` runs the Paper 1.21.11 suite on JDK 21, runs the Paper `26.3.build.277-stable` suite on JDK 25 using the exact compiled universal Java 21 JAR, verifies bytecode major version `65` and external ABI resolution against Paper 26.3 / Adventure 5.2.0, and stages the four universal JARs into `dist/`.

The universal pack emits one resource pack layout across formats `75` through `104`, including ViaVersion servers where 1.21.11 and 26.4 clients connect at the same time.

## Overlay registry seam

`ShaderOverlayRegistry` (`dev.kowa.dialogapi.pack`) holds ordered `ShaderOverlaySpec` entries (directory, minimum format, maximum format, and classpath resource prefix). Fresh registries start with the built-in `oath_v75` (`75..96`, `shaders/v75/`) and `oath_v97` (`97..104`, `shaders/v97/`) specs. `ResourcePackBuilder.build(..., ShaderOverlayRegistry)` and `NexoPackHost` read the registry to write overlay metadata, shader files, and merged Nexo overlays; the 4-argument `build(...)` overload uses `ShaderOverlayRegistry.defaults()`. `ShaderOverlaySpec` validates overlay directories (rejecting separators, `..`, leading dots, and null bytes) and resource prefixes (rejecting separators, `..`, null bytes, and a leading `/`).

## `pack.mcmeta` format and dual overlays

Minecraft 26.3 (pack format `97`) changed GLSL shader syntax to `#include`, required `GL_ARB_separate_shader_objects`, required explicit `layout(location = N)` bindings, and reordered the `DynamicTransforms` UBO. Shipping either dialect at the root `assets/minecraft/shaders/` path would break the other client range.

`ResourcePackBuilder` writes zero shaders at the pack root and places each dialect in a disjoint overlay declared in `pack.mcmeta`:

```json
{
  "pack": {
    "min_format": 75,
    "max_format": 104,
    "description": "DialogAPI Universal UI Pack (1.21.11-26.4)"
  },
  "overlays": {
    "entries": [
      { "min_format": 75, "max_format": 96, "directory": "oath_v75" },
      { "min_format": 97, "max_format": 104, "directory": "oath_v97" }
    ]
  }
}
```

### Format constants

| Constant in `ResourcePackBuilder` | Value | Minecraft versions | Overlay directory |
| --- | ---: | --- | --- |
| `MIN_PACK_FORMAT` | `75` | `1.21.11` | `oath_v75` |
| `MAX_V75_FORMAT` | `96` | through `26.2` | `oath_v75` |
| `MIN_V97_FORMAT` | `97` | `26.3` | `oath_v97` |
| `MAX_PACK_FORMAT` | `104` | through `26.4` | `oath_v97` |

- `pack.mcmeta` emits only `min_format` and `max_format` because Mojang's 1.21.9+ `PackFormat` codec rejects deprecated `supported_formats` and overlay `formats` keys whenever `min_format > 64`.
- Every client loads one overlay for its pack format. Formats `75` through `96` load `oath_v75`, and formats `97` through `104` load `oath_v97`.
- When both `pack.disable-menu-blur` and `pack.include-chrome-shaders` are `false`, `pack.mcmeta` omits the `overlays` block.

## GLSL differences between `oath_v75` and `oath_v97`

Each overlay contains up to four shader files under `assets/minecraft/shaders/`:

- `post/box_blur.fsh`, emitted when `pack.disable-menu-blur` is `true`
- `core/gui.fsh`, emitted when `pack.include-chrome-shaders` is `true`
- `core/position_tex_color.vsh`, emitted when `pack.include-chrome-shaders` is `true`
- `core/position_tex_color.fsh`, emitted when `pack.include-chrome-shaders` is `true`

| Feature | `oath_v75` (formats 75 to 96, 1.21.11 to 26.2) | `oath_v97` (formats 97 to 104, 26.3 to 26.4) |
| --- | --- | --- |
| GLSL version | `#version 330` | `#version 330` |
| Separate shader objects | Not required | `#extension GL_ARB_separate_shader_objects : require` |
| Include directive | `#moj_import <minecraft:globals.glsl>` | `#include <minecraft:globals.glsl>` |
| Stage I/O qualifiers | Implicit `in` and `out` | Explicit `layout(location = 0/1/2)` `in` and `out` |
| `DynamicTransforms` UBO layout (`std140`) | `ModelViewMat`, `ColorModulator`, `ModelOffset`, `TextureMat` | `ModelViewMat`, `TextureMat`, `ColorModulator`, `ModelOffset` |

### `DynamicTransforms` UBO comparison

Reading `ColorModulator` from the wrong `std140` byte offset makes GUI quads invisible or corrupted, so each overlay declares the exact field order for its client range:

```glsl
// shaders/v75/gui.fsh (formats 75 to 96: 1.21.11 to 26.2)
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
    mat4 TextureMat;
};
```

```glsl
// shaders/v97/gui.fsh (formats 97 to 104: 26.3 to 26.4)
layout(std140) uniform DynamicTransforms {
    mat4 ModelViewMat;
    mat4 TextureMat;
    vec4 ColorModulator;
    vec3 ModelOffset;
};
```

## Chrome, backdrop, and footer hiding

All three visual layers are toggled in `plugins/DialogAPI/config.yml`:

```yaml
pack:
  disable-menu-blur: true
  transparent-menu-backdrop: true
  include-chrome-shaders: true
```

### Reduced background blur

When `pack.disable-menu-blur` is `true`, `shaders/post/box_blur.fsh` in `oath_v75` and `oath_v97` replaces Minecraft's multi-sample dialog blur with a 3-tap kernel (`0.40` center, `0.30` at `+1.5` texels, and `0.30` at `-1.5` texels along `BlurDir`). This keeps the world and any 3D display entities sharp behind the menu.

### Matte backdrop and hidden separators

When `pack.transparent-menu-backdrop` is `true`, DialogAPI writes three version-independent 1 by 1 textures at the pack root:

- `assets/minecraft/textures/gui/inworld_menu_background.png` with ARGB `0xEA0B0D12`
- `assets/minecraft/textures/gui/inworld_header_separator.png` with ARGB `0x00000000`
- `assets/minecraft/textures/gui/inworld_footer_separator.png` with ARGB `0x00000000`

### Hiding untextured white dialog chrome

When `pack.include-chrome-shaders` is `true`, `shaders/core/gui.fsh` discards transparent fragments (`color.a == 0.0`) and solid pure-white quads (`color == vec4(1.0)`). This hides vanilla white focus borders and chrome lines while multiplying all other GUI geometry by `ColorModulator`.

### Hiding the mandatory dialog footer button

Paper's `DialogType.notice(ActionButton exit)` requires at least one footer `ActionButton`. When a menu sets `hide-footer: true` and `pack.include-chrome-shaders` is `true`:

1. `DialogEngine.compileCanvas` builds a 2px-wide empty-label `ActionButton` (`Component.empty()`, `width(2)`, action `{action:"close"}`) centered at the bottom of the dialog screen.
2. In `position_tex_color.vsh`, `isDummyFooterCorner(vec2 pos, mat4 proj)` checks that the projection is a 2D orthographic GUI matrix (`proj[0][0] > 0.0 && abs(proj[2][3]) <= 0.001`), that the vertex is within `2.5` pixels horizontally of `halfWidth = 1.0 / proj[0][0]`, and that its vertical coordinate lies inside `[height - 34.0, height + 1.0]` where `height = 2.0 / abs(proj[1][1])`. When all four vertices match, `noperspective out float oathHiddenFooter` interpolates to `1.0` across the button.
3. `position_tex_color.fsh` discards every fragment of that button:
   ```glsl
   if (oathHiddenFooter > 0.999) {
       discard;
   }
   ```
4. If `pack.include-chrome-shaders` is `false` or a menu sets `hide-footer: false`, `DialogEngine.hideFooterEnabled()` returns `false` and `compileCanvas` emits a normal 90px `"Close"` button instead of the 2px dummy button.

### Dialog warning seal and tooltip

Regardless of shader toggles, `ResourcePackBuilder` replaces Minecraft's dialog warning icon and tooltip for `en_us`, `en_gb`, `en_au`, and `en_ca`:

- `assets/minecraft/textures/gui/sprites/dialog/warning_button.png` uses the 20 by 20 `warning_seal.png`.
- `assets/minecraft/textures/gui/sprites/dialog/warning_button_disabled.png` uses `warning_seal.png`.
- `assets/minecraft/textures/gui/sprites/dialog/warning_button_highlighted.png` uses `warning_seal_highlighted.png`.
- `assets/minecraft/lang/{en_us,en_gb,en_au,en_ca}.json` sets `"menu.custom_screen_info.tooltip"` to `"DialogAPI Custom Interface"`.
