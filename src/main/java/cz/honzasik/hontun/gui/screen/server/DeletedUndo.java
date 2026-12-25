package cz.honzasik.hontun.gui.screen.server;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;

public final class DeletedUndo {
    public enum Kind { SERVER, ACCOUNT, PROXY }

    @FunctionalInterface
    public interface Icon {
        void draw(GuiGraphicsExtractor g, int x, int y, int size);
    }

    public record Entry(Kind kind, String name, Object value, int index, boolean active, Icon icon, long at) {
        public float left() {
            return 1f - (Util.getMillis() - at) / (float) SHOW_MS;
        }
    }

    public static final long SHOW_MS = 8_000L;

    private static Entry last;
    private static boolean changed;

    private DeletedUndo() {}

    public static void removed(Kind kind, String name, Object value, int index, boolean active, Icon icon) {
        last = new Entry(kind, name == null ? "" : name, value, Math.max(0, index), active, icon, Util.getMillis());
        changed = false;
    }

    public static Entry of(Kind kind) {
        if (last != null && last.left() <= 0f) last = null;
        return last != null && last.kind() == kind ? last : null;
    }

    public static Entry take(Kind kind) {
        Entry e = of(kind);
        if (e != null) last = null;
        return e;
    }

    public static void activeChanged() {
        changed = true;
    }

    public static boolean untouched() {
        return !changed;
    }
}
