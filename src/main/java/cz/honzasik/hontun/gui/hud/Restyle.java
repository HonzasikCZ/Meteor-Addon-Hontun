package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.utils.HontunTheme;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;

public final class Restyle {
    private static final String[] ROMAN = {"", "", " II", " III", " IV", " V", " VI", " VII", " VIII", " IX", " X"};
    private static final Color COLOR = new Color();

    private Restyle() {}

    public static boolean changed(Setting<SettingColor> s) {
        return s.wasChanged() || s.get().rainbow;
    }

    public static int unit(double scale) {
        return Math.max(1, (int) Math.round(scale));
    }

    public static int up(double size, int unit) {
        return (int) Math.ceil(size / unit) * unit;
    }

    public static int rgba(Color c) {
        return c.a << 24 | c.r << 16 | c.g << 8 | c.b;
    }

    public static int fade(int argb, float alpha) {
        int a = Math.round((argb >>> 24) * Math.max(0f, Math.min(1f, alpha)));
        return Math.max(8, a) << 24 | argb & 0xFFFFFF;
    }

    public static int bright() {
        return Paint.vanilla() || Paint.term() ? Paint.acc() : HontunTheme.argb(0xFF, HontunTheme.accentHi());
    }

    public static void text(HudRenderer r, String s, double x, double y, int argb, boolean shadow, double scale) {
        r.text(s, x, y, HudSkin.argb(COLOR, argb), shadow && !Paint.term(), scale);
    }

    public static void progress(HontunShapes.Fill g, int x, int y, int w, int h, float value, int argb) {
        int on = Math.round(w * Math.max(0f, Math.min(1f, value)));
        g.fill(x + on, y, x + w, y + h, HudSkin.off());
        g.fill(x, y, x + on, y + h, argb);
    }

    public static String level(int amplifier) {
        int n = amplifier + 1;
        return n >= 0 && n < ROMAN.length ? ROMAN[n] : " " + n;
    }
}
