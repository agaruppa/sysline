package com.minis.sysline;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** M3-подобный переключатель: трек 48×28 dp, бегунок 20 dp, анимация 140 мс. */
public class M3Switch extends View {

    public interface Listener {
        void onCheckedChanged(boolean checked);
    }

    private boolean checked = false;
    private float anim = 0f;
    private Listener listener;
    private ValueAnimator animator;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int trackW;
    private int trackH;
    private int padH;

    private int colOff;
    private int colOffStroke;
    private int colOffThumb;
    private int colOn;
    private int colOnThumb;

    public M3Switch(Context context) {
        super(context);
        init();
    }

    public M3Switch(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public M3Switch(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        init();
    }

    private void init() {
        trackW = Ui.dp(getContext(), 48);
        trackH = Ui.dp(getContext(), 28);
        padH = Ui.dp(getContext(), 2);
        colOff = Ui.color(getContext(), R.color.surface_container_high);
        colOffStroke = Ui.color(getContext(), R.color.outline);
        colOffThumb = Ui.color(getContext(), R.color.outline);
        colOn = Ui.color(getContext(), R.color.primary);
        colOnThumb = Ui.color(getContext(), R.color.on_primary);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(Ui.dp(getContext(), 2));
        setClickable(true);
        setFocusable(true);
    }

    void applyTheme(MinisTheme th) {
        colOff = th.cardAlt;
        colOffStroke = th.textSecondary;
        colOffThumb = th.textSecondary;
        colOn = th.accent;
        colOnThumb = th.onAccent;
        invalidate();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public boolean isChecked() {
        return checked;
    }

    /** Установить состояние; слушатель не вызывается. */
    public void setChecked(boolean value, boolean animate) {
        if (animator != null) {
            animator.cancel();
            animator = null;
        }
        checked = value;
        float target = value ? 1f : 0f;
        if (!animate || anim == target) {
            anim = target;
            invalidate();
            return;
        }
        animator = ValueAnimator.ofFloat(anim, target);
        animator.setDuration(140);
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                Object v = animation.getAnimatedValue();
                if (v instanceof Float) {
                    anim = ((Float) v).floatValue();
                    invalidate();
                }
            }
        });
        animator.start();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = trackW + padH * 2;
        int h = Ui.dp(getContext(), 48);
        setMeasuredDimension(resolveSize(w, widthMeasureSpec), resolveSize(h, heightMeasureSpec));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        float cy = h / 2f;
        float left = padH + getPaddingLeft();
        float right = Math.min(w - padH - getPaddingRight(), left + trackW);
        float top = cy - trackH / 2f;
        float bottom = cy + trackH / 2f;
        float radius = trackH / 2f;

        // трек: цвет плавно от surface_container_high к primary
        trackPaint.setColor(blend(colOff, colOn, anim));
        rect.set(left, top, right, bottom);
        canvas.drawRoundRect(rect, radius, radius, trackPaint);

        // обводка в выключенном состоянии
        int strokeAlpha = Math.round(255 * (1f - anim));
        if (strokeAlpha > 0) {
            strokePaint.setColor(colOffStroke);
            strokePaint.setAlpha(strokeAlpha);
            rect.set(left + strokePaint.getStrokeWidth() / 2f, top + strokePaint.getStrokeWidth() / 2f,
                    right - strokePaint.getStrokeWidth() / 2f, bottom - strokePaint.getStrokeWidth() / 2f);
            canvas.drawRoundRect(rect, radius - strokePaint.getStrokeWidth() / 2f,
                    radius - strokePaint.getStrokeWidth() / 2f, strokePaint);
        }

        // бегунок
        float thumbR = Ui.dp(getContext(), 8) + Ui.dp(getContext(), 2) * anim;
        float cxOff = left + trackH / 2f;
        float cxOn = right - trackH / 2f;
        float cx = cxOff + (cxOn - cxOff) * anim;
        thumbPaint.setColor(blend(colOffThumb, colOnThumb, anim));
        canvas.drawCircle(cx, cy, thumbR, thumbPaint);
    }

    private static int blend(int from, int to, float t) {
        if (t <= 0f) {
            return from;
        }
        if (t >= 1f) {
            return to;
        }
        int a = Math.round((from >>> 24 & 0xff) + ((to >>> 24 & 0xff) - (from >>> 24 & 0xff)) * t);
        int r = Math.round((from >> 16 & 0xff) + ((to >> 16 & 0xff) - (from >> 16 & 0xff)) * t);
        int g = Math.round((from >> 8 & 0xff) + ((to >> 8 & 0xff) - (from >> 8 & 0xff)) * t);
        int b = Math.round((from & 0xff) + ((to & 0xff) - (from & 0xff)) * t);
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_UP) {
            boolean next = !checked;
            setChecked(next, true);
            if (listener != null) {
                listener.onCheckedChanged(next);
            }
            return true;
        }
        if (action == MotionEvent.ACTION_DOWN) {
            return true;
        }
        return super.onTouchEvent(event);
    }
}
