package com.limelight.binding.input.banner_controls;

import com.limelight.nvstream.input.ControllerPacket;

import java.util.Arrays;

public class BannerGamepadState {
    public static final int IDX_BUTTON_A = 0;
    public static final int IDX_BUTTON_B = 1;
    public static final int IDX_BUTTON_X = 2;
    public static final int IDX_BUTTON_Y = 3;
    public static final int IDX_BUTTON_L1 = 4;
    public static final int IDX_BUTTON_R1 = 5;
    public static final int IDX_BUTTON_SELECT = 6;
    public static final int IDX_BUTTON_START = 7;
    public static final int IDX_BUTTON_L3 = 8;
    public static final int IDX_BUTTON_R3 = 9;
    public static final int IDX_BUTTON_L2 = 10;
    public static final int IDX_BUTTON_R2 = 11;

    public float thumbLX = 0;
    public float thumbLY = 0;
    public float thumbRX = 0;
    public float thumbRY = 0;
    public float triggerL = 0;
    public float triggerR = 0;
    public final boolean[] dpad = new boolean[4]; // up, right, down, left
    public int buttonFlags = 0;

    public void setPressed(int buttonIdx, boolean pressed) {
        int flag = controllerFlagForButtonIdx(buttonIdx);
        if (flag == 0) return;
        if (pressed) {
            buttonFlags |= flag;
        } else {
            buttonFlags &= ~flag;
        }
    }

    public void setGuidePressed(boolean pressed) {
        if (pressed) {
            buttonFlags |= ControllerPacket.SPECIAL_BUTTON_FLAG;
        } else {
            buttonFlags &= ~ControllerPacket.SPECIAL_BUTTON_FLAG;
        }
    }

    public int buildControllerPacketFlags() {
        int flags = buttonFlags;
        if (dpad[0]) flags |= ControllerPacket.UP_FLAG;
        if (dpad[1]) flags |= ControllerPacket.RIGHT_FLAG;
        if (dpad[2]) flags |= ControllerPacket.DOWN_FLAG;
        if (dpad[3]) flags |= ControllerPacket.LEFT_FLAG;
        return flags;
    }

    public void copy(BannerGamepadState other) {
        thumbLX = other.thumbLX;
        thumbLY = other.thumbLY;
        thumbRX = other.thumbRX;
        thumbRY = other.thumbRY;
        triggerL = other.triggerL;
        triggerR = other.triggerR;
        buttonFlags = other.buttonFlags;
        System.arraycopy(other.dpad, 0, dpad, 0, dpad.length);
    }

    public void reset() {
        thumbLX = 0;
        thumbLY = 0;
        thumbRX = 0;
        thumbRY = 0;
        triggerL = 0;
        triggerR = 0;
        buttonFlags = 0;
        Arrays.fill(dpad, false);
    }

    private static int controllerFlagForButtonIdx(int buttonIdx) {
        switch (buttonIdx) {
            case IDX_BUTTON_A: return ControllerPacket.A_FLAG;
            case IDX_BUTTON_B: return ControllerPacket.B_FLAG;
            case IDX_BUTTON_X: return ControllerPacket.X_FLAG;
            case IDX_BUTTON_Y: return ControllerPacket.Y_FLAG;
            case IDX_BUTTON_L1: return ControllerPacket.LB_FLAG;
            case IDX_BUTTON_R1: return ControllerPacket.RB_FLAG;
            case IDX_BUTTON_SELECT: return ControllerPacket.BACK_FLAG;
            case IDX_BUTTON_START: return ControllerPacket.PLAY_FLAG;
            case IDX_BUTTON_L3: return ControllerPacket.LS_CLK_FLAG;
            case IDX_BUTTON_R3: return ControllerPacket.RS_CLK_FLAG;
            default: return 0;
        }
    }
}
