package cz.honzasik.hontun.compat;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import net.minecraft.client.Minecraft;

public final class AltKey {
    private AltKey() {}

    public static boolean down() {
        Window window = Minecraft.getInstance().getWindow();
        if (window == null) return false;
        return InputConstants.isKeyDown(window, InputConstants.KEY_LALT) || InputConstants.isKeyDown(window, InputConstants.KEY_RALT);
    }
}
