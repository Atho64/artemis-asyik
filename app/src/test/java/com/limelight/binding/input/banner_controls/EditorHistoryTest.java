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

import java.io.File;

import static org.junit.Assert.*;

@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class EditorHistoryTest {
    private Context ctx;
    private BannerControlsView view;
    private BannerControlsProfile profile;
    private EditorHistory history;

    @BeforeClass
    public static void setupClass() {
        TestLogSuppressor.install();
    }

    @Before
    public void setUp() {
        ctx = ApplicationProvider.getApplicationContext();
        File dir = BannerControlsManager.getProfilesDir(ctx);
        File[] files = dir.listFiles();
        if (files != null) for (File f : files) f.delete();

        view = new BannerControlsView(ctx);
        view.layout(0, 0, 1000, 1000);
        BannerControlsManager mgr = new BannerControlsManager(ctx);
        profile = mgr.createProfile("Undo Test");
        profile.loadElements(view);
        view.setProfile(profile);
        view.setEditMode(true);
        history = new EditorHistory(profile, view);
    }

    @Test
    public void undo_restoresMovesAndRespects30StepCap() {
        BannerControlElement el = new BannerControlElement(view);
        el.setType(BannerControlElement.Type.BUTTON);
        el.setPosition(100, 100);
        profile.addElement(el);
        view.selectElementAt(el);

        assertFalse(history.canUndo());

        // Perform 35 edits; oldest 5 fall off 30-step stack
        for (int step = 1; step <= 35; step++) {
            history.begin();
            profile.getElements().get(0).setPosition(100 + step * 10, 100);
            history.commit();
        }
        assertTrue(history.canUndo());
        assertEquals(450, profile.getElements().get(0).getX());

        int undoneCount = 0;
        while (history.canUndo()) {
            assertTrue(history.undo());
            undoneCount++;
        }
        assertEquals(30, undoneCount);
        // After 30 undos from step 35, should land on step 5 (100 + 50 = 150)
        assertEquals(150, profile.getElements().get(0).getX());
    }

    @Test
    public void duplicateSelected_createsOffsetCopyAndIsUndoable() {
        BannerControlElement el = new BannerControlElement(view);
        el.setType(BannerControlElement.Type.BUTTON);
        el.setPosition(200, 200);
        el.setText("ATK");
        profile.addElement(el);
        view.selectElementAt(el);

        BannerControlElement copy = history.duplicateSelected();
        assertNotNull(copy);
        assertEquals(2, profile.getElements().size());
        assertEquals("ATK", copy.getText());
        assertTrue(copy.getX() > el.getX());
        assertSame(copy, view.getSelectedElement());

        assertTrue(history.undo());
        assertEquals(1, profile.getElements().size());
    }
}
