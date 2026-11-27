package com.limelight.binding.input.banner_controls;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.RadialGradient;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.Arrays;

/**
 * Unified on-screen control element supporting 9 control types, GameHub glass & classic styles,
 * combos, hold-keys, swipe chaining, button drag-to-aim (mouseMoveMode), ghost HUD buttons,
 * stick outer-ring sprint, and 2-finger pinch zoom inside mouse areas.
 */
public class BannerControlElement {
    public static final float STICK_DEAD_ZONE = 0.15f;
    public static final float KEY_RELEASE_MARGIN = 0.05f;
    public static final float DPAD_DEAD_ZONE = 0.30f;
    public static final float STICK_SENSITIVITY = 2.0f;
    public static final float TRACKPAD_MIN_SPEED = 0.8f;
    public static final float TRACKPAD_MAX_SPEED = 20.0f;
    public static final byte TRACKPAD_ACCELERATION_THRESHOLD = 4;
    public static final short BUTTON_MIN_TIME_TO_KEEP_PRESSED = 300;

    private static final int DEFAULT_GRID_ROWS = 2;
    private static final int DEFAULT_GRID_COLS = 8;
    private static final int MIN_AREA_SIZE = 120;
    private static final int MAX_AREA_SIZE = 2400;
    private static final int MIN_STICK_RADIUS = 48;
    private static final int MAX_STICK_RADIUS = 450;
    private static final int MAX_GRID_ROWS = 8;
    private static final int MAX_GRID_COLS = 16;
    private static final int MAX_BINDING_COUNT = MAX_GRID_ROWS * MAX_GRID_COLS;
    private static final long GRID_FLASH_DURATION_MS = 150;
    private static final float OUTER_RING_ENGAGE_THRESHOLD = 0.92f;
    private static final float OUTER_RING_RELEASE_THRESHOLD = 0.85f;
    private static final float PINCH_SCROLL_STEP_PX = 28f;

    public static final float MIN_SCALE = 0.5f;
    public static final float MAX_SCALE = 3.0f;
    public static final int MAX_EXPANDABLE_CHILDREN = 10;
    public static final int MAX_COMBO_BINDINGS = 10;

    public enum Type {
        BUTTON, D_PAD, RANGE_BUTTON, STICK, TRACKPAD, DYNAMIC_STICK, MOUSE_AREA, BUTTON_GRID, EXPANDABLE_BUTTON;

        public static String[] names() {
            Type[] types = values();
            String[] names = new String[types.length];
            for (int i = 0; i < types.length; i++) names[i] = types[i].name().replace("_", "-");
            return names;
        }
    }

    public enum Shape {
        CIRCLE, RECT, ROUND_RECT, SQUARE;

        public static String[] names() {
            Shape[] shapes = values();
            String[] names = new String[shapes.length];
            for (int i = 0; i < shapes.length; i++) names[i] = shapes[i].name().replace("_", " ");
            return names;
        }
    }

    public enum Range {
        FROM_A_TO_Z(26), FROM_0_TO_9(10), FROM_F1_TO_F12(12), FROM_NP0_TO_NP9(10);
        public final byte max;

        Range(int max) {
            this.max = (byte) max;
        }

        public static String[] names() {
            Range[] ranges = values();
            String[] names = new String[ranges.length];
            for (int i = 0; i < ranges.length; i++) names[i] = ranges[i].name().replace("_", " ");
            return names;
        }
    }

    public enum ExpandableLayout { RADIAL, LIST }
    public enum ExpandableDirection { UP, RIGHT, DOWN, LEFT }

    private final BannerControlsView controlsView;
    private Type type = Type.BUTTON;
    private Shape shape = Shape.CIRCLE;
    private BannerBinding[] bindings = {BannerBinding.NONE, BannerBinding.NONE, BannerBinding.NONE, BannerBinding.NONE};
    private float scale = 1.0f;
    private short x;
    private short y;
    private boolean selected = false;
    private boolean toggleSwitch = false;
    private boolean swipeable = true;
    private boolean mouseMoveMode = false;
    private float opacity = 1.0f;
    private int customColor = 0;
    private int currentPointerId = -1;
    private final Rect boundingBox = new Rect();
    private boolean[] states = new boolean[4];
    private boolean[] activeBindingSlots = new boolean[4];
    private boolean holdKeyActive;
    private BannerBinding outerRingBinding = BannerBinding.NONE;
    private boolean outerRingActive;
    private final Path path = new Path();
    private final Rect iconSourceRect = new Rect();
    private final Rect iconDestinationRect = new Rect();
    private final RectF tmpRectF = new RectF();
    private final DashPathEffect ghostDashEffect = new DashPathEffect(new float[]{10f, 8f}, 0f);
    private PorterDuffColorFilter iconColorFilter;
    private int iconColorFilterColor;
    private boolean boundingBoxNeedsUpdate = true;
    private String text = "";
    private short iconId;
    private Range range;
    private byte orientation;
    private PointF currentPosition;
    private RangeScroller scroller;
    private CubicBezierInterpolator interpolator;
    private Long touchTime;

    // Extended controls
    private int areaWidth;
    private int areaHeight;
    private int stickRadius;
    private boolean stickVisible;
    private float visualStickX;
    private float visualStickY;
    private float lastFingerX;
    private float lastFingerY;
    private float mouseSensitivity = 1.0f;
    private int gridRows;
    private int gridCols;
    private Shape gridCellShape = Shape.ROUND_RECT;
    private float gridSpacing;
    private boolean gridMultitouchEnabled;
    private final ButtonGridTouchState buttonGridTouchState = new ButtonGridTouchState(MAX_BINDING_COUNT);
    private PointF mouseAreaLastPos;
    private int pinchPointerId = -1;
    private float lastPinchDistance = -1f;
    private float pinchScrollAccum = 0f;
    private PointF pinchPrimaryPos = new PointF();
    private PointF pinchSecondaryPos = new PointF();
    private BannerBinding[][] comboBindings;
    private long[] cellPressTimes;
    private BannerBinding holdKey = BannerBinding.NONE;
    private float deadZone = STICK_DEAD_ZONE;
    private boolean customAreaAppearanceEnabled;
    private int customAreaColor = 0xFF0055FF;
    private float customAreaOpacity = 0.25f;
    private String groupId = null;
    private JSONObject sourceJSONObject;

    private ExpandableLayout expandableLayout = ExpandableLayout.RADIAL;
    private ExpandableDirection expandableDirection = ExpandableDirection.UP;
    private boolean expanded;
    private int activeExpandableChild = -1;
    private float expandedOffsetX;
    private float expandedOffsetY;
    private int expandedItemsPerLane;
    private float expandedChildScale = 1.0f;

    public BannerControlElement(BannerControlsView controlsView) {
        this.controlsView = controlsView;
    }

    public void setSourceJSONObject(JSONObject sourceJSONObject) {
        if (sourceJSONObject == null) {
            this.sourceJSONObject = null;
            return;
        }
        try {
            this.sourceJSONObject = new JSONObject(sourceJSONObject.toString());
        } catch (JSONException e) {
            this.sourceJSONObject = null;
        }
    }

    private void reset() {
        int bindingCount = type == Type.BUTTON_GRID ? DEFAULT_GRID_ROWS * DEFAULT_GRID_COLS : 4;
        resizeBindingArrays(bindingCount, false);
        scroller = null;
        areaWidth = 0;
        areaHeight = 0;
        stickRadius = 0;
        stickVisible = false;
        visualStickX = 0;
        visualStickY = 0;
        lastFingerX = 0;
        lastFingerY = 0;
        mouseSensitivity = 1.0f;
        gridRows = 0;
        gridCols = 0;
        gridCellShape = Shape.ROUND_RECT;
        gridSpacing = 0;
        gridMultitouchEnabled = false;
        buttonGridTouchState.clear();
        mouseAreaLastPos = null;
        pinchPointerId = -1;
        lastPinchDistance = -1f;
        pinchScrollAccum = 0f;
        holdKey = BannerBinding.NONE;
        holdKeyActive = false;
        outerRingBinding = BannerBinding.NONE;
        outerRingActive = false;
        toggleSwitch = false;
        mouseMoveMode = false;
        opacity = 1.0f;
        customColor = 0;
        deadZone = STICK_DEAD_ZONE;
        customAreaAppearanceEnabled = false;
        customAreaColor = 0xFF0055FF;
        customAreaOpacity = 0.25f;
        orientation = 0;
        currentPointerId = -1;
        currentPosition = null;
        touchTime = null;
        expandableLayout = ExpandableLayout.RADIAL;
        expandableDirection = ExpandableDirection.UP;
        expanded = false;
        activeExpandableChild = -1;

        if (type == Type.STICK || type == Type.DYNAMIC_STICK) {
            bindings[0] = BannerBinding.KEY_W;
            bindings[1] = BannerBinding.KEY_D;
            bindings[2] = BannerBinding.KEY_S;
            bindings[3] = BannerBinding.KEY_A;
        } else if (type == Type.D_PAD) {
            bindings[0] = BannerBinding.GAMEPAD_DPAD_UP;
            bindings[1] = BannerBinding.GAMEPAD_DPAD_RIGHT;
            bindings[2] = BannerBinding.GAMEPAD_DPAD_DOWN;
            bindings[3] = BannerBinding.GAMEPAD_DPAD_LEFT;
        } else if (type == Type.TRACKPAD) {
            bindings[0] = BannerBinding.GAMEPAD_RIGHT_THUMB_UP;
            bindings[1] = BannerBinding.GAMEPAD_RIGHT_THUMB_RIGHT;
            bindings[2] = BannerBinding.GAMEPAD_RIGHT_THUMB_DOWN;
            bindings[3] = BannerBinding.GAMEPAD_RIGHT_THUMB_LEFT;
        } else if (type == Type.RANGE_BUTTON) {
            scroller = new RangeScroller(controlsView, this);
        }

        if (type == Type.DYNAMIC_STICK) {
            int maxW = Math.max(400, controlsView.getMaxWidth());
            int maxH = Math.max(400, controlsView.getMaxHeight());
            areaWidth = Math.round(maxW * 0.38f);
            areaHeight = Math.round(maxH * 0.64f);
            stickRadius = Math.round(Math.min(maxW, maxH) * 0.13f);
        } else if (type == Type.MOUSE_AREA) {
            int maxW = Math.max(400, controlsView.getMaxWidth());
            int maxH = Math.max(400, controlsView.getMaxHeight());
            areaWidth = Math.round(maxW * 0.45f);
            areaHeight = Math.round(maxH * 0.60f);
            mouseSensitivity = 1.0f;
        } else if (type == Type.BUTTON_GRID) {
            gridRows = DEFAULT_GRID_ROWS;
            gridCols = DEFAULT_GRID_COLS;
            BannerBinding[] allBindings = BannerBinding.values();
            int startIdx = BannerBinding.KEY_A.ordinal();
            for (int i = 0; i < bindings.length && (startIdx + i) < allBindings.length; i++) {
                bindings[i] = allBindings[startIdx + i];
            }
        }

        text = "";
        iconId = 0;
        range = null;
        boundingBoxNeedsUpdate = true;
    }

    public Type getType() {
        return type;
    }

    public void setType(Type type) {
        this.type = type != null ? type : Type.BUTTON;
        sourceJSONObject = null;
        reset();
    }

    public int getBindingCount() {
        return bindings.length;
    }

    public void setBindingCount(int bindingCount) {
        resizeBindingArrays(bindingCount, true);
    }

    public int getExpandableChildCount() {
        return type == Type.EXPANDABLE_BUTTON ? bindings.length : 0;
    }

    public void setExpandableChildCount(int childCount) {
        if (type == Type.EXPANDABLE_BUTTON) {
            resizeBindingArrays(clampExpandableChildCount(childCount), true);
        }
    }

    public static int clampExpandableChildCount(int childCount) {
        return Math.max(1, Math.min(MAX_EXPANDABLE_CHILDREN, childCount));
    }

    static int calculateExpandableItemsPerLane(float available, float itemSize, float gap, int itemCount) {
        if (itemCount <= 0) return 1;
        int fit = (int) Math.floor((Math.max(0, available) + gap) / Math.max(1, itemSize + gap));
        return Math.max(1, Math.min(itemCount, fit));
    }

    private void resizeBindingArrays(int bindingCount, boolean preserveExisting) {
        int safeCount = Math.min(MAX_BINDING_COUNT, Math.max(1, bindingCount));
        if (preserveExisting && bindings != null) {
            BannerBinding[] oldBindings = bindings;
            boolean[] oldStates = states;
            boolean[] oldActive = activeBindingSlots;
            BannerBinding[][] oldCombos = comboBindings;
            long[] oldPressTimes = cellPressTimes;

            bindings = Arrays.copyOf(oldBindings, safeCount);
            if (oldBindings.length < safeCount) {
                Arrays.fill(bindings, oldBindings.length, safeCount, BannerBinding.NONE);
            }
            states = oldStates != null ? Arrays.copyOf(oldStates, safeCount) : new boolean[safeCount];
            activeBindingSlots = oldActive != null ? Arrays.copyOf(oldActive, safeCount) : new boolean[safeCount];
            comboBindings = oldCombos != null ? Arrays.copyOf(oldCombos, safeCount) : null;
            cellPressTimes = oldPressTimes != null ? Arrays.copyOf(oldPressTimes, safeCount) : null;
        } else {
            bindings = new BannerBinding[safeCount];
            Arrays.fill(bindings, BannerBinding.NONE);
            states = new boolean[safeCount];
            activeBindingSlots = new boolean[safeCount];
            comboBindings = null;
            cellPressTimes = null;
        }
        boundingBoxNeedsUpdate = true;
    }

    // --- Property getters / setters ---
    public Shape getShape() { return shape; }
    public void setShape(Shape shape) { this.shape = shape != null ? shape : Shape.CIRCLE; boundingBoxNeedsUpdate = true; }
    public Range getRange() { return range != null ? range : Range.FROM_A_TO_Z; }
    public void setRange(Range range) { this.range = range; }
    public byte getOrientation() { return orientation; }
    public void setOrientation(byte orientation) { this.orientation = orientation; boundingBoxNeedsUpdate = true; }
    public boolean isToggleSwitch() { return toggleSwitch; }
    public void setToggleSwitch(boolean toggleSwitch) { this.toggleSwitch = toggleSwitch; }
    public boolean isSwipeable() { return swipeable; }
    public void setSwipeable(boolean swipeable) { this.swipeable = swipeable; }
    public boolean isMouseMoveMode() { return mouseMoveMode; }
    public void setMouseMoveMode(boolean mouseMoveMode) { this.mouseMoveMode = mouseMoveMode; }
    public float getOpacity() { return opacity; }
    public void setOpacity(float opacity) { this.opacity = Float.isFinite(opacity) ? Mathf.clamp(opacity, 0f, 1f) : 1.0f; }
    public int getCustomColor() { return customColor; }
    public void setCustomColor(int customColor) { this.customColor = customColor; }
    public boolean hasCustomColor() { return customColor != 0; }
    public float getScale() { return scale; }
    public void setScale(float scale) {
        if (!Float.isFinite(scale)) return;
        this.scale = Mathf.clamp(scale, MIN_SCALE, MAX_SCALE);
        boundingBoxNeedsUpdate = true;
    }
    public short getX() { return x; }
    public void setX(int x) { this.x = (short) x; boundingBoxNeedsUpdate = true; }
    public short getY() { return y; }
    public void setY(int y) { this.y = (short) y; boundingBoxNeedsUpdate = true; }
    public void setPosition(int x, int y) { this.x = (short) x; this.y = (short) y; boundingBoxNeedsUpdate = true; }
    public boolean isSelected() { return selected; }
    public void setSelected(boolean selected) { this.selected = selected; }
    public String getText() { return text; }
    public void setText(String text) { this.text = text != null ? text : ""; }
    public short getIconId() { return iconId; }
    public void setIconId(int iconId) { this.iconId = (short) Math.max(0, iconId); }
    public float getDeadZone() { return deadZone; }
    public void setDeadZone(float deadZone) { if (Float.isFinite(deadZone)) this.deadZone = Mathf.clamp(deadZone, 0f, 0.5f); }
    public BannerBinding getHoldKey() { return holdKey != null ? holdKey : BannerBinding.NONE; }
    public void setHoldKey(BannerBinding holdKey) { this.holdKey = holdKey != null ? holdKey : BannerBinding.NONE; }
    public BannerBinding getOuterRingBinding() { return outerRingBinding != null ? outerRingBinding : BannerBinding.NONE; }
    public void setOuterRingBinding(BannerBinding outerRingBinding) {
        this.outerRingBinding = outerRingBinding != null ? outerRingBinding : BannerBinding.NONE;
    }
    public String getGroupId() { return groupId; }
    public void setGroupId(String groupId) {
        this.groupId = (groupId != null && !groupId.trim().isEmpty()) ? groupId.trim() : null;
    }
    public boolean isInGroup() { return groupId != null && !groupId.isEmpty(); }
    public int getAreaWidth() { return areaWidth; }
    public void setAreaWidth(int areaWidth) { this.areaWidth = Mathf.clamp(areaWidth, MIN_AREA_SIZE, MAX_AREA_SIZE); boundingBoxNeedsUpdate = true; }
    public int getAreaHeight() { return areaHeight; }
    public void setAreaHeight(int areaHeight) { this.areaHeight = Mathf.clamp(areaHeight, MIN_AREA_SIZE, MAX_AREA_SIZE); boundingBoxNeedsUpdate = true; }
    public int getStickRadius() { return stickRadius; }
    public void setStickRadius(int stickRadius) { this.stickRadius = Mathf.clamp(stickRadius, MIN_STICK_RADIUS, MAX_STICK_RADIUS); }
    public float getMouseSensitivity() { return mouseSensitivity; }
    public void setMouseSensitivity(float s) { if (Float.isFinite(s)) this.mouseSensitivity = Mathf.clamp(s, 0.1f, 5.0f); }
    public int getGridRows() { return gridRows; }
    public void setGridRows(int rows) { this.gridRows = Mathf.clamp(rows, 1, MAX_GRID_ROWS); boundingBoxNeedsUpdate = true; }
    public int getGridCols() { return gridCols; }
    public void setGridCols(int cols) { this.gridCols = Mathf.clamp(cols, 1, MAX_GRID_COLS); boundingBoxNeedsUpdate = true; }
    public int getEffectiveGridRows() { return gridRows > 0 ? gridRows : DEFAULT_GRID_ROWS; }
    public int getEffectiveGridCols() { return gridCols > 0 ? gridCols : DEFAULT_GRID_COLS; }
    public Shape getGridCellShape() { return gridCellShape != null ? gridCellShape : Shape.ROUND_RECT; }
    public void setGridCellShape(Shape shape) { this.gridCellShape = shape != null ? shape : Shape.ROUND_RECT; }
    public float getGridSpacing() { return gridSpacing; }
    public void setGridSpacing(float spacing) { if (Float.isFinite(spacing)) this.gridSpacing = Mathf.clamp(spacing, 0f, 2.0f); boundingBoxNeedsUpdate = true; }
    public boolean isGridMultitouchEnabled() { return gridMultitouchEnabled; }
    public void setGridMultitouchEnabled(boolean enabled) { this.gridMultitouchEnabled = enabled; }
    public ExpandableLayout getExpandableLayout() { return expandableLayout; }
    public void setExpandableLayout(ExpandableLayout layout) { this.expandableLayout = layout != null ? layout : ExpandableLayout.RADIAL; }
    public ExpandableDirection getExpandableDirection() { return expandableDirection; }
    public void setExpandableDirection(ExpandableDirection dir) { this.expandableDirection = dir != null ? dir : ExpandableDirection.UP; }
    public boolean isExpanded() { return expanded; }
    public int getActiveExpandablePointerId() { return activeExpandableChild >= 0 ? currentPointerId : -1; }
    public boolean isCustomAreaAppearanceEnabled() { return customAreaAppearanceEnabled; }
    public void setCustomAreaAppearanceEnabled(boolean enabled) { this.customAreaAppearanceEnabled = enabled; }
    public int getCustomAreaColor() { return customAreaColor; }
    public void setCustomAreaColor(int color) { this.customAreaColor = color; }
    public float getCustomAreaOpacity() { return customAreaOpacity; }
    public void setCustomAreaOpacity(float opacity) { if (Float.isFinite(opacity)) this.customAreaOpacity = Mathf.clamp(opacity, 0f, 1f); }
    public boolean isDynamicStickActive() { return type == Type.DYNAMIC_STICK && stickVisible; }
    public int getDynamicStickRadiusPixels() { return stickRadius > 0 ? stickRadius : 120; }

    public BannerBinding getBindingAt(int index) {
        return (index >= 0 && index < bindings.length && bindings[index] != null) ? bindings[index] : BannerBinding.NONE;
    }

    public void setBindingAt(int index, BannerBinding binding) {
        if (index < 0 || index >= MAX_BINDING_COUNT) return;
        if (index >= bindings.length) resizeBindingArrays(index + 1, true);
        bindings[index] = binding != null ? binding : BannerBinding.NONE;
    }

    public void setBinding(BannerBinding binding) {
        Arrays.fill(bindings, binding != null ? binding : BannerBinding.NONE);
    }

    public BannerBinding[] getCombo(int index) {
        if (comboBindings == null || index < 0 || index >= comboBindings.length) return null;
        return comboBindings[index];
    }

    public boolean hasCombo(int index) {
        BannerBinding[] combo = getCombo(index);
        return combo != null && combo.length > 0;
    }

    public void setCombo(int index, BannerBinding[] combo) {
        if (index < 0 || index >= bindings.length) return;
        if (combo == null || combo.length == 0) {
            if (comboBindings != null && index < comboBindings.length) comboBindings[index] = null;
            return;
        }
        if (comboBindings == null) comboBindings = new BannerBinding[bindings.length][];
        int limit = Math.min(combo.length, MAX_COMBO_BINDINGS);
        BannerBinding[] copy = new BannerBinding[limit];
        System.arraycopy(combo, 0, copy, 0, limit);
        comboBindings[index] = copy;
    }

    private BannerBinding[] getEffectiveBindingsForSlot(int index) {
        BannerBinding[] combo = getCombo(index);
        if (combo != null && combo.length > 0) return combo;
        BannerBinding b = getBindingAt(index);
        return b != BannerBinding.NONE ? new BannerBinding[]{b} : new BannerBinding[0];
    }

    public boolean usesGamepadBinding() {
        for (int i = 0; i < bindings.length; i++) {
            if (getBindingAt(i).isGamepad()) return true;
            BannerBinding[] combo = getCombo(i);
            if (combo != null) {
                for (BannerBinding b : combo) if (b != null && b.isGamepad()) return true;
            }
        }
        return false;
    }

    public boolean isSwipeTarget() {
        return swipeable && (type == Type.BUTTON || type == Type.D_PAD);
    }

    public boolean isCapturing(int pointerId) {
        if (pointerId < 0) return false;
        if (type == Type.BUTTON_GRID && gridMultitouchEnabled) {
            return buttonGridTouchState.isPointerTracked(pointerId);
        }
        return currentPointerId == pointerId || pinchPointerId == pointerId;
    }

    public boolean isAndroidKeyboardButton() {
        return type == Type.BUTTON && getBindingAt(0) == BannerBinding.SHOW_ANDROID_KEYBOARD;
    }

    private void setCellPressTime(int cellIndex, long timeMs) {
        if (cellIndex < 0 || cellIndex >= bindings.length) return;
        if (cellPressTimes == null || cellPressTimes.length < bindings.length) {
            cellPressTimes = new long[bindings.length];
        }
        cellPressTimes[cellIndex] = timeMs;
    }

    // --- Bounding Box ---
    public void invalidateBoundingBox() {
        boundingBoxNeedsUpdate = true;
    }

    public Rect getBoundingBox() {
        if (boundingBoxNeedsUpdate) computeBoundingBox();
        return boundingBox;
    }

    private Rect computeBoundingBox() {
        int snappingSize = Math.max(1, controlsView.getSnappingSize());
        int halfWidth = 0;
        int halfHeight = 0;

        switch (type) {
            case BUTTON:
            case EXPANDABLE_BUTTON:
                switch (shape) {
                    case RECT:
                    case ROUND_RECT:
                        halfWidth = snappingSize * 4;
                        halfHeight = snappingSize * 2;
                        break;
                    case SQUARE:
                        halfWidth = Math.round(snappingSize * 2.5f);
                        halfHeight = Math.round(snappingSize * 2.5f);
                        break;
                    case CIRCLE:
                        halfWidth = snappingSize * 3;
                        halfHeight = snappingSize * 3;
                        break;
                }
                break;
            case D_PAD:
                halfWidth = snappingSize * 7;
                halfHeight = snappingSize * 7;
                break;
            case TRACKPAD:
            case STICK:
                halfWidth = snappingSize * 6;
                halfHeight = snappingSize * 6;
                break;
            case DYNAMIC_STICK:
            case MOUSE_AREA:
                halfWidth = Math.max(MIN_AREA_SIZE / 2, areaWidth / 2);
                halfHeight = Math.max(MIN_AREA_SIZE / 2, areaHeight / 2);
                break;
            case BUTTON_GRID: {
                int cols = getEffectiveGridCols();
                int rows = getEffectiveGridRows();
                int cellHalf = Math.round(snappingSize * 2.2f);
                float gap = snappingSize * gridSpacing;
                halfWidth = Math.round((cols * cellHalf * 2 + gap * Math.max(0, cols - 1)) * 0.5f);
                halfHeight = Math.round((rows * cellHalf * 2 + gap * Math.max(0, rows - 1)) * 0.5f);
                break;
            }
            case RANGE_BUTTON:
                halfWidth = snappingSize * ((bindings.length * 4) / 2);
                halfHeight = snappingSize * 2;
                if (orientation == 1) {
                    int tmp = halfWidth;
                    halfWidth = halfHeight;
                    halfHeight = tmp;
                }
                break;
        }

        if (type != Type.DYNAMIC_STICK && type != Type.MOUSE_AREA) {
            halfWidth = Math.round(halfWidth * scale);
            halfHeight = Math.round(halfHeight * scale);
        }
        boundingBox.set(x - halfWidth, y - halfHeight, x + halfWidth, y + halfHeight);
        boundingBoxNeedsUpdate = false;
        return boundingBox;
    }

    public boolean containsPoint(float touchX, float touchY) {
        return containsShape(getBoundingBox(), touchX, touchY);
    }

    private boolean containsShape(Rect bounds, float touchX, float touchY) {
        if (type == Type.BUTTON && shape == Shape.CIRCLE) {
            float cx = bounds.exactCenterX();
            float cy = bounds.exactCenterY();
            float r = Math.min(bounds.width(), bounds.height()) * 0.5f;
            float dx = touchX - cx;
            float dy = touchY - cy;
            return (dx * dx + dy * dy) <= (r * r);
        }
        return bounds.contains(Math.round(touchX), Math.round(touchY));
    }

    // --- Labels & Text ---
    static String getCompactBindingLabel(BannerBinding binding) {
        if (binding == null) return "";
        return binding.toString().replace("NUMPAD ", "NP").replace("BUTTON ", "");
    }

    private String getDisplayText() {
        if (text != null && !text.isEmpty()) return text;
        if (type == Type.EXPANDABLE_BUTTON) return expanded ? "X" : "+";
        if (hasCombo(0)) return getGridCellLabel(0, 8);
        BannerBinding binding = getBindingAt(0);
        String label = getCompactBindingLabel(binding);
        if (label.length() > 7) {
            String[] parts = label.split(" ");
            StringBuilder sb = new StringBuilder();
            for (String part : parts) {
                if (!part.isEmpty()) sb.append(part.charAt(0));
            }
            return (binding.isMouse() ? "M" : "") + sb;
        }
        return label;
    }

    private String getGridCellLabel(int cellIndex, int maxLength) {
        if (cellIndex < 0 || cellIndex >= bindings.length) return "";
        BannerBinding[] combo = getCombo(cellIndex);
        String label;
        if (combo != null && combo.length > 0) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < combo.length && i < 3; i++) {
                String part = getComboBindingLabel(combo[i]);
                if (part.isEmpty()) continue;
                if (sb.length() > 0) sb.append("+");
                sb.append(part);
            }
            label = sb.toString();
        } else {
            label = getCompactBindingLabel(getBindingAt(cellIndex));
        }
        if (maxLength > 0 && label.length() > maxLength) return label.substring(0, maxLength);
        return label;
    }

    private String getComboBindingLabel(BannerBinding binding) {
        if (binding == null || binding == BannerBinding.NONE) return "";
        if (binding == BannerBinding.KEY_CTRL_L || binding == BannerBinding.KEY_CTRL_R) return "C";
        if (binding == BannerBinding.KEY_SHIFT_L || binding == BannerBinding.KEY_SHIFT_R) return "S";
        if (binding == BannerBinding.KEY_ALT_L || binding == BannerBinding.KEY_ALT_R) return "A";
        String label = getCompactBindingLabel(binding).replace(" ", "");
        return label.length() > 3 ? label.substring(0, 3) : label;
    }

    private static float getTextSizeForWidth(Paint paint, String text, float desiredWidth) {
        if (text == null || text.isEmpty() || desiredWidth <= 0) return 12f;
        final float testTextSize = 48f;
        paint.setTextSize(testTextSize);
        float measured = paint.measureText(text);
        return measured > 0 ? (testTextSize * desiredWidth / measured) : 12f;
    }

    private static String getRangeTextForIndex(Range range, int index) {
        switch (range) {
            case FROM_A_TO_Z: return String.valueOf((char) (65 + index));
            case FROM_0_TO_9: return String.valueOf((index + 1) % 10);
            case FROM_F1_TO_F12: return "F" + (index + 1);
            case FROM_NP0_TO_NP9: return "NP" + ((index + 1) % 10);
            default: return "";
        }
    }

    // --- Rendering ---
    private boolean isEngaged() {
        return expanded || currentPointerId != -1 || buttonGridTouchState.hasTrackedPointers()
                || (toggleSwitch && selected);
    }

    private int resolveAccentColor() {
        if (customColor != 0) return 0xFF000000 | (customColor & 0x00FFFFFF);
        return controlsView.getAccentColor();
    }

    private int resolveBrightAccentColor() {
        int base = resolveAccentColor();
        int r = Math.min(255, Math.round(Color.red(base) + (255 - Color.red(base)) * 0.55f));
        int g = Math.min(255, Math.round(Color.green(base) + (255 - Color.green(base)) * 0.55f));
        int b = Math.min(255, Math.round(Color.blue(base) + (255 - Color.blue(base)) * 0.55f));
        return Color.argb(255, r, g, b);
    }

    private static int colorWithAlpha(int color, float opacity) {
        return Color.argb(
                Math.round(255 * Mathf.clamp(opacity, 0f, 1f)),
                Color.red(color), Color.green(color), Color.blue(color));
    }

    public void draw(Canvas canvas) {
        boolean isEditMode = controlsView.isEditMode();
        boolean isGhost = !isEditMode && opacity <= 0.01f;
        if (isGhost && type != Type.DYNAMIC_STICK && type != Type.MOUSE_AREA) {
            // Ghost HUD button: invisible during gameplay, touch still works!
            return;
        }

        if (controlsView.getVisualStyle() == VisualStyle.GAMEHUB) {
            drawGameHub(canvas);
        } else {
            drawOriginal(canvas);
        }
    }

    private void drawGameHub(Canvas canvas) {
        int snappingSize = Math.max(1, controlsView.getSnappingSize());
        Paint paint = controlsView.getPaint();
        boolean isEditMode = controlsView.isEditMode();
        float overlayOpacity = controlsView.getOverlayOpacity();
        float elemOpacity = isEditMode ? Math.max(0.28f, opacity) : opacity;
        float dim = isEditMode ? Math.max(0.55f, overlayOpacity * elemOpacity) : (overlayOpacity * elemOpacity);
        boolean engaged = isEngaged();
        Rect bb = getBoundingBox();

        int accent = resolveAccentColor();
        int brightAccent = resolveBrightAccentColor();

        int fillAlpha = Math.round(90 * dim);
        int strokeAlpha = Math.round(165 * dim);
        int pressedFillAlpha = Math.round(75 * dim);
        int pressedStrokeAlpha = Math.round(235 * dim);
        int textAlpha = Math.round(255 * dim);
        int glassEdgeAlpha = Math.round(75 * dim);

        int fillColor = Color.argb(fillAlpha, 0, 0, 0);
        int strokeColor = Color.argb(strokeAlpha, Color.red(accent), Color.green(accent), Color.blue(accent));
        int pressedFillColor = Color.argb(pressedFillAlpha, Color.red(accent), Color.green(accent), Color.blue(accent));
        int pressedStrokeColor = Color.argb(pressedStrokeAlpha, Color.red(brightAccent), Color.green(brightAccent), Color.blue(brightAccent));
        int textColor = Color.argb(textAlpha, Color.red(engaged ? brightAccent : accent), Color.green(engaged ? brightAccent : accent), Color.blue(engaged ? brightAccent : accent));

        float strokeWidth = Math.max(2f, snappingSize * 0.18f);
        paint.setStrokeWidth(strokeWidth);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setStrokeCap(Paint.Cap.ROUND);
        if (isEditMode && opacity <= 0.01f) {
            paint.setPathEffect(ghostDashEffect);
        }

        switch (type) {
            case BUTTON:
            case EXPANDABLE_BUTTON: {
                float cx = bb.exactCenterX();
                float cy = bb.exactCenterY();
                GameHubLayout.RenderShape triggerShape = GameHubLayout.triggerShapeFor(GameHubLayout.roleFor(this));
                if (triggerShape != null) {
                    GameHubLayout.buildTriggerPath(path, triggerShape, bb.left, bb.top, bb.right, bb.bottom);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(fillColor);
                    canvas.drawPath(path, paint);
                    if (engaged) {
                        paint.setColor(pressedFillColor);
                        canvas.drawPath(path, paint);
                    }
                    drawGameHubGlassOnPath(canvas, paint, path, cx, cy, Math.max(bb.width(), bb.height()) * 0.5f, glassEdgeAlpha);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(engaged ? pressedStrokeColor : strokeColor);
                    canvas.drawPath(path, paint);
                } else {
                    drawGameHubShape(canvas, paint, bb, fillColor, true, shape);
                    if (engaged) drawGameHubShape(canvas, paint, bb, pressedFillColor, true, shape);
                    drawGameHubGlassShape(canvas, paint, bb, glassEdgeAlpha, shape);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(engaged ? pressedStrokeColor : strokeColor);
                    drawGameHubShape(canvas, paint, bb, 0, false, shape);
                }

                if (iconId > 0) {
                    drawIcon(canvas, cx, cy, bb.width(), bb.height(), iconId, engaged ? brightAccent : accent, textAlpha);
                } else {
                    String label = getDisplayText();
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(textColor);
                    paint.setTextSize(Math.min(getTextSizeForWidth(paint, label, bb.width() - strokeWidth * 2), snappingSize * 2f * scale));
                    paint.setTextAlign(Paint.Align.CENTER);
                    paint.setFakeBoldText(true);
                    canvas.drawText(label, cx, cy - ((paint.descent() + paint.ascent()) * 0.5f), paint);
                    paint.setFakeBoldText(false);
                }
                break;
            }
            case STICK: {
                int cx = bb.centerX();
                int cy = bb.centerY();
                float ringRadius = bb.height() * 0.5f;

                paint.setStyle(Paint.Style.FILL);
                paint.setColor(fillColor);
                canvas.drawCircle(cx, cy, ringRadius, paint);
                drawGameHubGlassCircle(canvas, paint, cx, cy, ringRadius, glassEdgeAlpha);

                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(engaged ? pressedStrokeColor : strokeColor);
                canvas.drawCircle(cx, cy, ringRadius - strokeWidth * 0.5f, paint);

                float thumbX = engaged ? getCurrentPosition().x : cx;
                float thumbY = engaged ? getCurrentPosition().y : cy;
                float thumbRadius = ringRadius * 0.46f;
                int thumbFill = Color.argb(Math.round((engaged ? 115 : 75) * dim), Color.red(accent), Color.green(accent), Color.blue(accent));
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(thumbFill);
                canvas.drawCircle(thumbX, thumbY, thumbRadius, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(engaged ? pressedStrokeColor : strokeColor);
                canvas.drawCircle(thumbX, thumbY, thumbRadius - strokeWidth * 0.5f, paint);
                break;
            }
            case D_PAD: {
                float cx = bb.exactCenterX();
                float cy = bb.exactCenterY();
                float radius = Math.min(bb.width(), bb.height()) * 0.5f;
                float[] arrowCenter = new float[2];
                for (int side = 0; side < 4; side++) {
                    path.reset();
                    GameHubLayout.buildDpadArrow(path, side, cx, cy, radius);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(fillColor);
                    canvas.drawPath(path, paint);
                    boolean sidePressed = isDpadSidePressed(side);
                    if (sidePressed) {
                        paint.setColor(pressedFillColor);
                        canvas.drawPath(path, paint);
                    }
                    if (glassEdgeAlpha > 0) {
                        GameHubLayout.dpadArrowCenter(side, cx, cy, radius, arrowCenter);
                        drawGameHubGlassOnPath(canvas, paint, path, arrowCenter[0], arrowCenter[1], radius * 0.5f, glassEdgeAlpha);
                    }
                }
                GameHubLayout.buildDpadArrows(path, cx, cy, radius);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(engaged ? pressedStrokeColor : strokeColor);
                canvas.drawPath(path, paint);
                break;
            }
            case TRACKPAD: {
                float radius = bb.height() * 0.18f;
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(fillColor);
                canvas.drawRoundRect(bb.left, bb.top, bb.right, bb.bottom, radius, radius, paint);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(engaged ? pressedStrokeColor : strokeColor);
                canvas.drawRoundRect(bb.left, bb.top, bb.right, bb.bottom, radius, radius, paint);
                break;
            }
            case RANGE_BUTTON: {
                drawRangeButton(canvas, paint, bb, snappingSize, strokeWidth, fillColor, engaged ? pressedFillColor : fillColor, engaged ? pressedStrokeColor : strokeColor, textColor, glassEdgeAlpha, engaged);
                break;
            }
            case DYNAMIC_STICK: {
                drawDynamicStick(canvas, paint, bb, snappingSize, strokeWidth, dim, accent, brightAccent, strokeColor, fillAlpha);
                break;
            }
            case MOUSE_AREA: {
                if (isEditMode || customAreaAppearanceEnabled) {
                    float mw = bb.width() * 0.5f;
                    float mh = bb.height() * 0.5f;
                    float cx = bb.exactCenterX();
                    float cy = bb.exactCenterY();
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(customAreaAppearanceEnabled
                            ? colorWithAlpha(customAreaColor, customAreaOpacity)
                            : Color.argb(Math.round(fillAlpha * 0.25f), 0, 200, 100));
                    canvas.drawRoundRect(cx - mw, cy - mh, cx + mw, cy + mh, 14f, 14f, paint);
                    paint.setStyle(Paint.Style.STROKE);
                    paint.setColor(customAreaAppearanceEnabled
                            ? colorWithAlpha(customAreaColor, Math.min(1f, customAreaOpacity + 0.25f))
                            : strokeColor);
                    paint.setStrokeWidth(strokeWidth * 0.6f);
                    canvas.drawRoundRect(cx - mw, cy - mh, cx + mw, cy + mh, 14f, 14f, paint);
                    paint.setStrokeWidth(strokeWidth);
                    float ch = snappingSize * 1.4f;
                    canvas.drawLine(cx - ch, cy, cx + ch, cy, paint);
                    canvas.drawLine(cx, cy - ch, cx, cy + ch, paint);
                }
                break;
            }
            case BUTTON_GRID: {
                drawButtonGrid(canvas, paint, bb, snappingSize, strokeWidth, fillColor, pressedFillColor, strokeColor, textColor);
                break;
            }
        }
        paint.setPathEffect(null);
    }

    private boolean isDpadSidePressed(int side) {
        switch (side) {
            case GameHubLayout.DPAD_UP: return states.length > 0 && states[0];
            case GameHubLayout.DPAD_RIGHT: return states.length > 1 && states[1];
            case GameHubLayout.DPAD_DOWN: return states.length > 2 && states[2];
            case GameHubLayout.DPAD_LEFT: return states.length > 3 && states[3];
            default: return false;
        }
    }

    private void drawOriginal(Canvas canvas) {
        int snappingSize = Math.max(1, controlsView.getSnappingSize());
        Paint paint = controlsView.getPaint();
        boolean isEditMode = controlsView.isEditMode();
        float overlayOpacity = controlsView.getOverlayOpacity();
        float elemOpacity = isEditMode ? Math.max(0.28f, opacity) : opacity;
        float dim = isEditMode ? Math.max(0.55f, overlayOpacity * elemOpacity) : (overlayOpacity * elemOpacity);
        boolean engaged = isEngaged();
        Rect bb = getBoundingBox();

        int accent = resolveAccentColor();
        int brightAccent = resolveBrightAccentColor();
        int strokeColor = Color.argb(Math.round(210 * dim), Color.red(engaged ? brightAccent : accent), Color.green(engaged ? brightAccent : accent), Color.blue(engaged ? brightAccent : accent));
        int fillColor = Color.argb(Math.round(80 * dim), 0, 0, 0);
        int textColor = Color.argb(Math.round(240 * dim), 255, 255, 255);
        float strokeWidth = Math.max(2f, snappingSize * 0.24f);
        paint.setStrokeWidth(strokeWidth);
        if (isEditMode && opacity <= 0.01f) {
            paint.setPathEffect(ghostDashEffect);
        }

        switch (type) {
            case BUTTON:
            case EXPANDABLE_BUTTON: {
                float cx = bb.exactCenterX();
                float cy = bb.exactCenterY();
                drawGameHubShape(canvas, paint, bb, engaged ? Color.argb(Math.round(90 * dim), Color.red(accent), Color.green(accent), Color.blue(accent)) : fillColor, true, shape);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(strokeColor);
                drawGameHubShape(canvas, paint, bb, 0, false, shape);
                if (iconId > 0) {
                    drawIcon(canvas, cx, cy, bb.width(), bb.height(), iconId, engaged ? brightAccent : accent, Math.round(240 * dim));
                } else {
                    String label = getDisplayText();
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(textColor);
                    paint.setTextSize(Math.min(getTextSizeForWidth(paint, label, bb.width() - strokeWidth * 2), snappingSize * 2f * scale));
                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(label, cx, cy - ((paint.descent() + paint.ascent()) * 0.5f), paint);
                }
                break;
            }
            case D_PAD:
            case STICK:
            case TRACKPAD:
            case RANGE_BUTTON:
            case DYNAMIC_STICK:
            case MOUSE_AREA:
            case BUTTON_GRID:
                drawGameHub(canvas);
                break;
        }
        paint.setPathEffect(null);
    }

    private void drawDynamicStick(
            Canvas canvas, Paint paint, Rect bb, int snappingSize, float strokeWidth,
            float dim, int accent, int brightAccent, int strokeColor, int fillAlpha) {
        int cx = bb.centerX();
        int cy = bb.centerY();
        float areaHalfW = bb.width() * 0.5f;
        float areaHalfH = bb.height() * 0.5f;

        if (controlsView.isEditMode() || customAreaAppearanceEnabled) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(customAreaAppearanceEnabled
                    ? colorWithAlpha(customAreaColor, customAreaOpacity)
                    : Color.argb(Math.round(fillAlpha * 0.20f), 100, 140, 255));
            canvas.drawRoundRect(cx - areaHalfW, cy - areaHalfH, cx + areaHalfW, cy + areaHalfH, 16f, 16f, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(customAreaAppearanceEnabled
                    ? colorWithAlpha(customAreaColor, Math.min(1f, customAreaOpacity + 0.25f))
                    : strokeColor);
            paint.setStrokeWidth(strokeWidth * 0.5f);
            canvas.drawRoundRect(cx - areaHalfW, cy - areaHalfH, cx + areaHalfW, cy + areaHalfH, 16f, 16f, paint);
            paint.setStrokeWidth(strokeWidth);
        }

        final float LERP = 0.35f;
        if (currentPosition != null && stickVisible) {
            visualStickX += (currentPosition.x - visualStickX) * LERP;
            visualStickY += (currentPosition.y - visualStickY) * LERP;
        }

        if (stickVisible && currentPosition != null) {
            float sRadius = getDynamicStickRadiusPixels();
            float sx = visualStickX;
            float sy = visualStickY;

            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(Math.round(55 * dim), 0, 0, 0));
            canvas.drawCircle(sx, sy, sRadius, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(outerRingActive ? brightAccent : strokeColor);
            canvas.drawCircle(sx, sy, sRadius - strokeWidth * 0.5f, paint);

            float thumbRadius = sRadius * 0.48f;
            float fingerDx = lastFingerX - sx;
            float fingerDy = lastFingerY - sy;
            float fingerDist = (float) Math.sqrt(fingerDx * fingerDx + fingerDy * fingerDy);
            float maxThumbDist = Math.max(1f, sRadius - thumbRadius);
            float thumbX, thumbY;
            if (fingerDist > maxThumbDist) {
                float sc = maxThumbDist / fingerDist;
                thumbX = sx + fingerDx * sc;
                thumbY = sy + fingerDy * sc;
            } else {
                thumbX = lastFingerX;
                thumbY = lastFingerY;
            }
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Color.argb(Math.round(170 * dim), Color.red(outerRingActive ? brightAccent : accent),
                    Color.green(outerRingActive ? brightAccent : accent), Color.blue(outerRingActive ? brightAccent : accent)));
            canvas.drawCircle(thumbX, thumbY, thumbRadius, paint);
        }
    }

    private void drawRangeButton(
            Canvas canvas, Paint paint, Rect bb, int snappingSize, float strokeWidth,
            int fillColor, int pressedFillColor, int strokeColor, int textColor, int glassEdgeAlpha, boolean engaged) {
        Range r = getRange();
        float radius = snappingSize * 0.75f * scale;
        float elementSize = scroller.getElementSize();
        float minTextSize = snappingSize * 2f * scale;
        float scrollOffset = scroller.getScrollOffset();
        byte[] rangeIndex = scroller.getRangeIndex();
        path.reset();

        drawGameHubShape(canvas, paint, bb, fillColor, true, Shape.ROUND_RECT);
        if (engaged) drawGameHubShape(canvas, paint, bb, pressedFillColor, true, Shape.ROUND_RECT);
        drawGameHubGlassShape(canvas, paint, bb, glassEdgeAlpha, Shape.ROUND_RECT);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(strokeColor);
        drawGameHubShape(canvas, paint, bb, 0, false, Shape.ROUND_RECT);

        canvas.save();
        path.addRoundRect(bb.left, bb.top, bb.right, bb.bottom, radius, radius, Path.Direction.CW);
        canvas.clipPath(path);

        if (orientation == 0) {
            float lineTop = bb.top + strokeWidth * 0.5f;
            float lineBottom = bb.bottom - strokeWidth * 0.5f;
            float startX = bb.left - (scrollOffset % elementSize);
            for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                int idx = Math.floorMod(i, r.max);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(strokeColor);
                if (startX > bb.left && startX < bb.right) canvas.drawLine(startX, lineTop, startX, lineBottom, paint);
                String lbl = getRangeTextForIndex(r, idx);
                if (startX < bb.right && startX + elementSize > bb.left) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(textColor);
                    paint.setTextSize(Math.min(getTextSizeForWidth(paint, lbl, elementSize - strokeWidth * 2), minTextSize));
                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(lbl, startX + elementSize * 0.5f, bb.centerY() - ((paint.descent() + paint.ascent()) * 0.5f), paint);
                }
                startX += elementSize;
            }
        } else {
            float lineLeft = bb.left + strokeWidth * 0.5f;
            float lineRight = bb.right - strokeWidth * 0.5f;
            float startY = bb.top - (scrollOffset % elementSize);
            for (byte i = rangeIndex[0]; i < rangeIndex[1]; i++) {
                int idx = Math.floorMod(i, r.max);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(strokeColor);
                if (startY > bb.top && startY < bb.bottom) canvas.drawLine(lineLeft, startY, lineRight, startY, paint);
                String lbl = getRangeTextForIndex(r, idx);
                if (startY < bb.bottom && startY + elementSize > bb.top) {
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(textColor);
                    paint.setTextSize(Math.min(getTextSizeForWidth(paint, lbl, bb.width() - strokeWidth * 2), minTextSize));
                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(lbl, bb.centerX(), startY + elementSize * 0.5f - ((paint.descent() + paint.ascent()) * 0.5f), paint);
                }
                startY += elementSize;
            }
        }
        canvas.restore();
    }

    private void drawButtonGrid(
            Canvas canvas, Paint paint, Rect bb, int snappingSize, float strokeWidth,
            int fillColor, int pressedFillColor, int strokeColor, int textColor) {
        int cols = getEffectiveGridCols();
        int rows = getEffectiveGridRows();
        float gap = getGridSpacingPx();
        float cellW = (bb.width() - gap * (cols - 1)) / cols;
        float cellH = (bb.height() - gap * (rows - 1)) / rows;
        Shape cellShape = getGridCellShape();
        long now = System.currentTimeMillis();

        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int cellIdx = r * cols + c;
                float left = bb.left + c * (cellW + gap);
                float top = bb.top + r * (cellH + gap);
                float right = left + cellW;
                float bottom = top + cellH;
                boolean pressed = cellIdx < states.length && states[cellIdx];
                Rect cellRect = new Rect(Math.round(left), Math.round(top), Math.round(right), Math.round(bottom));
                int cellFillColor = applyGridPressFlash(cellIdx, pressed ? pressedFillColor : fillColor, pressed, now);
                drawShapeForCell(canvas, paint, cellRect, cellFillColor, true, cellShape);
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(strokeColor);
                paint.setStrokeWidth(strokeWidth * 0.5f);
                drawShapeForCell(canvas, paint, cellRect, 0, false, cellShape);
                paint.setStrokeWidth(strokeWidth);

                if (cellIdx < bindings.length) {
                    String label = getGridCellLabel(cellIdx, 4);
                    paint.setStyle(Paint.Style.FILL);
                    paint.setColor(textColor);
                    paint.setTextSize(Math.min(cellH * 0.42f, snappingSize * 1.25f * scale));
                    paint.setTextAlign(Paint.Align.CENTER);
                    canvas.drawText(label, (left + right) * 0.5f, (top + bottom) * 0.5f - ((paint.descent() + paint.ascent()) * 0.5f), paint);
                }
            }
        }
    }

    public void drawEditorSelectionBorder(Canvas canvas) {
        if (!controlsView.isEditMode() || !selected) return;
        Rect bounds = getBoundingBox();
        Paint paint = controlsView.getPaint();
        float strokeWidth = Math.max(2f, controlsView.getSnappingSize() * 0.4f);
        float inset = strokeWidth * 0.5f;
        tmpRectF.set(bounds.left + inset, bounds.top + inset, bounds.right - inset, bounds.bottom - inset);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(strokeWidth);
        paint.setColor(controlsView.getAccentBrightColor());
        paint.setAlpha(255);
        float radius = Math.max(6f, controlsView.getSnappingSize() * 0.75f);
        canvas.drawRoundRect(tmpRectF, radius, radius, paint);
    }

    private void drawGameHubShape(Canvas canvas, Paint paint, Rect bb, int color, boolean fill, Shape overrideShape) {
        if (fill) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
        }
        int snappingSize = Math.max(1, controlsView.getSnappingSize());
        Shape renderShape = overrideShape != null ? overrideShape : Shape.ROUND_RECT;
        switch (renderShape) {
            case CIRCLE:
                canvas.drawCircle(bb.exactCenterX(), bb.exactCenterY(), Math.min(bb.width(), bb.height()) * 0.5f, paint);
                break;
            case RECT:
                canvas.drawRect(bb, paint);
                break;
            case ROUND_RECT: {
                float r = bb.height() * 0.5f;
                canvas.drawRoundRect(bb.left, bb.top, bb.right, bb.bottom, r, r, paint);
                break;
            }
            case SQUARE: {
                float r = snappingSize * 0.85f * scale;
                float size = Math.min(bb.width(), bb.height());
                float left = bb.exactCenterX() - size * 0.5f;
                float top = bb.exactCenterY() - size * 0.5f;
                canvas.drawRoundRect(left, top, left + size, top + size, r, r, paint);
                break;
            }
        }
    }

    private void drawShapeForCell(Canvas canvas, Paint paint, Rect bb, int color, boolean fill, Shape cellShape) {
        if (fill) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(color);
        }
        int snappingSize = Math.max(1, controlsView.getSnappingSize());
        Shape renderShape = cellShape != null ? cellShape : Shape.ROUND_RECT;
        switch (renderShape) {
            case CIRCLE:
                canvas.drawCircle(bb.exactCenterX(), bb.exactCenterY(), Math.min(bb.width(), bb.height()) * 0.5f, paint);
                break;
            case RECT:
                canvas.drawRect(bb, paint);
                break;
            case ROUND_RECT: {
                float r = Math.min(bb.width(), bb.height()) * 0.25f;
                canvas.drawRoundRect(bb.left, bb.top, bb.right, bb.bottom, r, r, paint);
                break;
            }
            case SQUARE: {
                float r = snappingSize * 0.5f * scale;
                float size = Math.min(bb.width(), bb.height());
                float left = bb.exactCenterX() - size * 0.5f;
                float top = bb.exactCenterY() - size * 0.5f;
                canvas.drawRoundRect(left, top, left + size, top + size, r, r, paint);
                break;
            }
        }
    }

    private void drawGameHubGlassShape(Canvas canvas, Paint paint, Rect bb, int edgeAlpha, Shape overrideShape) {
        if (edgeAlpha <= 0) return;
        float cx = bb.exactCenterX();
        float cy = bb.exactCenterY();
        float gradR = Math.max(1f, Math.max(bb.width(), bb.height()) * 0.5f);
        paint.setShader(new RadialGradient(cx, cy, gradR, Color.argb(0, 0, 0, 0), Color.argb(edgeAlpha, 0, 0, 0), Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        int snappingSize = Math.max(1, controlsView.getSnappingSize());
        switch (overrideShape) {
            case CIRCLE:
                canvas.drawCircle(cx, cy, bb.width() * 0.5f, paint);
                break;
            case RECT:
                canvas.drawRect(bb, paint);
                break;
            case ROUND_RECT:
                canvas.drawRoundRect(bb.left, bb.top, bb.right, bb.bottom, bb.height() * 0.5f, bb.height() * 0.5f, paint);
                break;
            case SQUARE:
                canvas.drawRoundRect(bb.left, bb.top, bb.right, bb.bottom, snappingSize * 0.85f * scale, snappingSize * 0.85f * scale, paint);
                break;
        }
        paint.setShader(null);
    }

    private void drawGameHubGlassCircle(Canvas canvas, Paint paint, float cx, float cy, float radius, int edgeAlpha) {
        if (edgeAlpha <= 0 || radius <= 0) return;
        paint.setShader(new RadialGradient(cx, cy, radius, Color.argb(0, 0, 0, 0), Color.argb(edgeAlpha, 0, 0, 0), Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawCircle(cx, cy, radius, paint);
        paint.setShader(null);
    }

    private void drawGameHubGlassOnPath(Canvas canvas, Paint paint, Path path, float cx, float cy, float gradR, int edgeAlpha) {
        if (edgeAlpha <= 0 || gradR <= 0) return;
        paint.setShader(new RadialGradient(cx, cy, gradR, Color.argb(0, 0, 0, 0), Color.argb(edgeAlpha, 0, 0, 0), Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawPath(path, paint);
        paint.setShader(null);
    }

    private void drawIcon(Canvas canvas, float cx, float cy, float width, float height, int iconId, int tintColor, int alpha) {
        Bitmap icon = controlsView.getIcon(iconId);
        if (icon == null) return;
        Paint paint = controlsView.getPaint();
        int prevAlpha = paint.getAlpha();
        ColorFilter prevFilter = paint.getColorFilter();
        try {
            if (iconColorFilter == null || iconColorFilterColor != tintColor) {
                iconColorFilter = new PorterDuffColorFilter(tintColor, PorterDuff.Mode.SRC_IN);
                iconColorFilterColor = tintColor;
            }
            paint.setColorFilter(iconColorFilter);
            paint.setAlpha(alpha);
            iconSourceRect.set(0, 0, icon.getWidth(), icon.getHeight());
            int margin = Math.round(controlsView.getSnappingSize() * (shape == Shape.CIRCLE || shape == Shape.SQUARE ? 2.0f : 1.0f) * scale);
            int halfSize = Math.max(4, Math.round((Math.min(width, height) - margin) * 0.5f));
            iconDestinationRect.set(Math.round(cx - halfSize), Math.round(cy - halfSize), Math.round(cx + halfSize), Math.round(cy + halfSize));
            canvas.drawBitmap(icon, iconSourceRect, iconDestinationRect, paint);
        } finally {
            paint.setAlpha(prevAlpha);
            paint.setColorFilter(prevFilter);
        }
    }

    private float getGridSpacingPx() {
        return Math.max(1, controlsView.getSnappingSize()) * gridSpacing * scale;
    }

    private int applyGridPressFlash(int cellIndex, int fillColor, boolean pressed, long now) {
        if (cellPressTimes == null || cellIndex < 0 || cellIndex >= cellPressTimes.length || cellPressTimes[cellIndex] <= 0) {
            return fillColor;
        }
        long elapsed = now - cellPressTimes[cellIndex];
        if (elapsed >= 0 && elapsed < GRID_FLASH_DURATION_MS) {
            float flashAlpha = 1.0f - (float) elapsed / GRID_FLASH_DURATION_MS;
            int flashColor = Color.argb(Math.round(255 * flashAlpha), 255, 255, 255);
            controlsView.invalidate();
            return pressed ? blendColors(fillColor, flashColor) : flashColor;
        }
        cellPressTimes[cellIndex] = 0;
        return fillColor;
    }

    private static int blendColors(int c1, int c2) {
        return Color.argb(
                (Color.alpha(c1) + Color.alpha(c2)) / 2,
                (Color.red(c1) + Color.red(c2)) / 2,
                (Color.green(c1) + Color.green(c2)) / 2,
                (Color.blue(c1) + Color.blue(c2)) / 2);
    }

    // --- Expandable Button ---
    public boolean shouldDrawExpandedChildren() {
        return type == Type.EXPANDABLE_BUTTON && (expanded || (controlsView.isEditMode() && selected));
    }

    public void drawExpandedChildren(Canvas canvas) {
        if (!shouldDrawExpandedChildren()) return;
        Paint paint = controlsView.getPaint();
        int snappingSize = Math.max(1, controlsView.getSnappingSize());
        float dim = controlsView.getOverlayOpacity();
        int contentAlpha = Math.round(255 * dim);
        int fillAlpha = Math.round(135 * dim);
        int blackFill = Color.argb(fillAlpha, 12, 14, 24);
        float strokeWidth = Math.max(2f, snappingSize * 0.22f);
        Rect childBounds = new Rect();

        for (int index = 0; index < bindings.length; index++) {
            getExpandableChildBounds(index, childBounds);
            int rawAccent = states[index] ? resolveBrightAccentColor() : resolveAccentColor();
            int accent = Color.argb(contentAlpha, Color.red(rawAccent), Color.green(rawAccent), Color.blue(rawAccent));
            drawExpandableShape(canvas, paint, childBounds, blackFill, true);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(strokeWidth);
            paint.setColor(accent);
            drawExpandableShape(canvas, paint, childBounds, accent, false);

            String label = getGridCellLabel(index, 6);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(accent);
            paint.setTextAlign(Paint.Align.CENTER);
            paint.setTextSize(Math.min(getTextSizeForWidth(paint, label, childBounds.width() - strokeWidth * 2), snappingSize * 1.6f * scale));
            canvas.drawText(label, childBounds.centerX(), childBounds.centerY() - ((paint.descent() + paint.ascent()) * 0.5f), paint);
        }
    }

    private void drawExpandableShape(Canvas canvas, Paint paint, Rect bounds, int color, boolean fill) {
        paint.setStyle(fill ? Paint.Style.FILL : Paint.Style.STROKE);
        paint.setColor(color);
        switch (shape) {
            case CIRCLE:
                canvas.drawCircle(bounds.exactCenterX(), bounds.exactCenterY(), Math.min(bounds.width(), bounds.height()) * 0.5f, paint);
                break;
            case RECT:
                canvas.drawRect(bounds, paint);
                break;
            case ROUND_RECT:
            case SQUARE:
                float radius = shape == Shape.ROUND_RECT
                        ? bounds.height() * 0.25f
                        : Math.max(1, controlsView.getSnappingSize()) * 0.75f * scale;
                canvas.drawRoundRect(bounds.left, bounds.top, bounds.right, bounds.bottom, radius, radius, paint);
                break;
        }
    }

    public void getExpandableChildBounds(int index, Rect outBounds) {
        Rect launcher = getBoundingBox();
        int width = launcher.width();
        int height = launcher.height();
        int childWidth = Math.max(1, Math.round(width * expandedChildScale));
        int childHeight = Math.max(1, Math.round(height * expandedChildScale));
        float childCx;
        float childCy;
        float gap = Math.max(1, controlsView.getSnappingSize()) * 0.75f;
        if (expandableLayout == ExpandableLayout.RADIAL) {
            float radius = Math.max(
                    (Math.max(width, height) + Math.max(childWidth, childHeight)) * 0.5f + gap,
                    Math.max(childWidth, childHeight) * bindings.length / (float) (Math.PI * 2.0) + gap);
            double angle = -Math.PI * 0.5 + Math.PI * 2.0 * index / Math.max(1, bindings.length);
            childCx = launcher.centerX() + (float) Math.cos(angle) * radius;
            childCy = launcher.centerY() + (float) Math.sin(angle) * radius;
        } else {
            boolean vertical = expandableDirection == ExpandableDirection.UP || expandableDirection == ExpandableDirection.DOWN;
            int available = vertical
                    ? (expandableDirection == ExpandableDirection.UP ? launcher.top : controlsView.getMaxHeight() - launcher.bottom)
                    : (expandableDirection == ExpandableDirection.LEFT ? launcher.left : controlsView.getMaxWidth() - launcher.right);
            int primarySize = vertical ? childHeight : childWidth;
            int perLane = expanded && expandedItemsPerLane > 0
                    ? expandedItemsPerLane
                    : calculateExpandableItemsPerLane(available, primarySize, gap, bindings.length);
            int step = index % perLane + 1;
            int lane = index / perLane;
            int launcherPrimarySize = vertical ? height : width;
            float distance = launcherPrimarySize * 0.5f + gap + primarySize * 0.5f + (primarySize + gap) * (step - 1);
            childCx = launcher.centerX();
            childCy = launcher.centerY();
            switch (expandableDirection) {
                case UP: childCy -= distance; break;
                case RIGHT: childCx += distance; break;
                case DOWN: childCy += distance; break;
                case LEFT: childCx -= distance; break;
            }
            if (lane > 0) {
                if (vertical) {
                    int crossSign = launcher.centerX() < controlsView.getMaxWidth() / 2 ? 1 : -1;
                    childCx += crossSign * lane * (childWidth + gap);
                } else {
                    int crossSign = launcher.centerY() < controlsView.getMaxHeight() / 2 ? 1 : -1;
                    childCy += crossSign * lane * (childHeight + gap);
                }
            }
        }
        outBounds.set(
                Math.round(childCx - childWidth * 0.5f + expandedOffsetX),
                Math.round(childCy - childHeight * 0.5f + expandedOffsetY),
                Math.round(childCx + childWidth * 0.5f + expandedOffsetX),
                Math.round(childCy + childHeight * 0.5f + expandedOffsetY));
    }

    public int getExpandableChildIndex(float touchX, float touchY) {
        if (type != Type.EXPANDABLE_BUTTON || !expanded) return -1;
        Rect childBounds = new Rect();
        for (int index = bindings.length - 1; index >= 0; index--) {
            getExpandableChildBounds(index, childBounds);
            if (childBounds.contains(Math.round(touchX), Math.round(touchY))) return index;
        }
        return -1;
    }

    public void setExpanded(boolean expanded) {
        if (type != Type.EXPANDABLE_BUTTON || this.expanded == expanded) return;
        if (!expanded) {
            for (int i = 0; i < activeBindingSlots.length; i++) {
                if (activeBindingSlots[i]) releaseBindingSlot(i);
            }
            Arrays.fill(states, false);
            currentPointerId = -1;
            activeExpandableChild = -1;
            expandedOffsetX = 0f;
            expandedOffsetY = 0f;
            expandedItemsPerLane = 0;
            expandedChildScale = 1.0f;
        } else {
            expandedOffsetX = 0f;
            expandedOffsetY = 0f;
            expandedChildScale = 1.0f;
            if (expandableLayout == ExpandableLayout.LIST) {
                Rect launcher = getBoundingBox();
                boolean vertical = expandableDirection == ExpandableDirection.UP || expandableDirection == ExpandableDirection.DOWN;
                int available = vertical
                        ? (expandableDirection == ExpandableDirection.UP ? launcher.top : controlsView.getMaxHeight() - launcher.bottom)
                        : (expandableDirection == ExpandableDirection.LEFT ? launcher.left : controlsView.getMaxWidth() - launcher.right);
                int primarySize = vertical ? launcher.height() : launcher.width();
                expandedItemsPerLane = calculateExpandableItemsPerLane(available, primarySize, Math.max(1, controlsView.getSnappingSize()) * 0.75f, bindings.length);
            }
            this.expanded = true;
            Rect envelope = calculateExpandedEnvelope();
            float fitScale = Math.min(
                    (float) Math.max(1, controlsView.getMaxWidth()) / Math.max(1, envelope.width()),
                    (float) Math.max(1, controlsView.getMaxHeight()) / Math.max(1, envelope.height()));
            if (fitScale < 1.0f) {
                expandedChildScale = Math.max(0.25f, fitScale * 0.95f);
            }
            calculateExpandedOffset();
        }
        this.expanded = expanded;
        controlsView.invalidate();
    }

    private void calculateExpandedOffset() {
        Rect envelope = calculateExpandedEnvelope();
        if (envelope.left < 0) expandedOffsetX = -envelope.left;
        if (envelope.right + expandedOffsetX > controlsView.getMaxWidth()) {
            expandedOffsetX += controlsView.getMaxWidth() - (envelope.right + expandedOffsetX);
        }
        if (envelope.top < 0) expandedOffsetY = -envelope.top;
        if (envelope.bottom + expandedOffsetY > controlsView.getMaxHeight()) {
            expandedOffsetY += controlsView.getMaxHeight() - (envelope.bottom + expandedOffsetY);
        }
    }

    private Rect calculateExpandedEnvelope() {
        Rect launcher = getBoundingBox();
        int minLeft = launcher.left, minTop = launcher.top, maxRight = launcher.right, maxBottom = launcher.bottom;
        Rect childBounds = new Rect();
        for (int i = 0; i < bindings.length; i++) {
            getExpandableChildBounds(i, childBounds);
            minLeft = Math.min(minLeft, childBounds.left);
            minTop = Math.min(minTop, childBounds.top);
            maxRight = Math.max(maxRight, childBounds.right);
            maxBottom = Math.max(maxBottom, childBounds.bottom);
        }
        return new Rect(minLeft, minTop, maxRight, maxBottom);
    }

    public boolean handleExpandableChildDown(int pointerId, float touchX, float touchY) {
        if (currentPointerId != -1) return false;
        int childIndex = getExpandableChildIndex(touchX, touchY);
        if (childIndex < 0) return false;
        currentPointerId = pointerId;
        activeExpandableChild = childIndex;
        states[childIndex] = true;
        pressBindingSlot(childIndex);
        controlsView.invalidate();
        return true;
    }

    public boolean handleExpandableChildMove(int pointerId) {
        return pointerId == currentPointerId && activeExpandableChild >= 0;
    }

    public boolean handleExpandableChildUp(int pointerId) {
        if (pointerId != currentPointerId || activeExpandableChild < 0) return false;
        releaseBindingSlot(activeExpandableChild);
        states[activeExpandableChild] = false;
        activeExpandableChild = -1;
        currentPointerId = -1;
        controlsView.invalidate();
        return true;
    }

    // --- Touch Dispatch ---
    public boolean handleTouchDown(int pointerId, float x, float y) {
        if (type == Type.BUTTON_GRID && gridMultitouchEnabled) {
            return handleGridMultitouchDown(pointerId, x, y);
        }
        // Secondary finger inside an already-active MOUSE_AREA activates 2-finger pinch-to-zoom scroll
        if (type == Type.MOUSE_AREA && currentPointerId != -1 && pinchPointerId == -1 && containsPoint(x, y)) {
            pinchPointerId = pointerId;
            pinchSecondaryPos.set(x, y);
            if (mouseAreaLastPos != null) pinchPrimaryPos.set(mouseAreaLastPos);
            lastPinchDistance = (float) Math.hypot(pinchSecondaryPos.x - pinchPrimaryPos.x, pinchSecondaryPos.y - pinchPrimaryPos.y);
            pinchScrollAccum = 0f;
            return true;
        }
        if (currentPointerId == -1 && containsPoint(x, y)) {
            currentPointerId = pointerId;
            if (type == Type.BUTTON) {
                states[0] = true;
                if (mouseMoveMode) {
                    if (mouseAreaLastPos == null) mouseAreaLastPos = new PointF();
                    mouseAreaLastPos.set(x, y);
                }
                controlsView.invalidate();
                if (isKeepButtonPressedAfterMinTime()) touchTime = System.currentTimeMillis();
                if (!toggleSwitch || !selected || isAndroidKeyboardButton()) {
                    pressBindingSlot(0);
                    pressBindingSlot(1);
                }
                return true;
            } else if (type == Type.RANGE_BUTTON) {
                scroller.handleTouchDown(x, y);
                return true;
            } else if (type == Type.DYNAMIC_STICK) {
                pressHoldKey();
                if (currentPosition == null) currentPosition = new PointF();
                currentPosition.set(x, y);
                stickVisible = true;
                visualStickX = x;
                visualStickY = y;
                lastFingerX = x;
                lastFingerY = y;
                Arrays.fill(states, false);
                controlsView.invalidate();
                return true;
            } else if (type == Type.MOUSE_AREA) {
                pressHoldKey();
                if (mouseAreaLastPos == null) mouseAreaLastPos = new PointF();
                mouseAreaLastPos.set(x, y);
                pinchPrimaryPos.set(x, y);
                return true;
            } else if (type == Type.BUTTON_GRID) {
                int cellIndex = getGridCellIndex(x, y);
                if (cellIndex >= 0 && cellIndex < bindings.length) {
                    states[cellIndex] = true;
                    setCellPressTime(cellIndex, System.currentTimeMillis());
                    pressBindingSlot(cellIndex);
                    controlsView.invalidate();
                }
                return true;
            } else {
                if (type == Type.TRACKPAD || type == Type.STICK) pressHoldKey();
                if (type == Type.TRACKPAD) {
                    if (currentPosition == null) currentPosition = new PointF();
                    currentPosition.set(x, y);
                }
                return handleTouchMove(pointerId, x, y);
            }
        }
        return false;
    }

    public boolean handleTouchMove(int pointerId, float x, float y) {
        if (type == Type.BUTTON_GRID && gridMultitouchEnabled) {
            return handleGridMultitouchMove(pointerId, x, y);
        }
        if (type == Type.MOUSE_AREA && pinchPointerId != -1 && (pointerId == currentPointerId || pointerId == pinchPointerId)) {
            if (pointerId == currentPointerId) {
                pinchPrimaryPos.set(x, y);
                if (mouseAreaLastPos != null) mouseAreaLastPos.set(x, y);
            } else {
                pinchSecondaryPos.set(x, y);
            }
            float dist = (float) Math.hypot(pinchSecondaryPos.x - pinchPrimaryPos.x, pinchSecondaryPos.y - pinchPrimaryPos.y);
            if (lastPinchDistance > 0f) {
                pinchScrollAccum += (dist - lastPinchDistance);
                while (Math.abs(pinchScrollAccum) >= PINCH_SCROLL_STEP_PX) {
                    int step = pinchScrollAccum > 0 ? 120 : -120;
                    controlsView.sendMouseScroll(step);
                    pinchScrollAccum -= (pinchScrollAccum > 0 ? PINCH_SCROLL_STEP_PX : -PINCH_SCROLL_STEP_PX);
                }
            }
            lastPinchDistance = dist;
            return true;
        }
        if (pointerId == currentPointerId && type == Type.BUTTON) {
            if (mouseMoveMode) {
                if (mouseAreaLastPos == null) mouseAreaLastPos = new PointF(x, y);
                float dx = (x - mouseAreaLastPos.x) * mouseSensitivity;
                float dy = (y - mouseAreaLastPos.y) * mouseSensitivity;
                mouseAreaLastPos.set(x, y);
                controlsView.sendRelativeMouseDelta(dx, dy);
                return true;
            }
            if (!swipeable || !controlsView.isSwipeButtonsEnabled()) return false;
            if (!containsPoint(x, y)) handleTouchUp(pointerId);
            return true;
        }
        if (pointerId == currentPointerId && (type == Type.D_PAD || type == Type.STICK || type == Type.TRACKPAD
                || type == Type.DYNAMIC_STICK || type == Type.MOUSE_AREA || type == Type.BUTTON_GRID)) {
            Rect bb = getBoundingBox();
            float radius = bb.width() * 0.5f;

            if (type == Type.DYNAMIC_STICK) {
                lastFingerX = x;
                lastFingerY = y;
                if (currentPosition == null) currentPosition = new PointF(x, y);
                float sRadius = getDynamicStickRadiusPixels();
                float dx = x - currentPosition.x;
                float dy = y - currentPosition.y;
                float dist = (float) Math.sqrt(dx * dx + dy * dy);
                if (dist > sRadius) {
                    dx = dx / dist * sRadius;
                    dy = dy / dist * sRadius;
                    dist = sRadius;
                }
                float normX = sRadius > 0 ? dx / sRadius : 0f;
                float normY = sRadius > 0 ? dy / sRadius : 0f;
                float magnitude = (float) Math.sqrt(normX * normX + normY * normY);
                updateOuterRingState(magnitude);
                dispatchStickValues(normX, normY);
                controlsView.invalidate();
                return true;
            }

            if (type == Type.MOUSE_AREA) {
                if (mouseAreaLastPos == null) mouseAreaLastPos = new PointF(x, y);
                float rawDx = (x - mouseAreaLastPos.x) * mouseSensitivity;
                float rawDy = (y - mouseAreaLastPos.y) * mouseSensitivity;
                mouseAreaLastPos.set(x, y);
                pinchPrimaryPos.set(x, y);
                controlsView.sendRelativeMouseDelta(rawDx, rawDy);
                return true;
            }

            if (type == Type.BUTTON_GRID) {
                int newCell = getGridCellIndex(x, y);
                int oldCell = -1;
                for (int i = 0; i < states.length; i++) if (states[i]) { oldCell = i; break; }
                if (newCell != oldCell) {
                    if (oldCell >= 0 && oldCell < bindings.length) {
                        states[oldCell] = false;
                        releaseBindingSlot(oldCell);
                    }
                    if (newCell >= 0 && newCell < bindings.length) {
                        states[newCell] = true;
                        setCellPressTime(newCell, System.currentTimeMillis());
                        pressBindingSlot(newCell);
                    }
                }
                controlsView.invalidate();
                return true;
            }

            if (type == Type.TRACKPAD) {
                if (currentPosition == null) currentPosition = new PointF(x, y);
                float rawDx = (x - currentPosition.x) * mouseSensitivity;
                float rawDy = (y - currentPosition.y) * mouseSensitivity;
                currentPosition.set(x, y);

                BannerBinding firstBinding = getBindingAt(0);
                if (usesUnifiedGamepadStick()) {
                    if (interpolator == null) interpolator = new CubicBezierInterpolator(0.075f, 0.95f, 0.45f, 0.95f);
                    float vx = Math.abs(rawDx) > TRACKPAD_ACCELERATION_THRESHOLD ? rawDx * STICK_SENSITIVITY : rawDx;
                    float vy = Math.abs(rawDy) > TRACKPAD_ACCELERATION_THRESHOLD ? rawDy * STICK_SENSITIVITY : rawDy;
                    float ix = interpolator.getInterpolation(Math.min(1.0f, Math.abs(vx / TRACKPAD_MAX_SPEED)));
                    float iy = interpolator.getInterpolation(Math.min(1.0f, Math.abs(vy / TRACKPAD_MAX_SPEED)));
                    controlsView.handleStickInput(this, firstBinding, Mathf.clamp(ix * Mathf.sign(vx), -1f, 1f), Mathf.clamp(iy * Mathf.sign(vy), -1f, 1f));
                    for (int i = 0; i < 4; i++) states[i] = true;
                } else {
                    boolean hasMouseMove = false;
                    for (int i = 0; i < 4; i++) {
                        BannerBinding b = getBindingAt(i);
                        if (b == BannerBinding.MOUSE_MOVE_LEFT || b == BannerBinding.MOUSE_MOVE_RIGHT
                                || b == BannerBinding.MOUSE_MOVE_UP || b == BannerBinding.MOUSE_MOVE_DOWN) {
                            hasMouseMove = true;
                        }
                    }
                    if (hasMouseMove) {
                        controlsView.sendRelativeMouseDelta(rawDx, rawDy);
                    } else {
                        boolean[] next = {rawDy <= -TRACKPAD_MIN_SPEED, rawDx >= TRACKPAD_MIN_SPEED, rawDy >= TRACKPAD_MIN_SPEED, rawDx <= -TRACKPAD_MIN_SPEED};
                        for (int i = 0; i < 4; i++) {
                            float val = (i == 1 || i == 3) ? rawDx : rawDy;
                            handleBindingSlot(i, next[i], val);
                            states[i] = next[i];
                        }
                    }
                }
                return true;
            }

            // STICK or D_PAD
            float localX = x - bb.left;
            float localY = y - bb.top;
            float offsetX = localX - radius;
            float offsetY = localY - radius;
            float distSq = offsetX * offsetX + offsetY * offsetY;
            if (radius > 0 && distSq > radius * radius) {
                float angle = (float) Math.atan2(offsetY, offsetX);
                offsetX = (float) Math.cos(angle) * radius;
                offsetY = (float) Math.sin(angle) * radius;
            }
            float deltaX = radius > 0 ? Mathf.clamp(offsetX / radius, -1f, 1f) : 0f;
            float deltaY = radius > 0 ? Mathf.clamp(offsetY / radius, -1f, 1f) : 0f;

            if (type == Type.STICK) {
                if (currentPosition == null) currentPosition = new PointF();
                currentPosition.set(bb.left + deltaX * radius + radius, bb.top + deltaY * radius + radius);
                float magnitude = (float) Math.sqrt(deltaX * deltaX + deltaY * deltaY);
                updateOuterRingState(magnitude);
                dispatchStickValues(deltaX, deltaY);
                controlsView.invalidate();
            } else {
                // D_PAD with hysteresis
                boolean[] next = {
                        deltaY < -dpadDirectionThreshold(0),
                        deltaX > dpadDirectionThreshold(1),
                        deltaY > dpadDirectionThreshold(2),
                        deltaX < -dpadDirectionThreshold(3)
                };
                for (int i = 0; i < 4; i++) {
                    float value = (i == 1 || i == 3) ? deltaX : deltaY;
                    BannerBinding b = getBindingAt(i);
                    boolean state = b.isMouseMove() ? (next[i] || next[(i + 2) % 4]) : next[i];
                    handleBindingSlot(i, state, value);
                    states[i] = state;
                }
                controlsView.invalidate();
            }
            return true;
        }
        if (pointerId == currentPointerId && type == Type.RANGE_BUTTON) {
            scroller.handleTouchMove(x, y);
            return true;
        }
        return false;
    }

    private void dispatchStickValues(float normX, float normY) {
        BannerBinding firstBinding = getBindingAt(0);
        if (usesUnifiedGamepadStick()) {
            float magnitude = (float) Math.sqrt(normX * normX + normY * normY);
            float finalX = 0f, finalY = 0f;
            if (magnitude > deadZone) {
                float sc = Math.min(1.0f, (magnitude - deadZone) * STICK_SENSITIVITY);
                finalX = (normX / magnitude) * sc;
                finalY = (normY / magnitude) * sc;
            }
            controlsView.handleStickInput(this, firstBinding, finalX, finalY);
            for (int i = 0; i < 4; i++) states[i] = true;
        } else {
            boolean[] st = {
                    normY < -directionDeadZone(0),
                    normX > directionDeadZone(1),
                    normY > directionDeadZone(2),
                    normX < -directionDeadZone(3)
            };
            for (int i = 0; i < 4; i++) {
                float value = (i == 1 || i == 3) ? normX : normY;
                BannerBinding b = getBindingAt(i);
                boolean state = b.isMouseMove() ? (st[i] || st[(i + 2) % 4]) : st[i];
                handleBindingSlot(i, state, value);
                states[i] = state;
            }
        }
    }

    private void updateOuterRingState(float magnitude) {
        BannerBinding ring = getOuterRingBinding();
        if (ring == BannerBinding.NONE) return;
        if (!outerRingActive && magnitude >= OUTER_RING_ENGAGE_THRESHOLD) {
            outerRingActive = true;
            controlsView.handleCountedInputEvent(this, ring, true, 0f, true);
        } else if (outerRingActive && magnitude < OUTER_RING_RELEASE_THRESHOLD) {
            outerRingActive = false;
            controlsView.handleCountedInputEvent(this, ring, false, 0f, true);
        }
    }

    public boolean handleTouchUp(int pointerId) {
        if (type == Type.BUTTON_GRID && gridMultitouchEnabled) {
            return handleGridMultitouchUp(pointerId);
        }
        if (type == Type.MOUSE_AREA && pointerId == pinchPointerId) {
            pinchPointerId = -1;
            lastPinchDistance = -1f;
            pinchScrollAccum = 0f;
            return true;
        }
        if (pointerId == currentPointerId) {
            if (type == Type.BUTTON) {
                states[0] = false;
                mouseAreaLastPos = null;
                controlsView.invalidate();
                if (isKeepButtonPressedAfterMinTime() && touchTime != null) {
                    selected = (System.currentTimeMillis() - touchTime) > BUTTON_MIN_TIME_TO_KEEP_PRESSED;
                    if (!selected) {
                        releaseBindingSlot(0);
                        releaseBindingSlot(1);
                    }
                    touchTime = null;
                } else if (!toggleSwitch || selected || isAndroidKeyboardButton()) {
                    releaseBindingSlot(0);
                    releaseBindingSlot(1);
                }
                if (toggleSwitch && !isAndroidKeyboardButton()) {
                    selected = !selected;
                }
            } else {
                for (int i = 0; i < states.length; i++) {
                    if (states[i]) releaseBindingSlot(i);
                    states[i] = false;
                }
                releaseUnifiedGamepadStick();
                releaseHoldKey();
                releaseOuterRing();
                if (type == Type.RANGE_BUTTON) scroller.handleTouchUp();
                if (type == Type.DYNAMIC_STICK) {
                    stickVisible = false;
                    visualStickX = 0f;
                    visualStickY = 0f;
                    lastFingerX = 0f;
                    lastFingerY = 0f;
                }
                if (type == Type.MOUSE_AREA) {
                    mouseAreaLastPos = null;
                    pinchPointerId = -1;
                    lastPinchDistance = -1f;
                    pinchScrollAccum = 0f;
                }
                currentPosition = null;
                controlsView.invalidate();
            }
            currentPointerId = -1;
            return true;
        }
        return false;
    }

    private int getGridCellIndex(float x, float y) {
        int rows = getEffectiveGridRows();
        int cols = getEffectiveGridCols();
        Rect box = getBoundingBox();
        if (box.width() <= 0 || box.height() <= 0) return -1;
        if (x < box.left || x >= box.right || y < box.top || y >= box.bottom) return -1;
        float gap = getGridSpacingPx();
        float cellW = (box.width() - gap * (cols - 1)) / cols;
        float cellH = (box.height() - gap * (rows - 1)) / rows;
        int col = Mathf.clamp((int) ((x - box.left + gap * 0.5f) / Math.max(1f, cellW + gap)), 0, cols - 1);
        int row = Mathf.clamp((int) ((y - box.top + gap * 0.5f) / Math.max(1f, cellH + gap)), 0, rows - 1);
        return row * cols + col;
    }

    private boolean handleGridMultitouchDown(int pointerId, float x, float y) {
        if (!containsPoint(x, y)) return false;
        int cell = getGridCellIndex(x, y);
        if (cell < 0 || cell >= bindings.length) cell = ButtonGridTouchState.NO_CELL;
        if (!buttonGridTouchState.trackPointer(pointerId, cell)) return false;
        if (cell != ButtonGridTouchState.NO_CELL && buttonGridTouchState.getCellOwnerCount(cell) == 1) {
            states[cell] = true;
            setCellPressTime(cell, System.currentTimeMillis());
            pressBindingSlot(cell);
            controlsView.invalidate();
        }
        return true;
    }

    private boolean handleGridMultitouchMove(int pointerId, float x, float y) {
        if (!buttonGridTouchState.isPointerTracked(pointerId)) return false;
        int oldCell = buttonGridTouchState.getPointerCell(pointerId);
        int newCell = getGridCellIndex(x, y);
        if (newCell < 0 || newCell >= bindings.length) newCell = ButtonGridTouchState.NO_CELL;
        if (newCell != oldCell && buttonGridTouchState.movePointer(pointerId, newCell)) {
            if (oldCell != ButtonGridTouchState.NO_CELL && buttonGridTouchState.getCellOwnerCount(oldCell) == 0) {
                states[oldCell] = false;
                releaseBindingSlot(oldCell);
            }
            if (newCell != ButtonGridTouchState.NO_CELL && buttonGridTouchState.getCellOwnerCount(newCell) == 1) {
                states[newCell] = true;
                setCellPressTime(newCell, System.currentTimeMillis());
                pressBindingSlot(newCell);
            }
        }
        controlsView.invalidate();
        return true;
    }

    private boolean handleGridMultitouchUp(int pointerId) {
        if (!buttonGridTouchState.isPointerTracked(pointerId)) return false;
        int cell = buttonGridTouchState.getPointerCell(pointerId);
        buttonGridTouchState.untrackPointer(pointerId);
        if (cell != ButtonGridTouchState.NO_CELL && buttonGridTouchState.getCellOwnerCount(cell) == 0) {
            states[cell] = false;
            releaseBindingSlot(cell);
        }
        controlsView.invalidate();
        return true;
    }

    private void pressBindingSlot(int index) { handleBindingSlot(index, true, 0f); }
    private void releaseBindingSlot(int index) { handleBindingSlot(index, false, 0f); }

    private void handleBindingSlot(int index, boolean state, float value) {
        if (index < 0 || index >= bindings.length) return;
        boolean wasActive = activeBindingSlots[index];
        boolean analogUpdate = state && wasActive && slotContainsMouseMove(index);
        if (state == wasActive && !analogUpdate) return;
        if (!analogUpdate) activeBindingSlots[index] = state;
        if (hasCombo(index)) {
            for (BannerBinding b : getEffectiveBindingsForSlot(index)) {
                if (b.isMouseMove()) {
                    controlsView.handleMouseMoveInput(this, index, b, state, value);
                } else if (!analogUpdate) {
                    controlsView.handleCountedInputEvent(this, b, state, value, false);
                }
            }
            controlsView.sendGamepadUpdate();
        } else {
            BannerBinding binding = getBindingAt(index);
            if (binding.isMouseMove()) controlsView.handleMouseMoveInput(this, index, binding, state, value);
            else if (analogUpdate) controlsView.handleSingleInputEvent(this, binding, true, value);
            else controlsView.handleCountedInputEvent(this, binding, state, value, true);
        }
    }

    private float directionDeadZone(int index) {
        if (index < 0 || index >= activeBindingSlots.length || !activeBindingSlots[index]) return deadZone;
        BannerBinding[] slotBindings = getEffectiveBindingsForSlot(index);
        if (slotBindings.length == 0) return deadZone;
        for (BannerBinding b : slotBindings) if (b == BannerBinding.NONE || !b.isKeyboard()) return deadZone;
        return Math.max(0f, deadZone - KEY_RELEASE_MARGIN);
    }

    private float dpadDirectionThreshold(int index) {
        if (index >= 0 && index < states.length && states[index]) {
            return Math.max(0.05f, DPAD_DEAD_ZONE - KEY_RELEASE_MARGIN);
        }
        return DPAD_DEAD_ZONE;
    }

    private boolean slotContainsMouseMove(int index) {
        if (getBindingAt(index).isMouseMove()) return true;
        BannerBinding[] combo = getCombo(index);
        if (combo == null) return false;
        for (BannerBinding b : combo) if (b != null && b.isMouseMove()) return true;
        return false;
    }

    private void pressHoldKey() {
        BannerBinding hk = getHoldKey();
        if (holdKeyActive || hk == BannerBinding.NONE) return;
        holdKeyActive = true;
        controlsView.handleCountedInputEvent(this, hk, true, 0f, true);
    }

    private void releaseHoldKey() {
        if (!holdKeyActive) return;
        holdKeyActive = false;
        controlsView.handleCountedInputEvent(this, getHoldKey(), false, 0f, true);
    }

    private void releaseOuterRing() {
        if (!outerRingActive) return;
        outerRingActive = false;
        controlsView.handleCountedInputEvent(this, getOuterRingBinding(), false, 0f, true);
    }

    private boolean isKeepButtonPressedAfterMinTime() {
        BannerBinding b = getBindingAt(0);
        return !toggleSwitch && (b == BannerBinding.GAMEPAD_BUTTON_L3 || b == BannerBinding.GAMEPAD_BUTTON_R3);
    }

    boolean usesUnifiedGamepadStick() {
        return (type == Type.STICK || type == Type.DYNAMIC_STICK || type == Type.TRACKPAD)
                && BannerInputDispatcher.isThumbBinding(getBindingAt(0));
    }

    private void releaseUnifiedGamepadStick() {
        if (usesUnifiedGamepadStick()) controlsView.handleStickInput(this, getBindingAt(0), 0f, 0f);
    }

    public void releaseActiveInputs() {
        if (type == Type.EXPANDABLE_BUTTON) setExpanded(false);
        if (activeBindingSlots != null) {
            for (int i = 0; i < activeBindingSlots.length; i++) {
                if (activeBindingSlots[i]) releaseBindingSlot(i);
            }
        }
        if (states != null) Arrays.fill(states, false);
        buttonGridTouchState.clear();
        if (type == Type.BUTTON && selected) {
            releaseBindingSlot(0);
            releaseBindingSlot(1);
            selected = false;
        }
        releaseUnifiedGamepadStick();
        releaseHoldKey();
        releaseOuterRing();
        if (type == Type.RANGE_BUTTON && scroller != null) scroller.releaseActiveInputs();
        if (type == Type.DYNAMIC_STICK) {
            stickVisible = false;
            visualStickX = 0f;
            visualStickY = 0f;
            lastFingerX = 0f;
            lastFingerY = 0f;
        }
        currentPointerId = -1;
        pinchPointerId = -1;
        lastPinchDistance = -1f;
        pinchScrollAccum = 0f;
        currentPosition = null;
        mouseAreaLastPos = null;
        touchTime = null;
        controlsView.invalidate();
    }

    public PointF getCurrentPosition() {
        if (currentPosition == null) currentPosition = new PointF(x, y);
        return currentPosition;
    }

    // --- JSON Serialization (.icp Bannerlator & Winlator-Ludashi cross-compatible) ---
    public JSONObject toJSONObject() {
        try {
            JSONObject obj = sourceJSONObject != null ? new JSONObject(sourceJSONObject.toString()) : new JSONObject();
            obj.put("type", type.name());
            obj.put("shape", shape.name());

            JSONArray bindingsArr = new JSONArray();
            for (BannerBinding binding : bindings) {
                bindingsArr.put(binding != null ? binding.name() : BannerBinding.NONE.name());
            }
            obj.put("bindings", bindingsArr);
            obj.put("scale", Float.valueOf(scale));
            obj.put("x", (double) x / Math.max(1, controlsView.getMaxWidth()));
            obj.put("y", (double) y / Math.max(1, controlsView.getMaxHeight()));
            obj.put("toggleSwitch", toggleSwitch);
            obj.put("swipeable", swipeable);
            obj.put("text", text != null ? text : "");
            obj.put("iconId", iconId);
            if (mouseMoveMode) obj.put("mouseMoveMode", true);
            else obj.remove("mouseMoveMode");
            if (opacity != 1.0f) obj.put("opacity", Float.valueOf(opacity));
            else obj.remove("opacity");
            if (customColor != 0) obj.put("customColor", customColor);
            else obj.remove("customColor");

            if (type == Type.RANGE_BUTTON && range != null) {
                obj.put("range", range.name());
                if (orientation != 0) obj.put("orientation", orientation);
            }
            obj.put("deadZone", Float.valueOf(deadZone));
            if (groupId != null) obj.put("groupId", groupId);
            else obj.remove("groupId");

            if (holdKey != null && holdKey != BannerBinding.NONE) obj.put("holdKey", holdKey.name());
            else obj.remove("holdKey");

            if (outerRingBinding != null && outerRingBinding != BannerBinding.NONE) obj.put("outerRingBinding", outerRingBinding.name());
            else obj.remove("outerRingBinding");

            if (type == Type.DYNAMIC_STICK) {
                obj.put("areaWidthRatio", (double) areaWidth / Math.max(1, controlsView.getMaxWidth()));
                obj.put("areaHeightRatio", (double) areaHeight / Math.max(1, controlsView.getMaxHeight()));
                int shortSide = Math.max(1, Math.min(controlsView.getMaxWidth(), controlsView.getMaxHeight()));
                obj.put("stickRadiusRatio", (double) stickRadius / shortSide);
            } else if (type == Type.MOUSE_AREA) {
                obj.put("areaWidthRatio", (double) areaWidth / Math.max(1, controlsView.getMaxWidth()));
                obj.put("areaHeightRatio", (double) areaHeight / Math.max(1, controlsView.getMaxHeight()));
            }
            if (type == Type.TRACKPAD || type == Type.MOUSE_AREA || (type == Type.BUTTON && mouseMoveMode)) {
                obj.put("mouseSensitivity", Float.valueOf(mouseSensitivity));
            }
            if ((type == Type.DYNAMIC_STICK || type == Type.MOUSE_AREA) && customAreaAppearanceEnabled) {
                obj.put("customAreaAppearanceEnabled", true);
                obj.put("customAreaColor", customAreaColor);
                obj.put("customAreaOpacity", Float.valueOf(customAreaOpacity));
            }
            if (type == Type.BUTTON_GRID) {
                obj.put("gridRows", getEffectiveGridRows());
                obj.put("gridCols", getEffectiveGridCols());
                obj.put("gridMultitouchEnabled", gridMultitouchEnabled);
                if (gridCellShape != null && gridCellShape != Shape.ROUND_RECT) obj.put("gridCellShape", gridCellShape.name());
                if (gridSpacing > 0) obj.put("gridSpacing", Float.valueOf(gridSpacing));
            }
            if (type == Type.EXPANDABLE_BUTTON) {
                obj.put("expandableChildCount", bindings.length);
                obj.put("expandableLayout", expandableLayout.name());
                obj.put("expandableDirection", expandableDirection.name());
            }

            if (comboBindings != null) {
                JSONArray combosArr = new JSONArray();
                for (int i = 0; i < Math.min(bindings.length, comboBindings.length); i++) {
                    BannerBinding[] combo = comboBindings[i];
                    if (combo == null || combo.length == 0) continue;
                    JSONArray entry = new JSONArray();
                    entry.put(i);
                    JSONArray keys = new JSONArray();
                    for (BannerBinding cb : combo) {
                        if (cb != null && cb != BannerBinding.NONE) keys.put(cb.name());
                    }
                    if (keys.length() > 0) {
                        entry.put(keys);
                        combosArr.put(entry);
                    }
                }
                if (combosArr.length() > 0) obj.put("combos", combosArr);
                else obj.remove("combos");
            }
            return obj;
        } catch (JSONException e) {
            return null;
        }
    }
}
