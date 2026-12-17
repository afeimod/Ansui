package com.ansui.launcher;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.media.MediaMetadataRetriever;
import android.os.SystemClock;

import java.io.File;

/**
 * Asynchronous image/video wallpaper source for the native SwitchView canvas.
 * Video is silent by construction: decoded frames are sampled by MediaMetadataRetriever,
 * never played through MediaPlayer. Call lifecycle methods with the owning Activity.
 */
public final class Wallpaper {
    private static final int WIDTH = 1280;
    private static final int HEIGHT = 720;
    private static final long VIDEO_FRAME_PERIOD_MS = 100L;

    private final SwitchView view;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final State home = new State("home");
    private final State lock = new State("lock");
    private State active;
    private boolean paused;
    private boolean released;

    private final class State {
        final String key;
        final Object gate = new Object();
        String path;
        boolean video;
        boolean configured;
        boolean loadFinished;
        boolean errorNotified;
        boolean isPaused;
        long generation;
        long durationMs;
        Bitmap bitmap;
        Thread worker;

        State(String key) { this.key = key; }
    }

    public Wallpaper(SwitchView v) {
        if (v == null) throw new IllegalArgumentException("SwitchView is required");
        view = v;
    }

    /** Draws the already-decoded frame/image into the logical 1280 x 720 screen. */
    public void draw(Canvas canvas, String which) {
        if (canvas == null || released || paused || which == null || "none".equals(which)) {
            setActive(null);
            return;
        }
        final State state;
        if ("home".equals(which)) state = home;
        else if ("lock".equals(which)) state = lock;
        else {
            setActive(null);
            return;
        }
        setActive(state);
        String path = view.prefs.getString(which + "Media", "");
        boolean video = view.prefs.getBoolean(which + "Video", false);
        ensureConfigured(state, path, video);
        synchronized (state.gate) {
            Bitmap frame = state.bitmap;
            if (frame != null && !frame.isRecycled()) drawCenterCrop(canvas, frame);
        }
    }

    /** Removes a custom image/video wallpaper and its cached frames. */
    public void clear(String which) {
        if (!"home".equals(which) && !"lock".equals(which)) return;
        view.prefs.edit().remove(which + "Media").remove(which + "Video").apply();
        State state = "home".equals(which) ? home : lock;
        reconfigure(state, "", false, true);
        view.invalidate();
    }

    /** Reloads the currently selected wallpaper from preferences. */
    public void reload() {
        if (released) return;
        reconfigure(home, view.prefs.getString("homeMedia", ""), view.prefs.getBoolean("homeVideo", false), true);
        reconfigure(lock, view.prefs.getString("lockMedia", ""), view.prefs.getBoolean("lockVideo", false), true);
        State selected = active;
        if (selected != null) startIfNeeded(selected);
    }

    /** Stops video sampling and leaves decoded images/frames available for resume. */
    public void pause() {
        paused = true;
        stopWorker(home, true);
        stopWorker(lock, true);
    }

    /** Resumes asynchronous decoding for the last requested home/lock wallpaper. */
    public void resume() {
        if (released) return;
        paused = false;
        State selected = active;
        if (selected != null) {
            synchronized (selected.gate) { selected.isPaused = false; }
            startIfNeeded(selected);
        }
    }

    /** Stops workers and releases cached bitmaps. This instance cannot be reused. */
    public void release() {
        if (released) return;
        released = true;
        paused = true;
        active = null;
        stopWorker(home, false);
        stopWorker(lock, false);
        recycleBitmap(home);
        recycleBitmap(lock);
    }

    private void setActive(State next) {
        if (active == next) {
            if (next != null && !paused && !released) {
                synchronized (next.gate) { next.isPaused = false; }
                startIfNeeded(next);
            }
            return;
        }
        State previous = active;
        active = next;
        if (previous != null) stopWorker(previous, true);
        if (next != null && !paused && !released) {
            synchronized (next.gate) { next.isPaused = false; }
            startIfNeeded(next);
        }
    }

    private void ensureConfigured(State state, String path, boolean video) {
        synchronized (state.gate) {
            if (state.configured && equal(state.path, path) && state.video == video) return;
        }
        reconfigure(state, path, video, false);
    }

    private void reconfigure(State state, String path, boolean video, boolean force) {
        final long token;
        synchronized (state.gate) {
            if (!force && state.configured && equal(state.path, path) && state.video == video) return;
            state.configured = true;
            state.path = path == null ? "" : path.trim();
            state.video = video;
            state.errorNotified = false;
            state.loadFinished = false;
            state.isPaused = paused;
            state.durationMs = 0L;
            token = ++state.generation;
        }
        stopWorker(state, false);
        recycleBitmap(state);
        if (state.path.isEmpty()) return;
        if (state != active || paused || released) return;
        startWorker(state, token);
    }

    private void startIfNeeded(State state) {
        final long token;
        synchronized (state.gate) {
            if (!state.configured || state.path.isEmpty() || state.worker != null || paused || released
                    || state.loadFinished) return;
            token = state.generation;
        }
        startWorker(state, token);
    }

    private void startWorker(final State state, final long token) {
        synchronized (state.gate) {
            if (!validLocked(state, token) || state.worker != null || state.isPaused) return;
            Thread thread = new Thread(() -> {
                if (state.video) decodeVideo(state, token);
                else decodeImage(state, token);
            }, "wallpaper-" + state.key + (state.video ? "-video" : "-image"));
            thread.setDaemon(true);
            state.worker = thread;
            thread.start();
        }
    }

    private void decodeImage(State state, long token) {
        Bitmap result = null;
        try {
            String path = getPath(state, token);
            if (path == null || !new File(path).isFile()) throw new IllegalArgumentException("找不到壁纸文件");
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            BitmapFactory.decodeFile(path, bounds);
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw new IllegalArgumentException("图片格式不受支持");
            int sample = 1;
            while (bounds.outWidth / sample > WIDTH * 2 || bounds.outHeight / sample > HEIGHT * 2) sample <<= 1;
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inSampleSize = sample;
            options.inPreferredConfig = Bitmap.Config.ARGB_8888;
            result = BitmapFactory.decodeFile(path, options);
            if (result == null) throw new IllegalArgumentException("无法解码图片");
            publish(state, token, result);
            result = null;
        } catch (Exception e) {
            notifyFailure(state, token, "壁纸加载失败", e);
        } finally {
            if (result != null && !result.isRecycled()) result.recycle();
            clearWorker(state, token, true);
        }
    }

    private void decodeVideo(State state, long token) {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        try {
            String path = getPath(state, token);
            if (path == null || !new File(path).isFile()) throw new IllegalArgumentException("找不到视频壁纸文件");
            retriever.setDataSource(path);
            String duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            long durationMs = duration == null ? 0 : Long.parseLong(duration);
            if (durationMs <= 0) throw new IllegalArgumentException("视频时长无效");
            synchronized (state.gate) {
                if (!validLocked(state, token)) return;
                state.durationMs = durationMs;
            }
            final long startMs = SystemClock.elapsedRealtime();
            long nextFrameAt = 0;
            while (valid(state, token)) {
                long elapsed = SystemClock.elapsedRealtime() - startMs;
                long timeMs = elapsed % durationMs;
                Bitmap frame = retriever.getFrameAtTime(timeMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST);
                if (frame != null) publish(state, token, frame);
                else notifyFailure(state, token, "视频壁纸读取不到画面", null);
                nextFrameAt += VIDEO_FRAME_PERIOD_MS;
                long wait = nextFrameAt - (SystemClock.elapsedRealtime() - startMs);
                if (wait > 0) Thread.sleep(wait);
                else nextFrameAt = SystemClock.elapsedRealtime() - startMs;
            }
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        } catch (Exception e) {
            notifyFailure(state, token, "视频壁纸加载失败", e);
            synchronized (state.gate) {
                if (state.generation == token) state.loadFinished = true;
            }
        } finally {
            try { retriever.release(); } catch (Exception ignored) { }
            clearWorker(state, token, false);
        }
    }

    private String getPath(State state, long token) {
        synchronized (state.gate) { return validLocked(state, token) ? state.path : null; }
    }

    private boolean valid(State state, long token) {
        synchronized (state.gate) { return validLocked(state, token); }
    }

    private boolean validLocked(State state, long token) {
        return !released && !paused && !state.isPaused && state.generation == token && state == active;
    }

    private void publish(final State state, final long token, final Bitmap bitmap) {
        if (bitmap == null) return;
        if (!valid(state, token)) { if (!bitmap.isRecycled()) bitmap.recycle(); return; }
        view.post(() -> {
            Bitmap previous = null;
            synchronized (state.gate) {
                if (!validLocked(state, token)) {
                    if (!bitmap.isRecycled()) bitmap.recycle();
                    return;
                }
                previous = state.bitmap;
                state.bitmap = bitmap;
            }
            if (previous != null && previous != bitmap && !previous.isRecycled()) previous.recycle();
            view.invalidate();
        });
    }

    private void notifyFailure(State state, long token, String title, Exception error) {
        final String detail = error == null || error.getMessage() == null ? "" : ": " + error.getMessage();
        synchronized (state.gate) {
            if (!validLocked(state, token) || state.errorNotified) return;
            state.errorNotified = true;
        }
        view.post(() -> {
            if (!released && state.generation == token) view.toast(title + detail);
        });
    }

    private void clearWorker(State state, long token, boolean finished) {
        synchronized (state.gate) {
            if (state.generation == token) {
                state.worker = null;
                if (finished && !Thread.currentThread().isInterrupted() && state == active && !paused && !released) {
                    state.loadFinished = true;
                }
            }
        }
    }

    private void stopWorker(State state, boolean pauseState) {
        Thread old;
        synchronized (state.gate) {
            if (pauseState) state.isPaused = true;
            else state.isPaused = false;
            old = state.worker;
            state.worker = null;
        }
        if (old != null) old.interrupt();
    }

    private void recycleBitmap(State state) {
        Bitmap old;
        synchronized (state.gate) {
            old = state.bitmap;
            state.bitmap = null;
        }
        if (old != null && !old.isRecycled()) old.recycle();
    }

    private void drawCenterCrop(Canvas canvas, Bitmap bitmap) {
        float targetAspect = (float) WIDTH / HEIGHT;
        float sourceAspect = (float) bitmap.getWidth() / bitmap.getHeight();
        Rect src;
        if (sourceAspect > targetAspect) {
            int cropWidth = Math.max(1, Math.round(bitmap.getHeight() * targetAspect));
            int left = (bitmap.getWidth() - cropWidth) / 2;
            src = new Rect(left, 0, left + cropWidth, bitmap.getHeight());
        } else {
            int cropHeight = Math.max(1, Math.round(bitmap.getWidth() / targetAspect));
            int top = (bitmap.getHeight() - cropHeight) / 2;
            src = new Rect(0, top, bitmap.getWidth(), top + cropHeight);
        }
        canvas.drawBitmap(bitmap, src, new RectF(0, 0, WIDTH, HEIGHT), paint);
    }

    private static boolean equal(String a, String b) {
        return a == null ? b == null : a.equals(b);
    }
}
