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

    /** Returns the uppercase {@code #RRGGBB} hex string for an RGB integer. */
    public static String hex(int rgb) {
        return String.format("#%06X", rgb & 0xFFFFFF);
    }

    /** Returns the fully opaque ARGB integer for an RGB integer. */
    public static int argb(int rgb) {
        return 0xFF000000 | (rgb & 0xFFFFFF);
    }
}
