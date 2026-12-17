package dev.kowa.wayfinder.map;

import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.animation.DialogAnimations.LoopMode;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.api.DialogTheme;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.pack.DialogFonts;
import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * Pure layout, session state, action reducer, map projection, and native fallback for the
 * Wayfinder live interactive world map. Testable headlessly without a running Paper server.
 */
public final class WayfinderMenu {

    public static final String MENU_ID = "wayfinder";
    public static final int WIDTH = 680;
    public static final int HEIGHT = 340;

    // Unified DialogTheme obsidian palette & tactical 4-accent RPG design tokens.
    public static final int RGB_BG = DialogTheme.BG;
    public static final int RGB_PANEL = 0x11151E;
    public static final int RGB_PANEL_ALT = 0x1A2030;
    public static final int RGB_ACCENT = DialogTheme.ACCENT_CYAN;
    public static final int RGB_ACCENT_SOFT = DialogTheme.ACCENT_CYAN_SOFT;
    public static final int RGB_LIVE = DialogTheme.ACCENT_GREEN;
    public static final int RGB_GOLD = DialogTheme.ACCENT_GOLD;
    public static final int RGB_GOLD_SOFT = DialogTheme.ACCENT_GOLD_SOFT;
    public static final int RGB_ALERT = DialogTheme.ACCENT_RED;
    /** Legacy public token kept for source compatibility; no longer used by Wayfinder chrome. */
    public static final int RGB_VIOLET = 0xA77BFF;
    public static final int RGB_TEXT = DialogTheme.TEXT_PRIMARY;
    public static final int RGB_SECONDARY = DialogTheme.TEXT_SECONDARY;
    public static final int RGB_MUTED = DialogTheme.TEXT_MUTED;
    public static final int RGB_DIM = DialogTheme.TEXT_DIM;
    public static final int RGB_VOID = TerrainSampler.VOID_RGB;

    // Map viewport geometry: 50 x 30 tiles at 6 px each = 300 x 180 px, dead-centered horizontally on 680 px.
    public static final int MAP_X = 190, MAP_Y = 72, TILE_SIZE = 6, MAP_COLS = 50, MAP_ROWS = 30;
    public static final int MAP_WIDTH = MAP_COLS * TILE_SIZE;
    public static final int MAP_HEIGHT = MAP_ROWS * TILE_SIZE;
    public static final int MAP_CENTER_X = MAP_X + MAP_WIDTH / 2;
    public static final int MAP_CENTER_Y = MAP_Y + MAP_HEIGHT / 2;

    public static final int SECTOR_COLS = 5, SECTOR_ROWS = 3;
    public static final int SECTOR_W = MAP_WIDTH / SECTOR_COLS; // 60 px
    public static final int SECTOR_H = MAP_HEIGHT / SECTOR_ROWS; // 60 px
    public static final int PAN_STEP = 16;
    public static final int MAX_VISIBLE_SLOTS = 6;

    // Sculpted panel & widget geometry (all standalone heights <= 222 <= 256).
    public static final int TOP_X = 8, TOP_Y = 8, TOP_W = 664, TOP_H = 28;
    public static final int SUB_Y = 41, SUB_H = 18;
    public static final int COMPASS_X = 182, COMPASS_W = 316;
    public static final int PANEL_Y = 64, PANEL_H = 222;
    public static final int LEFT_X = 8, LEFT_W = 166;
    public static final int FRAME_X = 182, FRAME_W = 316;
    public static final int RIGHT_X = 506, RIGHT_W = 166;
    public static final int BOTTOM_X = 8, BOTTOM_Y = 291, BOTTOM_W = 664, BOTTOM_H = 34;

    private static final int CLOSE_X = 643, CLOSE_Y = 12, CLOSE_W = 22, CLOSE_H = 20;
    private static final int BTN_SM_W = 34, BTN_SM_H = 20;
    private static final int BTN_MD_W = 72, BTN_MD_H = 20;
    private static final int SLOT_X = 16, SLOT_W = 150, SLOT_H = 24;
    private static final int[] SLOT_YS = {92, 119, 146, 173, 200, 227};

    private static final int TARGET_BAR_X = 520, TARGET_BAR_Y = 158;
    private static final int RIGHT_CLEAR_X = 624, RIGHT_CLEAR_Y = 152;
    private static final int RIGHT_BTN_LEFT_X = 514, RIGHT_BTN_RIGHT_X = 592;
    private static final int RIGHT_BTN_ROW1_Y = 200;
    private static final int RIGHT_BTN_ROW2_Y = 226;

    private static final int BOTTOM_BTN_Y = 298;
    private static final int[] PAN_XS = {40, 77, 114, 151, 188};
    private static final String[] PAN_ACTIONS = {"pan:n", "pan:s", "pan:e", "pan:w", "pan:center"};
    private static final String[] PAN_LABELS = {"N", "S", "E", "W", "CTR"};
    private static final String[] PAN_HITBOXES = {"wf_hit_pan_n", "wf_hit_pan_s", "wf_hit_pan_e", "wf_hit_pan_w", "wf_hit_pan_center"};
    private static final int[] ZOOM_XS = {264, 300, 336};
    private static final int[] ZOOM_VALUES = {1, 2, 4};
    private static final int VIEW_BTN_X = 410;

    private static final String[] COMPASS_8 = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final String[] YAW_ARROWS = {
        "wf_m_arrow_s", "wf_m_arrow_sw", "wf_m_arrow_w", "wf_m_arrow_nw",
        "wf_m_arrow_n", "wf_m_arrow_ne", "wf_m_arrow_e", "wf_m_arrow_se"
    };

    public enum TrackMode { NONE, SPAWN, PERSONAL, PLAYER, PIN }

    public enum ActionResult {
        NONE, PANNED, CENTERED, ZOOMED, VIEW_CHANGED, PINNED, TRACKED, CLEARED, WAYPOINT_SET, WAYPOINT_CLEARED, FEEDBACK
    }

    public record NearbyEntry(UUID uuid, String name, int x, int z, double distanceBlocks, String bearing) {}

    public record Snapshot(String realmTitle, String worldName, int playerX, int playerY, int playerZ, float yaw,
                           String biomeName, int onlineCount, int worldPlayerCount, int pingMs, long worldTimeTicks,
                           int spawnX, int spawnZ, WaypointStore.Waypoint personalWaypoint,
                           List<NearbyEntry> nearbyPlayers, int[] terrainTiles) {}

    public static final class Session {
        public int panX;
        public int panZ;
        public int zoom;
        public TerrainSampler.MapLayer mapLayer = TerrainSampler.MapLayer.RELIEF;
        public TrackMode trackMode = TrackMode.NONE;
        public UUID trackedPlayerId;
        public Integer pinX;
        public Integer pinZ;
        public String feedback = "";

        public Session() {
            this(2);
        }

        public Session(int zoom) {
            this.zoom = clampZoom(zoom);
        }
    }

    public WayfinderMenu() {}

    public Session newSession() {
        return new Session(2);
    }

    public Session newSession(int zoom) {
        return new Session(zoom);
    }

    public static int clampZoom(int zoom) {
        if (zoom >= 4) return 4;
        if (zoom >= 2) return 2;
        return 1;
    }

    private static int parseZoom(String raw) {
        if (raw == null) return -1;
        return switch (raw.trim()) {
            case "1" -> 1;
            case "2" -> 2;
            case "4" -> 4;
            default -> -1;
        };
    }

    public static void registerAssets(DialogEngine.AssetRegistrar reg) {
        // Hand-crafted sculpted pixel-art icon sheets.
        reg.iconSheet(WayfinderMenu.class, "/assets/wf_icons_16.png", 16, 16,
            "wf_ico_compass", "wf_radar_0", "wf_radar_1", "wf_radar_2", "wf_radar_3",
            "wf_ico_overworld", "wf_ico_nether", "wf_ico_end",
            "wf_ico_peaks", "wf_sig_good", "wf_sig_med", "wf_sig_low",
            "wf_ico_sun", "wf_ico_moon", "wf_ico_spawn", "wf_ico_beacon");

        reg.iconSheet(WayfinderMenu.class, "/assets/wf_markers_8.png", 8, 8,
            "wf_m_arrow_n", "wf_m_arrow_ne", "wf_m_arrow_e", "wf_m_arrow_se",
            "wf_m_arrow_s", "wf_m_arrow_sw", "wf_m_arrow_w", "wf_m_arrow_nw",
            "wf_pulse_0", "wf_pulse_1", "wf_pulse_2", "wf_pulse_3",
            "wf_m_waypoint", "wf_m_spawn", "wf_m_target", "wf_m_route_dot",
            "wf_m_close", "wf_m_player", "wf_m_dot", "wf_m_grid_cross");

        // Pre-baked sculpted dark-obsidian panels (every standalone height <= 222 <= 256).
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_topbar.png", "wf_topbar", TOP_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_subbar.png", "wf_subbar", SUB_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_compass_bar.png", "wf_compass_bar", SUB_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_left_panel.png", "wf_left_panel", PANEL_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_radar_empty.png", "wf_radar_empty", SLOT_YS[0]);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_map_frame.png", "wf_map_frame", PANEL_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_right_panel.png", "wf_right_panel", PANEL_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_bottom_bar.png", "wf_bottom_bar", BOTTOM_Y);

        // Sculpted idle & grayscale-lit tintable active buttons + active player card highlight.
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_btn_sm_idle.png", "wf_btn_sm_idle", RIGHT_CLEAR_Y, BOTTOM_BTN_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_btn_sm_active.png", "wf_btn_sm_active", RIGHT_CLEAR_Y, BOTTOM_BTN_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_btn_md_idle.png", "wf_btn_md_idle", RIGHT_BTN_ROW1_Y, RIGHT_BTN_ROW2_Y, BOTTOM_BTN_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_btn_md_active.png", "wf_btn_md_active", RIGHT_BTN_ROW1_Y, RIGHT_BTN_ROW2_Y, BOTTOM_BTN_Y);
        reg.standalonePng(WayfinderMenu.class, "/assets/wf_slot_active.png", "wf_slot_active", SLOT_YS);

        // Proximity meter bars in the Active Target telemetry card.
        reg.bars(TARGET_BAR_Y);

        // Icon rows: chrome strips + full map/panel vertical range.
        reg.iconYs(14, 18, 46, 262, 266, 304);
        reg.iconYRange(MAP_Y, MAP_Y + MAP_HEIGHT - 1);

        // Namespaced hitboxes (every single Wayfinder hitbox starts with wf_hit_).
        reg.hitbox("wf_hit_close", CLOSE_W, CLOSE_H, CLOSE_Y);

        for (int i = 0; i < PAN_XS.length; i++) reg.hitbox(PAN_HITBOXES[i], BTN_SM_W, BTN_SM_H, BOTTOM_BTN_Y);
        for (int z : ZOOM_VALUES) reg.hitbox("wf_hit_zoom_" + z, BTN_SM_W, BTN_SM_H, BOTTOM_BTN_Y);
        reg.hitbox("wf_hit_view_toggle", BTN_MD_W, BTN_MD_H, BOTTOM_BTN_Y);

        for (int r = 0; r < SECTOR_ROWS; r++) {
            for (int c = 0; c < SECTOR_COLS; c++) {
                reg.hitbox("wf_hit_sector_" + c + "_" + r, SECTOR_W, SECTOR_H, MAP_Y + r * SECTOR_H);
            }
        }

        for (int i = 0; i < SLOT_YS.length; i++) reg.hitbox("wf_hit_slot_" + i, SLOT_W, SLOT_H, SLOT_YS[i]);

        reg.hitbox("wf_hit_track_spawn", BTN_MD_W, BTN_MD_H, RIGHT_BTN_ROW1_Y);
        reg.hitbox("wf_hit_track_personal", BTN_MD_W, BTN_MD_H, RIGHT_BTN_ROW1_Y);
        reg.hitbox("wf_hit_track_clear", BTN_SM_W, BTN_SM_H, RIGHT_CLEAR_Y);
        reg.hitbox("wf_hit_waypoint_set", BTN_MD_W, BTN_MD_H, RIGHT_BTN_ROW2_Y);
        reg.hitbox("wf_hit_waypoint_clear", BTN_MD_W, BTN_MD_H, RIGHT_BTN_ROW2_Y);
    }

    // ---------------------------------------------------------------------
    // Formatting & projection helpers
    // ---------------------------------------------------------------------

    public static float headingDegrees(float yaw) {
        float h = (yaw + 180f) % 360f;
        if (h < 0f) h += 360f;
        return h;
    }

    public static String formatCompass(float yaw) {
        float h = headingDegrees(yaw);
        int idx = (int) Math.floor((h + 22.5f) / 45f) % 8;
        if (idx < 0) idx += 8;
        return COMPASS_8[idx];
    }

    public static String bearingFor(double dx, double dz) {
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        return formatCompass((float) yaw);
    }

    public static String arrowSpriteForYaw(float yaw) {
        int idx = Math.floorMod(Math.round(yaw / 45f), 8);
        return YAW_ARROWS[idx];
    }

    public static String arrowSpriteForBearing(String bearing, double dx, double dz) {
        if (bearing != null) {
            switch (bearing.trim().toUpperCase(Locale.ROOT)) {
                case "N": return "wf_m_arrow_n";
                case "NE": return "wf_m_arrow_ne";
                case "E": return "wf_m_arrow_e";
                case "SE": return "wf_m_arrow_se";
                case "S": return "wf_m_arrow_s";
                case "SW": return "wf_m_arrow_sw";
                case "W": return "wf_m_arrow_w";
                case "NW": return "wf_m_arrow_nw";
                default: break;
            }
        }
        double yaw = Math.toDegrees(Math.atan2(-dx, dz));
        return arrowSpriteForYaw((float) yaw);
    }

    public static String formatDistance(double blocks) {
        if (!Double.isFinite(blocks)) return "0 M";
        double b = Math.abs(blocks);
        if (b >= 1000.0d) return String.format(Locale.ROOT, "%.1f KM", b / 1000.0d);
        return Math.round(b) + " M";
    }

    public static String formatClock(long worldTimeTicks) {
        long t = Math.floorMod(worldTimeTicks, 24000L);
        long minutes = (t * 60L) / 1000L;
        int hour = (int) (((minutes / 60L) + 6L) % 24L);
        int minute = (int) (minutes % 60L);
        return String.format(Locale.ROOT, "%02d:%02d", hour, minute);
    }

    public static boolean isDaytime(long worldTimeTicks) {
        long t = Math.floorMod(worldTimeTicks, 24000L);
        return t < 12542L || t >= 23000L;
    }

    public static String signalSpriteForPing(int pingMs) {
        int ping = Math.max(0, pingMs);
        if (ping <= 80) return "wf_sig_good";
        if (ping <= 180) return "wf_sig_med";
        return "wf_sig_low";
    }

    public static String biomeIconFor(String worldName, String biomeName) {
        String w = worldName == null ? "" : worldName.toLowerCase(Locale.ROOT);
        String b = biomeName == null ? "" : biomeName.toLowerCase(Locale.ROOT);
        if (w.contains("nether") || b.contains("nether") || b.contains("crimson") || b.contains("warped")
            || b.contains("basalt") || b.contains("soul sand")) {
            return "wf_ico_nether";
        }
        if (w.contains("the_end") || w.endsWith("_end") || b.contains("end")) {
            return "wf_ico_end";
        }
        if (b.contains("peak") || b.contains("snow") || b.contains("frozen") || b.contains("ice") || b.contains("grove")) {
            return "wf_ico_peaks";
        }
        return "wf_ico_overworld";
    }

    public static int proximityBarLevel(double distanceBlocks) {
        if (!Double.isFinite(distanceBlocks) || distanceBlocks <= 0.0d) return 10;
        if (distanceBlocks <= 32.0d) return 10;
        // Logarithmic proximity lock meter: closer targets light more segments (1..10).
        double score = 10.0d - 2.1d * Math.log10(distanceBlocks / 24.0d);
        return Math.clamp((int) Math.round(score), 1, 10);
    }

    public static int worldToMapX(int worldX, int centerX, int zoom) {
        int z = clampZoom(zoom);
        return (int) Math.round(MAP_CENTER_X + ((double) (worldX - centerX) * TILE_SIZE) / z);
    }

    public static int worldToMapY(int worldZ, int centerZ, int zoom) {
        int z = clampZoom(zoom);
        return (int) Math.round(MAP_CENTER_Y + ((double) (worldZ - centerZ) * TILE_SIZE) / z);
    }

    public static int mapToWorldX(int px, int centerX, int zoom) {
        int z = clampZoom(zoom);
        return centerX + (int) Math.round(((double) (px - MAP_CENTER_X) * z) / TILE_SIZE);
    }

    public static int mapToWorldZ(int py, int centerZ, int zoom) {
        int z = clampZoom(zoom);
        return centerZ + (int) Math.round(((double) (py - MAP_CENTER_Y) * z) / TILE_SIZE);
    }

    public static int sectorToWorldX(int sectorCol, int centerX, int zoom) {
        int col = Math.clamp(sectorCol, 0, SECTOR_COLS - 1);
        double px = MAP_X + (col + 0.5d) * ((double) MAP_WIDTH / SECTOR_COLS);
        int z = clampZoom(zoom);
        return centerX + (int) Math.round(((px - MAP_CENTER_X) * z) / TILE_SIZE);
    }

    public static int sectorToWorldZ(int sectorRow, int centerZ, int zoom) {
        int row = Math.clamp(sectorRow, 0, SECTOR_ROWS - 1);
        double py = MAP_Y + (row + 0.5d) * ((double) MAP_HEIGHT / SECTOR_ROWS);
        int z = clampZoom(zoom);
        return centerZ + (int) Math.round(((py - MAP_CENTER_Y) * z) / TILE_SIZE);
    }

    private static int clampMapX(int px) {
        return Math.clamp(px, MAP_X + 6, MAP_X + MAP_WIDTH - 7);
    }

    private static int clampMapY(int py) {
        return Math.clamp(py, MAP_Y + 6, MAP_Y + MAP_HEIGHT - 7);
    }

    private static boolean insideMap(int px, int py) {
        return px >= MAP_X + 4 && px < MAP_X + MAP_WIDTH - 4 && py >= MAP_Y + 4 && py < MAP_Y + MAP_HEIGHT - 4;
    }

    private static TerrainSampler.MapLayer activeLayer(Session s) {
        return (s != null && s.mapLayer != null) ? s.mapLayer : TerrainSampler.MapLayer.RELIEF;
    }

    public static List<NearbyEntry> sortedNearby(Snapshot snap) {
        if (snap == null || snap.nearbyPlayers() == null || snap.nearbyPlayers().isEmpty()) return List.of();
        List<NearbyEntry> list = new ArrayList<>(snap.nearbyPlayers());
        list.sort(Comparator.comparingDouble(NearbyEntry::distanceBlocks)
            .thenComparing(e -> e.name() == null ? "" : e.name(), String.CASE_INSENSITIVE_ORDER)
            .thenComparing(e -> e.uuid() == null ? new UUID(0L, 0L) : e.uuid()));
        return list;
    }

    public static int[] targetWorld(Session s, Snapshot snap) {
        if (s == null || snap == null || s.trackMode == null) return null;
        return switch (s.trackMode) {
            case SPAWN -> new int[]{snap.spawnX(), snap.spawnZ()};
            case PERSONAL -> snap.personalWaypoint() == null ? null
                : new int[]{snap.personalWaypoint().x(), snap.personalWaypoint().z()};
            case PIN -> s.pinX == null || s.pinZ == null ? null : new int[]{s.pinX, s.pinZ};
            case PLAYER -> {
                if (s.trackedPlayerId == null) yield null;
                int[] found = null;
                for (NearbyEntry e : sortedNearby(snap)) {
                    if (e.uuid() != null && e.uuid().equals(s.trackedPlayerId)) {
                        found = new int[]{e.x(), e.z()};
                        break;
                    }
                }
                yield found;
            }
            case NONE -> null;
        };
    }

    // ---------------------------------------------------------------------
    // Rendering
    // ---------------------------------------------------------------------

    public PixelCanvas renderCanvas(dev.kowa.dialogapi.pack.SpriteAtlas atlas, Session s, Snapshot snap, long frameTick) {
        if (s == null) s = new Session();
        PixelCanvas canvas = new PixelCanvas(atlas, WIDTH, HEIGHT);
        int zoom = clampZoom(s.zoom);
        TerrainSampler.MapLayer layer = activeLayer(s);
        int centerX = snap.playerX() + s.panX;
        int centerZ = snap.playerZ() + s.panZ;
        List<NearbyEntry> nearby = sortedNearby(snap);
        int[] target = targetWorld(s, snap);

        // Sculpted obsidian panel architecture.
        canvas.drawSprite("wf_topbar", TOP_X, TOP_Y, 0xFFFFFF);
        canvas.drawSprite("wf_subbar", LEFT_X, SUB_Y, 0xFFFFFF);
        canvas.drawSprite("wf_compass_bar", COMPASS_X, SUB_Y, 0xFFFFFF);
        canvas.drawSprite("wf_subbar", RIGHT_X, SUB_Y, 0xFFFFFF);
        canvas.drawSprite("wf_left_panel", LEFT_X, PANEL_Y, 0xFFFFFF);
        canvas.drawSprite("wf_map_frame", FRAME_X, PANEL_Y, 0xFFFFFF);
        canvas.drawSprite("wf_right_panel", RIGHT_X, PANEL_Y, 0xFFFFFF);
        canvas.drawSprite("wf_bottom_bar", BOTTOM_X, BOTTOM_Y, 0xFFFFFF);

        drawTopBar(canvas, atlas, snap, frameTick);
        drawInstrumentRibbon(canvas, snap, nearby, frameTick);
        drawMapViewport(canvas, atlas, s, snap, nearby, target, centerX, centerZ, zoom, layer, frameTick);
        drawLeftPanel(canvas, atlas, s, snap, nearby, frameTick);
        drawRightPanel(canvas, atlas, s, snap, nearby, target, frameTick);
        drawBottomBar(canvas, atlas, s, snap, zoom, layer);

        // Subtle footer control hint.
        canvas.drawMicro("CLICK MAP SECTORS TO DROP PIN · CLICK PLAYER TO TRACK · /MAP WAYPOINT SET",
            WIDTH / 2, 330, RGB_MUTED, false, PixelCanvas.Align.CENTER);
        return canvas;
    }

    private static void drawTopBar(PixelCanvas canvas, dev.kowa.dialogapi.pack.SpriteAtlas atlas, Snapshot snap, long frameTick) {
        // Crest icon + bold realm title + rotating radar sweep.
        canvas.drawSprite("wf_ico_compass", 15, 14, 0xFFFFFF);
        String title = DialogFonts.truncate(Objects.toString(snap.realmTitle(), "WAYFINDER").trim().toUpperCase(Locale.ROOT), 104, true);
        if (title.isEmpty()) title = "WAYFINDER";
        canvas.drawText(title, 39, 18, RGB_TEXT, true, false, PixelCanvas.Align.LEFT);

        String topRadar = "wf_radar_" + DialogAnimations.frameIndex(frameTick, 4, 1, LoopMode.LOOP);
        canvas.drawSprite(topRadar, 148, 14, 0xFFFFFF);

        // Online & world telemetry bay.
        int liveDot = DialogAnimations.pulseColor(0x287A48, RGB_LIVE, frameTick, 12);
        String onlineNum = String.valueOf(Math.max(0, snap.onlineCount()));
        int w1 = 8 + 3 + DialogFonts.measure(onlineNum, true) + 4 + DialogFonts.measureMicro("ONLINE");
        int x1 = 180 + (104 - w1) / 2;
        canvas.drawSprite("wf_m_dot", x1, 18, liveDot);
        canvas.drawText(onlineNum, x1 + 11, 18, RGB_TEXT, true, false, PixelCanvas.Align.LEFT);
        canvas.drawMicro("ONLINE", x1 + 11 + DialogFonts.measure(onlineNum, true) + 4, 19, RGB_MUTED, false, PixelCanvas.Align.LEFT);

        String worldNum = String.valueOf(Math.max(0, snap.worldPlayerCount()));
        int w2 = DialogFonts.measure(worldNum, true) + 4 + DialogFonts.measureMicro("IN WORLD");
        int x2 = 286 + (110 - w2) / 2;
        canvas.drawText(worldNum, x2, 18, RGB_ACCENT, true, false, PixelCanvas.Align.LEFT);
        canvas.drawMicro("IN WORLD", x2 + DialogFonts.measure(worldNum, true) + 4, 19, RGB_MUTED, false, PixelCanvas.Align.LEFT);

        // Signal meter + ping bay.
        int ping = Math.max(0, snap.pingMs());
        int pingColor = ping <= 80 ? RGB_LIVE : (ping <= 180 ? RGB_GOLD : RGB_ALERT);
        int sigTint = ping > 180 ? DialogAnimations.pulseColor(0xA64B52, 0xFFFFFF, frameTick, 8) : 0xFFFFFF;
        String pingNum = String.valueOf(ping);
        int w3 = 16 + 5 + DialogFonts.measure(pingNum, true) + 3 + DialogFonts.measureMicro("MS");
        int x3 = 406 + (104 - w3) / 2;
        canvas.drawSprite(signalSpriteForPing(ping), x3, 14, sigTint);
        canvas.drawText(pingNum, x3 + 21, 18, pingColor, true, false, PixelCanvas.Align.LEFT);
        canvas.drawMicro("MS", x3 + 21 + DialogFonts.measure(pingNum, true) + 3, 19, RGB_MUTED, false, PixelCanvas.Align.LEFT);

        // World clock + day/night bay.
        boolean day = isDaytime(snap.worldTimeTicks());
        String clock = formatClock(snap.worldTimeTicks());
        String dayLabel = day ? "DAY" : "NIGHT";
        int w4 = 16 + 5 + DialogFonts.measure(clock, true) + 5 + DialogFonts.measureMicro(dayLabel);
        int x4 = 520 + (114 - w4) / 2;
        canvas.drawSprite(day ? "wf_ico_sun" : "wf_ico_moon", x4, 14, 0xFFFFFF);
        canvas.drawText(clock, x4 + 21, 18, RGB_TEXT, true, false, PixelCanvas.Align.LEFT);
        canvas.drawMicro(dayLabel, x4 + 21 + DialogFonts.measure(clock, true) + 5, 19, day ? RGB_GOLD : RGB_ACCENT_SOFT, false, PixelCanvas.Align.LEFT);

        // Crisp close button matching Oathbound & Welcome.
        canvas.drawSprite("wf_m_close", 650, 18, RGB_TEXT);
        canvas.addHitbox(atlas.get("wf_hit_close"), CLOSE_X, CLOSE_Y, "close", null);
    }

    private static void drawInstrumentRibbon(PixelCanvas canvas, Snapshot snap, List<NearbyEntry> nearby, long frameTick) {
        // Left sub-bar: live radar scanner telemetry.
        int scanDot = DialogAnimations.pulseColor(0x236782, RGB_ACCENT, frameTick, 14);
        canvas.drawSprite("wf_m_dot", 15, 46, scanDot);
        canvas.drawMicro("SECTOR RADAR", 26, 47, RGB_ACCENT, false, PixelCanvas.Align.LEFT);
        String nearBadge = nearby.isEmpty() ? "SOLO" : (nearby.size() + " NEAR");
        canvas.drawMicro(nearBadge, 166, 47, nearby.isEmpty() ? RGB_MUTED : RGB_LIVE, false, PixelCanvas.Align.RIGHT);

        // Center compass tape inside sculpted bezel.
        float heading = headingDegrees(snap.yaw());
        for (int i = 0; i < COMPASS_8.length; i++) {
            float delta = wrapDelta(i * 45f - heading);
            int px = MAP_CENTER_X + Math.round(delta * 1.45f);
            if (px < COMPASS_X + 18 || px > COMPASS_X + COMPASS_W - 18) continue;
            boolean cardinal = (i % 2 == 0);
            if (cardinal) {
                int col = i == 0 ? RGB_ALERT : RGB_TEXT;
                canvas.drawText(COMPASS_8[i], px, 46, col, true, false, PixelCanvas.Align.CENTER);
            } else {
                canvas.drawMicro(COMPASS_8[i], px, 47, RGB_MUTED, false, PixelCanvas.Align.CENTER);
            }
        }

        // Right sub-bar: heading degrees & elevation.
        String hdg = "HDG " + formatCompass(snap.yaw()) + " " + String.format(Locale.ROOT, "%03d", Math.round(heading) % 360);
        canvas.drawMicro(hdg, 515, 47, RGB_SECONDARY, false, PixelCanvas.Align.LEFT);
        canvas.drawMicro("ALT Y " + snap.playerY(), 664, 47, RGB_ACCENT, false, PixelCanvas.Align.RIGHT);
    }

    private static void drawMapViewport(PixelCanvas canvas, dev.kowa.dialogapi.pack.SpriteAtlas atlas, Session s,
                                        Snapshot snap, List<NearbyEntry> nearby, int[] target,
                                        int centerX, int centerZ, int zoom, TerrainSampler.MapLayer layer, long frameTick) {
        // Live topographic/biome terrain grid.
        int[] tiles = snap.terrainTiles();
        if (tiles == null || tiles.length < MAP_COLS * MAP_ROWS) {
            tiles = new int[MAP_COLS * MAP_ROWS];
            Arrays.fill(tiles, RGB_VOID);
        }
        canvas.drawTileGrid(MAP_X, MAP_Y, MAP_COLS, MAP_ROWS, TILE_SIZE, tiles);

        // Subtle tactical sector grid intersections (4x2 inner corners of the 5x3 sector grid).
        for (int r = 1; r < SECTOR_ROWS; r++) {
            int gy = MAP_Y + r * SECTOR_H;
            for (int c = 1; c < SECTOR_COLS; c++) {
                int gx = MAP_X + c * SECTOR_W;
                canvas.drawMarker("wf_m_grid_cross", gx, gy, 0xFFFFFF);
            }
        }

        // World spawn star landmark when visible in viewport.
        int spawnPx = worldToMapX(snap.spawnX(), centerX, zoom);
        int spawnPy = worldToMapY(snap.spawnZ(), centerZ, zoom);
        if (insideMap(spawnPx, spawnPy)) {
            canvas.drawMarker("wf_m_spawn", clampMapX(spawnPx), clampMapY(spawnPy), RGB_LIVE);
        }

        // Personal waypoint glowing diamond when in same world & visible in viewport.
        WaypointStore.Waypoint personal = snap.personalWaypoint();
        if (personal != null && sameWorld(personal.world(), snap.worldName())) {
            int wpPx = worldToMapX(personal.x(), centerX, zoom);
            int wpPy = worldToMapY(personal.z(), centerZ, zoom);
            if (insideMap(wpPx, wpPy)) {
                canvas.drawMarker("wf_m_waypoint", clampMapX(wpPx), clampMapY(wpPy), RGB_GOLD);
            }
        }

        // Nearby player blips visible inside viewport.
        for (NearbyEntry e : nearby) {
            int px = worldToMapX(e.x(), centerX, zoom);
            int py = worldToMapY(e.z(), centerZ, zoom);
            if (!insideMap(px, py)) continue;
            boolean tracked = s.trackMode == TrackMode.PLAYER && e.uuid() != null && e.uuid().equals(s.trackedPlayerId);
            canvas.drawMarker("wf_m_player", clampMapX(px), clampMapY(py), tracked ? RGB_GOLD : RGB_ACCENT_SOFT);
        }

        int playerPx = worldToMapX(snap.playerX(), centerX, zoom);
        int playerPy = worldToMapY(snap.playerZ(), centerZ, zoom);

        // Animated flowing route energy beads + pulsing target reticle.
        if (target != null) {
            int targetPx = worldToMapX(target[0], centerX, zoom);
            int targetPy = worldToMapY(target[1], centerZ, zoom);
            int sx = clampMapX(playerPx), sy = clampMapY(playerPy);
            int ex = clampMapX(targetPx), ey = clampMapY(targetPy);
            int primaryCol = targetAccentColor(s.trackMode);
            int pulseCol = DialogAnimations.pulseColor(primaryCol, targetPulseColor(s.trackMode), frameTick, 14);
            drawFlowingRoute(canvas, sx, sy, ex, ey, primaryCol, frameTick);

            String targetRing = "wf_pulse_" + DialogAnimations.frameIndex(frameTick, 4, 1, LoopMode.LOOP);
            canvas.drawMarker(targetRing, ex, ey, pulseCol);
            String targetIcon = switch (s.trackMode) {
                case PLAYER -> "wf_m_target";
                case SPAWN -> "wf_m_spawn";
                case PERSONAL, PIN, NONE -> "wf_m_waypoint";
            };
            canvas.drawMarker(targetIcon, ex, ey, pulseCol);
        }

        // Live self marker: expanding cyan radar ring + crisp bright-white directional arrow.
        int ppx = clampMapX(playerPx), ppy = clampMapY(playerPy);
        String playerRing = "wf_pulse_" + DialogAnimations.frameIndex(frameTick, 4, 1, LoopMode.LOOP);
        canvas.drawMarker(playerRing, ppx, ppy, DialogAnimations.pulseColor(RGB_ACCENT, 0xFFFFFF, frameTick, 16));
        canvas.drawMarker(arrowSpriteForYaw(snap.yaw()), ppx, ppy, 0xFFFFFF);

        // Clickable 5x3 sector hitboxes over the map.
        for (int r = 0; r < SECTOR_ROWS; r++) {
            for (int c = 0; c < SECTOR_COLS; c++) {
                canvas.addHitbox(atlas.get("wf_hit_sector_" + c + "_" + r),
                    MAP_X + c * SECTOR_W, MAP_Y + r * SECTOR_H, "sector:" + c + ":" + r, null);
            }
        }

        // Sculpted bottom telemetry strip inside wf_map_frame (y: 260..279).
        String coords = "X " + snap.playerX() + "  Y " + snap.playerY() + "  Z " + snap.playerZ();
        canvas.drawMicro(DialogFonts.truncate(coords, 154, false), 196, 267, RGB_TEXT, false, PixelCanvas.Align.LEFT);

        String hdgScale = formatCompass(snap.yaw()) + " · " + zoom + "X";
        canvas.drawMicro(hdgScale, 392, 267, RGB_SECONDARY, false, PixelCanvas.Align.CENTER);

        boolean biomeMode = layer == TerrainSampler.MapLayer.BIOME;
        int layerColor = biomeMode ? RGB_ACCENT : RGB_LIVE;
        String layerLbl = biomeMode ? "BIOME" : "RELIEF";
        int layerW = 8 + 3 + DialogFonts.measureMicro(layerLbl);
        int layerX = 428 + (61 - layerW) / 2;
        canvas.drawSprite("wf_m_dot", layerX, 266, layerColor);
        canvas.drawMicro(layerLbl, layerX + 11, 267, layerColor, false, PixelCanvas.Align.LEFT);
    }

    private static void drawFlowingRoute(PixelCanvas canvas, int sx, int sy, int ex, int ey, int baseColor, long frameTick) {
        double dx = ex - sx;
        double dy = ey - sy;
        double dist = Math.hypot(dx, dy);
        if (dist < 12.0d) return;

        double stepPx = 12.0d;
        double phase = (Math.floorMod(frameTick, 6L) / 6.0d) * stepPx;
        int waveIdx = (int) Math.floorMod(frameTick, 5L);
        int beadIdx = 0;
        for (double d = 8.0d + phase; d < dist - 7.0d; d += stepPx) {
            double t = d / dist;
            int px = clampMapX((int) Math.round(sx + dx * t));
            int py = clampMapY((int) Math.round(sy + dy * t));
            int col = (beadIdx % 5 == waveIdx) ? 0xFFF2CC : baseColor;
            canvas.drawMarker("wf_m_route_dot", px, py, col);
            beadIdx++;
        }
    }

    private static void drawLeftPanel(PixelCanvas canvas, dev.kowa.dialogapi.pack.SpriteAtlas atlas, Session s,
                                      Snapshot snap, List<NearbyEntry> nearby, long frameTick) {
        canvas.drawMicro("NEARBY PLAYERS", 18, 73, RGB_ACCENT, false, PixelCanvas.Align.LEFT);
        int shown = Math.min(MAX_VISIBLE_SLOTS, nearby.size());
        String countText = nearby.isEmpty() ? "0" : (shown + "/" + nearby.size());
        canvas.drawMicro(countText, 165, 73, RGB_MUTED, false, PixelCanvas.Align.RIGHT);

        if (nearby.isEmpty()) {
            // Sleek radar scanning console empty-state instead of bare dead space.
            canvas.drawSprite("wf_radar_empty", SLOT_X, SLOT_YS[0], 0xFFFFFF);
            String scopeRadar = "wf_radar_" + DialogAnimations.frameIndex(frameTick, 4, 1, LoopMode.LOOP);
            canvas.drawSprite(scopeRadar, 83, 142, 0xFFFFFF);
            int scanCol = DialogAnimations.pulseColor(RGB_ACCENT, RGB_ACCENT_SOFT, frameTick, 12);
            canvas.drawMicro("SCANNING SECTOR", 91, 206, scanCol, false, PixelCanvas.Align.CENTER);
            canvas.drawMicro("SOLO IN WORLD", 91, 219, RGB_SECONDARY, false, PixelCanvas.Align.CENTER);
            canvas.drawMicro("NO OTHER SIGNALS", 91, 232, RGB_MUTED, false, PixelCanvas.Align.CENTER);
        } else {
            for (int i = 0; i < SLOT_YS.length; i++) {
                int sy = SLOT_YS[i];
                if (i < shown) {
                    NearbyEntry e = nearby.get(i);
                    boolean tracked = s.trackMode == TrackMode.PLAYER && e.uuid() != null && e.uuid().equals(s.trackedPlayerId);
                    if (tracked) {
                        canvas.drawSprite("wf_slot_active", SLOT_X, sy, RGB_GOLD);
                    }
                    String arrow = arrowSpriteForBearing(e.bearing(), e.x() - snap.playerX(), e.z() - snap.playerZ());
                    canvas.drawSprite(arrow, 22, sy + 8, tracked ? RGB_GOLD : RGB_ACCENT_SOFT);
                    String name = DialogFonts.truncate(Objects.toString(e.name(), "?"), 76, tracked);
                    canvas.drawText(name, 34, sy + 4, tracked ? RGB_TEXT : RGB_SECONDARY, tracked, false, PixelCanvas.Align.LEFT);
                    canvas.drawText(formatDistance(e.distanceBlocks()), 160, sy + 4, tracked ? RGB_GOLD : RGB_MUTED, false, false, PixelCanvas.Align.RIGHT);

                    String sub = DialogFonts.truncate("X " + e.x() + " Z " + e.z(), 94, false);
                    canvas.drawMicro(sub, 34, sy + 14, tracked ? RGB_GOLD : RGB_MUTED, false, PixelCanvas.Align.LEFT);
                    String tag = tracked ? "▶ LOCK" : Objects.toString(e.bearing(), "");
                    canvas.drawMicro(tag, 160, sy + 14, tracked ? RGB_GOLD : RGB_MUTED, false, PixelCanvas.Align.RIGHT);
                } else {
                    canvas.drawMicro("STANDBY SLOT", 91, sy + 9, RGB_DIM, false, PixelCanvas.Align.CENTER);
                }
                canvas.addHitbox(atlas.get("wf_hit_slot_" + i), SLOT_X, sy, "track:slot:" + i, null);
            }
        }

        // Still bind slot hitboxes cleanly even when solo so allowedActions stays consistent.
        if (nearby.isEmpty()) {
            for (int i = 0; i < SLOT_YS.length; i++) {
                canvas.addHitbox(atlas.get("wf_hit_slot_" + i), SLOT_X, SLOT_YS[i], "track:slot:" + i, null);
            }
        }

        // Bottom radar-sweep status footer.
        String footerRadar = "wf_radar_" + DialogAnimations.frameIndex(frameTick + 2, 4, 1, LoopMode.LOOP);
        canvas.drawSprite(footerRadar, 19, 262, 0xFFFFFF);
        if (nearby.size() > shown) {
            canvas.drawMicro("+ " + (nearby.size() - shown) + " MORE IN WORLD", 39, 267, RGB_ACCENT, false, PixelCanvas.Align.LEFT);
        } else if (nearby.isEmpty()) {
            int sweepCol = DialogAnimations.pulseColor(RGB_ACCENT, RGB_LIVE, frameTick, 16);
            canvas.drawMicro("SWEEP ACTIVE", 39, 267, sweepCol, false, PixelCanvas.Align.LEFT);
        } else {
            canvas.drawMicro("CLICK SLOT TO TRACK", 39, 267, RGB_MUTED, false, PixelCanvas.Align.LEFT);
        }
    }

    private static void drawRightPanel(PixelCanvas canvas, dev.kowa.dialogapi.pack.SpriteAtlas atlas, Session s,
                                       Snapshot snap, List<NearbyEntry> nearby, int[] target, long frameTick) {
        // Section 1: REGION / BIOME.
        canvas.drawMicro("REGION / BIOME", 515, 72, RGB_ACCENT, false, PixelCanvas.Align.LEFT);
        String biomeRaw = Objects.toString(snap.biomeName(), "UNKNOWN").trim().toUpperCase(Locale.ROOT);
        if (biomeRaw.isEmpty()) biomeRaw = "UNKNOWN";
        String worldRaw = Objects.toString(snap.worldName(), "WORLD").trim().toUpperCase(Locale.ROOT);
        if (worldRaw.isEmpty()) worldRaw = "WORLD";

        canvas.drawSprite(biomeIconFor(worldRaw, biomeRaw), 520, 87, 0xFFFFFF);
        canvas.drawText(DialogFonts.truncate(biomeRaw, 114, true), 542, 86, RGB_TEXT, true, false, PixelCanvas.Align.LEFT);
        canvas.drawMicro(DialogFonts.truncate(worldRaw, 114, false), 542, 97, RGB_MUTED, false, PixelCanvas.Align.LEFT);

        // Section 2: ACTIVE TARGET telemetry card.
        canvas.drawMicro("ACTIVE TARGET", 515, 119, RGB_ACCENT, false, PixelCanvas.Align.LEFT);
        boolean hasTarget = target != null;
        canvas.drawMicro(hasTarget ? "▶ LOCKED" : "IDLE", 663, 119, hasTarget ? RGB_GOLD : RGB_DIM, false, PixelCanvas.Align.RIGHT);

        if (hasTarget) {
            int accent = targetAccentColor(s.trackMode);
            String icon = switch (s.trackMode) {
                case PLAYER -> "wf_m_target";
                case SPAWN -> "wf_m_spawn";
                case PERSONAL, PIN, NONE -> "wf_m_waypoint";
            };
            canvas.drawSprite(icon, 520, 132, accent);
            String targetLabel = targetLabel(s, snap, nearby, target);
            canvas.drawText(DialogFonts.truncate(targetLabel, 124, true), 532, 132, RGB_TEXT, true, false, PixelCanvas.Align.LEFT);

            double dist = Math.hypot(target[0] - snap.playerX(), target[1] - snap.playerZ());
            String bearing = bearingFor(target[0] - snap.playerX(), target[1] - snap.playerZ());
            canvas.drawMicro(formatDistance(dist) + " · " + bearing, 520, 143, RGB_GOLD, false, PixelCanvas.Align.LEFT);
            String tCoords = DialogFonts.truncate("X " + target[0] + " Z " + target[1], 68, false);
            canvas.drawMicro(tCoords, 658, 143, RGB_MUTED, false, PixelCanvas.Align.RIGHT);

            int prox = proximityBarLevel(dist);
            int barCol = DialogAnimations.pulseColor(accent, RGB_GOLD, frameTick, 18);
            canvas.drawBar(TARGET_BAR_X, TARGET_BAR_Y, prox, 10, barCol);
        } else {
            canvas.drawMicro("NO ACTIVE TARGET", 589, 134, RGB_MUTED, false, PixelCanvas.Align.CENTER);
            canvas.drawMicro("CLICK MAP OR PLAYER", 589, 143, RGB_DIM, false, PixelCanvas.Align.CENTER);
        }

        // Clear target button tucked cleanly inside bottom-right of Target card.
        if (hasTarget) {
            canvas.drawSprite("wf_btn_sm_active", RIGHT_CLEAR_X, RIGHT_CLEAR_Y, RGB_ALERT);
            canvas.drawMicro("CLR", RIGHT_CLEAR_X + BTN_SM_W / 2, RIGHT_CLEAR_Y + 7, RGB_TEXT, false, PixelCanvas.Align.CENTER);
        } else {
            canvas.drawSprite("wf_btn_sm_idle", RIGHT_CLEAR_X, RIGHT_CLEAR_Y, 0xFFFFFF);
            canvas.drawMicro("CLR", RIGHT_CLEAR_X + BTN_SM_W / 2, RIGHT_CLEAR_Y + 7, RGB_DIM, false, PixelCanvas.Align.CENTER);
        }
        canvas.addHitbox(atlas.get("wf_hit_track_clear"), RIGHT_CLEAR_X, RIGHT_CLEAR_Y, "track:clear", null);

        // Section 3: WAYPOINT ACTIONS (symmetric 2x2 sculpted button bays).
        canvas.drawMicro("WAYPOINT ACTIONS", 515, 189, RGB_ACCENT, false, PixelCanvas.Align.LEFT);
        boolean spawnActive = s.trackMode == TrackMode.SPAWN;
        boolean personalActive = s.trackMode == TrackMode.PERSONAL;
        boolean hasPersonal = snap.personalWaypoint() != null;

        canvas.drawSprite(spawnActive ? "wf_btn_md_active" : "wf_btn_md_idle", RIGHT_BTN_LEFT_X, RIGHT_BTN_ROW1_Y, spawnActive ? RGB_LIVE : 0xFFFFFF);
        String spawnLbl = spawnActive ? "▶ SPAWN" : "SPAWN";
        int spawnW = 8 + 3 + DialogFonts.measureMicro(spawnLbl);
        int spawnX = RIGHT_BTN_LEFT_X + (BTN_MD_W - spawnW) / 2;
        canvas.drawSprite("wf_m_spawn", spawnX, RIGHT_BTN_ROW1_Y + 6, spawnActive ? RGB_TEXT : RGB_LIVE);
        canvas.drawMicro(spawnLbl, spawnX + 11, RIGHT_BTN_ROW1_Y + 7, spawnActive ? RGB_TEXT : RGB_SECONDARY, false, PixelCanvas.Align.LEFT);
        canvas.addHitbox(atlas.get("wf_hit_track_spawn"), RIGHT_BTN_LEFT_X, RIGHT_BTN_ROW1_Y, "track:spawn", null);

        canvas.drawSprite(personalActive ? "wf_btn_md_active" : "wf_btn_md_idle", RIGHT_BTN_RIGHT_X, RIGHT_BTN_ROW1_Y, personalActive ? RGB_GOLD : 0xFFFFFF);
        String persLbl = personalActive ? "▶ PERSONAL" : "PERSONAL";
        int persW = 8 + 3 + DialogFonts.measureMicro(persLbl);
        int persX = RIGHT_BTN_RIGHT_X + (BTN_MD_W - persW) / 2;
        canvas.drawSprite("wf_m_waypoint", persX, RIGHT_BTN_ROW1_Y + 6, personalActive ? RGB_TEXT : (hasPersonal ? RGB_GOLD : RGB_DIM));
        canvas.drawMicro(persLbl, persX + 11, RIGHT_BTN_ROW1_Y + 7, personalActive ? RGB_TEXT : (hasPersonal ? RGB_SECONDARY : RGB_DIM), false, PixelCanvas.Align.LEFT);
        canvas.addHitbox(atlas.get("wf_hit_track_personal"), RIGHT_BTN_RIGHT_X, RIGHT_BTN_ROW1_Y, "track:personal", null);

        canvas.drawSprite("wf_btn_md_idle", RIGHT_BTN_LEFT_X, RIGHT_BTN_ROW2_Y, 0xFFFFFF);
        canvas.drawMicro("+ SET WP", RIGHT_BTN_LEFT_X + BTN_MD_W / 2, RIGHT_BTN_ROW2_Y + 7, RGB_ACCENT, false, PixelCanvas.Align.CENTER);
        canvas.addHitbox(atlas.get("wf_hit_waypoint_set"), RIGHT_BTN_LEFT_X, RIGHT_BTN_ROW2_Y, "waypoint:set", null);

        canvas.drawSprite("wf_btn_md_idle", RIGHT_BTN_RIGHT_X, RIGHT_BTN_ROW2_Y, 0xFFFFFF);
        canvas.drawMicro("CLEAR WP", RIGHT_BTN_RIGHT_X + BTN_MD_W / 2, RIGHT_BTN_ROW2_Y + 7, hasPersonal ? RGB_ALERT : RGB_DIM, false, PixelCanvas.Align.CENTER);
        canvas.addHitbox(atlas.get("wf_hit_waypoint_clear"), RIGHT_BTN_RIGHT_X, RIGHT_BTN_ROW2_Y, "waypoint:clear", null);

        // Section 4: Personal waypoint crystal badge footer.
        canvas.drawSprite("wf_ico_beacon", 518, 262, hasPersonal ? 0xFFFFFF : RGB_DIM);
        if (hasPersonal) {
            WaypointStore.Waypoint wp = snap.personalWaypoint();
            canvas.drawMicro(DialogFonts.truncate(wp.name(), 120, false), 538, 263, RGB_TEXT, false, PixelCanvas.Align.LEFT);
            String wpCoords = DialogFonts.truncate("X " + wp.x() + " Y " + wp.y() + " Z " + wp.z(), 120, false);
            canvas.drawMicro(wpCoords, 538, 271, RGB_MUTED, false, PixelCanvas.Align.LEFT);
        } else {
            canvas.drawMicro("NO PERSONAL WP", 538, 267, RGB_DIM, false, PixelCanvas.Align.LEFT);
        }
    }

    private static void drawBottomBar(PixelCanvas canvas, dev.kowa.dialogapi.pack.SpriteAtlas atlas, Session s,
                                      Snapshot snap, int zoom, TerrainSampler.MapLayer layer) {
        // Bay 1: PAN cluster.
        canvas.drawMicro("PAN", 19, 305, RGB_MUTED, false, PixelCanvas.Align.LEFT);
        boolean panned = s.panX != 0 || s.panZ != 0;
        for (int i = 0; i < PAN_XS.length; i++) {
            int x = PAN_XS[i];
            boolean isCenter = i == 4;
            boolean centerHighlight = (isCenter && panned);
            canvas.drawSprite(centerHighlight ? "wf_btn_sm_active" : "wf_btn_sm_idle", x, BOTTOM_BTN_Y, centerHighlight ? RGB_GOLD : 0xFFFFFF);
            int panLabelCol = centerHighlight ? RGB_TEXT : (isCenter ? RGB_DIM : RGB_SECONDARY);
            canvas.drawMicro(PAN_LABELS[i], x + BTN_SM_W / 2, 305, panLabelCol, false, PixelCanvas.Align.CENTER);
            canvas.addHitbox(atlas.get(PAN_HITBOXES[i]), x, BOTTOM_BTN_Y, PAN_ACTIONS[i], null);
        }

        // Bay 2: ZOOM segmented control.
        canvas.drawMicro("ZOOM", 237, 305, RGB_MUTED, false, PixelCanvas.Align.LEFT);
        for (int i = 0; i < ZOOM_VALUES.length; i++) {
            int z = ZOOM_VALUES[i];
            int x = ZOOM_XS[i];
            boolean active = zoom == z;
            canvas.drawSprite(active ? "wf_btn_sm_active" : "wf_btn_sm_idle", x, BOTTOM_BTN_Y, active ? RGB_ACCENT : 0xFFFFFF);
            String zoomLbl = (active ? "▶" : "") + z + "X";
            canvas.drawMicro(zoomLbl, x + BTN_SM_W / 2, 305, active ? RGB_TEXT : RGB_MUTED, false, PixelCanvas.Align.CENTER);
            canvas.addHitbox(atlas.get("wf_hit_zoom_" + z), x, BOTTOM_BTN_Y, "zoom:" + z, null);
        }

        // Bay 3: VIEW mode toggle (RELIEF / BIOME).
        canvas.drawMicro("VIEW", 385, 305, RGB_MUTED, false, PixelCanvas.Align.LEFT);
        boolean biomeMode = layer == TerrainSampler.MapLayer.BIOME;
        int modeCol = biomeMode ? RGB_ACCENT : RGB_LIVE;
        String modeLabel = biomeMode ? "BIOME" : "RELIEF";
        int modeTotalW = 10 + DialogFonts.measureMicro(modeLabel);
        int modeStartX = VIEW_BTN_X + (BTN_MD_W - modeTotalW) / 2;
        canvas.drawSprite("wf_btn_md_active", VIEW_BTN_X, BOTTOM_BTN_Y, modeCol);
        canvas.drawSprite("wf_m_dot", modeStartX, 304, RGB_TEXT);
        canvas.drawMicro(modeLabel, modeStartX + 10, 305, RGB_TEXT, false, PixelCanvas.Align.LEFT);
        canvas.addHitbox(atlas.get("wf_hit_view_toggle"), VIEW_BTN_X, BOTTOM_BTN_Y, "view:toggle", null);

        // Bay 4: Live telemetry & feedback readout.
        boolean hasFeedback = s.feedback != null && !s.feedback.isBlank();
        canvas.drawMicro(hasFeedback ? "STATUS" : "TELEMETRY", 500, 299, hasFeedback ? RGB_ACCENT : RGB_MUTED, false, PixelCanvas.Align.LEFT);
        String panTag = panned ? ("PAN " + (s.panX >= 0 ? "+" : "") + s.panX + "," + (s.panZ >= 0 ? "+" : "") + s.panZ) : "CENTERED";
        canvas.drawMicro(DialogFonts.truncate(panTag, 76, false), 659, 299, panned ? RGB_GOLD : RGB_LIVE, false, PixelCanvas.Align.RIGHT);

        String readout = hasFeedback ? s.feedback : ("X " + snap.playerX() + " Y " + snap.playerY() + " Z " + snap.playerZ());
        canvas.drawMicro(DialogFonts.truncate(readout, 158, false), 500, 309, hasFeedback ? RGB_TEXT : RGB_SECONDARY, false, PixelCanvas.Align.LEFT);
    }

    private static float wrapDelta(float degrees) {
        float d = degrees % 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    private static boolean sameWorld(String a, String b) {
        if (a == null || b == null) return true;
        return a.trim().equalsIgnoreCase(b.trim());
    }

    private static int targetAccentColor(TrackMode mode) {
        if (mode == null) return RGB_GOLD;
        return switch (mode) {
            case SPAWN -> RGB_LIVE;
            case PERSONAL -> RGB_GOLD;
            case PLAYER, PIN, NONE -> RGB_GOLD;
        };
    }

    private static int targetPulseColor(TrackMode mode) {
        if (mode == null) return RGB_GOLD_SOFT;
        return switch (mode) {
            case SPAWN, PLAYER, PIN, NONE -> 0xFFFFFF;
            case PERSONAL -> RGB_GOLD_SOFT;
        };
    }

    private static String targetLabel(Session s, Snapshot snap, List<NearbyEntry> nearby, int[] target) {
        if (s.trackMode == null) return "TARGET";
        return switch (s.trackMode) {
            case SPAWN -> "WORLD SPAWN";
            case PERSONAL -> snap.personalWaypoint() != null && snap.personalWaypoint().name() != null
                ? "WP " + snap.personalWaypoint().name() : "PERSONAL WP";
            case PIN -> "MAP PIN";
            case PLAYER -> {
                if (s.trackedPlayerId != null) {
                    for (NearbyEntry e : nearby) {
                        if (e.uuid() != null && e.uuid().equals(s.trackedPlayerId) && e.name() != null) yield e.name();
                    }
                }
                yield "TRACKED PLAYER";
            }
            case NONE -> "NO ACTIVE TARGET";
        };
    }

    // ---------------------------------------------------------------------
    // Pure state reducer
    // ---------------------------------------------------------------------

    public ActionResult applyAction(Session s, String action, Snapshot snap) {
        if (s == null || action == null) return ActionResult.NONE;
        String a = action.trim();
        if (a.isEmpty()) return ActionResult.NONE;

        if (a.startsWith("pan:")) {
            switch (a.substring(4).toLowerCase(Locale.ROOT)) {
                case "n" -> { s.panZ -= PAN_STEP; s.feedback = "PANNED NORTH"; return ActionResult.PANNED; }
                case "s" -> { s.panZ += PAN_STEP; s.feedback = "PANNED SOUTH"; return ActionResult.PANNED; }
                case "e" -> { s.panX += PAN_STEP; s.feedback = "PANNED EAST"; return ActionResult.PANNED; }
                case "w" -> { s.panX -= PAN_STEP; s.feedback = "PANNED WEST"; return ActionResult.PANNED; }
                case "center" -> { s.panX = 0; s.panZ = 0; s.feedback = "CENTERED ON PLAYER"; return ActionResult.CENTERED; }
                default -> { return ActionResult.NONE; }
            }
        }
        if (a.startsWith("zoom:")) {
            int z = parseZoom(a.substring(5));
            if (z < 0) return ActionResult.NONE;
            s.zoom = z;
            s.feedback = "ZOOM " + z + "X";
            return ActionResult.ZOOMED;
        }
        if (a.startsWith("view:")) {
            String mode = a.substring(5).trim().toLowerCase(Locale.ROOT);
            TerrainSampler.MapLayer next = switch (mode) {
                case "toggle" -> activeLayer(s) == TerrainSampler.MapLayer.RELIEF
                    ? TerrainSampler.MapLayer.BIOME
                    : TerrainSampler.MapLayer.RELIEF;
                case "relief" -> TerrainSampler.MapLayer.RELIEF;
                case "biome" -> TerrainSampler.MapLayer.BIOME;
                default -> null;
            };
            if (next == null) return ActionResult.NONE;
            s.mapLayer = next;
            s.feedback = "LAYER " + next.name();
            return ActionResult.VIEW_CHANGED;
        }
        if (a.startsWith("sector:")) {
            if (snap == null) return ActionResult.NONE;
            String[] parts = a.substring(7).split(":");
            if (parts.length != 2) return ActionResult.NONE;
            int sc, sr;
            try {
                sc = Integer.parseInt(parts[0].trim());
                sr = Integer.parseInt(parts[1].trim());
            } catch (NumberFormatException ex) {
                return ActionResult.NONE;
            }
            if (sc < 0 || sc >= SECTOR_COLS || sr < 0 || sr >= SECTOR_ROWS) return ActionResult.NONE;
            int centerX = snap.playerX() + s.panX;
            int centerZ = snap.playerZ() + s.panZ;
            int wx = sectorToWorldX(sc, centerX, clampZoom(s.zoom));
            int wz = sectorToWorldZ(sr, centerZ, clampZoom(s.zoom));
            s.pinX = wx;
            s.pinZ = wz;
            s.trackMode = TrackMode.PIN;
            s.trackedPlayerId = null;
            s.feedback = "PIN X " + wx + " Z " + wz;
            return ActionResult.PINNED;
        }
        if (a.startsWith("track:slot:")) {
            if (snap == null) return ActionResult.NONE;
            int idx;
            try {
                idx = Integer.parseInt(a.substring("track:slot:".length()).trim());
            } catch (NumberFormatException ex) {
                return ActionResult.NONE;
            }
            List<NearbyEntry> sorted = sortedNearby(snap);
            if (idx < 0 || idx >= sorted.size()) return ActionResult.NONE;
            NearbyEntry e = sorted.get(idx);
            s.trackMode = TrackMode.PLAYER;
            s.trackedPlayerId = e.uuid();
            s.pinX = null;
            s.pinZ = null;
            s.feedback = "TRACKING " + DialogFonts.truncate(Objects.toString(e.name(), "PLAYER"), 60, false);
            return ActionResult.TRACKED;
        }
        if ("track:spawn".equals(a)) {
            s.trackMode = TrackMode.SPAWN;
            s.trackedPlayerId = null;
            s.feedback = "TRACKING WORLD SPAWN";
            return ActionResult.TRACKED;
        }
        if ("track:personal".equals(a)) {
            if (snap == null || snap.personalWaypoint() == null) {
                s.feedback = "NO PERSONAL WAYPOINT SET";
                return ActionResult.FEEDBACK;
            }
            s.trackMode = TrackMode.PERSONAL;
            s.trackedPlayerId = null;
            s.feedback = "TRACKING WP " + snap.personalWaypoint().name();
            return ActionResult.TRACKED;
        }
        if ("track:clear".equals(a)) {
            s.trackMode = TrackMode.NONE;
            s.trackedPlayerId = null;
            s.pinX = null;
            s.pinZ = null;
            s.feedback = "TRACKING CLEARED";
            return ActionResult.CLEARED;
        }
        if ("waypoint:set".equals(a)) {
            s.feedback = "PERSONAL WAYPOINT SAVED";
            return ActionResult.WAYPOINT_SET;
        }
        if ("waypoint:clear".equals(a)) {
            s.feedback = "PERSONAL WAYPOINT CLEARED";
            if (s.trackMode == TrackMode.PERSONAL) {
                s.trackMode = TrackMode.NONE;
                s.trackedPlayerId = null;
            }
            return ActionResult.WAYPOINT_CLEARED;
        }
        return ActionResult.NONE;
    }

    // ---------------------------------------------------------------------
    // Native multiAction fallback (used when the resource pack is declined)
    // ---------------------------------------------------------------------

    public Dialog buildNativeFallback(Session s, Snapshot snap) {
        if (s == null) s = new Session();
        String realm = snap == null ? "WAYFINDER" : Objects.toString(snap.realmTitle(), "WAYFINDER").trim();
        if (realm.isEmpty()) realm = "WAYFINDER";
        String title = realm.toUpperCase(Locale.ROOT) + " - LIVE MAP";
        TerrainSampler.MapLayer layer = activeLayer(s);

        Component body;
        if (snap == null) {
            body = Component.text("Live map data unavailable.", NamedTextColor.GRAY);
        } else {
            List<NearbyEntry> nearby = sortedNearby(snap);
            int[] target = targetWorld(s, snap);
            StringBuilder sb = new StringBuilder();
            sb.append("Coordinates: X ").append(snap.playerX()).append("  Y ").append(snap.playerY())
                .append("  Z ").append(snap.playerZ()).append('\n');
            sb.append("World: ").append(Objects.toString(snap.worldName(), "WORLD"))
                .append("  Biome: ").append(Objects.toString(snap.biomeName(), "UNKNOWN")).append('\n');
            sb.append("Zoom: ").append(clampZoom(s.zoom)).append("X  Layer: ").append(layer.name())
                .append("  Pan: ").append(s.panX).append(", ").append(s.panZ).append('\n');
            if (target != null) {
                double dist = Math.hypot(target[0] - snap.playerX(), target[1] - snap.playerZ());
                sb.append("Target: ").append(targetLabel(s, snap, nearby, target)).append("  ")
                    .append(formatDistance(dist)).append(' ').append(bearingFor(target[0] - snap.playerX(), target[1] - snap.playerZ())).append('\n');
            } else {
                sb.append("Target: None\n");
            }
            if (snap.personalWaypoint() != null) {
                WaypointStore.Waypoint wp = snap.personalWaypoint();
                sb.append("Personal WP: ").append(wp.name()).append(" (X ").append(wp.x())
                    .append(" Y ").append(wp.y()).append(" Z ").append(wp.z()).append(")\n");
            } else {
                sb.append("Personal WP: None\n");
            }
            sb.append("Nearby players (").append(nearby.size()).append("): ");
            if (nearby.isEmpty()) {
                sb.append("solo in world");
            } else {
                int limit = Math.min(5, nearby.size());
                for (int i = 0; i < limit; i++) {
                    if (i > 0) sb.append(", ");
                    NearbyEntry e = nearby.get(i);
                    sb.append(Objects.toString(e.name(), "?")).append(' ')
                        .append(formatDistance(e.distanceBlocks())).append(' ')
                        .append(Objects.toString(e.bearing(), ""));
                }
                if (nearby.size() > limit) sb.append(", +").append(nearby.size() - limit).append(" more");
            }
            if (s.feedback != null && !s.feedback.isBlank()) sb.append('\n').append(s.feedback);
            body = Component.text(sb.toString(), NamedTextColor.GRAY);
        }

        List<ActionButton> buttons = new ArrayList<>();
        int activeZoom = clampZoom(s.zoom);
        for (int z : ZOOM_VALUES) {
            boolean active = activeZoom == z;
            Component zoomLabel = Component.text((active ? "> " : "") + z + "X", TextColor.color(active ? RGB_ACCENT : RGB_MUTED));
            if (active) zoomLabel = zoomLabel.decorate(TextDecoration.BOLD);
            buttons.add(btn(zoomLabel, 140, "zoom:" + z));
        }
        buttons.add(btn(Component.text("VIEW: " + layer.name(), TextColor.color(layer == TerrainSampler.MapLayer.BIOME ? RGB_ACCENT : RGB_LIVE), TextDecoration.BOLD), 140, "view:toggle"));
        buttons.add(btn(Component.text("SPAWN", TextColor.color(RGB_TEXT)), 140, "track:spawn"));
        buttons.add(btn(Component.text("PERSONAL", TextColor.color(RGB_TEXT)), 140, "track:personal"));
        buttons.add(btn(Component.text("CLEAR TRACK", TextColor.color(RGB_ALERT)), 140, "track:clear"));
        buttons.add(btn(Component.text("SET WP", TextColor.color(RGB_ACCENT)), 140, "waypoint:set"));
        buttons.add(btn(Component.text("CLEAR WP", TextColor.color(RGB_ALERT)), 140, "waypoint:clear"));

        DialogBase base = DialogBase.builder(Component.text(title, TextColor.color(RGB_ACCENT), TextDecoration.BOLD))
            .canCloseWithEscape(true).pause(false)
            .afterAction(DialogBase.DialogAfterAction.NONE)
            .body(List.of(DialogBody.plainMessage(body, 320)))
            .build();
        ActionButton close = btn(Component.text("Close"), 120, "close");
        return Dialog.create(f -> f.empty().base(base)
            .type(DialogType.multiAction(buttons).columns(2).exitAction(close).build()));
    }

    private static ActionButton btn(Component label, int width, String action) {
        return ActionButton.builder(label).width(width)
            .action(DialogAction.customClick(PixelCanvas.CLICK_ACTION_KEY, PixelCanvas.actionTag(action)))
            .build();
    }
}
