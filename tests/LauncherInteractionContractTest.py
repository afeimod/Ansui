import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
MAIN = ROOT / 'app/src/main'
SHELL = MAIN / 'java/com/ansui/launcher'
PANEL = MAIN / 'java/com/nokia/ultra/BrowserPanel.java'


class LauncherInteractionContractTest(unittest.TestCase):
    def test_panel_consumes_navigation_before_game_mappings(self):
        panel = PANEL.read_text()
        for method in ('dispatchHandsetKey', 'dispatchGameKey'):
            body = panel.split('public boolean ' + method, 1)[1].split('\n  }', 1)[0]
            self.assertLess(body.index('dispatchUiKey('), body.index('!hasHandsetMapping('))
        self.assertIn('if (!down) return heldUiKeys.remove(source)', panel)
        self.assertIn('navigateOverlay(overlay, key)', panel)
        self.assertIn('next.requestRectangleOnScreen(', panel)
        self.assertIn('HOME_URL.equals(webView.getUrl())', panel)
        self.assertIn('address.setIncludeFontPadding(false)', panel)
        self.assertIn('nav.setBaselineAligned(false)', panel)

    @unittest.skipUnless(shutil.which('node'), 'Node required for home navigation')
    def test_home_grid_navigation_and_activation(self):
        home = (MAIN / 'assets/browser-home/index.html').read_text()
        script = home[home.index('let column = 0;'):home.index("$('#clear').onclick")]
        harness = r'''
const assert = require('node:assert/strict');
const window = {}, document = { addEventListener() {} };
function target(offsetTop=0) {
    return {offsetWidth:40, offsetTop, classList:{add(){},remove(){}}, scrollIntoView(){},
            focus(){document.activeElement=this}, blur(){document.activeElement=null}, click(){this.clicked=true}};
}
const input=target(), form=target(), theme=target(), clear=target(), go=target();
const $ = key => ({'form':form, '#theme':theme, '#clear':clear, '#go':go})[key];
let cols;
'''
        checks = r'''
const send=window.linboxNavigate;
for (cols of [1,2,4]) {
    const cards=Array.from({length:12},(_,i)=>target(Math.floor(i/cols)*80));
    clearPadFocus();
    document.activeElement=null;
    document.querySelectorAll=()=>[{children:cards.slice(0,8)},{children:cards.slice(8)}];
    send('DOWN');
    send('UP'); assert.equal(document.activeElement,form);
    send('DOWN'); assert.equal(document.activeElement,cards[0]);
    send('RIGHT'); send('UP'); assert.equal(send('A'),'edit');
    assert.equal(document.activeElement,input);
    send('DOWN'); assert.equal(document.activeElement,cards[Math.min(cols-1,1)]);
    send('FIRST'); assert.equal(document.activeElement,cards[0]);
    for (let i=0;i<12;i++) {
        assert.equal(document.activeElement,cards[i]);
        send('A'); assert(cards[i].clicked);
        if (i%cols===cols-1) {
            send('RIGHT'); assert.equal(document.activeElement,cards[i]);
            for(let j=1;j<cols;j++) send('LEFT');
            send('DOWN');
        } else send('RIGHT');
    }
    for(let i=0;i<12/cols;i++) send('UP');
    assert.equal(document.activeElement,form); assert.equal(send('A'),'edit');
    clear.offsetWidth=0; send('RIGHT'); assert.equal(document.activeElement,go);
    clear.offsetWidth=40; send('LEFT'); assert.equal(document.activeElement,clear);
    send('UP'); assert.equal(document.activeElement,theme);
}
'''
        subprocess.run(['node', '-e', harness + script + checks], check=True)

    @unittest.skipUnless(shutil.which('java') and shutil.which('javac'), 'JDK required')
    def test_menu_selection_survives_touch_mode_and_stale_native_focus(self):
        panel = PANEL.read_text()
        methods = panel[panel.index('  private void collectOverlayControls('):
                        panel.index('  private void postHandsetDirectionWatchdog(')]
        # Model a virtual pad tap: no focusable menu rows, and the system focus
        # stays on the first row even after the selection has moved elsewhere.
        harness = '''
import java.util.*;
class MenuTest {
    static final int VISIBLE=0;
    static class View {
        boolean enabled=true, clicked, scrolled;
        int visibility=VISIBLE;
        int getVisibility(){return visibility;}
        boolean isEnabled(){return enabled;}
        boolean isClickable(){return true;}
        boolean isInTouchMode(){return true;}
        View findFocus(){return null;}
        void performClick(){clicked=true;}
        void requestFocus(){throw new AssertionError("touch mode");}
        int getWidth(){return 100;}
        int getHeight(){return 64;}
        void requestRectangleOnScreen(Object rect, boolean immediate){scrolled=true;}
    }
    static class ViewGroup extends View {
        List<View> items=new ArrayList<>();
        int getChildCount(){return items.size();}
        View getChildAt(int i){return items.get(i);}
    }
    static class TextView extends View {}
    static class EditText extends TextView {}
    View lastControlFocus;
    void selectNavigationControl(View item){lastControlFocus=item;}
    void openManualIme(){throw new AssertionError("wrong action");}
    public static void main(String[] args){new MenuTest().run();}
    void run(){
        TextView first=new TextView(), disabled=new TextView(), hidden=new TextView();
        disabled.enabled=false; hidden.visibility=8;
        ViewGroup menu=new ViewGroup(){View findFocus(){return first;}};
        ViewGroup rows=new ViewGroup();
        menu.items.add(new TextView()); menu.items.add(rows);
        rows.items.addAll(Arrays.asList(first,disabled,hidden));
        for(int i=0;i<23;i++) rows.items.add(new TextView());
        selectNavigationControl(first);
        for(int i=0;i<23;i++) {
            navigateOverlay(menu,"DOWN");
            assert lastControlFocus==rows.items.get(i+3) && lastControlFocus.scrolled;
        }
        navigateOverlay(menu,"DOWN"); navigateOverlay(menu,"A");
        assert rows.items.get(25).clicked && !first.clicked;
        for(int i=0;i<23;i++) navigateOverlay(menu,"UP");
        assert lastControlFocus==first;
    }
'''
        with tempfile.TemporaryDirectory() as folder:
            test = Path(folder) / 'MenuTest.java'
            test.write_text(harness + methods.replace('new android.graphics.Rect(0, 0, next.getWidth(), next.getHeight())', 'null') + '}')
            subprocess.run(['java', '-ea', str(test)], check=True)

    def test_vibration_uses_one_preference_and_skips_repeat(self):
        view = (SHELL / 'SwitchView.java').read_text()
        pad = (SHELL / 'Pad.java').read_text()
        self.assertIn('prefs.getBoolean("vibrate",true)', view)
        self.assertIn('putBoolean("vibrate",!enabled)', view)
        self.assertIn('event.getRepeatCount()!=0', view)
        self.assertGreaterEqual(pad.count('if(down)v.keyPulse()'), 2)
        self.assertNotIn('keyPulse()', pad.split('now>=nextBrowserDpadHeartbeat){', 1)[1].split('}', 1)[0])

    def test_launcher_sliders_support_focus_adjustment_and_touch_drag(self):
        view = (SHELL / 'SwitchView.java').read_text()
        slider = view[view.index('    void slider('):view.index('    void paragraph(', view.index('    void slider('))]
        self.assertIn('h.sliderAction=action', slider)
        self.assertIn('setSlider(activeSlider,x)', view)
        self.assertIn('activeSlider=h;setSlider(h,x)', view)
        self.assertIn('adjustFocusedSlider(-1)', view)
        self.assertIn('adjustFocusedSlider(1)', view)
        self.assertNotIn('id+"minus"', slider)
        self.assertNotIn('id+"plus"', slider)

    def test_library_paging_does_not_change_home_or_app_position(self):
        library = (SHELL / 'LibraryUi.java').read_text()
        for screen, cursor in [('eden','edenPage'), ('cards','cardPage'), ('album','photoPage'), ('apps','v.appPage')]:
            self.assertIn(f'case "{screen}": {cursor}=next; break;', library)
        self.assertNotIn('v.gameStart=', library)
        self.assertIn('Math.min(page,pages-1)', library)
        self.assertIn('TextUtils.ellipsize(', library)
        self.assertIn('Math.min(sx,sy)', library)
