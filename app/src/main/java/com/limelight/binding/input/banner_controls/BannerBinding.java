package com.limelight.binding.input.banner_controls;

import androidx.annotation.NonNull;

import com.limelight.nvstream.input.KeyboardPacket;
import com.limelight.nvstream.input.MouseButtonPacket;

import java.util.ArrayList;

/**
 * Input binding definitions compatible with Bannerlator and Winlator-Ludashi .icp profiles,
 * extended with Artemis streaming & mobile Action-RPG ergonomics bindings.
 */
public enum BannerBinding {
    NONE(0),
    MOUSE_LEFT_BUTTON(0),
    MOUSE_MIDDLE_BUTTON(0),
    MOUSE_RIGHT_BUTTON(0),
    MOUSE_MOVE_LEFT(0),
    MOUSE_MOVE_RIGHT(0),
    MOUSE_MOVE_UP(0),
    MOUSE_MOVE_DOWN(0),
    MOUSE_SCROLL_UP(0),
    MOUSE_SCROLL_DOWN(0),
    KEY_UP(0x26),
    KEY_RIGHT(0x27),
    KEY_DOWN(0x28),
    KEY_LEFT(0x25),
    KEY_ENTER(0x0D),
    KEY_ESC(0x1B),
    KEY_BKSP(0x08),
    KEY_DEL(0x2E),
    KEY_TAB(0x09),
    KEY_SPACE(0x20),
    KEY_CTRL_L(0xA2),
    KEY_CTRL_R(0xA3),
    KEY_INSERT(0x2D),
    KEY_SHIFT_L(0xA0),
    KEY_SHIFT_R(0xA1),
    KEY_ALT_L(0xA4),
    KEY_ALT_R(0xA5),
    KEY_HOME(0x24),
    KEY_END(0x23),
    KEY_PRTSCN(0x9A),
    KEY_PG_UP(0x21),
    KEY_PG_DOWN(0x22),
    KEY_CAPS_LOCK(0x14),
    KEY_NUM_LOCK(0x90),
    KEY_0(0x30),
    KEY_1(0x31),
    KEY_2(0x32),
    KEY_3(0x33),
    KEY_4(0x34),
    KEY_5(0x35),
    KEY_6(0x36),
    KEY_7(0x37),
    KEY_8(0x38),
    KEY_9(0x39),
    KEY_A(0x41),
    KEY_B(0x42),
    KEY_C(0x43),
    KEY_D(0x44),
    KEY_E(0x45),
    KEY_F(0x46),
    KEY_G(0x47),
    KEY_H(0x48),
    KEY_I(0x49),
    KEY_J(0x4A),
    KEY_K(0x4B),
    KEY_L(0x4C),
    KEY_M(0x4D),
    KEY_N(0x4E),
    KEY_O(0x4F),
    KEY_P(0x50),
    KEY_Q(0x51),
    KEY_R(0x52),
    KEY_S(0x53),
    KEY_T(0x54),
    KEY_U(0x55),
    KEY_V(0x56),
    KEY_W(0x57),
    KEY_X(0x58),
    KEY_Y(0x59),
    KEY_Z(0x5A),
    KEY_BRACKET_LEFT(0xDB),
    KEY_BRACKET_RIGHT(0xDD),
    KEY_BACKSLASH(0xDC),
    KEY_SLASH(0xBF),
    KEY_SEMICOLON(0xBA),
    KEY_COMMA(0xBC),
    KEY_PERIOD(0xBE),
    KEY_APOSTROPHE(0xDE),
    KEY_KP_ADD(0x6B),
    KEY_MINUS(0xBD),
    KEY_GRAVE(0xC0),
    KEY_F1(0x70),
    KEY_F2(0x71),
    KEY_F3(0x72),
    KEY_F4(0x73),
    KEY_F5(0x74),
    KEY_F6(0x75),
    KEY_F7(0x76),
    KEY_F8(0x77),
    KEY_F9(0x78),
    KEY_F10(0x79),
    KEY_F11(0x7A),
    KEY_F12(0x7B),
    KEY_KP_0(0x60),
    KEY_KP_1(0x61),
    KEY_KP_2(0x62),
    KEY_KP_3(0x63),
    KEY_KP_4(0x64),
    KEY_KP_5(0x65),
    KEY_KP_6(0x66),
    KEY_KP_7(0x67),
    KEY_KP_8(0x68),
    KEY_KP_9(0x69),
    GAMEPAD_BUTTON_A(0),
    GAMEPAD_BUTTON_B(0),
    GAMEPAD_BUTTON_X(0),
    GAMEPAD_BUTTON_Y(0),
    GAMEPAD_BUTTON_L1(0),
    GAMEPAD_BUTTON_R1(0),
    GAMEPAD_BUTTON_SELECT(0),
    GAMEPAD_BUTTON_START(0),
    GAMEPAD_BUTTON_L3(0),
    GAMEPAD_BUTTON_R3(0),
    GAMEPAD_BUTTON_L2(0),
    GAMEPAD_BUTTON_R2(0),
    GAMEPAD_LEFT_THUMB_UP(0),
    GAMEPAD_LEFT_THUMB_RIGHT(0),
    GAMEPAD_LEFT_THUMB_DOWN(0),
    GAMEPAD_LEFT_THUMB_LEFT(0),
    GAMEPAD_RIGHT_THUMB_UP(0),
    GAMEPAD_RIGHT_THUMB_RIGHT(0),
    GAMEPAD_RIGHT_THUMB_DOWN(0),
    GAMEPAD_RIGHT_THUMB_LEFT(0),
    GAMEPAD_DPAD_UP(0),
    GAMEPAD_DPAD_RIGHT(0),
    GAMEPAD_DPAD_DOWN(0),
    GAMEPAD_DPAD_LEFT(0),
    SHOW_ANDROID_KEYBOARD(0),
    // Artemis extensions
    GAMEPAD_BUTTON_GUIDE(0),
    MOUSE_X1_BUTTON(0),
    MOUSE_X2_BUTTON(0),
    TOGGLE_DIRECT_TOUCH(0),
    ALT_DIRECT_TOUCH(0),
    TOGGLE_GROUP(0);

    private static final int VK_KEY_PREFIX = 0x80;
    public final int windowsVk;

    BannerBinding(int windowsVk) {
        this.windowsVk = windowsVk;
    }

    public short getArtemisKeyboardCode() {
        if (windowsVk == 0) return 0;
        return (short) ((VK_KEY_PREFIX << 8) | windowsVk);
    }

    public byte getKeyboardModifierMask() {
        switch (this) {
            case KEY_SHIFT_L:
            case KEY_SHIFT_R:
                return KeyboardPacket.MODIFIER_SHIFT;
            case KEY_CTRL_L:
            case KEY_CTRL_R:
                return KeyboardPacket.MODIFIER_CTRL;
            case KEY_ALT_L:
            case KEY_ALT_R:
                return KeyboardPacket.MODIFIER_ALT;
            default:
                return 0;
        }
    }

    public byte getMouseButtonPacketId() {
        switch (this) {
            case MOUSE_LEFT_BUTTON:
                return MouseButtonPacket.BUTTON_LEFT;
            case MOUSE_MIDDLE_BUTTON:
                return MouseButtonPacket.BUTTON_MIDDLE;
            case MOUSE_RIGHT_BUTTON:
                return MouseButtonPacket.BUTTON_RIGHT;
            case MOUSE_X1_BUTTON:
                return MouseButtonPacket.BUTTON_X1;
            case MOUSE_X2_BUTTON:
                return MouseButtonPacket.BUTTON_X2;
            default:
                return 0;
        }
    }

    public boolean isMouse() {
        return name().startsWith("MOUSE_");
    }

    public boolean isKeyboard() {
        return name().startsWith("KEY_") || this == NONE;
    }

    public boolean isGamepad() {
        return name().startsWith("GAMEPAD_");
    }

    public boolean isMouseMove() {
        return this == MOUSE_MOVE_UP
                || this == MOUSE_MOVE_RIGHT
                || this == MOUSE_MOVE_DOWN
                || this == MOUSE_MOVE_LEFT;
    }

    public boolean isSpecialAction() {
        return this == SHOW_ANDROID_KEYBOARD
                || this == TOGGLE_DIRECT_TOUCH
                || this == ALT_DIRECT_TOUCH
                || this == TOGGLE_GROUP;
    }

    public static BannerBinding fromString(String name) {
        if (name == null) return NONE;
        switch (name) {
            case "KEY_CTRL":
                return KEY_CTRL_L;
            case "KEY_SHIFT":
                return KEY_SHIFT_L;
            case "KEY_ALT":
                return KEY_ALT_L;
            case "KEY_INSERT":
                return KEY_INSERT;
            default:
                try {
                    return valueOf(name);
                } catch (IllegalArgumentException e) {
                    return NONE;
                }
        }
    }

    @NonNull
    @Override
    public String toString() {
        switch (this) {
            case SHOW_ANDROID_KEYBOARD:
                return "ANDROID KEYBOARD";
            case TOGGLE_DIRECT_TOUCH:
                return "DIRECT TAP";
            case ALT_DIRECT_TOUCH:
                return "ALT + TAP";
            case TOGGLE_GROUP:
                return "TOGGLE GROUP";
            case KEY_INSERT:
                return "INSERT";
            case KEY_SHIFT_L:
                return "L SHIFT";
            case KEY_SHIFT_R:
                return "R SHIFT";
            case KEY_CTRL_L:
                return "L CTRL";
            case KEY_CTRL_R:
                return "R CTRL";
            case KEY_ALT_L:
                return "L ALT";
            case KEY_ALT_R:
                return "R ALT";
            case KEY_BRACKET_LEFT:
                return "[";
            case KEY_BRACKET_RIGHT:
                return "]";
            case KEY_BACKSLASH:
                return "\\";
            case KEY_SLASH:
                return "/";
            case KEY_SEMICOLON:
                return ";";
            case KEY_COMMA:
                return ",";
            case KEY_PERIOD:
                return ".";
            case KEY_APOSTROPHE:
                return "'";
            case KEY_MINUS:
                return "-";
            case KEY_KP_ADD:
                return "+";
            case KEY_GRAVE:
                return "`";
            default:
                return super.toString()
                        .replaceAll("^(MOUSE_)|(KEY_)|(GAMEPAD_)", "")
                        .replace("KP_", "NUMPAD_")
                        .replace("_", " ");
        }
    }

    public static BannerBinding[] mouseBindingValues() {
        ArrayList<BannerBinding> list = new ArrayList<>();
        for (BannerBinding b : values()) if (b.isMouse()) list.add(b);
        return list.toArray(new BannerBinding[0]);
    }

    public static BannerBinding[] keyboardBindingValues() {
        ArrayList<BannerBinding> list = new ArrayList<>();
        for (BannerBinding b : values()) {
            if (b.isKeyboard() || b.isSpecialAction()) list.add(b);
        }
        return list.toArray(new BannerBinding[0]);
    }

    public static BannerBinding[] gamepadBindingValues() {
        ArrayList<BannerBinding> list = new ArrayList<>();
        for (BannerBinding b : values()) if (b.isGamepad()) list.add(b);
        return list.toArray(new BannerBinding[0]);
    }
}
