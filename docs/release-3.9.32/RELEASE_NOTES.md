# ArtMap 3.9.32 Bedrock calibration prerelease

- Clear mount diagnostics show whether Geyser or Floodgate recognized the player and which cursor mode runs.
- Selected Bedrock projection uses current eye and frame geometry at stroke time and the last ordered camera rotation received by ArtMap.
- `/art calibrate start` measures and checks a per-account correction using ten overlay targets. `use` reselects it on a later mount. `status`, `cancel` and `reset` manage the measurement and profile.
- `/art cursortrace start` records the operator's mounted test session to a bounded CSV export on stop or dismount.

Use the JDK21 distributable for Paper and Purpur 26.x, with the Java runtime those servers require. The supplementary JDK17 build targets Java 17 for ArtMap's own classes and includes Java 21 bytecode in version-specific AnvilGUI wrappers for newer Minecraft versions. The JDK17 label is a compiler target for the plugin core. Install a ProtocolLib version compatible with your Minecraft server.

Real Bedrock painting in 3.9.31 showed visible displacement. The 3.9.32 correction still needs real-client validation against the one-logical-cell threshold in the manual test guide. Stable release promotion requires those measurements.
