package me.Fupery.ArtMap.Painting;

import java.util.List;
import java.util.Optional;

/** Fits canvas-local origin translation while keeping configured map dimensions fixed. */
final class CameraCalibration {
    record Correction(double right, double up, double depth) {
        static final Correction ZERO = new Correction(0, 0, 0);

        boolean plausible() {
            return Math.abs(right) <= 1 && Math.abs(up) <= 1 && Math.abs(depth) <= 1;
        }
    }

    record Target(String name, int x, int y) {
        double u() { return (x + .5) / 128; }
        double v() { return (y + .5) / 128; }
    }

    static final List<Target> TARGETS = List.of(
            new Target("centre", 63, 63), new Target("upper-left", 7, 7),
            new Target("lower-right", 120, 120), new Target("upper-right", 120, 7),
            new Target("lower-left", 7, 120), new Target("top edge", 63, 7),
            new Target("right edge", 120, 63), new Target("bottom edge", 63, 120),
            new Target("left edge", 7, 63), new Target("interior", 86, 41));
    static final int TRAINING_COUNT = 5;

    record Sample(BedrockAim.Ray ray, Target target) {}
    record Result(Correction correction, double worstCellError) {}

    static Optional<Result> fit(List<Sample> samples, int cells) {
        if (samples.size() != TARGETS.size() || cells <= 0) return Optional.empty();
        for (int i = 0; i < samples.size(); i++) {
            var sample = samples.get(i);
            if (!TARGETS.get(i).equals(sample.target()) || !sample.ray().supported()) return Optional.empty();
        }
        List<Sample> training = samples.subList(0, TRAINING_COUNT);
        var horizontal = training.stream().map(s -> new Axis(s.ray.rightSlope(),
                (s.target.u() - .5) * s.ray.width() - s.ray.right() - s.ray.depth() * s.ray.rightSlope())).toList();
        var vertical = training.stream().map(s -> new Axis(s.ray.upSlope(),
                (.5 - s.target.v()) * s.ray.height() - s.ray.up() - s.ray.depth() * s.ray.upSlope())).toList();
        double horizontalSlope = horizontal.stream().mapToDouble(Axis::slope).average().orElseThrow();
        double verticalSlope = vertical.stream().mapToDouble(Axis::slope).average().orElseThrow();
        double right = horizontal.stream().mapToDouble(Axis::shift).average().orElseThrow();
        double up = vertical.stream().mapToDouble(Axis::shift).average().orElseThrow();
        double hVariance = variance(horizontal, horizontalSlope);
        double vVariance = variance(vertical, verticalSlope);
        if (hVariance < .01 || vVariance < .01) return Optional.empty();
        double depth = (covariance(horizontal, horizontalSlope, right) + covariance(vertical, verticalSlope, up))
                / (hVariance + vVariance);
        Correction correction = new Correction(right - depth * horizontalSlope, up - depth * verticalSlope, depth);
        if (!correction.plausible()) return Optional.empty();

        double worst = 0;
        for (Sample sample : samples) {
            CanvasProjection.Hit hit = sample.ray.project(correction);
            if (!hit.onCanvas()) return Optional.empty();
            double error = cells * Math.max(Math.abs(hit.u() - sample.target.u()), Math.abs(hit.v() - sample.target.v()));
            if (!(error <= 1)) return Optional.empty();
            worst = Math.max(worst, error);
        }
        return Optional.of(new Result(correction, worst));
    }

    private record Axis(double slope, double shift) {}

    private static double variance(List<Axis> points, double mean) {
        return points.stream().mapToDouble(p -> (p.slope - mean) * (p.slope - mean)).sum();
    }

    private static double covariance(List<Axis> points, double meanSlope, double meanShift) {
        return points.stream().mapToDouble(p -> (p.slope - meanSlope) * (p.shift - meanShift)).sum();
    }
}
