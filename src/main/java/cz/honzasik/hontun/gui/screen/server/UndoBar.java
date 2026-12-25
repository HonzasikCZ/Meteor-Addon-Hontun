package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import cz.honzasik.hontun.gui.hud.HudSkin;
import cz.honzasik.hontun.gui.widget.HontunRound;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.function.Supplier;

public final class UndoBar extends FloatingWidget {
    public static final int H = 24;

    private final DeletedUndo.Kind kind;
    private final Supplier<int[]> area;
    private final Runnable undo;
    private boolean shown;
    private int linkX, linkW;

    public UndoBar(DeletedUndo.Kind kind, Supplier<int[]> area, Runnable undo) {
        super("Undo");
        this.kind = kind;
        this.area = area;
        this.undo = undo;
    }

    @Override
    protected boolean covers(double mx, double my) {
        return shown && DeletedUndo.of(kind) != null && mx >= getX() && mx < getRight() && my >= getY() && my < getBottom();
    }

    @Override
    protected void press(double mx, double my) {
        if (!onLink(mx, my)) return;
        click();
        undo.run();
    }

    private boolean onLink(double mx, double my) {
        return mx >= linkX - 4 && mx < linkX + linkW + 4 && my >= getY() + 2 && my < getBottom() - 2;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        DeletedUndo.Entry e = DeletedUndo.of(kind);
        int[] at = e == null ? null : area.get();
        shown = at != null && at[2] >= 120;
        if (!shown) return;
        int x = at[0], w = at[2], y = at[1] - H;
        setX(x);
        setY(y);
        setWidth(w);
        setHeight(H);

        g.nextStratum();
        back(g, x, y, w, H);
        PanelPaint.row(g, x, y, w, H, false, true);
        e.icon().draw(g, x + 7, y + 3, 18);

        Component keys = Paint.c("Ctrl+Z"), link = Paint.c("Undo"), tail = Paint.c(" removed");
        int kx = x + w - 12 - Paint.w(keys);
        linkW = Paint.w(link);
        linkX = kx - 8 - linkW;
        Paint.text(g, keys, kx, y + 7, Paint.dim());
        Paint.text(g, link, linkX, y + 7, Paint.acc());
        g.fill(linkX, y + 16, linkX + linkW, y + 17, Paint.acc());

        int tx = x + 32;
        Component name = Paint.clip(Paint.c(e.name()), Math.max(20, linkX - 10 - tx - Paint.w(tail)));
        Paint.text(g, name, tx, y + 7, Paint.text());
        Paint.text(g, tail, tx + Paint.w(name), y + 7, Paint.sub());
        HudSkin.countdown(g, x + 2, y + H - 2, w - 4, e.left());
        if (covers(mx, my) && onLink(mx, my)) g.requestCursor(CursorTypes.POINTING_HAND);
    }

    static void back(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (Paint.term()) g.fill(x, y, x + w, y + h, TerminalWidgets.bg() | 0xFF000000);
        else if (HontunTheme.smog()) HontunRound.fill(g, x, y, w, h, 4, HontunTheme.argb(0xFF, HontunTheme.crust()));
        else if (HontunTheme.modern2()) HontunShapes.fillClipped(g, x, y, w, h, 6, 6, HontunTheme.argb(0xFF, HontunTheme.crust()));
        else if (!HontunTheme.modern1()) g.fill(x, y, x + w, y + h, Paint.vanilla() ? 0xFF101010 : HontunTheme.argb(0xFF, HontunTheme.crust()));
    }
}
