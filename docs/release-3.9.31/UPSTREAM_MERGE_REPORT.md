# Upstream merge report

The starting custom release was 3.9.27 at `c605afd76925f87647268dcad3bc576bc137b190`.
The merge base was `66f3deee60e2edbffb5289f96242523a69e7a37d`. The three custom commits
after that base were `fcfc64a`, `69667c4`, and `c605afd`. The first two largely undo
one another: the net custom tree difference at the start comprised 42 files.
Their commit subjects alone are therefore not an accurate inventory of surviving behavior.

`backup/pre-3.9.30-integration-20261206` preserves the starting HEAD. Tracked files were clean.
The existing untracked `!libs/`, 3.9.27 audit ZIP/checksum and `audit-work/` were left in place.
The official remote is `upstream`; its tags were fetched as `refs/tags/upstream/*`, with automatic
tag following disabled. `upstream/3.9.30^{commit}` was verified as
`372e0a79b5b00e96240ce446c0211e6d79b2485b` before merging.

Integration used `git merge --no-ff --no-commit upstream/3.9.30`. The completed merge commit
is `3d5318c`; both the previous custom history and the official release are ancestors.
No source archive was copied over the repository, no history was reset, and no tag was overwritten.
All pushes target the GitHub fork's `origin`, never the GitLab project.

## Conflicts and patch reconciliation

The full conflict list is included in the audit as `merge-conflicts.txt`.

| Area / previous custom patch | Final disposition |
| --- | --- |
| Parent, API, plugin and compatibility POM versions | Conflict between custom 3.9.27 and upstream's stale 3.9.28 build version. Integrated upstream build/dependency changes, then versioned every project module and internal dependency to custom 3.9.31, including DataTables. |
| `Version.java` | Reconciled: reflective `Bukkit.getMinecraftVersion()` discovery and labeled MC extraction retained; invalid runtime values fall back. Upstream numeric-prefix parsing and server precision padding retained. Plugin comparison precision is unchanged. |
| `VersionHandler.java` | Custom modern-version fallback combined with upstream `v26_3`; the 26.3 PUNCH selection remains intact. |
| `ArtMap.java` | Partial-startup null checks, isolated cleanup failures and singleton clearing retained. Packet receiver and plugin tasks are also cleaned up if startup failed before ArtistHandler existed. |
| `ArtistHandler.java` | Upstream remove-before-end session cleanup (#376) combined with custom null-safe protocol access and receiver cleanup in `finally`. Offline/stopped bookkeeping is cleared on shutdown. |
| `Scheduler.java` | Upstream removed unused `callSync`/future helpers; retained these public custom helpers, including interrupt restoration and notify-in-finally, to avoid removing custom API behavior. No new packet code uses blocking `callSync`. |
| `SchedulerTest.java` | Upstream scheduling tests retained; custom blocking-helper tests preserved separately as `SchedulerSyncTest.java`. |
| `Palette_1_18.java` | Custom GRASS/SHORT_GRASS lookup superseded by upstream's equivalent runtime `resolveGrass()`, with modern name first. Removed the now-unused custom helper. |
| `HeadRetrieval_1_20_2.java` | Custom null-profile/texture protection reconciled with upstream URI-based URL creation. Restored the URL import needed by the preserved null-skin guard. |
| Head prefetch shutdown | Runtime checks exposed an additional in-flight callback race. `HeadsCache` now retains its owning plugin instead of looking up the cleared singleton, cancels/wakes prefetch during disable, bounds HTTP waits and suppresses stopped-worker updates. Its name lookup map is safe for concurrent access. Added queued/in-flight shutdown assertions. |
| `lang.yml` main and test resources | Duplicate recipe-copy keys remain removed. Custom strict duplicate-key tests retained and given a negative rejection assertion. |
| `ArtMapTest.java` | Kept upstream's expanded Jupiter suite and adapted custom partial-disable regression to the shared harness; added isolated cleanup failure assertion. |
| `VersionTest.java` / `VersionHandlerTest.java` | Kept both upstream and custom regression cases; restored assertion imports for custom cases and retained labeled Purpur tests. Added explicit reconciliation cases. |
| `plugin/pom.xml` test classpath | Upstream's newer provided SnakeYAML and bungeecord-chat replace equivalent older custom pins; removed duplicates. Vintage aligned to Jupiter 5.14.4 and a JUnit BOM prevents incompatible Platform engines. |
| `integration/run-integration-test.sh` | Preserved upstream's expanded paint/regression/features/coverage phases, custom PAPER/PURPUR selection, ProtocolLib URL override and distinct server logs. Added an isolated local runner where Docker is unavailable. |
| Changelog and command history | Previous changelog entries retained. Command files have no surviving net custom diff relative to the divergence base from the two cancelling custom commits; integrated upstream command fixes without dropping a surviving command patch. |
| GitHub workflows | None existed at the starting HEAD (confirmed by tracked tree and filesystem). Added build and manual prerelease workflows; retained upstream GitLab CI. |

The integration brought upstream's mounted swing/PUNCH support, session cleanup, menu paging,
ordinary-map lamination fixes, expanded tests, integration clients and coverage configuration.
Upstream dependency updates were retained; no unrelated production dependency update was added.

Windows verification exposed two additional portability defects: test packages differing only by
`Easel/easel` and `IO/io`, and `File.separator` used inside a JAR resource name. Test packages now
use one case; language resource lookup always uses `/`. These were corrected, not excluded from testing.
The upstream head-prefetch test fixture also needed to clear its static caches between tests: random
player selection could otherwise skip the server fetch whose disk write the test asserts.

The audit's full previous-release diff, focused upstream diff and final changed-file list are the
authoritative inventory of all resulting changes, including follow-up build/test repairs.
