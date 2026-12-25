package cz.honzasik.hontun.compat;

import com.mojang.blaze3d.platform.InputConstants;

public final class AltKey {
    private AltKey() {}

    public static boolean down() {
        return InputConstants.isKeyDown(InputConstants.KEY_LALT) || InputConstants.isKeyDown(InputConstants.KEY_RALT);
    }
}
