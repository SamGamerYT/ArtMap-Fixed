# Bedrock cursor analysis

## Evidence and diagnosis

[Geyser issue 6128](https://github.com/GeyserMC/Geyser/issues/6128) reports inaccurate ArtMap aiming
with Geyser 2.9.2-b1038, commit `2ba76f0`, without a device version, dump, reproduction measurements,
or a confirmed fix. No real Bedrock client was available during this work. This release does **not**
establish a single Bedrock-specific root cause or claim that camera accuracy is fully resolved.

The optional runtime load checks used Geyser 2.12.1-b1318 (`dad26db`). Its pinned movement,
mount, Geyser API and CameraData sources were inspected as well. They retain the relevant rotation
translation, separate touch rotation and camera-control API constraints described here. That build
targets Java protocol 26.3, so ViaVersion is required for its client connections to a 26.2 backend;
a plugin load test alone does not prove a working Bedrock connection.

The strongest confirmed ArtMap defects were:

* Only LOOK rotations were registered; POSITION_LOOK was ignored.
* Changing yaw selected different pitch bounds without recomputing Y if pitch stayed unchanged.
* The cursor began at an arbitrary middle pixel instead of using the player's initial rotation.
* EAST/WEST shared an unsigned offset and the adjustment depended on yaw's sign. Cardinal offsets
  are now signed and the relative yaw is normalized after subtracting the canvas orientation.
* Coordinates outside the tables were clamped before mapping. True misses now remain misses.
* The inbound callback performed inventory/world work without requiring main-thread execution.

The [reported Geyser movement implementation](https://github.com/GeyserMC/Geyser/blob/2ba76f0/core/src/main/java/org/geysermc/geyser/translator/protocol/bedrock/entity/player/input/BedrockMovePlayer.java)
sends rotation-only packets while mounted and position/rotation packets when appropriate off a vehicle.
It unwraps yaw and preserves separate touch interaction rotation. Therefore missing POSITION_LOOK is a
real coverage gap, but is not sufficient evidence for the mounted Bedrock report's root cause.

[Mount translation](https://github.com/GeyserMC/Geyser/blob/2ba76f0/core/src/main/java/org/geysermc/geyser/util/EntityUtils.java)
uses passenger/mount-specific height and rider-seat metadata. The
[armor stand translator](https://github.com/GeyserMC/Geyser/blob/2ba76f0/core/src/main/java/org/geysermc/geyser/entity/type/living/ArmorStandEntity.java)
also adjusts invisible armor stands. These support camera geometry as a plausible contributor, not
a measured constant to copy into ArtMap. Geyser translates
[item frames to blocks at floored entity positions](https://github.com/GeyserMC/Geyser/blob/2ba76f0/core/src/main/java/org/geysermc/geyser/entity/type/ItemFrameEntity.java),
which is another reason Java entity geometry cannot be advertised as an exact Bedrock rendered plane.

[AuthInput translation](https://github.com/GeyserMC/Geyser/blob/2ba76f0/core/src/main/java/org/geysermc/geyser/translator/protocol/bedrock/entity/player/input/BedrockPlayerAuthInputTranslator.java)
can process action inputs before forwarding that input's movement. ArtMap uses the latest preceding
received rotation, preserving protocol order; it cannot recover a future rotation or the private touch ray.
Touch controls, third-person cameras, resource packs and camera extensions remain manual validation targets.

## Implemented mapping

Java and unclassified players keep the bundled lookup tables (resolution factors 1, 2 and 4).
For each complete rotation, relative yaw is wrapped to [-180,180), X selects the column, and the
current pitch is evaluated against that column's pitch boundaries. Table limits define misses.
All bundled cell interiors are regression-tested against the independently generated table data.

The bundled factor-1 and factor-2 data have a nonmonotonic terminal pitch boundary in column zero
(last boundary 31.4 degrees, below some preceding intervals). Such samples outside the declared
outer boundary fail closed and are asserted as misses; the binary resources were not silently
regenerated. This affects a few lower-left cells only at those nondefault resolutions. The default
factor-4 table does not contain that inconsistency. Its cell interiors retain their mapping.

Experimental `bedrockCursor.ray-projection` defaults to **false**. When enabled, only a player
identified by a documented optional API receives the geometric mapping:

1. Read Bukkit eye location and the live item-frame location/facing on the main thread.
2. Use frame centre as the baseline plane centre; physical width/height default to one block.
   This is an explicit model assumption, not a verified Bedrock rendering measurement.
3. Apply optional measured camera-origin offsets (blocks): world up, viewer right, and towards canvas.
   An optional plane offset moves the centre towards the viewer. Every default offset is zero.
4. For yaw Y and pitch P, direction is `(-sin(Y) cos(P), -sin(P), cos(Y) cos(P))`.
5. Intersect that ray with the front-facing plane. Parallel, backward, zero-distance and nonfinite
   intersections are rejected. The viewer-right axis is `(normal.z, 0, -normal.x)`; up is world Y.
6. `u = 0.5 + dot(hit-centre,right)/width`, `v = 0.5 - (hit.y-centre.y)/height`.
   Accept only `0 <= u,v <= 1`. Quantize into `128 / resolutionFactor` cells; only the exact
   inclusive upper boundary maps to the last cell. A miss is never clamped to an edge.

The [public CameraData API](https://github.com/GeyserMC/Geyser/blob/2ba76f0/api/src/main/java/org/geysermc/geyser/api/bedrock/camera/CameraData.java)
controls camera effects and perspectives; it does not supply a measured client aim origin/direction.
Bukkit eye location is consequently only a baseline. Enabling projection without calibration cannot
be represented as exact Bedrock support. The manual guide specifies measurements and limitations.

## Optional API handling

`BedrockPlayers` reflectively calls documented
[`GeyserApi.api().isBedrockPlayer(UUID)`](https://geysermc.org/wiki/geyser/api/) and
[`FloodgateApi.getInstance().isFloodgatePlayer(UUID)`](https://geysermc.org/wiki/floodgate/api/).
Either positive result classifies the session. Missing classes, initialization failures and incompatible
APIs fall back safely. Only class-name strings are linked in ArtMap; there is no shaded implementation,
mandatory API dependency, unconditional optional-class reference or player-name heuristic.
Soft dependencies establish local plugin loading order. Local Geyser-only servers are supported by the
detector. Proxy deployments need backend Floodgate with forwarded data configured as its documentation
requires. A remote Geyser-only proxy exposes no local detection API; such players remain unclassified.

## Packets, lifecycle and threading

ProtocolLib 5.3's typed float modifier and modern move-player subclasses identify yaw/pitch as the two
float fields; positions are separate doubles. Both LOOK and POSITION_LOOK use that typed layout with
safe reads. Unsupported layouts fail without inventing a rotation. Upstream USE_ENTITY action decoding
and version-selected ARM_ANIMATION/PUNCH handling are preserved.

The listener requests documented
[`ListenerOptions.SYNC`](https://github.com/dmulloy2/ProtocolLib/blob/master/src/main/java/com/comphenix/protocol/events/ListenerOptions.java).
ProtocolLib dispatches all registered inbound types on the main thread. ArtMap adds no packet-thread
world access, blocking wait or application-level queue. Rotation and immediate strokes execute in order.
The receiver rejects callbacks after disable and sessions reject updates after close. Save-dialog tasks
validate the same live session before opening or saving. Singleton cleanup and task cancellation cover
partial startup and disable.

A real shutdown check also exposed a pre-existing head-prefetch callback dereferencing the cleared
singleton. The debugger reproduced `ArtMap.instance() == null` while `this.plugin != null` in
`HeadsCache.updateTexture`. The cache now uses its owning plugin, stops pending/in-flight prefetch,
limits HTTP connect/read waits to five seconds, and rejects stopped-worker cache updates. The audit
includes this debugger evidence and assertions for queued work and an interrupted worker.

Opposite attack/swing partners within 150 ms are treated as one gesture in either order, independently
of brush cooldowns; ordinary same-type swings still use existing cooldowns. This is a bounded protocol
deduplication window, not a coordinate correction. Two distinct opposite-type gestures closer than that
window are indistinguishable. Save dialogs are additionally guarded against duplicate openings.

Diagnostics default off and emit at most one sample per session every two seconds: classification,
packet source, rotation, Bukkit eye baseline, frame centre/facing, geometric intersection, logical cell
and off-canvas state. They omit player identifiers but include world coordinates; enable only while testing.
