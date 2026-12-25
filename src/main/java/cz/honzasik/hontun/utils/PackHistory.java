package cz.honzasik.hontun.utils;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cz.honzasik.hontun.Hontun;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

public final class PackHistory {
    public record File(String path, long size, int crc) {}

    public enum Kind { ADDED, CHANGED, REMOVED }

    public enum State { FIRST, SAME, CHANGED, RENAMED, OTHER, MISSING }

    public record Group(Kind kind, String place, List<File> files, String summary) {}

    public record View(State state, long seenBefore, long from, long since, boolean fresh, List<Group> groups, int added, int changed, int removed) {
        public boolean compared() {
            return state == State.CHANGED;
        }
    }

    private static final class Seen {
        String sha1 = "", id = "", url = "", prev = "";
        long first, last, before, prevAt, since;
    }

    public static final int MAX_FILES = 100_000;
    private static final int MAX_PATH = 1024;
    private static final int MAX_BYTES = 4 << 20;
    private static final int MAX_LISTS = 96;
    private static final long MAX_TOTAL = 48L << 20;
    private static final int MAX_SERVERS = 300;
    private static final int MAX_VERSIONS = 16;
    private static final int MAGIC = 0x48504B31;
    private static final int SMALL = 20;
    private static final String OTHER = "other files";

    private static final Map<String, List<Seen>> SERVERS = new LinkedHashMap<>();
    private static final Map<String, View> VIEWS = new ConcurrentHashMap<>();
    private static volatile long visitAt = System.currentTimeMillis();
    private static boolean loaded;

    private PackHistory() {}

    public static void visit() {
        visitAt = System.currentTimeMillis();
        VIEWS.clear();
    }

    public static View view(String server, String sha1) {
        return server == null || sha1 == null || sha1.isEmpty() ? null : VIEWS.get(key(server, sha1));
    }

    public static boolean has(String sha1) {
        return valid(sha1) && Files.isRegularFile(file(sha1));
    }

    static synchronized void record(String server, UUID id, String url, String sha1, List<File> files) {
        if (!valid(sha1)) return;
        try {
            if (files != null) write(sha1, files);
            else if (has(sha1)) Files.setLastModifiedTime(file(sha1), FileTime.fromMillis(System.currentTimeMillis()));
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not save the file list of a pack: {}", t.toString());
        }
        if (server == null || server.isBlank()) return;
        load();
        long now = System.currentTimeMillis();
        List<Seen> list = SERVERS.remove(server);
        if (list == null) list = new ArrayList<>();
        SERVERS.put(server, list);
        Seen e = null;
        for (Seen s : list) if (s.sha1.equals(sha1)) e = s;
        String uid = id == null ? "" : id.toString(), at = base(url);
        if (e == null) {
            Seen prev = previous(list, uid, at, sha1);
            e = new Seen();
            e.sha1 = sha1;
            e.first = now;
            e.since = now;
            if (prev != null) {
                e.prev = prev.sha1;
                e.prevAt = prev.last;
            }
            list.add(e);
        } else if (e.last < visitAt) {
            e.before = e.last;
        }
        e.id = uid;
        e.url = at;
        e.last = now;
        list.sort(Comparator.comparingLong((Seen s) -> -s.last));
        while (list.size() > MAX_VERSIONS) list.removeLast();
        while (SERVERS.size() > MAX_SERVERS) SERVERS.remove(SERVERS.keySet().iterator().next());
        VIEWS.put(key(server, sha1), compute(e));
        save();
    }

    private static Seen previous(List<Seen> list, String id, String url, String sha1) {
        Map<String, File> now = map(read(sha1));
        Seen byUrl = null, byId = null, close = null;
        double best = 0.3;
        boolean sibling = false;
        int tried = 0;
        for (Seen s : list) {
            boolean here = s.last >= visitAt;
            sibling |= here;
            double share = -1.0;
            if (here || tried < 4) {
                tried++;
                share = share(map(read(s.sha1)), now);
            }
            if (!here || share >= 0.3) {
                if (byUrl == null && !url.isEmpty() && url.equals(s.url)) byUrl = s;
                if (byId == null && !id.isEmpty() && id.equals(s.id)) byId = s;
            }
            if (share >= best) {
                best = share + 1.0E-9;
                close = s;
            }
        }
        if (byUrl != null) return byUrl;
        if (byId != null) return byId;
        if (close != null) return close;
        return list.size() == 1 && !sibling ? list.getFirst() : null;
    }

    private static double share(Map<String, File> a, Map<String, File> b) {
        if (a == null || b == null || a.isEmpty() || b.isEmpty()) return -1.0;
        Map<String, File> small = a.size() <= b.size() ? a : b, big = small == a ? b : a;
        int both = 0;
        for (String p : small.keySet()) if (big.containsKey(p)) both++;
        return both / (double) small.size();
    }

    private static View compute(Seen e) {
        boolean fresh = e.since >= visitAt;
        if (e.prev.isEmpty()) return plain(e.before > 0L ? State.SAME : State.FIRST, e, fresh);
        Map<String, File> old = map(read(e.prev)), now = map(read(e.sha1));
        if (old == null || now == null) return plain(State.MISSING, e, fresh);
        if (Math.min(old.size(), now.size()) >= SMALL && share(old, now) < 0.15) {
            Map<Long, Integer> left = new HashMap<>();
            for (File f : old.values()) if (f.size() > 0L) left.merge(content(f), 1, Integer::sum);
            int same = 0;
            for (File f : now.values()) {
                Integer n = left.get(content(f));
                if (n == null || n <= 0) continue;
                left.put(content(f), n - 1);
                same++;
            }
            return plain(same * 2 >= Math.min(old.size(), now.size()) ? State.RENAMED : State.OTHER, e, fresh);
        }
        Map<Kind, Map<String, List<File>>> by = new EnumMap<>(Kind.class);
        int added = 0, changed = 0, removed = 0;
        for (File f : now.values()) {
            File was = old.get(f.path());
            if (was != null && was.size() == f.size() && was.crc() == f.crc()) continue;
            Kind k = was == null ? Kind.ADDED : Kind.CHANGED;
            if (was == null) added++;
            else changed++;
            by.computeIfAbsent(k, x -> new TreeMap<>()).computeIfAbsent(place(f.path()), x -> new ArrayList<>()).add(f);
        }
        for (File f : old.values()) {
            if (now.containsKey(f.path())) continue;
            removed++;
            by.computeIfAbsent(Kind.REMOVED, x -> new TreeMap<>()).computeIfAbsent(place(f.path()), x -> new ArrayList<>()).add(f);
        }
        Set<String> oldPlaces = places(old), newPlaces = places(now);
        List<Group> groups = new ArrayList<>();
        for (Map.Entry<Kind, Map<String, List<File>>> k : by.entrySet()) {
            List<Group> part = new ArrayList<>();
            for (Map.Entry<String, List<File>> g : k.getValue().entrySet()) {
                boolean whole = k.getKey() == Kind.ADDED && !oldPlaces.contains(g.getKey()) || k.getKey() == Kind.REMOVED && !newPlaces.contains(g.getKey());
                part.add(new Group(k.getKey(), g.getKey(), List.copyOf(g.getValue()), whole ? types(g.getValue()) : names(g.getValue())));
            }
            part.sort(Comparator.comparingInt((Group g) -> -g.files().size()));
            groups.addAll(part);
        }
        return new View(State.CHANGED, e.before, e.prevAt, e.since, fresh, List.copyOf(groups), added, changed, removed);
    }

    private static View plain(State state, Seen e, boolean fresh) {
        return new View(state, e.before, e.prevAt, e.since, fresh, List.of(), 0, 0, 0);
    }

    private static long content(File f) {
        return (long) f.crc() << 32 ^ f.size();
    }

    private static Set<String> places(Map<String, File> files) {
        Set<String> out = new LinkedHashSet<>();
        for (String p : files.keySet()) out.add(place(p));
        return out;
    }

    static int assets(String path) {
        if (path.startsWith("assets/")) return 7;
        int slash = path.indexOf('/');
        return slash > 0 && path.startsWith("assets/", slash + 1) ? slash + 8 : -1;
    }

    private static String place(String path) {
        int a = assets(path), b = a < 0 ? -1 : path.indexOf('/', a);
        return b <= a ? OTHER : "assets/" + path.substring(a, b);
    }

    public static String inside(String path) {
        int a = assets(path), b = a < 0 ? -1 : path.indexOf('/', a);
        return b <= a ? path : path.substring(b + 1);
    }

    private static String types(List<File> files) {
        int[] n = new int[6];
        for (File f : files) {
            String in = inside(f.path());
            if (in.endsWith(".mcmeta") && in.startsWith("textures/")) continue;
            if (in.startsWith("items/")) n[0]++;
            else if (in.startsWith("models/")) n[1]++;
            else if (in.startsWith("textures/")) n[2]++;
            else if (in.startsWith("sounds/")) n[3]++;
            else if (in.startsWith("font/")) n[4]++;
            else n[5]++;
        }
        String[] one = {"item", "model", "texture", "sound", "font file", "other file"};
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n.length; i++) {
            if (n[i] == 0) continue;
            if (!sb.isEmpty()) sb.append(", ");
            sb.append(PackWords.count(n[i])).append(' ').append(one[i]).append(n[i] == 1 ? "" : "s");
        }
        return sb.toString();
    }

    private static String names(List<File> files) {
        String[] order = {"items/", "models/", "textures/", ""};
        Set<String> out = new LinkedHashSet<>();
        for (String start : order) {
            for (File f : files) {
                String in = inside(f.path());
                if (!in.startsWith(start) || in.endsWith(".mcmeta") && !in.equals("pack.mcmeta")) continue;
                String name = in.substring(in.lastIndexOf('/') + 1);
                int dot = name.indexOf('.');
                if (dot > 0) name = name.substring(0, dot);
                if (!name.isBlank()) out.add(name.length() > 40 ? name.substring(0, 40) : name);
            }
        }
        StringBuilder sb = new StringBuilder();
        int n = 0;
        for (String s : out) {
            if (n == 4) break;
            sb.append(n++ == 0 ? "" : ", ").append(s);
        }
        if (out.size() > n) sb.append(" and ").append(PackWords.count(out.size() - n)).append(" more");
        return sb.toString();
    }

    private static String key(String server, String sha1) {
        return server + "|" + sha1.toLowerCase(Locale.ROOT);
    }

    private static String base(String url) {
        if (url == null) return "";
        int end = url.length();
        for (int i = 0; i < url.length(); i++) {
            char c = url.charAt(i);
            if (c != '?' && c != '#') continue;
            end = i;
            break;
        }
        return url.substring(0, Math.min(end, 512));
    }

    private static boolean valid(String sha1) {
        return sha1 != null && sha1.matches("[0-9a-f]{40}");
    }

    private static Path dir() {
        return PackScan.folder().resolve("files");
    }

    private static Path file(String sha1) {
        return dir().resolve(sha1 + ".lst");
    }

    private static Map<String, File> map(List<File> files) {
        if (files == null) return null;
        Map<String, File> out = new LinkedHashMap<>(files.size() * 2);
        for (File f : files) out.put(f.path(), f);
        return out;
    }

    private static void write(String sha1, List<File> files) throws IOException {
        if (files.isEmpty() || files.size() > MAX_FILES) return;
        List<File> sorted = new ArrayList<>(files);
        sorted.sort(Comparator.comparing(File::path));
        ByteArrayOutputStream bytes = new ByteArrayOutputStream(1 << 16);
        Deflater deflater = new Deflater(Deflater.BEST_COMPRESSION);
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new DeflaterOutputStream(bytes, deflater), 1 << 14))) {
            out.writeInt(MAGIC);
            out.writeInt(sorted.size());
            byte[] last = new byte[0];
            for (File f : sorted) {
                byte[] path = f.path().getBytes(StandardCharsets.UTF_8);
                int same = 0, max = Math.min(path.length, last.length);
                while (same < max && path[same] == last[same]) same++;
                varint(out, same);
                varint(out, path.length - same);
                out.write(path, same, path.length - same);
                varint(out, f.size());
                out.writeInt(f.crc());
                last = path;
            }
        } finally {
            deflater.end();
        }
        if (bytes.size() > MAX_BYTES) return;
        Files.createDirectories(dir());
        Path tmp = dir().resolve(sha1 + ".tmp");
        Files.write(tmp, bytes.toByteArray());
        Files.move(tmp, file(sha1), StandardCopyOption.REPLACE_EXISTING);
        prune();
    }

    public static List<File> read(String sha1) {
        if (!has(sha1)) return null;
        try (DataInputStream in = new DataInputStream(new BufferedInputStream(new InflaterInputStream(Files.newInputStream(file(sha1))), 1 << 14))) {
            if (in.readInt() != MAGIC) return null;
            int n = in.readInt();
            if (n < 0 || n > MAX_FILES) return null;
            List<File> out = new ArrayList<>(n);
            byte[] last = new byte[0];
            for (int i = 0; i < n; i++) {
                int same = (int) varint(in), more = (int) varint(in);
                if (same < 0 || same > last.length || more < 0 || more > MAX_PATH * 4) return null;
                byte[] path = new byte[same + more];
                System.arraycopy(last, 0, path, 0, same);
                in.readFully(path, same, more);
                long size = varint(in);
                out.add(new File(new String(path, StandardCharsets.UTF_8), size, in.readInt()));
                last = path;
            }
            return out;
        } catch (Throwable t) {
            return null;
        }
    }

    static boolean keeps(String path) {
        return !path.isEmpty() && path.length() <= MAX_PATH;
    }

    private static void varint(DataOutputStream out, long v) throws IOException {
        while ((v & ~0x7FL) != 0L) {
            out.write((int) (v & 0x7F) | 0x80);
            v >>>= 7;
        }
        out.write((int) v);
    }

    private static long varint(DataInputStream in) throws IOException {
        long v = 0L;
        for (int shift = 0; shift < 64; shift += 7) {
            int b = in.readUnsignedByte();
            v |= (long) (b & 0x7F) << shift;
            if ((b & 0x80) == 0) return v;
        }
        throw new IOException("bad number");
    }

    private static void prune() throws IOException {
        List<Path> all;
        try (var s = Files.list(dir())) {
            all = new ArrayList<>(s.filter(p -> p.getFileName().toString().endsWith(".lst")).toList());
        }
        long total = 0L;
        Map<Path, Long> age = new HashMap<>(), size = new HashMap<>();
        for (Path p : all) {
            age.put(p, Files.getLastModifiedTime(p).toMillis());
            size.put(p, Files.size(p));
            total += size.get(p);
        }
        all.sort(Comparator.comparingLong(age::get));
        int left = all.size();
        for (Path p : all) {
            if (left <= MAX_LISTS && total <= MAX_TOTAL) break;
            Files.deleteIfExists(p);
            total -= size.get(p);
            left--;
        }
    }

    private static void load() {
        if (loaded) return;
        loaded = true;
        Path file = dir().resolve("seen.json");
        if (!Files.isRegularFile(file)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                List<Seen> list = new ArrayList<>();
                for (JsonElement x : e.getValue().getAsJsonArray()) {
                    JsonObject o = x.getAsJsonObject();
                    Seen s = new Seen();
                    s.sha1 = text(o, "sha1");
                    s.id = text(o, "id");
                    s.url = text(o, "url");
                    s.prev = text(o, "prev");
                    s.first = number(o, "first");
                    s.last = number(o, "last");
                    s.before = number(o, "before");
                    s.prevAt = number(o, "prevAt");
                    s.since = number(o, "since");
                    if (valid(s.sha1)) list.add(s);
                }
                if (!list.isEmpty()) SERVERS.put(e.getKey(), list);
            }
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not read the pack history: {}", t.toString());
        }
    }

    private static String text(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : "";
    }

    private static long number(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsLong() : 0L;
    }

    private static void save() {
        JsonObject root = new JsonObject();
        for (Map.Entry<String, List<Seen>> e : SERVERS.entrySet()) {
            JsonArray a = new JsonArray();
            for (Seen s : e.getValue()) {
                JsonObject o = new JsonObject();
                o.addProperty("sha1", s.sha1);
                o.addProperty("id", s.id);
                o.addProperty("url", s.url);
                if (!s.prev.isEmpty()) o.addProperty("prev", s.prev);
                o.addProperty("first", s.first);
                o.addProperty("last", s.last);
                o.addProperty("before", s.before);
                o.addProperty("prevAt", s.prevAt);
                o.addProperty("since", s.since);
                a.add(o);
            }
            root.add(e.getKey(), a);
        }
        try {
            Files.createDirectories(dir());
            Path tmp = dir().resolve("seen.tmp");
            Files.writeString(tmp, new Gson().toJson(root), StandardCharsets.UTF_8);
            Files.move(tmp, dir().resolve("seen.json"), StandardCopyOption.REPLACE_EXISTING);
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not save the pack history: {}", t.toString());
        }
    }
}
