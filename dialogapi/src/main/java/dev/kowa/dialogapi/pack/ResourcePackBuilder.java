package dev.kowa.dialogapi.pack;

import java.awt.image.BufferedImage;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Consumer;

/** Compiles the universal Minecraft 1.21.11-26.4 (formats 75-104) unified resource pack ZIP. */
public final class ResourcePackBuilder {

    public static final int MIN_PACK_FORMAT = 75, MAX_V75_FORMAT = 96, MIN_V97_FORMAT = 97, MAX_PACK_FORMAT = 104;
    public static final String OVERLAY_V75 = "oath_v75", OVERLAY_V97 = "oath_v97";

    private static final BufferedImage MICRO_ICONS = PackIO.readPng(new ByteArrayInputStream(
        PackIO.readResourceBytes(ResourcePackBuilder.class, "/assets/micro_icons.png")));
    private static final byte[] SEAL_NORMAL = PackIO.readResourceBytes(ResourcePackBuilder.class, "/assets/warning_seal.png");
    private static final byte[] SEAL_HOVER = PackIO.readResourceBytes(ResourcePackBuilder.class, "/assets/warning_seal_highlighted.png");
    private static final byte[] BACKDROP_MATTE = PackIO.solidPng1x1(0xEA0B0D12), BACKDROP_CLEAR = PackIO.solidPng1x1(0x00000000);
    private static final String[] LOCALES = {"en_us", "en_gb", "en_au", "en_ca"};
    private static final String[] CHROME = {"gui.fsh", "position_tex_color.vsh", "position_tex_color.fsh"};
    private static final Map<String, byte[]> SHADERS = loadShaders();

    public record Options(boolean disableMenuBlur, boolean transparentMenuBackdrop, boolean includeChromeShaders) {
        public static Options defaults() { return new Options(true, true, true); }
    }
    public record BuiltPack(SpriteAtlas atlas, byte[] zipBytes, String sha1Hex, byte[] sha1Bytes, int fileCount) {}

    private ResourcePackBuilder() {}

    private static Map<String, byte[]> loadShaders() {
        Map<String, byte[]> map = new LinkedHashMap<>();
        for (String v : new String[]{"v75", "v97"}) {
            map.put(v + "/box_blur.fsh", PackIO.readResourceBytes(ResourcePackBuilder.class, "/shaders/" + v + "/box_blur.fsh"));
            for (String s : CHROME) map.put(v + "/" + s, PackIO.readResourceBytes(ResourcePackBuilder.class, "/shaders/" + v + "/" + s));
        }
        return map;
    }

    private static void registerBuiltInSprites(SpriteAtlas atlas) {
        // Tintable solid pixels for tile grids, dashed routes, and compact UI blocks.
        atlas.registerIcon("px_4", PackIO.solidRect(4, 4, 0xFFFFFFFF));
        atlas.registerIcon("px_6", PackIO.solidRect(6, 6, 0xFFFFFFFF));
        atlas.registerIcon("px_8", PackIO.solidRect(8, 8, 0xFFFFFFFF));

        String[] arrowN = {
            "...##...",
            "..####..",
            ".######.",
            "##.##.##",
            "...##...",
            "...##...",
            "...##...",
            "........"
        };
        String[] arrowNE = {
            "....####",
            ".....###",
            "....####",
            "...#.##.",
            "..#.....",
            ".#......",
            "#.......",
            "........"
        };
        atlas.registerIcon("ico_arrow_n", pixelArt(arrowN));
        atlas.registerIcon("ico_arrow_ne", pixelArt(arrowNE));
        atlas.registerIcon("ico_arrow_e", pixelArt(rotateCW(arrowN)));
        atlas.registerIcon("ico_arrow_se", pixelArt(rotateCW(arrowNE)));
        atlas.registerIcon("ico_arrow_s", pixelArt(rotateCW(rotateCW(arrowN))));
        atlas.registerIcon("ico_arrow_sw", pixelArt(rotateCW(rotateCW(arrowNE))));
        atlas.registerIcon("ico_arrow_w", pixelArt(rotateCW(rotateCW(rotateCW(arrowN)))));
        atlas.registerIcon("ico_arrow_nw", pixelArt(rotateCW(rotateCW(rotateCW(arrowNE)))));
        atlas.registerIcon("ico_pin", pixelArt(new String[]{
            "..####..", ".######.", ".##..##.", ".##..##.", ".######.", "..####..", "...##...", "...##..."
        }));
        atlas.registerIcon("ico_player", pixelArt(new String[]{
            "..####..", "..#..#..", "..####..", "...##...", ".######.", "#..##..#", "...##...", "...##..."
        }));
        atlas.registerIcon("ico_compass_tick", pixelArt(new String[]{
            "...##...", "...##...", "...##...", "...##...", "...##...", "...##...", "........", "........"
        }));
        atlas.registerIcon("ico_pulse_0", pixelArt(new String[]{
            "........", "........", "...##...", "..####..", "..####..", "...##...", "........", "........"
        }));
        atlas.registerIcon("ico_pulse_1", pixelArt(new String[]{
            "..####..", ".#....#.", "#......#", "#......#", "#......#", "#......#", ".#....#.", "..####.."
        }));
        atlas.registerIcon("ico_pulse_2", pixelArt(new String[]{
            "++....++", "+......+", "........", "........", "........", "........", "+......+", "++....++"
        }));
        atlas.registerIcon("ico_zoom_in", pixelArt(new String[]{
            "..###...", ".#...#..", "#..#..#.", "#.###.#.", "#..#..#.", ".#...#..", "..###.##", ".......#"
        }));
        atlas.registerIcon("ico_zoom_out", pixelArt(new String[]{
            "..###...", ".#...#..", "#.....#.", "#.###.#.", "#.....#.", ".#...#..", "..###.##", ".......#"
        }));
        atlas.registerIcon("ico_target", pixelArt(new String[]{
            "...##...", "...##...", ".#....#.", "#..##..#", "#..##..#", ".#....#.", "...##...", "...##..."
        }));
    }

    private static BufferedImage pixelArt(String[] rows) {
        int h = rows.length, w = 0;
        for (String row : rows) w = Math.max(w, row.length());
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < h; y++) {
            String row = rows[y];
            for (int x = 0; x < row.length(); x++) {
                int argb = switch (row.charAt(x)) {
                    case '#' -> 0xFFFFFFFF;
                    case '+' -> 0xB3FFFFFF;
                    case '-' -> 0x80FFFFFF;
                    case 'o' -> 0x66FFFFFF;
                    default -> 0x00FFFFFF;
                };
                if ((argb >>> 24) != 0) img.setRGB(x, y, argb);
            }
        }
        return img;
    }

    private static String[] rotateCW(String[] rows) {
        int n = rows.length, m = rows[0].length();
        char[][] out = new char[m][n];
        for (int r = 0; r < n; r++) for (int c = 0; c < m; c++) out[c][n - 1 - r] = rows[r].charAt(c);
        String[] rotated = new String[m];
        for (int r = 0; r < m; r++) rotated[r] = new String(out[r]);
        return rotated;
    }

    public static BuiltPack build(Options opts, Path assetsDir, List<Consumer<SpriteAtlas>> contributors, Map<String, byte[]> extraFiles) {
        SpriteAtlas atlas = new SpriteAtlas();
        atlas.registerIconSheet(MICRO_ICONS, 8, 8, "ico_close", "ico_check", "ico_dot", "ico_diamond");
        registerBuiltInSprites(atlas);
        if (assetsDir != null) atlas.loadDirectoryAssets(assetsDir);
        for (Consumer<SpriteAtlas> c : contributors) c.accept(atlas);

        PackIO pack = new PackIO();
        pack.put("pack.mcmeta", buildPackMcmeta(opts.disableMenuBlur() || opts.includeChromeShaders()));
        pack.put("pack.png", SEAL_HOVER);
        pack.put("assets/" + DialogFonts.NAMESPACE + "/font/space.json", DialogFonts.spaceFontJson());
        for (int s = 0; s < DialogFonts.LINE_HEIGHT; s++) {
            pack.put("assets/" + DialogFonts.NAMESPACE + "/font/t" + s + ".json", DialogFonts.textFontJson(s));
            pack.put("assets/" + DialogFonts.NAMESPACE + "/font/m" + s + ".json", DialogFonts.microFontJson(s));
        }
        pack.put(DialogFonts.MICRO_TEXTURE_PATH, DialogFonts.microSheetPng());
        atlas.writeToPack(pack);

        pack.put("assets/minecraft/textures/gui/sprites/dialog/warning_button.png", SEAL_NORMAL);
        pack.put("assets/minecraft/textures/gui/sprites/dialog/warning_button_disabled.png", SEAL_NORMAL);
        pack.put("assets/minecraft/textures/gui/sprites/dialog/warning_button_highlighted.png", SEAL_HOVER);
        for (String loc : LOCALES) pack.put("assets/minecraft/lang/" + loc + ".json", "{\"menu.custom_screen_info.tooltip\":\"DialogAPI Custom Interface\"}");

        if (opts.transparentMenuBackdrop()) {
            pack.put("assets/minecraft/textures/gui/inworld_menu_background.png", BACKDROP_MATTE);
            pack.put("assets/minecraft/textures/gui/inworld_header_separator.png", BACKDROP_CLEAR);
            pack.put("assets/minecraft/textures/gui/inworld_footer_separator.png", BACKDROP_CLEAR);
        }
        if (opts.disableMenuBlur()) {
            pack.put(OVERLAY_V75 + "/assets/minecraft/shaders/post/box_blur.fsh", SHADERS.get("v75/box_blur.fsh"));
            pack.put(OVERLAY_V97 + "/assets/minecraft/shaders/post/box_blur.fsh", SHADERS.get("v97/box_blur.fsh"));
        }
        if (opts.includeChromeShaders()) {
            for (String s : CHROME) {
                pack.put(OVERLAY_V75 + "/assets/minecraft/shaders/core/" + s, SHADERS.get("v75/" + s));
                pack.put(OVERLAY_V97 + "/assets/minecraft/shaders/core/" + s, SHADERS.get("v97/" + s));
            }
        }
        if (extraFiles != null) extraFiles.forEach(pack::put);

        byte[] zip = pack.toZip();
        byte[] sha1 = PackIO.sha1Bytes(zip);
        return new BuiltPack(atlas, zip, PackIO.sha1Hex(sha1), sha1, pack.size());
    }

    public static Path writeToDirectory(BuiltPack built, Path packDir) throws IOException {
        Files.createDirectories(packDir); Path target = packDir.resolve(built.sha1Hex() + ".zip");
        Files.write(target, built.zipBytes()); Files.write(packDir.resolve("dialogapi-pack.zip"), built.zipBytes());
        return target;
    }

    private static String buildPackMcmeta(boolean overlays) {
        String p = "\"pack\":{\"min_format\":%d,\"max_format\":%d,\"description\":\"DialogAPI Universal UI Pack (1.21.11-26.4)\"}"
            .formatted(MIN_PACK_FORMAT, MAX_PACK_FORMAT);
        if (!overlays) return "{" + p + "}";
        return "{%s,\"overlays\":{\"entries\":[{\"min_format\":%d,\"max_format\":%d,\"directory\":\"%s\"},{\"min_format\":%d,\"max_format\":%d,\"directory\":\"%s\"}]}}"
            .formatted(p, MIN_PACK_FORMAT, MAX_V75_FORMAT, OVERLAY_V75, MIN_V97_FORMAT, MAX_PACK_FORMAT, OVERLAY_V97);
    }
}
