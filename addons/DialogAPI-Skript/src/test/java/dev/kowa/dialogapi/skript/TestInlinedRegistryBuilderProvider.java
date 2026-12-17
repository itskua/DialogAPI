package dev.kowa.dialogapi.skript;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.RegistryBuilderFactory;
import io.papermc.paper.registry.data.InlinedRegistryBuilderProvider;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.DialogRegistryEntry;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import org.bukkit.MusicInstrument;

import java.lang.reflect.Proxy;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/** Test-only Paper dialog factory capturing the DialogBase/DialogType built by NativeFallback. */
public final class TestInlinedRegistryBuilderProvider implements InlinedRegistryBuilderProvider {

    public volatile DialogBase lastBase;
    public volatile DialogType lastType;

    public static TestInlinedRegistryBuilderProvider get() {
        return (TestInlinedRegistryBuilderProvider) InlinedRegistryBuilderProvider.instance();
    }

    @Override
    public MusicInstrument createInstrument(Consumer<RegistryBuilderFactory<MusicInstrument, ? extends io.papermc.paper.registry.data.InstrumentRegistryEntry.Builder>> consumer) {
        throw new UnsupportedOperationException("Not used in tests");
    }

    @Override
    public Dialog createDialog(Consumer<RegistryBuilderFactory<Dialog, ? extends DialogRegistryEntry.Builder>> consumer) {
        AtomicReference<DialogBase> base = new AtomicReference<>();
        AtomicReference<DialogType> type = new AtomicReference<>();
        final DialogRegistryEntry.Builder[] builder = new DialogRegistryEntry.Builder[1];
        builder[0] = (DialogRegistryEntry.Builder) Proxy.newProxyInstance(DialogRegistryEntry.Builder.class.getClassLoader(), new Class<?>[]{DialogRegistryEntry.Builder.class}, (proxy, method, args) -> switch (method.getName()) {
            case "base" -> { base.set((DialogBase) args[0]); yield proxy; }
            case "type" -> { type.set((DialogType) args[0]); yield proxy; }
            case "registryValueSet" -> null;
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestDialogRegistryEntryBuilder";
            default -> TestRegistryAccess.defaultReturn(method.getReturnType());
        });
        RegistryBuilderFactory<Dialog, ? extends DialogRegistryEntry.Builder> factory = (RegistryBuilderFactory<Dialog, ? extends DialogRegistryEntry.Builder>) Proxy.newProxyInstance(
            RegistryBuilderFactory.class.getClassLoader(), new Class<?>[]{RegistryBuilderFactory.class}, (proxy, method, args) -> switch (method.getName()) {
                case "empty", "copyFrom" -> builder[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> proxy == args[0];
                case "toString" -> "TestRegistryBuilderFactory";
                default -> TestRegistryAccess.defaultReturn(method.getReturnType());
            });
        consumer.accept(factory);
        lastBase = base.get();
        lastType = type.get();
        return TestRegistryAccess.stubDialog();
    }
}
