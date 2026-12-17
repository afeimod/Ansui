package com.ansui.launcher;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.drawable.Drawable;
import android.media.AudioManager;
import android.os.BatteryManager;
import android.os.Environment;
import android.os.StatFs;
import android.view.InputDevice;
import android.view.Window;
import android.view.WindowManager;

import java.text.Collator;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Native device services; uses only the Android SDK and Java standard library. */
public final class DeviceServices {
    private static final int ICON_SIZE = 128;
    private static final String UNAVAILABLE = "不可用";

    private DeviceServices() { }

    public static final class AppEntry {
        public String label;
        public String packageName;
        public ComponentName component;
        public Bitmap icon;

        public AppEntry(String label, String packageName, ComponentName component, Bitmap icon) {
            this.label = label;
            this.packageName = packageName;
            this.component = component;
            this.icon = icon;
        }
    }

    /** Returns visible launcher activities, one entry per component, excluding this package. */
    public static List<AppEntry> apps(Context context) {
        final List<AppEntry> result = new ArrayList<AppEntry>();
        if (context == null) return result;
        try {
            PackageManager manager = context.getPackageManager();
            String ownPackage = context.getPackageName();
            Intent query = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> activities = manager.queryIntentActivities(query, 0);
            Set<ComponentName> seen = new HashSet<ComponentName>();
            if (activities != null) {
                for (ResolveInfo resolved : activities) {
                    try {
                        if (resolved == null) continue;
                        ActivityInfo info = resolved.activityInfo;
                        if (info == null || !info.enabled || !info.exported
                                || info.applicationInfo == null || !info.applicationInfo.enabled
                                || info.packageName == null || info.name == null
                                || ownPackage.equals(info.packageName)) continue;
                        ComponentName component = new ComponentName(info.packageName, info.name);
                        if (!seen.add(component)) continue;
                        String label = info.packageName;
                        try {
                            CharSequence loaded = resolved.loadLabel(manager);
                            if (loaded != null && loaded.toString().trim().length() > 0) {
                                label = loaded.toString().trim();
                            }
                        } catch (RuntimeException ignored) { }
                        Drawable drawable = null;
                        try {
                            drawable = resolved.loadIcon(manager);
                        } catch (RuntimeException ignored) { }
                        Bitmap icon = renderIcon(drawable);
                        // Do not return entries that violate the promised 128 x 128 icon contract.
                        if (icon != null) {
                            result.add(new AppEntry(label, info.packageName, component, icon));
                        }
                    } catch (RuntimeException ignored) {
                        // A package can disappear or become inaccessible while enumerating.
                    } catch (OutOfMemoryError ignored) {
                        // Keep already collected entries if another icon cannot be allocated.
                        break;
                    }
                }
            }
            final Collator collator = Collator.getInstance(Locale.getDefault());
            Collections.sort(result, new Comparator<AppEntry>() {
                @Override public int compare(AppEntry left, AppEntry right) {
                    int byLabel = collator.compare(left.label, right.label);
                    if (byLabel != 0) return byLabel;
                    return left.component.flattenToString().compareTo(right.component.flattenToString());
                }
            });
        } catch (RuntimeException ignored) {
            // Package visibility/security failures yield an empty or partial list.
        }
        return result;
    }

    private static Bitmap renderIcon(Drawable drawable) {
        Bitmap bitmap = Bitmap.createBitmap(ICON_SIZE, ICON_SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        if (drawable != null) {
            Rect previousBounds = new Rect(drawable.getBounds());
            try {
                drawable.setBounds(0, 0, ICON_SIZE, ICON_SIZE);
                drawable.draw(canvas);
                return bitmap;
            } catch (RuntimeException ignored) {
                bitmap.eraseColor(Color.TRANSPARENT);
            } finally {
                try { drawable.setBounds(previousBounds); } catch (RuntimeException ignored) { }
            }
        }
        // An explicitly generic icon, never another app's icon.
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(Color.rgb(72, 82, 100));
        canvas.drawRoundRect(8, 8, 120, 120, 24, 24, paint);
        paint.setColor(Color.WHITE);
        for (int row = 0; row < 2; row++) {
            for (int column = 0; column < 2; column++) {
                float left = 34 + column * 34;
                float top = 34 + row * 34;
                canvas.drawRect(left, top, left + 26, top + 26, paint);
            }
        }
        return bitmap;
    }

    /** True means Android accepted startActivity, not that foreground arrival was verified. */
    public static boolean launch(Context context, AppEntry app) {
        if (context == null || app == null || app.component == null
                || app.packageName == null
                || !app.packageName.equals(app.component.getPackageName())) return false;
        try {
            Intent intent = new Intent(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER)
                    .setComponent(app.component)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
            context.startActivity(intent);
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /** Accepts android.settings.* actions; unsupported or restricted actions return false. */
    public static boolean openSettings(Context context, String action) {
        if (context == null || action == null || !action.startsWith("android.settings.")) return false;
        try {
            context.startActivity(new Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return true;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    /** Battery percentage 0..100, or -1 when unavailable. Does not register a receiver. */
    public static int battery(Context context) {
        if (context == null) return -1;
        try {
            Intent status = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (status == null || !status.getBooleanExtra(BatteryManager.EXTRA_PRESENT, true)) return -1;
            int level = status.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
            int scale = status.getIntExtra(BatteryManager.EXTRA_SCALE, -1);
            if (level < 0 || scale <= 0 || level > scale) return -1;
            return Math.round(level * 100.0f / scale);
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    /** STREAM_MUSIC volume percentage, or -1 when unavailable. */
    public static int volume(Context context) {
        if (context == null) return -1;
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null) return -1;
            int maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int current = audio.getStreamVolume(AudioManager.STREAM_MUSIC);
            if (maximum <= 0 || current < 0) return -1;
            return Math.min(100, Math.round(current * 100.0f / maximum));
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    /** Clamps 0..100 and requests STREAM_MUSIC volume; the getter can verify the result. */
    public static void volume(Context context, int percent) {
        if (context == null) return;
        try {
            AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
            if (audio == null || audio.isVolumeFixed()) return;
            int maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            if (maximum <= 0) return;
            int bounded = Math.max(0, Math.min(100, percent));
            audio.setStreamVolume(AudioManager.STREAM_MUSIC,
                    Math.round(bounded * maximum / 100.0f), 0);
        } catch (RuntimeException ignored) { }
    }

    /** Available internal data-partition space in decimal GB (1 GB = 1,000,000,000 bytes). */
    public static String storage(Context context) {
        try {
            StatFs stats = new StatFs(Environment.getDataDirectory().getAbsolutePath());
            long available = stats.getAvailableBytes();
            if (available < 0) return UNAVAILABLE;
            return String.format(Locale.getDefault(), "%.1f GB", available / 1000000000.0);
        } catch (RuntimeException ignored) {
            return UNAVAILABLE;
        }
    }

    /** Sets only the supplied Activity's window brightness; call on the main thread. */
    public static void brightness(Activity activity, float value) {
        if (activity == null || Float.isNaN(value) || Float.isInfinite(value)) return;
        try {
            if (activity.isFinishing() || activity.isDestroyed()) return;
            Window window = activity.getWindow();
            if (window == null) return;
            WindowManager.LayoutParams attributes = window.getAttributes();
            attributes.screenBrightness = Math.max(0.05f, Math.min(1.0f, value));
            window.setAttributes(attributes);
        } catch (RuntimeException ignored) { }
    }

    /** Names of currently attached, non-virtual gamepad/joystick devices, one per line. */
    public static String controllers() {
        try {
            List<String> names = new ArrayList<String>();
            Set<String> seen = new HashSet<String>();
            int[] ids = InputDevice.getDeviceIds();
            for (int id : ids) {
                InputDevice device = InputDevice.getDevice(id);
                if (device == null || device.isVirtual()) continue;
                int sources = device.getSources();
                if ((sources & InputDevice.SOURCE_GAMEPAD) != InputDevice.SOURCE_GAMEPAD
                        && (sources & InputDevice.SOURCE_JOYSTICK) != InputDevice.SOURCE_JOYSTICK) continue;
                String name = device.getName();
                if (name != null && name.trim().length() > 0 && seen.add(name.trim())) {
                    names.add(name.trim());
                }
            }
            if (names.isEmpty()) return "未检测到手柄";
            final Collator collator = Collator.getInstance(Locale.getDefault());
            Collections.sort(names, collator);
            StringBuilder output = new StringBuilder();
            for (String name : names) {
                if (output.length() > 0) output.append('\n');
                output.append(name);
            }
            return output.toString();
        } catch (RuntimeException ignored) {
            return UNAVAILABLE;
        }
    }
}
