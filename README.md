# DialogAPI

DialogAPI is a 2D dialog UI engine for Paper servers. It renders custom full-screen menus inside Minecraft's native dialog screen with declarative YAML files, drop-in PNG sprites, and a Java API. The repository contains four plugins:

- DialogAPI is the core engine. It builds menus from `plugins/DialogAPI/menus/*.yml`, compiles PNG assets into bitmap fonts, builds the resource pack, and hosts the pack through Nexo 1.30+ or a built-in HTTP server.
- DialogAPI-skript is the Skript addon. It lets scripts build menus, register assets, open menus, handle clicks and pack status events, and update session state through `dialogapi` syntax.
- Oathbound is a survival class chooser plugin built on DialogAPI. It ships six classes: `builder`, `miner`, `farmer`, `armorer`, `trapper`, and `normal`. It includes a 680 by 340 pixel menu in `plugins/DialogAPI/menus/oathbound.yml`, starter kits, passive perks, active skills, and an optional 3D Display Entity class pedestal.
- Wayfinder is a separate live interactive world map and radar plugin built on DialogAPI. Run `/map` to open the map, `/map waypoint` to manage waypoints, and `/map reload` to reload Wayfinder.

Read the full documentation at [itskua.gitbook.io/dialogapi-docs](https://itskua.gitbook.io/dialogapi-docs).

## What DialogAPI does

- Builds for two Paper version lines with Gradle 9.9.4 and Stonecutter 0.10.1. The `+1.21.11` JARs target Paper 1.21.11 through 26.2 on Java 21, and the `+26.3` JARs target Paper 26.3 through 26.4 on Java 25.
- Ships one resource pack layout for formats `75` through `104` (`min_format: 75`, `max_format: 104`). Both plugin builds share the `oath_v75` and `oath_v97` shader overlays, so mixed-client ViaVersion servers render menus on 1.21.11 and 26.4 clients at the same time.
- Loads declarative YAML menus from `plugins/DialogAPI/menus/*.yml` with sprites, inline boxes, regular and micro small-caps text, progress bars, click hitboxes, `{placeholder}` values, `when` conditions, and chained click actions.
- Refreshes live menus on a tick interval with `refresh-ticks`. Built-in placeholders such as `{player}`, `{ping}`, `{online}`, `{world}`, `{x}`, `{y}`, `{z}`, `{biome}`, `{facing}`, and `{tick}` update on every refresh tick, and DialogAPI sends a new dialog only when the compiled frame changes.
- Animates sprites and text from YAML with frame lists, tint frames, frame durations, and `loop`, `ping_pong`, or `once` playback.
- Draws live map and radar layouts from Java with `PixelCanvas.drawTileGrid`, `drawDashedLine`, and `drawMarker` using the built-in `px_4`, `px_6`, `px_8`, arrow, pin, player, pulse, zoom, compass, and target sprites.
- Turns drop-in PNG files in `plugins/DialogAPI/assets/` and plugin sprite sheets into bitmap fonts without manual font JSON editing.
- Detects Nexo 1.30+ in `auto` mode, merges DialogAPI assets into Nexo's pack, and keeps Nexo's pack metadata, icon, translations, and overlays intact. When Nexo is absent, DialogAPI hosts the pack from a built-in HTTP server.
- Exposes `DialogAPI.engine()` and a Bukkit `ServicesManager` provider so other plugins can register sprites, seed editable YAML menus, bind Java callbacks, register live menus with `registerLiveMenu` and `openLive`, and supply native text fallbacks for players who decline the resource pack.
- Ships `DialogAPI-skript`, a Skript 2.17.2 addon that builds and registers DialogAPI menus and assets from scripts, fires click, open, close, and pack status events, and reads or updates session state.

## Server folder layout

```text
server/
└── plugins/
    ├── DialogAPI-1.0.0+1.21.11.jar              # Use +26.3 on Paper 26.3 to 26.4
    ├── DialogAPI-skript-1.0.0+1.21.11.jar      # Optional Skript addon, also needs Skript 2.17.2
    ├── Oathbound-1.0.0+1.21.11.jar              # Optional class chooser plugin
    ├── Wayfinder-1.0.0+1.21.11.jar              # Optional live map and radar plugin
    ├── DialogAPI/
    │   ├── config.yml                          # Pack hosting, HTTP bind and URL, shaders, cache
    │   ├── menus/
    │   │   ├── welcome.yml                     # Created when menus/ has no .yml files
    │   │   ├── oathbound.yml                   # Created by Oathbound on first boot
    │   │   └── *.yml                           # Your custom menus
    │   ├── assets/
    │   │   └── *.png                           # Drop-in PNG sprites, scanned recursively
    │   └── pack/
    │       ├── dialogapi-pack.zip              # Stable filename copy of the pack
    │       └── <sha1>.zip                      # Content-addressed pack ZIP
    └── Oathbound/
        └── config.yml                          # Realm header, cooldowns, pedestal settings
```

Oathbound loads its six class definitions from [`oathbound/src/main/resources/classes.yml`](oathbound/src/main/resources/classes.yml) inside the JAR. Its menu layout sits in `plugins/DialogAPI/menus/oathbound.yml` so you can edit it on the server.

## Quick start

1. Build every version node with the Gradle wrapper. Gradle 9.9.4 runs on JDK 25 or newer because Stonecutter 0.10.1 requires JDK 25+ for the Gradle daemon. Stonecutter compiles `1.21.11` with the JDK 21 toolchain and `26.3` with the JDK 25 toolchain.

   ```bash
   ./gradlew chiseledBuild stageDist
   ./gradlew chiseledTest
   ```

   The `stageDist` task copies eight JARs into `dist/`:

   - `DialogAPI-1.0.0+1.21.11.jar` and `DialogAPI-1.0.0+26.3.jar`
   - `DialogAPI-skript-1.0.0+1.21.11.jar` and `DialogAPI-skript-1.0.0+26.3.jar`
   - `Oathbound-1.0.0+1.21.11.jar` and `Oathbound-1.0.0+26.3.jar`
   - `Wayfinder-1.0.0+1.21.11.jar` and `Wayfinder-1.0.0+26.3.jar`

   The version comes from `mod.version=1.0.0` in `gradle.properties`. Copy the `+1.21.11` JARs to run on Paper 1.21.11 through 26.2 with Java 21, or copy the `+26.3` JARs to run on Paper 26.3 through 26.4 with Java 25. Copy `DialogAPI` and any optional companion plugins you want into your server's `plugins/` folder.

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
   If Oathbound is installed, run `/class` to open the class chooser. If Wayfinder is installed, run `/map` to open the live interactive map and radar. If DialogAPI-skript and Skript 2.17.2 are installed, load the example at [`DialogAPI-Skript/examples/shop.sk`](DialogAPI-Skript/examples/shop.sk) and run `/shop`.

## Documentation

Browse the live site at [itskua.gitbook.io/dialogapi-docs](https://itskua.gitbook.io/dialogapi-docs), or read the Markdown guides in this repository:

| Guide | What it covers |
| --- | --- |
| [Getting started](docs/GETTING_STARTED.md) | Requirements, building all four plugins with Gradle and Stonecutter, installation, config files, and all `/dialogapi`, `/class`, and `/map` commands |
| [YAML menus reference](docs/MENUS_YAML_REFERENCE.md) | Full `menus/*.yml` schema, inline sprites, elements, live placeholders, `refresh-ticks`, animations, `when` conditions, click actions, and a warps menu example |
| [Skript addon guide](docs/SKRIPT.md) | Building script-defined menus and assets with DialogAPI-skript, events, conditions, state updates, and pack controls |
| [Custom assets and sprite atlas](docs/CUSTOM_ASSETS.md) | Drop-in PNGs, plugin sprite sheets, animated strips, icon Y-row ranges, built-in tile and map sprites, alpha-1 hitboxes, and engine limits |
| [Java API guide](docs/JAVA_API.md) | Building plugins on `dev.kowa.dialogapi` with Gradle, `DialogAnimations`, live menus, tile grids, dialog caching, and native fallback dialogs |
| [Nexo and pack hosting](docs/NEXO_AND_PACK_HOSTING.md) | All five `pack.hosting` modes, Nexo 1.30+ merging, built-in HTTP hosting, reverse proxies, and external CDNs |
| [Multi-version shaders](docs/MULTI_VERSION_SHADERS.md) | Multi-version JAR targets for Paper 1.21.11 through 26.4 and the `oath_v75` and `oath_v97` shader overlays |
| [Formal invariants and proofs](docs/INVARIANTS_AND_PROOFS.md) | Layout, font, shader, HTTP, and Nexo invariants with property-based verification tests |

## Upcoming features

Upcoming features will be listed here.

## License

DialogAPI, DialogAPI-skript, Oathbound, and Wayfinder are licensed under the [Apache License, Version 2.0](LICENSE). See [NOTICE](NOTICE) for attribution notices.
