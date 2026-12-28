import unittest

from markdown import Markdown
from zensical.extensions.context import ContextExtension, Page

from tools.shortcodes import render_shortcodes


class ShortcodesTest(unittest.TestCase):
    def test_every_badge_links_to_its_convention(self):
        cases = {
            "version 4.0.0": ("conventions.md#version", "[4.0.0](changelog.md#4.0.0)"),
            "type number": ("conventions.md#type", "number"),
            "default `true`": ("conventions.md#default", "`true`"),
            "yaml_prop `name`": ("conventions.md#yaml_property", "`name`"),
            "required_if `type` is set": ("conventions.md#required_if", "`type` is set"),
            "flag required": ("conventions.md#required", None),
            "flag experimental": ("conventions.md#experimental", None),
            "config configuration.md#app": ("configuration.md#app", None),
        }
        for shortcode, (href, text) in cases.items():
            with self.subTest(shortcode):
                badge = render_shortcodes(f"<!-- md:{shortcode} -->", "index.md")
                self.assertIn(f"]({href} '", badge)
                if text:
                    self.assertIn(f'<span class="mdx-badge__text">{text}</span>', badge)
                else:
                    self.assertNotIn("mdx-badge__text", badge)

    def test_links_are_relative_to_the_page(self):
        badge = render_shortcodes("<!-- md:version 4.0.0 -->", "management/managing-monitors/index.md")

        self.assertIn("](../../conventions.md#version '", badge)
        self.assertIn("](../../changelog.md#4.0.0)", badge)

    def test_the_rest_of_the_page_is_untouched(self):
        page = "# Title\n\n<!-- a comment -->\ntext"

        self.assertEqual(page, render_shortcodes(page, "index.md"))

    def test_unknown_shortcodes_fail(self):
        for shortcode in ("unknown", "flag unknown"):
            with self.subTest(shortcode), self.assertRaises(RuntimeError):
                render_shortcodes(f"<!-- md:{shortcode} -->", "index.md")

    def test_the_extension_uses_the_path_of_the_rendered_page(self):
        context = ContextExtension(page=Page(url="setup/sizing/", path="setup/sizing.md"), config={})
        md = Markdown(extensions=[context, "tools.shortcodes"])

        html = md.convert("## Name\n\n<!-- md:version 4.0.0 -->")

        self.assertIn('<a href="../changelog.md#4.0.0">4.0.0</a>', html)
        self.assertNotIn("<!-- md:", html)


if __name__ == "__main__":
    unittest.main()
