package com.limelight.binding.input.banner_controls;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.util.SparseBooleanArray;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Full-screen unified on-screen controls overlay and live visual editor canvas.
 * Supports unbuffered touch dispatch, multi-touch with independent pass-through pointer synthesis
 * for empty-area camera/mouse control, swipeable button chaining, and long-press live inspection.
 */
public class BannerControlsView extends View {
    public interface OnEditorElementSettingsRequested {
        void onSettingsRequested(BannerControlElement element);
    }

    public interface EmptyAreaTouchListener {
        boolean onUnhandledTouchEvent(MotionEvent event);
    }

    public static final float DEFAULT_OVERLAY_OPACITY = 0.75f;
    private static final long EDITOR_SETTINGS_LONG_PRESS_MS = 500L;
    private static final long AUTO_HIDE_TIMEOUT_MS = 5000L;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Point cursor = new Point();
    private final Bitmap[] icons = new Bitmap[128];
    private final Handler mainHandler = new Handler(Looper.getMainLooper());

    private BannerControlsProfile profile;
    private BannerInputDispatcher dispatcher;
    private EmptyAreaTouchListener emptyAreaTouchListener;

    private boolean editMode = false;
    private boolean showTouchscreenControls = true;
    private boolean autoHiddenByTimeout = false;
    private boolean autoHideTimeoutEnabled = false;
    private boolean hapticsEnabled = true;
    private boolean readyToDraw = false;
    private boolean moveCursor = false;
    private int snappingSize = 10;
    private float offsetX;
    private float offsetY;
    private float overlayOpacity = DEFAULT_OVERLAY_OPACITY;
    private VisualStyle visualStyle = VisualStyle.GAMEHUB;
    private int themeAccentArgb = BannerControlsProfile.DEFAULT_ACCENT_COLOR;

    private boolean swipeButtonsEnabled = true;
    private boolean swipeDpadEnabled = false;
    private boolean swipeSticksEnabled = false;

    private BannerControlElement selectedElement;
    private BannerControlElement expandedElement;
    private final SparseBooleanArray swallowedExpandablePointers = new SparseBooleanArray();

    // Ordered list of active pointerIds currently routed to empty-space camera/mouse touch
    private final ArrayList<Integer> passThroughPointers = new ArrayList<>();
    private long passThroughDownTime = 0L;

    // Long-press editor inspection
    private int editorLongPressTouchSlop;
    private BannerControlElement editorLongPressElement;
    private float editorLongPressDownX;
    private float editorLongPressDownY;
    private long editorLongPressDownTimeMs;
    private boolean editorLongPressTriggered = false;

    private OnEditorElementSettingsRequested onEditorElementSettingsRequested;
    private Runnable onEditStartListener;
    private Runnable onEditEndListener;
    private Runnable onEditSelectionChangedListener;
    private Runnable onEditBackgroundTapListener;
    private Runnable onVirtualGamepadLoadedListener;

    private final Runnable hideTimeoutRunnable = () -> {
        if (!editMode && autoHideTimeoutEnabled) {
            autoHiddenByTimeout = true;
            invalidate();
        }
    };

    private final Runnable editorLongPressRunnable = () -> {
        BannerControlElement element = editorLongPressElement;
        if (!editMode || editorLongPressTriggered || element == null) return;
        editorLongPressTriggered = true;
        if (onEditorElementSettingsRequested != null) {
            onEditorElementSettingsRequested.onSettingsRequested(element);
        }
        invalidate();
    };

    public BannerControlsView(Context context) {
        super(context);
        setClickable(true);
        setFocusable(false);
        setFocusableInTouchMode(false);
        setBackgroundColor(Color.TRANSPARENT);
        setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        editorLongPressTouchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
    }

    public void setDispatcher(BannerInputDispatcher dispatcher) {
        this.dispatcher = dispatcher;
        if (dispatcher != null && profile != null) {
            dispatcher.setCursorSpeed(profile.getCursorSpeed());
        }
    }

    public BannerInputDispatcher getDispatcher() { return dispatcher; }

    public void setEmptyAreaTouchListener(EmptyAreaTouchListener listener) {
        this.emptyAreaTouchListener = listener;
    }

    public void setOnEditorElementSettingsRequested(OnEditorElementSettingsRequested listener) {
        this.onEditorElementSettingsRequested = listener;
    }

    public void setOnEditStartListener(Runnable listener) { this.onEditStartListener = listener; }
    public void setOnEditEndListener(Runnable listener) { this.onEditEndListener = listener; }
    public void setOnEditSelectionChangedListener(Runnable listener) { this.onEditSelectionChangedListener = listener; }
    public void setOnEditBackgroundTapListener(Runnable listener) { this.onEditBackgroundTapListener = listener; }
    public void setOnVirtualGamepadLoadedListener(Runnable listener) { this.onVirtualGamepadLoadedListener = listener; }

    public Paint getPaint() { return paint; }
    public int getSnappingSize() { return snappingSize; }
    public int getMaxWidth() { return Math.max(1, (int) Mathf.roundTo(getWidth(), snappingSize)); }
    public int getMaxHeight() { return Math.max(1, (int) Mathf.roundTo(getHeight(), snappingSize)); }

    public float getOverlayOpacity() { return overlayOpacity; }
    public void setOverlayOpacity(float opacity) {
        this.overlayOpacity = Mathf.clamp(opacity, 0.05f, 1.0f);
        invalidate();
    }

    public VisualStyle getVisualStyle() { return visualStyle; }
    public void setVisualStyle(VisualStyle style) {
        this.visualStyle = style != null ? style : VisualStyle.GAMEHUB;
        invalidate();
    }

    public boolean isEditMode() { return editMode; }

    public void setEditMode(boolean editMode) {
        if (this.editMode == editMode) return;
        releaseAllInputs();
        cancelEditorLongPress();
        mainHandler.removeCallbacks(hideTimeoutRunnable);
        autoHiddenByTimeout = false;
        this.editMode = editMode;
        if (editMode && getWidth() > 0 && getHeight() > 0) {
            cursor.set(getMaxWidth() / 2, getMaxHeight() / 2);
        }
        invalidate();
    }

    public boolean isShowTouchscreenControls() { return showTouchscreenControls; }

    public void setShowTouchscreenControls(boolean show) {
        if (this.showTouchscreenControls && !show) {
            releaseAllInputs();
        }
        this.showTouchscreenControls = show;
        autoHiddenByTimeout = false;
        setVisibility(show ? VISIBLE : GONE);
        invalidate();
    }

    public boolean isHapticsEnabled() { return hapticsEnabled; }
    public void setHapticsEnabled(boolean enabled) { this.hapticsEnabled = enabled; }

    public boolean isAutoHideTimeoutEnabled() { return autoHideTimeoutEnabled; }
    public void setAutoHideTimeoutEnabled(boolean enabled) {
        this.autoHideTimeoutEnabled = enabled;
        mainHandler.removeCallbacks(hideTimeoutRunnable);
        autoHiddenByTimeout = false;
        if (enabled && !editMode) resetAutoHideTimeout();
        invalidate();
    }

    public boolean isSwipeButtonsEnabled() { return swipeButtonsEnabled; }
    public void setSwipeButtonsEnabled(boolean enabled) { this.swipeButtonsEnabled = enabled; }
    public boolean isSwipeDpadEnabled() { return swipeDpadEnabled; }
    public void setSwipeDpadEnabled(boolean enabled) { this.swipeDpadEnabled = enabled; }
    public boolean isSwipeSticksEnabled() { return swipeSticksEnabled; }
    public void setSwipeSticksEnabled(boolean enabled) { this.swipeSticksEnabled = enabled; }

    public void setThemeAccentArgb(int argb) {
        this.themeAccentArgb = 0xFF000000 | (argb & 0x00FFFFFF);
        invalidate();
    }

    public int getAccentColor() {
        if (!editMode && profile != null) {
            if (profile.getThemeColor() != 0 || profile.isCustomAccentEnabled()) {
                return profile.getEffectiveAccentColor();
            }
        }
        if (editMode && profile != null && profile.getThemeColor() != 0) {
            return profile.getEffectiveAccentColor();
        }
        return themeAccentArgb;
    }

    public int getAccentBrightColor() {
        int accent = getAccentColor();
        int r = Math.min(255, Math.round(Color.red(accent) + (255 - Color.red(accent)) * 0.55f));
        int g = Math.min(255, Math.round(Color.green(accent) + (255 - Color.green(accent)) * 0.55f));
        int b = Math.min(255, Math.round(Color.blue(accent) + (255 - Color.blue(accent)) * 0.55f));
        return Color.argb(255, r, g, b);
    }

    public synchronized BannerControlsProfile getProfile() {
        return profile;
    }

    public synchronized void setProfile(BannerControlsProfile profile) {
        releaseAllInputs();
        this.profile = profile;
        if (profile != null) {
            if (dispatcher != null) dispatcher.setCursorSpeed(profile.getCursorSpeed());
            if (!profile.isElementsLoaded() && getWidth() > 0 && getHeight() > 0 && snappingSize > 0) {
                profile.loadElements(this);
                if (onVirtualGamepadLoadedListener != null) post(onVirtualGamepadLoadedListener);
            }
            deselectAllElements();
        }
        invalidate();
    }

    public BannerControlElement getSelectedElement() {
        return selectedElement;
    }

    public void selectElementAt(BannerControlElement element) {
        selectElement(element);
    }

    private synchronized void deselectAllElements() {
        selectedElement = null;
        if (profile != null) {
            for (BannerControlElement el : profile.getElements()) el.setSelected(false);
        }
    }

    private void selectElement(BannerControlElement element) {
        deselectAllElements();
        if (element != null) {
            selectedElement = element;
            selectedElement.setSelected(true);
        }
        invalidate();
        if (editMode && onEditSelectionChangedListener != null) {
            onEditSelectionChangedListener.run();
        }
    }

    public synchronized boolean addElement(BannerControlElement.Type type) {
        if (!editMode || profile == null) return false;
        if (onEditStartListener != null) onEditStartListener.run();
        BannerControlElement element = new BannerControlElement(this);
        element.setType(type);
        int cx = cursor.x > 0 ? cursor.x : getMaxWidth() / 2;
        int cy = cursor.y > 0 ? cursor.y : getMaxHeight() / 2;
        element.setPosition(cx, cy);
        profile.addElement(element);
        profile.save();
        selectElement(element);
        if (onEditEndListener != null) onEditEndListener.run();
        return true;
    }

    public synchronized boolean removeElement() {
        if (!editMode || selectedElement == null || profile == null) return false;
        if (onEditStartListener != null) onEditStartListener.run();
        profile.removeElement(selectedElement);
        selectedElement = null;
        profile.save();
        invalidate();
        if (onEditEndListener != null) onEditEndListener.run();
        return true;
    }

    @Override
    protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) {
            snappingSize = Math.max(4, w / 100);
            if (cursor.x == 0 && cursor.y == 0) {
                cursor.set(getMaxWidth() / 2, getMaxHeight() / 2);
            }
            if (profile != null) profile.invalidateElements();
            invalidate();
        }
    }

    @Override
    protected synchronized void onDraw(Canvas canvas) {
        int width = getWidth();
        int height = getHeight();
        if (width == 0 || height == 0) {
            readyToDraw = false;
            return;
        }
        snappingSize = Math.max(4, width / 100);
        readyToDraw = true;

        if (editMode) {
            canvas.drawColor(Color.argb(120, 0, 0, 0));
            drawGrid(canvas);
            drawCursor(canvas);
        }

        if (profile != null && showTouchscreenControls && (!autoHiddenByTimeout || editMode)) {
            if (!profile.isElementsLoaded()) {
                profile.loadElements(this);
                if (onVirtualGamepadLoadedListener != null) post(onVirtualGamepadLoadedListener);
            }
            for (BannerControlElement element : profile.getElements()) {
                if (isElementHiddenByGroup(element)) continue;
                element.draw(canvas);
            }
            if (expandedElement != null && isElementHiddenByGroup(expandedElement)) {
                expandedElement.setExpanded(false);
                expandedElement = null;
            }
            BannerControlElement expandedOverlay = expandedElement != null ? expandedElement : selectedElement;
            if (expandedOverlay != null && !isElementHiddenByGroup(expandedOverlay)) {
                expandedOverlay.drawExpandedChildren(canvas);
            }
            if (editMode && selectedElement != null && !isElementHiddenByGroup(selectedElement)) {
                selectedElement.drawEditorSelectionBorder(canvas);
            }
        }

        if (editMode && editorLongPressElement != null && !editorLongPressTriggered) {
            drawEditorLongPressPreview(canvas);
            postInvalidateOnAnimation();
        }

        super.onDraw(canvas);
    }

    private void drawGrid(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1f, snappingSize * 0.08f));
        paint.setAntiAlias(false);
        paint.setColor(Color.argb(85, 255, 255, 255));

        int width = getMaxWidth();
        int height = getMaxHeight();
        for (int i = 0; i <= width; i += snappingSize) {
            canvas.drawLine(i, 0, i, height, paint);
        }
        for (int j = 0; j <= height; j += snappingSize) {
            canvas.drawLine(0, j, width, j, paint);
        }

        float cx = Mathf.roundTo(width * 0.5f, snappingSize);
        float cy = Mathf.roundTo(height * 0.5f, snappingSize);
        paint.setColor(Color.argb(135, 79, 195, 247));
        for (int i = 0; i < height; i += snappingSize * 2) {
            canvas.drawLine(cx, i, cx, i + snappingSize, paint);
        }
        for (int i = 0; i < width; i += snappingSize * 2) {
            canvas.drawLine(i, cy, i + snappingSize, cy, paint);
        }
        paint.setAntiAlias(true);
    }

    private void drawCursor(Canvas canvas) {
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(1.5f, snappingSize * 0.10f));
        paint.setColor(0xFFE53935);
        paint.setAntiAlias(false);
        canvas.drawLine(0, cursor.y, getMaxWidth(), cursor.y, paint);
        canvas.drawLine(cursor.x, 0, cursor.x, getMaxHeight(), paint);
        paint.setAntiAlias(true);
    }

    private void drawEditorLongPressPreview(Canvas canvas) {
        if (editorLongPressElement == null) return;
        Rect box = editorLongPressElement.getBoundingBox();
        if (box.isEmpty()) return;

        long elapsedMs = System.currentTimeMillis() - editorLongPressDownTimeMs;
        float progress = Mathf.clamp(elapsedMs / (float) EDITOR_SETTINGS_LONG_PRESS_MS, 0f, 1f);
        float pulse = 0.5f + 0.5f * (float) Math.sin(elapsedMs / 70f);
        float cx = box.centerX();
        float cy = box.centerY();
        float baseRadius = Math.max(box.width(), box.height()) * 0.5f + snappingSize * 0.25f;

        paint.setAntiAlias(true);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(Math.max(3f, snappingSize * 0.22f));
        paint.setColor(Color.argb((int) (100 + 120 * pulse), 79, 195, 247));
        canvas.drawCircle(cx, cy, baseRadius + snappingSize * (0.2f + 0.2f * progress), paint);
    }

    private void startEditorLongPress(BannerControlElement element, float x, float y) {
        cancelEditorLongPress();
        editorLongPressElement = element;
        editorLongPressDownX = x;
        editorLongPressDownY = y;
        editorLongPressDownTimeMs = System.currentTimeMillis();
        editorLongPressTriggered = false;
        removeCallbacks(editorLongPressRunnable);
        postDelayed(editorLongPressRunnable, EDITOR_SETTINGS_LONG_PRESS_MS);
        invalidate();
    }

    private void cancelEditorLongPress() {
        removeCallbacks(editorLongPressRunnable);
        editorLongPressElement = null;
        editorLongPressDownX = 0f;
        editorLongPressDownY = 0f;
        editorLongPressDownTimeMs = 0L;
        invalidate();
    }

    private boolean isElementHiddenByGroup(BannerControlElement element) {
        return element != null && element.isInGroup() && profile != null && !profile.isGroupVisible(element.getGroupId());
    }

    private synchronized BannerControlElement intersectElement(float x, float y) {
        if (profile == null) return null;
        List<BannerControlElement> elements = profile.getElements();
        for (int i = elements.size() - 1; i >= 0; i--) {
            BannerControlElement element = elements.get(i);
            if (isElementHiddenByGroup(element)) continue;
            if (element.containsPoint(x, y)) return element;
        }
        return null;
    }

    private int[] clampDragDelta(List<BannerControlElement> elements, int dx, int dy) {
        if (elements == null || elements.isEmpty()) return new int[]{0, 0};
        int minDx = Integer.MIN_VALUE, maxDx = Integer.MAX_VALUE;
        int minDy = Integer.MIN_VALUE, maxDy = Integer.MAX_VALUE;
        int maxWidth = Math.max(0, getMaxWidth());
        int maxHeight = Math.max(0, getMaxHeight());
        for (BannerControlElement element : elements) {
            if (element == null) continue;
            Rect box = element.getBoundingBox();
            minDx = Math.max(minDx, -box.left);
            maxDx = Math.min(maxDx, maxWidth - box.right);
            minDy = Math.max(minDy, -box.top);
            maxDy = Math.min(maxDy, maxHeight - box.bottom);
        }
        if (minDx > maxDx) { minDx = 0; maxDx = 0; }
        if (minDy > maxDy) { minDy = 0; maxDy = 0; }
        return new int[]{Mathf.clamp(dx, minDx, maxDx), Mathf.clamp(dy, minDy, maxDy)};
    }

    private void setCursorClamped(float x, float y) {
        int sx = (int) Mathf.roundTo(x, snappingSize);
        int sy = (int) Mathf.roundTo(y, snappingSize);
        cursor.set(Mathf.clamp(sx, 0, getMaxWidth()), Mathf.clamp(sy, 0, getMaxHeight()));
    }

    @SuppressLint("ClickableViewAccessibility")
    @Override
    public boolean onTouchEvent(MotionEvent event) {
        if (editMode && readyToDraw) {
            return handleEditorTouchEvent(event);
        }

        if (!showTouchscreenControls || profile == null) {
            return forwardFullPassThrough(event);
        }

        boolean wasHidden = autoHiddenByTimeout;
        resetAutoHideTimeout();
        if (wasHidden) {
            autoHiddenByTimeout = false;
            invalidate();
        }

        if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
            requestUnbufferedDispatch(event);
        }

        int actionMasked = event.getActionMasked();
        int actionIndex = event.getActionIndex();
        int pointerId = event.getPointerId(actionIndex);

        switch (actionMasked) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN: {
                float x = event.getX(actionIndex);
                float y = event.getY(actionIndex);
                swallowedExpandablePointers.delete(pointerId);
                boolean handled = false;
                boolean dismissedExpandable = false;

                if (expandedElement != null) {
                    if (isElementHiddenByGroup(expandedElement)) {
                        expandedElement.setExpanded(false);
                        expandedElement = null;
                    } else if (expandedElement.containsPoint(x, y)) {
                        int activePid = expandedElement.getActiveExpandablePointerId();
                        if (activePid >= 0) swallowedExpandablePointers.put(activePid, true);
                        expandedElement.setExpanded(false);
                        expandedElement = null;
                        swallowedExpandablePointers.put(pointerId, true);
                        handled = true;
                    } else {
                        int childIdx = expandedElement.getExpandableChildIndex(x, y);
                        if (childIdx >= 0) {
                            handled = expandedElement.handleExpandableChildDown(pointerId, x, y);
                            if (!handled) swallowedExpandablePointers.put(pointerId, true);
                            handled = true;
                        } else {
                            int activePid = expandedElement.getActiveExpandablePointerId();
                            if (activePid >= 0) swallowedExpandablePointers.put(activePid, true);
                            expandedElement.setExpanded(false);
                            expandedElement = null;
                            dismissedExpandable = true;
                        }
                    }
                }

                if (!handled) {
                    List<BannerControlElement> elements = profile.getElements();
                    for (int i = elements.size() - 1; i >= 0; i--) {
                        BannerControlElement element = elements.get(i);
                        if (isElementHiddenByGroup(element)) continue;
                        if (element.getType() == BannerControlElement.Type.EXPANDABLE_BUTTON
                                && element.containsPoint(x, y)) {
                            expandedElement = element;
                            element.setExpanded(true);
                            swallowedExpandablePointers.put(pointerId, true);
                            handled = true;
                        } else if (element.handleTouchDown(pointerId, x, y)) {
                            handled = true;
                        }
                        if (handled) {
                            performTouchHaptic();
                            break;
                        }
                    }
                }

                if (!handled && dismissedExpandable) {
                    swallowedExpandablePointers.put(pointerId, true);
                } else if (!handled) {
                    addPassThroughPointer(event, pointerId);
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                for (int i = 0; i < event.getPointerCount(); i++) {
                    int pid = event.getPointerId(i);
                    float x = event.getX(i);
                    float y = event.getY(i);
                    if (swallowedExpandablePointers.get(pid)) continue;
                    if (expandedElement != null && expandedElement.handleExpandableChildMove(pid)) continue;

                    BannerControlElement owner = findCapturingElement(pid);
                    boolean handled = false;

                    if (swipeDpadEnabled && owner != null
                            && owner.getType() == BannerControlElement.Type.D_PAD
                            && owner.isSwipeTarget() && owner.isCapturing(pid)
                            && !owner.containsPoint(x, y)) {
                        BannerControlElement target = findSwipeTargetAt(pid, x, y, owner);
                        if (target != null) {
                            owner.handleTouchUp(pid);
                            handled = true;
                            performTouchHaptic();
                        }
                    }

                    if (!handled) {
                        for (BannerControlElement element : profile.getElements()) {
                            if (isElementHiddenByGroup(element)) continue;
                            if (element.handleTouchMove(pid, x, y)) {
                                handled = true;
                                break;
                            }
                        }
                    }

                    boolean ownerReleasedButton = owner != null
                            && owner.getType() == BannerControlElement.Type.BUTTON
                            && !owner.isCapturing(pid);
                    boolean pointerFree = !handled && findCapturingElement(pid) == null;
                    if (ownerReleasedButton || pointerFree) {
                        BannerControlElement target = findSwipeTargetAt(pid, x, y, owner);
                        if (target != null) {
                            detachPassThroughPointer(event, pid);
                            performTouchHaptic();
                            handled = true;
                        }
                    }
                    if (swipeSticksEnabled && !handled && pointerFree) {
                        if (engageStickAt(pid, x, y) != null) {
                            detachPassThroughPointer(event, pid);
                        }
                    }
                }
                dispatchPassThroughMove(event);
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP: {
                if (passThroughPointers.contains(pointerId)) {
                    removePassThroughPointer(event, pointerId);
                } else if (swallowedExpandablePointers.get(pointerId)) {
                    swallowedExpandablePointers.delete(pointerId);
                } else {
                    boolean handled = expandedElement != null && expandedElement.handleExpandableChildUp(pointerId);
                    if (!handled) {
                        for (BannerControlElement element : profile.getElements()) {
                            if (isElementHiddenByGroup(element)) continue;
                            if (element.handleTouchUp(pointerId)) {
                                break;
                            }
                        }
                    }
                }
                break;
            }
            case MotionEvent.ACTION_CANCEL:
                cancelAllPassThroughPointers(event);
                releaseActiveControls();
                break;
        }
        return true;
    }

    private boolean handleEditorTouchEvent(MotionEvent event) {
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN: {
                float x = event.getX();
                float y = event.getY();
                BannerControlElement element = intersectElement(x, y);
                moveCursor = true;
                if (element != null) {
                    if (onEditStartListener != null) onEditStartListener.run();
                    offsetX = x - element.getX();
                    offsetY = y - element.getY();
                    moveCursor = false;
                    startEditorLongPress(element, x, y);
                    selectElement(element);
                } else {
                    cancelEditorLongPress();
                    selectElement(null);
                    if (onEditBackgroundTapListener != null) onEditBackgroundTapListener.run();
                }
                break;
            }
            case MotionEvent.ACTION_MOVE: {
                if (editorLongPressTriggered) return true;
                if (editorLongPressElement != null) {
                    float dx = event.getX() - editorLongPressDownX;
                    float dy = event.getY() - editorLongPressDownY;
                    if ((dx * dx + dy * dy) > (float) (editorLongPressTouchSlop * editorLongPressTouchSlop)) {
                        cancelEditorLongPress();
                    }
                }
                if (selectedElement != null) {
                    int newX = (int) Mathf.roundTo(event.getX() - offsetX, snappingSize);
                    int newY = (int) Mathf.roundTo(event.getY() - offsetY, snappingSize);
                    int dx = newX - selectedElement.getX();
                    int dy = newY - selectedElement.getY();
                    if (selectedElement.isInGroup() && profile != null) {
                        List<BannerControlElement> groupElements = profile.getGroupElements(selectedElement.getGroupId());
                        if (!groupElements.isEmpty()) {
                            int[] clamped = clampDragDelta(groupElements, dx, dy);
                            for (BannerControlElement el : groupElements) {
                                el.setPosition(el.getX() + clamped[0], el.getY() + clamped[1]);
                            }
                        } else {
                            int[] clamped = clampDragDelta(java.util.Collections.singletonList(selectedElement), dx, dy);
                            selectedElement.setPosition(selectedElement.getX() + clamped[0], selectedElement.getY() + clamped[1]);
                        }
                    } else {
                        int[] clamped = clampDragDelta(java.util.Collections.singletonList(selectedElement), dx, dy);
                        selectedElement.setPosition(selectedElement.getX() + clamped[0], selectedElement.getY() + clamped[1]);
                    }
                    invalidate();
                }
                break;
            }
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_CANCEL: {
                boolean longPressWasTriggered = editorLongPressTriggered;
                cancelEditorLongPress();
                editorLongPressTriggered = false;
                if (longPressWasTriggered) {
                    moveCursor = false;
                    break;
                }
                if (selectedElement != null && profile != null) {
                    profile.save();
                    if (onEditEndListener != null) onEditEndListener.run();
                }
                if (moveCursor) setCursorClamped(event.getX(), event.getY());
                invalidate();
                break;
            }
        }
        return true;
    }

    // --- Pass-through pointer synthesis so empty-area camera/mouse works simultaneously with virtual controls ---
    private boolean forwardFullPassThrough(MotionEvent event) {
        return emptyAreaTouchListener != null && emptyAreaTouchListener.onUnhandledTouchEvent(event);
    }

    private void addPassThroughPointer(MotionEvent sourceEvent, int pointerId) {
        if (passThroughPointers.contains(pointerId)) return;
        passThroughPointers.add(pointerId);
        int idx = passThroughPointers.size() - 1;
        if (idx == 0) {
            passThroughDownTime = sourceEvent.getEventTime();
            dispatchSynthesizedPassThrough(sourceEvent, MotionEvent.ACTION_DOWN);
        } else {
            int action = (idx << MotionEvent.ACTION_POINTER_INDEX_SHIFT) | MotionEvent.ACTION_POINTER_DOWN;
            dispatchSynthesizedPassThrough(sourceEvent, action);
        }
    }

    private void dispatchPassThroughMove(MotionEvent sourceEvent) {
        if (passThroughPointers.isEmpty()) return;
        dispatchSynthesizedPassThrough(sourceEvent, MotionEvent.ACTION_MOVE);
    }

    private void removePassThroughPointer(MotionEvent sourceEvent, int pointerId) {
        int idx = passThroughPointers.indexOf(pointerId);
        if (idx < 0) return;
        if (passThroughPointers.size() == 1) {
            dispatchSynthesizedPassThrough(sourceEvent, MotionEvent.ACTION_UP);
        } else {
            int action = (idx << MotionEvent.ACTION_POINTER_INDEX_SHIFT) | MotionEvent.ACTION_POINTER_UP;
            dispatchSynthesizedPassThrough(sourceEvent, action);
        }
        passThroughPointers.remove(idx);
    }

    private void detachPassThroughPointer(MotionEvent sourceEvent, int pointerId) {
        if (!passThroughPointers.contains(pointerId)) return;
        removePassThroughPointer(sourceEvent, pointerId);
    }

    private void cancelAllPassThroughPointers(MotionEvent sourceEvent) {
        if (passThroughPointers.isEmpty()) return;
        dispatchSynthesizedPassThrough(sourceEvent, MotionEvent.ACTION_CANCEL);
        passThroughPointers.clear();
    }

    private void dispatchSynthesizedPassThrough(MotionEvent sourceEvent, int action) {
        if (emptyAreaTouchListener == null || passThroughPointers.isEmpty()) return;
        ArrayList<Integer> validIndices = new ArrayList<>(passThroughPointers.size());
        for (int i = 0; i < passThroughPointers.size(); i++) {
            int srcIdx = sourceEvent.findPointerIndex(passThroughPointers.get(i));
            if (srcIdx >= 0) validIndices.add(srcIdx);
        }
        if (validIndices.isEmpty()) return;

        int count = validIndices.size();
        MotionEvent.PointerProperties[] props = new MotionEvent.PointerProperties[count];
        MotionEvent.PointerCoords[] coords = new MotionEvent.PointerCoords[count];
        for (int i = 0; i < count; i++) {
            int srcIdx = validIndices.get(i);
            props[i] = new MotionEvent.PointerProperties();
            sourceEvent.getPointerProperties(srcIdx, props[i]);
            coords[i] = new MotionEvent.PointerCoords();
            sourceEvent.getPointerCoords(srcIdx, coords[i]);
        }

        MotionEvent synth = MotionEvent.obtain(
                passThroughDownTime,
                sourceEvent.getEventTime(),
                action,
                count,
                props,
                coords,
                sourceEvent.getMetaState(),
                sourceEvent.getButtonState(),
                sourceEvent.getXPrecision(),
                sourceEvent.getYPrecision(),
                sourceEvent.getDeviceId(),
                sourceEvent.getEdgeFlags(),
                sourceEvent.getSource(),
                sourceEvent.getFlags());
        try {
            emptyAreaTouchListener.onUnhandledTouchEvent(synth);
        } finally {
            synth.recycle();
        }
    }

    private BannerControlElement findCapturingElement(int pointerId) {
        if (profile == null) return null;
        for (BannerControlElement element : profile.getElements()) {
            if (element.isCapturing(pointerId)) return element;
        }
        return null;
    }

    private BannerControlElement findSwipeTargetAt(int pointerId, float x, float y, BannerControlElement exclude) {
        if (profile == null) return null;
        List<BannerControlElement> elements = profile.getElements();
        for (int i = elements.size() - 1; i >= 0; i--) {
            BannerControlElement el = elements.get(i);
            if (el == exclude || isElementHiddenByGroup(el)) continue;
            if ((el.getType() == BannerControlElement.Type.BUTTON && !swipeButtonsEnabled)
                    || (el.getType() == BannerControlElement.Type.D_PAD && !swipeDpadEnabled)) continue;
            if (el.isSwipeTarget() && el.handleTouchDown(pointerId, x, y)) return el;
        }
        return null;
    }

    private BannerControlElement engageStickAt(int pointerId, float x, float y) {
        if (profile == null) return null;
        List<BannerControlElement> elements = profile.getElements();
        for (int i = elements.size() - 1; i >= 0; i--) {
            BannerControlElement el = elements.get(i);
            if (isElementHiddenByGroup(el)) continue;
            BannerControlElement.Type t = el.getType();
            if ((t == BannerControlElement.Type.STICK || t == BannerControlElement.Type.DYNAMIC_STICK)
                    && el.handleTouchDown(pointerId, x, y)) {
                return el;
            }
        }
        return null;
    }

    private void performTouchHaptic() {
        if (!hapticsEnabled) return;
        Vibrator vibrator = (Vibrator) getContext().getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator != null && vibrator.hasVibrator()) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE));
            } else {
                vibrator.vibrate(18);
            }
        }
    }

    private void resetAutoHideTimeout() {
        mainHandler.removeCallbacks(hideTimeoutRunnable);
        if (autoHideTimeoutEnabled && !editMode) {
            mainHandler.postDelayed(hideTimeoutRunnable, AUTO_HIDE_TIMEOUT_MS);
        }
    }

    // --- Input Dispatcher Delegation ---
    void handleCountedInputEvent(BannerControlElement owner, BannerBinding binding, boolean isActionDown, float offset, boolean sendUpdate) {
        if (dispatcher != null) dispatcher.handleCountedInputEvent(owner, binding, isActionDown, offset, sendUpdate);
    }

    void handleSingleInputEvent(BannerControlElement owner, BannerBinding binding, boolean isActionDown, float offset) {
        if (dispatcher != null) dispatcher.handleSingleEvent(owner, binding, isActionDown, offset, true);
    }

    void handleStickInput(BannerControlElement owner, BannerBinding firstBinding, float deltaX, float deltaY) {
        if (dispatcher != null) dispatcher.handleStickInput(owner, firstBinding, deltaX, deltaY);
    }

    void handleMouseMoveInput(BannerControlElement owner, int slot, BannerBinding binding, boolean pressed, float offset) {
        if (dispatcher != null) dispatcher.handleMouseMoveInput(owner, slot, binding, pressed, offset);
    }

    void sendRelativeMouseDelta(float dx, float dy) {
        if (dispatcher != null) dispatcher.sendRelativeMouseDelta(dx, dy);
    }

    void sendMouseScroll(int delta) {
        if (dispatcher != null) dispatcher.sendMouseScroll(delta);
    }

    void sendGamepadUpdate() {
        if (dispatcher != null) dispatcher.sendGamepadUpdate();
    }

    public synchronized void releaseActiveControls() {
        if (profile != null && profile.isElementsLoaded()) {
            for (BannerControlElement element : profile.getElements()) {
                element.releaseActiveInputs();
            }
        }
        expandedElement = null;
        swallowedExpandablePointers.clear();
        passThroughPointers.clear();
    }

    public synchronized void releaseAllInputs() {
        releaseActiveControls();
        if (dispatcher != null) dispatcher.releaseAllInputs();
    }

    @Override
    protected void onDetachedFromWindow() {
        cancelEditorLongPress();
        mainHandler.removeCallbacks(hideTimeoutRunnable);
        releaseAllInputs();
        super.onDetachedFromWindow();
    }

    public Bitmap getIcon(int id) {
        if (id <= 0 || id >= icons.length) return null;
        if (icons[id] == null) {
            try (InputStream is = getContext().getAssets().open("banner_controls/icons/" + id + ".png")) {
                icons[id] = BitmapFactory.decodeStream(is);
            } catch (IOException ignored) {
                return null;
            }
        }
        return icons[id];
    }
}
