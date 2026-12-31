"""Tests of scripts/proof."""

import unittest
from importlib.machinery import SourceFileLoader
from pathlib import Path

proof = SourceFileLoader("proof", str(Path(__file__).with_name("proof"))).load_module()
TEMPLATE = Path(__file__).parent.parent / ".github/pull_request_template.md"

# name, body, passes
CASES = [
    ("empty body", "", False),
    ("no part", "Text\n\n## Checked\n\nall\n", False),
    ("the template as it is", TEMPLATE.read_text(), False),
    ("empty part", "## Proof\n\n## Checked\n\nall\n", False),
    ("only comments", "## Proof\n<!-- a\nb --> <!-- c -->\n", False),
    ("comment never closed", "## Proof\n<!-- a\ntext\n", False),
    ("part inside a comment", "<!--\n## Proof\ntext\n-->\n", False),
    ("a line", "## Proof\n\nNothing a player would notice.\n", True),
    ("a picture below a comment, CRLF", "## Proof\r\n<!-- a -->\r\n![a](b.png)\r\n", True),
    ("under a smaller heading", "## Proof\n### Before\n![a](b.png)\n", True),
]


class ProofTest(unittest.TestCase):
    def test_bodies(self):
        for name, body, passes in CASES:
            with self.subTest(name):
                self.assertEqual(passes, proof.filled(body))


if __name__ == "__main__":
    unittest.main()
