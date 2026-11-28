"""Builds pydantic-core Android wheels for Chaquopy (Python 3.13).

pydantic-core is written in Rust and PyPI has no Android wheels for it, but
aiogram 3 needs it (through pydantic 2). This cross-compiles it with the NDK
and writes ready wheels to runner/wheels/, where Gradle's pip finds them.

Needs: rustup + cargo, an Android NDK in the SDK, and one Gradle build of the
app before (so Chaquopy's Python 3.13 runtime is in the Gradle cache).

    py -3.13 tools/build_pydantic_core.py
"""

import base64
import csv
import glob
import hashlib
import io
import json
import os
import shutil
import subprocess
import sys
import tarfile
import urllib.request
import zipfile
from pathlib import Path

VERSION = "2.50.5"          # must match the pin in pydantic's requirements
PY_VERSION = "3.13"
CHAQUOPY_PY = "3.13.16-0"   # Chaquopy's runtime build of that Python
ANDROID_API = 24            # = app minSdk

# Android ABI -> (Rust target, wheel platform tag, extension suffix)
ABIS = {
    "arm64-v8a": ("aarch64-linux-android", "android_24_arm64_v8a", "aarch64-linux-android"),
    "x86_64": ("x86_64-linux-android", "android_24_x86_64", "x86_64-linux-android"),
}

ROOT = Path(__file__).resolve().parent.parent      # android/
WORK = ROOT / "build" / "pydantic-core"
OUT = ROOT / "runner" / "wheels"


def main():
    ndk = find_ndk()
    print("NDK:", ndk)
    src = fetch_sdist()
    OUT.mkdir(parents=True, exist_ok=True)
    for abi, (target, platform_tag, ext_triple) in ABIS.items():
        print(f"\n=== {abi} ({target})")
        run(["rustup", "target", "add", target])
        so = cargo_build(src, ndk, abi, target)
        wheel = make_wheel(src, so, platform_tag, ext_triple)
        print("wheel:", wheel.relative_to(ROOT))


def find_ndk():
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    props = ROOT / "local.properties"
    if not sdk and props.exists():
        for line in props.read_text().splitlines():
            if line.startswith("sdk.dir="):
                sdk = line.split("=", 1)[1].replace("\\:", ":").replace("\\\\", "\\")
    if not sdk:
        sys.exit("Android SDK not found (set ANDROID_HOME)")
    versions = sorted(Path(sdk, "ndk").glob("*"), key=lambda p: [int(x) for x in p.name.split(".")])
    if not versions:
        sys.exit("No NDK in " + str(Path(sdk, "ndk")))
    return versions[-1]


def fetch_sdist():
    src = WORK / f"pydantic_core-{VERSION}"
    if src.exists():
        return src
    info = json.load(urllib.request.urlopen(f"https://pypi.org/pypi/pydantic-core/{VERSION}/json"))
    sdist = next(f for f in info["urls"] if f["packagetype"] == "sdist")
    data = urllib.request.urlopen(sdist["url"]).read()
    if hashlib.sha256(data).hexdigest() != sdist["digests"]["sha256"]:
        sys.exit("sdist sha256 mismatch")
    WORK.mkdir(parents=True, exist_ok=True)
    with tarfile.open(fileobj=io.BytesIO(data)) as tar:
        tar.extractall(WORK, filter="data")
    return src


def libpython_dir(abi):
    """Extracts libpython3.13.so for `abi` from Chaquopy's runtime in the Gradle cache."""
    out = WORK / "python" / abi
    lib = out / f"libpython{PY_VERSION}.so"
    if lib.exists():
        return out
    cache = Path.home() / ".gradle" / "caches" / "modules-2" / "files-2.1" / "com.chaquo.python" / "target"
    zips = glob.glob(str(cache / CHAQUOPY_PY / "*" / f"target-{CHAQUOPY_PY}-{abi}.zip"))
    if not zips:
        sys.exit(f"Chaquopy runtime for {abi} not in the Gradle cache: build the app once first")
    out.mkdir(parents=True, exist_ok=True)
    with zipfile.ZipFile(zips[0]) as z:
        lib.write_bytes(z.read(f"jniLibs/{abi}/libpython{PY_VERSION}.so"))
    return out


def cargo_build(src, ndk, abi, target):
    lib_dir = libpython_dir(abi)
    config = WORK / f"pyo3-{abi}.txt"
    # Android extension modules must link libpython, so give PyO3 its location.
    config.write_text("\n".join([
        "implementation=CPython",
        f"version={PY_VERSION}",
        "shared=true",
        "abi3=false",
        f"lib_name=python{PY_VERSION}",
        f"lib_dir={lib_dir.as_posix()}",
        "pointer_width=64",
        "suppress_build_script_link_lines=false",
    ]) + "\n")

    host = {"win32": "windows-x86_64", "darwin": "darwin-x86_64"}.get(sys.platform, "linux-x86_64")
    bin_dir = ndk / "toolchains" / "llvm" / "prebuilt" / host / "bin"
    clang = bin_dir / (f"{target}{ANDROID_API}-clang" + (".cmd" if sys.platform == "win32" else ""))
    ar = bin_dir / ("llvm-ar" + (".exe" if sys.platform == "win32" else ""))
    key = target.upper().replace("-", "_")
    env = dict(os.environ)
    env.update({
        "PYO3_CONFIG_FILE": str(config),
        f"CARGO_TARGET_{key}_LINKER": str(clang),
        f"CC_{target.replace('-', '_')}": str(clang),
        f"AR_{target.replace('-', '_')}": str(ar),
        "CARGO_TARGET_DIR": str(WORK / "target"),
    })
    cargo_home = Path(os.environ.get("CARGO_HOME", Path.home() / ".cargo"))
    rustflags = [
        # 16 KB page alignment: required on newer Android devices.
        "-C", "link-arg=-Wl,-z,max-page-size=16384",
        # rustc writes every crate's source path into the binary (panic
        # locations), and the wheel ships in the APK: replace the build
        # machine's paths. If several prefixes match, rustc applies the last
        # one, so the most general (home) comes first.
        f"--remap-path-prefix={Path.home()}=/home",
        f"--remap-path-prefix={cargo_home}=/cargo",
        f"--remap-path-prefix={WORK}=/build",
    ]
    # A TOML array (not CARGO_TARGET_<T>_RUSTFLAGS, which is split on spaces)
    # keeps paths with spaces intact, and applies to the Android target only,
    # not to build scripts compiled for the host.
    toml_list = "[" + ", ".join("'" + flag + "'" for flag in rustflags) + "]"
    run(["cargo", "build", "--release", "--lib", "--locked", "--target", target,
         "--config", f"target.{target}.rustflags={toml_list}",
         "--manifest-path", str(src / "Cargo.toml")], env=env)
    return WORK / "target" / target / "release" / "lib_pydantic_core.so"


def make_wheel(src, so, platform_tag, ext_triple):
    tag = f"cp313-cp313-{platform_tag}"
    name = f"pydantic_core-{VERSION}-{tag}.whl"
    dist_info = f"pydantic_core-{VERSION}.dist-info"
    files = {}
    pkg = src / "python" / "pydantic_core"
    for path in sorted(pkg.rglob("*")):
        if path.is_file() and "__pycache__" not in path.parts:
            files["pydantic_core/" + path.relative_to(pkg).as_posix()] = path.read_bytes()
    files[f"pydantic_core/_pydantic_core.cpython-313-{ext_triple}.so"] = so.read_bytes()
    files[f"{dist_info}/METADATA"] = (src / "PKG-INFO").read_bytes()
    files[f"{dist_info}/WHEEL"] = (
        "Wheel-Version: 1.0\nGenerator: void-ide build_pydantic_core.py\n"
        f"Root-Is-Purelib: false\nTag: {tag}\n").encode()
    files[f"{dist_info}/licenses/LICENSE"] = (src / "LICENSE").read_bytes()

    record = io.StringIO()
    writer = csv.writer(record, lineterminator="\n")
    for path, data in files.items():
        digest = base64.urlsafe_b64encode(hashlib.sha256(data).digest()).rstrip(b"=").decode()
        writer.writerow([path, f"sha256={digest}", len(data)])
    writer.writerow([f"{dist_info}/RECORD", "", ""])
    files[f"{dist_info}/RECORD"] = record.getvalue().encode()

    out = OUT / name
    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as z:
        for path, data in files.items():
            z.writestr(path, data)
    return out


def run(cmd, env=None):
    print("$", " ".join(str(c) for c in cmd), flush=True)
    subprocess.run(cmd, env=env, check=True)


if __name__ == "__main__":
    main()
