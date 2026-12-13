package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;

public final class SearchKeys {
    private SearchKeys() {
    }

    public static boolean find(KeyEvent event) {
        return event.key() == InputConstants.KEY_F && event.hasControlDownWithQuirk();
    }

    public static int typed(KeyEvent event) {
        return -1;
    }
}
