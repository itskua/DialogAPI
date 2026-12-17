package dev.kowa.dialogapi.menu.widget;

import dev.kowa.dialogapi.canvas.PixelCanvas;
import dev.kowa.dialogapi.menu.YamlMenu;
import dev.kowa.dialogapi.pack.SpriteAtlas;
import org.bukkit.entity.Player;

import java.util.Map;

/**
 * Pre-compiled declarative UI widget rendered onto a {@link PixelCanvas}.
 * All YAML parsing and validation happen once at menu load time; rendering is allocation-light and regex-free.
 */
public interface Widget {

    /** Callback host allowing container widgets (such as accordions) to contribute and render child elements cleanly. */
    interface ChildHost {
        void contribute(SpriteAtlas atlas, YamlMenu.Element element, int baseOffsetY, int planHeight);

        default void contribute(SpriteAtlas atlas, YamlMenu.Element element, int baseOffsetX, int baseOffsetY, int planHeight) {
            contribute(atlas, element, baseOffsetY, planHeight);
        }

        void render(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                    Map<String, Object> state, Player player, long tick, YamlMenu.Element element);

        ChildHost NOOP = new ChildHost() {
            @Override public void contribute(SpriteAtlas atlas, YamlMenu.Element element, int baseOffsetY, int planHeight) {}
            @Override public void render(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                                         Map<String, Object> state, Player player, long tick, YamlMenu.Element element) {}
        };
    }

    /** Optional visibility condition evaluated against session state and player. */
    YamlMenu.Condition when();

    /**
     * Overlay z-order priority. {@code 0} means no overlay pass; positive values render after all base elements
     * in ascending priority order (e.g. {@code 10} for floating dropdown panels, {@code 20} for modals).
     */
    default int overlayPriority() { return 0; }

    /** Returns {@code true} when this widget participates in the post-base overlay render pass. */
    default boolean hasOverlay() { return overlayPriority() > 0; }

    /** Contributes required deduplicated sprites, hitboxes, and Y-row font bindings at resource-pack build time. */
    void contributeToAtlas(SpriteAtlas atlas, int baseOffsetY, int canvasWidth, int canvasHeight, ChildHost host);

    /**
     * Offset-aware overload allowing container-nested overlay widgets (e.g. a dropdown inside an accordion or
     * repeat block) to register exact absolute-X backdrop hitboxes matching {@link #renderOverlay}.
     */
    default void contributeToAtlas(SpriteAtlas atlas, int baseOffsetX, int baseOffsetY,
                                   int canvasWidth, int canvasHeight, ChildHost host) {
        contributeToAtlas(atlas, baseOffsetY, canvasWidth, canvasHeight, host);
    }

    /** Renders the base visual layer of this widget onto {@code target}. */
    void renderBase(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                    Map<String, Object> state, Player player, long tick, ChildHost host);

    /** Renders floating overlay elements above all base content (only invoked when {@link #hasOverlay()} is true). */
    default void renderOverlay(PixelCanvas root, PixelCanvas.SubCanvas target, SpriteAtlas atlas,
                               Map<String, Object> state, Player player, long tick, ChildHost host) {}
}
