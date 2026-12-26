"""Contracts for persisted local SWF folders, direction watchdog, and browser text scale."""
from pathlib import Path
import unittest

ROOT = Path(__file__).resolve().parents[1]
PANEL = ROOT / "app/src/main/java/com/nokia/ultra/BrowserPanel.java"
PAD = ROOT / "app/src/main/java/com/ansui/launcher/Pad.java"
SHELL = ROOT / "app/src/main/java/com/ansui/launcher/SwitchView.java"


class LocalSwfPersistenceAndInputContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.panel = PANEL.read_text()
        cls.pad = PAD.read_text()
        cls.shell = SHELL.read_text()

    def test_file_folder_is_saved_and_restored(self):
        accept = self.panel[self.panel.index("public boolean acceptLocalFolder"):self.panel.index("public boolean acceptLocalTreeUri")]
        restore = self.panel[self.panel.index("private void restoreTree"):self.panel.index("private void localParent")]
        self.assertIn('putString("localFolderPath"', accept)
        self.assertIn('remove("treeUri")', accept)
        self.assertIn('getString("localFolderPath"', restore)
        self.assertIn('DocumentFile.fromFile(folder)', restore)
        self.assertIn('folder.isDirectory() && folder.canRead()', restore)

    def test_saf_selection_replaces_file_folder_preference(self):
        self.assertIn('putString("treeUri", uri.toString()).remove("localFolderPath")', self.panel)

    def test_browser_home_and_local_swf_tools_remain_available(self):
        home = (ROOT / 'app/src/main/assets/browser-home/index.html').read_text()
        self.assertIn('webView.loadUrl(HOME_URL)', self.panel)
        self.assertIn('"browser-home/index.html"', self.panel)
        route = self.panel[self.panel.index('private boolean routeTopLevelUrl'):self.panel.index('private WebResourceResponse interceptLocalResource')]
        self.assertIn('LinBox <span>Browser</span>', home)
        self.assertIn('nokia-browser://search?q=', home)
        self.assertIn('open(query)', route)
        self.assertIn('nokia-browser://local-flash', home)
        self.assertIn('nokia-browser://local-files', home)
        self.assertIn('"local-flash".equals(uri.getHost())', route)
        self.assertIn('"local-files".equals(uri.getHost())', route)
        self.assertIn('findLocal(relative)', self.panel)
        self.assertIn('flashResources.interceptLocal(activity, uri)', self.panel)

    def test_browser_opens_home_with_compact_tab_and_full_navigation_toolbar(self):
        chrome = self.panel[self.panel.index('tabScroll = new HorizontalScrollView(uiContext)'):self.panel.index('content = new FrameLayout(uiContext)')]
        startup = self.panel[self.panel.index('restoreTree();'):self.panel.index('  /** Navigate to an HTTP(S) URL')]
        self.assertIn('openFlashHome();', startup)
        self.assertNotIn('open(last)', startup)
        self.assertIn('browserTabs.get(activeBrowserTab).url = "nokia-browser://home"', self.panel)
        self.assertIn('this::createBrowserTab', chrome)
        overlay_draw = self.shell[self.shell.index('if(browserInputOverlay)'):self.shell.index('boolean glGame')]
        self.assertNotIn('canvas.drawColor(Color.TRANSPARENT,PorterDuff.Mode.CLEAR)', overlay_draw)
        self.assertIn('private void createBrowserTab()', self.panel)
        self.assertIn('private void selectBrowserTab(int index)', self.panel)
        self.assertIn('private void closeBrowserTab(int index)', self.panel)
        self.assertIn('tabScroll.setHorizontalScrollBarEnabled(false)', self.panel)
        self.assertIn('value.substring(0, 17) + "…"', self.panel)
        self.assertIn('requestAddressText();\n      openManualIme();', self.panel)
        for icon in ('BACK','FORWARD','HOME','RELOAD','BOOKMARKS','FULLSCREEN'):
            self.assertIn('BrowserToolbarButton.Icon.' + icon, chrome)
        self.assertIn('BrowserToolbarButton.Icon.FULLSCREEN', chrome)
        self.assertNotIn('HorizontalScrollView menuStrip', chrome)
        self.assertNotIn('displayActions', chrome)

    def test_web_page_text_stays_normal_and_native_browser_ui_is_doubled(self):
        self.assertIn('settings.setTextZoom(100)', self.panel)
        self.assertIn('webView.getSettings().setTextZoom(100)', self.panel)
        self.assertIn('private static final float UI_FONT_SCALE = 2f;', self.panel)
        self.assertIn('address.setTextSize(TypedValue.COMPLEX_UNIT_PX, uiTextSize(12))', self.panel)
        self.assertIn('button.setTextSize(TypedValue.COMPLEX_UNIT_PX, uiTextSize(11))', self.panel)
        self.assertIn('view.setTextSize(TypedValue.COMPLEX_UNIT_PX, uiTextSize(size))', self.panel)
        self.assertIn('input.setTextSize(TypedValue.COMPLEX_UNIT_PX, uiTextSize(14))', self.panel)
        self.assertIn('toolbar.addView(nav, new LayoutParams(LayoutParams.MATCH_PARENT, dp(44)))', self.panel)
        self.assertIn('head, new LayoutParams(LayoutParams.MATCH_PARENT, dp(48))', self.panel)
        self.assertIn('row.setMinHeight(dp(64))', self.panel)
        self.assertIn('entries[i].contains("\\n") ? dp(96) : LayoutParams.WRAP_CONTENT', self.panel)
        self.assertIn('LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT', self.panel)

    def test_dragging_between_direction_buttons_keeps_dpad_pointer_held(self):
        overlay_move = self.pad[self.pad.index('if(action==MotionEvent.ACTION_MOVE)', self.pad.index('boolean event(MotionEvent e)')):self.pad.index('if(action==MotionEvent.ACTION_UP', self.pad.index('boolean event(MotionEvent e)'))]
        overlay_down = self.pad[self.pad.index('float x=logicalX(e,idx)', self.pad.index('boolean event(MotionEvent e)')):self.pad.index('Key best=', self.pad.index('boolean event(MotionEvent e)'))]
        body_move = self.pad[self.pad.index('private boolean bodyEvent'):self.pad.index('for(int i=0;i<2;i++)')]
        self.assertIn('overlayDirectionAt(logicalX(e,j),logicalY(e,j))', overlay_move)
        self.assertIn('overlayDirectionAt(x,y)', overlay_down)
        self.assertIn('bodyDirectionAt(x,y)', body_move)
        self.assertIn('private java.util.Set<Integer> directionAt(float x,float y,boolean body)', self.pad)
        self.assertIn('updateDpadPointer(pointer,', self.pad)
        self.assertIn('dispatchDpad(id,false)', self.pad)
        self.assertIn('dispatchDpad(id,true)', self.pad)

    def test_diagonal_dpad_zones_have_longer_radial_reach(self):
        sector = self.pad[self.pad.index('private java.util.Set<Integer> dpadSector'):self.pad.index('private void dispatchDpad')]
        self.assertIn('result.size()==2?3.25f:2.45f', sector)
        self.assertIn('Diagonal sectors extend farther outward than cardinal sectors.', sector)
        self.assertIn('distance>maxDistance', sector)
        self.assertNotIn('Math.PI/12', sector)
        self.assertIn('Math.PI/8', sector)

    def test_browser_dpad_heartbeat_and_timeout_release(self):
        self.assertIn('nextBrowserDpadHeartbeat', self.pad)
        self.assertIn('v.browserInputOverlay&&v.inputListener!=null', self.pad)
        self.assertIn('handsetDirectionWatchdog', self.panel)
        self.assertIn('now - last < 700', self.panel)
        self.assertIn('heldBrowserKeys.change(source, null, false', self.panel)


if __name__ == "__main__":
    unittest.main(verbosity=2)
