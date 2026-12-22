"""Run the existing Mineflayer suite against an isolated local server, without Docker.

Usage: python integration/run-local.py --server path/to/paper.jar --plugin path/to/ArtMap.jar
       --protocol-lib path/to/ProtocolLib.jar --version 26.1.2 --work-dir .release-work/paper
The server binds localhost. The work directory must be new; no existing worlds/configs are reused.
"""
import argparse
from contextlib import closing
import gzip
import hashlib
import json
import os
import re
from pathlib import Path
import shutil
import socket
import socketserver
import threading
import sqlite3
import subprocess
import time
import zipfile


class HeadRequestProbe(socketserver.ThreadingTCPServer):
    """Observe the prefetch's HTTPS CONNECT and require ArtMap to close the stalled connection."""
    daemon_threads = True

    class Handler(socketserver.StreamRequestHandler):
        def handle(self):
            self.connection.settimeout(8)
            request = self.rfile.readline().split()
            if request[:2] == [b"CONNECT", b"sessionserver.mojang.com:443"]:
                while header := self.rfile.readline():
                    if header in (b"\r\n", b"\n"):
                        break
                self.server.request_started.set()
                try:
                    if self.rfile.read(1) == b"":
                        self.server.disconnected.set()
                except ConnectionResetError:
                    self.server.disconnected.set()
                except socket.timeout:
                    pass
            else:
                self.wfile.write(b"HTTP/1.1 503 Test endpoint only\r\nConnection: close\r\n\r\n")

    def __init__(self):
        super().__init__(("127.0.0.1", 0), self.Handler)
        self.request_started = threading.Event()
        self.disconnected = threading.Event()
        threading.Thread(target=self.serve_forever, daemon=True).start()

    def check_unload(self, work, plugman):
        database = work / "plugins/ArtMap/Art.db"
        plugman("unload", "ArtMap has been unloaded")
        # A synthetic artist absent from the server profile cache forces the real HTTP client down the fetch path.
        with closing(sqlite3.connect(database)) as db, db:
            db.execute("INSERT INTO artworks (id, title, artist, date) VALUES (?,?,?,?)",
                       (-1, "Head request fixture", "63e04297-bf88-4274-8a07-ac70a3fe7c01", "fixture"))
        plugman("load", "ArtMap has been loaded and enabled")
        if not self.request_started.wait(10):
            raise RuntimeError("ArtMap did not start the synthetic artist's HTTPS fetch")
        start = time.monotonic()
        log = plugman("unload", "ArtMap has been unloaded")
        elapsed = time.monotonic() - start
        if elapsed >= 2 or not self.disconnected.wait(1) or "UnloadLeakDetector" in log:
            raise RuntimeError(f"Unload did not drain the stalled head request cleanly ({elapsed:.2f}s): {log}")
        with closing(sqlite3.connect(database)) as db, db:
            db.execute("DELETE FROM artworks WHERE id = -1 AND title = ?", ("Head request fixture",))
        plugman("load", "ArtMap has been loaded and enabled")
        print(f"PASS in-flight head request drained in {elapsed:.2f}s", flush=True)
        return round(elapsed, 2)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("server", "plugin", "protocol-lib", "version", "work-dir"):
        parser.add_argument("--" + name, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--smoke-only", action="store_true")
    parser.add_argument("--client-version", help="Use this Java protocol version when the server has a translator")
    parser.add_argument("--extra-plugin", action="append", default=[])
    parser.add_argument("--plugman-cycles", type=int, default=0,
                        help="Run ArtMap-only unload/load stress and one reload using the supplied extra plugin")
    parser.add_argument("--plugman-head-prefetch", action="store_true",
                        help="Also unload during an observed, locally stalled artist head request")
    parser.add_argument("--plugman-concurrency", action="store_true")
    parser.add_argument("--seed-runtime", action="store_true",
                        help="Copy cached server binaries and libraries beside the supplied server JAR")
    parser.add_argument("--phases", nargs="+", default=["paint-bot", "rotation-packets", "regression", "features"])
    parser.add_argument("--debug-port", type=int, help="Listen on localhost and wait for a debugger before booting")
    parser.add_argument("--port", type=int, default=25565)
    parser.add_argument("--rcon-port", type=int, default=25575)
    args = parser.parse_args()
    if (args.plugman_head_prefetch or args.plugman_concurrency) and not args.plugman_cycles:
        parser.error("PlugMan fixtures require --plugman-cycles")
    with zipfile.ZipFile(args.plugin) as jar:
        metadata = jar.read("plugin.yml").decode("utf-8")
        plugin_version = next(line.split(":", 1)[1].strip().strip("'\"")
                              for line in metadata.splitlines() if line.startswith("version:"))
    repo = Path(__file__).resolve().parent.parent
    work = Path(args.work_dir).resolve()
    if work.exists():
        raise SystemExit("Use a new work directory to preserve any existing server data")
    (work / "plugins").mkdir(parents=True)
    for source, target in ((args.server, "server.jar"), (args.plugin, "plugins/ArtMap.jar"),
                           (args.protocol_lib, "plugins/ProtocolLib.jar")):
        shutil.copy2(Path(source).resolve(), work / target)
    if args.seed_runtime:
        for name in ("cache", "versions", "libraries"):
            path = Path(args.server).resolve().parent / name
            if path.is_dir():
                shutil.copytree(path, work / name)
    names = {Path(source).name for source in args.extra_plugin}
    geyser = "Geyser-Spigot.jar" in names
    floodgate = "floodgate-spigot.jar" in names
    geyser_auth = "floodgate" if floodgate else "online"
    extra_checksums = {}
    for source in args.extra_plugin:
        source = Path(source).resolve()
        shutil.copy2(source, work / "plugins" / source.name)
        extra_checksums[source.name] = hashlib.sha256(source.read_bytes()).hexdigest()
        if source.name == "Geyser-Spigot.jar":
            # Keep the optional Bedrock test listener private as well as the Java/RCON listeners.
            folder = work / "plugins/Geyser-Spigot"
            folder.mkdir(exist_ok=True)
            (folder / "config.yml").write_text(
                f"bedrock:\n  address: 127.0.0.1\n  port: {19132 + args.port - 25565}\n"
                "  signaling:\n    stun-discovery: false\n"
                f"remote:\n  address: 127.0.0.1\n  port: {args.port}\n  auth-type: {geyser_auth}\n"
                f"java:\n  auth-type: {geyser_auth}\n"
                "metrics:\n  enabled: false\nconfig-version: 4\n")
    (work / "eula.txt").write_text("eula=true\n")
    (work / "server.properties").write_text(
        f"server-ip=127.0.0.1\nserver-port={args.port}\nonline-mode=false\nenable-rcon=true\n"
        f"rcon.port={args.rcon_port}\nrcon.password=artmap-e2e\nspawn-protection=0\n"
        "view-distance=3\nsimulation-distance=3\nlevel-type=minecraft:flat\n"
        "generate-structures=false\nmax-tick-time=120000\ngamemode=creative\ndifficulty=peaceful\nallow-flight=true\nenforce-secure-profile=false\n"
        'generator-settings={"layers":[{"block":"minecraft:bedrock","height":1},{"block":"minecraft:dirt","height":2},{"block":"minecraft:grass_block","height":1}],"biome":"minecraft:plains"}\n')
    results = {"version": args.version, "java": args.java, "load": False, "phases": {}, "client_version": None if args.smoke_only else args.client_version or args.version,
               "plugin_artifact": Path(args.plugin).name,
               "plugin_sha256": hashlib.sha256(Path(args.plugin).read_bytes()).hexdigest(),
               "server_sha256": hashlib.sha256(Path(args.server).read_bytes()).hexdigest(),
               "protocollib_sha256": hashlib.sha256(Path(args.protocol_lib).read_bytes()).hexdigest(),
               "extra_plugin_sha256": extra_checksums}
    if geyser:
        results["geyser_auth"] = geyser_auth
    probe = HeadRequestProbe() if args.plugman_head_prefetch else None
    with (work / "server.log").open("w", encoding="utf-8") as log:
        debug = [f"-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:{args.debug_port}"] if args.debug_port else []
        proxy = ["-Dhttps.proxyHost=127.0.0.1", f"-Dhttps.proxyPort={probe.server_address[1]}"] if probe else []
        server = subprocess.Popen([args.java, *debug, *proxy, "-Xms512M", "-Xmx1536M", "-jar", "server.jar", "--nogui"],
                                  cwd=work, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT,
                                  text=True, encoding="utf-8")
        try:
            deadline = time.monotonic() + 600
            while time.monotonic() < deadline:
                data = (work / "server.log").read_text(encoding="utf-8", errors="replace")
                if server.poll() is not None:
                    raise RuntimeError("Server exited during startup; see server.log")
                if 'For help, type "help"' in data or 'For help, type ???help???' in data:
                    if f"Enabling ArtMap v{plugin_version}" not in data or "Disabling ArtMap" in data:
                        raise RuntimeError("ArtMap did not enable; see server.log")
                    if geyser and "Run /geyser help for help!" not in data:
                        time.sleep(1)
                        continue
                    if floodgate and "Enabling floodgate v" not in data:
                        raise RuntimeError("Floodgate did not enable; see server.log")
                    results["load"] = True
                    print("PASS load", args.version, flush=True)
                    break
                time.sleep(1)
            else:
                raise RuntimeError("Server startup timed out")
            if args.smoke_only and geyser:
                # Allow plugin startup tasks to finish before testing shutdown.
                time.sleep(5)
            if args.plugman_cycles:
                results["plugman_cycles"] = 0

                def console(command, expected):
                    previous = (work / "server.log").stat().st_size
                    server.stdin.write(command + "\n")
                    server.stdin.flush()
                    for _ in range(180):
                        time.sleep(0.25)
                        with (work / "server.log").open("rb") as stream:
                            stream.seek(previous)
                            new_log = stream.read().decode("utf-8", errors="replace")
                        if expected in new_log:
                            return new_log
                        if server.poll() is not None:
                            break
                    raise RuntimeError(f"{command} failed: {new_log}")

                def plugman(action, expected):
                    log = console(f"plugman {action} ArtMap", expected)
                    if "UnloadLeakDetector" in log:
                        raise RuntimeError(f"PlugManX detected retained resources during {action}: {log}")
                    return log

                use_probe = "ArtMapLifecycleProbe.jar" in names
                if use_probe:
                    samples = results["resource_samples"] = []

                def sample(label, gc=False):
                    marker = "ARTMAP_SAMPLE "
                    log = console("artmaplifecyclesample" + (" gc" if gc else ""), marker)
                    line = log.split(marker, 1)[1].splitlines()[0]
                    counters = {key: int(value) for key, value in re.findall(r"(\w+)=(\d+)", line)}
                    if len(counters) != 7:
                        raise RuntimeError(f"Incomplete resource sample: {line}")
                    samples.append({"stage": label, **counters})
                    return counters

                for cycle in range(args.plugman_cycles):
                    start = time.monotonic()
                    log = plugman("unload", "ArtMap has been unloaded")
                    if f"Disabling ArtMap v{plugin_version}" not in log:
                        raise RuntimeError(f"Unexpected disable version: {log}")
                    results.setdefault("unload_seconds", []).append(round(time.monotonic() - start, 3))
                    if use_probe:
                        unloaded = sample(f"unloaded-{cycle + 1}")
                        if any(unloaded[key] for key in ("events", "packets", "pending", "running", "recipes")):
                            raise RuntimeError(f"ArtMap resources survived unload: {unloaded}")
                        database = work / "plugins/ArtMap/Art.db"
                        with closing(sqlite3.connect(database, timeout=0)) as db:
                            db.execute("BEGIN EXCLUSIVE")
                            integrity = db.execute("PRAGMA integrity_check").fetchone()[0]
                            if integrity != "ok":
                                raise RuntimeError(f"SQLite integrity check failed: {integrity}")
                            db.rollback()
                        if os.name == "nt":
                            # SQLite's Windows file handles prevent rename while they are open.
                            temporary = database.with_suffix(".db.unloaded")
                            database.rename(temporary)
                            temporary.rename(database)
                        samples[-1]["sqlite_exclusive_check"] = True
                    log = plugman("load", "ArtMap has been loaded and enabled")
                    if f"Enabling ArtMap v{plugin_version}" not in log:
                        raise RuntimeError(f"Unexpected enable version: {log}")
                    if use_probe:
                        for attempt in range(20):
                            loaded = sample(f"loaded-{cycle + 1}")
                            if loaded["packets"] != 1 or loaded["recipes"] != 3 or not loaded["events"]:
                                raise RuntimeError(f"ArtMap registrations after load: {loaded}")
                            if loaded["pending"] == 1 and loaded["running"] == 0:
                                break
                            samples[-1]["stage"] = f"startup-{cycle + 1}-{attempt + 1}"
                            time.sleep(0.2)
                        else:
                            raise RuntimeError(f"ArtMap did not reach its idle task count: {loaded}")
                        if cycle and loaded["events"] != samples[1]["events"]:
                            raise RuntimeError(f"ArtMap event registration count changed: {samples[1]} vs {loaded}")
                    results["plugman_cycles"] = cycle + 1
                    print("PASS unload/load", cycle + 1, flush=True)
                plugman("reload", "ArtMap has been reloaded")
                results["plugman_reload"] = True
                if use_probe:
                    def check_collectability(label):
                        for _ in range(5):
                            final = sample(label, gc=True)
                            if final["old"] == 0:
                                return
                            time.sleep(0.3)
                        raise RuntimeError(f"ArtMap classloaders remain after GC: {final}")

                    final = sample("after-reload")
                    if final["seen"] < args.plugman_cycles + 2:
                        raise RuntimeError(f"Unexpected number of observed ArtMap loaders: {final}")
                    check_collectability("after-idle-gc")
                if args.plugman_concurrency:
                    if not use_probe:
                        raise RuntimeError("Concurrency fixtures require ArtMapLifecycleProbe.jar")
                    start = time.monotonic()
                    log = console("artmaplifecyclesample handoff", "ARTMAP_HANDOFF")
                    if ("ARTMAP_HANDOFF returnedNull=true executed=false" not in log
                            or "ArtMap has been unloaded" not in log or "UnloadLeakDetector" in log):
                        raise RuntimeError(f"Concurrent synchronous handoff failed: {log}")
                    results["handoff_unload_seconds"] = round(time.monotonic() - start, 3)
                    plugman("load", "ArtMap has been loaded and enabled")
                    database = work / "plugins/ArtMap/Art.db"
                    unlocked = threading.Event()

                    def hold_database():
                        with closing(sqlite3.connect(database)) as db:
                            db.execute("BEGIN EXCLUSIVE")
                            unlocked.set()
                            time.sleep(1.5)
                            db.rollback()

                    holder = threading.Thread(target=hold_database, daemon=True)
                    holder.start()
                    if not unlocked.wait(3):
                        raise RuntimeError("Could not obtain the fixture database lock")
                    console("artmaplifecyclesample database", "ARTMAP_DATABASE_BUSY")
                    start = time.monotonic()
                    plugman("unload", "ArtMap has been unloaded")
                    results["database_unload_seconds"] = round(time.monotonic() - start, 3)
                    holder.join(2)
                    log = (work / "server.log").read_text(encoding="utf-8", errors="replace")
                    if "ARTMAP_DATABASE_FINISHED" not in log:
                        raise RuntimeError("The in-flight database operation did not finish")
                    with closing(sqlite3.connect(database, timeout=0)) as db:
                        db.execute("BEGIN EXCLUSIVE")
                        if db.execute("PRAGMA integrity_check").fetchone()[0] != "ok":
                            raise RuntimeError("Database failed integrity check after worker drained")
                        db.rollback()
                    plugman("load", "ArtMap has been loaded and enabled")
                    check_collectability("after-concurrency-gc")
                if probe:
                    results["head_unload_seconds"] = probe.check_unload(work, plugman)
                    if use_probe:
                        check_collectability("after-head-gc")
            if not args.smoke_only:
                env = {**os.environ, "MC_HOST": "127.0.0.1", "MC_VERSION": args.client_version or args.version,
                       "MC_PORT": str(args.port), "RCON_PORT": str(args.rcon_port), "RCON_PASSWORD": "artmap-e2e"}
                for phase in args.phases:
                    with (work / (phase + ".log")).open("w", encoding="utf-8") as output:
                        run = subprocess.run(["node", str(repo / "integration/bot" / (phase + ".js"))],
                                             cwd=repo, env=env, stdout=output, stderr=subprocess.STDOUT,
                                             timeout=1200)
                    results["phases"][phase] = run.returncode
                    print(phase, "exit", run.returncode, flush=True)
                    if run.returncode:
                        raise RuntimeError(phase + " failed; see phase log")
                    if phase == "paint-bot":
                        db = sqlite3.connect(work / "plugins/ArtMap/Art.db")
                        try:
                            # Same observable as Docker's upstream paint verification: persisted coloured map data.
                            rows = db.execute("SELECT name FROM sqlite_master WHERE type='table'").fetchall()
                            results["database_tables"] = [row[0] for row in rows]
                            count = db.execute("SELECT count(*) FROM maps WHERE length(map) > 0").fetchone()[0]
                            if count < 1:
                                raise RuntimeError("Painting produced no persisted map data")
                            results["persisted_maps"] = count
                        finally:
                            db.close()
                    if phase == "plugman-lifecycle":
                        with sqlite3.connect(work / "plugins/ArtMap/Art.db") as db:
                            row = db.execute("SELECT maps.id, maps.map FROM artworks JOIN maps "
                                             "ON artworks.id = maps.id WHERE title = ?",
                                             ("PlugManRuntime",)).fetchone()
                            if row is None:
                                raise RuntimeError("Artwork was not persisted after unloading and saving")
                            colors = gzip.decompress(row[1])
                            expected = {(6, 9), (24, 20)}
                            cells = {(i % 32, i // 32) for i, color in enumerate(colors) if color == 17}
                            if not expected <= cells:
                                raise RuntimeError(f"Expected pre- and post-unload strokes {expected}, got {cells}")
                            results["plugman_artwork"] = {"id": row[0], "red_cells": sorted(cells)}
                    if phase == "rotation-packets":
                        with sqlite3.connect(work / "plugins/ArtMap/Art.db") as db:
                            # This phase creates the latest map. Its three strokes must survive in exactly
                            # their intended cells, including a combined movement/rotation immediately before a click.
                            maps = db.execute("SELECT id,map FROM maps ORDER BY id DESC LIMIT 4").fetchall()
                            if len(maps) != 4:
                                raise RuntimeError("Four cardinal canvases were not persisted")
                            expected = {(6, 9), (24, 20), (16, 16)}
                            cells = {}
                            for map_id, blob in maps:
                                data = gzip.decompress(blob)
                                painted = {(i % 32, i // 32) for i, colour in enumerate(data) if colour == 17}
                                if painted != expected:
                                    raise RuntimeError(f"Rotation cell mismatch on map {map_id}: expected {sorted(expected)}, got {sorted(painted)}")
                                cells[str(map_id)] = sorted(painted)
                            results["rotation_cells_by_map"] = cells
            if args.plugman_cycles and use_probe and not args.smoke_only:
                check_collectability("after-gameplay-gc")
        except Exception as error:
            results["error"] = str(error)
            print("FAIL", error, flush=True)
        finally:
            if server.poll() is None:
                server.stdin.write("stop\n")
                server.stdin.flush()
                try:
                    server.wait(timeout=90)
                except subprocess.TimeoutExpired:
                    server.terminate()
                    server.wait(timeout=15)
            if probe:
                probe.shutdown()
                probe.server_close()
            results["server_exit"] = server.returncode
            if args.plugman_cycles and "error" not in results:
                lines = (work / "server.log").read_text(encoding="utf-8", errors="replace").splitlines()
                errors = [line for line in lines if re.search(
                    r"UnloadLeakDetector.*ArtMap|\bERROR\]: \[ArtMap\]|zip file closed", line, re.IGNORECASE)]
                if errors:
                    results["lifecycle_errors"] = errors
                    results["error"] = "Server reported lifecycle errors"
                    print("FAIL", results["error"], flush=True)
            (work / "results.json").write_text(json.dumps(results, indent=2) + "\n")
    return 1 if "error" in results or results["server_exit"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
