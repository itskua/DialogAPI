package dev.kowa.dialogapi.api.dialog;

import io.papermc.paper.dialog.Dialog;
import net.kyori.adventure.text.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

/**
 * Declarative dialog layout specification selecting how a
 * {@link dev.kowa.dialogapi.canvas.PixelCanvas} is compiled into a native Paper dialog type.
 */
public sealed interface DialogTypeSpec permits DialogTypeSpec.Notice, DialogTypeSpec.MultiAction,
        DialogTypeSpec.Confirmation, DialogTypeSpec.DialogList, DialogTypeSpec.ServerLinks {

    /** Standard notice / multi-action dialog (the default). */
    record Notice() implements DialogTypeSpec {
        public static final Notice INSTANCE = new Notice();
    }

    /** Multi-action dialog with configurable column layout and optional custom exit button. */
    record MultiAction(int columns, Component exitLabel, int exitWidth) implements DialogTypeSpec {
        public MultiAction {
            columns = columns == 0 ? 0 : Math.max(1, columns);
            exitWidth = exitWidth <= 0 ? 90 : Math.clamp(exitWidth, 1, 1024);
        }

        public static MultiAction of(int columns) {
            return new MultiAction(columns, null, 90);
        }

        public static MultiAction of(int columns, Component exitLabel, int exitWidth) {
            return new MultiAction(columns, exitLabel, exitWidth);
        }
    }

    /** Confirmation dialog with required yes and no buttons. */
    record Confirmation(DialogButtonSpec yes, DialogButtonSpec no) implements DialogTypeSpec {
        public Confirmation {
            if (yes == null) throw new IllegalArgumentException("Confirmation yes button must not be null");
            if (no == null) throw new IllegalArgumentException("Confirmation no button must not be null");
        }
    }

    /** Dialog list combining child menu ids and external dialogs. */
    record DialogList(List<String> menuIds, List<Dialog> externalDialogs, int columns, int buttonWidth,
                      Component exitLabel, int exitWidth) implements DialogTypeSpec {
        public DialogList {
            LinkedHashSet<String> ids = new LinkedHashSet<>();
            if (menuIds != null) {
                for (String id : menuIds) {
                    if (id == null) continue;
                    String normalized = id.trim().toLowerCase(Locale.ROOT);
                    if (!normalized.isEmpty()) ids.add(normalized);
                }
            }
            menuIds = List.copyOf(ids);
            List<Dialog> dialogs = new ArrayList<>();
            if (externalDialogs != null) {
                for (Dialog dialog : externalDialogs) {
                    if (dialog != null) dialogs.add(dialog);
                }
            }
            externalDialogs = List.copyOf(dialogs);
            columns = columns <= 0 ? 2 : Math.clamp(columns, 1, 8);
            buttonWidth = buttonWidth <= 0 ? 150 : Math.clamp(buttonWidth, 1, 1024);
            exitWidth = exitWidth <= 0 ? 90 : Math.clamp(exitWidth, 1, 1024);
        }

        public static DialogList ofMenus(List<String> menuIds, int columns, int buttonWidth, Component exitLabel) {
            return new DialogList(menuIds, List.of(), columns, buttonWidth, exitLabel, 90);
        }
    }

    /** Server links dialog with configurable column layout and optional custom exit button. */
    record ServerLinks(int columns, int buttonWidth, Component exitLabel, int exitWidth) implements DialogTypeSpec {
        public ServerLinks {
            columns = columns <= 0 ? 2 : Math.clamp(columns, 1, 8);
            buttonWidth = buttonWidth <= 0 ? 150 : Math.clamp(buttonWidth, 1, 1024);
            exitWidth = exitWidth <= 0 ? 90 : Math.clamp(exitWidth, 1, 1024);
        }

        public static ServerLinks of(int columns, int buttonWidth, Component exitLabel) {
            return new ServerLinks(columns, buttonWidth, exitLabel, 90);
        }
    }
}
