package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ItemsAdderExport {
    private static final long MAX = 2L << 30;
    private static final String INTERNAL = "assets/_iainternal/", SHADERS = "assets/minecraft/shaders/", ATLASES = "assets/minecraft/atlases/";
    private static final Pattern INSIDE = Pattern.compile("_iainternal:([a-z0-9/._-]+)"), SHIPPED = Pattern.compile(".*/" + PackItems.ICONS + "\\.(json|png)");
    private static final Pattern STRAY = Pattern.compile("assets/[^/]+/(?!(models|items|textures|blockstates|equipment|font|lang|atlases|particles|sounds|texts|post_effect|waypoint_style)/).+/shaders/.+\\.(vsh|fsh|glsl|json)");
    private static final Pattern REFUSED = Pattern.compile(".*_bed|test_block|waxed_.*(copper_(bars|chain|chest|golem_statue|lantern)|lightning_rod)|(resin_brick|(polished_)?(cinnabar|sulfur)(_brick)?)_wall");
    private static final Pattern PICKY = Pattern.compile(".*_bed|golden_dandelion|(purpur|quartz)_pillar|potent_sulfur|((chiseled|polished)_)?(cinnabar|sulfur)(_brick)?(s|_slab|_stairs|_wall)?");
    private static final Pattern DATED = Pattern.compile(".*_spawn_egg|breeze_rod|wolf_armor");
    private static final Pattern OLDER = Pattern.compile("\"(?:parent|model|base)\"\\s*:\\s*\"(?:minecraft:)?(item/[a-z0-9_]+)\"");
    private static final Set<String> WORN = Set.of("HEAD", "CHEST", "LEGS", "FEET");
    private static final String FLAT = "minecraft:item/generated";
    private static final int DEPTH = 64;
    private static final char FIRST = 0xE000, LAST = 0xE01A;

    private final PackExport.Pack pack;
    private final PackFiles files;
    private final Vanilla vanilla;
    private final Map<String, byte[]> own = new TreeMap<>();
    private final Set<String> gone = new HashSet<>(), used = new HashSet<>(), mute = new TreeSet<>();
    private final Map<String, String> suits = new HashMap<>();
    private final Map<String, Map<String, Object>> items = new TreeMap<>(), images = new TreeMap<>(), equipments = new TreeMap<>();
    private int numberless, lost, wires, unnamed, plain, swapped;

    private ItemsAdderExport(PackExport.Pack pack, Vanilla vanilla) {
        this.pack = pack;
        this.files = pack.files;
        this.vanilla = vanilla;
    }

    static Output write(PackExport.Pack p, Path dir, Vanilla vanilla) throws IOException {
        Output out = new Output(Target.ITEMSADDER);
        ItemsAdderExport e = new ItemsAdderExport(p, vanilla);
        for (PackItem i : p.items()) e.used.add(e.material(i));
        e.suits();
        e.bases();
        e.dated();
        for (PackItem i : p.items()) PackExport.group(e.items, i.space, i.id, e.item(i));
        e.glyphs();
        e.rest();
        e.configs(out, dir);
        e.files(out, dir);
        int fonts = (int) p.fonts.nexo.stream().filter(g -> !g.font.equals(PackFonts.DEFAULT)).count();
        if (p.guessed > 0) out.notes.add(PackExport.count(p.guessed, "item") + " had no known base item, so a fitting one or paper is set");
        if (e.swapped > 0) out.notes.add(PackExport.count(e.swapped, "item") + " got paper as the base item, ItemsAdder can't handle beds and some newer blocks");
        if (e.numberless > 0) out.notes.add(PackExport.count(e.numberless, "item") + " got the model set directly, without a custom model data number");
        if (e.lost > 0) out.notes.add(PackExport.count(e.lost, "vanilla item") + " with a changed look will look normal, ItemsAdder overwrites that part of the pack");
        long shared = p.fonts.itemsAdder.stream().map(g -> g.rows.getFirst().charAt(0)).filter(c -> c >= FIRST && c <= LAST).count();
        if (shared > 0) out.notes.add(PackExport.count((int) shared, "glyph") + " may clash with ItemsAdder's own images. Start the server once, delete the _iainternal lines in storage/font_images_unicode_cache.yml and restart");
        if (e.wires > 0) out.notes.add("Turn on blocks.custom.wire in ItemsAdder's config for " + PackExport.count(e.wires, "tripwire block"));
        if (fonts > 0) out.notes.add(PackExport.count(fonts, "glyph") + " from other fonts stayed only in the pack, ItemsAdder has glyphs for the chat font only");
        if (p.fonts.sheets > 0) out.notes.add(PackExport.count(p.fonts.sheets, "image") + " with many glyphs in one file stayed only in the pack, ItemsAdder takes one image per glyph");
        if (p.items.bones > 0) out.notes.add(PackExport.count(p.items.bones, "mob model part") + " stayed only in the pack, not in the configs");
        if (!e.mute.isEmpty()) out.notes.add("Mob model parts on " + String.join(", ", e.mute) + " won't show, ItemsAdder can't handle custom looks there");
        if (p.items.samples > 0) out.notes.add("Nexo's own sample items are left out");
        if (!p.files.overlays.isEmpty()) out.notes.add("The pack is made for your game version only");
        if (e.unnamed > 0) out.notes.add(PackExport.count(e.unnamed, "file") + " had to be left out, Windows can't store such names");
        PackExport.leftOut(p, out.notes);
        return out;
    }

    private void suits() {
        Set<String> used = new HashSet<>();
        for (PackArmor.Suit s : pack.armor.suits.values()) {
            String upper = s.plain.get("humanoid"), lower = s.plain.get("humanoid_leggings");
            boolean whole = s.layers.contains("humanoid") == (upper != null) && s.layers.contains("humanoid_leggings") == (lower != null);
            if (!s.used || !whole || upper == null && lower == null || s.layers.contains("wings")) continue;
            boolean more = s.layers.size() > (upper == null || lower == null ? 1 : 2);
            String space = pack.space(s.id), name = Namer.clean(Ref.last(Ref.path(s.id))) + (more ? "_armor" : ""), id = name;
            for (int n = 2; !used.add(space + ":" + id); n++) id = name + "_" + n;
            Map<String, Object> m = Yaml.map();
            m.put("type", "armor");
            m.put("layer_1", upper == null ? lower : upper);
            m.put("layer_2", lower == null ? upper : lower);
            PackExport.group(equipments, space, id, m);
            suits.put(s.id, space + ":" + id);
            if (!more) gone.add(s.path);
        }
    }

    private void bases() throws IOException {
        for (String path : files.effective.keySet()) {
            String id = Ref.id(path, "items", ".json"), item = id == null ? "" : Ref.path(id);
            if (id != null && Ref.space(id).equals("minecraft") && vanilla.item(item) && !pack.items.bases.containsKey(item)) base(item, files.json(path), null);
        }
        for (PackItems.Base b : pack.items.bases.values()) base(b.item, b.root, b);
    }

    private void base(String item, JsonObject root, PackItems.Base b) throws IOException {
        String path = "assets/minecraft/items/" + item + ".json", old = "assets/minecraft/models/item/" + item + ".json";
        JsonObject idle = pack.items.idle(root), have = files.json(old), left = have == null || b == null ? have : PackExport.legacy(have, null, vanilla.json(old), files);
        Look look = new Look(idle);
        JsonArray rest = b == null ? new JsonArray() : parts(b);
        boolean changed = idle != null && !pack.items.usual(item, idle), more = !rest.isEmpty(), taken = used.contains(item), picky = PICKY.matcher(item).matches();
        boolean easy = vanilla.flat(item) && (taken || !more || picky) && (!changed || look.shape == Look.Shape.PLAIN && (taken || !vanilla.trimmed(item))
            && pack.items.fits(look, vanilla.worn(item)) && !under(look.model, "minecraft:item/" + item));
        if (easy) {
            gone.add(path);
            if (changed) {
                left = new JsonObject();
                left.addProperty("parent", look.model);
            }
            if (more) left = Json.with(left == null ? vanilla.json(old) : left, "overrides", rest);
        } else if (picky ? changed && look.models.stream().noneMatch(this::game) : changed || more && !taken) {
            own.put(path, Json.bytes(Json.with(root, "model", split(more && !picky ? Json.child(root, "model") : idle))));
            if (taken) lost++;
        } else {
            gone.add(path);
            if (changed) lost++;
            if (picky && more && b.bones) mute.add(item);
        }
        if (have != null && left == null) gone.add(old);
        else if (left != have) own.put(old, Json.bytes(left));
    }

    private void dated() {
        for (String item : used) {
            String path = "assets/minecraft/models/item/" + item + ".json";
            JsonObject now = DATED.matcher(item).matches() ? vanilla.json(path) : null;
            if (now != null && (gone.remove(path) || !files.has(path) && !own.containsKey(path))) own.put(path, Json.bytes(now));
        }
    }

    private boolean under(String model, String root) throws IOException {
        for (int depth = 0; depth < DEPTH && !model.isEmpty(); depth++) {
            if (model.equals(root)) return true;
            model = Ref.full(Json.text(parent(model), "parent"));
        }
        return false;
    }

    private JsonObject parent(String model) throws IOException {
        JsonObject o = files.json(Ref.file(model, "models", ".json"));
        return o != null ? o : vanilla.json(Ref.file(model, "models", ".json"));
    }

    private JsonArray parts(PackItems.Base b) throws IOException {
        Set<Integer> numbers = new HashSet<>();
        for (PackItem i : b.items) if (!pack.taken.contains(i) && numbered(i)) numbers.add(i.cmd.whole());
        JsonArray out = new JsonArray();
        for (Choice.Leaf l : pack.items.leaves(b)) {
            Integer number = l.cmd().whole();
            String model = new Look(l.look()).model;
            if (number == null || number <= 0 || model.isEmpty() || PackItems.helper(model) || game(model) && !under(model, FLAT) || !numbers.add(number)) continue;
            JsonObject when = new JsonObject(), one = new JsonObject();
            when.addProperty("custom_model_data", number);
            one.add("predicate", when);
            one.addProperty("model", game(model) ? child(pack.name + ":game/" + Ref.path(model), model) : model);
            out.add(one);
        }
        return out;
    }

    private JsonElement split(JsonObject model) throws IOException {
        return new Look(model).models.stream().allMatch(this::game) ? model : split(model, this::game, 0);
    }

    private JsonElement split(JsonElement e, Predicate<String> which, int depth) throws IOException {
        if (depth > DEPTH) return e;
        if (e instanceof JsonArray a) {
            JsonArray out = new JsonArray();
            for (JsonElement x : a) out.add(split(x, which, depth + 1));
            return out;
        }
        if (!(e instanceof JsonObject o)) return e;
        JsonObject out = new JsonObject();
        for (String k : o.keySet()) {
            String model = k.equals("parent") || k.equals("model") || k.equals("base") && Json.type(o).equals("special") ? Ref.full(Json.text(o, k)) : "";
            out.add(k, !model.isEmpty() && which.test(model) ? new JsonPrimitive(child(pack.name + ":game/" + Ref.path(model), model)) : split(o.get(k), which, depth + 1));
        }
        return out;
    }

    private boolean game(String model) {
        return old(model) || vanilla.model(model) && !files.has(Ref.file(model, "models", ".json"));
    }

    private boolean old(String model) {
        return model.startsWith("minecraft:item/") && vanilla.item(Ref.path(model).substring(5)) && !vanilla.model(model) && files.has(Ref.file(model, "models", ".json"));
    }

    private String child(String id, String model) throws IOException {
        JsonObject o = old(model) ? Json.with(files.json(Ref.file(model, "models", ".json")), "overrides", null) : new JsonObject();
        if (o.isEmpty()) o.addProperty("parent", model);
        byte[] b = Json.bytes(o);
        while (files.has(Ref.file(id, "models", ".json")) || !Arrays.equals(own.getOrDefault(Ref.file(id, "models", ".json"), b), b)) id += "_look";
        own.put(Ref.file(id, "models", ".json"), b);
        return id;
    }

    private static boolean refused(PackItem i) {
        return REFUSED.matcher(i.material).matches();
    }

    private String material(PackItem i) {
        return refused(i) || i.block != null && !vanilla.simple(i.material) ? "paper" : i.material;
    }

    private boolean numbered(PackItem i) throws IOException {
        Integer number = i.cmd.whole();
        if (i.base == null || refused(i) || number == null || number <= 0 || !files.has(Ref.file(i.look.model, "models", ".json"))) return false;
        return i.look.shape == Look.Shape.PLAIN ? vanilla.flat(i.material) && (i.block != null || fits(i)) : shaped(i) && suffixed(i);
    }

    private Map<String, Object> item(PackItem i) throws IOException {
        Map<String, Object> out = Yaml.map();
        out.put("display_name", i.name);
        if (refused(i)) swapped++;
        if (numbered(i)) {
            Map<String, Object> resource = Yaml.map();
            resource.put("generate", false);
            resource.put("material", i.material.toUpperCase(Locale.ROOT));
            resource.put("model_path", model(i, i.look.model));
            resource.put("model_id", i.cmd.whole());
            out.put("resource", resource);
        } else {
            Map<String, Object> look = look(i);
            out.put("material", material(i).toUpperCase(Locale.ROOT));
            if (look == null) {
                out.put("item_model", definition(i));
            } else {
                if (!i.flag("hand_animation_on_swap", true)) look.put("hand_animation_on_swap", false);
                if (i.flag("oversized_in_gui", false)) look.put("oversized_in_gui", true);
                out.put("graphics", look);
                if (i.definition.contains(":ia_auto/")) gone.add(Ref.file(i.definition, "items", ".json"));
            }
            if (!i.cmd.none()) numberless++;
        }
        PackArmor.Suit suit = i.asset.isEmpty() ? null : pack.armor.suits.get(i.asset);
        if (suits.containsKey(i.asset) && WORN.contains(i.slot)) {
            Map<String, Object> worn = Yaml.map();
            worn.put("id", suits.get(i.asset));
            worn.put("slot", i.slot);
            out.put("equipment", worn);
        } else if (suit != null && suit.whole() && suit.layers.equals(Set.of("wings")) && i.material.equals("elytra")) {
            out.put("elytra", Map.of("wings_texture", suit.plain.get("wings")));
        } else if (suit != null) {
            out.put("nbt", "{components:{\"minecraft:equippable\":{\"slot\":\"" + i.slot.toLowerCase(Locale.ROOT) + "\",\"asset_id\":\"" + suit.id + "\"}}}");
        }
        if (i.block != null) {
            Map<String, Object> placed = Yaml.map(), block = Yaml.map(), looks = Yaml.map();
            placed.put("type", i.block.kind.itemsAdder);
            if (!i.block.turned.isEmpty()) placed.put("directional_mode", i.block.turned);
            for (PackBlocks.Turn t : i.block.looks) looks.put("variant_" + (looks.size() + 1), t.yaml());
            if (!looks.isEmpty()) placed.put("custom_variants", looks);
            block.put("placed_model", placed);
            if (!looks.isEmpty()) block.put("custom_variants", looks);
            out.put("behaviours", Map.of("block", block));
            if (i.block.kind == PackBlocks.Kind.WIRE) wires++;
        }
        return out;
    }

    private String model(PackItem i, String model) throws IOException {
        String id = Ref.space(model).equals(PackItems.INTERNAL) || old(model) ? child(i.space + ":item/" + Ref.last(Ref.path(model)), model) : model;
        return Ref.space(id).equals(i.space) ? Ref.path(id) : id;
    }

    private Map<String, Object> look(PackItem i) throws IOException {
        Look l = i.look;
        Map<String, Object> out = Yaml.map(), models = Yaml.map();
        boolean ours = l.models.stream().allMatch(m -> !Ref.space(m).equals("minecraft") && files.has(Ref.file(m, "models", ".json")));
        if (l.shape == Look.Shape.PLAIN && (i.block != null || ours && vanilla.simple(i.material) && fits(i))) {
            out.put("model", model(i, ours ? l.model : child(i.space + ":block/" + i.id, l.model)));
            return out;
        }
        if (!ours || !shaped(i) || i.material.equals("shield")) return null;
        models.put("normal", model(i, l.model));
        for (int n = 0; n < l.pull.size(); n++) models.put("pulling_" + n, model(i, l.pull.get(n)));
        if (!l.rocket.isEmpty()) models.put("rocket", model(i, l.rocket));
        if (!l.arrow.isEmpty()) models.put("arrow", model(i, l.arrow));
        if (l.shape == Look.Shape.CAST) models.put("cast", model(i, l.active));
        if (l.shape == Look.Shape.USE) models.put("throwing", model(i, l.active));
        out.put("models", models);
        return out;
    }

    private boolean shaped(PackItem i) throws IOException {
        Look l = i.look;
        return fits(i) && switch (l.shape) {
            case BOW -> i.material.equals("bow") && pull(l);
            case CROSSBOW -> i.material.equals("crossbow") && pull(l) && !l.arrow.isEmpty() && !l.rocket.isEmpty();
            case CAST -> i.material.equals("fishing_rod");
            case USE -> i.material.equals("shield") || i.material.equals("trident");
            default -> false;
        };
    }

    private boolean fits(PackItem i) throws IOException {
        return pack.items.fits(i, vanilla.worn(i.material));
    }

    private static boolean pull(Look l) {
        int n = l.at.length;
        for (int i = 1; i < n; i++) if (Math.abs(l.at[i] - (double) i / n) > (n == 3 ? 0.35 : 0.1)) return false;
        return n > 0;
    }

    private static boolean suffixed(PackItem i) {
        String m = i.look.model;
        return switch (i.look.shape) {
            case BOW -> i.look.pull.equals(List.of(m + "_0", m + "_1", m + "_2"));
            case CAST -> i.look.active.equals(m + "_cast");
            case USE -> i.material.equals("shield") && i.look.active.equals(m + "_blocking");
            default -> false;
        };
    }

    private String definition(PackItem i) {
        if (!i.definition.isEmpty() && (i.base != null || i.cmd.none()) && !Ref.space(i.definition).equals(PackItems.INTERNAL)) return i.definition;
        String id = i.space + ":" + i.id;
        while (files.has(Ref.file(id, "items", ".json")) || own.containsKey(Ref.file(id, "items", ".json"))) id += "_look";
        JsonObject root = new JsonObject();
        root.add("model", i.look.json);
        for (String key : List.of("hand_animation_on_swap", "oversized_in_gui")) if (i.root != null && i.root.has(key)) root.add(key, i.root.get(key));
        own.put(Ref.file(id, "items", ".json"), Json.bytes(root));
        return id;
    }

    private void glyphs() {
        for (PackFonts.Glyph g : pack.fonts.itemsAdder) {
            Map<String, Object> m = Yaml.map();
            m.put("path", Ref.space(g.texture).equals(g.space) ? Ref.path(g.texture) : g.texture);
            m.put("symbol", PackExport.chars(g.rows));
            m.put("scale_ratio", g.height);
            m.put("y_position", g.ascent);
            if (g.image != null) own.put(Ref.file(g.texture, "textures", ".png"), g.image);
            PackExport.group(images, g.space, g.id, m);
        }
        for (var f : pack.fonts.itemsAdderFonts.entrySet()) {
            if (PackFonts.empty(f.getValue())) gone.add(f.getKey());
            else own.put(f.getKey(), Json.bytes(f.getValue()));
        }
    }

    private void rest() throws IOException {
        for (PackBlocks.Kind kind : PackBlocks.Kind.values()) {
            JsonObject have = files.json(kind.path), left = have == null ? null : pack.blocks.strip(kind, have);
            if (have != null && left == null) gone.add(kind.path);
            else if (left != have) own.put(kind.path, Json.bytes(left));
        }
        String path = "assets/minecraft/sounds.json";
        JsonObject have = files.json(path), left = have == null ? null : PackExport.sounds(have);
        if (left != null && left.isEmpty()) gone.add(path);
        else if (left != have) own.put(path, Json.bytes(left));
    }

    private void configs(Output out, Path dir) throws IOException {
        config(out, dir, "items", items);
        config(out, dir, "font_images", images);
        config(out, dir, "equipments", equipments);
    }

    private void config(Output out, Path dir, String kind, Map<String, Map<String, Object>> groups) throws IOException {
        for (var g : groups.entrySet()) {
            Map<String, Object> root = Yaml.map();
            root.put("info", Map.of("namespace", g.getKey()));
            root.put(kind, g.getValue());
            PackExport.config(out, dir, "ItemsAdder/contents/" + pack.name + "/configs/" + g.getKey() + "_" + kind + ".yml", root);
        }
    }

    private static boolean shader(Set<String> paths, String name) {
        return paths.contains(SHADERS + "core/" + name + ".vsh") || paths.contains(SHADERS + "core/" + name + ".fsh");
    }

    private static String stem(String path) {
        return path.substring(0, path.lastIndexOf('.'));
    }

    private void files(Output out, Path dir) throws IOException {
        String name = "ItemsAdder/contents/" + pack.name + "/resourcepack";
        Path root = dir.resolve(name).toAbsolutePath();
        Set<String> made = new HashSet<>();
        for (String layer : files.overlays) {
            if (!ours(layer)) continue;
            for (String path : files.paths(layer)) if (path.startsWith(SHADERS)) made.add(stem(path));
        }
        Set<String> paths = new TreeSet<>(files.effective.keySet());
        paths.addAll(own.keySet());
        paths.removeAll(gone);
        paths.removeIf(p -> STRAY.matcher(p).matches() || files.itemsAdder && (p.startsWith(INTERNAL) || p.startsWith(SHADERS) && made.contains(stem(p))));
        if (shader(paths, "text")) out.notes.add("Turn off text_effects in ItemsAdder's config, or it replaces the text shader of this pack");
        if (shader(paths, "entity")) out.notes.add("Turn off custom_armors_shaders_legacy.vanilla.generate_shader.1_21_5_plus in ItemsAdder's config, or it replaces the entity shader of this pack");
        Map<String, List<String>> inside = new HashMap<>();
        if (files.itemsAdder) {
            for (String p : files.effective.keySet()) if (p.startsWith(INTERNAL) && !SHIPPED.matcher(p).matches()) inside.computeIfAbsent(inside(p), k -> new ArrayList<>()).add(p);
        }
        Set<String> known = new HashSet<>(files.effective.keySet());
        known.addAll(own.keySet());
        boolean older = paths.removeIf(p -> p.startsWith("assets/minecraft/models/item/") && old(Ref.id(p, "models", ".json")));
        Deque<String> todo = new ArrayDeque<>(paths);
        Set<Path> folders = new HashSet<>();
        long size = 0;
        while (!todo.isEmpty()) {
            String path = todo.poll();
            byte[] b = own.get(path);
            if (b == null) {
                String layer = files.layer(path, l -> ours(l) && (path.startsWith(ATLASES) || path.startsWith(SHADERS)));
                b = layer == null ? null : files.bytes(layer, path);
            }
            if (b == null) continue;
            if (older && path.endsWith(".json") && OLDER.matcher(new String(b, StandardCharsets.UTF_8)).results().anyMatch(m -> old("minecraft:" + m.group(1)))) {
                b = Json.bytes(split(Json.parse(b), this::old, 0));
                for (String p : own.keySet()) if (known.add(p)) todo.add(p);
            }
            if (!inside.isEmpty() && path.endsWith(".json")) {
                Matcher m = INSIDE.matcher(new String(b, StandardCharsets.UTF_8));
                while (m.find()) {
                    List<String> more = inside.remove(m.group(1).endsWith(".png") ? stem(m.group(1)) : m.group(1));
                    if (more != null) todo.addAll(more);
                }
            }
            b = lit(path, b);
            if (reserved(path, paths)) {
                unnamed++;
                continue;
            }
            if ((size += b.length) > MAX) throw new IOException("the pack is too big");
            Path file = root.resolve(path);
            if (folders.add(file.getParent())) Files.createDirectories(file.getParent());
            Files.write(file, b);
            plain++;
        }
        if (plain > 0) out.files.put(name, "");
    }

    private byte[] lit(String path, byte[] b) throws IOException {
        String id = Ref.id(path, "models", ".json");
        JsonObject o = id == null || !new String(b, StandardCharsets.UTF_8).contains("\"elements\"") ? null : Json.parse(b);
        if (o == null || !o.has("elements") || o.has("gui_light")) return b;
        String light = "";
        JsonObject at = o;
        for (int depth = 0; depth < DEPTH && at != null && light.isEmpty(); depth++) {
            String parent = Ref.full(Json.text(at, "parent"));
            at = parent.isEmpty() ? null : parent(parent);
            light = Json.text(at, "gui_light");
        }
        return Json.bytes(Json.with(o, "gui_light", new JsonPrimitive(light.isEmpty() ? "side" : light)));
    }

    private static boolean ours(String layer) {
        return layer.startsWith("ia_overlay_") || layer.startsWith("ia_item_merge_");
    }

    private static String inside(String path) {
        String rest = path.substring(INTERNAL.length());
        rest = rest.substring(rest.indexOf('/') + 1);
        int cut = rest.lastIndexOf('/') + 1, dot = rest.indexOf('.', cut);
        return dot < 0 ? rest : rest.substring(0, dot);
    }

    private static boolean reserved(String path, Set<String> all) {
        for (String part : path.split("/")) if (part.length() > PackExport.LONG || PackExport.RESERVED.matcher(part).matches()) return true;
        for (int cut = path.indexOf('/'); cut > 0; cut = path.indexOf('/', cut + 1)) if (all.contains(path.substring(0, cut))) return true;
        return false;
    }
}
