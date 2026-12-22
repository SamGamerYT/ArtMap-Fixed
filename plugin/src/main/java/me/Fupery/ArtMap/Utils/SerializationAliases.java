package me.Fupery.ArtMap.Utils;

import java.util.HashSet;
import java.util.Map;

import org.bukkit.configuration.serialization.ConfigurationSerializable;
import org.bukkit.configuration.serialization.ConfigurationSerialization;

/** Bukkit's legacy plugin loader automatically adds serializable classes as it defines them. */
public final class SerializationAliases {
    private SerializationAliases() {}

    public static void unregister(ClassLoader owner) {
        try {
            var aliases = ConfigurationSerialization.class.getDeclaredField("aliases");
            aliases.setAccessible(true);
            Map<?, ?> registry = (Map<?, ?>) aliases.get(null);
            for (Object entry : new HashSet<>(registry.values())) {
                if (entry instanceof Class<?> type && type.getClassLoader() == owner) {
                    ConfigurationSerialization.unregisterClass(type.asSubclass(ConfigurationSerializable.class));
                }
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("Could not release ArtMap configuration serialization aliases", e);
        }
    }
}
