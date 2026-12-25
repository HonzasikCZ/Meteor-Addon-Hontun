package cz.honzasik.hontun.utils;

import java.io.ByteArrayOutputStream;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadLocalRandom;

public final class ServerQuery {
    public static final String OVERSIZE = "query";

    public record Plugin(String name, String version) {}

    public record Result(boolean open, String error, long at, int latency, String motd, String gameType, String version,
                         String software, List<Plugin> plugins, boolean pluginsHidden, String map, int players, int maxPlayers,
                         String hostIp, int hostPort, List<String> names, int namesCut, int pluginsCut) {
        public boolean listsPlugins() {
            return !plugins.isEmpty();
        }
    }

    public record View(boolean loading, Result result) {}

    private static final int TIMEOUT_MS = 2500;
    private static final long TTL_MS = 60_000L;
    private static final int BUFFER = 65_535;
    private static final int MAX_PAIRS = 64;
    private static final int MAX_VALUE = 512;
    private static final int MAX_PLUGINS_TEXT = 32_768;
    private static final int MAX_PLUGINS = 256;
    private static final int MAX_PLUGIN_PART = 64;
    private static final int MAX_NAMES = 1000;
    private static final int MAX_NAME = 32;
    private static final int CACHE_CAP = 128;

    private static final class Entry {
        volatile Result result;
        volatile CompletableFuture<Result> running;
        volatile long asked;
    }

    private static final Map<String, Entry> CACHE = new ConcurrentHashMap<>();
    private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
        Thread t = new Thread(r, "Hontun-query");
        t.setDaemon(true);
        return t;
    });

    private ServerQuery() {}

    public static View get(String host, int port) {
        Entry e = entry(host, port);
        long now = System.currentTimeMillis();
        if (e.running == null && (e.result == null || now - e.asked >= TTL_MS)) start(e, host, port);
        return new View(e.running != null, e.result);
    }

    public static View peek(String host, int port) {
        Entry e = CACHE.get(key(host, port));
        return e == null ? new View(false, null) : new View(e.running != null, e.result);
    }

    public static CompletableFuture<Result> fetch(String host, int port) {
        Entry e = entry(host, port);
        CompletableFuture<Result> f = e.running;
        return f != null ? f : start(e, host, port);
    }

    public static CompletableFuture<Result> fetch(InetSocketAddress address) {
        if (address == null || address.getAddress() == null) return CompletableFuture.completedFuture(closed("not connected", 0L));
        return fetch(address.getAddress().getHostAddress(), address.getPort());
    }

    public static InetSocketAddress current() {
        return current(ScanTarget.MAIN);
    }

    public static InetSocketAddress current(ScanTarget target) {
        try {
            return target == null ? null : target.remote();
        } catch (Throwable t) {
            return null;
        }
    }

    public static String version() {
        InetSocketAddress at = current();
        if (at == null || at.getAddress() == null) return null;
        Result r = peek(at.getAddress().getHostAddress(), at.getPort()).result();
        return r == null || !r.open() || r.version().isBlank() ? null : r.version();
    }

    private static String key(String host, int port) {
        return host + ":" + port;
    }

    private static Entry entry(String host, int port) {
        String k = key(host, port);
        Entry e = CACHE.get(k);
        if (e != null) return e;
        if (CACHE.size() >= CACHE_CAP) CACHE.entrySet().removeIf(x -> x.getValue().running == null);
        return CACHE.computeIfAbsent(k, x -> new Entry());
    }

    private static synchronized CompletableFuture<Result> start(Entry e, String host, int port) {
        if (e.running != null) return e.running;
        e.asked = System.currentTimeMillis();
        CompletableFuture<Result> f = CompletableFuture.supplyAsync(() -> ask(host, port), POOL);
        e.running = f;
        f.whenComplete((r, t) -> {
            e.result = r != null ? r : closed("failed", 0L);
            e.running = null;
        });
        return f;
    }

    private static Result closed(String why, long started) {
        return new Result(false, why, System.currentTimeMillis(), started == 0L ? 0 : (int) (System.currentTimeMillis() - started),
                "", "", "", "", List.of(), false, "", -1, -1, "", -1, List.of(), 0, 0);
    }

    private static Result ask(String host, int port) {
        long started = System.currentTimeMillis();
        try (DatagramSocket socket = new DatagramSocket()) {
            socket.setSoTimeout(TIMEOUT_MS);
            InetAddress address = InetAddress.getByName(host);
            int session = ThreadLocalRandom.current().nextInt() & 0x0F0F0F0F;
            byte[] hello = {(byte) 0xFE, (byte) 0xFD, 0x09, (byte) (session >>> 24), (byte) (session >>> 16), (byte) (session >>> 8), (byte) session};
            socket.send(new DatagramPacket(hello, hello.length, address, port));
            byte[] buf = new byte[BUFFER];
            DatagramPacket in = new DatagramPacket(buf, buf.length);
            socket.receive(in);
            if (in.getLength() < 6 || buf[0] != 0x09 || readInt(buf, 1) != session) return closed("odd handshake reply", started);
            String tokenText = cString(buf, 5, in.getLength()).trim();
            if (tokenText.isEmpty() || tokenText.length() > 12) return closed("odd handshake reply", started);
            int token = (int) Long.parseLong(tokenText);
            byte[] stat = {(byte) 0xFE, (byte) 0xFD, 0x00, (byte) (session >>> 24), (byte) (session >>> 16), (byte) (session >>> 8), (byte) session,
                    (byte) (token >>> 24), (byte) (token >>> 16), (byte) (token >>> 8), (byte) token, 0, 0, 0, 0};
            socket.send(new DatagramPacket(stat, stat.length, address, port));
            in = new DatagramPacket(buf, buf.length);
            socket.receive(in);
            int latency = (int) (System.currentTimeMillis() - started);
            if (in.getLength() < 16 || buf[0] != 0x00 || readInt(buf, 1) != session) return closed("odd stat reply", started);
            return parse(buf, in.getLength(), latency);
        } catch (SocketTimeoutException e) {
            return closed("no answer", started);
        } catch (NumberFormatException e) {
            return closed("odd handshake reply", started);
        } catch (Throwable t) {
            return closed("no answer", started);
        }
    }

    private static Result parse(byte[] buf, int len, int latency) {
        int[] pos = {16};
        Map<String, String> kv = new LinkedHashMap<>();
        String pluginsRaw = "";
        for (int i = 0; i < MAX_PAIRS && pos[0] < len; i++) {
            String k = next(buf, len, pos);
            if (k.isEmpty()) break;
            String v = next(buf, len, pos);
            if (k.equals("plugins")) pluginsRaw = v;
            else kv.put(clip(k, 32), clipped("query " + clip(k, 32), v));
        }
        List<String> names = new ArrayList<>();
        int namesCut = 0;
        int marker = indexOf(buf, pos[0], len, "player_".getBytes(StandardCharsets.US_ASCII));
        if (marker >= 0) {
            pos[0] = marker + 7;
            while (pos[0] < len && buf[pos[0]] == 0) pos[0]++;
            while (pos[0] < len) {
                String n = next(buf, len, pos);
                if (n.isEmpty()) break;
                if (names.size() < MAX_NAMES && n.length() <= MAX_NAME) names.add(n);
                else {
                    namesCut++;
                    Oversize.item(OVERSIZE, n);
                }
            }
        }
        String software = pluginsRaw;
        List<Plugin> plugins = new ArrayList<>();
        int pluginsCut = 0;
        boolean hidden = false;
        if (pluginsRaw.length() > MAX_PLUGINS_TEXT) {
            Oversize.cut("query plugins", pluginsRaw);
            pluginsRaw = pluginsRaw.substring(0, MAX_PLUGINS_TEXT);
        }
        int colon = pluginsRaw.indexOf(": ");
        if (colon >= 0) {
            software = pluginsRaw.substring(0, colon);
            for (String part : pluginsRaw.substring(colon + 2).split("; ")) {
                String p = part.strip();
                if (p.isEmpty()) continue;
                int sp = p.indexOf(' ');
                String name = sp > 0 ? p.substring(0, sp) : p, ver = sp > 0 ? p.substring(sp + 1).strip() : "";
                if (plugins.size() < MAX_PLUGINS && name.length() <= MAX_PLUGIN_PART) plugins.add(new Plugin(name, clip(ver, MAX_PLUGIN_PART)));
                else {
                    pluginsCut++;
                    Oversize.item(OVERSIZE, p);
                }
            }
        } else if (!pluginsRaw.isBlank()) {
            hidden = pluginsRaw.toLowerCase(Locale.ROOT).contains(" on ");
        }
        for (int i = 0; i < plugins.size(); i++) {
            Plugin p = plugins.get(i);
            if (!p.name().equalsIgnoreCase(software.strip())) continue;
            software = p.version().isEmpty() ? p.name() : p.name() + " " + p.version();
            plugins.remove(i);
            break;
        }
        software = clipped("query software", software.strip());
        return new Result(true, "", System.currentTimeMillis(), latency, kv.getOrDefault("hostname", ""), kv.getOrDefault("gametype", ""),
                kv.getOrDefault("version", ""), software, List.copyOf(plugins), hidden, kv.getOrDefault("map", ""),
                number(kv.get("numplayers")), number(kv.get("maxplayers")), kv.getOrDefault("hostip", ""), number(kv.get("hostport")),
                List.copyOf(names), namesCut, pluginsCut);
    }

    private static String clipped(String what, String v) {
        if (v.length() <= MAX_VALUE) return v;
        return Oversize.cut(what, v) + v.substring(0, MAX_VALUE);
    }

    private static String clip(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max);
    }

    private static int number(String s) {
        if (s == null) return -1;
        try {
            return Integer.parseInt(s.strip());
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private static int readInt(byte[] b, int at) {
        return (b[at] & 0xFF) << 24 | (b[at + 1] & 0xFF) << 16 | (b[at + 2] & 0xFF) << 8 | b[at + 3] & 0xFF;
    }

    private static String cString(byte[] b, int from, int len) {
        int end = from;
        while (end < len && b[end] != 0) end++;
        return new String(b, from, end - from, StandardCharsets.UTF_8);
    }

    private static String next(byte[] b, int len, int[] pos) {
        int from = pos[0], end = from;
        while (end < len && b[end] != 0) end++;
        pos[0] = Math.min(len, end + 1);
        ByteArrayOutputStream out = new ByteArrayOutputStream(Math.min(end - from, MAX_PLUGINS_TEXT + 1));
        out.write(b, from, Math.min(end - from, MAX_PLUGINS_TEXT + 1));
        return out.toString(StandardCharsets.UTF_8);
    }

    private static int indexOf(byte[] b, int from, int len, byte[] needle) {
        outer:
        for (int i = from; i <= len - needle.length; i++) {
            for (int j = 0; j < needle.length; j++) if (b[i + j] != needle[j]) continue outer;
            return i;
        }
        return -1;
    }
}
