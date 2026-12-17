package dev.kowa.dialogapi.canvas;

import dev.kowa.dialogapi.pack.*;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.nbt.api.BinaryTagHolder;
import net.kyori.adventure.text.*;
import net.kyori.adventure.text.event.*;
import net.kyori.adventure.text.format.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Ultra-fast pixel-exact 2D canvas compiling into a compact Minecraft 1.21.11-26.4 {@code plain_message} {@link Component}. */
public final class PixelCanvas {

    public enum Align { LEFT, CENTER, RIGHT }

    public static final Key CLICK_ACTION_KEY = Key.key(DialogFonts.NAMESPACE, "ui_click");
    private static final ShadowColor DEFAULT_SHADOW = ShadowColor.shadowColor(0xA805060A);
    private static final Style SPACE_STYLE = Style.style().font(DialogFonts.SPACE_KEY).build();
    private static final Style[] PLAIN_Y_STYLES = new Style[SpriteAtlas.MAX_CANVAS_HEIGHT];
    private static final ConcurrentHashMap<String, ClickEvent> CLICK_CACHE = new ConcurrentHashMap<>(128);
    private static final ConcurrentHashMap<Integer, TextColor> COLOR_CACHE = new ConcurrentHashMap<>(256);
    private static final ConcurrentHashMap<Long, Style> COLOR_Y_STYLE_CACHE = new ConcurrentHashMap<>(512);
    static { for (int y = 0; y < SpriteAtlas.MAX_CANVAS_HEIGHT; y++) PLAIN_Y_STYLES[y] = Style.style().font(SpriteAtlas.spriteFontKey(y)).build(); }

    public record SpriteDraw(SpriteAtlas.Sprite sprite, int x, int y, int tintRgb) {}
    public record TextDraw(String text, int x, int y, int colorRgb, boolean micro, boolean bold, boolean shadow) {}
    public record HitRegion(SpriteAtlas.Sprite hitSprite, String actionId, int x, int y, int w, int h, Component tooltip) {
        public boolean contains(int px, int py) { return px >= x && px < x + w && py >= y && py < y + h; }
    }

    private final SpriteAtlas atlas;
    private final int width, height;
    private final List<SpriteDraw> spriteDraws = new ArrayList<>(48);
    private final List<TextDraw> textDraws = new ArrayList<>(48);
    private final List<HitRegion> hitRegions = new ArrayList<>(16);

    public PixelCanvas(SpriteAtlas atlas, int width, int height) {
        if (atlas == null || width <= 0 || width > 992 || height <= 0 || height > SpriteAtlas.MAX_CANVAS_HEIGHT) throw new IllegalArgumentException("Invalid canvas size");
        this.atlas = atlas; this.width = width; this.height = height;
    }

    private void checkY(int y) { if (y < 0 || y >= height) throw new IllegalArgumentException("Y out of canvas bounds [0," + height + "): " + y); }
    private static int alignX(int x, int w, Align a) { return a == Align.LEFT ? x : (a == Align.CENTER ? x - w / 2 : x - w); }
    public int width() { return width; }
    public int height() { return height; }
    public void drawSprite(String id, int x, int y, int tintRgb) { drawSprite(atlas.get(id), x, y, tintRgb); }
    public void drawSprite(SpriteAtlas.Sprite s, int x, int y, int tintRgb) {
        checkY(y);
        if (s == null || !atlas.isBoundAtY(s, y)) throw new IllegalArgumentException("Unbound sprite at y=" + y);
        spriteDraws.add(new SpriteDraw(s, x, y, tintRgb & 0xFFFFFF));
    }

    public void drawBar(int x, int y, int filled, int rgb) { drawBar(x, y, filled, 10, rgb); }
    public void drawBar(int x, int y, int filled, int total, int rgb) {
        checkY(y);
        if (total <= 0) throw new IllegalArgumentException("Bar total must be > 0: " + total);
        int c = Math.clamp((int) Math.round(Math.clamp(filled, 0, total) * 10.0 / total), 0, 10);
        if (c > 0) drawSprite("bar_" + c, x, y, rgb);
    }

    /**
     * Draws a colored tile grid using built-in {@code px_4}/{@code px_6}/{@code px_8} sprites.
     * Negative color entries are transparent sentinels; rows outside the canvas are skipped.
     */
    public void drawTileGrid(int x, int y, int cols, int rows, int tileSize, int[] colors) {
        if (tileSize != 4 && tileSize != 6 && tileSize != 8) throw new IllegalArgumentException("Unsupported tile size: " + tileSize);
        if (cols < 0 || rows < 0) throw new IllegalArgumentException("Tile grid dimensions must be >= 0: " + cols + "x" + rows);
        long need = (long) cols * (long) rows;
        if (colors == null) {
            if (need > 0) throw new IllegalArgumentException("Tile colors array is required for non-empty grid");
            colors = new int[0];
        }
        if (colors.length < need) throw new IllegalArgumentException("Tile colors length " + colors.length + " < " + need);
        SpriteAtlas.Sprite tile = atlas.get("px_" + tileSize);
        for (int r = 0; r < rows; r++) {
            int cy = y + r * tileSize;
            if (cy < 0 || cy >= height) continue;
            for (int c = 0; c < cols; c++) {
                int rgb = colors[r * cols + c];
                if (rgb < 0) continue;
                int cx = x + c * tileSize;
                drawSprite(tile, cx, cy, rgb & 0xFFFFFF);
            }
        }
    }

    /** Plots evenly spaced dots along a line segment, skipping dots whose Y falls outside the canvas. */
    public void drawDashedLine(int x0, int y0, int x1, int y1, int dotSize, int stepPx, int rgb) {
        String tileId = dotSize <= 4 ? "px_4" : (dotSize <= 6 ? "px_6" : "px_8");
        SpriteAtlas.Sprite dot = atlas.get(tileId);
        int step = Math.max(1, stepPx);
        double dx = x1 - x0, dy = y1 - y0;
        double dist = Math.hypot(dx, dy);
        int segments = dist <= 0.0d ? 0 : Math.max(1, (int) Math.round(dist / step));
        int count = segments + 1;
        int color = rgb & 0xFFFFFF;
        for (int i = 0; i < count; i++) {
            double t = segments == 0 ? 0.0d : (double) i / (double) segments;
            int px = (int) Math.round(x0 + dx * t);
            int py = (int) Math.round(y0 + dy * t);
            if (py < 0 || py >= height || !atlas.isBoundAtY(dot, py)) continue;
            drawSprite(dot, px, py, color);
        }
    }

    /** Draws a sprite centered on {@code (centerX, centerY)} when its top row is inside the canvas and bound in the atlas. */
    public void drawMarker(String spriteId, int centerX, int centerY, int tintRgb) {
        SpriteAtlas.Sprite s = atlas.getOrNull(spriteId);
        if (s == null) return;
        int topX = centerX - s.width() / 2;
        int topY = centerY - s.height() / 2;
        if (topY < 0 || topY >= height || !atlas.isBoundAtY(s, topY)) return;
        drawSprite(s, topX, topY, tintRgb & 0xFFFFFF);
    }

    public void drawText(String text, int x, int y, int rgb, boolean bold, boolean shadow, Align align) {
        checkY(y); String norm = DialogFonts.normalizeText(text);
        if (!norm.isEmpty()) textDraws.add(new TextDraw(norm, alignX(x, DialogFonts.measure(norm, bold), align), y, rgb & 0xFFFFFF, false, bold, shadow));
    }

    public void drawMicro(String text, int x, int y, int rgb, boolean shadow, Align align) {
        checkY(y); String norm = DialogFonts.normalizeMicroText(text);
        if (!norm.isEmpty()) textDraws.add(new TextDraw(norm, alignX(x, DialogFonts.measureMicro(norm), align), y, rgb & 0xFFFFFF, true, false, shadow));
    }

    public void addHitbox(SpriteAtlas.Sprite s, int x, int y, String actionId, Component tooltip) {
        checkY(y);
        if (s == null || actionId == null || !atlas.isBoundAtY(s, y)) throw new IllegalArgumentException("Unbound hitbox at y=" + y);
        hitRegions.add(new HitRegion(s, actionId, x, y, s.width(), s.height(), tooltip));
    }

    public Set<String> allowedActions() {
        Set<String> out = new HashSet<>(hitRegions.size() + 2); out.add("close");
        for (HitRegion r : hitRegions) out.add(r.actionId());
        return Set.copyOf(out);
    }

    public String hitTest(int px, int py) {
        for (int i = hitRegions.size() - 1; i >= 0; i--) if (hitRegions.get(i).contains(px, py)) return hitRegions.get(i).actionId();
        return null;
    }

    public static String encodeSnbtAction(String id) {
        return "{action:\"" + id.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r") + "\"}";
    }

    public static BinaryTagHolder actionTag(String id) { return BinaryTagHolder.binaryTagHolder(encodeSnbtAction(id)); }

    public static String decodeSnbtAction(String snbt) {
        if (snbt == null || snbt.length() > 4096) return null;
        for (int i = 0, n = snbt.length(); i < n; i++) {
            char c = snbt.charAt(i);
            if (c == '"' || c == '\'') { while (++i < n && snbt.charAt(i) != c) if (snbt.charAt(i) == '\\') i++; continue; }
            if (i > 0 && c != '{' && c != ',') continue;
            int j = (c == '{' || c == ',') ? i + 1 : i;
            while (j < n && Character.isWhitespace(snbt.charAt(j))) j++;
            char kq = (j < n && (snbt.charAt(j) == '"' || snbt.charAt(j) == '\'')) ? snbt.charAt(j++) : 0;
            if (!snbt.startsWith("action", j)) continue;
            j += 6;
            if (kq != 0 && (j >= n || snbt.charAt(j++) != kq)) continue;
            while (j < n && Character.isWhitespace(snbt.charAt(j))) j++;
            if (j >= n || snbt.charAt(j++) != ':') continue;
            while (j < n && Character.isWhitespace(snbt.charAt(j))) j++;
            if (j >= n || (snbt.charAt(j) != '"' && snbt.charAt(j) != '\'')) continue;
            char q = snbt.charAt(j++); StringBuilder out = new StringBuilder();
            for (; j < n; j++) {
                char ch = snbt.charAt(j);
                if (ch == '\\' && j + 1 < n) { char e = snbt.charAt(++j); out.append(e == 'n' ? '\n' : e == 'r' ? '\r' : e); }
                else if (ch == q) return out.toString(); else out.append(ch);
            }
            return null;
        }
        return null;
    }

    public static ClickEvent clickEventFor(String actionId) {
        if (CLICK_CACHE.size() > 1024) CLICK_CACHE.clear();
        return CLICK_CACHE.computeIfAbsent(actionId, id -> ClickEvent.custom(CLICK_ACTION_KEY, actionTag(id)));
    }

    private static TextColor cachedColor(int rgb) {
        if (rgb == 0xFFFFFF) return null;
        if (COLOR_CACHE.size() > 4096) COLOR_CACHE.clear();
        return COLOR_CACHE.computeIfAbsent(rgb, TextColor::color);
    }

    private static Style cachedColoredYStyle(int yIdx, int rgb, Key font, TextColor color) {
        long key = (((long) yIdx) << 24) | (rgb & 0xFFFFFFL);
        Style cached = COLOR_Y_STYLE_CACHE.get(key);
        if (cached != null) return cached;
        if (COLOR_Y_STYLE_CACHE.size() > 4096) COLOR_Y_STYLE_CACHE.clear();
        Style built = Style.style().font(font).color(color).build();
        COLOR_Y_STYLE_CACHE.put(key, built);
        return built;
    }

    /**
     * Zero-compilation 128-bit structural fingerprint of this canvas for ultra-fast live frame deduplication
     * and compiled-dialog caching (avoids double {@link #compile()} and JSON serialization on the server tick).
     */
    public String fastSignature() {
        long h1 = 0xcbf29ce484222325L;
        long h2 = 0x9e3779b97f4a7c15L;
        h1 = mix1(h1, width); h2 = mix2(h2, height);
        h1 = mix1(h1, spriteDraws.size()); h2 = mix2(h2, textDraws.size());
        h1 = mix1(h1, hitRegions.size());
        for (int i = 0, n = spriteDraws.size(); i < n; i++) {
            SpriteDraw d = spriteDraws.get(i);
            SpriteAtlas.Sprite sp = d.sprite();
            long packed = (((long) sp.codepoint()) << 48) ^ (((long) (d.x() & 0xFFFF)) << 32)
                ^ (d.tintRgb() & 0xFFFFFFL);
            long yWord = ((long) d.y() * 0x9e3779b97f4a7c15L);
            h1 = mix1(h1, packed);
            h1 = mix1(h1, yWord);
            h2 = mix2(h2, packed ^ sp.advance());
            h2 = mix2(h2, yWord ^ 0x517CC1B727220A95L);
        }
        for (int i = 0, n = textDraws.size(); i < n; i++) {
            TextDraw td = textDraws.get(i);
            int flags = (td.micro() ? 1 : 0) | (td.bold() ? 2 : 0) | (td.shadow() ? 4 : 0);
            long packed = (((long) (td.x() & 0xFFFF)) << 40) ^ (((long) (td.y() & 0xFFFF)) << 24) ^ (td.colorRgb() & 0xFFFFFFL);
            h1 = mix1(h1, packed ^ flags);
            h2 = mix2(h2, packed);
            String txt = td.text();
            for (int j = 0, len = txt.length(); j < len; j++) {
                char ch = txt.charAt(j);
                h1 = mix1(h1, ch);
                h2 = mix2(h2, ch + j * 31L);
            }
            h1 = mix1(h1, 0xFFFFL);
        }
        for (int i = 0, n = hitRegions.size(); i < n; i++) {
            HitRegion r = hitRegions.get(i);
            long packed = (((long) r.hitSprite().codepoint()) << 48) ^ (((long) (r.x() & 0xFFFF)) << 32)
                ^ (((long) (r.y() & 0xFFFF)) << 16) ^ (r.w() ^ (r.h() << 8));
            h1 = mix1(h1, packed);
            h2 = mix2(h2, packed);
            String act = r.actionId();
            for (int j = 0, len = act.length(); j < len; j++) {
                char ch = act.charAt(j);
                h1 = mix1(h1, ch);
                h2 = mix2(h2, ch * 17L);
            }
            if (r.tooltip() != null) {
                int th = r.tooltip().hashCode();
                h1 = mix1(h1, th);
                h2 = mix2(h2, th ^ 0x517CC1B727220A95L);
            }
        }
        return Long.toHexString(h1) + ':' + Long.toHexString(h2);
    }

    private static long mix1(long h, long v) { return (h ^ v) * 0x100000001b3L; }
    private static long mix2(long h, long v) {
        long z = h ^ (v + 0x9e3779b97f4a7c15L + (h << 6) + (h >>> 2));
        return (z ^ (z >>> 30)) * 0xbf58476d1ce4e5b9L;
    }

    public Component compile() {
        int lastLine = Math.max(0, (height - 1) / DialogFonts.LINE_HEIGHT);
        Line[] lines = new Line[lastLine + 1];
        Line line0 = lines[0] = new Line();

        for (SpriteDraw d : spriteDraws) line0.emit(d.sprite().glyph(), d.sprite().advance(), d.x(), SpriteAtlas.spriteFontKey(d.y()), d.y(), cachedColor(d.tintRgb()), null, null, null, false);
        for (HitRegion r : hitRegions) line0.emit(r.hitSprite().glyph(), r.hitSprite().advance(), r.x(), SpriteAtlas.spriteFontKey(r.y()), -1,
            null, clickEventFor(r.actionId()), r.tooltip() != null ? HoverEvent.showText(r.tooltip()) : null, null, false);

        StringBuilder enc = new StringBuilder(64);
        for (TextDraw td : textDraws) {
            int y = td.y(), idx = y / DialogFonts.LINE_HEIGHT, shift = y % DialogFonts.LINE_HEIGHT, sp = td.micro() ? DialogFonts.MICRO_SPACE : 4, curX = td.x();
            Line line = lines[idx]; if (line == null) lines[idx] = line = new Line();
            Key font = td.micro() ? DialogFonts.microKey(shift) : DialogFonts.textKey(shift);
            ShadowColor sh = td.shadow() ? DEFAULT_SHADOW : null; TextColor col = cachedColor(td.colorRgb()); String s = td.text();
            if (!td.bold()) {
                enc.setLength(0); int adv = 0;
                for (int j = 0, len = s.length(); j < len; j++) {
                    char ch = s.charAt(j);
                    if (ch == ' ') { enc.append(DialogFonts.space(sp)); adv += sp; }
                    else { enc.append(ch); adv += td.micro() ? DialogFonts.microCharAdvance(ch) : DialogFonts.charWidth(ch, false); }
                }
                line.emit(enc.toString(), adv, curX, font, -1, col, null, null, sh, false);
            } else for (int st = 0, len = s.length(); st < len; ) {
                if (s.charAt(st) == ' ') { curX += sp; st++; continue; }
                int end = st; while (end < len && s.charAt(end) != ' ') end++;
                String w = s.substring(st, end); int adv = DialogFonts.measure(w, true);
                line.emit(w, adv, curX, font, -1, col, null, null, sh, true); curX += adv; st = end;
            }
        }

        if (lines[lastLine] == null) lines[lastLine] = new Line(); lines[lastLine].used = true;
        TextComponent.Builder root = Component.text().color(NamedTextColor.WHITE).shadowColor(ShadowColor.none())
            .decoration(TextDecoration.ITALIC, false).decoration(TextDecoration.BOLD, false);
        for (int i = 0; i <= lastLine; i++) { if (i > 0) root.append(Component.newline()); if (lines[i] != null && lines[i].used) root.append(lines[i].finish(width)); }
        return root.build();
    }

    private static final class Line {
        private final TextComponent.Builder out = Component.text();
        private final StringBuilder run = new StringBuilder(32);
        private Key font; private int plainY = -1; private TextColor color;
        private ClickEvent click; private HoverEvent<Component> hover; private ShadowColor shadow;
        private boolean bold, used; private int cursor;

        void emit(String chars, int adv, int x, Key f, int yIdx, TextColor c, ClickEvent ck, HoverEvent<Component> hv, ShadowColor sh, boolean b) {
            used = true;
            if (!run.isEmpty() && b == bold && f == font && Objects.equals(c, color) && ck == click && Objects.equals(hv, hover) && sh == shadow) {
                int dx = x - cursor;
                if (dx == 0) { run.append(chars); cursor += adv; return; }
                if (!bold && click == null && hover == null) { run.append(DialogFonts.space(dx)).append(chars); cursor = x + adv; return; }
            }
            moveTo(x); flush();
            font = f; plainY = yIdx; color = c; click = ck; hover = hv; shadow = sh; bold = b;
            run.append(chars); cursor += adv;
        }

        void moveTo(int targetX) {
            int dx = targetX - cursor; if (dx == 0) return;
            if (!run.isEmpty() && !bold && click == null && hover == null) { run.append(DialogFonts.space(dx)); cursor = targetX; return; }
            flush(); out.append(Component.text(DialogFonts.space(dx), SPACE_STYLE)); cursor = targetX;
        }

        private void flush() {
            if (run.isEmpty()) return;
            Style style;
            if (plainY >= 0 && shadow == null && !bold && click == null && hover == null) {
                style = color == null ? PLAIN_Y_STYLES[plainY] : cachedColoredYStyle(plainY, color.value(), font, color);
            } else {
                Style.Builder sb = Style.style().font(font);
                if (color != null) sb.color(color); if (shadow != null) sb.shadowColor(shadow); if (bold) sb.decoration(TextDecoration.BOLD, true);
                if (click != null) sb.clickEvent(click); if (hover != null) sb.hoverEvent(hover);
                style = sb.build();
            }
            out.append(Component.text(run.toString(), style));
            run.setLength(0); font = null; plainY = -1; color = null; click = null; hover = null; shadow = null; bold = false;
        }

        Component finish(int w) { moveTo(w); flush(); return out.build(); }
    }
}
