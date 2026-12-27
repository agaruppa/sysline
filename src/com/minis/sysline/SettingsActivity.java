package com.minis.sysline;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Dialog;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * Единый 2-уровневый хаб настроек SysLine (v4.7) в фирменном стиле Minis Launcher / News / Weather:
 * Хаб -> Подразделы (Что показывать / Оформление / Нажатие на виджет / О программе) + живой предпросмотр
 * + быстрый запуск расширенной информации о системе.
 */
public class SettingsActivity extends Activity {

    private static final int SEC_HUB = 0;
    private static final int SEC_FIELDS = 1;
    private static final int SEC_LOOK = 2;
    private static final int SEC_TAP = 3;
    private static final int SEC_ABOUT = 4;
    private static final int SEC_BRIGHTNESS = 5;

    private static final String[] AB_SPEEDS = {"slow", "normal", "fast"};

    private static final String[] FONTS = {"inter", "nunito", "jost", "poppins", "literata", "atkinson"};
    private static final int[] FONT_LABELS = {
            R.string.font_inter, R.string.font_nunito, R.string.font_jost,
            R.string.font_poppins, R.string.font_literata, R.string.font_atkinson};

    private static final String[] LEGACY_FONTS = {"sans", "sans_medium", "sans_condensed", "serif", "mono", "nunito_light"};
    private static final int[] LEGACY_LABELS = {
            R.string.font_sans, R.string.font_sans_medium, R.string.font_sans_condensed,
            R.string.font_serif, R.string.font_mono, R.string.font_nunito_light};

    private static final String[] ALIGNS = {"left", "center", "right"};
    private static final String[] THEMES = {"auto", "light", "dark"};
    private static final String[] TAP_KEYS = {"info", "settings", "refresh", "app"};
    private static final String[] EDGE_KEYS = {"settings", "info", "refresh", "none"};

    private static final int[] FIELD_GROUPS = {
            R.string.grp_memory, R.string.grp_memory, R.string.grp_memory, R.string.grp_memory,
            R.string.grp_cpu, R.string.grp_cpu,
            R.string.grp_battery, R.string.grp_battery,
            R.string.grp_time, R.string.grp_time, R.string.grp_time, R.string.grp_time};

    private static final int[] FIELD_LABELS = {
            R.string.field_ram_used, R.string.field_ram_free, R.string.field_disk, R.string.field_card,
            R.string.field_cpu, R.string.field_freq,
            R.string.field_bat, R.string.field_temp,
            R.string.field_net, R.string.field_uptime, R.string.field_alarm, R.string.field_clock};

    private static final int PREVIEW_RETRY_MAX = 5;

    private SharedPreferences sp;
    private PrefsOverlay overlay;
    private MinisTheme theme;
    private Typeface tf;

    private int currentSection = SEC_HUB;
    private LinearLayout root;
    private LinearLayout header;
    private FrameLayout previewBox;
    private LinearLayout body;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingPreview;
    private int previewRetry;

    private boolean pendingEnableAutoBrightness;
    private TextView abLiveLuxView;
    private TextView abLiveBrtView;
    private TextView abLiveOffsetView;
    private Runnable abLivePoller;
    private Runnable abApplyDebouncer;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (savedInstanceState != null) {
            currentSection = savedInstanceState.getInt("sec", SEC_HUB);
        } else if (getIntent() != null && "brightness".equals(getIntent().getStringExtra("open_section"))) {
            currentSection = SEC_BRIGHTNESS;
        }
        sp = getSharedPreferences(Widget.PREF, 0);
        overlay = new PrefsOverlay(sp);
        LauncherFont.sync(this);
        LauncherTheme.sync(this);
        rebuildScreen();
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt("sec", currentSection);
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (pendingEnableAutoBrightness && AutoBrightnessService.canWriteSettings(this)) {
            pendingEnableAutoBrightness = false;
            sp.edit().putBoolean(AutoBrightnessCurve.KEY_ENABLED, true).apply();
            AutoBrightnessService.start(this);
        }
        LauncherFont.sync(this);
        LauncherTheme.sync(this);
        rebuildScreen();
    }

    @Override
    protected void onPause() {
        stopAbLivePoller();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        cancelPendingPreview();
        stopAbLivePoller();
        if (abApplyDebouncer != null) {
            handler.removeCallbacks(abApplyDebouncer);
            abApplyDebouncer = null;
        }
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    @Override
    public void onBackPressed() {
        if (currentSection != SEC_HUB) {
            currentSection = SEC_HUB;
            rebuildScreen();
        } else {
            super.onBackPressed();
        }
    }

    // ------------------------------------------------------------- screen shell

    private void rebuildScreen() {
        theme = MinisTheme.resolve(this);
        tf = Ui.typeface(this, currentFont());
        theme.applyWindow(this);

        root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(theme.bg);

        // Top Header Bar
        header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(16), dp(14), dp(16), dp(10));

        if (currentSection == SEC_HUB) {
            ImageView logo = new ImageView(this);
            logo.setImageResource(R.mipmap.ic_launcher);
            LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(34), dp(34));
            ilp.rightMargin = dp(10);
            header.addView(logo, ilp);

            TextView title = new TextView(this);
            title.setText(R.string.app_name);
            title.setTextSize(21f);
            title.setTypeface(tf, Typeface.BOLD);
            title.setTextColor(theme.textPrimary);
            header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView sysBtn = makePill(getString(R.string.sysinfo_short), theme.accentSoft, theme.accent, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openSystemInfo();
                }
            });
            header.addView(sysBtn);
        } else {
            TextView back = makePill("←", theme.pill, theme.textPrimary, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    currentSection = SEC_HUB;
                    rebuildScreen();
                }
            });
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.rightMargin = dp(12);
            header.addView(back, blp);

            TextView title = new TextView(this);
            title.setText(sectionTitle(currentSection));
            title.setTextSize(20f);
            title.setTypeface(tf, Typeface.BOLD);
            title.setTextColor(theme.textPrimary);
            header.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        root.addView(header);

        // Pinned Live Widget Preview on Hub, Fields, and Appearance
        if (currentSection == SEC_HUB || currentSection == SEC_FIELDS || currentSection == SEC_LOOK) {
            LinearLayout previewWrap = new LinearLayout(this);
            previewWrap.setOrientation(LinearLayout.VERTICAL);
            previewWrap.setPadding(dp(16), dp(2), dp(16), dp(8));

            boolean widgetDark = isWidgetDark();
            int pvBg = widgetDark ? 0xFF141822 : 0xFFE9EDF5;
            previewBox = new FrameLayout(this);
            previewBox.setBackground(theme.roundedStroke(this, pvBg, theme.divider, 18));
            previewBox.setPadding(dp(10), dp(10), dp(10), dp(10));
            previewBox.setMinimumHeight(dp(54));
            previewWrap.addView(previewBox, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            root.addView(previewWrap);
        } else {
            previewBox = null;
        }

        ScrollView scroll = new ScrollView(this);
        scroll.setVerticalScrollBarEnabled(false);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(4), dp(16), dp(24));
        scroll.addView(body);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        stopAbLivePoller();
        abLiveLuxView = null;
        abLiveBrtView = null;
        abLiveOffsetView = null;

        switch (currentSection) {
            case SEC_HUB:
                buildHub();
                break;
            case SEC_FIELDS:
                buildFieldsSection();
                break;
            case SEC_LOOK:
                buildLookSection();
                break;
            case SEC_TAP:
                buildTapSection();
                break;
            case SEC_BRIGHTNESS:
                buildBrightnessSection();
                startAbLivePoller();
                break;
            case SEC_ABOUT:
                buildAboutSection();
                break;
        }

        setContentView(root);
        MinisTheme.applyEdgePadding(header, 14, 10, true, false);
        MinisTheme.applyEdgePadding(body, 4, 24, false, true);
        renderPreview();
    }

    private int sectionTitle(int sec) {
        switch (sec) {
            case SEC_FIELDS: return R.string.section_fields;
            case SEC_LOOK: return R.string.section_look;
            case SEC_TAP: return R.string.section_tap;
            case SEC_BRIGHTNESS: return R.string.ab_title;
            case SEC_ABOUT: return R.string.sec_about;
            default: return R.string.settings_title;
        }
    }

    // -------------------------------------------------------------------- HUB

    private void buildHub() {
        // Quick System Info hero card
        LinearLayout sysCard = addCard(null);
        addHubRow(sysCard, getString(R.string.sysinfo_title), quickSystemSummary(), true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openSystemInfo();
            }
        });

        // Main 2-level settings categories
        LinearLayout hub = addCard(getString(R.string.settings_title));
        addHubRow(hub, getString(R.string.section_fields), activeFieldsSummary(), true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentSection = SEC_FIELDS;
                rebuildScreen();
            }
        });
        addDivider(hub);
        addHubRow(hub, getString(R.string.section_look), lookSummary(), true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentSection = SEC_LOOK;
                rebuildScreen();
            }
        });
        addDivider(hub);
        addHubRow(hub, getString(R.string.section_tap), tapSummary(), true, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentSection = SEC_TAP;
                rebuildScreen();
            }
        });
        addDivider(hub);
        boolean abOn = sp.getBoolean(AutoBrightnessCurve.KEY_ENABLED, false);
        addHubRow(hub, getString(R.string.ab_title), brightnessSummary(), abOn, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentSection = SEC_BRIGHTNESS;
                rebuildScreen();
            }
        });
        addDivider(hub);
        addHubRow(hub, getString(R.string.sec_about), "v" + versionName() + " · GPL-3.0 · agaruppa", false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                currentSection = SEC_ABOUT;
                rebuildScreen();
            }
        });
    }

    // -------------------------------------------------------------- FIELDS

    private void buildFieldsSection() {
        int lastGroup = 0;
        LinearLayout card = null;
        for (int i = 0; i < Widget.FIELDS.length; i++) {
            int gRes = FIELD_GROUPS[i];
            if (gRes != lastGroup) {
                lastGroup = gRes;
                card = addCard(getString(gRes));
            } else if (card != null) {
                addDivider(card);
            }
            final String fieldKey = Widget.FIELDS[i];
            final String prefKey = "f_" + fieldKey;
            boolean on = sp.getBoolean(prefKey, Widget.isDefault(fieldKey));

            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(8), dp(4), dp(8));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(this);
            t.setText(FIELD_LABELS[i]);
            t.setTextSize(15f);
            t.setTypeface(tf);
            t.setTextColor(theme.textPrimary);
            col.addView(t);

            final TextView sub = new TextView(this);
            sub.setText(fieldPreviewText(fieldKey, on));
            sub.setTextSize(12f);
            sub.setTypeface(tf);
            sub.setTextColor(theme.textSecondary);
            col.addView(sub);

            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            final M3Switch sw = new M3Switch(this);
            sw.applyTheme(theme);
            sw.setChecked(on, false);
            sw.setListener(new M3Switch.Listener() {
                @Override
                public void onCheckedChanged(boolean checked) {
                    sp.edit().putBoolean(prefKey, checked).apply();
                    sub.setText(fieldPreviewText(fieldKey, checked));
                    renderPreview();
                    Widget.refreshAll(SettingsActivity.this);
                }
            });
            row.addView(sw);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    boolean next = !sw.isChecked();
                    sw.setChecked(next, true);
                    sp.edit().putBoolean(prefKey, next).apply();
                    sub.setText(fieldPreviewText(fieldKey, next));
                    renderPreview();
                    Widget.refreshAll(SettingsActivity.this);
                }
            });
            card.addView(row);
        }

        addNote(getString(R.string.hint_net));
    }

    private String fieldPreviewText(String key, boolean on) {
        if (!on) return getString(R.string.value_off);
        String val = Widget.field(this, sp, key);
        return (val == null || val.length() == 0) ? "—" : val;
    }

    // -------------------------------------------------------------- APPEARANCE

    private void buildLookSection() {
        LinearLayout typoCard = addCard(getString(R.string.sec_widget));

        // Font row -> MinisBottomSheet
        String fontSub = fontLabel(currentFont());
        if (LauncherFont.typeface(this) != null) {
            fontSub = fontSub + " (" + getString(R.string.font_launcher_hint) + ")";
        }
        addHubRow(typoCard, getString(R.string.font), fontSub, false, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showFontSheet();
            }
        });
        addDivider(typoCard);

        // Size slider
        addSlider(typoCard, getString(R.string.size), getString(R.string.slider_size_hint),
                12, 20, false, "size", 15, false);
        addDivider(typoCard);

        // Shift slider
        addSlider(typoCard, getString(R.string.shift), getString(R.string.slider_shift_hint),
                -24, 24, true, "shift", 0, true);
        addDivider(typoCard);

        // Alignment
        TextView alignTitle = new TextView(this);
        alignTitle.setText(R.string.align);
        alignTitle.setTextSize(14f);
        alignTitle.setTypeface(tf, Typeface.BOLD);
        alignTitle.setTextColor(theme.textPrimary);
        alignTitle.setPadding(dp(4), dp(10), dp(4), dp(8));
        typoCard.addView(alignTitle);

        SegmentedControl alignSeg = new SegmentedControl(this);
        alignSeg.applyTheme(theme);
        alignSeg.setIcons(new int[]{R.drawable.ic_align_left, R.drawable.ic_align_center, R.drawable.ic_align_right});
        alignSeg.setSelected(Ui.indexOf(ALIGNS, sp.getString("align", "left")), false);
        alignSeg.setListener(new SegmentedControl.Listener() {
            @Override
            public void onSelected(int index) {
                sp.edit().putString("align", ALIGNS[index]).apply();
                renderPreview();
                Widget.refreshAll(SettingsActivity.this);
            }
        });
        typoCard.addView(alignSeg, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Theme card
        LinearLayout themeCard = addCard(getString(R.string.theme));
        SegmentedControl themeSeg = new SegmentedControl(this);
        themeSeg.applyTheme(theme);
        themeSeg.setLabels(new String[]{
                getString(R.string.seg_system),
                getString(R.string.seg_light),
                getString(R.string.seg_dark)});
        themeSeg.setSelected(Ui.indexOf(THEMES, sp.getString("theme", "auto")), false);
        themeSeg.setListener(new SegmentedControl.Listener() {
            @Override
            public void onSelected(int index) {
                sp.edit().putString("theme", THEMES[index]).apply();
                Widget.refreshAll(SettingsActivity.this);
                rebuildScreen();
            }
        });
        themeCard.addView(themeSeg, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView note = new TextView(this);
        note.setText(R.string.theme_note);
        note.setTextSize(12f);
        note.setTypeface(tf);
        note.setTextColor(theme.textSecondary);
        note.setPadding(dp(4), dp(10), dp(4), dp(2));
        themeCard.addView(note);
    }

    private void addSlider(LinearLayout card, String title, String hint, int min, int max,
                           boolean centerTick, final String prefKey, int defVal, final boolean signed) {
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(dp(4), dp(8), dp(4), dp(2));

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(14f);
        tv.setTypeface(tf, Typeface.BOLD);
        tv.setTextColor(theme.textPrimary);
        hdr.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        int cur = sp.getInt(prefKey, defVal);
        final TextView val = new TextView(this);
        val.setText(formatSliderValue(cur, signed));
        val.setTextSize(13f);
        val.setTypeface(tf, Typeface.BOLD);
        val.setTextColor(theme.accent);
        hdr.addView(val);
        card.addView(hdr);

        TextView hv = new TextView(this);
        hv.setText(hint);
        hv.setTextSize(11.5f);
        hv.setTypeface(tf);
        hv.setTextColor(theme.textSecondary);
        hv.setPadding(dp(4), 0, dp(4), dp(2));
        card.addView(hv);

        M3Slider slider = new M3Slider(this);
        slider.applyTheme(theme);
        slider.setRange(min, max, 1);
        slider.setCenterTick(centerTick);
        slider.setValue(cur);
        slider.setListener(new M3Slider.Listener() {
            @Override
            public void onValueChanged(int value) {
                val.setText(formatSliderValue(value, signed));
                postPreview(prefKey, value);
            }

            @Override
            public void onValueSettled(int value) {
                val.setText(formatSliderValue(value, signed));
                cancelPendingPreview();
                overlay.remove(prefKey);
                sp.edit().putInt(prefKey, value).apply();
                renderPreview();
                Widget.refreshAll(SettingsActivity.this);
            }
        });
        card.addView(slider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private String formatSliderValue(int v, boolean signed) {
        if (signed) {
            return getString(R.string.fmt_shift_value, v > 0 ? "+" + v : String.valueOf(v));
        }
        return getString(R.string.fmt_size_value, Integer.valueOf(v));
    }

    // -------------------------------------------------------------- TAP ACTIONS

    private void buildTapSection() {
        String curTap = sp.getString("tap_action", "info");
        LinearLayout mainCard = addCard(getString(R.string.tap_single));

        for (int i = 0; i < TAP_KEYS.length; i++) {
            if (i > 0) addDivider(mainCard);
            final String key = TAP_KEYS[i];
            boolean sel = key.equals(curTap);
            addRadioRow(mainCard, tapActionTitle(key), tapActionDesc(key), sel, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sp.edit().putString("tap_action", key).apply();
                    Widget.refreshAll(SettingsActivity.this);
                    if ("app".equals(key) && sp.getString("tap_pkg", "").length() == 0) {
                        showAppPickerSheet();
                    } else {
                        rebuildScreen();
                    }
                }
            });
        }

        if ("app".equals(curTap)) {
            addDivider(mainCard);
            addHubRow(mainCard, getString(R.string.app_row_title), currentAppLabel(), false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    showAppPickerSheet();
                }
            });
        }

        // Right edge zone action
        String curEdge = sp.getString("edge_action", "settings");
        LinearLayout edgeCard = addCard(getString(R.string.tap_edge_title));
        for (int i = 0; i < EDGE_KEYS.length; i++) {
            if (i > 0) addDivider(edgeCard);
            final String key = EDGE_KEYS[i];
            boolean sel = key.equals(curEdge);
            addRadioRow(edgeCard, edgeActionTitle(key), null, sel, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sp.edit().putString("edge_action", key).apply();
                    Widget.refreshAll(SettingsActivity.this);
                    rebuildScreen();
                }
            });
        }

        addNote(getString(R.string.tap_widget_note));
    }

    private String tapActionTitle(String key) {
        if ("info".equals(key)) return getString(R.string.tap_info);
        if ("settings".equals(key)) return getString(R.string.tap_settings);
        if ("refresh".equals(key)) return getString(R.string.tap_refresh);
        if ("app".equals(key)) return getString(R.string.tap_app);
        return getString(R.string.tap_info);
    }

    private String tapActionDesc(String key) {
        if ("info".equals(key)) return getString(R.string.tap_info_desc);
        if ("settings".equals(key)) return getString(R.string.tap_settings_desc);
        if ("refresh".equals(key)) return getString(R.string.tap_refresh_desc);
        if ("app".equals(key)) return currentAppLabel();
        return null;
    }

    private String edgeActionTitle(String key) {
        if ("settings".equals(key)) return getString(R.string.tap_settings);
        if ("info".equals(key)) return getString(R.string.tap_info);
        if ("refresh".equals(key)) return getString(R.string.tap_refresh);
        return getString(R.string.tap_edge_same);
    }

    // -------------------------------------------------------------- AUTO-BRIGHTNESS

    private void buildBrightnessSection() {
        boolean hasSensor = AutoBrightnessService.hasLightSensor(this);
        boolean canWrite = AutoBrightnessService.canWriteSettings(this);
        boolean enabled = sp.getBoolean(AutoBrightnessCurve.KEY_ENABLED, false) && canWrite && hasSensor;

        if (!hasSensor) {
            addNote(getString(R.string.ab_no_sensor));
            return;
        }

        if (!canWrite) {
            LinearLayout permCard = addCard(null);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(4), dp(6), dp(4), dp(6));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            TextView t = new TextView(this);
            t.setText(R.string.ab_perm_title);
            t.setTextSize(15f);
            t.setTypeface(tf, Typeface.BOLD);
            t.setTextColor(theme.textPrimary);
            col.addView(t);

            TextView s = new TextView(this);
            s.setText(R.string.ab_perm_sub);
            s.setTextSize(12.5f);
            s.setTypeface(tf);
            s.setTextColor(theme.textSecondary);
            s.setPadding(0, dp(2), 0, 0);
            col.addView(s);

            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView btn = makePill(getString(R.string.ab_perm_grant), theme.accentSoft, theme.accent, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    openWriteSettingsPermission();
                }
            });
            row.addView(btn);
            permCard.addView(row);
        }

        // Master enable switch card
        LinearLayout mainCard = addCard(null);
        addSwitchRow(mainCard, getString(R.string.ab_enable_title), getString(R.string.ab_enable_sub), enabled,
                new M3Switch.Listener() {
                    @Override
                    public void onCheckedChanged(boolean checked) {
                        if (checked && !AutoBrightnessService.canWriteSettings(SettingsActivity.this)) {
                            pendingEnableAutoBrightness = true;
                            openWriteSettingsPermission();
                            return;
                        }
                        sp.edit().putBoolean(AutoBrightnessCurve.KEY_ENABLED, checked).apply();
                        if (checked) {
                            AutoBrightnessService.start(SettingsActivity.this);
                        } else {
                            AutoBrightnessService.stop(SettingsActivity.this);
                        }
                        rebuildScreen();
                    }
                });

        // Live telemetry card
        LinearLayout liveCard = addCard(getString(R.string.ab_live_card));
        abLiveLuxView = addLiveStatRow(liveCard, getString(R.string.ab_live_lux), "—");
        addDivider(liveCard);
        abLiveBrtView = addLiveStatRow(liveCard, getString(R.string.ab_live_brt), "—");
        addDivider(liveCard);
        abLiveOffsetView = addLiveStatRow(liveCard, getString(R.string.ab_live_offset), "0");
        updateAbLiveViews();

        // Curve sliders card
        LinearLayout curveCard = addCard(getString(R.string.ab_curve_card));
        addBrightnessSlider(curveCard,
                getString(R.string.ab_min_title),
                getString(R.string.ab_min_hint),
                AutoBrightnessCurve.MIN_FLOOR_PCT, AutoBrightnessCurve.MAX_FLOOR_PCT,
                false, AutoBrightnessCurve.KEY_MIN_PCT, AutoBrightnessCurve.DEFAULT_MIN_PCT, false);
        addDivider(curveCard);
        addBrightnessSlider(curveCard,
                getString(R.string.ab_max_title),
                getString(R.string.ab_max_hint),
                AutoBrightnessCurve.MIN_CEIL_PCT, AutoBrightnessCurve.MAX_CEIL_PCT,
                false, AutoBrightnessCurve.KEY_MAX_PCT, AutoBrightnessCurve.DEFAULT_MAX_PCT, false);
        addDivider(curveCard);
        addBrightnessSlider(curveCard,
                getString(R.string.ab_bias_title),
                getString(R.string.ab_bias_hint),
                AutoBrightnessCurve.MIN_BIAS, AutoBrightnessCurve.MAX_BIAS,
                true, AutoBrightnessCurve.KEY_BIAS, AutoBrightnessCurve.DEFAULT_BIAS, true);

        // Behaviour card
        LinearLayout behCard = addCard(getString(R.string.ab_behavior_card));

        TextView spTitle = new TextView(this);
        spTitle.setText(R.string.ab_speed_title);
        spTitle.setTextSize(14f);
        spTitle.setTypeface(tf, Typeface.BOLD);
        spTitle.setTextColor(theme.textPrimary);
        spTitle.setPadding(dp(4), dp(4), dp(4), dp(8));
        behCard.addView(spTitle);

        SegmentedControl speedSeg = new SegmentedControl(this);
        speedSeg.applyTheme(theme);
        speedSeg.setLabels(new String[]{
                getString(R.string.ab_speed_slow),
                getString(R.string.ab_speed_normal),
                getString(R.string.ab_speed_fast)});
        String curSpeed = sp.getString(AutoBrightnessCurve.KEY_SPEED, AutoBrightnessCurve.DEFAULT_SPEED);
        speedSeg.setSelected(Ui.indexOf(AB_SPEEDS, curSpeed), false);
        speedSeg.setListener(new SegmentedControl.Listener() {
            @Override
            public void onSelected(int index) {
                sp.edit().putString(AutoBrightnessCurve.KEY_SPEED, AB_SPEEDS[index]).apply();
            }
        });
        LinearLayout.LayoutParams sglp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sglp.bottomMargin = dp(8);
        behCard.addView(speedSeg, sglp);

        addDivider(behCard);

        boolean respectManual = sp.getBoolean(AutoBrightnessCurve.KEY_RESPECT_MANUAL, AutoBrightnessCurve.DEFAULT_RESPECT_MANUAL);
        addSwitchRow(behCard, getString(R.string.ab_respect_manual_title), getString(R.string.ab_respect_manual_sub),
                respectManual, new M3Switch.Listener() {
                    @Override
                    public void onCheckedChanged(boolean checked) {
                        sp.edit().putBoolean(AutoBrightnessCurve.KEY_RESPECT_MANUAL, checked).apply();
                    }
                });

        addNote(getString(R.string.ab_note));
    }

    private void addSwitchRow(LinearLayout card, String title, String subtitle, boolean checked,
                              final M3Switch.Listener listener) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(8), dp(4), dp(8));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15f);
        t.setTypeface(tf, Typeface.BOLD);
        t.setTextColor(theme.textPrimary);
        col.addView(t);

        if (subtitle != null && subtitle.length() > 0) {
            TextView s = new TextView(this);
            s.setText(subtitle);
            s.setTextSize(12f);
            s.setTypeface(tf);
            s.setTextColor(theme.textSecondary);
            s.setPadding(0, dp(2), dp(8), 0);
            col.addView(s);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final M3Switch sw = new M3Switch(this);
        sw.applyTheme(theme);
        sw.setChecked(checked, false);
        sw.setListener(listener);
        row.addView(sw);

        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                boolean next = !sw.isChecked();
                sw.setChecked(next, true);
                listener.onCheckedChanged(next);
            }
        });
        card.addView(row);
    }

    private TextView addLiveStatRow(LinearLayout card, String label, String initialVal) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(8), dp(4), dp(8));

        TextView t = new TextView(this);
        t.setText(label);
        t.setTextSize(14f);
        t.setTypeface(tf);
        t.setTextColor(theme.textSecondary);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView v = new TextView(this);
        v.setText(initialVal);
        v.setTextSize(14f);
        v.setTypeface(tf, Typeface.BOLD);
        v.setTextColor(theme.textPrimary);
        row.addView(v);

        card.addView(row);
        return v;
    }

    private void addBrightnessSlider(LinearLayout card, String title, String hint, int min, int max,
                                     boolean centerTick, final String prefKey, int defVal, final boolean signed) {
        LinearLayout hdr = new LinearLayout(this);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);
        hdr.setPadding(dp(4), dp(8), dp(4), dp(2));

        TextView tv = new TextView(this);
        tv.setText(title);
        tv.setTextSize(14f);
        tv.setTypeface(tf, Typeface.BOLD);
        tv.setTextColor(theme.textPrimary);
        hdr.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        int cur = sp.getInt(prefKey, defVal);
        final TextView val = new TextView(this);
        val.setText(formatPctValue(cur, signed));
        val.setTextSize(13f);
        val.setTypeface(tf, Typeface.BOLD);
        val.setTextColor(theme.accent);
        hdr.addView(val);
        card.addView(hdr);

        TextView hv = new TextView(this);
        hv.setText(hint);
        hv.setTextSize(11.5f);
        hv.setTypeface(tf);
        hv.setTextColor(theme.textSecondary);
        hv.setPadding(dp(4), 0, dp(4), dp(2));
        card.addView(hv);

        M3Slider slider = new M3Slider(this);
        slider.applyTheme(theme);
        slider.setRange(min, max, 1);
        slider.setCenterTick(centerTick);
        slider.setValue(cur);
        slider.setListener(new M3Slider.Listener() {
            @Override
            public void onValueChanged(int value) {
                val.setText(formatPctValue(value, signed));
                sp.edit().putInt(prefKey, value).apply();
                scheduleAbApply();
            }

            @Override
            public void onValueSettled(int value) {
                val.setText(formatPctValue(value, signed));
                sp.edit().putInt(prefKey, value).apply();
                if (abApplyDebouncer != null) {
                    handler.removeCallbacks(abApplyDebouncer);
                    abApplyDebouncer = null;
                }
                AutoBrightnessService.applyNow(SettingsActivity.this);
                updateAbLiveViews();
            }
        });
        card.addView(slider, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private String formatPctValue(int v, boolean signed) {
        if (signed && v > 0) return "+" + v + "%";
        return v + "%";
    }

    private void scheduleAbApply() {
        if (abApplyDebouncer != null) handler.removeCallbacks(abApplyDebouncer);
        abApplyDebouncer = new Runnable() {
            @Override
            public void run() {
                abApplyDebouncer = null;
                AutoBrightnessService.applyNow(SettingsActivity.this);
                updateAbLiveViews();
            }
        };
        handler.postDelayed(abApplyDebouncer, 100);
    }

    private void startAbLivePoller() {
        stopAbLivePoller();
        abLivePoller = new Runnable() {
            @Override
            public void run() {
                if (currentSection != SEC_BRIGHTNESS) return;
                updateAbLiveViews();
                handler.postDelayed(this, 600);
            }
        };
        handler.postDelayed(abLivePoller, 600);
    }

    private void stopAbLivePoller() {
        if (abLivePoller != null) {
            handler.removeCallbacks(abLivePoller);
            abLivePoller = null;
        }
    }

    private void updateAbLiveViews() {
        if (abLiveLuxView == null || abLiveBrtView == null) return;
        float lux = AutoBrightnessService.getLiveLux();
        if (AutoBrightnessService.isRunning() && lux >= 0f) {
            abLiveLuxView.setText(Math.round(lux) + " lux");
        } else if (AutoBrightnessService.isRunning()) {
            abLiveLuxView.setText(R.string.ab_live_waiting);
        } else {
            abLiveLuxView.setText(R.string.ab_status_off);
        }

        int brt = AutoBrightnessService.getLiveBrightness();
        if (brt < 0) {
            try {
                brt = Settings.System.getInt(getContentResolver(), Settings.System.SCREEN_BRIGHTNESS);
            } catch (Throwable ignored) {
            }
        }
        if (brt >= 0) {
            abLiveBrtView.setText(AutoBrightnessCurve.toPercent(brt) + "% (" + brt + "/255)");
        } else {
            abLiveBrtView.setText("—");
        }

        if (abLiveOffsetView != null) {
            int off = AutoBrightnessService.getLiveManualOffset();
            abLiveOffsetView.setText(off > 0 ? "+" + off : String.valueOf(off));
        }
    }

    private void openWriteSettingsPermission() {
        try {
            Intent i = new Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS);
            i.setData(Uri.parse("package:" + getPackageName()));
            startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    private String brightnessSummary() {
        boolean enabled = sp.getBoolean(AutoBrightnessCurve.KEY_ENABLED, false);
        if (!enabled) return getString(R.string.ab_status_off);
        float lux = AutoBrightnessService.getLiveLux();
        int brt = AutoBrightnessService.getLiveBrightness();
        if (AutoBrightnessService.isRunning() && lux >= 0f && brt >= 0) {
            return getString(R.string.ab_status_live_fmt,
                    Integer.valueOf(Math.round(lux)),
                    Integer.valueOf(AutoBrightnessCurve.toPercent(brt)));
        }
        int minPct = sp.getInt(AutoBrightnessCurve.KEY_MIN_PCT, AutoBrightnessCurve.DEFAULT_MIN_PCT);
        return getString(R.string.ab_status_on_fmt, Integer.valueOf(minPct));
    }

    // ------------------------------------------------------------------ ABOUT

    private void buildAboutSection() {
        LinearLayout card = addCard(getString(R.string.sec_about));
        addInfoRow(card, getString(R.string.about_version), versionText(), null);
        addDivider(card);
        addInfoRow(card, getString(R.string.about_dev), "agaruppa · Minis App Suite", null);
        addDivider(card);
        addInfoRow(card, getString(R.string.about_source), getString(R.string.about_source_sub), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl(getString(R.string.source_url));
            }
        });
        addDivider(card);
        addInfoRow(card, "F-Droid", "agaruppa.github.io/fdroid", new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl("https://agaruppa.github.io/fdroid/");
            }
        });
        addDivider(card);
        addInfoRow(card, getString(R.string.about_license), getString(R.string.about_license_value), null);
        addDivider(card);
        addInfoRow(card, getString(R.string.about_font), getString(R.string.about_font_sub), null);

        LinearLayout dangerCard = addCard(null);
        TextView reset = new TextView(this);
        reset.setText(R.string.reset);
        reset.setTextSize(15f);
        reset.setTypeface(tf, Typeface.BOLD);
        reset.setTextColor(theme.danger);
        reset.setGravity(Gravity.CENTER);
        reset.setPadding(dp(12), dp(10), dp(12), dp(10));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showResetSheet();
            }
        });
        dangerCard.addView(reset);
    }

    // -------------------------------------------------------------- SHEETS

    private void showFontSheet() {
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        final String cur = currentFont();
        String sample = getString(R.string.font_sample);

        final Dialog[] holder = new Dialog[1];
        for (int i = 0; i < FONTS.length; i++) {
            final String key = FONTS[i];
            if (i > 0) addDivider(list);
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(dp(8), dp(12), dp(8), dp(12));

            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            Typeface own = Ui.typefaceOwn(this, key);

            TextView name = new TextView(this);
            name.setText(FONT_LABELS[i]);
            name.setTextSize(16f);
            name.setTypeface(own, Typeface.BOLD);
            name.setTextColor(theme.textPrimary);
            col.addView(name);

            TextView smp = new TextView(this);
            smp.setText(sample);
            smp.setTextSize(12.5f);
            smp.setTypeface(own);
            smp.setTextColor(theme.textSecondary);
            col.addView(smp);

            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            TextView chk = new TextView(this);
            chk.setText(key.equals(cur) ? "✓" : "");
            chk.setTextSize(18f);
            chk.setTypeface(tf, Typeface.BOLD);
            chk.setTextColor(theme.accent);
            row.addView(chk);

            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sp.edit().putString("font", key).apply();
                    if (holder[0] != null) holder[0].dismiss();
                    Widget.refreshAll(SettingsActivity.this);
                    rebuildScreen();
                }
            });
            list.addView(row);
        }
        holder[0] = MinisBottomSheet.create(this, theme, tf, getString(R.string.font_dialog_title), list, false);
        holder[0].show();
    }

    private void showResetSheet() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        TextView msg = new TextView(this);
        msg.setText(R.string.reset_confirm_msg);
        msg.setTextSize(14f);
        msg.setTypeface(tf);
        msg.setTextColor(theme.textSecondary);
        msg.setPadding(dp(4), 0, dp(4), dp(16));
        box.addView(msg);

        LinearLayout btns = new LinearLayout(this);
        btns.setOrientation(LinearLayout.HORIZONTAL);
        btns.setGravity(Gravity.END);

        final Dialog[] holder = new Dialog[1];
        TextView cancel = makePill(getString(R.string.reset_no), theme.pill, theme.textPrimary, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                if (holder[0] != null) holder[0].dismiss();
            }
        });
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.rightMargin = dp(10);
        btns.addView(cancel, clp);

        TextView ok = makePill(getString(R.string.reset_yes),
                MinisTheme.withAlpha(theme.danger, theme.dark ? 55 : 35), theme.danger, new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (holder[0] != null) holder[0].dismiss();
                        sp.edit().clear().apply();
                        AutoBrightnessService.stop(SettingsActivity.this);
                        overlay.clearOverrides();
                        Widget.refreshAll(SettingsActivity.this);
                        currentSection = SEC_HUB;
                        rebuildScreen();
                    }
                });
        btns.addView(ok);
        box.addView(btns);

        holder[0] = MinisBottomSheet.create(this, theme, tf, getString(R.string.reset_confirm_title), box, false);
        holder[0].show();
    }

    private static final class AppItem {
        String pkg;
        String cls;
        String label;
        Drawable icon;
    }

    private void showAppPickerSheet() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);

        EditText search = new EditText(this);
        search.setHint(R.string.search);
        search.setSingleLine(true);
        search.setTextSize(14f);
        search.setTypeface(tf);
        search.setTextColor(theme.textPrimary);
        search.setHintTextColor(theme.textSecondary);
        search.setBackground(theme.rounded(this, theme.cardAlt, 14));
        search.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        slp.bottomMargin = dp(10);
        box.addView(search, slp);

        ListView list = new ListView(this);
        list.setDivider(null);
        list.setDividerHeight(0);
        int listH = Math.round(getResources().getDisplayMetrics().heightPixels * 0.56f);
        box.addView(list, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, listH));

        final List<AppItem> all = new ArrayList<AppItem>();
        try {
            PackageManager pm = getPackageManager();
            Intent intent = new Intent(Intent.ACTION_MAIN, null);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> found = pm.queryIntentActivities(intent, 0);
            for (ResolveInfo ri : found) {
                if (ri.activityInfo == null || getPackageName().equals(ri.activityInfo.packageName)) continue;
                AppItem item = new AppItem();
                item.pkg = ri.activityInfo.packageName;
                item.cls = ri.activityInfo.name;
                item.label = String.valueOf(ri.loadLabel(pm));
                item.icon = ri.loadIcon(pm);
                all.add(item);
            }
        } catch (Throwable ignored) {
        }
        Collections.sort(all, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });

        final List<AppItem> shown = new ArrayList<AppItem>(all);
        final BaseAdapter adapter = new BaseAdapter() {
            @Override public int getCount() { return shown.size(); }
            @Override public Object getItem(int pos) { return shown.get(pos); }
            @Override public long getItemId(int pos) { return pos; }

            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                LinearLayout row = (cv instanceof LinearLayout) ? (LinearLayout) cv : new LinearLayout(SettingsActivity.this);
                if (cv == null) {
                    row.setOrientation(LinearLayout.HORIZONTAL);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(dp(6), dp(8), dp(6), dp(8));
                    ImageView iv = new ImageView(SettingsActivity.this);
                    iv.setId(android.R.id.icon);
                    LinearLayout.LayoutParams ilp = new LinearLayout.LayoutParams(dp(34), dp(34));
                    ilp.rightMargin = dp(12);
                    row.addView(iv, ilp);
                    TextView tv = new TextView(SettingsActivity.this);
                    tv.setId(android.R.id.text1);
                    tv.setTextSize(15f);
                    tv.setTypeface(tf);
                    tv.setTextColor(theme.textPrimary);
                    row.addView(tv);
                }
                AppItem item = shown.get(pos);
                ((ImageView) row.findViewById(android.R.id.icon)).setImageDrawable(item.icon);
                ((TextView) row.findViewById(android.R.id.text1)).setText(item.label);
                return row;
            }
        };
        list.setAdapter(adapter);

        final Dialog d = MinisBottomSheet.create(this, theme, tf, getString(R.string.pick_app_title), box, false);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int pos, long id) {
                AppItem item = shown.get(pos);
                sp.edit().putString("tap_action", "app")
                        .putString("tap_pkg", item.pkg)
                        .putString("tap_cls", item.cls).apply();
                d.dismiss();
                Widget.refreshAll(SettingsActivity.this);
                rebuildScreen();
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int a) {}
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {}
            @Override
            public void afterTextChanged(Editable e) {
                String q = e == null ? "" : e.toString().trim().toLowerCase();
                shown.clear();
                for (AppItem item : all) {
                    if (q.length() == 0 || item.label.toLowerCase().contains(q)) shown.add(item);
                }
                adapter.notifyDataSetChanged();
            }
        });
        d.show();
    }

    // -------------------------------------------------------------- UI BUILDERS

    private LinearLayout addCard(String title) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(theme.rounded(this, theme.card, 20));
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.bottomMargin = dp(12);
        body.addView(card, lp);

        if (title != null && title.length() > 0) {
            TextView tv = new TextView(this);
            tv.setText(title);
            tv.setTextSize(13f);
            tv.setTypeface(tf, Typeface.BOLD);
            tv.setTextColor(theme.accent);
            tv.setPadding(dp(4), 0, dp(4), dp(6));
            card.addView(tv);
        }
        return card;
    }

    private void addHubRow(LinearLayout card, String title, String subtitle, boolean highlight, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15.5f);
        t.setTypeface(tf, Typeface.BOLD);
        t.setTextColor(theme.textPrimary);
        col.addView(t);

        if (subtitle != null && subtitle.length() > 0) {
            TextView s = new TextView(this);
            s.setText(subtitle);
            s.setTextSize(12.5f);
            s.setTypeface(tf);
            s.setTextColor(highlight ? theme.accent : theme.textSecondary);
            s.setPadding(0, dp(2), 0, 0);
            col.addView(s);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView chev = new TextView(this);
        chev.setText("›");
        chev.setTextSize(22f);
        chev.setTextColor(theme.textSecondary);
        chev.setPadding(dp(8), 0, dp(2), 0);
        row.addView(chev);

        row.setOnClickListener(click);
        card.addView(row);
    }

    private void addRadioRow(LinearLayout card, String title, String subtitle, boolean selected, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(15f);
        t.setTypeface(tf, selected ? Typeface.BOLD : Typeface.NORMAL);
        t.setTextColor(selected ? theme.accent : theme.textPrimary);
        col.addView(t);

        if (subtitle != null && subtitle.length() > 0) {
            TextView s = new TextView(this);
            s.setText(subtitle);
            s.setTextSize(12f);
            s.setTypeface(tf);
            s.setTextColor(theme.textSecondary);
            s.setPadding(0, dp(2), 0, 0);
            col.addView(s);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        TextView dot = new TextView(this);
        dot.setText(selected ? "●" : "○");
        dot.setTextSize(17f);
        dot.setTextColor(selected ? theme.accent : theme.textSecondary);
        dot.setPadding(dp(10), 0, dp(4), 0);
        row.addView(dot);

        row.setOnClickListener(click);
        card.addView(row);
    }

    private void addInfoRow(LinearLayout card, String title, String value, View.OnClickListener click) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), dp(10), dp(4), dp(10));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);

        TextView t = new TextView(this);
        t.setText(title);
        t.setTextSize(14.5f);
        t.setTypeface(tf, Typeface.BOLD);
        t.setTextColor(theme.textPrimary);
        col.addView(t);

        if (value != null && value.length() > 0) {
            TextView s = new TextView(this);
            s.setText(value);
            s.setTextSize(12.5f);
            s.setTypeface(tf);
            s.setTextColor(click != null ? theme.accent : theme.textSecondary);
            s.setPadding(0, dp(2), 0, 0);
            col.addView(s);
        }
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        if (click != null) {
            TextView chev = new TextView(this);
            chev.setText("↗");
            chev.setTextSize(16f);
            chev.setTextColor(theme.accent);
            row.addView(chev);
            row.setOnClickListener(click);
        }
        card.addView(row);
    }

    private void addDivider(LinearLayout parent) {
        View d = new View(this);
        d.setBackgroundColor(theme.divider);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
        lp.leftMargin = dp(4);
        lp.rightMargin = dp(4);
        parent.addView(d, lp);
    }

    private void addNote(String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextSize(12f);
        tv.setTypeface(tf);
        tv.setTextColor(theme.textSecondary);
        tv.setPadding(dp(8), dp(2), dp(8), dp(12));
        body.addView(tv);
    }

    private TextView makePill(String text, int bg, int fg, View.OnClickListener click) {
        TextView btn = new TextView(this);
        btn.setText(text);
        btn.setTextSize(14f);
        btn.setTypeface(tf, Typeface.BOLD);
        btn.setTextColor(fg);
        btn.setGravity(Gravity.CENTER);
        btn.setMinHeight(dp(38));
        btn.setPadding(dp(14), dp(6), dp(14), dp(6));
        btn.setBackground(theme.rounded(this, bg, 19));
        btn.setOnClickListener(click);
        return btn;
    }

    // -------------------------------------------------------------- SUMMARIES

    private String quickSystemSummary() {
        StringBuilder sb = new StringBuilder();
        try {
            ActivityManager am = (ActivityManager) getSystemService(ACTIVITY_SERVICE);
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            if (am != null) {
                am.getMemoryInfo(mi);
                sb.append("RAM ").append(Widget.gb(mi.totalMem - mi.availMem)).append("/").append(Widget.gb(mi.totalMem)).append(" GB");
            }
            Intent bat = registerReceiver(null, new IntentFilter(Intent.ACTION_BATTERY_CHANGED));
            if (bat != null) {
                int lv = bat.getIntExtra(BatteryManager.EXTRA_LEVEL, -1);
                int sc = bat.getIntExtra(BatteryManager.EXTRA_SCALE, 100);
                if (lv >= 0 && sc > 0) {
                    if (sb.length() > 0) sb.append(" · ");
                    sb.append(Math.round(lv * 100f / sc)).append("%");
                }
            }
            String ghz = Widget.curGhz();
            if (ghz != null) {
                if (sb.length() > 0) sb.append(" · ");
                sb.append(ghz).append(" GHz");
            }
        } catch (Throwable ignored) {
        }
        return sb.length() > 0 ? sb.toString() : getString(R.string.tap_info_desc);
    }

    private String activeFieldsSummary() {
        int count = 0;
        for (String k : Widget.FIELDS) {
            if (sp.getBoolean("f_" + k, Widget.isDefault(k))) count++;
        }
        return count + " / " + Widget.FIELDS.length;
    }

    private String lookSummary() {
        String th = sp.getString("theme", "auto");
        String thLabel = "dark".equals(th) ? getString(R.string.seg_dark)
                : ("light".equals(th) ? getString(R.string.seg_light) : getString(R.string.seg_system));
        return fontLabel(currentFont()) + " · " + sp.getInt("size", 15) + " sp · " + thLabel;
    }

    private String tapSummary() {
        String main = tapActionTitle(sp.getString("tap_action", "info"));
        String edge = edgeActionTitle(sp.getString("edge_action", "settings"));
        return main + " · " + edge;
    }

    private String currentAppLabel() {
        String pkg = sp.getString("tap_pkg", "");
        if (pkg != null && pkg.length() > 0) {
            try {
                PackageManager pm = getPackageManager();
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                return String.valueOf(pm.getApplicationLabel(ai));
            } catch (Throwable ignored) {
            }
        }
        return getString(R.string.no_app);
    }

    private boolean isWidgetDark() {
        String th = sp.getString("theme", "auto");
        if ("dark".equals(th)) return true;
        if ("light".equals(th)) return false;
        return LauncherTheme.isDark(this);
    }

    private String fontLabel(String key) {
        for (int i = 0; i < FONTS.length; i++) {
            if (FONTS[i].equals(key)) return getString(FONT_LABELS[i]);
        }
        for (int i = 0; i < LEGACY_FONTS.length; i++) {
            if (LEGACY_FONTS[i].equals(key)) return getString(LEGACY_LABELS[i]);
        }
        return getString(R.string.font_inter);
    }

    private String currentFont() {
        return sp.getString("font", Widget.DEFAULT_FONT);
    }

    private String versionText() {
        try {
            return getString(R.string.about_version_fmt, versionName(), Integer.valueOf(versionCode()));
        } catch (Throwable t) {
            return versionName();
        }
    }

    private String versionName() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Throwable t) {
            return "4.8";
        }
    }

    private int versionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Throwable t) {
            return 12;
        }
    }

    // -------------------------------------------------------------- PREVIEW

    private void renderPreview() {
        if (previewBox == null) return;
        try {
            int w = previewBox.getWidth() - previewBox.getPaddingLeft() - previewBox.getPaddingRight();
            if (w <= 0) {
                if (previewRetry < PREVIEW_RETRY_MAX) {
                    previewRetry++;
                    previewBox.post(new Runnable() {
                        @Override
                        public void run() {
                            renderPreview();
                        }
                    });
                }
                return;
            }
            previewRetry = 0;
            android.widget.RemoteViews rv = Widget.buildRemoteViews(this, overlay, true, -1, w);
            previewBox.removeAllViews();
            View v = rv.apply(this, previewBox);
            if (v != null && v.getParent() == null) {
                previewBox.addView(v);
            }
        } catch (Throwable t) {
            previewBox.removeAllViews();
        }
    }

    private void postPreview(final String key, final int value) {
        overlay.putInt(key, value);
        cancelPendingPreview();
        pendingPreview = new Runnable() {
            @Override
            public void run() {
                pendingPreview = null;
                renderPreview();
            }
        };
        handler.postDelayed(pendingPreview, 80);
    }

    private void cancelPendingPreview() {
        if (pendingPreview != null) {
            handler.removeCallbacks(pendingPreview);
            pendingPreview = null;
        }
    }

    private void openSystemInfo() {
        Intent i = new Intent(this, SystemInfoActivity.class);
        i.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(i);
    }

    private void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable ignored) {
        }
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }
}
