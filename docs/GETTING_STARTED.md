# Getting started

This guide covers requirements, building DialogAPI, DialogAPI-Skript, Oathbound, and Wayfinder from source with Gradle, server installation, configuration files, and every `/dialogapi`, `/class`, `/skilltree`, and `/map` command.

## Requirements

| Requirement | Supported versions | Notes |
| --- | --- | --- |
| Server | Paper 1.21.11 through 26.4 | Every plugin ships one universal JAR. Uses `api-version: '1.21.11'`, `io.papermc.paper.dialog.Dialog`, and `PlayerCustomClickEvent` |
| Java | Java 21 or newer at runtime | All universal JARs compile with the JDK 21 toolchain and class file major version `65`. `HttpPackHost` uses `Executors.newVirtualThreadPerTaskExecutor()` |
| Gradle wrapper | Gradle 9.9.4, build only | Use `./gradlew` |
| JDK toolchains | JDK 21 and JDK 25, build only | The Foojay resolver downloads missing toolchains. All modules compile with the JDK 21 toolchain; `testPaper26All` and `verifyAbi` run on JDK 25 |
| Nexo | Nexo 1.30 or newer, optional | Declared with `softdepend: [Nexo, PlaceholderAPI]` and detected in `pack.hosting: auto` mode |
| PlaceholderAPI | Optional | Declared in `softdepend`; when enabled, `%placeholder%` tokens in menu text/actions and `%papi%` operands in `when:` resolve through reflection with zero compile-time dependency |
| Skript | Skript 2.17+, optional | Required by DialogAPI-Skript only; tested with 2.17.2 |

## Building from source

The repository is a Gradle 9.9.4 multi-project build using shared convention plugins in `build-logic/` and the dependency versions in `gradle/libs.versions.toml`. The core plugin lives in `dialogapi/`, and the official addons live under `addons/DialogAPI-Skript/`, `addons/oathbound/`, and `addons/wayfinder/`. The root `gradle.properties` sets `mod.version=2.0.0`.

```bash
git clone https://github.com/itskua/DialogAPI.git
cd DialogAPI
./gradlew testAll testPaper26All verifyAbi stageDist --no-daemon
```

- `testAll` runs every module's test suite on the JDK 21 toolchain against Paper `1.21.11-R0.1-SNAPSHOT`.
- `testPaper26All` runs every module's test suite on JDK 25 against Paper `26.3.build.277-stable` using the exact compiled universal Java 21 JAR.
- `verifyAbi` parses every JAR with `java.lang.classfile`, requires class file major version `65` (Java 21) for every class, and resolves external class, field, and method references against the Paper 26.3 / Adventure 5.2.0 target classpath (plus Nexo and Skript for modules that reference them).
- `stageDist` copies the four universal JARs into `dist/`.

Gradle compiles every module with the Java 21 toolchain and runs `testPaper26All` and `verifyAbi` with the Java 25 toolchain; the Foojay resolver downloads missing toolchains. Dependencies resolve from `https://repo.papermc.io/repository/maven-public/`, `https://repo.nexomc.com/releases` (Nexo `1.30.0`), and `https://repo.skriptlang.org/releases` (Skript `2.17.2`). The version catalog declares `paper-api` `1.21.11-R0.1-SNAPSHOT` and `26.3.build.277-stable`.

The core module configures `maven-publish` with sources and javadoc JARs and POM metadata for `dev.kowa.dialogapi:dialogapi:2.0.0`. Install it into the local Maven repository with:

```bash
./gradlew :dialogapi:publishToMavenLocal
```

### Release artifacts

Each plugin ships one universal JAR that runs on Paper 1.21.11 through 26.4 on Java 21 or newer. `stageDist` stages them into `dist/`:

| Artifact | Class | Requirements |
| --- | --- | --- |
| `dist/DialogAPI-2.0.0.jar` | Core Plugin (Required) | Paper 1.21.11 through 26.4, Java 21+ |
| `dist/addons/DialogAPI-Skript-2.0.0.jar` | Official Addon (Optional) | DialogAPI + Skript 2.17+ |
| `dist/addons/Oathbound-2.0.0.jar` | Official Addon (Optional) | DialogAPI |
| `dist/addons/Wayfinder-2.0.0.jar` | Official Addon (Optional) | DialogAPI |

## Server installation

1. Copy `DialogAPI-2.0.0.jar` into your server's `plugins/` folder.
2. Copy `DialogAPI-Skript-2.0.0.jar` and a Skript 2.17+ JAR (tested with `Skript-2.17.2.jar`) into `plugins/` if you want script-authored menus. DialogAPI-Skript declares `depend: [DialogAPI, Skript]`.
3. Copy `Oathbound-2.0.0.jar` into `plugins/` if you want the survival class chooser. Oathbound declares `depend: [DialogAPI]`, so Paper enables DialogAPI first.
4. Copy `Wayfinder-2.0.0.jar` into `plugins/` if you want the separate live interactive world map and radar companion plugin.
5. Start the server once to generate the default configs, starter menus, and resource pack.

### Startup lifecycle and generated files

During `DialogApiPlugin.onEnable()`, DialogAPI runs these steps in order:

1. Extracts `plugins/DialogAPI/config.yml` if it does not exist.
2. Creates `plugins/DialogAPI/menus/`, `plugins/DialogAPI/assets/`, and `plugins/DialogAPI/pack/`.
3. Copies `welcome.yml` into `plugins/DialogAPI/menus/` if `menus/` has no `.yml` files.
4. Resolves the configured pack host ID (`auto`, `nexo`, `embedded`, `external`, or `none`) through `DialogEngine`'s built-in `PackHost` registry. Plugins can add custom host IDs with `registerPackHost(id, factory)`; `auto` selects `nexo` when Nexo is enabled, otherwise `embedded`.
5. Registers `DialogEngine` through `DialogAPI.engine()` and Bukkit's `ServicesManager`.
6. Schedules `engine.finalizeStartup()` on tick 1. Dependent plugins like Oathbound register assets, seed YAML menus, and register prewarmers during their own `onEnable()`. Tick 1 then builds the unified resource pack once and calls `start(...)` on the active `PackHost`, which registers Nexo listeners when Nexo mode is active.
7. On disable, `DialogApiPlugin.onDisable()` calls `engine.shutdown()`, which stops live refresh tasks and the active pack host, clears sessions and pack-load state, and unbinds the static facade.

After first boot with Oathbound installed, the `plugins/` tree looks like this:

```text
plugins/
├── DialogAPI-2.0.0.jar
├── DialogAPI-Skript-2.0.0.jar
├── Skript-2.17.2.jar
├── Oathbound-2.0.0.jar
├── Wayfinder-2.0.0.jar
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

`plugins/DialogAPI/pack/` keeps the current content-addressed `<40-hex>.zip` and `dialogapi-pack.zip`; stale `<40-hex>.zip` archives are pruned on each pack write.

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

clicks:
  min-interval-ms: 50
```

- When Nexo 1.30+ is installed, keep `pack.hosting: auto`. DialogAPI merges its pack into Nexo and leaves the embedded HTTP server off.
- On a public server without Nexo, replace `127.0.0.1` in `pack.url` with your server's public IP or domain, such as `"http://play.example.com:8765/{sha1}.zip"`, and open TCP port `8765` or reverse-proxy it over HTTPS. See [Nexo and pack hosting](NEXO_AND_PACK_HOSTING.md).
- `clicks.min-interval-ms` is the minimum time between non-close clicks per player; rapid clicks inside the window are dropped, exact `close` is always allowed so ESC and close buttons work, and values `<= 0` disable the limit.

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

## YAML authoring quick tour

Phase 3 adds authoring ergonomics to `plugins/DialogAPI/menus/*.yml` without any Java code. See [YAML menus reference](MENUS_YAML_REFERENCE.md) for the full schema and defaults.

### Repeat grids and pagination

`type: repeat` renders nested `elements:` once per item or count, placing children on a grid and exposing item/index state keys (optional `offset:` and `limit:` paginate a list):

```yaml
state-defaults:
  items: "Spawn,Market,Mining,Nether"
  page: 0

elements:
  - type: repeat
    items: "{items}"
    as: row
    index-as: slot
    columns: 2
    dx: 140
    dy: 24
    limit: 4
    offset: "{page}"
    when: "page >= 0"
    elements:
      - { type: text, text: "{slot}. {row}", x: 0, y: 0, color: "#F4F6FA" }
      - type: hitbox
        x: 0
        y: 0
        width: 130
        height: 16
        action: "push_menu:detail;set_state:selected={row}"
```

### Smooth bars, 9-slice panels, and wrapped text

```yaml
sprites:
  - id: panel_slice
    shape: nine_slice
    source: panel_base      # optional existing sprite ID; falls back to a generated 16x16 rounded box
    border: 4
    fill: "#11141C"
    border-color: "#2B3246"
    sheen: "#1A2030"
    register-slices: true

elements:
  - { type: nine_slice, sprite: panel_slice, x: 16, y: 16, width: 320, height: 120, tint: "#FFFFFF" }
  - { type: smooth_bar, x: 32, y: 48, width: 180, height: 6, value: "{health}", total: 100, fill: "#52D17B", bg: "#1F2534" }
  - type: text
    text: "Long description that wraps cleanly inside the panel."
    x: 32
    y: 64
    max-width: 180
    wrap: true
    line-height: 10
    max-lines: 4
    color: "#F4F6FA"
```

`type: bar` without `width:` keeps the classic 10-segment `bar_1..bar_10` behavior; adding `width:` upgrades it to a smooth arbitrary-width bar.

### Compound conditions, navigation, and UX actions

`when:` is a compiled expression AST supporting `&&`, `||`, `!`, parentheses, numeric comparisons, quoted strings, truthy keys, `{state}` operands, and `%papi%` operands:

```yaml
elements:
  - { type: text, text: "VIP REWARD", x: 20, y: 20, when: "rank == vip && level >= 10 && !banned" }
  - type: hitbox
    x: 20
    y: 44
    width: 120
    height: 20
    action: "push_menu:shop_detail;sound:ui.button.click:1:1.2"
  - type: hitbox
    x: 20
    y: 70
    width: 120
    height: 20
    action: "back"
  - type: hitbox
    x: 20
    y: 96
    width: 160
    height: 20
    action: "message:<green>Claimed!</green>;actionbar:<yellow>Reward saved</yellow>;sound:entity.experience_orb.pickup:0.8:1.2"
```

- `push_menu:<id>` (alias `push:<id>`) pushes the current menu onto a bounded per-player stack (max `16` entries) and opens the target; `back` pops and restores the previous menu and its state.
- `sound:<key>[:<volume>[:<pitch>]]` clamps volume to `[0..2]` and pitch to `[0.5..2]`; `message:`/`msg:` and `actionbar:` accept MiniMessage.

### Optional PlaceholderAPI

DialogAPI declares `PlaceholderAPI` in `plugin.yml` `softdepend` but does not require or compile against it. If PlaceholderAPI is installed and enabled, `%placeholder%` tokens resolve in display text, labels, tooltips, item name/lore/description, input values, and click action arguments, and `%papi%` works as an operand in `when:` expressions. Without PlaceholderAPI, tokens are left unchanged.

## Commands and permissions

### DialogAPI commands

The base command is `/dialogapi`, with alias `/dapi`.

| Command | Permission | Description |
| --- | --- | --- |
| `/dialogapi open <menu>` | `dialogapi.use` | Open a YAML or Java-registered menu for yourself when it is command-openable and you meet its `permission` (admins bypass) |
| `/dialogapi open <menu> <player>` | `dialogapi.admin` | Open a menu for another online player |
| `/dialogapi list` | `dialogapi.use` | List all loaded YAML and Java-registered menu IDs |
| `/dialogapi pack` | `dialogapi.use` | Re-send the active resource pack to yourself; from console, prints host status, SHA-1, and file count |
| `/dialogapi reload` | `dialogapi.admin` | Reload `config.yml`, re-scan `menus/*.yml` and `assets/**/*.png`, rebuild the pack, prune stale 40-hex pack archives, notify the active pack host, and re-run prewarmers |
| `/dialogapi perf` | `dialogapi.admin` | Print host status, pack file count and size, cache count and hit rate, menu count, sprite count, and active session count |

| Permission | Default | Grants |
| --- | --- | --- |
| `dialogapi.use` | `true` | `/dialogapi open <menu>`, `/dialogapi list`, `/dialogapi pack` |
| `dialogapi.admin` | `op` | `/dialogapi open <menu> <player>`, `/dialogapi reload`, `/dialogapi perf`, and bypassing per-menu `permission` and `command-openable` checks |

YAML menus support top-level `permission:` and `command-openable:` (alias `public:`), and default to `command-openable: true`. Java menus registered with `MenuOptions` default to `command-openable: false` unless explicitly opted in. `/dialogapi open` and tab completion use `DialogEngine.canOpenViaCommand` to enforce these rules.

### Oathbound commands

The base command is `/class`, with aliases `/classes`, `/oath`, and `/oathbound`. The skill tree command is `/skilltree`, with aliases `/st` and `/skills`.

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
| `/skilltree` | `oathbound.use` | Open the class skill tree UI for your bound class |
| `/skilltree respec` | `oathbound.use` | Refund all unlocked skill points for your current class |
| `/skilltree points <player> <amount>` | `oathbound.admin` | Grant skill points to an online player |
| `/skilltree reset [player]` | `oathbound.admin` | Reset skill tree progress for yourself or `[player]` |

| Permission | Default | Grants |
| --- | --- | --- |
| `oathbound.use` | `true` | `/class`, `/class cast`, `/class info`, `/class pack`, `/skilltree`, `/skilltree respec` |
| `oathbound.admin` | `op` | `/class reset`, `/class reload`, `/class altar`, `/class perf`, `/skilltree points`, `/skilltree reset` |

### Wayfinder commands

The base command is `/map`, with aliases `/wayfinder` and `/radar`.

| Command | Permission | Description |
| --- | --- | --- |
| `/map` | `wayfinder.use` | Open the live interactive world map and radar UI |
| `/map waypoint set [name]` | `wayfinder.use` | Save a personal waypoint at your current position with an optional name |
| `/map waypoint clear` | `wayfinder.use` | Clear your saved personal waypoint |
| `/map reload` | `wayfinder.admin` | Reload Wayfinder settings and rebuild the live map view |

| Permission | Default | Grants |
| --- | --- | --- |
| `wayfinder.use` | `true` | `/map`, `/map waypoint set`, `/map waypoint clear` |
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
- If Oathbound is installed, `/class` opens the class chooser and `/skilltree` opens the class skill tree.
- If Wayfinder is installed, `/map` opens the live interactive world map and radar, and `/map waypoint set [name]` saves a personal waypoint.
