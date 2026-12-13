package me.Fupery.ArtMap.Painting;

import java.io.IOException;
import java.util.Locale;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import me.Fupery.ArtMap.ArtMap;
import me.Fupery.ArtMap.Compatibility.BedrockPlayers;
import me.Fupery.ArtMap.Easel.Easel;
import me.Fupery.ArtMap.IO.Database.Map;

final class SessionCursor {
    private static final BedrockPlayers.Detection NO_PROVIDER =
            new BedrockPlayers.Detection("Java/unknown", "none", "platform API unavailable");
    private final ArtMap plugin;
    private final Easel easel;
    private final CanvasRenderer canvas;
    private final Map map;
    private final BedrockCursorMode configured;
    private final BedrockAim aim;
    private final CalibrationStore store;
    private final AimRotation rotation = new AimRotation();
    private BedrockPlayers.Detection platform = NO_PROVIDER;
    private CameraCalibration.Result calibration;
    private CalibrationOverlay overlay;
    private CursorTrace trace;

    SessionCursor(ArtMap plugin, Easel easel, CanvasRenderer canvas, Map map) {
        this.plugin = plugin;
        this.easel = easel;
        this.canvas = canvas;
        this.map = map;
        configured = BedrockCursorMode.configured(plugin.getConfig());
        int cells = canvas.getAxisLength();
        aim = new BedrockAim(plugin.getConfig(), cells > 0 ? 128 / cells : 4);
        store = new CalibrationStore(plugin.getDataFolder().toPath().resolve("bedrock-calibration"));
    }

    void detect(Player player) {
        var provider = plugin.getBedrockPlayers();
        if (provider != null && !platform.bedrock()) platform = provider.detect(player.getUniqueId());
    }

    boolean calibrating() { return overlay != null; }
    boolean tracing() { return trace != null; }
    boolean recording() { return trace != null && !trace.full(); }

    private BedrockCursorMode activeMode() {
        if (!platform.bedrock()) return BedrockCursorMode.LEGACY;
        if (configured == BedrockCursorMode.PROJECTION) return BedrockCursorMode.PROJECTION;
        return calibration == null ? BedrockCursorMode.LEGACY : BedrockCursorMode.CALIBRATED;
    }

    private String signature() {
        return Bukkit.getBukkitVersion() + "/" + platform.provider() + "/" + aim.signature();
    }

    boolean hasFallback() {
        return platform.bedrock() && activeMode() == BedrockCursorMode.LEGACY
                || platform.reason().contains("API error") || platform.reason().contains("not ready");
    }

    String status() {
        var mode = activeMode();
        String reason = !platform.bedrock() ? platform.reason()
                : mode == BedrockCursorMode.CALIBRATED ? "measured profile selected"
                : mode == BedrockCursorMode.PROJECTION ? "experimental projection explicitly enabled"
                : configured == BedrockCursorMode.LEGACY ? "legacy configured"
                : "no validated profile selected; use /art calibrate start or use";
        return "platform=" + platform.platform() + " provider=" + platform.provider() + " mode=" + mode
                + " configured=" + configured + " projection=" + (mode != BedrockCursorMode.LEGACY)
                + " calibration=" + (calibration != null) + " reason=" + reason;
    }

    void rotation(Player player, float yaw, float pitch, String packet) {
        rotation.receive(yaw, pitch, packet, System.nanoTime());
        canvas.setRotation(yaw, pitch);
        record(player, packet, rotation.valid() ? "rotation" : "rejected_rotation", null);
    }

    void prepareStroke(Player player) {
        canvas.setProjection(activeMode() == BedrockCursorMode.LEGACY ? null : project(currentRay(player)));
    }

    private BedrockAim.Ray currentRay(Player player) {
        return player != null && rotation.valid() && easel.isSeated(player)
                ? aim.ray(player, easel, rotation.yaw(), rotation.pitch()) : null;
    }

    private CameraCalibration.Correction correction() {
        return calibration == null ? CameraCalibration.Correction.ZERO : calibration.correction();
    }

    private CanvasProjection.Hit project(BedrockAim.Ray ray) {
        return ray == null ? CanvasProjection.Hit.miss() : ray.project(correction());
    }

    void calibrationCommand(Player player, String action) throws IOException {
        UUID uuid = player.getUniqueId();
        switch (action) {
            case "status" -> {
                player.sendMessage("ArtMap cursor " + status());
                if (platform.bedrock() && configured.allowsCalibration()) {
                    boolean saved = store.load(uuid, signature()).isPresent();
                    player.sendMessage("Saved compatible profile " + (saved ? "available" : "unavailable") + ".");
                }
                if (calibrating()) showTarget(player);
            }
            case "cancel" -> {
                if (calibrating()) {
                    cancel(player);
                    player.sendMessage("Calibration cancelled.");
                } else player.sendMessage("No calibration is in progress.");
            }
            case "reset" -> {
                store.reset(uuid);
                cancel(player);
                calibration = null;
                player.sendMessage("Saved Bedrock calibration cleared.");
            }
            case "start", "use" -> {
                if (!platform.bedrock() || !configured.allowsCalibration() || !easel.isSeated(player)) {
                    player.sendMessage("Calibration needs a detected Bedrock painter on the easel in auto or calibrated mode.");
                    return;
                }
                if (calibrating()) {
                    player.sendMessage("Calibration is already in progress. Use /art calibrate cancel to restart.");
                    return;
                }
                if (action.equals("use")) {
                    calibration = store.load(uuid, signature()).orElse(null);
                    player.sendMessage(calibration == null ? "No compatible profile. Use /art calibrate start."
                            : "Calibration applied for this mount. Recalibrate when you change device or controls.");
                    return;
                }
                overlay = new CalibrationOverlay(player, System.nanoTime());
                canvas.getMapView().addRenderer(overlay);
                map.update(player);
                player.sendMessage("Use first person with a fixed centre crosshair. Keep your view steady after aiming, then swing once.");
                player.sendMessage("Use an empty hand or dye. Free-tap targeting and third-person views are unsupported.");
                showTarget(player);
            }
            default -> player.sendMessage("Use /art calibrate <start|use|status|reset|cancel>.");
        }
    }

    void confirm(Player player, String packet) {
        long now = System.nanoTime();
        BedrockAim.Ray ray = currentRay(player);
        if (ray == null || !ray.supported() || !rotation.settled(overlay.targetShown(), now)) {
            record(player, packet, "calibration_retry", null);
            player.sendMessage("Move the crosshair onto the yellow dot, hold it steady for a moment and swing again.");
            return;
        }
        record(player, packet, "calibration_sample", null);
        if (!overlay.capture(ray, now)) {
            map.update(player);
            showTarget(player);
            return;
        }
        var result = CameraCalibration.fit(overlay.samples(), canvas.getAxisLength());
        cancel(player);
        if (result.isEmpty()) {
            player.sendMessage("Calibration rejected. Keep a fixed first-person crosshair and aim at each yellow dot.");
            return;
        }
        try {
            store.save(player.getUniqueId(), signature(), result.get());
            calibration = result.get();
            player.sendMessage(String.format(Locale.ROOT,
                    "Calibration saved and applied. Worst target error %.2f logical cells. Use /art calibrate use after remounting.",
                    calibration.worstCellError()));
        } catch (IOException failure) {
            plugin.getLogger().warning("Could not save Bedrock calibration (" + failure.getClass().getSimpleName() + ").");
            player.sendMessage("Calibration passed, but could not be saved. The previous profile is still in use.");
        }
    }

    private void showTarget(Player player) {
        player.sendMessage("Calibration " + (overlay.count() + 1) + "/" + CameraCalibration.TARGETS.size()
                + " — " + overlay.target().name() + ". Aim at the yellow dot, settle, then swing.");
    }

    void cancel(Player player) {
        if (overlay == null) return;
        var layer = overlay;
        overlay = null;
        layer.close();
        canvas.getMapView().removeRenderer(layer);
        if (player.isOnline()) map.update(player);
    }

    void startTrace() { trace = new CursorTrace(); }

    void stopTrace() throws IOException {
        if (trace == null) return;
        trace.export(plugin.getDataFolder().toPath());
        trace = null;
    }

    void close(Player player) {
        try {
            cancel(player);
        } finally {
            try {
                stopTrace();
            } catch (IOException failure) {
                plugin.getLogger().warning("Could not export cursor trace (" + failure.getClass().getSimpleName() + ").");
            }
        }
    }

    void record(Player player, String packet, String event, CanvasRenderer.StrokeWrites writes) {
        if (!recording() || player == null) return;
        long now = System.nanoTime();
        var vehicle = player.getVehicle();
        var ray = currentRay(player);
        var correction = correction();
        var hit = project(ray);
        var mode = activeMode();
        byte[] pixel = mode == BedrockCursorMode.LEGACY ? canvas.getCurrentPixel()
                : hit.onCanvas() ? new byte[] {(byte) hit.x(), (byte) hit.y()} : null;
        var row = trace.row(now).add(platform.platform(), platform.provider(), mode, packet, event,
                rotation.packet(), rotation.age(now), rotation.valid() ? rotation.yaw() : null,
                rotation.valid() ? rotation.pitch() : null)
                .location(player.getLocation()).location(player.getEyeLocation())
                .add(vehicle == null ? null : vehicle.getType()).location(vehicle == null ? null : vehicle.getLocation())
                .location(easel.getCanvasLocation()).add(easel.getFacing());
        if (ray == null) row.add(null, null, null, null, null, null, null, null, null, null, null);
        else row.add(ray.cx(), ray.cy(), ray.cz(), ray.ex() + ray.nz() * correction.right() + ray.nx() * correction.depth(),
                ray.ey() + correction.up(), ray.ez() - ray.nx() * correction.right() + ray.nz() * correction.depth(),
                correction.right(), correction.up(), correction.depth(), ray.width(), ray.height());
        trace.append(row.add(hit.worldX(), hit.worldY(), hit.worldZ(), hit.u(), hit.v(),
                pixel == null ? null : pixel[0], pixel == null ? null : pixel[1],
                overlay == null ? null : overlay.target().name(), writes == null ? 0 : writes.count,
                writes == null || writes.count == 0 ? null : writes.firstX,
                writes == null || writes.count == 0 ? null : writes.firstY, writes != null && writes.aimWritten));
    }
}
