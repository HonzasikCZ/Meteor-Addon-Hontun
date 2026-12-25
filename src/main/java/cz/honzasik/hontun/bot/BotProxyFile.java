package cz.honzasik.hontun.bot;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;

public final class BotProxyFile {
    public static final int MAX = 5000;
    private static final long MAX_FILE = 4L << 20;

    private static final long RECHECK_NS = 500_000_000L;

    private static volatile Loaded cache;
    private static volatile long checkedAt;

    private BotProxyFile() {
    }

    public record Loaded(String path, BotProxy.Type type, List<BotProxy> proxies, int bad, long mtime, long size, String error) {
        public boolean ok() {
            return error == null;
        }
    }

    public static Loaded of(String rawPath, BotProxy.Type defType) {
        BotProxy.Type type = defType == null ? BotProxy.Type.SOCKS5 : defType;
        String path = rawPath == null ? "" : rawPath.strip();
        if (path.isEmpty()) return new Loaded("", type, List.of(), 0, 0L, 0L, "no file set");
        Loaded hit = cache;
        if (hit != null && (!hit.path.equals(path) || hit.type != type)) hit = null;
        long now = System.nanoTime();
        if (hit != null && now - checkedAt < RECHECK_NS) return hit;
        Loaded made = load(path, type, hit);
        cache = made;
        checkedAt = now;
        return made;
    }

    private static Loaded load(String path, BotProxy.Type type, Loaded hit) {
        Path p;
        try {
            p = Path.of(path);
        } catch (RuntimeException e) {
            return new Loaded(path, type, List.of(), 0, 0L, 0L, "bad path");
        }
        long mtime = 0L, size = 0L;
        try {
            BasicFileAttributes a = Files.readAttributes(p, BasicFileAttributes.class);
            if (!a.isRegularFile()) return new Loaded(path, type, List.of(), 0, 0L, 0L, "not a file");
            mtime = a.lastModifiedTime().toMillis();
            size = a.size();
        } catch (IOException e) {
            return new Loaded(path, type, List.of(), 0, 0L, 0L, "file not found");
        }
        if (size > MAX_FILE) return new Loaded(path, type, List.of(), 0, mtime, size, "file too large");
        if (hit != null && hit.error == null && hit.mtime == mtime && hit.size == size) return hit;
        return read(p, path, type, mtime, size);
    }

    private static Loaded read(Path p, String path, BotProxy.Type type, long mtime, long size) {
        List<String> lines;
        try {
            String text = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
            lines = (text.startsWith("\uFEFF") ? text.substring(1) : text).lines().toList();
        } catch (IOException e) {
            return new Loaded(path, type, List.of(), 0, mtime, size, "cannot read file");
        }
        LinkedHashSet<BotProxy> out = new LinkedHashSet<>();
        int bad = 0;
        for (String line : lines) {
            String s = line == null ? "" : line.strip();
            if (s.isEmpty() || s.startsWith("#") || s.startsWith("//") || s.startsWith(";")) continue;
            BotProxy proxy = parse(s, type);
            if (proxy == null) {
                bad++;
                continue;
            }
            out.add(proxy);
            if (out.size() >= MAX) break;
        }
        return new Loaded(path, type, List.copyOf(out), bad, mtime, size, null);
    }

    public static BotProxy parse(String raw, BotProxy.Type defType) {
        String s = raw == null ? "" : raw.strip();
        if (s.isEmpty()) return null;
        BotProxy.Type type = defType == null ? BotProxy.Type.SOCKS5 : defType;
        int scheme = s.indexOf("://");
        if (scheme >= 0) {
            String tag = s.substring(0, scheme).toLowerCase(Locale.ROOT);
            type = tag.startsWith("socks4") ? BotProxy.Type.SOCKS4 : BotProxy.Type.SOCKS5;
            s = s.substring(scheme + 3);
        }
        String user = null, pass = null;
        int at = s.lastIndexOf('@');
        if (at >= 0) {
            String creds = s.substring(0, at);
            s = s.substring(at + 1);
            int colon = creds.indexOf(':');
            if (colon >= 0) {
                user = creds.substring(0, colon);
                pass = creds.substring(colon + 1);
            } else {
                user = creds;
            }
        }
        String host;
        int port;
        if (s.startsWith("[")) {
            int close = s.indexOf(']');
            if (close < 0 || close + 2 > s.length() || s.charAt(close + 1) != ':') return null;
            host = s.substring(1, close);
            port = port(s.substring(close + 2));
        } else {
            String[] parts = s.split(":");
            if (parts.length < 2) return null;
            host = parts[0];
            port = port(parts[1]);
            if (user == null && parts.length >= 4) {
                user = parts[2];
                pass = parts[3];
            }
        }
        host = host.strip();
        if (host.isEmpty() || port <= 0 || port > 65535) return null;
        if (type == BotProxy.Type.SOCKS4) pass = null;
        BotProxy proxy = new BotProxy(type, host, port, blank(user) ? null : user, blank(pass) ? null : pass, null);
        return proxy.valid() ? proxy : null;
    }

    public static List<BotProxy> all(String path, BotProxy.Type defType) {
        return of(path, defType).proxies();
    }

    public static String status(Loaded l) {
        if (l == null) return "";
        if (!l.ok()) return l.error();
        int n = l.proxies().size();
        String base = n + (n == 1 ? " proxy loaded" : " proxies loaded");
        return l.bad() > 0 ? base + ", " + l.bad() + " skipped" : base;
    }

    private static int port(String s) {
        try {
            return Integer.parseInt(s.strip());
        } catch (RuntimeException e) {
            return -1;
        }
    }

    private static boolean blank(String s) {
        return s == null || s.isBlank();
    }
}
