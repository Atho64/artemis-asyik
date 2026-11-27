package com.limelight.binding.input.banner_controls;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Dark-glass controls profile selector, manager, and runtime settings dialog.
 * Works both during an active stream (in Game) and pre-game (in StreamSettings).
 */
public class BannerControlsProfileDialog {
    public interface Callbacks {
        void onProfileSelected(@Nullable BannerControlsProfile profile);
        void onControlsVisibilityChanged(boolean visible);
        void onSettingsChanged();
        @Nullable default Runnable getEditLayoutAction() { return null; }
        default void onRequestImportIcp() {}
        default void onRequestExportIcp(@NonNull BannerControlsProfile profile) {}
    }

    private static final int BG_CARD = 0xFF161A2B;
    private static final int BG_SECTION = 0xFF1F253D;
    private static final int BORDER_SUBTLE = 0x44FFFFFF;
    private static final int ACCENT = 0xFF4FC3F7;
    private static final int TEXT_PRIMARY = 0xFFF2F6FF;
    private static final int TEXT_SECONDARY = 0xFFB0BCD6;
    private static final int DANGER = 0xFFEF5350;

    private final Context context;
    private final BannerControlsManager manager;
    private final BannerSessionPrefs prefs;
    @Nullable private final String gameKey;
    @Nullable private final String gameDisplayName;
    @Nullable private final BannerControlsView controlsView;
    private final Callbacks callbacks;

    private AlertDialog dialog;
    private Spinner profileSpinner;
    private List<BannerControlsProfile> spinnerProfiles = new ArrayList<>();
    private boolean updatingSpinner = false;

    public BannerControlsProfileDialog(
            @NonNull Context context,
            @NonNull BannerControlsManager manager,
            @NonNull BannerSessionPrefs prefs,
            @Nullable String gameKey,
            @Nullable String gameDisplayName,
            @Nullable BannerControlsView controlsView,
            @NonNull Callbacks callbacks) {
        this.context = context;
        this.manager = manager;
        this.prefs = prefs;
        this.gameKey = gameKey;
        this.gameDisplayName = gameDisplayName;
        this.controlsView = controlsView;
        this.callbacks = callbacks;
    }

    public void show() {
        ScrollView scrollView = new ScrollView(context);
        scrollView.setBackgroundColor(BG_CARD);

        LinearLayout root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        int pad = dp(18);
        root.setPadding(pad, dp(16), pad, dp(16));
        scrollView.addView(root);

        // Header
        TextView title = new TextView(context);
        title.setText("On-Screen Controls");
        title.setTextColor(TEXT_PRIMARY);
        title.setTextSize(19f);
        title.setTypeface(null, Typeface.BOLD);
        root.addView(title);

        TextView subtitle = new TextView(context);
        String scopeLabel = (gameKey != null && !gameKey.isEmpty() && prefs.isRememberPerGame())
                ? "Game profile scope: " + (gameDisplayName != null && !gameDisplayName.isEmpty() ? gameDisplayName : gameKey)
                : "Global default profile scope";
        subtitle.setText(scopeLabel);
        subtitle.setTextColor(ACCENT);
        subtitle.setTextSize(12.5f);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.bottomMargin = dp(12);
        root.addView(subtitle, subLp);

        // Profile section
        LinearLayout profileCard = createSectionCard();
        root.addView(profileCard);

        profileCard.addView(createSectionLabel("ACTIVE PROFILE"));
        profileSpinner = createDarkSpinner();
        LinearLayout.LayoutParams spLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        spLp.topMargin = dp(4);
        spLp.bottomMargin = dp(10);
        profileCard.addView(profileSpinner, spLp);

        // CRUD buttons row
        LinearLayout crudRow = createButtonRow();
        Button btnNew = createActionButton("New", BG_SECTION, TEXT_PRIMARY);
        Button btnDuplicate = createActionButton("Copy", BG_SECTION, TEXT_PRIMARY);
        Button btnRename = createActionButton("Rename", BG_SECTION, TEXT_PRIMARY);
        Button btnDelete = createActionButton("Delete", BG_SECTION, DANGER);
        crudRow.addView(btnNew, weightedParams());
        crudRow.addView(btnDuplicate, weightedParams());
        crudRow.addView(btnRename, weightedParams());
        crudRow.addView(btnDelete, weightedParams());
        profileCard.addView(crudRow);

        // Import/Export row
        LinearLayout ioRow = createButtonRow();
        ((LinearLayout.LayoutParams) ioRow.getLayoutParams()).topMargin = dp(8);
        Button btnImport = createActionButton("Import .icp", BG_SECTION, ACCENT);
        Button btnExport = createActionButton("Export .icp", BG_SECTION, ACCENT);
        ioRow.addView(btnImport, weightedParams());
        ioRow.addView(btnExport, weightedParams());
        profileCard.addView(ioRow);

        // Edit layout CTA when in-game
        Runnable editLayoutAction = callbacks.getEditLayoutAction();
        if (editLayoutAction != null) {
            Button btnEditLayout = createActionButton("Edit Layout on Screen", ACCENT, 0xFF0A1220);
            btnEditLayout.setTypeface(null, Typeface.BOLD);
            LinearLayout.LayoutParams editLp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            editLp.topMargin = dp(10);
            profileCard.addView(btnEditLayout, editLp);
            btnEditLayout.setOnClickListener(v -> {
                if (dialog != null) dialog.dismiss();
                editLayoutAction.run();
            });
        }

        // Settings section
        LinearLayout settingsCard = createSectionCard();
        LinearLayout.LayoutParams scLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        scLp.topMargin = dp(12);
        root.addView(settingsCard, scLp);

        settingsCard.addView(createSectionLabel("SESSION & BEHAVIOR"));

        Switch swVisible = addSwitchRow(settingsCard, "Show On-Screen Controls",
                prefs.isControlsVisible(gameKey));
        swVisible.setOnCheckedChangeListener((btn, checked) -> {
            prefs.setControlsVisible(gameKey, checked);
            if (controlsView != null) controlsView.setShowTouchscreenControls(checked);
            callbacks.onControlsVisibilityChanged(checked);
        });

        Switch swRememberGame = addSwitchRow(settingsCard, "Remember Profile & Visibility per Game",
                prefs.isRememberPerGame());
        swRememberGame.setOnCheckedChangeListener((btn, checked) -> {
            prefs.setRememberPerGame(checked);
            subtitle.setText((gameKey != null && !gameKey.isEmpty() && checked)
                    ? "Game profile scope: " + (gameDisplayName != null && !gameDisplayName.isEmpty() ? gameDisplayName : gameKey)
                    : "Global default profile scope");
            refreshProfileSpinner(true);
            callbacks.onSettingsChanged();
        });

        // Visual style row
        LinearLayout styleRow = new LinearLayout(context);
        styleRow.setOrientation(LinearLayout.HORIZONTAL);
        styleRow.setGravity(Gravity.CENTER_VERTICAL);
        styleRow.setPadding(0, dp(8), 0, dp(4));
        TextView styleLabel = new TextView(context);
        styleLabel.setText("Visual Style");
        styleLabel.setTextColor(TEXT_PRIMARY);
        styleLabel.setTextSize(14f);
        styleRow.addView(styleLabel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Spinner styleSpinner = createDarkSpinner();
        ArrayAdapter<String> styleAdapter = new ArrayAdapter<>(context,
                android.R.layout.simple_spinner_item, new String[]{"GameHub Glass", "Classic"});
        styleAdapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        styleSpinner.setAdapter(styleAdapter);
        styleSpinner.setSelection(prefs.getVisualStyle() == VisualStyle.GAMEHUB ? 0 : 1, false);
        styleSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                styleTextViewWhite(view);
                VisualStyle style = pos == 0 ? VisualStyle.GAMEHUB : VisualStyle.ORIGINAL;
                prefs.setVisualStyle(style);
                if (controlsView != null) controlsView.setVisualStyle(style);
                callbacks.onSettingsChanged();
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });
        styleRow.addView(styleSpinner, new LinearLayout.LayoutParams(dp(160), ViewGroup.LayoutParams.WRAP_CONTENT));
        settingsCard.addView(styleRow);

        // Global Opacity SeekBar
        int opacityPct = Math.round(prefs.getOverlayOpacity() * 100f);
        TextView opacityLabel = new TextView(context);
        opacityLabel.setText(String.format(Locale.US, "Overlay Opacity: %d%%", opacityPct));
        opacityLabel.setTextColor(TEXT_PRIMARY);
        opacityLabel.setTextSize(14f);
        opacityLabel.setPadding(0, dp(8), 0, dp(4));
        settingsCard.addView(opacityLabel);

        SeekBar opacitySeek = new SeekBar(context);
        opacitySeek.setMax(95); // 5..100
        opacitySeek.setProgress(Math.max(0, opacityPct - 5));
        opacitySeek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                int pct = progress + 5;
                opacityLabel.setText(String.format(Locale.US, "Overlay Opacity: %d%%", pct));
                float op = pct / 100f;
                prefs.setOverlayOpacity(op);
                if (controlsView != null) controlsView.setOverlayOpacity(op);
            }

            @Override public void onStartTrackingTouch(SeekBar seekBar) {}
            @Override public void onStopTrackingTouch(SeekBar seekBar) { callbacks.onSettingsChanged(); }
        });
        settingsCard.addView(opacitySeek);

        Switch swHaptics = addSwitchRow(settingsCard, "Haptic Feedback on Press", prefs.isHapticsEnabled());
        swHaptics.setOnCheckedChangeListener((b, c) -> {
            prefs.setHapticsEnabled(c);
            if (controlsView != null) controlsView.setHapticsEnabled(c);
            callbacks.onSettingsChanged();
        });

        Switch swAutoHide = addSwitchRow(settingsCard, "Auto-Hide Controls After 5s Idle", prefs.isAutoHideTimeoutEnabled());
        swAutoHide.setOnCheckedChangeListener((b, c) -> {
            prefs.setAutoHideTimeoutEnabled(c);
            if (controlsView != null) controlsView.setAutoHideTimeoutEnabled(c);
            callbacks.onSettingsChanged();
        });

        Switch swSwipeButtons = addSwitchRow(settingsCard, "Swipe Chaining: Buttons", prefs.isSwipeButtonsEnabled());
        swSwipeButtons.setOnCheckedChangeListener((b, c) -> {
            prefs.setSwipeButtonsEnabled(c);
            if (controlsView != null) controlsView.setSwipeButtonsEnabled(c);
            callbacks.onSettingsChanged();
        });

        Switch swSwipeDpad = addSwitchRow(settingsCard, "Swipe Chaining: D-Pad", prefs.isSwipeDpadEnabled());
        swSwipeDpad.setOnCheckedChangeListener((b, c) -> {
            prefs.setSwipeDpadEnabled(c);
            if (controlsView != null) controlsView.setSwipeDpadEnabled(c);
            callbacks.onSettingsChanged();
        });

        Switch swSwipeSticks = addSwitchRow(settingsCard, "Swipe Chaining: Sticks", prefs.isSwipeSticksEnabled());
        swSwipeSticks.setOnCheckedChangeListener((b, c) -> {
            prefs.setSwipeSticksEnabled(c);
            if (controlsView != null) controlsView.setSwipeSticksEnabled(c);
            callbacks.onSettingsChanged();
        });

        // Wire spinner selection
        refreshProfileSpinner(true);
        profileSpinner.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override
            public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                styleTextViewWhite(view);
                if (updatingSpinner) return;
                BannerControlsProfile chosen = getProfileAtSpinnerPosition(pos);
                int chosenId = chosen != null ? chosen.id : 0;
                prefs.saveActiveProfileSelection(gameKey, chosenId);
                if (controlsView != null) {
                    controlsView.setProfile(chosen);
                }
                callbacks.onProfileSelected(chosen);
            }

            @Override
            public void onNothingSelected(AdapterView<?> parent) {}
        });

        btnNew.setOnClickListener(v -> showNamePrompt("New Control Profile", "", name -> {
            BannerControlsProfile created = manager.createProfile(name);
            prefs.saveActiveProfileSelection(gameKey, created.id);
            if (controlsView != null) controlsView.setProfile(created);
            refreshProfileSpinner(false);
            selectProfileInSpinner(created.id);
            callbacks.onProfileSelected(created);
        }));

        btnDuplicate.setOnClickListener(v -> {
            BannerControlsProfile current = getProfileAtSpinnerPosition(profileSpinner.getSelectedItemPosition());
            if (current == null) {
                Toast.makeText(context, "Select a profile first", Toast.LENGTH_SHORT).show();
                return;
            }
            BannerControlsProfile copy = manager.duplicateProfile(current);
            if (copy != null) {
                prefs.saveActiveProfileSelection(gameKey, copy.id);
                if (controlsView != null) controlsView.setProfile(copy);
                refreshProfileSpinner(false);
                selectProfileInSpinner(copy.id);
                callbacks.onProfileSelected(copy);
            }
        });

        btnRename.setOnClickListener(v -> {
            BannerControlsProfile current = getProfileAtSpinnerPosition(profileSpinner.getSelectedItemPosition());
            if (current == null) {
                Toast.makeText(context, "Select a profile first", Toast.LENGTH_SHORT).show();
                return;
            }
            showNamePrompt("Rename Profile", current.getName(), name -> {
                manager.renameProfile(current, name);
                refreshProfileSpinner(false);
                selectProfileInSpinner(current.id);
            });
        });

        btnDelete.setOnClickListener(v -> {
            BannerControlsProfile current = getProfileAtSpinnerPosition(profileSpinner.getSelectedItemPosition());
            if (current == null) return;
            new AlertDialog.Builder(context)
                    .setTitle("Delete Profile")
                    .setMessage("Delete profile \"" + current.getName() + "\"?")
                    .setPositiveButton("Delete", (d, w) -> {
                        manager.removeProfile(current);
                        BannerControlsProfile fallback = manager.getProfiles().isEmpty() ? null : manager.getProfiles().get(0);
                        int nextId = fallback != null ? fallback.id : 0;
                        prefs.saveActiveProfileSelection(gameKey, nextId);
                        if (controlsView != null) controlsView.setProfile(fallback);
                        refreshProfileSpinner(false);
                        selectProfileInSpinner(nextId);
                        callbacks.onProfileSelected(fallback);
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        btnImport.setOnClickListener(v -> {
            if (dialog != null) dialog.dismiss();
            callbacks.onRequestImportIcp();
        });

        btnExport.setOnClickListener(v -> {
            BannerControlsProfile current = getProfileAtSpinnerPosition(profileSpinner.getSelectedItemPosition());
            if (current == null) {
                Toast.makeText(context, "Select a profile to export", Toast.LENGTH_SHORT).show();
                return;
            }
            callbacks.onRequestExportIcp(current);
        });

        Button btnClose = createActionButton("Close", BG_SECTION, TEXT_PRIMARY);
        LinearLayout.LayoutParams closeLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        closeLp.topMargin = dp(12);
        root.addView(btnClose, closeLp);

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setView(scrollView);
        dialog = builder.create();
        btnClose.setOnClickListener(v -> dialog.dismiss());
        dialog.show();
    }

    public void refreshAfterExternalImport(@Nullable BannerControlsProfile imported) {
        if (profileSpinner == null) return;
        refreshProfileSpinner(false);
        if (imported != null) {
            prefs.saveActiveProfileSelection(gameKey, imported.id);
            if (controlsView != null) controlsView.setProfile(imported);
            selectProfileInSpinner(imported.id);
            callbacks.onProfileSelected(imported);
        }
    }

    private void refreshProfileSpinner(boolean restoreSavedSelection) {
        if (profileSpinner == null) return;
        updatingSpinner = true;
        manager.reloadProfiles();
        spinnerProfiles = new ArrayList<>(manager.getProfiles());
        ArrayList<String> labels = new ArrayList<>();
        labels.add("-- Disabled --");
        for (BannerControlsProfile p : spinnerProfiles) {
            labels.add(p.getName());
        }
        ArrayAdapter<String> adapter = new ArrayAdapter<>(context, android.R.layout.simple_spinner_item, labels);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        profileSpinner.setAdapter(adapter);
        if (restoreSavedSelection) {
            int activeId = (controlsView != null && controlsView.getProfile() != null)
                    ? controlsView.getProfile().id
                    : prefs.resolveActiveProfileId(gameKey);
            selectProfileInSpinner(activeId);
        }
        updatingSpinner = false;
    }

    private void selectProfileInSpinner(int profileId) {
        if (profileSpinner == null) return;
        updatingSpinner = true;
        int idx = 0;
        if (profileId > 0) {
            for (int i = 0; i < spinnerProfiles.size(); i++) {
                if (spinnerProfiles.get(i).id == profileId) {
                    idx = i + 1;
                    break;
                }
            }
        }
        profileSpinner.setSelection(idx, false);
        updatingSpinner = false;
    }

    @Nullable
    private BannerControlsProfile getProfileAtSpinnerPosition(int pos) {
        if (pos <= 0 || pos - 1 >= spinnerProfiles.size()) return null;
        return spinnerProfiles.get(pos - 1);
    }

    private interface NameConsumer {
        void accept(String name);
    }

    private void showNamePrompt(String title, String initial, NameConsumer consumer) {
        EditText input = new EditText(context);
        input.setText(initial);
        input.setSingleLine(true);
        input.setSelection(input.getText().length());
        LinearLayout box = new LinearLayout(context);
        int p = dp(18);
        box.setPadding(p, dp(10), p, dp(4));
        box.addView(input, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        new AlertDialog.Builder(context)
                .setTitle(title)
                .setView(box)
                .setPositiveButton("OK", (d, w) -> {
                    String name = input.getText().toString().trim();
                    if (!name.isEmpty()) consumer.accept(name);
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private LinearLayout createSectionCard() {
        LinearLayout card = new LinearLayout(context);
        card.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG_SECTION);
        bg.setCornerRadius(dp(12));
        bg.setStroke(dp(1), BORDER_SUBTLE);
        card.setBackground(bg);
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        return card;
    }

    private TextView createSectionLabel(String text) {
        TextView tv = new TextView(context);
        tv.setText(text);
        tv.setTextColor(TEXT_SECONDARY);
        tv.setTextSize(11f);
        tv.setTypeface(null, Typeface.BOLD);
        return tv;
    }

    private LinearLayout createButtonRow() {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        row.setLayoutParams(lp);
        return row;
    }

    private LinearLayout.LayoutParams weightedParams() {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        lp.leftMargin = dp(3);
        lp.rightMargin = dp(3);
        return lp;
    }

    private Button createActionButton(String label, int bgColor, int textColor) {
        Button btn = new Button(context);
        btn.setText(label);
        btn.setAllCaps(false);
        btn.setTextSize(12.5f);
        btn.setTextColor(textColor);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), BORDER_SUBTLE);
        btn.setBackground(bg);
        btn.setMinimumHeight(dp(36));
        btn.setPadding(dp(8), dp(6), dp(8), dp(6));
        return btn;
    }

    private Spinner createDarkSpinner() {
        Spinner spinner = new Spinner(context);
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(BG_CARD);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), BORDER_SUBTLE);
        spinner.setBackground(bg);
        spinner.setPadding(dp(10), dp(6), dp(10), dp(6));
        return spinner;
    }

    private Switch addSwitchRow(LinearLayout parent, String label, boolean initial) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, dp(6), 0, dp(6));

        TextView tv = new TextView(context);
        tv.setText(label);
        tv.setTextColor(TEXT_PRIMARY);
        tv.setTextSize(13.5f);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch sw = new Switch(context);
        sw.setChecked(initial);
        row.addView(sw);
        parent.addView(row);
        return sw;
    }

    private void styleTextViewWhite(@Nullable View v) {
        if (v instanceof TextView) {
            ((TextView) v).setTextColor(TEXT_PRIMARY);
        }
    }

    private int dp(int value) {
        return Math.round(value * context.getResources().getDisplayMetrics().density);
    }
}
