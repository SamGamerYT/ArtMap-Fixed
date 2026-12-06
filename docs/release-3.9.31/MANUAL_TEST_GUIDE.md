# Manual Bedrock and Java test guide

This is a validation prerelease. Real Bedrock camera accuracy has not been verified.
Use a copy of the server and fresh artwork. Keep a 3.9.27 backup and compare on the same server/client.

## Record the environment

Record server implementation/build, actual Minecraft version, Java runtime, ProtocolLib version,
Geyser version/commit, Floodgate version and topology, Bedrock device/build, input mode, perspective,
resource packs, and any camera/vehicle plugins. Do not include credentials or a private server address.

Use three deployment arrangements where available:

1. Java only, with neither Geyser nor Floodgate.
2. Local Geyser, without Floodgate (documented Geyser API detection).
3. Geyser plus Floodgate, including a proxy with backend Floodgate data forwarding.

On a proxy, backend Floodgate requires the documented forwarded-data setup. A remote Geyser-only
deployment has no local player detection API: ArtMap cannot identify its sessions automatically.

## Accuracy checks

Start with `bedrockCursor.ray-projection: false` and diagnostics enabled only during measurement.
Create separate NORTH, SOUTH, EAST and WEST easels, and use first-person crosshair input.
For each, paint the centre, four corners, edge midpoints and a 3x3 interior grid using distinct colours.
Compare the displayed crosshair and painted logical cell. At resolution factor 4 each logical cell
covers 4x4 map pixels, so evaluate within one logical cell, not a 128-cell expectation.

Hold pitch constant while moving horizontally. Cross the -180/180 seam while facing south.
Paint immediately after entering the easel and immediately after a fast rotation. Aim outside every
edge and behind the easel: no border pixel should be painted. Repeat after dismount, reconnect and reload.
Repeat with a Java player and confirm the existing table-cell mapping remains accurate.

Exercise left-click and right-click dye painting, colour pickup, bucket/fill/flip tools, the paintbrush
save dialog (one dialog per gesture), named saves, exiting/reentering, artwork editing, inventory
restoration and ordinary item frames after leaving. Destroy an occupied easel and disconnect while
painting; verify session cleanup and persistence. Confirm a swing/attack pair creates only one stroke.

Only then test the optional geometric model with `bedrockCursor.ray-projection: true`. Reenter the
easel after each configuration change. Confirm the diagnostics identify Bedrock for that session;
Java/unknown sessions must still use the tables even when projection is enabled.

## Measured calibration

The geometric baseline is Bukkit eye position and live item-frame centre, a 1x1-block canvas,
and zero offsets. These are model assumptions, not a measured Bedrock camera. Do not enable a
nonzero adjustment globally until you have measured it across faces, heights, and target points.

All offsets use **blocks**, not pixels or degrees:

| Setting | Positive direction |
| --- | --- |
| `eye-up` | Higher in world Y |
| `eye-right` | To the viewer's right while looking at the canvas |
| `eye-forward` | Towards the canvas |
| `plane-offset` | Out from the frame towards the viewer |
| `canvas-width`, `canvas-height` | Physical rendered artwork size |

Measure a centre aim and symmetric left/right/top/bottom targets while keeping the player seated.
Record the diagnostics' eye baseline, frame centre, yaw/pitch, intersection and logical cell.
Measure the *rendered artwork* bounds, excluding its frame. At known perpendicular distance D,
with a horizontally centred camera and centre-target pitch P, the required vertical camera offset
is `centreY - eyeY + D*tan(P)`. This relationship is only useful after verifying the plane and
distance. Edge-target angles constrain camera distance and artwork size together; one centre
sample cannot establish either. A fitted centre that worsens the corners is not a successful calibration.

Retest all cardinal faces, heights and intermediate points with the same measured values.
These settings are server-wide for detected Bedrock sessions, not individual per-device profiles.
If devices, input modes or perspectives need different corrections, leave projection disabled and
report the measurements. Do not compensate for touch targeting by fitting a crosshair camera model.

Compare classic touch, crosshair touch, mouse/keyboard and controller separately. Geyser can use
touch interaction rotation that the backend public API does not expose. Third-person/custom camera
rays and client resource-pack geometry are outside this baseline model.

Turn diagnostics off afterwards. They are sampled every two seconds per session, omit player
identifiers and include world coordinates. Share only the test measurements needed for review.

## Reload limitation with protocol translators

Use a full server restart for deployments with ViaVersion/Geyser/Floodgate. In the extra runtime
test, ViaVersion 5.12.3 deliberately kicked players on `bukkit:reload` to avoid a ProtocolLib crash;
Floodgate/ProtocolLib then reported duplicate channel handlers. The normal ArtMap-only reload
scenario is tested separately. The translator-stack reload failure is retained in the audit and is
not a supported hot-reload procedure.
