package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.gui.screen.server.Paint;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class Notices extends OverlayHud {
    public enum Tone { ACCENT, GOOD, WARN, BAD, TEXT, SIDE }

    public record Part(String text, Tone tone) {}

    private static final class Notice {
        final String key;
        final long life;
        int icon;
        Tone tone;
        Component title;
        List<Component> texts;
        List<Tone> tones;
        long shown;
        long leaving;
        float y = -1f;
        float part = 1f;
        float left = 1f;

        Notice(String key, long life) {
            this.key = key;
            this.life = life;
        }

        void fill(int icon, Tone tone, String title, Part... line) {
            List<Component> texts = new ArrayList<>();
            List<Tone> tones = new ArrayList<>();
            for (Part p : line) {
                if (p == null || p.text() == null || p.text().isBlank()) continue;
                texts.add(Paint.c(p.text()));
                tones.add(p.tone());
            }
            this.icon = icon;
            this.tone = tone;
            this.title = Paint.c(title);
            this.texts = texts;
            this.tones = tones;
        }
    }

    public static final HudElementInfo<Notices> INFO = new HudElementInfo<>(InfoBarHud.GROUP, "hontun-notices", "Hontun Notices",
            "Tells you about server switches, new commands, announced restarts and suspicious resource packs.", Notices::new);

    private static final int WIDTH = 236;
    private static final int HEIGHT = 34;
    private static final int STEP = 40;
    private static final int MARGIN = 8;
    private static final int MAX = 4;
    private static final long IN_MS = 220L;
    private static final long OUT_MS = 180L;
    private static final List<Notice> LIST = new ArrayList<>();

    private static long drawnAt;

    private final Glide glide = new Glide(60.0);

    private Notices() {
        super(INFO, XAnchor.Right, YAnchor.Top, MARGIN);
    }

    public static Part text(String s) {
        return new Part(s, Tone.TEXT);
    }

    public static Part side(String s) {
        return new Part(s, Tone.SIDE);
    }

    public static Part part(String s, Tone tone) {
        return new Part(s, tone);
    }

    public static void show(String key, int icon, Tone tone, String title, long life, Part... line) {
        long now = Util.getMillis();
        synchronized (LIST) {
            LIST.removeIf(o -> o.leaving == 0L ? now - o.shown > o.life + OUT_MS : now - o.leaving > OUT_MS);
            Notice n = null;
            for (Notice o : LIST) if (o.key.equals(key) && o.leaving == 0L) n = o;
            if (n == null) {
                n = new Notice(key, Math.max(1_500L, life));
                n.shown = now;
                LIST.add(n);
            } else {
                n.shown = now - IN_MS;
            }
            n.fill(icon, tone, title, line);
            int live = 0;
            for (int i = LIST.size() - 1; i >= 0; i--) {
                Notice o = LIST.get(i);
                if (o.leaving == 0L && ++live > MAX) o.leaving = now;
            }
        }
    }

    public static void drop(String key) {
        synchronized (LIST) {
            for (Notice n : LIST) if (n.key.equals(key) && n.leaving == 0L) n.leaving = Util.getMillis();
        }
    }

    public static void clear() {
        synchronized (LIST) {
            LIST.clear();
        }
    }

    @Override
    protected boolean ready(Minecraft mc) {
        w = Math.min(WIDTH, sw - 2 * MARGIN);
        h = STEP + HEIGHT;
        if (sample) return true;
        synchronized (LIST) {
            return !LIST.isEmpty();
        }
    }

    @Override
    protected int top() {
        return Math.round(glide.to(Overlays.column()));
    }

    @Override
    protected boolean step() {
        if (sample) return true;
        synchronized (LIST) {
            long now = Util.getMillis();
            float pace = 1f - (float) Math.exp(-Math.min(200L, Math.max(1L, now - drawnAt)) / 60.0), at = 0f;
            drawnAt = now;
            for (Iterator<Notice> it = LIST.iterator(); it.hasNext(); ) {
                Notice n = it.next();
                long age = now - n.shown;
                if (n.leaving == 0L && age > n.life) n.leaving = n.shown + n.life;
                float out = n.leaving == 0L ? 0f : (now - n.leaving) / (float) OUT_MS;
                if (out >= 1f) {
                    it.remove();
                    continue;
                }
                n.y = n.y < 0f ? at : n.y + (at - n.y) * pace;
                if (Math.abs(at - n.y) < 0.5f) n.y = at;
                n.part = HudText.ease(age / (float) IN_MS) - out * out;
                n.left = n.leaving == 0L ? 1f - age / (float) n.life : 0f;
                at += STEP * (1f - out);
            }
            return !LIST.isEmpty();
        }
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        if (sample) {
            for (Notice n : examples()) draw(g, n);
            return;
        }
        synchronized (LIST) {
            for (Notice n : LIST) draw(g, n);
        }
    }

    private void draw(GuiGraphicsExtractor g, Notice n) {
        int y = upwards() ? h - HEIGHT - Math.round(n.y) : Math.round(n.y);
        enter(g, y, HEIGHT, n.part, x -> paint(g, n, x, y, w, n.left));
    }

    private static List<Notice> examples() {
        Notice moved = new Notice("", 0L), restart = new Notice("", 0L);
        moved.fill(Paint.SWAP, Tone.ACCENT, "Now on Server 3", text("Paper 26.2, Grim"), side("was Server 1"));
        moved.y = 0f;
        moved.left = 0.8f;
        restart.fill(Paint.CLOCK, Tone.WARN, "Restart in 5 min", side("Read from the chat"));
        restart.y = STEP;
        restart.left = 0.4f;
        return List.of(moved, restart);
    }

    private static void paint(GuiGraphicsExtractor g, Notice n, int x, int y, int w, float left) {
        HudSkin.card(g, x, y, w, HEIGHT);
        Paint.icon(g, n.icon, x + 11, y + 13, color(n.tone));
        int tx = x + 27, end = x + w - 9;
        Paint.text(g, Paint.clip(n.title, end - tx), tx, y + 7, Paint.text());
        int cx = tx;
        for (int i = 0; i < n.texts.size() && cx < end - 8; i++) {
            Component c = Paint.clip(n.texts.get(i), end - cx);
            Paint.text(g, c, cx, y + 19, color(n.tones.get(i)));
            cx += Paint.w(c) + 6;
        }
        HudSkin.countdown(g, x + 6, y + HEIGHT - 3, w - 12, left);
    }

    public static int color(Tone t) {
        return switch (t) {
            case ACCENT -> Paint.acc();
            case GOOD -> Paint.green();
            case WARN -> Paint.yellow();
            case BAD -> Paint.red();
            case TEXT -> Paint.sub();
            case SIDE -> Paint.dim();
        };
    }
}
