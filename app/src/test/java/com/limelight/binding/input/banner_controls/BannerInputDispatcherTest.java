package com.limelight.binding.input.banner_controls;

import com.limelight.nvstream.input.ControllerPacket;
import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.*;

@Config(sdk = {33}, shadows = {com.limelight.shadows.ShadowMoonBridge.class, com.limelight.shadows.ShadowGameManager.class})
@RunWith(RobolectricTestRunner.class)
public class BannerInputDispatcherTest {

    private static class RecordingSink implements BannerInputDispatcher.InputSink {
        final List<short[]> keyboardEvents = new ArrayList<>();
        final List<Byte> mouseDowns = new ArrayList<>();
        final List<Byte> mouseUps = new ArrayList<>();
        final List<Short> scrolls = new ArrayList<>();
        int lastButtons;
        short lastLX, lastLY, lastRX, lastRY;
        byte lastLT, lastRT;
        int gamepadCallCount;
        int toggleDirectCalls;
        Boolean lastAltDirect;
        String lastToggledGroup;
        int showKbdCalls;

        @Override
        public void sendGamepadState(int buttonFlags, short leftStickX, short leftStickY,
                                     short rightStickX, short rightStickY,
                                     byte leftTrigger, byte rightTrigger) {
            gamepadCallCount++;
            lastButtons = buttonFlags;
            lastLX = leftStickX;
            lastLY = leftStickY;
            lastRX = rightStickX;
            lastRY = rightStickY;
            lastLT = leftTrigger;
            lastRT = rightTrigger;
        }

        @Override
        public void sendKeyboardInput(short keyCode, byte keyDirection, byte modifier, byte flags) {
            keyboardEvents.add(new short[]{keyCode, keyDirection, modifier});
        }

        @Override
        public void sendMouseButton(byte buttonId, boolean down) {
            if (down) mouseDowns.add(buttonId);
            else mouseUps.add(buttonId);
        }

        @Override
        public void sendMouseMove(short deltaX, short deltaY) {}

        @Override
        public void sendMouseScroll(short highResAmount) {
            scrolls.add(highResAmount);
        }

        @Override public void onShowAndroidKeyboard() { showKbdCalls++; }
        @Override public void onToggleDirectTouch() { toggleDirectCalls++; }
        @Override public void onAltDirectTouchChanged(boolean active) { lastAltDirect = active; }
        @Override public void onToggleGroup(String groupId) { lastToggledGroup = groupId; }
    }

    private RecordingSink sink;
    private BannerInputDispatcher dispatcher;

    @Before
    public void setUp() {
        sink = new RecordingSink();
        dispatcher = new BannerInputDispatcher(sink);
    }

    @Test
    public void keyboardRefCounting_andModifierMasks_workCleanly() {
        BannerControlElement dummy = null;
        dispatcher.handleCountedInputEvent(dummy, BannerBinding.KEY_SHIFT_L, true, 1f, false);
        dispatcher.handleCountedInputEvent(dummy, BannerBinding.KEY_W, true, 1f, false);
        // Second source also presses W
        dispatcher.handleCountedInputEvent(dummy, BannerBinding.KEY_W, true, 1f, false);
        // Releasing W once keeps KEY_W held until second release
        dispatcher.handleCountedInputEvent(dummy, BannerBinding.KEY_W, false, 0f, false);

        assertEquals(2, sink.keyboardEvents.size());
        short[] wDown = sink.keyboardEvents.get(1);
        assertEquals(BannerBinding.KEY_W.getArtemisKeyboardCode(), wDown[0]);
        assertEquals(KeyboardPacket.KEY_DOWN, wDown[1]);
        assertEquals(KeyboardPacket.MODIFIER_SHIFT, wDown[2]);

        // Final W release + Shift release
        dispatcher.handleCountedInputEvent(dummy, BannerBinding.KEY_W, false, 0f, false);
        dispatcher.handleCountedInputEvent(dummy, BannerBinding.KEY_SHIFT_L, false, 0f, false);
        assertEquals(4, sink.keyboardEvents.size());
        assertEquals(KeyboardPacket.KEY_UP, sink.keyboardEvents.get(2)[1]);
    }

    @Test
    public void gamepadThumbstick_invertsYAxisSoPushUpSendsPositiveShort() {
        dispatcher.handleStickInput(null, BannerBinding.GAMEPAD_LEFT_THUMB_UP, 0.5f, -1.0f);
        assertTrue(sink.gamepadCallCount > 0);
        assertTrue("Pushing stick up (deltaY = -1) must send positive Y to Artemis", sink.lastLY > 20000);
        assertTrue("Right push (deltaX = +0.5) must send positive X", sink.lastLX > 10000);
    }

    @Test
    public void specialBindings_andMouseButtons_dispatchAndReleaseAllCleansUp() {
        dispatcher.handleCountedInputEvent(null, BannerBinding.MOUSE_LEFT_BUTTON, true, 1f, false);
        dispatcher.handleCountedInputEvent(null, BannerBinding.ALT_DIRECT_TOUCH, true, 1f, false);
        dispatcher.handleCountedInputEvent(null, BannerBinding.TOGGLE_DIRECT_TOUCH, true, 1f, false);
        dispatcher.handleCountedInputEvent(null, BannerBinding.SHOW_ANDROID_KEYBOARD, true, 1f, false);
        dispatcher.handleCountedInputEvent(null, BannerBinding.MOUSE_SCROLL_UP, true, 1f, false);
        dispatcher.handleCountedInputEvent(null, BannerBinding.GAMEPAD_BUTTON_A, true, 1f, true);

        assertEquals(1, sink.mouseDowns.size());
        assertEquals(MouseButtonPacket.BUTTON_LEFT, (byte) sink.mouseDowns.get(0));
        assertEquals(Boolean.TRUE, sink.lastAltDirect);
        assertEquals(1, sink.toggleDirectCalls);
        assertEquals(1, sink.showKbdCalls);
        assertEquals(1, sink.scrolls.size());
        assertTrue((sink.lastButtons & ControllerPacket.A_FLAG) != 0);

        dispatcher.releaseAllInputs();
        assertEquals(1, sink.mouseUps.size());
        assertEquals(MouseButtonPacket.BUTTON_LEFT, (byte) sink.mouseUps.get(0));
        assertEquals(Boolean.FALSE, sink.lastAltDirect);
        assertEquals(0, sink.lastButtons);
    }
}
