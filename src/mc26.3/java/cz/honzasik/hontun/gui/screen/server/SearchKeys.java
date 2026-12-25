package cz.honzasik.hontun.gui.screen.server;

import net.minecraft.client.input.KeyEvent;

public final class SearchKeys {
    private SearchKeys() {
    }

    public static boolean find(KeyEvent event) {
        return event.shortcutKey() == 'f' && event.hasControlDownWithQuirk();
    }

    public static boolean undo(KeyEvent event) {
        return event.shortcutKey() == 'z' && event.hasControlDownWithQuirk() && !event.hasShiftDown() && !event.hasAltDown();
    }

    public static int typed(KeyEvent event) {
        if (event.hasControlDownWithQuirk() || event.hasAltDown()) return -1;
        int key = event.shortcutKey();
        if (key <= 0 || key >= 0x10000 || !Character.isLetterOrDigit(key)) return -1;
        if (Character.isLetter(key)) return event.hasShiftDown() ? Character.toUpperCase(key) : key;
        return event.hasShiftDown() ? -1 : key;
    }
}
