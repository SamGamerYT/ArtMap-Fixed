package me.Fupery.ArtMap.Painting;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;
import org.bukkit.entity.Player;
import org.bukkit.map.MapCanvas;
import org.bukkit.map.MapPalette;
import org.bukkit.map.MapRenderer;
import org.bukkit.map.MapView;

/** Separate renderer layer. Its pixels never enter the artwork buffer or database. */
final class CalibrationOverlay extends MapRenderer {
    private final List<CameraCalibration.Sample> samples = new ArrayList<>();
    private Player painter;
    private long targetShown;
    private boolean redraw = true;

    CalibrationOverlay(Player painter, long now) {
        super(true);
        this.painter = painter;
        targetShown = now;
    }

    CameraCalibration.Target target() { return CameraCalibration.TARGETS.get(samples.size()); }
    long targetShown() { return targetShown; }
    int count() { return samples.size(); }
    List<CameraCalibration.Sample> samples() { return List.copyOf(samples); }

    boolean capture(BedrockAim.Ray ray, long now) {
        samples.add(new CameraCalibration.Sample(ray, target()));
        targetShown = now;
        redraw = true;
        return samples.size() == CameraCalibration.TARGETS.size();
    }

    void close() { painter = null; }

    @Override
    public void render(MapView view, MapCanvas canvas, Player viewer) {
        if (painter != viewer || !redraw || samples.size() >= CameraCalibration.TARGETS.size()) return;
        var target = target();
        byte background = MapPalette.matchColor(new Color(32, 32, 32));
        byte yellow = MapPalette.matchColor(Color.YELLOW);
        byte white = MapPalette.matchColor(Color.WHITE);
        for (int y = 0; y < 128; y++) {
            for (int x = 0; x < 128; x++) {
                int dx = Math.abs(x - target.x()), dy = Math.abs(y - target.y());
                boolean center = dx == 0 && dy == 0;
                boolean arms = (dx == 0 && dy >= 2 && dy <= 6) || (dy == 0 && dx >= 2 && dx <= 6);
                canvas.setPixel(x, y, center ? yellow : arms ? white : background);
            }
        }
        redraw = false;
    }
}
