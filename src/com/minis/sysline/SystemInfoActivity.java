package com.minis.sysline;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlarmManager;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.TrafficStats;
import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.os.StatFs;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Enumeration;
import java.util.List;
import java.util.Locale;

/**
 * Экран расширенной информации о системе (v4.7).
 * Открывается по тапу на виджет (если выбрано в настройках) или кнопкой из настроек SysLine.
 * Не требует дополнительных разрешений: использует только стандартные API Android и /proc /sys.
 */
public class SystemInfoActivity extends Activity {

    private static final long TICK_MS = 2000L;

    private MinisTheme theme;
    private Typeface tf;
    private LinearLayout content;
    private TextView updatedLabel;
    private final Handler handler = new Handler(Looper.getMainLooper());

    private long prevRx = -1L;
    private long prevTx = -1L;
    private long prevNetMs = 0L;
    private double liveRxBps = -1.0;
    private double liveTxBps = -1.0;

    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refreshAll();
            handler.postDelayed(this, TICK_MS);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        LauncherFont.sync(this);
        LauncherTheme.sync(this);
        theme = MinisTheme.resolve(this);
        tf = Ui.typeface(this, getSharedPreferences(Widget.PREF, 0).getString("font", Widget.DEFAULT_FONT));
        theme.applyWindow(this);

        buildShell();
    }

    @Override
    protected void onResume() {
        super.onResume();
        LauncherFont.sync(this);
        LauncherTheme.sync(this);
        MinisTheme nowTheme = MinisTheme.resolve(this);
        if (nowTheme.dark != theme.dark) {
            theme = nowTheme;
            tf = Ui.typeface(this, getSharedPreferences(Widget.PREF, 0).getString("font", Widget.DEFAULT_FONT));
            theme.applyWindow(this);
            buildShell();
        }
        refreshAll();
        handler.removeCallbacks(ticker);
        handler.postDelayed(ticker, TICK_MS);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(ticker);
        super.onPause();
    }

    private void buildShell() {
        LinearLayout outer = new LinearLayout(this);
        outer.setOrientation(LinearLayout.VERTICAL);
        outer.setBackgroundColor(theme.bg);

        // Header
        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.setPadding(dp(16), dp(14), dp(16), dp(10));

        TextView backBtn = makePillButton("←", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        top.addView(backBtn);

        LinearLayout titleCol = new LinearLayout(this);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.setPadding(dp(12), 0, dp(8), 0);
        TextView title = new TextView(this);
        title.setText(R.string.sysinfo_title);
        title.setTextSize(20f);
        title.setTypeface(tf, Typeface.BOLD);
        title.setTextColor(theme.textPrimary);
        titleCol.addView(title);

        updatedLabel = new TextView(this);
        updatedLabel.setTextSize(12f);
        updatedLabel.setTypeface(tf);
        updatedLabel.setTextColor(theme.textSecondary);
        titleCol.addView(updatedLabel);

        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        top.addView(titleCol, tlp);

        TextView refreshBtn = makePillButton("↻", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Widget.refreshAll(SystemInfoActivity.this);
                refreshAll();
            }
        });
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.rightMargin = dp(8);
        top.addView(refreshBtn, rlp);

        TextView settingsBtn = makePillButton("⚙", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Intent i = new Intent(SystemInfoActivity.this, SettingsActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                startActivity(i);
            }
        });
        top.addView(settingsBtn);

        outer.addView(top);

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        content = new LinearLayout(this);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(4), dp(16), dp(24));
        scroll.addView(content);
        outer.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        setContentView(outer);
        MinisTheme.applyEdgePadding(top, 14, 10, true, false);
        MinisTheme.applyEdgePadding(content, 4, 24, false, true);
    }

    private TextView makePillButton(String label, View.OnClickListener click) {
        TextView btn = new TextView(this);
        btn.setText(label);
        btn.setTextSize(16f);
        btn.setTypeface(tf, Typeface.BOLD);
        btn.setTextColor(theme.textPrimary);
        btn.setGravity(Gravity.CENTER);
        btn.setMinWidth(dp(40));
        btn.setMinHeight(dp(40));
        btn.setPadding(dp(12), dp(6), dp(12), dp(6));
        btn.setBackground(theme.rounded(this, theme.pill, 20));
        btn.setOnClickListener(click);
        return btn;
    }

    private void refreshAll() {
        if (content == null) return;
        content.removeAllViews();

        String nowStr = new SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(new Date());
        updatedLabel.setText(getString(R.string.sysinfo_updated, nowStr));

        addMemoryCard();
        addCpuCard();
        addBatteryCard();
        addStorageCard();
        addNetworkCard();
        addDeviceCard();
    }

    // ------------------------------------------------------------------ cards

    private LinearLayout makeCard(String title, String badgeText, int badgeColor) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(theme.rounded(this, theme.card, 20));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        content.addView(card, lp);

        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(0, 0, 0, dp(8));

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(15f);
        tv.setTypeface(tf, Typeface.BOLD);
        tv.setTextColor(theme.textPrimary);
        hdr.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (badgeText != null && badgeText.length() > 0) {
            TextView b = new TextView(this);
            b.setText(badgeText);
            b.setTextSize(12f);
            b.setTypeface(tf, Typeface.BOLD);
            b.setTextColor(badgeColor);
            b.setBackground(theme.rounded(this, MinisTheme.withAlpha(badgeColor, theme.dark ? 45 : 30), 12));
            b.setPadding(dp(10), dp(4), dp(10), dp(4));
            hdr.addView(b);
        }
        card.addView(hdr);
        return card;
    }

    private void addBar(LinearLayout card, float ratio, int color) {
        BarView bar = new BarView(this, ratio, color, theme.cardAlt);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(8));
        lp.bottomMargin = dp(10);
        card.addView(bar, lp);
    }

    private void addKv(LinearLayout card, String label, String value) {
        if (value == null || value.length() == 0) return;
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(0, dp(4), 0, dp(4));

        TextView k = new TextView(this);
        k.setText(label);
        k.setTextSize(13f);
        k.setTypeface(tf);
        k.setTextColor(theme.textSecondary);
        row.addView(k, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(this);
        v.setText(value);
        v.setTextSize(13f);
        v.setTypeface(tf, Typeface.BOLD);
        v.setTextColor(theme.textPrimary);
        v.setGravity(Gravity.END);
        row.addView(v);

        card.addView(row);
    }

    private void addMemoryCard() {
        ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
        ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
        if (am != null) am.getMemoryInfo(mi);
        long total = Math.max(1L, mi.totalMem);
        long used = Math.max(0L, total - mi.availMem);
        int pct = (int) Math.round(used * 100.0 / total);

        LinearLayout card = makeCard(getString(R.string.grp_memory), pct + "%", theme.barColorForPct(pct));
        addBar(card, pct / 100f, theme.barColorForPct(pct));
        addKv(card, getString(R.string.sysinfo_ram_used), Widget.gb(used) + " / " + Widget.gb(total) + " GB");
        addKv(card, getString(R.string.sysinfo_ram_free), Widget.gb(mi.availMem) + " GB");
        addKv(card, getString(R.string.sysinfo_ram_thresh),
                Widget.gb(mi.threshold) + " GB" + (mi.lowMemory ? " (LOW)" : ""));

        long[] swap = readSwapKb();
        if (swap != null && swap[0] > 0) {
            long swapUsed = Math.max(0L, swap[0] - swap[1]);
            addKv(card, "Swap / ZRAM", Widget.gb(swapUsed * 1024L) + " / " + Widget.gb(swap[0] * 1024L) + " GB");
        }
    }

    private void addCpuCard() {
        int cores = Runtime.getRuntime().availableProcessors();
        int load = Widget.cpuLoad(this);
        String badge = load >= 0 ? (load + "%") : (cores + " cores");
        int badgeColor = load >= 0 ? theme.barColorForPct(load) : theme.accent;

        LinearLayout card = makeCard(getString(R.string.grp_cpu), badge, badgeColor);
        if (load >= 0) {
            addBar(card, load / 100f, badgeColor);
        }

        String soc = "";
        if (Build.VERSION.SDK_INT >= 31) {
            try {
                soc = Build.SOC_MODEL;
            } catch (Throwable ignored) {
            }
        }
        if (soc == null || soc.length() == 0 || "unknown".equalsIgnoreCase(soc)) {
            soc = Build.HARDWARE;
        }
        String abi = (Build.SUPPORTED_ABIS != null && Build.SUPPORTED_ABIS.length > 0)
                ? Build.SUPPORTED_ABIS[0] : "";
        addKv(card, getString(R.string.sysinfo_soc), soc + (abi.length() > 0 ? " (" + abi + ")" : ""));
        addKv(card, getString(R.string.sysinfo_cores), String.valueOf(cores));

        String maxCur = Widget.curGhz();
        if (maxCur != null) {
            addKv(card, getString(R.string.sysinfo_freq_peak), maxCur + " GHz");
        }

        String loadAvg = readFirstLine("/proc/loadavg");
        if (loadAvg != null) {
            String[] p = loadAvg.trim().split("\\s+");
            if (p.length >= 3) {
                addKv(card, "Load average", p[0] + " · " + p[1] + " · " + p[2]);
            }
        }

        // Per-core frequencies
        List<String> coreRows = new ArrayList<String>();
        for (int i = 0; i < cores; i++) {
            long cur = readLong("/sys/devices/system/cpu/cpu" + i + "/cpufreq/scaling_cur_freq");
            long max = readLong("/sys/devices/system/cpu/cpu" + i + "/cpufreq/cpuinfo_max_freq");
            if (cur > 0) {
                int mhz = (int) Math.round(cur / 1000.0);
                int maxMhz = max > 0 ? (int) Math.round(max / 1000.0) : mhz;
                coreRows.add("CPU " + i + ": " + mhz + (maxMhz > 0 ? " / " + maxMhz : "") + " MHz");
            }
        }
        if (!coreRows.isEmpty()) {
            View div = new View(this);
            div.setBackgroundColor(theme.divider);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
            dlp.topMargin = dp(8);
            dlp.bottomMargin = dp(6);
            card.addView(div, dlp);

            for (int i = 0; i < coreRows.size(); i += 2) {
                String left = coreRows.get(i);
                String right = (i + 1 < coreRows.size()) ? coreRows.get(i + 1) : "";
                LinearLayout row = new LinearLayout(this);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setPadding(0, dp(2), 0, dp(2));

                TextView a = new TextView(this);
                a.setText(left);
                a.setTextSize(12f);
                a.setTypeface(tf);
                a.setTextColor(theme.textSecondary);
                row.addView(a, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                TextView b = new TextView(this);
                b.setText(right);
                b.setTextSize(12f);
                b.setTypeface(tf);
                b.setTextColor(theme.textSecondary);
                b.setGravity(Gravity.END);
                row.addView(b, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

                card.addView(row);
            }
        }
    }

    private void addBatteryCard() {
        Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
        int level = bat != null ? bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) : -1;
        int scale = bat != null ? bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100) : 100;
        int pct = (level >= 0 && scale > 0) ? Math.round(level * 100f / scale) : -1;
        int status = bat != null ? bat.getIntExtra(BatteryManager.EXTRA_STATUS, -1) : -1;
        int plugged = bat != null ? bat.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) : 0;
        int temp10 = bat != null ? bat.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Integer.MIN_VALUE) : Integer.MIN_VALUE;
        int voltMv = bat != null ? bat.getIntExtra(BatteryManager.EXTRA_VOLTAGE, -1) : -1;
        int health = bat != null ? bat.getIntExtra(BatteryManager.EXTRA_HEALTH, -1) : -1;
        String tech = bat != null ? bat.getStringExtra(BatteryManager.EXTRA_TECHNOLOGY) : null;

        int col = pct >= 0 ? theme.batteryColorForPct(pct) : theme.accent;
        LinearLayout card = makeCard(getString(R.string.grp_battery), pct >= 0 ? (pct + "%") : "—", col);
        if (pct >= 0) addBar(card, pct / 100f, col);

        addKv(card, getString(R.string.sysinfo_bat_status), batteryStatusLabel(status, plugged));
        if (temp10 != Integer.MIN_VALUE) {
            addKv(card, getString(R.string.field_temp), String.format(Locale.US, "%.1f °C", temp10 / 10.0));
        }
        if (voltMv > 0) {
            addKv(card, getString(R.string.sysinfo_bat_volt), String.format(Locale.US, "%.2f V (%d mV)", voltMv / 1000.0, voltMv));
        }

        try {
            BatteryManager bm = (BatteryManager) getSystemService(BATTERY_SERVICE);
            if (bm != null) {
                int ua = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CURRENT_NOW);
                if (ua != Integer.MIN_VALUE && ua != 0) {
                    // Android reports microamperes (some OEMs report mA)
                    double ma = Math.abs(ua) > 10000 ? (ua / 1000.0) : ua;
                    String powerStr = "";
                    if (voltMv > 0) {
                        double watts = Math.abs(ma) * (voltMv / 1000.0) / 1000.0;
                        powerStr = String.format(Locale.US, " · %.1f W", watts);
                    }
                    addKv(card, getString(R.string.sysinfo_bat_current),
                            String.format(Locale.US, "%+.0f mA%s", ma, powerStr));
                }
                int uah = bm.getIntProperty(BatteryManager.BATTERY_PROPERTY_CHARGE_COUNTER);
                if (uah > 0) {
                    addKv(card, getString(R.string.sysinfo_bat_charge), Math.round(uah / 1000.0) + " mAh");
                }
            }
        } catch (Throwable ignored) {
        }

        addKv(card, getString(R.string.sysinfo_bat_health), batteryHealthLabel(health));
        if (tech != null && tech.length() > 0) {
            addKv(card, getString(R.string.sysinfo_bat_tech), tech);
        }
    }

    private void addStorageCard() {
        StatFs sf = new StatFs(Environment.getExternalStorageDirectory().getAbsolutePath());
        long total = Math.max(1L, sf.getTotalBytes());
        long avail = sf.getAvailableBytes();
        long used = Math.max(0L, total - avail);
        int pct = (int) Math.round(used * 100.0 / total);

        LinearLayout card = makeCard(getString(R.string.sysinfo_storage), pct + "%", theme.barColorForPct(pct));
        addBar(card, pct / 100f, theme.barColorForPct(pct));
        addKv(card, getString(R.string.sysinfo_internal_used), Widget.gb(used) + " / " + Widget.gb(total) + " GB");
        addKv(card, getString(R.string.sysinfo_internal_free), Widget.gb(avail) + " GB");

        File cardRoot = Widget.cardRoot(this);
        if (cardRoot != null) {
            try {
                StatFs csf = new StatFs(cardRoot.getAbsolutePath());
                long cTot = Math.max(1L, csf.getTotalBytes());
                long cAvail = csf.getAvailableBytes();
                long cUsed = Math.max(0L, cTot - cAvail);
                int cPct = (int) Math.round(cUsed * 100.0 / cTot);
                addBar(card, cPct / 100f, theme.barColorForPct(cPct));
                addKv(card, getString(R.string.sysinfo_sd_card),
                        Widget.gb(cUsed) + " / " + Widget.gb(cTot) + " GB (" + Widget.gb(cAvail) + " GB free)");
            } catch (Throwable ignored) {
            }
        }
    }

    private void addNetworkCard() {
        long rx = TrafficStats.getTotalRxBytes();
        long tx = TrafficStats.getTotalTxBytes();
        long now = SystemClock.elapsedRealtime();
        if (rx >= 0 && tx >= 0) {
            if (prevNetMs > 0 && now > prevNetMs && rx >= prevRx && tx >= prevTx) {
                double sec = (now - prevNetMs) / 1000.0;
                liveRxBps = (rx - prevRx) / sec;
                liveTxBps = (tx - prevTx) / sec;
            }
            prevRx = rx;
            prevTx = tx;
            prevNetMs = now;
        }

        String liveBadge = (liveRxBps >= 0) ? ("↓ " + fmtRate(liveRxBps)) : "";
        LinearLayout card = makeCard(getString(R.string.sysinfo_network), liveBadge, theme.accent);

        if (liveRxBps >= 0 && liveTxBps >= 0) {
            addKv(card, getString(R.string.sysinfo_net_speed), "↓ " + fmtRate(liveRxBps) + " · ↑ " + fmtRate(liveTxBps));
        }
        if (rx >= 0 && tx >= 0) {
            addKv(card, getString(R.string.sysinfo_net_total), "↓ " + Widget.gb(rx) + " GB · ↑ " + Widget.gb(tx) + " GB");
        }
        long mRx = TrafficStats.getMobileRxBytes();
        long mTx = TrafficStats.getMobileTxBytes();
        if (mRx >= 0 && mTx >= 0) {
            addKv(card, getString(R.string.sysinfo_net_mobile), "↓ " + Widget.gb(mRx) + " GB · ↑ " + Widget.gb(mTx) + " GB");
        }

        List<String> ips = localIps();
        for (String ip : ips) {
            int colon = ip.indexOf(':');
            if (colon > 0) {
                addKv(card, ip.substring(0, colon), ip.substring(colon + 1).trim());
            }
        }
    }

    private void addDeviceCard() {
        LinearLayout card = makeCard(getString(R.string.sysinfo_device), "Android " + Build.VERSION.RELEASE, theme.accent);
        addKv(card, getString(R.string.sysinfo_model), Build.MANUFACTURER + " " + Build.MODEL);
        addKv(card, "Android / API", Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")");
        if (Build.VERSION.SECURITY_PATCH != null && Build.VERSION.SECURITY_PATCH.length() > 0) {
            addKv(card, getString(R.string.sysinfo_patch), Build.VERSION.SECURITY_PATCH);
        }
        String kernel = System.getProperty("os.version");
        if (kernel != null && kernel.length() > 0) {
            addKv(card, getString(R.string.sysinfo_kernel), kernel);
        }

        long totalUp = SystemClock.elapsedRealtime();
        long awake = SystemClock.uptimeMillis();
        long sleep = Math.max(0L, totalUp - awake);
        addKv(card, getString(R.string.field_uptime), fmtDuration(totalUp));
        addKv(card, getString(R.string.sysinfo_sleep), fmtDuration(sleep));

        DisplayMetrics dm = getResources().getDisplayMetrics();
        float hz = 60f;
        try {
            Display disp = getWindowManager().getDefaultDisplay();
            if (disp != null) hz = disp.getRefreshRate();
        } catch (Throwable ignored) {
        }
        addKv(card, getString(R.string.sysinfo_screen),
                dm.widthPixels + "×" + dm.heightPixels + " · " + dm.densityDpi + " dpi · " + Math.round(hz) + " Hz");

        try {
            AlarmManager am = (AlarmManager) getSystemService(ALARM_SERVICE);
            AlarmManager.AlarmClockInfo next = am != null ? am.getNextAlarmClock() : null;
            if (next != null) {
                String t = new SimpleDateFormat("EEE HH:mm", Locale.getDefault()).format(new Date(next.getTriggerTime()));
                addKv(card, getString(R.string.field_alarm), t);
            }
        } catch (Throwable ignored) {
        }
    }

    // ---------------------------------------------------------------- helpers

    private String batteryStatusLabel(int status, int plugged) {
        String base;
        switch (status) {
            case BatteryManager.BATTERY_STATUS_CHARGING:
                base = getString(R.string.sysinfo_bat_charging);
                break;
            case BatteryManager.BATTERY_STATUS_FULL:
                base = getString(R.string.sysinfo_bat_full);
                break;
            case BatteryManager.BATTERY_STATUS_DISCHARGING:
                base = getString(R.string.sysinfo_bat_discharging);
                break;
            default:
                base = getString(R.string.sysinfo_bat_not_charging);
                break;
        }
        if (plugged == BatteryManager.BATTERY_PLUGGED_AC) return base + " (AC)";
        if (plugged == BatteryManager.BATTERY_PLUGGED_USB) return base + " (USB)";
        if (plugged == BatteryManager.BATTERY_PLUGGED_WIRELESS) return base + " (Wireless)";
        return base;
    }

    private String batteryHealthLabel(int h) {
        switch (h) {
            case BatteryManager.BATTERY_HEALTH_GOOD: return getString(R.string.sysinfo_health_good);
            case BatteryManager.BATTERY_HEALTH_OVERHEAT: return getString(R.string.sysinfo_health_overheat);
            case BatteryManager.BATTERY_HEALTH_COLD: return getString(R.string.sysinfo_health_cold);
            case BatteryManager.BATTERY_HEALTH_DEAD: return "Dead";
            case BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE: return "Over voltage";
            default: return "";
        }
    }

    private static String fmtRate(double bps) {
        if (bps >= 1024 * 1024) return String.format(Locale.US, "%.1f MB/s", bps / (1024.0 * 1024.0));
        if (bps >= 1024) return String.format(Locale.US, "%.0f KB/s", bps / 1024.0);
        return Math.round(bps) + " B/s";
    }

    private static String fmtDuration(long ms) {
        long d = ms / 86400000L;
        long h = (ms / 3600000L) % 24L;
        long m = (ms / 60000L) % 60L;
        if (d > 0) return d + "d " + h + "h " + m + "m";
        if (h > 0) return h + "h " + m + "m";
        return m + "m";
    }

    private static long[] readSwapKb() {
        BufferedReader br = null;
        try {
            br = new BufferedReader(new FileReader("/proc/meminfo"));
            long tot = 0, free = 0;
            String line;
            while ((line = br.readLine()) != null) {
                if (line.startsWith("SwapTotal:")) tot = parseFirstLong(line);
                else if (line.startsWith("SwapFree:")) free = parseFirstLong(line);
            }
            return new long[]{tot, free};
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (br != null) try { br.close(); } catch (Throwable ignored) {}
        }
    }

    private static long parseFirstLong(String s) {
        String[] parts = s.trim().split("\\s+");
        for (String p : parts) {
            try {
                return Long.parseLong(p);
            } catch (Throwable ignored) {
            }
        }
        return 0L;
    }

    private static String readFirstLine(String path) {
        BufferedReader br = null;
        try {
            File f = new File(path);
            if (!f.canRead()) return null;
            br = new BufferedReader(new FileReader(f));
            return br.readLine();
        } catch (Throwable ignored) {
            return null;
        } finally {
            if (br != null) try { br.close(); } catch (Throwable ignored) {}
        }
    }

    private static long readLong(String path) {
        String line = readFirstLine(path);
        if (line == null) return -1L;
        try {
            return Long.parseLong(line.trim());
        } catch (Throwable ignored) {
            return -1L;
        }
    }

    private static List<String> localIps() {
        List<String> out = new ArrayList<String>();
        try {
            Enumeration<NetworkInterface> nis = NetworkInterface.getNetworkInterfaces();
            while (nis != null && nis.hasMoreElements()) {
                NetworkInterface ni = nis.nextElement();
                if (!ni.isUp() || ni.isLoopback()) continue;
                Enumeration<InetAddress> addrs = ni.getInetAddresses();
                while (addrs.hasMoreElements()) {
                    InetAddress a = addrs.nextElement();
                    if (!a.isLoopbackAddress() && a instanceof Inet4Address) {
                        out.add(ni.getName() + ": " + a.getHostAddress());
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }

    private static final class BarView extends View {
        private final float ratio;
        private final Paint track = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF rect = new RectF();

        BarView(Activity ctx, float ratio, int fillColor, int trackColor) {
            super(ctx);
            this.ratio = Math.max(0f, Math.min(1f, ratio));
            track.setColor(trackColor);
            fill.setColor(fillColor);
        }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth();
            float h = getHeight();
            float r = h / 2f;
            rect.set(0, 0, w, h);
            c.drawRoundRect(rect, r, r, track);
            float fw = Math.max(h, w * ratio);
            if (ratio > 0f) {
                rect.set(0, 0, Math.min(w, fw), h);
                c.drawRoundRect(rect, r, r, fill);
            }
        }
    }
}
