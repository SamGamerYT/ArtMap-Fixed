# ArtMap 3.9.31 — Bedrock validation prerelease

Integrated official ArtMap 3.9.30 (`372e0a79b5b00e96240ce446c0211e6d79b2485b`) into the custom
3.9.27 fork while preserving its version detection, shutdown, scheduler, material, head-texture and
language validation fixes. Includes upstream mounted left-click/PUNCH handling, session cleanup,
menu paging, ordinary-map lamination fixes and expanded regression/integration suites.

Cursor updates now include POSITION_LOOK, update both axes consistently, recompute pitch-dependent
rows on yaw-only changes, normalize signed cardinal yaw, reject true misses and initialize from
player orientation. ProtocolLib dispatches painting packets on the main thread; closed sessions and
save callbacks are guarded. Attack/swing partners and save-dialog openings are deduplicated.
Shutdown cancels/wakes head prefetch and keeps late callbacks from dereferencing a cleared
singleton; network fetch waits are bounded.

Optional Bedrock ray projection and measured camera calibration are available under `bedrockCursor`.
Projection and diagnostics are **disabled by default**. Optional Geyser/Floodgate detection uses their
documented APIs without making either plugin mandatory. Java retains its table-based mapping.

**Manual Bedrock validation is required.** No real Bedrock client was used during this release's
automated checks. The ray model uses Bukkit eye and item-frame baselines; these do not establish the
exact camera/rendering geometry of every Bedrock device, touch mode or Geyser deployment. This
prerelease does not claim that Bedrock aiming is fully resolved. See the included analysis and manual
guide before enabling the experimental projection or applying any nonzero calibration.

Use a full server restart with ViaVersion/Geyser/Floodgate. The additional translator-stack reload
test failed when ViaVersion deliberately kicked the clients and channel handlers were duplicated;
that hot-reload combination is unsupported and its failure is included in the audit.

The audit ZIP contains exact build/test/runtime results, final revision/release metadata and checksums.
Only shaded distributables are release assets. The JDK21 build targets the modern server; its bundled
AnvilGUI/ProtocolLib wrappers may require the newer runtime required by the actual server version.
The JDK17 build preserves the older core bytecode target; older server runtime coverage is limited
to the environments explicitly listed in the audit.
