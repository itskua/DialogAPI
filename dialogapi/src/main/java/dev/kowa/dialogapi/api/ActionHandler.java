package dev.kowa.dialogapi.api;

/**
 * Extensible click-action handler SPI. Register handlers on {@link DialogEngine} via
 * {@link DialogEngine#registerActionType(String, ActionHandler)}.
 */
@FunctionalInterface
public interface ActionHandler {

    /**
     * Handles one action segment.
     *
     * @param ctx the active click context (player, menu id, full action string, mutable session state, engine)
     * @param argument the text after {@code prefix:} (trimmed), or an empty string for an exact argumentless action
     * @return how the engine should continue processing the action chain
     */
    ActionResult handle(DialogEngine.ClickContext ctx, String argument);

    /** Outcome of handling one action segment. */
    enum ActionResult {
        /** Continue running subsequent chained actions; no re-render needed. */
        CONTINUE(false, false),
        /** Continue running subsequent chained actions, then re-render once. */
        RERENDER(true, false),
        /** Stop processing the chain without re-rendering. */
        STOP(false, true),
        /** Stop processing the chain and re-render the active menu. */
        RERENDER_AND_STOP(true, true);

        private final boolean rerender;
        private final boolean stop;

        ActionResult(boolean rerender, boolean stop) {
            this.rerender = rerender;
            this.stop = stop;
        }

        public boolean rerender() {
            return rerender;
        }

        public boolean stop() {
            return stop;
        }

        public static ActionResult of(boolean rerender, boolean stop) {
            if (stop) return rerender ? RERENDER_AND_STOP : STOP;
            return rerender ? RERENDER : CONTINUE;
        }
    }
}
