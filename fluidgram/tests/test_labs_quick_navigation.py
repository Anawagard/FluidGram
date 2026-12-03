import re
import unittest
from pathlib import Path

LABS = (Path(__file__).resolve().parents[1] / "android/FluidLabsActivity.java").read_text(encoding="utf-8")


class LabsSettingsNavigationTests(unittest.TestCase):
    def test_menu_matches_every_section_in_display_order(self):
        menu = re.search(r'String\[\] SECTIONS = \{\s*(.*?)\s*\};', LABS, re.S)
        self.assertIsNotNone(menu)
        order = [item.strip() for item in menu.group(1).split(",")]
        self.assertEqual(order, re.findall(r'\bsection\(([A-Z_]+)\);', LABS))
        self.assertEqual(len(order), len(set(order)))
        self.assertIn("PRIVACY", order)
        self.assertNotIn("WIREGUARD", order)
        self.assertIn("APPEARANCE", order)

    def test_toolbar_opens_accessible_section_picker_and_back_finishes(self):
        self.assertIn('bar.setBackButtonImage(R.drawable.ic_ab_back)', LABS)
        self.assertIn('bar.setBackButtonContentDescription("Назад")', LABS)
        self.assertIn('setContentDescription("Разделы")', LABS)
        self.assertIn('if (id == -1) finish();', LABS)
        self.assertIn('if (id == SECTION_MENU) showSections();', LABS)
        self.assertIn('.setItems(SECTIONS, (dialog, index) -> jumpToSection(SECTIONS[index]))', LABS)
        self.assertIn('t.setAccessibilityHeading(true)', LABS)

    def test_accessible_one_shot_jump(self):
        for token in (
            "sectionAnchors.clear();",
            "sectionAnchors.put(title, group);",
            "if (current != labsScroll || anchor.getParent() != root) return;",
            "int targetY = Math.max(0, anchor.getTop() - dp(12));",
            "current.smoothScrollTo(0, targetY);",
            "current.scrollTo(0, targetY);",
        ):
            self.assertIn(token, LABS)
        self.assertNotIn("postDelayed(", LABS.split("private void showSections()", 1)[1])

    def test_menu_uses_telegram_theme_and_real_checkable_rows(self):
        for token in (
            "Theme.key_windowBackgroundWhite", "Theme.key_windowBackgroundGray",
            "Theme.key_windowBackgroundWhiteBlackText", "Theme.key_windowBackgroundWhiteGrayText2",
            "Theme.key_listSelector", "Theme.key_divider", "new ActionBar(this)",
            "import org.telegram.ui.Components.Switch;", "info.setCheckable(true)",
            "info.setChecked(sw.isChecked())", "row.setFocusable(true)",
        ):
            self.assertIn(token, LABS)
        self.assertIn("addObserver(this, NotificationCenter.didSetNewTheme)", LABS)
        self.assertIn("removeObserver(this, NotificationCenter.didSetNewTheme)", LABS)
        self.assertNotIn("HorizontalScrollView", LABS)


if __name__ == "__main__":
    unittest.main()
