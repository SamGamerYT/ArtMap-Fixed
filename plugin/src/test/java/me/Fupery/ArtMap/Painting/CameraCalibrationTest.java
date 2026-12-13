package me.Fupery.ArtMap.Painting;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import me.Fupery.ArtMap.Easel.Easel;
import org.bukkit.Location;
import org.bukkit.block.BlockFace;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.mockito.Mockito.*;

class CameraCalibrationTest {
    @Test void solvesPhysicalTranslationsAndPlaneDistanceInEveryFacingAndScale() {
        for (BlockFace face : List.of(BlockFace.NORTH, BlockFace.SOUTH, BlockFace.EAST, BlockFace.WEST)) {
            for (int factor : new int[] {1, 2, 4}) {
                var samples = targets(face, factor, false);
                var result = CameraCalibration.fit(samples, 128 / factor).orElseThrow();
                assertEquals(.17, result.correction().right(), 1e-6);
                assertEquals(-.22, result.correction().up(), 1e-6);
                assertEquals(.31, result.correction().depth(), 1e-6);
                assertTrue(result.worstCellError() < .001);
                var third = samples.get(2);
                var hit = third.ray().project(result.correction());
                assertEquals(120 / factor, hit.x());
                assertEquals(120 / factor, hit.y());
            }
        }
    }

    @Test void wrongHoldoutOrInsufficientDataCannotReplaceProfile() {
        var samples = targets(BlockFace.NORTH, 4, false);
        assertTrue(CameraCalibration.fit(samples.subList(0, 5), 32).isEmpty());
        assertTrue(CameraCalibration.fit(targets(BlockFace.NORTH, 4, true), 32).isEmpty());
        var noMovement = CameraCalibration.TARGETS.stream()
                .map(target -> new CameraCalibration.Sample(samples.get(0).ray(), target)).toList();
        assertTrue(CameraCalibration.fit(noMovement, 32).isEmpty());
    }

    @Test void persistenceRejectsWrongGeometryAndCorruptDataAndSupportsReset(@TempDir Path dir) throws Exception {
        var store = new CalibrationStore(dir);
        UUID id = UUID.randomUUID();
        var measured = new CameraCalibration.Result(new CameraCalibration.Correction(.1, -.3, .2), .25);
        store.save(id, "geometry-v1", measured);
        assertEquals(measured, new CalibrationStore(dir).load(id, "geometry-v1").orElseThrow());
        assertTrue(store.load(id, "new-geometry").isEmpty());
        assertThrows(IllegalArgumentException.class, () -> store.save(id, "geometry-v1",
                new CameraCalibration.Result(measured.correction(), 1.01)));
        assertEquals(measured, store.load(id, "geometry-v1").orElseThrow());
        assertTrue(store.reset(id));
        assertTrue(store.load(id, "geometry-v1").isEmpty());
        Files.writeString(dir.resolve(id + ".properties"), "format=1\ngeometry=geometry-v1\nright=NaN");
        assertTrue(store.load(id, "geometry-v1").isEmpty());
    }

    @Test void migratesExplicitProjectionAndKeepsUnmeasuredAutoOptIn() {
        var upgraded = new YamlConfiguration();
        upgraded.addDefault("bedrockCursor.mode", "auto");
        assertEquals(BedrockCursorMode.AUTO, BedrockCursorMode.configured(upgraded));
        upgraded.set("bedrockCursor.ray-projection", true);
        assertEquals(BedrockCursorMode.PROJECTION, BedrockCursorMode.configured(upgraded));
        upgraded.set("bedrockCursor.mode", "calibrated");
        assertEquals(BedrockCursorMode.CALIBRATED, BedrockCursorMode.configured(upgraded));
        upgraded.set("bedrockCursor.mode", "invalid");
        assertEquals(BedrockCursorMode.LEGACY, BedrockCursorMode.configured(upgraded));
    }

    @Test void stationaryPacketRetainsAimAndInvalidRotationRequiresRecovery() {
        var aim = new AimRotation();
        assertFalse(aim.valid());
        aim.receive(12, -15, "LOOK", 1_100_000_000L);
        aim.receive(372, -15, "POSITION_LOOK", 1_120_000_000L);
        assertFalse(aim.settled(1_000_000_000L, 1_250_000_000L));
        assertTrue(aim.settled(1_000_000_000L, 1_350_000_000L));
        assertFalse(aim.settled(1_250_000_000L, 2_350_000_000L));
        assertEquals(10_000_000_000L, aim.age(11_120_000_000L));
        aim.receive(83, 105, "LOOK", 11_200_000_000L);
        assertFalse(aim.valid());
        assertEquals(372, aim.yaw());
        aim.receive(-17, 20, "LOOK", 11_300_000_000L);
        assertTrue(aim.valid());
        assertEquals(-17, aim.yaw());
    }

    private static List<CameraCalibration.Sample> targets(BlockFace face, int factor, boolean wrongHoldout) {
        var config = new YamlConfiguration();
        config.set("bedrockCursor.plane-offset", .12);
        config.set("bedrockCursor.canvas-width", .94);
        config.set("bedrockCursor.canvas-height", 1.08);
        var aim = new BedrockAim(config, factor);
        var frame = new Location(null, 10, 60, -4);
        var easel = mock(Easel.class);
        when(easel.getCanvasLocation()).thenReturn(frame);
        when(easel.getFacing()).thenReturn(face);
        var player = mock(Player.class);
        var samples = new ArrayList<CameraCalibration.Sample>();
        int nx = face.getModX(), nz = face.getModZ();
        for (var target : CameraCalibration.TARGETS) {
            // Build the actual sight line between explicit world-space points, independent of the projection solver.
            double seatDistance = 1.3 + .08 * samples.size();
            double bx = frame.getX() + nx * seatDistance, bz = frame.getZ() + nz * seatDistance;
            when(player.getEyeLocation()).thenReturn(new Location(null, bx, 60.08, bz));
            double cameraX = bx + nz * .17 + nx * .31, cameraZ = bz - nx * .17 + nz * .31;
            double targetRight = ((target.x() + .5) / 128 - .5) * .94;
            if (wrongHoldout && samples.size() == 7) targetRight += .14;
            double dx = frame.getX() + nx * .12 + nz * targetRight - cameraX;
            double dz = frame.getZ() + nz * .12 - nx * targetRight - cameraZ;
            double dy = 60 + (.5 - (target.y() + .5) / 128) * 1.08 - (60.08 - .22);
            float yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            float pitch = (float) Math.toDegrees(Math.atan2(-dy, Math.hypot(dx, dz)));
            samples.add(new CameraCalibration.Sample(aim.ray(player, easel, yaw, pitch), target));
        }
        return samples;
    }
}
