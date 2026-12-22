ArtMap automatically raises the easel seat by 0.24375 blocks for players detected through Geyser or Floodgate on Minecraft 1.20.2 and newer. The change compensates for the difference between Java's armor stand rider attachment and Geyser's translated seat metadata. Java seating and the bundled painting cursor retain their existing behavior.

Replace the shaded JAR and restart. Existing settings need no edits and painters do not need calibration or setup.

Use the JDK21 artifact for current servers. The JDK17 artifact retains the older ArtMap core bytecode target. Use the Java version required by your server.

Both Maven profiles passed 513 tests. Code-driven server and Java-client checks are recorded in the release audit. The visible Bedrock crosshair accuracy target remains unverified, so this is a prerelease.