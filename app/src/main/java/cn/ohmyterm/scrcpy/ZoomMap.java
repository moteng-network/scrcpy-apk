package cn.ohmyterm.scrcpy;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.os.SystemClock;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/** The map reads the uncropped video texture and moves only the local viewport. */
final class ZoomMap extends FrameLayout {
    interface Listener {
        void locate(float x, float y);
        void scale(float factor);
    }

    private static final int ACCENT = 0xfff0c778;
    private static final int PANEL_COLOR = 0xf023201b;
    private static final String HANDLE_RIGHT = "controls.map.right";
    private static final String HANDLE_HEIGHT = "controls.map.handleY";
    private final SharedPreferences prefs;
    private final int touchSlop;
    private final Listener listener;
    private final LinearLayout panel;
    private final ImageButton handle, collapse;
    private final TextView title;
    private final Preview preview;
    private final RectF visible = new RectF();
    private boolean expanded = true, available;
    private int previewWidth, previewHeight;
    private boolean handleOnRight, draggingHandle;
    private float handleHeight, handleDownX, handleDownY, handleStartY;
    private float positionX = 0, positionY = 1, downX, downY, startX, startY;
    private long lastCapture = -1000;
    private TextureView texture;

    ZoomMap(Context context, SharedPreferences prefs, Listener listener) {
        super(context);
        this.listener = listener;
        this.prefs = prefs;
        touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
        handleOnRight = prefs.getBoolean(HANDLE_RIGHT, false);
        handleHeight = prefs.getFloat(HANDLE_HEIGHT, 1f);
        setVisibility(GONE);
        panel = new LinearLayout(context);
        panel.setClickable(true);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(4), 0, dp(4), dp(4));
        GradientDrawable card = new GradientDrawable();
        card.setColor(PANEL_COLOR);
        card.setCornerRadius(dp(10));
        card.setStroke(dp(1), ACCENT);
        panel.setBackground(card);
        addView(panel);

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        title = new TextView(context);
        title.setId(R.id.zoom_map_drag);
        title.setTextColor(ACCENT);
        title.setTextSize(12);
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(dp(6), 0, 0, 0);
        title.setCompoundDrawablesWithIntrinsicBounds(R.drawable.ic_zoom_map, 0, 0, 0);
        title.setCompoundDrawablePadding(dp(4));
        title.setOnTouchListener(this::moveWindow);
        header.addView(title, new LinearLayout.LayoutParams(0, -1, 1));
        collapse = new ImageButton(context);
        collapse.setId(R.id.zoom_map_collapse);
        collapse.setImageResource(R.drawable.ic_tray_minus);
        collapse.setColorFilter(ACCENT);
        collapse.setBackgroundColor(Color.TRANSPARENT);
        collapse.setOnClickListener(view -> setExpanded(false));
        header.addView(collapse, new LinearLayout.LayoutParams(dp(36), -1));
        panel.addView(header, new LinearLayout.LayoutParams(-1, dp(36)));

        preview = new Preview(context);
        preview.setId(R.id.zoom_map_viewport);
        panel.addView(preview, new LinearLayout.LayoutParams(-1, 0));
        handle = new ImageButton(context);
        handle.setId(R.id.zoom_map_expand);
        handle.setImageResource(R.drawable.ic_zoom_map);
        handle.setColorFilter(ACCENT);
        handle.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        refreshHandleShape();
        handle.setOnClickListener(view -> setExpanded(true));
        handle.setOnTouchListener(this::moveHandle);
        addView(handle, new LayoutParams(dp(QuickActionTray.HANDLE_TOUCH_DP), dp(44), Gravity.LEFT | Gravity.TOP));
        handle.setVisibility(GONE);
        refreshLabels();
    }

    void refreshLabels() {
        title.setText(UiText.text(R.string.zoom_map));
        title.setContentDescription(UiText.text(R.string.move_zoom_map));
        collapse.setContentDescription(UiText.text(R.string.collapse_zoom_map));
        handle.setContentDescription(UiText.text(R.string.expand_zoom_map));
    }

    private int dp(float n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    void update(Rect content, int videoWidth, int videoHeight, int viewportWidth, int viewportHeight, boolean fullScreen) {
        boolean overflowing = content.width() > viewportWidth + 1 || content.height() > viewportHeight + 1;
        if (!overflowing && fullScreen) setExpanded(true);
        available = fullScreen && overflowing && viewportWidth > 0 && viewportHeight > 0 && videoWidth > 0 && videoHeight > 0;
        setVisibility(available ? VISIBLE : GONE);
        if (!available) {
            preview.image = null;
            lastCapture = -1000;
            return;
        }
        visible.set(Math.max(0, -content.left / (float) content.width()),
                Math.max(0, -content.top / (float) content.height()),
                Math.min(1, (viewportWidth - content.left) / (float) content.width()),
                Math.min(1, (viewportHeight - content.top) / (float) content.height()));
        float scale = Math.min(Math.min(dp(138), viewportWidth * .34f) / videoWidth,
                Math.min(dp(144), Math.max(dp(48), viewportHeight * .36f - dp(36))) / videoHeight);
        int newWidth = Math.max(1, Math.round(videoWidth * scale));
        int newHeight = Math.max(1, Math.round(videoHeight * scale));
        if (newWidth != previewWidth || newHeight != previewHeight) {
            previewWidth = newWidth;
            previewHeight = newHeight;
            preview.getLayoutParams().height = previewHeight;
            preview.requestLayout();
            panel.setLayoutParams(new LayoutParams(Math.max(dp(106), previewWidth + dp(8)), -2));
            preview.image = null;
            lastCapture = -1000;
        }
        String label = UiText.text(R.string.zoom_map_viewport) + " " +
                Math.round(visible.centerX() * 100) + "," + Math.round(visible.centerY() * 100);
        if (!label.contentEquals(preview.getContentDescription() == null ? "" : preview.getContentDescription())) {
            preview.setContentDescription(label);
        }
        preview.invalidate();
        if (preview.image == null) capture(texture);
    }

    void capture(TextureView source) {
        texture = source;
        long now = SystemClock.uptimeMillis();
        if (!available || !expanded || source == null || !source.isAvailable() ||
                previewWidth <= 0 || now - lastCapture < 125) return;
        lastCapture = now;
        if (preview.image == null) {
            preview.image = Bitmap.createBitmap(previewWidth, previewHeight, Bitmap.Config.ARGB_8888);
        }
        if (source.getBitmap(preview.image) != null) preview.invalidate();
    }

    private void setExpanded(boolean value) {
        if (expanded == value) return;
        expanded = value;
        panel.setVisibility(value ? VISIBLE : GONE);
        handle.setVisibility(value ? GONE : VISIBLE);
        if (value) {
            lastCapture = -1000;
            capture(texture);
        } else {
            preview.image = null;
        }
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        positionPanel(positionX * travelX(), positionY * travelY());
        if (!draggingHandle) positionHandle(handleHeight * handleTravel());
    }

    private void refreshHandleShape() {
        float radius = dp(10);
        GradientDrawable tab = new GradientDrawable();
        tab.setColor(PANEL_COLOR);
        tab.setStroke(dp(1), ACCENT);
        tab.setCornerRadii(handleOnRight
                ? new float[]{radius, radius, 0, 0, 0, 0, radius, radius}
                : new float[]{0, 0, radius, radius, radius, radius, 0, 0});
        int inset = dp(QuickActionTray.HANDLE_TOUCH_DP - QuickActionTray.HANDLE_VISIBLE_DP);
        int left = handleOnRight ? inset : 0;
        int right = handleOnRight ? 0 : inset;
        handle.setBackground(new InsetDrawable(tab, left, 0, right, 0));
        handle.setPadding(left + dp(2), 0, right + dp(2), 0);
    }

    private float handleTravel() {
        return Math.max(0, getHeight() - handle.getHeight());
    }

    private void positionHandle(float top) {
        handle.setTranslationX(handleOnRight ? Math.max(0, getWidth() - handle.getWidth()) : 0);
        handle.setTranslationY(Math.max(0, Math.min(handleTravel(), top)));
    }

    private void trackHandle(MotionEvent event) {
        int[] origin = new int[2];
        getLocationOnScreen(origin);
        float x = event.getRawX() - origin[0];
        // Keep the current side until the finger crosses the middle band, like the tray.
        boolean right = handleOnRight ? x >= getWidth() * .35f : x > getWidth() * .65f;
        if (right != handleOnRight) {
            handleOnRight = right;
            refreshHandleShape();
        }
        positionHandle(handleStartY + event.getRawY() - handleDownY);
    }

    private void saveHandle() {
        if (handleTravel() > 0) handleHeight = handle.getTranslationY() / handleTravel();
        prefs.edit().putBoolean(HANDLE_RIGHT, handleOnRight).putFloat(HANDLE_HEIGHT, handleHeight).apply();
    }

    private boolean moveHandle(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                handleDownX = event.getRawX();
                handleDownY = event.getRawY();
                handleStartY = handle.getTranslationY();
                draggingHandle = false;
                return true;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                if (!draggingHandle && Math.hypot(event.getRawX() - handleDownX,
                        event.getRawY() - handleDownY) > touchSlop) {
                    draggingHandle = true;
                    getParent().requestDisallowInterceptTouchEvent(true);
                }
                if (draggingHandle) trackHandle(event);
                if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                    if (draggingHandle) saveHandle();
                    else view.performClick();
                    draggingHandle = false;
                }
                return true;
            case MotionEvent.ACTION_CANCEL:
                if (draggingHandle) saveHandle();
                draggingHandle = false;
                return true;
            default:
                return true;
        }
    }

    private float travelX() { return Math.max(0, getWidth() - panel.getWidth() - dp(16)); }
    private float travelY() { return Math.max(0, getHeight() - panel.getHeight() - dp(16)); }

    private void positionPanel(float x, float y) {
        panel.setTranslationX(dp(8) + Math.max(0, Math.min(travelX(), x)));
        panel.setTranslationY(dp(8) + Math.max(0, Math.min(travelY(), y)));
    }

    private boolean moveWindow(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                downX = event.getRawX();
                downY = event.getRawY();
                startX = panel.getTranslationX() - dp(8);
                startY = panel.getTranslationY() - dp(8);
                return true;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                positionPanel(startX + event.getRawX() - downX, startY + event.getRawY() - downY);
                if (travelX() > 0) positionX = (panel.getTranslationX() - dp(8)) / travelX();
                if (travelY() > 0) positionY = (panel.getTranslationY() - dp(8)) / travelY();
                return true;
            default:
                return true;
        }
    }

    private final class Preview extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF imageBounds = new RectF(), marker = new RectF();
        private final int slop;
        private Bitmap image;
        private float startX, startY, offsetX, offsetY, span;
        private boolean dragged, pinched;

        Preview(Context context) {
            super(context);
            slop = ViewConfiguration.get(context).getScaledTouchSlop();
            setClickable(true);
        }

        private void geometry() {
            float left = (getWidth() - previewWidth) / 2f;
            imageBounds.set(left, 0, left + previewWidth, previewHeight);
            marker.set(left + visible.left * previewWidth, visible.top * previewHeight,
                    left + visible.right * previewWidth, visible.bottom * previewHeight);
        }

        @Override protected void onDraw(Canvas canvas) {
            geometry();
            canvas.drawColor(Color.BLACK);
            if (image != null) canvas.drawBitmap(image, null, imageBounds, paint);
            marker.inset(dp(1), dp(1));
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xff17140e);
            paint.setStrokeWidth(dp(4));
            canvas.drawRect(marker, paint);
            paint.setColor(ACCENT);
            paint.setStrokeWidth(dp(2));
            canvas.drawRect(marker, paint);
            paint.setStyle(Paint.Style.FILL);
        }

        private void locate(float x, float y) {
            listener.locate((x - imageBounds.left - offsetX) / previewWidth,
                    (y - offsetY) / previewHeight);
        }

        private float span(MotionEvent event) {
            return (float) Math.hypot(event.getX(1) - event.getX(0), event.getY(1) - event.getY(0));
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX(), y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    geometry();
                    startX = x;
                    startY = y;
                    dragged = pinched = false;
                    boolean inside = marker.contains(x, y);
                    offsetX = inside ? x - marker.centerX() : 0;
                    offsetY = inside ? y - marker.centerY() : 0;
                    break;
                case MotionEvent.ACTION_POINTER_DOWN:
                    pinched = true;
                    if (event.getPointerCount() == 2) span = span(event);
                    break;
                case MotionEvent.ACTION_POINTER_UP:
                    if (event.getPointerCount() == 3) {
                        int first = event.getActionIndex() == 0 ? 1 : 0;
                        int second = event.getActionIndex() == 2 ? 1 : 2;
                        span = (float) Math.hypot(event.getX(second) - event.getX(first),
                                event.getY(second) - event.getY(first));
                    }
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (pinched && event.getPointerCount() == 2) {
                        float next = span(event);
                        if (span > dp(4) && next > dp(4)) listener.scale(next / span);
                        span = next;
                    } else if (!pinched && (dragged || Math.hypot(x - startX, y - startY) > slop)) {
                        dragged = true;
                        locate(x, y);
                    }
                    break;
                case MotionEvent.ACTION_UP:
                    if (!pinched) {
                        if (!dragged) offsetX = offsetY = 0;
                        locate(x, y);
                        performClick();
                    }
                    break;
                default:
                    break;
            }
            return true;
        }

        @Override public boolean performClick() { return super.performClick(); }
    }
}
