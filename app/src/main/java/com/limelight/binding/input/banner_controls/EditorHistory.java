package com.limelight.binding.input.banner_controls;

import org.json.JSONObject;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;

/**
 * 30-step JSON-snapshot Undo history & element duplication helper (adapted from Winlator-Ludashi).
 */
public class EditorHistory {
    private static final int MAX_HISTORY = 30;

    private static final class Snapshot {
        final int themeColor;
        final boolean customAccentEnabled;
        final int customAccentColor;
        final List<String> elements;

        Snapshot(int themeColor, boolean customAccentEnabled, int customAccentColor, List<String> elements) {
            this.themeColor = themeColor;
            this.customAccentEnabled = customAccentEnabled;
            this.customAccentColor = customAccentColor;
            this.elements = elements;
        }

        boolean equalsSnapshot(Snapshot other) {
            return other != null
                    && themeColor == other.themeColor
                    && customAccentEnabled == other.customAccentEnabled
                    && customAccentColor == other.customAccentColor
                    && elements.equals(other.elements);
        }
    }

    private final BannerControlsProfile profile;
    private final BannerControlsView canvas;
    private final ArrayDeque<Snapshot> undoStack = new ArrayDeque<>();
    private Snapshot baseline;

    public EditorHistory(BannerControlsProfile profile, BannerControlsView canvas) {
        this.profile = profile;
        this.canvas = canvas;
    }

    public boolean canUndo() {
        return !undoStack.isEmpty();
    }

    private Snapshot takeSnapshot() {
        List<String> list = new ArrayList<>(profile.getElements().size());
        for (BannerControlElement el : profile.getElements()) {
            JSONObject obj = el.toJSONObject();
            if (obj != null) list.add(obj.toString());
        }
        return new Snapshot(profile.getThemeColor(), profile.isCustomAccentEnabled(), profile.getCustomAccentColor(), list);
    }

    public void begin() {
        if (canvas.getMaxWidth() <= 0 || canvas.getMaxHeight() <= 0 || !profile.isElementsLoaded()) return;
        if (baseline == null) baseline = takeSnapshot();
    }

    public void commit() {
        if (canvas.getMaxWidth() <= 0 || canvas.getMaxHeight() <= 0 || !profile.isElementsLoaded()) return;
        Snapshot next = takeSnapshot();
        if (baseline != null && !baseline.equalsSnapshot(next)) {
            undoStack.addLast(baseline);
            while (undoStack.size() > MAX_HISTORY) undoStack.removeFirst();
        }
        baseline = next;
    }

    public boolean undo() {
        if (undoStack.isEmpty()) return false;
        Snapshot saved = undoStack.peekLast();
        if (saved == null) return false;
        List<BannerControlElement> decoded = new ArrayList<>(saved.elements.size());
        try {
            for (String raw : saved.elements) {
                decoded.add(BannerControlsProfile.decodeElement(canvas, new JSONObject(raw)));
            }
        } catch (Exception e) {
            return false;
        }
        undoStack.removeLast();

        for (BannerControlElement existing : new ArrayList<>(profile.getElements())) {
            profile.removeElement(existing);
        }
        for (BannerControlElement restored : decoded) {
            profile.addElement(restored);
        }
        profile.setCustomAccentColor(saved.customAccentColor);
        profile.setCustomAccentEnabled(saved.customAccentEnabled);
        profile.setThemeColor(saved.themeColor);
        canvas.selectElementAt(null);
        profile.save();
        canvas.invalidate();
        baseline = takeSnapshot();
        return true;
    }

    public BannerControlElement duplicateSelected() {
        BannerControlElement source = canvas.getSelectedElement();
        if (source == null) return null;
        begin();
        JSONObject json = source.toJSONObject();
        if (json == null) return null;
        try {
            BannerControlElement copy = BannerControlsProfile.decodeElement(canvas, json);
            int step = Math.max(16, canvas.getSnappingSize() * 2);
            copy.setX(Mathf.clamp(source.getX() + step, 0, Math.max(1, canvas.getMaxWidth())));
            copy.setY(Mathf.clamp(source.getY() + step, 0, Math.max(1, canvas.getMaxHeight())));
            profile.addElement(copy);
            canvas.selectElementAt(copy);
            profile.save();
            canvas.invalidate();
            commit();
            return copy;
        } catch (Exception e) {
            return null;
        }
    }
}
