package me.Fupery.ArtMap.Painting;

import java.util.concurrent.TimeUnit;

/** Last ordered packet rotation. A stationary client need not keep sending movement. */
final class AimRotation {
    private float yaw, pitch;
    private long receivedAt, changedAt;
    private boolean valid;
    private String packet = "";

    void receive(float yaw, float pitch, String packet, long now) {
        if (!Float.isFinite(yaw) || !Float.isFinite(pitch) || Math.abs(pitch) > 90) {
            valid = false;
            return;
        }
        if (!valid || Math.abs(Math.IEEEremainder(yaw - (double) this.yaw, 360)) > .01
                || Math.abs(pitch - this.pitch) > .01) changedAt = now;
        this.yaw = yaw;
        this.pitch = pitch;
        this.packet = packet;
        receivedAt = now;
        valid = true;
    }

    boolean settled(long since, long now) {
        return valid && changedAt - since >= 0 && now - changedAt >= TimeUnit.MILLISECONDS.toNanos(200);
    }

    boolean valid() { return valid; }
    float yaw() { return yaw; }
    float pitch() { return pitch; }
    String packet() { return packet; }
    long age(long now) { return valid ? now - receivedAt : -1; }
}
