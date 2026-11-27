package com.limelight.binding.input.banner_controls;

import android.content.Context;
import android.content.SharedPreferences;

/**
 * Persists modern on-screen controls state across app & streaming sessions,
 * including per-game active profile and visibility overrides.
 */
public class BannerSessionPrefs {
    public static final String PREFS_NAME = "banner_controls_prefs";

    private static final String KEY_CONTROLS_VISIBLE = "controls_visible";
    private static final String KEY_CONTROLS_VISIBLE_GAME_PREFIX = "controls_visible_game_";
    private static final String KEY_DEFAULT_PROFILE_ID = "default_profile_id";
    private static final String KEY_GAME_PROFILE_PREFIX = "game_profile_";
    private static final String KEY_REMEMBER_PER_GAME = "remember_per_game";
    private static final String KEY_OVERLAY_OPACITY = "overlay_opacity";
    private static final String KEY_HAPTICS_ENABLED = "haptics_enabled";
    private static final String KEY_AUTO_HIDE_TIMEOUT = "auto_hide_timeout";
    private static final String KEY_SWIPE_BUTTONS = "swipe_buttons";
    private static final String KEY_SWIPE_DPAD = "swipe_dpad";
    private static final String KEY_SWIPE_STICKS = "swipe_sticks";
    private static final String KEY_VISUAL_STYLE = "visual_style";

    public static final int DEFAULT_PROFILE_ID = 1;
    public static final float DEFAULT_OPACITY = 0.75f;

    private final SharedPreferences prefs;

    public BannerSessionPrefs(Context context) {
        this.prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    public static String buildGameKey(String computerUuid, String appUuid, int appId, String appName) {
        String pcPart = sanitize(computerUuid);
        String appPart = sanitize(appUuid);
        if (appPart.isEmpty() && appId > 0) {
            appPart = "id_" + appId;
        }
        if (appPart.isEmpty()) {
            appPart = sanitize(appName);
        }
        if (appPart.isEmpty()) return null;
        return pcPart.isEmpty() ? appPart : pcPart + "_" + appPart;
    }

    private static String sanitize(String raw) {
        if (raw == null) return "";
        return raw.trim().replaceAll("[^A-Za-z0-9_.-]", "_");
    }

    public boolean isControlsVisible(String gameKey) {
        if (gameKey != null && isRememberPerGame() && prefs.contains(KEY_CONTROLS_VISIBLE_GAME_PREFIX + gameKey)) {
            return prefs.getBoolean(KEY_CONTROLS_VISIBLE_GAME_PREFIX + gameKey, true);
        }
        return prefs.getBoolean(KEY_CONTROLS_VISIBLE, true);
    }

    public void setControlsVisible(String gameKey, boolean visible) {
        SharedPreferences.Editor editor = prefs.edit();
        if (gameKey != null && !gameKey.isEmpty() && isRememberPerGame()) {
            editor.putBoolean(KEY_CONTROLS_VISIBLE_GAME_PREFIX + gameKey, visible);
        } else {
            editor.putBoolean(KEY_CONTROLS_VISIBLE, visible);
        }
        editor.apply();
    }

    public int getDefaultProfileId() {
        return prefs.getInt(KEY_DEFAULT_PROFILE_ID, DEFAULT_PROFILE_ID);
    }

    public void setDefaultProfileId(int profileId) {
        prefs.edit().putInt(KEY_DEFAULT_PROFILE_ID, Math.max(0, profileId)).apply();
    }

    public int getProfileIdForGame(String gameKey) {
        if (gameKey == null || gameKey.isEmpty()) return -1;
        return prefs.getInt(KEY_GAME_PROFILE_PREFIX + gameKey, -1);
    }

    public void setProfileIdForGame(String gameKey, int profileId) {
        if (gameKey == null || gameKey.isEmpty()) return;
        prefs.edit().putInt(KEY_GAME_PROFILE_PREFIX + gameKey, Math.max(0, profileId)).apply();
    }

    public void clearProfileForGame(String gameKey) {
        if (gameKey == null || gameKey.isEmpty()) return;
        prefs.edit().remove(KEY_GAME_PROFILE_PREFIX + gameKey).apply();
    }

    public int resolveActiveProfileId(String gameKey) {
        if (gameKey != null && isRememberPerGame()) {
            int perGame = getProfileIdForGame(gameKey);
            if (perGame >= 0) return perGame;
        }
        return getDefaultProfileId();
    }

    public void saveActiveProfileSelection(String gameKey, int profileId) {
        int safeId = Math.max(0, profileId);
        SharedPreferences.Editor editor = prefs.edit();
        if (gameKey != null && !gameKey.isEmpty() && isRememberPerGame()) {
            editor.putInt(KEY_GAME_PROFILE_PREFIX + gameKey, safeId);
        } else {
            editor.putInt(KEY_DEFAULT_PROFILE_ID, safeId);
        }
        editor.apply();
    }

    public boolean isRememberPerGame() {
        return prefs.getBoolean(KEY_REMEMBER_PER_GAME, true);
    }

    public void setRememberPerGame(boolean remember) {
        prefs.edit().putBoolean(KEY_REMEMBER_PER_GAME, remember).apply();
    }

    public float getOverlayOpacity() {
        float value = prefs.getFloat(KEY_OVERLAY_OPACITY, DEFAULT_OPACITY);
        if (!Float.isFinite(value)) return DEFAULT_OPACITY;
        return Mathf.clamp(value, 0.05f, 1.0f);
    }

    public void setOverlayOpacity(float opacity) {
        float clamped = Float.isFinite(opacity) ? Mathf.clamp(opacity, 0.05f, 1.0f) : DEFAULT_OPACITY;
        prefs.edit().putFloat(KEY_OVERLAY_OPACITY, clamped).apply();
    }

    public boolean isHapticsEnabled() {
        return prefs.getBoolean(KEY_HAPTICS_ENABLED, true);
    }

    public void setHapticsEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_HAPTICS_ENABLED, enabled).apply();
    }

    public boolean isAutoHideTimeoutEnabled() {
        return prefs.getBoolean(KEY_AUTO_HIDE_TIMEOUT, false);
    }

    public void setAutoHideTimeoutEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_AUTO_HIDE_TIMEOUT, enabled).apply();
    }

    public boolean isSwipeButtonsEnabled() {
        return prefs.getBoolean(KEY_SWIPE_BUTTONS, true);
    }

    public void setSwipeButtonsEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SWIPE_BUTTONS, enabled).apply();
    }

    public boolean isSwipeDpadEnabled() {
        return prefs.getBoolean(KEY_SWIPE_DPAD, false);
    }

    public void setSwipeDpadEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SWIPE_DPAD, enabled).apply();
    }

    public boolean isSwipeSticksEnabled() {
        return prefs.getBoolean(KEY_SWIPE_STICKS, false);
    }

    public void setSwipeSticksEnabled(boolean enabled) {
        prefs.edit().putBoolean(KEY_SWIPE_STICKS, enabled).apply();
    }

    public VisualStyle getVisualStyle() {
        String raw = prefs.getString(KEY_VISUAL_STYLE, VisualStyle.GAMEHUB.name());
        try {
            return VisualStyle.valueOf(raw);
        } catch (IllegalArgumentException e) {
            return VisualStyle.GAMEHUB;
        }
    }

    public void setVisualStyle(VisualStyle style) {
        prefs.edit().putString(KEY_VISUAL_STYLE, (style != null ? style : VisualStyle.GAMEHUB).name()).apply();
    }
}
