from __future__ import annotations

import os
import posixpath
import re
import sys
from urllib.parse import unquote, urlsplit

_LINK = re.compile(r"""<(?:a|img)\b[^>]*?\s(?:href|src)=["']?([^"'\s>]*)""", flags=re.I)


# -----------------------------------------------------------------------------
# Script to check the internal links of the built landing page. Zensical only validates the links of the Markdown
# content, so the ones in the overrides/home.html template would break silently when a page is renamed or moved
# -----------------------------------------------------------------------------
def broken_links(site_dir: str) -> list[str]:
    with open(os.path.join(site_dir, "index.html"), encoding="utf-8") as file:
        links = sorted(set(_LINK.findall(file.read())))
    return [link for link in links if not _exists(link, site_dir)]


def _exists(link: str, site_dir: str) -> bool:
    url = urlsplit(link)
    if url.scheme or url.netloc or not url.path or url.path.startswith("/"):
        return True
    path = os.path.join(site_dir, posixpath.normpath(unquote(url.path)))
    return os.path.isfile(path) or os.path.isfile(os.path.join(path, "index.html"))


def main() -> int:
    broken = broken_links(sys.argv[1] if len(sys.argv) > 1 else "site")
    for link in broken:
        print(f"The landing page links to '{link}', which doesn't exist", file=sys.stderr)
    return 1 if broken else 0


if __name__ == "__main__":
    sys.exit(main())
