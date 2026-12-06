package me.Fupery.ArtMap.Compatibility;

import java.lang.reflect.Method;
import java.util.UUID;

/** Optional documented API calls only. No implementation dependency or player-name heuristics. */
public final class BedrockPlayers {
    @FunctionalInterface
    interface ClassLookup { Class<?> find(String name) throws ClassNotFoundException; }
    private final ClassLookup lookup;

    public BedrockPlayers() { this(Class::forName); }
    BedrockPlayers(ClassLookup lookup) { this.lookup = lookup; }

    public boolean isBedrock(UUID uuid) {
        return uuid != null && (query("org.geysermc.geyser.api.GeyserApi", "api", "isBedrockPlayer", uuid)
                || query("org.geysermc.floodgate.api.FloodgateApi", "getInstance", "isFloodgatePlayer", uuid));
    }

    private boolean query(String name, String accessor, String predicate, UUID uuid) {
        try {
            Class<?> api = lookup.find(name);
            Object instance = api.getMethod(accessor).invoke(null);
            if (instance == null) return false;
            Method method = api.getMethod(predicate, UUID.class);
            return Boolean.TRUE.equals(method.invoke(instance, uuid));
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            // An absent, disabled, incompatible or not-yet-ready API must not prevent Java painting.
            return false;
        }
    }
}
