package com.ansui.launcher;

import android.content.Context;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.provider.Settings;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;

/** Small, permission-aware indicator for the device's actual active network. */
public final class NetworkBadge {
    private static final int COLOR = 0xff303030;
    private static final int MUTED = 0xff8a8a8a;
    private static final int WIFI = 1;
    private static final int CELLULAR = 2;
    private static final int ETHERNET = 3;
    private static final int OFFLINE = 4;
    private static final int AIRPLANE = 5;
    private static final int OTHER_ACTIVE = 6;

    private NetworkBadge() { }

    /** Draw into the screen's existing logical 1280 x 720 Canvas coordinates. */
    public static void draw(SwitchView v, float x, float y) {
        if (v == null || v.c == null) return;
        NetworkState state = read(v.getContext());
        Canvas canvas = v.c;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(state.type == OFFLINE ? MUTED : v.ink());
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.8f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setTextAlign(Paint.Align.LEFT);

        switch (state.type) {
            case WIFI:
                if (state.rssiLevel > 0) drawWifiBars(canvas, paint, x, y, state.rssiLevel);
                else drawWifiType(canvas, paint, x, y);
                break;
            case CELLULAR:
                drawCellular(canvas, paint, x, y);
                break;
            case ETHERNET:
                drawEthernet(canvas, paint, x, y);
                break;
            case AIRPLANE:
                paint.setStyle(Paint.Style.FILL);
                paint.setTextSize(21);
                canvas.drawText("✈", x + 11, y + 23, paint);
                break;
            case OTHER_ACTIVE:
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(2.4f);
                canvas.drawCircle(x + 14, y + 14, 10, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setTextSize(10);
                canvas.drawText("NET", x + 29, y + 18, paint);
                break;
            default:
                drawOffline(canvas, paint, x, y);
                break;
        }
    }

    private static final class NetworkState {
        int type = OFFLINE;
        int rssiLevel = -1;
    }

    private static NetworkState read(Context context) {
        NetworkState result = new NetworkState();
        boolean active = false;
        try {
            ConnectivityManager manager = (ConnectivityManager) context.getSystemService(Context.CONNECTIVITY_SERVICE);
            if (manager != null) {
                Network network = manager.getActiveNetwork();
                NetworkCapabilities caps = network == null ? null : manager.getNetworkCapabilities(network);
                active = caps != null && (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                        || caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED));
                if (active) {
                    if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) {
                        result.type = WIFI;
                        result.rssiLevel = readWifiLevel(context);
                    } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) {
                        result.type = CELLULAR;
                    } else if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) {
                        result.type = ETHERNET;
                    } else {
                        // Active VPN/other transports are connected, but do not imply a radio type.
                        result.type = OTHER_ACTIVE;
                    }
                    return result;
                }
            }
        } catch (SecurityException ignored) {
            // Without ACCESS_NETWORK_STATE, no network state can be asserted.
        } catch (RuntimeException ignored) {
            // Some vendor ConnectivityManager implementations can fail transiently.
        }

        if (!active && isAirplaneMode(context)) result.type = AIRPLANE;
        return result;
    }

    /** Returns 0..4 only when Wi-Fi RSSI is actually available; otherwise -1. */
    private static int readWifiLevel(Context context) {
        try {
            WifiManager manager = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            if (manager == null) return -1;
            WifiInfo info = manager.getConnectionInfo();
            if (info == null || info.getNetworkId() < 0) return -1;
            int rssi = info.getRssi();
            if (rssi <= -127 || rssi == 0) return -1;
            if (Build.VERSION.SDK_INT >= 30 && info.getSSID() == null) return -1;
            if (rssi >= -55) return 4;
            if (rssi >= -67) return 3;
            if (rssi >= -75) return 2;
            if (rssi >= -85) return 1;
            return 0;
        } catch (SecurityException ignored) {
            return -1;
        } catch (RuntimeException ignored) {
            return -1;
        }
    }

    private static boolean isAirplaneMode(Context context) {
        try {
            return Settings.Global.getInt(context.getContentResolver(), Settings.Global.AIRPLANE_MODE_ON, 0) == 1;
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private static void drawWifiType(Canvas c, Paint p, float x, float y) {
        // Type-only mark is deliberately labeled: no RSSI bars are fabricated.
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f);
        c.drawArc(new RectF(x + 2, y + 2, x + 25, y + 25), 225, 90, false, p);
        c.drawArc(new RectF(x + 7, y + 7, x + 20, y + 20), 225, 90, false, p);
        p.setStyle(Paint.Style.FILL);
        c.drawCircle(x + 13.5f, y + 19, 2.2f, p);
        p.setTextSize(11.5f);
        c.drawText("Wi-Fi", x + 28, y + 19, p);
    }

    private static void drawWifiBars(Canvas c, Paint p, float x, float y, int level) {
        p.setStyle(Paint.Style.FILL);
        float left = x + 4;
        float base = y + 26;
        for (int i = 0; i < 4; i++) {
            float h = 6 + i * 4;
            p.setAlpha(i < level ? 255 : 55);
            c.drawRoundRect(left + i * 9, base - h, left + i * 9 + 5, base, 1.7f, 1.7f, p);
        }
        p.setAlpha(255);
        p.setTextSize(11.5f);
        c.drawText("Wi-Fi", x + 42, y + 19, p);
    }

    private static void drawCellular(Canvas c, Paint p, float x, float y) {
        p.setStyle(Paint.Style.FILL);
        c.drawRoundRect(x + 3, y + 10, x + 8, y + 25, 1.5f, 1.5f, p);
        c.drawRoundRect(x + 11, y + 6, x + 16, y + 25, 1.5f, 1.5f, p);
        c.drawRoundRect(x + 19, y + 2, x + 24, y + 25, 1.5f, 1.5f, p);
        p.setTextSize(12);
        c.drawText("M", x + 29, y + 19, p);
    }

    private static void drawEthernet(Canvas c, Paint p, float x, float y) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(2.5f);
        c.drawRoundRect(x + 3, y + 4, x + 37, y + 27, 3, 3, p);
        p.setStyle(Paint.Style.FILL);
        c.drawRect(x + 9, y + 1, x + 12, y + 8, p);
        c.drawRect(x + 18, y + 1, x + 21, y + 8, p);
        c.drawRect(x + 27, y + 1, x + 30, y + 8, p);
        p.setStrokeWidth(2);
        c.drawLine(x + 13, y + 20, x + 27, y + 20, p);
    }

    private static void drawOffline(Canvas c, Paint p, float x, float y) {
        p.setStyle(Paint.Style.STROKE);
        p.setStrokeWidth(3);
        c.drawCircle(x + 15, y + 15, 11, p);
        p.setStyle(Paint.Style.FILL);
        c.drawLine(x + 7, y + 23, x + 25, y + 5, p);
    }
}
