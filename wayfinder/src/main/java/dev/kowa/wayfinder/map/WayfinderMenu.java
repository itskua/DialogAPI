package dev.kowa.wayfinder.map;

import dev.kowa.dialogapi.animation.DialogAnimations;
import dev.kowa.dialogapi.animation.DialogAnimations.LoopMode;
import dev.kowa.dialogapi.api.DialogEngine;
import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.pack.DialogFonts;
import dev.kowa.dialogapi.pack.PackIO;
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

    // Dark-slate tactical palette.
    public static final int RGB_BG = 0x0B0D12;
    public static final int RGB_PANEL = 0x11141C;
    public static final int RGB_PANEL_ALT = 0x1A2030;
    public static final int RGB_ACCENT = 0x4CC9F0;
    public static final int RGB_LIVE = 0x52D17B;
    public static final int RGB_GOLD = 0xF4CE6A;
    public static final int RGB_ALERT = 0xF25F5C;
    public static final int RGB_TEXT = 0xE6EDF7;
    public static final int RGB_MUTED = 0x9AA6C0;
    public static final int RGB_DIM = 0x5A667F;
    public static final int RGB_VOID = 0x131722;

    // Map viewport geometry: 50 x 34 tiles at 6 px each = 300 x 204 px.
    public static final int MAP_X = 186, MAP_Y = 66, TILE_SIZE = 6, MAP_COLS = 50, MAP_ROWS = 34;
    public static final int MAP_WIDTH = MAP_COLS * TILE_SIZE;
    public static final int MAP_HEIGHT = MAP_ROWS * TILE_SIZE;
    public static final int MAP_CENTER_X = MAP_X + MAP_WIDTH / 2;
    public static final int MAP_CENTER_Y = MAP_Y + MAP_HEIGHT / 2;

    public static final int SECTOR_COLS = 5, SECTOR_ROWS = 3;
    public static final int SECTOR_W = MAP_WIDTH / SECTOR_COLS;
    public static final int SECTOR_H = MAP_HEIGHT / SECTOR_ROWS;
    public static final int PAN_STEP = 16;

    // Panel / widget geometry.
    private static final int TOP_X = 4, TOP_Y = 4, TOP_W = 672, TOP_H = 28;
    private static final int FRAME_X = 181, FRAME_Y = 61, FRAME_W = 310, FRAME_H = 214;
    private static final int LEFT_X = 8, LEFT_Y = 66, LEFT_W = 170, LEFT_H = 204;
    private static final int RIGHT_X = 494, RIGHT_Y = 66, RIGHT_W = 178, RIGHT_H = 204;
    private static final int BOTTOM_X = 4, BOTTOM_Y = 276, BOTTOM_W = 672, BOTTOM_H = 58;
    private static final int BTN_SM_W = 44, BTN_SM_H = 22;
    private static final int BTN_MD_W = 76, BTN_MD_H = 22;
    private static final int PILL_W = 160, PILL_H = 20;
    private static final int SLOT_Y0 = 94, SLOT_STEP = 22;
    private static final int BOTTOM_BTN_Y = 284;
    private static final int COMPASS_TICK_Y = 38, COMPASS_LABEL_Y = 48;
    private static final int RIGHT_BTN_ROW1_Y = 127;
    private static final int RIGHT_TARGET_PILL_Y = 168;
    private static final int RIGHT_CLEAR_Y = 206;
    private static final int RIGHT_BTN_ROW2_Y = 232;

    private static final int[] SLOT_YS = {94, 116, 138, 160, 182, 204, 226};
    private static final int[] PAN_XS = {12, 60, 108, 156, 204};
    private static final String[] PAN_ACTIONS = {"pan:n", "pan:s", "pan:e", "pan:w", "pan:center"};
    private static final String[] PAN_LABELS = {"N", "S", "E", "W", "CTR"};
    private static final String[] PAN_HITBOXES = {"wf_hit_pan_n", "wf_hit_pan_s", "wf_hit_pan_e", "wf_hit_pan_w", "wf_hit_pan_center"};
    private static final int[] ZOOM_XS = {260, 308, 356};
    private static final int[] ZOOM_VALUES = {1, 2, 4};

    private static final String[] COMPASS_8 = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
    private static final String[] YAW_ARROWS = {
        "ico_arrow_s", "ico_arrow_sw", "ico_arrow_w", "ico_arrow_nw",
        "ico_arrow_n", "ico_arrow_ne", "ico_arrow_e", "ico_arrow_se"
    };

    public enum TrackMode { NONE, SPAWN, PERSONAL, PLAYER, PIN }

    public enum ActionResult { NONE, PANNED, CENTERED, ZOOMED, PINNED, TRACKED, CLEARED, WAYPOINT_SET, WAYPOINT_CLEARED, FEEDBACK }

    public record NearbyEntry(UUID uuid, String name, int x, int z, double distanceBlocks, String bearing) {}

    public record Snapshot(String realmTitle, String worldName, int playerX, int playerY, int playerZ, float yaw,
                           String biomeName, int onlineCount, int worldPlayerCount, int pingMs, long worldTimeTicks,
                           int spawnX, int spawnZ, WaypointStore.Waypoint personalWaypoint,
                           List<NearbyEntry> nearbyPlayers, int[] terrainTiles) {}

    public static final class Session {
        public int panX;
        public int panZ;
        public int zoom;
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
        // Minimal dark-slate procedural panels.
        reg.standalone("wf_topbar", PackIO.roundedBox(TOP_W, TOP_H, 0xFF0B0D12, 0xFF1A2030, 0xFF11141C), TOP_Y);
        reg.standalone("wf_left_panel", PackIO.roundedBox(LEFT_W, LEFT_H, 0xFF11141C, 0xFF1A2030, 0xFF151B28), LEFT_Y);
        reg.standalone("wf_map_frame", PackIO.roundedBox(FRAME_W, FRAME_H, 0xFF0B0D12, 0xFF1A2030, 0xFF11141C), FRAME_Y);
        reg.standalone("wf_right_panel", PackIO.roundedBox(RIGHT_W, RIGHT_H, 0xFF11141C, 0xFF1A2030, 0xFF151B28), RIGHT_Y);
        reg.standalone("wf_bottom_bar", PackIO.roundedBox(BOTTOM_W, BOTTOM_H, 0xFF11141C, 0xFF1A2030, 0xFF151B28), BOTTOM_Y);
        reg.standalone("wf_btn_sm", PackIO.roundedBox(BTN_SM_W, BTN_SM_H, 0xFF1A2030, 0xFF2A3448, 0xFF202A3F),
            RIGHT_BTN_ROW1_Y, RIGHT_CLEAR_Y, RIGHT_BTN_ROW2_Y, BOTTOM_BTN_Y);
        reg.standalone("wf_btn_md", PackIO.roundedBox(BTN_MD_W, BTN_MD_H, 0xFF1A2030, 0xFF2A3448, 0xFF202A3F),
            RIGHT_BTN_ROW1_Y, RIGHT_BTN_ROW2_Y);
        reg.standalone("wf_pill_status", PackIO.roundedBox(PILL_W, PILL_H, 0xFF151C2B, 0xFF2A3448, 0xFF1B2437),
            SLOT_YS[0], SLOT_YS[1], SLOT_YS[2], SLOT_YS[3], SLOT_YS[4], SLOT_YS[5], SLOT_YS[6], RIGHT_TARGET_PILL_Y);

        // Icon rows used by top bar, compass, and nearby-player arrows; terrain range covers every map marker/dot.
        reg.iconYs(14, COMPASS_TICK_Y, 100, 122, 144, 166, 188, 210, 232);
        reg.iconYRange(MAP_Y, MAP_Y + MAP_ROWS * TILE_SIZE - 1);

        // Hitboxes: close.
        reg.hitbox("wf_hit_close", 24, 20, 8);

        // Hitboxes: pan + zoom controls.
        for (int i = 0; i < PAN_XS.length; i++) reg.hitbox(PAN_HITBOXES[i], BTN_SM_W, BTN_SM_H, BOTTOM_BTN_Y);
        for (int z : ZOOM_VALUES) reg.hitbox("wf_hit_zoom_" + z, BTN_SM_W, BTN_SM_H, BOTTOM_BTN_Y);

        // Hitboxes: interactive 5x3 map sector grid.
        for (int r = 0; r < SECTOR_ROWS; r++) {
            for (int c = 0; c < SECTOR_COLS; c++) {
                reg.hitbox("wf_hit_sector_" + c + "_" + r, SECTOR_W, SECTOR_H, MAP_Y + r * SECTOR_H);
            }
        }

        // Hitboxes: nearby-player sidebar slots.
        for (int i = 0; i < SLOT_YS.length; i++) reg.hitbox("wf_hit_slot_" + i, PILL_W, PILL_H, SLOT_YS[i]);

        // Hitboxes: right-panel tracking and waypoint actions.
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
                case "N": return "ico_arrow_n";
                case "NE": return "ico_arrow_ne";
                case "E": return "ico_arrow_e";
                case "SE": return "ico_arrow_se";
                case "S": return "ico_arrow_s";
                case "SW": return "ico_arrow_sw";
                case "W": return "ico_arrow_w";
                case "NW": return "ico_arrow_nw";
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
        return px >= MAP_X && px < MAP_X + MAP_WIDTH && py >= MAP_Y && py < MAP_Y + MAP_HEIGHT;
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
        int centerX = snap.playerX() + s.panX;
        int centerZ = snap.playerZ() + s.panZ;

        // Background panels first.
        canvas.drawSprite("wf_map_frame", FRAME_X, FRAME_Y, 0xFFFFFF);
        canvas.drawSprite("wf_topbar", TOP_X, TOP_Y, 0xFFFFFF);
        canvas.drawSprite("wf_left_panel", LEFT_X, LEFT_Y, 0xFFFFFF);
        canvas.drawSprite("wf_right_panel", RIGHT_X, RIGHT_Y, 0xFFFFFF);
        canvas.drawSprite("wf_bottom_bar", BOTTOM_X, BOTTOM_Y, 0xFFFFFF);

        drawTopBar(canvas, atlas, snap, frameTick);
        drawCompass(canvas, snap);

        // Live terrain grid.
        int[] tiles = snap.terrainTiles();
        if (tiles == null || tiles.length < MAP_COLS * MAP_ROWS) {
            tiles = new int[MAP_COLS * MAP_ROWS];
            Arrays.fill(tiles, RGB_VOID);
        }
        canvas.drawTileGrid(MAP_X, MAP_Y, MAP_COLS, MAP_ROWS, TILE_SIZE, tiles);

        List<NearbyEntry> nearby = sortedNearby(snap);
        int[] target = targetWorld(s, snap);

        // Nearby players visible inside viewport.
        for (NearbyEntry e : nearby) {
            int px = worldToMapX(e.x(), centerX, zoom);
            int py = worldToMapY(e.z(), centerZ, zoom);
            if (!insideMap(px, py)) continue;
            boolean tracked = s.trackMode == TrackMode.PLAYER && e.uuid() != null && e.uuid().equals(s.trackedPlayerId);
            canvas.drawMarker("ico_player", clampMapX(px), clampMapY(py), tracked ? RGB_GOLD : RGB_ACCENT);
        }

        int playerPx = worldToMapX(snap.playerX(), centerX, zoom);
        int playerPy = worldToMapY(snap.playerZ(), centerZ, zoom);

        // Tracking route + pulsing target marker.
        if (target != null) {
            int targetPx = worldToMapX(target[0], centerX, zoom);
            int targetPy = worldToMapY(target[1], centerZ, zoom);
            int sx = clampMapX(playerPx), sy = clampMapY(playerPy);
            int ex = clampMapX(targetPx), ey = clampMapY(targetPy);
            int pulse = DialogAnimations.pulseColor(RGB_GOLD, RGB_ALERT, frameTick, 16);
            canvas.drawDashedLine(sx, sy, ex, ey, 4, 10, pulse);
            String ring = "ico_pulse_" + DialogAnimations.frameIndex(frameTick, 3, 2, LoopMode.PING_PONG);
            canvas.drawMarker(ring, ex, ey, pulse);
            String targetIcon = s.trackMode == TrackMode.PLAYER ? "ico_target" : "ico_pin";
            canvas.drawMarker(targetIcon, ex, ey, pulse);
        }

        // Player marker: subtle animated pulse ring + directional arrow from yaw.
        int ppx = clampMapX(playerPx), ppy = clampMapY(playerPy);
        String playerRing = "ico_pulse_" + DialogAnimations.frameIndex(frameTick, 3, 2, LoopMode.PING_PONG);
        canvas.drawMarker(playerRing, ppx, ppy, DialogAnimations.pulseColor(RGB_ACCENT, 0xFFFFFF, frameTick, 24));
        canvas.drawMarker(arrowSpriteForYaw(snap.yaw()), ppx, ppy, RGB_ACCENT);

        // Clickable 5x3 sector hitboxes over the map.
        for (int r = 0; r < SECTOR_ROWS; r++) {
            for (int c = 0; c < SECTOR_COLS; c++) {
                canvas.addHitbox(atlas.get("wf_hit_sector_" + c + "_" + r),
                    MAP_X + c * SECTOR_W, MAP_Y + r * SECTOR_H, "sector:" + c + ":" + r, null);
            }
        }

        drawLeftPanel(canvas, atlas, s, snap, nearby, frameTick);
        drawRightPanel(canvas, atlas, s, snap, nearby, target);
        drawBottomBar(canvas, atlas, s, snap, zoom);
        return canvas;
    }

    private static void drawTopBar(PixelCanvas canvas, dev.kowa.dialogapi.pack.SpriteAtlas atlas, Snapshot snap, long frameTick) {
        String title = DialogFonts.truncate(Objects.toString(snap.realmTitle(), "WAYFINDER").trim().toUpperCase(Locale.ROOT), 70, true);
        if (title.isEmpty()) title = "WAYFINDER";
        canvas.drawText(title, 16, 14, RGB_ACCENT, true, false, PixelCanvas.Align.LEFT);
        int liveDot = DialogAnimations.pulseColor(0x2B7A4B, RGB_LIVE, frameTick, 20);
        canvas.drawSprite("ico_dot", 96, 14, liveDot);
        canvas.drawText(Math.max(0, snap.onlineCount()) + " ONLINE", 108, 14, RGB_TEXT, false, false, PixelCanvas.Align.LEFT);
        canvas.drawText(Math.max(0, snap.worldPlayerCount()) + " IN WORLD", 238, 14, RGB_TEXT, false, false, PixelCanvas.Align.LEFT);
        int ping = Math.max(0, snap.pingMs());
        int pingColor = ping <= 80 ? RGB_LIVE : (ping <= 200 ? RGB_GOLD : RGB_ALERT);
        canvas.drawText(ping + " MS", 368, 14, pingColor, false, false, PixelCanvas.Align.LEFT);
        canvas.drawText(formatClock(snap.worldTimeTicks()), 448, 14, RGB_MUTED, false, false, PixelCanvas.Align.LEFT);
        canvas.drawSprite("ico_close", 656, 14, RGB_MUTED);
        canvas.addHitbox(atlas.get("wf_hit_close"), 648, 8, "close", null);
    }

    private static void drawCompass(PixelCanvas canvas, Snapshot snap) {
        float heading = headingDegrees(snap.yaw());
        for (int i = 0; i < COMPASS_8.length; i++) {
            float delta = wrapDelta(i * 45f - heading);
            int px = MAP_CENTER_X + Math.round(delta * 1.35f);
            if (px < MAP_X + 14 || px > MAP_X + MAP_WIDTH - 14) continue;
            boolean cardinal = (i % 2 == 0);
            int tickColor = i == 0 ? RGB_GOLD : (cardinal ? RGB_ACCENT : RGB_DIM);
            canvas.drawSprite("ico_compass_tick", px - 4, COMPASS_TICK_Y, tickColor);
            int labelColor = i == 0 ? RGB_GOLD : (cardinal ? RGB_TEXT : RGB_MUTED);
            canvas.drawText(COMPASS_8[i], px, COMPASS_LABEL_Y, labelColor, cardinal, false, PixelCanvas.Align.CENTER);
        }
    }

    private static float wrapDelta(float degrees) {
        float d = degrees % 360f;
        if (d >= 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    private static void drawLeftPanel(PixelCanvas canvas, dev.kowa.dialogapi.pack.SpriteAtlas atlas, Session s,
                                      Snapshot snap, List<NearbyEntry> nearby, long frameTick) {
        canvas.drawText("NEARBY PLAYERS", 18, 76, RGB_ACCENT, true, false, PixelCanvas.Align.LEFT);
        int shown = Math.min(7, nearby.size());
        for (int i = 0; i < SLOT_YS.length; i++) {
            int sy = SLOT_YS[i];
            if (i < shown) {
                NearbyEntry e = nearby.get(i);
                boolean tracked = s.trackMode == TrackMode.PLAYER && e.uuid() != null && e.uuid().equals(s.trackedPlayerId);
                canvas.drawSprite("wf_pill_status", 13, sy, 0xFFFFFF);
                String arrow = arrowSpriteForBearing(e.bearing(), e.x() - snap.playerX(), e.z() - snap.playerZ());
                canvas.drawSprite(arrow, 20, sy + 6, tracked ? RGB_GOLD : RGB_ACCENT);
                String name = DialogFonts.truncate(Objects.toString(e.name(), "?"), 86, false);
                canvas.drawText(name, 32, sy + 6, tracked ? RGB_GOLD : RGB_TEXT, tracked, false, PixelCanvas.Align.LEFT);
                canvas.drawText(formatDistance(e.distanceBlocks()), 165, sy + 6, tracked ? RGB_GOLD : RGB_MUTED, false, false, PixelCanvas.Align.RIGHT);
            }
            canvas.addHitbox(atlas.get("wf_hit_slot_" + i), 13, sy, "track:slot:" + i, null);
        }
        if (nearby.isEmpty()) {
            canvas.drawMicro("NO OTHER PLAYERS IN WORLD", 93, 146, RGB_DIM, false, PixelCanvas.Align.CENTER);
        } else if (nearby.size() > shown) {
            canvas.drawMicro("+ " + (nearby.size() - shown) + " MORE", 93, 252, RGB_MUTED, false, PixelCanvas.Align.CENTER);
        }
    }

    private static void drawRightPanel(PixelCanvas canvas, dev.kowa.dialogapi.pack.SpriteAtlas atlas, Session s,
                                       Snapshot snap, List<NearbyEntry> nearby, int[] target) {
        canvas.drawText("REGION", 504, 75, RGB_ACCENT, true, false, PixelCanvas.Align.LEFT);
        String biome = DialogFonts.truncate(Objects.toString(snap.biomeName(), "UNKNOWN").trim().toUpperCase(Locale.ROOT), 156, false);
        if (biome.isEmpty()) biome = "UNKNOWN";
        canvas.drawText(biome, 504, 87, RGB_TEXT, false, false, PixelCanvas.Align.LEFT);
        String world = DialogFonts.truncate(Objects.toString(snap.worldName(), "WORLD").trim(), 156, false);
        if (world.isEmpty()) world = "WORLD";
        canvas.drawText(world, 504, 98, RGB_MUTED, false, false, PixelCanvas.Align.LEFT);

        canvas.drawText("WAYPOINTS", 504, 113, RGB_ACCENT, true, false, PixelCanvas.Align.LEFT);
        boolean spawnActive = s.trackMode == TrackMode.SPAWN;
        boolean personalActive = s.trackMode == TrackMode.PERSONAL;
        boolean hasPersonal = snap.personalWaypoint() != null;

        canvas.drawSprite("wf_btn_md", 504, RIGHT_BTN_ROW1_Y, 0xFFFFFF);
        canvas.drawText("SPAWN", 542, 134, spawnActive ? RGB_GOLD : RGB_TEXT, spawnActive, false, PixelCanvas.Align.CENTER);
        canvas.addHitbox(atlas.get("wf_hit_track_spawn"), 504, RIGHT_BTN_ROW1_Y, "track:spawn", null);

        canvas.drawSprite("wf_btn_md", 584, RIGHT_BTN_ROW1_Y, 0xFFFFFF);
        canvas.drawText("PERSONAL", 622, 134, personalActive ? RGB_GOLD : (hasPersonal ? RGB_TEXT : RGB_DIM), personalActive, false, PixelCanvas.Align.CENTER);
        canvas.addHitbox(atlas.get("wf_hit_track_personal"), 584, RIGHT_BTN_ROW1_Y, "track:personal", null);

        canvas.drawText("TARGET", 504, 156, RGB_ACCENT, true, false, PixelCanvas.Align.LEFT);
        canvas.drawSprite("wf_pill_status", 504, RIGHT_TARGET_PILL_Y, 0xFFFFFF);
        if (target != null) {
            String targetLabel = targetLabel(s, snap, nearby, target);
            canvas.drawText(DialogFonts.truncate(targetLabel, 144, false), 512, 173, RGB_TEXT, false, false, PixelCanvas.Align.LEFT);
            double dist = Math.hypot(target[0] - snap.playerX(), target[1] - snap.playerZ());
            String bearing = bearingFor(target[0] - snap.playerX(), target[1] - snap.playerZ());
            String info = formatDistance(dist) + "  " + bearing;
            canvas.drawText(DialogFonts.truncate(info, 156, false), 504, 192, RGB_GOLD, false, false, PixelCanvas.Align.LEFT);
        } else {
            canvas.drawText("NO ACTIVE TARGET", 512, 173, RGB_DIM, false, false, PixelCanvas.Align.LEFT);
        }

        canvas.drawSprite("wf_btn_sm", 504, RIGHT_CLEAR_Y, 0xFFFFFF);
        canvas.drawText("CLEAR", 526, 213, target != null ? RGB_ALERT : RGB_DIM, true, false, PixelCanvas.Align.CENTER);
        canvas.addHitbox(atlas.get("wf_hit_track_clear"), 504, RIGHT_CLEAR_Y, "track:clear", null);

        canvas.drawSprite("wf_btn_md", 504, RIGHT_BTN_ROW2_Y, 0xFFFFFF);
        canvas.drawText("SET WP", 542, 239, RGB_ACCENT, true, false, PixelCanvas.Align.CENTER);
        canvas.addHitbox(atlas.get("wf_hit_waypoint_set"), 504, RIGHT_BTN_ROW2_Y, "waypoint:set", null);

        canvas.drawSprite("wf_btn_md", 584, RIGHT_BTN_ROW2_Y, 0xFFFFFF);
        canvas.drawText("CLEAR WP", 622, 239, hasPersonal ? RGB_ALERT : RGB_DIM, false, false, PixelCanvas.Align.CENTER);
        canvas.addHitbox(atlas.get("wf_hit_waypoint_clear"), 584, RIGHT_BTN_ROW2_Y, "waypoint:clear", null);

        String pw = hasPersonal
            ? "WP: " + snap.personalWaypoint().name()
            : "NO PERSONAL WAYPOINT";
        canvas.drawMicro(DialogFonts.truncate(pw, 152, false), 504, 259, hasPersonal ? RGB_MUTED : RGB_DIM, false, PixelCanvas.Align.LEFT);
    }

    private static void drawBottomBar(PixelCanvas canvas, dev.kowa.dialogapi.pack.SpriteAtlas atlas, Session s, Snapshot snap, int zoom) {
        for (int i = 0; i < PAN_XS.length; i++) {
            int x = PAN_XS[i];
            canvas.drawSprite("wf_btn_sm", x, BOTTOM_BTN_Y, 0xFFFFFF);
            canvas.drawText(PAN_LABELS[i], x + BTN_SM_W / 2, 291, RGB_TEXT, false, false, PixelCanvas.Align.CENTER);
            canvas.addHitbox(atlas.get(PAN_HITBOXES[i]), x, BOTTOM_BTN_Y, PAN_ACTIONS[i], null);
        }
        for (int i = 0; i < ZOOM_VALUES.length; i++) {
            int z = ZOOM_VALUES[i];
            int x = ZOOM_XS[i];
            boolean active = zoom == z;
            canvas.drawSprite("wf_btn_sm", x, BOTTOM_BTN_Y, 0xFFFFFF);
            canvas.drawText(z + "X", x + BTN_SM_W / 2, 291, active ? RGB_ACCENT : RGB_MUTED, active, false, PixelCanvas.Align.CENTER);
            canvas.addHitbox(atlas.get("wf_hit_zoom_" + z), x, BOTTOM_BTN_Y, "zoom:" + z, null);
        }
        String coords = "X " + snap.playerX() + "  Y " + snap.playerY() + "  Z " + snap.playerZ();
        canvas.drawText(DialogFonts.truncate(coords, 254, false), 414, 291, RGB_TEXT, false, false, PixelCanvas.Align.LEFT);
        if (s.feedback != null && !s.feedback.isBlank()) {
            canvas.drawText(DialogFonts.truncate(s.feedback, 650, false), 12, 316, RGB_ACCENT, false, false, PixelCanvas.Align.LEFT);
        }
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
            sb.append("Zoom: ").append(clampZoom(s.zoom)).append("X  Pan: ")
                .append(s.panX).append(", ").append(s.panZ).append('\n');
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
                sb.append("none");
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
