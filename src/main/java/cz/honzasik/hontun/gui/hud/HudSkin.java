package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.gui.theme.style.terminal.TerminalPalette;
import cz.honzasik.hontun.gui.widget.HontunRound;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import cz.honzasik.hontun.utils.HontunTheme;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.gui.GuiGraphicsExtractor;

public final class HudSkin {
    public static final int NONE = 0;

    private static final int CARD_CUT = 8;
    private static final int BAR_CUT = 5;
    private static final int ROUND = 6;

    private HudSkin() {}

    public static void card(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        card(g, x, y, w, h, CARD_CUT);
    }

    public static void card(GuiGraphicsExtractor g, int x, int y, int w, int h, int cut) {
        if (HontunTheme.smog()) {
            HontunRound.card(g, x, y, w, h, ROUND, 0xF20A0A0C, 0x22FFFFFF);
            return;
        }
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        card(b, x, y, w, h, 1, cut);
        b.flush();
    }

    public static void card(HontunShapes.Fill out, int x, int y, int w, int h, int u, int cut) {
        HontunShapes.Fill g = scaled(out, x, y, u);
        w /= Math.max(1, u);
        h /= Math.max(1, u);
        if (HontunTheme.terminal()) {
            terminal(g, w, h, NONE);
        } else if (HontunTheme.modern2()) {
            HontunShapes.glow(g, 0, 0, w, h, cut, HontunTheme.accent(), 3, 0x50);
            HontunShapes.fillClipped(g, 0, 0, w, h, cut, cut, HontunTheme.argb(0xF2, HontunTheme.base()));
            HontunShapes.outlineClipped(g, 0, 0, w, h, cut, cut, HontunTheme.argb(0xC0, HontunTheme.accent()));
            HontunShapes.brackets(g, 0, 0, w, h, 6, HontunTheme.argb(0xFF, HontunTheme.accentHi()));
        } else if (HontunTheme.modern1()) {
            modern1(g, w, h, NONE, 0xF0);
        } else if (HontunTheme.smog()) {
            smog(g, w, h, NONE, 0xF2);
        } else {
            vanilla(g, w, h, NONE, 0xEC);
        }
    }

    public static void bar(GuiGraphicsExtractor g, int x, int y, int w, int h, int state) {
        if (HontunTheme.smog()) {
            HontunRound.card(g, x, y, w, h, 5, 0xE40C0C0E, 0x22FFFFFF);
            if (state != NONE) g.fill(x + 3, y + 5, x + 5, y + h - 5, HontunTheme.argb(0xFF, state));
            return;
        }
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        bar(b, x, y, w, h, 1, state);
        b.flush();
    }

    public static void bar(HontunShapes.Fill out, int x, int y, int w, int h, int u, int state) {
        HontunShapes.Fill g = scaled(out, x, y, u);
        w /= Math.max(1, u);
        h /= Math.max(1, u);
        if (HontunTheme.terminal()) {
            terminal(g, w, h, state);
        } else if (HontunTheme.modern2()) {
            int cut = Math.min(BAR_CUT, Math.min(w, h) / 3);
            HontunShapes.glow(g, 0, 0, w, h, cut, state == NONE ? HontunTheme.accent() : state, 2, 0x55);
            HontunShapes.fillClipped(g, 0, 0, w, h, cut, cut, HontunTheme.argb(0xE4, HontunTheme.surface0()));
            HontunShapes.outlineClipped(g, 0, 0, w, h, cut, cut, HontunTheme.argb(0xC0, HontunTheme.accent()));
            if (state != NONE) HontunShapes.leftBarClipped(g, 0, 0, h, cut, HontunTheme.argb(0xFF, state), HontunTheme.argb(0xB0, state));
            HontunShapes.brackets(g, 0, 0, w, h, 6, HontunTheme.argb(0xFF, HontunTheme.accentHi()));
            g.fill(cut, h - 2, w - cut, h - 1, HontunTheme.argb(0xFF, HontunTheme.accent()));
        } else if (HontunTheme.modern1()) {
            modern1(g, w, h, state, 0xE0);
        } else if (HontunTheme.smog()) {
            smog(g, w, h, state, 0xDC);
        } else {
            vanilla(g, w, h, state, 0xD8);
        }
    }

    public static void progress(GuiGraphicsExtractor g, int x, int y, int w, int h, float value, int argb) {
        float v = Math.max(0f, Math.min(1f, value));
        int track = off();
        int on = v <= 0f ? 0 : Math.max(1, Math.round(w * v));
        if (on < w) g.fill(x + on, y, x + w, y + h, track);
        if (on > 0) g.fill(x, y, x + on, y + h, argb);
    }

    public static void countdown(GuiGraphicsExtractor g, int x, int y, int w, float left) {
        int on = Math.round(w * Math.max(0f, Math.min(1f, left)));
        if (on > 0) g.fill(x, y, x + on, y + 1, Paint.acc());
    }

    public static int off() {
        return HontunTheme.terminal() ? TerminalWidgets.lineF() : Paint.vanilla() ? 0xFF3A3A3A : HontunTheme.argb(0xFF, HontunTheme.overlay0());
    }

    public static int fill() {
        return HontunTheme.terminal() || Paint.vanilla() ? Paint.acc() : HontunTheme.argb(0xFF, HontunTheme.accent());
    }

    public static int state(boolean good, boolean warn, boolean bad) {
        if (HontunTheme.terminal()) {
            TerminalPalette.ensure();
            return bad ? TerminalPalette.red : warn ? TerminalPalette.yellow : good ? TerminalPalette.green : NONE;
        }
        if (Paint.vanilla()) return bad ? 0xFF5555 : warn ? 0xFFFF55 : good ? 0x55FF55 : NONE;
        return bad ? HontunTheme.red() : warn ? HontunTheme.yellow() : good ? HontunTheme.green() : NONE;
    }

    public static HontunShapes.Fill fill(HudRenderer r) {
        Color one = new Color(), top = new Color(), bottom = new Color();
        return new HontunShapes.Fill() {
            @Override
            public void fill(int x1, int y1, int x2, int y2, int argb) {
                if (x2 <= x1 || y2 <= y1) return;
                r.quad(x1, y1, x2 - x1, y2 - y1, argb(one, argb));
            }

            @Override
            public void gradient(int x1, int y1, int x2, int y2, int topArgb, int bottomArgb) {
                if (x2 <= x1 || y2 <= y1) return;
                argb(top, topArgb);
                argb(bottom, bottomArgb);
                r.quad(x1, y1, x2 - x1, y2 - y1, top, top, bottom, bottom);
            }
        };
    }

    public static Color argb(Color c, int argb) {
        return c.set((argb >> 16) & 0xFF, (argb >> 8) & 0xFF, argb & 0xFF, (argb >>> 24) & 0xFF);
    }

    private static void terminal(HontunShapes.Fill g, int w, int h, int state) {
        TerminalPalette.ensure();
        g.fill(0, 0, w, h, TerminalPalette.win());
        frame(g, w, h, TerminalPalette.opaque(TerminalPalette.line));
        if (state != NONE) g.fill(0, 0, 2, h, HontunTheme.argb(0xFF, state));
    }

    private static void modern1(HontunShapes.Fill g, int w, int h, int state, int alpha) {
        g.gradient(0, 0, w, h, HontunTheme.argb(alpha, HontunTheme.lighten(HontunTheme.surface1(), 1.05f)), HontunTheme.argb(alpha, HontunTheme.surface0()));
        g.fill(0, 0, w, 1, HontunTheme.argb(0x30, HontunTheme.overlay2()));
        g.fill(0, 0, 2, h, HontunTheme.argb(0xFF, state == NONE ? HontunTheme.accent() : state));
        g.gradient(2, h - 2, w, h, HontunTheme.argb(0xFF, HontunTheme.accent()), HontunTheme.argb(0xFF, HontunTheme.accentHi()));
    }

    private static void smog(HontunShapes.Fill g, int w, int h, int state, int alpha) {
        g.fill(0, 0, w, h, HontunTheme.argb(alpha, 0x0C0C0E));
        frame(g, w, h, 0x22FFFFFF);
        if (state != NONE) g.fill(0, 0, 2, h, HontunTheme.argb(0xFF, state));
    }

    private static void vanilla(HontunShapes.Fill g, int w, int h, int state, int alpha) {
        if (!HontunTheme.restyleEnabled()) {
            g.fill(0, 0, w, h, HontunTheme.argb(alpha - 0x30, 0x000000));
            frame(g, w, h, 0xFF000000);
        } else {
            g.fill(0, 0, w, h, HontunTheme.argb(alpha, HontunTheme.surface1()));
            frame(g, w, h, HontunTheme.argb(0xC0, HontunTheme.accent()));
            int inner = HontunTheme.argb(0x50, HontunTheme.crust());
            g.fill(1, 1, w - 1, 2, inner);
            g.fill(1, h - 2, w - 1, h - 1, inner);
        }
        if (state != NONE) g.fill(0, 0, 2, h, HontunTheme.argb(0xFF, state));
    }

    private static void frame(HontunShapes.Fill g, int w, int h, int argb) {
        g.fill(0, 0, w, 1, argb);
        g.fill(0, h - 1, w, h, argb);
        g.fill(0, 1, 1, h - 1, argb);
        g.fill(w - 1, 1, w, h - 1, argb);
    }

    private static HontunShapes.Fill scaled(HontunShapes.Fill g, int x, int y, int unit) {
        int u = Math.max(1, unit);
        return new HontunShapes.Fill() {
            @Override
            public void fill(int x1, int y1, int x2, int y2, int argb) {
                g.fill(x + x1 * u, y + y1 * u, x + x2 * u, y + y2 * u, argb);
            }

            @Override
            public void gradient(int x1, int y1, int x2, int y2, int topArgb, int bottomArgb) {
                g.gradient(x + x1 * u, y + y1 * u, x + x2 * u, y + y2 * u, topArgb, bottomArgb);
            }
        };
    }
}
