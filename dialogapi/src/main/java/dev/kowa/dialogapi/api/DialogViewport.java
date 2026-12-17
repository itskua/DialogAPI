package dev.kowa.dialogapi.api;

import java.util.Locale;

/**
 * Responsive dialog viewport presets describing the safe canvas geometry for a player's menu layout.
 * <p>
 * {@link #COMPACT} is the auto-safe default that fits every common GUI scale (including 720p/800p
 * at scale 2) with zero horizontal clipping, fitting the canvas into Minecraft's DialogScreen body
 * with the {@link DialogTheme#PLAIN_MESSAGE_PADDING} headroom. {@link #WIDE} is the desktop
 * 1x/2x preset for spacious layouts.
 */
public enum DialogViewport {

    /** Auto-safe default (348px canvas + 24px plain-message headroom = 372px &lt;= 374 GUI px). */
    COMPACT("compact", 348, 224, 374),

    /** Desktop 1x/2x preset (552px canvas + 24px plain-message headroom = 576px &lt;= 588 GUI px). */
    WIDE("wide", 552, 288, 588);

    private final String id;
    private final int safeWidth;
    private final int safeHeight;
    private final int maxPlainMessageWidth;

    DialogViewport(String id, int safeWidth, int safeHeight, int maxPlainMessageWidth) {
        this.id = id;
        this.safeWidth = safeWidth;
        this.safeHeight = safeHeight;
        this.maxPlainMessageWidth = maxPlainMessageWidth;
    }

    /** Returns the lowercase identifier ({@code "compact"} or {@code "wide"}) used in state and persisted data. */
    public String id() {
        return id;
    }

    /** Returns the safe canvas width in GUI pixels for this viewport preset. */
    public int safeWidth() {
        return safeWidth;
    }

    /** Returns the safe canvas height in GUI pixels for this viewport preset. */
    public int safeHeight() {
        return safeHeight;
    }

    /** Returns the maximum DialogScreen plain-message body width in GUI pixels that fits this preset. */
    public int maxPlainMessageWidth() {
        return maxPlainMessageWidth;
    }

    /** Returns the opposite viewport preset. */
    public DialogViewport toggled() {
        return this == COMPACT ? WIDE : COMPACT;
    }

    /** Returns the default viewport preset ({@link #COMPACT}). */
    public static DialogViewport defaultViewport() {
        return COMPACT;
    }

    /**
     * Leniently parses a viewport name: {@code wide}/{@code large}/{@code desktop}/{@code full}
     * select {@link #WIDE}; null, blank, or any other value selects {@link #COMPACT}.
     */
    public static DialogViewport parse(String raw) {
        if (raw == null) return COMPACT;
        String normalized = raw.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "wide", "large", "desktop", "full" -> WIDE;
            default -> COMPACT;
        };
    }

    /**
     * Strictly parses a viewport name: only {@code "compact"} and {@code "wide"} are accepted
     * (case-insensitive); every other value returns {@code null}.
     */
    public static DialogViewport parseOrNull(String raw) {
        if (raw == null) return null;
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "compact" -> COMPACT;
            case "wide" -> WIDE;
            default -> null;
        };
    }
}
