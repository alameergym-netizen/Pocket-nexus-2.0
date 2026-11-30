"""Assemble the three existing, same-commit CI artifacts into a verified development kit."""

import argparse
import hashlib
import io
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from zipfile import BadZipFile, ZIP_DEFLATED, ZipFile, ZipInfo


REPOSITORY = "alameergym-netizen/Pocket-nexus-2.0"
ARTIFACTS = {
    "android": ("build.yml", "PocketNexus2-foundation-dev", "nonRoot_game/debug/app-nonRoot_game-debug.apk"),
    "windows": ("horizon-windows.yml", "NexusHost-dev", "dist/NexusHost-dev.zip"),
    "msi": ("horizon-windows-msi.yml", "NexusHost-msi-dev", "NexusHost-dev-x64.msi"),
}


def digest(data):
    return hashlib.sha256(data).hexdigest()


def github(endpoint):
    return json.loads(subprocess.check_output(["gh", "api", f"repos/{REPOSITORY}/{endpoint}"]))


def verified_payload(kind, artifact_id, archive, commit):
    workflow, name, member = ARTIFACTS[kind]
    if not artifact_id.isdecimal():
        raise ValueError(f"Invalid {kind} artifact ID")
    artifact = github(f"actions/artifacts/{artifact_id}")
    run = github(f"actions/runs/{artifact['workflow_run']['id']}")
    if (artifact["name"] != name or run["path"] != f".github/workflows/{workflow}"
            or run["head_sha"] != commit or artifact["workflow_run"]["head_sha"] != commit
            or run["event"] not in ("push", "workflow_dispatch") or run["conclusion"] != "success"
            or run["head_repository"]["full_name"] != REPOSITORY):
        raise ValueError(f"{kind} artifact does not belong to the expected successful build of {commit}")
    data = Path(archive).read_bytes()
    archive_hash = digest(data)
    if artifact["digest"] != "sha256:" + archive_hash:
        raise ValueError(f"{kind} artifact SHA-256 differs from GitHub")
    with ZipFile(io.BytesIO(data)) as outer:
        payload = outer.read(member)
        if kind != "android" and outer.read(member + ".sha256").decode("utf-8-sig").split()[0].lower() != digest(payload):
            raise ValueError(f"{kind} payload SHA-256 differs from companion checksum")
    return payload, {
        "artifact_id": int(artifact_id), "archive_sha256": archive_hash, "bytes": len(payload),
        "workflow_run": run["id"], "workflow_url": run["html_url"], "sha256": digest(payload),
    }


def verify_windows_archive(data):
    with ZipFile(io.BytesIO(data)) as archive:
        manifest = json.loads(archive.read("SHA256-MANIFEST.json"))
        entries = manifest["files"]
        expected = set(entries) | {"SHA256-MANIFEST.json"}
        if (manifest["format"] != 1 or manifest["channel"] != "development" or not entries
                or set(archive.namelist()) != expected or len(archive.infolist()) != len(expected)):
            raise ValueError("Windows ZIP manifest does not cover exactly the packaged files")
        for name, checksum in entries.items():
            if digest(archive.read(name)) != checksum:
                raise ValueError(f"Windows ZIP manifest mismatch for {name}")


def android_identity(data, aapt, apksigner):
    with tempfile.TemporaryDirectory() as directory:
        apk = Path(directory, "candidate.apk")
        apk.write_bytes(data)
        certs = subprocess.check_output([apksigner, "verify", "--print-certs", str(apk)], text=True)
        badging = subprocess.check_output([aapt, "dump", "badging", str(apk)], text=True, encoding="utf-8")
    package = re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']*)'", badging, re.M)
    signers = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-fA-F]{64})\s*$", certs, re.M)
    if (not package or package[1] != "com.pocketnexus.console.debug" or not signers
            or not re.search(r"^native-code:\s*'arm64-v8a'[ \t]*$", badging, re.M)):
        raise ValueError("Expected a verified Pocket Nexus ARM64 development APK")
    return {"package": package[1], "version_code": int(package[2]), "version_name": package[3],
            "abi": "arm64-v8a", "signer_sha256": sorted(s.lower() for s in signers)}


def assemble(args):
    if not re.fullmatch("[0-9a-f]{40}", args.commit):
        raise ValueError("Specify the full source commit SHA")
    files = {}
    sources = {}
    for kind, (_, _, member) in ARTIFACTS.items():
        name = "PocketNexus-Android-arm64-debug.apk" if kind == "android" else Path(member).name
        files[name], sources[name] = verified_payload(kind, *getattr(args, kind), args.commit)
    verify_windows_archive(files["NexusHost-dev.zip"])
    android = android_identity(files["PocketNexus-Android-arm64-debug.apk"], args.aapt, args.apksigner)
    manifest = {"project": "Pocket Nexus 2.0", "channel": "development", "commit": args.commit,
                "android": android, "payloads": sources}
    files["BUILD.json"] = (json.dumps(manifest, indent=2, sort_keys=True) + "\n").encode()
    files["README.txt"] = (
        f"Pocket Nexus 2.0 development kit at {args.commit}\n\n"
        f"Android ARM64 {android['version_name']} (version code {android['version_code']}).\n"
        "Compare the APK with the installed version before an upgrade. Independent CI runs can use "
        "different debug certificates. Keep your current installation and data if the signers differ.\n\n"
        "Windows x64 includes a per-user MSI and a portable ZIP. Choose one. "
        "BUILD.json identifies the original CI artifacts, Android signing certificate and file hashes.\n"
        "Physical integrated acceptance and owner production signing remain open.\n"
    ).encode()
    files["SHA256SUMS"] = "".join(f"{digest(data)}  {name}\n" for name, data in sorted(files.items())).encode()
    target = Path(args.output)
    target.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(dir=target.parent) as directory:
        staging = Path(directory, "kit.zip")
        with ZipFile(staging, "w") as archive:
            for name, data in sorted(files.items()):
                entry = ZipInfo(name)
                entry.create_system = 3
                entry.external_attr = 0o100644 << 16
                archive.writestr(entry, data, compress_type=ZIP_DEFLATED, compresslevel=6)
        with ZipFile(staging) as archive:
            for name, data in files.items():
                if archive.read(name) != data:
                    raise ValueError(f"Kit verification failed for {name}")
        # Publish only the verified, complete file. Preserve any existing distribution.
        if os.name == "nt":
            staging.rename(target)  # Windows rename fails if the destination exists.
        else:
            target.hardlink_to(staging)
    print(f"{digest(target.read_bytes())}  {target}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--commit", required=True)
    for kind in ARTIFACTS:
        parser.add_argument(f"--{kind}", nargs=2, required=True, metavar=("ARTIFACT_ID", "DOWNLOAD_ZIP"))
    parser.add_argument("--aapt", default="aapt2")
    parser.add_argument("--apksigner", default="apksigner")
    parser.add_argument("--output", required=True)
    try:
        assemble(parser.parse_args())
    except (BadZipFile, ValueError, OSError, subprocess.CalledProcessError) as error:
        parser.exit(1, f"{error}\n")
