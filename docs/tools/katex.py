from __future__ import annotations

import base64
import hashlib
import io
import os
import shutil
import tarfile
import tempfile
import urllib.request

VERSION = "0.16.22"
TARBALL = f"https://registry.npmjs.org/katex/-/katex-{VERSION}.tgz"
# The `dist.integrity` of the version in the npm registry
INTEGRITY = "sha512-XCHRdUw4lf3SKBaJe4EvgqIuWwkPSo9XoeO8GjQW94Bp7TWv9hNhzZjZ+OH9yf1UmLygb7DIT5GSFQiyt16zYg=="
TARGET = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))), "docs", "vendor", "katex")
# Marks the downloaded version, so a version bump replaces the old files
_VERSION_FILE = "VERSION"
# What the pages load (see extra_javascript and extra_css), and the license, which the minified files don't carry
_FILES = {"package/LICENSE", "package/dist/katex.min.js", "package/dist/katex.min.css",
          "package/dist/contrib/auto-render.min.js"}


# -----------------------------------------------------------------------------
# Script to serve KaTeX (the math on the pages) from the site itself, it has to run before the build. The privacy plugin
# can't do it from a CDN, because the stylesheet loads its fonts by relative URLs, which the plugin doesn't download.
# The package is downloaded once, instead of keeping a copy in the repository.
# -----------------------------------------------------------------------------
def install(target: str = TARGET):
    if _installed_version(target) == VERSION:
        return
    with urllib.request.urlopen(TARBALL, timeout=60) as response:
        extract(response.read(), target)


def _installed_version(target: str):
    try:
        with open(os.path.join(target, _VERSION_FILE), encoding="utf-8") as file:
            return file.read().strip()
    except FileNotFoundError:
        return None


def extract(data: bytes, target: str):
    algorithm, digest = INTEGRITY.split("-", 1)
    if base64.b64encode(hashlib.new(algorithm, data).digest()).decode() != digest:
        raise RuntimeError(f"The integrity check of {TARBALL} failed")
    os.makedirs(os.path.dirname(target), exist_ok=True)
    # Extracted next to the target first, so an interrupted build doesn't leave half of the files behind
    staging = tempfile.mkdtemp(dir=os.path.dirname(target))
    try:
        with tarfile.open(fileobj=io.BytesIO(data), mode="r:gz") as archive:
            for member in archive.getmembers():
                # Every browser in use reads woff2, so the other formats of the fonts aren't needed
                is_font = member.name.startswith("package/dist/fonts/") and member.name.endswith(".woff2")
                if member.isfile() and (member.name in _FILES or is_font):
                    path = os.path.join(staging, member.name.removeprefix("package/dist/").removeprefix("package/"))
                    os.makedirs(os.path.dirname(path), exist_ok=True)
                    with archive.extractfile(member) as source, open(path, "wb") as out:
                        shutil.copyfileobj(source, out)
        with open(os.path.join(staging, _VERSION_FILE), "w", encoding="utf-8") as file:
            file.write(VERSION)
        # Created with 0700 by mkdtemp
        os.chmod(staging, 0o755)
        shutil.rmtree(target, ignore_errors=True)
        os.replace(staging, target)
    finally:
        shutil.rmtree(staging, ignore_errors=True)


if __name__ == "__main__":
    install()
