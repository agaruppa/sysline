package com.minis.sysline;

import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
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
 * Экран настроек SysLine в M3-подобном стиле: карточки-секции, свои компоненты
 * (M3Slider, M3Switch, SegmentedControl), живой предпросмотр виджета сверху.
 */
public class SettingsActivity extends Activity {

    /** Ключи prefs "font" — те же, что понимает Widget.layoutFor. Inter — по умолчанию с v4.1. */
    private static final String[] FONTS = {"inter", "nunito", "jost", "poppins", "literata", "atkinson"};
    private static final int[] FONT_LABELS = {
            R.string.font_inter, R.string.font_nunito, R.string.font_jost,
            R.string.font_poppins, R.string.font_literata, R.string.font_atkinson};

    /** Ключи v4.0, которых больше нет в списке выбора, но они остаются рабочими в prefs. */
    private static final String[] LEGACY_FONTS = {"sans", "sans_medium", "sans_condensed", "serif", "mono", "nunito_light"};
    private static final int[] LEGACY_LABELS = {
            R.string.font_sans, R.string.font_sans_medium, R.string.font_sans_condensed,
            R.string.font_serif, R.string.font_mono, R.string.font_nunito_light};

    private static final String[] ALIGNS = {"left", "center", "right"};
    private static final String[] THEMES = {"auto", "light", "dark"};
    private static final String[] TAPS = {"refresh", "settings", "app"};

    /** Группа строк раздела «Что показывать» (ресурс заголовка). */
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

    private SharedPreferences sp;
    private PrefsOverlay overlay;

    private ScrollView scroll;
    private FrameLayout previewBox;
    private LinearLayout sections;
    private TextView fontValue;
    private TextView versionLabel;
    private SegmentedControl alignSeg;
    private SegmentedControl themeSeg;
    private SegmentedControl tapSeg;
    private View appRow;
    private TextView appRowValue;
    private ImageView appRowIcon;
    private View aboutCard;

    private SliderRow sizeRow;
    private SliderRow shiftRow;

    /** v4.3: сколько раз подряд пробуем отложить перерисовку предпросмотра до layout. */
    private static final int PREVIEW_RETRY_MAX = 5;

    private final List<FieldRow> fieldRows = new ArrayList<FieldRow>();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private Runnable pendingPreview;
    private int previewRetry;
    private TextView fontHint;

    private static class FieldRow {
        String prefKey;
        String fieldKey;
        TextView value;
        M3Switch sw;
    }

    private class SliderRow {
        final String prefKey;
        final boolean signed;
        final M3Slider slider;
        final TextView valueView;

        SliderRow(LinearLayout card, int titleRes, int hintRes, int min, int max, boolean centerTick,
                  String prefKey, boolean signed) {
            this.prefKey = prefKey;
            this.signed = signed;
            View v = LayoutInflater.from(SettingsActivity.this).inflate(R.layout.item_slider, card, false);
            ((TextView) v.findViewById(R.id.sliderTitle)).setText(titleRes);
            ((TextView) v.findViewById(R.id.sliderHint)).setText(hintRes);
            this.valueView = (TextView) v.findViewById(R.id.sliderValue);
            this.slider = (M3Slider) v.findViewById(R.id.slider);
            slider.setRange(min, max, 1);
            slider.setCenterTick(centerTick);
            slider.setListener(new M3Slider.Listener() {
                @Override
                public void onValueChanged(int value) {
                    showValue(value);
                    postPreview(SliderRow.this.prefKey, value);
                }

                @Override
                public void onValueSettled(int value) {
                    showValue(value);
                    cancelPendingPreview();
                    overlay.remove(SliderRow.this.prefKey);
                    sp.edit().putInt(SliderRow.this.prefKey, value).apply();
                    renderPreview();
                    Widget.refreshAll(SettingsActivity.this);
                }
            });
            card.addView(v);
        }

        void showValue(int value) {
            if (signed) {
                String s = value > 0 ? "+" + value : String.valueOf(value);
                valueView.setText(getString(R.string.fmt_shift_value, s));
            } else {
                valueView.setText(getString(R.string.fmt_size_value, Integer.valueOf(value)));
            }
        }

        void bind() {
            int def = signed ? 0 : 15;
            int v = sp.getInt(prefKey, def);
            slider.setValue(v);
            showValue(slider.getValue());
        }
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sp = getSharedPreferences(Widget.PREF, 0);
        overlay = new PrefsOverlay(sp);
        LauncherFont.sync(this); // v4.2: шрифт из Minis Launcher
        LauncherTheme.sync(this); // v4.4: день/ночь из Minis Launcher (theme=auto)
        setContentView(R.layout.activity_settings);

        scroll = (ScrollView) findViewById(R.id.scroll);
        previewBox = (FrameLayout) findViewById(R.id.previewBox);
        sections = (LinearLayout) findViewById(R.id.sections);
        versionLabel = (TextView) findViewById(R.id.versionLabel);
        versionLabel.setText(getString(R.string.version_fmt, versionName()));

        findViewById(R.id.aboutButton).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                scrollToAbout();
            }
        });

        buildCards();
        bindState();
        applyFontToUi();
        updateFontHint();
        renderPreview();
    }

    @Override
    protected void onResume() {
        super.onResume();
        LauncherFont.sync(this); // v4.2: шрифт из Minis Launcher мог смениться
        LauncherTheme.sync(this); // v4.4: тема лончера могла смениться
        updateFieldValues();
        updateAppRow();
        applyFontToUi();
        updateFontHint();
        renderPreview();
    }

    /** Выбранный шрифт применяется ко всему интерфейсу настроек (кроме предпросмотра виджета). */
    private void applyFontToUi() {
        Typeface tf = Ui.typeface(this, currentFont());
        View content = findViewById(android.R.id.content);
        if (content != null) {
            applyTypeface(content, tf, previewBox);
        }
    }

    private static void applyTypeface(View v, Typeface tf, View skip) {
        if (v == null || v == skip) {
            return;
        }
        if (v instanceof TextView) {
            ((TextView) v).setTypeface(tf);
            return;
        }
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) {
                applyTypeface(g.getChildAt(i), tf, skip);
            }
        }
    }

    @Override
    protected void onDestroy() {
        cancelPendingPreview();
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    // ---------------------------------------------------------------- построение

    private void buildCards() {
        LinearLayout widgetCard = addCard(R.string.sec_widget);
        buildFontRow(widgetCard);
        sizeRow = new SliderRow(widgetCard, R.string.size, R.string.slider_size_hint, 12, 20, false, "size", false);
        shiftRow = new SliderRow(widgetCard, R.string.shift, R.string.slider_shift_hint, -24, 24, true, "shift", true);
        buildAlignRow(widgetCard);

        LinearLayout lookCard = addCard(R.string.section_look);
        buildThemeRow(lookCard);
        TextView note = new TextView(this);
        note.setText(R.string.theme_note);
        note.setTextAppearance(this, R.style.Text_LabelSmall);
        note.setPadding(dp(12), dp(4), dp(12), dp(6));
        lookCard.addView(note);

        LinearLayout fieldsCard = addCard(R.string.section_fields);
        buildFieldRows(fieldsCard);
        TextView hint = new TextView(this);
        hint.setText(R.string.hint_double);
        hint.setTextAppearance(this, R.style.Text_LabelSmall);
        hint.setPadding(dp(12), dp(8), dp(12), dp(2));
        fieldsCard.addView(hint);

        TextView hintNet = new TextView(this);
        hintNet.setText(R.string.hint_net);
        hintNet.setTextAppearance(this, R.style.Text_LabelSmall);
        hintNet.setPadding(dp(12), 0, dp(12), dp(6));
        fieldsCard.addView(hintNet);

        LinearLayout tapCard = addCard(R.string.section_tap);
        buildTapRows(tapCard);

        aboutCard = addCard(R.string.sec_about);
        buildAboutRows((LinearLayout) aboutCard);
    }

    private LinearLayout addCard(int titleRes) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card);
        card.setPadding(dp(8), dp(10), dp(8), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(12);
        sections.addView(card, lp);
        if (titleRes != 0) {
            TextView t = new TextView(this);
            t.setText(titleRes);
            t.setTextAppearance(this, R.style.Text_SectionTitle);
            t.setPadding(dp(12), dp(4), dp(12), dp(6));
            card.addView(t);
        }
        return card;
    }

    private void buildFontRow(LinearLayout card) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_row_nav, card, false);
        ((TextView) row.findViewById(R.id.rowTitle)).setText(R.string.font);
        fontValue = (TextView) row.findViewById(R.id.rowValue);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showFontDialog();
            }
        });
        card.addView(row);

        // v4.3: подсказка, что шрифт берётся из Minis Launcher (только когда он активен)
        fontHint = new TextView(this);
        fontHint.setText(R.string.font_launcher_hint);
        fontHint.setTextAppearance(this, R.style.Text_LabelSmall);
        fontHint.setPadding(dp(12), 0, dp(12), dp(6));
        fontHint.setVisibility(View.GONE);
        card.addView(fontHint);
    }

    private void updateFontHint() {
        if (fontHint == null) {
            return;
        }
        boolean active = LauncherFont.typeface(this) != null;
        fontHint.setVisibility(active ? View.VISIBLE : View.GONE);
    }

    private void buildAlignRow(LinearLayout card) {
        TextView title = new TextView(this);
        title.setText(R.string.align);
        title.setTextAppearance(this, R.style.Text_BodyMedium);
        title.setPadding(dp(12), dp(10), dp(12), dp(6));
        card.addView(title);

        alignSeg = new SegmentedControl(this);
        alignSeg.setIcons(new int[]{R.drawable.ic_align_left, R.drawable.ic_align_center, R.drawable.ic_align_right});
        alignSeg.setListener(new SegmentedControl.Listener() {
            @Override
            public void onSelected(int index) {
                sp.edit().putString("align", ALIGNS[index]).apply();
                renderPreview();
                Widget.refreshAll(SettingsActivity.this);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), 0, dp(8), dp(8));
        card.addView(alignSeg, lp);
    }

    private void buildThemeRow(LinearLayout card) {
        TextView title = new TextView(this);
        title.setText(R.string.theme);
        title.setTextAppearance(this, R.style.Text_BodyMedium);
        title.setPadding(dp(12), dp(6), dp(12), dp(6));
        card.addView(title);

        themeSeg = new SegmentedControl(this);
        themeSeg.setLabels(new String[]{getString(R.string.seg_system), getString(R.string.seg_light), getString(R.string.seg_dark)});
        themeSeg.setListener(new SegmentedControl.Listener() {
            @Override
            public void onSelected(int index) {
                sp.edit().putString("theme", THEMES[index]).apply();
                renderPreview();
                Widget.refreshAll(SettingsActivity.this);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), 0, dp(8), dp(4));
        card.addView(themeSeg, lp);
    }

    private void buildFieldRows(LinearLayout card) {
        int lastGroup = 0;
        for (int i = 0; i < Widget.FIELDS.length; i++) {
            int groupRes = i < FIELD_GROUPS.length ? FIELD_GROUPS[i] : R.string.section_fields;
            if (groupRes != lastGroup) {
                lastGroup = groupRes;
                TextView h = new TextView(this);
                h.setText(groupRes);
                h.setTextAppearance(this, R.style.Text_LabelMediumPrimary);
                h.setPadding(dp(12), dp(10), dp(12), dp(2));
                card.addView(h);
            }
            final String fieldKey = Widget.FIELDS[i];
            final String prefKey = "f_" + fieldKey;

            View row = LayoutInflater.from(this).inflate(R.layout.item_row_switch, card, false);
            ((TextView) row.findViewById(R.id.rowTitle)).setText(FIELD_LABELS[i]);
            final TextView value = (TextView) row.findViewById(R.id.rowValue);
            final M3Switch sw = (M3Switch) row.findViewById(R.id.rowSwitch);

            final FieldRow fr = new FieldRow();
            fr.prefKey = prefKey;
            fr.fieldKey = fieldKey;
            fr.value = value;
            fr.sw = sw;
            fieldRows.add(fr);

            sw.setChecked(sp.getBoolean(prefKey, Widget.isDefault(fieldKey)), false);
            sw.setListener(new M3Switch.Listener() {
                @Override
                public void onCheckedChanged(boolean checked) {
                    applyField(fr, checked);
                }
            });
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    applyField(fr, !fr.sw.isChecked());
                }
            });
            card.addView(row);
        }
    }

    private void applyField(FieldRow fr, boolean on) {
        sp.edit().putBoolean(fr.prefKey, on).apply();
        fr.sw.setChecked(on, true);
        renderPreview();
        Widget.refreshAll(this);
        updateFieldValues();
    }

    private void buildTapRows(LinearLayout card) {
        TextView title = new TextView(this);
        title.setText(R.string.tap_single);
        title.setTextAppearance(this, R.style.Text_BodyMedium);
        title.setPadding(dp(12), dp(6), dp(12), dp(6));
        card.addView(title);

        tapSeg = new SegmentedControl(this);
        tapSeg.setLabels(new String[]{getString(R.string.seg_refresh), getString(R.string.seg_settings), getString(R.string.seg_app)});
        tapSeg.setListener(new SegmentedControl.Listener() {
            @Override
            public void onSelected(int index) {
                sp.edit().putString("tap_action", TAPS[index]).apply();
                updateAppRow();
                renderPreview();
                Widget.refreshAll(SettingsActivity.this);
            }
        });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), 0, dp(8), dp(4));
        card.addView(tapSeg, lp);

        appRow = LayoutInflater.from(this).inflate(R.layout.item_row_app, card, false);
        appRowValue = (TextView) appRow.findViewById(R.id.rowValue);
        appRowIcon = (ImageView) appRow.findViewById(R.id.rowIcon);
        appRow.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                pickApp();
            }
        });
        card.addView(appRow);

        TextView note = new TextView(this);
        note.setText(R.string.tap_double);
        note.setTextAppearance(this, R.style.Text_LabelSmall);
        note.setPadding(dp(12), dp(6), dp(12), dp(2));
        card.addView(note);

        TextView note2 = new TextView(this);
        note2.setText(R.string.hint_gear);
        note2.setTextAppearance(this, R.style.Text_LabelSmall);
        note2.setPadding(dp(12), 0, dp(12), dp(6));
        card.addView(note2);
    }

    private void buildAboutRows(LinearLayout card) {
        addInfoRow(card, R.string.about_version, versionText(), null);
        addInfoRow(card, R.string.about_source, getString(R.string.about_source_sub), new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                openUrl(getString(R.string.source_url));
            }
        });
        addInfoRow(card, R.string.about_license, getString(R.string.about_license_value), null);
        addInfoRow(card, R.string.about_font, getString(R.string.about_font_sub), null);

        TextView reset = new TextView(this);
        reset.setText(R.string.reset);
        reset.setTextAppearance(this, R.style.Text_TextButton);
        reset.setTextColor(Ui.color(this, R.color.error));
        reset.setBackgroundResource(R.drawable.bg_button_ripple);
        reset.setClickable(true);
        reset.setFocusable(true);
        reset.setGravity(android.view.Gravity.CENTER);
        reset.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(8), dp(8), dp(8), dp(4));
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showResetDialog();
            }
        });
        card.addView(reset, lp);
    }

    private void addInfoRow(LinearLayout card, int titleRes, String value, View.OnClickListener click) {
        View row = LayoutInflater.from(this).inflate(R.layout.item_row_nav, card, false);
        ((TextView) row.findViewById(R.id.rowTitle)).setText(titleRes);
        TextView valueView = (TextView) row.findViewById(R.id.rowValue);
        valueView.setText(value);
        ImageView chevron = (ImageView) row.findViewById(R.id.rowChevron);
        if (click == null) {
            chevron.setVisibility(View.GONE);
            row.setBackgroundResource(0);
            row.setClickable(false);
        } else {
            row.setOnClickListener(click);
        }
        card.addView(row);
    }

    // ------------------------------------------------------------------ состояние

    private void bindState() {
        fontValue.setText(fontLabel(currentFont()));
        sizeRow.bind();
        shiftRow.bind();
        alignSeg.setSelected(Ui.indexOf(ALIGNS, sp.getString("align", "left")), false);
        themeSeg.setSelected(Ui.indexOf(THEMES, sp.getString("theme", "auto")), false);
        tapSeg.setSelected(Ui.indexOf(TAPS, sp.getString("tap_action", "settings")), false);
        for (FieldRow fr : fieldRows) {
            fr.sw.setChecked(sp.getBoolean(fr.prefKey, Widget.isDefault(fr.fieldKey)), false);
        }
        updateAppRow();
        updateFieldValues();
    }

    private void updateFieldValues() {
        for (FieldRow fr : fieldRows) {
            if (!fr.sw.isChecked()) {
                fr.value.setText(R.string.value_off);
                continue;
            }
            String text = null;
            try {
                text = Widget.field(this, sp, fr.fieldKey);
            } catch (Throwable t) {
                text = null;
            }
            if (text == null || text.length() == 0) {
                fr.value.setText("—");
            } else {
                fr.value.setText(text);
            }
        }
    }

    private void updateAppRow() {
        if (appRow == null) {
            return;
        }
        boolean isApp = "app".equals(sp.getString("tap_action", "settings"));
        appRow.setVisibility(isApp ? View.VISIBLE : View.GONE);
        String pkg = sp.getString("tap_pkg", "");
        String label = null;
        Drawable icon = null;
        if (pkg != null && pkg.length() > 0) {
            try {
                PackageManager pm = getPackageManager();
                ApplicationInfo ai = pm.getApplicationInfo(pkg, 0);
                label = String.valueOf(pm.getApplicationLabel(ai));
                icon = pm.getApplicationIcon(ai);
            } catch (Throwable t) {
                label = null;
            }
        }
        if (label == null) {
            appRowValue.setText(R.string.no_app);
            appRowIcon.setVisibility(View.GONE);
            appRowIcon.setImageDrawable(null);
        } else {
            appRowValue.setText(label);
            appRowIcon.setVisibility(View.VISIBLE);
            appRowIcon.setImageDrawable(icon);
        }
    }

    private String fontLabel(String key) {
        for (int i = 0; i < FONTS.length; i++) {
            if (FONTS[i].equals(key)) {
                return getString(FONT_LABELS[i]);
            }
        }
        for (int i = 0; i < LEGACY_FONTS.length; i++) {
            if (LEGACY_FONTS[i].equals(key)) {
                return getString(LEGACY_LABELS[i]);
            }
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
            return "4.0";
        }
    }

    private int versionCode() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    // -------------------------------------------------------------- предпросмотр

    private void renderPreview() {
        if (previewBox == null) {
            return;
        }
        try {
            int w = previewBox.getWidth() - previewBox.getPaddingLeft() - previewBox.getPaddingRight();
            if (w <= 0) {
                // v4.3: в onCreate/onResume ширина ещё 0 — перерисовать после layout,
                // иначе widthPxOverride не срабатывает и текст рисуется по ширине экрана.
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

    // -------------------------------------------------------------------- диалоги

    private Dialog makeDialog(int layoutRes, boolean fixedHeight) {
        Dialog d = new Dialog(this);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);
        d.setContentView(layoutRes);
        Window w = d.getWindow();
        if (w != null) {
            // диалоги набираются тем же шрифтом, что и экран настроек
            applyTypeface(w.getDecorView(), Ui.typeface(this, currentFont()), null);
        }
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            if (fixedHeight) {
                lp.height = (int) (getResources().getDisplayMetrics().heightPixels * 0.82f);
            } else {
                lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            }
            lp.gravity = android.view.Gravity.CENTER;
            w.setAttributes(lp);
            w.setDimAmount(0.55f);
        }
        return d;
    }

    private void showFontDialog() {
        final Dialog d = makeDialog(R.layout.dialog_font, true);
        LinearLayout list = (LinearLayout) d.findViewById(R.id.dialogList);
        final String current = currentFont();
        String sample = getString(R.string.font_sample);
        for (int i = 0; i < FONTS.length; i++) {
            final String key = FONTS[i];
            View row = LayoutInflater.from(this).inflate(R.layout.item_font_row, list, false);
            // строки выбора показывают собственные шрифты приложения, даже если активен шрифт лончера
            Typeface tf = Ui.typefaceOwn(this, key);
            TextView name = (TextView) row.findViewById(R.id.fontName);
            name.setText(FONT_LABELS[i]);
            name.setTypeface(tf);
            TextView sampleView = (TextView) row.findViewById(R.id.fontSample);
            sampleView.setText(sample);
            sampleView.setTypeface(tf);
            ImageView check = (ImageView) row.findViewById(R.id.fontCheck);
            check.setVisibility(key.equals(current) ? View.VISIBLE : View.INVISIBLE);
            row.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    sp.edit().putString("font", key).apply();
                    fontValue.setText(fontLabel(key));
                    d.dismiss();
                    applyFontToUi();
                    renderPreview();
                    Widget.refreshAll(SettingsActivity.this);
                }
            });
            list.addView(row);
        }
        d.findViewById(R.id.dialogClose).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
            }
        });
        d.show();
    }

    private void showResetDialog() {
        final Dialog d = makeDialog(R.layout.dialog_confirm, false);
        d.findViewById(R.id.dialogCancel).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
            }
        });
        d.findViewById(R.id.dialogOk).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
                sp.edit().clear().apply();
                overlay.clearOverrides();
                bindState();
                applyFontToUi();
                renderPreview();
                Widget.refreshAll(SettingsActivity.this);
            }
        });
        d.show();
    }

    private static class AppItem {
        String pkg;
        String cls;
        String label;
        Drawable icon;
    }

    private void pickApp() {
        final Dialog d = makeDialog(R.layout.dialog_app_picker, true);
        final EditText search = (EditText) d.findViewById(R.id.appSearch);
        final ListView list = (ListView) d.findViewById(R.id.appList);
        list.setEmptyView(d.findViewById(R.id.appEmpty));

        final List<AppItem> all = new ArrayList<AppItem>();
        try {
            PackageManager pm = getPackageManager();
            Intent intent = new Intent(Intent.ACTION_MAIN, null);
            intent.addCategory(Intent.CATEGORY_LAUNCHER);
            List<ResolveInfo> found = pm.queryIntentActivities(intent, 0);
            for (ResolveInfo ri : found) {
                if (ri.activityInfo == null || getPackageName().equals(ri.activityInfo.packageName)) {
                    continue;
                }
                AppItem item = new AppItem();
                item.pkg = ri.activityInfo.packageName;
                item.cls = ri.activityInfo.name;
                item.label = String.valueOf(ri.loadLabel(pm));
                item.icon = ri.loadIcon(pm);
                all.add(item);
            }
        } catch (Throwable t) {
            // список останется пустым
        }
        Collections.sort(all, new Comparator<AppItem>() {
            @Override
            public int compare(AppItem a, AppItem b) {
                return a.label.compareToIgnoreCase(b.label);
            }
        });

        final List<AppItem> shown = new ArrayList<AppItem>(all);
        final BaseAdapter adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return shown.size();
            }

            @Override
            public Object getItem(int position) {
                return shown.get(position);
            }

            @Override
            public long getItemId(int position) {
                return position;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                View row = convertView;
                if (row == null) {
                    row = LayoutInflater.from(SettingsActivity.this).inflate(R.layout.item_app_row, parent, false);
                }
                AppItem item = shown.get(position);
                ((TextView) row.findViewById(R.id.appLabel)).setText(item.label);
                ImageView icon = (ImageView) row.findViewById(R.id.appIcon);
                if (item.icon != null) {
                    icon.setImageDrawable(item.icon);
                } else {
                    icon.setImageDrawable(null);
                }
                return row;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener(new AdapterView.OnItemClickListener() {
            @Override
            public void onItemClick(AdapterView<?> parent, View view, int position, long id) {
                AppItem item = shown.get(position);
                sp.edit().putString("tap_action", "app")
                        .putString("tap_pkg", item.pkg)
                        .putString("tap_cls", item.cls).apply();
                tapSeg.setSelected(2, false);
                updateAppRow();
                d.dismiss();
                renderPreview();
                Widget.refreshAll(SettingsActivity.this);
            }
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable e) {
                String q = e == null ? "" : e.toString().trim().toLowerCase();
                shown.clear();
                for (AppItem item : all) {
                    if (q.length() == 0 || item.label.toLowerCase().contains(q)) {
                        shown.add(item);
                    }
                }
                adapter.notifyDataSetChanged();
            }
        });
        d.findViewById(R.id.dialogClose).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                d.dismiss();
            }
        });
        d.show();
    }

    // ------------------------------------------------------------------- утилиты

    private void scrollToAbout() {
        if (aboutCard == null || scroll == null) {
            return;
        }
        final View target = aboutCard;
        scroll.post(new Runnable() {
            @Override
            public void run() {
                int[] loc = new int[2];
                target.getLocationInWindow(loc);
                int[] sloc = new int[2];
                scroll.getLocationInWindow(sloc);
                int y = loc[1] - sloc[1] - dp(8);
                scroll.smoothScrollTo(0, Math.max(0, y));
            }
        });
    }

    private void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Throwable t) {
            // браузера нет — молча
        }
    }

    private int dp(int v) {
        return Ui.dp(this, v);
    }
}
