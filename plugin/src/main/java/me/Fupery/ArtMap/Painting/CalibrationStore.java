package me.Fupery.ArtMap.Painting;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Optional;
import java.util.Properties;
import java.util.UUID;

final class CalibrationStore {
    private final Path directory;

    CalibrationStore(Path directory) {
        this.directory = directory;
    }

    Optional<CameraCalibration.Result> load(UUID player, String signature) throws IOException {
        Path file = file(player);
        if (Files.notExists(file)) return Optional.empty();
        if (Files.size(file) > 4096) return Optional.empty();
        Properties values = new Properties();
        try (InputStream input = Files.newInputStream(file)) {
            values.load(input);
            if (!"1".equals(values.getProperty("format")) || !signature.equals(values.getProperty("geometry")))
                return Optional.empty();
            var correction = new CameraCalibration.Correction(number(values, "right"), number(values, "up"),
                    number(values, "depth"));
            double error = number(values, "worstLogicalCellError");
            return correction.plausible() && error >= 0 && error <= 1
                    ? Optional.of(new CameraCalibration.Result(correction, error)) : Optional.empty();
        } catch (IllegalArgumentException malformed) {
            return Optional.empty();
        }
    }

    void save(UUID player, String signature, CameraCalibration.Result result) throws IOException {
        var correction = result.correction();
        double error = result.worstCellError();
        if (!correction.plausible() || !(error >= 0 && error <= 1)) throw new IllegalArgumentException("Invalid calibration");
        Properties values = new Properties();
        values.setProperty("format", "1");
        values.setProperty("geometry", signature);
        values.setProperty("right", Double.toString(correction.right()));
        values.setProperty("up", Double.toString(correction.up()));
        values.setProperty("depth", Double.toString(correction.depth()));
        values.setProperty("worstLogicalCellError", Double.toString(error));
        Files.createDirectories(directory);
        Path temp = Files.createTempFile(directory, "calibration-", ".tmp");
        try {
            try (OutputStream output = Files.newOutputStream(temp)) {
                values.store(output, "ArtMap measured Bedrock calibration");
            }
            Files.move(temp, file(player), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    boolean reset(UUID player) throws IOException {
        return Files.deleteIfExists(file(player));
    }

    private Path file(UUID player) { return directory.resolve(player + ".properties"); }

    private static double number(Properties values, String key) {
        return Double.parseDouble(values.getProperty(key, "NaN"));
    }
}
