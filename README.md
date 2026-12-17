# DialogAPI

DialogAPI is a 2D dialog UI engine for Paper servers. It renders custom full-screen menus inside Minecraft's native dialog screen with declarative YAML files, drop-in PNG sprites, and a Java API. The repository contains the core plugin in `dialogapi/` and three official addons under `addons/`:

- DialogAPI is the core engine. It builds menus from `plugins/DialogAPI/menus/*.yml`, compiles PNG assets into bitmap fonts, builds the resource pack, and hosts the pack through Nexo 1.30+ or a built-in HTTP server.
- DialogAPI-Skript (`addons/DialogAPI-Skript/`) is the Skript 2.17+ addon. It lets scripts build menus, register assets, open menus, handle clicks and pack status events, and update session state through `dialogapi` syntax.
- Oathbound (`addons/oathbound/`) is a survival class chooser plugin built on DialogAPI. It ships six classes: `builder`, `miner`, `farmer`, `armorer`, `trapper`, and `normal`. It includes a 680 by 340 pixel menu in `plugins/DialogAPI/menus/oathbound.yml`, starter kits, passive perks, active skills, and an optional 3D Display Entity class pedestal.
- Wayfinder (`addons/wayfinder/`) is a separate live interactive world map and radar plugin built on DialogAPI. Run `/map` to open the map, `/map waypoint set [name]` to save a waypoint, and `/map reload` to reload Wayfinder.

Read the full documentation at [itskua.gitbook.io/dialogapi-docs](https://itskua.gitbook.io/dialogapi-docs).

## What DialogAPI does

- Ships one universal Java 21 JAR per plugin for Paper 1.21.11 through 26.4 on Java 21 or newer. The repository builds with Gradle 9.9.4 using shared conventions in `build-logic/` and the `gradle/libs.versions.toml` version catalog. `testAll` runs the Paper 1.21.11 / JDK 21 suite, `testPaper26All` runs the suite on JDK 25 against Paper 26.3 using the exact compiled Java 21 JAR, and `verifyAbi` checks bytecode major version `65` and Paper 26.3 / Adventure 5.2.0 ABI resolution.
- Ships one resource pack layout for formats `75` through `104` (`min_format: 75`, `max_format: 104`). The universal pack shares the `oath_v75` and `oath_v97` shader overlays, so mixed-client ViaVersion servers render menus on 1.21.11 and 26.4 clients at the same time.
- Loads declarative YAML menus from `plugins/DialogAPI/menus/*.yml` with sprites, inline boxes, regular and micro small-caps text, progress bars, click hitboxes, `{placeholder}` values, `when` conditions, and chained click actions.
- Adds Phase 3 authoring ergonomics: inline `shape: nine_slice` panels, `type: nine_slice`, arbitrary-width `type: smooth_bar` (and `width:` on `type: bar`), wrapped/truncated `type: text` with `wrap:`, `line-height:`, `max-lines:`, and micro `max-width:`, `type: repeat` list/grid/pagination templating, and a compiled, bounded `when:` boolean/numeric expression AST (`&&`, `||`, `!`, parentheses, `==`, `!=`, `<`, `<=`, `>`, `>=`, truthy keys, `{key}`, and `%papi%`).
- Adds built-in UX and navigation actions (`back`, `push_menu:<id>` / `push:<id>`, `sound:<key>[:<volume>[:<pitch>]]`, MiniMessage `message:`/`msg:` and `actionbar:`), a bounded per-player menu navigation stack (`pushMenu`, `popMenu`, `clearHistory`, `historyDepth`), a `PlaceholderProvider` SPI with `registerPlaceholder`/`unregisterPlaceholder`/`placeholderKeys`, and optional soft-depend `PlaceholderAPI` `%placeholder%` resolution with zero compile-time dependency.
- Renders HiDPI scaled sprites, 9-slice panels, and smooth arbitrary-width bars through `SpriteAtlas` / `PackIO` / `PixelCanvas` (`registerStandaloneScaled`, `registerNineSlice`, `drawSmoothBar`, `drawNineSlice`, `drawWrappedText`, `drawWrappedMicro`, and composable `PixelCanvas.subCanvas(offsetX, offsetY)`), plus `DialogFonts.truncateMicro` and `wrapMicro`.
- Renders native Paper 1.21.11–26.4 dialog forms from Java or YAML with `DialogInputSpec` text and multiline fields, number range sliders, boolean toggles, and single-option selectors, `ItemBodySpec` item bodies, and `DialogButtonSpec` submit footers, then extracts typed `DialogResponseView` values through `DialogEngine.ClickContext`, `DialogClickEvent`, and `{input.<key>}` placeholders in YAML click actions.
- Supports complete hitbox interactivity: text tooltips (`tooltip:`), item hovers (`PixelCanvas.addItemHitbox` / `HoverEvent.showItem`), and native client click actions (`open_url:` / `addUrlHitbox` with strict `http://` and `https://` validation, `copy:` / `addCopyHitbox`, and `suggest:` / `addSuggestHitbox`).
- Draws live player heads (`PixelCanvas.drawPlayerHead` / `type: player_head`) and native atlas sprites (`PixelCanvas.drawAtlasSprite` / `type: atlas_sprite`) through Adventure `ObjectComponent` with an 8 px advance and zero resource-pack glyphs required.
- Refreshes live menus on a tick interval with `refresh-ticks`. Built-in placeholders such as `{player}`, `{ping}`, `{online}`, `{world}`, `{x}`, `{y}`, `{z}`, `{biome}`, `{facing}`, and `{tick}` update on every refresh tick, and DialogAPI sends a new dialog only when the compiled frame changes.
- Animates sprites and text from YAML with frame lists, tint frames, frame durations, and `loop`, `ping_pong`, or `once` playback.
- Draws live map and radar layouts from Java with `PixelCanvas.drawTileGrid`, `drawDashedLine`, and `drawMarker` using the built-in `px_4`, `px_6`, `px_8`, arrow, pin, player, pulse, zoom, compass, and target sprites.
- Turns drop-in PNG files in `plugins/DialogAPI/assets/` and plugin sprite sheets into bitmap fonts without manual font JSON editing.
- Detects Nexo 1.30+ in `auto` mode, merges DialogAPI assets into Nexo's pack, and keeps Nexo's pack metadata, icon, translations, and overlays intact. When Nexo is absent, DialogAPI hosts the pack from a built-in HTTP server.
- Exposes `DialogAPI.engine()` and a Bukkit `ServicesManager` provider so other plugins can register sprites, seed editable YAML menus, bind Java callbacks, register live menus with `registerLiveMenu` and `openLive`, push/pop bounded navigation history, supply `PlaceholderProvider` values, supply native fallback dialogs with action allowlists, enforce per-menu `permission` and `command-openable` rules, register custom `PackHost` implementations and `ActionHandler` click types, batch-update session state with `updateState`, broadcast refreshes, and clean up owned registrations (including placeholders) with `unregisterAll(owner)`.
- Ships `DialogAPI-Skript`, a Skript 2.17+ addon that builds and registers DialogAPI menus and assets from scripts, fires click, open, close, and pack status events, and reads or updates session state.

## Server folder layout

```text
server/
└── plugins/
    ├── DialogAPI-1.0.0.jar               # Core Plugin (Required) — Paper 1.21.11-26.4, Java 21+
    ├── DialogAPI-Skript-1.0.0.jar        # Official Addon (Optional) — requires DialogAPI + Skript 2.17+
    ├── Oathbound-1.0.0.jar               # Official Addon (Optional) — requires DialogAPI
    ├── Wayfinder-1.0.0.jar               # Official Addon (Optional) — requires DialogAPI
    ├── DialogAPI/
    │   ├── config.yml                    # Pack hosting, HTTP bind and URL, shaders, cache, click rate limit
    │   ├── menus/
    │   │   ├── welcome.yml               # Created when menus/ has no .yml files
    │   │   ├── oathbound.yml             # Created by Oathbound on first boot
    │   │   └── *.yml                     # Your custom menus
    │   ├── assets/
    │   │   └── *.png                     # Drop-in PNG sprites, scanned recursively
    │   └── pack/
    │       ├── dialogapi-pack.zip        # Stable filename copy of the pack
    │       └── <sha1>.zip                # Content-addressed pack ZIP; stale 40-hex archives are pruned
    └── Oathbound/
        └── config.yml                    # Realm header, cooldowns, pedestal settings
```

Oathbound loads its six class definitions from [`addons/oathbound/src/main/resources/classes.yml`](addons/oathbound/src/main/resources/classes.yml) inside the JAR. Its menu layout sits in `plugins/DialogAPI/menus/oathbound.yml` so you can edit it on the server.

## Quick start

1. Build and verify the universal JARs with the Gradle wrapper. The build compiles every module with the JDK 21 toolchain, runs `testPaper26All` and `verifyAbi` with the JDK 25 toolchain, and downloads missing toolchains through the Foojay resolver.

   ```bash
   ./gradlew testAll testPaper26All verifyAbi stageDist --no-daemon
   ```

   `testAll` runs the Paper 1.21.11 / JDK 21 test suite, `testPaper26All` runs the suite on JDK 25 against Paper `26.3.build.277-stable` using the exact compiled universal Java 21 JAR, and `verifyAbi` checks class file major version `65` and resolves external references against Paper 26.3 / Adventure 5.2.0. The `stageDist` task copies four universal JARs into `dist/`:

   - `dist/DialogAPI-1.0.0.jar` — Core Plugin (Required)
   - `dist/addons/DialogAPI-Skript-1.0.0.jar` — Official Addon (Optional, requires DialogAPI + Skript 2.17+)
   - `dist/addons/Oathbound-1.0.0.jar` — Official Addon (Optional, requires DialogAPI)
   - `dist/addons/Wayfinder-1.0.0.jar` — Official Addon (Optional, requires DialogAPI)

   The version comes from `mod.version=1.0.0` in `gradle.properties`. Each universal JAR runs on Paper 1.21.11 through 26.4 with Java 21 or newer. Copy `DialogAPI-1.0.0.jar` and any optional addons you want into your server's `plugins/` folder. The core module also publishes `dev.kowa.dialogapi:dialogapi:1.0.0` to the local Maven repository with `./gradlew :dialogapi:publishToMavenLocal`.

2. Start the server once:
   - If Nexo 1.30+ is installed, keep `pack.hosting: auto` in `plugins/DialogAPI/config.yml`. DialogAPI merges its pack into Nexo and leaves the built-in HTTP server off.
   - Without Nexo, replace `127.0.0.1` in `pack.url` inside `plugins/DialogAPI/config.yml` with your server's reachable host or IP on port `8765`.

3. Create a menu at `plugins/DialogAPI/menus/hello.yml`:
   ```yaml
   id: hello
   width: 260
   height: 110
   hide-footer: true
   refresh-ticks: 10

   sprites:
     - { id: hello_bg, shape: rounded_box, width: 244, height: 94, fill: "#11141C", border: "#2B3246", sheen: "#1A2030" }
     - { id: hello_btn, shape: rounded_box, width: 110, height: 20, fill: "#B8B8B8", border: "#F5F5F5", sheen: "#DADADA" }

   elements:
     - { type: sprite, sprite: hello_bg, x: 8, y: 8 }
     - { type: text, text: "Hello, {player}!", x: 130, y: 26, align: center, color: "#F4F6FA", bold: true }
     - { type: text, text: "EDIT PLUGINS/DIALOGAPI/MENUS/HELLO.YML", x: 130, y: 44, align: center, color: "#7A839E", micro: true }
     - { type: sprite, sprite: hello_btn, x: 75, y: 66, tint: "#4CC9F0" }
     - { type: text, text: "CLOSE", x: 130, y: 72, align: center, color: "#0B0D12", bold: true, shadow: false }
     - { type: hitbox, x: 75, y: 66, width: 110, height: 20, action: "close" }
   ```

4. Reload DialogAPI and open the menu in-game:
   ```text
   /dialogapi reload
   /dialogapi open hello
   ```
   If Oathbound is installed, run `/class` to open the class chooser. If Wayfinder is installed, run `/map` to open the live interactive map and radar. If DialogAPI-Skript and Skript 2.17+ are installed, load the example at [`addons/DialogAPI-Skript/examples/shop.sk`](addons/DialogAPI-Skript/examples/shop.sk) and run `/shop`.

5. Native Paper dialog features work alongside pixel UI in the same menu:
   ```yaml
   id: feedback
   width: 360
   height: 220
   hide-footer: true

   inputs:
     - { type: text, key: hero, label: "Hero name", initial: "{player}", max-length: 24 }
     - { type: range, key: rating, label: "Rating", min: 1, max: 5, step: 1, initial: 5 }
     - { type: toggle, key: public, label: "Public", initial: true, on-true: "YES", on-false: "NO" }
     - type: select
       key: role
       label: "Role"
       options:
         - { id: builder, display: "Builder", initial: true }
         - miner

   items:
     - material: diamond
       amount: 1
       name: "Reward"
       description: "Shown as a native item body."

   submit:
     - { label: "Submit feedback", width: 160, action: "callback:feedback_submit" }

   elements:
     - { type: player_head, x: 16, y: 16, hat: true }
     - { type: atlas_sprite, atlas: "minecraft:blocks", sprite: "block/diamond_block", x: 40, y: 16 }
     - { type: hitbox, x: 16, y: 48, width: 120, height: 18, action: "open_url:https://docs.papermc.io/", tooltip: "OPEN PAPER DOCS" }
     - { type: hitbox, x: 148, y: 48, width: 120, height: 18, action: "copy:/dialogapi open feedback", tooltip: "COPY COMMAND" }
   ```
   Read typed input values in Java through `DialogEngine.ClickContext` or `DialogClickEvent`:
   ```java
   engine.registerCallback("feedback_submit", ctx -> {
       String hero = ctx.inputText("hero");
       Integer rating = ctx.inputInt("rating");
       Boolean isPublic = ctx.inputBoolean("public");
       ctx.engine().close(ctx.player());
   });
   ```
   In YAML click actions, built-in actions (`set_state`, `msg`, `command`, `console`, `sound`, `open_menu`) expose submitted inputs as `{input.<key>}` placeholders without writing them into session state.

## Documentation

Browse the live site at [itskua.gitbook.io/dialogapi-docs](https://itskua.gitbook.io/dialogapi-docs), or read the Markdown guides in this repository:

| Guide | What it covers |
| --- | --- |
| [Getting started](docs/GETTING_STARTED.md) | Requirements, building all four universal plugins with Gradle, `build-logic/`, and `gradle/libs.versions.toml`, installation, config files, and all `/dialogapi`, `/class`, `/skilltree`, and `/map` commands |
| [YAML menus reference](docs/MENUS_YAML_REFERENCE.md) | Full `menus/*.yml` schema including `permission` and `command-openable`, inline sprites and `shape: nine_slice` additions, elements (`nine_slice`, `smooth_bar`, wrapped `text`, `repeat`), native `inputs:`, `items:`, and `submit:`/`buttons:` sections, `{input.<key>}` action placeholders, hitbox tooltips and native actions, `player_head` and `atlas_sprite` elements, live placeholders, `refresh-ticks`, animations, compound `when` AST conditions, built-in UX actions, optional PlaceholderAPI, and a warps menu example |
| [Skript addon guide](docs/SKRIPT.md) | Building script-defined menus and assets with DialogAPI-Skript, events, conditions, state updates, pack controls, and asset path safety |
| [Custom assets and sprite atlas](docs/CUSTOM_ASSETS.md) | Drop-in PNGs, plugin sprite sheets, animated strips, HiDPI scaled sprites, 9-slice panels, smooth bar strips, icon Y-row ranges, built-in tile and map sprites, alpha-1 hitboxes, and engine limits |
| [Java API guide](docs/JAVA_API.md) | Building plugins on `dev.kowa.dialogapi` with Maven publishing, `MenuOptions` access control, `DialogInputSpec`/`ItemBodySpec`/`DialogButtonSpec`, typed input extraction, hitbox hovers and native click actions, `ObjectComponent` player heads and atlas sprites, `PixelCanvas` smooth bars/9-slice/wrapped text/`SubCanvas`, `DialogFonts` micro wrapping/truncation, navigation stack, `PlaceholderProvider`/PlaceholderAPI, `PackHost` and `ActionHandler` SPIs, batch state updates, live menus, tile grids, dialog caching, and native fallback allowlists |
| [Nexo and pack hosting](docs/NEXO_AND_PACK_HOSTING.md) | All five `pack.hosting` modes, custom `PackHost` registrations, Nexo 1.30+ merging, built-in HTTP hosting, reverse proxies, external CDNs, and pack archive pruning |
| [Multi-version shaders](docs/MULTI_VERSION_SHADERS.md) | The universal Java 21 JAR for Paper 1.21.11 through 26.4, `ShaderOverlayRegistry`, and the `oath_v75` and `oath_v97` shader overlays |
| [Formal invariants and proofs](docs/INVARIANTS_AND_PROOFS.md) | Layout, font, shader, HTTP, Nexo, input security, structural fingerprinting, Java 21 ABI, and Phase 3 rendering/composer/condition-AST invariants with property-based verification tests (`PT-16`) |

## Upcoming features

Upcoming features will be listed here.

## License

DialogAPI, DialogAPI-Skript, Oathbound, and Wayfinder are licensed under the [Apache License, Version 2.0](LICENSE). See [NOTICE](NOTICE) for attribution notices.
