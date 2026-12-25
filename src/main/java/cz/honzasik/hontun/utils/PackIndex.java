package cz.honzasik.hontun.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.serialization.JsonOps;
import cz.honzasik.hontun.Hontun;
import net.minecraft.SharedConstants;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.OverlayMetadataSection;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomModelData;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class PackIndex {
    public enum State { READING, READY, FAILED }

    public record Item(String id, String name, CustomModelData data, String model, String file) {
        public String key() {
            return PackOrigin.key(id, data);
        }

        public String copy() {
            if (data == null) return id;
            List<String> parts = new ArrayList<>();
            if (!data.floats().isEmpty()) parts.add("floats:" + data.floats().stream().map(f -> PackGlyphs.number(f) + "f").toList());
            if (!data.flags().isEmpty()) parts.add("flags:" + data.flags());
            if (!data.strings().isEmpty()) parts.add("strings:" + data.strings().stream().map(s -> "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\"").toList());
            return id + "[custom_model_data={" + String.join(",", parts) + "}]";
        }

        public ItemStack stack() {
            Identifier at = Identifier.parse(id);
            net.minecraft.world.item.Item base = BuiltInRegistries.ITEM.getOptional(at).orElse(null);
            ItemStack stack = new ItemStack(base == null || base == Items.AIR ? Items.PAPER : base);
            if (!at.equals(stack.get(DataComponents.ITEM_MODEL))) stack.set(DataComponents.ITEM_MODEL, at);
            if (data != null) stack.set(DataComponents.CUSTOM_MODEL_DATA, data);
            return stack;
        }
    }

    public record Sound(String id, String name, boolean event, List<String> files, String subtitle, String file) {}

    public record Model(String id, String name, String file) {}

    public record Mob(String name, Item face, Map<String, Item> parts) {}

    public record Font(String id, String name, String file, List<String> sources, List<String> copies, int count, int height, float up, float tall, String sample, List<String> lines) {
        public String space() {
            return id.substring(0, id.indexOf(':'));
        }
    }

    private record Ink(float top, float tall, int cell, int shape) {}

    private static final class Fonts {
        final Map<Object, List<Font>> alike = new LinkedHashMap<>();
        final Map<Object, Optional<Ink>> inks = new HashMap<>();
        int count;

        void add(Object look, Font font) {
            alike.computeIfAbsent(look, k -> new ArrayList<>()).add(font);
            count++;
        }

        List<Font> distinct() {
            List<Font> out = new ArrayList<>();
            for (List<Font> same : alike.values()) {
                same.sort(Comparator.comparing((Font f) -> !f.id().equals("minecraft:default")).thenComparing(f -> -f.count())
                    .thenComparing(f -> (int) Math.abs(f.up()) / 3).thenComparing(f -> f.id().length()).thenComparing(Font::id));
                Font f = same.getFirst();
                out.add(new Font(f.id(), f.name(), f.file(), f.sources(), same.stream().skip(1).map(Font::id).sorted().toList(),
                    f.count(), f.height(), f.up(), f.tall(), f.sample(), f.lines()));
            }
            return out;
        }
    }

    public record Detail(String texture, int width, int height, String parent, int textures, int elements, long bytes, long lengthMs) {
        static final Detail NONE = new Detail("", 0, 0, "", 0, 0, 0L, -1L);
    }

    private static final int KEEP = 3;
    private static final int MAX_ENTRIES = 200_000;
    private static final int MAX_ITEMS = 20_000;
    private static final int MAX_GLYPHS = 60_000;
    private static final int MAX_SOUNDS = 40_000;
    private static final int MAX_MODELS = 100_000;
    private static final int MAX_JSON = 2 << 20;
    private static final int MAX_OGG = 24 << 20;
    private static final long MAX_READ = 192L << 20;
    private static final int MAX_DEPTH = 48;
    private static final int MAX_DATA = 16;
    private static final int MAX_NAME = 512;
    private static final int MAX_FONTS = 2_000;
    private static final int MAX_TTF = 24 << 20;
    private static final int MAX_STEPS = 400_000;
    private static final int MAX_SHEET = 2048;
    private static final int LINE = 13;
    private static final int LETTERS = 10;
    private static final int FEW = 64;
    private static final String MOBS = "modelengine:";
    private static final String SMALL = "abcdefghijklmnopqrstuvwxyz", BIG = SMALL.toUpperCase(Locale.ROOT), DIGITS = "0123456789";
    private static final String[] ROWS = {BIG.substring(0, 13), BIG.substring(13), SMALL.substring(0, 13), SMALL.substring(13), DIGITS, ".,:;!?'\"()+-*/=%&@#",
        "\u011B\u0161\u010D\u0159\u017E\u00FD\u00E1\u00ED\u00E9\u00FA\u016F\u010F\u0165\u0148\u00F3"};
    private static final String PHRASE = "The quick brown fox";
    private static final Pattern RANDOM = Pattern.compile("[0-9a-f]{8}-?([0-9a-f]{4}-?){3}[0-9a-f]{12}");

    private static final Map<String, PackIndex> KNOWN = new LinkedHashMap<>();
    private static ExecutorService pool;

    private final Path path;
    private volatile State state = State.READING;
    private volatile String error = "";
    private List<Item> items = List.of();
    private List<Mob> mobs = List.of();
    private List<PackGlyphs.Glyph> glyphs = List.of();
    private List<Font> fonts = List.of();
    private List<Sound> sounds = List.of();
    private List<Model> models = List.of();
    private Map<String, String> files = Map.of(), sprites = Map.of();
    private Map<String, Item> usedBy = Map.of();
    private long read;

    private PackIndex(Path path) {
        this.path = path;
    }

    static synchronized ExecutorService pool() {
        if (pool == null) {
            ThreadPoolExecutor p = new ThreadPoolExecutor(1, 1, 30L, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
                Thread t = new Thread(r, "Hontun-PackIndex");
                t.setDaemon(true);
                return t;
            });
            p.allowCoreThreadTimeOut(true);
            pool = p;
        }
        return pool;
    }

    public static PackIndex of(Path path) {
        String key;
        try {
            key = path.toAbsolutePath() + "|" + Files.size(path) + "|" + Files.getLastModifiedTime(path).toMillis();
        } catch (Throwable t) {
            PackIndex gone = new PackIndex(path);
            gone.error = "the file is no longer on this computer";
            gone.state = State.FAILED;
            return gone;
        }
        synchronized (KNOWN) {
            PackIndex have = KNOWN.remove(key);
            if (have == null) {
                PackIndex made = new PackIndex(path);
                pool().execute(made::build);
                have = made;
            }
            KNOWN.put(key, have);
            while (KNOWN.size() > KEEP) KNOWN.remove(KNOWN.keySet().iterator().next());
            return have;
        }
    }

    public State state() {
        return state;
    }

    public String error() {
        return error;
    }

    public List<Item> items() {
        return state == State.READY ? items : List.of();
    }

    public List<Mob> mobs() {
        return state == State.READY ? mobs : List.of();
    }

    public List<PackGlyphs.Glyph> glyphs() {
        return state == State.READY ? glyphs : List.of();
    }

    public List<Font> fonts() {
        return state == State.READY ? fonts : List.of();
    }

    public List<Sound> sounds() {
        return state == State.READY ? sounds : List.of();
    }

    public List<Model> models() {
        return state == State.READY ? models : List.of();
    }

    public Item usedBy(Model m) {
        return state == State.READY ? usedBy.get(m.id()) : null;
    }

    public List<String> entries(Object thing) {
        if (state != State.READY) return List.of();
        List<String> out = new ArrayList<>();
        if (thing instanceof Item i) {
            if (i.data() == null) out.add(i.file());
            out.add(files.getOrDefault(asset(i.model(), "models/", ".json"), ""));
        } else if (thing instanceof Model m) {
            out.add(m.file());
        } else if (thing instanceof Mob m) {
            for (Item i : m.parts().values()) out.add(files.getOrDefault(asset(i.model(), "models/", ".json"), ""));
        } else if (thing instanceof Font f) {
            out.add(f.file());
            for (String s : f.sources()) out.add(files.getOrDefault(asset(s, s.endsWith(".png") ? "textures/" : "font/", ""), ""));
        } else if (thing instanceof PackGlyphs.Glyph g && !g.gap()) {
            out.add(files.getOrDefault(asset(g.file(), "textures/", ""), ""));
        } else if (thing instanceof Sound s) {
            for (String f : s.files()) out.add(files.getOrDefault(asset(f, "sounds/", ".ogg"), ""));
        }
        out.removeIf(String::isEmpty);
        return out;
    }

    public String textureEntry(String texture) {
        return state != State.READY || texture == null || texture.isEmpty() ? "" : files.getOrDefault(asset(texture, "textures/", ".png"), "");
    }

    private void build() {
        try (ZipFile zip = new ZipFile(path.toFile())) {
            Map<String, String> all = files(zip);
            List<Item> foundItems = new ArrayList<>();
            Map<String, Item> used = new HashMap<>();
            List<PackGlyphs.Glyph> foundGlyphs = new ArrayList<>();
            Fonts fontsHere = new Fonts();
            Map<String, Sound> events = new LinkedHashMap<>();
            Set<String> played = new HashSet<>();
            List<Model> foundModels = new ArrayList<>();
            List<String> loose = new ArrayList<>();
            Map<String, String> renamed = new HashMap<>();
            for (Map.Entry<String, String> e : all.entrySet()) {
                String asset = e.getKey();
                int ns = asset.indexOf('/', 7);
                if (ns < 8) continue;
                String space = asset.substring(7, ns), in = asset.substring(ns + 1);
                try {
                    if (in.startsWith("items/") && in.endsWith(".json")) items(zip, id(space, in, 6, 5), e.getValue(), all, foundItems, used);
                    else if (in.startsWith("font/") && in.endsWith(".json")) glyphs(zip, id(space, in, 5, 5), e.getValue(), all, foundGlyphs, fontsHere);
                    else if (in.startsWith("atlases/") && in.endsWith(".json")) renamed(zip, e.getValue(), renamed);
                    else if (in.equals("sounds.json")) events(zip, space, e.getValue(), events, played);
                    else if (in.startsWith("sounds/") && in.endsWith(".ogg")) loose.add(asset);
                    else if (in.startsWith("models/") && in.endsWith(".json") && foundModels.size() < MAX_MODELS) {
                        String id = id(space, in, 7, 5);
                        if (id != null) foundModels.add(new Model(id, name(id), e.getValue()));
                    }
                } catch (Throwable t) {
                    Hontun.LOG.debug("[Hontun] Could not read {} of a pack: {}", asset, t.toString());
                }
            }
            redrawn(zip, all, fontsHere);
            List<Font> foundFonts = fontsHere.distinct();
            twice(foundGlyphs);
            List<Mob> foundMobs = mobs(foundItems);
            List<Sound> foundSounds = new ArrayList<>(events.values());
            for (String asset : loose) {
                int ns = asset.indexOf('/', 7);
                String id = id(asset.substring(7, ns), asset.substring(ns + 1), 7, 4);
                if (id == null || played.contains(id) || foundSounds.size() >= MAX_SOUNDS) continue;
                foundSounds.add(new Sound(id, name(id), false, List.of(id), "", all.get(asset)));
            }
            foundItems.sort(Comparator.comparing((Item i) -> i.id().startsWith("minecraft:")).thenComparing(Item::id).thenComparing(i -> order(i.data())));
            foundGlyphs.sort(Comparator.comparing(PackGlyphs.Glyph::gap).thenComparing(g -> !PackGlyphs.hidden(g.code()))
                .thenComparing(PackGlyphs.Glyph::code).thenComparing(PackGlyphs.Glyph::font));
            foundSounds.sort(Comparator.comparing((Sound s) -> !s.event()).thenComparing(s -> s.id().startsWith("minecraft:")).thenComparing(Sound::id));
            foundModels.sort(Comparator.comparing((Model m) -> m.id().startsWith("minecraft:")).thenComparing(Model::id));
            foundFonts.sort(Comparator.comparing((Font f) -> f.id().startsWith("minecraft:")).thenComparing(Font::id));
            items = Collections.unmodifiableList(foundItems);
            mobs = Collections.unmodifiableList(foundMobs);
            fonts = Collections.unmodifiableList(foundFonts);
            glyphs = Collections.unmodifiableList(foundGlyphs);
            sounds = Collections.unmodifiableList(foundSounds);
            models = Collections.unmodifiableList(foundModels);
            files = all;
            sprites = renamed;
            usedBy = used;
            state = State.READY;
        } catch (Throwable t) {
            error = PackScan.shown(t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
            state = State.FAILED;
        }
    }

    private void renamed(ZipFile zip, String entry, Map<String, String> out) throws Exception {
        byte[] data = bytes(zip, entry, MAX_JSON);
        if (data == null || !(json(data).get("sources") instanceof JsonArray sources)) return;
        for (JsonElement e : sources) {
            if (!(e instanceof JsonObject o) || !PackGlyphs.text(o, "type").endsWith("single")) continue;
            Identifier file = Identifier.tryParse(PackGlyphs.text(o, "resource")), sprite = Identifier.tryParse(PackGlyphs.text(o, "sprite"));
            if (file != null && sprite != null && !sprite.getPath().isEmpty()) out.put(sprite.toString(), file.toString());
        }
    }

    private static void twice(List<PackGlyphs.Glyph> glyphs) {
        Set<List<Object>> normal = new HashSet<>();
        for (PackGlyphs.Glyph g : glyphs) if (g.font().equals("minecraft:default")) normal.add(List.of(g.code(), g.file(), g.height(), g.ascent(), g.advance()));
        glyphs.removeIf(g -> g.font().equals("minecraft:uniform") && normal.contains(List.of(g.code(), g.file(), g.height(), g.ascent(), g.advance())));
    }

    static String bone(String id) {
        return id.startsWith(MOBS) && id.indexOf('/') > MOBS.length() ? id.substring(MOBS.length()) : null;
    }

    private static List<Mob> mobs(List<Item> items) {
        Map<String, Map<String, Item>> bones = new TreeMap<>();
        items.removeIf(i -> {
            String bone = bone(i.id());
            if (bone == null) bone = bone(i.model());
            if (bone == null) return false;
            bones.computeIfAbsent(bone.substring(0, bone.indexOf('/')), k -> new TreeMap<>()).merge(bone, i, (a, b) -> a.data() == null ? a : b);
            return true;
        });
        List<Mob> out = new ArrayList<>();
        bones.forEach((name, parts) -> out.add(new Mob(name, face(parts), Collections.unmodifiableMap(parts))));
        return out;
    }

    private static Item face(Map<String, Item> parts) {
        for (String want : new String[]{"head", "body", "mob"}) {
            Item near = null;
            for (Map.Entry<String, Item> e : parts.entrySet()) {
                String part = e.getKey().substring(e.getKey().indexOf('/') + 1);
                if (part.equals(want)) return e.getValue();
                if (near == null && part.contains(want)) near = e.getValue();
            }
            if (near != null) return near;
        }
        return parts.values().iterator().next();
    }

    static NavigableMap<Float, String> bones(byte[] item) {
        NavigableMap<Float, String> out = new TreeMap<>();
        String text = new String(item, StandardCharsets.UTF_8);
        if (!text.contains(MOBS) || !(JsonParser.parseString(text) instanceof JsonObject o) || !(o.get("model") instanceof JsonObject root)) return out;
        collect(root, new Values(), 0, (values, model) -> {
            String bone = bone(model);
            if (values.floats.size() == 1 && out.size() < MAX_ITEMS) out.putIfAbsent(values.floats.getFirst(), bone == null ? "" : bone);
        });
        return out;
    }

    private static String order(CustomModelData d) {
        if (d == null) return "";
        if (!d.strings().isEmpty()) return String.join(",", d.strings());
        return d.floats().isEmpty() ? "0" : String.format(Locale.ROOT, "%020.3f", d.floats().getLast());
    }

    private static Map<String, String> files(ZipFile zip) {
        List<String> overlays = List.of();
        try {
            byte[] meta = small(zip, "pack.mcmeta", 1 << 20);
            if (meta != null && json(meta).get("overlays") instanceof JsonObject o) {
                overlays = OverlayMetadataSection.codecForPackType(PackType.CLIENT_RESOURCES).parse(JsonOps.INSTANCE, o).result()
                    .map(s -> s.overlaysForVersion(SharedConstants.getCurrentVersion().packVersion(PackType.CLIENT_RESOURCES))).orElse(List.of());
            }
        } catch (Throwable ignored) {
        }
        Map<String, String> out = new HashMap<>();
        Map<String, Integer> rank = new HashMap<>();
        var it = zip.entries();
        int n = 0;
        while (it.hasMoreElements() && n++ < MAX_ENTRIES) {
            ZipEntry e = it.nextElement();
            String name = e.getName();
            if (e.isDirectory() || name.length() > MAX_NAME) continue;
            if (name.startsWith("assets/")) {
                out.putIfAbsent(name, name);
                continue;
            }
            int slash = name.indexOf('/');
            if (slash <= 0 || !name.startsWith("assets/", slash + 1)) continue;
            int at = overlays.lastIndexOf(name.substring(0, slash));
            String asset = name.substring(slash + 1);
            if (at < 0 || at < rank.getOrDefault(asset, 0)) continue;
            rank.put(asset, at);
            out.put(asset, name);
        }
        return out;
    }

    private void items(ZipFile zip, String id, String entry, Map<String, String> all, List<Item> out, Map<String, Item> used) throws Exception {
        if (id == null || out.size() >= MAX_ITEMS) return;
        byte[] data = bytes(zip, entry, MAX_JSON);
        if (data == null || !(json(data).get("model") instanceof JsonObject root)) return;
        List<Item> found = new ArrayList<>();
        Identifier at = Identifier.parse(id);
        collect(root, new Values(), 0, (values, model) -> {
            if (found.size() + out.size() >= MAX_ITEMS) return;
            boolean variant = !values.empty();
            CustomModelData value = variant ? values.data() : null;
            found.add(new Item(id, variant ? named(id, model, value) : name(id), value, model, entry));
        });
        if (found.size() > 1 && BuiltInRegistries.ITEM.containsKey(at)) {
            found.removeIf(i -> i.data() == null && !all.containsKey(asset(i.model(), "models/", ".json")));
        }
        for (Item i : found) used.putIfAbsent(i.model(), i);
        out.addAll(found);
    }

    private interface Leaf {
        void model(Values values, String model);
    }

    private static final class Values {
        final List<Float> floats = new ArrayList<>();
        final List<Boolean> flags = new ArrayList<>();
        final List<String> strings = new ArrayList<>();

        boolean empty() {
            return floats.isEmpty() && flags.isEmpty() && strings.isEmpty();
        }

        Values with(int at, Object value) {
            Values v = new Values();
            v.floats.addAll(floats);
            v.flags.addAll(flags);
            v.strings.addAll(strings);
            if (value instanceof Float f) set(v.floats, at, f, 0f);
            else if (value instanceof Boolean b) set(v.flags, at, b, false);
            else if (value instanceof String s) set(v.strings, at, s, "");
            return v;
        }

        private static <T> void set(List<T> list, int at, T value, T blank) {
            while (list.size() <= at) list.add(blank);
            list.set(at, value);
        }

        CustomModelData data() {
            return new CustomModelData(List.copyOf(floats), List.copyOf(flags), List.copyOf(strings), List.of());
        }
    }

    private static void collect(JsonObject node, Values values, int depth, Leaf out) {
        if (depth > MAX_DEPTH) return;
        String type = PackGlyphs.bare(PackGlyphs.text(node, "type"));
        int index = PackGlyphs.number(node.get("index")) ? node.get("index").getAsInt() : 0;
        boolean data = PackGlyphs.bare(PackGlyphs.text(node, "property")).equals("custom_model_data") && index >= 0 && index < MAX_DATA;
        if (data && type.equals("range_dispatch")) {
            if (node.get("fallback") instanceof JsonObject f) collect(f, values, depth + 1, out);
            float scale = PackGlyphs.number(node.get("scale")) ? node.get("scale").getAsFloat() : 1f;
            if (!(node.get("entries") instanceof JsonArray entries)) return;
            for (JsonElement e : entries) {
                if (!(e instanceof JsonObject o) || !PackGlyphs.number(o.get("threshold")) || !(o.get("model") instanceof JsonObject m)) continue;
                float value = o.get("threshold").getAsFloat();
                collect(m, values.with(index, scale == 0f ? value : value / scale), depth + 1, out);
            }
        } else if (data && type.equals("select")) {
            if (node.get("fallback") instanceof JsonObject f) collect(f, values, depth + 1, out);
            if (!(node.get("cases") instanceof JsonArray cases)) return;
            for (JsonElement e : cases) {
                if (!(e instanceof JsonObject o) || !(o.get("model") instanceof JsonObject m)) continue;
                JsonElement when = o.get("when");
                if (when instanceof JsonArray a) when = a.isEmpty() ? null : a.get(0);
                if (when != null && when.isJsonPrimitive()) collect(m, values.with(index, when.getAsString()), depth + 1, out);
            }
        } else if (data && type.equals("condition")) {
            if (node.get("on_false") instanceof JsonObject f) collect(f, values, depth + 1, out);
            if (node.get("on_true") instanceof JsonObject t) collect(t, values.with(index, true), depth + 1, out);
        } else {
            JsonObject child = rest(node, type);
            if (child != null) {
                collect(child, values, depth + 1, out);
                return;
            }
            String model = PackGlyphs.text(node, type.equals("special") ? "base" : "model");
            Identifier id = model.isEmpty() ? null : Identifier.tryParse(model);
            if (id != null) out.model(values, id.toString());
        }
    }

    private static JsonObject rest(JsonObject node, String type) {
        return switch (type) {
            case "composite" -> node.get("models") instanceof JsonArray a && !a.isEmpty() && a.get(0) instanceof JsonObject o ? o : null;
            case "condition" -> node.get("on_false") instanceof JsonObject o ? o : null;
            case "range_dispatch" -> node.get("fallback") instanceof JsonObject o ? o
                : node.get("entries") instanceof JsonArray a && !a.isEmpty() && a.get(0) instanceof JsonObject e && e.get("model") instanceof JsonObject m ? m : null;
            case "select" -> {
                JsonObject first = null;
                if (node.get("cases") instanceof JsonArray a) {
                    for (JsonElement e : a) {
                        if (!(e instanceof JsonObject o) || !(o.get("model") instanceof JsonObject m)) continue;
                        if (first == null) first = m;
                        if (String.valueOf(o.get("when")).contains("\"gui\"")) yield m;
                    }
                }
                yield node.get("fallback") instanceof JsonObject o ? o : first;
            }
            default -> null;
        };
    }

    static String picked(JsonObject root, CustomModelData d, boolean any) {
        return root.get("model") instanceof JsonObject m ? pick(m, d, any, 0) : null;
    }

    private static String pick(JsonObject node, CustomModelData d, boolean hit, int depth) {
        if (depth > MAX_DEPTH) return null;
        String type = PackGlyphs.bare(PackGlyphs.text(node, "type"));
        int index = PackGlyphs.number(node.get("index")) ? Math.max(0, node.get("index").getAsInt()) : 0;
        JsonObject next = null;
        if (PackGlyphs.bare(PackGlyphs.text(node, "property")).equals("custom_model_data")) {
            switch (type) {
                case "range_dispatch" -> {
                    float scale = PackGlyphs.number(node.get("scale")) ? node.get("scale").getAsFloat() : 1f;
                    float value = index < d.floats().size() ? d.floats().get(index) * scale : 0f, best = Float.NEGATIVE_INFINITY;
                    if (node.get("entries") instanceof JsonArray entries) {
                        for (JsonElement e : entries) {
                            if (!(e instanceof JsonObject o) || !PackGlyphs.number(o.get("threshold")) || !(o.get("model") instanceof JsonObject m)) continue;
                            float at = o.get("threshold").getAsFloat();
                            if (at > value || at < best) continue;
                            best = at;
                            next = m;
                        }
                    }
                }
                case "select" -> {
                    String value = index < d.strings().size() ? d.strings().get(index) : null;
                    if (value != null && node.get("cases") instanceof JsonArray cases) {
                        for (JsonElement e : cases) {
                            if (next == null && e instanceof JsonObject o && o.get("model") instanceof JsonObject m && holds(o.get("when"), value)) next = m;
                        }
                    }
                }
                case "condition" -> {
                    if (index < d.flags().size() && d.flags().get(index) && node.get("on_true") instanceof JsonObject t) next = t;
                }
                default -> { }
            }
            if (next != null) return pick(next, d, true, depth + 1);
            JsonElement other = node.get(type.equals("condition") ? "on_false" : "fallback");
            return other instanceof JsonObject o ? pick(o, d, hit, depth + 1) : null;
        }
        next = rest(node, type);
        if (next != null) return pick(next, d, hit, depth + 1);
        if (!hit) return null;
        String model = PackGlyphs.text(node, type.equals("special") ? "base" : "model");
        if (model.isEmpty()) return "";
        Identifier id = Identifier.tryParse(model);
        return id == null ? null : id.toString();
    }

    private static boolean holds(JsonElement when, String value) {
        if (when instanceof JsonArray a) {
            for (JsonElement e : a) if (e.isJsonPrimitive() && e.getAsString().equals(value)) return true;
            return false;
        }
        return when != null && when.isJsonPrimitive() && when.getAsString().equals(value);
    }

    private void glyphs(ZipFile zip, String font, String entry, Map<String, String> all, List<PackGlyphs.Glyph> out, Fonts fonts) throws Exception {
        byte[] data = font == null ? null : bytes(zip, entry, PackGlyphs.MAX_FONT);
        if (data == null) return;
        String json = new String(data, StandardCharsets.UTF_8);
        boolean text = fonts.count < MAX_FONTS && font(zip, font, entry, json, all, fonts);
        Set<Integer> known = new HashSet<>();
        PackGlyphs.parse(json, font, "", new PackGlyphs.Sink() {
            @Override
            public void glyph(PackGlyphs.Glyph g) {
                if (g.code() == ' ' || g.code() == 0x200C || PackGlyphs.letters(g.file()) || out.size() >= MAX_GLYPHS) return;
                if (text && letter(g)) return;
                if (known.add(g.code())) out.add(g);
            }

            @Override
            public void font(String id) {}
        });
    }

    private static boolean letter(PackGlyphs.Glyph g) {
        boolean icon = g.cells() <= FEW && (Character.isIdeographic(g.code()) || g.code() >= 0xAC00 && g.code() <= 0xD7A3);
        return !g.gap() && g.cells() > 1 && !icon && !PackGlyphs.hidden(g.code());
    }

    private boolean font(ZipFile zip, String id, String entry, String json, Map<String, String> all, Fonts fonts) throws Exception {
        BitSet has = new BitSet();
        Map<String, Integer> sources = new LinkedHashMap<>();
        int[] shape = {0, 0, 0};
        String[] main = {""};
        PackGlyphs.parse(json, id, "", new PackGlyphs.Sink() {
            @Override
            public void glyph(PackGlyphs.Glyph g) {
                if (!letter(g) || g.code() == ' ' || PackGlyphs.letters(g.file()) && !all.containsKey(asset(g.file(), "textures/", ""))) return;
                int basic = sources.merge(g.file(), basic(g.code()) ? 1 : 0, Integer::sum);
                if (basic > shape[2] || shape[0] == 0) {
                    shape[0] = g.height();
                    shape[1] = g.ascent();
                    shape[2] = basic;
                    main[0] = g.file();
                }
                has.set(g.code());
            }

            @Override
            public void font(String other) {}
        });
        boolean unknown = false;
        List<Object> look = new ArrayList<>();
        for (PackGlyphs.Drawn d : PackGlyphs.drawn(json)) {
            String file = all.getOrDefault(asset(d.file(), "font/", ""), "");
            BitSet in = d.hex() ? null : characters(zip, file);
            look.add(List.of(file.isEmpty() ? d.file() : zip.getEntry(file).getCrc(), d.size(), d.skip()));
            if (in == null) unknown = true;
            else {
                d.skip().codePoints().forEach(in::clear);
                in.clear(0, 0x21);
                has.or(in);
            }
            sources.putIfAbsent(d.file(), 0);
            if (shape[2] > 0) continue;
            shape[0] = Math.max(1, Math.round(d.size()));
            shape[1] = Math.round(d.size() * 0.75f - d.down());
        }
        int basic = 0;
        for (int i = 0; i < SMALL.length(); i++) basic += (has.get(SMALL.charAt(i)) ? 1 : 0) + (has.get(BIG.charAt(i)) ? 1 : 0);
        for (int i = 0; i < DIGITS.length(); i++) basic += has.get(DIGITS.charAt(i)) ? 1 : 0;
        if (basic < LETTERS && !unknown) return false;
        if (basic < LETTERS) for (int i = 0; i < 6; i++) ROWS[i].chars().forEach(has::set);
        Ink ink = shape[2] > 0 ? ink(zip, all.get(asset(main[0], "textures/", "")), PackGlyphs.sheet(json, main[0]), fonts) : null;
        float top = ink == null ? 0f : ink.top() * shape[0], tall = ink == null ? shape[0] : Math.max(1f, ink.tall() * shape[0]);
        if (shape[2] > 0) look = look(ink, main[0], shape[0]);
        List<String> lines = new ArrayList<>();
        BitSet left = (BitSet) has.clone();
        for (String row : ROWS) {
            StringBuilder sb = new StringBuilder();
            row.chars().filter(has::get).forEach(c -> {
                sb.append((char) c);
                left.clear(c);
            });
            if (sb.isEmpty()) continue;
            if (!lines.isEmpty() && lines.getLast().length() + sb.length() <= LINE) lines.set(lines.size() - 1, lines.getLast() + sb);
            else lines.add(sb.toString());
        }
        StringBuilder more = new StringBuilder();
        for (int c = left.nextSetBit(0), n = 0; c >= 0 && n < 14; c = left.nextSetBit(c + 1)) {
            if (PackGlyphs.hidden(c) || !Character.isLetterOrDigit(c)) continue;
            more.appendCodePoint(c);
            n++;
        }
        if (!more.isEmpty()) lines.add(more.toString());
        String sample = fits(PHRASE, has) ? PHRASE : fits(PHRASE.toUpperCase(Locale.ROOT), has) ? PHRASE.toUpperCase(Locale.ROOT) : String.join("", lines);
        fonts.add(look, new Font(id, name(id), entry, List.copyOf(sources.keySet()), List.of(), unknown ? -1 : has.cardinality(), shape[0], 7 - shape[1] + top, tall,
            sample.length() > 40 ? sample.substring(0, 40) : sample, List.copyOf(lines)));
        return true;
    }

    private static List<Object> look(Ink ink, String file, int height) {
        return ink == null ? List.of(file, height) : List.of(ink.shape(), height / (float) ink.cell());
    }

    private static Ink ink(ZipFile zip, String entry, PackGlyphs.Sheet sheet, Fonts fonts) {
        if (entry == null || sheet == null) return null;
        int letters = 1;
        for (int[] cell : sheet.letters()) letters = 31 * letters + Arrays.hashCode(cell);
        return fonts.inks.computeIfAbsent(List.of(entry, sheet.rows(), sheet.columns(), letters), k -> {
            try {
                return Optional.ofNullable(ink(zip, entry, sheet));
            } catch (Exception e) {
                return Optional.empty();
            }
        }).orElse(null);
    }

    private static Ink ink(ZipFile zip, String entry, PackGlyphs.Sheet sheet) throws Exception {
        byte[] head = head(zip, entry, 24);
        if (head == null || head.length < 24 || big(head, 16) <= 0 || big(head, 16) > MAX_SHEET || big(head, 20) <= 0 || big(head, 20) > MAX_SHEET) return null;
        byte[] png = small(zip, entry, MAX_TTF);
        if (png == null) return null;
        try (NativeImage image = NativeImage.read(png)) {
            int cw = image.getWidth() / sheet.columns(), ch = image.getHeight() / sheet.rows(), low = ch, high = -1, shape = 0;
            for (int[] cell : sheet.letters()) {
                int px = cell[0] * cw, py = cell[1] * ch, left = cw, right = -1, up = ch, down = -1;
                for (int y = 0; y < ch; y++) {
                    for (int x = 0; x < cw; x++) {
                        if (image.getPixel(px + x, py + y) >>> 24 == 0) continue;
                        left = Math.min(left, x);
                        right = Math.max(right, x);
                        up = Math.min(up, y);
                        down = y;
                    }
                }
                if (down < 0) continue;
                low = Math.min(low, up);
                high = Math.max(high, down);
                int letter = 31 * cell[2] + right - left;
                for (int y = up; y <= down; y++) {
                    for (int x = left; x <= right; x++) {
                        int color = image.getPixel(px + x, py + y);
                        letter = 31 * letter + (color >>> 24 == 0 ? 0 : color);
                    }
                }
                shape += letter;
            }
            return high < low ? null : new Ink(low / (float) ch, (high - low + 1) / (float) ch, ch, shape);
        }
    }

    private static boolean basic(int c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9';
    }

    private static boolean fits(String text, BitSet has) {
        return text.chars().allMatch(c -> c == ' ' || has.get(c));
    }

    private static void redrawn(ZipFile zip, Map<String, String> all, Fonts fonts) {
        String entry = all.get("assets/minecraft/textures/font/ascii.png"), file = "minecraft:font/ascii.png";
        if (entry == null || fonts.alike.values().stream().flatMap(List::stream).anyMatch(f -> f.id().equals("minecraft:default"))) return;
        List<int[]> letters = (SMALL + BIG + DIGITS).chars().mapToObj(c -> new int[]{c % 16, c / 16, c}).toList();
        fonts.add(look(ink(zip, entry, new PackGlyphs.Sheet(16, 16, letters), fonts), file, 8),
            new Font("minecraft:default", "default", entry, List.of(file), List.of(), -1, 8, 0f, 8f, PHRASE, List.of(ROWS).subList(0, 6)));
    }

    private BitSet characters(ZipFile zip, String entry) {
        try {
            byte[] file = bytes(zip, entry, MAX_TTF);
            return file == null ? null : characters(file);
        } catch (Exception e) {
            return null;
        }
    }

    static BitSet characters(byte[] f) {
        try {
            int base = big(f, 0) == 0x74746366 ? big(f, 12) : 0, tables = two(f, base + 4), cmap = -1;
            for (int i = 0; i < tables; i++) if (big(f, base + 12 + i * 16) == 0x636D6170) cmap = big(f, base + 20 + i * 16);
            if (cmap < 0) return null;
            int at = -1, rank = 0;
            for (int i = 0, n = two(f, cmap + 2); i < n; i++) {
                int rec = cmap + 4 + i * 8, platform = two(f, rec), kind = two(f, rec + 2), table = cmap + big(f, rec + 4), format = two(f, table);
                if (format != 4 && format != 6 && format != 12) continue;
                int good = format == 12 ? 4 : platform == 3 && kind == 1 ? 3 : platform == 0 ? 2 : 1;
                if (good <= rank) continue;
                rank = good;
                at = table;
            }
            if (at < 0) return null;
            BitSet out = new BitSet();
            int[] steps = {MAX_STEPS};
            switch (two(f, at)) {
                case 12 -> {
                    for (int i = 0, n = big(f, at + 12); i < n && steps[0] > 0; i++) {
                        int row = at + 16 + i * 12, from = big(f, row), to = big(f, row + 4);
                        if (from < 0 || to > Character.MAX_CODE_POINT || to < from) continue;
                        for (int c = from; c <= to && steps[0]-- > 0; c++) out.set(c);
                    }
                }
                case 6 -> {
                    int first = two(f, at + 6), n = two(f, at + 8);
                    for (int i = 0; i < n; i++) if (two(f, at + 10 + i * 2) != 0) out.set(first + i);
                }
                default -> {
                    int half = two(f, at + 6);
                    for (int i = 0; i < half && steps[0] > 0; i += 2) {
                        int to = two(f, at + 14 + i), from = two(f, at + 16 + half + i), delta = two(f, at + 16 + 2 * half + i);
                        int slot = at + 16 + 3 * half + i, jump = two(f, slot);
                        for (int c = from; c <= to && c != 0xFFFF && steps[0]-- > 0; c++) {
                            int glyph = jump == 0 ? c + delta & 0xFFFF : two(f, slot + jump + (c - from) * 2);
                            if (glyph != 0) out.set(c);
                        }
                    }
                }
            }
            return out;
        } catch (IndexOutOfBoundsException e) {
            return null;
        }
    }

    private static int two(byte[] b, int at) {
        return (b[at] & 0xFF) << 8 | b[at + 1] & 0xFF;
    }

    private void events(ZipFile zip, String space, String entry, Map<String, Sound> out, Set<String> played) throws Exception {
        byte[] data = bytes(zip, entry, PackGlyphs.MAX_FONT);
        if (data == null) return;
        for (Map.Entry<String, JsonElement> e : json(data).entrySet()) {
            Identifier id = Identifier.tryBuild(space, e.getKey());
            if (id == null || !(e.getValue() instanceof JsonObject o) || out.size() >= MAX_SOUNDS) continue;
            List<String> names = new ArrayList<>();
            if (o.get("sounds") instanceof JsonArray list) {
                for (JsonElement s : list) {
                    if (names.size() >= 256) break;
                    String name = s instanceof JsonObject so ? PackGlyphs.text(so, "name") : s.isJsonPrimitive() ? s.getAsString() : "";
                    Identifier file = name.isEmpty() ? null : Identifier.tryParse(name);
                    if (file == null || s instanceof JsonObject so && PackGlyphs.text(so, "type").equals("event")) continue;
                    names.add(file.toString());
                    played.add(file.toString());
                }
            }
            String subtitle = PackGlyphs.text(o, "subtitle");
            out.put(id.toString(), new Sound(id.toString(), id.getPath(), true, List.copyOf(names),
                subtitle.length() > 120 ? subtitle.substring(0, 120) : subtitle, entry));
        }
    }

    public CompletableFuture<Detail> detail(Object thing) {
        return CompletableFuture.supplyAsync(() -> {
            if (state != State.READY) return Detail.NONE;
            try (ZipFile zip = new ZipFile(path.toFile())) {
                if (thing instanceof Item i) return model(zip, i.model());
                if (thing instanceof Model m) return model(zip, m.id());
                if (thing instanceof Mob m) return model(zip, m.face().model());
                if (thing instanceof Sound s) return sound(zip, s);
            } catch (Throwable ignored) {
            }
            return Detail.NONE;
        }, pool());
    }

    private Detail model(ZipFile zip, String id) throws Exception {
        String at = id, parent = "", texture = "", first = "";
        int elements = 0, w = 0, h = 0;
        long bytes = 0L;
        Map<String, String> names = new LinkedHashMap<>();
        for (int i = 0; i < 8 && at != null; i++) {
            String entry = files.get(asset(at, "models/", ".json"));
            byte[] data = entry == null ? null : small(zip, entry, MAX_JSON);
            if (data == null) break;
            JsonObject o = json(data);
            String up = PackGlyphs.text(o, "parent");
            Identifier above = up.isEmpty() ? null : Identifier.tryParse(up);
            at = above == null ? null : above.toString();
            if (i == 0) {
                bytes = data.length;
                parent = at == null ? "" : at;
            }
            if (o.get("textures") instanceof JsonObject t) {
                for (Map.Entry<String, JsonElement> e : t.entrySet()) {
                    String v = e.getValue() instanceof JsonObject so ? PackGlyphs.text(so, "sprite") : e.getValue().isJsonPrimitive() ? e.getValue().getAsString() : "";
                    if (!v.isEmpty() && !v.startsWith("#")) names.putIfAbsent(e.getKey(), v);
                }
            }
            if (elements == 0 && o.get("elements") instanceof JsonArray a) elements = a.size();
        }
        for (Map.Entry<String, String> e : names.entrySet()) {
            if (e.getKey().equals("layer0")) {
                first = e.getValue();
                break;
            }
            if (first.isEmpty() || first.equals(names.get("particle"))) first = e.getValue();
        }
        Identifier tex = first.isEmpty() ? null : Identifier.tryParse(first);
        if (tex != null) {
            texture = tex.toString();
            if (!files.containsKey(asset(texture, "textures/", ".png"))) texture = sprites.getOrDefault(texture, texture);
            String entry = files.get(asset(texture, "textures/", ".png"));
            byte[] png = entry == null ? null : head(zip, entry, 24);
            if (png != null && png.length == 24 && (png[0] & 0xFF) == 0x89 && png[1] == 'P') {
                w = big(png, 16);
                h = big(png, 20);
            }
        }
        return new Detail(texture, w, h, parent, new HashSet<>(names.values()).size(), elements, bytes, -1L);
    }

    private Detail sound(ZipFile zip, Sound s) throws Exception {
        if (s.files().isEmpty()) return Detail.NONE;
        String entry = files.get(asset(s.files().getFirst(), "sounds/", ".ogg"));
        byte[] ogg = entry == null ? null : small(zip, entry, MAX_OGG);
        if (ogg == null) return Detail.NONE;
        long rate = 0L, samples = -1L;
        for (int i = 0; i + 16 < ogg.length && i < 256; i++) {
            if (ogg[i] != 1 || ogg[i + 1] != 'v' || ogg[i + 2] != 'o' || ogg[i + 3] != 'r' || ogg[i + 4] != 'b') continue;
            rate = little(ogg, i + 12, 4);
            break;
        }
        for (int i = ogg.length - 27; i >= 0; i--) {
            if (ogg[i] != 'O' || ogg[i + 1] != 'g' || ogg[i + 2] != 'g' || ogg[i + 3] != 'S') continue;
            samples = little(ogg, i + 6, 8);
            break;
        }
        long length = rate > 0L && samples >= 0L && samples / rate < 36_000L ? samples * 1000L / rate : -1L;
        return new Detail("", 0, 0, "", 0, 0, ogg.length, length);
    }

    private static long little(byte[] b, int at, int n) {
        long v = 0L;
        for (int i = n - 1; i >= 0; i--) v = v << 8 | b[at + i] & 0xFFL;
        return v;
    }

    private static int big(byte[] b, int at) {
        return (b[at] & 0xFF) << 24 | (b[at + 1] & 0xFF) << 16 | (b[at + 2] & 0xFF) << 8 | b[at + 3] & 0xFF;
    }

    private byte[] bytes(ZipFile zip, String entry, int max) throws Exception {
        if (read > MAX_READ) return null;
        byte[] data = small(zip, entry, max);
        if (data != null) read += data.length;
        return data;
    }

    private static byte[] small(ZipFile zip, String entry, int max) throws Exception {
        byte[] data = head(zip, entry, max + 1);
        return data == null || data.length > max ? null : data;
    }

    private static byte[] head(ZipFile zip, String entry, int n) throws Exception {
        ZipEntry e = zip.getEntry(entry);
        if (e == null) return null;
        try (InputStream in = zip.getInputStream(e)) {
            return in.readNBytes(n);
        }
    }

    private static JsonObject json(byte[] data) {
        String s = new String(data, StandardCharsets.UTF_8);
        return JsonParser.parseString(s.startsWith("\uFEFF") ? s.substring(1) : s) instanceof JsonObject o ? o : new JsonObject();
    }

    private static String id(String space, String in, int from, int cut) {
        Identifier id = in.length() - cut <= from ? null : Identifier.tryBuild(space, in.substring(from, in.length() - cut));
        return id == null ? null : id.toString();
    }

    private static String name(String id) {
        return id.substring(Math.max(id.lastIndexOf('/'), id.indexOf(':')) + 1);
    }

    private static String named(String id, String model, CustomModelData d) {
        String name = name(model), base = name(id);
        if (!name.equals(base) && !RANDOM.matcher(name).matches()) return name;
        String value = !d.strings().isEmpty() ? d.strings().getLast() : !d.floats().isEmpty() ? PackGlyphs.number(d.floats().getLast()) : "";
        return value.isEmpty() ? base : base + " " + value;
    }

    private static String asset(String id, String dir, String end) {
        int colon = id.indexOf(':');
        return "assets/" + (colon < 0 ? "minecraft" : id.substring(0, colon)) + "/" + dir + id.substring(colon + 1) + end;
    }
}
