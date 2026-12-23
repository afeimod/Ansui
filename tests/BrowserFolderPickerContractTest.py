"""Regression contracts for the browser's internal SWF-folder picker lifecycle.

These tests intentionally inspect the real host sources rather than mock Android classes.  They
protect the ordering that matters on the LCD shell: the native browser must be hidden while the
existing MediaBrowser page is rendered, and must be restored on success, cancel, or failure.
"""
from pathlib import Path
import re
import unittest

ROOT = Path(__file__).resolve().parents[1]
ACTIVITY = ROOT / "app/src/main/java/com/ansui/launcher/MainActivity.java"
VIEW = ROOT / "app/src/main/java/com/ansui/launcher/SwitchView.java"
MEDIA = ROOT / "app/src/main/java/com/ansui/launcher/MediaBrowser.java"
HOST = ROOT / "app/src/main/java/com/ansui/launcher/BrowserHostView.kt"
PANEL = ROOT / "app/src/main/java/com/nokia/ultra/BrowserPanel.java"


class BrowserFolderPickerContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.activity = ACTIVITY.read_text()
        cls.view = VIEW.read_text()
        cls.media = MEDIA.read_text()
        cls.host = HOST.read_text()
        cls.panel = PANEL.read_text()

    def _method(self, source: str, signature: str, next_signature: str | None = None) -> str:
        start = source.find(signature)
        self.assertGreaterEqual(start, 0, f"missing method: {signature}")
        if next_signature is None:
            return source[start:]
        end = source.find(next_signature, start + len(signature))
        self.assertGreater(end, start, f"missing method boundary: {next_signature}")
        return source[start:end]

    def test_open_picker_hides_browser_and_enables_media_browser_rendering(self):
        method = self._method(self.activity, "private void openBrowserFolderPicker()", "private void restoreBrowserAfterFolderPicker()")
        self.assertIn("browserFolderPickerActive=true", method)
        self.assertIn("console.inputListener=null", method)
        self.assertIn("console.browserInputOverlay=false", method)
        self.assertIn("browserHost.setVisibility(View.INVISIBLE)", method)
        self.assertIn("console.requestFocus()", method)
        self.assertIn('console.mediaBrowser.openFiles("browser-folder",true)', method)
        self.assertLess(method.index("console.browserInputOverlay=false"), method.index("console.mediaBrowser.openFiles"))

    def test_open_failure_restores_browser_and_reports_error(self):
        method = self._method(self.activity, "private void openBrowserFolderPicker()", "private void restoreBrowserAfterFolderPicker()")
        self.assertIn("catch(Exception error)", method)
        self.assertIn("restoreBrowserAfterFolderPicker()", method)
        self.assertIn("Toast.makeText", method)

    def test_restore_releases_picker_state_and_restores_input_overlay(self):
        method = self._method(self.activity, "private void restoreBrowserAfterFolderPicker()", "private String browserControlName")
        self.assertIn("if(!browserFolderPickerActive)return", method)
        self.assertIn("browserFolderPickerActive=false", method)
        self.assertIn("browserHost.setVisibility(View.VISIBLE)", method)
        self.assertIn("console.inputListener=browserHost==null?null:browserPadInputListener", method)
        self.assertIn("console.browserInputOverlay=browserHost!=null", method)
        self.assertIn("console.bringToFront()", method)

    def test_cancel_does_not_depend_on_media_purpose_after_media_browser_clears_it(self):
        method = self._method(self.activity, "public void onInternalFileCancelled()", "public void openEdenSettings")
        self.assertIn("browserFolderPickerActive", method)
        self.assertNotIn('getPurpose())', method)
        self.assertIn("restoreBrowserAfterFolderPicker()", method)

    def test_success_restores_before_consuming_selected_folder(self):
        method = self._method(self.activity, 'if("browser-folder".equals(purpose)', 'if("export-photo".equals(purpose)')
        self.assertIn("restoreBrowserAfterFolderPicker()", method)
        self.assertIn("browserHost.acceptLocalFolder", method)
        self.assertLess(method.index("restoreBrowserAfterFolderPicker()"), method.index("browserHost.acceptLocalFolder"))

    def test_media_browser_has_real_internal_folder_page_and_cancel_callback(self):
        self.assertIn('filePurpose=requestedPurpose', self.media)
        self.assertIn('v.go("files")', self.media)
        self.assertIn('onInternalFilesChosen(requestedPurpose,uris,directory)', self.media)
        self.assertIn('onInternalFileCancelled()', self.media)
        # Purpose is cleared before the callback; host must therefore use its own active flag.
        self.assertLess(self.media.index("filePurpose=null"), self.media.index("onInternalFileCancelled()"))

    def test_nokia_panel_delegates_folder_selection_to_host_without_recursion(self):
        request = self._method(self.panel, "private void requestTree()", "private void restoreTree()")
        self.assertIn("host.onRequestLocalTree()", request)
        self.assertNotIn("host.onRequestLocalTree(); requestTree()", request)
        callback = self._method(self.host, "override fun onRequestLocalTree()", "override fun onManualImeChanged")
        self.assertIn("openInternalFolderPicker.invoke()", callback)
        self.assertNotIn("onRequestLocalTree()", callback.replace("override fun onRequestLocalTree()", "", 1))

    def test_selected_local_folder_is_readable_by_nokia_panel(self):
        self.assertIn("acceptLocalFolder(java.io.File folder)", self.panel)
        self.assertIn("DocumentFile.fromFile(folder)", self.panel)
        self.assertIn('"file".equalsIgnoreCase(file.getUri().getScheme())', self.panel)
        self.assertIn("new java.io.FileInputStream", self.panel)

    def test_open_uses_real_picker_predicate_not_media_purpose_guess(self):
        method = self._method(self.activity, "private void openBrowserFolderPicker()", "private void restoreBrowserAfterFolderPicker()")
        self.assertIn('console.mediaBrowser.isFilePickerOpen("browser-folder")', method)
        self.assertNotIn('getPurpose()', method)
        self.assertIn('public boolean isFilePickerOpen(String requestedPurpose)', self.media)

    def test_physical_routing_is_saved_and_restored_around_picker(self):
        opening = self._method(self.activity, "private void openBrowserFolderPicker()", "private void restoreBrowserAfterFolderPicker()")
        restoring = self._method(self.activity, "private void restoreBrowserAfterFolderPicker()", "private String browserControlName")
        self.assertIn("console.inputListener=null", opening)
        self.assertIn("console.inputListener=browserHost==null?null:browserPadInputListener", restoring)
        self.assertIn("browserPadInputListener", self.activity)
        # Files page consumes arrows/confirm itself while the browser is hidden.
        self.assertIn('page.equals("media")||page.equals("crop")||page.equals("files")', self.view)
        self.assertIn("return mediaBrowser.key(code)", self.view)

    def test_invalid_folder_path_reports_visible_error_and_restores(self):
        method = self._method(self.activity, 'if("browser-folder".equals(purpose)', 'if("export-photo".equals(purpose)')
        self.assertIn("restoreBrowserAfterFolderPicker()", method)
        self.assertIn("无法读取 SWF 文件夹", method)
        opening = self._method(self.activity, "private void openBrowserFolderPicker()", "private void restoreBrowserAfterFolderPicker()")
        self.assertIn("Toast.makeText", opening)

    def test_browser_visible_excludes_active_picker_and_close_clears_state(self):
        self.assertIn("private boolean browserVisible(){return browserHost!=null&&!browserFolderPickerActive;}", self.activity)
        close = self._method(self.activity, "private void closeBrowser()", "private boolean browserVisible")
        self.assertIn("browserFolderPickerActive=false", close)
        self.assertIn("browserPadInputListener=null", close)
        self.assertIn("java.util.Arrays.fill(browserAxisControl,-1)", close)

    def test_eden_multiple_picker_delegates_non_eden_purposes_to_super(self):
        integrated = (ROOT / "eden-integration/java/com/ansui/launcher/AnsuiEdenActivity.kt").read_text()
        method = self._method(integrated, "override fun onInternalFilesChosen(", "private fun installEdenDriver(")
        self.assertRegex(method, r"if \(internalPickerMode\s*\|\|\s*\(purpose != \"eden-driver\" && purpose != \"eden-games\"\)\)")
        self.assertIn("super.onInternalFilesChosen(purpose, uris, directory)", method)
        self.assertIn('if (purpose == "eden-games")', method)
        self.assertIn('purpose != "eden-driver"', method)
        # Unknown multi-URI purposes (including browser-folder) are delegated before Eden handling.
        self.assertLess(method.index("super.onInternalFilesChosen(purpose, uris, directory)"), method.index('if (purpose == "eden-games")'))

    def test_eden_single_picker_delegates_unknown_purposes_without_recursion(self):
        integrated = (ROOT / "eden-integration/java/com/ansui/launcher/AnsuiEdenActivity.kt").read_text()
        method = self._method(integrated, "override fun onInternalFileChosen(", "private fun collectGames(")
        self.assertRegex(method, r"if \(internalPickerMode\s*\|\|\s*!purpose\.startsWith\(\"eden-\"\)\)")
        self.assertIn("super.onInternalFileChosen(purpose, uri, directory)", method)
        self.assertIn('"eden-driver" ->', method)
        self.assertLess(method.index("super.onInternalFileChosen(purpose, uri, directory)"), method.index('"eden-driver" ->'))
        self.assertNotIn("else -> onInternalFileChosen(", method)

    def test_single_and_multiple_dispatch_contract_reaches_browser_picker(self):
        activity = self.activity
        media_complete = self._method(self.media, "private void completeFiles(", "private void confirmCurrentFolder(")
        self.assertIn("onInternalFilesChosen(requestedPurpose,uris,directory)", media_complete)
        multi = self._method(self.activity, "public void onInternalFilesChosen(", "public void onInternalFileCancelled")
        single = self._method(self.activity, "public void onInternalFileChosen(", 'if("browser-folder".equals(purpose)')
        self.assertIn("for(Uri uri:uris)onInternalFileChosen(purpose,uri,directory)", multi)
        self.assertIn("if(internalPickerMode){onInternalFilesChosen(purpose,java.util.Collections.singletonList(uri),directory);return;}", single)
        self.assertIn("((MainActivity)host).onInternalFilesChosen(requestedPurpose,uris,directory)", self.media)



if __name__ == "__main__":
    unittest.main(verbosity=2)
