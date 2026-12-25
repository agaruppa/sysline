package com.minis.sysline;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;

/** Мелкие хелперы для M3-экрана: dp, цвета, шрифты. */
final class Ui {

    private Ui() {
    }

    static int dp(Context c, float v) {
        return Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v,
                c.getResources().getDisplayMetrics()));
    }

    static float sp(Context c, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, c.getResources().getDisplayMetrics());
    }

    static int color(Context c, int resId) {
        return c.getResources().getColor(resId, c.getTheme());
    }

    /**
     * Шрифт интерфейса: с v4.2 приоритет у шрифта Minis Launcher
     * (если лончера нет — собственный шрифт по ключу настройки "font").
     */
    static Typeface typeface(Context c, String font) {
        Typeface launcher = LauncherFont.typeface(c);
        if (launcher != null) {
            return launcher;
        }
        return typefaceOwn(c, font);
    }

    /** Собственный шрифт приложения по ключу настройки "font" (тот же набор, что в Widget.layoutFor). */
    static Typeface typefaceOwn(Context c, String font) {
        if ("serif".equals(font)) {
            return Typeface.create("serif", Typeface.NORMAL);
        }
        if ("sans".equals(font)) {
            return Typeface.create("sans-serif", Typeface.NORMAL);
        }
        if ("mono".equals(font)) {
            return Typeface.create("monospace", Typeface.NORMAL);
        }
        if ("sans_medium".equals(font)) {
            return Typeface.create("sans-serif-medium", Typeface.NORMAL);
        }
        if ("sans_condensed".equals(font)) {
            return Typeface.create("sans-serif-condensed", Typeface.NORMAL);
        }
        if ("nunito_light".equals(font)) {
            return c.getResources().getFont(R.font.nunito_light);
        }
        if ("nunito".equals(font)) {
            return c.getResources().getFont(R.font.nunito);
        }
        if ("jost".equals(font)) {
            return c.getResources().getFont(R.font.jost);
        }
        if ("poppins".equals(font)) {
            return c.getResources().getFont(R.font.poppins);
        }
        if ("literata".equals(font)) {
            return c.getResources().getFont(R.font.literata);
        }
        if ("atkinson".equals(font)) {
            return c.getResources().getFont(R.font.atkinson);
        }
        // "inter" и всё неизвестное (в т.ч. null) — Inter, шрифт по умолчанию с v4.1
        try {
            return c.getResources().getFont(R.font.inter);
        } catch (Throwable t) {
            return Typeface.create("sans-serif", Typeface.NORMAL);
        }
    }

    static int indexOf(String[] arr, String value) {
        if (value == null) {
            return 0;
        }
        for (int i = 0; i < arr.length; i++) {
            if (arr[i].equals(value)) {
                return i;
            }
        }
        return 0;
    }
}
