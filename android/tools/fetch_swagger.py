"""Copies Swagger UI (for FastAPI's /docs) into the app's assets.

FastAPI's /docs page loads Swagger UI from cdn.jsdelivr.net. The app's browser
serves those files from runner/src/main/assets/swagger instead, so /docs works
without internet. The files are committed; run this only to update them:

    py -3.13 tools/fetch_swagger.py
"""

import base64
import hashlib
import io
import pathlib
import tarfile
import urllib.request

VERSION = "5.36.0"
TARBALL = f"https://registry.npmjs.org/swagger-ui-dist/-/swagger-ui-dist-{VERSION}.tgz"
SHA512 = "Lt6/Kb0gXmLdiabLhvso4VdJP9V7qJWB0zh0gzeXUV3+CMOTzMmvpJRSXN7EAjfwixwmoi9ezDbLHiexC7lA9A=="
FILES = ["swagger-ui-bundle.js", "swagger-ui.css", "favicon-32x32.png", "LICENSE"]

OUT = pathlib.Path(__file__).resolve().parent.parent / "runner" / "src" / "main" / "assets" / "swagger"


def main():
    data = urllib.request.urlopen(TARBALL, timeout=60).read()
    got = base64.b64encode(hashlib.sha512(data).digest()).decode()
    if got != SHA512:
        raise SystemExit(f"sha512 mismatch: {got}")
    OUT.mkdir(parents=True, exist_ok=True)
    with tarfile.open(fileobj=io.BytesIO(data)) as tar:
        for name in FILES:
            member = tar.extractfile("package/" + name)
            (OUT / name).write_bytes(member.read())
    (OUT / "VERSION").write_text(f"swagger-ui-dist {VERSION} (Apache-2.0)\n")
    print("ok:", ", ".join(FILES), "->", OUT)


if __name__ == "__main__":
    main()
