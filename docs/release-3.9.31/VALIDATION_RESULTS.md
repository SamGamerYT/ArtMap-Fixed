# Final validation results

Both required full Maven runs passed **505 tests, zero failures, zero errors, zero skipped**:
`mvn clean verify` on BellSoft JDK 25.0.4 and `mvn --batch-mode --no-transfer-progress clean verify -Pjdk21`
on Temurin JDK 21.0.13.1. The supplementary JDK17 profile built with the actual Oracle JDK 17;
its Java-21-only MockBukkit harness is covered by the complete full runs rather than that compile check.

| Runtime environment (server JVM: Java 25) | Artifact / result |
| --- | --- |
| Paper 26.1.2 build 74, ProtocolLib 5.5.0-SNAPSHOT Spigot development artifact | Final JDK21 JAR: load, paint/persistence, four-cardinal exact-cell checks, session/cartography regressions and all features including reload passed. |
| Purpur 1.21.11 build 2568, same ProtocolLib | Final JDK17 JAR: complete four-phase baseline passed. Final JDK21 JAR: additional four-cardinal exact-cell test passed. |
| Purpur 26.2 build 2633, same ProtocolLib, no Geyser/Floodgate | Final JDK21 JAR: startup and shutdown passed. |
| Purpur 26.2 + Geyser 2.12.1-b1318 (dad26db) + ViaVersion 5.12.3, no Floodgate | Final JDK21 JAR: optional-plugin startup/shutdown passed; no Bedrock client. |
| Purpur 26.2 + Geyser + Floodgate 2.2.5-b141 (81b65cc) + ViaVersion | Final JDK21 JAR: optional-plugin startup/shutdown passed; no Bedrock client. |

The four-cardinal runtime test verifies the exact persisted logical cells `(6,9)`, `(24,20)` and
`(16,16)` on NORTH, SOUTH, WEST and EAST canvases. It sends LOOK and POSITION_LOOK immediately
before strokes, including wrapped south-facing yaw, and checks the compressed SQLite data.
The renderer's default logical grid is 32x32; the 128x128 underlying map is not treated as the logical grid.

Purpur 26.2 uses protocol 776, which the installed Mineflayer protocol implementation does not support.
Its supported-version list is included in `PROTOCOL_SUPPORT.json`; 26.1 is the newest implemented
protocol there. Consequently its load checks are not described as painting or camera validation.
There was no real Bedrock client on any environment. Manual Bedrock validation is required.

## Failed attempts and limitations retained for review

* Early full Maven attempts exposed a missing merge import, Windows package-case collisions,
  incompatible JUnit engines and a Windows classpath resource separator. They were fixed and followed
  by the complete green verification runs. A random-player/static-cache test isolation issue was also fixed.
* A real shutdown smoke test exposed a head-prefetch singleton race. Debugger evidence showed the
  singleton null while the owning plugin remained valid. The final fix cancels/wakes prefetch, keeps
  the owner reference and bounds HTTP waits; three new regressions account for the final 505 tests.
* Extra cardinal-test attempts initially violated ArtMap's one-second dismount cooldown. The final
  fixture waits through it and verifies the server has actually dismounted the player before re-entry.
  Its mount helper also verifies the canvas exists on the server before changing tools, retrying that
  initial interaction rather than repeatedly clicking an empty frame with dye. Earlier failures remain logged.
* The additional full-suite test with ViaVersion/Geyser/Floodgate failed at `bukkit:reload`: ViaVersion
  explicitly kicked all players to avoid a ProtocolLib crash, followed by duplicate channel-handler errors.
  This is retained as a failed, unsupported translator-stack hot-reload scenario, not relabeled as passed.
  Use a full server restart with these plugins. The required complete baseline reload scenarios passed.
* Bundled factor-1/2 lookup tables contain inconsistent terminal intervals in column zero. Out-of-bounds
  samples fail closed; default factor 4 is unaffected. These cases are asserted and documented in the analysis.

Earlier runs labelled `-final` predate the last head-prefetch followup. Their result JSON identifies that
source state and exact artifact hash. The `-release` runs identify the final distributables by SHA-256.
The complete Maven, runtime, debugger and earlier failed-attempt evidence is packaged in the audit.

## Final distributables

* `ArtMap-JDK17-3.9.31.jar`: 870778 bytes; SHA-256 `090f23817eafee47425c8b7e5382825aa1b0ad3dc414e75c2fe8364fda80cd3d`.
* `ArtMap-JDK21-3.9.31.jar`: 872589 bytes; SHA-256 `2ab73d04b342353ec6daa5bd924586faead24129328b88217bd472a75146cbd0`.
