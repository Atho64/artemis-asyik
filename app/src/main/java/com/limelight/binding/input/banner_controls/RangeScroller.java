package com.limelight.binding.input.banner_controls;

import android.graphics.Rect;

public class RangeScroller {
    private static final long MAX_TAP_MILLISECONDS = 200;
    private static final float MAX_TAP_TRAVEL_DISTANCE = 10f;

    private final BannerControlsView controlsView;
    private final BannerControlElement element;
    private float scrollOffset;
    private float currentOffset;
    private float lastPosition;
    private long touchTime;
    private BannerBinding binding = BannerBinding.NONE;
    private BannerBinding pressedBinding = BannerBinding.NONE;
    private boolean isActionDown = false;
    private boolean scrolling = false;

    private final Runnable longPressRunnable = () -> {
        if (isActionDown && !scrolling) pressBinding();
    };
    private final Runnable releaseBindingRunnable = this::releasePressedBinding;

    public RangeScroller(BannerControlsView controlsView, BannerControlElement element) {
        this.controlsView = controlsView;
        this.element = element;
    }

    public float getElementSize() {
        Rect boundingBox = element.getBoundingBox();
        return (float) Math.max(boundingBox.width(), boundingBox.height()) / Math.max(1, element.getBindingCount());
    }

    public float getScrollSize() {
        return getElementSize() * element.getRange().max;
    }

    public float getScrollOffset() {
        return scrollOffset;
    }

    public byte[] getRangeIndex() {
        BannerControlElement.Range range = element.getRange();
        byte from = (byte) Math.floor((scrollOffset / Math.max(1f, getElementSize())) % range.max);
        if (from < 0) from = (byte) (range.max + from);
        byte to = (byte) (from + element.getBindingCount() + 1);
        return new byte[]{from, to};
    }

    private BannerBinding getBindingByPosition(float x, float y) {
        Rect boundingBox = element.getBoundingBox();
        BannerControlElement.Range range = element.getRange();
        float offset = element.getOrientation() == 0
                ? x - boundingBox.left - currentOffset
                : y - boundingBox.top - currentOffset;
        int index = (int) Math.floor((offset / Math.max(1f, getElementSize())) % range.max);
        if (index < 0) index = range.max + index;

        switch (range) {
            case FROM_A_TO_Z:
                return BannerBinding.valueOf("KEY_" + ((char) (65 + index)));
            case FROM_0_TO_9:
                return BannerBinding.valueOf("KEY_" + ((index + 1) % 10));
            case FROM_F1_TO_F12:
                return BannerBinding.valueOf("KEY_F" + (index + 1));
            case FROM_NP0_TO_NP9:
                return BannerBinding.valueOf("KEY_KP_" + ((index + 1) % 10));
            default:
                return BannerBinding.NONE;
        }
    }

    private boolean isTap() {
        return (System.currentTimeMillis() - touchTime) < MAX_TAP_MILLISECONDS;
    }

    private void cancelDeferredCallbacks() {
        controlsView.removeCallbacks(longPressRunnable);
        controlsView.removeCallbacks(releaseBindingRunnable);
    }

    private void pressBinding() {
        if (binding == BannerBinding.NONE || pressedBinding != BannerBinding.NONE) return;
        pressedBinding = binding;
        controlsView.handleCountedInputEvent(element, pressedBinding, true, 0, true);
    }

    private void releasePressedBinding() {
        if (pressedBinding == BannerBinding.NONE) return;
        BannerBinding bindingToRelease = pressedBinding;
        pressedBinding = BannerBinding.NONE;
        controlsView.handleCountedInputEvent(element, bindingToRelease, false, 0, true);
    }

    public void handleTouchDown(float x, float y) {
        cancelDeferredCallbacks();
        releasePressedBinding();

        scrolling = false;
        isActionDown = true;
        binding = getBindingByPosition(x, y);
        touchTime = System.currentTimeMillis();
        lastPosition = element.getOrientation() == 0 ? x : y;
        element.setBinding(BannerBinding.NONE);

        controlsView.postDelayed(longPressRunnable, MAX_TAP_MILLISECONDS);
    }

    public void handleTouchMove(float x, float y) {
        if (!isActionDown) return;
        float position = element.getOrientation() == 0 ? x : y;
        float deltaPosition = position - lastPosition;

        if (Math.abs(deltaPosition) >= MAX_TAP_TRAVEL_DISTANCE) {
            scrolling = true;
            controlsView.removeCallbacks(longPressRunnable);
        }

        if (scrolling) {
            currentOffset += deltaPosition;

            float scrollSize = getScrollSize();
            if (scrollSize > 0) {
                scrollOffset = -currentOffset % scrollSize;
                if (scrollOffset < 0) scrollOffset = scrollSize + scrollOffset;
            }

            lastPosition = position;
            controlsView.invalidate();
        }
    }

    public void handleTouchUp() {
        if (!isActionDown) return;
        isActionDown = false;
        controlsView.removeCallbacks(longPressRunnable);
        if (isTap() && !scrolling) {
            pressBinding();
            if (pressedBinding != BannerBinding.NONE
                    && !controlsView.postDelayed(releaseBindingRunnable, 30)) {
                releasePressedBinding();
            }
        } else {
            releasePressedBinding();
        }
    }

    public void releaseActiveInputs() {
        isActionDown = false;
        scrolling = false;
        cancelDeferredCallbacks();
        releasePressedBinding();
        binding = BannerBinding.NONE;
    }
}
