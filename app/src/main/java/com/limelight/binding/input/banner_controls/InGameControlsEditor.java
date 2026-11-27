package com.limelight.binding.input.banner_controls;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.limelight.binding.input.banner_controls.BannerControlElement.ExpandableDirection;
import com.limelight.binding.input.banner_controls.BannerControlElement.ExpandableLayout;
import com.limelight.binding.input.banner_controls.BannerControlElement.Range;
import com.limelight.binding.input.banner_controls.BannerControlElement.Shape;
import com.limelight.binding.input.banner_controls.BannerControlElement.Type;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * In-game visual layout editor combining Bannerlator's floating toolbar & non-blocking
 * side inspector panel with Winlator-Ludashi's 30-step Undo history, Duplicate, Groups,
 * 64-color Theme Palette, Ghost HUD opacity (0%), Drag-to-Camera buttons, and Combo builder.
 */
public class InGameControlsEditor {
    private static final int BG_TOOLBAR = 0xE6141828;
    private static final int BG_PANEL = 0xE6181D30;
    private static final int BG_CONTROL = 0xFF232942;
    private static final int BORDER_ACCENT = 0x884FC3F7;
    private static final int BORDER_SUBTLE = 0x44FFFFFF;
    private static final int ACCENT = 0xFF4FC3F7;
    private static final int TEXT_PRIMARY = 0xFFF2F6FF;
    private static final int TEXT_SECONDARY = 0xFFB0BCD6;
    private static final int DANGER = 0xFFEF5350;
    private static final int MAX_ICON_ID = 39;

    // 64 curated Material-inspired colors (Bannerlator/Ludashi style)
    private static final int[] PALETTE_64 = {
            0xFF4FC3F7, 0xFF29B6F6, 0xFF039BE5, 0xFF0277BD, 0xFF00E5FF, 0xFF00BCD4, 0xFF26A69A, 0xFF00897B,
            0xFF66BB6A, 0xFF43A047, 0xFF2E7D32, 0xFF9CCC65, 0xFFD4E157, 0xFFFFEE58, 0xFFFFCA28, 0xFFFFB300,
            0xFFFFA726, 0xFFFB8C00, 0xFFFF7043, 0xFFF4511E, 0xFFEF5350, 0xFFE53935, 0xFFC62828, 0xFFEC407A,
            0xFFD81B60, 0xFFAB47BC, 0xFF8E24AA, 0xFF7E57C2, 0xFF5E35B1, 0xFF5C6BC0, 0xFF3949AB, 0xFF42A5F5,
            0xFF81D4FA, 0xFF80DEEA, 0xFF80CBC4, 0xFFA5D6A7, 0xFFE6EE9C, 0xFFFFF59D, 0xFFFFE082, 0xFFFFCC80,
            0xFFFFAB91, 0xFFEF9A9A, 0xFFF48FB1, 0xFFCE93D8, 0xFFB39DDB, 0xFF9FA8DA, 0xFF90CAF9, 0xFFB2EBF2,
            0xFFFFFFFF, 0xFFECEFF1, 0xFFCFD8DC, 0xFFB0BEC5, 0xFF90A4AE, 0xFF78909C, 0xFF607D8B, 0xFF546E7A,
            0xFF455A64, 0xFF37474F, 0xFF263238, 0xFFBCAAA4, 0xFF8D6E63, 0xFF6D4C41, 0xFF4E342E, 0xFF1A1A2E
    };

    private final Context context;
    private final FrameLayout rootContainer;
    private final BannerControlsView controlsView;
    @Nullable private final Runnable onEditorClosed;

    private EditorHistory history;
    private View toolbarView;
    private ScrollView inspectorScroll;
    private LinearLayout inspectorBody;
    private TextView inspectorHeader;
    private Button btnDuplicate;
    private Button btnUndo;
    private Button btnRemove;
    private Button btnInspector;
    private boolean inspectorOpen = false;
    private boolean active = false;
    private int selectedGridCellIndex = 0;

    public InGameControlsEditor(
            @NonNull Context context,
            @NonNull FrameLayout rootContainer,
            @NonNull BannerControlsView controlsView,
            @Nullable Runnable onEditorClosed) {
        this.context = context;
        this.rootContainer = rootContainer;
        this.controlsView = controlsView;
        this.onEditorClosed = onEditorClosed;
    }

    public boolean isActive() {
        return active;
    }

    public void show() {
        if (active) return;
        BannerControlsProfile profile = controlsView.getProfile();
        if (profile == null) {
            Toast.makeText(context, "Select or create a control profile first", Toast.LENGTH_SHORT).show();
            return;
        }
        active = true;
        inspectorOpen = false;
        selectedGridCellIndex = 0;
        controlsView.setShowTouchscreenControls(true);
        controlsView.setEditMode(true);

        history = new EditorHistory(profile, controlsView);
        controlsView.setOnEditStartListener(() -> {
            if (history != null) history.begin();
        });
        controlsView.setOnEditEndListener(() -> {
            if (history != null) history.commit();
            refreshToolbarButtons();
        });
        controlsView.setOnEditSelectionChangedListener(() -> {
            selectedGridCellIndex = 0;
            refreshToolbarButtons();
            if (inspectorOpen) {
                if (controlsView.getSelectedElement() != null) {
                    populateInspector(controlsView.getSelectedElement());
                } else {
                    closeInspector();
                }
            }
        });
        controlsView.setOnEditBackgroundTapListener(this::closeInspector);
        controlsView.setOnEditorElementSettingsRequested(element -> {
            if (element != null) {
                selectedGridCellIndex = 0;
                openInspector(element);
            }
        });

        attachToolbar();
        refreshToolbarButtons();
    }

    public void dismiss() {
        if (!active) return;
        active = false;
        closeInspector();
        if (toolbarView != null) {
            rootContainer.removeView(toolbarView);
            toolbarView = null;
        }
        BannerControlsProfile profile = controlsView.getProfile();
        if (profile != null) profile.save();

        controlsView.setOnEditStartListener(null);
        controlsView.setOnEditEndListener(null);
        controlsView.setOnEditSelectionChangedListener(null);
        controlsView.setOnEditBackgroundTapListener(null);
        controlsView.setOnEditorElementSettingsRequested(null);
        controlsView.setEditMode(false);
        history = null;

        if (onEditorClosed != null) {
            onEditorClosed.run();
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private void attachToolbar() {
        LinearLayout bar = new LinearLayout(context);
        bar.setOrientation(LinearLayout.HORIZONTAL);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        GradientDrawable barBg = new GradientDrawable();
        barBg.setColor(BG_TOOLBAR);
        barBg.setCornerRadius(dp(16));
        barBg.setStroke(dp(1), BORDER_ACCENT);
        bar.setBackground(barBg);
        bar.setPadding(dp(8), dp(6), dp(8), dp(6));
        bar.setElevation(dp(12));

        TextView handle = new TextView(context);
        handle.setText(":::");
        handle.setTextColor(ACCENT);
        handle.setTextSize(16f);
        handle.setTypeface(null, Typeface.BOLD);
        handle.setPadding(dp(8), dp(4), dp(10), dp(4));
        bar.addView(handle);

        Button btnAdd = makeToolButton("+ Add", ACCENT, 0xFF09121F);
        btnDuplicate = makeToolButton("Duplicate", BG_CONTROL, TEXT_PRIMARY);
        btnUndo = makeToolButton("Undo", BG_CONTROL, TEXT_PRIMARY);
        btnRemove = makeToolButton("Delete", BG_CONTROL, DANGER);
        btnInspector = makeToolButton("Props", BG_CONTROL, TEXT_PRIMARY);
        Button btnGroups = makeToolButton("Groups", BG_CONTROL, TEXT_PRIMARY);
        Button btnTheme = makeToolButton("Theme", BG_CONTROL, ACCENT);
        Button btnDone = makeToolButton("Save", 0xFF2E7D32, Color.WHITE);

        HorizontalScrollView hsv = new HorizontalScrollView(context);
        hsv.setHorizontalScrollBarEnabled(false);
        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        actions.addView(btnAdd);
        actions.addView(btnInspector);
        actions.addView(btnDuplicate);
        actions.addView(btnUndo);
        actions.addView(btnRemove);
        actions.addView(btnGroups);
        actions.addView(btnTheme);
        actions.addView(btnDone);
        hsv.addView(actions);
        bar.addView(hsv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        lp.topMargin = dp(12);
        toolbarView = bar;
        rootContainer.addView(bar, lp);

        // Drag toolbar by handle
        final float[] dragState = new float[4]; // startRawX, startRawY, startX, startY
        handle.setOnTouchListener((v, ev) -> {
            switch (ev.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    dragState[0] = ev.getRawX();
                    dragState[1] = ev.getRawY();
                    dragState[2] = bar.getTranslationX();
                    dragState[3] = bar.getTranslationY();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    bar.setTranslationX(dragState[2] + (ev.getRawX() - dragState[0]));
                    bar.setTranslationY(dragState[3] + (ev.getRawY() - dragState[1]));
                    return true;
                default:
                    return false;
            }
        });

        btnAdd.setOnClickListener(v -> showAddElementDialog());
        btnDuplicate.setOnClickListener(v -> {
            if (history != null && history.duplicateSelected() != null) {
                refreshToolbarButtons();
                if (inspectorOpen && controlsView.getSelectedElement() != null) {
                    populateInspector(controlsView.getSelectedElement());
                }
            }
        });
        btnUndo.setOnClickListener(v -> {
            if (history != null && history.undo()) {
                closeInspector();
                refreshToolbarButtons();
            }
        });
        btnRemove.setOnClickListener(v -> {
            if (controlsView.removeElement()) {
                closeInspector();
                refreshToolbarButtons();
            }
        });
        btnInspector.setOnClickListener(v -> {
            BannerControlElement sel = controlsView.getSelectedElement();
            if (sel == null) {
                Toast.makeText(context, "Tap an element to edit properties", Toast.LENGTH_SHORT).show();
                return;
            }
            if (inspectorOpen) closeInspector();
            else openInspector(sel);
        });
        btnGroups.setOnClickListener(v -> showGroupsDialog());
        btnTheme.setOnClickListener(v -> showThemeColorDialog());
        btnDone.setOnClickListener(v -> dismiss());
    }

    private void refreshToolbarButtons() {
        boolean hasSelection = controlsView.getSelectedElement() != null;
        setButtonEnabled(btnDuplicate, hasSelection);
        setButtonEnabled(btnRemove, hasSelection);
        setButtonEnabled(btnInspector, hasSelection);
        setButtonEnabled(btnUndo, history != null && history.canUndo());
    }

    private void setButtonEnabled(@Nullable Button btn, boolean enabled) {
        if (btn == null) return;
        btn.setEnabled(enabled);
        btn.setAlpha(enabled ? 1.0f : 0.4f);
    }

    private void openInspector(@NonNull BannerControlElement element) {
        if (!active) return;
        inspectorOpen = true;
        if (inspectorScroll == null) {
            inspectorScroll = new ScrollView(context);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(BG_PANEL);
            bg.setCornerRadius(dp(14));
            bg.setStroke(dp(1), BORDER_ACCENT);
            inspectorScroll.setBackground(bg);
            inspectorScroll.setElevation(dp(11));

            LinearLayout container = new LinearLayout(context);
            container.setOrientation(LinearLayout.VERTICAL);
            container.setPadding(dp(12), dp(10), dp(12), dp(14));

            LinearLayout headerRow = new LinearLayout(context);
            headerRow.setOrientation(LinearLayout.HORIZONTAL);
            headerRow.setGravity(Gravity.CENTER_VERTICAL);

            inspectorHeader = new TextView(context);
            inspectorHeader.setTextColor(ACCENT);
            inspectorHeader.setTextSize(14f);
            inspectorHeader.setTypeface(null, Typeface.BOLD);
            headerRow.addView(inspectorHeader, new LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button closeBtn = makeToolButton("X", BG_CONTROL, TEXT_PRIMARY);
            closeBtn.setOnClickListener(v -> closeInspector());
            headerRow.addView(closeBtn);
            container.addView(headerRow);

            inspectorBody = new LinearLayout(context);
            inspectorBody.setOrientation(LinearLayout.VERTICAL);
            container.addView(inspectorBody);
            inspectorScroll.addView(container);

            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
                    dp(310), ViewGroup.LayoutParams.MATCH_PARENT);
            lp.topMargin = dp(64);
            lp.bottomMargin = dp(12);
            lp.leftMargin = dp(10);
            lp.rightMargin = dp(10);
            rootContainer.addView(inspectorScroll, lp);
        }

        // Anchor side panel opposite to selected element
        int viewW = Math.max(1, controlsView.getWidth());
        boolean elementOnRight = element.getX() > (viewW * 0.5f);
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) inspectorScroll.getLayoutParams();
        lp.gravity = elementOnRight ? (Gravity.START | Gravity.TOP) : (Gravity.END | Gravity.TOP);
        inspectorScroll.setLayoutParams(lp);
        inspectorScroll.setVisibility(View.VISIBLE);

        populateInspector(element);
    }

    private void closeInspector() {
        inspectorOpen = false;
        if (inspectorScroll != null) {
            rootContainer.removeView(inspectorScroll);
            inspectorScroll = null;
            inspectorBody = null;
            inspectorHeader = null;
        }
    }

    private void populateInspector(@NonNull BannerControlElement el) {
        if (inspectorBody == null || inspectorHeader == null) return;
        inspectorBody.removeAllViews();
        BannerControlsProfile profile = controlsView.getProfile();
        if (profile == null) return;

        Type type = el.getType();
        inspectorHeader.setText(type.name().replace("_", " ") + " SETTINGS");

        // Nudge position row
        inspectorBody.addView(sectionLabel("POSITION NUDGE"));
        LinearLayout nudgeRow = new LinearLayout(context);
        nudgeRow.setOrientation(LinearLayout.HORIZONTAL);
        int step = Math.max(4, controlsView.getSnappingSize());
        nudgeRow.addView(makeNudgeBtn("<", () -> moveElementBy(el, -step, 0)));
        nudgeRow.addView(makeNudgeBtn("^", () -> moveElementBy(el, 0, -step)));
        nudgeRow.addView(makeNudgeBtn("v", () -> moveElementBy(el, 0, step)));
        nudgeRow.addView(makeNudgeBtn(">", () -> moveElementBy(el, step, 0)));
        inspectorBody.addView(nudgeRow);

        // Scale slider (non-area controls)
        if (type != Type.DYNAMIC_STICK && type != Type.MOUSE_AREA) {
            int scalePct = Math.round(el.getScale() * 100f);
            TextView scaleLabel = addSliderRow(inspectorBody, "Scale: " + scalePct + "%",
                    250, Math.max(0, scalePct - 50), p -> {
                        int pct = p + 50;
                        el.setScale(pct / 100f);
                        controlsView.invalidate();
                        return "Scale: " + pct + "%";
                    });
            scaleLabel.setPadding(0, dp(6), 0, 0);
        }

        // Per-element Opacity (supports 0% Ghost HUD!)
        int opPct = Math.round(el.getOpacity() * 100f);
        addSliderRow(inspectorBody, formatOpacityLabel(opPct), 100, opPct, p -> {
            el.setOpacity(p / 100f);
            controlsView.invalidate();
            return formatOpacityLabel(p);
        });

        // Custom color + Group
        LinearLayout colorGroupRow = new LinearLayout(context);
        colorGroupRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams cgrLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cgrLp.topMargin = dp(8);
        inspectorBody.addView(colorGroupRow, cgrLp);

        Button btnColor = makeToolButton(el.hasCustomColor() ? "Color *" : "Color", BG_CONTROL,
                el.hasCustomColor() ? (0xFF000000 | el.getCustomColor()) : TEXT_PRIMARY);
        btnColor.setOnClickListener(v -> showElementColorDialog(el));
        colorGroupRow.addView(btnColor, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        String gLabel = el.isInGroup() ? ("Group: " + el.getGroupId()) : "Group: None";
        Button btnGroupAssign = makeToolButton(gLabel, BG_CONTROL, TEXT_PRIMARY);
        btnGroupAssign.setOnClickListener(v -> showAssignGroupDialog(el));
        colorGroupRow.addView(btnGroupAssign, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Type-specific sections
        if (type == Type.BUTTON || type == Type.EXPANDABLE_BUTTON) {
            buildButtonOrExpandableSection(el, type == Type.EXPANDABLE_BUTTON);
        } else if (type == Type.STICK || type == Type.DYNAMIC_STICK || type == Type.TRACKPAD || type == Type.D_PAD) {
            buildDirectionalSection(el, type);
        } else if (type == Type.MOUSE_AREA) {
            buildMouseAreaSection(el);
        } else if (type == Type.RANGE_BUTTON) {
            buildRangeButtonSection(el);
        } else if (type == Type.BUTTON_GRID) {
            buildButtonGridSection(el);
        }
    }

    private void buildButtonOrExpandableSection(BannerControlElement el, boolean isExpandable) {
        // Shape picker
        addSpinnerRow(inspectorBody, "Shape", Shape.names(), el.getShape().ordinal(), idx -> {
            mutateElement(() -> el.setShape(Shape.values()[idx]));
        });

        // Custom Label
        inspectorBody.addView(sectionLabel("CUSTOM TEXT"));
        EditText etText = new EditText(context);
        etText.setText(el.getText());
        etText.setHint("Auto from binding");
        etText.setHintTextColor(0x66FFFFFF);
        etText.setTextColor(TEXT_PRIMARY);
        etText.setTextSize(13f);
        etText.setSingleLine(true);
        etText.setBackground(makeRoundedBg(BG_CONTROL, BORDER_SUBTLE, 8));
        etText.setPadding(dp(10), dp(6), dp(10), dp(6));
        etText.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) {
                el.setText(s != null ? s.toString() : "");
                controlsView.invalidate();
                saveQuietly();
            }
        });
        inspectorBody.addView(etText);

        // Icon Picker
        LinearLayout iconRow = new LinearLayout(context);
        iconRow.setOrientation(LinearLayout.HORIZONTAL);
        iconRow.setPadding(0, dp(8), 0, dp(4));
        Button btnPickIcon = makeToolButton(el.getIconId() > 0 ? "Icon #" + el.getIconId() : "Choose Icon",
                BG_CONTROL, TEXT_PRIMARY);
        btnPickIcon.setOnClickListener(v -> showIconPickerDialog(el));
        iconRow.addView(btnPickIcon, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        inspectorBody.addView(iconRow);

        if (!isExpandable) {
            // Primary binding + Combo
            buildSingleSlotBindingEditor(inspectorBody, el, 0, "Primary Binding");

            // Behavior switches
            addSwitch(inspectorBody, "Toggle Switch (Sticky)", el.isToggleSwitch(), checked ->
                    mutateElement(() -> el.setToggleSwitch(checked)));
            addSwitch(inspectorBody, "Swipeable Chain", el.isSwipeable(), checked ->
                    mutateElement(() -> el.setSwipeable(checked)));
            addSwitch(inspectorBody, "Drag-to-Camera While Held", el.isMouseMoveMode(), checked ->
                    mutateElement(() -> el.setMouseMoveMode(checked)));

            if (el.isMouseMoveMode()) {
                int sensPct = Math.round(el.getMouseSensitivity() * 100f);
                addSliderRow(inspectorBody, "Drag Camera Sensitivity: " + sensPct + "%",
                        490, Math.max(0, sensPct - 10), p -> {
                            int pct = p + 10;
                            el.setMouseSensitivity(pct / 100f);
                            return "Drag Camera Sensitivity: " + pct + "%";
                        });
            }

            // Optional Hold Key
            Button btnHoldKey = makeToolButton("Hold Key: " + el.getHoldKey(), BG_CONTROL, TEXT_SECONDARY);
            btnHoldKey.setOnClickListener(v -> showBindingPickerDialog("Select Hold Key",
                    b -> mutateElement(() -> {
                        el.setHoldKey(b);
                        populateInspector(el);
                    })));
            inspectorBody.addView(btnHoldKey, rowMarginTop(8));
        } else {
            // Expandable settings
            int childCount = el.getExpandableChildCount();
            addSliderRow(inspectorBody, "Child Items: " + childCount,
                    BannerControlElement.MAX_EXPANDABLE_CHILDREN - 1, Math.max(0, childCount - 1), p -> {
                        int cnt = p + 1;
                        el.setExpandableChildCount(cnt);
                        controlsView.invalidate();
                        saveQuietly();
                        return "Child Items: " + cnt;
                    });
            Button btnRebuildChildren = makeToolButton("Refresh Child Binding List", BG_CONTROL, ACCENT);
            btnRebuildChildren.setOnClickListener(v -> populateInspector(el));
            inspectorBody.addView(btnRebuildChildren, rowMarginTop(6));

            addSpinnerRow(inspectorBody, "Expand Layout", new String[]{"Radial Arc", "Line / List"},
                    el.getExpandableLayout() == ExpandableLayout.RADIAL ? 0 : 1,
                    idx -> mutateElement(() -> el.setExpandableLayout(
                            idx == 0 ? ExpandableLayout.RADIAL : ExpandableLayout.LIST)));

            addSpinnerRow(inspectorBody, "Direction", new String[]{"UP", "RIGHT", "DOWN", "LEFT"},
                    el.getExpandableDirection().ordinal(),
                    idx -> mutateElement(() -> el.setExpandableDirection(ExpandableDirection.values()[idx])));

            inspectorBody.addView(sectionLabel("CHILD BINDINGS"));
            for (int i = 0; i < el.getExpandableChildCount(); i++) {
                buildSingleSlotBindingEditor(inspectorBody, el, i, "Child #" + (i + 1));
            }
        }
    }

    private void buildDirectionalSection(BannerControlElement el, Type type) {
        inspectorBody.addView(sectionLabel("QUICK PRESETS"));
        LinearLayout presetRow = new LinearLayout(context);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        presetRow.addView(makePresetBtn("WASD", () -> apply4SlotPreset(el,
                BannerBinding.KEY_W, BannerBinding.KEY_D, BannerBinding.KEY_S, BannerBinding.KEY_A)));
        presetRow.addView(makePresetBtn("L-Stick", () -> apply4SlotPreset(el,
                BannerBinding.GAMEPAD_LEFT_THUMB_UP, BannerBinding.GAMEPAD_LEFT_THUMB_RIGHT,
                BannerBinding.GAMEPAD_LEFT_THUMB_DOWN, BannerBinding.GAMEPAD_LEFT_THUMB_LEFT)));
        presetRow.addView(makePresetBtn("R-Stick", () -> apply4SlotPreset(el,
                BannerBinding.GAMEPAD_RIGHT_THUMB_UP, BannerBinding.GAMEPAD_RIGHT_THUMB_RIGHT,
                BannerBinding.GAMEPAD_RIGHT_THUMB_DOWN, BannerBinding.GAMEPAD_RIGHT_THUMB_LEFT)));
        presetRow.addView(makePresetBtn("D-Pad", () -> apply4SlotPreset(el,
                BannerBinding.GAMEPAD_DPAD_UP, BannerBinding.GAMEPAD_DPAD_RIGHT,
                BannerBinding.GAMEPAD_DPAD_DOWN, BannerBinding.GAMEPAD_DPAD_LEFT)));
        inspectorBody.addView(presetRow);

        String[] dirLabels = {"Up", "Right", "Down", "Left"};
        for (int i = 0; i < 4; i++) {
            buildSingleSlotBindingEditor(inspectorBody, el, i, dirLabels[i]);
        }

        if (type == Type.STICK || type == Type.DYNAMIC_STICK) {
            int dzPct = Math.round(el.getDeadZone() * 100f);
            addSliderRow(inspectorBody, "Deadzone: " + dzPct + "%", 50, dzPct, p -> {
                el.setDeadZone(p / 100f);
                return "Deadzone: " + p + "%";
            });

            Button btnOuterRing = makeToolButton(
                    "Outer-Ring Sprint (>92%): " + el.getOuterRingBinding(), BG_CONTROL, ACCENT);
            btnOuterRing.setOnClickListener(v -> showBindingPickerDialog("Outer-Ring (>92%) Binding",
                    b -> mutateElement(() -> {
                        el.setOuterRingBinding(b);
                        populateInspector(el);
                    })));
            inspectorBody.addView(btnOuterRing, rowMarginTop(8));
        }

        if (type == Type.DYNAMIC_STICK) {
            buildAreaSizeSliders(el, true);
        }
    }

    private void buildMouseAreaSection(BannerControlElement el) {
        buildAreaSizeSliders(el, false);
        int sensPct = Math.round(el.getMouseSensitivity() * 100f);
        addSliderRow(inspectorBody, "Camera Sensitivity: " + sensPct + "%",
                490, Math.max(0, sensPct - 10), p -> {
                    int pct = p + 10;
                    el.setMouseSensitivity(pct / 100f);
                    return "Camera Sensitivity: " + pct + "%";
                });
        addSwitch(inspectorBody, "Show Custom Area Tint", el.isCustomAreaAppearanceEnabled(), checked ->
                mutateElement(() -> {
                    el.setCustomAreaAppearanceEnabled(checked);
                    populateInspector(el);
                }));
        if (el.isCustomAreaAppearanceEnabled()) {
            Button btnTint = makeToolButton("Area Tint Color", BG_CONTROL, TEXT_PRIMARY);
            btnTint.setOnClickListener(v -> showColorGridDialog("Mouse Area Tint", el.getCustomAreaColor(),
                    color -> mutateElement(() -> el.setCustomAreaColor(color)), null));
            inspectorBody.addView(btnTint, rowMarginTop(6));
        }
    }

    private void buildAreaSizeSliders(BannerControlElement el, boolean withStickRadius) {
        int maxW = Math.max(400, controlsView.getMaxWidth());
        int maxH = Math.max(400, controlsView.getMaxHeight());
        addSliderRow(inspectorBody, "Area Width: " + el.getAreaWidth() + "px",
                Math.max(120, maxW - 120), Math.max(0, el.getAreaWidth() - 120), p -> {
                    int val = p + 120;
                    el.setAreaWidth(val);
                    controlsView.invalidate();
                    return "Area Width: " + val + "px";
                });
        addSliderRow(inspectorBody, "Area Height: " + el.getAreaHeight() + "px",
                Math.max(120, maxH - 120), Math.max(0, el.getAreaHeight() - 120), p -> {
                    int val = p + 120;
                    el.setAreaHeight(val);
                    controlsView.invalidate();
                    return "Area Height: " + val + "px";
                });
        if (withStickRadius) {
            int rad = el.getDynamicStickRadiusPixels();
            addSliderRow(inspectorBody, "Stick Radius: " + rad + "px",
                    402, Math.max(0, rad - 48), p -> {
                        int val = p + 48;
                        el.setStickRadius(val);
                        controlsView.invalidate();
                        return "Stick Radius: " + val + "px";
                    });
        }
    }

    private void buildRangeButtonSection(BannerControlElement el) {
        addSpinnerRow(inspectorBody, "Key Range", Range.names(), el.getRange().ordinal(), idx ->
                mutateElement(() -> el.setRange(Range.values()[idx])));
        addSpinnerRow(inspectorBody, "Orientation", new String[]{"Horizontal", "Vertical"},
                el.getOrientation() == 1 ? 1 : 0,
                idx -> mutateElement(() -> el.setOrientation((byte) idx)));
    }

    private void buildButtonGridSection(BannerControlElement el) {
        int rows = el.getEffectiveGridRows();
        int cols = el.getEffectiveGridCols();
        addSliderRow(inspectorBody, "Rows: " + rows, 7, Math.max(0, rows - 1), p -> {
            int r = p + 1;
            el.setGridRows(r);
            controlsView.invalidate();
            saveQuietly();
            return "Rows: " + r;
        });
        addSliderRow(inspectorBody, "Cols: " + cols, 15, Math.max(0, cols - 1), p -> {
            int c = p + 1;
            el.setGridCols(c);
            controlsView.invalidate();
            saveQuietly();
            return "Cols: " + c;
        });
        addSpinnerRow(inspectorBody, "Cell Shape", Shape.names(), el.getGridCellShape().ordinal(), idx ->
                mutateElement(() -> el.setGridCellShape(Shape.values()[idx])));

        int spPct = Math.round(el.getGridSpacing() * 100f);
        addSliderRow(inspectorBody, "Spacing: " + spPct + "%", 200, Math.min(200, spPct), p -> {
            el.setGridSpacing(p / 100f);
            controlsView.invalidate();
            return "Spacing: " + p + "%";
        });
        addSwitch(inspectorBody, "Multi-Touch Grid", el.isGridMultitouchEnabled(), checked ->
                mutateElement(() -> el.setGridMultitouchEnabled(checked)));

        // Cell binding editor
        int totalCells = el.getEffectiveGridRows() * el.getEffectiveGridCols();
        selectedGridCellIndex = Math.max(0, Math.min(totalCells - 1, selectedGridCellIndex));
        String[] cellNames = new String[totalCells];
        for (int i = 0; i < totalCells; i++) {
            cellNames[i] = "Cell #" + (i + 1) + " (" + el.getBindingAt(i) + ")";
        }
        addSpinnerRow(inspectorBody, "Edit Cell", cellNames, selectedGridCellIndex, idx -> {
            selectedGridCellIndex = idx;
            populateInspector(el);
        });
        buildSingleSlotBindingEditor(inspectorBody, el, selectedGridCellIndex,
                "Cell #" + (selectedGridCellIndex + 1));
    }

    private void buildSingleSlotBindingEditor(LinearLayout parent, BannerControlElement el, int slot, String label) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(4), 0, dp(4));

        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextColor(TEXT_SECONDARY);
        tv.setTextSize(12f);
        row.addView(tv, new LinearLayout.LayoutParams(dp(92), ViewGroup.LayoutParams.WRAP_CONTENT));

        boolean hasCombo = el.hasCombo(slot);
        String valueLabel = hasCombo
                ? ("Combo (" + el.getCombo(slot).length + ")")
                : el.getBindingAt(slot).toString();
        Button btnBind = makeToolButton(valueLabel, BG_CONTROL, TEXT_PRIMARY);
        btnBind.setOnClickListener(v -> showBindingPickerDialog("Bind " + label,
                chosen -> mutateElement(() -> {
                    el.setBindingAt(slot, chosen);
                    populateInspector(el);
                })));
        row.addView(btnBind, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Button btnCombo = makeToolButton(hasCombo ? "Combo*" : "Combo", BG_CONTROL, ACCENT);
        btnCombo.setOnClickListener(v -> showComboBuilderDialog(el, slot));
        row.addView(btnCombo);
        parent.addView(row);
    }

    private void apply4SlotPreset(BannerControlElement el, BannerBinding up, BannerBinding right,
                                  BannerBinding down, BannerBinding left) {
        mutateElement(() -> {
            el.setBindingAt(0, up);
            el.setBindingAt(1, right);
            el.setBindingAt(2, down);
            el.setBindingAt(3, left);
            populateInspector(el);
        });
    }

    private void moveElementBy(BannerControlElement el, int dx, int dy) {
        mutateElement(() -> el.setPosition(
                Mathf.clamp(el.getX() + dx, 0, controlsView.getMaxWidth()),
                Mathf.clamp(el.getY() + dy, 0, controlsView.getMaxHeight())));
    }

    private void mutateElement(Runnable action) {
        if (history != null) history.begin();
        action.run();
        controlsView.invalidate();
        saveQuietly();
        if (history != null) history.commit();
        refreshToolbarButtons();
    }

    private void saveQuietly() {
        BannerControlsProfile profile = controlsView.getProfile();
        if (profile != null) profile.save();
    }

    // --- Dialogs ---
    private void showAddElementDialog() {
        String[] labels = {
                "Button", "D-Pad", "Stick (Fixed)", "Dynamic Stick (Floating)",
                "Trackpad", "Mouse Area (Camera + Pinch Zoom)", "Range Button (Keys Strip)",
                "Button Grid", "Expandable Menu (Radial/List)", "Android Keyboard Button"
        };
        Type[] types = {
                Type.BUTTON, Type.D_PAD, Type.STICK, Type.DYNAMIC_STICK,
                Type.TRACKPAD, Type.MOUSE_AREA, Type.RANGE_BUTTON,
                Type.BUTTON_GRID, Type.EXPANDABLE_BUTTON, Type.BUTTON
        };
        new AlertDialog.Builder(context)
                .setTitle("Add Control Element")
                .setItems(labels, (d, which) -> {
                    boolean added = controlsView.addElement(types[which]);
                    if (added && which == labels.length - 1) {
                        BannerControlElement sel = controlsView.getSelectedElement();
                        if (sel != null) {
                            sel.setBindingAt(0, BannerBinding.SHOW_ANDROID_KEYBOARD);
                            saveQuietly();
                            controlsView.invalidate();
                        }
                    }
                    refreshToolbarButtons();
                    if (added && controlsView.getSelectedElement() != null) {
                        openInspector(controlsView.getSelectedElement());
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private interface BindingConsumer {
        void onSelected(BannerBinding binding);
    }

    private void showBindingPickerDialog(String title, BindingConsumer consumer) {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(14), dp(12), dp(14), dp(12));
        container.setBackgroundColor(BG_PANEL);

        EditText search = new EditText(context);
        search.setHint("Filter keys / mouse / gamepad...");
        search.setHintTextColor(0x66FFFFFF);
        search.setTextColor(TEXT_PRIMARY);
        search.setSingleLine(true);
        container.addView(search);

        String[] categories = {"All", "Keyboard", "Mouse", "Gamepad", "Special"};
        final int[] activeCategory = {0};

        HorizontalScrollView catScroll = new HorizontalScrollView(context);
        LinearLayout catRow = new LinearLayout(context);
        catRow.setOrientation(LinearLayout.HORIZONTAL);
        catScroll.addView(catRow);
        container.addView(catScroll);

        android.widget.ListView listView = new android.widget.ListView(context);
        container.addView(listView, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(320)));

        ArrayList<BannerBinding> filtered = new ArrayList<>();
        ArrayAdapter<String> listAdapter = new ArrayAdapter<String>(
                context, android.R.layout.simple_list_item_1, new ArrayList<>()) {
            @NonNull
            @Override
            public View getView(int position, @Nullable View convertView, @NonNull ViewGroup parent) {
                View v = super.getView(position, convertView, parent);
                if (v instanceof TextView) {
                    ((TextView) v).setTextColor(TEXT_PRIMARY);
                    ((TextView) v).setTextSize(13.5f);
                }
                return v;
            }
        };
        listView.setAdapter(listAdapter);

        Runnable rebuild = () -> {
            String query = search.getText().toString().trim().toLowerCase(Locale.US);
            filtered.clear();
            listAdapter.clear();
            for (BannerBinding b : BannerBinding.values()) {
                boolean catMatch;
                switch (activeCategory[0]) {
                    case 1: catMatch = b.isKeyboard(); break;
                    case 2: catMatch = b.isMouse(); break;
                    case 3: catMatch = b.isGamepad(); break;
                    case 4: catMatch = b.isSpecialAction(); break;
                    default: catMatch = true;
                }
                if (!catMatch) continue;
                String display = b.toString();
                if (!query.isEmpty()
                        && !display.toLowerCase(Locale.US).contains(query)
                        && !b.name().toLowerCase(Locale.US).contains(query)) {
                    continue;
                }
                filtered.add(b);
                listAdapter.add(display + "  [" + b.name() + "]");
            }
            listAdapter.notifyDataSetChanged();
        };

        for (int i = 0; i < categories.length; i++) {
            final int catIdx = i;
            Button chip = makeToolButton(categories[i], BG_CONTROL, ACCENT);
            chip.setOnClickListener(v -> {
                activeCategory[0] = catIdx;
                rebuild.run();
            });
            catRow.addView(chip);
        }

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { rebuild.run(); }
        });

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(container)
                .setNegativeButton("Cancel", null)
                .create();

        listView.setOnItemClickListener((parent, view, position, id) -> {
            BannerBinding chosen = filtered.get(position);
            dialog.dismiss();
            consumer.onSelected(chosen);
        });

        rebuild.run();
        dialog.show();
    }

    private void showComboBuilderDialog(BannerControlElement el, int slot) {
        BannerBinding[] existing = el.getCombo(slot);
        ArrayList<BannerBinding> combo = new ArrayList<>();
        if (existing != null) combo.addAll(Arrays.asList(existing));

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(16), dp(12), dp(16), dp(12));
        container.setBackgroundColor(BG_PANEL);

        TextView summary = new TextView(context);
        summary.setTextColor(TEXT_PRIMARY);
        summary.setTextSize(14f);
        container.addView(summary);

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button btnAddKey = makeToolButton("+ Add Key/Btn", ACCENT, 0xFF0A1220);
        Button btnClear = makeToolButton("Clear Combo", BG_CONTROL, DANGER);
        actions.addView(btnAddKey);
        actions.addView(btnClear);
        container.addView(actions, rowMarginTop(10));

        Runnable refreshSummary = () -> {
            if (combo.isEmpty()) {
                summary.setText("No combo keys (uses single slot binding).");
            } else {
                StringBuilder sb = new StringBuilder();
                for (int i = 0; i < combo.size(); i++) {
                    if (i > 0) sb.append(" + ");
                    sb.append(combo.get(i).toString());
                }
                summary.setText("Combo (" + combo.size() + "/" + BannerControlElement.MAX_COMBO_BINDINGS + "): " + sb);
            }
        };
        refreshSummary.run();

        btnAddKey.setOnClickListener(v -> {
            if (combo.size() >= BannerControlElement.MAX_COMBO_BINDINGS) return;
            showBindingPickerDialog("Add Key to Combo", b -> {
                if (b != BannerBinding.NONE && combo.size() < BannerControlElement.MAX_COMBO_BINDINGS) {
                    combo.add(b);
                    refreshSummary.run();
                }
            });
        });

        btnClear.setOnClickListener(v -> {
            combo.clear();
            refreshSummary.run();
        });

        new AlertDialog.Builder(context)
                .setTitle("Combo Builder")
                .setView(container)
                .setPositiveButton("Apply", (d, w) -> mutateElement(() -> {
                    el.setCombo(slot, combo.isEmpty() ? null : combo.toArray(new BannerBinding[0]));
                    populateInspector(el);
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showIconPickerDialog(BannerControlElement el) {
        GridView grid = new GridView(context);
        grid.setNumColumns(5);
        grid.setHorizontalSpacing(dp(8));
        grid.setVerticalSpacing(dp(8));
        grid.setPadding(dp(12), dp(12), dp(12), dp(12));
        grid.setBackgroundColor(BG_PANEL);

        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return MAX_ICON_ID + 1; }
            @Override public Object getItem(int position) { return position; }
            @Override public long getItemId(int position) { return position; }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                LinearLayout cell = new LinearLayout(context);
                cell.setOrientation(LinearLayout.VERTICAL);
                cell.setGravity(Gravity.CENTER);
                cell.setPadding(dp(6), dp(6), dp(6), dp(6));
                boolean isSel = el.getIconId() == position;
                cell.setBackground(makeRoundedBg(BG_CONTROL, isSel ? ACCENT : BORDER_SUBTLE, 8));

                if (position == 0) {
                    TextView none = new TextView(context);
                    none.setText("None");
                    none.setTextColor(TEXT_PRIMARY);
                    none.setGravity(Gravity.CENTER);
                    none.setHeight(dp(40));
                    cell.addView(none);
                } else {
                    ImageView iv = new ImageView(context);
                    iv.setLayoutParams(new LinearLayout.LayoutParams(dp(40), dp(40)));
                    try (InputStream is = context.getAssets().open("banner_controls/icons/" + position + ".png")) {
                        Bitmap bmp = BitmapFactory.decodeStream(is);
                        iv.setImageBitmap(bmp);
                    } catch (IOException ignored) {}
                    cell.addView(iv);
                }
                return cell;
            }
        });

        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("Choose Button Icon")
                .setView(grid)
                .setNegativeButton("Cancel", null)
                .create();

        grid.setOnItemClickListener((parent, view, position, id) -> {
            dialog.dismiss();
            mutateElement(() -> {
                el.setIconId(position);
                populateInspector(el);
            });
        });
        dialog.show();
    }

    private void showGroupsDialog() {
        BannerControlsProfile profile = controlsView.getProfile();
        if (profile == null) return;

        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(16), dp(12), dp(16), dp(12));
        container.setBackgroundColor(BG_PANEL);

        LinearLayout addRow = new LinearLayout(context);
        addRow.setOrientation(LinearLayout.HORIZONTAL);
        EditText etNewGroup = new EditText(context);
        etNewGroup.setHint("New group name (e.g. Combat, Menu)");
        etNewGroup.setHintTextColor(0x66FFFFFF);
        etNewGroup.setTextColor(TEXT_PRIMARY);
        etNewGroup.setSingleLine(true);
        Button btnCreate = makeToolButton("+ Add", ACCENT, 0xFF0A1220);
        addRow.addView(etNewGroup, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        addRow.addView(btnCreate);
        container.addView(addRow);

        LinearLayout listHolder = new LinearLayout(context);
        listHolder.setOrientation(LinearLayout.VERTICAL);
        listHolder.setPadding(0, dp(10), 0, 0);
        container.addView(listHolder);

        Runnable rebuildList = () -> {
            listHolder.removeAllViews();
            if (profile.getGroups().isEmpty()) {
                TextView empty = new TextView(context);
                empty.setText("No groups yet. Create one above to toggle HUD layers.");
                empty.setTextColor(TEXT_SECONDARY);
                listHolder.addView(empty);
                return;
            }
            for (BannerControlsProfile.GroupInfo g : profile.getGroups().values()) {
                int count = profile.getGroupElementCount(g.getName());
                addSwitch(listHolder, g.getName() + " (" + count + " items)", g.isVisible(), checked -> {
                    profile.setGroupVisible(g.getName(), checked);
                    profile.save();
                    controlsView.invalidate();
                });
            }
        };
        rebuildList.run();

        btnCreate.setOnClickListener(v -> {
            String name = etNewGroup.getText().toString().trim();
            if (!name.isEmpty()) {
                profile.addGroup(name);
                profile.save();
                etNewGroup.setText("");
                rebuildList.run();
            }
        });

        new AlertDialog.Builder(context)
                .setTitle("Control Groups (HUD Layers)")
                .setView(container)
                .setPositiveButton("Done", null)
                .show();
    }

    private void showAssignGroupDialog(BannerControlElement el) {
        BannerControlsProfile profile = controlsView.getProfile();
        if (profile == null) return;
        ArrayList<String> names = new ArrayList<>();
        names.add("(None)");
        for (BannerControlsProfile.GroupInfo info : profile.getGroups().values()) {
            names.add(info.getName());
        }
        names.add("+ Create New Group...");
        new AlertDialog.Builder(context)
                .setTitle("Assign Control Group")
                .setItems(names.toArray(new String[0]), (d, which) -> {
                    if (which == 0) {
                        mutateElement(() -> {
                            el.setGroupId(null);
                            populateInspector(el);
                        });
                    } else if (which == names.size() - 1) {
                        EditText input = new EditText(context);
                        input.setHint("Group name");
                        input.setSingleLine(true);
                        new AlertDialog.Builder(context)
                                .setTitle("New Group")
                                .setView(input)
                                .setPositiveButton("Assign", (d2, w2) -> {
                                    String gName = input.getText().toString().trim();
                                    if (!gName.isEmpty()) {
                                        profile.addGroup(gName);
                                        mutateElement(() -> {
                                            el.setGroupId(gName);
                                            populateInspector(el);
                                        });
                                    }
                                })
                                .setNegativeButton("Cancel", null)
                                .show();
                    } else {
                        String chosen = names.get(which);
                        mutateElement(() -> {
                            el.setGroupId(chosen);
                            populateInspector(el);
                        });
                    }
                })
                .show();
    }

    private void showThemeColorDialog() {
        BannerControlsProfile profile = controlsView.getProfile();
        if (profile == null) return;
        showColorGridDialog("Profile Theme Accent Color", profile.getEffectiveAccentColor(),
                color -> mutateElement(() -> profile.setThemeColor(color)),
                () -> mutateElement(() -> {
                    profile.setThemeColor(0);
                    profile.setCustomAccentEnabled(false);
                }));
    }

    private void showElementColorDialog(BannerControlElement el) {
        int current = el.hasCustomColor() ? el.getCustomColor() : ACCENT;
        showColorGridDialog("Element Custom Color", current,
                color -> mutateElement(() -> {
                    el.setCustomColor(color);
                    populateInspector(el);
                }),
                () -> mutateElement(() -> {
                    el.setCustomColor(0);
                    populateInspector(el);
                }));
    }

    private interface ColorConsumer {
        void accept(int argb);
    }

    private void showColorGridDialog(String title, int initialColor,
                                     ColorConsumer onPick, @Nullable Runnable onReset) {
        LinearLayout container = new LinearLayout(context);
        container.setOrientation(LinearLayout.VERTICAL);
        container.setPadding(dp(14), dp(12), dp(14), dp(12));
        container.setBackgroundColor(BG_PANEL);

        GridLayout grid = new GridLayout(context);
        grid.setColumnCount(8);
        container.addView(grid);

        EditText hexInput = new EditText(context);
        hexInput.setHint("#RRGGBB");
        hexInput.setText(String.format(Locale.US, "#%06X", initialColor & 0x00FFFFFF));
        hexInput.setTextColor(TEXT_PRIMARY);
        hexInput.setHintTextColor(0x66FFFFFF);
        hexInput.setSingleLine(true);
        LinearLayout.LayoutParams hexLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        hexLp.topMargin = dp(10);
        container.addView(hexInput, hexLp);

        AlertDialog.Builder builder = new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(container)
                .setPositiveButton("Apply Hex", (d, w) -> {
                    try {
                        String raw = hexInput.getText().toString().trim();
                        if (!raw.startsWith("#")) raw = "#" + raw;
                        int parsed = Color.parseColor(raw);
                        onPick.accept(0xFF000000 | (parsed & 0x00FFFFFF));
                    } catch (IllegalArgumentException ignored) {
                        Toast.makeText(context, "Invalid hex color", Toast.LENGTH_SHORT).show();
                    }
                })
                .setNegativeButton("Cancel", null);
        if (onReset != null) {
            builder.setNeutralButton("Reset Default", (d, w) -> onReset.run());
        }
        AlertDialog dialog = builder.create();

        for (int swatch : PALETTE_64) {
            View tile = new View(context);
            GradientDrawable tileBg = new GradientDrawable();
            tileBg.setColor(swatch);
            tileBg.setCornerRadius(dp(6));
            tileBg.setStroke(dp(1), 0x66FFFFFF);
            tile.setBackground(tileBg);
            GridLayout.LayoutParams tp = new GridLayout.LayoutParams();
            tp.width = dp(28);
            tp.height = dp(28);
            tp.setMargins(dp(3), dp(3), dp(3), dp(3));
            tile.setOnClickListener(v -> {
                dialog.dismiss();
                onPick.accept(swatch);
            });
            grid.addView(tile, tp);
        }

        dialog.show();
    }

    // --- UI Helpers ---
    private static String formatOpacityLabel(int pct) {
        return pct == 0 ? "Opacity: 0% (Ghost HUD)" : ("Opacity: " + pct + "%");
    }

    private interface SliderLabelUpdater {
        String onChanged(int progress);
    }

    private TextView addSliderRow(LinearLayout parent, String initialLabel, int max, int progress,
                                  SliderLabelUpdater updater) {
        TextView tv = new TextView(context);
        tv.setText(initialLabel);
        tv.setTextColor(TEXT_PRIMARY);
        tv.setTextSize(12.5f);
        tv.setPadding(0, dp(6), 0, dp(2));
        parent.addView(tv);

        SeekBar seek = new SeekBar(context);
        seek.setMax(Math.max(1, max));
        seek.setProgress(Mathf.clamp(progress, 0, Math.max(1, max)));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int p, boolean fromUser) {
                if (fromUser) tv.setText(updater.onChanged(p));
            }

            @Override
            public void onStartTrackingTouch(SeekBar seekBar) {
                if (history != null) history.begin();
            }

            @Override
            public void onStopTrackingTouch(SeekBar seekBar) {
                saveQuietly();
                if (history != null) history.commit();
                refreshToolbarButtons();
            }
        });
        parent.addView(seek);
        return tv;
    }

    private interface IntConsumer {
        void accept(int idx);
    }

    private void addSpinnerRow(LinearLayout parent, String label, String[] options, int initialIdx, IntConsumer onPick) {
        parent.addView(sectionLabel(label.toUpperCase(Locale.US)));
        Spinner spinner = new Spinner(context);
        spinner.setBackground(makeRoundedBg(BG_CONTROL, BORDER_SUBTLE, 8));
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, options);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        spinner.setAdapter(adapter);
        spinner.setSelection(Math.max(0, Math.min(options.length - 1, initialIdx)), false);
        spinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> p, View view, int pos, long id) {
                if (view instanceof TextView) ((TextView) view).setTextColor(TEXT_PRIMARY);
                onPick.accept(pos);
            }

            @Override
            public void onNothingSelected(AdapterView<?> p) {}
        });
        parent.addView(spinner);
    }

    private interface BoolConsumer {
        void accept(boolean value);
    }

    private void addSwitch(LinearLayout parent, String label, boolean initial, BoolConsumer onToggle) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(5), 0, dp(5));
        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextColor(TEXT_PRIMARY);
        tv.setTextSize(12.5f);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Switch sw = new Switch(context);
        sw.setChecked(initial);
        sw.setOnCheckedChangeListener((b, c) -> onToggle.accept(c));
        row.addView(sw);
        parent.addView(row);
    }

    private TextView sectionLabel(String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(TEXT_SECONDARY);
        tv.setTextSize(10.5f);
        tv.setTypeface(null, Typeface.BOLD);
        tv.setPadding(0, dp(8), 0, dp(3));
        return tv;
    }

    private Button makeToolButton(String label, int bgColor, int textColor) {
        Button btn = new Button(context);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(12f);
        btn.setTextColor(textColor);
        btn.setBackground(makeRoundedBg(bgColor, BORDER_SUBTLE, 8));
        btn.setMinimumHeight(dp(34));
        btn.setMinWidth(0);
        btn.setMinimumWidth(0);
        btn.setPadding(dp(10), dp(4), dp(10), dp(4));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        btn.setLayoutParams(lp);
        return btn;
    }

    private Button makeNudgeBtn(String label, Runnable action) {
        Button btn = makeToolButton(label, BG_CONTROL, ACCENT);
        btn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btn.setOnClickListener(v -> action.run());
        return btn;
    }

    private Button makePresetBtn(String label, Runnable action) {
        Button btn = makeToolButton(label, BG_CONTROL, ACCENT);
        btn.setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        btn.setOnClickListener(v -> action.run());
        return btn;
    }

    private LinearLayout.LayoutParams rowMarginTop(int topDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(topDp);
        return lp;
    }

    private GradientDrawable makeRoundedBg(int fill, int stroke, int radiusDp) {
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(fill);
        bg.setCornerRadius(dp(radiusDp));
        bg.setStroke(dp(1), stroke);
        return bg;
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
