# Getting started

This guide covers requirements, building DialogAPI and Oathbound from source, server installation, configuration files, and every `/dialogapi` and `/class` command.

## Requirements

| Requirement | Supported versions             | Notes                                                                                           |
| ----------- | ------------------------------ | ----------------------------------------------------------------------------------------------- |
| Server      | Paper 1.21.11 through 26.4     | Uses `api-version: '1.21.11'`, `io.papermc.paper.dialog.Dialog`, and `PlayerCustomClickEvent`   |
| Java        | Java 21 or newer               | Compiled with `--release 21`; `HttpPackHost` uses `Executors.newVirtualThreadPerTaskExecutor()` |
| Nexo        | Nexo 1.30 or newer, optional   | Declared with `softdepend: [Nexo]` and detected in `pack.hosting: auto` mode                    |
| Maven       | Maven 3.9 or newer, build only | Required only when compiling from source                                                        |

## Building from source

The repository is a two-module Maven project (`dialogapi` and `oathbound`) under parent `dev.kowa:dialogapi-parent:1.0.0`.

```bash
git clone https://github.com/itskua/DialogAPI.git
cd DialogAPI
mvn clean package
```

Maven pulls `paper-api` (`1.21.11-R0.1-SNAPSHOT`) from `https://repo.papermc.io/repository/maven-public/` and `nexo` (`1.30.0`, `provided` scope) from `https://repo.nexomc.com/releases`.

The build outputs two JAR files:

* `dialogapi/target/DialogAPI-1.0.0.jar` is the core engine plugin.
* `oathbound/target/Oathbound-1.0.0.jar` is the optional class chooser plugin.

Run the 27 unit and property tests without packaging:

```bash
mvn test
```

## Server installation

1. Copy `DialogAPI-1.0.0.jar` into your server's `plugins/` folder.
2. Copy `Oathbound-1.0.0.jar` into `plugins/` as well if you want the survival class chooser. Oathbound declares `depend: [DialogAPI]`, so Paper enables DialogAPI first.
3. Start the server once to generate the default configs, starter menus, and resource pack.

### Startup lifecycle and generated files

During `DialogApiPlugin.onEnable()`, DialogAPI runs these steps in order:

1. Extracts `plugins/DialogAPI/config.yml` if it does not exist.
2. Creates `plugins/DialogAPI/menus/`, `plugins/DialogAPI/assets/`, and `plugins/DialogAPI/pack/`.
3. Copies `welcome.yml` into `plugins/DialogAPI/menus/` if `menus/` has no `.yml` files.
4. Resolves the configured pack host ID (`auto`, `nexo`, `embedded`, `external`, or `none`) via `PackHost.resolveId(...)`.
5. Registers `DialogEngine` through `DialogAPI.engine()` and Bukkit's `ServicesManager`.
6. Schedules `engine.finalizeStartup()` on tick 1. Dependent plugins like Oathbound register assets, seed YAML menus, and register prewarmers during their own `onEnable()`. Tick 1 then builds the unified resource pack once and calls `start(...)` on the active `PackHost`, which registers Nexo listeners when Nexo mode is active.

After first boot with Oathbound installed, the `plugins/` tree looks like this:

```
plugins/
├── DialogAPI/
│   ├── config.yml
│   ├── menus/
│   │   ├── welcome.yml
│   │   └── oathbound.yml
│   ├── assets/
│   └── pack/
│       ├── dialogapi-pack.zip
│       └── <40-char-sha1>.zip
└── Oathbound/
    └── config.yml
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

* When Nexo 1.30+ is installed, keep `pack.hosting: auto`. DialogAPI merges its pack into Nexo and leaves the embedded HTTP server off.
* On a public server without Nexo, replace `127.0.0.1` in `pack.url` with your server's public IP or domain, such as `"http://play.example.com:8765/{sha1}.zip"`, and open TCP port `8765` or reverse-proxy it over HTTPS. See [Nexo and pack hosting](hosting-and-rendering/nexo_and_pack_hosting.md).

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

* `gameplay.first-join-delay-ticks` clamps to a minimum of `20` ticks, or one second.
* Setting `showcase.enabled: true` spawns a client-private 3D `BlockDisplay`, `ItemDisplay`, and `TextDisplay` pedestal when a player opens `/class`, animated on a lazy 2-tick task that stops when no pedestal is open.

## Commands and permissions

### DialogAPI commands

The base command is `/dialogapi`, with alias `/dapi`.

| Command                           | Permission        | Description                                                                                                                         |
| --------------------------------- | ----------------- | ----------------------------------------------------------------------------------------------------------------------------------- |
| `/dialogapi open <menu>`          | `dialogapi.use`   | Open a YAML or Java-registered menu for yourself                                                                                    |
| `/dialogapi open <menu> <player>` | `dialogapi.admin` | Open a menu for another online player                                                                                               |
| `/dialogapi list`                 | `dialogapi.use`   | List all loaded YAML and Java-registered menu IDs                                                                                   |
| `/dialogapi pack`                 | `dialogapi.use`   | Re-send the active resource pack to yourself; from console, prints host status, SHA-1, and file count                               |
| `/dialogapi reload`               | `dialogapi.admin` | Reload `config.yml`, re-scan `menus/*.yml` and `assets/*.png`, rebuild the pack, notify the active pack host, and re-run prewarmers |
| `/dialogapi perf`                 | `dialogapi.admin` | Print host status, pack file count and size, cache count and hit rate, menu count, sprite count, and active session count           |

| Permission        | Default | Grants                                                                    |
| ----------------- | ------- | ------------------------------------------------------------------------- |
| `dialogapi.use`   | `true`  | `/dialogapi open <menu>`, `/dialogapi list`, `/dialogapi pack`            |
| `dialogapi.admin` | `op`    | `/dialogapi open <menu> <player>`, `/dialogapi reload`, `/dialogapi perf` |

### Oathbound commands

The base command is `/class`, with aliases `/classes`, `/oath`, and `/oathbound`.

| Command                     | Permission        | Description                                                                                                               |
| --------------------------- | ----------------- | ------------------------------------------------------------------------------------------------------------------------- |
| `/class`                    | `oathbound.use`   | Open the 680 by 340 class chooser UI for players                                                                          |
| `/class cast`               | `oathbound.use`   | Cast your current class's active skill, also triggered by Shift+F sneak-swap when `gameplay.cast-on-sneak-swap` is `true` |
| `/class info`               | `oathbound.use`   | Print your bound class name and subtitle                                                                                  |
| `/class pack`               | `oathbound.use`   | Re-send the DialogAPI resource pack to yourself; from console, prints host status and SHA-1                               |
| `/class reset [player]`     | `oathbound.admin` | Clear class binding, switch cooldown, mastery, and class attribute modifiers for yourself or `[player]`                   |
| `/class reload`             | `oathbound.admin` | Reload Oathbound's `config.yml`, despawn active 3D pedestals, and run `DialogAPI.engine().reloadAll()`                    |
| `/class altar [set\|clear]` | `oathbound.admin` | Save your current position as `showcase.fixed-altar`, or disable the fixed altar with `/class altar clear`                |
| `/class perf`               | `oathbound.admin` | Print DialogAPI host status, pack size, cache hit rate, and active UI session count                                       |

| Permission        | Default | Grants                                                         |
| ----------------- | ------- | -------------------------------------------------------------- |
| `oathbound.use`   | `true`  | `/class`, `/class cast`, `/class info`, `/class pack`          |
| `oathbound.admin` | `op`    | `/class reset`, `/class reload`, `/class altar`, `/class perf` |

## Verifying your setup

Join the server, accept the resource pack prompt, and run these commands:

```
/dialogapi list
/dialogapi open welcome
/dialogapi perf
```

* `/dialogapi list` outputs `welcome`, plus `oathbound` if Oathbound is installed.
* `/dialogapi open welcome` displays the 340 by 180 starter panel with `OVERVIEW` and `QUICK GUIDE` tabs, icons, and a hidden footer button when `pack.include-chrome-shaders` is `true`.
* `/dialogapi perf` prints the active pack host (`Nexo (merged, ...)` or `Embedded HTTP (0.0.0.0:8765)`), pack size, sprite count, and cache statistics.
