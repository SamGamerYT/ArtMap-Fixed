package me.Fupery.ArtMap.Painting;

import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.entity.Player;
import me.Fupery.ArtMap.Easel.Easel;

final class BedrockAim {
    private final double eyeUp, eyeRight, eyeForward, planeOffset, width, height;
    private final int resolution;

    BedrockAim(FileConfiguration config, int resolution) {
        this(resolution, config.getDouble("bedrockCursor.eye-up", 0),
                config.getDouble("bedrockCursor.eye-right", 0), config.getDouble("bedrockCursor.eye-forward", 0),
                config.getDouble("bedrockCursor.plane-offset", 0), config.getDouble("bedrockCursor.canvas-width", 1),
                config.getDouble("bedrockCursor.canvas-height", 1));
    }

    BedrockAim(int resolution) {
        this(resolution, 0, 0, 0, 0, 1, 1);
    }

    private BedrockAim(int resolution, double eyeUp, double eyeRight, double eyeForward,
                       double planeOffset, double width, double height) {
        this.eyeUp = eyeUp;
        this.eyeRight = eyeRight;
        this.eyeForward = eyeForward;
        this.planeOffset = planeOffset;
        this.width = width;
        this.height = height;
        this.resolution = resolution;
    }

    String signature() {
        return resolution + ":" + eyeUp + ":" + eyeRight + ":" + eyeForward + ":" + planeOffset + ":" + width + ":" + height;
    }

    CanvasProjection.Hit project(Player player, Easel easel, float yaw, float pitch) {
        Ray ray = ray(player, easel, yaw, pitch);
        return ray == null ? CanvasProjection.Hit.miss() : ray.project(CameraCalibration.Correction.ZERO);
    }

    Ray ray(Player player, Easel easel, float yaw, float pitch) {
        Location frame = easel.getCanvasLocation();
        BlockFace face = easel.getFacing();
        Location eye = player.getEyeLocation();
        if (frame == null || face == null || eye == null || frame.getWorld() != eye.getWorld()
                || !Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90) return null;
        int nx = face.getModX(), nz = face.getModZ();
        double y = Math.toRadians(yaw % 360), p = Math.toRadians(pitch);
        double dx = -Math.sin(y) * Math.cos(p), dy = -Math.sin(p), dz = Math.cos(y) * Math.cos(p);
        double ex = eye.getX() + nz * eyeRight - nx * eyeForward;
        double ey = eye.getY() + eyeUp;
        double ez = eye.getZ() - nx * eyeRight - nz * eyeForward;
        double cx = frame.getX() + nx * planeOffset;
        double cy = frame.getY();
        double cz = frame.getZ() + nz * planeOffset;
        double approach = -(dx * nx + dz * nz);
        return new Ray(cx, cy, cz, nx, nz, width, height, resolution, ex, ey, ez, dx, dy, dz,
                (ex - cx) * nz - (ez - cz) * nx, ey - cy, (ex - cx) * nx + (ez - cz) * nz,
                (dx * nz - dz * nx) / approach, dy / approach, approach);
    }

    record Ray(double cx, double cy, double cz, int nx, int nz, double width, double height, int resolution,
               double ex, double ey, double ez, double dx, double dy, double dz, double right, double up,
               double depth, double rightSlope, double upSlope, double approach) {
        boolean supported() {
            return approach > 1e-6 && depth > 0 && width > 0 && height > 0
                    && Double.isFinite(right) && Double.isFinite(up) && Double.isFinite(depth)
                    && Double.isFinite(width) && Double.isFinite(height);
        }

        CanvasProjection.Hit project(CameraCalibration.Correction correction) {
            if (!supported()) return CanvasProjection.Hit.miss();
            try {
                var plane = new CanvasProjection(cx, cy, cz, nx, nz, width, height, resolution);
                return plane.intersect(ex + nz * correction.right() + nx * correction.depth(),
                        ey + correction.up(), ez - nx * correction.right() + nz * correction.depth(), dx, dy, dz);
            } catch (IllegalArgumentException invalidGeometry) {
                return CanvasProjection.Hit.miss();
            }
        }
    }
}
