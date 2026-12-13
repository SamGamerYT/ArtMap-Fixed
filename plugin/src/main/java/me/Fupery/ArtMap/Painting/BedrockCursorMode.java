package me.Fupery.ArtMap.Painting;

import java.util.Locale;
import org.bukkit.configuration.Configuration;

enum BedrockCursorMode {
    LEGACY, PROJECTION, CALIBRATED, AUTO;

    static BedrockCursorMode configured(Configuration config) {
        // contains(..., true) ignores Bukkit's bundled defaults when migrating an existing file.
        if (!config.contains("bedrockCursor.mode", true))
            return config.getBoolean("bedrockCursor.ray-projection", false) ? PROJECTION : AUTO;
        try {
            return valueOf(config.getString("bedrockCursor.mode", "auto").trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException invalid) {
            return LEGACY;
        }
    }

    boolean allowsCalibration() {
        return this == AUTO || this == CALIBRATED;
    }
}
