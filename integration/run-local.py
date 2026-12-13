"""Run the existing Mineflayer suite against an isolated local server, without Docker.

Usage: python integration/run-local.py --server path/to/paper.jar --plugin path/to/ArtMap.jar
       --protocol-lib path/to/ProtocolLib.jar --version 26.1.2 --work-dir .release-work/paper
The server binds localhost. The work directory must be new; no existing worlds/configs are reused.
"""
import argparse
import gzip
import hashlib
import json
import os
from pathlib import Path
import shutil
import sqlite3
import subprocess
import time
import zipfile


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    for name in ("server", "plugin", "protocol-lib", "version", "work-dir"):
        parser.add_argument("--" + name, required=True)
    parser.add_argument("--java", default="java")
    parser.add_argument("--smoke-only", action="store_true")
    parser.add_argument("--extra-plugin", action="append", default=[])
    parser.add_argument("--phases", nargs="+", default=["paint-bot", "rotation-packets", "regression", "features"])
    parser.add_argument("--debug-port", type=int, help="Listen on localhost and wait for a debugger before booting")
    parser.add_argument("--port", type=int, default=25565)
    parser.add_argument("--rcon-port", type=int, default=25575)
    args = parser.parse_args()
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
    results = {"version": args.version, "java": args.java, "load": False, "phases": {},
               "plugin_artifact": Path(args.plugin).name,
               "plugin_sha256": hashlib.sha256(Path(args.plugin).read_bytes()).hexdigest(),
               "server_sha256": hashlib.sha256(Path(args.server).read_bytes()).hexdigest(),
               "protocollib_sha256": hashlib.sha256(Path(args.protocol_lib).read_bytes()).hexdigest(),
               "extra_plugin_sha256": extra_checksums}
    if geyser:
        results["geyser_auth"] = geyser_auth
    with (work / "server.log").open("w", encoding="utf-8") as log:
        debug = [f"-agentlib:jdwp=transport=dt_socket,server=y,suspend=y,address=127.0.0.1:{args.debug_port}"] if args.debug_port else []
        server = subprocess.Popen([args.java, *debug, "-Xms512M", "-Xmx1536M", "-jar", "server.jar", "--nogui"],
                                  cwd=work, stdin=subprocess.PIPE, stdout=log, stderr=subprocess.STDOUT,
                                  text=True, encoding="utf-8")
        try:
            deadline = time.monotonic() + 600
            while time.monotonic() < deadline:
                data = (work / "server.log").read_text(encoding="utf-8", errors="replace")
                if server.poll() is not None:
                    raise RuntimeError("Server exited during startup; see server.log")
                if 'For help, type "help"' in data or 'For help, type “help”' in data:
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
            if not args.smoke_only:
                env = {**os.environ, "MC_HOST": "127.0.0.1", "MC_VERSION": args.version,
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
            results["server_exit"] = server.returncode
            (work / "results.json").write_text(json.dumps(results, indent=2) + "\n")
    return 1 if "error" in results or results["server_exit"] else 0


if __name__ == "__main__":
    raise SystemExit(main())
