package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.serverlog.DnsLookup;
import net.minecraft.SharedConstants;
import net.minecraft.server.packs.PackType;

import java.net.IDN;
import java.net.InetAddress;
import java.net.URI;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Set;

public final class PackWords {
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final Set<String> SECOND = Set.of("co", "com", "net", "org", "gov", "edu", "ac", "ne", "or", "go");

    private static final int[] FORMATS = {1, 2, 3, 4, 5, 6, 7, 8, 9, 12, 13, 15, 18, 22, 32, 34, 42, 46, 55, 63, 64, 69, 75, 84, 88, 97};
    private static final String[] FROM = {"1.6.1", "1.9", "1.11", "1.13", "1.15", "1.16.2", "1.17", "1.18", "1.19", "1.19.3", "1.19.4", "1.20",
        "1.20.2", "1.20.3", "1.20.5", "1.21", "1.21.2", "1.21.4", "1.21.5", "1.21.6", "1.21.7", "1.21.9", "1.21.11", "26.1", "26.2", "26.3"};
    private static final String[] TO = {"1.8.9", "1.10.2", "1.12.2", "1.14.4", "1.16.1", "1.16.5", "1.17.1", "1.18.2", "1.19.2", "1.19.3", "1.19.4", "1.20.1",
        "1.20.2", "1.20.4", "1.20.6", "1.21.1", "1.21.3", "1.21.4", "1.21.5", "1.21.6", "1.21.8", "1.21.10", "1.21.11", "26.1", "26.2", "26.3"};

    private PackWords() {}

    public static String size(long n) {
        if (n < 1024L) return n + " B";
        if (n < 1024L * 1024L) return Math.max(1L, Math.round(n / 1024.0)) + " KB";
        double mb = n / (1024.0 * 1024.0);
        if (mb < 10.0) return trim(String.format(Locale.ROOT, "%.1f", mb)) + " MB";
        if (mb < 1024.0) return Math.round(mb) + " MB";
        return trim(String.format(Locale.ROOT, "%.1f", mb / 1024.0)) + " GB";
    }

    private static String trim(String s) {
        return s.endsWith(".0") ? s.substring(0, s.length() - 2) : s;
    }

    public static String count(long n) {
        return String.format(Locale.ROOT, "%,d", n).replace(',', ' ');
    }

    public static String seconds(long ms) {
        if (ms >= 60_000L) return ms / 60_000L + " min " + ms / 1000L % 60L + " s";
        return String.format(Locale.ROOT, "%.1f s", Math.max(0L, ms) / 1000.0);
    }

    public static String about(long ms) {
        long s = Math.max(1L, Math.round(ms / 1000.0));
        return s < 60L ? s + " s" : Math.max(1L, Math.round(s / 60.0)) + " min";
    }

    public static String day(long at) {
        LocalDate d = LocalDate.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()), now = LocalDate.now();
        if (d.equals(now)) return "earlier today";
        return d.format(d.getYear() == now.getYear() ? DAY : DAY_YEAR);
    }

    public static String on(long at) {
        String d = day(at);
        return d.endsWith("today") ? d : "on " + d;
    }

    public static String exploit(PackScan.Result r) {
        if (r == null || !r.warning() || r.warnings().isEmpty()) return "";
        String w = r.warnings().getFirst();
        if (w.startsWith("matches a known")) return "a known exploit pack";
        if (w.startsWith("holds a font")) return "broken font that can crash the game";
        if (w.startsWith("an entry")) return "a file path outside the pack";
        if (w.startsWith("holds a file")) return "a file that does not belong there";
        if (w.startsWith("expands")) return "probably a zip bomb";
        return "far too many files";
    }

    public static String madeFor(int min, int max) {
        if (min <= 0) return "";
        int hi = Math.max(min, max), now = current();
        String from = from(min, now);
        if (from == null) return "a newer version than yours";
        if (min > now) return from + ", newer than yours";
        if (hi >= now) return from.equals(own()) ? from : from + " and newer";
        String to = to(hi);
        return to == null || from.equals(to) ? from : from + " to " + to;
    }

    private static String from(int format, int now) {
        for (int i = 0; i < FORMATS.length; i++) {
            if (FORMATS[i] >= format) return FORMATS[i] > now && format <= now ? own() : FROM[i];
        }
        return format <= now ? own() : null;
    }

    private static String to(int format) {
        String out = null;
        for (int i = 0; i < FORMATS.length && FORMATS[i] <= format; i++) out = TO[i];
        return out;
    }

    private static String own() {
        return SharedConstants.getCurrentVersion().name();
    }

    private static int current() {
        return SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES).major();
    }

    public static String host(String url) {
        try {
            String h = URI.create(url).toURL().getHost();
            return h == null ? "" : h;
        } catch (Throwable t) {
            return "";
        }
    }

    public static String site(String address) {
        String s = address == null ? "" : address.strip().toLowerCase(Locale.ROOT);
        if (s.startsWith("[")) return s.contains("]") ? s.substring(1, s.indexOf(']')) : s;
        int colon = s.lastIndexOf(':');
        if (colon >= 0 && s.indexOf(':') == colon) s = s.substring(0, colon);
        while (s.endsWith(".")) s = s.substring(0, s.length() - 1);
        try {
            return IDN.toASCII(s).toLowerCase(Locale.ROOT);
        } catch (RuntimeException e) {
            return s;
        }
    }

    public static boolean sameSite(String packHost, String server, String remoteIp) {
        String a = site(packHost), b = site(server);
        if (a.isEmpty()) return false;
        if (a.equals(b) || a.equals(remoteIp)) return true;
        if (b.isEmpty() || DnsLookup.literal(a) || DnsLookup.literal(b)) return false;
        return base(a).equals(base(b));
    }

    private static String base(String host) {
        String[] p = host.split("\\.");
        if (p.length <= 2) return host;
        int keep = p[p.length - 1].length() == 2 && SECOND.contains(p[p.length - 2]) ? 3 : 2;
        StringBuilder sb = new StringBuilder(host.length());
        for (int i = p.length - keep; i < p.length; i++) sb.append(sb.isEmpty() ? "" : ".").append(p[i]);
        return sb.toString();
    }

    public static boolean local(InetAddress a) {
        if (a == null) return false;
        if (a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress() || a.isMulticastAddress()) return true;
        byte[] b = a.getAddress();
        if (b.length == 16) return (b[0] & 0xFE) == 0xFC;
        int first = b[0] & 0xFF, second = b[1] & 0xFF;
        return first == 0 || first == 100 && second >= 64 && second < 128 || first == 198 && (second == 18 || second == 19) || first >= 240;
    }

    public static boolean localName(String host) {
        String h = site(host);
        if (h.isEmpty() || h.length() > 253) return true;
        if (h.matches("(0x[0-9a-f]*|[0-9]+)(\\.(0x[0-9a-f]*|[0-9]+))*") && h.matches("(.*\\.)?0[0-9x].*")) return true;
        if (h.indexOf(':') >= 0 || h.matches("[0-9.]+")) {
            try {
                return local(InetAddress.getByName(h));
            } catch (Throwable t) {
                return true;
            }
        }
        return h.indexOf('.') < 0 || h.endsWith(".localhost") || h.endsWith(".local") || h.endsWith(".lan") || h.endsWith(".home")
            || h.endsWith(".internal") || h.endsWith(".home.arpa");
    }
}
