"""Writes app/src/main/assets/licenses.json: every third-party part the app ships,
with its license texts, for the app's "Open source licenses" screen.

- Python packages: from the runner's release build (their .dist-info carries the
  license texts), so build first: ./gradlew :runner:assembleRelease
- Everything else: listed below, texts in tools/licenses/ (fetch_texts.py).

Run it when a dependency changes, and commit the result:

    python tools/collect_licenses.py
"""

import json
import re
from email.parser import Parser
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent      # android/
TEXTS = ROOT / "tools" / "licenses"
PIP = ROOT / "runner" / "build" / "python" / "pip" / "release"
OUT = ROOT / "app" / "src" / "main" / "assets" / "licenses.json"

# Parts that do not come from pip: (name, version, license, website, text files)
OTHERS = [
    ("Python", "3.13", "PSF-2.0", "https://www.python.org", [TEXTS / "python.txt", TEXTS / "python-incorporated.txt"]),
    ("Chaquopy", "17.2.0", "MIT", "https://chaquo.com/chaquopy/", [TEXTS / "chaquopy.txt"]),
    ("OpenSSL", "3", "Apache-2.0", "https://www.openssl.org", [TEXTS / "openssl.txt"]),
    ("SQLite", "3", "Public domain", "https://sqlite.org", [TEXTS / "sqlite.txt"]),
    ("Expat", "2", "MIT", "https://libexpat.github.io", [TEXTS / "expat.txt"]),
    ("ty", "0.0.110", "MIT", "https://github.com/astral-sh/ty", [TEXTS / "ty.txt"]),
    ("Ruff", "0.17.6", "MIT", "https://github.com/astral-sh/ruff", [TEXTS / "ruff.txt"]),
    ("Swagger UI", (ROOT / "runner/src/main/assets/swagger/VERSION").read_text().split()[1], "Apache-2.0",
     "https://github.com/swagger-api/swagger-ui", [ROOT / "runner/src/main/assets/swagger/LICENSE"]),
    # Every Android library the app uses is Apache-2.0 (checked with
    # ./gradlew :app:dependencies --configuration releaseRuntimeClasspath)
    ("AndroidX, Jetpack Compose, Material components and icons", "", "Apache-2.0",
     "https://developer.android.com/jetpack/androidx", [TEXTS / "apache-2.0.txt"]),
    ("Kotlin, kotlinx.coroutines, kotlinx.serialization", "", "Apache-2.0",
     "https://kotlinlang.org", [TEXTS / "apache-2.0.txt"]),
    ("Okio, Guava (ListenableFuture), JSpecify", "", "Apache-2.0",
     "https://square.github.io/okio/", [TEXTS / "apache-2.0.txt"]),
]


def pip_packages():
    seen = {}
    for info in sorted(PIP.glob("*/*.dist-info")):
        meta = Parser().parsestr((info / "METADATA").read_text(encoding="utf-8"))
        name = meta["Name"]
        if name in seen:
            continue
        license_id = meta.get("License-Expression") or meta.get("License") or ""
        # Some old-style "License:" fields hold a whole text: keep only a short name
        if "\n" in license_id or len(license_id) > 40:
            license_id = ""
        files = sorted(p for p in info.rglob("*") if p.is_file() and re.match(r"(?i)(licen[cs]e|copying|notice)", p.name))
        url = ""
        for value in meta.get_all("Project-URL") or []:
            label, _, link = value.partition(",")
            if label.strip().lower() in ("homepage", "home", "source", "repository", "source code", "github"):
                url = link.strip()
                break
        seen[name] = (name, meta["Version"], license_id, url or meta.get("Home-page") or "", files)
    if not seen:
        raise SystemExit("No Python packages found: build the runner first (./gradlew :runner:assembleRelease)")
    return list(seen.values())


def main():
    texts = {}       # text -> its id (the same text is stored once)
    components = []
    for name, version, license_id, url, files in pip_packages() + OTHERS:
        ids = []
        for f in files:
            text = Path(f).read_text(encoding="utf-8").strip()
            ids.append(texts.setdefault(text, len(texts)))
        if not ids:
            raise SystemExit(f"{name}: no license text")
        components.append({"name": name, "version": version, "license": license_id, "url": url, "texts": ids})
    components.sort(key=lambda c: c["name"].lower())
    data = {"components": components, "texts": list(texts)}
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(data, ensure_ascii=False, indent=1), encoding="utf-8", newline="\n")
    print(f"{len(components)} components, {len(texts)} texts, {OUT.stat().st_size // 1024} KB -> {OUT.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
