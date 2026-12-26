package com.minis.sysline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/**
 * M3-подобный слайдер на Canvas: трек 16 dp, активная часть primary,
 * круглый бегунок 20 dp с точкой, опциональная центральная засечка.
 * Значение меняется по шагу; onValueChanged — на каждый пиксель, onValueSettled — на отпускание.
 */
public class M3Slider extends View {

    public interface Listener {
        void onValueChanged(int value);

        void onValueSettled(int value);
    }

    private int min = 0;
    private int max = 100;
    private int step = 1;
    private int value = 0;
    private boolean centerTick = false;
    private boolean dragging = false;
    private Listener listener;

    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int trackHeight;
    private int thumbRadius;

    public M3Slider(Context context) {
        super(context);
        init();
    }

    public M3Slider(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public M3Slider(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        init();
    }

    private void init() {
        trackHeight = Ui.dp(getContext(), 16);
        thumbRadius = Ui.dp(getContext(), 10);
        trackPaint.setColor(Ui.color(getContext(), R.color.secondary_container));
        activePaint.setColor(Ui.color(getContext(), R.color.primary));
        thumbPaint.setColor(Ui.color(getContext(), R.color.primary));
        dotPaint.setColor(Ui.color(getContext(), R.color.on_primary));
        tickPaint.setColor(Ui.color(getContext(), R.color.outline));
        tickPaint.setStrokeWidth(Ui.dp(getContext(), 2));
        setClickable(true);
        setFocusable(true);
    }

    void applyTheme(MinisTheme th) {
        trackPaint.setColor(th.cardAlt);
        activePaint.setColor(th.accent);
        thumbPaint.setColor(th.accent);
        dotPaint.setColor(th.onAccent);
        tickPaint.setColor(th.textSecondary);
        invalidate();
    }

    public void setRange(int min, int max, int step) {
        this.min = min;
        this.max = max <= min ? min + 1 : max;
        this.step = step < 1 ? 1 : step;
        if (value < this.min) {
            value = this.min;
        }
        if (value > this.max) {
            value = this.max;
        }
        invalidate();
    }

    public void setCenterTick(boolean centerTick) {
        this.centerTick = centerTick;
        invalidate();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public int getValue() {
        return value;
    }

    /** Установить значение без уведомления слушателя. */
    public void setValue(int v) {
        int nv = clamp(quantize(v));
        if (nv != value) {
            value = nv;
        }
        invalidate();
    }

    private int quantize(int v) {
        int span = max - min;
        int steps = Math.max(1, Math.round((float) span / step));
        float t = (float) (v - min) / (float) span;
        int idx = Math.round(t * steps);
        if (idx < 0) {
            idx = 0;
        }
        if (idx > steps) {
            idx = steps;
        }
        return min + idx * step;
    }

    private int clamp(int v) {
        if (v < min) {
            return min;
        }
        if (v > max) {
            return max;
        }
        return v;
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        int height = Ui.dp(getContext(), 48);
        setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
    }

    private float leftEdge() {
        return thumbRadius + getPaddingLeft();
    }

    private float rightEdge() {
        return getWidth() - thumbRadius - getPaddingRight();
    }

    private float xFor(int v) {
        float l = leftEdge();
        float r = rightEdge();
        if (r <= l) {
            return l;
        }
        float t = (float) (v - min) / (float) (max - min);
        return l + t * (r - l);
    }

    private int valueFor(float x) {
        float l = leftEdge();
        float r = rightEdge();
        if (r <= l) {
            return min;
        }
        float t = (x - l) / (r - l);
        if (t < 0f) {
            t = 0f;
        }
        if (t > 1f) {
            t = 1f;
        }
        return clamp(quantize(Math.round(min + t * (max - min))));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        float cy = h / 2f;
        float l = leftEdge();
        float r = rightEdge();
        if (r <= l) {
            return;
        }
        float th = trackHeight / 2f;
        float radius = th;

        // трек
        rect.set(l, cy - th, r, cy + th);
        canvas.drawRoundRect(rect, radius, radius, trackPaint);

        // активная часть
        float cx = xFor(value);
        float ax = Math.max(l + th, cx);
        if (ax > l + th) {
            rect.set(l, cy - th, ax, cy + th);
            canvas.drawRoundRect(rect, radius, radius, activePaint);
        }

        // центральная засечка
        if (centerTick) {
            float mid = (l + r) / 2f;
            float half = Ui.dp(getContext(), 11);
            canvas.drawLine(mid, cy - half, mid, cy + half, tickPaint);
        }

        // бегунок
        canvas.drawCircle(cx, cy, thumbRadius, thumbPaint);
        canvas.drawCircle(cx, cy, Ui.dp(getContext(), 4), dotPaint);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled()) {
            return false;
        }
        int action = event.getActionMasked();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
                dragging = true;
                if (getParent() != null) {
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                updateFromX(event.getX());
                return true;
            case MotionEvent.ACTION_MOVE:
                if (dragging) {
                    updateFromX(event.getX());
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (dragging) {
                    updateFromX(event.getX());
                    dragging = false;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    if (listener != null) {
                        listener.onValueSettled(value);
                    }
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (dragging) {
                    dragging = false;
                    if (getParent() != null) {
                        getParent().requestDisallowInterceptTouchEvent(false);
                    }
                    if (listener != null) {
                        listener.onValueSettled(value);
                    }
                }
                return true;
            default:
                return super.onTouchEvent(event);
        }
    }

    private void updateFromX(float x) {
        int nv = valueFor(x);
        if (nv != value) {
            value = nv;
            invalidate();
            if (listener != null) {
                listener.onValueChanged(value);
            }
        }
    }
}
