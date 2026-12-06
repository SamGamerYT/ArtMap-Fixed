"""Package a committed ArtMap release and its locally recorded verification evidence.

Run after the tag/release exists: python integration/package-audit.py --release-url URL
Reads release-artifacts/3.9.31 and .release-work; excludes caches, server worlds and dependency binaries.
"""
import argparse
from collections import Counter
import hashlib
import json
from pathlib import Path
import struct
import subprocess
import xml.etree.ElementTree as ET
import zipfile

ROOT = Path(__file__).resolve().parent.parent
VERSION = "3.9.31"
PREVIOUS = "c605afd76925f87647268dcad3bc576bc137b190"
UPSTREAM = "372e0a79b5b00e96240ce446c0211e6d79b2485b"


def git(*args):
    return subprocess.check_output(["git", *args], cwd=ROOT)


def dump(value):
    return (json.dumps(value, indent=2) + "\n").encode("utf-8")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--release-url", required=True)
    args = parser.parse_args()
    if git("diff", "HEAD", "--name-only").strip():
        raise SystemExit("Commit all tracked changes before making the audit")
    commit = git("rev-parse", "HEAD").decode().strip()
    if git("rev-parse", VERSION + "^{commit}").decode().strip() != commit:
        raise SystemExit("Release tag does not identify HEAD")
    output = ROOT / f"ArtMap-{VERSION}-audit.zip"
    if output.exists():
        raise SystemExit("Audit already exists; use a new filename or explicitly remove your generated draft")
    files = {}
    # Take sources from the committed object database, so the snapshot is independent of local build outputs.
    for name in git("ls-files", "-z").decode().split("\0"):
        if not name:
            continue
        owned = (name.startswith(("api/src/", "plugin/src/", "DataTables/src/", "integration/", ".github/", "docs/"))
                 or "/src/" in name and name.startswith("compatibility/")
                 or name.endswith("pom.xml")
                 or name in ("README.md", "CHANGELOG.md", ".gitignore", ".gitlab-ci.yml", ".releaserc.yml", "LICENSE"))
        if owned and not any(part in name.split("/") for part in ("target", "node_modules", "server-data", ".git", ".idea")):
            files["source/" + name] = git("show", "HEAD:" + name)
    docs = ROOT / "docs" / ("release-" + VERSION)
    for p in docs.glob("*.md"):
        files[p.name] = git("show", "HEAD:" + p.relative_to(ROOT).as_posix())
    work = ROOT / ".release-work"
    for name in ("merge-conflicts.txt", "COMMANDS.md"):
        files[name] = (work / name).read_bytes()
    if (work / "npm-dependencies.json").exists():
        files["NODE_DEPENDENCIES.json"] = (work / "npm-dependencies.json").read_bytes()
    if (work / "protocol-support.json").exists():
        files["PROTOCOL_SUPPORT.json"] = (work / "protocol-support.json").read_bytes()
    lock = ROOT / "integration/bot/package-lock.json"
    if lock.exists():
        files["integration-runtime/package-lock.json"] = lock.read_bytes()
    files["previous-release.patch"] = git("diff", "--binary", PREVIOUS, commit)
    files["against-upstream-3.9.30.patch"] = git("diff", "--binary", UPSTREAM, commit)
    files["changed-files.txt"] = git("diff", "--name-status", PREVIOUS, commit)
    files["previous-custom-patches.patch"] = git("diff", "--binary", git("merge-base", PREVIOUS, UPSTREAM).decode().strip(), PREVIOUS)
    files["git-history.txt"] = git("log", "--graph", "--decorate", "--date=iso-strict", "--format=fuller", PREVIOUS + "..HEAD")
    files["remote-refs.txt"] = git("ls-remote", "origin", "refs/heads/master", "refs/tags/" + VERSION, "refs/tags/" + VERSION + "^{}")
    summaries = {}
    for folder in ("reports-standard", "reports-jdk21"):
        totals = Counter({"tests": 0, "failures": 0, "errors": 0, "skipped": 0})
        reports = sorted((work / folder).glob("TEST-*.xml"))
        if not reports:
            raise SystemExit("Missing full test results: " + folder)
        for p in reports:
            suite = ET.fromstring(p.read_bytes())
            for key in list(totals):
                totals[key] += int(suite.attrib[key])
            files["tests/" + folder + "/" + p.name] = p.read_bytes()
        if totals["failures"] or totals["errors"] or totals["skipped"]:
            raise SystemExit("Release regression suite did not pass completely: " + folder)
        summaries[folder] = dict(totals)
    files["TEST_SUMMARY.json"] = dump(summaries)
    for p in work.glob("*.log"):
        files["build-and-command-logs/" + p.name] = p.read_bytes()
    runtime = {}
    for result in work.glob("*/results.json"):
        data = json.loads(result.read_text())
        runtime[result.parent.name] = data
        files["runtime/" + result.parent.name + "/results.json"] = result.read_bytes()
        for p in result.parent.glob("*.log"):
            files["runtime/" + result.parent.name + "/" + p.name] = p.read_bytes()
    files["RUNTIME_SUMMARY.json"] = dump(runtime)
    for baseline in ("paper-26.1.2-release-baseline", "purpur-1.21.11-release"):
        run = runtime.get(baseline, {})
        if not run.get("load") or run.get("error") or run.get("server_exit") != 0 \
                or any(run.get("phases", {}).get(phase) != 0 for phase in ("paint-bot", "rotation-packets", "regression", "features")):
            raise SystemExit("Required complete runtime baseline did not pass: " + baseline)
    metadata = []
    checksum_lines = []
    for jar in sorted((ROOT / "release-artifacts" / VERSION).glob("*.jar")):
        digest = hashlib.sha256(jar.read_bytes()).hexdigest()
        with zipfile.ZipFile(jar) as z:
            names = set(z.namelist())
            required = ["me/Fupery/ArtMap/ArtMap.class", "me/Fupery/ArtMap/api/Utils/Version.class",
                        "me/Fupery/DataTables/DataTables.class", "table_4.dat", "lang.yml", "config.yml", "plugin.yml"]
            if not all(name in names for name in required) or not any(name.startswith("me/fupery/shade/") for name in names):
                raise SystemExit("Not the shaded distributable: " + jar.name)
            plugin = z.read("plugin.yml").decode()
            if "version: " + VERSION not in plugin or "depend: [ProtocolLib]" not in plugin:
                raise SystemExit("Wrong plugin metadata: " + jar.name)
            if any(name.startswith(("com/comphenix/", "org/geysermc/")) for name in names):
                raise SystemExit("Provided/optional implementation unexpectedly shaded")
            versions = Counter(struct.unpack(">H", z.read(name)[6:8])[0] for name in names if name.endswith(".class"))
            core_major = struct.unpack(">H", z.read("me/Fupery/ArtMap/ArtMap.class")[6:8])[0]
            expected = 61 if "JDK17" in jar.name else 65
            if core_major != expected:
                raise SystemExit("Wrong core Java target: " + jar.name)
            files["generated/" + jar.stem + "/plugin.yml"] = plugin.encode()
            metadata.append({"filename": jar.name, "size": jar.stat().st_size, "sha256": digest,
                             "core_class_major": core_major, "packaged_class_majors": dict(versions),
                             "entries": len(names), "plugin_yml": plugin})
            checksum_lines.append(digest + "  " + jar.name)
    if len(metadata) != 2:
        raise SystemExit("Expected JDK17 and JDK21 release artifacts")
    for artifact in metadata:
        exact_runs = [r for name, r in runtime.items() if "-release" in name
                      and r.get("plugin_sha256") == artifact["sha256"] and r.get("load")
                      and not r.get("error") and r.get("server_exit") == 0]
        if not exact_runs:
            raise SystemExit("No completed runtime check for final artifact: " + artifact["filename"])
    files["ARTIFACT_METADATA.json"] = dump(metadata)
    files["SHA256SUMS.txt"] = ("\n".join(checksum_lines) + "\n").encode()
    status = {"previous_custom_version": "3.9.27", "previous_custom_commit": PREVIOUS,
              "upstream_version": "3.9.30", "upstream_commit": UPSTREAM, "custom_version": VERSION,
              "final_commit": commit, "tag": VERSION, "release_url": args.release_url,
              "release_kind": "prerelease", "bedrock_runtime_validation": "unavailable; manual validation required"}
    files["RELEASE_STATUS.json"] = dump(status)
    files["AUDIT_REPORT.md"] += ("\n## Final recorded results\n\n```json\n"
        + json.dumps({"release": status, "tests": summaries, "runtime": runtime}, indent=2) + "\n```\n").encode()
    with zipfile.ZipFile(output, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as archive:
        for name, data in sorted(files.items()):
            if "\\" in name or name.startswith("/") or ".." in name.split("/"):
                raise SystemExit("Unsafe ZIP path: " + name)
            archive.writestr(name, data)
    with zipfile.ZipFile(output) as archive:
        if archive.testzip() is not None or len(set(archive.namelist())) != len(files):
            raise SystemExit("Audit ZIP validation failed")
    digest = hashlib.sha256(output.read_bytes()).hexdigest()
    output.with_suffix(output.suffix + ".sha256").write_text(digest + "  " + output.name + "\n", encoding="ascii")
    print(output)
    print(digest, "entries", len(files))


if __name__ == "__main__":
    main()
