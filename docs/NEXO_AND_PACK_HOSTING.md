# Nexo integration and pack hosting

DialogAPI compiles built-in icons, tile and map sprites, drop-in PNG files, plugin sprite sheets, animated strip frames, sparse `y<N>.json` fonts, and dual-version GLSL shader overlays into one deterministic ZIP file written to `plugins/DialogAPI/pack/<sha1>.zip` and `plugins/DialogAPI/pack/dialogapi-pack.zip`. The single universal Java 21 JAR and its pack layout are shared across Paper 1.21.11 through 26.4 and by companion plugins such as Oathbound and Wayfinder that register assets through DialogAPI. Shader overlay partitions come from `ShaderOverlayRegistry` / `ShaderOverlaySpec` (`oath_v75` and `oath_v97` are built-in).

Delivery to players runs through a pluggable `PackHost` (`dev.kowa.dialogapi.pack.host.PackHost`) configured by `pack.hosting` in `plugins/DialogAPI/config.yml`. `DialogEngine` keeps a registry of `PackHostFactory` entries keyed by normalized ID: the built-in hosts (`nexo`, `embedded`, `external`, and `none`) populate the same registry, and plugins can add custom hosts with `registerPackHost(id, factory)` (or the `Plugin owner` overload) and remove them with `unregisterPackHost(id)` or `unregisterAll(owner)`. `pack.hosting: auto` selects `nexo` when Nexo is enabled, otherwise `embedded`.

## Hosting modes

| Mode | Active `PackHost` | Starts HTTP server | Sends pack on join | `defaultAssumedLoaded()` | Behavior |
| --- | --- | :---: | :---: | :---: | --- |
| `auto` (default) | `NexoPackHost` if Nexo is enabled, else `HttpPackHost(embedded=true)` | Only when Nexo is absent | Only when Nexo is absent | `true` for Nexo, `false` for HTTP | Merges into Nexo 1.30+ when installed, otherwise serves over built-in HTTP |
| `nexo` | `NexoPackHost`, falling back to `HttpPackHost(embedded=true)` with a warning if Nexo is absent | Fallback only | Handled by Nexo | `true` | Forces Nexo pack merging |
| `embedded` | `HttpPackHost(embedded=true)` | Yes | Controlled by `pack.send-on-join` | `false` | Runs DialogAPI's built-in virtual-thread HTTP server |
| `external` | `HttpPackHost(embedded=false)` | No | Controlled by `pack.send-on-join` | `false` | Sends `pack.url` with `{sha1}` substituted without opening an HTTP port |
| `none` | `DisabledPackHost` | No | No | `true` | Exports ZIPs to `plugins/DialogAPI/pack/` only for manual hosting |

Under `embedded` and `external`, DialogAPI tracks `PlayerResourcePackStatusEvent` for its deterministic pack UUID and waits for `SUCCESSFULLY_LOADED` before treating the pack as active, so players who decline see a plugin's native fallback dialog. Under `nexo`, Nexo manages pack delivery, including Paper configuration-phase sends before `PlayerJoinEvent`, so DialogAPI assumes the pack is loaded unless a failure or decline event arrives for Nexo's pack UUID. Under `none`, `DisabledPackHost.matchesPackUuid()` returns `false` so pack status events from other plugins never flip a manually merged pack to unloaded.

## Automatic Nexo 1.30+ integration

`DialogAPI` declares `softdepend: [Nexo]` in `plugin.yml`. When `pack.hosting` is `auto` or `nexo` and `Bukkit.getPluginManager().isPluginEnabled("Nexo")` is `true`, `NexoPackHost` handles pack delivery.

### Startup and merging flow

1. **Idempotent listener lifecycle.** During tick-1 `finalizeStartup()`, `DialogEngine.rebuildInternal()` resolves the configured host ID through the `PackHost` registry and compares it with the active host ID so reloads reuse the existing host without creating throwaway instances. `NexoPackHost` registers its Bukkit listeners inside `start(...)` using an `AtomicBoolean` guard and unregisters them in `stop()`:
   - `NexoPostPackGenerateEvent` at `EventPriority.HIGH`
   - `NexoPackFinishedEvent` to record the latest Nexo pack hash
   - `NexoPackUploadEvent` to record the latest uploaded Nexo pack hash
2. **Thread-safe startup handshake.** If Nexo triggers `NexoPostPackGenerateEvent` before tick-1 `finalizeStartup()`, `onNexoPostPackGenerate` checks `Bukkit.isPrimaryThread()` before invoking `ensurePackBuilt.get()` so Bukkit APIs are never called off the main thread. If Nexo finished building before `finalizeStartup()`, `NexoPackHost.start()` sees `gen.builtPack() != null && !merged.get()` and calls `gen.regeneratePack()` once.
3. **ZIP entry ordering.** `PackIO.toZip()` writes `pack.mcmeta` as ZIP entry 0 before all sorted assets. Nexo's `event.addResourcePack(File)` uses `team.unnamed.creative`'s streaming `MinecraftResourcePackReader`, which reads `pack.mcmeta` first to recognize `oath_v75/` and `oath_v97/` as `Overlay` containers rather than root `unknownFiles`.
4. **Metadata preservation and overlay deduplication.** Inside `onNexoPostPackGenerate`, `NexoPackHost.mergePreservingMetadata(...)` snapshots every existing `MetadataPart` (`PackMeta`, `FilterMeta`, `LanguageMeta`, `SodiumMeta`, `OverlaysMeta`), Nexo's `pack.png` `icon`, and existing `Language` translation maps before calling `event.addResourcePack(zip.toFile())`. After merging, it restores all base non-overlay metadata parts, keeps `packMeta` and any non-null `icon`, merges missing language keys without overwriting existing ones, and unions `OverlaysMeta` entries deduplicated by `directory`. Repeated `/dialogapi reload` runs never duplicate `oath_v75` or `oath_v97` and never overwrite your server's Nexo description or format range.
5. **Single join prompt.** `NexoPackHost.sendsOnJoinExternally()` returns `true`, so `DialogApiPlugin.onJoin` skips sending a second pack prompt. `matchesPackUuid(UUID)` checks `NexoPlugin.instance().packServer().packInfo().id()` to match status events accurately.

### Commands with Nexo

- `/dialogapi reload` rebuilds DialogAPI's staged ZIP, clears `merged`, and calls `NexoPlugin.instance().packGeneratorOrNull().regeneratePack()`.
- `/dialogapi pack` calls `NexoPack.sendPack(player)`.
- `/dialogapi perf` prints `Host: Nexo (merged, hash <8-char>)` once Nexo builds or uploads the merged pack.

## Embedded HTTP server

When Nexo is absent or `pack.hosting` is set to `embedded`, `HttpPackHost` starts a `com.sun.net.httpserver.HttpServer` backed by Java 21 virtual threads (`Executors.newVirtualThreadPerTaskExecutor()`).

### Configuration

```yaml
pack:
  hosting: auto                                      # Uses embedded HTTP when Nexo is absent
  url: "http://play.example.com:8765/{sha1}.zip"     # Public URL sent to Minecraft clients
  bind: "0.0.0.0"                                    # Local network interface to bind
  port: 8765                                         # Local TCP listening port
  send-on-join: true                                 # Push pack on PlayerJoinEvent
  prompt-message: "Load the DialogAPI custom UI resource pack"
```

Replace `127.0.0.1` in `pack.url` with your server's public IP, domain, or reverse-proxy URL. DialogAPI substitutes `{sha1}` with the pack's 40-character lowercase SHA-1 hex digest.

### HTTP routes, caching, and headers

- Both HTTP `handle()` and `sendToPlayer()` read a single `volatile PackSnapshot(BuiltPack, UUID, String)` so concurrent reloads never pair mismatched ZIP bytes with an old ETag or UUID. Reloads with unchanged `bind` and `port` swap the snapshot in memory without re-binding the TCP socket.
- `/<sha1>.zip` serves the content-addressed immutable pack ZIP (recommended for `pack.url`).
- `/dialogapi-pack.zip` serves a mutable alias pointing to the latest built pack.
- Any other path returns `404 Not Found`. An uninitialized host returns `503 Service Unavailable`.
- Method validation runs before `If-None-Match`. `GET` and `HEAD` return `200 OK`; any other method returns `405 Method Not Allowed` with `Allow: GET, HEAD`.
- Responses set `Content-Type: application/zip`, `ETag: "<sha1>"`, `Cache-Control: public, max-age=31536000, immutable` on `/<sha1>.zip`, and `Cache-Control: no-cache` on `/dialogapi-pack.zip`.
- `If-None-Match` accepts exact quoted ETags, weak `W/"<sha1>"` ETags, comma-separated ETag lists, and `*`, returning `304 Not Modified` with an empty body on match.
- `sendToPlayer` calls `player.setResourcePack(packUuid, resolvedUrl, sha1Bytes, prompt, false)` with a deterministic UUID derived from `dialogapi:<sha1>`, so players who decline receive native fallback dialogs.

### Firewall and reverse proxy setup

- For direct hosting, open TCP port `8765` (or your configured `pack.port`) and set `pack.url: "http://<public-ip>:8765/{sha1}.zip"`.
- Behind Nginx or Caddy over HTTPS, set `pack.bind: "127.0.0.1"`, set `pack.url: "https://packs.example.com/{sha1}.zip"`, and proxy traffic to `127.0.0.1:8765`:
  ```nginx
  server {
      listen 443 ssl http2;
      server_name packs.example.com;

      location / {
          proxy_pass http://127.0.0.1:8765;
          proxy_set_header Host $host;
      }
  }
  ```

## External and CDN hosting

Use `pack.hosting: external` when you upload DialogAPI's pack to S3, Cloudflare R2, GitHub Releases, or another web server:

1. Set `pack.hosting` and `pack.url` in `plugins/DialogAPI/config.yml`:
   ```yaml
   pack:
     hosting: external
     url: "https://cdn.example.com/packs/{sha1}.zip"
     send-on-join: true
   ```
2. Start the server or run `/dialogapi reload` to write `plugins/DialogAPI/pack/<sha1>.zip` and `plugins/DialogAPI/pack/dialogapi-pack.zip`. Staging also prunes stale `<40-hex>.zip` archives from `plugins/DialogAPI/pack/`, preserving the current content-addressed archive, `dialogapi-pack.zip`, and unrelated files.
3. Upload `plugins/DialogAPI/pack/<sha1>.zip` to your CDN at the matching path. `PackIO.toZip()` uses a timezone-independent fixed DOS local timestamp (`LocalDateTime.of(2025, 1, 1, 0, 0, 0)`), sorted `TreeMap` ordering, and `pack.mcmeta` first, so identical inputs always yield the same SHA-1 across every JVM timezone.

## Manual merging

Set `pack.hosting: none` if you distribute resource packs outside DialogAPI, such as through Velocity, `server.properties`, or a custom pack pipeline:

```yaml
pack:
  hosting: none
```

- DialogAPI writes `plugins/DialogAPI/pack/dialogapi-pack.zip` and `<sha1>.zip` on startup and on `/dialogapi reload`, pruning stale 40-hex-char archives.
- No HTTP server starts and no pack prompt is sent on join (`sendsOnJoinExternally() == true`, `defaultAssumedLoaded() == true`, `matchesPackUuid(...) == false`).
- When merging into another pack manually, keep both overlay directories (`oath_v75/` and `oath_v97/`) and their `overlays.entries` block in `pack.mcmeta`.
