package dev.kowa.dialogapi.api;

/**
 * Canonical Minecraft RPG obsidian pixel-art design tokens shared by DialogAPI core and addons.
 * All color constants are opaque-free {@code 0xRRGGBB} RGB integers; use {@link #argb(int)} for
 * alpha-prefixed values and {@link #hex(int)} for YAML-friendly {@code #RRGGBB} strings.
 */
public final class DialogTheme {

    private DialogTheme() {}

    // ---- Surfaces & Borders ----

    public static final int BG = 0x0B0D12;
    public static final int SURFACE = 0x11141C;
    public static final int SURFACE_ALT = 0x141822;
    public static final int SURFACE_ELEVATED = 0x181D29;
    public static final int SURFACE_RECESS = 0x0D1017;
    public static final int SHEEN = 0x1E2433;
    public static final int BORDER = 0x252C3E;
    public static final int BORDER_STRONG = 0x2F3952;
    public static final int BORDER_ACTIVE = 0x4CC9F0;
    public static final int DIVIDER = 0x22293B;

    // ---- Typography Contrast Scale ----

    public static final int TEXT_PRIMARY = 0xF4F6FA;
    public static final int TEXT_SECONDARY = 0xC4CCE0;
    public static final int TEXT_MUTED = 0x8C96B2;
    public static final int TEXT_DIM = 0x677290;
    public static final int TEXT_ON_ACCENT = 0x0B0D12;

    // ---- Semantic Accents ----

    /** Primary interactive accent. */
    public static final int ACCENT_CYAN = 0x4CC9F0;
    public static final int ACCENT_CYAN_SOFT = 0x8EE2FB;
    /** Success, unlocked, active/online, bound. */
    public static final int ACCENT_GREEN = 0x52D17B;
    public static final int ACCENT_GREEN_SOFT = 0x8CE8A8;
    /** Special actions, armed confirmation, classes, important selections. */
    public static final int ACCENT_GOLD = 0xE8A855;
    public static final int ACCENT_GOLD_SOFT = 0xF5C97B;
    /** Destructive actions &amp; warnings ONLY. */
    public static final int ACCENT_RED = 0xE06C75;
    public static final int ACCENT_RED_DARK = 0x8E3A44;
    public static final int ACCENT_RED_MUTED = 0xA85560;

    // ---- Spacing & Control Geometry ----

    public static final int SPACE_XS = 4;
    public static final int SPACE_SM = 8;
    public static final int SPACE_MD = 12;
    public static final int SPACE_LG = 16;

    public static final int BTN_H_SM = 18;
    public static final int BTN_H_MD = 20;
    public static final int BTN_H_LG = 24;

    public static final int CLOSE_BTN_SIZE = 18;

    // ---- Responsive Viewport Safe Bounds ----

    /** Auto-safe compact canvas width (fits every common GUI scale including 720p/800p). */
    public static final int COMPACT_WIDTH = DialogViewport.COMPACT.safeWidth();

    /** Auto-safe compact canvas height. */
    public static final int COMPACT_HEIGHT = DialogViewport.COMPACT.safeHeight();

    /** Desktop wide canvas width (fits 1x/2x GUI scales with zero horizontal clipping). */
    public static final int WIDE_WIDTH = DialogViewport.WIDE.safeWidth();

    /** Desktop wide canvas height. */
    public static final int WIDE_HEIGHT = DialogViewport.WIDE.safeHeight();

    /**
     * Extra plain-message body width headroom added beyond the canvas width so Minecraft's
     * FocusableTextWidget internal 8px horizontal padding never wraps or vertically drifts text.
     */
    public static final int PLAIN_MESSAGE_PADDING = 24;

    /**
     * Universal safe canvas width fitting 640x360 GUI viewports (1280x720/800 at GUI Scale 2,
     * 1920x1080 at GUI Scale 3, 2560x1440 at GUI Scale 4) inside Minecraft's DialogScreen body
     * container with balanced margins and zero horizontal clipping.
     */
    public static final int SAFE_WIDTH = WIDE_WIDTH;

    /**
     * Universal safe canvas height fitting 640x360 GUI viewports between Minecraft's DialogScreen
     * header and footer chrome without forcing vertical scrolling on single-screen menus.
     */
    public static final int SAFE_HEIGHT = WIDE_HEIGHT;

    private static final char[] HEX_UPPER = "0123456789ABCDEF".toCharArray();

    /** Returns the uppercase {@code #RRGGBB} hex string for an RGB integer. */
    public static String hex(int rgb) {
        char[] out = new char[7];
        out[0] = '#';
        out[1] = HEX_UPPER[(rgb >>> 20) & 0xF];
        out[2] = HEX_UPPER[(rgb >>> 16) & 0xF];
        out[3] = HEX_UPPER[(rgb >>> 12) & 0xF];
        out[4] = HEX_UPPER[(rgb >>> 8) & 0xF];
        out[5] = HEX_UPPER[(rgb >>> 4) & 0xF];
        out[6] = HEX_UPPER[rgb & 0xF];
        return new String(out);
    }

    /** Returns the fully opaque ARGB integer for an RGB integer. */
    public static int argb(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }
}
