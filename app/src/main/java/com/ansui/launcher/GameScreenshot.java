package com.ansui.launcher;

import android.app.Activity;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.view.PixelCopy;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.widget.Toast;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Copy the game display without asking the launcher to redraw a hardware-backed view. */
public final class GameScreenshot {
    private static boolean busy;

    private GameScreenshot() {}

    public static void capture(Activity activity, View display) {
        if (busy) return;
        Context context = activity.getApplicationContext();
        if (display == null || !display.isShown() || display.getWidth() <= 0 || display.getHeight() <= 0) {
            Toast.makeText(context, "游戏画面尚未就绪", Toast.LENGTH_SHORT).show();
            return;
        }
        busy = true;
        Handler main = new Handler(Looper.getMainLooper());
        if (display instanceof TextureView) {
            try {
                Bitmap frame = ((TextureView) display).getBitmap();
                if (frame != null) {
                    save(context, frame, main);
                    return;
                }
            } catch (IllegalStateException ignored) {
                // The texture may have been detached during a page change.
            }
            finish(context, "小主机画面尚未就绪");
            return;
        }
        Bitmap output = Bitmap.createBitmap(display.getWidth(), display.getHeight(), Bitmap.Config.ARGB_8888);
        PixelCopy.OnPixelCopyFinishedListener copied = result -> {
            if (result == PixelCopy.SUCCESS) save(context, output, main);
            else {
                output.recycle();
                finish(context, "游戏截图失败（" + result + "）");
            }
        };
        try {
            if (display instanceof SurfaceView) {
                PixelCopy.request((SurfaceView) display, output, copied, main);
            } else {
                int[] location = new int[2];
                display.getLocationInWindow(location);
                Rect area = new Rect(location[0], location[1], location[0] + display.getWidth(),
                        location[1] + display.getHeight());
                PixelCopy.request(activity.getWindow(), area, output, copied, main);
            }
        } catch (IllegalArgumentException | IllegalStateException error) {
            output.recycle();
            finish(context, "游戏画面尚未就绪");
        }
    }

    private static void save(Context context, Bitmap frame, Handler main) {
        new Thread(() -> {
            File dir = new File(context.getFilesDir(), "screenshots");
            File output = new File(dir, "Screenshot-" + System.currentTimeMillis() + ".png");
            try {
                if (!dir.isDirectory() && !dir.mkdirs()) throw new IOException("无法创建相册");
                try (FileOutputStream stream = new FileOutputStream(output)) {
                    if (!frame.compress(Bitmap.CompressFormat.PNG, 100, stream)) throw new IOException("无法写入截图");
                }
                main.post(() -> finish(context, "游戏截图已保存到相册"));
            } catch (IOException error) {
                output.delete();
                main.post(() -> finish(context, "截图失败，" + error.getMessage()));
            } finally {
                frame.recycle();
            }
        }, "AnsuiScreenshot").start();
    }

    private static void finish(Context context, String message) {
        busy = false;
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }
}
