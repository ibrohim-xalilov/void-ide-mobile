"""Downloads the editor's native tools into pytools/src/main/jniLibs/<abi>/:

- ty   (Astral's Rust type checker, LSP): completions and errors -> libty.so
- ruff (Astral's Rust formatter): the "format file" button      -> libruff.so

Their static musl Linux builds run on Android as they are, arm64 only: on x86_64
emulators their startup poll() is killed by the app seccomp filter, and the x86_64
builds are linked for 4 KB pages (Play requires 16 KB alignment), so x86_64 gets
none and the app says the tools are missing there. They go
among the native libraries because Android only lets an app execute files
from its nativeLibraryDir (W^X), and the "lib*.so" name is what gets them
installed there. 20-35 MB each, so they are not kept in git: run this
once after cloning, and again when a pin below changes.

    python tools/fetch_tools.py
"""

import hashlib
import io
import tarfile
import urllib.request
from pathlib import Path

# tool -> (version, {Android ABI: (release target, sha256 of the release .tar.gz)})
TOOLS = {
    "ty": ("0.0.110", {
        "arm64-v8a": ("aarch64-unknown-linux-musl",
                      "38804bd0d72d4f20ec56cd4d4ab69d25ba9d8df5a2898a3a23c7e60cc0744439"),
    }),
    "ruff": ("0.17.6", {
        "arm64-v8a": ("aarch64-unknown-linux-musl",
                      "dc96feed20df78c9498106cd2483e710a4db8b00b13a75954b2a37bc9f61e65c"),
    }),
}

ROOT = Path(__file__).resolve().parent.parent      # android/
JNI = ROOT / "pytools" / "src" / "main" / "jniLibs"


def main():
    for tool, (version, targets) in TOOLS.items():
        base = f"https://github.com/astral-sh/{tool}/releases/download/{version}"
        for abi, (target, pinned) in targets.items():
            name = f"{tool}-{target}.tar.gz"
            data = urllib.request.urlopen(f"{base}/{name}").read()
            digest = hashlib.sha256(data).hexdigest()
            if digest != pinned:
                raise SystemExit(f"{name}: sha256 mismatch ({digest} != {pinned})")
            with tarfile.open(fileobj=io.BytesIO(data)) as tar:
                member = next(m for m in tar.getmembers() if m.name.endswith("/" + tool))
                binary = tar.extractfile(member).read()
            out = JNI / abi / f"lib{tool}.so"
            out.parent.mkdir(parents=True, exist_ok=True)
            out.write_bytes(binary)
            print(f"{abi}: {tool} {version} -> {out.relative_to(ROOT)} ({len(binary) // 1024 // 1024} MB)")


if __name__ == "__main__":
    main()
