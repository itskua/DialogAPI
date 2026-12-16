package dev.kowa.wayfinder.map;

import org.bukkit.Color;
import org.bukkit.Material;
import org.bukkit.World;
import org.bukkit.block.Block;
import org.bukkit.block.data.BlockData;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Bounded-memory top-down topographic &amp; biome cartography sampler for loaded chunks only.
 * Never reads blocks from unloaded chunks (and therefore never triggers chunk loading or generation).
 */
public final class TerrainSampler {

    public static final int VOID_RGB = 0x0B0E15;
    public static final int FALLBACK_RGB = 0x222A38;
    public static final int CACHE_MAX_ENTRIES = 4096;
    public static final long CACHE_TTL_MS = 3000L;
    private static final int MAX_WATER_PROBE = 20;

    /** Interactive cartographic rendering layer. */
    public enum MapLayer {
        RELIEF,
        BIOME
    }

    /** Semantic surface category for shoreline, bathymetry, and shading rules. */
    public enum SurfaceKind {
        LAND, WATER, ICE, LAVA, FOLIAGE, SAND, SNOW, STONE, STRUCTURE
    }

    /**
     * A sampled top-down column: cartographic terrain RGB, biome classification RGB,
     * surface height, water depth (blocks, 0 for dry land), surface kind, and loaded flag.
     */
    public record Column(int rgb, int biomeRgb, int height, int waterDepth, SurfaceKind kind, boolean loaded) {
        public static final Column UNLOADED = new Column(VOID_RGB, VOID_RGB, Integer.MIN_VALUE, 0, SurfaceKind.LAND, false);

        /** Simple 3-arg constructor for lightweight callers and deterministic tests. */
        public Column(int rgb, int height, boolean loaded) {
            this(rgb, rgb, height, 0, SurfaceKind.LAND, loaded);
        }
    }

    /** Pure column provider used by {@link #sampleGrid(ColumnSource, int, int, int, int, int, MapLayer)}. */
    @FunctionalInterface
    public interface ColumnSource {
        Column sample(int worldX, int worldZ);
    }

    private record CacheKey(UUID worldId, int x, int z) {}
    private record CacheEntry(Column column, long expiresAtMs) {}
    private record GridKey(UUID worldId, int centerX, int centerZ, int cols, int rows, int blocksPerTile, MapLayer layer) {}
    private record GridEntry(int[] tiles, long expiresAtMs) {}

    private static final int GRID_CACHE_MAX = 64;
    private static final long GRID_CACHE_TTL_MS = 1500L;

    private final int maxEntries;
    private final long ttlMs;
    private final Map<CacheKey, CacheEntry> cache;
    private final Map<GridKey, GridEntry> gridCache = new LinkedHashMap<>(32);

    public TerrainSampler() {
        this(CACHE_MAX_ENTRIES, CACHE_TTL_MS);
    }

    public TerrainSampler(int maxEntries, long ttlMs) {
        this.maxEntries = Math.max(1, maxEntries);
        this.ttlMs = Math.max(0L, ttlMs);
        this.cache = new LinkedHashMap<>(Math.min(256, this.maxEntries) * 2);
    }

    // ---------------------------------------------------------------------
    // Topographic hill-shading, bathymetry & color helpers
    // ---------------------------------------------------------------------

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
        return scaleRgb(base, factor);
    }

    /**
     * Directional Northwest (NW) topographic hill-shading with smooth cliff contour darkening
     * and subtle hypsometric elevation contrast.
     */
    public static int shadeRelief(int rgb, int height, int northHeight, int westHeight, int nwHeight) {
        int base = rgb & 0xFFFFFF;
        int dz = height - northHeight;
        int dx = height - westHeight;
        int dnw = height - nwHeight;

        double directional = 0.44d * dz + 0.44d * dx + 0.24d * dnw;
        // Smoothly bounded hill-shade curve so 1-block hills read gently and cliffs pop sharply.
        double shade = 1.0d + 0.30d * Math.tanh(directional / 3.4d);

        // Crisp topographic cliff contour accent on steep drop-offs.
        if (dz <= -4 || dx <= -4) {
            shade *= 0.88d;
        } else if (dz >= 4 || dx >= 4) {
            shade *= 1.05d;
        }

        // Subtle elevation hypsometric cue (crisper highland air, deeper lowland shadows).
        double elevShift = Math.clamp((height - 68) / 260.0d, -0.07d, 0.09d);
        double factor = Math.clamp(shade + elevShift, 0.58d, 1.36d);

        int shaded = scaleRgb(base, factor);
        // Subtle cool atmospheric tint on very high peaks (y > 120).
        if (height > 120) {
            double alpine = Math.clamp((height - 120) / 140.0d, 0.0d, 0.16d);
            shaded = lerpRgb(shaded, 0xDCE8F8, alpine);
        }
        return shaded;
    }

    /**
     * Bathymetric water color by depth with luminous coastal shallows, crisp shoreline foam edge,
     * marine mid-depths, and deep abyssal ocean navy.
     */
    public static int shadeWater(int waterDepth, boolean nearLand) {
        int depth = Math.max(1, waterDepth);
        int base;
        if (depth <= 2) {
            base = 0x2B8CA6; // luminous coastal turquoise
        } else if (depth <= 5) {
            double t = (depth - 2) / 3.0d;
            base = lerpRgb(0x267B9C, 0x1B5B84, t);
        } else if (depth <= 11) {
            double t = (depth - 5) / 6.0d;
            base = lerpRgb(0x19537C, 0x123961, t);
        } else {
            double t = Math.min(1.0d, (depth - 11) / 9.0d);
            base = lerpRgb(0x11355C, 0x0B213E, t);
        }
        if (nearLand) {
            // Crisp shoreline foam / shallow coastal edge highlight.
            return lerpRgb(base, depth <= 2 ? 0x62C8DB : 0x3D9DB8, depth <= 2 ? 0.36d : 0.22d);
        }
        return base;
    }

    /** Classifies a Minecraft material name into a cartographic {@link SurfaceKind}. */
    public static SurfaceKind classifySurface(String materialName) {
        if (materialName == null || materialName.isBlank()) return SurfaceKind.LAND;
        String m = materialName.toUpperCase(Locale.ROOT);
        if (m.equals("WATER") || m.equals("BUBBLE_COLUMN") || m.contains("KELP") || m.contains("SEAGRASS")) {
            return SurfaceKind.WATER;
        }
        if (m.contains("ICE")) return SurfaceKind.ICE;
        if (m.equals("LAVA") || m.equals("MAGMA_BLOCK")) return SurfaceKind.LAVA;
        if (m.contains("SNOW")) return SurfaceKind.SNOW;
        if (m.contains("SAND") || m.equals("GRAVEL")) return SurfaceKind.SAND;
        if (m.contains("LEAVES") || m.contains("VINE") || m.equals("MOSS_BLOCK") || m.equals("MOSS_CARPET")
            || m.contains("AZALEA") || m.contains("LILY_PAD") || m.contains("DRIPLEAF")) {
            return SurfaceKind.FOLIAGE;
        }
        if (m.contains("PLANKS") || m.contains("BRICK") || m.contains("COBBLESTONE") || m.contains("CONCRETE")
            || m.equals("DIRT_PATH") || m.contains("RAIL") || m.contains("WOOL") || m.contains("WOOD")
            || m.contains("LOG") || m.contains("COPPER") || m.contains("QUARTZ") || m.contains("PURPUR")
            || m.contains("STAIRS") || m.contains("SLAB") || m.contains("FENCE") || m.contains("GLASS")) {
            return SurfaceKind.STRUCTURE;
        }
        if (m.contains("STONE") || m.contains("DEEPSLATE") || m.contains("BASALT") || m.contains("GRANITE")
            || m.contains("DIORITE") || m.contains("ANDESITE") || m.contains("TUFF") || m.contains("OBSIDIAN")
            || m.contains("NETHERRACK") || m.contains("TERRACOTTA") || m.contains("ORE") || m.contains("CALCITE")) {
            return SurfaceKind.STONE;
        }
        return SurfaceKind.LAND;
    }

    /**
     * Maps a surface material + biome key into a cohesive, Oathbound-tuned cartographic color palette.
     * Falls back cleanly to {@code fallbackRgb} when material metadata is absent.
     */
    public static int cartographicColor(String materialName, String biomeKey, int fallbackRgb) {
        if (materialName == null || materialName.isBlank()) return fallbackRgb & 0xFFFFFF;
        String m = materialName.toUpperCase(Locale.ROOT);
        String b = biomeKey == null ? "" : biomeKey.toLowerCase(Locale.ROOT);

        // Water, lava, ice, snow
        if (m.equals("WATER") || m.equals("BUBBLE_COLUMN") || m.contains("KELP") || m.contains("SEAGRASS")) {
            return b.contains("warm") ? 0x2B9AA8 : (b.contains("swamp") || b.contains("mangrove") ? 0x2B5B5E : 0x1D5E88);
        }
        if (m.equals("LAVA")) return 0xE86A2A;
        if (m.equals("MAGMA_BLOCK")) return 0xA83B24;
        if (m.equals("BLUE_ICE")) return 0x6AAEE0;
        if (m.equals("PACKED_ICE")) return 0x7DBCE0;
        if (m.contains("ICE")) return 0x8ECAE6;
        if (m.contains("SNOW")) return 0xD8E4F0;

        // Leaves & tree canopies
        if (m.contains("CHERRY_LEAVES") || m.equals("PINK_PETALS")) return 0xDF8DB3;
        if (m.contains("SPRUCE_LEAVES")) return 0x315A49;
        if (m.contains("BIRCH_LEAVES")) return 0x648E4B;
        if (m.contains("DARK_OAK_LEAVES")) return 0x2C502D;
        if (m.contains("JUNGLE_LEAVES")) return 0x2E7E36;
        if (m.contains("ACACIA_LEAVES")) return 0x6F7E3D;
        if (m.contains("MANGROVE_LEAVES")) return 0x476F3C;
        if (m.contains("AZALEA_LEAVES")) return 0x578B46;
        if (m.contains("LEAVES")) return 0x3C6B38;

        // Grass, podzol, mycelium, dirt & foliage ground cover
        if (m.equals("GRASS_BLOCK") || m.equals("SHORT_GRASS") || m.equals("TALL_GRASS") || m.equals("FERN")
            || m.equals("LARGE_FERN") || m.equals("MOSS_BLOCK") || m.equals("MOSS_CARPET")) {
            return grassColorForBiome(b);
        }
        if (m.equals("PODZOL") || m.equals("COARSE_DIRT") || m.equals("ROOTED_DIRT")) return 0x6E5538;
        if (m.equals("MYCELIUM")) return 0x725E7D;
        if (m.equals("DIRT") || m.equals("MUD") || m.equals("MUDDY_MANGROVE_ROOTS")) return 0x694F3A;
        if (m.equals("DIRT_PATH")) return 0xAD915C;
        if (m.equals("FARMLAND") || m.equals("WHEAT")) return 0xB89A4B;

        // Sand, dunes & badlands terracotta
        if (m.equals("RED_SAND") || m.contains("RED_SANDSTONE")) return 0xBD673A;
        if (m.equals("SAND") || m.contains("SANDSTONE")) return 0xD5BF84;
        if (m.equals("GRAVEL")) return 0x7F838D;
        if (m.contains("RED_TERRACOTTA")) return 0x9F4B3B;
        if (m.contains("ORANGE_TERRACOTTA")) return 0xB86A39;
        if (m.contains("YELLOW_TERRACOTTA")) return 0xC69D48;
        if (m.contains("WHITE_TERRACOTTA")) return 0xC9BEB0;
        if (m.contains("BROWN_TERRACOTTA")) return 0x6E4C39;
        if (m.contains("TERRACOTTA")) return 0x9C654B;

        // Nether & End geology
        if (m.equals("CRIMSON_NYLIUM") || m.equals("NETHER_WART_BLOCK")) return 0x912B42;
        if (m.equals("WARPED_NYLIUM") || m.equals("WARPED_WART_BLOCK")) return 0x268580;
        if (m.equals("NETHERRACK") || m.equals("NETHER_BRICKS")) return 0x6D2E30;
        if (m.contains("SOUL_SAND") || m.contains("SOUL_SOIL")) return 0x4D3D35;
        if (m.contains("BASALT") || m.contains("BLACKSTONE")) return 0x33323E;
        if (m.equals("END_STONE") || m.contains("END_STONE_BRICK")) return 0xCFC99A;
        if (m.contains("OBSIDIAN")) return 0x201930;
        if (m.contains("PURPUR") || m.contains("CHORUS")) return 0x8E62AA;

        // Structures, wood, stone & roofs
        if (m.contains("CHERRY_")) return 0xC78D8B;
        if (m.contains("BIRCH_")) return 0xC4AE7B;
        if (m.contains("SPRUCE_")) return 0x6B4E33;
        if (m.contains("DARK_OAK_")) return 0x4A3523;
        if (m.contains("MANGROVE_")) return 0x76393A;
        if (m.contains("OAK_") || m.contains("PLANKS") || m.contains("LOG") || m.contains("WOOD")) return 0x9B774B;
        if (m.contains("OXIDIZED_COPPER") || m.contains("WEATHERED_COPPER")) return 0x52A894;
        if (m.contains("COPPER")) return 0xBD6E4B;
        if (m.equals("BRICKS") || m.equals("BRICK_STAIRS") || m.equals("BRICK_SLAB")) return 0x9E5248;
        if (m.contains("COBBLESTONE") || m.contains("STONE_BRICK")) return 0x7E8696;
        if (m.contains("DEEPSLATE") || m.equals("TUFF")) return 0x4A505E;
        if (m.contains("GRANITE")) return 0x8B6C63;
        if (m.contains("DIORITE") || m.equals("CALCITE") || m.contains("QUARTZ")) return 0xB8BCC7;
        if (m.contains("STONE") || m.contains("ANDESITE")) return 0x717887;
        if (m.contains("CLAY")) return 0x8B94A6;

        // Flowers & accents
        if (m.contains("POPPY") || m.contains("TULIP") || m.contains("ROSE")) return 0xC95965;
        if (m.contains("DANDELION") || m.contains("SUNFLOWER")) return 0xDEC052;
        if (m.contains("CORNFLOWER") || m.contains("ORCHID")) return 0x5A99D6;

        return (fallbackRgb & 0xFFFFFF) != 0 ? (fallbackRgb & 0xFFFFFF) : FALLBACK_RGB;
    }

    private static int grassColorForBiome(String b) {
        if (b.contains("cherry")) return 0x6B9455;
        if (b.contains("dark_forest") || b.contains("pale_garden")) return 0x375D36;
        if (b.contains("jungle") || b.contains("bamboo")) return 0x3D8B3C;
        if (b.contains("swamp") || b.contains("mangrove")) return 0x4D6544;
        if (b.contains("taiga") || b.contains("spruce") || b.contains("grove")) return 0x416B54;
        if (b.contains("birch")) return 0x6C9552;
        if (b.contains("savanna") || b.contains("badlands")) return 0x8D8A48;
        if (b.contains("snow") || b.contains("frozen") || b.contains("ice") || b.contains("jagged") || b.contains("peaks")) return 0x7A969C;
        if (b.contains("meadow")) return 0x5D9754;
        if (b.contains("forest")) return 0x4D7E44;
        if (b.contains("mushroom")) return 0x6C5A7A;
        return 0x5F8D4C; // crisp plains emerald-olive
    }

    /** Distinct high-contrast biome classification palette used in {@link MapLayer#BIOME} mode. */
    public static int biomeColor(String biomeKey, int fallbackRgb) {
        if (biomeKey == null || biomeKey.isBlank()) return fallbackRgb & 0xFFFFFF;
        String b = biomeKey.toLowerCase(Locale.ROOT);
        if (b.contains("deep_frozen_ocean") || b.contains("frozen_ocean")) return 0x3D6E9E;
        if (b.contains("deep_ocean") || b.contains("deep_cold_ocean") || b.contains("deep_lukewarm_ocean")) return 0x13335E;
        if (b.contains("warm_ocean")) return 0x2CA3AD;
        if (b.contains("ocean")) return 0x1F548E;
        if (b.contains("frozen_river")) return 0x6DA3CC;
        if (b.contains("river")) return 0x2D7CB5;
        if (b.contains("snowy_beach")) return 0xC8D4DE;
        if (b.contains("stony_shore")) return 0x7D8699;
        if (b.contains("beach")) return 0xDEC888;
        if (b.contains("cherry")) return 0xE288B4;
        if (b.contains("dark_forest")) return 0x275436;
        if (b.contains("birch")) return 0x88B862;
        if (b.contains("flower_forest")) return 0x5BB36A;
        if (b.contains("forest")) return 0x3B7D46;
        if (b.contains("jungle") || b.contains("bamboo")) return 0x24994B;
        if (b.contains("mangrove")) return 0x4D784B;
        if (b.contains("swamp")) return 0x576D45;
        if (b.contains("snowy_taiga")) return 0x86AEBF;
        if (b.contains("taiga") || b.contains("old_growth_pine") || b.contains("old_growth_spruce")) return 0x386F6A;
        if (b.contains("snowy") || b.contains("ice_spikes") || b.contains("frozen_peaks") || b.contains("jagged_peaks") || b.contains("grove")) return 0xCFE2F2;
        if (b.contains("stony_peaks") || b.contains("windswept")) return 0x7D889E;
        if (b.contains("meadow")) return 0x74BF66;
        if (b.contains("sunflower") || b.contains("plains")) return 0x6AA654;
        if (b.contains("desert")) return 0xE2C472;
        if (b.contains("badlands") || b.contains("eroded")) return 0xC96B3B;
        if (b.contains("savanna")) return 0xB39C48;
        if (b.contains("mushroom")) return 0x9C68C4;
        if (b.contains("crimson")) return 0xBA304E;
        if (b.contains("warped")) return 0x259E98;
        if (b.contains("soul_sand")) return 0x50697A;
        if (b.contains("basalt")) return 0x4E4C5E;
        if (b.contains("nether")) return 0x8C3032;
        if (b.contains("end")) return 0xBEB37E;
        return fallbackRgb & 0xFFFFFF;
    }

    // ---------------------------------------------------------------------
    // Pure grid sampler (single-pass halo prefetch, O(1) neighbor shading)
    // ---------------------------------------------------------------------

    /** Pure grid sampler using default {@link MapLayer#RELIEF} cartography. */
    public static int[] sampleGrid(ColumnSource src, int centerX, int centerZ, int cols, int rows, int blocksPerTile) {
        return sampleGrid(src, centerX, centerZ, cols, rows, blocksPerTile, MapLayer.RELIEF);
    }

    /**
     * Pure grid sampler: samples {@code cols x rows} columns centred on {@code (centerX, centerZ)},
     * each tile spanning {@code blocksPerTile} blocks, with directional NW hill-shading, bathymetric
     * water depth &amp; shoreline highlights, and {@link MapLayer} mode selection.
     * Unloaded columns become {@link #VOID_RGB}.
     */
    public static int[] sampleGrid(ColumnSource src, int centerX, int centerZ, int cols, int rows,
                                   int blocksPerTile, MapLayer layer) {
        int safeCols = Math.max(0, cols);
        int safeRows = Math.max(0, rows);
        int step = Math.max(1, blocksPerTile);
        MapLayer activeLayer = layer == null ? MapLayer.RELIEF : layer;
        int[] out = new int[safeCols * safeRows];
        Arrays.fill(out, VOID_RGB);
        if (src == null || safeCols == 0 || safeRows == 0) return out;

        int originX = centerX - (safeCols * step) / 2;
        int originZ = centerZ - (safeRows * step) / 2;
        int half = step / 2;

        // Prefetch (cols + 2) x (rows + 2) columns ONCE so N/S/E/W/NW neighbor shading is O(1).
        int bufW = safeCols + 2;
        int bufH = safeRows + 2;
        Column[] buf = new Column[bufW * bufH];
        for (int br = 0; br < bufH; br++) {
            int wz = originZ + (br - 1) * step + half;
            int rowOff = br * bufW;
            for (int bc = 0; bc < bufW; bc++) {
                int wx = originX + (bc - 1) * step + half;
                Column col = src.sample(wx, wz);
                buf[rowOff + bc] = col != null ? col : Column.UNLOADED;
            }
        }

        for (int r = 0; r < safeRows; r++) {
            int br = r + 1;
            int rowOff = br * bufW;
            int northOff = (br - 1) * bufW;
            int southOff = (br + 1) * bufW;
            for (int c = 0; c < safeCols; c++) {
                int bc = c + 1;
                Column self = buf[rowOff + bc];
                if (!self.loaded()) {
                    out[r * safeCols + c] = VOID_RGB;
                    continue;
                }

                Column north = buf[northOff + bc];
                Column west = buf[rowOff + bc - 1];
                Column nw = buf[northOff + bc - 1];
                Column south = buf[southOff + bc];
                Column east = buf[rowOff + bc + 1];

                int h = self.height();
                int hN = north.loaded() ? north.height() : h;
                int hW = west.loaded() ? west.height() : h;
                int hNW = nw.loaded() ? nw.height() : h;

                boolean touchesLand = isDry(north) || isDry(south) || isDry(east) || isDry(west);
                boolean touchesWater = isWater(north) || isWater(south) || isWater(east) || isWater(west);

                int shaded;
                if (self.kind() == SurfaceKind.WATER) {
                    int waterCol = shadeWater(self.waterDepth(), touchesLand);
                    if (activeLayer == MapLayer.BIOME) {
                        shaded = lerpRgb(waterCol, self.biomeRgb() & 0xFFFFFF, 0.35d);
                    } else {
                        shaded = waterCol;
                    }
                } else if (self.kind() == SurfaceKind.LAVA) {
                    shaded = self.rgb() & 0xFFFFFF;
                    if (touchesLand) shaded = lerpRgb(shaded, 0xFFAA44, 0.20d);
                } else {
                    int baseRgb = activeLayer == MapLayer.BIOME
                        ? lerpRgb(self.biomeRgb() & 0xFFFFFF, self.rgb() & 0xFFFFFF, 0.22d)
                        : (self.rgb() & 0xFFFFFF);
                    shaded = shadeRelief(baseRgb, h, hN, hW, hNW);
                    if (touchesWater && self.kind() != SurfaceKind.SNOW && self.kind() != SurfaceKind.ICE) {
                        // Subtle coastal bank / beach contrast rim so shorelines read cleanly.
                        shaded = lerpRgb(shaded, self.kind() == SurfaceKind.SAND ? 0xE6D39A : 0xA89B78, 0.16d);
                    }
                }
                out[r * safeCols + c] = shaded & 0xFFFFFF;
            }
        }
        return out;
    }

    private static boolean isWater(Column c) {
        return c != null && c.loaded() && c.kind() == SurfaceKind.WATER;
    }

    private static boolean isDry(Column c) {
        return c != null && c.loaded() && c.kind() != SurfaceKind.WATER;
    }

    // ---------------------------------------------------------------------
    // Live world sampler (strictly loaded chunks only)
    // ---------------------------------------------------------------------

    /** Samples a live world view using {@link MapLayer#RELIEF}. Safe for a null world. */
    public int[] sampleWorld(World world, int centerX, int centerZ, int cols, int rows, int blocksPerTile) {
        return sampleWorld(world, centerX, centerZ, cols, rows, blocksPerTile, MapLayer.RELIEF);
    }

    /** Samples a live world view into a terrain tile RGB grid for the requested layer. Safe for a null world. */
    public int[] sampleWorld(World world, int centerX, int centerZ, int cols, int rows, int blocksPerTile, MapLayer layer) {
        if (world == null) return sampleGrid(null, centerX, centerZ, cols, rows, blocksPerTile, layer);
        UUID wid = worldId(world);
        MapLayer activeLayer = layer == null ? MapLayer.RELIEF : layer;
        int safeCols = Math.max(0, cols), safeRows = Math.max(0, rows), step = Math.max(1, blocksPerTile);
        long now = System.currentTimeMillis();
        long gridTtl = Math.min(ttlMs, GRID_CACHE_TTL_MS);
        GridKey gKey = new GridKey(wid, centerX, centerZ, safeCols, safeRows, step, activeLayer);
        if (gridTtl > 0L) {
            synchronized (gridCache) {
                GridEntry ge = gridCache.get(gKey);
                if (ge != null) {
                    if (now <= ge.expiresAtMs()) return ge.tiles();
                    gridCache.remove(gKey);
                }
            }
        }
        int[] tiles = sampleGrid((wx, wz) -> worldColumnInternal(world, wid, wx, wz, now),
            centerX, centerZ, safeCols, safeRows, step, activeLayer);
        if (gridTtl > 0L) {
            synchronized (gridCache) {
                if (gridCache.size() >= GRID_CACHE_MAX) gridCache.clear();
                gridCache.put(gKey, new GridEntry(tiles, now + gridTtl));
            }
        }
        return tiles;
    }

    /**
     * Returns the cached/unshaded column at {@code (wx, wz)}. Always checks
     * {@link World#isChunkLoaded(int, int)} before touching any block data.
     */
    public Column worldColumn(World world, int wx, int wz) {
        if (world == null) return Column.UNLOADED;
        return worldColumnInternal(world, worldId(world), wx, wz, System.currentTimeMillis());
    }

    private Column worldColumnInternal(World world, UUID worldId, int wx, int wz, long now) {
        try {
            if (!world.isChunkLoaded(wx >> 4, wz >> 4)) return Column.UNLOADED;
        } catch (Throwable ignored) {
            return Column.UNLOADED;
        }

        CacheKey key = new CacheKey(worldId, wx, wz);
        Column cached = cacheGet(key, now);
        if (cached != null) return cached;

        int rgb;
        int biomeRgb;
        int height;
        int waterDepth = 0;
        SurfaceKind kind = SurfaceKind.LAND;
        try {
            Block block = world.getHighestBlockAt(wx, wz);
            if (block == null) return Column.UNLOADED;
            height = block.getY();

            BlockData data = block.getBlockData();
            Color mapColor = data != null ? data.getMapColor() : null;
            int rawMapRgb = mapColor != null ? (mapColor.asRGB() & 0xFFFFFF) : FALLBACK_RGB;

            String matName = null;
            try {
                Material mat = block.getType();
                if (mat != null) matName = mat.name();
            } catch (Throwable ignored) {}

            String biomeKey = null;
            try {
                var biome = world.getBiome(wx, height, wz);
                if (biome != null && biome.getKey() != null) biomeKey = biome.getKey().getKey();
            } catch (Throwable ignored) {}

            kind = classifySurface(matName);
            rgb = cartographicColor(matName, biomeKey, rawMapRgb);
            biomeRgb = biomeColor(biomeKey, rgb);

            if (kind == SurfaceKind.WATER) {
                waterDepth = probeWaterDepth(world, wx, height, wz);
            }
        } catch (Throwable ignored) {
            return Column.UNLOADED;
        }

        Column column = new Column(rgb, biomeRgb, height, waterDepth, kind, true);
        cachePut(key, column, now);
        return column;
    }

    /**
     * Bounded vertical probe inside an already-loaded column to estimate water depth (1..MAX_WATER_PROBE)
     * without ever reading outside the verified loaded chunk.
     */
    private static int probeWaterDepth(World world, int wx, int surfaceY, int wz) {
        int minY = -64;
        try {
            minY = world.getMinHeight();
        } catch (Throwable ignored) {}
        int depth = 1;
        int y = surfaceY - 1;
        while (depth < MAX_WATER_PROBE && y >= minY) {
            Block below;
            try {
                below = world.getBlockAt(wx, y, wz);
            } catch (Throwable ignored) {
                break;
            }
            if (below == null) break;
            Material m;
            try {
                m = below.getType();
            } catch (Throwable ignored) {
                break;
            }
            if (m == null || classifySurface(m.name()) != SurfaceKind.WATER) break;
            int step = depth < 6 ? 1 : 2;
            depth += step;
            y -= step;
        }
        return Math.min(MAX_WATER_PROBE, depth);
    }

    /** Shaded colour of a single loaded column in the live world (or {@link #VOID_RGB}). */
    public int columnColor(World world, int wx, int wz) {
        Column self = worldColumn(world, wx, wz);
        if (!self.loaded()) return VOID_RGB;
        if (self.kind() == SurfaceKind.WATER) {
            boolean nearLand = isDry(worldColumn(world, wx, wz - 1))
                || isDry(worldColumn(world, wx, wz + 1))
                || isDry(worldColumn(world, wx - 1, wz))
                || isDry(worldColumn(world, wx + 1, wz));
            return shadeWater(self.waterDepth(), nearLand);
        }
        int h = self.height();
        Column north = worldColumn(world, wx, wz - 1);
        Column west = worldColumn(world, wx - 1, wz);
        Column nw = worldColumn(world, wx - 1, wz - 1);
        return shadeRelief(self.rgb(), h,
            north.loaded() ? north.height() : h,
            west.loaded() ? west.height() : h,
            nw.loaded() ? nw.height() : h);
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
        synchronized (gridCache) {
            gridCache.clear();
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

    private static int scaleRgb(int rgb, double factor) {
        int r = Math.clamp((int) Math.round(((rgb >>> 16) & 0xFF) * factor), 0, 255);
        int g = Math.clamp((int) Math.round(((rgb >>> 8) & 0xFF) * factor), 0, 255);
        int b = Math.clamp((int) Math.round((rgb & 0xFF) * factor), 0, 255);
        return (r << 16) | (g << 8) | b;
    }

    private static int lerpRgb(int a, int b, double t) {
        double c = Math.clamp(t, 0.0d, 1.0d);
        int ar = (a >>> 16) & 0xFF, ag = (a >>> 8) & 0xFF, ab = a & 0xFF;
        int br = (b >>> 16) & 0xFF, bg = (b >>> 8) & 0xFF, bb = b & 0xFF;
        int r = Math.clamp((int) Math.round(ar + (br - ar) * c), 0, 255);
        int g = Math.clamp((int) Math.round(ag + (bg - ag) * c), 0, 255);
        int bl = Math.clamp((int) Math.round(ab + (bb - ab) * c), 0, 255);
        return (r << 16) | (g << 8) | bl;
    }

    private static UUID worldId(World world) {
        try {
            UUID uid = world.getUID();
            if (uid != null) return uid;
        } catch (Throwable ignored) {}
        try {
            String name = world.getName();
            if (name != null) return UUID.nameUUIDFromBytes(("wayfinder-world:" + name).getBytes(StandardCharsets.UTF_8));
        } catch (Throwable ignored) {}
        return new UUID(0L, System.identityHashCode(world));
    }
}
