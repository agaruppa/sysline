package com.minis.sysline;

import android.app.ActivityManager;
import android.app.ActivityOptions;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.BroadcastReceiver;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.TrafficStats;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.widget.RemoteViews;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/* loaded from: classes.dex */
public class Widget extends AppWidgetProvider {
    public static final String PREF = "sysline";
    public static final String REFRESH = "com.minis.sysline.REFRESH";
    public static final String TAP = "com.minis.sysline.TAP";
    static final long WINDOW = 420;
    /** Шрифт по умолчанию (v4.1): Inter. */
    public static final String DEFAULT_FONT = "inter";
    public static final String[] FIELDS = {"ram_used", "ram_free", "disk", "card", "cpu", "freq", "bat", "temp", "net", "uptime", "alarm", "clock"};
    public static final String[] DEFAULT_ON = {"ram_used", "cpu", "disk", "card"};

    @Override // android.appwidget.AppWidgetProvider
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] iArr) {
        for (int i : iArr) {
            render(context, appWidgetManager, i);
        }
    }

    @Override // android.appwidget.AppWidgetProvider
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                          int appWidgetId, Bundle newOptions) {
        render(context, appWidgetManager, appWidgetId);
    }

    @Override // android.appwidget.AppWidgetProvider, android.content.BroadcastReceiver
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        // v4.2: перед обновлением сверяем шрифт Minis Launcher
        LauncherFont.sync(context);
        // v4.4: и день/ночь лончера (режим theme=auto)
        LauncherTheme.sync(context);
        if (REFRESH.equals(intent.getAction())) {
            refreshAll(context);
        } else if (TAP.equals(intent.getAction())) {
            onTap(context);
        }
    }

    private void onTap(Context context) {
        final Context applicationContext = context.getApplicationContext();
        final SharedPreferences sharedPreferences = applicationContext.getSharedPreferences(PREF, 0);
        final long currentTimeMillis = System.currentTimeMillis();
        long j = sharedPreferences.getLong("tap_ms", 0L);
        if (j > 0 && currentTimeMillis - j <= WINDOW) {
            sharedPreferences.edit().putLong("tap_ms", 0L).apply();
            openSettings(applicationContext);
        } else {
            final BroadcastReceiver.PendingResult goAsync = goAsync();
            sharedPreferences.edit().putLong("tap_ms", currentTimeMillis).apply();
            new Handler(Looper.getMainLooper()).postDelayed(new Runnable() { // from class: com.minis.sysline.Widget.1
                @Override // java.lang.Runnable
                public void run() {
                    if (sharedPreferences.getLong("tap_ms", 0L) == currentTimeMillis) {
                        sharedPreferences.edit().putLong("tap_ms", 0L).apply();
                        Widget.openTarget(applicationContext, sharedPreferences);
                    }
                    goAsync.finish();
                }
            }, WINDOW);
        }
    }

    static void launch(Context context, Intent intent) {
        PendingIntent activity = null;
        ActivityOptions makeBasic = null;
        intent.addFlags(268435456);
        try {
            activity = PendingIntent.getActivity(context, 21, intent, 201326592);
            makeBasic = ActivityOptions.makeBasic();
            makeBasic.setPendingIntentBackgroundActivityStartMode(1);
        } catch (Throwable unused) {
        }
        try {
            activity.send(context, 0, null, null, null, null, makeBasic.toBundle());
        } catch (Throwable unused2) {
            try {
                context.startActivity(intent);
            } catch (Exception unused3) {
            }
        }
    }

    static void openSettings(Context context) {
        launch(context, new Intent(context, (Class<?>) SettingsActivity.class));
    }

    static void openTarget(Context context, SharedPreferences sharedPreferences) {
        String string;
        Intent launchIntentForPackage;
        String string2 = sharedPreferences.getString("tap_action", "settings");
        if ("refresh".equals(string2)) {
            refreshAll(context);
            return;
        }
        if ("app".equals(string2) && (string = sharedPreferences.getString("tap_pkg", "")) != null && string.length() > 0 && (launchIntentForPackage = context.getPackageManager().getLaunchIntentForPackage(string)) != null) {
            launch(context, launchIntentForPackage);
        } else {
            openSettings(context);
        }
    }

    public static void refreshAll(Context context) {
        AppWidgetManager appWidgetManager = AppWidgetManager.getInstance(context);
        for (int i : appWidgetManager.getAppWidgetIds(new ComponentName(context, (Class<?>) Widget.class))) {
            render(context, appWidgetManager, i);
        }
    }

    /*
     * Восстановлено вручную по байткоду (jadx потерял таблицу sparse-switch).
     * Соответствие взято из dexdump -d: sparse-switch по hashCode + packed-switch по индексу.
     *   "nunito"         -> 0 -> R.layout.widget_nunito          (0x7f040001)
     *   "nunito_light"   -> 1 -> R.layout.widget_nunito_light    (0x7f040002)
     *   "mono"           -> 2 -> R.layout.widget_mono            (0x7f040000)
     *   "serif"          -> 3 -> R.layout.widget_serif           (0x7f040006)
     *   "sans_medium"    -> 4 -> R.layout.widget_sans_medium     (0x7f040005)
     *   "sans_condensed" -> 5 -> R.layout.widget_sans_condensed  (0x7f040004)
     *   прочее / null         -> R.layout.widget_inter           (v4.1: Inter по умолчанию)
     *
     * v4.1: добавлены ключи "inter", "jost", "poppins", "literata", "atkinson";
     * старые ключи (sans/serif/mono/...) продолжают работать.
     */
    static int layoutFor(String str) {
        if (str == null) {
            return R.layout.widget_inter;
        }
        if ("inter".equals(str)) {
            return R.layout.widget_inter;
        }
        if ("jost".equals(str)) {
            return R.layout.widget_jost;
        }
        if ("poppins".equals(str)) {
            return R.layout.widget_poppins;
        }
        if ("literata".equals(str)) {
            return R.layout.widget_literata;
        }
        if ("atkinson".equals(str)) {
            return R.layout.widget_atkinson;
        }
        if ("nunito".equals(str)) {
            return R.layout.widget_nunito;
        }
        if ("nunito_light".equals(str)) {
            return R.layout.widget_nunito_light;
        }
        if ("mono".equals(str)) {
            return R.layout.widget_mono;
        }
        if ("serif".equals(str)) {
            return R.layout.widget_serif;
        }
        if ("sans_medium".equals(str)) {
            return R.layout.widget_sans_medium;
        }
        if ("sans_condensed".equals(str)) {
            return R.layout.widget_sans_condensed;
        }
        return R.layout.widget_inter;
    }

    static int dp(Context context, int i) {
        return (int) ((i * context.getResources().getDisplayMetrics().density) + 0.5f);
    }

    /**
     * Собирает RemoteViews виджета. preview=true — без PendingIntent
     * (для живого предпросмотра на экране настроек).
     */
    static RemoteViews buildRemoteViews(Context context, SharedPreferences sharedPreferences, boolean preview) {
        return buildRemoteViews(context, sharedPreferences, preview, -1);
    }

    static RemoteViews buildRemoteViews(Context context, SharedPreferences sharedPreferences, boolean preview, int widgetId) {
        return buildRemoteViews(context, sharedPreferences, preview, widgetId, 0);
    }

    /**
     * @param widthPxOverride ширина области виджета в px (для живого предпросмотра в настройках);
     *                        0 — взять из опций виджета или из размеров экрана.
     */
    static RemoteViews buildRemoteViews(Context context, SharedPreferences sharedPreferences, boolean preview,
                                        int widgetId, int widthPxOverride) {
        int i2;
        // v4.2: шрифт Minis Launcher (если он есть) — рисуем текст в Bitmap.
        Typeface launcher = LauncherFont.typeface(context);
        if (launcher != null) {
            return buildBitmapRemoteViews(context, sharedPreferences, preview, widgetId, launcher, widthPxOverride);
        }
        RemoteViews remoteViews = new RemoteViews(context.getPackageName(), layoutFor(sharedPreferences.getString("font", DEFAULT_FONT)));
        remoteViews.setTextViewText(R.id.line, buildText(context, sharedPreferences));
        remoteViews.setTextViewTextSize(R.id.line, 2, sharedPreferences.getInt("size", 15));
        // сдвиг: left = dp(max(0, shift + 3)) — как в установленной сборке fix2
        remoteViews.setViewPadding(R.id.root, dp(context, Math.max(0, sharedPreferences.getInt("shift", 0) + 3)), dp(context, 2), dp(context, 8), dp(context, 2));
        String string = sharedPreferences.getString("align", "left");
        if ("center".equals(string)) {
            i2 = 1;
        } else {
            i2 = "right".equals(string) ? 5 : 3;
        }
        remoteViews.setInt(R.id.line, "setGravity", i2);
        remoteViews.setTextColor(R.id.line, colorFor(context, sharedPreferences));
        if (!preview) {
            remoteViews.setOnClickPendingIntent(R.id.line, mainIntent(context));
            remoteViews.setOnClickPendingIntent(R.id.gear, gearIntent(context));
        }
        return remoteViews;
    }

    /**
     * Виджет со шрифтом Minis Launcher: RemoteViews не умеет Typeface, поэтому текст
     * рисуется в Bitmap тем же кеглем/цветом/выравниванием и кладётся в ImageView.
     */
    static RemoteViews buildBitmapRemoteViews(Context context, SharedPreferences sharedPreferences,
                                              boolean preview, int widgetId, Typeface tf, int widthPxOverride) {
        RemoteViews remoteViews = new RemoteViews(context.getPackageName(), R.layout.widget_bitmap);
        int padLeft = dp(context, Math.max(0, sharedPreferences.getInt("shift", 0) + 3));
        int padRight = dp(context, 8);
        int padTop = dp(context, 2);
        int padBottom = dp(context, 2);
        int gear = dp(context, 24);
        int chrome = padLeft + padRight + gear;
        int width;
        if (widthPxOverride > 0) {
            width = widthPxOverride - chrome;
            int min = dp(context, 60);
            if (width < min) {
                width = min;
            }
        } else {
            width = textWidthPx(context, widgetId, chrome);
        }
        Bitmap bmp = renderTextBitmap(context, buildText(context, sharedPreferences), tf,
                sharedPreferences.getInt("size", 15), colorFor(context, sharedPreferences),
                sharedPreferences.getString("align", "left"), width);
        remoteViews.setImageViewBitmap(R.id.line, bmp);
        remoteViews.setViewPadding(R.id.root, padLeft, padTop, padRight, padBottom);
        if (!preview) {
            remoteViews.setOnClickPendingIntent(R.id.line, mainIntent(context));
            remoteViews.setOnClickPendingIntent(R.id.gear, gearIntent(context));
        }
        return remoteViews;
    }

    /** Ширина области текста в px: из опций виджета (dp), иначе — экран. */
    static int textWidthPx(Context context, int widgetId, int chromePx) {
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        int widthDp = 0;
        if (widgetId >= 0) {
            try {
                Bundle b = AppWidgetManager.getInstance(context).getAppWidgetOptions(widgetId);
                if (b != null) {
                    widthDp = b.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0);
                }
            } catch (Throwable ignored) {
            }
        }
        int widthPx;
        if (widthDp > 0) {
            widthPx = (int) (widthDp * dm.density + 0.5f);
        } else {
            widthPx = dm.widthPixels;
        }
        widthPx -= chromePx;
        int min = dp(context, 60);
        return widthPx < min ? min : widthPx;
    }

    /** Рисует текст виджета в Bitmap: кегль sp, цвет, выравнивание, 2 строки, обрезка с конца. */
    static Bitmap renderTextBitmap(Context context, String text, Typeface tf, int sizeSp, int color,
                                   String align, int widthPx) {
        if (text == null) {
            text = "";
        }
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        float sizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, dm);
        TextPaint paint = new TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(tf);
        paint.setTextSize(sizePx);
        paint.setColor(color);
        try {
            // как в layout-ах виджетов: полужирное начертание вариативного шрифта
            paint.setFontVariationSettings("'wght' 600");
        } catch (Throwable ignored) {
            // не вариативный шрифт — обычное начертание
        }
        Layout.Alignment la = Layout.Alignment.ALIGN_NORMAL;
        if ("center".equals(align)) {
            la = Layout.Alignment.ALIGN_CENTER;
        } else if ("right".equals(align)) {
            la = Layout.Alignment.ALIGN_OPPOSITE;
        }
        if (widthPx < 1) {
            widthPx = 1;
        }
        StaticLayout layout = StaticLayout.Builder
                .obtain(text, 0, text.length(), paint, widthPx)
                .setAlignment(la)
                .setLineSpacing(dp(context, 1), 1f)
                .setIncludePad(false)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setEllipsizedWidth(widthPx)
                .build();
        int h = layout.getHeight();
        if (h < 1) {
            h = 1;
        }
        Bitmap bmp = Bitmap.createBitmap(widthPx, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        layout.draw(canvas);
        return bmp;
    }

    static void render(Context context, AppWidgetManager appWidgetManager, int i) {
        LauncherFont.sync(context);
        LauncherTheme.sync(context);
        SharedPreferences sharedPreferences = context.getSharedPreferences(PREF, 0);
        appWidgetManager.updateAppWidget(i, buildRemoteViews(context, sharedPreferences, false, i));
    }

    static int colorFor(Context context, SharedPreferences sharedPreferences) {
        String string = sharedPreferences.getString("theme", "auto");
        if ("dark".equals(string)) {
            return -1;
        }
        if ("light".equals(string)) {
            return Color.parseColor("#202124");
        }
        // v4.4: auto — день/ночь из Minis Launcher, без лончера — системная ночь.
        // Флаг кэширован (LauncherTheme.sync), binder-запроса здесь нет.
        if (LauncherTheme.isDark(context)) {
            return -1;
        }
        return Color.parseColor("#202124");
    }

    static PendingIntent gearIntent(Context context) {
        Intent intent = new Intent(context, (Class<?>) SettingsActivity.class);
        intent.setFlags(268435456);
        return PendingIntent.getActivity(context, 11, intent, 201326592);
    }

    static PendingIntent mainIntent(Context context) {
        String string;
        Intent launchIntentForPackage;
        SharedPreferences sharedPreferences = context.getSharedPreferences(PREF, 0);
        String string2 = sharedPreferences.getString("tap_action", "settings");
        if ("refresh".equals(string2)) {
            return PendingIntent.getBroadcast(context, 12, new Intent(context, (Class<?>) Widget.class).setAction(REFRESH), 201326592);
        }
        if ("app".equals(string2) && (string = sharedPreferences.getString("tap_pkg", "")) != null && string.length() > 0 && (launchIntentForPackage = context.getPackageManager().getLaunchIntentForPackage(string)) != null) {
            launchIntentForPackage.setFlags(268435456);
            return PendingIntent.getActivity(context, 13, launchIntentForPackage, 201326592);
        }
        return gearIntent(context);
    }

    public static String buildText(Context context, SharedPreferences sharedPreferences) {
        String field;
        StringBuilder sb = new StringBuilder();
        for (String str : FIELDS) {
            if (sharedPreferences.getBoolean("f_" + str, isDefault(str)) && (field = field(context, sharedPreferences, str)) != null && field.length() != 0) {
                if (sb.length() > 0) {
                    sb.append(" · ");
                }
                sb.append(field);
            }
        }
        return sb.toString();
    }

    static boolean isDefault(String str) {
        for (String str2 : DEFAULT_ON) {
            if (str2.equals(str)) {
                return true;
            }
        }
        return false;
    }

    static String gb(long j) {
        double d = j / 1.073741824E9d;
        if (d >= 100.0d) {
            return String.format(Locale.US, "%.0f", Double.valueOf(d));
        }
        return String.format(Locale.US, "%.1f", Double.valueOf(d));
    }

    /* JADX WARN: Can't fix incorrect switch cases order, some code will duplicate */
    static String field(Context context, SharedPreferences sharedPreferences, String str) {
        char c;
        int intExtra;
        StringBuilder sb;
        AlarmManager.AlarmClockInfo nextAlarmClock;
        try {
            switch (str.hashCode()) {
                case -838362136:
                    if (str.equals("uptime")) {
                        c = '\t';
                        break;
                    }
                    c = 65535;
                    break;
                case 97301:
                    if (str.equals("bat")) {
                        c = 6;
                        break;
                    }
                    c = 65535;
                    break;
                case 98728:
                    if (str.equals("cpu")) {
                        c = 4;
                        break;
                    }
                    c = 65535;
                    break;
                case 108957:
                    if (str.equals("net")) {
                        c = '\b';
                        break;
                    }
                    c = 65535;
                    break;
                case 3046160:
                    if (str.equals("card")) {
                        c = 3;
                        break;
                    }
                    c = 65535;
                    break;
                case 3083677:
                    if (str.equals("disk")) {
                        c = 2;
                        break;
                    }
                    c = 65535;
                    break;
                case 3151480:
                    if (str.equals("freq")) {
                        c = 5;
                        break;
                    }
                    c = 65535;
                    break;
                case 3556308:
                    if (str.equals("temp")) {
                        c = 7;
                        break;
                    }
                    c = 65535;
                    break;
                case 92895825:
                    if (str.equals("alarm")) {
                        c = '\n';
                        break;
                    }
                    c = 65535;
                    break;
                case 94755854:
                    if (str.equals("clock")) {
                        c = 11;
                        break;
                    }
                    c = 65535;
                    break;
                case 216889837:
                    if (str.equals("ram_free")) {
                        c = 1;
                        break;
                    }
                    c = 65535;
                    break;
                case 217337662:
                    if (str.equals("ram_used")) {
                        c = 0;
                        break;
                    }
                    c = 65535;
                    break;
                default:
                    c = 65535;
                    break;
            }
            switch (c) {
                case 0:
                    ActivityManager.MemoryInfo memoryInfo = new ActivityManager.MemoryInfo();
                    ((ActivityManager) context.getSystemService("activity")).getMemoryInfo(memoryInfo);
                    return context.getString(R.string.fmt_ram_used, gb(memoryInfo.totalMem - memoryInfo.availMem), gb(memoryInfo.totalMem));
                case 1:
                    ActivityManager.MemoryInfo memoryInfo2 = new ActivityManager.MemoryInfo();
                    ((ActivityManager) context.getSystemService("activity")).getMemoryInfo(memoryInfo2);
                    return context.getString(R.string.fmt_ram_free, gb(memoryInfo2.availMem));
                case 2:
                    return context.getString(R.string.fmt_disk, gb(new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath()).getAvailableBytes()));
                case 3:
                    File cardRoot = cardRoot(context);
                    if (cardRoot == null) {
                        return null;
                    }
                    return context.getString(R.string.fmt_card, gb(new StatFs(cardRoot.getAbsolutePath()).getAvailableBytes()));
                case 4:
                    int cpuLoad = cpuLoad(context);
                    if (cpuLoad < 0) {
                        return null;
                    }
                    return context.getString(R.string.fmt_cpu, Integer.valueOf(cpuLoad));
                case 5:
                    String curGhz = curGhz();
                    if (curGhz == null) {
                        return null;
                    }
                    return context.getString(R.string.fmt_freq, curGhz);
                case 6:
                    Intent registerReceiver = context.registerReceiver(null, new IntentFilter("android.intent.action.BATTERY_CHANGED"));
                    if (registerReceiver == null) {
                        return null;
                    }
                    int intExtra2 = registerReceiver.getIntExtra("level", -1);
                    int intExtra3 = registerReceiver.getIntExtra("scale", -1);
                    if (intExtra2 >= 0 && intExtra3 > 0) {
                        return context.getString(R.string.fmt_bat, Integer.valueOf(Math.round((intExtra2 * 100.0f) / intExtra3)));
                    }
                    return null;
                case 7:
                    Intent registerReceiver2 = context.registerReceiver(null, new IntentFilter("android.intent.action.BATTERY_CHANGED"));
                    if (registerReceiver2 == null || (intExtra = registerReceiver2.getIntExtra("temperature", Integer.MIN_VALUE)) == Integer.MIN_VALUE) {
                        return null;
                    }
                    return context.getString(R.string.fmt_temp, Integer.valueOf(Math.round(intExtra / 10.0f)));
                case '\b':
                    long totalRxBytes = TrafficStats.getTotalRxBytes();
                    long totalTxBytes = TrafficStats.getTotalTxBytes();
                    if (totalRxBytes >= 0 && totalTxBytes >= 0) {
                        return context.getString(R.string.fmt_net, gb(totalRxBytes), gb(totalTxBytes));
                    }
                    return null;
                case '\t':
                    long elapsedRealtime = SystemClock.elapsedRealtime();
                    long j = elapsedRealtime / 86400000;
                    long j2 = (elapsedRealtime / 3600000) % 24;
                    long j3 = (elapsedRealtime / 60000) % 60;
                    if (j > 0) {
                        sb = new StringBuilder();
                        sb.append(j);
                        sb.append("d ");
                        sb.append(j2);
                        sb.append("h");
                    } else {
                        if (j2 > 0) {
                            sb = new StringBuilder();
                            sb.append(j2);
                            sb.append("h ");
                            sb.append(j3);
                        } else {
                            sb = new StringBuilder();
                            sb.append(j3);
                        }
                        sb.append("m");
                    }
                    return context.getString(R.string.fmt_uptime, sb.toString());
                case '\n':
                    AlarmManager alarmManager = (AlarmManager) context.getSystemService("alarm");
                    if (alarmManager == null || (nextAlarmClock = alarmManager.getNextAlarmClock()) == null) {
                        return null;
                    }
                    return context.getString(R.string.fmt_alarm, new SimpleDateFormat("HH:mm", Locale.US).format(new Date(nextAlarmClock.getTriggerTime())));
                case 11:
                    return context.getString(R.string.fmt_clock, new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
                default:
                    return null;
            }
        } catch (Throwable unused) {
            return null;
        }
    }

    public static File cardRoot(Context context) {
        File[] externalFilesDirs = null;
        String absolutePath;
        int indexOf;
        try {
            externalFilesDirs = context.getExternalFilesDirs(null);
        } catch (Throwable unused) {
        }
        if (externalFilesDirs == null) {
            return null;
        }
        File externalStorageDirectory = Environment.getExternalStorageDirectory();
        for (File file : externalFilesDirs) {
            if (file != null && (indexOf = (absolutePath = file.getAbsolutePath()).indexOf("/Android/")) > 0) {
                File file2 = new File(absolutePath.substring(0, indexOf));
                if (!file2.getAbsolutePath().equals(externalStorageDirectory.getAbsolutePath()) && file2.exists()) {
                    return file2;
                }
            }
        }
        return null;
    }

    static int cpuLoad(Context context) {
        SharedPreferences sharedPreferences = context.getSharedPreferences(PREF, 0);
        long[] tis = tis(Runtime.getRuntime().availableProcessors());
        if (tis == null) {
            return -1;
        }
        long j = tis[0];
        long j2 = tis[1];
        long j3 = sharedPreferences.getLong("cpu_idle", -1L);
        long j4 = sharedPreferences.getLong("cpu_all", -1L);
        long j5 = sharedPreferences.getLong("cpu_ms", 0L);
        long currentTimeMillis = System.currentTimeMillis();
        if (j3 >= 0 && j2 > j4 && j >= j3 && currentTimeMillis - j5 >= 10000) {
            long j6 = j - j3;
            long j7 = j2 - j4;
            if (j7 > 0) {
                int round = (int) Math.round(((j7 - j6) * 100.0d) / j7);
                if (round < 0) {
                    round = 0;
                }
                if (round > 100) {
                    round = 100;
                }
                sharedPreferences.edit().putLong("cpu_idle", j).putLong("cpu_all", j2).putLong("cpu_ms", currentTimeMillis).putInt("cpu_last", round).apply();
                return round;
            }
        }
        if (j3 < 0) {
            sharedPreferences.edit().putLong("cpu_idle", j).putLong("cpu_all", j2).putLong("cpu_ms", currentTimeMillis).apply();
            scheduleSoon(context);
            return -1;
        }
        return sharedPreferences.getInt("cpu_last", -1);
    }

    static void scheduleSoon(Context context) {
        AlarmManager alarmManager = (AlarmManager) context.getSystemService("alarm");
        if (alarmManager == null) {
            return;
        }
        alarmManager.set(3, SystemClock.elapsedRealtime() + 5000, PendingIntent.getBroadcast(context, 21, new Intent(context, (Class<?>) Widget.class).setAction(REFRESH), 201326592));
    }

    /* JADX WARN: Removed duplicated region for block: B:39:0x00d1 A[EXC_TOP_SPLITTER, SYNTHETIC] */
    /* JADX WARN: Removed duplicated region for block: B:44:0x00d4 A[SYNTHETIC] */
    /*
        Code decompiled incorrectly, please refer to instructions dump.
    */
    static long[] tis(int i) {
        char c;
        char c2 = 0;
        int i2 = 0;
        boolean z = false;
        long j = 0;
        long j2 = 0;
        while (true) {
            BufferedReader bufferedReader = null;
            if (i2 >= i) {
                break;
            }
            File file = new File("/sys/devices/system/cpu/cpu" + i2 + "/cpufreq/stats/time_in_state");
            if (file.canRead()) {
                try {
                    BufferedReader bufferedReader2 = new BufferedReader(new FileReader(file));
                    long j3 = Long.MAX_VALUE;
                    long j4 = 0;
                    while (true) {
                        try {
                            String readLine = bufferedReader2.readLine();
                            if (readLine == null) {
                                break;
                            }
                            try {
                                String trim = readLine.trim();
                                if (!trim.isEmpty()) {
                                    String[] split = trim.split("\\s+");
                                    if (split.length >= 2) {
                                        long parseLong = Long.parseLong(split[c2]);
                                        long parseLong2 = Long.parseLong(split[1]);
                                        if (parseLong < j3) {
                                            j3 = parseLong;
                                        }
                                        j4 += parseLong2;
                                    }
                                }
                            } catch (Throwable unused) {
                                c = c2;
                                bufferedReader = bufferedReader2;
                                if (bufferedReader == null) {
                                    try {
                                        bufferedReader.close();
                                    } catch (Throwable unused2) {
                                    }
                                }
                                i2++;
                                c2 = c;
                            }
                        } catch (Throwable unused3) {
                            c = c2;
                        }
                    }
                    bufferedReader2.close();
                    bufferedReader = new BufferedReader(new FileReader(file));
                    long j5 = 0;
                    while (true) {
                        try {
                            String readLine2 = bufferedReader.readLine();
                            if (readLine2 == null) {
                                break;
                            }
                            String trim2 = readLine2.trim();
                            if (trim2.isEmpty()) {
                                c = c2;
                            } else {
                                String[] split2 = trim2.split("\\s+");
                                c = c2;
                                try {
                                    if (split2.length >= 2 && Long.parseLong(split2[c]) == j3) {
                                        j5 = Long.parseLong(split2[1]);
                                    }
                                } catch (Throwable unused4) {
                                    if (bufferedReader == null) {
                                    }
                                    i2++;
                                    c2 = c;
                                }
                            }
                            c2 = c;
                        } catch (Throwable unused5) {
                            c = c2;
                        }
                    }
                    c = c2;
                    j2 += j5;
                    j += j4;
                    try {
                        bufferedReader.close();
                    } catch (Throwable unused6) {
                    }
                    z = true;
                } catch (Throwable unused7) {
                    c = c2;
                }
            } else {
                c = c2;
            }
            i2++;
            c2 = c;
        }
        char c3 = c2;
        if (!z || j <= 0) {
            return null;
        }
        long[] jArr = new long[2];
        jArr[c3] = j2;
        jArr[1] = j;
        return jArr;
    }

    static String curGhz() {
        int availableProcessors = Runtime.getRuntime().availableProcessors();
        int i = 0;
        long j = 0;
        while (true) {
            BufferedReader bufferedReader = null;
            if (i >= availableProcessors) {
                break;
            }
            File file = new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            if (file.canRead()) {
                try {
                    BufferedReader bufferedReader2 = new BufferedReader(new FileReader(file));
                    try {
                        long parseLong = Long.parseLong(bufferedReader2.readLine().trim());
                        if (parseLong > j) {
                            j = parseLong;
                        }
                        try {
                            bufferedReader2.close();
                        } catch (Throwable unused) {
                        }
                    } catch (Throwable unused2) {
                        bufferedReader = bufferedReader2;
                        if (bufferedReader != null) {
                            bufferedReader.close();
                        }
                        i++;
                    }
                } catch (Throwable unused3) {
                }
            }
            i++;
        }
        if (j <= 0) {
            return null;
        }
        return String.format(Locale.US, "%.1f", Double.valueOf(j / 1000000.0d));
    }
}
