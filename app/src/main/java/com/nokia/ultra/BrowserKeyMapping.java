package com.nokia.ultra;

import android.view.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Individual current Ansui handset bindings to computer keyboard identities. */
final class BrowserKeyMapping {
  static final class Control {
    final String id;
    final String label;
    final String defaultKey;
    Control(String id, String label, String defaultKey) {
      this.id = id; this.label = label; this.defaultKey = defaultKey;
    }
  }

  private static final List<Control> CONTROLS;
  static {
    List<Control> controls = new ArrayList<>();
    controls.add(new Control("UP", "方向上 ↑", "ArrowUp"));
    controls.add(new Control("DOWN", "方向下 ↓", "ArrowDown"));
    controls.add(new Control("LEFT", "方向左 ←", "ArrowLeft"));
    controls.add(new Control("RIGHT", "方向右 →", "ArrowRight"));

    controls.add(new Control("STICK_UP", "左摇杆上 W", "KeyW"));
    controls.add(new Control("STICK_DOWN", "左摇杆下 S", "KeyS"));
    controls.add(new Control("STICK_LEFT", "左摇杆左 A", "KeyA"));
    controls.add(new Control("STICK_RIGHT", "左摇杆右 D", "KeyD"));

    controls.add(new Control("STICK_RIGHT", "左摇杆右 D", "KeyD"));
    controls.add(new Control("A", "A 键", "KeyJ"));
    controls.add(new Control("B", "B 键", "KeyK"));
    controls.add(new Control("X", "X 键", "KeyL"));
    controls.add(new Control("Y", "Y 键", "KeyU"));
    controls.add(new Control("L", "L 肩键", "KeyI"));
    controls.add(new Control("R", "R 肩键", "KeyO"));
    controls.add(new Control("MINUS", "减号 −", "Escape"));
    controls.add(new Control("PLUS", "加号 +", "Enter"));
    controls.add(new Control("L2", "L2 键", "KeyQ"));
    controls.add(new Control("R2", "R2 键", "KeyE"));
    CONTROLS = Collections.unmodifiableList(controls);
  }

  private final Map<String, String> bindings = new LinkedHashMap<>();

  BrowserKeyMapping(int legacyProfile) { reset(); }
  static List<Control> controls() { return CONTROLS; }

  static String canonicalControl(String control) {
    if (control == null) return null;
    String id = control.trim().toUpperCase(Locale.ROOT);
    for (Control candidate : CONTROLS) if (candidate.id.equals(id)) return id;
    return null;
  }

  static String label(String control) {
    String id = canonicalControl(control);
    for (Control candidate : CONTROLS) if (candidate.id.equals(id)) return candidate.label;
    return "";
  }

  String targetId(String control) {
    String id = canonicalControl(control);
    return id == null ? "" : bindings.get(id);
  }
  BrowserKeyboard.Key target(String control) { return BrowserKeyboard.find(targetId(control)); }

  boolean set(String control, String keyId) {
    String id = canonicalControl(control);
    if (id == null || keyId == null || (!keyId.isEmpty() && BrowserKeyboard.find(keyId) == null)) return false;
    bindings.put(id, keyId);
    return true;
  }

  void reset() {
    bindings.clear();
    for (Control control : CONTROLS) bindings.put(control.id, control.defaultKey);
  }

  static String controlForEvent(int code) {
    switch (code) {
      case KeyEvent.KEYCODE_DPAD_UP: return "UP";
      case KeyEvent.KEYCODE_DPAD_DOWN: return "DOWN";
      case KeyEvent.KEYCODE_DPAD_LEFT: return "LEFT";
      case KeyEvent.KEYCODE_DPAD_RIGHT: return "RIGHT";
      case KeyEvent.KEYCODE_ENTER:
      case KeyEvent.KEYCODE_DPAD_CENTER:
      case KeyEvent.KEYCODE_BUTTON_A: return "A";
      case KeyEvent.KEYCODE_BUTTON_B: return "B";
      case KeyEvent.KEYCODE_BUTTON_X: return "X";
      case KeyEvent.KEYCODE_BUTTON_Y: return "Y";
      case KeyEvent.KEYCODE_BUTTON_L1: return "L";
      case KeyEvent.KEYCODE_BUTTON_R1: return "R";
      case KeyEvent.KEYCODE_BUTTON_L2: return "L2";
      case KeyEvent.KEYCODE_BUTTON_R2: return "R2";
      case KeyEvent.KEYCODE_MINUS: return "MINUS";
      case KeyEvent.KEYCODE_PLUS: return "PLUS";
      default: return null;
    }
  }
}
