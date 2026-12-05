import unittest
import sys
from pathlib import Path
sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "scripts"))
from apply_fluidgram import replace_exact, THEME_CHANGES, FLUIDGLASS_COLORS, ICON

class FluidGramTest(unittest.TestCase):
    def test_strict_patch(self):
        self.assertEqual(replace_exact("a", "a", "b", "test"), "b")
        with self.assertRaises(RuntimeError):
            replace_exact("aaa", "a", "b", "test")
    def test_coloros(self):
        self.assertIn("defaultColors[key_chat_outBubble] = 0xffefffde;", THEME_CHANGES)
    def test_fluidglass(self):
        self.assertEqual(FLUIDGLASS_COLORS["chat_outBubble"], "#FF295358")
        self.assertEqual(FLUIDGLASS_COLORS["windowBackgroundWhite"], "#ff101c2b")
        self.assertGreaterEqual(len(FLUIDGLASS_COLORS), 20)
    def test_branding(self):
        self.assertIn("<vector", ICON)
        self.assertNotIn("paper plane", ICON)

if __name__ == "__main__":
    unittest.main()
