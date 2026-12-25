package cz.honzasik.hontun.serverlog;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.utils.ChannelPlugins;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

public final class SeenOn {
    private record Seen(long modified, long size, String address, Set<String> plugins) {}

    private static final int MAX_FILES = 4_000;
    private static final int MAX_PLUGINS = 4_096;
    private static final int MAX_NAME = 128;
    private static final long MAX_SIZE = 16L << 20;
    private static final long FRESH_MS = 30_000L;

    private static final Map<Path, Seen> FILES = new HashMap<>();
    private static final AtomicBoolean RUNNING = new AtomicBoolean();
    private static volatile Map<String, Set<String>> index;
    private static volatile long builtAt;

    private SeenOn() {}

    public static List<String> servers(String plugin, String here) {
        Map<String, Set<String>> now = index;
        if (now == null || System.currentTimeMillis() - builtAt > FRESH_MS) refresh();
        if (now == null) return null;
        Set<String> all = now.get(key(plugin));
        if (all == null) return List.of();
        String skip = here == null || here.isBlank() ? "" : LogModel.normalise(here);
        List<String> out = new ArrayList<>();
        for (String a : all) if (!a.equals(skip)) out.add(a.endsWith(":25565") ? a.substring(0, a.length() - 6) : a);
        return out;
    }

    private static String key(String plugin) {
        String c = ChannelPlugins.canonical(plugin == null ? "" : plugin.strip());
        return c == null ? "" : c.toLowerCase(Locale.ROOT);
    }

    private static void refresh() {
        if (!RUNNING.compareAndSet(false, true)) return;
        Thread t = new Thread(SeenOn::build, "Hontun-seen-on");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    private static void build() {
        Map<String, Set<String>> out = new HashMap<>();
        try {
            Path dir = ServerLog.dir();
            List<Path> files = new ArrayList<>();
            if (dir != null && Files.isDirectory(dir)) {
                try (Stream<Path> list = Files.list(dir)) {
                    list.filter(p -> p.getFileName().toString().endsWith(".json")).limit(MAX_FILES).forEach(files::add);
                }
            }
            FILES.keySet().retainAll(new HashSet<>(files));
            for (Path p : files) {
                Seen s = seen(p);
                if (s == null || s.address().isEmpty()) continue;
                for (String plugin : s.plugins()) out.computeIfAbsent(plugin, k -> new TreeSet<>()).add(s.address());
            }
        } catch (Throwable t) {
            Hontun.LOG.debug("[Hontun] Could not read the saved servers", t);
        } finally {
            index = out;
            builtAt = System.currentTimeMillis();
            RUNNING.set(false);
        }
    }

    private static Seen seen(Path p) {
        try {
            long modified = Files.getLastModifiedTime(p).toMillis(), size = Files.size(p);
            Seen old = FILES.get(p);
            if (old != null && old.modified() == modified && old.size() == size) return old;
            Seen now = size > MAX_SIZE ? new Seen(modified, size, "", Set.of()) : read(p, modified, size);
            FILES.put(p, now);
            return now;
        } catch (Exception e) {
            return null;
        }
    }

    private static Seen read(Path p, long modified, long size) throws IOException {
        String address = "";
        Set<String> plugins = new HashSet<>();
        try (BufferedReader in = Files.newBufferedReader(p, StandardCharsets.UTF_8); JsonReader r = new JsonReader(in)) {
            r.beginObject();
            while (r.hasNext()) {
                String name = r.nextName();
                if (name.equals("address") && r.peek() == JsonToken.STRING) address = r.nextString();
                else if (name.equals("servers") && r.peek() == JsonToken.BEGIN_ARRAY) entries(r, plugins, true);
                else r.skipValue();
            }
        } catch (RuntimeException e) {
            return new Seen(modified, size, "", Set.of());
        }
        return new Seen(modified, size, address.isEmpty() ? "" : LogModel.normalise(address), Set.copyOf(plugins));
    }

    private static void entries(JsonReader r, Set<String> plugins, boolean history) throws IOException {
        r.beginArray();
        while (r.hasNext()) {
            if (r.peek() != JsonToken.BEGIN_OBJECT) {
                r.skipValue();
                continue;
            }
            r.beginObject();
            while (r.hasNext()) {
                String name = r.nextName();
                if (name.equals("plugins") && r.peek() == JsonToken.BEGIN_ARRAY) names(r, plugins);
                else if (history && name.equals("history") && r.peek() == JsonToken.BEGIN_ARRAY) entries(r, plugins, false);
                else r.skipValue();
            }
            r.endObject();
        }
        r.endArray();
    }

    private static void names(JsonReader r, Set<String> plugins) throws IOException {
        r.beginArray();
        while (r.hasNext()) {
            if (r.peek() != JsonToken.STRING) {
                r.skipValue();
                continue;
            }
            String s = r.nextString();
            if (!s.isBlank() && s.length() <= MAX_NAME && plugins.size() < MAX_PLUGINS) plugins.add(key(s));
        }
        r.endArray();
    }
}
