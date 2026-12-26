from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]


class ConsolePortContractTest(unittest.TestCase):
    def test_native_java_symbols_keep_upstream_package_contract(self):
        java = ROOT / "console-core/src/main/java/com/nesstation/app/core/jni"
        cpp = ROOT / "console-core/src/main/cpp"
        classes = {"GbaNative": "gba_bridge.cpp", "NesNative": "bridge.cpp", "SnesNative": "snes_bridge.cpp", "GenesisNative": "genesis_bridge.cpp", "PceNative": "pce_bridge.cpp"}
        for cls, source in classes.items():
            wrapper = java / (cls + ".java")
            for module in ("app", "vendor/src/android/app"):
                self.assertFalse(list((ROOT / module / "src/main/java").rglob(wrapper.name)),
                                 f"Duplicate {cls} would break R8")
            text = wrapper.read_text()
            package = re.search(r"package\s+([\w.]+);", text).group(1)
            symbols = re.findall(r"Java_([\w_]+)_" + cls + r"_", (cpp / source).read_text())
            self.assertTrue(symbols, f"no JNI exports for {cls}")
            expected = package.replace(".", "_")
            self.assertTrue(all(symbol == expected for symbol in symbols), (cls, package, symbols))

    def test_gba_is_routed_through_gbacore_and_original_jni_wrapper(self):
        core = (ROOT / "app/src/main/java/com/ansui/launcher/ConsoleCore.java").read_text()
        self.assertIn('type == System.GBA', core)
        self.assertIn('"gbacore"', core)
        self.assertIn('import com.nesstation.app.core.jni.*;', core)
        self.assertIn('Java_com_nesstation_app_core_jni_GbaNative_loadRom', (ROOT / "console-core/src/main/cpp/gba_bridge.cpp").read_text())

    def test_news_entry_directly_opens_small_console_and_has_new_icon_title(self):
        source = (ROOT / "app/src/main/java/com/ansui/launcher/SwitchView.java").read_text()
        self.assertIn('"小型主机模拟器"', source)
        self.assertIn('case 1:host.openSmallConsole();break;', source)
        self.assertIn('if(i==1)drawSmallConsoleMenuIcon', source)

    def test_folder_import_and_grid_page_are_wired(self):
        activity = (ROOT / "app/src/main/java/com/ansui/launcher/MainActivity.java").read_text()
        view = (ROOT / "app/src/main/java/com/ansui/launcher/SwitchView.java").read_text()
        self.assertIn('openFiles("console-folder",true', activity)
        self.assertIn('importConsoleFolder(new File(uri.getPath())', activity)
        self.assertIn('ArrayDeque<File>', activity)
        self.assertIn('void library(){', (ROOT / 'app/src/main/java/com/ansui/launcher/ConsoleUi.java').read_text())
        self.assertIn('smallConsoleGame(){', view)

    def test_game_run_surface_and_home_menu_are_separate_pages(self):
        view = (ROOT / "app/src/main/java/com/ansui/launcher/SwitchView.java").read_text()
        activity = (ROOT / "app/src/main/java/com/ansui/launcher/MainActivity.java").read_text()
        self.assertIn('void smallConsoleGameMenu()', view)
        self.assertIn('openSmallConsoleMenu()', activity)
        self.assertIn('resumeSmallConsoleGame()', activity)
        self.assertIn('case "small-console-game":smallConsoleGame();break;', view)
        self.assertNotIn('hit("gameHomeMenu"', view)

    def test_console_game_import_formats_include_gba_and_zip_members(self):
        store = (ROOT / "app/src/main/java/com/ansui/launcher/ConsoleGameStore.java").read_text()
        self.assertIn('"gba"', store)
        self.assertIn('case "gba": return "GBA"', store)
        self.assertIn('if ("zip".equals(ext))', store)


if __name__ == "__main__":
    unittest.main(verbosity=2)
