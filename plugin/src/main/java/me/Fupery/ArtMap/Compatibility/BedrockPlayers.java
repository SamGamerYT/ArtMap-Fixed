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
        return detect(uuid).bedrock();
    }

    public record Detection(String platform, String provider, String reason) {
        public boolean bedrock() { return platform.equals("Bedrock"); }
    }

    public Detection detect(UUID uuid) {
        if (uuid == null) return new Detection("Unknown", "none", "no player UUID");
        String geyser = query("org.geysermc.geyser.api.GeyserApi", "api", "isBedrockPlayer", uuid);
        if (geyser.equals("matched")) return new Detection("Bedrock", "Geyser", "local connection matched");
        String floodgate = query("org.geysermc.floodgate.api.FloodgateApi", "getInstance", "isFloodgatePlayer", uuid);
        if (floodgate.equals("matched")) return new Detection("Bedrock", "Floodgate", "connection matched");
        return new Detection("Java/unknown", "none", "Geyser=" + geyser + "; Floodgate=" + floodgate);
    }

    private String query(String name, String accessor, String predicate, UUID uuid) {
        try {
            Class<?> api = lookup.find(name);
            Object instance = api.getMethod(accessor).invoke(null);
            if (instance == null) return "not ready";
            Method method = api.getMethod(predicate, UUID.class);
            return Boolean.TRUE.equals(method.invoke(instance, uuid)) ? "matched" : "no match";
        } catch (ClassNotFoundException absent) {
            return "absent";
        } catch (ReflectiveOperationException | LinkageError | RuntimeException unavailable) {
            // An absent, disabled, incompatible or not-yet-ready API must not prevent Java painting.
            return "API error (" + unavailable.getClass().getSimpleName() + ")";
        }
    }
}
