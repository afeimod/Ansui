package com.ansui.launcher;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.provider.Settings;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** Native 1280 x 720 initial setup. All saved choices belong to this launcher. */
public final class SetupFlow {
    private static final int LAST = 16;
    private static final int RED = 0xffe60012;
    private static final int BLUE = 0xff3447d5;
    private static final String NOTICE = "setupLocalNoticeAccepted";
    private static final String ZONE = "setupDisplayTimeZone";
    private static final String[] TITLES = {
        "", "语言 / Language", "居住地", "本应用使用说明", "互联网设置", "时区",
        "日期与时间", "添加用户", "添加用户", "添加用户", "添加用户", "添加用户",
        "Nintendo Account", "添加用户", "Nintendo Switch Online", "致监护人", ""
    };
    private static final String[] LANGUAGES = {
        "English", "Français", "Deutsch", "Español", "Italiano", "Nederlands",
        "Português", "Русский", "日本語", "繁體中文", "简体中文", "한국어"
    };
    private static final String[] REGIONS = {
        "中国大陆", "香港 / 台湾 / 韩国", "美洲大陆", "欧洲", "澳大利亚 / 新西兰", "日本"
    };
    private static final String[] ZONE_IDS = {
        "Asia/Shanghai", "Asia/Hong_Kong", "Asia/Taipei", "Asia/Seoul",
        "Asia/Tokyo", "Europe/London", "America/New_York"
    };
    private static final String[] ZONE_NAMES = {
        "上海", "香港", "台北", "首尔", "东京", "伦敦", "纽约"
    };

    private SetupFlow() { }

    public static void draw(final SwitchView v) {
        final int step = Math.max(0, Math.min(LAST, v.setup));
        if (v.focus.length() == 0) v.focus = defaultFocus(step);
        v.fill(0, 0, 1280, 720, v.dark ? 0xff2d2d2d : 0xfffcfdfd);
        if (step == 0) { start(v); return; }
        if (step == LAST) { ready(v); return; }
        v.header(TITLES[step]);
        progress(v, step);
        v.footer(true);
        switch (step) {
            case 1:
                languages(v);
                break;
            case 2:
                for (int i = 0; i < REGIONS.length; i++) {
                    final String region = REGIONS[i];
                    choice(v, "region" + i, region, 218, 150 + i * 74, 844, 70, () -> {
                        v.prefs.edit().putString("region", region).apply();
                        v.host.syncEdenPreferences();
                        step(v, 3);
                    });
                }
                break;
            case 3:
                notice(v);
                break;
            case 4:
                network(v);
                break;
            case 5:
                timeZones(v);
                break;
            case 6:
                dateTime(v);
                break;
            case 7:
                usersIntro(v);
                break;
            case 8:
                v.text("请选择添加用户的方法。", 640, 255, 27, v.ink(), true);
                v.button("createUser", "重新创建本地用户", 340, 383, 600, 70, () -> step(v, 9));
                v.button("inheritUser", "从其他 Nintendo Switch 继承用户数据", 340, 478, 600, 70,
                    () -> v.message("继承用户数据", "本应用没有连接 Nintendo Switch 的数据迁移服务。\n不能导入主机用户、购买记录或游戏存档。\n请选择重新创建本地用户。"));
                v.text("仅设置本机启动器的头像与昵称。", 640, 588, 24, SwitchView.GRAY, true);
                break;
            case 9:
                v.text("请选择你的头像。", 640, 173, 30, v.ink(), true);
                v.userIcon(565, 220, 150);
                v.button("chooseAvatar", "选择头像", 360, 417, 560, 68, () -> v.go("characters"));
                v.button("avatarNext", "下一步", 360, 514, 560, 68, () -> step(v, 10));
                break;
            case 10:
                v.text("请输入昵称。", 640, 173, 30, v.ink(), true);
                v.userIcon(575, 215, 130);
                v.button("nickname", v.prefs.getString("name", "玩家"), 360, 390, 560, 70, v.host::nickname);
                v.text("昵称保存在本机，可以稍后更改。", 640, 494, 24, SwitchView.GRAY, true);
                v.button("nameNext", "下一步", 390, 541, 500, 66, () -> step(v, 11));
                break;
            case 11:
                v.text("使用此本地用户。", 640, 174, 28, v.ink(), true);
                v.userIcon(560, 236, 160);
                v.text(v.prefs.getString("name", "玩家"), 640, 445, 30, v.ink(), true);
                v.button("confirmUser", "OK", 370, 494, 540, 70, () -> step(v, 12));
                break;
            case 12:
                account(v);
                break;
            case 13:
                multipleUsers(v);
                break;
            case 14:
                online(v);
                break;
            case 15:
                parental(v);
                break;
            default:
                step(v, LAST);
                break;
        }
    }

    private static void step(SwitchView v, int number) {
        v.setup = number;
        v.go("setup");
    }

    private static String defaultFocus(int step) {
        switch (step) {
            case 0: return "startSetup";
            case 1: return "language10";
            case 2: return "region0";
            case 3: return "noticeCheck";
            case 4: return "wifiSettings";
            case 5: return "systemZone";
            case 6: return "dateNext";
            case 7: return "addUser";
            case 8: return "createUser";
            case 9: return "chooseAvatar";
            case 10: return "nickname";
            case 11: return "confirmUser";
            case 12: return "accountLater";
            case 13: return "usersDone";
            case 14: return "onlineNext";
            case 15: return "parentalSettings";
            default: return "finishSetup";
        }
    }

    private static void progress(SwitchView v, int step) {
        int group = step <= 6 ? step - 1 : step < 15 ? 6 : 7;
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        for (int i = 0; i < 8; i++) {
            paint.setStyle(i > group ? Paint.Style.STROKE : Paint.Style.FILL);
            paint.setStrokeWidth(1.5f);
            paint.setColor(i == group ? BLUE : i < group ? v.ink() : 0xffaab0b0);
            v.c.drawCircle(997 + i * 29, 52, i == group ? 7 : 4, paint);
        }
    }

    /** A plain list row with the reference's thin divider and turquoise focus. */
    private static void choice(SwitchView v, String id, String label,
            float x, float y, float width, float height, Runnable action) {
        if (id.equals(v.focus)) {
            v.fill(x, y, x + width, y + height, v.dark ? 0xff363e3e : 0xfff0ffff);
            // SwitchView animates one shared focus frame across choices.
        } else {
            v.fill(x, y + height - 1, x + width, y + height, v.lineColor());
        }
        v.text(label, x + 16, y + height / 2 + 10, 27, v.ink(), false);
        v.hit(id, x, y, width, height, action);
    }

    private static void start(final SwitchView v) {
        v.fill(0, 0, 1280, 720, RED);
        switchMark(v.c, 541, 162, 198, 200, Color.WHITE);
        v.text("NINTENDO", 640, 420, 30, Color.WHITE, true);
        v.text("SWITCH", 640, 473, 52, Color.WHITE, true);
        v.text("初次使用，请完成设置。", 640, 552, 26, Color.WHITE, true);
        if ("startSetup".equals(v.focus)) v.stroke(432, 586, 848, 648, Color.WHITE, 2);
        v.text("Ⓐ  开始设置", 640, 627, 28, Color.WHITE, true);
        v.hit("startSetup", 400, 575, 480, 85, () -> step(v, 1));
    }

    private static void switchMark(Canvas canvas, float x, float y, float w, float h, int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(10);
        canvas.drawRoundRect(new RectF(x, y, x + w * .43f, y + h), 30, 30, paint);
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(x + w * .21f, y + h * .32f, 18, paint);
        canvas.drawRoundRect(new RectF(x + w * .57f, y, x + w, y + h), 30, 30, paint);
        paint.setColor(RED);
        canvas.drawCircle(x + w * .78f, y + h * .66f, 18, paint);
    }

    private static void languages(final SwitchView v) {
        for (int i = 0; i < LANGUAGES.length; i++) {
            final int index = i;
            final String label = LANGUAGES[i];
            float x = i < 6 ? 120 : 660;
            float y = 158 + (i % 6) * 71;
            choice(v, "language" + i, label, x, y, 500, 69, () -> {
                if (index == 10) {
                    v.prefs.edit().putString("language", "zh-CN").apply();
                    v.host.syncEdenPreferences();
                    step(v, 2);
                } else {
                    v.message("语言 / Language", "此版本目前仅提供简体中文界面。\nThis build supports Simplified Chinese only.\n请选择“简体中文”继续设置。");
                }
            });
        }
    }

    private static void notice(final SwitchView v) {
        v.text("请阅读本应用的本地使用说明，确认后继续。", 640, 192, 27, v.ink(), true);
        v.text("这是 Ansui 启动器的说明，不是任天堂使用协议。", 640, 244, 24, SwitchView.GRAY, true);
        v.button("readNotice", "查看本地使用说明", 390, 303, 500, 60,
            () -> v.message("Ansui 本地使用说明", "本应用是 Android 原生启动器，设置保存在本机。\n头像、昵称与应用绑定不构成任天堂账户。\n本应用不提供 Switch 游戏或任天堂在线服务。\nWi-Fi、日期和家长控制由 Android 系统管理。"));
        boolean accepted = v.prefs.getBoolean(NOTICE, false);
        int color = accepted ? BLUE : v.ink();
        v.stroke(481, 403, 511, 433, color, 2);
        if (accepted) {
            v.fill(481, 403, 511, 433, BLUE);
            Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            paint.setColor(Color.WHITE);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(3);
            Path path = new Path();
            path.moveTo(486, 417); path.lineTo(493, 425); path.lineTo(507, 409);
            v.c.drawPath(path, paint);
        }
        if ("noticeCheck".equals(v.focus)) v.stroke(465, 390, 820, 447, SwitchView.CYAN, 3);
        v.text("已阅读本应用使用说明", 525, 429, 26, v.ink(), false);
        v.hit("noticeCheck", 465, 385, 355, 65, () -> {
            v.prefs.edit().putBoolean(NOTICE, !v.prefs.getBoolean(NOTICE, false)).apply();
            v.focus = "noticeNext";
            v.invalidate();
        });
        v.button("noticeNext", "下一步", 390, 514, 500, 70, () -> {
            if (v.prefs.getBoolean(NOTICE, false)) step(v, 4);
            else v.message("本应用使用说明", "请先阅读并勾选“已阅读本应用使用说明”。");
        });
    }

    private static void network(final SwitchView v) {
        v.text("连接互联网", 640, 186, 30, v.ink(), true);
        wifiIcon(v.c, 640, 283, v.ink());
        v.text("在 Android 的 Wi-Fi 设置中选择真实网络。", 640, 349, 26, v.ink(), true);
        v.text("返回后继续；也可以稍后再设置。", 640, 398, 24, SwitchView.GRAY, true);
        v.button("wifiSettings", "打开 Wi-Fi 设置", 360, 445, 560, 65,
            () -> v.system(Settings.ACTION_WIFI_SETTINGS));
        v.button("networkNext", "继续 / 稍后设置", 360, 541, 560, 65, () -> step(v, 5));
    }

    private static void wifiIcon(Canvas canvas, float x, float y, int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color); paint.setStrokeWidth(7); paint.setStyle(Paint.Style.STROKE);
        for (int i = 0; i < 3; i++) {
            float r = 23 + i * 22;
            canvas.drawArc(new RectF(x - r, y - r, x + r, y + r), 216, 108, false, paint);
        }
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(x, y + 1, 7, paint);
    }

    private static void timeZones(final SwitchView v) {
        final String system = TimeZone.getDefault().getID();
        choice(v, "systemZone", "使用系统时区：" + offset(TimeZone.getDefault()) + "  " + system,
            218, 108, 844, 64, () -> {
                v.prefs.edit().putString(ZONE, system).apply();
                step(v, 6);
            });
        for (int i = 0; i < ZONE_IDS.length; i++) {
            final String id = ZONE_IDS[i];
            String label = offset(TimeZone.getTimeZone(id)) + "     " + ZONE_NAMES[i];
            choice(v, "zone" + i, label, 218, 184 + i * 53, 844, 52, () -> {
                v.prefs.edit().putString(ZONE, id).apply();
                step(v, 6);
            });
        }
        v.text("仅选择本应用的时间显示，不更改 Android 系统时区。", 640, 614, 24, SwitchView.GRAY, true);
    }

    private static String offset(TimeZone zone) {
        int minutes = zone.getOffset(System.currentTimeMillis()) / 60000;
        return String.format(Locale.ROOT, "UTC%s%02d:%02d", minutes < 0 ? "−" : "+",
            Math.abs(minutes) / 60, Math.abs(minutes) % 60);
    }

    private static void dateTime(final SwitchView v) {
        TimeZone zone = TimeZone.getTimeZone(v.prefs.getString(ZONE, TimeZone.getDefault().getID()));
        Date now = new Date();
        SimpleDateFormat date = new SimpleDateFormat("yyyy 年 MM 月 dd 日", Locale.SIMPLIFIED_CHINESE);
        SimpleDateFormat time = new SimpleDateFormat("HH : mm : ss", Locale.ROOT);
        date.setTimeZone(zone); time.setTimeZone(zone);
        v.text("使用设备当前的真实时间", 640, 169, 28, v.ink(), true);
        v.text(date.format(now), 640, 261, 32, v.ink(), true);
        v.text(time.format(now), 640, 324, 32, v.ink(), true);
        v.text(offset(zone) + "  " + zone.getID(), 640, 383, 25, SwitchView.GRAY, true);
        v.text("此处不修改系统时间。需要调整时请进入 Android 设置。", 640, 440, 24, SwitchView.GRAY, true);
        v.button("dateSettings", "系统日期和时间设置", 360, 477, 560, 60,
            () -> v.system(Settings.ACTION_DATE_SETTINGS));
        v.button("dateNext", "下一步", 390, 563, 500, 60, () -> step(v, 7));
    }

    private static void usersIntro(final SwitchView v) {
        v.text("添加使用这台设备的用户。", 640, 186, 30, v.ink(), true);
        v.userIcon(569, 245, 142);
        v.text("选择头像和昵称，建立你的本地配置。", 640, 457, 27, v.ink(), true);
        v.text("此版本保留一个本地用户配置。", 640, 505, 24, SwitchView.GRAY, true);
        v.button("addUser", "下一步", 390, 550, 500, 64, () -> step(v, 8));
    }

    private static void account(final SwitchView v) {
        v.text("关联 Nintendo Account", 640, 200, 32, v.ink(), true);
        v.userIcon(582, 246, 116);
        v.paragraph("本应用未接入任天堂账户认证。\n不会要求输入任天堂账号、密码或验证码。\n当前用户的昵称与头像仅保存在这台 Android 设备上。", 240, 424, 26, v.ink());
        v.button("accountLater", "稍后再说", 390, 558, 500, 62, () -> step(v, 13));
    }

    private static void multipleUsers(final SwitchView v) {
        v.text("当前已设置一个本地用户。", 640, 180, 28, v.ink(), true);
        v.userIcon(225, 252, 92);
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(v.lineColor()); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(2);
        for (int i = 1; i < 8; i++) v.c.drawCircle(271 + i * 108, 298, 45, paint);
        v.text("空位仅用于展示设置界面；当前版本只支持一个本地配置。", 640, 406, 24, SwitchView.GRAY, true);
        v.button("moreUsers", "关于继续添加用户", 370, 448, 540, 65,
            () -> v.message("本地用户", "当前版本只有一个本地配置。\n更改昵称和头像会编辑当前配置。\n不会创建额外用户、独立存档或任天堂账户。"));
        v.button("usersDone", "直接完成用户设置", 370, 542, 540, 65, () -> step(v, 14));
    }

    private static void online(final SwitchView v) {
        v.fill(220, 145, 1060, 312, RED);
        v.text("Nintendo Switch Online", 640, 245, 32, Color.WHITE, true);
        v.text("了解在线服务", 640, 372, 30, v.ink(), true);
        v.paragraph("会员、联机和云存档等服务需要任天堂官方支持的设备。\n本启动器不提供订阅、联机、云存档或会员权益。\n你可以继续使用本机已安装的 Android 应用。", 210, 430, 26, v.ink());
        v.button("onlineNext", "下一步", 390, 567, 500, 60, () -> step(v, 15));
    }

    private static void parental(final SwitchView v) {
        v.text("可以按每个家庭的规则，决定设备使用时间。", 640, 183, 27, v.ink(), true);
        phoneAndClock(v);
        v.paragraph("使用 Android 系统的\n数字健康和家长控制功能。", 810, 290, 26, v.ink());
        v.text("本应用不会声称已经启用系统监护。", 640, 598, 24, SwitchView.GRAY, true);
        v.button("parentalSettings", "打开 Android 系统设置", 805, 397, 370, 65,
            () -> v.system(Settings.ACTION_SETTINGS));
        v.button("parentalSkip", "跳过 / 继续", 805, 488, 370, 65, () -> step(v, LAST));
    }

    private static void phoneAndClock(SwitchView v) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(v.ink()); paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3);
        v.c.drawRoundRect(new RectF(208, 266, 360, 501), 18, 18, paint);
        v.c.drawLine(257, 282, 311, 282, paint);
        v.fill(220, 301, 348, 430, 0xffff9337);
        v.text("家庭规则", 284, 359, 25, Color.WHITE, true);
        v.text("使用时间", 284, 402, 24, Color.WHITE, true);
        v.c.drawCircle(284, 479, 9, paint);
        for (int i = 0; i < 3; i++) v.circle(405 + i * 24, 377, 5, 0xfff38d4a);
        v.c.drawCircle(604, 378, 91, paint);
        v.c.drawCircle(604, 366, 47, paint);
        v.c.drawLine(604, 366, 604, 337, paint);
        v.c.drawLine(604, 366, 626, 380, paint);
        v.text("时间由系统管理", 604, 504, 25, v.ink(), true);
    }

    private static void ready(final SwitchView v) {
        v.footer(true);
        v.text("准备完毕！", 203, 279, 32, v.ink(), false);
        v.paragraph("按 HOME 键，\n打开 HOME 菜单吧。", 203, 374, 27, v.ink());
        controllerHome(v);
        v.button("finishSetup", "打开 HOME 菜单", 183, 499, 450, 68, () -> {
            v.prefs.edit().putBoolean("setupDone", true).apply();
            v.go("home");
        });
        v.hit("setupHome", 882, 370, 225, 180, () -> {
            v.prefs.edit().putBoolean("setupDone", true).apply();
            v.go("home");
        });
    }

    private static void controllerHome(SwitchView v) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setStyle(Paint.Style.FILL); paint.setColor(v.dark ? 0xff646464 : 0xffc5c9c9);
        v.c.drawRoundRect(new RectF(927, 133, 1070, 565), 62, 62, paint);
        v.fill(927, 133, 969, 565, v.dark ? 0xff646464 : 0xffc5c9c9);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(3); paint.setColor(v.ink());
        v.c.drawRoundRect(new RectF(927, 133, 1070, 565), 62, 62, paint);
        v.c.drawCircle(995, 361, 32, paint);
        v.c.drawCircle(995, 361, 24, paint);
        v.text("＋", 952, 189, 27, v.ink(), true);
        String[] labels = {"X", "A", "B", "Y"};
        float[] xs = {995, 1030, 995, 960};
        float[] ys = {220, 252, 284, 252};
        for (int i = 0; i < labels.length; i++) {
            v.circle(xs[i], ys[i], 16, v.ink());
            v.text(labels[i], xs[i], ys[i] + 8, 24, v.dark ? Color.BLACK : Color.WHITE, true);
        }
        v.circle(972, 449, 17, v.ink());
        homeGlyph(v.c, 972, 449, 21, Color.WHITE);
        paint.setColor(BLUE); paint.setStrokeWidth(5);
        v.c.drawCircle(803, 432, 85, paint);
        Path pointer = new Path();
        pointer.moveTo(884, 459); pointer.lineTo(944, 475); pointer.lineTo(879, 479);
        v.c.drawPath(pointer, paint);
        v.circle(803, 432, 49, v.ink());
        v.circle(803, 432, 41, v.dark ? 0xff2d2d2d : 0xfffcfdfd);
        homeGlyph(v.c, 803, 432, 48, v.ink());
    }

    private static void homeGlyph(Canvas canvas, float x, float y, float size, int color) {
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color);
        Path house = new Path();
        house.moveTo(x - size * .5f, y - size * .05f);
        house.lineTo(x, y - size * .43f);
        house.lineTo(x + size * .5f, y - size * .05f);
        house.lineTo(x + size * .35f, y - size * .05f);
        house.lineTo(x + size * .35f, y + size * .4f);
        house.lineTo(x + size * .10f, y + size * .4f);
        house.lineTo(x + size * .10f, y + size * .05f);
        house.lineTo(x - size * .10f, y + size * .05f);
        house.lineTo(x - size * .10f, y + size * .4f);
        house.lineTo(x - size * .35f, y + size * .4f);
        house.lineTo(x - size * .35f, y - size * .05f);
        house.close();
        canvas.drawPath(house, paint);
    }
}
