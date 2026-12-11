from __future__ import annotations

import os
import posixpath
import re
from urllib.parse import unquote, urlsplit

from mkdocs.config.defaults import MkDocsConfig
from mkdocs.plugins import get_plugin_logger
from mkdocs.structure.pages import Page

log = get_plugin_logger(__name__)

_LINK = re.compile(r"""<(?:a|img)\b[^>]*?\s(?:href|src)=["']([^"']*)["']""", flags=re.I)


# -----------------------------------------------------------------------------
# Hook to check the internal links of the landing page. MkDocs only validates the links of the Markdown content, so the
# ones in the overrides/home.html template would break silently when a page is renamed or moved. The warning fails the
# `mkdocs build --strict` run of the CI
# -----------------------------------------------------------------------------
def on_post_page(output: str, *, page: Page, config: MkDocsConfig):
    if page.meta.get("template") != "home.html":
        return output

    for link in sorted(set(_LINK.findall(output))):
        url = urlsplit(link)
        if url.scheme or url.netloc or not url.path or url.path.startswith("/"):
            continue
        # The URLs are relative to the page's URL at this point, not to its markdown file
        path = posixpath.normpath(posixpath.join(posixpath.dirname(page.url), unquote(url.path)))
        if not _exists(path, config):
            log.warning(f"The landing page links to '{link}', which doesn't exist")

    return output


# The static files are already copied to the site directory, but the other pages are not necessarily rendered yet, so
# those are looked up by their source files
def _exists(path: str, config: MkDocsConfig):
    if os.path.isfile(os.path.join(config.site_dir, path)):
        return True
    page = "index" if path == "." else path
    return any(
        os.path.isfile(os.path.join(config.docs_dir, candidate))
        for candidate in (f"{page}.md", f"{page}/index.md", f"{page}/README.md")
    )
