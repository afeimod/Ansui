"""Regression contracts for browser fullscreen IME and stuck-key handling."""
from pathlib import Path
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[1]
ACTIVITY = ROOT / "app/src/main/java/com/ansui/launcher/MainActivity.java"
HOST = ROOT / "app/src/main/java/com/ansui/launcher/BrowserHostView.kt"
PANEL = ROOT / "app/src/main/java/com/nokia/ultra/BrowserPanel.java"
PAD = ROOT / "app/src/main/java/com/ansui/launcher/Pad.java"


class FullscreenInputContractTest(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.activity = ACTIVITY.read_text()
        cls.host = HOST.read_text()
        cls.panel = PANEL.read_text()
        cls.pad = PAD.read_text()

    def test_browser_window_blocks_implicit_ime_and_uses_hidden_adjustment(self):
        method = self.activity[self.activity.index("void setBrowserImeEnabled"):self.activity.index("public void openBrowser")]
        self.assertIn("FLAG_ALT_FOCUSABLE_IM", method)
        self.assertIn("SOFT_INPUT_ADJUST_NOTHING", method)
        self.assertIn("WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED", method)
        self.assertIn("enabled?WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED", method)
        self.assertIn("window.addFlags", method)
        self.assertIn("window.clearFlags", method)

    def test_browser_open_disables_ime_before_webview_is_created(self):
        method = self.activity[self.activity.index("public void openBrowser"):self.activity.index("private void openBrowserFolderPicker")]
        self.assertLess(method.index("setBrowserImeEnabled(false)"), method.index("new BrowserHostView"))

    def test_webview_connects_to_android_ime_after_page_tap(self):
        touch = self.panel[self.panel.index("public boolean onTouchEvent"):self.panel.index("protected void onMeasure")]
        self.assertIn("checkEditableWebFocus();", touch)
        self.assertNotIn("host.onManualImeChanged(true)", touch)
        self.assertIn("tagName||''", self.panel)
        self.assertIn("return super.onCheckIsTextEditor();", self.panel)
        self.assertIn("return super.onCreateInputConnection(info);", self.panel)
        self.assertIn("enabled?WindowManager.LayoutParams.SOFT_INPUT_STATE_UNSPECIFIED", self.activity)

    def test_address_tap_opens_manual_ime(self):
        self.assertIn("requestAddressText();", self.panel)
        self.assertIn("openManualIme();", self.panel)

    def test_fullscreen_releases_keys_and_hides_keyboard_before_focus(self):
        method = self.panel[self.panel.index("public void setFullscreenMode"):self.panel.index("public boolean isFullscreenMode")]
        self.assertLess(method.index("closeManualIme()"), method.index("requestFocusFromTouch()"))
        self.assertIn("hideSystemKeyboard()", method)

    def test_activity_pause_and_resume_forward_browser_lifecycle(self):
        pause = self.activity[self.activity.index("@Override protected void onPause"):self.activity.index("@Override protected void onDestroy")]
        resume = self.activity[self.activity.index("@Override protected void onResume"):self.activity.index("@Override public void onWindowFocusChanged")]
        self.assertIn("browserHost.onPause()", pause)
        self.assertIn("browserHost.onResume()", resume)
        self.assertIn("releaseAll()", pause)

    def test_host_exposes_lifecycle_release_to_activity_and_updates_ime_policy(self):
        self.assertIn("(context as? MainActivity)?.setBrowserImeEnabled(open)", self.host)
        self.assertIn("fun releaseInputForOverlay()", self.host)
        self.assertIn("fun onPause()", self.host)
        self.assertIn("fun onResume()", self.host)
        self.assertIn("panel.releaseInputForOverlay()", self.host)
        self.assertIn("panel.onPause()", self.host)
        self.assertIn("panel.onResume()", self.host)

    def test_pad_reset_releases_dpad_and_analog_state(self):
        reset = self.pad[self.pad.index("void reset()"):self.pad.index("float logicalX")]
        self.assertIn("releaseAllDpadPointers()", reset)
        self.assertIn("k.dir=0", reset)
        self.assertIn("axis(0,0,0)", reset)
        self.assertIn("axis(1,0,0)", reset)

    def test_browser_close_releases_panel_before_removing_host(self):
        method = self.activity[self.activity.index("private void closeBrowser"):self.activity.index("private boolean browserVisible")]
        self.assertLess(method.index("browserHost.releaseInputForOverlay()"), method.index("browserHost=null"))
        self.assertIn("setBrowserImeEnabled(true)", method)

    def test_stale_hardware_repeat_is_consumed_without_recreating_press(self):
        method = self.panel[self.panel.index("public boolean dispatchGameKey"):self.panel.index("private void dispatchMappedKey")]
        self.assertIn("down && event.getRepeatCount() > 0 && quarantinedHardwareSources.contains(source)", method)
        self.assertIn("return true", method[method.index("quarantinedHardwareSources.contains(source)"):])
        guard = method.index("quarantinedHardwareSources.contains(source)")
        dispatch = method.index("dispatchMappedKey(heldBrowserKeys.change(source")
        self.assertIn("dispatchMappedKey(heldBrowserKeys.change(source", method)
        mapped = self.panel[self.panel.index("private void dispatchMappedKey"):self.panel.index("/** The first level lists")]
        self.assertNotIn("webView.requestFocusFromTouch();", mapped)

    def test_async_ime_callback_is_invalidated_when_manual_ime_closes(self):
        open_method = self.panel[self.panel.index("public void openManualIme"):self.panel.index("public void toggleManualIme")]
        close_method = self.panel[self.panel.index("public void closeManualIme"):self.panel.index("private int rendererMeasureSpec")]
        self.assertIn("final long requestGeneration = ++imeGeneration", open_method)
        self.assertIn("requestGeneration == imeGeneration", open_method)
        self.assertIn("imeGeneration++", close_method)

    def test_window_focus_loss_releases_browser_inputs_and_js_routes(self):
        focus = self.panel[self.panel.index("public void onWindowFocusChanged"):self.panel.index("private void navigateFromAddress")]
        self.assertIn("!hasWindowFocus", focus)
        self.assertIn("releaseHeldBrowserKeys()", focus)
        self.assertIn("releaseHeldBrowserKeys()", focus)
        release = self.panel[self.panel.index("private void releaseHeldBrowserKeys"):self.panel.index("public void requestLocalTreeFromHost")]
        self.assertIn("window.__nokiaReleaseHandsetKeys", release)

    def test_activity_window_focus_loss_releases_browser_and_pause_resumes_it(self):
        focus = self.activity[self.activity.index("@Override public void onWindowFocusChanged"):self.activity.index("@Override protected void onPause")]
        self.assertIn("browserHost.releaseInputForWindowFocusLoss()", focus)
        pause = self.activity[self.activity.index("@Override protected void onPause"):self.activity.index("@Override protected void onDestroy")]
        self.assertIn("browserHost.onPause()", pause)
        self.assertIn("releaseAll()", pause)

    def test_escape_and_back_route_to_nokia_panel(self):
        on_back = self.activity[self.activity.index("@Override public void onBackPressed"):self.activity.index("@Override public boolean onKeyDown")]
        on_key = self.activity[self.activity.index("@Override public boolean onKeyDown"):self.activity.index("@Override public boolean onGenericMotionEvent")]
        self.assertIn("browserHost.onBackPressed()", on_back)
        self.assertIn("browserHost.onBackPressed()", on_key)
        self.assertNotIn("BrowserQuickBus", on_back + on_key)
        self.assertIn("fun onBackPressed(): Boolean = panel.onBackPressed()", self.host)

    def test_real_handset_script_keeps_keyup_on_original_target_and_releases_on_blur(self):
        node = r'''
const assert = require("node:assert/strict");
const fs = require("node:fs");
const vm = require("node:vm");
const source = fs.readFileSync(process.argv[1], "utf8");
function makeFrame(parentWindow) {
  const listeners = Object.create(null);
  const events = [];
  const target = { tagName: "CANVAS", dispatchEvent(event) { events.push(event); return true; } };
  const document = {
    body: {}, documentElement: {}, activeElement: null, hidden: false,
    querySelectorAll() { return document.frames || []; },
    addEventListener(name, fn) { (listeners[name] ||= []).push(fn); },
    createEvent() { return { initEvent(type) { this.type = type; } }; }
  };
  document.activeElement = target;
  const window = {
    parent: parentWindow || null, navigator: {},
    addEventListener(name, fn) { (listeners["window:" + name] ||= []).push(fn); },
    dispatch(name, event = {}) { for (const fn of listeners["window:" + name] || []) fn(event); },
    postMessage(data) { if (parentWindow) window.dispatch("message", {source:parentWindow, data}); },
    KeyboardEvent: class { constructor(type, options) { this.type = type; Object.assign(this, options); } }
  };
  if (!parentWindow) window.parent = window;
  const context = vm.createContext({window, document, console, URL, Map, Object, Array, Set, String, Number, Math});
  vm.runInContext(source, context, {filename: "handset-keys.js"});
  return {window, document, listeners, target, events};
}
const parent = makeFrame(null);
const child = makeFrame(parent.window);
parent.document.frames = [{contentWindow:child.window}];
parent.document.activeElement = parent.target;
const down = {code:"ArrowRight", action:"down", repeat:false, shiftKey:true};
const up = {code:"ArrowRight", action:"up", repeat:false};
assert.equal(parent.window.__nokiaDispatchHandsetKey(down), true);
parent.document.activeElement = {tagName:"INPUT", dispatchEvent() { throw new Error("wrong target"); }};
assert.equal(parent.window.__nokiaDispatchHandsetKey(up), true);
assert.equal(parent.events.length, 2);
assert.deepEqual(parent.events.map(event => event.type), ["keydown", "keyup"]);
assert.equal(parent.events[1].code, "ArrowRight");
assert.equal(parent.events[1].shiftKey, true, "keyup preserves original modifier state");
assert.equal(typeof parent.window.__nokiaReleaseHandsetKeys, "function", "script must expose release-all");
parent.document.activeElement = parent.target;
assert.equal(parent.window.__nokiaDispatchHandsetKey({code:"KeyA",action:"down",shiftKey:true}), true);
parent.window.dispatch("blur");
assert.deepEqual(parent.events.slice(-2).map(event => event.type), ["keydown", "keyup"]);
assert.equal(parent.events.at(-1).shiftKey, true, "release-all preserves original modifier state");
assert.equal(parent.window.__nokiaDispatchHandsetKey({code:"ArrowDown",action:"down"}), true);
parent.window.dispatch("pagehide");
assert.equal(parent.events.at(-1).type, "keyup");
assert.equal(parent.window.__nokiaDispatchHandsetKey({code:"ArrowLeft",action:"down"}), true);
parent.document.hidden = true;
for (const fn of parent.listeners.visibilitychange || []) fn();
assert.equal(parent.events.at(-1).type, "keyup");
// Parent release-all should also release the child frame's key at its original target.
child.document.activeElement = child.target;
assert.equal(child.window.__nokiaDispatchHandsetKey({code:"KeyB",action:"down"}), true);
assert.equal(parent.window.__nokiaDispatchHandsetKey({code:"KeyC",action:"down"}), true);
parent.window.__nokiaReleaseHandsetKeys();
assert.equal(parent.events.at(-1).type, "keyup");
assert.equal(parent.events.at(-1).code, "KeyC");
assert.equal(child.events.at(-1).type, "keyup");
assert.equal(child.events.at(-1).code, "KeyB");
'''
        result = subprocess.run(
            ["node", "-e", node, str(ROOT / "app/src/main/assets/browser/handset-keys.js")],
            capture_output=True, text=True, check=False,
        )
        self.assertEqual(result.returncode, 0, result.stdout + result.stderr)


if __name__ == "__main__":
    unittest.main(verbosity=2)
