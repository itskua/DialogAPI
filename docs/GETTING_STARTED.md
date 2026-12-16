# Getting started

This guide covers requirements, building DialogAPI, DialogAPI-skript, Oathbound, and Wayfinder from source with Gradle and Stonecutter, server installation, configuration files, and every `/dialogapi`, `/class`, and `/map` command.

## Requirements

| Requirement | Supported versions | Notes |
| --- | --- | --- |
| Server | Paper 1.21.11 through 26.4 | The `+1.21.11` JARs target Paper 1.21.11 through 26.2. The `+26.3` JARs target Paper 26.3 through 26.4. Uses `api-version: '1.21.11'`, `io.papermc.paper.dialog.Dialog`, and `PlayerCustomClickEvent` |
| Java | Java 21 for `+1.21.11`, Java 25 for `+26.3` | The `+1.21.11` JARs compile with the JDK 21 toolchain and class file major version `65`. The `+26.3` JARs compile with the JDK 25 toolchain and class file major version `69`. `HttpPackHost` uses `Executors.newVirtualThreadPerTaskExecutor()` |
| Gradle wrapper | Gradle 9.9.4, build only | Use `./gradlew`. Stonecutter 0.10.1 requires JDK 25+ for the Gradle daemon |
| JDK toolchains | JDK 21 and JDK 25, build only | The Foojay resolver downloads missing toolchains. The `1.21.11` node compiles with JDK 21 and the `26.3` node compiles with JDK 25 |
| Nexo | Nexo 1.30 or newer, optional | Declared with `softdepend: [Nexo]` and detected in `pack.hosting: auto` mode |
| Skript | Skript 2.17.2, optional | Required by DialogAPI-skript only. Supports Paper 1.21.5 through 26.3 |

## Building from source

The repository is a Gradle 9.9.4 project configured with Stonecutter 0.10.1. Stonecutter defines four branches (`dialogapi`, `oathbound`, `wayfinder`, and `DialogAPI-Skript`) with the `1.21.11` and `26.3` version nodes for each branch. The root `gradle.properties` sets `mod.version=1.0.0` and `skript.version=2.17.2`.

```bash
git clone https://github.com/itskua/DialogAPI.git
cd DialogAPI
./gradlew chiseledTest chiseledBuild stageDist
```

Run Gradle with JDK 25 or newer because Stonecutter 0.10.1 requires JDK 25+ for the Gradle daemon. Stonecutter compiles the `1.21.11` nodes with the JDK 21 toolchain and the `26.3` nodes with the JDK 25 toolchain. The resulting classes use class file major version `65` in the `+1.21.11` JARs and major version `69` in the `+26.3` JARs.

`./gradlew chiseledTest` runs the test suite for every version node. `./gradlew chiseledBuild stageDist` builds every plugin and copies the eight JARs into `dist/`.

Gradle resolves `paper-api` from `https://repo.papermc.io/repository/maven-public/`, `nexo` `1.30.0` from `https://repo.nexomc.com/releases`, and Skript `2.17.2` from `https://repo.skriptlang.org/releases`. The `1.21.11` node uses `paper-api` `1.21.11-R0.1-SNAPSHOT`, and the `26.3` node uses `26.3.build.277-stable`.

### Choosing a JAR

Copy the `+1.21.11` JARs to run on Paper 1.21.11 through 26.2 with Java 21. Copy the `+26.3` JARs to run on Paper 26.3 through 26.4 with Java 25.

| JAR | Plugin | Target |
| --- | --- | --- |
| `DialogAPI-1.0.0+1.21.11.jar` | DialogAPI core engine | Paper 1.21.11 through 26.2 on Java 21 |
| `DialogAPI-1.0.0+26.3.jar` | DialogAPI core engine | Paper 26.3 through 26.4 on Java 25 |
| `DialogAPI-skript-1.0.0+1.21.11.jar` | DialogAPI Skript addon | Paper 1.21.11 through 26.2 on Java 21 |
| `DialogAPI-skript-1.0.0+26.3.jar` | DialogAPI Skript addon | Paper 26.3 through 26.4 on Java 25 |
| `Oathbound-1.0.0+1.21.11.jar` | Oathbound class chooser | Paper 1.21.11 through 26.2 on Java 21 |
| `Oathbound-1.0.0+26.3.jar` | Oathbound class chooser | Paper 26.3 through 26.4 on Java 25 |
| `Wayfinder-1.0.0+1.21.11.jar` | Wayfinder map and radar | Paper 1.21.11 through 26.2 on Java 21 |
| `Wayfinder-1.0.0+26.3.jar` | Wayfinder map and radar | Paper 26.3 through 26.4 on Java 25 |

## Server installation

1. Copy `DialogAPI-1.0.0+1.21.11.jar` or `DialogAPI-1.0.0+26.3.jar` into your server's `plugins/` folder.
2. Copy the matching `DialogAPI-skript-1.0.0+1.21.11.jar` or `DialogAPI-skript-1.0.0+26.3.jar` and `Skript-2.17.2.jar` into `plugins/` if you want script-authored menus. DialogAPI-skript declares `depend: [DialogAPI, Skript]`.
3. Copy the matching `Oathbound-1.0.0+1.21.11.jar` or `Oathbound-1.0.0+26.3.jar` into `plugins/` if you want the survival class chooser. Oathbound declares `depend: [DialogAPI]`, so Paper enables DialogAPI first.
4. Copy the matching `Wayfinder-1.0.0+1.21.11.jar` or `Wayfinder-1.0.0+26.3.jar` into `plugins/` if you want the separate live interactive world map and radar companion plugin.
5. Start the server once to generate the default configs, starter menus, and resource pack.

### Startup lifecycle and generated files

During `DialogApiPlugin.onEnable()`, DialogAPI runs these steps in order:

1. Extracts `plugins/DialogAPI/config.yml` if it does not exist.
2. Creates `plugins/DialogAPI/menus/`, `plugins/DialogAPI/assets/`, and `plugins/DialogAPI/pack/`.
3. Copies `welcome.yml` into `plugins/DialogAPI/menus/` if `menus/` has no `.yml` files.
4. Resolves the configured pack host ID (`auto`, `nexo`, `embedded`, `external`, or `none`) via `PackHost.resolveId(...)`.
5. Registers `DialogEngine` through `DialogAPI.engine()` and Bukkit's `ServicesManager`.
6. Schedules `engine.finalizeStartup()` on tick 1. Dependent plugins like Oathbound register assets, seed YAML menus, and register prewarmers during their own `onEnable()`. Tick 1 then builds the unified resource pack once and calls `start(...)` on the active `PackHost`, which registers Nexo listeners when Nexo mode is active.

After first boot with Oathbound installed, the `plugins/` tree looks like this on the `1.21.11` version line. Use the `+26.3` JAR names on Paper 26.3 through 26.4.

```text
plugins/
├── DialogAPI-1.0.0+1.21.11.jar
├── DialogAPI-skript-1.0.0+1.21.11.jar
├── Skript-2.17.2.jar
├── Oathbound-1.0.0+1.21.11.jar
├── Wayfinder-1.0.0+1.21.11.jar
├── DialogAPI/
│   ├── config.yml
│   ├── menus/
│   │   ├── welcome.yml
│   │   └── oathbound.yml
│   ├── assets/
│   └── pack/
│       ├── dialogapi-pack.zip
│       └── <40-char-sha1>.zip
├── Oathbound/
│   └── config.yml
└── Skript/
    └── scripts/
        └── *.sk
```

### Configuration files

#### `plugins/DialogAPI/config.yml`

```yaml
pack:
  hosting: auto
  url: "http://127.0.0.1:8765/{sha1}.zip"
  bind: "0.0.0.0"
  port: 8765
  send-on-join: true
  prompt-message: "Load the DialogAPI custom UI resource pack"
  disable-menu-blur: true
  transparent-menu-backdrop: true
  include-chrome-shaders: true

cache:
  prewarm: true
  max-entries: 1024
```

- When Nexo 1.30+ is installed, keep `pack.hosting: auto`. DialogAPI merges its pack into Nexo and leaves the embedded HTTP server off.
- On a public server without Nexo, replace `127.0.0.1` in `pack.url` with your server's public IP or domain, such as `"http://play.example.com:8765/{sha1}.zip"`, and open TCP port `8765` or reverse-proxy it over HTTPS. See [Nexo and pack hosting](NEXO_AND_PACK_HOSTING.md).

#### `plugins/Oathbound/config.yml`

```yaml
realm:
  title: "CHOOSE YOUR CLASS"
  subtitle: "SMP SURVIVAL PATHS"

gameplay:
  prompt-on-first-join: true
  first-join-delay-ticks: 40
  switch-cooldown-minutes: 30
  grant-starter-kit-once: true
  cast-on-sneak-swap: true

showcase:
  enabled: false
  distance: 2.85
  y-offset: -0.55
  animate-particles: true
  fixed-altar:
    enabled: false
    world: "world"
    x: 0.0
    y: 64.0
    z: 0.0
    yaw: 0.0
    pitch: 10.0
```

- `gameplay.first-join-delay-ticks` clamps to a minimum of `20` ticks, or one second.
- Setting `showcase.enabled: true` spawns a client-private 3D `BlockDisplay`, `ItemDisplay`, and `TextDisplay` pedestal when a player opens `/class`, animated on a lazy 2-tick task that stops when no pedestal is open.

## Commands and permissions

### DialogAPI commands

The base command is `/dialogapi`, with alias `/dapi`.

| Command | Permission | Description |
| --- | --- | --- |
| `/dialogapi open <menu>` | `dialogapi.use` | Open a YAML or Java-registered menu for yourself |
| `/dialogapi open <menu> <player>` | `dialogapi.admin` | Open a menu for another online player |
| `/dialogapi list` | `dialogapi.use` | List all loaded YAML and Java-registered menu IDs |
| `/dialogapi pack` | `dialogapi.use` | Re-send the active resource pack to yourself; from console, prints host status, SHA-1, and file count |
| `/dialogapi reload` | `dialogapi.admin` | Reload `config.yml`, re-scan `menus/*.yml` and `assets/**/*.png`, rebuild the pack, notify the active pack host, and re-run prewarmers |
| `/dialogapi perf` | `dialogapi.admin` | Print host status, pack file count and size, cache count and hit rate, menu count, sprite count, and active session count |

| Permission | Default | Grants |
| --- | --- | --- |
| `dialogapi.use` | `true` | `/dialogapi open <menu>`, `/dialogapi list`, `/dialogapi pack` |
| `dialogapi.admin` | `op` | `/dialogapi open <menu> <player>`, `/dialogapi reload`, `/dialogapi perf` |

### Oathbound commands

The base command is `/class`, with aliases `/classes`, `/oath`, and `/oathbound`.

| Command | Permission | Description |
| --- | --- | --- |
| `/class` | `oathbound.use` | Open the 680 by 340 class chooser UI for players |
| `/class cast` | `oathbound.use` | Cast your current class's active skill, also triggered by Shift+F sneak-swap when `gameplay.cast-on-sneak-swap` is `true` |
| `/class info` | `oathbound.use` | Print your bound class name and subtitle |
| `/class pack` | `oathbound.use` | Re-send the DialogAPI resource pack to yourself; from console, prints host status and SHA-1 |
| `/class reset [player]` | `oathbound.admin` | Clear class binding, switch cooldown, mastery, and class attribute modifiers for yourself or `[player]` |
| `/class reload` | `oathbound.admin` | Reload Oathbound's `config.yml`, despawn active 3D pedestals, and run `DialogAPI.engine().reloadAll()` |
| `/class altar [set\|clear]` | `oathbound.admin` | Save your current position as `showcase.fixed-altar`, or disable the fixed altar with `/class altar clear` |
| `/class perf` | `oathbound.admin` | Print DialogAPI host status, pack size, cache hit rate, and active UI session count |

| Permission | Default | Grants |
| --- | --- | --- |
| `oathbound.use` | `true` | `/class`, `/class cast`, `/class info`, `/class pack` |
| `oathbound.admin` | `op` | `/class reset`, `/class reload`, `/class altar`, `/class perf` |

### Wayfinder commands

The base command is `/map`.

| Command | Permission | Description |
| --- | --- | --- |
| `/map` | `wayfinder.use` | Open the live interactive world map and radar UI |
| `/map waypoint` | `wayfinder.use` | Open the waypoint controls or add a waypoint from the map |
| `/map reload` | `wayfinder.admin` | Reload Wayfinder settings and rebuild the live map view |

| Permission | Default | Grants |
| --- | --- | --- |
| `wayfinder.use` | `true` | `/map`, `/map waypoint` |
| `wayfinder.admin` | `op` | `/map reload` |

## Verifying your setup

Join the server, accept the resource pack prompt, and run these commands:

```text
/dialogapi list
/dialogapi open welcome
/dialogapi perf
```

- `/dialogapi list` outputs `welcome`, plus any menus seeded by installed companion plugins.
- `/dialogapi open welcome` displays the 340 by 180 starter panel with `OVERVIEW` and `QUICK GUIDE` tabs, icons, and a hidden footer button when `pack.include-chrome-shaders` is `true`.
- `/dialogapi perf` prints the active pack host (`Nexo (merged, ...)` or `Embedded HTTP (0.0.0.0:8765)`), pack size, sprite count, and cache statistics.
- If Oathbound is installed, `/class` opens the class chooser.
- If Wayfinder is installed, `/map` opens the live interactive world map and radar, and `/map waypoint` opens waypoint controls.
