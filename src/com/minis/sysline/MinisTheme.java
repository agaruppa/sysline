package com.minis.sysline;

import android.app.Activity;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.view.View;
import android.view.Window;
import android.view.WindowInsets;

/**
 * Единая дизайн-система Minis App Suite (Minis Launcher / Minis News / Minis Weather / SysLine).
 * Поддерживает тёмную, светлую и авто-тему (синхронизация с Minis Launcher / системой).
 */
final class MinisTheme {

    final boolean dark;
    final int bg;
    final int card;
    final int cardAlt;
    final int pill;
    final int divider;
    final int textPrimary;
    final int textSecondary;
    final int accent;
    final int accentSoft;
    final int onAccent;
    final int ok;
    final int warn;
    final int danger;

    private MinisTheme(boolean dark) {
        this.dark = dark;
        if (dark) {
            bg = 0xFF0F1117;
            card = 0xFF1A1D26;
            cardAlt = 0xFF232734;
            pill = 0xFF262B3A;
            divider = 0x26FFFFFF;
            textPrimary = 0xFFF3F5FA;
            textSecondary = 0xFF9EA6B8;
            accent = 0xFF7CA8FF;
            accentSoft = 0x2B7CA8FF;
            onAccent = 0xFF0A1426;
            ok = 0xFF5AD291;
            warn = 0xFFFFB74D;
            danger = 0xFFFF6B6B;
        } else {
            bg = 0xFFF4F6FA;
            card = 0xFFFFFFFF;
            cardAlt = 0xFFECEFF6;
            pill = 0xFFE6EAF3;
            divider = 0x1A0F172A;
            textPrimary = 0xFF141824;
            textSecondary = 0xFF5D667A;
            accent = 0xFF2B6DF5;
            accentSoft = 0x1F2B6DF5;
            onAccent = 0xFFFFFFFF;
            ok = 0xFF1D9E5B;
            warn = 0xFFD97706;
            danger = 0xFFD93025;
        }
    }

    static MinisTheme resolve(Context ctx) {
        SharedPreferences sp = ctx.getSharedPreferences(Widget.PREF, 0);
        String mode = sp.getString("theme", "auto");
        boolean isDark;
        if ("dark".equals(mode)) {
            isDark = true;
        } else if ("light".equals(mode)) {
            isDark = false;
        } else {
            isDark = LauncherTheme.isDark(ctx);
        }
        return new MinisTheme(isDark);
    }

    void applyWindow(Activity act) {
        Window w = act.getWindow();
        if (w == null) return;
        w.getDecorView().setBackgroundColor(bg);
        w.setStatusBarColor(bg);
        w.setNavigationBarColor(bg);
        int flags = w.getDecorView().getSystemUiVisibility();
        if (dark) {
            flags &= ~View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags &= ~View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        } else {
            flags |= View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR;
            if (Build.VERSION.SDK_INT >= 26) {
                flags |= View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            }
        }
        w.getDecorView().setSystemUiVisibility(flags);
    }

    static void applyEdgePadding(final View target, final int extraTopDp, final int extraBottomDp,
                                 final boolean addTopInset, final boolean addBottomInset) {
        final int padL = target.getPaddingLeft();
        final int padR = target.getPaddingRight();
        final int baseT = Ui.dp(target.getContext(), extraTopDp);
        final int baseB = Ui.dp(target.getContext(), extraBottomDp);
        target.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = addTopInset ? insets.getSystemWindowInsetTop() : 0;
                int bot = addBottomInset ? insets.getSystemWindowInsetBottom() : 0;
                v.setPadding(padL, baseT + top, padR, baseB + bot);
                return insets;
            }
        });
        target.requestApplyInsets();
    }

    GradientDrawable rounded(Context ctx, int fillColor, float radiusDp) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(Ui.dp(ctx, radiusDp));
        return gd;
    }

    GradientDrawable roundedStroke(Context ctx, int fillColor, int strokeColor, float radiusDp) {
        GradientDrawable gd = rounded(ctx, fillColor, radiusDp);
        gd.setStroke(Math.max(1, Ui.dp(ctx, 1)), strokeColor);
        return gd;
    }

    GradientDrawable topSheetBg(Context ctx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(card);
        float r = Ui.dp(ctx, 26);
        gd.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        return gd;
    }

    int barColorForPct(int pct) {
        if (pct >= 85) return danger;
        if (pct >= 65) return warn;
        return accent;
    }

    int batteryColorForPct(int pct) {
        if (pct <= 15) return danger;
        if (pct <= 30) return warn;
        return ok;
    }

    static int withAlpha(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }
}
