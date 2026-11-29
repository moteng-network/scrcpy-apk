package cn.ohmyterm.scrcpy;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;

/** Compact zoom slider drawn in the letterbox around the remote video.
 * Vertical sliders grow upward and horizontal sliders grow to the right. */
final class ZoomSlider extends View {
    interface Listener { void zoomChanged(float progress); }
    private final Paint trackPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint activePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint thumbPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint tickPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint bubblePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bubble = new RectF();
    private final Listener listener;
    private boolean vertical, dragging;
    private float progress, fitProgress = -1f;
    private String label = "";

    ZoomSlider(Context context, Listener listener) {
        super(context);
        this.listener = listener;
        trackPaint.setStyle(Paint.Style.STROKE); trackPaint.setStrokeCap(Paint.Cap.ROUND);
        trackPaint.setStrokeWidth(dp(4)); trackPaint.setColor(0x59ffffff);
        activePaint.setStyle(Paint.Style.STROKE); activePaint.setStrokeCap(Paint.Cap.ROUND);
        activePaint.setStrokeWidth(dp(4)); activePaint.setColor(0xff80e2c3);
        thumbPaint.setStyle(Paint.Style.FILL); thumbPaint.setColor(0xffedf5f7);
        tickPaint.setStyle(Paint.Style.STROKE); tickPaint.setStrokeCap(Paint.Cap.ROUND);
        tickPaint.setStrokeWidth(dp(2)); tickPaint.setColor(0x99ffffff);
        bubblePaint.setStyle(Paint.Style.FILL); bubblePaint.setColor(0xe60d141b);
        textPaint.setColor(0xffedf5f7); textPaint.setTextSize(dp(10)); textPaint.setTextAlign(Paint.Align.CENTER);
    }
    private float dp(float n) { return n * getResources().getDisplayMetrics().density; }
    void setVertical(boolean value) { if (vertical != value) { vertical = value; invalidate(); } }
    void setFitProgress(float value) { fitProgress = value; invalidate(); }
    void setLabel(String value) { label = value == null ? "" : value; invalidate(); }
    float progress() { return progress; }
    boolean isDragging() { return dragging; }
    void setProgress(float value, boolean notify) {
        value = Math.max(0, Math.min(1, value));
        if (value == progress) return;
        progress = value; invalidate(); if (notify) listener.zoomChanged(value);
    }
    @Override protected void onMeasure(int w, int h) {
        setMeasuredDimension(resolveSize(Math.round(dp(56)), w), resolveSize(Math.round(dp(56)), h));
    }
    private float startX() { return dp(10); }
    private float endX() { return getWidth() - dp(10); }
    private float startY() { return dp(10); }
    private float endY() { return getHeight() - dp(10); }
    private float thumbX() { return vertical ? getWidth() / 2f : startX() + (endX() - startX()) * progress; }
    private float thumbY() { return vertical ? endY() - (endY() - startY()) * progress : getHeight() / 2f; }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float sx = startX(), ex = endX(), sy = startY(), ey = endY();
        if (vertical) {
            canvas.drawLine(getWidth() / 2f, sy, getWidth() / 2f, ey, trackPaint);
            canvas.drawLine(getWidth() / 2f, thumbY(), getWidth() / 2f, ey, activePaint);
            float tickY = fitProgress < 0 ? 0 : ey - (ey - sy) * fitProgress;
            if (tickY > 0) canvas.drawLine(getWidth() / 2f - dp(7), tickY, getWidth() / 2f + dp(7), tickY, tickPaint);
        } else {
            canvas.drawLine(sx, getHeight() / 2f, ex, getHeight() / 2f, trackPaint);
            canvas.drawLine(sx, getHeight() / 2f, thumbX(), getHeight() / 2f, activePaint);
            float tickX = fitProgress < 0 ? 0 : sx + (ex - sx) * fitProgress;
            if (fitProgress >= 0) canvas.drawLine(tickX, getHeight() / 2f - dp(7), tickX, getHeight() / 2f + dp(7), tickPaint);
        }
        canvas.drawCircle(thumbX(), thumbY(), dp(7), thumbPaint);
        if (label.isEmpty()) return;
        float textWidth = textPaint.measureText(label), width = textWidth + dp(12), height = dp(18);
        float left, top;
        if (vertical) {
            left = (getWidth() - width) / 2f;
            top = thumbY() - height - dp(7);
            if (top < 0) top = thumbY() + dp(7);
        } else {
            left = thumbX() - width / 2f;
            left = Math.max(0, Math.min(getWidth() - width, left));
            top = (getHeight() - height) / 2f - dp(15);
            if (top < 0) top = dp(1);
        }
        top = Math.max(0, Math.min(getHeight() - height, top));
        bubble.set(left, top, left + width, top + height);
        canvas.drawRoundRect(bubble, height / 2f, height / 2f, bubblePaint);
        Paint.FontMetrics metrics = textPaint.getFontMetrics();
        canvas.drawText(label, bubble.centerX(), bubble.centerY() - (metrics.ascent + metrics.descent) / 2f, textPaint);
    }
    private void fromTouch(MotionEvent event) {
        float value;
        if (vertical) {
            float range = endY() - startY();
            value = range <= 0 ? 0 : (endY() - event.getY()) / range;
        } else {
            float range = endX() - startX();
            value = range <= 0 ? 0 : (event.getX() - startX()) / range;
        }
        setProgress(value, true);
    }
    @Override public boolean onTouchEvent(MotionEvent event) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            dragging = true; getParent().requestDisallowInterceptTouchEvent(true); fromTouch(event); return true;
        }
        if (action == MotionEvent.ACTION_MOVE && dragging) { fromTouch(event); return true; }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            dragging = false;
            if (action == MotionEvent.ACTION_UP) fromTouch(event);
            // Always notify once more so the host can re-place or hide the
            // slider now that the gesture has ended.
            listener.zoomChanged(progress);
            performClick(); invalidate(); return true;
        }
        return super.onTouchEvent(event);
    }
    @Override public boolean performClick() { super.performClick(); return true; }
}
