package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.input.KeyEvent;

public final class SearchKeys {
    private SearchKeys() {
    }

    public static boolean find(KeyEvent event) {
        return event.key() == InputConstants.KEY_F && event.hasControlDownWithQuirk();
    }

    public static boolean undo(KeyEvent event) {
        return event.hasControlDownWithQuirk() && !event.hasShiftDown() && !event.hasAltDown() && letterZ(event);
    }

    private static boolean letterZ(KeyEvent event) {
        String name = InputConstants.getKey(event).getDisplayName().getString();
        boolean latin = name.length() == 1 && (name.charAt(0) | 0x20) >= 'a' && (name.charAt(0) | 0x20) <= 'z';
        return latin ? name.equalsIgnoreCase("z") : event.key() == InputConstants.KEY_Z;
    }

    public static int typed(KeyEvent event) {
        return -1;
    }
}
