package dev.kowa.dialogapi.api;

import org.bukkit.entity.Player;
import java.util.Map;

/** Custom placeholder provider SPI resolved into DialogAPI menu render state. */
@FunctionalInterface
public interface PlaceholderProvider {
    Object resolve(Player player, String key, Map<String, Object> state);
}
