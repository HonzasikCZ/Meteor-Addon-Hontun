package cz.honzasik.hontun.utils;

import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

public final class Coordspoof {

    public static final String NEMESIS = "Nemesis";
    public static final String GUARD = "guard";

    public static volatile boolean minimapGuard = false;

    private Coordspoof() {}

    public static void onPayload(String channel, byte[] data) {
        if (minimapGuard || channel == null || data == null || data.length == 0 || data.length > 8192) return;
        if (!channel.toLowerCase(Locale.ROOT).contains("xaero")) return;
        String s = new String(data, StandardCharsets.ISO_8859_1).toLowerCase(Locale.ROOT);
        if (s.contains("fairxaero") || s.contains("nominimap") || s.contains("netherisfair") || s.contains("resetxaero")) {
            minimapGuard = true;
        }
    }

    public static void clear() {
        minimapGuard = false;
    }

    public static String live(List<String> plugins) {
        if (hasNemesis(plugins)) return NEMESIS;
        if (minimapGuard) return GUARD;
        return null;
    }

    public static String fromSnapshot(List<String> plugins, Collection<String> channels) {
        if (hasNemesis(plugins)) return NEMESIS;
        if (hasXaero(channels)) return GUARD;
        return null;
    }

    private static boolean hasNemesis(List<String> plugins) {
        if (plugins == null) return false;
        for (String p : plugins) {
            if (p != null && p.equalsIgnoreCase(NEMESIS)) return true;
        }
        return false;
    }

    private static boolean hasXaero(Collection<String> channels) {
        if (channels == null) return false;
        for (String c : channels) {
            if (c != null && c.toLowerCase(Locale.ROOT).contains("xaero")) return true;
        }
        return false;
    }
}
