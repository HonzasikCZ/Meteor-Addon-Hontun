package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.format.MiniMessageWriter;
import cz.honzasik.hontun.utils.PackSeen;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystemException;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.regex.Pattern;

public final class PackExport {
    static final Pattern RESERVED = Pattern.compile("(con|prn|aux|nul|com[1-9]|lpt[1-9])(\\..*)?|.*\\.");
    static final int LONG = 250;
    private static final int NAME = 200, SPACE = 100;
    private static final String RESET = "<reset>";
    private static final List<String> NEXO = List.of("Nexo/items", "Nexo/glyphs", "Nexo/pack/external_packs"), ITEMSADDER = List.of("ItemsAdder/contents");

    public record Result(List<Output> outputs, int items, int glyphs, int blocks, Exception error) {}

    static final class Pack {
        final String name;
        final PackFiles files;
        final PackItems items;
        final PackBlocks blocks;
        final PackFonts fonts;
        final PackArmor armor;
        final Set<PackItem> taken = Collections.newSetFromMap(new IdentityHashMap<>());
        int guessed;

        Pack(String name, PackFiles files, Vanilla vanilla, List<PackSeen.Item> seen) throws IOException {
            this.name = name;
            this.files = files;
            items = new PackItems(files, vanilla);
            items.seen(seen);
            blocks = new PackBlocks(files, vanilla);
            fonts = new PackFonts(files);
            armor = new PackArmor(files, vanilla);
        }

        List<PackItem> items() {
            List<PackItem> out = new ArrayList<>(items.items);
            out.removeIf(taken::contains);
            return out;
        }

        String space(String id) {
            String space = Ref.space(id);
            return id.isEmpty() || space.equals("minecraft") || space.startsWith("_") || Ref.random(space) || space.length() > SPACE ? name : safe(Namer.clean(space));
        }
    }

    private PackExport() {}

    static String safe(String name) {
        return RESERVED.matcher(name).matches() ? name + "_" : name;
    }

    public static Result run(List<Path> packs, String name, List<Target> targets, Path dir, Function<String, byte[]> game, List<PackSeen.Item> seen) throws IOException {
        Vanilla vanilla = new Vanilla(game);
        try (PackFiles files = PackFiles.open(packs, vanilla)) {
            Pack p = new Pack(name, files, vanilla, seen);
            claim(p);
            prepare(p, vanilla);
            name(p);
            List<Output> outputs = new ArrayList<>();
            Exception error = null;
            for (Target t : targets) {
                List<String> folders = t == Target.NEXO ? NEXO : ITEMSADDER;
                try {
                    for (String sub : folders) clear(dir.resolve(sub));
                    outputs.add(t == Target.NEXO ? NexoExport.write(p, dir, vanilla) : ItemsAdderExport.write(p, dir, vanilla));
                } catch (IOException | RuntimeException e) {
                    String reason = e instanceof FileSystemException || e.getMessage() == null ? "could not write the files" : e.getMessage();
                    error = new IOException(reason, e);
                    outputs.add(new Output(t).fail(reason));
                    for (String sub : folders) clear(dir.resolve(sub));
                }
            }
            if (error != null && outputs.stream().allMatch(o -> o.error != null)) throw (IOException) error;
            return new Result(outputs, p.items().size(), (targets.contains(Target.NEXO) ? p.fonts.nexo : p.fonts.itemsAdder).size(), p.blocks.blocks.size(), error);
        }
    }

    static void leftOut(Pack p, Notes notes) {
        if (p.items.rare > 0) notes.add(count(p.items.rare, "old style model") + " with rare conditions had to be left out");
        if (!p.files.broken.isEmpty()) notes.add(count(p.files.broken.size(), "file") + " had to be left out, broken or too big");
    }

    private static void claim(Pack p) {
        Set<String> numbers = new HashSet<>(), definitions = new HashSet<>();
        for (PackItem i : p.items.items) {
            String key = i.base == null ? "" : i.material + "|" + i.cmd;
            String own = i.definition.isEmpty() ? "" : i.definition + "|" + (i.base == null ? i.cmd : Cmd.NONE);
            boolean first = key.isEmpty() || numbers.add(key);
            if (!own.isEmpty()) first &= definitions.add(own);
            if (!first) p.taken.add(i);
        }
    }

    private static void prepare(Pack p, Vanilla vanilla) {
        Map<String, List<PackItem>> plain = new HashMap<>();
        for (PackItem i : p.items()) if (i.look.shape == Look.Shape.PLAIN) plain.computeIfAbsent(i.look.model, k -> new ArrayList<>()).add(i);
        for (PackBlocks.Block b : p.blocks.blocks) {
            PackItem item = item(plain.get(b.model));
            for (PackBlocks.Turn t : b.looks) if (item == null) item = item(plain.get(t.model()));
            if (item == null) {
                item = new PackItem(new Look(Json.model(b.model)));
                item.material = "paper";
                p.items.items.add(item);
            }
            item.block = b;
        }
        p.armor.match(p.items());
        for (PackItem i : p.items()) {
            if (!i.material.isEmpty()) continue;
            i.material = Guess.material(i, vanilla);
            i.guessed = true;
            p.guessed++;
        }
    }

    private static PackItem item(List<PackItem> same) {
        PackItem out = null;
        if (same != null) for (PackItem i : same) if (i.block == null && (out == null || out.cmd.none() && !i.cmd.none())) out = i;
        return out;
    }

    private static void name(Pack p) {
        Set<String> definitions = new HashSet<>();
        for (String path : p.files.effective.keySet()) if (path.startsWith("assets/nexo/items/")) definitions.add(Ref.id(path, "items", ".json"));
        Namer<PackItem> items = new Namer<>((i, id) -> !PackItems.SAMPLES.contains(id) && (i.definition.equals("nexo:" + id) || !definitions.contains("nexo:" + id)), (i, id) -> i.id = id);
        Namer<PackFonts.Glyph> glyphs = new Namer<>((g, id) -> true, (g, id) -> g.id = id);
        Map<PackItem, List<String>> sorted = new LinkedHashMap<>();
        for (PackItem i : p.items()) {
            String source = i.definition.isEmpty() ? i.look.model : i.definition;
            String end = i.base == null && !i.cmd.none() ? "_" + i.cmd.label() : "";
            String fallback = i.cmd.none() ? p.space(source) + "_item" : i.material + "_" + i.cmd.label();
            sorted.put(i, Namer.levels(source, end, fallback));
            i.space = p.space(source);
        }
        items.name(sorted);
        Notes ignored = new Notes();
        for (PackItem i : p.items()) {
            String source = i.definition.isEmpty() ? i.look.model : i.definition, last = Ref.last(Ref.path(source));
            String seen = i.seen == null ? "" : MiniMessageWriter.write(StyledText.of(i.seen), ignored);
            if (seen.endsWith(RESET)) seen = seen.substring(0, seen.length() - RESET.length());
            i.name = !seen.isBlank() && seen.length() <= NAME ? seen : Namer.title(Namer.weak(last) || !i.cmd.none() && i.base == null ? i.id : last);
        }
        Map<PackFonts.Glyph, List<String>> chars = new LinkedHashMap<>();
        for (List<PackFonts.Glyph> list : List.of(p.fonts.nexo, p.fonts.itemsAdder)) {
            for (PackFonts.Glyph g : list) {
                chars.put(g, Namer.levels(g.source, "", "glyph_" + g.code()));
                g.space = p.space(g.source);
            }
        }
        glyphs.name(chars);
        for (PackFonts.Glyph g : chars.keySet()) if (g.image != null) g.texture = p.name + ":glyph/" + g.id;
    }

    static Map<String, Map<String, Object>> group(Map<String, Map<String, Object>> groups, String space, String id, Object value) {
        groups.computeIfAbsent(space, k -> new TreeMap<>()).put(id, value);
        return groups;
    }

    static String count(int n, String what) {
        return n + " " + what + (n == 1 ? "" : "s");
    }

    static JsonObject sounds(JsonObject root) {
        JsonObject out = new JsonObject();
        for (String event : root.keySet()) {
            JsonObject o = Json.child(root, event);
            boolean muted = (event.startsWith("block.wood.") || event.startsWith("block.stone.")) && Json.flag(o, "replace", false) && Json.list(o, "sounds").isEmpty();
            if (!muted) out.add(event, root.get(event));
        }
        return out.size() == root.size() ? root : out;
    }

    static JsonObject legacy(JsonObject model, Set<Integer> known, JsonObject vanilla, PackFiles files) {
        JsonArray left = new JsonArray();
        JsonArray overrides = Json.list(model, "overrides");
        boolean numbers = false;
        for (JsonElement e : overrides) {
            JsonObject when = e instanceof JsonObject o ? Json.child(o, "predicate") : null;
            int n = Legacy.number(when);
            if (n != 0 ? known == null || known.contains(n) : Legacy.always(when)) continue;
            left.add(e);
            numbers |= n != 0 || e instanceof JsonObject o && files.has(Ref.file(Json.text(o, "model"), "models", ".json"));
        }
        if (left.size() == overrides.size()) return model;
        JsonObject bare = Json.with(model, "overrides", null);
        if (numbers) return Json.with(bare, "overrides", left);
        return vanilla != null && Json.norm(bare).equals(Json.norm(Json.with(vanilla, "overrides", null))) ? null : bare;
    }

    static void clear(Path dir) throws IOException {
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)) return;
        Files.walkFileTree(dir, new SimpleFileVisitor<>() {
            @Override
            public FileVisitResult visitFile(Path file, BasicFileAttributes attrs) throws IOException {
                Files.delete(file);
                return FileVisitResult.CONTINUE;
            }

            @Override
            public FileVisitResult postVisitDirectory(Path d, IOException e) throws IOException {
                Files.delete(d);
                return FileVisitResult.CONTINUE;
            }
        });
    }

    static void config(Output out, Path dir, String path, Map<String, Object> root) throws IOException {
        Path file = dir.resolve(path);
        Files.createDirectories(file.getParent());
        Files.write(file, Yaml.write(root).getBytes(StandardCharsets.UTF_8));
        out.files.put(path, "");
    }

    static Object chars(List<String> rows) {
        List<Object> out = new ArrayList<>();
        for (String row : rows) {
            StringBuilder sb = new StringBuilder("\"");
            for (char c : row.toCharArray()) sb.append(String.format("\\u%04X", (int) c));
            out.add(new Yaml.Raw(sb.append('"').toString()));
        }
        return out.size() == 1 ? out.getFirst() : out;
    }
}
