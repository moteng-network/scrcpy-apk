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
import android.view.GestureDetector;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.TextureView;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;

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
    private static final String PINNED = "controls.map.pinned";
    private static final String SCALE = "controls.map.scale";
    private final SharedPreferences prefs;
    private final int touchSlop;
    private final Listener listener;
    private final FrameLayout panel;
    private final ImageButton handle, pin, collapse;
    private final ImageView dragGrip, resizeGrip;
    private final Preview preview;
    private final GestureDetector outsideTap;
    private final RectF visible = new RectF();
    private boolean expanded = true, available, pinned;
    private int previewWidth, previewHeight;
    private int sourceWidth, sourceHeight;
    private float panelScale, baseScale, scaleLimit;
    private float resizeDownX, resizeDownY, resizeStartScale, resizeWidth, resizeHeight;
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
        pinned = prefs.getBoolean(PINNED, true);
        panelScale = prefs.getFloat(SCALE, 1f);
        outsideTap = new GestureDetector(context, new GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onSingleTapUp(MotionEvent event) {
                collapseOutside(event.getRawX(), event.getRawY());
                return false;
            }
        });
        outsideTap.setIsLongpressEnabled(false);
        outsideTap.setOnDoubleTapListener(null);
        setVisibility(GONE);
        panel = new FrameLayout(context);
        panel.setClickable(true);
        GradientDrawable card = new GradientDrawable();
        card.setColor(PANEL_COLOR);
        card.setCornerRadius(dp(10));
        card.setStroke(dp(1), ACCENT);
        panel.setBackground(card);
        addView(panel);

        LinearLayout stack = new LinearLayout(context);
        stack.setOrientation(LinearLayout.VERTICAL);
        stack.setPadding(dp(4), 0, dp(4), dp(4));
        panel.addView(stack, new FrameLayout.LayoutParams(-1, -2));

        LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        dragGrip = new ImageView(context);
        dragGrip.setId(R.id.zoom_map_drag);
        dragGrip.setImageResource(R.drawable.ic_tray_drag);
        dragGrip.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        dragGrip.setColorFilter(ACCENT);
        dragGrip.setOnTouchListener(this::moveWindow);
        header.addView(dragGrip, new LinearLayout.LayoutParams(0, -1, 1));
        pin = new ImageButton(context);
        pin.setId(R.id.zoom_map_pin);
        pin.setImageResource(R.drawable.ic_tray_pin);
        pin.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        pin.setPadding(dp(9), dp(9), dp(9), dp(9));
        pin.setOnClickListener(view -> {
            pinned = !pinned;
            prefs.edit().putBoolean(PINNED, pinned).apply();
            refreshPin();
        });
        header.addView(pin, new LinearLayout.LayoutParams(dp(28), -1));
        collapse = new ImageButton(context);
        collapse.setId(R.id.zoom_map_collapse);
        collapse.setImageResource(R.drawable.ic_tray_minus);
        collapse.setColorFilter(ACCENT);
        collapse.setBackgroundColor(Color.TRANSPARENT);
        collapse.setOnClickListener(view -> setExpanded(false));
        header.addView(collapse, new LinearLayout.LayoutParams(dp(28), -1));
        stack.addView(header, new LinearLayout.LayoutParams(-1, dp(36)));

        preview = new Preview(context);
        preview.setId(R.id.zoom_map_viewport);
        LinearLayout.LayoutParams previewFrame = new LinearLayout.LayoutParams(0, 0);
        previewFrame.gravity = Gravity.CENTER_HORIZONTAL;
        stack.addView(preview, previewFrame);

        resizeGrip = new ImageView(context);
        resizeGrip.setId(R.id.zoom_map_resize);
        resizeGrip.setImageResource(R.drawable.ic_map_resize);
        resizeGrip.setColorFilter(ACCENT);
        resizeGrip.setOnTouchListener(this::resizeWindow);
        panel.addView(resizeGrip, new FrameLayout.LayoutParams(dp(27), dp(27), Gravity.RIGHT | Gravity.BOTTOM));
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
        dragGrip.setContentDescription(UiText.text(R.string.move_zoom_map));
        resizeGrip.setContentDescription(UiText.text(R.string.resize_zoom_map));
        refreshPin();
        collapse.setContentDescription(UiText.text(R.string.collapse_zoom_map));
        handle.setContentDescription(UiText.text(R.string.expand_zoom_map));
    }

    private void refreshPin() {
        pin.setBackgroundColor(pinned ? 0x30f0c778 : Color.TRANSPARENT);
        pin.setColorFilter(pinned ? ACCENT : 0xffaf9c7d);
        pin.setContentDescription(UiText.text(pinned ? R.string.unpin_zoom_map : R.string.pin_zoom_map));
        pin.setTooltipText(pin.getContentDescription());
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
        sourceWidth = videoWidth;
        sourceHeight = videoHeight;
        baseScale = Math.min(Math.min(dp(138), viewportWidth * .34f) / videoWidth,
                Math.min(dp(144), Math.max(dp(48), viewportHeight * .36f - dp(36))) / videoHeight);
        scaleLimit = Math.min(2f, Math.min(Math.max(1, viewportWidth - dp(24)) / (videoWidth * baseScale),
                Math.max(1, viewportHeight - dp(56)) / (videoHeight * baseScale)));
        updateSize();
        String label = UiText.text(R.string.zoom_map_viewport) + " " +
                Math.round(visible.centerX() * 100) + "," + Math.round(visible.centerY() * 100);
        if (!label.contentEquals(preview.getContentDescription() == null ? "" : preview.getContentDescription())) {
            preview.setContentDescription(label);
        }
        preview.invalidate();
        if (preview.image == null) capture(texture);
    }

    private void updateSize() {
        float scale = baseScale * Math.min(panelScale, scaleLimit);
        int width = Math.max(1, Math.round(sourceWidth * scale));
        int height = Math.max(1, Math.round(sourceHeight * scale));
        if (width == previewWidth && height == previewHeight) return;
        previewWidth = width;
        previewHeight = height;
        ViewGroup.LayoutParams frame = preview.getLayoutParams();
        frame.width = width;
        frame.height = height;
        preview.setLayoutParams(frame);
        panel.setLayoutParams(new LayoutParams(Math.max(dp(88), width + dp(8)), -2));
        preview.invalidate();
    }

    void capture(TextureView source) {
        texture = source;
        long now = SystemClock.uptimeMillis();
        if (!available || !expanded || source == null || !source.isAvailable() ||
                previewWidth <= 0 || now - lastCapture < 125) return;
        lastCapture = now;
        if (preview.image == null || preview.image.getWidth() != previewWidth || preview.image.getHeight() != previewHeight) {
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

    void observeTouch(MotionEvent event) {
        if (available && isShown()) outsideTap.onTouchEvent(event);
    }

    private void collapseOutside(float rawX, float rawY) {
        if (pinned || !expanded || !available || !isShown()) return;
        int[] origin = new int[2];
        panel.getLocationOnScreen(origin);
        if (rawX < origin[0] || rawX >= origin[0] + panel.getWidth() ||
                rawY < origin[1] || rawY >= origin[1] + panel.getHeight()) {
            setExpanded(false);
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

    private boolean resizeWindow(View view, MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                resizeDownX = event.getRawX();
                resizeDownY = event.getRawY();
                resizeStartScale = Math.min(panelScale, scaleLimit);
                resizeWidth = previewWidth;
                resizeHeight = previewHeight;
                getParent().requestDisallowInterceptTouchEvent(true);
                return true;
            case MotionEvent.ACTION_MOVE:
            case MotionEvent.ACTION_UP:
                float dx = event.getRawX() - resizeDownX;
                float dy = event.getRawY() - resizeDownY;
                float projection = (dx * resizeWidth + dy * resizeHeight) /
                        (resizeWidth * resizeWidth + resizeHeight * resizeHeight);
                panelScale = Math.min(scaleLimit, Math.max(.65f, resizeStartScale * (1 + projection)));
                updateSize();
                capture(texture);
                if (event.getActionMasked() == MotionEvent.ACTION_MOVE) return true;
                // Save the last position even if the final pointer sample arrives on UP.
                prefs.edit().putFloat(SCALE, panelScale).apply();
                return true;
            case MotionEvent.ACTION_CANCEL:
                prefs.edit().putFloat(SCALE, panelScale).apply();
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
