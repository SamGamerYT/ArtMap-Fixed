# Validate a real Bedrock client

Use an isolated easel and disposable blank artwork on a server with the prerelease. Record Java server version, ProtocolLib build, Geyser and Floodgate build and topology, Bedrock version and device, input mode, camera perspective, UI/FOV and pack state. Use first person and fixed centre crosshair throughout. Use empty hand or dye, and hold still briefly before each calibration swing.

1. With 3.9.31, record the existing cursor configuration and test centre, corners, edge midpoints and several interior cells. Record intended and actual logical coordinates. Keep the same server, device and placement for the matched 3.9.32 test.
2. On 3.9.32, mount and run `/art calibrate status`. Confirm provider and active mode. If platform is Java/unknown, verify Geyser is local or that Floodgate data reaches this backend. Record the fallback reason.
3. With the default `auto` mode, run `/art calibrate start`. For each target, aim at the yellow dot, pause briefly, then swing once. Confirm the original map returns and the reported profile passes. Check that cancellation during a second attempt restores the same artwork. `/art calibrate reset` removes the per-account profile.
4. Test independently on the original or a removable reference map. For every tested point, compare the crosshair cell and the centre cell actually written. Use centre, all four corners, four edge midpoints and at least four interior points. Mark a pass only if both axes differ by at most one logical cell for every point. The calibration targets alone are insufficient for runtime acceptance.
5. Repeat with the same profile on north, south, east and west facing easels, after remounting and `/art calibrate use`, and after rejoining. Try measured off-canvas clicks and immediate post-turn clicks, keeping those separate from settled results. Record drops and duplicate strokes even when a repeated stroke sends the same colour.
6. Compare against a Java client under the same Java-server settings. Check death/dismount, easel destruction, disconnect, remount, inventory restoration and save/reopen. On a proxy, check Floodgate forwarding and a Java connection through the same proxy.
7. Use the trace for discrepant strokes, including whether the click precedes the new rotation. Include only test coordinates you are comfortable sharing.

Record per stroke:

| Client / mode | Facing | Remount trial | Target | Intended x,y | Painted x,y | Max axis error | Trace sequence |
|---|---|---|---|---|---|---|---|
| | | | | | | | |

A validated profile is specific to the tested view and setup. If switching device, input mode, camera perspective or resource pack, repeat the measurements. Free-tap aiming and third person are outside the calibration model.
