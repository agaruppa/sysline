package com.minis.sysline;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

/** M3-подобный сегментированный переключатель (pill): текст или иконки в 3 сегментах. */
public class SegmentedControl extends View {

    public interface Listener {
        void onSelected(int index);
    }

    private String[] labels;
    private int[] icons;
    private int count = 0;
    private int selected = 0;
    private Listener listener;

    private final Paint containerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint pillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final TextPaint textPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();

    private int height;
    private int inset;
    private int colContainer;
    private int colStroke;
    private int colSelected;
    private int colLabel;
    private int colLabelSelected;

    public SegmentedControl(Context context) {
        super(context);
        init();
    }

    public SegmentedControl(Context context, AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public SegmentedControl(Context context, AttributeSet attrs, int defStyle) {
        super(context, attrs, defStyle);
        init();
    }

    private void init() {
        height = Ui.dp(getContext(), 44);
        inset = Ui.dp(getContext(), 3);
        colContainer = Ui.color(getContext(), R.color.surface_container_high);
        colStroke = Ui.color(getContext(), R.color.outline_variant);
        colSelected = Ui.color(getContext(), R.color.primary_container);
        colLabel = Ui.color(getContext(), R.color.on_surface_variant);
        colLabelSelected = Ui.color(getContext(), R.color.on_primary_container);
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeWidth(Math.max(1, Ui.dp(getContext(), 1)));
        textPaint.setTextSize(Ui.sp(getContext(), 12));
        textPaint.setTextAlign(Paint.Align.CENTER);
        setClickable(true);
        setFocusable(true);
    }

    void applyTheme(MinisTheme th) {
        colContainer = th.cardAlt;
        colStroke = th.divider;
        colSelected = th.accentSoft;
        colLabel = th.textSecondary;
        colLabelSelected = th.accent;
        invalidate();
    }

    public void setLabels(String[] labels) {
        this.labels = labels;
        this.icons = null;
        this.count = labels == null ? 0 : labels.length;
        requestLayout();
        invalidate();
    }

    public void setIcons(int[] icons) {
        this.icons = icons;
        this.labels = null;
        this.count = icons == null ? 0 : icons.length;
        requestLayout();
        invalidate();
    }

    public void setListener(Listener listener) {
        this.listener = listener;
    }

    public int getSelected() {
        return selected;
    }

    /** Установить выбранный сегмент без уведомления слушателя. */
    public void setSelected(int index, boolean notify) {
        if (index < 0) {
            index = 0;
        }
        if (count > 0 && index >= count) {
            index = count - 1;
        }
        if (selected == index) {
            invalidate();
            return;
        }
        selected = index;
        invalidate();
        if (notify && listener != null) {
            listener.onSelected(selected);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int w = MeasureSpec.getSize(widthMeasureSpec);
        setMeasuredDimension(w, resolveSize(height, heightMeasureSpec));
    }

    private float segmentWidth() {
        int usable = getWidth() - inset * 2 - getPaddingLeft() - getPaddingRight();
        if (count <= 0) {
            return usable;
        }
        return usable / (float) count;
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        if (w <= 0 || h <= 0) {
            return;
        }
        float radius = h / 2f;
        float sw = strokePaint.getStrokeWidth();

        // контейнер
        rect.set(getPaddingLeft() + sw / 2f, sw / 2f, w - getPaddingRight() - sw / 2f, h - sw / 2f);
        containerPaint.setColor(colContainer);
        canvas.drawRoundRect(rect, radius, radius, containerPaint);
        strokePaint.setColor(colStroke);
        canvas.drawRoundRect(rect, radius, radius, strokePaint);

        if (count <= 0) {
            return;
        }
        float segW = segmentWidth();
        float baseX = inset + getPaddingLeft();

        // выбранная «таблетка»
        float selLeft = baseX + selected * segW;
        float selRadius = (h - inset * 2) / 2f;
        rect.set(selLeft + sw, inset + sw, selLeft + segW - sw, h - inset - sw);
        pillPaint.setColor(colSelected);
        canvas.drawRoundRect(rect, selRadius, selRadius, pillPaint);

        float cy = h / 2f;
        for (int i = 0; i < count; i++) {
            float cx = baseX + i * segW + segW / 2f;
            if (labels != null && i < labels.length && labels[i] != null) {
                textPaint.setColor(i == selected ? colLabelSelected : colLabel);
                CharSequence text = TextUtils.ellipsize(labels[i], textPaint,
                        Math.max(0f, segW - Ui.dp(getContext(), 10)), TextUtils.TruncateAt.END);
                float baseline = cy - (textPaint.descent() + textPaint.ascent()) / 2f;
                canvas.drawText(text.toString(), cx, baseline, textPaint);
            } else if (icons != null && i < icons.length) {
                Drawable d = getContext().getResources().getDrawable(icons[i], getContext().getTheme());
                if (d != null) {
                    int size = Ui.dp(getContext(), 22);
                    d.setBounds(Math.round(cx - size / 2f), Math.round(cy - size / 2f),
                            Math.round(cx + size / 2f), Math.round(cy + size / 2f));
                    d.setTint(i == selected ? colLabelSelected : colLabel);
                    d.draw(canvas);
                }
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (!isEnabled() || count <= 0) {
            return false;
        }
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            return true;
        }
        if (action == MotionEvent.ACTION_UP) {
            float segW = segmentWidth();
            if (segW > 0) {
                float x = event.getX() - inset - getPaddingLeft();
                int idx = (int) (x / segW);
                if (idx < 0) {
                    idx = 0;
                }
                if (idx >= count) {
                    idx = count - 1;
                }
                if (idx != selected) {
                    selected = idx;
                    invalidate();
                    if (listener != null) {
                        listener.onSelected(selected);
                    }
                }
            }
            return true;
        }
        return super.onTouchEvent(event);
    }
}
