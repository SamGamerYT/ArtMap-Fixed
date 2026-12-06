package me.Fupery.ArtMap.Painting;

/** Pure ray/rectangle intersection. World units are blocks; map coordinates grow right and down. */
final class CanvasProjection {
    record Hit(boolean onCanvas, int x, int y, double u, double v, double worldX, double worldY, double worldZ) {
        static Hit miss() { return new Hit(false, -1, -1, Double.NaN, Double.NaN, Double.NaN, Double.NaN, Double.NaN); }
    }

    private final double cx, cy, cz, nx, nz, width, height;
    private final int cells;

    CanvasProjection(double cx, double cy, double cz, int nx, int nz, double width, double height, int resolutionFactor) {
        if (!finite(cx, cy, cz, width, height) || width <= 0 || height <= 0
                || Math.abs(nx) + Math.abs(nz) != 1 || resolutionFactor <= 0 || 128 % resolutionFactor != 0)
            throw new IllegalArgumentException("Invalid canvas geometry");
        this.cx = cx; this.cy = cy; this.cz = cz; this.nx = nx; this.nz = nz;
        this.width = width; this.height = height; this.cells = 128 / resolutionFactor;
    }

    Hit aim(double ex, double ey, double ez, float yaw, float pitch) {
        if (!finite(yaw, pitch) || pitch < -90 || pitch > 90) return Hit.miss();
        double y = Math.toRadians(yaw % 360), p = Math.toRadians(pitch);
        return intersect(ex, ey, ez, -Math.sin(y) * Math.cos(p), -Math.sin(p), Math.cos(y) * Math.cos(p));
    }

    Hit intersect(double ex, double ey, double ez, double dx, double dy, double dz) {
        if (!finite(ex, ey, ez, dx, dy, dz)) return Hit.miss();
        double facing = dx * nx + dz * nz;
        double distance = (ex - cx) * nx + (ez - cz) * nz;
        if (facing >= -1e-12 || distance <= 0) return Hit.miss();
        double t = -distance / facing;
        double hx = ex + t * dx, hy = ey + t * dy, hz = ez + t * dz;
        double u = 0.5 + ((hx - cx) * nz - (hz - cz) * nx) / width;
        double v = 0.5 - (hy - cy) / height;
        if (!finite(t, hx, hy, hz, u, v)) return Hit.miss();
        // No clamping of misses. Only the exact inclusive far boundary belongs to the last pixel.
        boolean inside = u >= 0 && u <= 1 && v >= 0 && v <= 1;
        return new Hit(inside, inside ? Math.min(cells - 1, (int) (u * cells)) : -1,
                inside ? Math.min(cells - 1, (int) (v * cells)) : -1, u, v, hx, hy, hz);
    }

    private static boolean finite(double... values) {
        for (double value : values) if (!Double.isFinite(value)) return false;
        return true;
    }
}
