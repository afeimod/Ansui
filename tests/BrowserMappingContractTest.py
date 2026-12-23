"""Contracts for the current Ansui chassis browser keyboard mapping and HOME menu toggle."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
MAPPING = ROOT / "app/src/main/java/com/nokia/ultra/BrowserKeyMapping.java"
ACTIVITY = ROOT / "app/src/main/java/com/ansui/launcher/MainActivity.java"
PANEL = ROOT / "app/src/main/java/com/nokia/ultra/BrowserPanel.java"


class BrowserMappingContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.mapping = MAPPING.read_text()
        cls.activity = ACTIVITY.read_text()
        cls.panel = PANEL.read_text()

    def test_mapping_lists_only_current_chassis_keyboard_controls(self):
        for control in ["UP", "DOWN", "LEFT", "RIGHT", "A", "B", "X", "Y", "L", "R", "MINUS", "PLUS", "L2", "R2"]:
            self.assertIn(f'new Control("{control}"', self.mapping)
        for absent in ["CALL", "END", "CAMERA", "PROFILE", "MEDIA", "SOFT_LEFT", "SOFT_RIGHT", "POWER", "CLEAR"]:
            self.assertNotIn(f'new Control("{absent}"', self.mapping)

    def test_requested_default_computer_keys_are_present(self):
        self.assertIn('new Control("UP", "方向上 ↑", "ArrowUp")', self.mapping)
        self.assertIn('new Control("DOWN", "方向下 ↓", "ArrowDown")', self.mapping)
        self.assertIn('new Control("LEFT", "方向左 ←", "ArrowLeft")', self.mapping)
        self.assertIn('new Control("RIGHT", "方向右 →", "ArrowRight")', self.mapping)
        self.assertIn('new Control("STICK_UP", "左摇杆上 W", "KeyW")', self.mapping)
        self.assertIn('new Control("STICK_DOWN", "左摇杆下 S", "KeyS")', self.mapping)
        self.assertIn('new Control("STICK_LEFT", "左摇杆左 A", "KeyA")', self.mapping)
        self.assertIn('new Control("STICK_RIGHT", "左摇杆右 D", "KeyD")', self.mapping)
        self.assertIn('case 18:return "STICK_UP"', self.activity)
        self.assertIn('case 19:return "STICK_DOWN"', self.activity)
        self.assertIn('case 20:return "STICK_LEFT"', self.activity)
        self.assertIn('case 21:return "STICK_RIGHT"', self.activity)
        self.assertIn('new Control("PLUS", "加号 +", "Enter")', self.mapping)
        self.assertIn('new Control("MINUS", "减号 −", "Escape")', self.mapping)

    def test_pad_ids_route_to_matching_mapping_controls(self):
        method = self.activity[self.activity.index("private String browserControlName"):self.activity.index("private static void persistReadGrant")]
        for text in ['case 6:return "A"', 'case 7:return "B"', 'case 12:return "MINUS"', 'case 13:return "PLUS"', 'case 16:return "L2"', 'case 17:return "R2"']:
            self.assertIn(text, method)
        self.assertIn('case KeyEvent.KEYCODE_BUTTON_A: return "A"', self.mapping)
        self.assertIn('case KeyEvent.KEYCODE_PLUS: return "PLUS"', self.mapping)

    def test_home_menu_is_a_toggle(self):
        method = self.panel[self.panel.index("public void showMenu()"):self.panel.index("/** Explicit close", self.panel.index("public void showMenu()"))]
        self.assertIn("browserMenuOpen", method)
        self.assertIn("hideInternalPage()", method)
        self.assertIn("browserMenuOpen = false", self.panel[self.panel.index("private boolean hideInternalPage"):])


if __name__ == "__main__":
    unittest.main(verbosity=2)
