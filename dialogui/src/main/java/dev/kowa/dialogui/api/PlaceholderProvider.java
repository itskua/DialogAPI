package dev.kowa.dialogui.api;

import org.bukkit.entity.Player;
import java.util.Map;

/** Custom placeholder provider SPI resolved into DialogUI menu render state. */
@FunctionalInterface
public interface PlaceholderProvider {
    Object resolve(Player player, String key, Map<String, Object> state);
}
