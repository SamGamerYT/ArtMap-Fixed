# ArtMap 3.9.32 audit

1. The 3.9.31 recording shows visibly displaced red strokes. That release's Java and synthetic tests left the rendered Bedrock camera unmeasured.
2. The active mode in the live recording is unknown. By default, 3.9.31 selected legacy even when Geyser or Floodgate positively identified the player. The mode also stayed legacy when both local API checks failed. 3.9.32 reports these paths explicitly.
3. The Bukkit eye, frame entity centre and one-block surface are geometry baselines. Geyser sends separate rider metadata and a Bedrock block-entity frame. The clip does not identify the dominant offset or establish its magnitude.
4. A selected, validated per-account correction compensates for measured scene-local right, up and depth displacement. The fit can be rejected if actual behavior does not match this model.
5. Projection reads the current eye and frame immediately before painting and uses the latest valid LOOK or POSITION_LOOK. A click that Geyser forwards first still uses the previous received rotation. Normal painting has no extra scheduling delay.
6. Guided calibration overlays ten targets over the map renderer. Five give the fit and five independently check its prediction. The complete run must pass the one-cell threshold before the profile is written. An invalid or cancelled run leaves the prior profile in place.
7. Java and unknown platforms use legacy. Bedrock auto/calibrated modes fall back to legacy until the painter validates or explicitly selects a profile for the mount. An existing explicit ray-projection opt-in continues to select experimental projection.
8. The Java lookup tables, shared easel geometry and input dispatch order are preserved. Full runtime assertions and artifact hashes are recorded separately.
9. See the runtime matrix and logs included in the audit. Java clients and optional-provider startup are distinct from Bedrock rendering.
10. The real Bedrock one-cell acceptance target has not been measured on 3.9.32. The release is a prerelease.

Upstream ArtMap 3.9.30 remains part of the fork history. The audit compares the complete 3.9.32 source to the custom 3.9.31 tag.
