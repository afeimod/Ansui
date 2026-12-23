"""Regression contracts for offline Ruffle loading in Nokia BrowserPanel."""
from pathlib import Path
import hashlib
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "app/src/main/assets"
PANEL = ROOT / "app/src/main/java/com/nokia/ultra/BrowserPanel.java"
POLICY = ROOT / "app/src/main/java/com/nokia/ultra/FlashPlaybackPolicy.java"
RESOURCES = ROOT / "app/src/main/java/com/nokia/ultra/BrowserFlashResources.java"
BOOTSTRAP = ASSETS / "browser/flash-bootstrap.js"


class RuffleLocalRuntimeContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.panel = PANEL.read_text()
        cls.policy = POLICY.read_text()
        cls.resources = RESOURCES.read_text()
        cls.bootstrap = BOOTSTRAP.read_text()

    def test_bootstrap_points_to_webview_intercepted_asset_origin(self):
        self.assertIn("private static final String APP_HOST = \"nokia-browser.local\";", self.panel)
        self.assertIn("private static final String RUFFLE_DIR = \"/assets/browser/\";", self.panel)
        self.assertIn("var engineBase = 'https://nokia-browser.local/assets/browser/';", self.bootstrap)
        self.assertNotIn("linbox.local", self.bootstrap)
        self.assertIn('FlashPlaybackPolicy.HOST.equalsIgnoreCase(uri.getHost())', self.resources)
        self.assertIn('path.startsWith(FlashPlaybackPolicy.ASSETS)', self.resources)

    def test_packaged_runtime_files_exist_at_public_path_and_match_provenance_copy(self):
        names = [
            "ruffle.js",
            "core.ruffle.0875e44536e955474b0c.js",
            "core.ruffle.831c4f4a93befb9e84af.js",
            "1ef41ff58c9763bed027.wasm",
            "63468f5322aed2e768a8.wasm",
        ]
        for name in names:
            browser_file = ASSETS / "browser" / name
            provenance_file = ASSETS / "ruffle" / name
            self.assertTrue(browser_file.is_file(), name)
            self.assertTrue(provenance_file.is_file(), name)
            self.assertEqual(hashlib.sha256(browser_file.read_bytes()).digest(),
                             hashlib.sha256(provenance_file.read_bytes()).digest(), name)

    def test_bootstrap_requests_local_ruffle_runtime(self):
        self.assertIn("window.__nokiaLoadRuffle = function ()", self.bootstrap)
        self.assertIn("script.src = engineBase + 'ruffle.js';", self.bootstrap)
        self.assertIn("window.__nokiaLoadRuffle().then", self.policy)
        self.assertIn("player.ruffle().load(", self.policy)
        self.assertIn("APP_ORIGIN + \"/local-player/\"", self.panel)

    def test_local_font_uses_explicit_asset_route_and_handler(self):
        font_url = "https://nokia-browser.local/assets/ruffle/NotoSansCJKsc-Regular.otf"
        self.assertIn(font_url, self.bootstrap)
        self.assertTrue((ASSETS / "ruffle/NotoSansCJKsc-Regular.otf").is_file())
        self.assertIn('path.equals("/assets/ruffle/NotoSansCJKsc-Regular.otf")', self.resources)
        self.assertIn('context.getAssets().open("ruffle/NotoSansCJKsc-Regular.otf")', self.resources)

    def test_interceptor_serves_runtime_javascript_and_wasm_with_cors(self):
        self.assertIn('filename.endsWith(".wasm") ? "application/wasm"', self.resources)
        self.assertIn('headers.put("Access-Control-Allow-Origin", "*")', self.resources)
        self.assertIn('context.getAssets().open("browser/" + filename)', self.resources)


if __name__ == "__main__":
    unittest.main(verbosity=2)
