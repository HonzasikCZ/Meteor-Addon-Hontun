package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import net.minecraft.SharedConstants;
import net.minecraft.server.packs.OverlayMetadataSection;
import net.minecraft.server.packs.PackType;

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class PackFiles implements Closeable {
    static final String BASE = "";
    static final String META = "pack.mcmeta";
    static final String ICON = "pack.png";
    private static final String CONTEXT = "_iainternal:item_context/";
    private static final String FONT = "assets/minecraft/font/default.json", UNIFORM = "assets/minecraft/font/uniform.json";
    private static final String ITEMS = "assets/minecraft/items/", OLD = "assets/minecraft/models/item/";
    private static final int MAX_ENTRIES = 200_000;
    private static final int MAX_FILE = 64 << 20;
    private static final int MAX_TEXT = 8 << 20;
    private static final int MAX_JSON = 64 << 20;
    private static final int MAX_PARTS = 500_000;
    private static final int MAX_ALL = 2_000_000;
    private static final int EMPTY = 2;
    private static final int MAX_NAME = 512;
    private static final long MAX_READ = 6L << 30;
    private static final Pattern SPACE = Pattern.compile("[a-z0-9_.-]+");
    private static final Pattern PATH = Pattern.compile("[a-z0-9/._-]+");
    private static final Pattern TEXT = Pattern.compile("\\.(json|mcmeta)/?$");
    private static final List<String> ATLASES = List.of("assets/minecraft/atlases/blocks.json", "assets/minecraft/atlases/items.json");
    private static final Set<String> KINDS = Set.of("json", "png", "mcmeta", "ogg", "vsh", "fsh", "glsl", "ttf", "otf", "txt", "zip", "hex", "bin",
        "lang", "properties", "jem", "jpm");
    private static final Set<String> JOINED = Set.of("lang", "font", "atlases", "blockstates", "sounds.json");

    private record Part(ZipFile zip, ZipEntry entry, byte[] made) {}

    final JsonObject meta;
    final List<String> overlays = new ArrayList<>();
    final List<String> active = new ArrayList<>();
    final Map<String, String> effective = new TreeMap<>();
    final List<Map.Entry<String, JsonObject>> covered = new ArrayList<>();
    final Set<String> broken = new HashSet<>();
    boolean itemsAdder, uniform;

    private final List<ZipFile> zips = new ArrayList<>();
    private final Vanilla vanilla;
    private final Map<String, Map<String, Part>> layers = new LinkedHashMap<>();
    private final Map<String, String> sprites = new HashMap<>();
    private final Set<String> counted = new HashSet<>();
    private long read, kept, parts;

    static PackFiles open(List<Path> packs, Vanilla vanilla) throws IOException {
        PackFiles out = null;
        try {
            for (Path file : packs.reversed()) {
                PackFiles next = new PackFiles(file, vanilla);
                if (out == null) out = next;
                else out.join(next);
            }
        } catch (IOException | RuntimeException e) {
            if (out != null) out.close();
            throw e;
        }
        return out;
    }

    private PackFiles(Path file, Vanilla vanilla) throws IOException {
        this.vanilla = vanilla;
        ZipFile zip = new ZipFile(file.toFile());
        zips.add(zip);
        try {
            ZipEntry info = zip.getEntry(META);
            JsonObject found = info == null ? null : Json.parse(bytes(new Part(zip, info, null)));
            meta = found == null ? new JsonObject() : found;
            JsonObject declared = Json.child(meta, "overlays");
            Set<String> named = new HashSet<>();
            for (JsonElement e : Json.list(declared, "entries")) if (e instanceof JsonObject o) named.add(Json.text(o, "directory"));
            layers.put(BASE, new TreeMap<>());
            int count = 0;
            for (Enumeration<? extends ZipEntry> all = zip.entries(); all.hasMoreElements(); ) {
                ZipEntry e = all.nextElement();
                if (++count > MAX_ENTRIES) throw new IOException("the pack has too many files");
                add(zip, e, named);
            }
            for (JsonElement e : Json.list(declared, "entries")) {
                String name = e instanceof JsonObject o ? Json.text(o, "directory") : "";
                if (layers.containsKey(name) && !name.isEmpty() && !overlays.contains(name)) overlays.add(name);
            }
            for (String name : declared == null ? List.<String>of() : active(declared)) if (overlays.contains(name)) active.add(name);
            for (String path : layers.get(BASE).keySet()) if (path.startsWith("assets/")) effective.put(path, BASE);
            for (String name : active) for (String path : layers.get(name).keySet()) effective.put(path, name);
            sprites();
            itemsAdder = sprites.keySet().stream().anyMatch(s -> s.startsWith("ia:")) || layers.get(BASE).keySet().stream().anyMatch(p -> p.startsWith("assets/_iainternal/"));
            uniform = itemsAdder && has(UNIFORM) && Objects.equals(json(UNIFORM), json(FONT));
        } catch (IOException | RuntimeException e) {
            zip.close();
            throw e;
        }
    }

    private static List<String> active(JsonObject overlays) {
        return OverlayMetadataSection.codecForPackType(PackType.CLIENT_RESOURCES).parse(JsonOps.INSTANCE, overlays).result()
            .map(s -> s.overlaysForVersion(SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES))).orElse(List.of());
    }

    private void add(ZipFile zip, ZipEntry e, Set<String> named) {
        String name = e.getName();
        boolean hidden = e.isDirectory();
        if (hidden && e.getSize() <= 0 && e.getCompressedSize() <= EMPTY) return;
        if (hidden) name = name.substring(0, name.length() - 1);
        Part part = new Part(zip, e, null);
        int cut = name.indexOf('/');
        if (cut < 0) {
            if (name.equals(META) || name.equals(ICON)) layers.get(BASE).put(name, part);
            return;
        }
        String top = name.substring(0, cut);
        boolean base = top.equals("assets");
        String path = base ? name : name.substring(cut + 1);
        if (!base && !named.contains(top) || !valid(path)) return;
        Map<String, Part> into = layers.computeIfAbsent(base ? BASE : top, k -> new TreeMap<>());
        if (!hidden || !into.containsKey(path)) into.put(path, part);
    }

    private void join(PackFiles low) throws IOException {
        zips.addAll(low.zips);
        broken.addAll(low.broken);
        read += low.read;
        count(low.kept, low.parts);
        Map<String, String> names = new HashMap<>(Map.of(BASE, BASE));
        for (String name : low.overlays) {
            String free = name;
            for (int n = 2; layers.containsKey(free) || names.containsValue(free); n++) free = name + "_" + n;
            names.put(name, free);
        }
        itemsAdder |= low.itemsAdder;
        uniform = (uniform || !has(UNIFORM)) && (low.uniform || !low.has(UNIFORM));
        Set<String> base = new HashSet<>(layers.get(BASE).keySet()), mine = new HashSet<>(effective.keySet());
        cover(low);
        for (var e : low.effective.entrySet()) {
            String path = e.getKey();
            if (!mine.contains(path)) {
                if (!loose(path, mine)) effective.put(path, names.get(e.getValue()));
                continue;
            }
            JsonObject below = path.endsWith(".json") && JOINED.contains(path.split("/")[2]) ? low.json(path) : null;
            if (below == null) continue;
            for (Map<String, Part> layer : layers.values()) {
                if (!layer.containsKey(path)) continue;
                byte[] made = Json.bytes(joined(path, Json.parse(bytes(layer.get(path))), below));
                count(made.length, Json.size(made));
                layer.put(path, new Part(null, null, made));
            }
        }
        for (var layer : low.layers.entrySet()) {
            boolean over = !layer.getKey().equals(BASE);
            Map<String, Part> into = layers.computeIfAbsent(names.get(layer.getKey()), k -> new TreeMap<>());
            for (var f : layer.getValue().entrySet()) {
                if (!base.contains(f.getKey()) && !loose(f.getKey(), mine) && !(over && mine.contains(f.getKey()))) into.put(f.getKey(), f.getValue());
            }
        }
        overlays.addAll(0, low.overlays.stream().map(names::get).toList());
        active.addAll(0, low.active.stream().map(names::get).toList());
        JsonArray entries = new JsonArray();
        for (JsonElement e : Json.list(Json.child(low.meta, "overlays"), "entries")) {
            if (e instanceof JsonObject o && names.containsKey(Json.text(o, "directory"))) entries.add(Json.with(o, "directory", new JsonPrimitive(names.get(Json.text(o, "directory")))));
        }
        entries.addAll(Json.list(Json.child(meta, "overlays"), "entries"));
        JsonObject all = new JsonObject();
        all.add("entries", entries);
        meta.add("overlays", all);
        low.sprites.forEach(sprites::putIfAbsent);
    }

    private void cover(PackFiles low) throws IOException {
        Set<String> names = new TreeSet<>();
        for (String path : low.effective.keySet()) {
            for (String dir : List.of(ITEMS, OLD)) if (path.startsWith(dir) && path.indexOf('/', dir.length()) < 0) names.add(path.substring(dir.length()));
        }
        for (String name : names) {
            String a = source(name), b = low.source(name);
            if (a == null || b == null) continue;
            boolean mine = a.startsWith(OLD) && b.startsWith(ITEMS);
            JsonObject o = mine ? json(a) : low.json(b);
            if (o != null) covered.add(Map.entry(mine ? a : b, o));
        }
    }

    private String source(String name) {
        return has(ITEMS + name) ? ITEMS + name : has(OLD + name) ? OLD + name : null;
    }

    private static boolean loose(String path, Set<String> above) {
        return path.endsWith(".mcmeta") && above.contains(path.substring(0, path.length() - 7));
    }

    private static JsonObject joined(String path, JsonObject top, JsonObject low) {
        if (top == null) return low;
        switch (path.split("/")[2]) {
            case "lang" -> {
                return Json.over(low, top);
            }
            case "font" -> {
                return Json.with(top, "providers", Json.sum(Json.list(top, "providers"), Json.list(low, "providers")));
            }
            case "atlases" -> {
                JsonArray own = Json.list(top, "sources"), all = new JsonArray();
                Set<JsonElement> above = new HashSet<>(own.asList());
                for (JsonElement e : Json.list(low, "sources")) if (!above.contains(e)) all.add(e);
                all.addAll(own);
                return Json.with(top, "sources", all);
            }
            case "blockstates" -> {
                if (top.has("multipart")) return top;
                JsonObject a = Json.child(top, "variants"), b = Json.child(low, "variants"), out = Json.over(low, top);
                if (a != null && b != null) out.add("variants", states(b, a));
                return out;
            }
            default -> {
                JsonObject out = Json.over(low, top);
                for (String event : top.keySet()) {
                    JsonObject a = Json.child(top, event), b = Json.child(low, event);
                    if (a == null || b == null || a.equals(b) || Json.flag(a, "replace", false)) continue;
                    JsonArray sounds = new JsonArray();
                    sounds.addAll(Json.list(b, "sounds"));
                    sounds.addAll(Json.list(a, "sounds"));
                    out.add(event, Json.with(b, "sounds", sounds));
                }
                return out;
            }
        }
    }

    private static JsonObject states(JsonObject low, JsonObject top) {
        List<List<String>> above = top.keySet().stream().map(PackFiles::parts).toList();
        JsonObject out = new JsonObject();
        for (String state : low.keySet()) if (above.stream().noneMatch(parts(state)::containsAll)) out.add(state, low.get(state));
        return Json.over(out, top);
    }

    private static List<String> parts(String state) {
        return state.isEmpty() ? List.of() : List.of(state.split(","));
    }

    private static boolean valid(String path) {
        if (!path.startsWith("assets/") || path.length() > MAX_NAME) return false;
        int cut = path.indexOf('/', 7);
        if (cut < 0 || !SPACE.matcher(path.substring(7, cut)).matches() || !PATH.matcher(path.substring(cut + 1)).matches()) return false;
        for (String part : path.split("/", -1)) if (part.isEmpty() || part.equals(".") || part.equals("..")) return false;
        return KINDS.contains(path.substring(path.lastIndexOf('.') + 1));
    }

    private void sprites() throws IOException {
        Set<String> several = new HashSet<>();
        for (Map<String, Part> layer : layers.values()) {
            for (String atlas : ATLASES) {
                Part e = layer.get(atlas);
                if (e == null) continue;
                for (JsonElement s : Json.list(Json.parse(bytes(e)), "sources")) {
                    if (!(s instanceof JsonObject o) || !Json.type(o).equals("single")) continue;
                    String sprite = Ref.full(Json.text(o, "sprite")), texture = Ref.full(Json.text(o, "resource"));
                    if (sprite.isEmpty() || texture.isEmpty() || sprite.equals(texture) || texture(sprite)) continue;
                    String had = sprites.putIfAbsent(sprite, texture);
                    if (had != null && !had.equals(texture)) several.add(sprite);
                }
            }
        }
        sprites.keySet().removeAll(several);
    }

    private boolean texture(String id) {
        String path = Ref.file(id, "textures", ".png");
        for (Map<String, Part> layer : layers.values()) if (layer.containsKey(path)) return true;
        return Ref.space(id).equals("minecraft") && vanilla.file(path);
    }

    Set<String> paths(String layer) {
        Map<String, Part> files = layers.get(layer);
        return files == null ? Set.of() : files.keySet();
    }

    boolean has(String layer, String path) {
        Map<String, Part> files = layers.get(layer);
        return files != null && files.containsKey(path);
    }

    boolean has(String path) {
        return effective.containsKey(path);
    }

    boolean model(String id) {
        String path = Ref.file(id, "models", ".json");
        return has(BASE, path) || has(path) || vanilla.model(id);
    }

    String layer(String path, Predicate<String> skip) {
        String out = has(BASE, path) ? BASE : null;
        for (String name : active) if (!skip.test(name) && has(name, path)) out = name;
        return out;
    }

    byte[] bytes(String path) throws IOException {
        String layer = effective.get(path);
        return layer == null ? null : bytes(layer, path);
    }

    byte[] bytes(String layer, String path) throws IOException {
        Part e = layers.containsKey(layer) ? layers.get(layer).get(path) : null;
        if (e == null) return null;
        byte[] b = bytes(e);
        if (path.endsWith(".png")) return Png.repair(b);
        if (!rewritten(path)) return b;
        JsonObject o = Json.parse(b);
        return o != null && (path.contains("/atlases/") ? atlas(o) : clean(o, false)) ? Json.bytes(o) : b;
    }

    JsonObject json(String path) throws IOException {
        String layer = effective.get(path);
        return layer == null ? null : json(layer, path);
    }

    JsonObject json(String layer, String path) throws IOException {
        Part e = layers.containsKey(layer) ? layers.get(layer).get(path) : null;
        byte[] b = e == null ? null : bytes(e);
        if (b != null && !path.startsWith("models/", path.indexOf('/', 7) + 1) && counted.add(layer + "/" + path)) count(b.length, Json.size(b));
        JsonObject o = Json.parse(b);
        if (o != null && rewritten(path)) {
            if (path.contains("/atlases/")) atlas(o);
            else clean(o, false);
        }
        return o;
    }

    private void count(long bytes, long items) throws IOException {
        if ((kept += bytes) > MAX_JSON || (parts += items) > MAX_ALL) throw new IOException("the pack is too big");
    }

    private boolean rewritten(String path) {
        if (!itemsAdder && sprites.isEmpty() || !path.endsWith(".json")) return false;
        int cut = path.indexOf('/', 7) + 1;
        return path.startsWith("models/", cut) || path.startsWith("items/", cut) || path.startsWith("blockstates/", cut) || ATLASES.contains(path);
    }

    private boolean atlas(JsonObject o) {
        JsonArray sources = Json.list(o, "sources"), out = new JsonArray();
        Set<String> singles = new HashSet<>();
        for (JsonElement e : sources) {
            if (e instanceof JsonObject s && Json.type(s).equals("single")) {
                String texture = Ref.full(Json.text(s, "resource")), sprite = Ref.full(Json.text(s, "sprite"));
                if (sprite.isEmpty() || sprite.equals(texture) || sprites.containsKey(sprite)) {
                    if (singles.add(texture)) {
                        JsonObject single = new JsonObject();
                        single.addProperty("type", "minecraft:single");
                        single.addProperty("resource", texture);
                        out.add(single);
                    }
                    continue;
                }
            }
            out.add(e);
        }
        if (out.size() == sources.size() && sprites.isEmpty()) return false;
        o.add("sources", out);
        return true;
    }

    private boolean clean(JsonElement e, boolean textures) {
        boolean changed = false;
        if (e instanceof JsonObject o) {
            for (Map.Entry<String, JsonElement> x : o.entrySet()) {
                boolean in = textures || x.getKey().equals("textures");
                String want = x.getValue() instanceof JsonPrimitive p && p.isString() ? clean(p.getAsString(), in) : null;
                if (want != null) x.setValue(new JsonPrimitive(want));
                changed |= want != null || clean(x.getValue(), in);
            }
        } else if (e instanceof JsonArray a) {
            for (int i = 0; i < a.size(); i++) {
                String want = a.get(i) instanceof JsonPrimitive p && p.isString() ? clean(p.getAsString(), textures) : null;
                if (want != null) a.set(i, new JsonPrimitive(want));
                changed |= want != null || clean(a.get(i), textures);
            }
        }
        return changed;
    }

    private String clean(String s, boolean texture) {
        if (texture) return sprites.get(Ref.full(s));
        if (!s.startsWith(CONTEXT)) return null;
        String rest = s.substring(CONTEXT.length());
        int cut = rest.indexOf('/');
        String id = cut > 0 ? rest.substring(0, cut) + ":" + rest.substring(cut + 1) : "";
        return !id.isEmpty() && model(id) ? id : null;
    }

    private byte[] bytes(Part p) throws IOException {
        if (p.made() != null) return p.made();
        String name = p.entry().getName();
        boolean text = TEXT.matcher(name).find();
        int most = text ? MAX_TEXT : MAX_FILE;
        byte[] b;
        try (InputStream in = p.zip().getInputStream(p.entry())) {
            b = in.readNBytes(most + 1);
        } catch (IOException e) {
            broken.add(name);
            return null;
        }
        if ((read += b.length) > MAX_READ) throw new IOException("the pack is too big");
        if (b.length <= most && (!text || Json.size(b) <= MAX_PARTS)) return b;
        broken.add(name);
        return null;
    }

    @Override
    public void close() throws IOException {
        for (ZipFile zip : zips) zip.close();
    }
}
