package com.ansui.launcher;

import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import java.util.function.IntConsumer;

/** A held direction may come from a touch, a hat axis, or a key with its own OS repeat. */
final class DirectionRepeat implements Runnable {
    private final View view;
    private final IntConsumer move;
    private int held;
    private boolean fromAxis;

    DirectionRepeat(View view, IntConsumer move) {
        this.view = view;
        this.move = move;
    }

    void key(int code, boolean down) {
        if (!down) {
            if (held == code) stop();
        } else if (held != code) {
            stop();
            held = code;
            view.postDelayed(this, 350);
            move.accept(code);
        }
    }

    void axis(float x, float y) {
        if (Math.max(Math.abs(x), Math.abs(y)) < .5f) {
            if (fromAxis) stop();
            return;
        } else if (Math.abs(y) >= Math.abs(x)) {
            key(y > 0 ? KeyEvent.KEYCODE_DPAD_DOWN : KeyEvent.KEYCODE_DPAD_UP, true);
        } else {
            key(x > 0 ? KeyEvent.KEYCODE_DPAD_RIGHT : KeyEvent.KEYCODE_DPAD_LEFT, true);
        }
        fromAxis = held != 0;
    }

    void motion(MotionEvent event) {
        float x = event.getAxisValue(MotionEvent.AXIS_HAT_X);
        float y = event.getAxisValue(MotionEvent.AXIS_HAT_Y);
        if (x == 0 && y == 0) {
            x = event.getAxisValue(MotionEvent.AXIS_X);
            y = event.getAxisValue(MotionEvent.AXIS_Y);
        }
        axis(x, y);
    }

    void stop() {
        fromAxis = false;
        held = 0;
        view.removeCallbacks(this);
    }

    @Override public void run() {
        if (held == 0) return;
        view.postDelayed(this, 105);
        move.accept(held);
    }
}
