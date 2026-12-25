package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.utils.ServerFacts;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Locale;

public final class HudText {
    public record Part(Component text, int color) {
        public static Part of(String s, int color) {
            return new Part(Paint.c(s), color);
        }
    }

    private HudText() {}

    public static int width(List<Part> parts) {
        int w = 0;
        for (Part p : parts) w += Paint.w(p.text());
        return w;
    }

    public static void draw(GuiGraphicsExtractor g, List<Part> parts, int x, int y, int max) {
        int cx = x, end = x + max;
        for (Part p : parts) {
            if (cx >= end) return;
            Component c = Paint.clip(p.text(), end - cx);
            Paint.text(g, c, cx, y, p.color());
            cx += Paint.w(c);
        }
    }

    public static float ease(float t) {
        float u = 1f - Math.max(0f, Math.min(1f, t));
        return 1f - u * u * u;
    }

    public static String serverName(ServerFacts.Facts f) {
        String s = ChatFormatting.stripFormatting(f.name());
        s = s == null ? "" : s.strip();
        return s.isEmpty() || s.equals(I18n.get("selectServer.defaultName")) ? f.address() : s;
    }

    public static String software(ServerFacts.Facts f) {
        if (f.software().isEmpty()) return "";
        return f.version().isEmpty() ? f.software() : f.software() + " " + f.version();
    }

    public static String likelySoftware(ServerFacts.Facts f) {
        String s = software(f);
        return s.isEmpty() || f.softwareConfidence().isBlank() || level(f.softwareConfidence()) >= 2 ? s : "probably " + s;
    }

    public static boolean sureAnticheat(ServerFacts.Facts f) {
        return level(f.confidence()) >= 2;
    }

    public static String likelyAnticheat(ServerFacts.Facts f) {
        return !f.named() || sureAnticheat(f) ? f.anticheat() : "probably " + f.anticheat();
    }

    public static String[] proxies(ServerFacts.Facts f) {
        if (f.proxy().isEmpty()) return new String[0];
        return f.proxy().split(" \\+ ");
    }

    public static int level(String confidence) {
        String l = confidence == null ? "" : confidence.toLowerCase(Locale.ROOT);
        return l.contains("high") ? 3 : l.contains("medium") ? 2 : l.contains("low") ? 1 : 0;
    }

    public static String cap(String s) {
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static String span(long ms) {
        long s = Math.max(0L, ms / 1000L);
        if (s < 60) return s + " s";
        if (s < 3600) return s / 60 + " min";
        long m = s % 3600 / 60;
        return s / 3600 + " h" + (m > 0 ? " " + m + " min" : "");
    }

    public static String ago(long at) {
        long min = Math.max(0L, System.currentTimeMillis() - at) / 60_000L;
        if (min < 1) return "a moment ago";
        if (min < 60) return min + " min ago";
        long h = min / 60;
        if (h < 24) return h == 1 ? "1 hour ago" : h + " hours ago";
        long d = h / 24;
        if (d < 60) return d == 1 ? "1 day ago" : d + " days ago";
        return d / 30 + " months ago";
    }
}
