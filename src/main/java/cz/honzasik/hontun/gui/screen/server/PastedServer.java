package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.util.function.Consumer;
import java.util.function.Function;

public final class PastedServer extends FloatingWidget {
    public interface Host {
        void hontun$pasted(PastedServer pasted);

        PastedServer hontun$pasted();
    }

    private static final int ROW_H = 24;

    private final String line;
    private final Function<String, ServerData> find;
    private final Consumer<ServerData> show;
    private String address;
    private ServerData listed;
    private boolean room;
    private int rowY, linkX, linkW;

    public PastedServer(String line, Function<String, ServerData> find, Consumer<ServerData> show) {
        super("Pasted address");
        this.line = line;
        this.find = find;
        this.show = show;
    }

    public void address(String now) {
        if (now == null || now.equals(address)) return;
        address = now;
        listed = now.isBlank() ? null : find.apply(now);
        room |= listed != null;
    }

    public int space() {
        return 14 + (room ? 10 + ROW_H : 0);
    }

    public void place(int x, int y, int w) {
        setX(x);
        setY(y);
        setWidth(w);
        setHeight(space());
        rowY = y + 6 + 8 + 10;
    }

    @Override
    protected boolean covers(double mx, double my) {
        return listed != null && mx >= getX() && mx < getRight() && my >= rowY && my < rowY + ROW_H;
    }

    @Override
    protected void press(double mx, double my) {
        if (listed == null || !onLink(mx)) return;
        click();
        show.accept(listed);
    }

    private boolean onLink(double mx) {
        return mx >= linkX - 6 && mx < linkX + linkW + 6;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        int x = getX(), w = getWidth(), y = getY() + 6;
        Component head = Paint.c("Pasted "), close = Paint.c("\"");
        Component text = Paint.clip(Paint.c("\"" + line), w - Paint.w(head) - Paint.w(close));
        int tx = x + Paint.w(head);
        Paint.text(g, head, x, y, Paint.dim());
        Paint.text(g, text, tx, y, Paint.sub());
        Paint.text(g, close, tx + Paint.w(text), y, Paint.sub());
        if (listed == null) return;

        PanelPaint.row(g, x, rowY, w, ROW_H, false, true);
        int ty = rowY + 7;
        Paint.icon(g, Paint.WARN, x + 9, ty, Paint.yellow());
        Component link = Paint.c("Show"), before = Paint.c("Already in your list as ");
        linkW = Paint.w(link);
        linkX = x + w - 9 - linkW;
        Paint.text(g, link, linkX, ty, Paint.acc());
        g.fill(linkX, ty + 9, linkX + linkW, ty + 10, Paint.acc());
        int bx = x + 22, room = linkX - 8 - bx - Paint.w(before);
        String name = listed.name == null || listed.name.isBlank() ? listed.ip : listed.name;
        if (room < 24) before = Paint.c("In your list as ");
        room = linkX - 8 - bx - Paint.w(before);
        Paint.text(g, before, bx, ty, Paint.sub());
        Paint.text(g, Paint.clip(Paint.c(name), Math.max(12, room)), bx + Paint.w(before), ty, Paint.text());
        if (covers(mx, my) && onLink(mx)) g.requestCursor(CursorTypes.POINTING_HAND);
    }
}
