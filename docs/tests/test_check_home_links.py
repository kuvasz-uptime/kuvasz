import os
import tempfile
import unittest

from tools.check_home_links import broken_links


class CheckHomeLinksTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.site_dir = directory.name
        self._write("demo/index.html")
        self._write("images/logo.webp")

    def _write(self, path, content=""):
        file = os.path.join(self.site_dir, path)
        os.makedirs(os.path.dirname(file), exist_ok=True)
        with open(file, "w", encoding="utf-8") as out:
            out.write(content)

    def test_accepts_the_working_and_the_external_links(self):
        self._write("index.html", """
            <a href="demo/#section">1</a> <a class="x" href=./demo/>2</a> <a href=".">3</a> <a href="#top">4</a>
            <a href="https://example.com/missing">5</a> <img src="images/logo.webp">
        """)

        self.assertEqual([], broken_links(self.site_dir))

    def test_reports_the_broken_links(self):
        self._write("index.html", '<a href="missing/#section">1</a> <img alt="" src=images/missing.webp>')

        self.assertEqual(["images/missing.webp", "missing/#section"], broken_links(self.site_dir))


if __name__ == "__main__":
    unittest.main()
