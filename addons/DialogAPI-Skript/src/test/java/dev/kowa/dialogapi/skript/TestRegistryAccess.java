package dev.kowa.dialogapi.skript;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import net.kyori.adventure.key.Key;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;

import java.lang.reflect.Proxy;
import java.util.List;

/** Minimal test-only Paper {@link RegistryAccess} stub so headless JUnit tests can initialize Paper dialogs. */
public final class TestRegistryAccess implements RegistryAccess {

    @Override
    @SuppressWarnings("unchecked")
    public <T extends Keyed> Registry<T> getRegistry(Class<T> type) {
        if (type == Dialog.class) return (Registry<T>) dialogRegistry();
        return stubRegistry();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends Keyed> Registry<T> getRegistry(RegistryKey<T> key) {
        if (key == RegistryKey.DIALOG) return (Registry<T>) dialogRegistry();
        return stubRegistry();
    }

    private static Registry<Dialog> dialogRegistry() {
        return (Registry<Dialog>) Proxy.newProxyInstance(Registry.class.getClassLoader(), new Class<?>[]{Registry.class}, (proxy, method, args) -> switch (method.getName()) {
            case "get", "getOrThrow" -> stubDialog();
            case "iterator" -> List.<Dialog>of().iterator();
            case "stream", "keyStream" -> List.of().stream();
            case "size" -> 0;
            case "hasTag" -> false;
            case "getTags" -> List.of();
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestDialogRegistry";
            default -> defaultReturn(method.getReturnType());
        });
    }

    @SuppressWarnings("unchecked")
    private static <T extends Keyed> Registry<T> stubRegistry() {
        return (Registry<T>) Proxy.newProxyInstance(Registry.class.getClassLoader(), new Class<?>[]{Registry.class}, (proxy, method, args) -> switch (method.getName()) {
            case "iterator" -> List.<T>of().iterator();
            case "stream", "keyStream" -> List.of().stream();
            case "size" -> 0;
            case "hasTag" -> false;
            case "getTags" -> List.of();
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestStubRegistry";
            default -> defaultReturn(method.getReturnType());
        });
    }

    static Dialog stubDialog() {
        return (Dialog) Proxy.newProxyInstance(Dialog.class.getClassLoader(), new Class<?>[]{Dialog.class}, (proxy, method, args) -> switch (method.getName()) {
            case "getKey" -> NamespacedKey.fromString("dialogapi:test_dialog");
            case "key" -> Key.key("dialogapi:test_dialog");
            case "hashCode" -> System.identityHashCode(proxy);
            case "equals" -> proxy == args[0];
            case "toString" -> "TestDialog";
            default -> defaultReturn(method.getReturnType());
        });
    }

    static Object defaultReturn(Class<?> type) {
        if (!type.isPrimitive()) return null;
        if (type == boolean.class) return false;
        if (type == char.class) return '\0';
        if (type == byte.class) return (byte) 0;
        if (type == short.class) return (short) 0;
        if (type == int.class) return 0;
        if (type == long.class) return 0L;
        if (type == float.class) return 0f;
        if (type == double.class) return 0d;
        return null;
    }
}
