package dev.kowa.oathbound;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.RegistryAccess;
import io.papermc.paper.registry.RegistryKey;
import org.bukkit.Keyed;
import org.bukkit.NamespacedKey;
import org.bukkit.Registry;
import org.bukkit.attribute.Attribute;
import org.bukkit.enchantments.Enchantment;
import org.bukkit.enchantments.EnchantmentTarget;
import org.bukkit.inventory.ItemStack;

import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/** Minimal test-only Paper {@link RegistryAccess} stub so headless JUnit tests can reference Paper registry constants. */
@SuppressWarnings({"deprecation", "removal"})
public final class TestRegistryAccess implements RegistryAccess {

    private final Map<Object, Registry<?>> registries = new ConcurrentHashMap<>();

    @SuppressWarnings("unchecked")
    @Override
    public <T extends Keyed> Registry<T> getRegistry(Class<T> type) {
        Registry<?> existing = registries.get(type);
        if (existing != null) return (Registry<T>) existing;
        Registry<T> built = buildRegistry(type);
        Registry<?> prev = registries.putIfAbsent(type, built);
        return prev == null ? built : (Registry<T>) prev;
    }

    @SuppressWarnings("unchecked")
    @Override
    public <T extends Keyed> Registry<T> getRegistry(RegistryKey<T> key) {
        Registry<?> existing = registries.get(key);
        if (existing != null) return (Registry<T>) existing;
        Registry<T> built;
        if (key == RegistryKey.DIALOG) built = (Registry<T>) buildRegistry(Dialog.class);
        else if (key == RegistryKey.ATTRIBUTE) built = (Registry<T>) buildRegistry(Attribute.class);
        else if (key == RegistryKey.ENCHANTMENT) built = (Registry<T>) buildRegistry(Enchantment.class);
        else built = stubRegistry(nk -> null);
        Registry<?> prev = registries.putIfAbsent(key, built);
        return prev == null ? built : (Registry<T>) prev;
    }

    @SuppressWarnings("unchecked")
    private static <T extends Keyed> Registry<T> buildRegistry(Class<T> type) {
        if (type == Enchantment.class) return (Registry<T>) stubRegistry(TestEnchantment::new);
        if (type.isInterface()) {
            return stubRegistry(nk -> (T) Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[]{type}, (p, m, a) -> switch (m.getName()) {
                case "getKey", "key" -> nk;
                case "toString" -> type.getSimpleName() + "[" + nk + "]";
                case "hashCode" -> nk.hashCode();
                case "equals" -> p == a[0];
                default -> null;
            }));
        }
        return stubRegistry(nk -> null);
    }

    @SuppressWarnings("unchecked")
    private static <T extends Keyed> Registry<T> stubRegistry(Function<NamespacedKey, T> factory) {
        Map<NamespacedKey, T> map = new ConcurrentHashMap<>();
        return (Registry<T>) Proxy.newProxyInstance(Registry.class.getClassLoader(), new Class<?>[]{Registry.class}, (p, m, a) -> switch (m.getName()) {
            case "get" -> {
                NamespacedKey nk = a[0] instanceof NamespacedKey k ? k : NamespacedKey.fromString(a[0].toString());
                yield nk == null ? null : map.computeIfAbsent(nk, factory);
            }
            case "getOrThrow" -> {
                NamespacedKey nk = a[0] instanceof NamespacedKey k ? k : NamespacedKey.fromString(a[0].toString());
                T v = nk == null ? null : map.computeIfAbsent(nk, factory);
                if (v == null) throw new NoSuchElementException(String.valueOf(nk));
                yield v;
            }
            case "getKey" -> ((Keyed) a[0]).getKey();
            case "stream" -> map.values().stream();
            case "keyStream" -> map.keySet().stream();
            case "iterator" -> map.values().iterator();
            case "size" -> map.size();
            case "hasTag" -> false;
            case "getTags" -> List.of();
            default -> null;
        });
    }

    @SuppressWarnings("deprecation")
    private static final class TestEnchantment extends Enchantment {
        private final NamespacedKey key;
        TestEnchantment(NamespacedKey key) { this.key = key; }
        @Override public NamespacedKey getKey() { return key; }
        @Override public String getName() { return key.getKey().toUpperCase(Locale.ROOT); }
        @Override public int getMaxLevel() { return 1; }
        @Override public int getStartLevel() { return 1; }
        @Override public EnchantmentTarget getItemTarget() { return EnchantmentTarget.TOOL; }
        @Override public boolean isTreasure() { return false; }
        @Override public boolean isCursed() { return false; }
        @Override public boolean conflictsWith(Enchantment other) { return false; }
        @Override public boolean canEnchantItem(ItemStack item) { return true; }
        @Override public net.kyori.adventure.text.Component displayName(int level) { return net.kyori.adventure.text.Component.text(key.getKey()); }
        @Override public boolean isTradeable() { return true; }
        @Override public boolean isDiscoverable() { return true; }
        @Override public int getMinModifiedCost(int level) { return 1; }
        @Override public int getMaxModifiedCost(int level) { return 50; }
        @Override public int getAnvilCost() { return 1; }
        @Override public io.papermc.paper.enchantments.EnchantmentRarity getRarity() { return io.papermc.paper.enchantments.EnchantmentRarity.COMMON; }
        @Override public float getDamageIncrease(int level, org.bukkit.entity.EntityCategory entityCategory) { return 0; }
        @Override public float getDamageIncrease(int level, org.bukkit.entity.EntityType entityType) { return 0; }
        @Override public Set<org.bukkit.inventory.EquipmentSlotGroup> getActiveSlotGroups() { return Set.of(); }
        @Override public String translationKey() { return "enchantment.minecraft." + key.getKey(); }
        @Override public net.kyori.adventure.text.Component description() { return net.kyori.adventure.text.Component.text(key.getKey()); }
        @Override public io.papermc.paper.registry.set.RegistryKeySet<org.bukkit.inventory.ItemType> getSupportedItems() { return null; }
        @Override public io.papermc.paper.registry.set.RegistryKeySet<org.bukkit.inventory.ItemType> getPrimaryItems() { return null; }
        @Override public int getWeight() { return 1; }
        @Override public io.papermc.paper.registry.set.RegistryKeySet<Enchantment> getExclusiveWith() { return null; }
        @Override public String getTranslationKey() { return translationKey(); }
    }
}
