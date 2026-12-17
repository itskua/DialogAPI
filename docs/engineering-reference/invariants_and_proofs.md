# Formal invariants and proofs

This document formalizes the layout, font, shader, caching, concurrency, HTTP, and Nexo merge invariants of DialogAPI (`dialogapi/`) and Oathbound (`oathbound/`) for Paper 1.21.11 through 26.4 (pack formats `75` to `104`) and Nexo 1.30+. Each theorem pairs with a seeded property-based test (`PT-01` through `PT-14`) in the Maven test suite.

## Contents

1. [Canvas geometry and non-wrap bound](invariants_and_proofs.md#1-canvas-geometry-and-non-wrap-bound)
2. [SpaceFont binary completeness, minimality, and overflow safety](invariants_and_proofs.md#2-spacefont-binary-completeness-minimality-and-overflow-safety)
3. [PixelCanvas cursor X conservation induction](invariants_and_proofs.md#3-pixelcanvas-cursor-x-conservation-induction)
4. [Zero breakable ASCII spaces and line-splitting immunity](invariants_and_proofs.md#4-zero-breakable-ascii-spaces-and-line-splitting-immunity)
5. [Inline space-run fusion safety](invariants_and_proofs.md#5-inline-space-run-fusion-safety)
6. [Mojang bitmap font ascent and height condition](invariants_and_proofs.md#6-mojang-bitmap-font-ascent-and-height-condition)
7. [Private Use Area injectivity and range bounds](invariants_and_proofs.md#7-private-use-area-injectivity-and-range-bounds)
8. [Last-painter-wins hit-test soundness](invariants_and_proofs.md#8-last-painter-wins-hit-test-soundness)
9. [Multi-version overlay partition, Mojang `PackFormat` codec, and GLSL contracts](invariants_and_proofs.md#9-multi-version-overlay-partition-mojang-packformat-codec-and-glsl-contracts)
10. [Orthographic projection proof for `isDummyFooterCorner`](invariants_and_proofs.md#10-orthographic-projection-proof-for-isdummyfootercorner)
11. [Text normalization, `truncate`, and `wrap` termination and width bounds](invariants_and_proofs.md#11-text-normalization-truncate-and-wrap-termination-and-width-bounds)
12. [OathboundMenu cache key injectivity and pre-warm eviction immunity](invariants_and_proofs.md#12-oathboundmenu-cache-key-injectivity-and-pre-warm-eviction-immunity)
13. [HTTP `PackSnapshot` atomicity and RFC 9110 semantics](invariants_and_proofs.md#13-http-packsnapshot-atomicity-and-rfc-9110-semantics)
14. [Nexo merge preservation, overlay deduplication, and listener lifecycle](invariants_and_proofs.md#14-nexo-merge-preservation-overlay-deduplication-and-listener-lifecycle)
15. [Counterexample and regression matrix](invariants_and_proofs.md#15-counterexample-and-regression-matrix)

## 1. Canvas geometry and non-wrap bound

**Invariant (INV-01).** For every `PixelCanvas` with dimensions `(W, H)`: $$1 \le W \le 992, \qquad 1 \le H \le 360 = \texttt{SpriteAtlas.MAX\_CANVAS\_HEIGHT}$$ and the compiled `DialogBody.plainMessage(component, maxWidth)` passes $$M = \min(1024,\; W + 32) = W + 32 \le 1024.$$

**Proof.**

1. Paper's `DialogBody.plainMessage(Component, int width)` requires `width` in `[1, 1024]` and supplies `width` to Mojang's `MultiLineTextWidget` and `StringSplitter` wrap width.
2. Both `PixelCanvas.<init>` and `YamlMenu.load` reject any `W` outside `[1, 992]`. Therefore: $$33 \le W + 32 \le 992 + 32 = 1024 \implies \min(1024, W + 32) = W + 32.$$
3. By Theorem 3, every non-empty line emitted by `PixelCanvas.compile()` has total horizontal advance equal to `W` pixels.
4. Because `W < W + 32 = M` leaves 32 pixels of margin and every line contains zero breakable ASCII space characters (Theorem 4), Mojang's `StringSplitter` never triggers an automatic line break on any canvas line.
5. For Oathbound (`W = 680`, `H = 340`), `M = 712 <= 1024` and the line count is $\lfloor (340 - 1)/9 \rfloor + 1 = 38$, matching the 340-pixel vertical span (`37 * 9 + 7 = 340`). $\blacksquare$

## 2. SpaceFont binary completeness, minimality, and overflow safety

Let $B = 11$, $P\_b = \text{U+E000} + b$ with advance $+2^b$, and $N\_b = \text{U+E020} + b$ with advance $-2^b$ for $b \in {0, 1, \dots, 10}$. Define the domain $D = \[-2047, +2047] = \[-(2^{11} - 1),; +(2^{11} - 1)]$.

**Theorem (INV-02).**

1. **Completeness.** For every $dx \in D$, `DialogFonts.space(dx)` produces a string $E(dx)$ whose sum of glyph advances in `dialogapi:space`, `t0..t8`, `m0..m8`, and `y0..y359` equals $dx$.
2. **Single-sign minimality.** For $dx \ne 0$, $E(dx)$ uses glyphs of one sign in descending bit order $b\_1 > b\_2 > \dots > b\_k$, with length $|E(dx)| = \operatorname{popcount}(|dx|) \le 11$. No same-sign representation using ${ \pm 2^b : 0 \le b < 11 }$ can be shorter.
3. **Overflow safety.** For every 32-bit integer $dx \notin D$, including `Integer.MIN_VALUE` ($-2^{31}$), $-2048$, and $+2048$, `DialogFonts.space(dx)` throws `IllegalArgumentException`.

**Proof.**

1. _Completeness and uniqueness._ Every integer $n \in \[0, 2^{11} - 1]$ has a unique binary expansion $n = \sum\_{b=0}^{10} \beta\_b 2^b$ with $\beta\_b \in {0, 1}$. For $dx = 0$, $E(0) = \varepsilon$ has sum $0$. For $dx > 0$, `encodeSpace` emits $P\_b$ for each bit $\beta\_b = 1$ in descending order $b = 10, \dots, 0$, yielding advance $\sum \beta\_b (+2^b) = +dx$. For $dx < 0$, $n = -dx \in \[1, 2047]$ is exact without overflow because $dx \ge -2047 > -2^{31}$, emitting $N\_b$ with advance $\sum \beta\_b (-2^b) = -n = dx$.
2. _Single-sign minimality._ Suppose a multiset of same-sign basis elements ${2^{b\_i\}}$ sums to $n = |dx|$ with fewer than $\operatorname{popcount}(n)$ terms. Merging any duplicate pair $2^b + 2^b = 2^{b+1}$ decreases the term count until all exponents are distinct, producing a distinct-bit expansion of $n$ with fewer than $\operatorname{popcount}(n)$ terms. That contradicts uniqueness of binary representation.
3. _Table equivalence._ For $dx \in \[-1024, +1024]$, `SPACE_TABLE[dx + 1024]` stores `encodeSpace(dx)` directly in `DialogFonts.<clinit>`.
4. _Overflow guard (`BUG-05`)._ In Java two's-complement arithmetic, `Math.abs(Integer.MIN_VALUE) == Integer.MIN_VALUE < 0 < 2048`. The naive check `Math.abs(dx) >= (1 << 11)` evaluates to `false` on `Integer.MIN_VALUE`, and `encodeSpace` sees all low 11 bits of `0x80000000` equal to zero, returning `""` instead of throwing. Replacing the guard with `dx <= -(1 << BITS) || dx >= (1 << BITS)` evaluates `-2147483648 <= -2048` as `true` without negation, throwing `IllegalArgumentException` for every $dx \notin \[-2047, 2047]$. $\blacksquare$

Verified over all 4,095 valid values and out-of-range sentinels in `CanvasAndFontPropertiesTest.pt09_exhaustiveSpaceFontCompletenessMinimalityAndOverflowRejection`.

## 3. PixelCanvas cursor X conservation induction

**Theorem (INV-03).** Let $L\_i$ be any non-empty line (`lines[i].used == true`) of a compiled `PixelCanvas(atlas, W, H)`. After `L_i.finish(W)` completes, Minecraft's horizontal cursor on line $i$ equals $W$ pixels, and every sprite, hitbox, and text run starts at its target coordinate $x$.

**Proof by induction on calls to `Line.emit` and `Line.moveTo`.**

Maintain the loop invariant $\mathcal{I}$. Let $C\_{\text{sim\}}$ be the cumulative pixel advance of all Adventure `Component` nodes appended to `out` plus all glyphs buffered in `run`. Then $C\_{\text{sim\}} = \texttt{cursor}$.

* **Base case.** Initially `out` is empty, `run` is empty, and `cursor = 0`, so $C\_{\text{sim\}} = 0 = \texttt{cursor}$.
* **Inductive step for `moveTo(targetX)`.** Let $dx = \texttt{targetX} - \texttt{cursor}$.
  * If $dx = 0$, no glyphs emit and `cursor` is unchanged, so $\mathcal{I}$ holds.
  * If $dx \ne 0$ and `!run.isEmpty() && !bold && click == null && hover == null`, `DialogFonts.space(dx)` appends to `run`. Every font emitted by `PixelCanvas` (`y*`, `t*`, `m*`, `space`) embeds `SPACE_PROVIDER_JSON`, so `DialogFonts.space(dx)` advances the cursor by $dx$ (Theorem 2). Thus $C'_{\text{sim\}} = C_{\text{sim\}} + dx = \texttt{targetX} = \texttt{cursor}'$.
  * Otherwise, `flush()` transfers `run` to `out` without changing $C\_{\text{sim\}}$, then appends `Component.text(DialogFonts.space(dx), SPACE_STYLE)`, advancing $C\_{\text{sim\}}$ by $dx$ to $\texttt{targetX} = \texttt{cursor}'$.
* **Inductive step for `emit(chars, adv, x, ...)`.** The precondition requires `adv` to equal the sum of Mojang advances of `chars` under `(font, bold)`:
  * For sprites and hitboxes, `adv = SpriteAtlas.computeAdvance(img) = rightmostOpaqueX + 2`, or `1` when all pixels have alpha `0`, matching Mojang's `BitmapProvider.getActualGlyphWidth`.
  * For non-bold text and micro text, `s` passes through `normalizeText` or `normalizeMicroText`, each `' '` becomes `DialogFonts.space(sp)`, and each printable glyph adds `charWidth(ch, false)` or `microCharAdvance(ch)`.
  * For bold text, each non-space word adds `measure(w, true) = sum(base(c) + 1)`, matching Minecraft's +1px bold bitmap advance while keeping space jumps outside bold spans.
  * On the fused same-style path, either $dx = 0$ or `!bold && click == null && hover == null` appends `DialogFonts.space(dx)` and `chars`, moving $C\_{\text{sim\}}$ to `x + adv = cursor'`.
  * On the style-change path, `moveTo(x)` moves $C\_{\text{sim\}}$ to `x`, `flush()` preserves $C\_{\text{sim\}}$, and buffering `chars` sets $C'\_{\text{sim\}} = x + \texttt{adv} = \texttt{cursor}'$.
* **Termination.** `finish(W)` calls `moveTo(W)` and `flush()`. That empties `run` and sets $C\_{\text{sim\}} = W$. Because `lines[lastLine]` is marked `used = true`, the final line spans width `W` and anchors the dialog width to `(W, H)`. $\blacksquare$

Verified by Minecraft font JSON and PNG simulation across 1,440 Oathbound states and 1,000 seeded fuzzed canvases in `CanvasAndFontPropertiesTest` and `OathboundUiPropertiesTest`.

## 4. Zero breakable ASCII spaces and line-splitting immunity

**Invariant (INV-04).** For every compiled `Component c = canvas.compile()`: $$\texttt{PlainTextComponentSerializer.plainText().serialize(c)} \cap \{\text{U+0020}, \text{U+000D}, \text{U+0009}\} = \emptyset.$$

**Proof.**

1. Sprites and hitboxes emit only PUA codepoints in `U+E100..U+F8FF`, and cursor jumps emit only PUA codepoints in `U+E000..U+E02A`.
2. Text and micro strings pass through `DialogFonts.normalizeText` or `DialogFonts.normalizeMicroText`, which drop every control character `c < 32 || c == 127`, removing `\r`, `\t`, and `\n` from inline text.
3. In `PixelCanvas.compile()`, non-bold text replaces every `' '` (U+0020) with `DialogFonts.space(sp)` (`U+E002` for 4px vanilla space, `U+E001 U+E000` for 3px micro space). Bold text skips `' '` runs by incrementing `curX += sp` and emitting only non-space tokens via `moveTo(curX)`.
4. Only explicit `Component.newline()` separators appear between the `lastLine + 1` rows. No U+0020 character enters the compiled component tree. $\blacksquare$

## 5. Inline space-run fusion safety

**Invariant (INV-05).** `PixelCanvas.Line` fuses a horizontal cursor jump `DialogFonts.space(dx)` into the active `run` buffer only when `!bold && click == null && hover == null`.

**Proof.**

1. _Why `click == null && hover == null` is required._ Minecraft computes a component's interactive bounding box from the union of glyph boxes inside that styled `Component`. Appending `DialogFonts.space(dx)` inside a clickable hitbox component would stretch its click box across `[x_hit + adv_hit, x_next]` and trigger the wrong action on neighboring widgets. Flushing before `moveTo` isolates every `ClickEvent` and `HoverEvent` to its single hitbox glyph.
2. _Why `!bold` is required._ Bold styling alters bitmap glyph advance behavior in Minecraft's `Font.StringRenderOutput`. Flushing bold runs before `SPACE_STYLE` guarantees space glyphs always render with `bold = false` and exact advance `dx`.
3. _Why plain fusion is sound._ Every font (`y*`, `t*`, `m*`) includes the same `SPACE_PROVIDER_JSON` (`U+E000..U+E02A`), and space glyphs draw no pixels so `color` and `shadow` have no visual effect on them. $\blacksquare$

## 6. Mojang bitmap font ascent and height condition

**Theorem (INV-06).** Every bitmap font provider written to `assets/dialogapi/font/*.json` satisfies Mojang's loading requirement: $$\texttt{ascent} \le \texttt{height}.$$

**Proof.** Minecraft's `BitmapProvider.Definition` codec rejects any provider where `ascent > height` and fails the entire font file. Check all three provider groups:

1. **Text and micro fonts (`t0..t8`, `m0..m8`).** `DialogFonts.checkShift(s)` enforces $s \in \[0, 8]$, `height = 8`, and `ascent = 7 - s <= 7 < 8 = height`.
2. **Packed icon sheets (`sprites_8`, `sprites_16`, `sprites_24` in `y<N>.json`).** `SpriteAtlas.requireValidY(y)` enforces $y \in \[0, 359]$, `height` is in `{8, 16, 24}`, and `ascent = 7 - y <= 7 < 8 <= height`.
3. **Standalone sprites, bars, and hitboxes in `y<N>.json`.** `SpriteAtlas.registerStandalone` sets `cellH = Math.max(8, h)` and pads any image with $h < 8$ (such as a 1px divider) to `cellH = 8`. Since $y \ge 0$, `ascent = 7 - y <= 7 < 8 <= cellH = height`.

Conversely, `y = -2` would emit `ascent = 9 > 8`, and an unpadded 1px sprite at `y = 0` would emit `ascent = 7 > 1`, both rejected by Mojang's loader. Enforcing `y >= 0`, `s >= 0`, and `cellH = max(8, h)` is therefore necessary and sufficient. $\blacksquare$

## 7. Private Use Area injectivity and range bounds

**Invariant (INV-07).** All custom glyphs lie in disjoint subsets of the BMP Private Use Area `U+E000..U+F8FF`:

| Subsystem                           | Codepoint range    | Capacity | Purpose                              |
| ----------------------------------- | ------------------ | -------: | ------------------------------------ |
| `DialogFonts` positive spaces       | `U+E000 .. U+E00A` |       11 | $+2^0 \dots +2^{10}$ px              |
| `DialogFonts` negative spaces       | `U+E020 .. U+E02A` |       11 | $-2^0 \dots -2^{10}$ px              |
| `SpriteAtlas` icons and standalones | `U+E100 .. U+F8FF` |    6,144 | Packed icons, panels, bars, hitboxes |

**Proof.**

1. `0xE00A < 0xE020` and `0xE02A < 0xE100`, so space glyphs and sprite glyphs never collide.
2. In `SpriteAtlas`, `allocCodepoint(id)` checks `id != null && !id.isBlank()`, rejects duplicate IDs (`!byId.containsKey(id)`) before incrementing `nextCodepoint`, and rejects `nextCodepoint > 0xF8FF` with `IllegalStateException` before overflowing into `U+F900+`.
3. Starting at `0xE100` and incrementing by 1 per accepted sprite makes $\text{id} \mapsto \text{codepoint}$ injective into `[0xE100, 0xF8FF]`. $\blacksquare$

## 8. Last-painter-wins hit-test soundness

**Invariant (INV-08).** Let hit regions be added in order $R\_0, R\_1, \dots, R\_{k-1}$ where $R\_i = \[x\_i, x\_i + w\_i) \times \[y\_i, y\_i + h\_i)$ with action $a\_i$. For any pixel $(px, py)$, `PixelCanvas.hitTest(px, py)` returns $a\_j$ for the largest index $j$ with $(px, py) \in R\_j$, or `null` if none contains $(px, py)$.

**Proof.**

1. `PixelCanvas.compile()` emits `hitRegions` onto line 0 in insertion order $R\_0, R\_1, \dots, R\_{k-1}$.
2. In Minecraft's `GuiGraphics` and `StringWidget` click resolution, later glyphs paint over earlier glyphs and win overlapping clicks.
3. `PixelCanvas.hitTest` iterates `for (int i = hitRegions.size() - 1; i >= 0; i--)` and returns the first half-open match `[x, x + w) x [y, y + h)`. Half-open intervals partition adjacent boxes `[x, x+w)` and `[x+w, x+2w)` without double-matching shared edges. $\blacksquare$

## 9. Multi-version overlay partition, Mojang `PackFormat` codec, and GLSL contracts

**Theorem (INV-09).** Let $\mathcal{F} = {75, 76, \dots, 104}$ be the target Minecraft resource-pack format range (`1.21.11` through `26.4`).

1. **Disjoint partition.** With $I\_{75} = \[75, 96]$ (`oath_v75`) and $I\_{97} = \[97, 104]$ (`oath_v97`): $$I_{75} \cap I_{97} = \emptyset, \qquad I_{75} \cup I_{97} = [75, 104] = \mathcal{F}, \qquad \forall f \notin \mathcal{F}: f \notin I_{75} \cup I_{97}.$$ Every supported client loads one shader overlay and zero root shaders (`assets/minecraft/shaders/*` does not exist at the pack root).
2. **Mojang `PackFormat` compliance.** Because `min_format = 75 > 64`, Mojang's 1.21.9+ `PackMetadataSection` and `OverlayMetadataSection` codecs forbid `pack_format`, `supported_formats`, and overlay `formats`. `ResourcePackBuilder.buildPackMcmeta` writes only `min_format` and `max_format` in both `pack` and `overlays.entries[*]`.
3. **ZIP streaming order.** `PackIO.toZip()` writes `pack.mcmeta` as ZIP entry 0, followed by all remaining entries in lexicographical `TreeMap` order with fixed `LocalDateTime(2025, 1, 1, 0, 0, 0)` (`BUG-03`). Streaming readers (`unnamed-creative` and Nexo) parse `overlays` metadata before scanning `oath_v75/*` and `oath_v97/*`. Root `unknownFiles` stays empty, and SHA-1 digests match across timezones.
4. **GLSL ABI contracts.**
   * `oath_v75` (Minecraft 1.21.11 to 26.2, formats `75` to `96`): `#version 330`, `#moj_import <minecraft:globals.glsl>`, no `GL_ARB_separate_shader_objects`, no `layout(location = ...)`, and `DynamicTransforms` order `(ModelViewMat, ColorModulator, ModelOffset, TextureMat)`.
   * `oath_v97` (Minecraft 26.3 to 26.4, formats `97` to `104`): `#version 330`, `#extension GL_ARB_separate_shader_objects : require`, `#include <minecraft:globals.glsl>`, matching `layout(location = 0..2)` varyings between `position_tex_color.vsh` and `.fsh`, and `DynamicTransforms` order `(ModelViewMat, TextureMat, ColorModulator, ModelOffset)`.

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

1. _Orthographic versus perspective discrimination._ Minecraft's 2D GUI pass constructs an orthographic projection over $\[0, W\_{\text{gui\}}] \times \[0, H\_{\text{gui\}}]$ with top-left origin: $$\text{ProjMat}_{\text{ortho}} = \begin{pmatrix} \frac{2}{W_{\text{gui}}} & 0 & 0 & -1 \\ 0 & -\frac{2}{H_{\text{gui}}} & 0 & 1 \\ 0 & 0 & -\frac{2}{f-n} & -\frac{f+n}{f-n} \\ 0 & 0 & 0 & 1 \end{pmatrix}.$$ In GLSL column-major indexing `proj[col][row]`:
   * `proj[0][0]` $= \frac{2}{W\_{\text{gui\}}} > 0 \implies \texttt{halfWidth} = \frac{1}{\texttt{proj\[0]\[0]\}} = \frac{W\_{\text{gui\}}}{2}$.
   * `proj[1][1]` $= -\frac{2}{H\_{\text{gui\}}} \implies \texttt{height} = \frac{2}{|\texttt{proj\[1]\[1]}|} = H\_{\text{gui\}}$.
   * `proj[2][3]` $= 0$. Any 3D perspective projection has `proj[2][3] = -1`, so `abs(proj[2][3]) > 0.001` returns `0.0` and never discards world geometry, signs, or entities.
2. _Dummy footer quad containment._ Minecraft centers the `notice` exit button at $x\_{\text{center\}} = \frac{W\_{\text{gui\}}}{2}$ inside the 33px bottom footer band $y \in \[H\_{\text{gui\}} - 33,; H\_{\text{gui\}}]$. For `width = 2`, all four vertices satisfy: $$x \in \left[\frac{W_{\text{gui}}}{2} - 1,\; \frac{W_{\text{gui}}}{2} + 1\right] \implies |x - \texttt{halfWidth}| \le 1.0 \le 2.5,$$ and $y \in \[H\_{\text{gui\}} - 33, H\_{\text{gui\}}] \subset \[H\_{\text{gui\}} - 34, H\_{\text{gui\}} + 1]$. All four vertices evaluate `isDummyFooterCorner == 1.0`.
3. _Interpolation soundness._ Because `oathHiddenFooter` is `noperspective` and equals `1.0` at all four corners of the dummy quad, every interior fragment receives `1.0 > 0.999` and discards in `position_tex_color.fsh`. Any normal button (such as `width = 90` or `200`) has vertices at $|x - \texttt{halfWidth}| \ge 45 > 2.5$, yielding `0.0` at all four corners so zero fragments discard. $\blacksquare$

## 11. Text normalization, `truncate`, and `wrap` termination and width bounds

**Theorem (INV-11).** Let $\nu = \texttt{DialogFonts.normalizeText}$ and $\mu\_b(s) = \texttt{DialogFonts.measure}(s, b)$.

1. **Glyph coverage and homomorphism.** Every character in $\nu(s)$ belongs to $\Sigma\_{\text{ascii\}} = \[\text{U+0020}, \text{U+007E}] \cup {\text{U+2219\}}$, a subset of `assets/ascii_rows.json` (`minecraft:font/ascii.png`). Moreover, $\nu(\nu(s)) = \nu(s)$ and $\mu\_b(s) = \mu\_b(\nu(s))$ for every Java `String s`.
2. **`truncate` width bound and idempotency.** For all $s$, $W \ge 0$, and $b \in {\text{false}, \text{true\}}$: $$\mu_b(\texttt{truncate}(s, W, b)) \le W, \qquad \texttt{truncate}(\texttt{truncate}(s, W, b), W, b) = \texttt{truncate}(s, W, b).$$
3. **`wrap` termination, blank-line preservation, and width bound.** For all $s$, $W > 0$, and $b$:
   * `wrap(s, W, b)` terminates in $O(|s|)$ time.
   * Empty lines created by `\n` remain verbatim as `""` elements.
   * Whenever $W \ge \max\_{c \in \Sigma\_{\text{ascii\}}} \texttt{charWidth}(c, b)$ (`7` normal, `8` bold), every output line $\ell \in \texttt{wrap}(s, W, b)$ satisfies $\mu\_b(\ell) \le W$, including arbitrarily long unbreakable words.

**Proof.**

1. `normalizeTextChar` keeps `[32..126] ∪ {'\u2219'}` unchanged, strips `< 32` and `127` to `0`, maps `·` and `•` to `\u2219`, maps `—` and `–` to `-`, maps curly quotes to ASCII quotes, and maps remaining codepoints to `?` in `[32..126]`. Since `charWidth` calls `normalizeTextChar` first, $\mu\_b(s) = \sum \texttt{charWidth}(s\_i, b) = \mu\_b(\nu(s))$.
2. In `truncate`, if $W \le 0$ it returns `""` with width `0 <= 0`. If $\mu\_b(\nu(s)) \le W$, it returns $\nu(s)$. Otherwise let $e = \mu\_b(\text{".."})$ (`4` or `6`). When $e \le W$, the loop maintains $w \le W - e$ and appends `".."`, so total width is $w + e \le W$. When $W < e$ (`BUG-15`), `limit = W`, the loop maintains $w \le W$, and `".."` is omitted, so total width is $w \le W$. Because the output $r$ is normalized with $\mu\_b(r) \le W$, calling `truncate(r, W, b)` returns $r$ unchanged.
3. In `wrap`, `text.split("\n", -1)` preserves leading, interior, and trailing empty lines. Words with $\mu\_b(\text{word}) > W$ enter a character loop that flushes `cur` whenever `!cur.isEmpty() && curW + cw > W`. Whenever `cw <= W`, every emitted line satisfies `curW <= W`, and each iteration consumes one character, guaranteeing $O(|s|)$ termination. $\blacksquare$

Fuzzed over 2,000 `truncate` cases and 1,500 `wrap` cases in `CanvasAndFontPropertiesTest.pt11_*`.

## 12. OathboundMenu cache key injectivity and pre-warm eviction immunity

**Theorem (INV-12).** Let $R(s, c, p, h)$ be the canonical rendered UI (either compiled YAML JSON when $p = \text{true}$ or `FallbackModel` when $p = \text{false}$) for session $s$, `RenderContext` $c$, `hasPack` $p$, and `hideFooter` $h$.

1. **CacheKey injectivity.** $$R(s_1, c_1, p_1, h_1) \ne R(s_2, c_2, p_2, h_2) \implies \texttt{cacheKey}(s_1, c_1, p_1, h_1) \ne \texttt{cacheKey}(s_2, c_2, p_2, h_2).$$
2. **Cooldown bucket exactness (`BUG-02`).** Define $$\beta(\text{sec}) = \begin{cases} 0 & \text{sec} \le 0 \\ \text{sec} & 1 \le \text{sec} < 60 \\ 60 + \lceil \text{sec} / 60 \rceil & \text{sec} \ge 60 \end{cases}$$ where $\lceil \text{sec} / 60 \rceil = (\text{sec} + 59) / 60$. Then $\beta(a) = \beta(b)$ holds if and only if both states produce the same button mode (`cooldown` or ready) and the same rendered cooldown label (`1S..59S`, `1M`, `2M`, and so on).
3. **Fast-slot soundness and pre-warm eviction immunity.** `fastSlot` is non-negative only when `hasPack == true`, `s.variant in {0, 1, 2}`, `s.armed == (s.variant == 2)`, `registry.get(boundId) == null`, `cooldownSec <= 0`, `kitClaimed == false`, `fastGen == engine.packGeneration()`, and `(realmTitle, realmSubtitle, hideFooter)` match the pre-warmed values. The slot index `(selIdx * 2 + compare) * 3 + variant` maps bijectively onto `[0, 6N - 1]` (`[0, 35]` for 6 classes). Pre-warmed dialogs live in `OathboundMenu.fastCache` (`DialogEngine.IndexedCache`) and `DialogEngine.pinnedCache`, separate from the bounded dynamic `dialogCache`, so clearing `dialogCache` at `maxCacheEntries` never evicts them.

**Proof.**

1. Every field read by `OathboundMenu.buildState` and `buildFallbackModel` is a typed component of `CacheKey`: `selectedDef(s).id()`, `s.compare`, `s.armed`, `Objects.toString(s.feedback, "")`, `s.feedbackRgb & 0xFFFFFF`, normalized `boundId`, `cooldownBucket(ctx.cooldownSec())`, `ctx.kitClaimed()`, `hasPack`, `hideFooter`, `realmTitle`, and `realmSubtitle`. Neither method renders `ctx.mastery()`. Because `CacheKey` is a Java `record` rather than a delimiter-joined string, equal keys imply identical inputs and identical output $R$. By contrapositive, distinct outputs imply distinct keys.
2. For $\beta$, $\text{sec} \le 0$ maps to `0`, $\text{sec} \in \[1, 59]$ maps injectively to `[1, 59]` (`"<sec>S"`), and $\text{sec} \ge 60$ maps to $60 + \lceil \text{sec}/60 \rceil \ge 61$ (`"<ceil(sec/60)>M"`). Thus `0s` (`0`), `45s` (`45`), `60s` (`61`, `"1M"`), and `61s` (`62`, `"2M"`) are pairwise distinct. $\blacksquare$

Verified across 2,400 randomized states, explicit `BUG-02` counterexamples, and a 2,500-key cache thrash in `OathboundUiPropertiesTest.pt12_*`.

## 13. HTTP `PackSnapshot` atomicity and RFC 9110 semantics

**Invariant (INV-13).**

1. **Snapshot atomicity (`BUG-08`).** `HttpPackHost` stores all active pack state in one immutable `volatile PackSnapshot(BuiltPack pack, UUID packUuid, String resolvedUrl)`. Both `handle()` and `sendToPlayer()` read `snapshot` once into a local variable `s`. Every `200 OK` response therefore satisfies: $$\texttt{ETag} = \text{"\""} + \texttt{SHA-1}(\text{responseBody}) + \text{"\""}$$ and every `player.setResourcePack(...)` call receives a consistent `(uuid, url, sha1Bytes)` triple even during concurrent reloads.
2. **RFC 9110 method precedence.** `GET` and `HEAD` are checked before `If-None-Match` (RFC 9110 sections 9.1 and 13.1.2). Any other method (`POST`, `PUT`, `DELETE`) returns `405 Method Not Allowed` with `Allow: GET, HEAD` even when a matching `If-None-Match` header is sent.
3. **Cache-Control separation.** `/<sha1>.zip` returns `Cache-Control: public, max-age=31536000, immutable`. Mutable `/dialogapi-pack.zip` returns `Cache-Control: no-cache` so proxies and clients never pin stale pack bytes across reloads.
4. **Weak, list, and wildcard ETag matching.** `matchesIfNoneMatch` implements RFC 9110 section 8.8.3.2 weak comparison across comma-separated lists, stripping optional `W/` prefixes and matching `*`.
5. **Path containment.** Path matching compares `ex.getRequestURI().getRawPath()` against `{"/" + sha1 + ".zip", "/dialogapi-pack.zip"}` and rejects traversal paths (`/..`, `/%2e%2e/`) with `404`.

Verified with live ephemeral-port HTTP requests and an 8-reader, 1-writer concurrent stress test in `HttpPackHostPropertiesTest.pt13_*`.

## 14. Nexo merge preservation, overlay deduplication, and listener lifecycle

**Invariant (INV-14).** Let $N$ be a Nexo `ResourcePack` with `PackMeta`, `FilterMeta`, `LanguageMeta`, `SodiumMeta`, `OverlaysMeta` (directories $O\_N$), `pack.png` icon $I\_N$, and language maps $L\_N$, and let $D$ be DialogAPI's pack with overlays $O\_D = {\texttt{oath\_v75}, \texttt{oath\_v97\}}$.

1. **Non-destructive preservation (`BUG-01`).** After `NexoPackHost.mergePreservingMetadata` under either `MergeStrategy.override()` or `MergeStrategy.mergeAndKeepFirstOnError()`:
   * Every non-overlay `MetadataPart` in $N$ (`PackMeta`, `FilterMeta`, `LanguageMeta`, `SodiumMeta`) stays intact.
   * Whenever $I\_N \ne \text{null}$, `target.icon()` equals $I\_N$.
   * For every language file in $N$, every existing translation key in $L\_N$ stays intact while missing keys from $D$ (such as `menu.custom_screen_info.tooltip`) merge via `putIfAbsent`.
2. **Idempotent overlay deduplication.** Let $M(N, D)$ be the merge operation. For every $k \ge 1$, the `OverlaysMeta` directories of $M^k(N, D)$ equal the duplicate-free, order-preserving set union $O\_N \cup O\_D$.
3. **Zero listener leaks (`PR1-01`).** `new NexoPackHost(...)` performs zero Bukkit listener registrations (`isRegistered() == false`). `start(...)` registers at most once via `registered.compareAndSet(false, true)`, `stop()` unregisters via `registered.compareAndSet(true, false)` and `HandlerList.unregisterAll(this)`, and `DialogEngine.rebuildInternal()` compares `packHost.id()` against `PackHost.resolveId(mode)` without constructing throwaway hosts when the mode has not changed.
4. **Main-thread safety.** `onNexoPostPackGenerate` never calls `ensurePackBuilt.get()` off the Bukkit primary thread. If the staged ZIP file is missing on an async thread while `builtPack` is cached in memory, it rewrites the cached bytes directly through file I/O.

Verified across both `MergeStrategy` modes, repeated `k = 1..5` merges, language preservation, and listener lifecycle checks in `PackAndShaderPropertiesTest.pt06_*` and `CanvasAndFontPropertiesTest.pt14_*`.

## 15. Counterexample and regression matrix

### Historical rendering and protocol regressions

| ID        | Counterexample                                                                                                                     | Root cause                                                                 | Fix and location                                                                                                                                     | Property test     |
| --------- | ---------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------- | ---------------------------------------------------------------------------------------------------------------------------------------------------- | ----------------- |
| `HIST-01` | Dialog packet over 60 KB or over 400 line-0 nodes when drawing per-pixel rectangles or tiled hitboxes                              | Unpacked sprites, multi-glyph hitboxes, unfused space runs                 | Packed 8/16/24px sheets, single-glyph hitboxes, inline space-run fusion (`SpriteAtlas.java`, `PixelCanvas.java`)                                     | `PT-01`           |
| `HIST-02` | Unwanted hover tooltips emitting `hover_event` in dialog JSON                                                                      | `HoverEvent` attached to card and CTA hitboxes                             | Zero `hover_event` on Oathbound YAML menu (`oathbound.yml`, `YamlMenu.java`)                                                                         | `PT-02`           |
| `HIST-03` | Redundant `"color":"white"`, `"bold":false`, `"italic":false`, `"shadow_color":0` on child nodes                                   | Explicit default styles emitted on every child component                   | Root sets defaults once and child nodes omit defaults (`PixelCanvas.java`)                                                                           | `PT-03`           |
| `HIST-04` | Minecraft 1.21.9+ rejects `pack.mcmeta` with `min_format: 75` plus legacy `pack_format`, `supported_formats`, or overlay `formats` | Mojang `PackFormat` forbids legacy keys when `min_format > 64`             | Emit only `min_format` and `max_format` (`ResourcePackBuilder.java`)                                                                                 | `PT-04`           |
| `HIST-05` | Nexo and `unnamed-creative` put `oath_v75/*` into `unknownFiles` when ZIP entries sort `oath_v75/` before `pack.mcmeta`            | Streaming ZIP reader must read `pack.mcmeta` overlays before overlay files | Write `pack.mcmeta` as ZIP entry 0 (`PackIO.java`)                                                                                                   | `PT-05`           |
| `HIST-06` | Minecraft 1.21.11 to 26.2 crashes on `#include` and `GL_ARB_separate_shader_objects`, or 26.3 to 26.4 renders a broken UBO         | Shared root shaders are incompatible across formats 75 to 96 and 97 to 104 | Disjoint overlays `oath_v75` (`75..96`) and `oath_v97` (`97..104`), zero root shaders (`ResourcePackBuilder.java`, `shaders/v75/*`, `shaders/v97/*`) | `PT-07`           |
| `HIST-07` | Vanilla `Close` button stays visible below the canvas, or 3D world geometry discards                                               | Missing orthographic check (`proj[2][3]`) or wrong footer bounds           | `isDummyFooterCorner` checks `proj[0][0] > 0 && abs(proj[2][3]) <= 0.001` (`position_tex_color.vsh`)                                                 | `PT-07`, `INV-10` |
| `HIST-08` | Mojang font loader rejects `y0.json` for a 1px divider (`height=1, ascent=7`)                                                      | `ascent > height` violates Mojang's `BitmapProvider` rule                  | Pad standalones to `cellH = max(8, h)` and require `y >= 0` (`SpriteAtlas.java`, `DialogFonts.java`)                                                 | `PT-10`           |
| `HIST-09` | Dialog text wraps mid-line in `MultiLineTextWidget`                                                                                | Breakable ASCII `U+0020` emitted inside `plain_message`                    | Replace spaces with `DialogFonts.space(sp)` or bold cursor jumps (`PixelCanvas.java`)                                                                | `PT-10`           |
| `HIST-10` | Clicking one button fires an adjacent button's action                                                                              | Cursor jump fused inside a `ClickEvent` component                          | Flush before `moveTo` whenever \`bold                                                                                                                |                   |
| `HIST-11` | Text or sprites drift horizontally by 1 to 4 pixels on the client                                                                  | Hardcoded width disagrees with the PNG's rightmost non-transparent pixel   | `SpriteAtlas.computeAdvance` computes advance from PNG pixels (`SpriteAtlas.java`, `DialogFonts.java`)                                               | `PT-11`           |
| `HIST-12` | Vanilla dark overlay or heavy Gaussian blur obscures the screen                                                                    | Default `inworld_menu_background.png` and `box_blur.fsh`                   | Matte backdrop PNG and 3-tap `box_blur.fsh` per overlay (`ResourcePackBuilder.java`)                                                                 | `PT-04`, `PT-07`  |

### Formal audit counterexamples and PR #1 regressions

| ID       | Counterexample                                                                                                                                                                                       | Root cause                                                                                                                                   | Fix and location                                                                                                                                                                                                                 | Property test    |
| -------- | ---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ---------------- |
| `PR1-01` | Running `/dialogapi reload` `N` times under Nexo leaks `N` orphaned `NexoPackHost` listeners                                                                                                         | `NexoPackHost` constructor called `registerEvents` and `rebuildInternal` created a throwaway host                                            | Register only in `start()`, unregister in `stop()`, guard `rebuildInternal` with `PackHost.resolveId(mode)` (`NexoPackHost.java`, `PackHost.java`, `DialogEngine.java`)                                                          | `PT-06`, `PT-14` |
| `PR1-02` | Editing a drop-in `<= 24x24` PNG in `assets/` and running `/dialogapi reload` serves old pixels                                                                                                      | `SpriteAtlas.SHEET_PNG_CACHE` keyed only on sprite IDs                                                                                       | Key `SHEET_PNG_CACHE` on sprite IDs, dimensions, CRC32, and 64-bit FNV-1a pixel digest (`SpriteAtlas.java`)                                                                                                                      | `PT-14`          |
| `BUG-01` | Merging DialogAPI into a Nexo pack with `FilterMeta`, `LanguageMeta`, `SodiumMeta`, `nexo_legacy` overlay, and `en_us` translations clobbers metadata or duplicates `oath_v75` and `oath_v97`        | Only `PackMeta` and `icon` were snapshotted; `OverlaysMeta` was overwritten or duplicated                                                    | Snapshot all `MetadataPart`s, `icon`, and `Language` maps; restore base parts and deduplicate unioned `OverlaysMeta` by `directory` (`NexoPackHost.java`)                                                                        | `PT-06`          |
| `BUG-02` | Cooldown `0s` collides with `45s` (`0/60 == 45/60`), `60s` (`1M`) collides with `61s` (`2M`), distinct `feedbackRgb` or titles collide, or cache churn evicts pre-warmed menus                       | `CacheKey` used `cooldownSec / 60`, omitted `feedbackRgb`, `realmTitle`, `realmSubtitle`, and `hideFooter`, and dynamic cache lacked pinning | Exact `cooldownBucket` bijection, full `CacheKey` record, `fastGen` coherence, isolated `IndexedCache` and `DialogEngine.pinDialog` (`OathboundMenu.java`, `DialogEngine.java`)                                                  | `PT-12`          |
| `BUG-03` | Building the same pack under `UTC`, `America/New_York`, and `Asia/Shanghai` yields different ZIP bytes and SHA-1 digests                                                                             | `ZipEntry.setTime(long)` uses the JVM default `TimeZone` for DOS local time                                                                  | Use `ZipEntry.setTimeLocal(LocalDateTime.of(2025, 1, 1, 0, 0, 0))` (`PackIO.java`)                                                                                                                                               | `PT-08`          |
| `BUG-04` | Normal class tagline with `—` or text containing `·`, `\n`, `\r`, `\t`, or non-ASCII renders tofu boxes and drifts cursor X                                                                          | Those codepoints are absent from `minecraft:font/ascii.png`                                                                                  | Replace `—` with `-` in `classes.yml`; centralize `normalizeTextChar`, `normalizeText`, and `normalizeMicroText` across `measure`, `wrap`, `truncate`, and `PixelCanvas` (`classes.yml`, `DialogFonts.java`, `PixelCanvas.java`) | `PT-10`, `PT-11` |
| `BUG-05` | `DialogFonts.space(Integer.MIN_VALUE)` returns `""` instead of throwing                                                                                                                              | `Math.abs(Integer.MIN_VALUE)` overflows to a negative number `< 2048`                                                                        | Check \`dx <= -(1 << 11)                                                                                                                                                                                                         |                  |
| `BUG-06` | A modified client sends a forged `PlayerCustomClickEvent` with `{action:"console:op Attacker"}` while viewing `welcome.yml`                                                                          | Declarative click dispatcher ran `console:` and `command:` strings without a session whitelist                                               | Store `canvas.allowedActions()` in `ActiveSession` and reject unlisted actions (`PixelCanvas.java`, `DialogEngine.java`)                                                                                                         | `PT-14`          |
| `BUG-07` | `registerIcon("big", 32x32)`, `y = -1`, `shift = 9`, duplicate sprite ID, PUA past `U+F8FF`, or `drawBar(..., total != 10)` corrupts the atlas or throws `ArrayIndexOutOfBoundsException`            | Missing bounds checks and hardcoded bar denominator `10`                                                                                     | Validate `1 <= w,h <= 24`, `0 <= y < 360`, `0 <= shift < 9`, reject duplicate IDs, enforce `<= 0xF8FF`, and scale `drawBar` by `total` (`SpriteAtlas.java`, `DialogFonts.java`, `PixelCanvas.java`, `YamlMenu.java`)             | `PT-10`          |
| `BUG-08` | Concurrent reload tears `(zipBytes, sha1Hex, packUuid)`; `POST` with matching `If-None-Match` returns `304`; `/dialogapi-pack.zip` sends `immutable`; weak `W/"..."` ETag misses `304`               | Separate `volatile` fields, ETag checked before HTTP method, single `Cache-Control` for both routes                                          | Atomic `volatile PackSnapshot`, check `GET`/`HEAD` (else `405` plus `Allow`) first, `no-cache` on alias and `immutable` on `/<sha1>.zip`, RFC 9110 weak and list ETag matching (`HttpPackHost.java`)                             | `PT-13`          |
| `BUG-09` | A player in the native fallback dialog or sending forged `oath:arm` or `oath:confirm` clicks can re-confirm an already-bound class or bypass cooldown                                                | Fallback dialog omitted `alreadyBound` and `onCooldown` states and `oath:arm` had no guard                                                   | Mirror `alreadyBound` and `onCooldown` in `buildFallbackModel` and `buildNativeFallback`, and enforce both guards in `OathboundMenu.applyAction` (`OathboundMenu.java`, `OathboundPlugin.java`)                                  | `PT-14`          |
| `BUG-10` | A Miner breaks Diamond Ore with Silk Touch or with `dropItems=false`, places it again, and farms infinite bonus diamonds                                                                             | `onBlockBreak` ignored `Enchantment.SILK_TOUCH` and `e.isDropItems()`                                                                        | Guard Miner and Farmer bonus drops on `e.isDropItems()` and `!hasSilkTouch(mainHand)` (`OathboundListener.java`)                                                                                                                 | `PT-14`          |
| `BUG-11` | `YamlMenu.Condition("flag", true, "foo")` matches `Boolean.FALSE`; `Val` parses `"{a}}"` as key `"a}"`                                                                                               | `expectTrue = false` compared `false == false`; `Val` only checked the last character `'}'`                                                  | Exact boolean string comparison in `Condition.test` and `indexOf('}', 1) == len - 1` in `Val.of` (`YamlMenu.java`)                                                                                                               | `PT-10`          |
| `BUG-12` | Clearing `switched_at_ms` in PDC or NTP skew producing a future timestamp leaves a stale cooldown after `load(player)`                                                                               | Separate cache map did not clear absent keys; negative elapsed inflated cooldown                                                             | Replace consolidated `State` record on `load(player)` and clamp `elapsed = Math.max(0L, now - switchedAtMs)` (`PlayerClassStore.java`)                                                                                           | `PT-14`          |
| `BUG-13` | With `pack.hosting: none`, a failed resource pack from another plugin flips `packLoaded` to `false`                                                                                                  | `DisabledPackHost` inherited `matchesPackUuid() == true`                                                                                     | Override `DisabledPackHost.matchesPackUuid` to return `false` (`PackHost.java`)                                                                                                                                                  | `PT-14`          |
| `BUG-14` | Action IDs with escaped quotes or backslashes (`say "hi" \x`) truncate at the first `\"` in `PlayerCustomClickEvent` fallback                                                                        | Regex `action\s*:\s*"([^"]+)"` stopped at escaped quotes and fallback buttons did not escape SNBT                                            | Use quote-aware `encodeSnbtAction`, `actionTag`, and `decodeSnbtAction` across `PixelCanvas`, `DialogApiPlugin`, `DialogEngine`, and `OathboundMenu`                                                                             | `PT-14`          |
| `BUG-15` | `DialogFonts.truncate("ABCDEF", 3, false)` returns `".."` (width `4 > 3`); `wrap("SUPERLONGWORD", 20, false)` overflows line width                                                                   | `truncate` always appended `".."`; `wrap` never split oversized single words                                                                 | Omit `".."` when `maxWidth < measure("..", bold)` and split oversized words character by character while preserving blank lines (`DialogFonts.java`)                                                                             | `PT-11`          |
| `BUG-16` | A Builder disconnects before the 1-tick refund or has a full inventory; the 3D pedestal leaves orphaned displays after world change or `/kill`; Farmer `Verdant Bloom` ages `FIRE` and `FROSTED_ICE` | Missing `isOnline()` and overflow drop, single-entity validity check, unchecked `instanceof Ageable`                                         | Check `isOnline()` and drop overflow (`OathboundListener.java`); verify all four display entities' `isValid()` and world equality (`AltarShowcaseManager.java`); restrict growth to `BLOOM_CROPS` (`ClassGameplayManager.java`)  | `PT-14`          |
