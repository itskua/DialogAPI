package dev.kowa.dialogapi.animation;

import java.util.Locale;

/** Deterministic, allocation-free frame selection, easing, and color animation primitives for live UI rendering. */
public final class DialogAnimations {

    public enum LoopMode { LOOP, PING_PONG, ONCE }
    public enum Easing { LINEAR, EASE_IN_OUT, EASE_OUT }

    private DialogAnimations() {}

    /**
     * Deterministic O(1) bounds-safe frame selection.
     * Always returns a frame index in {@code [0, frameCount - 1]}.
     */
    public static int frameIndex(long tick, int frameCount, int ticksPerFrame, LoopMode mode) {
        if (frameCount <= 1) return 0;
        int tpf = ticksPerFrame < 1 ? 1 : ticksPerFrame;
        long safeTick = tick < 0L ? 0L : tick;
        long step = safeTick / tpf;
        LoopMode m = mode == null ? LoopMode.LOOP : mode;
        return switch (m) {
            case ONCE -> (int) Math.min(step, frameCount - 1L);
            case PING_PONG -> {
                long period = 2L * (frameCount - 1L);
                long pos = step % period;
                yield (int) (pos < frameCount ? pos : period - pos);
            }
            case LOOP -> (int) (step % frameCount);
        };
    }

    /** Clamps {@code t} to {@code [0, 1]} and applies the selected easing curve. */
    public static double ease(double t, Easing easing) {
        double clamped = Math.clamp(t, 0.0d, 1.0d);
        Easing e = easing == null ? Easing.LINEAR : easing;
        return switch (e) {
            case LINEAR -> clamped;
            case EASE_IN_OUT -> clamped * clamped * (3.0d - 2.0d * clamped);
            case EASE_OUT -> 1.0d - (1.0d - clamped) * (1.0d - clamped);
        };
    }

    /** Linear RGB interpolation between two 24-bit colors, returning {@code 0x000000..0xFFFFFF}. */
    public static int lerpColor(int rgbA, int rgbB, double t) {
        double clamped = Math.clamp(t, 0.0d, 1.0d);
        int ar = (rgbA >>> 16) & 0xFF, ag = (rgbA >>> 8) & 0xFF, ab = rgbA & 0xFF;
        int br = (rgbB >>> 16) & 0xFF, bg = (rgbB >>> 8) & 0xFF, bb = rgbB & 0xFF;
        int r = (int) Math.round(ar + (br - ar) * clamped);
        int g = (int) Math.round(ag + (bg - ag) * clamped);
        int b = (int) Math.round(ab + (bb - ab) * clamped);
        r = Math.clamp(r, 0, 255); g = Math.clamp(g, 0, 255); b = Math.clamp(b, 0, 255);
        return ((r & 0xFF) << 16) | ((g & 0xFF) << 8) | (b & 0xFF);
    }

    /** Smooth ping-pong eased pulse between {@code rgbA} and {@code rgbB}. Safe for {@code periodTicks <= 1} and {@code tick < 0}. */
    public static int pulseColor(int rgbA, int rgbB, long tick, int periodTicks) {
        if (periodTicks <= 1 || rgbA == rgbB) return rgbA & 0xFFFFFF;
        long safeTick = tick < 0L ? 0L : tick;
        double phase = (double) (safeTick % periodTicks) / (double) periodTicks;
        double triangle = phase <= 0.5d ? phase * 2.0d : (1.0d - phase) * 2.0d;
        return lerpColor(rgbA, rgbB, ease(triangle, Easing.EASE_IN_OUT));
    }

    /** Safely cycles through a palette using {@link #frameIndex(long, int, int, LoopMode)}. */
    public static int cycleColor(int[] colors, long tick, int ticksPerFrame, LoopMode mode) {
        if (colors == null || colors.length == 0) return 0;
        return colors[frameIndex(tick, colors.length, ticksPerFrame, mode)] & 0xFFFFFF;
    }

    /** Returns {@code true} once {@code tick} has reached or passed {@code enterDelay} (clamped to {@code >= 0}). */
    public static boolean isEntered(long tick, int enterDelay) {
        return tick >= Math.max(0, enterDelay);
    }

    /** Eased one-shot entrance progress in {@code [0.0, 1.0]} starting at {@code enterDelay} over {@code durationTicks}. */
    public static double enterProgress(long tick, int enterDelay, int durationTicks, Easing easing) {
        int delay = Math.max(0, enterDelay);
        if (tick < delay) return 0.0d;
        if (durationTicks <= 0) return 1.0d;
        double t = (double) (tick - delay) / (double) durationTicks;
        return ease(t, easing);
    }

    /**
     * Deterministic prefix reveal for typewriter text animations.
     * Returns an empty string before {@code startTick}, reveals {@code charsPerTick} additional characters per frame
     * starting at {@code startTick}, and returns the full {@code text} once complete.
     */
    public static String typewriter(String text, long tick, int startTick, int charsPerTick) {
        if (text == null || text.isEmpty()) return "";
        int start = Math.max(0, startTick);
        if (tick < start) return "";
        int rate = Math.max(1, charsPerTick);
        long elapsedFrames = (tick - start) + 1L;
        long chars = elapsedFrames > (text.length() / rate) + 1L ? text.length() : elapsedFrames * rate;
        int visible = (int) Math.min(text.length(), Math.max(0L, chars));
        return visible >= text.length() ? text : text.substring(0, visible);
    }

    /** Returns the number of frame ticks needed to finish revealing {@code length} characters at {@code charsPerTick}. */
    public static int typewriterFrames(int length, int startTick, int charsPerTick) {
        if (length <= 0) return Math.max(0, startTick);
        int rate = Math.max(1, charsPerTick);
        int steps = (length + rate - 1) / rate;
        return Math.max(0, startTick) + Math.max(0, steps - 1);
    }

    /** Case-insensitive loop mode parser supporting {@code loop}, {@code ping_pong}/{@code pingpong}, and {@code once}; defaults to LOOP. */
    public static LoopMode parseLoopMode(String raw) {
        if (raw == null) return LoopMode.LOOP;
        String s = raw.trim().toLowerCase(Locale.ROOT);
        return switch (s) {
            case "ping_pong", "pingpong", "ping-pong" -> LoopMode.PING_PONG;
            case "once" -> LoopMode.ONCE;
            default -> LoopMode.LOOP;
        };
    }
}
