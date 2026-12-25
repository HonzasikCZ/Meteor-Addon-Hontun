package cz.honzasik.hontun.gui.disconnect;

import cz.honzasik.hontun.gui.hud.HudSkin;
import cz.honzasik.hontun.gui.screen.server.Paint;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

final class RowPlate extends AbstractWidget {
    static final int FIX_H = 34;
    static final int WAIT_H = 46;

    private int icon;
    private String title = "";
    private String detail = "";
    private int right;
    private boolean waiting;

    RowPlate() {
        super(0, 0, 0, 0, Component.empty());
        active = false;
    }

    void fix(int icon, String title, String detail, int right) {
        this.icon = icon;
        this.title = title;
        this.detail = detail;
        this.right = right;
        waiting = false;
    }

    void waiting() {
        waiting = true;
        icon = Paint.REFRESH;
        title = "Waiting for the server";
        detail = "";
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        int x = getX(), y = getY();
        Paint.plate(g, x, y, width, height, true);
        if (waiting) {
            drawWaiting(g, x, y);
            return;
        }
        Paint.icon(g, icon, x + 11, y + 13, Paint.acc());
        int max = width - 26 - 6 - right;
        Paint.text(g, Paint.clip(Paint.c(title), max), x + 26, y + 7, Paint.text());
        Paint.text(g, Paint.clip(Paint.c(detail), max), x + 26, y + 19, Paint.dim());
    }

    private void drawWaiting(GuiGraphicsExtractor g, int x, int y) {
        long now = System.currentTimeMillis();
        Paint.icon(g, icon, x + 11, y + 9, Paint.acc());
        Paint.text(g, Paint.c(title), x + 26, y + 9, Paint.text());
        long gone = Math.max(0L, now - ComeBack.downAt());
        Component off = Paint.c("offline " + clock(gone / 1000L));
        Paint.text(g, off, x + width - 12 - Paint.w(off), y + 9, Paint.yellow());

        long last = ComeBack.lastPing();
        Component head = Paint.c(last == 0L ? "Asking the server now. " : "Last ping " + Math.max(0L, (now - last) / 1000L) + " s ago. ");
        Paint.text(g, head, x + 26, y + 22, Paint.dim());
        int[] usual = ComeBack.usual();
        String back = usual(usual);
        if (!back.isEmpty()) {
            int hx = x + 26 + Paint.w(head);
            Paint.text(g, Paint.clip(Paint.c(back), x + width - 12 - hx), hx, y + 22, Paint.sub());
        }
        float value = usual.length == 2 ? gone / 1000f / usual[1] : last == 0L ? 1f : (now - last) / (float) ComeBack.every();
        HudSkin.progress(g, x + 11, y + 36, width - 22, 3, value, Paint.accent());
    }

    static String clock(long seconds) {
        if (seconds >= 3600L) return seconds / 3600L + " h " + seconds % 3600L / 60L + " min";
        long s = seconds % 60L;
        return seconds / 60L + ":" + (s < 10L ? "0" : "") + s;
    }

    private static String usual(int[] range) {
        if (range.length != 2) return "";
        int lo = Math.max(1, Math.round(range[0] / 60f)), hi = Math.max(lo, (int) Math.ceil(range[1] / 60d));
        return lo == hi ? "Usually back in about " + hi + " min." : "Usually back in " + lo + " to " + hi + " min.";
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
}
