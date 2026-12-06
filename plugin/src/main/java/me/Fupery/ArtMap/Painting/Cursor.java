package me.Fupery.ArtMap.Painting;

import java.util.Arrays;
import me.Fupery.ArtMap.IO.PixelTableManager;

/** Java's established lookup mapping, with a single coherent rotation state. */
class Cursor {
    private final float[] yawTable;
    private final Object[] pitchTables;
    private final int limit;
    private final int yawOffset;
    private int x, y;
    private float yaw = Float.NaN, pitch = Float.NaN;
    private boolean offCanvas = true;

    Cursor(int yawOffset, PixelTableManager table) {
        this.yawOffset = yawOffset;
        yawTable = table.getYawBounds();
        pitchTables = table.getPitchBounds();
        limit = 128 / table.getResolutionFactor() - 1;
        x = y = limit / 2;
    }

    void setRotation(float yaw, float pitch) {
        this.yaw = yaw;
        this.pitch = pitch;
        offCanvas = true;
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch)) return;
        double relative = ((double) yaw - yawOffset + 180) % 360;
        if (relative < 0) relative += 360;
        float adjusted = (float) (relative - 180);
        if (adjusted < yawTable[0] || adjusted > yawTable[limit + 1]) return;
        x = cell(yawTable, adjusted);
        float[] bounds = (float[]) pitchTables[x];
        if (pitch < bounds[0] || pitch > bounds[limit + 1]) return;
        y = cell(bounds, pitch); // yaw changes select a different pitch table, even at constant pitch
        offCanvas = false;
    }

    private int cell(float[] bounds, float value) {
        int index = Arrays.binarySearch(bounds, value);
        return Math.min(limit, index >= 0 ? Math.max(0, index - 1) : -index - 2);
    }

    void setYaw(float yaw) { setRotation(yaw, pitch); }
    void setPitch(float pitch) { setRotation(yaw, pitch); }
    int getX() { return x; }
    int getY() { return y; }
    boolean isOffCanvas() { return offCanvas; }
}
