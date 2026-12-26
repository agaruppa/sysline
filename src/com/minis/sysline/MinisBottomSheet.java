package com.minis.sysline;

import android.app.Dialog;
import android.content.Context;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

/**
 * Фирменный выдвижной лист снизу (Minis Bottom Sheet), единый для Minis Launcher, News, Weather и SysLine.
 */
final class MinisBottomSheet {

    private MinisBottomSheet() {
    }

    static Dialog create(Context ctx, MinisTheme theme, Typeface tf, String title, View body, boolean maxHeight) {
        Dialog d = new Dialog(ctx);
        d.requestWindowFeature(Window.FEATURE_NO_TITLE);

        LinearLayout root = new LinearLayout(ctx);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackground(theme.topSheetBg(ctx));
        root.setPadding(Ui.dp(ctx, 18), Ui.dp(ctx, 10), Ui.dp(ctx, 18), Ui.dp(ctx, 20));

        // Drag handle pill
        View handle = new View(ctx);
        handle.setBackground(theme.rounded(ctx, theme.divider, 3));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(Ui.dp(ctx, 38), Ui.dp(ctx, 4));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        hlp.bottomMargin = Ui.dp(ctx, 14);
        root.addView(handle, hlp);

        if (title != null && title.length() > 0) {
            TextView tv = new TextView(ctx);
            tv.setText(title);
            tv.setTextSize(18f);
            tv.setTypeface(tf, Typeface.BOLD);
            tv.setTextColor(theme.textPrimary);
            tv.setPadding(Ui.dp(ctx, 4), 0, Ui.dp(ctx, 4), Ui.dp(ctx, 12));
            root.addView(tv);
        }

        if (maxHeight) {
            ScrollView sv = new ScrollView(ctx);
            sv.setVerticalScrollBarEnabled(false);
            sv.addView(body);
            int maxH = Math.round(ctx.getResources().getDisplayMetrics().heightPixels * 0.72f);
            root.addView(sv, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, maxH));
        } else {
            root.addView(body, new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        }

        d.setContentView(root);
        d.setCanceledOnTouchOutside(true);

        Window w = d.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(0));
            WindowManager.LayoutParams lp = w.getAttributes();
            lp.width = WindowManager.LayoutParams.MATCH_PARENT;
            lp.height = WindowManager.LayoutParams.WRAP_CONTENT;
            lp.gravity = Gravity.BOTTOM;
            w.setAttributes(lp);
            w.setDimAmount(0.55f);
        }
        return d;
    }
}
