package com.limelight.binding.input.banner_controls;

import android.content.Context;

import androidx.test.core.app.ApplicationProvider;

import com.limelight.TestLogSuppressor;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.BeforeClass;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.util.List;

import static org.junit.Assert.*;

@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class BannerControlsProfileTest {
    private Context ctx;

    @BeforeClass
    public static void setupClass() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        ctx = ApplicationProvider.getApplicationContext();
        File dir = BannerControlsManager.getProfilesDir(ctx);
        File[] files = dir.listFiles();
        if (files != null) {
            for (File f : files) f.delete();
        }
    }

    private BannerControlsView createSizedView(int width, int height) {
        BannerControlsView view = new BannerControlsView(ctx);
        view.layout(0, 0, width, height);
        return view;
    }

    @Test
    public void bundledPresets_seedAndLoadCleanly() {
        BannerControlsManager manager = new BannerControlsManager(ctx);
        List<BannerControlsProfile> profiles = manager.getProfiles();
        assertEquals(5, profiles.size());

        BannerControlsView view = createSizedView(1920, 1080);
        for (BannerControlsProfile profile : profiles) {
            profile.invalidateElements();
            profile.loadElements(view);
            assertFalse("Preset should have elements: " + profile.getName(),
                    profile.getElements().isEmpty());
        }

        BannerControlsProfile actionRpg = manager.getProfile(2);
        assertNotNull(actionRpg);
        assertEquals("Action RPG (Mobile Arc)", actionRpg.getName());
        boolean foundDynamicSprintStick = false;
        boolean foundMouseMoveAttack = false;
        for (BannerControlElement el : actionRpg.getElements()) {
            if (el.getType() == BannerControlElement.Type.DYNAMIC_STICK
                    && el.getOuterRingBinding() == BannerBinding.KEY_SHIFT_L) {
                foundDynamicSprintStick = true;
            }
            if (el.getType() == BannerControlElement.Type.BUTTON
                    && el.isMouseMoveMode()
                    && el.getBindingAt(0) == BannerBinding.MOUSE_LEFT_BUTTON) {
                foundMouseMoveAttack = true;
            }
        }
        assertTrue(foundDynamicSprintStick);
        assertTrue(foundMouseMoveAttack);
    }

    @Test
    public void allNineTypes_ghostAndCombos_roundTripSaveAndLoad() {
        BannerControlsManager manager = new BannerControlsManager(ctx);
        BannerControlsProfile created = manager.createProfile("Full Features Test");
        BannerControlsView view = createSizedView(2000, 1000);
        created.loadElements(view);
        created.addGroup("Combat");
        created.setThemeColor(0xFFAB47BC);

        BannerControlElement.Type[] allTypes = BannerControlElement.Type.values();
        assertEquals(9, allTypes.length);
        for (int i = 0; i < allTypes.length; i++) {
            BannerControlElement el = new BannerControlElement(view);
            el.setType(allTypes[i]);
            el.setPosition(100 + i * 150, 500);
            if (allTypes[i] == BannerControlElement.Type.BUTTON) {
                el.setOpacity(0.0f); // Ghost HUD
                el.setMouseMoveMode(true);
                el.setGroupId("Combat");
                el.setCombo(0, new BannerBinding[]{BannerBinding.KEY_CTRL_L, BannerBinding.KEY_E});
            } else if (allTypes[i] == BannerControlElement.Type.STICK) {
                el.setOuterRingBinding(BannerBinding.KEY_SHIFT_L);
            }
            created.addElement(el);
        }

        assertTrue(created.save());

        // Reload in fresh manager + different screen dimensions to verify proportional scaling
        manager.reloadProfiles();
        BannerControlsProfile reloaded = manager.getProfile(created.id);
        assertNotNull(reloaded);
        assertEquals(0xFFAB47BC, reloaded.getEffectiveAccentColor());

        BannerControlsView halfScreenView = createSizedView(1000, 500);
        reloaded.invalidateElements();
        reloaded.loadElements(halfScreenView);
        assertEquals(9, reloaded.getElements().size());

        BannerControlElement ghostBtn = reloaded.getElements().get(0);
        assertEquals(BannerControlElement.Type.BUTTON, ghostBtn.getType());
        assertEquals(0.0f, ghostBtn.getOpacity(), 0.001f);
        assertTrue(ghostBtn.isMouseMoveMode());
        assertEquals("Combat", ghostBtn.getGroupId());
        assertTrue(ghostBtn.hasCombo(0));
        assertArrayEquals(
                new BannerBinding[]{BannerBinding.KEY_CTRL_L, BannerBinding.KEY_E},
                ghostBtn.getCombo(0));
        // Scaled from x=100/2000 -> 50/1000
        assertEquals(50, ghostBtn.getX());
        assertEquals(250, ghostBtn.getY());

        BannerControlElement stick = reloaded.getElements().get(3);
        assertEquals(BannerControlElement.Type.STICK, stick.getType());
        assertEquals(BannerBinding.KEY_SHIFT_L, stick.getOuterRingBinding());
    }

    @Test
    public void importExternalIcpJson_parsesBannerlatorAndLudashiFields() throws Exception {
        JSONObject external = new JSONObject();
        external.put("format", "ludashi");
        external.put("formatVersion", 2);
        external.put("minReaderVersion", 2);
        external.put("name", "Imported Genshin Pad");
        external.put("cursorSpeed", 1.5);
        external.put("customAccentEnabled", true);
        external.put("customAccentColor", 0xFF00BCD4);

        JSONArray elements = new JSONArray();
        JSONObject btn = new JSONObject();
        btn.put("type", "BUTTON");
        btn.put("shape", "CIRCLE");
        btn.put("x", 0.8);
        btn.put("y", 0.7);
        btn.put("scale", 1.2);
        btn.put("opacity", 0.0);
        btn.put("mouseMoveMode", true);
        btn.put("bindings", new JSONArray().put("KEY_CTRL")); // legacy alias!
        elements.put(btn);
        external.put("elements", elements);

        BannerControlsManager manager = new BannerControlsManager(ctx);
        BannerControlsProfile imported = manager.importProfile(external);
        assertNotNull(imported);
        assertEquals("Imported Genshin Pad", imported.getName());

        BannerControlsView view = createSizedView(1000, 1000);
        imported.loadElements(view);
        assertEquals(1, imported.getElements().size());
        BannerControlElement loadedBtn = imported.getElements().get(0);
        assertEquals(BannerBinding.KEY_CTRL_L, loadedBtn.getBindingAt(0));
        assertEquals(0.0f, loadedBtn.getOpacity(), 0.001f);
        assertTrue(loadedBtn.isMouseMoveMode());
    }
}
