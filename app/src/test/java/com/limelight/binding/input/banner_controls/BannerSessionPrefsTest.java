package com.limelight.binding.input.banner_controls;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.TestLogSuppressor;

import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import static org.junit.Assert.*;

@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class BannerSessionPrefsTest {
    private Context ctx;

    @BeforeClass
    public static void setupClass() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        ctx = ApplicationProvider.getApplicationContext();
        ctx.getSharedPreferences(BannerSessionPrefs.PREFS_NAME, Context.MODE_PRIVATE)
                .edit().clear().commit();
    }

    @Test
    public void perGameProfileAndVisibility_persistAcrossSessions() {
        String genshinKey = BannerSessionPrefs.buildGameKey("pc-1", "uuid-g", 10, "Genshin Impact");
        String cs2Key = BannerSessionPrefs.buildGameKey("pc-1", null, 20, "Counter-Strike 2");
        assertEquals("pc-1_uuid-g", genshinKey);
        assertEquals("pc-1_id_20", cs2Key);

        BannerSessionPrefs session1 = new BannerSessionPrefs(ctx);
        session1.setRememberPerGame(true);
        session1.setDefaultProfileId(1);
        session1.saveActiveProfileSelection(genshinKey, 2);
        session1.saveActiveProfileSelection(cs2Key, 4);
        session1.setControlsVisible(cs2Key, false);
        session1.setOverlayOpacity(0.55f);
        session1.setVisualStyle(VisualStyle.ORIGINAL);
        session1.setHapticsEnabled(false);
        session1.setAutoHideTimeoutEnabled(true);
        session1.setSwipeDpadEnabled(true);

        // New instance simulates restarting streaming / reopening app
        BannerSessionPrefs session2 = new BannerSessionPrefs(ctx);
        assertEquals(2, session2.resolveActiveProfileId(genshinKey));
        assertEquals(4, session2.resolveActiveProfileId(cs2Key));
        assertTrue(session2.isControlsVisible(genshinKey));
        assertFalse(session2.isControlsVisible(cs2Key));
        assertEquals(0.55f, session2.getOverlayOpacity(), 0.001f);
        assertEquals(VisualStyle.ORIGINAL, session2.getVisualStyle());
        assertFalse(session2.isHapticsEnabled());
        assertTrue(session2.isAutoHideTimeoutEnabled());
        assertTrue(session2.isSwipeDpadEnabled());

        // Switching rememberPerGame off falls back to global default profile id
        session2.setRememberPerGame(false);
        assertEquals(1, session2.resolveActiveProfileId(genshinKey));
    }
}
