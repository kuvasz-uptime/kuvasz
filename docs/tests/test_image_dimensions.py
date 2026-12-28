import os
import tempfile
import unittest

from markdown import Markdown
from PIL import Image
from zensical.extensions.context import ContextExtension, Page

from tools.image_dimensions import add_dimensions


class ImageDimensionsTest(unittest.TestCase):
    def setUp(self):
        directory = tempfile.TemporaryDirectory()
        self.addCleanup(directory.cleanup)
        self.docs_dir = directory.name
        os.mkdir(os.path.join(self.docs_dir, "images"))
        Image.new("RGB", (400, 200)).save(os.path.join(self.docs_dir, "images", "my image.png"))
        with open(os.path.join(self.docs_dir, "images", "logo.svg"), "w", encoding="utf-8") as file:
            file.write("<svg/>")

    def test_adds_both_dimensions(self):
        self.assertEqual(
            '<img width="400" height="200" src="images/my%20image.png">',
            add_dimensions('<img src="images/my%20image.png">', "index.md", self.docs_dir),
        )

    def test_scales_the_height_to_the_given_width(self):
        self.assertEqual(
            '<img height="50" src="images/my%20image.png" width="100">',
            add_dimensions('<img src="images/my%20image.png" width="100">', "index.md", self.docs_dir),
        )

    def test_leaves_the_other_images_alone(self):
        tags = {
            "explicit height": '<img src="images/my%20image.png" height="10">',
            "relative width": '<img src="images/my%20image.png" width="50%">',
            "external": '<img src="https://example.com/image.png">',
            "absolute": '<img src="/images/my%20image.png">',
            "missing": '<img src="images/missing.png">',
            "not a bitmap": '<img src="images/logo.svg">',
            "no source": '<img alt="nothing">',
        }
        for name, tag in tags.items():
            with self.subTest(name):
                self.assertEqual(tag, add_dimensions(tag, "index.md", self.docs_dir))

    def test_the_extension_handles_markdown_and_raw_html_images(self):
        page = Page(url="setup/sizing/", path="setup/sizing.md")
        context = ContextExtension(page=page, config={"docs_dir": self.docs_dir})
        md = Markdown(extensions=[context, "tools.image_dimensions"])

        html = md.convert('![one](../images/my%20image.png)\n\n<p><img src="../images/my%20image.png"></p>')

        self.assertEqual(2, html.count('<img width="400" height="200"'))


if __name__ == "__main__":
    unittest.main()
