# Formal invariants, proofs, and counterexample audit

This document formalizes the layout, font, shader, caching, concurrency, HTTP, Nexo merge, access-control, lifecycle, dialog-input, native hitbox interaction, structural fingerprinting, Java 21 ABI, and Phase 3 rendering primitives/composer/condition-AST invariants of DialogAPI (`dialogapi/`), Oathbound (`addons/oathbound/`), Wayfinder (`addons/wayfinder/`), and DialogAPI-Skript (`addons/DialogAPI-Skript/`) for Paper 1.21.11 through 26.4 (pack formats `75` to `104`) and Nexo 1.30+. Sections 1 through 15 each pair with a seeded property-based test (`PT-01` through `PT-14`) in the test suite invoked by `./gradlew testAll testPaper26All verifyAbi`; Sections 16 through 18 formalize Phase 2 input security, structural fingerprinting, and Java 21 ABI guarantees verified by the same test suites and `:verifyAbi`; Section 20 formalizes Phase 3 extensions for HiDPI scaled sprites, 9-slice panels, smooth bars, wrapped text and micro truncation, composable `SubCanvas`, navigation/placeholder plumbing, and `Condition` AST DoS bounds, verified by `PT-16` and the extended `FontSimulator` scaled-bitmap advance model.

Run the universal verification command `./gradlew testAll testPaper26All verifyAbi --no-daemon`: `testAll` runs every module on the JDK 21 toolchain against Paper 1.21.11, `testPaper26All` runs every module on JDK 25 against Paper `26.3.build.277-stable` using the exact compiled universal Java 21 JAR, and `verifyAbi` requires class file major version `65` and resolves external references against the Paper 26.3 / Adventure 5.2.0 classpath. The suite includes `LiveAndAnimationPropertiesTest` for `DialogAnimations`, animated YAML menus, built-in tile and map sprites, tile-grid drawing, and live session lifecycle, `WayfinderMapPropertiesTest` for Wayfinder map rendering and waypoint behavior, and the Phase 3 property test `PT-16` with an extended `FontSimulator` that models Mojang's scaled `BitmapProvider` glyph advances, alongside the property tests cited below.

## Contents

1. [Canvas geometry and non-wrap bound](#1-canvas-geometry-and-non-wrap-bound)
2. [SpaceFont binary completeness, minimality, and overflow safety](#2-spacefont-binary-completeness-minimality-and-overflow-safety)
3. [PixelCanvas cursor X conservation induction](#3-pixelcanvas-cursor-x-conservation-induction)
4. [Zero breakable ASCII spaces and line-splitting immunity](#4-zero-breakable-ascii-spaces-and-line-splitting-immunity)
5. [Inline space-run fusion safety](#5-inline-space-run-fusion-safety)
6. [Mojang bitmap font ascent and height condition](#6-mojang-bitmap-font-ascent-and-height-condition)
7. [Private Use Area injectivity and range bounds](#7-private-use-area-injectivity-and-range-bounds)
8. [Last-painter-wins hit-test soundness](#8-last-painter-wins-hit-test-soundness)
9. [Multi-version overlay partition, Mojang `PackFormat` codec, and GLSL contracts](#9-multi-version-overlay-partition-mojang-packformat-codec-and-glsl-contracts)
10. [Orthographic projection proof for `isDummyFooterCorner`](#10-orthographic-projection-proof-for-isdummyfootercorner)
11. [Text normalization, `truncate`, and `wrap` termination and width bounds](#11-text-normalization-truncate-and-wrap-termination-and-width-bounds)
12. [OathboundMenu cache key injectivity and pre-warm eviction immunity](#12-oathboundmenu-cache-key-injectivity-and-pre-warm-eviction-immunity)
13. [HTTP `PackSnapshot` atomicity and RFC 9110 semantics](#13-http-packsnapshot-atomicity-and-rfc-9110-semantics)
14. [Nexo merge preservation, overlay deduplication, and listener lifecycle](#14-nexo-merge-preservation-overlay-deduplication-and-listener-lifecycle)
15. [Access control, click rate limiting, fallback allowlists, and pack-output hygiene](#15-access-control-click-rate-limiting-fallback-allowlists-and-pack-output-hygiene)
16. [Security, input validation, and action integrity](#16-security-input-validation-and-action-integrity)
17. [Structural fingerprinting and live-frame deduplication](#17-structural-fingerprinting-and-live-frame-deduplication)
18. [Universal Java 21 ABI compatibility](#18-universal-java-21-abi-compatibility)
19. [Counterexample and regression matrix](#19-counterexample-and-regression-matrix)
20. [Phase 3 rendering primitives, composer, and condition AST bounds](#20-phase-3-rendering-primitives-composer-and-condition-ast-bounds)

## 1. Canvas geometry and non-wrap bound

**Invariant (INV-01).** For every `PixelCanvas` with dimensions `(W, H)`:
$$1 \le W \le 992, \qquad 1 \le H \le 360 = \texttt{SpriteAtlas.MAX\_CANVAS\_HEIGHT}$$
and the compiled `DialogBody.plainMessage(component, maxWidth)` passes
$$M = \min(1024,\; W + 32) = W + 32 \le 1024.$$

**Proof.**
1. Paper's `DialogBody.plainMessage(Component, int width)` requires `width` in `[1, 1024]` and supplies `width` to Mojang's `MultiLineTextWidget` and `StringSplitter` wrap width.
2. Both `PixelCanvas.<init>` and `YamlMenu.load` reject any `W` outside `[1, 992]`. Therefore:
   $$33 \le W + 32 \le 992 + 32 = 1024 \implies \min(1024, W + 32) = W + 32.$$
3. By Theorem 3, every non-empty line emitted by `PixelCanvas.compile()` has total horizontal advance equal to `W` pixels.
4. Because `W < W + 32 = M` leaves 32 pixels of margin and every line contains zero breakable ASCII space characters (Theorem 4), Mojang's `StringSplitter` never triggers an automatic line break on any canvas line.
5. For Oathbound (`W = 680`, `H = 340`), `M = 712 <= 1024` and the line count is $\lfloor (340 - 1)/9 \rfloor + 1 = 38$, matching the 340-pixel vertical span (`37 * 9 + 7 = 340`). $\blacksquare$

## 2. SpaceFont binary completeness, minimality, and overflow safety

Let $B = 11$, $P_b = \text{U+E000} + b$ with advance $+2^b$, and $N_b = \text{U+E020} + b$ with advance $-2^b$ for $b \in \{0, 1, \dots, 10\}$. Define the domain $D = [-2047, +2047] = [-(2^{11} - 1),\; +(2^{11} - 1)]$.

**Theorem (INV-02).**
1. **Completeness.** For every $dx \in D$, `DialogFonts.space(dx)` produces a string $E(dx)$ whose sum of glyph advances in `dialogapi:space`, `t0..t8`, `m0..m8`, and `y0..y359` equals $dx$.
2. **Single-sign minimality.** For $dx \ne 0$, $E(dx)$ uses glyphs of one sign in descending bit order $b_1 > b_2 > \dots > b_k$, with length $|E(dx)| = \operatorname{popcount}(|dx|) \le 11$. No same-sign representation using $\{ \pm 2^b : 0 \le b < 11 \}$ can be shorter.
3. **Overflow safety.** For every 32-bit integer $dx \notin D$, including `Integer.MIN_VALUE` ($-2^{31}$), $-2048$, and $+2048$, `DialogFonts.space(dx)` throws `IllegalArgumentException`.

**Proof.**
1. *Completeness and uniqueness.* Every integer $n \in [0, 2^{11} - 1]$ has a unique binary expansion $n = \sum_{b=0}^{10} \beta_b 2^b$ with $\beta_b \in \{0, 1\}$. For $dx = 0$, $E(0) = \varepsilon$ has sum $0$. For $dx > 0$, `encodeSpace` emits $P_b$ for each bit $\beta_b = 1$ in descending order $b = 10, \dots, 0$, yielding advance $\sum \beta_b (+2^b) = +dx$. For $dx < 0$, $n = -dx \in [1, 2047]$ is exact without overflow because $dx \ge -2047 > -2^{31}$, emitting $N_b$ with advance $\sum \beta_b (-2^b) = -n = dx$.
2. *Single-sign minimality.* Suppose a multiset of same-sign basis elements $\{2^{b_i}\}$ sums to $n = |dx|$ with fewer than $\operatorname{popcount}(n)$ terms. Merging any duplicate pair $2^b + 2^b = 2^{b+1}$ decreases the term count until all exponents are distinct, producing a distinct-bit expansion of $n$ with fewer than $\operatorname{popcount}(n)$ terms. That contradicts uniqueness of binary representation.
3. *Table equivalence.* For $dx \in [-1024, +1024]$, `SPACE_TABLE[dx + 1024]` stores `encodeSpace(dx)` directly in `DialogFonts.<clinit>`.
4. *Overflow guard (`BUG-05`).* In Java two's-complement arithmetic, `Math.abs(Integer.MIN_VALUE) == Integer.MIN_VALUE < 0 < 2048`. The naive check `Math.abs(dx) >= (1 << 11)` evaluates to `false` on `Integer.MIN_VALUE`, and `encodeSpace` sees all low 11 bits of `0x80000000` equal to zero, returning `""` instead of throwing. Replacing the guard with `dx <= -(1 << BITS) || dx >= (1 << BITS)` evaluates `-2147483648 <= -2048` as `true` without negation, throwing `IllegalArgumentException` for every $dx \notin [-2047, 2047]$. $\blacksquare$

Verified over all 4,095 valid values and out-of-range sentinels in `CanvasAndFontPropertiesTest.pt09_exhaustiveSpaceFontCompletenessMinimalityAndOverflowRejection`.

## 3. PixelCanvas cursor X conservation induction

**Theorem (INV-03).** Let $L_i$ be any non-empty line (`lines[i].used == true`) of a compiled `PixelCanvas(atlas, W, H)`. After `L_i.finish(W)` completes, Minecraft's horizontal cursor on line $i$ equals $W$ pixels, and every sprite, hitbox, text run, wrapped text line, player head, and atlas sprite starts at its target coordinate $x$. Player heads drawn with `drawPlayerHead` and atlas sprites drawn with `drawAtlasSprite` emit an Adventure `ObjectComponent` on line $\lfloor y / \texttt{DialogFonts.LINE\_HEIGHT} \rfloor$ (`LINE_HEIGHT = 9`) and advance the cursor by exactly `OBJECT_ADVANCE = 8` pixels. Phase 3 primitives preserve this invariant: 9-slice panels and smooth bars emit ordinary sprite draws with computed advances; wrapped text/micro emit one `TextDraw` per wrapped line at `y + i * lineHeight`; and every `SubCanvas` forwards translated coordinates to the root canvas without altering line width or advance accounting.

**Proof by induction on calls to `Line.emit`, `Line.emitObject`, and `Line.moveTo`.**

Maintain the loop invariant $\mathcal{I}$. Let $C_{\text{sim}}$ be the cumulative pixel advance of all Adventure `Component` nodes appended to `out` plus all glyphs buffered in `run`. Then $C_{\text{sim}} = \texttt{cursor}$.

- **Base case.** Initially `out` is empty, `run` is empty, and `cursor = 0`, so $C_{\text{sim}} = 0 = \texttt{cursor}$.
- **Inductive step for `moveTo(targetX)`.** Let $dx = \texttt{targetX} - \texttt{cursor}$.
  - If $dx = 0$, no glyphs emit and `cursor` is unchanged, so $\mathcal{I}$ holds.
  - If $dx \ne 0$ and `!run.isEmpty() && !bold && click == null && hover == null`, `DialogFonts.space(dx)` appends to `run`. Every font emitted by `PixelCanvas` (`y*`, `t*`, `m*`, `space`) embeds `SPACE_PROVIDER_JSON`, so `DialogFonts.space(dx)` advances the cursor by $dx$ (Theorem 2). Thus $C'_{\text{sim}} = C_{\text{sim}} + dx = \texttt{targetX} = \texttt{cursor}'$.
  - Otherwise, `flush()` transfers `run` to `out` without changing $C_{\text{sim}}$, then appends `Component.text(DialogFonts.space(dx), SPACE_STYLE)`, advancing $C_{\text{sim}}$ by $dx$ to $\texttt{targetX} = \texttt{cursor}'$.
- **Inductive step for `emit(chars, adv, x, ...)`.** The precondition requires `adv` to equal the sum of Mojang advances of `chars` under `(font, bold)`:
  - For sprites and hitboxes, `adv = SpriteAtlas.computeAdvance(img) = rightmostOpaqueX + 2`, or `1` when all pixels have alpha `0`, matching Mojang's `BitmapProvider.getActualGlyphWidth`.
  - For non-bold text and micro text, `s` passes through `normalizeText` or `normalizeMicroText`, each `' '` becomes `DialogFonts.space(sp)`, and each printable glyph adds `charWidth(ch, false)` or `microCharAdvance(ch)`.
  - For bold text, each non-space word adds `measure(w, true) = sum(base(c) + 1)`, matching Minecraft's +1px bold bitmap advance while keeping space jumps outside bold spans.
  - On the fused same-style path, either $dx = 0$ or `!bold && click == null && hover == null` appends `DialogFonts.space(dx)` and `chars`, moving $C_{\text{sim}}$ to `x + adv = cursor'`.
  - On the style-change path, `moveTo(x)` moves $C_{\text{sim}}$ to `x`, `flush()` preserves $C_{\text{sim}}$, and buffering `chars` sets $C'_{\text{sim}} = x + \texttt{adv} = \texttt{cursor}'$.
- **Inductive step for `emitObject(obj, adv, x)`.** Each `ObjectDraw` recorded by `drawPlayerHead` or `drawAtlasSprite` is emitted by `PixelCanvas.compile()` on line $i = \lfloor y / 9 \rfloor$ with `adv = OBJECT_ADVANCE = 8`. `moveTo(x)` brings $C_{\text{sim}} = \texttt{cursor} = x$ by the previous step; `flush()` transfers `run` to `out` without changing $C_{\text{sim}}$; appending the `ObjectComponent` `obj` advances $C_{\text{sim}}$ by the fixed 8 px object advance; and `cursor += adv` sets $\texttt{cursor}' = x + 8 = C'_{\text{sim}}$. Thus $\mathcal{I}$ holds.
- **Termination.** `finish(W)` calls `moveTo(W)` and `flush()`. That empties `run` and sets $C_{\text{sim}} = W$. Because `lines[lastLine]` is marked `used = true`, the final line spans width `W` and anchors the dialog width to `(W, H)`. $\blacksquare$

Verified by Minecraft font JSON and PNG simulation across 1,440 Oathbound states and 1,000 seeded fuzzed canvases in `CanvasAndFontPropertiesTest` and `OathboundUiPropertiesTest`; the extended `FontSimulator` models `ObjectComponent` nodes on line `y / DialogFonts.LINE_HEIGHT` with exact `OBJECT_ADVANCE = 8` px advance, scaled `BitmapProvider` glyph advances for HiDPI standalones/9-slice pieces/smooth-bar strips/wrapped text, and cursor conservation (`PT-16`).

## 4. Zero breakable ASCII spaces and line-splitting immunity

**Invariant (INV-04).** For every compiled `Component c = canvas.compile()`:
$$\texttt{PlainTextComponentSerializer.plainText().serialize(c)} \cap \{\text{U+0020}, \text{U+000D}, \text{U+0009}\} = \emptyset.$$

**Proof.**
1. Sprites and hitboxes emit only PUA codepoints in `U+E100..U+F8FF`, and cursor jumps emit only PUA codepoints in `U+E000..U+E02A`.
2. Text and micro strings pass through `DialogFonts.normalizeText` or `DialogFonts.normalizeMicroText`, which drop every control character `c < 32 || c == 127`, removing `\r`, `\t`, and `\n` from inline text.
3. In `PixelCanvas.compile()`, non-bold text replaces every `' '` (U+0020) with `DialogFonts.space(sp)` (`U+E002` for 4px vanilla space, `U+E001 U+E000` for 3px micro space). Bold text skips `' '` runs by incrementing `curX += sp` and emitting only non-space tokens via `moveTo(curX)`.
4. `drawPlayerHead` and `drawAtlasSprite` emit `Component.object(...)` nodes (`ObjectComponent`) through `Line.emitObject`; these carry structured `ObjectContents` (player head or atlas sprite data) rather than literal text content and contribute zero U+0020, U+000D, or U+0009 characters.
5. Phase 3 text additions preserve normalization: `drawWrappedText` and `drawWrappedMicro` pass lines produced by `DialogFonts.wrap`/`wrapMicro` (which call `normalizeText`/`normalizeMicroText` and split on `\n` before emission) through `drawText`/`drawMicro`, so spaces again emit only SpaceFont advancements. 9-slice pieces, smooth-bar strips, and `SubCanvas` draws emit sprites/objects/text exclusively through the same `emit`/`emitObject` paths.
6. Only explicit `Component.newline()` separators appear between the `lastLine + 1` rows. No U+0020 character enters the compiled component tree. $\blacksquare$

Verified by the extended `FontSimulator`, which confirms `ObjectComponent` node emission on line `y / DialogFonts.LINE_HEIGHT`, exact `OBJECT_ADVANCE = 8` px advance, zero ASCII space characters in compiled canvases containing player heads, atlas sprites, wrapped text/micro, smooth bars, 9-slice panels, and `SubCanvas` output (`PT-16`).

## 5. Inline space-run fusion safety

**Invariant (INV-05).** `PixelCanvas.Line` fuses a horizontal cursor jump `DialogFonts.space(dx)` into the active `run` buffer only when `!bold && click == null && hover == null`. `Line.emitObject` always flushes the active `run` before emitting an `ObjectComponent`, so `ObjectComponent`s are never fused with space runs. Every hit entry, including `HoverEvent.showItem` and native `ClickEvent`s (`open_url`, `copy_to_clipboard`, `suggest_command`), preserves its own isolated styled component.

**Proof.**
1. *Why `click == null && hover == null` is required.* Minecraft computes a component's interactive bounding box from the union of glyph boxes inside that styled `Component`. Appending `DialogFonts.space(dx)` inside a clickable hitbox component would stretch its click box across `[x_hit + adv_hit, x_next]` and trigger the wrong action on neighboring widgets. Flushing before `moveTo` isolates every `ClickEvent` and `HoverEvent` to its single hitbox glyph. This applies equally to text tooltips (`HoverEvent.showText`), item hovers (`HoverEvent.showItem` from `addItemHitbox` / `itemHoverEvent`), and native client clicks (`HitClick.OpenUrl` -> `ClickEvent.openUrl`, `HitClick.CopyToClipboard` -> `ClickEvent.copyToClipboard`, `HitClick.SuggestCommand` -> `ClickEvent.suggestCommand`): each `HitEntry` carries a non-null click and optional hover, so both `emit` and `moveTo` flush before and after the hitbox glyph rather than fusing a cursor jump into the styled component.
2. *Why `!bold` is required.* Bold styling alters bitmap glyph advance behavior in Minecraft's `Font.StringRenderOutput`. Flushing bold runs before `SPACE_STYLE` guarantees space glyphs always render with `bold = false` and exact advance `dx`.
3. *Why plain fusion is sound.* Every font (`y*`, `t*`, `m*`) includes the same `SPACE_PROVIDER_JSON` (`U+E000..U+E02A`), and space glyphs draw no pixels so `color` and `shadow` have no visual effect on them.
4. *Why `ObjectComponent` isolation is sound.* `Line.emitObject(obj, OBJECT_ADVANCE, x)` calls `moveTo(x)` and then `flush()` before `out.append(obj)`. Any buffered text or space run is therefore finalized into its own styled component before the object is appended; after appending, `run` is empty and the cursor advances by exactly `OBJECT_ADVANCE = 8`. A following `moveTo` or `emit` starts a fresh run, so player heads and atlas sprites can neither fuse into nor stretch an adjacent space run or click/hover bounding box.
5. *Why Phase 3 primitives preserve isolation.* Smooth bars, 9-slice pieces, and `SubCanvas`-translated draws emit non-interactive sprite draws or ordinary text runs through the same `emit` path; wrapped text lines are separate `drawText`/`drawMicro` records that use the same per-word/per-glyph space policy, and hitboxes drawn through a `SubCanvas` still carry non-null click/hover entries and therefore always flush before `moveTo`. $\blacksquare$

## 6. Mojang bitmap font ascent and height condition

**Theorem (INV-06).** Every bitmap font provider written to `assets/dialogapi/font/*.json` satisfies Mojang's loading requirement:
$$\texttt{ascent} \le \texttt{height}.$$

**Proof.**
Minecraft's `BitmapProvider.Definition` codec rejects any provider where `ascent > height` and fails the entire font file. Check all three provider groups:
1. **Text and micro fonts (`t0..t8`, `m0..m8`).** `DialogFonts.checkShift(s)` enforces $s \in [0, 8]$, `height = 8`, and `ascent = 7 - s <= 7 < 8 = height`.
2. **Packed icon sheets (`sprites_8`, `sprites_16`, `sprites_24` in `y<N>.json`).** `SpriteAtlas.requireValidY(y)` enforces $y \in [0, 359]$, `height` is in `{8, 16, 24}`, and `ascent = 7 - y <= 7 < 8 <= height`.
3. **Standalone sprites, bars, and hitboxes in `y<N>.json`.** `SpriteAtlas.registerStandalone` sets `cellH = Math.max(8, h)` and pads any image with $h < 8$ (such as a 1px divider) to `cellH = 8`. Since $y \ge 0$, `ascent = 7 - y <= 7 < 8 <= cellH = height`.
4. **Phase 3 scaled sprites, 9-slice pieces, and smooth-bar strips.** `registerStandaloneScaled` enforces `displayHeight` in `[1, 360]` and sets `cellH = Math.max(8, displayHeight)`, emitting `"height": cellH` even when `displayHeight < 8` or after source downsampling; hence `ascent = 7 - y <= 7 < 8 <= cellH`. 9-slice pieces used in `y<N>.json` are either icon-bucket sprites (cell `8`, `16`, or `24`, all $\ge 8$) or standalones padded by `registerStandalone` to `cellH = max(8, pieceHeight)`. Smooth-bar strips `px_*` are registered with `registerIcon`, whose cells are `8`, `16`, or `24`, all $\ge 8$. In every case `ascent <= height` holds.

Conversely, `y = -2` would emit `ascent = 9 > 8`, and an unpadded 1px sprite at `y = 0` would emit `ascent = 7 > 1`, both rejected by Mojang's loader. Enforcing `y >= 0`, `s >= 0`, and `cellH = max(8, h_or_displayHeight)` is therefore necessary and sufficient for Phase 3 providers too. $\blacksquare$

## 7. Private Use Area injectivity and range bounds

**Invariant (INV-07).** All custom glyphs lie in disjoint subsets of the BMP Private Use Area `U+E000..U+F8FF`:

| Subsystem | Codepoint range | Capacity | Purpose |
| :--- | :--- | ---: | :--- |
| `DialogFonts` positive spaces | `U+E000 .. U+E00A` | 11 | $+2^0 \dots +2^{10}$ px |
| `DialogFonts` negative spaces | `U+E020 .. U+E02A` | 11 | $-2^0 \dots -2^{10}$ px |
| `SpriteAtlas` icons and standalones | `U+E100 .. U+F8FF` | 6,144 | Packed icons, panels, bars, hitboxes |

**Proof.**
1. `0xE00A < 0xE020` and `0xE02A < 0xE100`, so space glyphs and sprite glyphs never collide.
2. In `SpriteAtlas`, `allocCodepoint(id)` checks `id != null && !id.isBlank()`, rejects duplicate IDs (`!byId.containsKey(id)`) before incrementing `nextCodepoint`, and rejects `nextCodepoint > 0xF8FF` with `IllegalStateException` before overflowing into `U+F900+`.
3. Starting at `0xE100` and incrementing by 1 per accepted sprite makes $\text{id} \mapsto \text{codepoint}$ injective into `[0xE100, 0xF8FF]`. $\blacksquare$

## 8. Last-painter-wins hit-test soundness

**Invariant (INV-08).** Let hit regions be added in order $R_0, R_1, \dots, R_{k-1}$ where $R_i = [x_i, x_i + w_i) \times [y_i, y_i + h_i)$ with action $a_i$. For any pixel $(px, py)$, `PixelCanvas.hitTest(px, py)` returns $a_j$ for the largest index $j$ with $(px, py) \in R_j$, or `null` if none contains $(px, py)$.

**Proof.**
1. `PixelCanvas.compile()` emits `hitRegions` onto line 0 in insertion order $R_0, R_1, \dots, R_{k-1}$.
2. In Minecraft's `GuiGraphics` and `StringWidget` click resolution, later glyphs paint over earlier glyphs and win overlapping clicks.
3. `PixelCanvas.hitTest` iterates `for (int i = hitRegions.size() - 1; i >= 0; i--)` and returns the first half-open match `[x, x + w) x [y, y + h)`. Half-open intervals partition adjacent boxes `[x, x+w)` and `[x+w, x+2w)` without double-matching shared edges. $\blacksquare$

## 9. Multi-version overlay partition, Mojang `PackFormat` codec, and GLSL contracts

**Theorem (INV-09).** Let $\mathcal{F} = \{75, 76, \dots, 104\}$ be the target Minecraft resource-pack format range (`1.21.11` through `26.4`).
1. **Disjoint partition.** With $I_{75} = [75, 96]$ (`oath_v75`) and $I_{97} = [97, 104]$ (`oath_v97`):
   $$I_{75} \cap I_{97} = \emptyset, \qquad I_{75} \cup I_{97} = [75, 104] = \mathcal{F}, \qquad \forall f \notin \mathcal{F}: f \notin I_{75} \cup I_{97}.$$
   Every supported client loads one shader overlay and zero root shaders (`assets/minecraft/shaders/*` does not exist at the pack root).
2. **Mojang `PackFormat` compliance.** Because `min_format = 75 > 64`, Mojang's 1.21.9+ `PackMetadataSection` and `OverlayMetadataSection` codecs forbid `pack_format`, `supported_formats`, and overlay `formats`. `ResourcePackBuilder.buildPackMcmeta` writes only `min_format` and `max_format` in both `pack` and `overlays.entries[*]`.
3. **ZIP streaming order.** `PackIO.toZip()` writes `pack.mcmeta` as ZIP entry 0, followed by all remaining entries in lexicographical `TreeMap` order with fixed `LocalDateTime(2025, 1, 1, 0, 0, 0)` (`BUG-03`). Streaming readers (`unnamed-creative` and Nexo) parse `overlays` metadata before scanning `oath_v75/*` and `oath_v97/*`. Root `unknownFiles` stays empty, and SHA-1 digests match across timezones.
4. **GLSL ABI contracts.**
   - `oath_v75` (Minecraft 1.21.11 to 26.2, formats `75` to `96`): `#version 330`, `#moj_import <minecraft:globals.glsl>`, no `GL_ARB_separate_shader_objects`, no `layout(location = ...)`, and `DynamicTransforms` order `(ModelViewMat, ColorModulator, ModelOffset, TextureMat)`.
   - `oath_v97` (Minecraft 26.3 to 26.4, formats `97` to `104`): `#version 330`, `#extension GL_ARB_separate_shader_objects : require`, `#include <minecraft:globals.glsl>`, matching `layout(location = 0..2)` varyings between `position_tex_color.vsh` and `.fsh`, and `DynamicTransforms` order `(ModelViewMat, TextureMat, ColorModulator, ModelOffset)`.

Verified across all 8 option combinations, formats `60` to `120`, 4 timezones, and `unnamed-creative` parsing in `PackAndShaderPropertiesTest` (`PT-04` through `PT-08`).

## 10. Orthographic projection proof for `isDummyFooterCorner`

When `hide-footer` is `true`, `DialogEngine.compileCanvas` emits a centered `width = 2` empty `ActionButton` in `DialogType.notice(exit)` so Minecraft's dialog footer bar does not display a wide "Close" button. Both `oath_v75` and `oath_v97` `position_tex_color.vsh` execute:

```glsl
float isDummyFooterCorner(vec2 pos, mat4 proj) {
    if (proj[0][0] <= 0.0 || abs(proj[2][3]) > 0.001) return 0.0;
    float halfWidth = 1.0 / proj[0][0];
    float height = 2.0 / abs(proj[1][1]);
    if (abs(pos.x - halfWidth) > 2.5) return 0.0;
    if (pos.y < height - 34.0 || pos.y > height + 1.0) return 0.0;
    return 1.0;
}
```

**Theorem (INV-10).** Under Minecraft's GUI orthographic projection matrix, `oathHiddenFooter > 0.999` holds across every fragment of the centered `width = 2` dummy footer button and fails on all 3D perspective geometry and on normal GUI buttons (`width >= 6`).

**Proof.**
1. *Orthographic versus perspective discrimination.* Minecraft's 2D GUI pass constructs an orthographic projection over $[0, W_{\text{gui}}] \times [0, H_{\text{gui}}]$ with top-left origin:
   $$\text{ProjMat}_{\text{ortho}} = \begin{pmatrix} \frac{2}{W_{\text{gui}}} & 0 & 0 & -1 \\ 0 & -\frac{2}{H_{\text{gui}}} & 0 & 1 \\ 0 & 0 & -\frac{2}{f-n} & -\frac{f+n}{f-n} \\ 0 & 0 & 0 & 1 \end{pmatrix}.$$
   In GLSL column-major indexing `proj[col][row]`:
   - `proj[0][0]` $= \frac{2}{W_{\text{gui}}} > 0 \implies \texttt{halfWidth} = \frac{1}{\texttt{proj[0][0]}} = \frac{W_{\text{gui}}}{2}$.
   - `proj[1][1]` $= -\frac{2}{H_{\text{gui}}} \implies \texttt{height} = \frac{2}{|\texttt{proj[1][1]}|} = H_{\text{gui}}$.
   - `proj[2][3]` $= 0$. Any 3D perspective projection has `proj[2][3] = -1`, so `abs(proj[2][3]) > 0.001` returns `0.0` and never discards world geometry, signs, or entities.
2. *Dummy footer quad containment.* Minecraft centers the `notice` exit button at $x_{\text{center}} = \frac{W_{\text{gui}}}{2}$ inside the 33px bottom footer band $y \in [H_{\text{gui}} - 33,\; H_{\text{gui}}]$. For `width = 2`, all four vertices satisfy:
   $$x \in \left[\frac{W_{\text{gui}}}{2} - 1,\; \frac{W_{\text{gui}}}{2} + 1\right] \implies |x - \texttt{halfWidth}| \le 1.0 \le 2.5,$$
   and $y \in [H_{\text{gui}} - 33, H_{\text{gui}}] \subset [H_{\text{gui}} - 34, H_{\text{gui}} + 1]$. All four vertices evaluate `isDummyFooterCorner == 1.0`.
3. *Interpolation soundness.* Because `oathHiddenFooter` is `noperspective` and equals `1.0` at all four corners of the dummy quad, every interior fragment receives `1.0 > 0.999` and discards in `position_tex_color.fsh`. Any normal button (such as `width = 90` or `200`) has vertices at $|x - \texttt{halfWidth}| \ge 45 > 2.5$, yielding `0.0` at all four corners so zero fragments discard. $\blacksquare$

## 11. Text normalization, `truncate`, and `wrap` termination and width bounds

**Theorem (INV-11).** Let $\nu = \texttt{DialogFonts.normalizeText}$ and $\mu_b(s) = \texttt{DialogFonts.measure}(s, b)$.
1. **Glyph coverage and homomorphism.** Every character in $\nu(s)$ belongs to $\Sigma_{\text{ascii}} = [\text{U+0020}, \text{U+007E}] \cup \{\text{U+2219}\}$, a subset of `assets/ascii_rows.json` (`minecraft:font/ascii.png`). Moreover, $\nu(\nu(s)) = \nu(s)$ and $\mu_b(s) = \mu_b(\nu(s))$ for every Java `String s`.
2. **`truncate` width bound and idempotency.** For all $s$, $W \ge 0$, and $b \in \{\text{false}, \text{true}\}$:
   $$\mu_b(\texttt{truncate}(s, W, b)) \le W, \qquad \texttt{truncate}(\texttt{truncate}(s, W, b), W, b) = \texttt{truncate}(s, W, b).$$
3. **`wrap` termination, blank-line preservation, and width bound.** For all $s$, $W > 0$, and $b$:
   - `wrap(s, W, b)` terminates in $O(|s|)$ time.
   - Empty lines created by `\n` remain verbatim as `""` elements.
   - Whenever $W \ge \max_{c \in \Sigma_{\text{ascii}}} \texttt{charWidth}(c, b)$ (`7` normal, `8` bold), every output line $\ell \in \texttt{wrap}(s, W, b)$ satisfies $\mu_b(\ell) \le W$, including arbitrarily long unbreakable words.
4. **Micro truncation and wrapping (`truncateMicro`, `wrapMicro`).** Let $\nu_m = \texttt{normalizeMicroText}$ and $\mu_m(s) = \texttt{measureMicro}(s)$ using `microCharAdvance`. For all $s$, $W \ge 0$ for `truncateMicro`, and $W > 0$ for `wrapMicro`:
   - `truncateMicro(s, W)` returns `""` for $W \le 0$, otherwise normalizes micro text and obeys $\mu_m(\texttt{truncateMicro}(s, W)) \le W$ and idempotency $\texttt{truncateMicro}(\texttt{truncateMicro}(s, W), W) = \texttt{truncateMicro}(s, W)$, omitting `".."` when $W < \mu_m(\text{".."})$.
   - `wrapMicro(s, W)` terminates in $O(|s|)$ time, preserves blank lines from `\n`, uses `MICRO_SPACE = 3` between words, splits oversized words character by character, and every emitted line satisfies $\mu_m(\ell) \le W$ whenever $W$ is at least the widest micro glyph advance.

**Proof.**
1. `normalizeTextChar` keeps `[32..126] ∪ {'\u2219'}` unchanged, strips `< 32` and `127` to `0`, maps `·` and `•` to `\u2219`, maps an em dash and an en dash to `-`, maps curly quotes to ASCII quotes, and maps remaining codepoints to `?` in `[32..126]`. Since `charWidth` calls `normalizeTextChar` first, $\mu_b(s) = \sum \texttt{charWidth}(s_i, b) = \mu_b(\nu(s))$. `normalizeMicroText` similarly maps only to `MICRO_CHARS` plus supported symbols/spaces, so `measureMicro` is stable under normalization.
2. In `truncate`, if $W \le 0$ it returns `""` with width `0 <= 0`. If $\mu_b(\nu(s)) \le W$, it returns $\nu(s)$. Otherwise let $e = \mu_b(\text{".."})$ (`4` or `6`). When $e \le W$, the loop maintains $w \le W - e$ and appends `".."`, so total width is $w + e \le W$. When $W < e$ (`BUG-15`), `limit = W`, the loop maintains $w \le W$, and `".."` is omitted, so total width is $w \le W$. Because the output $r$ is normalized with $\mu_b(r) \le W$, calling `truncate(r, W, b)` returns $r$ unchanged.
3. In `wrap`, `text.split("\n", -1)` preserves leading, interior, and trailing empty lines. Words with $\mu_b(\text{word}) > W$ enter a character loop that flushes `cur` whenever `!cur.isEmpty() && curW + cw > W`. Whenever `cw <= W`, every emitted line satisfies `curW <= W`, and each iteration consumes one character, guaranteeing $O(|s|)$ termination.
4. `truncateMicro` uses `microCharAdvance` and `measureMicro("..")` in the same two-branch structure as `truncate`, so the width bound and idempotency follow identically; `normalizeMicro` drops control characters and maps uppercase/lowercase input into the fixed micro alphabet. `wrapMicro` mirrors `wrap` with word separator width `MICRO_SPACE = 3` and `microCharAdvance` per character, preserving `\n` empty lines and flushing on overflow, so each emitted line stays within $W$ and each character is consumed once. $\blacksquare$

Fuzzed over 2,000 `truncate` cases, 1,500 `wrap` cases, and the micro `truncateMicro`/`wrapMicro` counterparts in `CanvasAndFontPropertiesTest.pt11_*` and `PT-16`.

## 12. OathboundMenu cache key injectivity and pre-warm eviction immunity

**Theorem (INV-12).** Let $R(s, c, p, h)$ be the canonical rendered UI (either compiled YAML JSON when $p = \text{true}$ or `FallbackModel` when $p = \text{false}$) for session $s$, `RenderContext` $c$, `hasPack` $p$, and `hideFooter` $h$.
1. **CacheKey injectivity.**
   $$R(s_1, c_1, p_1, h_1) \ne R(s_2, c_2, p_2, h_2) \implies \texttt{cacheKey}(s_1, c_1, p_1, h_1) \ne \texttt{cacheKey}(s_2, c_2, p_2, h_2).$$
2. **Cooldown bucket exactness (`BUG-02`).** Define
   $$\beta(\text{sec}) = \begin{cases} 0 & \text{sec} \le 0 \\ \text{sec} & 1 \le \text{sec} < 60 \\ 60 + \lceil \text{sec} / 60 \rceil & \text{sec} \ge 60 \end{cases}$$
   where $\lceil \text{sec} / 60 \rceil = (\text{sec} + 59) / 60$. Then $\beta(a) = \beta(b)$ holds if and only if both states produce the same button mode (`cooldown` or ready) and the same rendered cooldown label (`1S..59S`, `1M`, `2M`, and so on).
3. **Fast-slot soundness and pre-warm eviction immunity.** `fastSlot` is non-negative only when `hasPack == true`, `s.variant in {0, 1, 2}`, `s.armed == (s.variant == 2)`, `registry.get(boundId) == null`, `cooldownSec <= 0`, `kitClaimed == false`, `fastGen == engine.packGeneration()`, and `(realmTitle, realmSubtitle, hideFooter)` match the pre-warmed values. The slot index `(selIdx * 2 + compare) * 3 + variant` maps bijectively onto `[0, 6N - 1]` (`[0, 35]` for 6 classes). Pre-warmed dialogs live in `OathboundMenu.fastCache` (`DialogEngine.IndexedCache`) and `DialogEngine.pinnedCache`, separate from the bounded dynamic `dialogCache`, so clearing `dialogCache` at `maxCacheEntries` never evicts them.

**Proof.**
1. Every field read by `OathboundMenu.buildState` and `buildFallbackModel` is a typed component of `CacheKey`: `selectedDef(s).id()`, `s.compare`, `s.armed`, `Objects.toString(s.feedback, "")`, `s.feedbackRgb & 0xFFFFFF`, normalized `boundId`, `cooldownBucket(ctx.cooldownSec())`, `ctx.kitClaimed()`, `hasPack`, `hideFooter`, `realmTitle`, and `realmSubtitle`. Neither method renders `ctx.mastery()`. Because `CacheKey` is a Java `record` rather than a delimiter-joined string, equal keys imply identical inputs and identical output $R$. By contrapositive, distinct outputs imply distinct keys.
2. For $\beta$, $\text{sec} \le 0$ maps to `0`, $\text{sec} \in [1, 59]$ maps injectively to `[1, 59]` (`"<sec>S"`), and $\text{sec} \ge 60$ maps to $60 + \lceil \text{sec}/60 \rceil \ge 61$ (`"<ceil(sec/60)>M"`). Thus `0s` (`0`), `45s` (`45`), `60s` (`61`, `"1M"`), and `61s` (`62`, `"2M"`) are pairwise distinct. $\blacksquare$

Verified across 2,400 randomized states, explicit `BUG-02` counterexamples, and a 2,500-key cache thrash in `OathboundUiPropertiesTest.pt12_*`.

## 13. HTTP `PackSnapshot` atomicity and RFC 9110 semantics

**Invariant (INV-13).**
1. **Snapshot atomicity (`BUG-08`).** `HttpPackHost` stores all active pack state in one immutable `volatile PackSnapshot(BuiltPack pack, UUID packUuid, String resolvedUrl)`. Both `handle()` and `sendToPlayer()` read `snapshot` once into a local variable `s`. Every `200 OK` response therefore satisfies:
   $$\texttt{ETag} = \text{"\""} + \texttt{SHA-1}(\text{responseBody}) + \text{"\""}$$
   and every `player.setResourcePack(...)` call receives a consistent `(uuid, url, sha1Bytes)` triple even during concurrent reloads.
2. **RFC 9110 method precedence.** `GET` and `HEAD` are checked before `If-None-Match` (RFC 9110 sections 9.1 and 13.1.2). Any other method (`POST`, `PUT`, `DELETE`) returns `405 Method Not Allowed` with `Allow: GET, HEAD` even when a matching `If-None-Match` header is sent.
3. **Cache-Control separation.** `/<sha1>.zip` returns `Cache-Control: public, max-age=31536000, immutable`. Mutable `/dialogapi-pack.zip` returns `Cache-Control: no-cache` so proxies and clients never pin stale pack bytes across reloads.
4. **Weak, list, and wildcard ETag matching.** `matchesIfNoneMatch` implements RFC 9110 section 8.8.3.2 weak comparison across comma-separated lists, stripping optional `W/` prefixes and matching `*`.
5. **Path containment.** Path matching compares `ex.getRequestURI().getRawPath()` against `{"/" + sha1 + ".zip", "/dialogapi-pack.zip"}` and rejects traversal paths (`/..`, `/%2e%2e/`) with `404`.

Verified with live ephemeral-port HTTP requests and an 8-reader, 1-writer concurrent stress test in `HttpPackHostPropertiesTest.pt13_*`.

## 14. Nexo merge preservation, overlay deduplication, and listener lifecycle

**Invariant (INV-14).** Let $N$ be a Nexo `ResourcePack` with `PackMeta`, `FilterMeta`, `LanguageMeta`, `SodiumMeta`, `OverlaysMeta` (directories $O_N$), `pack.png` icon $I_N$, and language maps $L_N$, and let $D$ be DialogAPI's pack with overlays $O_D = \{\texttt{oath\_v75}, \texttt{oath\_v97}\}$.
1. **Non-destructive preservation (`BUG-01`).** After `NexoPackHost.mergePreservingMetadata` under either `MergeStrategy.override()` or `MergeStrategy.mergeAndKeepFirstOnError()`:
   - Every non-overlay `MetadataPart` in $N$ (`PackMeta`, `FilterMeta`, `LanguageMeta`, `SodiumMeta`) stays intact.
   - Whenever $I_N \ne \text{null}$, `target.icon()` equals $I_N$.
   - For every language file in $N$, every existing translation key in $L_N$ stays intact while missing keys from $D$ (such as `menu.custom_screen_info.tooltip`) merge via `putIfAbsent`.
2. **Idempotent overlay deduplication.** Let $M(N, D)$ be the merge operation. For every $k \ge 1$, the `OverlaysMeta` directories of $M^k(N, D)$ equal the duplicate-free, order-preserving set union $O_N \cup O_D$.
3. **Zero listener leaks (`PR1-01`).** `new NexoPackHost(...)` performs zero Bukkit listener registrations (`isRegistered() == false`). `start(...)` registers at most once via `registered.compareAndSet(false, true)`, `stop()` unregisters via `registered.compareAndSet(true, false)` and `HandlerList.unregisterAll(this)`, and `DialogEngine.rebuildInternal()` resolves the configured host ID through the `PackHost` registry and compares it with the active host ID without constructing throwaway hosts when the resolved ID has not changed.
4. **Main-thread safety.** `onNexoPostPackGenerate` never calls `ensurePackBuilt.get()` off the Bukkit primary thread. If the staged ZIP file is missing on an async thread while `builtPack` is cached in memory, it rewrites the cached bytes directly through file I/O.

Verified across both `MergeStrategy` modes, repeated `k = 1..5` merges, language preservation, and listener lifecycle checks in `PackAndShaderPropertiesTest.pt06_*` and `CanvasAndFontPropertiesTest.pt14_*`.

## 15. Access control, click rate limiting, fallback allowlists, and pack-output hygiene

**Invariant (INV-15).**
1. **Command access predicate.** For a loaded menu $m$ and sender $s$, `DialogEngine.canOpenViaCommand(s, m)` is true if and only if $m$ exists and either $s$ has `dialogapi.admin`, or (`commandOpenable(m)` and ($permission(m) = \text{null}$ or $s$ has $permission(m)$)). YAML menus default to `commandOpenable = true` with no permission; Java menus registered through `MenuOptions` default to `commandOpenable = false`.
2. **Click rate limiting.** Let $I = \texttt{clicks.min-interval-ms}$. A non-close click at time $t$ is accepted iff $I \le 0$, no previous accepted click timestamp exists, or $t - t_k \ge I$ with non-negative elapsed time. An exact `close` action bypasses the limiter unconditionally, and quitting removes the player's stored timestamp.
3. **Fallback action allowlist.** A fallback session stores an immutable defensive copy of `FallbackView.allowedActions()`. An action string is dispatched from that session only if it is an exact member of the stored set. The legacy `renderFallback` path yields the empty allowlist, so undeclared fallback actions are denied.
4. **Owner cleanup.** `unregisterAll(owner)` removes every menu, asset source, callback, prewarmer, pack host, action type, and `PlaceholderProvider` whose recorded owner equals `owner`, and returns the exact number removed. Registering the same ID again replaces the previous entry and its owner.
5. **Stale pack archive pruning.** `ResourcePackBuilder.writeToDirectory` writes the current `<sha1>.zip` and `dialogapi-pack.zip`, then deletes only regular files whose names match `[0-9a-fA-F]{40}\.zip` other than the current digest; unrelated files are preserved.

**Proof.**
1. `DialogApiPlugin` command handling and tab completion both call `DialogEngine.canOpenViaCommand`, which evaluates the single predicate above. YAML loading defaults `commandOpenable` to true unless `command-openable` or its alias `public` is false, while Java `registerMenu`/`registerLiveMenu` overloads default to `MenuOptions.defaults()` (`commandOpenable = false`, no permission).
2. `allowClick` reads `clicks.min-interval-ms` (default `50`), converts the interval to nanoseconds with overflow protection, compares against the stored click timestamp, and rejects only when the stored timestamp exists and $0 \le \text{elapsed} < \text{interval}$. The exact `close` branch in `handleClickAction` executes before `allowClick`, and `handlePlayerQuit` removes the player's timestamp from `lastClickNanos`.
3. `FallbackView`'s compact constructor calls `Set.copyOf(allowedActions)` (or an empty set when null). `ActiveSession.allowedActions` is populated from `FallbackView.allowedActions()` on open and refresh, and `handleClickAction` checks `session.allowedActions().contains(action)` before dispatching declarative action chains.
4. `unregisterAll(owner)` collects IDs from each owner map (menus, assets, callbacks, prewarmers, pack hosts, action types, placeholders), calls the corresponding public unregister method, and increments the result only when removal succeeds. Re-registering an ID overwrites its owner map entry.
5. `writeToDirectory` checks `Files.isRegularFile`, skips `currentName` and `dialogapi-pack.zip`, and matches `STALE_SHA1_ZIP = Pattern.compile("[0-9a-fA-F]{40}\\.zip")`; non-matching names cannot be deleted by the prune pass. $\blacksquare$

Verified in `CoreReworkTest` for menu permission and command-openable defaults, click rate limiting with exact `close` bypass and quit cleanup, fallback allowlisting, owner cleanup, and stale pack pruning.

## 16. Security, input validation, and action integrity

**Invariant (INV-16).**
1. **Strict URL validation.** `PixelCanvas.validateHttpUrl(String)` accepts only non-null URLs whose trimmed form contains no control characters (`c <= 0x1F` or `c == 0x7F`), no whitespace or space characters, parses as a valid `URI`, uses an `http` or `https` scheme (case-insensitive), and has a non-blank host. It rejects `javascript:`, `file:`, `data:`, missing or malformed schemes, control characters, embedded whitespace, malformed URIs, and missing hosts. `PixelCanvas.HitClick.OpenUrl` validates in its constructor; `addUrlHitbox` constructs `HitClick.OpenUrl`; YAML `open_url:` validates static values at load and dynamic values at render.
2. **Input key validation.** `DialogInputSpec.validateKey(String)` requires a non-null, non-blank key matching `^[A-Za-z0-9_]+$` and rejects the reserved key `"action"`. Every `DialogInputSpec` variant validates its key in its compact constructor, `YamlMenu.parseInputDefs` validates YAML `inputs:` keys with the same function, and `PixelCanvas.addInput` rejects null inputs and duplicate keys.
3. **Action whitelist and input scope.** For every compiled canvas,
   $$\texttt{allowedActions()} = \{\texttt{"close"}\} \cup \{\textit{actionId} : \texttt{HitClick.Custom}(\textit{actionId}) \in \texttt{hitEntries}\} \cup \{\textit{actionId} : \texttt{DialogButtonSpec} \in \texttt{submitButtons}\}.$$
   `DialogEngine.handleClickAction` rejects any declarative YAML action chain whose action string is not an exact member of the active session's allowlist, while native `HitClick` client actions (`OpenUrl`, `CopyToClipboard`, `SuggestCommand`) execute client-side and are never dispatched through the server action chain. Rendered `submit:` / `buttons:` button `actionId` values are registered through `addSubmitButton` into the same allowlist. At click dispatch, submitted input values are exposed to placeholder resolution as `input.<key>` keys alongside session state (`DialogEngine.resolveScope`); input values are not written into `session.state()` unless an action such as `set_state` explicitly writes them.
4. **Input extraction tolerance.** `PaperDialogPlatform.extractInputsFromView(DialogResponseView, List<DialogInputSpec>)` skips missing or malformed fields without aborting extraction, coerces boolean, float, and text values with safe fallbacks, and returns an unmodifiable map; `DialogPlatform.extractInputValues` defaults to an empty map.

**Proof.**
1. `validateHttpUrl` (1) rejects any original character with `c <= 0x1F || c == 0x7F`, (2) trims and rejects blank strings, (3) rejects every remaining `Character.isWhitespace(c) || Character.isSpaceChar(c)` character, (4) constructs `new URI(trimmed)` and propagates syntax failure as `IllegalArgumentException`, (5) checks `scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")` which rejects `javascript:`, `file:`, `data:`, and null/other schemes, and (6) requires a non-null, non-blank `uri.getHost()`. Only `http`/`https` URLs with a host can therefore escape as the returned trimmed string. `YamlMenu.load` calls `validateHttpUrl` for static hitbox actions starting with `open_url:`; at render time every `open_url:` action reaches `addUrlHitbox` -> `HitClick.OpenUrl` -> `validateHttpUrl`, so dynamic values are validated on the same path.
2. All four `DialogInputSpec` record compact constructors call `validateKey(key)`, and `YamlMenu.parseInputDefs` calls `DialogInputSpec.validateKey(key)` before switching on type. The reserved-value check `"action".equals(key)` prevents an input key from colliding with the `action` field extracted from a `DialogResponseView` / click payload. `PixelCanvas.addInput` scans existing `inputs` for `existing.key().equals(input.key())` and throws before insertion, guaranteeing key uniqueness.
3. `PixelCanvas.allowedActions()` starts with `"close"`, adds `custom.actionId()` only for `HitClick.Custom` entries, and adds every `DialogButtonSpec.actionId()`. `DialogEngine.handleClickAction` obtains the active session and returns without dispatching when `!session.allowedActions().contains(action)` on the declarative path. `PaperDialogPlatform.compileCanvas` registers submit buttons with `DialogAction.customClick(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag(btn.actionId()))`, so their `actionId` is both allowlisted and delivered to the click handler. `DialogEngine.resolveScope(ClickContext)` copies `ctx.state()` and then adds `"input." + key -> value` for each submitted input; built-in `open_menu`/`open`, `set_state`, `command`/`cmd`/`player_cmd`, `console`/`console_cmd`, `push_menu`/`push`, `back`, `sound`, `msg`/`message`, and `actionbar` dispatch through the same `ActionHandler` registry, with `sound`/`msg`/`message`/`actionbar`/`push_menu`/`push` additionally passing resolved arguments through `PlaceholderApiBridge.resolve` (which returns the input unchanged when PlaceholderAPI is absent). Custom `PlaceholderProvider` values are written into session state on open, live refresh, and active refreshes unless pinned by caller `initialState`, and `PlaceholderApiBridge.resolve` is reflection-only with graceful fallback, so neither path can widen the declarative action allowlist. The input map is stored in `ActiveSession.inputSpecs` and `ClickContext.inputs` / `DialogClickEvent.inputs`; only `set_state`, `toggle_state`, and the Java session state APIs mutate `session.state()`.
4. `extractInputsFromView` iterates the supplied specs, wraps each `DialogResponseView` getter in `try/catch`, applies `BooleanInput` `onTrue`/`onFalse` or `"true"`/`"false"` fallback and finite-float parsing for `NumberRangeInput`, falls back between text/float/boolean for `TextInput`/`SingleOptionInput`, inserts only non-null values into a `LinkedHashMap`, and returns `Collections.unmodifiableMap(out)`. A missing or malformed field cannot prevent later specs from being extracted. $\blacksquare$

## 17. Structural fingerprinting and live-frame deduplication

**Invariant (INV-17).** For every `PixelCanvas` $c$, `fastSignature()` is a deterministic pure function of the canvas's rendered structure that returns `Long.toHexString(h1) + ':' + Long.toHexString(h2)` without invoking `compile()` or JSON serialization. The 128-bit mixed state covers, in order:

- Canvas `width` and `height`, plus list counts for sprites, text, hit entries, inputs, item bodies, submit buttons, and object draws.
- Every `SpriteDraw`: sprite codepoint, `x`, `y`, `tintRgb`, and glyph advance.
- Every `TextDraw`: `x`, `y`, `colorRgb`, `micro`/`bold`/`shadow` flag bits, and every character of the text.
- Every `HitEntry`: hit sprite codepoint, `x`, `y`, `w`, `h`, `clickTag` (`custom:<actionId>`, `url:<url>`, `copy:<text>`, or `suggest:<command>`), and `hoverTag` (`show_text` component text or `show_item` item key, count, NBT, and sorted data components).
- Every `DialogInputSpec`: `key`, `label`, variant tag, and all variant fields (`TextInput` width/initial/maxLength/labelVisible/multilineMaxLines/multilineHeight; `NumberRangeInput` width/start/end/step/initial/labelFormat; `BooleanInput` initial/onTrue/onFalse; `SingleOptionInput` width/labelVisible and every `OptionEntry` id/display/initial).
- Every `ItemBodySpec`: item tag (material key, amount, item meta hash), description string or null, description width, decoration/tooltip flags, width, and height.
- Every `DialogButtonSpec`: label, tooltip string or null, width, and action ID.
- Every `ObjectDraw`: `x`, `y`, and signature tag covering player head parameters (hat, source player UUID/name, contents id/name/texture, sorted profile properties) or atlas sprite keys (resolved default or explicit atlas key plus sprite key).

**Proof.**
`fastSignature()` traverses only the private `spriteDraws`, `textDraws`, `hitEntries`, `inputs`, `itemBodies`, `submitButtons`, and `objectDraws` lists plus `width`/`height`. Each field is passed through `mix1` (FNV-1a-style xor/multiply) and/or `mix2` (SplitMix-style mixing), with counts and null sentinels encoded so absent values differ from present values. Because the traversal order and inputs are fixed, two canvases with identical rendered structure always produce identical signatures, and every covered field is mixed into `h1`/`h2` before finalization; the signature is a 128-bit fingerprint rather than a mathematical injection. `DialogEngine` uses `fastSignature()` in `LiveRefreshTracker.shouldEmit(signature)` for live refresh deduplication and keys `liveDialogCache` by `(hideFooter ? "H:" : "V:") + signature`, so an input, item body, submit button, hover, native click, player head, or atlas sprite change is not omitted from the structural fingerprint and drives a new compiled dialog. $\blacksquare$

Verified by the suite's `fastSignature` regression and fuzzing tests across full canvas heights, hover/click variants, dialog inputs, item bodies, submit buttons, and object-component draws.

## 18. Universal Java 21 ABI compatibility

**Invariant (INV-18).** Every universal JAR emitted by the build satisfies:
1. **Java 21 bytecode.** All modules compile with the JDK 21 toolchain and release target 21, producing class file major version `65`; one JAR per plugin runs on Paper 1.21.11 through 26.4 on Java 21 or newer.
2. **Cross-version binary references.** External references used by Phase 2 resolve compatibly across Paper 1.21.11 (Adventure 4.26.1) and Paper 26.3+ (Adventure 5.2.0), including `Component.object(ObjectContents)`, `ObjectContents.playerHead()`, `ObjectContents.sprite(Key)`, `ObjectContents.sprite(Key, Key)`, `HoverEvent.showItem` / `HoverEvent.ShowItem`, `ItemStack.asHoverEvent()`, and Paper dialog types `DialogInput` (text, number range, boolean, single option), `DialogBody` (`plainMessage`, `item`), `DialogType` (`notice`, `multiAction`), and `DialogResponseView`.
3. **Verification coverage.** `testAll` executes the suite on JDK 21 against Paper 1.21.11, `testPaper26All` executes every module on JDK 25 against Paper `26.3.build.277-stable` using the exact compiled Java 21 JAR, and `verifyAbi` runs the JDK 25 ABI verifier over every built JAR.

**Proof.**
The shared `build-logic` convention sets the Java toolchain and `options.release` to 21, so `javac` cannot emit references or class files that require a later runtime, and `AbiVerifier` enforces class file major version `65` on each JAR. `verifyAbi` resolves every external class and member reference in the universal JARs against the Paper 26.3 / Adventure 5.2.0 ABI classpath and fails on unresolved symbols; Paper-version-sensitive calls are concentrated behind the `DialogPlatform` seam and defensive runtime guards in `PaperDialogPlatform`, `DialogEngine`, `PixelCanvas`, and `YamlMenu`. The same compiled bytecode is exercised under both Paper 1.21.11 (Adventure 4.26.1) by `testAll` and Paper 26.3+ (Adventure 5.2.0) by `testPaper26All`, covering the input, body, hover, object-component, and response-view paths. Together these checks establish source-level Java 21 compatibility and binary-compatible linking across both supported Paper and Adventure lines. $\blacksquare$

## 19. Counterexample and regression matrix

### Historical rendering and protocol regressions

| ID | Counterexample | Root cause | Fix and location | Property test |
| :--- | :--- | :--- | :--- | :--- |
| `HIST-01` | Dialog packet over 60 KB or over 400 line-0 nodes when drawing per-pixel rectangles or tiled hitboxes | Unpacked sprites, multi-glyph hitboxes, unfused space runs | Packed 8/16/24px sheets, single-glyph hitboxes, inline space-run fusion (`SpriteAtlas.java`, `PixelCanvas.java`) | `PT-01` |
| `HIST-02` | Unwanted hover tooltips emitting `hover_event` in dialog JSON | `HoverEvent` attached to card and CTA hitboxes | Zero `hover_event` on Oathbound YAML menu (`oathbound.yml`, `YamlMenu.java`) | `PT-02` |
| `HIST-03` | Redundant `"color":"white"`, `"bold":false`, `"italic":false`, `"shadow_color":0` on child nodes | Explicit default styles emitted on every child component | Root sets defaults once and child nodes omit defaults (`PixelCanvas.java`) | `PT-03` |
| `HIST-04` | Minecraft 1.21.9+ rejects `pack.mcmeta` with `min_format: 75` plus legacy `pack_format`, `supported_formats`, or overlay `formats` | Mojang `PackFormat` forbids legacy keys when `min_format > 64` | Emit only `min_format` and `max_format` (`ResourcePackBuilder.java`) | `PT-04` |
| `HIST-05` | Nexo and `unnamed-creative` put `oath_v75/*` into `unknownFiles` when ZIP entries sort `oath_v75/` before `pack.mcmeta` | Streaming ZIP reader must read `pack.mcmeta` overlays before overlay files | Write `pack.mcmeta` as ZIP entry 0 (`PackIO.java`) | `PT-05` |
| `HIST-06` | Minecraft 1.21.11 to 26.2 crashes on `#include` and `GL_ARB_separate_shader_objects`, or 26.3 to 26.4 renders a broken UBO | Shared root shaders are incompatible across formats 75 to 96 and 97 to 104 | Disjoint overlays `oath_v75` (`75..96`) and `oath_v97` (`97..104`), zero root shaders (`ResourcePackBuilder.java`, `shaders/v75/*`, `shaders/v97/*`) | `PT-07` |
| `HIST-07` | Vanilla `Close` button stays visible below the canvas, or 3D world geometry discards | Missing orthographic check (`proj[2][3]`) or wrong footer bounds | `isDummyFooterCorner` checks `proj[0][0] > 0 && abs(proj[2][3]) <= 0.001` (`position_tex_color.vsh`) | `PT-07`, `INV-10` |
| `HIST-08` | Mojang font loader rejects `y0.json` for a 1px divider (`height=1, ascent=7`) | `ascent > height` violates Mojang's `BitmapProvider` rule | Pad standalones to `cellH = max(8, h)` and require `y >= 0` (`SpriteAtlas.java`, `DialogFonts.java`) | `PT-10` |
| `HIST-09` | Dialog text wraps mid-line in `MultiLineTextWidget` | Breakable ASCII `U+0020` emitted inside `plain_message` | Replace spaces with `DialogFonts.space(sp)` or bold cursor jumps (`PixelCanvas.java`) | `PT-10` |
| `HIST-10` | Clicking one button fires an adjacent button's action | Cursor jump fused inside a `ClickEvent` component | Flush before `moveTo` whenever `bold || click != null || hover != null` (`PixelCanvas.java`) | `PT-10`, `INV-05` |
| `HIST-11` | Text or sprites drift horizontally by 1 to 4 pixels on the client | Hardcoded width disagrees with the PNG's rightmost non-transparent pixel | `SpriteAtlas.computeAdvance` computes advance from PNG pixels (`SpriteAtlas.java`, `DialogFonts.java`) | `PT-11` |
| `HIST-12` | Vanilla dark overlay or heavy Gaussian blur obscures the screen | Default `inworld_menu_background.png` and `box_blur.fsh` | Matte backdrop PNG and 3-tap `box_blur.fsh` per overlay (`ResourcePackBuilder.java`) | `PT-04`, `PT-07` |

### Formal audit counterexamples and PR #1 regressions

| ID | Counterexample | Root cause | Fix and location | Property test |
| :--- | :--- | :--- | :--- | :--- |
| `PR1-01` | Running `/dialogapi reload` `N` times under Nexo leaks `N` orphaned `NexoPackHost` listeners | `NexoPackHost` constructor called `registerEvents` and `rebuildInternal` created a throwaway host | Register only in `start()`, unregister in `stop()`, and resolve the configured host ID through the `PackHost` registry before comparing it with the active host (`NexoPackHost.java`, `PackHost.java`, `DialogEngine.java`) | `PT-06`, `PT-14` |
| `PR1-02` | Editing a drop-in `<= 24x24` PNG in `assets/` and running `/dialogapi reload` serves old pixels | `SpriteAtlas.SHEET_PNG_CACHE` keyed only on sprite IDs | Key `SHEET_PNG_CACHE` on sprite IDs, dimensions, CRC32, and 64-bit FNV-1a pixel digest (`SpriteAtlas.java`) | `PT-14` |
| `BUG-01` | Merging DialogAPI into a Nexo pack with `FilterMeta`, `LanguageMeta`, `SodiumMeta`, `nexo_legacy` overlay, and `en_us` translations clobbers metadata or duplicates `oath_v75` and `oath_v97` | Only `PackMeta` and `icon` were snapshotted; `OverlaysMeta` was overwritten or duplicated | Snapshot all `MetadataPart`s, `icon`, and `Language` maps; restore base parts and deduplicate unioned `OverlaysMeta` by `directory` (`NexoPackHost.java`) | `PT-06` |
| `BUG-02` | Cooldown `0s` collides with `45s` (`0/60 == 45/60`), `60s` (`1M`) collides with `61s` (`2M`), distinct `feedbackRgb` or titles collide, or cache churn evicts pre-warmed menus | `CacheKey` used `cooldownSec / 60`, omitted `feedbackRgb`, `realmTitle`, `realmSubtitle`, and `hideFooter`, and dynamic cache lacked pinning | Exact `cooldownBucket` bijection, full `CacheKey` record, `fastGen` coherence, isolated `IndexedCache` and `DialogEngine.pinDialog` (`OathboundMenu.java`, `DialogEngine.java`) | `PT-12` |
| `BUG-03` | Building the same pack under `UTC`, `America/New_York`, and `Asia/Shanghai` yields different ZIP bytes and SHA-1 digests | `ZipEntry.setTime(long)` uses the JVM default `TimeZone` for DOS local time | Use `ZipEntry.setTimeLocal(LocalDateTime.of(2025, 1, 1, 0, 0, 0))` (`PackIO.java`) | `PT-08` |
| `BUG-04` | Normal class tagline with an em dash or text containing `·`, `\n`, `\r`, `\t`, or non-ASCII renders tofu boxes and drifts cursor X | Those codepoints are absent from `minecraft:font/ascii.png` | Replace em dashes with ` - ` in `classes.yml`; centralize `normalizeTextChar`, `normalizeText`, and `normalizeMicroText` across `measure`, `wrap`, `truncate`, and `PixelCanvas` (`classes.yml`, `DialogFonts.java`, `PixelCanvas.java`) | `PT-10`, `PT-11` |
| `BUG-05` | `DialogFonts.space(Integer.MIN_VALUE)` returns `""` instead of throwing | `Math.abs(Integer.MIN_VALUE)` overflows to a negative number `< 2048` | Check `dx <= -(1 << 11) || dx >= (1 << 11)` without `Math.abs` (`DialogFonts.java`) | `PT-09` |
| `BUG-06` | A modified client sends a forged `PlayerCustomClickEvent` with `{action:"console:op Attacker"}` while viewing `welcome.yml` | Declarative click dispatcher ran `console:` and `command:` strings without a session whitelist | Store `canvas.allowedActions()` in `ActiveSession` and reject unlisted actions (`PixelCanvas.java`, `DialogEngine.java`) | `PT-14` |
| `BUG-07` | `registerIcon("big", 32x32)`, `y = -1`, `shift = 9`, duplicate sprite ID, PUA past `U+F8FF`, or `drawBar(..., total != 10)` corrupts the atlas or throws `ArrayIndexOutOfBoundsException` | Missing bounds checks and hardcoded bar denominator `10` | Validate `1 <= w,h <= 24`, `0 <= y < 360`, `0 <= shift < 9`, reject duplicate IDs, enforce `<= 0xF8FF`, and scale `drawBar` by `total` (`SpriteAtlas.java`, `DialogFonts.java`, `PixelCanvas.java`, `YamlMenu.java`) | `PT-10` |
| `BUG-08` | Concurrent reload tears `(zipBytes, sha1Hex, packUuid)`; `POST` with matching `If-None-Match` returns `304`; `/dialogapi-pack.zip` sends `immutable`; weak `W/"..."` ETag misses `304` | Separate `volatile` fields, ETag checked before HTTP method, single `Cache-Control` for both routes | Atomic `volatile PackSnapshot`, check `GET`/`HEAD` (else `405` plus `Allow`) first, `no-cache` on alias and `immutable` on `/<sha1>.zip`, RFC 9110 weak and list ETag matching (`HttpPackHost.java`) | `PT-13` |
| `BUG-09` | A player in the native fallback dialog or sending forged `oath:arm` or `oath:confirm` clicks can re-confirm an already-bound class or bypass cooldown | Fallback dialog omitted `alreadyBound` and `onCooldown` states and `oath:arm` had no guard | Mirror `alreadyBound` and `onCooldown` in `buildFallbackModel` and `buildNativeFallback`, and enforce both guards in `OathboundMenu.applyAction` (`OathboundMenu.java`, `OathboundPlugin.java`) | `PT-14` |
| `BUG-10` | A Miner breaks Diamond Ore with Silk Touch or with `dropItems=false`, places it again, and farms infinite bonus diamonds | `onBlockBreak` ignored `Enchantment.SILK_TOUCH` and `e.isDropItems()` | Guard Miner and Farmer bonus drops on `e.isDropItems()` and `!hasSilkTouch(mainHand)` (`OathboundListener.java`) | `PT-14` |
| `BUG-11` | `YamlMenu.Condition("flag", true, "foo")` matches `Boolean.FALSE`; `Val` parses `"{a}}"` as key `"a}"` | `expectTrue = false` compared `false == false`; `Val` only checked the last character `'}'` | Exact boolean string comparison in `Condition.test` and `indexOf('}', 1) == len - 1` in `Val.of` (`YamlMenu.java`) | `PT-10` |
| `BUG-12` | Clearing `switched_at_ms` in PDC or NTP skew producing a future timestamp leaves a stale cooldown after `load(player)` | Separate cache map did not clear absent keys; negative elapsed inflated cooldown | Replace consolidated `State` record on `load(player)` and clamp `elapsed = Math.max(0L, now - switchedAtMs)` (`PlayerClassStore.java`) | `PT-14` |
| `BUG-13` | With `pack.hosting: none`, a failed resource pack from another plugin flips `packLoaded` to `false` | `DisabledPackHost` inherited `matchesPackUuid() == true` | Override `DisabledPackHost.matchesPackUuid` to return `false` (`PackHost.java`) | `PT-14` |
| `BUG-14` | Action IDs with escaped quotes or backslashes (`say "hi" \x`) truncate at the first `\"` in `PlayerCustomClickEvent` fallback | Regex `action\s*:\s*"([^"]+)"` stopped at escaped quotes and fallback buttons did not escape SNBT | Use quote-aware `encodeSnbtAction`, `actionTag`, and `decodeSnbtAction` across `PixelCanvas`, `DialogApiPlugin`, `DialogEngine`, and `OathboundMenu` | `PT-14` |
| `BUG-15` | `DialogFonts.truncate("ABCDEF", 3, false)` returns `".."` (width `4 > 3`); `wrap("SUPERLONGWORD", 20, false)` overflows line width | `truncate` always appended `".."`; `wrap` never split oversized single words | Omit `".."` when `maxWidth < measure("..", bold)` and split oversized words character by character while preserving blank lines (`DialogFonts.java`) | `PT-11` |
| `BUG-16` | A Builder disconnects before the 1-tick refund or has a full inventory; the 3D pedestal leaves orphaned displays after world change or `/kill`; Farmer `Verdant Bloom` ages `FIRE` and `FROSTED_ICE` | Missing `isOnline()` and overflow drop, single-entity validity check, unchecked `instanceof Ageable` | Check `isOnline()` and drop overflow (`OathboundListener.java`); verify all four display entities' `isValid()` and world equality (`AltarShowcaseManager.java`); restrict growth to `BLOOM_CROPS` (`ClassGameplayManager.java`) | `PT-14` |

## 20. Phase 3 rendering primitives, composer, and condition AST bounds

**Invariant (INV-19).** Phase 3 extends the rendering and authoring invariants without weakening any earlier theorem:

1. **HiDPI scaled sprite parity (`INV-03`, `INV-06`, `PT-16`).** For every scaled standalone sprite registered through `SpriteAtlas.registerStandaloneScaled(...)`:
   - `displayHeight` is in `[1, 360]` and `cellH = max(8, displayHeight)`, so every `y<N>.json` provider emits `"height": cellH >= 8` and `ascent = 7 - y <= 7 < cellH` (`INV-06`).
   - Let `actualWidth = rightmostOpaqueX + 1` on the source image (or `0` when fully transparent), `scale = cellH / srcHeight`, and
     $$\texttt{adv} = \begin{cases} 1 & \text{if } \texttt{actualWidth} = 0, \\ \max\!\left(1,\; \left\lfloor 0.5 + \texttt{actualWidth}\cdot \texttt{scale} \right\rfloor + 1\right) & \text{otherwise}. \end{cases}$$
     `SpriteAtlas.computeScaledAdvance(img, cellH)` equals this value, matching Mojang's `BitmapProvider` scaled glyph advance. Wide sources with `cols > 1` emit one PUA glyph per `cellW`-wide slice, insert `DialogFonts.space(target - pos)` for `target = round((c + 1) * cellW * scale)` between slices, and finish with a space jump to `adv`, so the cumulative client advance of the glyph string equals `adv` and cursor conservation (`INV-03`) holds under `FontSimulator`'s scaled-bitmap model.
   - The extended `FontSimulator` in `PT-16` verifies that for all fuzzed source images, scales, and canvas placements, the simulated Minecraft cursor advances equal `computeScaledAdvance(...)` and each compiled line finishes at `W`.

2. **9-slice panels and smooth bars (`INV-03`/`INV-04`/`INV-05`/`INV-06`).**
   - `registerNineSlice(id, src, l, t, r, b)` validates `id`, rejects duplicates, requires non-negative borders with `l + r <= src.width` and `t + b <= src.height`, and registers each non-empty piece as an icon (`<= 24x24`) or padded standalone (`cellH >= 8`), so all pieces satisfy `INV-06` and have exact `computeAdvance` values or scaled advances. `PixelCanvas.drawNineSlice` tiles edges/center with bounded final-tile clamping and skips rows outside the canvas; every draw is an ordinary `SpriteDraw` with its own advance, so `INV-03` and `INV-04` hold and no interactive style leaks across pieces (`INV-05`).
   - `SpriteAtlas.registerSmoothBarIcons()` registers `px_1`, `px_2`, `px_4`, `px_6`, `px_8`, and non-square `px_<w>x<h>` strips (`w ∈ {1,2,4,8,16}`, `h ∈ {1,2,4,6,8}`, `w != h`) as icon-bucket sprites (cell `8`/`16`/`24`, so `INV-06` holds). `PixelCanvas.drawSmoothBar` greedily decomposes fill/background rectangles with `width >= 1`, `height >= 1`, clamped progress (`NaN -> 0`), skipping rows outside the canvas; every strip is a sprite draw with exact advance, preserving `INV-03`/`INV-04`/`INV-05`.

3. **Wrapped text and micro formatting (`INV-03`/`INV-04`/`INV-11`/`PT-16`).** `DialogFonts.truncateMicro` and `wrapMicro` satisfy the micro width bounds/idempotency/termination proven in `INV-11`. `PixelCanvas.drawWrappedText` and `drawWrappedMicro` validate `maxWidth > 0`, `lineHeight > 0`, non-negative `y`; emit at most `maxLines` `TextDraw` records at `y + i * lineHeight` whose Y stays below canvas `height`; normalize via `DialogFonts.wrap`/`wrapMicro`; and route through `drawText`/`drawMicro`, so lines contain no U+0020 (`INV-04`) and cursor conservation (`INV-03`) and style isolation (`INV-05`) hold. Fuzzed in `PT-16`.

4. **Composable `SubCanvas` (`INV-03`/`INV-08`).** `PixelCanvas.subCanvas(offsetX, offsetY)` creates a translation view with immutable `(root, offsetX, offsetY)` and `subCanvas(dx, dy)` composing offsets by addition. Every drawing method forwards `(x + offsetX, y + offsetY)` to `root`; hitboxes translate identically, so last-painter-wins hit-testing (`INV-08`) is preserved in root coordinates and no `SubCanvas` changes canvas dimensions. Verification in `PT-16` checks coordinate translation equivalence against direct root draws across nested sub-canvases and wrapped drawing methods.

5. **Navigation stack and placeholder resolution.** `DialogEngine.MAX_HISTORY_DEPTH = 16` bounds each player's `navHistory` deque: `pushMenu` polls the oldest entry while `size >= 16` before appending, so `historyDepth(p) <= 16` is invariant. `popMenu` discards entries whose menu no longer exists and either restores the latest valid entry (state snapshot, live flag, refresh ticks, pinned keys) returning `true`, or closes the player and returns `false`; `clearHistory`, `close`, `cleanupSession`, and quit handling remove history. `PlaceholderProvider` callbacks resolve with an unmodifiable state view, catch provider exceptions, skip pinned caller keys, and only write non-null values; `PlaceholderApiBridge` performs reflection-only lookups and returns the original text on any unavailability/failure, so optional PlaceholderAPI can never break rendering.

6. **`when:` Condition AST DoS bounds.** `YamlMenu.Condition.parse` enforces three hard bounds before evaluation:
   - `MAX_EXPR_LENGTH = 512`: any expression longer than 512 characters is rejected before tokenization.
   - `MAX_TOKENS = 128`: the lexer throws when attempting to append a 129th token.
   - `MAX_AST_DEPTH = 16`: the recursive-descent parser's `checkDepth(depth)` throws whenever `depth > 16` (including nested parentheses, unary `!`, and boolean levels).
   `parse` is called once at menu load/reload; evaluation (`OrNode`/`AndNode`/`NotNode`/`CompareNode`/`TruthyNode`) is regex-free and acyclic over the bounded tree, with operands limited to state lookups, literals, and optional PlaceholderAPI resolution. Malformed expressions throw `IllegalArgumentException` at load and never reach render evaluation. Verified by `PT-16` bound/overflow tests and AST evaluation property checks.

### Phase 3 regression matrix

| ID | Counterexample | Root cause | Fix and location | Property test |
| :--- | :--- | :--- | :--- | :--- |
| `PH3-01` | A scaled `32x32` sprite rendered at `displayHeight: 64` drifts horizontally or emits `ascent > height` | Using unscaled `computeAdvance` or unpadded height `1..7` | `SpriteAtlas.computeScaledAdvance` implements Mojang's scaled advance formula and `cellH = max(8, displayHeight)`; wide sources slice with space-font stitches (`SpriteAtlas.java`) | `PT-16` |
| `PH3-02` | 9-slice corners stretch or edge/center slices spill outside target/canvas | Scaling all nine pieces or drawing without clamping/tiling | `PackIO.nineSlice` copies corners 1:1, tiles edges/center modulo source middle; `PixelCanvas.drawNineSlice` clips Y and clamps final tile (`PackIO.java`, `PixelCanvas.java`, `SpriteAtlas.java`) | `PT-16` |
| `PH3-03` | Smooth bar built from arbitrary width/height overflows canvas, draws NaN progress, or uses unbound strips | Unbounded indexing or missing strip binding | `drawSmoothBar` clamps progress/size, greedy strip tiling with canvas Y clipping; `contributeToAtlas` pre-registers strip icons and Y rows (`PixelCanvas.java`, `YamlMenu.java`, `SpriteAtlas.java`) | `PT-16` |
| `PH3-04` | Wrapped micro text overflows `max-width` or emits breakable spaces | No micro width/wrap implementation or bypassing normalization | `DialogFonts.truncateMicro`/`wrapMicro` reuse normalization/advance bounds; `PixelCanvas.drawWrappedText`/`drawWrappedMicro` clip lines to `maxLines`/height (`DialogFonts.java`, `PixelCanvas.java`) | `PT-11`, `PT-16` |
| `PH3-05` | Nested `SubCanvas` draws hitboxes offset from visible sprites after repeated offsets | Translating draw coordinates only or mutating origin | `SubCanvas` forwards translated coordinates to the same root for both drawing and hitbox methods; nested `subCanvas` sums offsets (`PixelCanvas.java`) | `PT-16` |
| `PH3-06` | Crafted `when:` expression with 10k chars, 1k tokens, or 1k nested parentheses stalls menu load/render | Unbounded lexer/parser recursion | Enforce 512 chars / 128 tokens / depth 16 and fail closed at load (`YamlMenu.java`) | `PT-16` |
| `PH3-07` | Script fallback ignores compound `when:` or nav/UX actions differ from YAML | Duplicate/legacy condition evaluation in `NativeFallback` | `NativeFallback` delegates to `YamlMenu.Condition.parse(...)` and shares built-in action/placeholder pipeline (`NativeFallback.java`) | `PT-16` |
