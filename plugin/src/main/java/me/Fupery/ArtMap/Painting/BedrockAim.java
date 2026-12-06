package me.Fupery.ArtMap.Painting;

import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import me.Fupery.ArtMap.Easel.Easel;

/** Experimental first-person model. Bukkit's eye location is a baseline, not a measured Bedrock camera. */
final class BedrockAim {
    private final double eyeUp, eyeRight, eyeForward, planeOffset, width, height;
    private final int resolution;

    BedrockAim(FileConfiguration config, int resolution) {
        eyeUp = config.getDouble("bedrockCursor.eye-up", 0);
        eyeRight = config.getDouble("bedrockCursor.eye-right", 0);
        eyeForward = config.getDouble("bedrockCursor.eye-forward", 0);
        planeOffset = config.getDouble("bedrockCursor.plane-offset", 0);
        width = config.getDouble("bedrockCursor.canvas-width", 1);
        height = config.getDouble("bedrockCursor.canvas-height", 1);
        this.resolution = resolution;
    }

    CanvasProjection.Hit project(Player player, Easel easel, float yaw, float pitch) {
        Location frame = easel.getCanvasLocation();
        BlockFace face = easel.getFacing();
        Location eye = player.getEyeLocation();
        if (frame == null || face == null || eye == null || frame.getWorld() != eye.getWorld())
            return CanvasProjection.Hit.miss();
        int nx = face.getModX(), nz = face.getModZ();
        try {
            CanvasProjection plane = new CanvasProjection(frame.getX() + nx * planeOffset, frame.getY(),
                    frame.getZ() + nz * planeOffset, nx, nz, width, height, resolution);
            return plane.aim(eye.getX() + nz * eyeRight - nx * eyeForward, eye.getY() + eyeUp,
                    eye.getZ() - nx * eyeRight - nz * eyeForward, yaw, pitch);
        } catch (IllegalArgumentException invalidGeometry) {
            return CanvasProjection.Hit.miss();
        }
    }
}
