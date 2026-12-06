# ArtMap 3.9.31 audit

This audit covers integration, cursor corrections, regression validation, release artifacts and known
limits. The final audit package adds `RELEASE_STATUS.json`, `ARTIFACT_METADATA.json`, `TEST_SUMMARY.json`,
runtime results/logs, full diffs and the final git history. Those generated files provide the exact
final commit, tag, release URL, hashes and observed pass/fail counts without a self-referential commit hash.

## Scope and provenance

Previous custom version: 3.9.27, commit `c605afd76925f87647268dcad3bc576bc137b190`.
Official upstream: 3.9.30, commit `372e0a79b5b00e96240ce446c0211e6d79b2485b`.
New custom version: 3.9.31. Existing GitHub releases and remote tags were checked before selection.
See `UPSTREAM_MERGE_REPORT.md` for the backup branch, history-preserving merge and every previous
custom patch disposition. The exact conflict list accompanies this report.

## Painting conclusions

Confirmed defects in packet coverage, stale coordinate dependencies, initial state and yaw handling
were corrected and regression-tested. Camera/rendering mismatch remains a plausible additional
Bedrock-specific cause. No real Bedrock device was available. The optional geometric model remains
disabled by default, uses explicit assumptions, and requires measured calibration and manual testing.
See `BEDROCK_CURSOR_ANALYSIS.md` for sources, formulas, APIs, protocol assumptions and thread safety.

Java's established table mapping is preserved for valid table cells. Intentional differences are
consistent Y updates, signed yaw normalization, verified initial orientation and rejection of genuine
misses. The table regression checks cover every logical cell interior at supported resolutions and
cardinal offsets. No arbitrary pixel, pitch or sensitivity correction is applied.

## Validation policy

The standalone benchmark in `CursorTest.java` is not counted as a regression test. Real JUnit tests
cover ray intersections, cardinal axes, boundaries/misses, resolutions, invalid inputs, table cell
compatibility, constant-pitch yaw changes, initial rotation, immediate strokes, optional APIs,
Bedrock/Java path selection, teardown, click pairing, shutdown failures, version parsing and YAML keys.
Upstream's expanded tests remain present and run. Final totals and any skips are recorded in the
test summary and raw Surefire XML. Earlier failed attempts are retained and identified as superseded.

Runtime testing uses the upstream Mineflayer paint/regression/features clients against isolated local
servers, with a local runner where Docker is absent. Each completed environment's actual results are
packaged. Mineflayer is a Java client; its success cannot prove Bedrock camera accuracy. A server load
check does not prove painting accuracy. Unsupported protocol versions are not passed off as tested.

The standard required command is `mvn clean verify`. Additional JDK profiles and the actual runtimes
used are listed in `COMMANDS.md` and build logs. The upstream JDK17 pipeline skips the Java-21-only
MockBukkit harness; any older-artifact compile check is supplementary to the complete release
regression suite, never a replacement for a failing test run.

## Artifact and publication checks

All project versions/internal dependencies, including DataTables, use 3.9.31. `plugin.yml` is filtered
from that version. The shaded JAR must contain the plugin, API, compatibility classes, DataTables,
AnvilGUI and resources; ProtocolLib remains required/provided, and Geyser/Floodgate remain optional.
The original/unshaded JAR is not a release asset. Metadata inspection records class versions and
SHA-256 for each distributable. Server-specific wrappers can have higher class versions than the core.

Publication is a GitHub **prerelease** because actual Bedrock validation is unavailable. Build or
automated regression failure blocks publication. No force push, overwrite of release tags or upstream
push is permitted. The generated release status records what was actually pushed and published.

## Audit package boundaries

The package contains final project-owned source and test trees, resources, POMs, relevant CI/build
configuration, changelog, generated plugin metadata, reports, diffs, logs and checksums. ZIP names use
portable `/` separators. It excludes `.git`, IDE state, dependency caches/binaries, real server data,
credentials, node_modules, full generated build trees and the pre-existing user archives.
The audit ZIP's own SHA-256 is written alongside it after packaging.

Remaining limitations include real Bedrock validation, private touch/camera rays, unknown proxy-only
Geyser sessions without backend metadata, per-device calibration, and server/protocol versions not
explicitly exercised. Consult runtime results for the exact Purpur 26.2 validation level.
An additional full-suite run with Geyser/Floodgate/ViaVersion reached the reload scenario and failed:
ViaVersion 5.12.3 explicitly kicked clients on reload, followed by duplicate channel-handler errors.
This external-stack hot-reload limitation is reported separately from the complete baseline suite;
the failed run is preserved, not relabeled as a pass. Such deployments require a full restart.
