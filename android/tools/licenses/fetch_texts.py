"""Downloads the license texts of the parts of the app that do not come from pip
(pip packages carry their own, in their .dist-info): run it when a version below
changes, then run ../collect_licenses.py. The texts are kept in git, next to this file.

    python tools/licenses/fetch_texts.py
"""

import re
import urllib.request
from pathlib import Path

HERE = Path(__file__).resolve().parent

# file -> URL (pinned to the versions the app ships where the project tags them)
TEXTS = {
    "python.txt": "https://raw.githubusercontent.com/python/cpython/3.13/LICENSE",
    "chaquopy.txt": "https://raw.githubusercontent.com/chaquo/chaquopy/17.2.0/LICENSE.txt",
    "openssl.txt": "https://raw.githubusercontent.com/openssl/openssl/openssl-3.0/LICENSE.txt",
    "expat.txt": "https://raw.githubusercontent.com/python/cpython/3.13/Modules/expat/COPYING",
    "ty.txt": "https://raw.githubusercontent.com/astral-sh/ty/0.0.110/LICENSE",
    "ruff.txt": "https://raw.githubusercontent.com/astral-sh/ruff/0.17.6/LICENSE",
    "apache-2.0.txt": "https://www.apache.org/licenses/LICENSE-2.0.txt",
}

# CPython's notices for the third-party code built into it (from its documentation)
INCORPORATED = "https://raw.githubusercontent.com/python/cpython/3.13/Doc/license.rst"


def get(url: str) -> str:
    with urllib.request.urlopen(url, timeout=60) as r:
        return r.read().decode("utf-8")


def main():
    for name, url in TEXTS.items():
        (HERE / name).write_text(get(url), encoding="utf-8", newline="\n")
        print("ok", name)
    rst = get(INCORPORATED)
    start = rst.index("Licenses and Acknowledgements for Incorporated Software")
    text = rst[start:]
    # reStructuredText to plain text: keep the words, drop the markup
    text = re.sub(r"^\.\. [a-z-]+::.*$", "", text, flags=re.M)
    text = re.sub(r":[a-z]+:`([^`]*)`", r"\1", text)
    text = text.replace("``", "")
    (HERE / "python-incorporated.txt").write_text(text, encoding="utf-8", newline="\n")
    print("ok python-incorporated.txt")


if __name__ == "__main__":
    main()
