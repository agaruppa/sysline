package com.minis.sysline;

import android.app.ActivityManager;
import android.app.AlarmManager;
import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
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

/**
 * SysLine home-screen widget provider (v4.7).
 * - Reliable full-area click handling (root + line + configurable right-edge zone)
 * - Supports tap actions: System Info (SystemInfoActivity), Settings, Refresh, or Chosen App
 * - Clean single-pass time_in_state reader + cpufreq utilization fallback
 */
public class Widget extends AppWidgetProvider {
    public static final String PREF = "sysline";
    public static final String REFRESH = "com.minis.sysline.REFRESH";
    public static final String DEFAULT_FONT = "inter";
    public static final String[] FIELDS = {
            "ram_used", "ram_free", "disk", "card",
            "cpu", "freq",
            "bat", "temp",
            "net", "uptime", "alarm", "clock"
    };
    public static final String[] DEFAULT_ON = {"ram_used", "cpu", "disk", "card"};

    private static final int PI_FLAGS = PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE;

    @Override
    public void onUpdate(Context context, AppWidgetManager appWidgetManager, int[] appWidgetIds) {
        for (int id : appWidgetIds) {
            render(context, appWidgetManager, id);
        }
    }

    @Override
    public void onAppWidgetOptionsChanged(Context context, AppWidgetManager appWidgetManager,
                                          int appWidgetId, Bundle newOptions) {
        render(context, appWidgetManager, appWidgetId);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        LauncherFont.sync(context);
        LauncherTheme.sync(context);
        if (intent != null && REFRESH.equals(intent.getAction())) {
            refreshAll(context);
        }
    }

    public static void refreshAll(Context context) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(context);
        int[] ids = mgr.getAppWidgetIds(new ComponentName(context, Widget.class));
        for (int id : ids) {
            render(context, mgr, id);
        }
    }

    static int layoutFor(String str) {
        if (str == null || "inter".equals(str)) return R.layout.widget_inter;
        if ("jost".equals(str)) return R.layout.widget_jost;
        if ("poppins".equals(str)) return R.layout.widget_poppins;
        if ("literata".equals(str)) return R.layout.widget_literata;
        if ("atkinson".equals(str)) return R.layout.widget_atkinson;
        if ("nunito".equals(str)) return R.layout.widget_nunito;
        if ("nunito_light".equals(str)) return R.layout.widget_nunito_light;
        if ("mono".equals(str)) return R.layout.widget_mono;
        if ("serif".equals(str)) return R.layout.widget_serif;
        if ("sans_medium".equals(str)) return R.layout.widget_sans_medium;
        if ("sans_condensed".equals(str)) return R.layout.widget_sans_condensed;
        if ("sans".equals(str)) return R.layout.widget_sans;
        return R.layout.widget_inter;
    }

    static int dp(Context context, int i) {
        return (int) ((i * context.getResources().getDisplayMetrics().density) + 0.5f);
    }

    static RemoteViews buildRemoteViews(Context context, SharedPreferences sp, boolean preview) {
        return buildRemoteViews(context, sp, preview, -1, 0);
    }

    static RemoteViews buildRemoteViews(Context context, SharedPreferences sp, boolean preview, int widgetId) {
        return buildRemoteViews(context, sp, preview, widgetId, 0);
    }

    static RemoteViews buildRemoteViews(Context context, SharedPreferences sp, boolean preview,
                                        int widgetId, int widthPxOverride) {
        Typeface launcher = LauncherFont.typeface(context);
        if (launcher != null) {
            return buildBitmapRemoteViews(context, sp, preview, widgetId, launcher, widthPxOverride);
        }
        RemoteViews rv = new RemoteViews(context.getPackageName(), layoutFor(sp.getString("font", DEFAULT_FONT)));
        String text = buildText(context, sp);
        if (text.length() == 0) text = context.getString(R.string.app_name);
        rv.setTextViewText(R.id.line, text);
        rv.setTextViewTextSize(R.id.line, TypedValue.COMPLEX_UNIT_SP, sp.getInt("size", 15));
        rv.setViewPadding(R.id.root, dp(context, Math.max(0, sp.getInt("shift", 0) + 3)), dp(context, 4), dp(context, 4), dp(context, 4));

        String align = sp.getString("align", "left");
        int hGrav = "center".equals(align) ? android.view.Gravity.CENTER_HORIZONTAL
                : ("right".equals(align) ? android.view.Gravity.END : android.view.Gravity.START);
        rv.setInt(R.id.line, "setGravity", hGrav | android.view.Gravity.CENTER_VERTICAL);
        rv.setTextColor(R.id.line, colorFor(context, sp));

        if (!preview) {
            bindClicks(context, sp, rv);
        }
        return rv;
    }

    static RemoteViews buildBitmapRemoteViews(Context context, SharedPreferences sp,
                                              boolean preview, int widgetId, Typeface tf, int widthPxOverride) {
        RemoteViews rv = new RemoteViews(context.getPackageName(), R.layout.widget_bitmap);
        int padLeft = dp(context, Math.max(0, sp.getInt("shift", 0) + 3));
        int padRight = dp(context, 4);
        int padTop = dp(context, 4);
        int padBottom = dp(context, 4);
        int gear = dp(context, 36);
        int chrome = padLeft + padRight + gear;
        int width;
        if (widthPxOverride > 0) {
            width = Math.max(dp(context, 60), widthPxOverride - chrome);
        } else {
            width = textWidthPx(context, widgetId, chrome);
        }
        String text = buildText(context, sp);
        if (text.length() == 0) text = context.getString(R.string.app_name);
        Bitmap bmp = renderTextBitmap(context, text, tf,
                sp.getInt("size", 15), colorFor(context, sp),
                sp.getString("align", "left"), width);
        rv.setImageViewBitmap(R.id.line, bmp);
        rv.setViewPadding(R.id.root, padLeft, padTop, padRight, padBottom);
        if (!preview) {
            bindClicks(context, sp, rv);
        }
        return rv;
    }

    private static void bindClicks(Context context, SharedPreferences sp, RemoteViews rv) {
        PendingIntent main = actionIntent(context, sp, sp.getString("tap_action", "info"), 10);
        String edgeMode = sp.getString("edge_action", "settings");
        PendingIntent edge = "none".equals(edgeMode) ? main : actionIntent(context, sp, edgeMode, 20);
        // Bind BOTH root and line so tapping anywhere on the widget cell always triggers cleanly!
        rv.setOnClickPendingIntent(R.id.root, main);
        rv.setOnClickPendingIntent(R.id.line, main);
        rv.setOnClickPendingIntent(R.id.gear, edge);
    }

    static PendingIntent actionIntent(Context context, SharedPreferences sp, String action, int reqBase) {
        if ("refresh".equals(action)) {
            Intent i = new Intent(context, Widget.class).setAction(REFRESH);
            return PendingIntent.getBroadcast(context, reqBase + 1, i, PI_FLAGS);
        }
        if ("settings".equals(action)) {
            Intent i = new Intent(context, SettingsActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            return PendingIntent.getActivity(context, reqBase + 2, i, PI_FLAGS);
        }
        if ("app".equals(action)) {
            String pkg = sp.getString("tap_pkg", "");
            String cls = sp.getString("tap_cls", "");
            Intent launch = null;
            if (pkg != null && pkg.length() > 0) {
                launch = context.getPackageManager().getLaunchIntentForPackage(pkg);
                if (launch == null && cls != null && cls.length() > 0) {
                    launch = new Intent(Intent.ACTION_MAIN);
                    launch.addCategory(Intent.CATEGORY_LAUNCHER);
                    launch.setComponent(new ComponentName(pkg, cls));
                }
            }
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED);
                return PendingIntent.getActivity(context, reqBase + 3, launch, PI_FLAGS);
            }
        }
        // Default / "info": open extended SystemInfoActivity
        Intent i = new Intent(context, SystemInfoActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, reqBase + 4, i, PI_FLAGS);
    }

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
        int widthPx = widthDp > 0 ? (int) (widthDp * dm.density + 0.5f) : dm.widthPixels;
        return Math.max(dp(context, 60), widthPx - chromePx);
    }

    static Bitmap renderTextBitmap(Context context, String text, Typeface tf, int sizeSp, int color,
                                   String align, int widthPx) {
        if (text == null) text = "";
        DisplayMetrics dm = context.getResources().getDisplayMetrics();
        float sizePx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sizeSp, dm);
        TextPaint paint = new TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        paint.setTypeface(tf);
        paint.setTextSize(sizePx);
        paint.setColor(color);
        try {
            paint.setFontVariationSettings("'wght' 600");
        } catch (Throwable ignored) {
        }
        Layout.Alignment la = Layout.Alignment.ALIGN_NORMAL;
        if ("center".equals(align)) la = Layout.Alignment.ALIGN_CENTER;
        else if ("right".equals(align)) la = Layout.Alignment.ALIGN_OPPOSITE;

        int w = Math.max(1, widthPx);
        StaticLayout layout = StaticLayout.Builder
                .obtain(text, 0, text.length(), paint, w)
                .setAlignment(la)
                .setLineSpacing(dp(context, 1), 1f)
                .setIncludePad(false)
                .setMaxLines(2)
                .setEllipsize(TextUtils.TruncateAt.END)
                .setEllipsizedWidth(w)
                .build();
        int h = Math.max(1, layout.getHeight());
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        layout.draw(canvas);
        return bmp;
    }

    static void render(Context context, AppWidgetManager mgr, int widgetId) {
        LauncherFont.sync(context);
        LauncherTheme.sync(context);
        SharedPreferences sp = context.getSharedPreferences(PREF, 0);
        mgr.updateAppWidget(widgetId, buildRemoteViews(context, sp, false, widgetId));
    }

    static int colorFor(Context context, SharedPreferences sp) {
        String th = sp.getString("theme", "auto");
        if ("dark".equals(th)) return Color.WHITE;
        if ("light".equals(th)) return Color.parseColor("#202124");
        return LauncherTheme.isDark(context) ? Color.WHITE : Color.parseColor("#202124");
    }

    public static String buildText(Context context, SharedPreferences sp) {
        StringBuilder sb = new StringBuilder();
        for (String key : FIELDS) {
            if (sp.getBoolean("f_" + key, isDefault(key))) {
                String val = field(context, sp, key);
                if (val != null && val.length() > 0) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(val);
                }
            }
        }
        return sb.toString();
    }

    static boolean isDefault(String key) {
        for (String d : DEFAULT_ON) {
            if (d.equals(key)) return true;
        }
        return false;
    }

    static String gb(long bytes) {
        double d = bytes / 1.073741824E9d;
        if (d >= 100.0d) return String.format(Locale.US, "%.0f", Double.valueOf(d));
        return String.format(Locale.US, "%.1f", Double.valueOf(d));
    }

    static String field(Context context, SharedPreferences sp, String key) {
        try {
            if ("ram_used".equals(key)) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
                return context.getString(R.string.fmt_ram_used, gb(mi.totalMem - mi.availMem), gb(mi.totalMem));
            }
            if ("ram_free".equals(key)) {
                ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
                ((ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
                return context.getString(R.string.fmt_ram_free, gb(mi.availMem));
            }
            if ("disk".equals(key)) {
                return context.getString(R.string.fmt_disk, gb(new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath()).getAvailableBytes()));
            }
            if ("card".equals(key)) {
                File root = cardRoot(context);
                if (root == null) return null;
                return context.getString(R.string.fmt_card, gb(new StatFs(root.getAbsolutePath()).getAvailableBytes()));
            }
            if ("cpu".equals(key)) {
                int load = cpuLoad(context);
                return load >= 0 ? context.getString(R.string.fmt_cpu, Integer.valueOf(load)) : null;
            }
            if ("freq".equals(key)) {
                String ghz = curGhz();
                return ghz != null ? context.getString(R.string.fmt_freq, ghz) : null;
            }
            if ("bat".equals(key)) {
                Intent bat = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (bat == null) return null;
                int lv = bat.getIntExtra("level", -1);
                int sc = bat.getIntExtra("scale", -1);
                return (lv >= 0 && sc > 0) ? context.getString(R.string.fmt_bat, Integer.valueOf(Math.round(lv * 100f / sc))) : null;
            }
            if ("temp".equals(key)) {
                Intent bat = context.registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
                if (bat == null) return null;
                int t = bat.getIntExtra("temperature", Integer.MIN_VALUE);
                return t != Integer.MIN_VALUE ? context.getString(R.string.fmt_temp, Integer.valueOf(Math.round(t / 10f))) : null;
            }
            if ("net".equals(key)) {
                long rx = TrafficStats.getTotalRxBytes();
                long tx = TrafficStats.getTotalTxBytes();
                return (rx >= 0 && tx >= 0) ? context.getString(R.string.fmt_net, gb(rx), gb(tx)) : null;
            }
            if ("uptime".equals(key)) {
                long ms = SystemClock.elapsedRealtime();
                long d = ms / 86400000L;
                long h = (ms / 3600000L) % 24L;
                long m = (ms / 60000L) % 60L;
                String s = d > 0 ? (d + "d " + h + "h") : (h > 0 ? (h + "h " + m + "m") : (m + "m"));
                return context.getString(R.string.fmt_uptime, s);
            }
            if ("alarm".equals(key)) {
                AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
                AlarmManager.AlarmClockInfo next = am != null ? am.getNextAlarmClock() : null;
                if (next == null) return null;
                return context.getString(R.string.fmt_alarm, new SimpleDateFormat("HH:mm", Locale.US).format(new Date(next.getTriggerTime())));
            }
            if ("clock".equals(key)) {
                return context.getString(R.string.fmt_clock, new SimpleDateFormat("HH:mm", Locale.US).format(new Date()));
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    public static File cardRoot(Context context) {
        File[] dirs = null;
        try {
            dirs = context.getExternalFilesDirs(null);
        } catch (Throwable ignored) {
        }
        if (dirs == null) return null;
        String primary = Environment.getExternalStorageDirectory().getAbsolutePath();
        for (File f : dirs) {
            if (f == null) continue;
            String abs = f.getAbsolutePath();
            int idx = abs.indexOf("/Android/");
            if (idx > 0) {
                File root = new File(abs.substring(0, idx));
                if (!root.getAbsolutePath().equals(primary) && root.exists()) {
                    return root;
                }
            }
        }
        return null;
    }

    static int cpuLoad(Context context) {
        SharedPreferences sp = context.getSharedPreferences(PREF, 0);
        int cores = Runtime.getRuntime().availableProcessors();
        long[] tis = tis(cores);
        if (tis != null) {
            long idle = tis[0];
            long all = tis[1];
            long prevIdle = sp.getLong("cpu_idle", -1L);
            long prevAll = sp.getLong("cpu_all", -1L);
            long prevMs = sp.getLong("cpu_ms", 0L);
            long now = System.currentTimeMillis();
            if (prevIdle >= 0 && all > prevAll && idle >= prevIdle && now - prevMs >= 3000L) {
                long dIdle = idle - prevIdle;
                long dAll = all - prevAll;
                if (dAll > 0) {
                    int pct = (int) Math.round(((dAll - dIdle) * 100.0) / dAll);
                    pct = Math.max(0, Math.min(100, pct));
                    sp.edit().putLong("cpu_idle", idle).putLong("cpu_all", all)
                            .putLong("cpu_ms", now).putInt("cpu_last", pct).apply();
                    return pct;
                }
            }
            if (prevIdle < 0) {
                sp.edit().putLong("cpu_idle", idle).putLong("cpu_all", all).putLong("cpu_ms", now).apply();
                scheduleSoon(context);
            } else {
                int cached = sp.getInt("cpu_last", -1);
                if (cached >= 0) return cached;
            }
        }
        // Fallback: average cpufreq utilization across readable cores
        return cpuFreqFallbackPct(cores);
    }

    static void scheduleSoon(Context context) {
        try {
            AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
            if (am == null) return;
            PendingIntent pi = PendingIntent.getBroadcast(context, 41,
                    new Intent(context, Widget.class).setAction(REFRESH), PI_FLAGS);
            am.set(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + 4000L, pi);
        } catch (Throwable ignored) {
        }
    }

    /** Clean single-pass reader of cpufreq/stats/time_in_state (no NPE, no double open). */
    static long[] tis(int cores) {
        long totalIdle = 0L;
        long totalAll = 0L;
        boolean any = false;
        for (int i = 0; i < cores; i++) {
            File f = new File("/sys/devices/system/cpu/cpu" + i + "/cpufreq/stats/time_in_state");
            if (!f.canRead()) continue;
            BufferedReader br = null;
            try {
                br = new BufferedReader(new FileReader(f));
                long minFreq = Long.MAX_VALUE;
                long minFreqTime = 0L;
                long coreTotal = 0L;
                String line;
                while ((line = br.readLine()) != null) {
                    String trim = line.trim();
                    if (trim.isEmpty()) continue;
                    String[] parts = trim.split("\\s+");
                    if (parts.length < 2) continue;
                    long freq = Long.parseLong(parts[0]);
                    long time = Long.parseLong(parts[1]);
                    if (freq < minFreq) {
                        minFreq = freq;
                        minFreqTime = time;
                    } else if (freq == minFreq) {
                        minFreqTime += time;
                    }
                    coreTotal += time;
                }
                if (coreTotal > 0) {
                    totalIdle += minFreqTime;
                    totalAll += coreTotal;
                    any = true;
                }
            } catch (Throwable ignored) {
            } finally {
                if (br != null) {
                    try { br.close(); } catch (Throwable ignored) {}
                }
            }
        }
        return (any && totalAll > 0) ? new long[]{totalIdle, totalAll} : null;
    }

    private static int cpuFreqFallbackPct(int cores) {
        double sumRatio = 0.0;
        int counted = 0;
        for (int i = 0; i < cores; i++) {
            long cur = readSysLong("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            long max = readSysLong("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
            if (cur > 0 && max > 0) {
                sumRatio += Math.min(1.0, (double) cur / (double) max);
                counted++;
            }
        }
        if (counted == 0) return -1;
        return (int) Math.round((sumRatio / counted) * 100.0);
    }

    static String curGhz() {
        int cores = Runtime.getRuntime().availableProcessors();
        long maxCur = 0L;
        for (int i = 0; i < cores; i++) {
            long f = readSysLong("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            if (f > maxCur) maxCur = f;
        }
        if (maxCur <= 0) return null;
        return String.format(Locale.US, "%.1f", Double.valueOf(maxCur / 1000000.0d));
    }

    private static long readSysLong(String path) {
        File f = new File(path);
        if (!f.canRead()) return -1L;
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader(f));
            String line = br.readLine();
            return line != null ? Long.parseLong(line.trim()) : -1L;
        } catch (Throwable ignored) {
            return -1L;
        } finally {
            if (br != null) {
                try { br.close(); } catch (Throwable ignored) {}
            }
        }
    }
}
