package cz.honzasik.hontun.gui.screen.server;

import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.text.Normalizer;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class AddressPaste {
    public record Found(String address, String line) {
    }

    private static final int MAX_TEXT = 4096;
    private static final int MAX_ADDRESS = 128;
    private static final int MAX_LINE = 200;
    private static final Pattern INVISIBLE = Pattern.compile("[\\p{Cf}]+");
    private static final Pattern LEGACY = Pattern.compile("§[0-9a-fk-orxA-FK-ORX]");
    private static final Pattern HOST = Pattern.compile("(?<![\\p{L}\\p{N}@.-])(?:(?<v6>\\[[0-9a-fA-F:.]{2,45}\\])"
            + "|(?<v4>\\d{1,3}(?:\\.\\d{1,3}){3})"
            + "|(?<name>(?:[\\p{L}\\p{N}](?:[\\p{L}\\p{N}_-]{0,61}[\\p{L}\\p{N}])?\\.){1,8}(?:xn--[\\p{L}\\p{N}-]{2,59}|\\p{L}{2,24}))"
            + "|(?<local>localhost))(?::(?<port>\\d{1,5}))?(?![\\p{L}\\p{N}@-]|\\.[\\p{L}\\p{N}])");
    private static final Pattern SCHEME = Pattern.compile("([a-zA-Z][a-zA-Z0-9+.-]{0,20})://$");
    private static final Pattern PORT = Pattern.compile("^[\\s,;|()*`_-]{0,8}port\\s{0,3}[:=]?\\s{0,3}(\\d{1,5})(?!\\d)", Pattern.CASE_INSENSITIVE);
    private static final Set<String> FILES = Set.of("txt", "yml", "yaml", "json", "jar", "java", "png", "jpg", "jpeg", "gif", "webp",
            "zip", "rar", "log", "dat", "exe", "dll", "bat", "sh", "cfg", "conf", "toml", "properties", "html", "htm", "php", "js",
            "css", "sk", "mca", "nbt", "schem", "litematic", "mp3", "mp4", "ogg", "pdf");
    private static final Set<String> SITES = Set.of("discord.gg", "discord.com", "discordapp.com", "youtube.com", "youtu.be",
            "tiktok.com", "instagram.com", "twitter.com", "x.com", "reddit.com", "github.com", "imgur.com", "google.com");

    private AddressPaste() {}

    public static Found find(String clipboard) {
        if (clipboard == null || clipboard.isBlank()) return null;
        String text = clean(clipboard.length() > MAX_TEXT ? clipboard.substring(0, MAX_TEXT) : clipboard);
        Matcher m = HOST.matcher(text);
        Found link = null;
        int from = 0;
        while (from < text.length() && m.find(from)) {
            int end = m.end();
            from = end;
            String host = host(m);
            if (host == null) continue;
            Matcher scheme = SCHEME.matcher(text.substring(Math.max(0, m.start() - 24), m.start()));
            boolean http = scheme.find() && scheme.group(1).toLowerCase(Locale.ROOT).startsWith("http");
            boolean path = end < text.length() && text.charAt(end) == '/';
            if (http || path) {
                while (from < text.length() && !Character.isWhitespace(text.charAt(from))) from++;
            }
            if (site(host)) continue;
            int port = port(m.group("port"));
            if (port < 0) {
                Matcher after = PORT.matcher(text.substring(end, Math.min(text.length(), end + 40)));
                if (after.find()) port = port(after.group(1));
            }
            String address = port < 0 ? host : host + ":" + port;
            if (address.length() > MAX_ADDRESS || !ServerAddress.isValidAddress(address)) continue;
            Found found = new Found(address, line(text, m.start()));
            if (!http && !path) return found;
            if (link == null) link = found;
        }
        return link;
    }

    private static String clean(String s) {
        String t = Normalizer.normalize(LEGACY.matcher(s).replaceAll(""), Normalizer.Form.NFKC);
        t = INVISIBLE.matcher(t).replaceAll("").replace('。', '.');
        return ServerSearch.plainLetters(t);
    }

    private static String host(Matcher m) {
        if (m.group("v6") != null) return m.group("v6").indexOf(':') < 0 ? null : m.group("v6");
        String v4 = m.group("v4");
        if (v4 != null) {
            for (String part : v4.split("\\.")) if (Integer.parseInt(part) > 255) return null;
            return v4;
        }
        String name = m.group("name");
        if (name == null) return m.group("local");
        String end = name.substring(name.lastIndexOf('.') + 1).toLowerCase(Locale.ROOT);
        return FILES.contains(end) ? null : name;
    }

    private static boolean site(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        for (String s : SITES) if (h.equals(s) || h.endsWith("." + s)) return true;
        return false;
    }

    private static int port(String s) {
        if (s == null) return -1;
        int p = Integer.parseInt(s);
        return p > 0 && p < 65536 ? p : -1;
    }

    private static String line(String text, int at) {
        int a = at, b = at;
        while (a > 0 && at - a <= 40 && !Character.isISOControl(text.charAt(a - 1))) a--;
        while (b < text.length() && b - at < MAX_LINE && !Character.isISOControl(text.charAt(b))) b++;
        String s = text.substring(a, b).strip();
        int skip = at - a;
        return skip > 40 ? "…" + text.substring(at, b).strip() : s;
    }
}
