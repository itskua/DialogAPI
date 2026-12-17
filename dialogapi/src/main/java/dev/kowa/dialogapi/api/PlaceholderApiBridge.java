package dev.kowa.dialogapi.api;

import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

import java.lang.reflect.Method;
import java.util.function.BiFunction;

/**
 * Optional, reflection-only bridge to PlaceholderAPI. There is intentionally zero compile-time
 * dependency on the PlaceholderAPI classes so the universal JAR stays version-agnostic.
 */
public final class PlaceholderApiBridge {

    private static volatile BiFunction<Player, String, String> testResolver;

    private PlaceholderApiBridge() {}

    /**
     * Installs (or clears, when {@code null}) a deterministic test resolver used instead of
     * reflecting into a live PlaceholderAPI installation.
     */
    public static void setTestResolver(BiFunction<Player, String, String> resolver) {
        testResolver = resolver;
    }

    /** Resolves {@code %placeholder%} tokens in {@code text}, returning the original text when unavailable. */
    public static String resolve(Player player, String text) {
        if (text == null || text.indexOf('%') < 0) return text;
        BiFunction<Player, String, String> override = testResolver;
        if (override != null) {
            try {
                String out = override.apply(player, text);
                return out == null ? text : out;
            } catch (Throwable ignored) {
                return text;
            }
        }
        if (player == null || !isAvailable()) return text;
        try {
            Class<?> papi = Class.forName("me.clip.placeholderapi.PlaceholderAPI");
            Method method;
            try {
                method = papi.getMethod("setPlaceholders", Player.class, String.class);
            } catch (NoSuchMethodException ex) {
                method = papi.getMethod("setPlaceholders", org.bukkit.OfflinePlayer.class, String.class);
            }
            Object result = method.invoke(null, player, text);
            return result instanceof String s ? s : text;
        } catch (Throwable ignored) {
            return text;
        }
    }

    /** Returns {@code true} only when a live Bukkit server has PlaceholderAPI enabled. */
    public static boolean isAvailable() {
        try {
            return Bukkit.getServer() != null && Bukkit.getPluginManager().isPluginEnabled("PlaceholderAPI");
        } catch (Throwable ignored) {
            return false;
        }
    }
}
