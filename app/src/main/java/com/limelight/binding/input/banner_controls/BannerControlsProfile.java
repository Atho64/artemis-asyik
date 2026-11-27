package com.limelight.binding.input.banner_controls;

import android.content.Context;
import android.util.AtomicFile;

import androidx.annotation.NonNull;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Control layout profile (.icp) with resolution-independent normalized coordinates (0.0 - 1.0),
 * element groups, theme/custom accent color, and atomic file persistence.
 */
public class BannerControlsProfile implements Comparable<BannerControlsProfile> {
    public static final int SCHEMA_VERSION = 2;
    public static final int MIN_EDITOR_VERSION = 2;
    public static final int DEFAULT_ACCENT_COLOR = 0xFF4FC3F7;

    public final int id;
    private String name;
    private float cursorSpeed = 1.0f;
    private boolean customAccentEnabled = false;
    private int customAccentColor = DEFAULT_ACCENT_COLOR;
    private int themeColor = 0;

    private final ArrayList<BannerControlElement> elements = new ArrayList<>();
    private final Map<String, GroupInfo> groups = new LinkedHashMap<>();
    private final List<BannerControlElement> immutableElements = Collections.unmodifiableList(elements);
    private final ArrayList<Object> elementOrder = new ArrayList<>();

    private boolean elementsLoaded = false;
    private boolean groupsLoaded = false;
    private boolean virtualGamepad = false;
    private final Context context;

    public static class GroupInfo {
        private final String name;
        private boolean visible;

        public GroupInfo(String name, boolean visible) {
            this.name = name;
            this.visible = visible;
        }

        public String getName() { return name; }
        public boolean isVisible() { return visible; }
        public void setVisible(boolean visible) { this.visible = visible; }
    }

    public BannerControlsProfile(Context context, int id) {
        this.context = context.getApplicationContext();
        this.id = id;
    }

    public static File getProfileFile(Context context, int id) {
        return new File(BannerControlsManager.getProfilesDir(context), "controls-" + id + ".icp");
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public float getCursorSpeed() { return cursorSpeed; }
    public void setCursorSpeed(float cursorSpeed) {
        this.cursorSpeed = Float.isFinite(cursorSpeed) ? Mathf.clamp(cursorSpeed, 0.1f, 5.0f) : 1.0f;
    }

    public boolean isCustomAccentEnabled() { return customAccentEnabled; }
    public void setCustomAccentEnabled(boolean enabled) { this.customAccentEnabled = enabled; }

    public int getCustomAccentColor() { return customAccentColor; }
    public void setCustomAccentColor(int color) { this.customAccentColor = color; }

    public int getThemeColor() { return themeColor; }
    public void setThemeColor(int themeColor) {
        this.themeColor = themeColor;
        if (themeColor != 0) {
            this.customAccentEnabled = true;
            this.customAccentColor = themeColor;
        }
    }

    public int getEffectiveAccentColor() {
        if (themeColor != 0) return 0xFF000000 | (themeColor & 0x00FFFFFF);
        if (customAccentEnabled) return 0xFF000000 | (customAccentColor & 0x00FFFFFF);
        return DEFAULT_ACCENT_COLOR;
    }

    public boolean isVirtualGamepad() { return virtualGamepad; }

    void updateVirtualGamepad() {
        virtualGamepad = false;
        for (BannerControlElement element : elements) {
            if (element.usesGamepadBinding()) {
                virtualGamepad = true;
                return;
            }
        }
    }

    public boolean isElementsLoaded() { return elementsLoaded; }

    public void invalidateElements() { elementsLoaded = false; }

    public void addElement(BannerControlElement element) {
        elements.add(element);
        elementOrder.add(element);
        elementsLoaded = true;
        updateVirtualGamepad();
    }

    public void removeElement(BannerControlElement element) {
        elements.remove(element);
        elementOrder.remove(element);
        elementsLoaded = true;
        updateVirtualGamepad();
    }

    public List<BannerControlElement> getElements() { return immutableElements; }

    public boolean isTemplate() {
        return name != null && name.toLowerCase(Locale.ENGLISH).contains("template");
    }

    // --- Groups ---
    private void ensureGroupsLoaded() {
        if (groupsLoaded) return;
        try {
            JSONObject obj = readProfileJSON();
            if (obj != null) loadGroupsFromJSONObject(obj);
            else groupsLoaded = true;
        } catch (JSONException | IOException e) {
            groups.clear();
            groupsLoaded = true;
        }
    }

    private void loadGroupsFromJSONObject(JSONObject profileJSON) {
        groups.clear();
        JSONArray arr = profileJSON.optJSONArray("groups");
        if (arr != null) {
            for (int i = 0; i < arr.length(); i++) {
                JSONObject g = arr.optJSONObject(i);
                if (g == null) continue;
                String gName = g.optString("name", "").trim();
                if (gName.isEmpty()) continue;
                groups.put(gName, new GroupInfo(gName, g.optBoolean("visible", true)));
            }
        }
        groupsLoaded = true;
    }

    public GroupInfo getGroup(String name) {
        if (name == null) return null;
        String trimmed = name.trim();
        if (trimmed.isEmpty()) return null;
        ensureGroupsLoaded();
        return groups.get(trimmed);
    }

    public Map<String, GroupInfo> getGroups() {
        ensureGroupsLoaded();
        return groups;
    }

    public GroupInfo addGroup(String name) {
        if (name == null) return null;
        String trimmed = name.trim();
        if (trimmed.isEmpty()) return null;
        ensureGroupsLoaded();
        GroupInfo info = groups.get(trimmed);
        if (info == null) {
            info = new GroupInfo(trimmed, true);
            groups.put(trimmed, info);
        }
        return info;
    }

    public void setGroupVisible(String name, boolean visible) {
        GroupInfo info = getGroup(name);
        if (info != null) info.setVisible(visible);
    }

    public boolean isGroupVisible(String name) {
        GroupInfo info = getGroup(name);
        return info == null || info.isVisible();
    }

    public List<BannerControlElement> getGroupElements(String groupId) {
        if (groupId == null) return Collections.emptyList();
        String trimmed = groupId.trim();
        if (trimmed.isEmpty()) return Collections.emptyList();
        ArrayList<BannerControlElement> list = new ArrayList<>();
        for (BannerControlElement el : elements) {
            if (trimmed.equals(el.getGroupId())) list.add(el);
        }
        return list;
    }

    public int getGroupElementCount(String groupId) {
        return getGroupElements(groupId).size();
    }

    // --- Persistence ---
    private JSONObject readProfileJSON() throws JSONException, IOException {
        File file = getProfileFile(context, id);
        if (!file.isFile()) return null;
        return new JSONObject(readStringAtomically(file));
    }

    public boolean save() {
        File file = getProfileFile(context, id);
        try {
            JSONObject data = file.isFile()
                    ? new JSONObject(readStringAtomically(file))
                    : new JSONObject();
            data.put("schemaVersion", SCHEMA_VERSION);
            data.put("minEditorVersion", MIN_EDITOR_VERSION);
            data.put("id", id);
            data.put("name", name);
            data.put("cursorSpeed", Float.valueOf(cursorSpeed));
            data.put("customAccentEnabled", customAccentEnabled);
            data.put("customAccentColor", customAccentColor);
            if (themeColor != 0) data.put("themeColor", themeColor);
            else data.remove("themeColor");

            JSONArray groupsArr = new JSONArray();
            if (!groupsLoaded && file.isFile()) {
                JSONArray existing = data.optJSONArray("groups");
                if (existing != null) groupsArr = existing;
            } else {
                for (GroupInfo group : groups.values()) {
                    JSONObject g = new JSONObject();
                    g.put("name", group.getName());
                    g.put("visible", group.isVisible());
                    groupsArr.put(g);
                }
            }
            data.put("groups", groupsArr);

            JSONArray elementsArr = new JSONArray();
            if (!elementsLoaded && file.isFile()) {
                JSONArray existing = data.optJSONArray("elements");
                if (existing != null) elementsArr = existing;
            } else {
                ArrayList<BannerControlElement> remaining = new ArrayList<>(elements);
                for (Object entry : elementOrder) {
                    if (entry instanceof BannerControlElement) {
                        BannerControlElement el = (BannerControlElement) entry;
                        if (remaining.remove(el)) {
                            JSONObject serialized = el.toJSONObject();
                            if (serialized != null) elementsArr.put(serialized);
                        }
                    } else if (entry != null) {
                        elementsArr.put(entry);
                    }
                }
                for (BannerControlElement el : remaining) {
                    JSONObject serialized = el.toJSONObject();
                    if (serialized != null) elementsArr.put(serialized);
                }
            }
            data.put("elements", elementsArr);
            return writeStringAtomically(file, data.toString());
        } catch (JSONException | IOException e) {
            return false;
        }
    }

    public void loadElements(BannerControlsView controlsView) {
        elements.clear();
        elementOrder.clear();
        elementsLoaded = false;
        virtualGamepad = false;

        try {
            JSONObject profileJSON = readProfileJSON();
            if (profileJSON == null) {
                elementsLoaded = true;
                return;
            }
            if (profileJSON.has("themeColor")) {
                themeColor = profileJSON.optInt("themeColor", 0);
            }
            if (profileJSON.has("customAccentEnabled")) {
                customAccentEnabled = profileJSON.optBoolean("customAccentEnabled", customAccentEnabled);
            }
            if (profileJSON.has("customAccentColor")) {
                customAccentColor = profileJSON.optInt("customAccentColor", customAccentColor);
            }
            loadGroupsFromJSONObject(profileJSON);

            JSONArray arr = profileJSON.optJSONArray("elements");
            if (arr == null) {
                elementsLoaded = true;
                return;
            }
            for (int i = 0; i < arr.length(); i++) {
                try {
                    JSONObject elJSON = arr.getJSONObject(i);
                    BannerControlElement element = decodeElement(controlsView, elJSON);
                    if (element.getGroupId() != null && getGroup(element.getGroupId()) == null) {
                        addGroup(element.getGroupId());
                    }
                    if (!virtualGamepad && element.usesGamepadBinding()) virtualGamepad = true;
                    elements.add(element);
                    elementOrder.add(element);
                } catch (JSONException | IllegalArgumentException e) {
                    Object unknown = arr.opt(i);
                    if (unknown != null) elementOrder.add(unknown);
                }
            }
            elementsLoaded = true;
        } catch (JSONException | IOException e) {
            elementsLoaded = true;
        }
    }

    public static BannerControlElement decodeElement(BannerControlsView controlsView, JSONObject elJSON) throws JSONException {
        BannerControlElement element = new BannerControlElement(controlsView);
        element.setType(BannerControlElement.Type.valueOf(elJSON.getString("type")));
        element.setShape(BannerControlElement.Shape.valueOf(elJSON.getString("shape")));
        element.setToggleSwitch(elJSON.optBoolean("toggleSwitch", false));
        element.setSwipeable(elJSON.optBoolean("swipeable", true));
        element.setMouseMoveMode(elJSON.optBoolean("mouseMoveMode", false));
        if (elJSON.has("opacity")) element.setOpacity((float) elJSON.optDouble("opacity", 1.0));
        if (elJSON.has("customColor")) element.setCustomColor(elJSON.optInt("customColor", 0));

        int maxW = Math.max(1, controlsView.getMaxWidth());
        int maxH = Math.max(1, controlsView.getMaxHeight());
        element.setX((int) Math.round(elJSON.getDouble("x") * maxW));
        element.setY((int) Math.round(elJSON.getDouble("y") * maxH));
        element.setScale((float) elJSON.optDouble("scale", 1.0));
        element.setText(elJSON.optString("text", ""));
        element.setIconId(elJSON.optInt("iconId", 0));

        if (elJSON.has("range")) {
            try { element.setRange(BannerControlElement.Range.valueOf(elJSON.getString("range"))); }
            catch (IllegalArgumentException ignored) {}
        }
        if (elJSON.has("orientation")) element.setOrientation((byte) elJSON.optInt("orientation", 0));
        if (elJSON.has("deadZone")) element.setDeadZone((float) elJSON.optDouble("deadZone", BannerControlElement.STICK_DEAD_ZONE));
        if (elJSON.has("groupId")) element.setGroupId(elJSON.optString("groupId", null));

        Integer areaW = readScaledDimension(elJSON, "areaWidthRatio", "areaWidth", maxW);
        if (areaW != null) element.setAreaWidth(areaW);
        Integer areaH = readScaledDimension(elJSON, "areaHeightRatio", "areaHeight", maxH);
        if (areaH != null) element.setAreaHeight(areaH);
        Integer stickR = readScaledDimension(elJSON, "stickRadiusRatio", "stickRadius", Math.min(maxW, maxH));
        if (stickR != null) element.setStickRadius(stickR);

        if (elJSON.has("mouseSensitivity")) element.setMouseSensitivity((float) elJSON.optDouble("mouseSensitivity", 1.0));
        if (elJSON.has("customAreaColor")) element.setCustomAreaColor(elJSON.optInt("customAreaColor", 0xFF0055FF));
        if (elJSON.has("customAreaOpacity")) element.setCustomAreaOpacity((float) elJSON.optDouble("customAreaOpacity", 0.25));
        if (elJSON.has("customAreaAppearanceEnabled")) {
            element.setCustomAreaAppearanceEnabled(elJSON.optBoolean("customAreaAppearanceEnabled", false));
        }

        if (elJSON.has("gridRows")) element.setGridRows(elJSON.optInt("gridRows", 2));
        if (elJSON.has("gridCols")) element.setGridCols(elJSON.optInt("gridCols", 8));
        if (elJSON.has("gridSpacing")) element.setGridSpacing((float) elJSON.optDouble("gridSpacing", 0.0));
        if (elJSON.has("gridMultitouchEnabled")) element.setGridMultitouchEnabled(elJSON.optBoolean("gridMultitouchEnabled", false));
        if (elJSON.has("gridCellShape")) {
            try { element.setGridCellShape(BannerControlElement.Shape.valueOf(elJSON.getString("gridCellShape"))); }
            catch (IllegalArgumentException ignored) {}
        }

        if (element.getType() == BannerControlElement.Type.EXPANDABLE_BUTTON) {
            element.setExpandableChildCount(elJSON.optInt("expandableChildCount", 4));
            if (elJSON.has("expandableLayout")) {
                try { element.setExpandableLayout(BannerControlElement.ExpandableLayout.valueOf(elJSON.getString("expandableLayout"))); }
                catch (IllegalArgumentException ignored) {}
            }
            if (elJSON.has("expandableDirection")) {
                try { element.setExpandableDirection(BannerControlElement.ExpandableDirection.valueOf(elJSON.getString("expandableDirection"))); }
                catch (IllegalArgumentException ignored) {}
            }
        }
        if (element.getType() == BannerControlElement.Type.BUTTON_GRID) {
            int total = element.getEffectiveGridRows() * element.getEffectiveGridCols();
            element.setBindingCount(total);
            element.setBinding(BannerBinding.NONE);
        }

        JSONArray bindingsArr = elJSON.optJSONArray("bindings");
        if (bindingsArr != null) {
            int limit = (element.getType() == BannerControlElement.Type.BUTTON_GRID || element.getType() == BannerControlElement.Type.EXPANDABLE_BUTTON)
                    ? Math.min(bindingsArr.length(), element.getBindingCount())
                    : bindingsArr.length();
            for (int j = 0; j < limit; j++) {
                element.setBindingAt(j, BannerBinding.fromString(bindingsArr.optString(j, null)));
            }
        }

        JSONArray combosArr = elJSON.optJSONArray("combos");
        if (combosArr != null) {
            for (int j = 0; j < combosArr.length(); j++) {
                JSONArray entry = combosArr.optJSONArray(j);
                if (entry == null || entry.length() < 2) continue;
                int idx = entry.optInt(0, -1);
                JSONArray keys = entry.optJSONArray(1);
                if (idx < 0 || idx >= element.getBindingCount() || keys == null || keys.length() == 0) continue;
                ArrayList<BannerBinding> combo = new ArrayList<>();
                for (int k = 0; k < Math.min(keys.length(), BannerControlElement.MAX_COMBO_BINDINGS); k++) {
                    BannerBinding cb = BannerBinding.fromString(keys.optString(k, null));
                    if (cb != BannerBinding.NONE) combo.add(cb);
                }
                if (!combo.isEmpty()) element.setCombo(idx, combo.toArray(new BannerBinding[0]));
            }
        }

        if (elJSON.has("holdKey")) {
            element.setHoldKey(BannerBinding.fromString(elJSON.optString("holdKey", null)));
        }
        if (elJSON.has("outerRingBinding")) {
            element.setOuterRingBinding(BannerBinding.fromString(elJSON.optString("outerRingBinding", null)));
        }

        element.setSourceJSONObject(elJSON);
        return element;
    }

    private static Integer readScaledDimension(
            JSONObject obj, String ratioKey, String pixelKey, int referenceSize) throws JSONException {
        if (obj.has(ratioKey)) {
            double ratio = obj.optDouble(ratioKey, 0.0);
            if (Double.isFinite(ratio) && ratio > 0.0) {
                return (int) Math.round(ratio * Math.max(1, referenceSize));
            }
        }
        if (obj.has(pixelKey)) return obj.getInt(pixelKey);
        return null;
    }

    static boolean writeStringAtomically(File file, String value) {
        File parent = file.getParentFile();
        if (parent != null && !parent.isDirectory()) parent.mkdirs();
        AtomicFile atomicFile = new AtomicFile(file);
        FileOutputStream outputStream = null;
        try {
            outputStream = atomicFile.startWrite();
            outputStream.write(value.getBytes(StandardCharsets.UTF_8));
            atomicFile.finishWrite(outputStream);
            return true;
        } catch (IOException e) {
            if (outputStream != null) atomicFile.failWrite(outputStream);
            return false;
        }
    }

    static String readStringAtomically(File file) throws IOException {
        AtomicFile atomicFile = new AtomicFile(file);
        try (InputStream inputStream = atomicFile.openRead();
             ByteArrayOutputStream outputStream = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = inputStream.read(buffer)) != -1) {
                outputStream.write(buffer, 0, count);
            }
            return outputStream.toString(StandardCharsets.UTF_8.name());
        }
    }

    @NonNull
    @Override
    public String toString() {
        return name != null ? name : ("Profile #" + id);
    }

    @Override
    public int compareTo(BannerControlsProfile o) {
        return Integer.compare(id, o.id);
    }
}
