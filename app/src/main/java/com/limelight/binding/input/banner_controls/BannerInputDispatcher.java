package com.limelight.binding.input.banner_controls;

import android.os.Handler;
import android.os.Looper;

import com.limelight.nvstream.input.KeyboardPacket;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;

/**
 * Translates BannerControlElement events into Artemis gamepad, keyboard, and mouse packets.
 * Maintains reference counts for shared bindings, 60Hz mouse movement timer, modifier masks,
 * and UDP-safe gamepad packet retransmissions.
 */
public class BannerInputDispatcher {
    public interface InputSink {
        void sendGamepadState(
                int buttonFlags,
                short leftStickX,
                short leftStickY,
                short rightStickX,
                short rightStickY,
                byte leftTrigger,
                byte rightTrigger);

        void sendKeyboardInput(short keyCode, byte keyDirection, byte modifier, byte flags);

        void sendMouseButton(byte buttonId, boolean down);

        void sendMouseMove(short deltaX, short deltaY);

        void sendMouseScroll(short highResAmount);

        void onShowAndroidKeyboard();

        void onToggleDirectTouch();

        void onAltDirectTouchChanged(boolean active);

        void onToggleGroup(String groupId);
    }

    private static final short MOUSE_WHEEL_DELTA = 120;
    private static final float BASE_MOUSE_MOVE_PX_PER_TICK = 12.0f;

    private final InputSink sink;
    private final Handler handler;
    private final BannerGamepadState gamepadState = new BannerGamepadState();
    private final Map<BannerBinding, Integer> activeVirtualBindings = new EnumMap<>(BannerBinding.class);
    private final Map<BannerControlElement, VirtualStickState> activeVirtualSticks = new HashMap<>();
    private final Map<VirtualMouseBindingKey, Float> activeVirtualMouseBindings = new HashMap<>();

    private float cursorSpeed = 1.0f;
    private byte activeModifiers = 0;
    private boolean altDirectTouchActive = false;
    private volatile float virtualMouseMoveX = 0f;
    private volatile float virtualMouseMoveY = 0f;
    private volatile Timer mouseMoveTimer;

    private final Runnable delayedGamepadRetransmit = this::pushGamepadStateNow;

    private static class VirtualStickState {
        final BannerBinding binding;
        final float x;
        final float y;

        VirtualStickState(BannerBinding binding, float x, float y) {
            this.binding = binding;
            this.x = x;
            this.y = y;
        }
    }

    private static class VirtualMouseBindingKey {
        final BannerControlElement owner;
        final int slot;
        final BannerBinding binding;

        VirtualMouseBindingKey(BannerControlElement owner, int slot, BannerBinding binding) {
            this.owner = owner;
            this.slot = slot;
            this.binding = binding;
        }

        @Override
        public boolean equals(Object obj) {
            if (!(obj instanceof VirtualMouseBindingKey)) return false;
            VirtualMouseBindingKey other = (VirtualMouseBindingKey) obj;
            return owner == other.owner && slot == other.slot && binding == other.binding;
        }

        @Override
        public int hashCode() {
            return 31 * (31 * System.identityHashCode(owner) + slot) + binding.ordinal();
        }
    }

    public BannerInputDispatcher(InputSink sink) {
        this(sink, new Handler(Looper.getMainLooper()));
    }

    public BannerInputDispatcher(InputSink sink, Handler handler) {
        this.sink = sink;
        this.handler = handler;
    }

    public void setCursorSpeed(float cursorSpeed) {
        this.cursorSpeed = Float.isFinite(cursorSpeed) ? Mathf.clamp(cursorSpeed, 0.1f, 5.0f) : 1.0f;
    }

    public float getCursorSpeed() {
        return cursorSpeed;
    }

    public BannerGamepadState getGamepadState() {
        return gamepadState;
    }

    public static boolean isWheelPulseBinding(BannerBinding binding) {
        return binding == BannerBinding.MOUSE_SCROLL_UP || binding == BannerBinding.MOUSE_SCROLL_DOWN;
    }

    public static boolean isPulseBinding(BannerBinding binding) {
        return binding == BannerBinding.SHOW_ANDROID_KEYBOARD
                || binding == BannerBinding.TOGGLE_DIRECT_TOUCH
                || binding == BannerBinding.ALT_DIRECT_TOUCH
                || binding == BannerBinding.TOGGLE_GROUP
                || isWheelPulseBinding(binding);
    }

    public static boolean isMomentaryBinding(BannerBinding binding) {
        return binding != null && (binding.isMouseMove() || isPulseBinding(binding));
    }

    public static boolean isThumbBinding(BannerBinding binding) {
        return binding == BannerBinding.GAMEPAD_LEFT_THUMB_UP
                || binding == BannerBinding.GAMEPAD_LEFT_THUMB_RIGHT
                || binding == BannerBinding.GAMEPAD_LEFT_THUMB_DOWN
                || binding == BannerBinding.GAMEPAD_LEFT_THUMB_LEFT
                || binding == BannerBinding.GAMEPAD_RIGHT_THUMB_UP
                || binding == BannerBinding.GAMEPAD_RIGHT_THUMB_RIGHT
                || binding == BannerBinding.GAMEPAD_RIGHT_THUMB_DOWN
                || binding == BannerBinding.GAMEPAD_RIGHT_THUMB_LEFT;
    }

    private static boolean isLeftStickBinding(BannerBinding binding) {
        return binding == BannerBinding.GAMEPAD_LEFT_THUMB_UP
                || binding == BannerBinding.GAMEPAD_LEFT_THUMB_DOWN
                || binding == BannerBinding.GAMEPAD_LEFT_THUMB_LEFT
                || binding == BannerBinding.GAMEPAD_LEFT_THUMB_RIGHT;
    }

    public void handleCountedInputEvent(
            BannerControlElement owner,
            BannerBinding binding,
            boolean isActionDown,
            float offset,
            boolean sendUpdate) {
        if (binding == null || binding == BannerBinding.NONE) return;
        if (isMomentaryBinding(binding)) {
            handleSingleEvent(owner, binding, isActionDown, offset, sendUpdate);
            return;
        }

        int count = activeVirtualBindings.getOrDefault(binding, 0);
        boolean stateChanged;
        if (isActionDown) {
            activeVirtualBindings.put(binding, count + 1);
            stateChanged = (count == 0);
        } else if (count <= 1) {
            activeVirtualBindings.remove(binding);
            stateChanged = (count == 1);
        } else {
            activeVirtualBindings.put(binding, count - 1);
            stateChanged = false;
        }
        if (!stateChanged) return;

        if (isThumbBinding(binding)) {
            rebuildVirtualStickAxes();
            if (sendUpdate) sendGamepadUpdateWithRetransmit();
        } else {
            handleSingleEvent(owner, binding, isActionDown, offset, sendUpdate);
        }
    }

    public void handleSingleEvent(
            BannerControlElement owner,
            BannerBinding binding,
            boolean isActionDown,
            float offset,
            boolean sendUpdate) {
        if (binding == null || binding == BannerBinding.NONE) return;

        if (binding == BannerBinding.SHOW_ANDROID_KEYBOARD) {
            if (isActionDown) sink.onShowAndroidKeyboard();
            return;
        }
        if (binding == BannerBinding.TOGGLE_DIRECT_TOUCH) {
            if (isActionDown) sink.onToggleDirectTouch();
            return;
        }
        if (binding == BannerBinding.ALT_DIRECT_TOUCH) {
            if (isActionDown) {
                altDirectTouchActive = !altDirectTouchActive;
                short altCode = BannerBinding.KEY_ALT_L.getArtemisKeyboardCode();
                if (altDirectTouchActive) {
                    activeModifiers |= KeyboardPacket.MODIFIER_ALT;
                    sink.sendKeyboardInput(altCode, KeyboardPacket.KEY_DOWN, activeModifiers, (byte) 0);
                } else {
                    activeModifiers &= ~KeyboardPacket.MODIFIER_ALT;
                    sink.sendKeyboardInput(altCode, KeyboardPacket.KEY_UP, activeModifiers, (byte) 0);
                }
                sink.onAltDirectTouchChanged(altDirectTouchActive);
            }
            return;
        }
        if (binding == BannerBinding.TOGGLE_GROUP) {
            if (isActionDown && owner != null) {
                sink.onToggleGroup(owner.getGroupId());
            }
            return;
        }

        if (binding.isGamepad()) {
            applyGamepadBinding(binding, isActionDown, offset);
            if (sendUpdate) sendGamepadUpdateWithRetransmit();
            return;
        }

        if (binding.isMouseMove()) {
            if (binding == BannerBinding.MOUSE_MOVE_LEFT || binding == BannerBinding.MOUSE_MOVE_RIGHT) {
                virtualMouseMoveX = isActionDown
                        ? (offset != 0 ? offset : (binding == BannerBinding.MOUSE_MOVE_LEFT ? -1f : 1f))
                        : 0f;
            } else {
                virtualMouseMoveY = isActionDown
                        ? (offset != 0 ? offset : (binding == BannerBinding.MOUSE_MOVE_UP ? -1f : 1f))
                        : 0f;
            }
            updateMouseMoveTimer();
            return;
        }

        if (isWheelPulseBinding(binding)) {
            if (!isActionDown) return;
            short delta = (binding == BannerBinding.MOUSE_SCROLL_UP) ? MOUSE_WHEEL_DELTA : (short) -MOUSE_WHEEL_DELTA;
            sink.sendMouseScroll(delta);
            return;
        }

        byte mouseBtn = binding.getMouseButtonPacketId();
        if (mouseBtn != 0) {
            sink.sendMouseButton(mouseBtn, isActionDown);
            return;
        }

        short vk = binding.getArtemisKeyboardCode();
        if (vk != 0) {
            byte mod = binding.getKeyboardModifierMask();
            if (isActionDown) {
                activeModifiers |= mod;
                sink.sendKeyboardInput(vk, KeyboardPacket.KEY_DOWN, activeModifiers, (byte) 0);
            } else {
                activeModifiers &= ~mod;
                sink.sendKeyboardInput(vk, KeyboardPacket.KEY_UP, activeModifiers, (byte) 0);
            }
        }
    }

    public void handleStickInput(BannerControlElement owner, BannerBinding firstBinding, float deltaX, float deltaY) {
        if (!isThumbBinding(firstBinding)) return;
        if (deltaX == 0f && deltaY == 0f) {
            activeVirtualSticks.remove(owner);
        } else {
            activeVirtualSticks.put(owner, new VirtualStickState(firstBinding, deltaX, deltaY));
        }
        rebuildVirtualStickAxes();
        sendGamepadUpdateWithRetransmit();
    }

    public void handleMouseMoveInput(
            BannerControlElement owner,
            int slot,
            BannerBinding binding,
            boolean pressed,
            float offset) {
        VirtualMouseBindingKey key = new VirtualMouseBindingKey(owner, slot, binding);
        if (pressed) {
            float value = offset != 0f
                    ? offset
                    : (binding == BannerBinding.MOUSE_MOVE_LEFT || binding == BannerBinding.MOUSE_MOVE_UP ? -1f : 1f);
            activeVirtualMouseBindings.put(key, value);
        } else {
            activeVirtualMouseBindings.remove(key);
        }

        float x = 0f;
        float y = 0f;
        for (Map.Entry<VirtualMouseBindingKey, Float> entry : activeVirtualMouseBindings.entrySet()) {
            BannerBinding activeBinding = entry.getKey().binding;
            if (activeBinding == BannerBinding.MOUSE_MOVE_LEFT || activeBinding == BannerBinding.MOUSE_MOVE_RIGHT) {
                x += entry.getValue();
            } else if (activeBinding == BannerBinding.MOUSE_MOVE_UP || activeBinding == BannerBinding.MOUSE_MOVE_DOWN) {
                y += entry.getValue();
            }
        }
        virtualMouseMoveX = Mathf.clamp(x, -1f, 1f);
        virtualMouseMoveY = Mathf.clamp(y, -1f, 1f);
        updateMouseMoveTimer();
    }

    public void sendRelativeMouseDelta(float dx, float dy) {
        int ix = Math.round(dx * cursorSpeed);
        int iy = Math.round(dy * cursorSpeed);
        if (ix != 0 || iy != 0) {
            sink.sendMouseMove((short) Mathf.clamp(ix, Short.MIN_VALUE, Short.MAX_VALUE),
                    (short) Mathf.clamp(iy, Short.MIN_VALUE, Short.MAX_VALUE));
        }
    }

    public void sendMouseScroll(int delta) {
        if (delta != 0) {
            sink.sendMouseScroll((short) Mathf.clamp(delta, Short.MIN_VALUE, Short.MAX_VALUE));
        }
    }

    public void sendGamepadUpdate() {
        sendGamepadUpdateWithRetransmit();
    }

    private void sendGamepadUpdateWithRetransmit() {
        handler.removeCallbacks(delayedGamepadRetransmit);
        pushGamepadStateNow();
        // Retransmit shortly after so axis-zeroing / button release packets survive UDP drops.
        handler.postDelayed(delayedGamepadRetransmit, 25);
        handler.postDelayed(delayedGamepadRetransmit, 50);
        handler.postDelayed(delayedGamepadRetransmit, 75);
    }

    private void pushGamepadStateNow() {
        int flags = gamepadState.buildControllerPacketFlags();
        short lx = (short) Math.round(Mathf.clamp(gamepadState.thumbLX, -1f, 1f) * 0x7FFE);
        // Artemis ControllerHandler expects +0x7FFE for UP and -0x7FFE for DOWN.
        short ly = (short) Math.round(-Mathf.clamp(gamepadState.thumbLY, -1f, 1f) * 0x7FFE);
        short rx = (short) Math.round(Mathf.clamp(gamepadState.thumbRX, -1f, 1f) * 0x7FFE);
        short ry = (short) Math.round(-Mathf.clamp(gamepadState.thumbRY, -1f, 1f) * 0x7FFE);
        byte lt = (byte) Math.round(Mathf.clamp(gamepadState.triggerL, 0f, 1f) * 255f);
        byte rt = (byte) Math.round(Mathf.clamp(gamepadState.triggerR, 0f, 1f) * 255f);
        sink.sendGamepadState(flags, lx, ly, rx, ry, lt, rt);
    }

    private void applyGamepadBinding(BannerBinding binding, boolean isActionDown, float offset) {
        if (binding == BannerBinding.GAMEPAD_BUTTON_GUIDE) {
            gamepadState.setGuidePressed(isActionDown);
            return;
        }

        int buttonIdx = binding.ordinal() - BannerBinding.GAMEPAD_BUTTON_A.ordinal();
        if (buttonIdx >= 0 && buttonIdx <= BannerGamepadState.IDX_BUTTON_R2) {
            if (buttonIdx == BannerGamepadState.IDX_BUTTON_L2) {
                gamepadState.triggerL = isActionDown ? (offset != 0f ? Math.abs(offset) : 1.0f) : 0f;
            } else if (buttonIdx == BannerGamepadState.IDX_BUTTON_R2) {
                gamepadState.triggerR = isActionDown ? (offset != 0f ? Math.abs(offset) : 1.0f) : 0f;
            } else {
                gamepadState.setPressed(buttonIdx, isActionDown);
            }
            return;
        }

        float val = (isActionDown && offset == 0f) ? 1.0f : Math.abs(offset);
        switch (binding) {
            case GAMEPAD_LEFT_THUMB_UP:
                gamepadState.thumbLY = isActionDown ? -val : 0f;
                break;
            case GAMEPAD_LEFT_THUMB_DOWN:
                gamepadState.thumbLY = isActionDown ? val : 0f;
                break;
            case GAMEPAD_LEFT_THUMB_LEFT:
                gamepadState.thumbLX = isActionDown ? -val : 0f;
                break;
            case GAMEPAD_LEFT_THUMB_RIGHT:
                gamepadState.thumbLX = isActionDown ? val : 0f;
                break;
            case GAMEPAD_RIGHT_THUMB_UP:
                gamepadState.thumbRY = isActionDown ? -val : 0f;
                break;
            case GAMEPAD_RIGHT_THUMB_DOWN:
                gamepadState.thumbRY = isActionDown ? val : 0f;
                break;
            case GAMEPAD_RIGHT_THUMB_LEFT:
                gamepadState.thumbRX = isActionDown ? -val : 0f;
                break;
            case GAMEPAD_RIGHT_THUMB_RIGHT:
                gamepadState.thumbRX = isActionDown ? val : 0f;
                break;
            case GAMEPAD_DPAD_UP:
                gamepadState.dpad[0] = isActionDown;
                break;
            case GAMEPAD_DPAD_RIGHT:
                gamepadState.dpad[1] = isActionDown;
                break;
            case GAMEPAD_DPAD_DOWN:
                gamepadState.dpad[2] = isActionDown;
                break;
            case GAMEPAD_DPAD_LEFT:
                gamepadState.dpad[3] = isActionDown;
                break;
            default:
                break;
        }
    }

    private void rebuildVirtualStickAxes() {
        gamepadState.thumbLX = 0f;
        gamepadState.thumbLY = 0f;
        gamepadState.thumbRX = 0f;
        gamepadState.thumbRY = 0f;

        for (VirtualStickState stick : activeVirtualSticks.values()) {
            if (isLeftStickBinding(stick.binding)) {
                gamepadState.thumbLX = Mathf.clamp(gamepadState.thumbLX + stick.x, -1f, 1f);
                gamepadState.thumbLY = Mathf.clamp(gamepadState.thumbLY + stick.y, -1f, 1f);
            } else {
                gamepadState.thumbRX = Mathf.clamp(gamepadState.thumbRX + stick.x, -1f, 1f);
                gamepadState.thumbRY = Mathf.clamp(gamepadState.thumbRY + stick.y, -1f, 1f);
            }
        }
        for (BannerBinding binding : activeVirtualBindings.keySet()) {
            if (!isThumbBinding(binding)) continue;
            switch (binding) {
                case GAMEPAD_LEFT_THUMB_UP: gamepadState.thumbLY = Mathf.clamp(gamepadState.thumbLY - 1f, -1f, 1f); break;
                case GAMEPAD_LEFT_THUMB_RIGHT: gamepadState.thumbLX = Mathf.clamp(gamepadState.thumbLX + 1f, -1f, 1f); break;
                case GAMEPAD_LEFT_THUMB_DOWN: gamepadState.thumbLY = Mathf.clamp(gamepadState.thumbLY + 1f, -1f, 1f); break;
                case GAMEPAD_LEFT_THUMB_LEFT: gamepadState.thumbLX = Mathf.clamp(gamepadState.thumbLX - 1f, -1f, 1f); break;
                case GAMEPAD_RIGHT_THUMB_UP: gamepadState.thumbRY = Mathf.clamp(gamepadState.thumbRY - 1f, -1f, 1f); break;
                case GAMEPAD_RIGHT_THUMB_RIGHT: gamepadState.thumbRX = Mathf.clamp(gamepadState.thumbRX + 1f, -1f, 1f); break;
                case GAMEPAD_RIGHT_THUMB_DOWN: gamepadState.thumbRY = Mathf.clamp(gamepadState.thumbRY + 1f, -1f, 1f); break;
                case GAMEPAD_RIGHT_THUMB_LEFT: gamepadState.thumbRX = Mathf.clamp(gamepadState.thumbRX - 1f, -1f, 1f); break;
                default: break;
            }
        }
    }

    private void updateMouseMoveTimer() {
        if (virtualMouseMoveX != 0f || virtualMouseMoveY != 0f) {
            if (mouseMoveTimer == null) {
                mouseMoveTimer = new Timer(true);
                mouseMoveTimer.schedule(new TimerTask() {
                    @Override
                    public void run() {
                        float mx = virtualMouseMoveX;
                        float my = virtualMouseMoveY;
                        if (mx != 0f || my != 0f) {
                            int dx = Math.round(mx * cursorSpeed * BASE_MOUSE_MOVE_PX_PER_TICK);
                            int dy = Math.round(my * cursorSpeed * BASE_MOUSE_MOVE_PX_PER_TICK);
                            if (dx != 0 || dy != 0) {
                                sink.sendMouseMove((short) dx, (short) dy);
                            }
                        }
                    }
                }, 0, 1000 / 60);
            }
        } else {
            stopMouseMoveTimer();
        }
    }

    public void stopMouseMoveTimer() {
        if (mouseMoveTimer != null) {
            mouseMoveTimer.cancel();
            mouseMoveTimer = null;
        }
    }

    public void releaseAllInputs() {
        stopMouseMoveTimer();
        handler.removeCallbacks(delayedGamepadRetransmit);

        // Release any held keyboard or mouse bindings cleanly
        for (BannerBinding binding : activeVirtualBindings.keySet().toArray(new BannerBinding[0])) {
            if (!binding.isGamepad() && !isThumbBinding(binding)) {
                handleSingleEvent(null, binding, false, 0f, false);
            }
        }
        if (altDirectTouchActive) {
            altDirectTouchActive = false;
            activeModifiers &= ~KeyboardPacket.MODIFIER_ALT;
            sink.sendKeyboardInput(BannerBinding.KEY_ALT_L.getArtemisKeyboardCode(), KeyboardPacket.KEY_UP, activeModifiers, (byte) 0);
            sink.onAltDirectTouchChanged(false);
        }

        activeVirtualBindings.clear();
        activeVirtualSticks.clear();
        activeVirtualMouseBindings.clear();
        virtualMouseMoveX = 0f;
        virtualMouseMoveY = 0f;
        activeModifiers = 0;
        gamepadState.reset();
        pushGamepadStateNow();
    }
}
