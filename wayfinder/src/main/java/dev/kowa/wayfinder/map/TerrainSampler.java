package dev.kowa.wayfinder.map;

import org.bukkit.Color;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Bounded-memory top-down surface terrain sampler for loaded chunks only.
 * Never reads blocks from unloaded chunks (and therefore never triggers chunk loading or generation).
 */
public final class TerrainSampler {

    public static final int VOID_RGB = 0x131722;
    public static final int FALLBACK_RGB = 0x222A38;
    public static final int CACHE_MAX_ENTRIES = 4096;
    public static final long CACHE_TTL_MS = 3000L;

    /** A sampled top-down column: base map RGB, surface height, and whether it was loaded. */
    public record Column(int rgb, int height, boolean loaded) {
        public static final Column UNLOADED = new Column(VOID_RGB, Integer.MIN_VALUE, false);
    }

    /** Pure column provider used by {@link #sampleGrid(ColumnSource, int, int, int, int, int)}. */
    @FunctionalInterface
    public interface ColumnSource {
        Column sample(int worldX, int worldZ);
    }

    private record CacheKey(UUID worldId, int x, int z) {}
    private record CacheEntry(Column column, long expiresAtMs) {}

    private final int maxEntries;
    private final long ttlMs;
    private final Map<CacheKey, CacheEntry> cache;

    public TerrainSampler() {
        this(CACHE_MAX_ENTRIES, CACHE_TTL_MS);
    }

    public TerrainSampler(int maxEntries, long ttlMs) {
        this.maxEntries = Math.max(1, maxEntries);
        this.ttlMs = Math.max(0L, ttlMs);
        this.cache = new LinkedHashMap<>(Math.min(256, this.maxEntries) * 2);
    }

    /**
     * Applies classic top-down north-south slope shading: +14% when the column is higher than its
     * northern neighbour, -14% when lower, and unchanged when level.
     */
    public static int shadeBySlope(int rgb, int height, int northHeight) {
        int base = rgb & 0xFFFFFF;
        double factor;
        if (height > northHeight) factor = 1.14d;
        else if (height < northHeight) factor = 0.86d;
        else return base;
        int r = Math.clamp((int) Math.round(((base >>> 16) & 0xFF) * factor), 0, 255);
        int g = Math.clamp((int) Math.round(((base >>> 8) & 0xFF) * factor), 0, 255);
        int b = Math.clamp((int) Math.round((base & 0xFF) * factor), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    /**
     * Pure grid sampler: samples {@code cols x rows} columns centred on {@code (centerX, centerZ)},
     * each tile spanning {@code blocksPerTile} blocks. Unloaded columns become {@link #VOID_RGB}.
     */
    public static int[] sampleGrid(ColumnSource src, int centerX, int centerZ, int cols, int rows, int blocksPerTile) {
        int safeCols = Math.max(0, cols);
        int safeRows = Math.max(0, rows);
        int step = Math.max(1, blocksPerTile);
        int[] out = new int[safeCols * safeRows];
        java.util.Arrays.fill(out, VOID_RGB);
        if (src == null || safeCols == 0 || safeRows == 0) return out;

        int originX = centerX - (safeCols * step) / 2;
        int originZ = centerZ - (safeRows * step) / 2;
        int half = step / 2;
        for (int r = 0; r < safeRows; r++) {
            int wz = originZ + r * step + half;
            for (int c = 0; c < safeCols; c++) {
                int wx = originX + c * step + half;
                Column self = src.sample(wx, wz);
                if (self == null || !self.loaded()) {
                    out[r * safeCols + c] = VOID_RGB;
                    continue;
                }
                int rgb = self.rgb() & 0xFFFFFF;
                Column north = src.sample(wx, wz - step);
                if (north != null && north.loaded()) rgb = shadeBySlope(rgb, self.height(), north.height());
                out[r * safeCols + c] = rgb;
            }
        }
        return out;
    }

    /** Samples a live world view into a terrain tile RGB grid. Safe for a null world. */
    public int[] sampleWorld(World world, int centerX, int centerZ, int cols, int rows, int blocksPerTile) {
        return sampleGrid((wx, wz) -> worldColumn(world, wx, wz), centerX, centerZ, cols, rows, blocksPerTile);
    }

    /**
     * Returns the cached/unshaded column at {@code (wx, wz)}. Always checks
     * {@link World#isChunkLoaded(int, int)} before touching any block data.
     */
    public Column worldColumn(World world, int wx, int wz) {
        if (world == null) return Column.UNLOADED;
        try {
            if (!world.isChunkLoaded(wx >> 4, wz >> 4)) return Column.UNLOADED;
        } catch (Throwable ignored) {
            return Column.UNLOADED;
        }

        UUID worldId = worldId(world);
        long now = System.currentTimeMillis();
        CacheKey key = new CacheKey(worldId, wx, wz);
        Column cached = cacheGet(key, now);
        if (cached != null) return cached;

        int rgb;
        int height;
        try {
            Block block = world.getHighestBlockAt(wx, wz);
            if (block == null) return Column.UNLOADED;
            height = block.getY();
            BlockData data = block.getBlockData();
            Color mapColor = data != null ? data.getMapColor() : null;
            if (mapColor != null) {
                rgb = mapColor.asRGB() & 0xFFFFFF;
            } else {
                rgb = FALLBACK_RGB;
            }
        } catch (Throwable ignored) {
            return Column.UNLOADED;
        }

        Column column = new Column(rgb, height, true);
        cachePut(key, column, now);
        return column;
    }

    /** Shaded colour of a single loaded column in the live world (or {@link #VOID_RGB}). */
    public int columnColor(World world, int wx, int wz) {
        Column self = worldColumn(world, wx, wz);
        if (!self.loaded()) return VOID_RGB;
        int rgb = self.rgb() & 0xFFFFFF;
        Column north = worldColumn(world, wx, wz - 1);
        if (north.loaded()) rgb = shadeBySlope(rgb, self.height(), north.height());
        return rgb;
    }

    public int cacheSize() {
        synchronized (cache) {
            return cache.size();
        }
    }

    public void clearCache() {
        synchronized (cache) {
            cache.clear();
        }
    }

    private Column cacheGet(CacheKey key, long now) {
        synchronized (cache) {
            CacheEntry entry = cache.get(key);
            if (entry == null) return null;
            if (now > entry.expiresAtMs()) {
                cache.remove(key);
                return null;
            }
            return entry.column();
        }
    }

    private void cachePut(CacheKey key, Column column, long now) {
        synchronized (cache) {
            if (cache.size() >= maxEntries) cache.clear();
            cache.put(key, new CacheEntry(column, now + ttlMs));
        }
    }

    private static UUID worldId(World world) {
        try {
            UUID uid = world.getUID();
            if (uid != null) return uid;
        } catch (Throwable ignored) {}
        try {
            String name = world.getName();
            if (name != null) return UUID.nameUUIDFromBytes(("wayfinder-world:" + name).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (Throwable ignored) {}
        return new UUID(0L, System.identityHashCode(world));
    }
}
