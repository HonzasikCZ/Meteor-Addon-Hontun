package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

public final class MatchLine {
    private record Part(int icon, Component value, Component origin, int valueW, int width) {
    }

    private static final int TEXT_X = 12, NEXT = 10, MIN = 40;

    private final List<SavedServers.Hit> hits;
    private List<Part> parts = List.of();
    private Object theme;
    private int version = -1, room = -1;
    private long minute;

    MatchLine(List<SavedServers.Hit> hits) {
        this.hits = hits;
    }

    public void draw(GuiGraphicsExtractor g, int x, int y, int right) {
        build(right - x);
        for (Part p : parts) {
            Paint.icon(g, p.icon(), x, y + 1, Paint.acc());
            Paint.text(g, p.value(), x + TEXT_X, y, Paint.acc());
            Paint.text(g, p.origin(), x + TEXT_X + p.valueW(), y, Paint.dim());
            x += p.width() + NEXT;
        }
    }

    private void build(int w) {
        long now = System.currentTimeMillis() / 60_000L;
        if (minute == now && room == w && version == HontunTheme.version() && theme == HontunTheme.mode()) return;
        minute = now;
        room = w;
        version = HontunTheme.version();
        theme = HontunTheme.mode();
        List<Part> out = new ArrayList<>();
        int left = w;
        for (SavedServers.Hit h : hits) {
            Component value = Paint.c(h.value()), origin = Paint.c("  " + h.origin());
            int vw = Paint.w(value), ow = Paint.w(origin), full = TEXT_X + vw + ow;
            if (full > left) {
                if (!out.isEmpty()) break;
                value = Paint.clip(value, Math.max(MIN, left - TEXT_X - ow));
                vw = Paint.w(value);
                origin = Paint.clip(origin, Math.max(0, left - TEXT_X - vw));
                full = left;
            }
            out.add(new Part(h.icon(), value, origin, vw, full));
            left -= full + NEXT;
            if (left < MIN) break;
        }
        parts = out;
    }
}
