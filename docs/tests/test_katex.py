import base64
import hashlib
import io
import os
import tarfile
import tempfile
import unittest
from unittest import mock

from tools import katex


def _package(names):
    buffer = io.BytesIO()
    with tarfile.open(fileobj=buffer, mode="w:gz") as archive:
        for name in names:
            member = tarfile.TarInfo(name)
            member.size = len(name)
            archive.addfile(member, io.BytesIO(name.encode()))
    data = buffer.getvalue()
    return data, "sha512-" + base64.b64encode(hashlib.sha512(data).digest()).decode()


class KatexTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.parent = os.path.join(directory.name, "vendor")
        self.target = os.path.join(self.parent, "katex")

    def _files(self):
        return sorted(
            os.path.relpath(os.path.join(root, name), self.target)
            for root, _, names in os.walk(self.target) for name in names
        )

    def test_extracts_only_the_needed_files(self):
        data, integrity = _package([
            "package/LICENSE", "package/README.md", "package/dist/katex.min.js", "package/dist/katex.js",
            "package/dist/katex.min.css", "package/dist/contrib/auto-render.min.js",
            "package/dist/fonts/KaTeX_Main-Regular.woff2", "package/dist/fonts/KaTeX_Main-Regular.ttf",
        ])

        with mock.patch.object(katex, "INTEGRITY", integrity):
            katex.extract(data, self.target)

        self.assertEqual(
            ["LICENSE", "VERSION", "contrib/auto-render.min.js", "fonts/KaTeX_Main-Regular.woff2", "katex.min.css",
             "katex.min.js"],
            self._files(),
        )
        self.assertEqual(["katex"], os.listdir(self.parent))

    def test_replaces_the_files_of_an_older_version(self):
        os.makedirs(self.target)
        for name in ("VERSION", "old.js"):
            with open(os.path.join(self.target, name), "w", encoding="utf-8") as file:
                file.write("0.0.1")
        data, integrity = _package(["package/LICENSE"])

        with mock.patch.object(katex, "INTEGRITY", integrity), \
                mock.patch("urllib.request.urlopen", return_value=io.BytesIO(data)):
            katex.install(self.target)

        self.assertEqual(["LICENSE", "VERSION"], self._files())

    def test_does_not_download_the_same_version_again(self):
        data, integrity = _package(["package/LICENSE"])
        with mock.patch.object(katex, "INTEGRITY", integrity):
            katex.extract(data, self.target)

        with mock.patch("urllib.request.urlopen") as urlopen:
            katex.install(self.target)

        urlopen.assert_not_called()

    def test_refuses_a_package_with_a_different_checksum(self):
        data, _ = _package(["package/LICENSE"])

        with self.assertRaisesRegex(RuntimeError, "integrity check"):
            katex.extract(data, self.target)

        self.assertFalse(os.path.exists(self.parent))


if __name__ == "__main__":
    unittest.main()
