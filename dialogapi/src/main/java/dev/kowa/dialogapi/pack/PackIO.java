package dev.kowa.dialogapi.pack;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.*;

/** Fast binary I/O: cached PNG resources, pure-Java PNG encoder, UI primitives, deterministic ZIP ({@code pack.mcmeta} first), and SHA-1. */
public final class PackIO {

    public record CachedPng(BufferedImage image, byte[] rawPng, int advance) {}

    private static final LocalDateTime ZIP_EPOCH = LocalDateTime.of(2025, 1, 1, 0, 0, 0);
    private static final byte[] PNG_SIG = {(byte) 137, 80, 78, 71, 13, 10, 26, 10};
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private static final ConcurrentHashMap<String, CachedPng> PNG_CACHE = new ConcurrentHashMap<>();
    private final Map<String, byte[]> entries = new TreeMap<>();

    public void put(String path, byte[] data) { entries.put(validateZipPath(path), Objects.requireNonNull(data, "data")); }
    public void put(String path, String utf8) { entries.put(validateZipPath(path), utf8.getBytes(StandardCharsets.UTF_8)); }

    public static String validateZipPath(String path) {
        if (path == null || path.isBlank() || path.startsWith("/") || path.indexOf('\\') >= 0 || path.indexOf('\0') >= 0) {
            throw new IllegalArgumentException("Unsafe resource pack path: " + path);
        }
        for (String seg : path.split("/", -1)) {
            if (seg.isEmpty() || ".".equals(seg) || "..".equals(seg)) {
                throw new IllegalArgumentException("Unsafe resource pack path segment: " + path);
            }
        }
        return path;
    }
    public int size() { return entries.size(); }

    public byte[] toZip() {
        ByteArrayOutputStream out = new ByteArrayOutputStream(49152);
        CRC32 crc = new CRC32();
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.setLevel(Deflater.BEST_SPEED);
            byte[] mcmeta = entries.get("pack.mcmeta");
            if (mcmeta != null) writeZipEntry(zip, crc, "pack.mcmeta", mcmeta);
            for (var e : entries.entrySet()) if (!"pack.mcmeta".equals(e.getKey())) writeZipEntry(zip, crc, e.getKey(), e.getValue());
        } catch (IOException ex) { throw new UncheckedIOException("Failed building pack zip", ex); }
        return out.toByteArray();
    }

    private static void writeZipEntry(ZipOutputStream zip, CRC32 crc, String name, byte[] bytes) throws IOException {
        ZipEntry entry = new ZipEntry(name);
        entry.setTimeLocal(ZIP_EPOCH);
        if (name.endsWith(".png")) {
            entry.setMethod(ZipEntry.STORED);
            entry.setSize(bytes.length); entry.setCompressedSize(bytes.length);
            crc.reset(); crc.update(bytes); entry.setCrc(crc.getValue());
        }
        zip.putNextEntry(entry); zip.write(bytes); zip.closeEntry();
    }

    public static byte[] sha1Bytes(byte[] bytes) { try { return MessageDigest.getInstance("SHA-1").digest(bytes); } catch (Exception ex) { throw new IllegalStateException(ex); } }
    public static String sha1Hex(byte[] sha1) { return HexFormat.of().formatHex(sha1); }
    public static void appendUnicodeEscape(StringBuilder sb, int cp) {
        sb.append("\\u").append(HEX[(cp >>> 12) & 0xF]).append(HEX[(cp >>> 8) & 0xF]).append(HEX[(cp >>> 4) & 0xF]).append(HEX[cp & 0xF]);
    }

    public static byte[] encodePng(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] argb = img.getRGB(0, 0, w, h, null, 0, w);
        byte[] raw = new byte[h * (1 + w * 4)];
        for (int y = 0, pos = 0; y < h; y++) {
            raw[pos++] = 0;
            for (int x = 0, row = y * w; x < w; x++) {
                int p = argb[row + x];
                raw[pos++] = (byte) (p >>> 16); raw[pos++] = (byte) (p >>> 8); raw[pos++] = (byte) p; raw[pos++] = (byte) (p >>> 24);
            }
        }
        ByteArrayOutputStream idat = new ByteArrayOutputStream(Math.max(64, raw.length / 4));
        Deflater def = new Deflater(Deflater.BEST_SPEED);
        try {
            def.setInput(raw); def.finish();
            byte[] buf = new byte[4096];
            for (int n; !def.finished(); ) if ((n = def.deflate(buf)) > 0) idat.write(buf, 0, n);
        } finally { def.end(); }
        try {
            ByteArrayOutputStream out = new ByteArrayOutputStream(idat.size() + 64);
            out.write(PNG_SIG);
            writeChunk(out, "IHDR", new byte[]{(byte) (w >>> 24), (byte) (w >>> 16), (byte) (w >>> 8), (byte) w,
                (byte) (h >>> 24), (byte) (h >>> 16), (byte) (h >>> 8), (byte) h, 8, 6, 0, 0, 0});
            writeChunk(out, "IDAT", idat.toByteArray());
            writeChunk(out, "IEND", new byte[0]);
            return out.toByteArray();
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    private static void writeChunk(ByteArrayOutputStream out, String type, byte[] data) throws IOException {
        DataOutputStream dos = new DataOutputStream(out);
        byte[] t = type.getBytes(StandardCharsets.US_ASCII);
        dos.writeInt(data.length); dos.write(t); dos.write(data);
        CRC32 crc = new CRC32(); crc.update(t); crc.update(data);
        dos.writeInt((int) crc.getValue());
    }

    public static byte[] solidPng1x1(int argb) { BufferedImage img = new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB); img.setRGB(0, 0, argb); return encodePng(img); }

    public static BufferedImage readPng(InputStream in) {
        try (in) { BufferedImage img = ImageIO.read(in); if (img == null) throw new IllegalArgumentException("Invalid PNG"); return img; }
        catch (IOException ex) { throw new UncheckedIOException(ex); }
    }

    public static CachedPng loadResourcePng(Class<?> anchor, String path) {
        return PNG_CACHE.computeIfAbsent(anchor.getName() + ":" + path, k -> {
            byte[] raw = readResourceBytes(anchor, path); BufferedImage img = readPng(new ByteArrayInputStream(raw));
            return new CachedPng(img, raw, SpriteAtlas.computeAdvance(img));
        });
    }

    public static byte[] readResourceBytes(Class<?> anchor, String path) {
        try (InputStream in = anchor.getResourceAsStream(path)) { if (in == null) throw new IllegalStateException("Missing resource: " + path); return in.readAllBytes(); }
        catch (IOException ex) { throw new UncheckedIOException("Failed reading " + path, ex); }
    }

    public static BufferedImage solidRect(int w, int h, int argb) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB); int[] row = new int[w]; Arrays.fill(row, argb);
        for (int y = 0; y < h; y++) img.setRGB(0, y, w, 1, row, 0, w);
        return img;
    }

    public static BufferedImage roundedBox(int w, int h, int fill, int border, int sheen) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if ((x == 0 || x == w - 1) && (y == 0 || y == h - 1)) continue;
            boolean b = x == 0 || x == w - 1 || y == 0 || y == h - 1 || ((x == 1 || x == w - 2) && (y == 1 || y == h - 2));
            img.setRGB(x, y, b ? border : (y == 1 ? sheen : fill));
        }
        return img;
    }

    /** Pure-white fill mask matching {@link #roundedBox} geometry; tint at draw time. */
    public static BufferedImage roundedBoxFillMask(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        int[] row = new int[w];
        Arrays.fill(row, 0xFFFFFFFF);
        for (int y = 0; y < h; y++) img.setRGB(0, y, w, 1, row, 0, w);
        if (w >= 4 && h >= 4) {
            img.setRGB(0, 0, 0);
            img.setRGB(w - 1, 0, 0);
            img.setRGB(0, h - 1, 0);
            img.setRGB(w - 1, h - 1, 0);
        }
        return img;
    }

    /** Pure-white 1px border + inner-corner mask matching {@link #roundedBox} geometry pixel-for-pixel. */
    public static BufferedImage roundedBoxBorderMask(int w, int h) {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
            if ((x == 0 || x == w - 1) && (y == 0 || y == h - 1)) continue;
            boolean b = x == 0 || x == w - 1 || y == 0 || y == h - 1 || ((x == 1 || x == w - 2) && (y == 1 || y == h - 2));
            if (b) img.setRGB(x, y, 0xFFFFFFFF);
        }
        return img;
    }

    /** Pure-white sheen-row mask ({@code w x 8}, row {@code y=1}, x {@code 1..w-2}) matching {@link #roundedBox}. */
    public static BufferedImage roundedBoxSheenMask(int w) {
        BufferedImage img = new BufferedImage(w, 8, BufferedImage.TYPE_INT_ARGB);
        for (int x = 1; x <= w - 2; x++) img.setRGB(x, 1, 0xFFFFFFFF);
        return img;
    }

    public static void blit(BufferedImage dst, BufferedImage src, int ox, int oy) {
        for (int y = 0; y < src.getHeight(); y++) for (int x = 0; x < src.getWidth(); x++) { int argb = src.getRGB(x, y); if ((argb >>> 24) != 0) dst.setRGB(ox + x, oy + y, argb); }
    }

    /** Scales a source panel to {@code targetW x targetH} using 9-slice corners (1:1), tiled edges, and a tiled center. */
    public static BufferedImage nineSlice(BufferedImage src, int targetW, int targetH,
                                          int borderL, int borderT, int borderR, int borderB) {
        if (src == null) throw new IllegalArgumentException("nineSlice source must not be null");
        if (targetW < 1 || targetH < 1) throw new IllegalArgumentException("nineSlice target must be >= 1: " + targetW + "x" + targetH);
        if (borderL < 0 || borderT < 0 || borderR < 0 || borderB < 0)
            throw new IllegalArgumentException("nineSlice borders must be >= 0");
        int sw = src.getWidth(), sh = src.getHeight();
        if (sw < 1 || sh < 1) throw new IllegalArgumentException("nineSlice source must be at least 1x1");
        if ((long) borderL + (long) borderR > sw || (long) borderT + (long) borderB > sh)
            throw new IllegalArgumentException("nineSlice borders exceed source size");
        BufferedImage out = new BufferedImage(targetW, targetH, BufferedImage.TYPE_INT_ARGB);
        int dl = Math.min(borderL, targetW), dr = Math.min(borderR, targetW - dl);
        int dt = Math.min(borderT, targetH), db = Math.min(borderB, targetH - dt);
        int midDstW = targetW - dl - dr, midDstH = targetH - dt - db;
        int srcMidW = sw - borderL - borderR, srcMidH = sh - borderT - borderB;

        copyBox(src, out, 0, 0, dl, dt, 0, 0);
        copyBox(src, out, sw - dr, 0, dr, dt, targetW - dr, 0);
        copyBox(src, out, 0, sh - db, dl, db, 0, targetH - db);
        copyBox(src, out, sw - dr, sh - db, dr, db, targetW - dr, targetH - db);

        if (midDstW > 0 && dt > 0 && srcMidW > 0) {
            for (int dy = 0; dy < dt; dy++) for (int dx = 0; dx < midDstW; dx++)
                out.setRGB(dl + dx, dy, src.getRGB(borderL + (dx % srcMidW), dy));
        }
        if (midDstW > 0 && db > 0 && srcMidW > 0) {
            for (int dy = 0; dy < db; dy++) for (int dx = 0; dx < midDstW; dx++)
                out.setRGB(dl + dx, targetH - db + dy, src.getRGB(borderL + (dx % srcMidW), sh - db + dy));
        }
        if (midDstH > 0 && dl > 0 && srcMidH > 0) {
            for (int dy = 0; dy < midDstH; dy++) for (int dx = 0; dx < dl; dx++)
                out.setRGB(dx, dt + dy, src.getRGB(dx, borderT + (dy % srcMidH)));
        }
        if (midDstH > 0 && dr > 0 && srcMidH > 0) {
            for (int dy = 0; dy < midDstH; dy++) for (int dx = 0; dx < dr; dx++)
                out.setRGB(targetW - dr + dx, dt + dy, src.getRGB(sw - dr + dx, borderT + (dy % srcMidH)));
        }
        if (midDstW > 0 && midDstH > 0 && srcMidW > 0 && srcMidH > 0) {
            for (int dy = 0; dy < midDstH; dy++) for (int dx = 0; dx < midDstW; dx++)
                out.setRGB(dl + dx, dt + dy, src.getRGB(borderL + (dx % srcMidW), borderT + (dy % srcMidH)));
        }
        return out;
    }

    private static void copyBox(BufferedImage src, BufferedImage dst, int sx, int sy, int w, int h, int dx, int dy) {
        if (w <= 0 || h <= 0) return;
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
            dst.setRGB(dx + x, dy + y, src.getRGB(sx + x, sy + y));
    }
}
