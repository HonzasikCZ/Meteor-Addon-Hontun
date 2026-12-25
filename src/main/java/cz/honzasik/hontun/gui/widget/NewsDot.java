package cz.honzasik.hontun.gui.widget;

import cz.honzasik.hontun.gui.screen.server.Paint;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class NewsDot {
    private NewsDot() {}

    public static void draw(GuiGraphicsExtractor g, int x, int y) {
        int color = Paint.vanilla() ? Paint.yellow() : Paint.accent();
        if (HontunRound.smoothDots()) {
            HontunRound.dot(g, x + 2f, y + 2f, 2f, color);
            return;
        }
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        b.fill(x + 1, y, x + 3, y + 4, color);
        b.fill(x, y + 1, x + 1, y + 3, color);
        b.fill(x + 3, y + 1, x + 4, y + 3, color);
        b.flush();
    }
}
