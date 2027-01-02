"""A planted break of each count of scripts/rules is red."""

import tempfile
import unittest
from importlib.machinery import SourceFileLoader
from pathlib import Path

rules = SourceFileLoader("rules", str(Path(__file__).with_name("rules"))).load_module()

CORE = "mod/src/client/kotlin/dev/omega24/geode/A.kt"
MAIN = "mod/modules/x/kotlin/Main.kt"
TEST = "mod/src/test/kotlin/ATest.kt"
MANY = "".join(f'setting("k{i}", 1)\n' for i in range(13))
TWICE = 'switch("a")\nswitch("b")\n'

# rule, the planted file, its text, the line that must be named
CASES = [
    ("space-steps", CORE, "// Canvas\nconst val GAP = 3\n", 2),
    ("shared-components", CORE, "\nclass A : Plan(1)\n", 2),
    ("kit-word", CORE, "// a\nval a = KitLoader\n", 2),
    ("one-name", CORE, "class A\n    private data class A(val b: Int)\n", 2),
    ("two-sizes", CORE, "at(x, 2f) { text(a) }\n", 1),
    ("no-stripe", CORE, "fill(x, y, 9, 9, Theme.accent)\nif (a) fill(x + 1, y, 1, ROW - 2, Theme.accent)\n", 2),
    ("has-setting", MAIN, "object Main\n", 1),
    ("short-groups", MAIN, MANY, 13),
    ("once", MAIN, TWICE, 2),
    ("card-or-text", CORE, "\noverride val hasCard get() = true\n", 2),
    ("theme-only", CORE, "val a = 0xff0000\n", 1),
    ("own-regex", CORE, 'val a = Regex("§.")\n', 1),
    ("server-text", CORE, 'val a = "Click to open"\n', 1),
    ("item-by-name", CORE, 'val a = "IRON_SWORD"\n', 1),
    ("silent-catch", CORE, "try { a() } catch (e: Exception) {\n}\n", 1),
    ("blocking", CORE, "val a = b!!\n", 1),
    ("no-real-line", "data/values/a.json", '{\n "a": "^x"\n}\n', 2),
    ("untested-module", MAIN, "object Main\n", 1),
    ("fixed-wait", TEST, "waitTicks(5)\n", 1),
    ("own-clock", CORE, "val a = System.nanoTime()\n", 1),
    ("shortcut", CORE, "// shortcut: none\n", 1),
    ("live-hook", MAIN, 'fun a() {\n    scope.hook(A::class.java, "b") { _, _ -> null }\n}\n', 2),
    ("long-file", CORE, "\n" * 401, 1),
    ("folder-order", CORE.replace("A.kt", "core/A.kt"), "\nimport dev.omega24.geode.game.Keys\n", 2),
    ("reflection", CORE, "import java.lang.reflect.Method\n", 1),
    ("read-number", CORE, 'val a = b.replace(",", "").toInt()\n', 1),
    ("bare-cut", CORE, "val a = font.plainSubstrByWidth(b, 9)\n", 1),
    ("own-counter", CORE, "if (++ticks % 20 == 0) a()\n", 1),
    ("inside-comment", CORE, "class A {\n    // fine\n    fun a() {\n        // not fine\n    }\n}\n", 4),
    ("unused-name", CORE, "val a = 1\nval b = a\n", 2),
    ("own-tooltip", CORE, "graphics.setTooltipForNextFrame(a, b, c)\n", 1),
]


STRIPES = ("fill(0, 0, 2, height)", "fill(x, y, x + 2, y + high, Theme.red)", "fill(x + w - 1, y, 1, h, Theme.selected)")
NO_STRIPES = (
    "fill(it, 0, 1, this@HudEditor.height, Theme.accent)",
    "fill(far, start, 1, long, Theme.accent)",
    "fill(x, y + 9, wide, 1, Theme.accent)",
    "fill(x, y, 1, height, Theme.cardEdge)",
    "fill(knob + 3, y + 3, 2, 2, Theme.defense)",
)


class RulesTest(unittest.TestCase):
    def test_a_planted_break_is_red(self):
        self.assertEqual([c[0] for c in CASES], list(rules.LIMITS))
        for rule, file, text, line in CASES:
            with self.subTest(rule), tempfile.TemporaryDirectory() as folder:
                root = Path(folder)
                (root / file).parent.mkdir(parents=True)
                (root / file).write_text(text)
                places = root / "data/settings/places.txt"
                places.parent.mkdir(parents=True)
                places.write_text("x.a=Sound | x.b=sound\n")
                out = rules.check({rule: rules.scan(root)[rule]}, {rule: 0})
                self.assertIn(f"  {file}:{line}  ", "\n".join(out))

    def test_a_stripe_is_at_a_side(self):
        for lines, count in ((STRIPES, len(STRIPES)), (NO_STRIPES, 0)):
            with tempfile.TemporaryDirectory() as folder:
                file = Path(folder) / CORE
                file.parent.mkdir(parents=True)
                file.write_text("\n".join(lines))
                self.assertEqual(count, len(rules.scan(Path(folder))["no-stripe"]))

    def test_fewer_than_the_limit_is_red(self):
        self.assertIn("Lower it to 0", rules.check({"once": []}, {"once": 1})[0])
        self.assertEqual([], rules.check({"once": []}, {"once": 0}))


if __name__ == "__main__":
    unittest.main()
