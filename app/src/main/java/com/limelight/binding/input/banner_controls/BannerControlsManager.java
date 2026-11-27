package com.limelight.binding.input.banner_controls;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageInfo;
import android.content.res.AssetManager;
import android.net.Uri;
import android.util.AtomicFile;
import android.util.JsonReader;

import androidx.annotation.Nullable;
import androidx.preference.PreferenceManager;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;

/**
 * Manages Bannerlator/Ludashi-style .icp control profiles under app-private storage,
 * bundled starter presets, and SAF import/export.
 */
public class BannerControlsManager {
    private static final String PROFILES_SUBDIR = "banner_controls";
    private static final String ASSETS_PROFILES_DIR = "banner_controls/profiles";
    private static final String PREF_ASSET_VERSION = "banner_controls_asset_version";
    private static final Object IMPORT_LOCK = new Object();

    private final Context context;
    private ArrayList<BannerControlsProfile> profiles = new ArrayList<>();
    private int maxProfileId = 0;
    private boolean profilesLoaded = false;

    public BannerControlsManager(Context context) {
        this.context = context.getApplicationContext();
    }

    public static File getProfilesDir(Context context) {
        File dir = new File(context.getApplicationContext().getFilesDir(), PROFILES_SUBDIR);
        if (!dir.isDirectory()) dir.mkdirs();
        return dir;
    }

    public ArrayList<BannerControlsProfile> getProfiles() {
        return getProfiles(false);
    }

    public ArrayList<BannerControlsProfile> getProfiles(boolean ignoreTemplates) {
        if (!profilesLoaded) loadProfiles(ignoreTemplates);
        return profiles;
    }

    public void reloadProfiles() {
        profilesLoaded = false;
        loadProfiles(false);
    }

    public void loadProfiles(boolean ignoreTemplates) {
        File profilesDir = getProfilesDir(context);
        recoverAtomicProfiles(profilesDir);
        copyAssetProfilesIfNeeded(profilesDir);

        ArrayList<BannerControlsProfile> loaded = new ArrayList<>();
        maxProfileId = 0;
        File[] files = profilesDir.listFiles((dir, name) -> name.startsWith("controls-") && name.endsWith(".icp"));
        if (files != null) {
            for (File file : files) {
                BannerControlsProfile profile = loadProfile(context, file);
                if (profile == null) continue;
                if (!(ignoreTemplates && profile.isTemplate())) loaded.add(profile);
                maxProfileId = Math.max(maxProfileId, profile.id);
            }
        }
        Collections.sort(loaded);
        this.profiles = loaded;
        profilesLoaded = true;
    }

    private void copyAssetProfilesIfNeeded(File profilesDir) {
        File[] existing = profilesDir.listFiles((dir, name) -> name.startsWith("controls-") && name.endsWith(".icp"));
        boolean dirEmpty = existing == null || existing.length == 0;

        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        int currentVersion = getVersionCode();
        int savedVersion = prefs.getInt(PREF_ASSET_VERSION, 0);
        if (!dirEmpty && savedVersion == currentVersion) return;

        try {
            AssetManager assetManager = context.getAssets();
            String[] assetFiles = assetManager.list(ASSETS_PROFILES_DIR);
            if (assetFiles == null) return;
            for (String assetFile : assetFiles) {
                if (!assetFile.endsWith(".icp")) continue;
                String assetPath = ASSETS_PROFILES_DIR + "/" + assetFile;
                String jsonStr = readAssetText(assetManager, assetPath);
                if (jsonStr == null) continue;
                JSONObject assetJson = new JSONObject(jsonStr);
                int assetId = assetJson.optInt("id", 0);
                String assetName = assetJson.optString("name", "");
                if (assetId <= 0 || assetName.isEmpty()) continue;

                File target = BannerControlsProfile.getProfileFile(context, assetId);
                if (!target.exists()) {
                    BannerControlsProfile.writeStringAtomically(target, jsonStr);
                }
            }
            prefs.edit().putInt(PREF_ASSET_VERSION, currentVersion).apply();
        } catch (IOException | JSONException ignored) {}
    }

    private int getVersionCode() {
        try {
            PackageInfo info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0);
            return (int) info.getLongVersionCode();
        } catch (Exception e) {
            return 1;
        }
    }

    private static String readAssetText(AssetManager am, String path) throws IOException {
        try (InputStream is = am.open(path);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[4096];
            int n;
            while ((n = is.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString(StandardCharsets.UTF_8.name());
        }
    }

    private static void recoverAtomicProfiles(File profilesDir) {
        File[] recoveryFiles = profilesDir.listFiles((dir, name) ->
                name.startsWith("controls-") && (name.endsWith(".icp.bak") || name.endsWith(".icp.new")));
        if (recoveryFiles == null) return;
        for (File recoveryFile : recoveryFiles) {
            String name = recoveryFile.getName();
            File baseFile = new File(profilesDir, name.substring(0, name.length() - 4));
            try (InputStream ignored = new AtomicFile(baseFile).openRead()) {
                // Base file readable via AtomicFile
            } catch (IOException ignored) {
                if (name.endsWith(".new") && !baseFile.isFile()) recoveryFile.delete();
            }
        }
    }

    public BannerControlsProfile getProfile(int id) {
        if (id <= 0) return null;
        for (BannerControlsProfile profile : getProfiles()) {
            if (profile.id == id) return profile;
        }
        return null;
    }

    public BannerControlsProfile createProfile(String name) {
        if (!profilesLoaded) loadProfiles(false);
        String safeName = (name == null || name.trim().isEmpty()) ? ("Profile " + (maxProfileId + 1)) : name.trim();
        BannerControlsProfile profile = new BannerControlsProfile(context, ++maxProfileId);
        profile.setName(safeName);
        profile.save();
        profiles.add(profile);
        return profile;
    }

    public BannerControlsProfile duplicateProfile(BannerControlsProfile source) {
        if (source == null) return null;
        if (!profilesLoaded) loadProfiles(false);
        String newName;
        for (int i = 1;; i++) {
            newName = source.getName() + " (" + i + ")";
            boolean exists = false;
            for (BannerControlsProfile p : profiles) {
                if (p.getName().equals(newName)) {
                    exists = true;
                    break;
                }
            }
            if (!exists) break;
        }

        int newId = ++maxProfileId;
        File newFile = BannerControlsProfile.getProfileFile(context, newId);
        try {
            JSONObject data = new JSONObject(
                    BannerControlsProfile.readStringAtomically(BannerControlsProfile.getProfileFile(context, source.id)));
            data.put("schemaVersion", BannerControlsProfile.SCHEMA_VERSION);
            data.put("minEditorVersion", BannerControlsProfile.MIN_EDITOR_VERSION);
            data.put("id", newId);
            data.put("name", newName);
            data.remove("template");
            BannerControlsProfile.writeStringAtomically(newFile, data.toString());
        } catch (JSONException | IOException e) {
            return null;
        }

        BannerControlsProfile duplicated = loadProfile(context, newFile);
        if (duplicated != null) profiles.add(duplicated);
        return duplicated;
    }

    public void renameProfile(BannerControlsProfile profile, String newName) {
        if (profile == null || newName == null || newName.trim().isEmpty()) return;
        profile.setName(newName.trim());
        profile.save();
    }

    public boolean removeProfile(BannerControlsProfile profile) {
        if (profile == null) return false;
        File file = BannerControlsProfile.getProfileFile(context, profile.id);
        boolean deleted = !file.exists() || file.delete();
        if (deleted) profiles.remove(profile);
        return deleted;
    }

    @Nullable
    public BannerControlsProfile importProfile(JSONObject sourceData) {
        synchronized (IMPORT_LOCK) {
            if (sourceData == null) return null;
            if (!profilesLoaded) loadProfiles(false);
            try {
                JSONObject data = new JSONObject(sourceData.toString());
                String profileName = data.optString("name", "").trim();
                if (profileName.isEmpty()) return null;
                if (!isValidImportedProfile(data)) return null;

                int foundIdx = -1;
                for (int i = 0; i < profiles.size(); i++) {
                    if (profiles.get(i).getName().equalsIgnoreCase(profileName)) {
                        foundIdx = i;
                        break;
                    }
                }

                int newId = foundIdx >= 0 ? profiles.get(foundIdx).id : (++maxProfileId);
                File newFile = BannerControlsProfile.getProfileFile(context, newId);
                data.put("id", newId);
                data.put("name", profileName);
                data.put("schemaVersion", BannerControlsProfile.SCHEMA_VERSION);
                data.put("minEditorVersion", BannerControlsProfile.MIN_EDITOR_VERSION);
                data.remove("format");
                data.remove("formatVersion");
                data.remove("minReaderVersion");

                if (!BannerControlsProfile.writeStringAtomically(newFile, data.toString())) return null;
                BannerControlsProfile imported = loadProfile(context, newFile);
                if (imported == null) return null;

                if (foundIdx >= 0) profiles.set(foundIdx, imported);
                else {
                    profiles.add(imported);
                    Collections.sort(profiles);
                }
                return imported;
            } catch (JSONException e) {
                return null;
            }
        }
    }

    @Nullable
    public BannerControlsProfile importProfileFromUri(Uri uri) {
        if (uri == null) return null;
        try (InputStream is = context.getContentResolver().openInputStream(uri);
             ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            if (is == null) return null;
            byte[] buf = new byte[8192];
            int n;
            while ((n = is.read(buf)) != -1) out.write(buf, 0, n);
            JSONObject obj = new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
            return importProfile(obj);
        } catch (IOException | JSONException e) {
            return null;
        }
    }

    public boolean exportProfileToUri(BannerControlsProfile profile, Uri destinationUri) {
        if (profile == null || destinationUri == null) return false;
        profile.save();
        File src = BannerControlsProfile.getProfileFile(context, profile.id);
        if (!src.isFile()) return false;
        try {
            String raw = BannerControlsProfile.readStringAtomically(src);
            try (OutputStream os = context.getContentResolver().openOutputStream(destinationUri, "wt")) {
                if (os == null) return false;
                os.write(raw.getBytes(StandardCharsets.UTF_8));
                os.flush();
                return true;
            }
        } catch (IOException e) {
            return false;
        }
    }

    static boolean isValidImportedProfile(JSONObject data) {
        if (!(data.opt("name") instanceof String) || ((String) data.opt("name")).trim().isEmpty()) return false;
        JSONArray elements = data.optJSONArray("elements");
        if (data.has("elements") && elements == null) return false;
        if (elements == null) return true;
        for (int i = 0; i < elements.length(); i++) {
            JSONObject el = elements.optJSONObject(i);
            if (el == null) return false;
            try {
                BannerControlElement.Type.valueOf(el.getString("type"));
                BannerControlElement.Shape.valueOf(el.getString("shape"));
            } catch (Exception e) {
                return false;
            }
            if (!(el.opt("x") instanceof Number) || !(el.opt("y") instanceof Number)) return false;
            if (el.optJSONArray("bindings") == null) return false;
        }
        return true;
    }

    @Nullable
    public static BannerControlsProfile loadProfile(Context context, File file) {
        try (InputStream is = new AtomicFile(file).openRead()) {
            return loadProfile(context, is);
        } catch (IOException e) {
            return null;
        }
    }

    @Nullable
    public static BannerControlsProfile loadProfile(Context context, InputStream inStream) {
        try (JsonReader reader = new JsonReader(new InputStreamReader(inStream, StandardCharsets.UTF_8))) {
            int profileId = 0;
            String profileName = null;
            float cursorSpeed = 1.0f;
            boolean customAccentEnabled = false;
            int customAccentColor = BannerControlsProfile.DEFAULT_ACCENT_COLOR;
            int themeColor = 0;

            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                switch (key) {
                    case "id":
                        profileId = reader.nextInt();
                        break;
                    case "name":
                        profileName = reader.nextString();
                        break;
                    case "cursorSpeed":
                        cursorSpeed = (float) reader.nextDouble();
                        break;
                    case "customAccentEnabled":
                        customAccentEnabled = reader.nextBoolean();
                        break;
                    case "customAccentColor":
                        customAccentColor = reader.nextInt();
                        break;
                    case "themeColor":
                        themeColor = reader.nextInt();
                        break;
                    default:
                        reader.skipValue();
                        break;
                }
            }
            reader.endObject();

            if (profileName == null || profileName.trim().isEmpty()) return null;
            BannerControlsProfile profile = new BannerControlsProfile(context, profileId);
            profile.setName(profileName);
            profile.setCursorSpeed(Float.isNaN(cursorSpeed) ? 1.0f : cursorSpeed);
            profile.setCustomAccentEnabled(customAccentEnabled);
            profile.setCustomAccentColor(customAccentColor);
            if (themeColor != 0) profile.setThemeColor(themeColor);
            return profile;
        } catch (IOException | IllegalStateException | NumberFormatException e) {
            return null;
        }
    }
}
