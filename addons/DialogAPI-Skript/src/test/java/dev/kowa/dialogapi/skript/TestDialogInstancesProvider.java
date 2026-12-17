package dev.kowa.dialogapi.skript;

import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.DialogInstancesProvider;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.action.DialogActionCallback;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.body.ItemDialogBody;
import io.papermc.paper.registry.data.dialog.body.PlainMessageDialogBody;
import io.papermc.paper.registry.data.dialog.input.BooleanDialogInput;
import io.papermc.paper.registry.data.dialog.input.NumberRangeDialogInput;
import io.papermc.paper.registry.data.dialog.input.SingleOptionDialogInput;
import io.papermc.paper.registry.data.dialog.input.TextDialogInput;
import io.papermc.paper.registry.data.dialog.type.ConfirmationType;
import io.papermc.paper.registry.data.dialog.type.DialogListType;
import io.papermc.paper.registry.data.dialog.type.MultiActionType;
import io.papermc.paper.registry.data.dialog.type.NoticeType;
import io.papermc.paper.registry.data.dialog.type.ServerLinksType;
import io.papermc.paper.registry.set.RegistrySet;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.nbt.api.BinaryTagHolder;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.event.ClickEvent;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Test-only Paper dialog instance builders so NativeFallback can be verified headlessly and across Paper versions. */
@SuppressWarnings({"unchecked", "rawtypes"})
public final class TestDialogInstancesProvider implements DialogInstancesProvider {

    public static TestDialogInstancesProvider get() {
        return (TestDialogInstancesProvider) DialogInstancesProvider.instance();
    }

    @Override
    public DialogBase.Builder dialogBaseBuilder(Component title) {
        Map<String, Object> state = new HashMap<>();
        state.put("title", title);
        state.put("inputs", List.of());
        state.put("body", List.of());
        final DialogBase.Builder[] builder = new DialogBase.Builder[1];
        builder[0] = (DialogBase.Builder) Proxy.newProxyInstance(DialogBase.Builder.class.getClassLoader(), new Class<?>[]{DialogBase.Builder.class}, (proxy, method, args) -> switch (method.getName()) {
            case "externalTitle" -> { state.put("externalTitle", args[0]); yield proxy; }
            case "canCloseWithEscape" -> { state.put("canCloseWithEscape", args[0]); yield proxy; }
            case "pause" -> { state.put("pause", args[0]); yield proxy; }
            case "afterAction" -> { state.put("afterAction", args[0]); yield proxy; }
            case "body" -> { state.put("body", args[0]); yield proxy; }
            case "inputs" -> { state.put("inputs", args[0]); yield proxy; }
            case "build" -> proxy(DialogBase.class, (p, m, a) -> switch (m.getName()) {
                case "title" -> state.get("title");
                case "externalTitle" -> state.get("externalTitle");
                case "canCloseWithEscape" -> Boolean.TRUE.equals(state.get("canCloseWithEscape"));
                case "pause" -> Boolean.TRUE.equals(state.get("pause"));
                case "afterAction" -> state.get("afterAction");
                case "body" -> state.get("body");
                case "inputs" -> state.get("inputs");
                case "hashCode" -> System.identityHashCode(p);
                case "equals" -> p == a[0];
                case "toString" -> "TestDialogBase";
                default -> TestRegistryAccess.defaultReturn(m.getReturnType());
            });
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestDialogBaseBuilder";
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
        return builder[0];
    }

    @Override
    public ActionButton.Builder actionButtonBuilder(Component label) {
        Map<String, Object> state = new HashMap<>();
        state.put("label", label);
        state.put("width", 0);
        state.put("action", null);
        return (ActionButton.Builder) Proxy.newProxyInstance(ActionButton.Builder.class.getClassLoader(), new Class<?>[]{ActionButton.Builder.class}, (proxy, method, args) -> switch (method.getName()) {
            case "tooltip" -> { state.put("tooltip", args[0]); yield proxy; }
            case "width" -> { state.put("width", args[0]); yield proxy; }
            case "action" -> { state.put("action", args[0]); yield proxy; }
            case "build" -> proxy(ActionButton.class, (p, m, a) -> switch (m.getName()) {
                case "label" -> state.get("label");
                case "tooltip" -> state.get("tooltip");
                case "width" -> state.get("width");
                case "action" -> state.get("action");
                case "hashCode" -> System.identityHashCode(p);
                case "equals" -> p == a[0];
                case "toString" -> "TestActionButton";
                default -> TestRegistryAccess.defaultReturn(m.getReturnType());
            });
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestActionButtonBuilder";
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
    }

    @Override
    public DialogAction.CustomClickAction register(DialogActionCallback callback, ClickCallback.Options options) {
        return customClick(Key.key("dialogapi:test"), null);
    }

    @Override
    public DialogAction.StaticAction staticAction(ClickEvent event) {
        return null;
    }

    @Override
    public DialogAction.CommandTemplateAction commandTemplate(String template) {
        return null;
    }

    @Override
    public DialogAction.CustomClickAction customClick(Key id, BinaryTagHolder additions) {
        return (DialogAction.CustomClickAction) Proxy.newProxyInstance(DialogAction.CustomClickAction.class.getClassLoader(), new Class<?>[]{DialogAction.CustomClickAction.class}, (proxy, method, args) -> switch (method.getName()) {
            case "id" -> id;
            case "additions" -> additions;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestCustomClickAction[" + id + "]";
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
    }

    @Override
    public ItemDialogBody.Builder itemDialogBodyBuilder(ItemStack item) {
        return null;
    }

    @Override
    public PlainMessageDialogBody plainMessageDialogBody(Component contents) {
        return plainMessageDialogBody(contents, 200);
    }

    @Override
    public PlainMessageDialogBody plainMessageDialogBody(Component contents, int width) {
        return (PlainMessageDialogBody) Proxy.newProxyInstance(PlainMessageDialogBody.class.getClassLoader(), new Class<?>[]{PlainMessageDialogBody.class}, (proxy, method, args) -> switch (method.getName()) {
            case "contents" -> contents;
            case "width" -> width;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestPlainMessageDialogBody";
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
    }

    @Override
    public BooleanDialogInput.Builder booleanBuilder(String key, Component label) {
        return null;
    }

    @Override
    public NumberRangeDialogInput.Builder numberRangeBuilder(String key, Component label, float start, float end) {
        return null;
    }

    @Override
    public SingleOptionDialogInput.Builder singleOptionBuilder(String key, Component label, List<SingleOptionDialogInput.OptionEntry> entries) {
        return null;
    }

    @Override
    public SingleOptionDialogInput.OptionEntry singleOptionEntry(String key, Component label, boolean initial) {
        return null;
    }

    @Override
    public TextDialogInput.Builder textBuilder(String key, Component label) {
        return null;
    }

    @Override
    public TextDialogInput.MultilineOptions multilineOptions(Integer maxLines, Integer height) {
        return null;
    }

    @Override
    public ConfirmationType confirmation(ActionButton yesButton, ActionButton noButton) {
        return null;
    }

    @Override
    public DialogListType.Builder dialogList(RegistrySet<io.papermc.paper.dialog.Dialog> dialogs) {
        return null;
    }

    @Override
    public MultiActionType.Builder multiAction(List<ActionButton> buttons) {
        List<ActionButton> actions = new ArrayList<>(buttons == null ? List.of() : buttons);
        AtomicReference<ActionButton> exit = new AtomicReference<>();
        AtomicInteger columns = new AtomicInteger(2);
        return (MultiActionType.Builder) Proxy.newProxyInstance(MultiActionType.Builder.class.getClassLoader(), new Class<?>[]{MultiActionType.Builder.class}, (proxy, method, args) -> switch (method.getName()) {
            case "exitAction" -> { exit.set((ActionButton) args[0]); yield proxy; }
            case "columns" -> { columns.set((Integer) args[0]); yield proxy; }
            case "build" -> proxy(MultiActionType.class, (p, m, a) -> switch (m.getName()) {
                case "actions" -> List.copyOf(actions);
                case "exitAction" -> exit.get();
                case "columns" -> columns.get();
                case "hashCode" -> System.identityHashCode(p);
                case "equals" -> p == a[0];
                case "toString" -> "TestMultiActionType";
                default -> TestRegistryAccess.defaultReturn(m.getReturnType());
            });
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestMultiActionTypeBuilder";
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
    }

    @Override
    public NoticeType notice() {
        return notice(null);
    }

    @Override
    public NoticeType notice(ActionButton action) {
        return (NoticeType) Proxy.newProxyInstance(NoticeType.class.getClassLoader(), new Class<?>[]{NoticeType.class}, (proxy, method, args) -> switch (method.getName()) {
            case "action" -> action;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestNoticeType";
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
    }

    @Override
    public ServerLinksType serverLinks(ActionButton exitAction, int columns, int buttonWidth) {
        return null;
    }

    private static <T> T proxy(Class<T> type, java.lang.reflect.InvocationHandler handler) {
        return type.cast(Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, handler));
    }
}
