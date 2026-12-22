"""Package the 3.9.33 release source, verification evidence and SHA-256 manifest."""
import argparse
from collections import Counter
import hashlib
import io
import json
from pathlib import Path
import struct
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent.parent
VERSION = "3.9.33"
PREVIOUS = "3.9.32"
UPSTREAM = "upstream/3.9.30"
WORK = ROOT / ".release-work" / VERSION
DIST = ROOT / "release-artifacts" / VERSION
BASELINE_PHASES = ("paint-bot", "rotation-packets", "regression", "features")


def git(*args):
    return subprocess.check_output(["git", "-c", f"safe.directory={ROOT.as_posix()}", *args], cwd=ROOT)


def json_bytes(data):
    return (json.dumps(data, indent=2) + "\n").encode()


def artifact(path, expected_major):
    digest = hashlib.sha256(path.read_bytes()).hexdigest()
    with zipfile.ZipFile(path) as jar:
        names = set(jar.namelist())
        required = ("plugin.yml", "config.yml", "table_4.dat", "me/Fupery/ArtMap/ArtMap.class",
                    "me/Fupery/ArtMap/Painting/CameraCalibration.class", "me/Fupery/ArtMap/api/Utils/Version.class",
                    "me/Fupery/DataTables/DataTables.class")
        if not names.issuperset(required) or not any(n.startswith("me/fupery/shade/") for n in names):
            raise SystemExit(f"Not the shaded distributable: {path.name}")
        if any(n.startswith(("org/geysermc/", "com/comphenix/")) for n in names):
            raise SystemExit(f"A provided API was shaded: {path.name}")
        plugin = jar.read("plugin.yml")
        if f"version: {VERSION}".encode() not in plugin.splitlines():
            raise SystemExit(f"Wrong internal version: {path.name}")
        if struct.unpack(">H", jar.read("me/Fupery/ArtMap/ArtMap.class")[6:8])[0] != expected_major:
            raise SystemExit(f"Wrong class target: {path.name}")
        class_majors = Counter(struct.unpack(">H", jar.read(n)[6:8])[0]
                               for n in names if n.endswith(".class"))
        return {"filename": path.name, "size": path.stat().st_size, "sha256": digest,
                "core_class_major": expected_major, "packaged_class_majors": dict(sorted(class_majors.items()))}, plugin, jar.read("config.yml")


def run_passed(run, phases=()):
    return (run.get("load") and not run.get("error") and run.get("server_exit") == 0
            and all(run.get("phases", {}).get(phase) == 0 for phase in phases))


def log_bytes(path):
    data = path.read_bytes()
    if data.startswith((b"\xff\xfe", b"\xfe\xff")):
        data = data.decode("utf-16").encode()
    return data


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release-url", required=True)
    args = parser.parse_args()
    commit = git("rev-parse", "HEAD").decode().strip()
    if git("diff", "HEAD", "--name-only").strip() or git("rev-parse", VERSION + "^{commit}").decode().strip() != commit:
        raise SystemExit("Audit requires unchanged tracked files and the release tag at HEAD")

    output = ROOT / f"ArtMap-{VERSION}-audit.zip"
    files = {}
    with zipfile.ZipFile(io.BytesIO(git("archive", "--format=zip", commit))) as tree:
        for name in tree.namelist():
            if name.endswith(("/", ".jar", ".zip")):
                continue
            data = tree.read(name)
            files["source/" + name] = data
            if name.startswith(f"docs/release-{VERSION}/") and name.endswith(".md"):
                files[Path(name).name] = data
    files["full-3.9.32.patch"] = git("diff", "--binary", PREVIOUS, commit)
    files["painting-3.9.32.patch"] = git("diff", "--binary", PREVIOUS, commit, "--",
                                        "plugin/src/main/java/me/Fupery/ArtMap/Painting",
                                        "plugin/src/main/java/me/Fupery/ArtMap/Compatibility/BedrockPlayers.java",
                                        "plugin/src/main/java/me/Fupery/ArtMap/Easel",
                                        "plugin/src/test/java/me/Fupery/ArtMap/Painting")
    reports = {}
    for mode in ("standard", "jdk21"):
        totals = Counter({name: 0 for name in ("tests", "failures", "errors", "skipped")})
        for path in sorted((WORK / f"reports-{mode}").glob("TEST-*.xml")):
            suite = ET.parse(path).getroot()
            summary = {key: int(suite.attrib[key]) for key in totals}
            totals.update(summary)
            files[f"tests/{mode}/{path.name}"] = path.read_bytes()
        if totals["tests"] < 505 or any(totals[k] for k in ("failures", "errors", "skipped")):
            raise SystemExit(f"Full Maven regression evidence missing or failed: {mode}: {totals}")
        reports[mode] = dict(totals)
    for path in WORK.glob("*.log"):
        files[f"logs/{path.name}"] = log_bytes(path)

    for path in sorted(WORK.glob("geyser-*.java")):
        files[f"geometry/{path.name}"] = path.read_bytes()

    artifacts = {}
    for label, major in (("JDK21", 65), ("JDK17", 61)):
        details, plugin, config = artifact(DIST / f"ArtMap-{label}-{VERSION}.jar", major)
        artifacts[label] = details
        files[f"metadata/{label}/plugin.yml"] = plugin
        files[f"metadata/{label}/config.yml"] = config
    checksums = "".join(f"{entry['sha256']}  {entry['filename']}\n" for entry in artifacts.values()).encode()
    if (DIST / "SHA256SUMS.txt").read_bytes().splitlines() != checksums.splitlines():
        raise SystemExit("Distributable SHA256SUMS.txt differs from validated JARs")
    files["SHA256SUMS.txt"] = checksums
    files["ARTIFACT_METADATA.json"] = json_bytes(artifacts)

    runtime = {}
    for path in sorted(WORK.glob("*/results.json")):
        run_name = path.parent.name
        runtime[run_name] = json.loads(path.read_bytes())
        files[f"runtime/{run_name}/results.json"] = path.read_bytes()
        for log in path.parent.glob("*.log"):
            files[f"runtime/{run_name}/{log.name}"] = log_bytes(log)
    for required, label in (("paper-26.1.2", "JDK21"), ("purpur-1.21.11", "JDK21"),
                            ("purpur-1.21.11-legacy", "JDK17")):
        result = runtime.get(required, {})
        if not run_passed(result, BASELINE_PHASES) or result.get("plugin_sha256") != artifacts[label]["sha256"]:
            raise SystemExit(f"Required final artifact runtime result failed or missing: {required}")
    for required, authentication in (("purpur-26.2-java", None), ("purpur-26.2-geyser", "online"),
                                     ("purpur-26.2-floodgate", "floodgate")):
        result = runtime.get(required, {})
        if (not run_passed(result) or result.get("plugin_sha256") != artifacts["JDK21"]["sha256"]
                or result.get("geyser_auth") != authentication):
            raise SystemExit(f"Required final artifact startup smoke failed or missing: {required}")

    status = {"baseline": git("rev-parse", PREVIOUS + "^{commit}").decode().strip(),
              "upstream": git("rev-parse", UPSTREAM + "^{commit}").decode().strip(),
              "commit": commit, "tag": VERSION, "release": args.release_url, "prerelease": True,
              "real_bedrock_3_9_33_acceptance": "unmeasured"}
    files["RELEASE_STATUS.json"] = json_bytes(status)
    files["TEST_SUMMARY.json"] = json_bytes(reports)
    files["RUNTIME_SUMMARY.json"] = json_bytes(runtime)
    files["AUDIT_REPORT.md"] += b"\n## Recorded verification\n\n```json\n" + json_bytes(
        {"release": status, "maven": reports, "runtime": runtime, "artifacts": artifacts}) + b"```\n"
    with zipfile.ZipFile(output, "x", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(files.items()):
            archive.writestr(name, data)
    with zipfile.ZipFile(output) as archive:
        if archive.testzip() is not None or len(archive.namelist()) != len(files):
            raise SystemExit("Audit ZIP validation failed")
    digest = hashlib.sha256(output.read_bytes()).hexdigest()
    output.with_suffix(".zip.sha256").write_text(f"{digest}  {output.name}\n", encoding="ascii")
    print(output, digest, len(files), "entries")


if __name__ == "__main__":
    main()
