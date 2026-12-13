# Bedrock calibration design

With a cardinal canvas, the local basis is horizontal viewer-right, world-up and the frame normal toward the viewer. Given a sight direction, let its two slopes be the right/up components divided by its rate of approach to the plane. Let `r,u,d` be the measured server eye relative to the configured plane in that basis. The proposed hit is

```text
hitRight = (r + rightCorrection) + (d + depthCorrection) * rightSlope
hitUp    = (u + upCorrection)    + (d + depthCorrection) * upSlope
```

The solver fits a separate right and up intercept and one common depth parameter by least squares. Plane offset and camera depth cannot be independently identified from these targets, so depth represents their combined effect. Width and height come from the configured baseline. Different rendered dimensions can masquerade as different depth at a fixed seat or make the model fail. Repeating across orientations, geometry and remounts is part of manual validation.

The fit uses centre and four inset corners. The four edge midpoints and one interior point are withheld from the fit. Targets use known texel centres. Projection must land within one logical cell in both axes at every target, with a finite ray directed toward the plane, sufficient slope variation and each correction within one block. The border and cell conversion occur after projection. Factor 4 is 32 × 32 logical cells on a 128 × 128 texture.

The temporary contextual map renderer shows one target at a time. Swinging confirms the target after a changed, settled packet rotation. The interaction consumes the swing/attack while the overlay is active. The renderer can be removed on cancel, dismount, disconnect, clear, destruction and shutdown. The overlay never writes to the artwork buffer, inventory or database.

A single private profile per player UUID is atomically replaced under `plugins/ArtMap/bedrock-calibration/` after validation. Its format and signature bind it to the current server version, provider, resolution and configured geometry. Missing, mismatched or malformed data falls back to legacy. Successful calibration selects the profile for that mount. `/art calibrate use` reselects a compatible profile after remounting, including after a restart. This explicit choice matters when the same account switches device, perspective, resource pack or controls. Exact effective geometry and input/perspective are not verified by the server, so use the same fixed centre crosshair first-person setup under which you measured the profile. Free-tap and third person require a different interaction model.

## Server configuration

- `bedrockCursor.mode` accepts `auto`, `calibrated`, `legacy` and `projection`. Auto and calibrated both use legacy until a compatible profile is measured or chosen on the mount. Legacy forces the existing lookup. Projection uses the configured baseline without per-account calibration and is experimental.
- If mode is absent, an existing `ray-projection: true` selects projection. An absent or false legacy key selects auto. An explicit mode takes precedence, and an invalid value fails to legacy. Existing files are read in place.
- `eye-up` in blocks moves the origin toward world-up. `eye-right` moves it toward the painter's right. `eye-forward` moves it toward the canvas.
- `plane-offset` in blocks moves the reference plane toward the painter when positive. `canvas-width` and `canvas-height` are positive rendered extents in blocks. Defaults are an unshifted frame-centred plane and width/height of one block.
- `diagnostics` logs mount platform/provider and cursor selection. `/art cursortrace start` enables the separate packet/stroke recorder for an operator's mounted session.
