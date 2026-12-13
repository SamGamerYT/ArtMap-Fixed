# Cursor diagnostic CSV

Disabled by default. An in-game operator with `artmap.admin` can run `/art cursortrace start` while mounted and `/art cursortrace stop` to write `plugins/ArtMap/bedrock-cursor-trace.csv`. Dismount also exports. One recorder can run across the server. It keeps the first 1,024 event rows of one selected session in memory and replaces the prior export atomically. Start a new trace for additional scenarios.

Each UTF-8 CSV row contains sequence and elapsed monotonic nanoseconds, platform/provider/mode, packet and event, source and age of the last valid rotation, yaw/pitch in degrees, server feet/eye/vehicle coordinates and type, Java frame centre/facing, configured plane, effective ray origin, measured right/up/depth correction, width/height, world-space intersection, normalized u/v, logical coordinates, calibration target, write count, first written cell and whether the targeted cell was among the writes.

Blank values are unavailable or inapplicable and `NaN` denotes a missing intersection. Corrections and world positions are in blocks. The selected logical cell and the actual writes are distinct: fill or flip may write multiple cells, and an accepted brush invocation can perform no writes. In legacy mode the projection fields show the configured baseline for comparison when geometry/rotation are available, while the logical coordinates come from the lookup table. Rotation age can be high without motion and is not itself proof of staleness.

The export excludes player names, UUIDs, IP addresses and world names. Absolute world coordinates remain present for geometric analysis. The recording's own private coordinates, profile file and images are excluded from the release audit.
