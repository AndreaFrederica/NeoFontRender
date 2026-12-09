"""Generate the pinned Tiqian Kotlin bundle with the upstream driver on Windows.

Requires Python 3 and Node.js. Tool archives are pinned and SHA-256 verified;
all downloaded tools and compiler outputs remain outside tracked sources.
"""
from pathlib import Path
import hashlib
import io
import json
import os
import shutil
import subprocess
import sys
import tarfile
import time
import urllib.request
import zipfile


TOOLS = Path(__file__).resolve().parent


def sha256(data):
    return hashlib.sha256(data).hexdigest()


def unpack(name, spec, cache):
    destination = cache / (name + "-" + spec["revision"])
    marker = destination / ".archive-sha256"
    if marker.is_file() and marker.read_text().strip() == spec["sha256"]:
        return destination
    archive = cache / "archives" / (name + "-" + spec["sha256"])
    archive.parent.mkdir(parents=True, exist_ok=True)
    if not archive.is_file():
        print("Downloading " + spec["url"], flush=True)
        with urllib.request.urlopen(spec["url"], timeout=120) as response:
            data = response.read()
        if sha256(data) != spec["sha256"]:
            raise RuntimeError("Archive checksum mismatch: " + name)
        archive.write_bytes(data)
    data = archive.read_bytes()
    if sha256(data) != spec["sha256"]:
        raise RuntimeError("Cached archive checksum mismatch: " + name)
    destination.mkdir(parents=True, exist_ok=True)

    def write(path, contents):
        # Every upstream archive wraps its files in one top-level directory.
        relative = Path(*Path(path).parts[1:])
        target = (destination / relative).resolve()
        if not target.is_relative_to(destination.resolve()):
            raise RuntimeError("Archive entry escapes its destination: " + path)
        target.parent.mkdir(parents=True, exist_ok=True)
        target.write_bytes(contents)

    if spec["url"].endswith(".zip"):
        with zipfile.ZipFile(io.BytesIO(data)) as source:
            for entry in source.infolist():
                if not entry.is_dir():
                    write(entry.filename, source.read(entry))
    else:
        with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as source:
            for entry in source:
                if entry.isfile():
                    write(entry.name, source.extractfile(entry).read())
    marker.write_text(spec["sha256"] + "\n")
    return destination


def main():
    if os.name != "nt":
        raise RuntimeError("Use the upstream nix develop environment on Linux/macOS")
    root = Path(sys.argv[1]).resolve()
    specs = json.loads((TOOLS / "windows-toolchain.json").read_text())
    lock = json.loads((root / "flake.lock").read_text())
    for name in ("boring", "reflaxe"):
        if lock["nodes"][name]["locked"]["rev"] != specs[name]["revision"]:
            raise RuntimeError("Update windows-toolchain.json for the new " + name + " revision")
    node = shutil.which("node")
    if node is None:
        raise RuntimeError("Node.js is required to run the upstream boring driver")
    cache = root.parents[3] / ".gradle" / "tiqian-tools"
    paths = {name: unpack(name, spec, cache) for name, spec in specs.items()}
    view = root / ".haxelib" / "boring" / "git"
    revision = specs["boring"]["revision"]
    marker = view / ".nfr-native-revision"
    if not marker.is_file() or marker.read_text().strip() != revision:
        if view.exists():
            # Preserve any pre-existing developer compiler checkout instead of overwriting it.
            backup = view.with_name("git.before-nfr-" + str(time.time_ns()))
            view.rename(backup)
            print("Preserved previous compiler view at " + str(backup), flush=True)
        shutil.copytree(paths["boring"], view)
        marker.write_text(revision + "\n")
    (view / ".boring-flake-revision").write_text(revision + "\n")
    compiler = view / "packages/compiler/reflaxe/kotlin/kotlincompiler/Compiler.hx"
    original = (paths["boring"] / compiler.relative_to(view)).read_text(encoding="utf-8")
    # Upstream computeRelativePath splits on '/'. The driver supplies native '\\'
    # separators on Windows, so normalize those two inputs before splitting.
    patched = original
    for variable in ("fromDir", "toFile"):
        before = variable + '.split("/")'
        after = 'StringTools.replace(' + variable + ', "\\\\", "/").split("/")'
        if patched.count(before) != 1:
            raise RuntimeError("The upstream Kotlin path implementation changed; review the Windows patch")
        patched = patched.replace(before, after)
    compiler.write_text(patched, encoding="utf-8")
    libraries = {"boring": view, **{name: paths[name] for name in ("reflaxe", "format", "formatter")}}
    for name, location in libraries.items():
        entry = root / ".haxelib" / name
        entry.mkdir(parents=True, exist_ok=True)
        (entry / ".dev").write_text(location.as_posix(), encoding="utf-8")
    env = os.environ.copy()
    env["HAXELIB_PATH"] = str(root / ".haxelib")
    env["HAXE_STD_PATH"] = str(paths["haxe"] / "std")
    env["PATH"] = str(paths["haxe"]) + os.pathsep + str(paths["neko"]) + os.pathsep + env["PATH"]
    env["BORING_PUBLICATION_PROJECT"] = str(view / "tools/kotlin-publication")
    driver = view / "out/driver/driver.js"
    fingerprint = sha256((json.dumps(specs, sort_keys=True) + patched).encode())
    driver_marker = view / "out/driver/nfr-input.sha256"
    if not driver.is_file() or not driver_marker.is_file() or driver_marker.read_text().strip() != fingerprint:
        subprocess.run([str(paths["haxe"] / "haxe.exe"), "packages/driver/driver.hxml"],
                       cwd=view, env=env, check=True)
        driver_marker.write_text(fingerprint + "\n")
    subprocess.run([node, str(driver), "gen", "kotlin-f32", "--project", "boring.json"],
                   cwd=root, env=env, check=True)


if __name__ == "__main__":
    main()
