# Security policy

## Supported versions

DialogAPI, DialogAPI-Skript, Oathbound, and Wayfinder receive security fixes on the latest `1.x` release line. Each plugin ships one universal Java 21 JAR that runs on Paper 1.21.11 through 26.4 with Java 21 or newer.

## Release integrity and verification

GitHub Releases are built only from pushed version tags (`v*`) or a manual `workflow_dispatch`; pushes to `main` never create automatic `-dev` releases. Release notes split downloads into **Core Plugin (Required)** and **Official Addons (Optional)** and list a SHA-256 checksum for every JAR:

- Core Plugin (Required): `DialogAPI-<version>.jar`
- Official Addons (Optional): `DialogAPI-Skript-<version>.jar`, `Oathbound-<version>.jar`, `Wayfinder-<version>.jar`

Verify the downloaded JAR files against the SHA-256 hashes in the release notes before placing them in your server's `plugins/` folder:

```bash
sha256sum \
  DialogAPI-1.0.0.jar \
  DialogAPI-Skript-1.0.0.jar \
  Oathbound-1.0.0.jar \
  Wayfinder-1.0.0.jar
```

On Windows PowerShell:

```powershell
Get-FileHash DialogAPI-1.0.0.jar, DialogAPI-Skript-1.0.0.jar, Oathbound-1.0.0.jar, Wayfinder-1.0.0.jar -Algorithm SHA256
```

Release CI builds with `./gradlew testAll testPaper26All verifyAbi stageDist --no-daemon`. `testAll` runs the Paper 1.21.11 test suite on JDK 21, `testPaper26All` runs the suite on JDK 25 against Paper `26.3.build.277-stable` using the exact compiled universal Java 21 JAR, and `verifyAbi` parses every JAR with `java.lang.classfile` to require class file major version `65` and resolves all external classes, fields, and methods against the Paper 26.3 / Adventure 5.2.0 target classpath.

## Security controls

- **Per-menu command access control.** YAML menus accept top-level `permission:` and `command-openable:` (alias `public:`) keys. YAML menus default to `command-openable: true`. Java menus registered with `MenuOptions` default to `command-openable: false` unless explicitly opted in. `/dialogapi open` and tab completion enforce these rules through `DialogEngine.canOpenViaCommand`; senders with `dialogapi.admin` bypass them.
- **Click rate limiting.** `clicks.min-interval-ms` in `plugins/DialogAPI/config.yml` defaults to `50` milliseconds and drops rapid non-close clicks per player inside the interval. An exact `close` action always bypasses the limiter so ESC and close buttons are never dropped. Values `<= 0` disable rate limiting.
- **Native fallback action allowlists.** `FallbackRenderer.renderFallbackView` returns a `DialogEngine.FallbackView` containing the dialog and the exact `allowedActions` set rendered by that fallback. Click actions from fallback sessions are rejected unless present in the set. Legacy `renderFallback` implementations yield an empty allowlist, so undeclared fallback clicks are denied.
- **Action whitelist for rendered UI.** For YAML menus and pixel-rendered Java menus, `DialogEngine.handleClickAction` checks the clicked action against the active session's `PixelCanvas.allowedActions()` before running built-in actions, so modified clients cannot forge `command:` or `console:` payloads.
- **Skript asset path confinement.** DialogAPI-Skript confines script asset path resolution to allowed script/asset directories and rejects paths containing `..` traversal segments or resolving through symbolic links. Raw pack destination paths are also validated with `PackIO.validateZipPath` so they cannot escape the resource pack root.
- **Skript native fallback hardening.** The Skript `NativeFallback` evaluates element `when:` conditions before rendering text and hitbox actions and enforces the fallback action allowlist, matching the core `FallbackView` model.
- **Clean addon lifecycle.** DialogAPI-Skript unregisters its asset source, menus, callbacks, and prewarmers on disable or unload. Core plugins can release every registration they own with `DialogEngine.unregisterAll(Plugin owner)`.
- **Pack output hygiene.** Pack compilation writes deterministic content-addressed archives and prunes stale `<40-hex>.zip` files in `plugins/DialogAPI/pack/` while preserving `dialogapi-pack.zip` and unrelated files.

## Reporting a vulnerability

Do not open a public issue for a security vulnerability. Report it privately through GitHub Security Advisories on this repository, or contact the repository owner directly.

Include the affected plugin version, Paper version, Java version, and any relevant server log excerpt.
