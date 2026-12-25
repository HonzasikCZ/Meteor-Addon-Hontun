package cz.honzasik.hontun.utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.serverlog.LogModel;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class PackScan {
    public enum State { QUEUED, DOWNLOADING, DONE, FAILED }

    public record Part(String namespace, int files, long bytes) {}

    public record Info(String sha1, String asked, String description, int formatMin, int formatMax, List<Part> parts,
                       long textures, int large, long downloadMs) {
        static final Info NONE = new Info("", "", "", 0, 0, List.of(), 0L, 0, 0L);

        Info asked(String hash) {
            return new Info(sha1, hash, description, formatMin, formatMax, parts, textures, large, downloadMs);
        }

        Info took(long ms) {
            return ms <= 0L ? this : new Info(sha1, asked, description, formatMin, formatMax, parts, textures, large, ms);
        }
    }

    public record Result(State state, String plugin, List<String> namespaces, long size, long entries,
                         boolean warning, List<String> warnings, String localPath, String error, Info info) {
        public Result {
            namespaces = namespaces == null ? List.of() : List.copyOf(namespaces);
            warnings = warnings == null ? List.of() : List.copyOf(warnings);
            info = info == null ? Info.NONE : info;
        }

        public boolean wrongHash() {
            return state == State.DONE && !info.sha1().isEmpty() && sha1(info.asked()) && !info.asked().equalsIgnoreCase(info.sha1());
        }

        private Result asked(String hash) {
            return new Result(state, plugin, namespaces, size, entries, warning, warnings, localPath, error, info.asked(hash));
        }

        private static Result of(State state, String path, String error, Info info) {
            return new Result(state, "", List.of(), 0L, 0L, false, List.of(), path, error, info);
        }
    }

    private static final long MAX_BYTES = 256L * 1024L * 1024L;
    private static final long BOMB_ABS = 1024L * 1024L * 1024L;
    private static final long BOMB_FLOOR = 200L * 1024L * 1024L;
    private static final long BOMB_RATIO = 100L;
    private static final long ENTRY_LIMIT = 200_000L;
    private static final int KEEP_FILES = 24;
    private static final int MAX_QUEUED = 32;
    private static final long MAX_MINUTES = 10L;
    private static final int FONT_SCAN = 24;
    private static final int FONT_READ = 8 * 1024 * 1024;
    private static final int MAX_STACK = 4096;
    private static final int HINT_TABLE = 50_000;
    private static final int MAX_NAMESPACES = 256;
    private static final int MAX_PARTS = 64;
    private static final int MAX_SAVED = 512;
    private static final int META_READ = 1 << 20;
    private static final int MAX_DESCRIPTION = 256;
    private static final int MAX_SIDE = 16_384;
    private static final int LARGE_SIDE = 2048;
    private static final String QUIET = "q:";

    private static final Set<String> BAD_EXT = Set.of(
        "exe", "dll", "so", "dylib", "bat", "cmd", "sh", "jar", "class", "lnk",
        "scr", "com", "ps1", "vbs", "msi", "app", "deb", "rpm", "apk", "jnilib", "bin", "run");

    private static final Set<String> KNOWN_BAD = Set.of("f2e2859318152e32fc331d2291c2ec40ffb3c372");

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Map<String, Result> RESULTS = Collections.synchronizedMap(new LinkedHashMap<>());
    private static final Set<String> QUEUED = Collections.synchronizedSet(new LinkedHashSet<>());
    private static volatile boolean loaded;
    private static volatile long got;
    private static volatile long expected;
    private static volatile Result latest;
    private static volatile int version;
    private static final Set<String> CHECKED = ConcurrentHashMap.newKeySet();
    private static final Set<String> READ = ConcurrentHashMap.newKeySet();
    private static final Set<String> STOPPED = ConcurrentHashMap.newKeySet();
    private static volatile String checking;
    private static volatile InputStream checkBody;
    private static ExecutorService pool;

    private PackScan() {}

    public static void request(UUID id, String url, String hash) {
        queue(id, url, hash, null, PackFetch.Rules.BOT);
    }

    public static void check(UUID id, String url, String hash) {
        if (known(url, hash) != null) return;
        PackLoads.Source source = PackLoads.source(id);
        String key = key(url, hash);
        STOPPED.remove(key);
        if (!httpUrl(url)) {
            store(url, hash, Result.of(State.FAILED, null, "the address is not valid", Info.NONE.asked(hash)));
            return;
        }
        try {
            PackFetch.Rules rules = new PackFetch.Rules(PackFetch.via(), true, source != null && source.local());
            queue(id, url, hash, source == null ? "" : source.server(), rules);
        } catch (Throwable t) {
            store(url, hash, Result.of(State.FAILED, null, brief(t), Info.NONE.asked(hash)));
        }
        CHECKED.add(key);
    }

    public static void stopCheck(String url, String hash) {
        stop(key(url, hash));
    }

    private static void stop(String key) {
        Result cur = RESULTS.get(key);
        if (!CHECKED.contains(key) || cur == null || cur.state() != State.QUEUED && cur.state() != State.DOWNLOADING) return;
        STOPPED.add(key);
        InputStream body = checkBody;
        if (key.equals(checking) && body != null) CompletableFuture.runAsync(() -> close(body));
    }

    public static void visit() {
        for (String key : CHECKED) stop(key);
        CHECKED.clear();
        READ.clear();
    }

    private static void queue(UUID id, String url, String hash, String server, PackFetch.Rules rules) {
        if (url == null || url.isBlank() || !httpUrl(url)) return;
        String key = key(url, hash);
        load();
        synchronized (RESULTS) {
            Result cur = RESULTS.get(key);
            if (cur != null && (cur.state() == State.DONE && server == null || cur.state() == State.DOWNLOADING || cur.state() == State.QUEUED)) return;
            if (QUEUED.size() >= MAX_QUEUED || !QUEUED.add(key)) return;
            store(url, hash, Result.of(State.QUEUED, null, null, Info.NONE.asked(hash)));
        }
        pool().execute(() -> run(key, id, url, hash, server, rules));
    }

    public static void loaded(UUID id, PackLoads.Source source, Path path, long downloadMs) {
        if (source == null || path == null || source.url().isBlank() || !READ.add(source.server() + "|" + id + "|" + path)) return;
        load();
        String key = (known(source.url(), source.hash()) != null ? QUIET : "f:") + path;
        if (QUEUED.size() >= MAX_QUEUED || !QUEUED.add(key)) return;
        synchronized (RESULTS) {
            Result cur = get(source.url(), source.hash());
            if (cur == null || cur.state() != State.DONE) store(source.url(), source.hash(), Result.of(State.QUEUED, null, null, Info.NONE.asked(source.hash())));
        }
        pool().execute(() -> read(key, id, source, path, downloadMs));
    }

    public static Result get(String url, String hash) {
        load();
        if (sha1(hash)) {
            Result r = RESULTS.get("h:" + hash.toLowerCase(Locale.ROOT));
            if (r != null) return r;
        }
        if (url == null || url.isBlank()) return null;
        Result r = RESULTS.get("u:" + url);
        if (r == null || !sha1(hash)) return r;
        return hash.equalsIgnoreCase(r.info().sha1()) || hash.equalsIgnoreCase(r.info().asked()) ? r : null;
    }

    public static Result known(String url, String hash) {
        Result r = get(url, hash);
        if (r == null || r.state() != State.DONE) return null;
        if (CHECKED.contains(key(url, hash))) return r;
        if (!sha1(hash)) return null;
        if (r.info().sha1().isEmpty()) return r.equals(RESULTS.get("u:" + url)) ? r : null;
        return hash.equalsIgnoreCase(r.info().sha1()) ? r : null;
    }

    public static void offered(UUID id, String url, String hash) {
        PackLoads.Source source = PackLoads.source(id);
        Result r = known(url, hash);
        if (source == null || source.server().isEmpty() || r == null || r.wrongHash() || r.info().sha1().isEmpty()) return;
        pool().execute(() -> PackHistory.record(source.server(), id, url, r.info().sha1(), null));
    }

    public static boolean busy() {
        synchronized (QUEUED) {
            for (String key : QUEUED) if (!key.startsWith(QUIET)) return true;
        }
        return false;
    }

    public static float progress() {
        long all = expected;
        return all <= 0L ? -1f : Math.min(1f, got / (float) all);
    }

    public static Result latest() {
        return latest;
    }

    static int version() {
        return version;
    }

    public static Path folder() {
        return FabricLoader.getInstance().getGameDir().resolve("hontun").resolve("packs");
    }

    public static void openFolder(Path target) {
        try {
            Path dir = folder();
            Files.createDirectories(dir);
            Path at = target != null && Files.exists(target) ? target : dir;
            if (Files.isRegularFile(at) && !at.getFileName().toString().endsWith(".zip")) at = at.getParent();
            PackOpen.open(at);
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not open pack folder: {}", t.toString());
        }
    }

    private static void run(String key, UUID id, String url, String hash, String server, PackFetch.Rules rules) {
        Path target = null;
        boolean check = server != null;
        try {
            if (check && STOPPED.contains(key)) {
                latest = null;
                return;
            }
            got = 0L;
            expected = -1L;
            if (check) checking = key;
            store(url, hash, Result.of(State.DOWNLOADING, null, null, Info.NONE.asked(hash)));
            long started = System.currentTimeMillis();
            Dl dl = download(url, key, rules, check);
            target = dl.path;
            long took = System.currentTimeMillis() - started;
            List<PackHistory.File> files = new ArrayList<>();
            Result r = inspect(dl.path, hash, dl.sha1, took, files);
            store(url, hash, r);
            store(null, dl.sha1, r.asked(dl.sha1));
            latest = r;
            save();
            prune();
            if (!r.wrongHash()) PackHistory.record(server, id, url, dl.sha1, files);
        } catch (Throwable t) {
            if (check && STOPPED.contains(key)) {
                latest = null;
                return;
            }
            Result r = Result.of(State.FAILED, target == null ? null : target.toString(), brief(t), Info.NONE.asked(hash));
            store(url, hash, r);
            latest = r;
        } finally {
            checking = null;
            checkBody = null;
            QUEUED.remove(key);
            if (check && STOPPED.remove(key)) forget(url, hash);
        }
    }

    private static void read(String key, UUID id, PackLoads.Source source, Path path, long downloadMs) {
        String url = source.url(), hash = source.hash();
        try {
            got = 0L;
            expected = Files.size(path);
            String sha1 = digest(path);
            Result old = RESULTS.get("h:" + sha1);
            Result r;
            if (old != null && old.state() == State.DONE && sha1.equals(old.info().sha1())) {
                r = new Result(State.DONE, old.plugin(), old.namespaces(), old.size(), old.entries(), old.warning(), old.warnings(),
                    path.toString(), null, old.info().asked(hash).took(downloadMs));
                List<PackHistory.File> files = PackHistory.has(sha1) ? null : files(path);
                PackHistory.record(source.server(), id, url, sha1, files);
            } else {
                List<PackHistory.File> files = new ArrayList<>();
                r = inspect(path, hash, sha1, downloadMs, files);
                PackHistory.record(source.server(), id, url, sha1, files);
            }
            store(url, hash, r);
            store(null, sha1, r.asked(sha1));
            latest = r;
            save();
        } catch (Throwable t) {
            Result r = Result.of(State.FAILED, path.toString(), brief(t), Info.NONE.asked(hash));
            store(url, hash, r);
            latest = r;
        } finally {
            QUEUED.remove(key);
        }
    }

    private static String digest(Path path) throws Exception {
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        byte[] buf = new byte[1 << 16];
        long total = 0L;
        try (InputStream in = Files.newInputStream(path)) {
            int n;
            while ((n = in.read(buf)) >= 0) {
                sha1.update(buf, 0, n);
                got = total += n;
            }
        }
        return hex(sha1.digest());
    }

    private static List<PackHistory.File> files(Path path) throws IOException {
        List<PackHistory.File> out = new ArrayList<>();
        try (ZipFile zip = new ZipFile(path.toFile())) {
            var it = zip.entries();
            while (it.hasMoreElements() && out.size() <= PackHistory.MAX_FILES) add(out, it.nextElement());
        }
        return out;
    }

    private static void add(List<PackHistory.File> out, ZipEntry e) {
        String name = e.getName().replace('\\', '/');
        if (!e.isDirectory() && out.size() <= PackHistory.MAX_FILES && PackHistory.keeps(name)) {
            out.add(new PackHistory.File(name, Math.max(0L, e.getSize()), (int) e.getCrc()));
        }
    }

    private static Dl download(String url, String key, PackFetch.Rules rules, boolean check) throws Exception {
        Files.createDirectories(folder());
        Path out = folder().resolve(safe(key) + ".zip");
        PackFetch.Body opened = PackFetch.open(url, rules);
        MessageDigest sha1 = MessageDigest.getInstance("SHA-1");
        got = 0L;
        expected = opened.length();
        long total = 0L;
        byte[] buf = new byte[1 << 16];
        boolean complete = false;
        InputStream body = opened.in();
        if (check) {
            checkBody = body;
            if (STOPPED.contains(key)) {
                body.close();
                throw new IOException("stopped");
            }
        }
        CompletableFuture.delayedExecutor(MAX_MINUTES, TimeUnit.MINUTES).execute(() -> close(body));
        try (InputStream in = body; var fos = Files.newOutputStream(out)) {
            int n;
            while ((n = in.read(buf)) >= 0) {
                total += n;
                if (total > MAX_BYTES) throw new IllegalStateException("over " + (MAX_BYTES >> 20) + " MB");
                sha1.update(buf, 0, n);
                fos.write(buf, 0, n);
                got = total;
            }
            complete = true;
        } finally {
            if (!complete) Files.deleteIfExists(out);
        }
        return new Dl(out, hex(sha1.digest()));
    }

    private static void close(InputStream body) {
        try {
            body.close();
        } catch (IOException ignored) {
        }
    }

    private static Result inspect(Path file, String hash, String sha1, long downloadMs, List<PackHistory.File> files) throws Exception {
        Map<String, long[]> parts = new LinkedHashMap<>();
        long[] textures = new long[2];
        String meta = "";
        long entries = 0L;
        long uncompressed = 0L;
        long compressed = Files.size(file);
        int fontsRead = 0;
        boolean badFont = false;
        Set<String> namespaces = new LinkedHashSet<>();
        List<String> warnings = new ArrayList<>();
        boolean escape = false;
        List<String> foreign = new ArrayList<>();
        try (ZipFile zip = new ZipFile(file.toFile())) {
            var it = zip.entries();
            while (it.hasMoreElements()) {
                ZipEntry e = it.nextElement();
                entries++;
                if (entries > ENTRY_LIMIT) break;
                String name = e.getName();
                long sz = e.getSize();
                if (sz > 0) uncompressed += sz;
                if (!escape && escapes(name)) escape = true;
                String low = name.toLowerCase(Locale.ROOT);
                add(files, e);
                if (!e.isDirectory()) {
                    if (low.equals("pack.mcmeta")) {
                        byte[] data = readEntry(zip, e, META_READ);
                        if (data != null) meta = new String(data, StandardCharsets.UTF_8);
                    }
                    if (low.endsWith(".png") && low.contains("/textures/")) measure(readEntry(zip, e, 24), textures);
                    int dot = low.lastIndexOf('.');
                    if (dot >= 0 && BAD_EXT.contains(low.substring(dot + 1)) && foreign.size() < 5) foreign.add(name);
                    if (!badFont && fontsRead < FONT_SCAN && (low.endsWith(".ttf") || low.endsWith(".ttc"))) {
                        fontsRead++;
                        byte[] data = readEntry(zip, e, FONT_READ);
                        if (data != null && badHinting(data)) badFont = true;
                    }
                }
                String ns = namespace(name);
                if (ns != null && (namespaces.size() < MAX_NAMESPACES || namespaces.contains(ns))) {
                    namespaces.add(ns);
                    if (!e.isDirectory()) {
                        long[] part = parts.computeIfAbsent(ns, k -> new long[2]);
                        part[0]++;
                        part[1] += Math.max(0L, sz);
                    }
                }
            }
        }
        boolean known = known(sha1) || known(hash);
        if (known) warnings.add("matches a known malicious pack (minecraft2shell remote code execution)");
        if (badFont) warnings.add("holds a font with abnormal hinting that can crash or take over the client (minecraft2shell-style)");
        if (escape) warnings.add("an entry's path points outside the pack folder (path traversal)");
        if (!foreign.isEmpty()) warnings.add("holds a file that does not belong in a resource pack: " + String.join(", ", foreign));
        if (entries > ENTRY_LIMIT) warnings.add("holds an unusually large number of files");
        if (uncompressed > BOMB_ABS || (compressed > 0 && uncompressed > BOMB_FLOOR && uncompressed / compressed > BOMB_RATIO)) {
            warnings.add("expands to a very large size when unpacked (possible zip bomb)");
        }
        String plugin = PackMakers.names(namespaces);
        Result r = new Result(State.DONE, plugin, new ArrayList<>(namespaces), compressed, entries,
            !warnings.isEmpty(), warnings, file.toString(), null, info(meta, parts, textures, sha1, hash, downloadMs));
        return r;
    }

    private static Info info(String meta, Map<String, long[]> parts, long[] textures, String sha1, String asked, long downloadMs) {
        List<Part> list = new ArrayList<>();
        for (Map.Entry<String, long[]> e : parts.entrySet()) list.add(new Part(e.getKey(), (int) e.getValue()[0], e.getValue()[1]));
        list.sort(Comparator.comparingInt((Part p) -> -p.files()));
        if (list.size() > MAX_PARTS) list = list.subList(0, MAX_PARTS);
        String description = "";
        int min = 0, max = 0;
        try {
            JsonObject pack = JsonParser.parseString(meta.startsWith("\uFEFF") ? meta.substring(1) : meta).getAsJsonObject().getAsJsonObject("pack");
            if (pack != null) {
                description = plain(pack.get("description"));
                int[] range = range(pack);
                min = range[0];
                max = range[1];
            }
        } catch (Throwable ignored) {
        }
        return new Info(sha1, asked == null ? "" : asked, description, min, max, List.copyOf(list), textures[0], (int) textures[1], Math.max(0L, downloadMs));
    }

    private static String plain(JsonElement e) {
        if (e == null || e.isJsonNull()) return "";
        String s = e.isJsonPrimitive() ? e.getAsString()
            : ComponentSerialization.CODEC.parse(JsonOps.INSTANCE, e).result().map(Component::getString).orElse("");
        s = LogModel.clip(s.length() > 4096 ? s.substring(0, 4096) : s).replaceAll("\\s+", " ").strip();
        return s.length() <= MAX_DESCRIPTION ? s : s.substring(0, MAX_DESCRIPTION) + "...";
    }

    private static int[] range(JsonObject pack) {
        int only = major(pack.get("pack_format"));
        int min = major(pack.get("min_format")), max = major(pack.get("max_format"));
        if (min > 0 && max > 0) return new int[]{min, max};
        JsonElement s = pack.get("supported_formats");
        if (s != null && s.isJsonArray() && s.getAsJsonArray().size() == 2) {
            min = major(s.getAsJsonArray().get(0));
            max = major(s.getAsJsonArray().get(1));
        } else if (s != null && s.isJsonObject()) {
            min = major(s.getAsJsonObject().get("min_inclusive"));
            max = major(s.getAsJsonObject().get("max_inclusive"));
        } else if (s != null) {
            min = max = major(s);
        }
        return min > 0 && max >= min ? new int[]{min, max} : new int[]{only, only};
    }

    private static int major(JsonElement e) {
        if (e != null && e.isJsonArray() && !e.getAsJsonArray().isEmpty()) e = e.getAsJsonArray().get(0);
        if (e == null || !e.isJsonPrimitive() || !e.getAsJsonPrimitive().isNumber()) return 0;
        return Math.max(0, e.getAsInt());
    }

    private static void measure(byte[] b, long[] out) {
        if (b == null || b.length < 24 || (b[0] & 0xFF) != 0x89 || b[1] != 'P' || b[2] != 'N' || b[3] != 'G') return;
        long w = u32(b, 16), h = u32(b, 20);
        if (w <= 0L || h <= 0L || w > MAX_SIDE || h > MAX_SIDE) return;
        out[0] += w * h * 4L;
        if (Math.max(w, h) >= LARGE_SIDE) out[1]++;
    }

    private static String namespace(String name) {
        String n = name.replace('\\', '/');
        int a = PackHistory.assets(n);
        if (a < 0) return null;
        int b = n.indexOf('/', a);
        if (b <= a) return null;
        String ns = n.substring(a, b);
        return ns.isBlank() ? null : ns.toLowerCase(Locale.ROOT);
    }

    private static boolean escapes(String name) {
        if (name == null || name.isEmpty()) return false;
        String n = name.replace('\\', '/');
        if (n.startsWith("/")) return true;
        if (n.length() >= 2 && n.charAt(1) == ':') return true;
        for (String seg : n.split("/")) if (seg.equals("..")) return true;
        return false;
    }

    private static boolean known(String hash) {
        return hash != null && !hash.isBlank() && KNOWN_BAD.contains(hash.toLowerCase(Locale.ROOT));
    }

    private static byte[] readEntry(ZipFile zip, ZipEntry e, int max) {
        try (InputStream in = zip.getInputStream(e)) {
            return in.readNBytes(max);
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean badHinting(byte[] b) {
        try {
            if (b.length < 12) return false;
            int numTables = u16(b, 4);
            if (numTables <= 0 || numTables > 4096) return false;
            int maxpOff = -1, maxpLen = 0;
            long fpgmLen = 0L, prepLen = 0L;
            for (int i = 0; i < numTables; i++) {
                int rec = 12 + i * 16;
                if (rec + 16 > b.length) break;
                String tag = new String(b, rec, 4, StandardCharsets.US_ASCII);
                long off = u32(b, rec + 8);
                long len = u32(b, rec + 12);
                if (tag.equals("maxp")) {
                    maxpOff = (int) off;
                    maxpLen = (int) len;
                } else if (tag.equals("fpgm")) {
                    fpgmLen = len;
                } else if (tag.equals("prep")) {
                    prepLen = len;
                }
            }
            if (fpgmLen > HINT_TABLE || prepLen > HINT_TABLE) return true;
            if (maxpOff > 0 && maxpLen >= 28 && maxpOff + 26 <= b.length) {
                int maxStack = u16(b, maxpOff + 24);
                return maxStack >= MAX_STACK;
            }
            return false;
        } catch (Throwable t) {
            return false;
        }
    }

    private static int u16(byte[] b, int o) {
        return ((b[o] & 0xFF) << 8) | (b[o + 1] & 0xFF);
    }

    private static long u32(byte[] b, int o) {
        return ((long) (b[o] & 0xFF) << 24) | ((b[o + 1] & 0xFF) << 16) | ((b[o + 2] & 0xFF) << 8) | (b[o + 3] & 0xFF);
    }

    private static String hex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte x : bytes) sb.append(Character.forDigit((x >> 4) & 0xF, 16)).append(Character.forDigit(x & 0xF, 16));
        return sb.toString();
    }

    private record Dl(Path path, String sha1) {}

    private static void prune() {
        try {
            Path dir = folder();
            if (!Files.isDirectory(dir)) return;
            List<Path> zips;
            try (var s = Files.list(dir)) {
                zips = s.filter(p -> p.getFileName().toString().endsWith(".zip")).collect(java.util.stream.Collectors.toCollection(ArrayList::new));
            }
            if (zips.size() <= KEEP_FILES) return;
            zips.sort(Comparator.comparingLong(PackScan::mtime));
            for (int i = 0; i < zips.size() - KEEP_FILES; i++) {
                try {
                    Files.deleteIfExists(zips.get(i));
                } catch (Throwable ignored) {
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static long mtime(Path p) {
        try {
            return Files.getLastModifiedTime(p).toMillis();
        } catch (Throwable t) {
            return 0L;
        }
    }

    private static synchronized void load() {
        if (loaded) return;
        loaded = true;
        Path file = stateFile();
        if (!Files.isRegularFile(file)) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(file, StandardCharsets.UTF_8)).getAsJsonObject();
            for (Map.Entry<String, JsonElement> e : root.entrySet()) {
                JsonObject o = e.getValue().getAsJsonObject();
                List<String> ns = strings(o, "namespaces");
                List<String> warn = strings(o, "warnings");
                RESULTS.put(e.getKey(), new Result(State.DONE, PackMakers.names(ns),
                    ns, o.has("size") ? o.get("size").getAsLong() : 0L,
                    o.has("entries") ? o.get("entries").getAsLong() : 0L,
                    !warn.isEmpty(), warn,
                    o.has("path") ? o.get("path").getAsString() : null, null, readInfo(o)));
            }
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not read pack scan state: {}", t.toString());
        }
    }

    private static void save() {
        Path file = stateFile();
        JsonObject root = new JsonObject();
        synchronized (RESULTS) {
            RESULTS.values().removeIf(r -> r.state() == State.FAILED && RESULTS.size() > MAX_SAVED * 2);
            int skip = -MAX_SAVED;
            for (Map.Entry<String, Result> e : RESULTS.entrySet()) if (kept(e.getKey(), e.getValue())) skip++;
            for (Map.Entry<String, Result> e : RESULTS.entrySet()) {
                Result r = e.getValue();
                if (!kept(e.getKey(), r) || skip-- > 0) continue;
                JsonObject o = new JsonObject();
                o.addProperty("plugin", r.plugin());
                o.addProperty("size", r.size());
                o.addProperty("entries", r.entries());
                if (r.localPath() != null) o.addProperty("path", r.localPath());
                o.add("namespaces", arr(r.namespaces()));
                o.add("warnings", arr(r.warnings()));
                writeInfo(o, r.info());
                root.add(e.getKey(), o);
            }
        }
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(root), StandardCharsets.UTF_8);
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not save pack scan state: {}", t.toString());
        }
    }

    private static boolean kept(String key, Result r) {
        return r.state() == State.DONE && (r.info().sha1().isEmpty() || !key.startsWith("h:") || key.equals("h:" + r.info().sha1()));
    }

    private static void writeInfo(JsonObject o, Info i) {
        if (i.sha1().isEmpty()) return;
        o.addProperty("sha1", i.sha1());
        o.addProperty("description", i.description());
        o.addProperty("formatMin", i.formatMin());
        o.addProperty("formatMax", i.formatMax());
        o.addProperty("textures", i.textures());
        o.addProperty("large", i.large());
        o.addProperty("downloadMs", i.downloadMs());
        JsonArray parts = new JsonArray();
        for (Part p : i.parts()) {
            JsonArray a = new JsonArray();
            a.add(p.namespace());
            a.add(p.files());
            a.add(p.bytes());
            parts.add(a);
        }
        o.add("parts", parts);
    }

    private static Info readInfo(JsonObject o) {
        if (!o.has("sha1")) return Info.NONE;
        List<Part> parts = new ArrayList<>();
        for (JsonElement e : o.getAsJsonArray("parts")) {
            JsonArray a = e.getAsJsonArray();
            parts.add(new Part(a.get(0).getAsString(), a.get(1).getAsInt(), a.get(2).getAsLong()));
        }
        return new Info(o.get("sha1").getAsString(), "", o.get("description").getAsString(), o.get("formatMin").getAsInt(), o.get("formatMax").getAsInt(),
            List.copyOf(parts), o.get("textures").getAsLong(), o.get("large").getAsInt(), o.get("downloadMs").getAsLong());
    }

    private static void store(String url, String hash, Result r) {
        synchronized (RESULTS) {
            if (url != null && !url.isBlank()) put("u:" + url, r);
            if (!sha1(hash)) return;
            String key = "h:" + hash.toLowerCase(Locale.ROOT);
            Result cur = RESULTS.get(key);
            if (r.state() != State.DONE || r.info().sha1().isEmpty() || hash.equalsIgnoreCase(r.info().sha1())) put(key, r);
            else if (cur != null && cur.state() != State.DONE) RESULTS.remove(key);
        }
    }

    private static void put(String key, Result r) {
        RESULTS.remove(key);
        RESULTS.put(key, r);
        version++;
    }

    private static void forget(String url, String hash) {
        synchronized (RESULTS) {
            for (String key : new String[]{"u:" + url, "h:" + (hash == null ? "" : hash.toLowerCase(Locale.ROOT))}) {
                Result r = RESULTS.get(key);
                if (r != null && (r.state() == State.QUEUED || r.state() == State.DOWNLOADING)) RESULTS.remove(key);
            }
        }
    }

    private static boolean sha1(String hash) {
        return hash != null && hash.matches("[0-9a-fA-F]{40}");
    }

    private static JsonArray arr(List<String> list) {
        JsonArray a = new JsonArray();
        for (String s : list) a.add(s);
        return a;
    }

    private static List<String> strings(JsonObject o, String key) {
        List<String> out = new ArrayList<>();
        if (o.has(key) && o.get(key).isJsonArray()) {
            for (JsonElement e : o.getAsJsonArray(key)) out.add(e.getAsString());
        }
        return out;
    }

    private static String key(String url, String hash) {
        return sha1(hash) ? "h:" + hash.toLowerCase(Locale.ROOT) : "u:" + url;
    }

    private static String safe(String key) {
        StringBuilder sb = new StringBuilder(key.length());
        for (int i = 0; i < key.length() && i < 80; i++) {
            char c = key.charAt(i);
            sb.append(Character.isLetterOrDigit(c) ? c : '_');
        }
        if (key.length() > 80) sb.append('-').append(Integer.toHexString(key.hashCode()));
        return sb.toString();
    }

    private static boolean httpUrl(String url) {
        try {
            String s = URI.create(url).getScheme();
            return "http".equalsIgnoreCase(s) || "https".equalsIgnoreCase(s);
        } catch (Throwable t) {
            return false;
        }
    }

    public static String shown(String error) {
        String s = error == null || error.isBlank() ? "no answer" : error.replaceAll("\\s+", " ").strip();
        return s.length() <= 120 ? s : s.substring(0, 120) + "...";
    }

    private static String brief(Throwable t) {
        String m = t.getMessage();
        return m == null || m.isBlank() ? t.getClass().getSimpleName() : m;
    }

    private static Path stateFile() {
        return FabricLoader.getInstance().getGameDir().resolve("hontun").resolve(".state").resolve("packscan.json");
    }

    private static synchronized ExecutorService pool() {
        if (pool == null) {
            pool = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "Hontun-PackScan");
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
        }
        return pool;
    }
}
