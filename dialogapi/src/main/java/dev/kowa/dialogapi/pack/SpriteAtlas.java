package dev.kowa.dialogapi.pack;

import net.kyori.adventure.key.Key;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;
import java.util.zip.CRC32;

/** High-performance Minecraft 1.21.11-26.4 sprite atlas: packed 8/16/24px icon sheets, single-glyph standalones, and sparse y<N>.json fonts. */
public final class SpriteAtlas {

    public static final int MAX_CANVAS_HEIGHT = 360;
    public static final int MAX_GLYPH_CELL = 256;
    private static final int COLS = 16;
    private static final Key[] Y_KEYS = new Key[MAX_CANVAS_HEIGHT];
    private static final PackIO.CachedPng[] BAR_CACHE = new PackIO.CachedPng[10];
    private static final ConcurrentHashMap<Long, PackIO.CachedPng> HITBOX_CACHE = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, byte[]> SHEET_PNG_CACHE = new ConcurrentHashMap<>();

    static {
        for (int y = 0; y < MAX_CANVAS_HEIGHT; y++) Y_KEYS[y] = Key.key(DialogFonts.NAMESPACE, "y" + y);
        for (int lvl = 1; lvl <= 10; lvl++) {
            BufferedImage img = new BufferedImage(lvl * 8 - 1, 8, BufferedImage.TYPE_INT_ARGB);
            for (int i = 0; i < lvl; i++) for (int y = 2; y <= 5; y++) for (int x = i * 8; x <= i * 8 + 6; x++) img.setRGB(x, y, 0xFFFFFFFF);
            BAR_CACHE[lvl - 1] = new PackIO.CachedPng(img, PackIO.encodePng(img), img.getWidth() + 1);
        }
    }

    public record Sprite(String id, char codepoint, String glyph, int width, int height, int cellHeight,
                         int advance, boolean standalone, String textureId, BufferedImage image, byte[] png) {
        public int sliceCols() {
            if (!standalone) return 1;
            int maxW = image != null ? Math.max(width, image.getWidth()) : width;
            return Math.max(1, (maxW + MAX_GLYPH_CELL - 1) / MAX_GLYPH_CELL);
        }
    }
    public record NineSlice(String id, int borderL, int borderT, int borderR, int borderB,
                            Sprite tl, Sprite t, Sprite tr, Sprite l, Sprite c, Sprite r, Sprite bl, Sprite b, Sprite br) {}
    private record Bucket(int cellSize, String sheetName, List<Sprite> sprites) {}

    private final Map<Integer, Bucket> buckets = Map.of(
        8, new Bucket(8, "sprites_8", new ArrayList<>()),
        16, new Bucket(16, "sprites_16", new ArrayList<>()),
        24, new Bucket(24, "sprites_24", new ArrayList<>()));
    private final List<Sprite> standalones = new ArrayList<>();
    private final Map<PngKey, String> standaloneTexturesByPng = new HashMap<>();
    private final Map<String, byte[]> customTexturePngs = new LinkedHashMap<>();
    private final Map<String, Sprite> byId = new LinkedHashMap<>();

    private static final class PngKey {
        private final byte[] bytes;
        private final int hash;

        PngKey(byte[] bytes) {
            this.bytes = bytes;
            this.hash = Arrays.hashCode(bytes);
        }

        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object o) {
            return this == o || (o instanceof PngKey other && hash == other.hash && Arrays.equals(bytes, other.bytes));
        }
    }

    private String canonicalTextureId(String id, byte[] png) {
        String defaultTex = DialogFonts.NAMESPACE + ":gui/" + id + ".png";
        if (png == null || png.length == 0) return defaultTex;
        String existing = standaloneTexturesByPng.putIfAbsent(new PngKey(png), defaultTex);
        return existing != null ? existing : defaultTex;
    }
    private final Map<String, NineSlice> nineSlices = new LinkedHashMap<>();
    private final Map<Integer, Set<Sprite>> standaloneByY = new TreeMap<>();
    private final Set<Integer> iconYs = new LinkedHashSet<>();
    private int nextCodepoint = 0xE100;

    private static final int MAX_ASSET_BYTES = 8 * 1024 * 1024;

    private static int requireValidY(int y) { if (y < 0 || y >= MAX_CANVAS_HEIGHT) throw new IllegalArgumentException("Y out of range: " + y); return y; }

    private static void validateSpriteId(String id) {
        if (id == null || id.isBlank() || id.length() > 128 || id.contains("..")) throw new IllegalArgumentException("Invalid sprite id: " + id);
        for (int i = 0; i < id.length(); i++) {
            char c = id.charAt(i);
            if (!((c >= 'a' && c <= 'z') || (c >= '0' && c <= '9') || c == '_' || c == '-' || c == '.')) {
                throw new IllegalArgumentException("Invalid sprite id: " + id);
            }
        }
    }

    private char allocCodepoint(String id) { return allocCodepoints(id, 1); }

    private char allocCodepoints(String id, int count) {
        validateSpriteId(id);
        if (byId.containsKey(id)) throw new IllegalArgumentException("Duplicate sprite id: " + id);
        if (nextCodepoint + count - 1 > 0xF8FF) throw new IllegalStateException("PUA codepoint range exhausted (max U+F8FF)");
        char base = (char) nextCodepoint;
        nextCodepoint += count;
        return base;
    }

    public Sprite registerIcon(String id, BufferedImage img) {
        if (img == null || img.getWidth() < 1 || img.getWidth() > 24 || img.getHeight() < 1 || img.getHeight() > 24) throw new IllegalArgumentException("Icon must be 1..24: " + id);
        int w = img.getWidth(), h = img.getHeight(), cell = (w <= 8 && h <= 8) ? 8 : ((w <= 16 && h <= 16) ? 16 : 24);
        BufferedImage padded = (w == cell && h == cell) ? img : pad(img, cell, cell);
        char cp = allocCodepoint(id);
        Sprite s = new Sprite(id, cp, String.valueOf(cp), w, h, cell, computeAdvance(padded), false, null, padded, null);
        buckets.get(cell).sprites().add(s); byId.put(id, s); return s;
    }

    public void registerIconSheet(BufferedImage sheet, int cw, int ch, String... ids) {
        if (sheet == null || cw < 1 || cw > 24 || ch < 1 || ch > 24) throw new IllegalArgumentException("Icon sheet cell must be in [1,24]");
        int cols = Math.max(1, sheet.getWidth() / cw);
        for (int i = 0; i < ids.length; i++) {
            int cx = (i % cols) * cw, cy = (i / cols) * ch;
            if (cx + cw <= sheet.getWidth() && cy + ch <= sheet.getHeight()) registerIcon(ids[i], sheet.getSubimage(cx, cy, cw, ch));
        }
    }

    /** Slices a horizontal/vertical strip left-to-right then top-to-bottom into {@code <idPrefix>_0}, {@code <idPrefix>_1}, ... */
    public List<String> registerAnimatedStrip(String idPrefix, BufferedImage strip, int frameW, int frameH) {
        if (strip == null) throw new IllegalArgumentException("Animated strip image must not be null");
        if (frameW < 1 || frameH < 1) throw new IllegalArgumentException("Invalid frame size: " + frameW + "x" + frameH);
        if (strip.getWidth() < frameW || strip.getHeight() < frameH) {
            throw new IllegalArgumentException("Animated strip " + strip.getWidth() + "x" + strip.getHeight()
                + " is smaller than frame " + frameW + "x" + frameH);
        }
        if (idPrefix == null || idPrefix.isBlank()) throw new IllegalArgumentException("Invalid animated strip id prefix: " + idPrefix);
        int cols = strip.getWidth() / frameW, rows = strip.getHeight() / frameH;
        List<String> ids = new ArrayList<>(cols * rows);
        boolean icon = frameW <= 24 && frameH <= 24;
        int idx = 0;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                String id = idPrefix + "_" + idx++;
                BufferedImage frame = strip.getSubimage(c * frameW, r * frameH, frameW, frameH);
                if (icon) registerIcon(id, frame); else registerStandalone(id, frame, null);
                ids.add(id);
            }
        }
        return Collections.unmodifiableList(ids);
    }

    public Sprite registerStandalone(String id, PackIO.CachedPng c, int... ys) { return registerStandalone(id, c.image(), c.rawPng(), c.advance(), ys); }
    public Sprite registerStandalone(String id, BufferedImage img, byte[] rawPng, int... ys) { return registerStandalone(id, img, rawPng, -1, ys); }

    private Sprite registerStandalone(String id, BufferedImage img, byte[] rawPng, int knownAdv, int... ys) {
        if (img == null || img.getWidth() < 1 || img.getHeight() < 1) throw new IllegalArgumentException("Invalid standalone image: " + id);
        for (int y : ys) requireValidY(y);
        int w = img.getWidth(), h = img.getHeight(), cellH = Math.max(8, h);
        int cols = Math.max(1, (w + MAX_GLYPH_CELL - 1) / MAX_GLYPH_CELL);
        int cellW = (w + cols - 1) / cols, outW = cols * cellW;
        BufferedImage out = (outW == w && cellH == h) ? img : pad(img, outW, cellH);
        byte[] png = (outW == w && cellH == h && rawPng != null) ? rawPng : PackIO.encodePng(out);
        int adv = (cellH == h && knownAdv > 0) ? knownAdv : computeAdvance(out);
        char cp = allocCodepoints(id, cols);
        String glyph;
        if (cols == 1) {
            glyph = String.valueOf(cp);
        } else {
            StringBuilder g = new StringBuilder(cols * 3);
            int pos = 0;
            for (int c = 0; c < cols; c++) {
                int sliceAdv = computeAdvance(out.getSubimage(c * cellW, 0, cellW, cellH));
                g.append((char) (cp + c));
                pos += sliceAdv;
                if (c < cols - 1) {
                    int target = (c + 1) * cellW;
                    if (target != pos) g.append(DialogFonts.space(target - pos));
                    pos = target;
                }
            }
            if (pos != adv) g.append(DialogFonts.space(adv - pos));
            glyph = g.toString();
        }
        Sprite s = new Sprite(id, cp, glyph, w, h, cellH, adv, true, canonicalTextureId(id, png), out, png);
        standalones.add(s); byId.put(id, s);
        for (int y : ys) bindStandaloneToY(s, y);
        return s;
    }

    public Sprite registerStandaloneScaled(String id, PackIO.CachedPng c, int displayHeight, int... ys) {
        if (c == null) throw new IllegalArgumentException("Cached sprite must not be null: " + id);
        return registerStandaloneScaled(id, c.image(), c.rawPng(), displayHeight, ys);
    }

    public Sprite registerStandaloneScaled(String id, BufferedImage img, byte[] rawPng, double scale, int... ys) {
        if (!Double.isFinite(scale) || scale <= 0.0d) throw new IllegalArgumentException("Invalid sprite scale: " + scale);
        if (img == null) throw new IllegalArgumentException("Invalid standalone image: " + id);
        int displayHeight = Math.max(1, (int) Math.round(img.getHeight() * scale));
        return registerStandaloneScaled(id, img, rawPng, displayHeight, ys);
    }

    public Sprite registerStandaloneScaled(String id, BufferedImage img, byte[] rawPng, int displayHeight, int... ys) {
        if (img == null || img.getWidth() < 1 || img.getHeight() < 1) throw new IllegalArgumentException("Invalid standalone image: " + id);
        if (displayHeight < 1 || displayHeight > MAX_CANVAS_HEIGHT) throw new IllegalArgumentException("Invalid display height: " + displayHeight);
        for (int y : ys) requireValidY(y);
        BufferedImage src = img;
        byte[] sourcePng = rawPng;
        if (img.getHeight() > MAX_GLYPH_CELL) {
            int newH = MAX_GLYPH_CELL;
            int newW = Math.max(1, (int) Math.round(img.getWidth() * ((double) MAX_GLYPH_CELL / (double) img.getHeight())));
            src = downsample(img, newW, newH);
            sourcePng = null;
        }
        int cellH = Math.max(8, displayHeight);
        double scale = (double) cellH / (double) src.getHeight();
        int displayW = Math.max(1, (int) Math.round(src.getWidth() * scale));
        if (displayW > 992) throw new IllegalArgumentException("Scaled sprite display width exceeds 992: " + displayW);
        int cols = 1;
        BufferedImage out = src;
        byte[] png;
        int cellW;
        if (src.getWidth() > MAX_GLYPH_CELL || displayW > MAX_GLYPH_CELL) {
            cols = Math.max(1, Math.max((src.getWidth() + MAX_GLYPH_CELL - 1) / MAX_GLYPH_CELL,
                (displayW + MAX_GLYPH_CELL - 1) / MAX_GLYPH_CELL));
            cellW = (src.getWidth() + cols - 1) / cols;
            int outW = cols * cellW;
            out = (outW == src.getWidth()) ? src : pad(src, outW, src.getHeight());
            png = (out == src && sourcePng != null) ? sourcePng : PackIO.encodePng(out);
        } else {
            png = (out == img && sourcePng != null) ? sourcePng : PackIO.encodePng(out);
            cellW = out.getWidth();
        }
        int adv = computeScaledAdvance(out, cellH);
        char cp = allocCodepoints(id, cols);
        String glyph;
        if (cols == 1) {
            glyph = String.valueOf(cp);
        } else {
            StringBuilder g = new StringBuilder(cols * 3);
            int pos = 0;
            for (int c = 0; c < cols; c++) {
                int sliceAdv = computeScaledAdvance(out.getSubimage(c * cellW, 0, cellW, out.getHeight()), cellH);
                g.append((char) (cp + c));
                pos += sliceAdv;
                if (c < cols - 1) {
                    int target = (int) Math.round((c + 1) * (double) cellW * scale);
                    if (target != pos) g.append(DialogFonts.space(target - pos));
                    pos = target;
                }
            }
            if (pos != adv) g.append(DialogFonts.space(adv - pos));
            glyph = g.toString();
        }
        Sprite s = new Sprite(id, cp, glyph, displayW, displayHeight, cellH, adv, true,
            canonicalTextureId(id, png), out, png);
        standalones.add(s);
        byId.put(id, s);
        for (int y : ys) bindStandaloneToY(s, y);
        return s;
    }

    public NineSlice registerNineSlice(String id, BufferedImage src, int borderL, int borderT, int borderR, int borderB) {
        validateSpriteId(id);
        if (nineSlices.containsKey(id)) throw new IllegalArgumentException("Duplicate nine-slice id: " + id);
        if (src == null || src.getWidth() < 1 || src.getHeight() < 1) throw new IllegalArgumentException("Invalid nine-slice image: " + id);
        if (borderL < 0 || borderT < 0 || borderR < 0 || borderB < 0) throw new IllegalArgumentException("nine-slice borders must be >= 0: " + id);
        int sw = src.getWidth(), sh = src.getHeight();
        if ((long) borderL + borderR > sw || (long) borderT + borderB > sh) throw new IllegalArgumentException("nine-slice borders exceed image: " + id);
        int midW = sw - borderL - borderR, midH = sh - borderT - borderB;
        Sprite tl = registerNineSlicePiece(id, "tl", piece(src, 0, 0, borderL, borderT));
        Sprite t = registerNineSlicePiece(id, "t", piece(src, borderL, 0, midW, borderT));
        Sprite tr = registerNineSlicePiece(id, "tr", piece(src, borderL + midW, 0, borderR, borderT));
        Sprite l = registerNineSlicePiece(id, "l", piece(src, 0, borderT, borderL, midH));
        Sprite c = registerNineSlicePiece(id, "c", piece(src, borderL, borderT, midW, midH));
        Sprite r = registerNineSlicePiece(id, "r", piece(src, borderL + midW, borderT, borderR, midH));
        Sprite bl = registerNineSlicePiece(id, "bl", piece(src, 0, borderT + midH, borderL, borderB));
        Sprite b = registerNineSlicePiece(id, "b", piece(src, borderL, borderT + midH, midW, borderB));
        Sprite br = registerNineSlicePiece(id, "br", piece(src, borderL + midW, borderT + midH, borderR, borderB));
        NineSlice ns = new NineSlice(id, borderL, borderT, borderR, borderB, tl, t, tr, l, c, r, bl, b, br);
        nineSlices.put(id, ns);
        return ns;
    }

    private static BufferedImage piece(BufferedImage src, int x, int y, int w, int h) {
        return (w <= 0 || h <= 0) ? null : src.getSubimage(x, y, w, h);
    }

    private Sprite registerNineSlicePiece(String id, String suffix, BufferedImage sub) {
        if (sub == null) return null;
        String pieceId = id + "__" + suffix;
        if (byId.containsKey(pieceId)) throw new IllegalArgumentException("Duplicate sprite id: " + pieceId);
        if (sub.getWidth() <= 24 && sub.getHeight() <= 24) return registerIcon(pieceId, sub);
        return registerStandalone(pieceId, sub, null);
    }

    public NineSlice getNineSlice(String id) {
        NineSlice ns = nineSlices.get(id);
        if (ns == null) throw new IllegalArgumentException("Unknown nine-slice: " + id);
        return ns;
    }

    public NineSlice getNineSliceOrNull(String id) { return nineSlices.get(id); }

    public void registerSmoothBarIcons() {
        for (int s : new int[]{1, 2, 4, 6, 8}) {
            String id = "px_" + s;
            if (!byId.containsKey(id)) registerIcon(id, PackIO.solidRect(s, s, 0xFFFFFFFF));
        }
        int[] widths = {1, 2, 4, 8, 16};
        int[] heights = {1, 2, 4, 6, 8};
        for (int h : heights) {
            for (int w : widths) {
                if (w == h) continue;
                String id = "px_" + w + "x" + h;
                if (!byId.containsKey(id)) registerIcon(id, PackIO.solidRect(w, h, 0xFFFFFFFF));
            }
        }
    }

    public Sprite registerHitbox(String id, int w, int h, int... ys) {
        if (w < 1 || w > 992 || h < 1 || h > MAX_CANVAS_HEIGHT) throw new IllegalArgumentException("Hitbox size out of bounds [1..992]x[1.." + MAX_CANVAS_HEIGHT + "]: " + w + "x" + h);
        for (int y : ys) requireValidY(y);
        int effH = Math.max(8, h);
        Sprite ex = byId.get(id);
        if (ex != null) {
            if (ex.width() != w || (ex.standalone() ? ex.cellHeight() : ex.height()) != effH) {
                throw new IllegalArgumentException("Conflicting hitbox id: " + id);
            }
            for (int y : ys) {
                if (ex.standalone()) bindStandaloneToY(ex, y); else iconYs.add(y);
            }
            return ex;
        }
        if (w <= 24 && effH <= 24) {
            Sprite s = registerIcon(id, PackIO.solidRect(w, effH, 0x01FFFFFF));
            for (int y : ys) iconYs.add(y);
            return s;
        }
        if (HITBOX_CACHE.size() > 256) HITBOX_CACHE.clear();
        PackIO.CachedPng c = HITBOX_CACHE.computeIfAbsent((((long) w) << 32) | (h & 0xFFFFFFFFL), k -> {
            BufferedImage img = PackIO.solidRect(w, effH, 0x01FFFFFF);
            return new PackIO.CachedPng(img, PackIO.encodePng(img), w + 1);
        });
        if (w <= MAX_GLYPH_CELL) {
            int g = gcd(w, effH);
            if (g > 1) {
                int rw = w / g, rh = effH / g;
                String reducedTex = DialogFonts.NAMESPACE + ":gui/hit_r_" + rw + "x" + rh + ".png";
                customTexturePngs.computeIfAbsent(reducedTex, k -> {
                    PackIO.CachedPng rc = HITBOX_CACHE.computeIfAbsent((((long) rw) << 32) | (rh & 0xFFFFFFFFL) | (1L << 62), kk -> {
                        BufferedImage rimg = PackIO.solidRect(rw, rh, 0x01FFFFFF);
                        return new PackIO.CachedPng(rimg, PackIO.encodePng(rimg), rw + 1);
                    });
                    return rc.rawPng();
                });
                char cp = allocCodepoint(id);
                Sprite s = new Sprite(id, cp, String.valueOf(cp), w, h, effH, c.advance(), true, reducedTex, c.image(), c.rawPng());
                standalones.add(s);
                byId.put(id, s);
                for (int y : ys) bindStandaloneToY(s, y);
                return s;
            }
        }
        return registerStandalone(id, c, ys);
    }

    private static int gcd(int a, int b) {
        int x = Math.abs(a), y = Math.abs(b);
        while (y != 0) { int t = x % y; x = y; y = t; }
        return Math.max(1, x);
    }

    public void registerBars(int... ys) {
        for (int y : ys) requireValidY(y);
        for (int lvl = 1; lvl <= 10; lvl++) {
            String id = "bar_" + lvl; Sprite ex = byId.get(id);
            if (ex != null) for (int y : ys) bindStandaloneToY(ex, y); else registerStandalone(id, BAR_CACHE[lvl - 1], ys);
        }
    }

    public void bindStandaloneToY(Sprite s, int y) { standaloneByY.computeIfAbsent(requireValidY(y), k -> new LinkedHashSet<>()).add(s); }
    public void registerIconYs(int... ys) { for (int y : ys) iconYs.add(requireValidY(y)); }
    public void registerIconYRange(int minY, int maxY) {
        requireValidY(minY); requireValidY(maxY);
        if (minY > maxY) throw new IllegalArgumentException("Invalid Y range: " + minY + ".." + maxY);
        for (int y = minY; y <= maxY; y++) iconYs.add(y);
    }
    public void bindSpriteY(String id, int y) { requireValidY(y); Sprite s = byId.get(id); if (s != null) { if (s.standalone()) bindStandaloneToY(s, y); else iconYs.add(y); } }
    public boolean isBoundAtY(Sprite s, int y) { return s != null && y >= 0 && y < MAX_CANVAS_HEIGHT && (!s.standalone() ? iconYs.contains(y) : standaloneByY.getOrDefault(y, Set.of()).contains(s)); }

    public void loadDirectoryAssets(Path dir) {
        if (dir == null || !Files.isDirectory(dir)) return;
        Path root = dir.toAbsolutePath().normalize();
        try (Stream<Path> walk = Files.walk(root)) {
            walk.filter(p -> !Files.isSymbolicLink(p) && Files.isRegularFile(p, LinkOption.NOFOLLOW_LINKS))
                .filter(p -> p.toAbsolutePath().normalize().startsWith(root))
                .filter(p -> p.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".png")).sorted().forEach(p -> {
                try {
                    if (Files.size(p) > MAX_ASSET_BYTES) return;
                    String rel = root.relativize(p).toString().replace('\\', '/'), id = rel.substring(0, rel.length() - 4).replace('/', '_').toLowerCase(Locale.ROOT);
                    if (byId.containsKey(id)) return;
                    byte[] raw = Files.readAllBytes(p); BufferedImage img = PackIO.readPng(new ByteArrayInputStream(raw));
                    if (img.getWidth() <= 24 && img.getHeight() <= 24) registerIcon(id, img);
                    else if (img.getWidth() <= 992 && img.getHeight() <= MAX_CANVAS_HEIGHT) registerStandalone(id, img, raw);
                } catch (IOException | IllegalArgumentException ignored) {}
            });
        } catch (IOException ignored) {}
    }

    public Sprite get(String id) { Sprite s = byId.get(id); if (s == null) throw new IllegalArgumentException("Unknown sprite: " + id); return s; }
    public Sprite getOrNull(String id) { return byId.get(id); }
    public Map<String, Sprite> allSprites() { return Collections.unmodifiableMap(byId); }
    public static Key spriteFontKey(int y) { return Y_KEYS[requireValidY(y)]; }

    private record PackedSheet(String textureId, int cellHeight, int rows) {}
    private record PackedSlot(PackedSheet sheet, int row) {}

    private static boolean isAutoPackable(Sprite s) {
        if (s == null || !s.standalone() || s.sliceCols() != 1) return false;
        if (s.cellHeight() < 1 || s.cellHeight() > MAX_GLYPH_CELL) return false;
        BufferedImage img = s.image();
        if (img == null || img.getWidth() > MAX_GLYPH_CELL || img.getHeight() != s.cellHeight()) return false;
        String id = s.id();
        return id.startsWith("wb_") || id.startsWith("wt_") || id.startsWith("hit_") || id.startsWith("bar_");
    }

    public void writeToPack(PackIO pack) {
        List<Bucket> active = new ArrayList<>(3); List<String> charsJson = new ArrayList<>(3);
        CRC32 crc = new CRC32();
        for (int sz : new int[]{8, 16, 24}) {
            Bucket b = buckets.get(sz); if (b.sprites().isEmpty()) continue; active.add(b);
            int total = b.sprites().size(), rows = (total + COLS - 1) / COLS;
            if (SHEET_PNG_CACHE.size() > 64) SHEET_PNG_CACHE.clear();
            StringBuilder key = new StringBuilder(b.sheetName());
            for (Sprite s : b.sprites()) {
                int[] px = s.image().getRGB(0, 0, sz, sz, null, 0, sz);
                crc.reset(); long fnv = 0xcbf29ce484222325L ^ (((long) s.width() << 32) | s.height());
                for (int p : px) { crc.update(p); crc.update(p >>> 8); crc.update(p >>> 16); crc.update(p >>> 24); fnv = (fnv ^ p) * 0x100000001b3L; }
                key.append('|').append(s.id()).append(':').append(s.width()).append('x').append(s.height())
                    .append(':').append(Long.toHexString(crc.getValue())).append(':').append(Long.toHexString(fnv));
            }
            byte[] sheetPng = SHEET_PNG_CACHE.computeIfAbsent(key.toString(), k -> {
                BufferedImage sheet = new BufferedImage(COLS * sz, rows * sz, BufferedImage.TYPE_INT_ARGB);
                for (int i = 0; i < total; i++) PackIO.blit(sheet, b.sprites().get(i).image(), (i % COLS) * sz, (i / COLS) * sz);
                return PackIO.encodePng(sheet);
            });
            pack.put("assets/" + DialogFonts.NAMESPACE + "/textures/font/" + b.sheetName() + ".png", sheetPng);
            StringBuilder cj = new StringBuilder(rows * COLS * 6 + 16).append('[');
            for (int r = 0; r < rows; r++) {
                if (r > 0) cj.append(','); cj.append('"');
                for (int c = 0; c < COLS; c++) PackIO.appendUnicodeEscape(cj, r * COLS + c < total ? b.sprites().get(r * COLS + c).codepoint() : 0);
                cj.append('"');
            }
            charsJson.add(cj.append(']').toString());
        }

        // Pack same-height generated widget boxes, hitboxes, and bars into compact vertical height sheets
        // (<= 16 rows and <= 1024px tall) to slash standalone PNG file count and GPU texture uploads.
        Map<Integer, List<Sprite>> packableByHeight = new TreeMap<>();
        for (Sprite s : standalones) {
            if (isAutoPackable(s)) {
                packableByHeight.computeIfAbsent(s.cellHeight(), k -> new ArrayList<>()).add(s);
            }
        }
        Map<Sprite, PackedSlot> packedSlots = new IdentityHashMap<>();
        for (Map.Entry<Integer, List<Sprite>> entry : packableByHeight.entrySet()) {
            int h = entry.getKey();
            List<Sprite> list = entry.getValue();
            if (list.size() < 2) continue;
            int maxRows = Math.max(2, Math.min(16, 1024 / h));
            int chunkIdx = 0;
            for (int start = 0; start < list.size(); start += maxRows) {
                int end = Math.min(list.size(), start + maxRows);
                int count = end - start;
                if (count < 2) break;
                int maxW = 1;
                StringBuilder sKey = new StringBuilder(count * 24 + 24).append("vh|").append(h).append('|').append(count);
                for (int i = start; i < end; i++) {
                    Sprite sp = list.get(i);
                    maxW = Math.max(maxW, sp.image().getWidth());
                }
                sKey.append('|').append(maxW);
                for (int i = start; i < end; i++) {
                    Sprite sp = list.get(i);
                    byte[] spPng = sp.png();
                    crc.reset();
                    if (spPng != null) {
                        crc.update(spPng);
                        sKey.append('|').append(sp.image().getWidth()).append(':').append(spPng.length)
                            .append(':').append(Long.toHexString(crc.getValue()));
                    } else {
                        int sw = sp.image().getWidth();
                        int[] px = sp.image().getRGB(0, 0, sw, h, null, 0, sw);
                        for (int p : px) { crc.update(p); crc.update(p >>> 8); crc.update(p >>> 16); crc.update(p >>> 24); }
                        sKey.append('|').append(sw).append(":r:").append(Long.toHexString(crc.getValue()));
                    }
                }
                String sheetName = "sheet_h" + h + "_" + chunkIdx++;
                String sheetTex = DialogFonts.NAMESPACE + ":gui/" + sheetName + ".png";
                PackedSheet sheet = new PackedSheet(sheetTex, h, count);
                for (int r = 0; r < count; r++) {
                    packedSlots.put(list.get(start + r), new PackedSlot(sheet, r));
                }
                final int finalMaxW = maxW, finalStart = start;
                if (SHEET_PNG_CACHE.size() > 128) SHEET_PNG_CACHE.clear();
                byte[] sheetPng = SHEET_PNG_CACHE.computeIfAbsent(sKey.toString(), k -> {
                    BufferedImage sheetImg = new BufferedImage(finalMaxW, count * h, BufferedImage.TYPE_INT_ARGB);
                    for (int r = 0; r < count; r++) {
                        PackIO.blit(sheetImg, list.get(finalStart + r).image(), 0, r * h);
                    }
                    return PackIO.encodePng(sheetImg);
                });
                pack.put("assets/" + DialogFonts.NAMESPACE + "/textures/gui/" + sheetName + ".png", sheetPng);
            }
        }

        Set<String> writtenTextures = new HashSet<>(standalones.size());
        String guiPrefix = DialogFonts.NAMESPACE + ":gui/";
        for (Sprite s : standalones) {
            if (packedSlots.containsKey(s)) continue;
            String texId = s.textureId();
            if (texId == null || !writtenTextures.add(texId)) continue;
            String fileName = texId.startsWith(guiPrefix) ? texId.substring(guiPrefix.length()) : (s.id() + ".png");
            byte[] custom = customTexturePngs.get(texId);
            pack.put("assets/" + DialogFonts.NAMESPACE + "/textures/gui/" + fileName, custom != null ? custom : s.png());
        }

        Set<Integer> allYs = new LinkedHashSet<>(iconYs); allYs.addAll(standaloneByY.keySet());
        for (int y : allYs) {
            int ascent = 7 - y; StringBuilder sb = new StringBuilder(512).append("{\"providers\":[").append(DialogFonts.spaceProviderJson());
            if (iconYs.contains(y)) for (int i = 0; i < active.size(); i++) {
                Bucket b = active.get(i);
                sb.append(",{\"type\":\"bitmap\",\"file\":\"").append(DialogFonts.NAMESPACE).append(":font/").append(b.sheetName())
                    .append(".png\",\"height\":").append(b.cellSize()).append(",\"ascent\":").append(ascent).append(",\"chars\":").append(charsJson.get(i)).append('}');
            }
            Set<Sprite> local = standaloneByY.get(y);
            if (local != null) {
                Map<PackedSheet, char[]> packedAtY = null;
                for (Sprite s : local) {
                    PackedSlot slot = packedSlots.get(s);
                    if (slot != null) {
                        if (packedAtY == null) packedAtY = new LinkedHashMap<>();
                        char[] rowChars = packedAtY.computeIfAbsent(slot.sheet(), k -> new char[k.rows()]);
                        rowChars[slot.row()] = s.codepoint();
                    } else {
                        sb.append(",{\"type\":\"bitmap\",\"file\":\"").append(s.textureId()).append("\",\"height\":").append(s.cellHeight())
                            .append(",\"ascent\":").append(ascent).append(",\"chars\":[\"");
                        int cols = s.sliceCols();
                        for (int c = 0; c < cols; c++) PackIO.appendUnicodeEscape(sb, s.codepoint() + c);
                        sb.append("\"]}");
                    }
                }
                if (packedAtY != null) {
                    for (Map.Entry<PackedSheet, char[]> pe : packedAtY.entrySet()) {
                        PackedSheet sheet = pe.getKey();
                        char[] rowChars = pe.getValue();
                        sb.append(",{\"type\":\"bitmap\",\"file\":\"").append(sheet.textureId()).append("\",\"height\":").append(sheet.cellHeight())
                            .append(",\"ascent\":").append(ascent).append(",\"chars\":[");
                        for (int r = 0; r < rowChars.length; r++) {
                            if (r > 0) sb.append(',');
                            sb.append('"');
                            PackIO.appendUnicodeEscape(sb, rowChars[r]);
                            sb.append('"');
                        }
                        sb.append("]}");
                    }
                }
            }
            pack.put("assets/" + DialogFonts.NAMESPACE + "/font/y" + y + ".json", sb.append("]}").toString());
        }
    }

    private static BufferedImage pad(BufferedImage src, int w, int h) { BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); PackIO.blit(out, src, 0, 0); return out; }
    private static BufferedImage downsample(BufferedImage img, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        try {
            g.setComposite(AlphaComposite.Src);
            g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            g.drawImage(img, 0, 0, w, h, null);
        } finally {
            g.dispose();
        }
        return out;
    }
    public static int computeAdvance(BufferedImage img) {
        for (int x = img.getWidth() - 1; x >= 0; x--) for (int y = 0; y < img.getHeight(); y++) if ((img.getRGB(x, y) >>> 24) != 0) return x + 2;
        return 1;
    }
    public static int computeScaledAdvance(BufferedImage img, int cellHeight) {
        if (img == null || img.getWidth() < 1 || img.getHeight() < 1 || cellHeight < 1) return 1;
        int rightmost = -1;
        for (int x = img.getWidth() - 1; x >= 0 && rightmost < 0; x--) {
            for (int y = 0; y < img.getHeight(); y++) {
                if ((img.getRGB(x, y) >>> 24) != 0) { rightmost = x; break; }
            }
        }
        int actualWidth = rightmost + 1;
        if (actualWidth == 0) return 1;
        double scale = (double) cellHeight / (double) img.getHeight();
        return Math.max(1, (int) (0.5d + actualWidth * scale) + 1);
    }
}
