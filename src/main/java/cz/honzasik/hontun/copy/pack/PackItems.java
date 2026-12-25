package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import cz.honzasik.hontun.utils.PackSeen;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

final class PackItems {
    static final Set<String> ENGINES = Set.of("modelengine", "bettermodel", "freeminecraftmodels");
    static final Set<String> SAMPLES = Set.of("next_page_icon", "previous_page_icon", "cancel_icon", "directory_icon", "forest_helmet", "forest_chestplate",
        "forest_leggings", "forest_boots", "forest_elytra", "forest_wolf_armor", "forest_llama_armor", "forest_horse_armor", "connectable", "arm_chair",
        "coffee_table", "end_table", "sofa", "storage_chest", "table_lamp", "double_bed", "large_wooden_door", "large_wooden_sliding_door", "forest_axe",
        "forest_hoe", "forest_pickaxe", "forest_shovel", "forest_sword", "forest_shield", "forest_trident");
    private static final Set<String> SAMPLE_FOLDERS = Set.of("connectable", "nexo_tools", "nexo_armor");
    static final String INTERNAL = "_iainternal";
    static final String ICONS = "icon_(left_blue|right_blue|search|cancel|arrow_chest|back_orange|next_orange)";
    private static final Pattern HELPER = Pattern.compile("(item/)?(gui|item_context|entity)/.*|(item/)?ia_auto/(dark_gui_.*|" + ICONS + ")");
    private static final String HAND = "_in_hand", HEAD = "player_head", OUTLINE = "minecraft:block_outline";

    static final class Base {
        final String item;
        final JsonObject root, model;
        final boolean legacy;
        final List<PackItem> items = new ArrayList<>();
        final Set<JsonObject> resets = Collections.newSetFromMap(new IdentityHashMap<>());
        final Set<JsonObject> samples = Collections.newSetFromMap(new IdentityHashMap<>());
        final Set<Integer> known = new HashSet<>();
        String tints = "";
        boolean bones, internal, changed;

        Base(String item, JsonObject root, boolean legacy) {
            this.item = item;
            this.root = root;
            this.model = Choice.flat(Json.child(root, "model"));
            this.legacy = legacy;
        }
    }

    final Map<String, Base> bases = new TreeMap<>();
    final List<PackItem> items = new ArrayList<>();
    int bones, samples, rare;

    private final PackFiles files;
    private final Vanilla vanilla;
    private final Map<String, JsonObject> definitions = new HashMap<>();
    private final Map<String, Deque<PackItem>> own = new HashMap<>();
    private final Map<JsonObject, PackItem> looks = new IdentityHashMap<>();
    private final Set<String> engineModels = new HashSet<>(), sampleLooks = new HashSet<>();
    private final Map<String, Boolean> tinted = new HashMap<>();
    private final Choice choice = new Choice();

    PackItems(PackFiles files, Vanilla vanilla) throws IOException {
        this.files = files;
        this.vanilla = vanilla;
        List<String> materials = new ArrayList<>();
        List<PackItem> free = new ArrayList<>();
        for (String path : files.effective.keySet()) {
            String id = Ref.id(path, "items", ".json");
            if (id == null) continue;
            if (Ref.space(id).equals("minecraft") && vanilla.item(Ref.path(id))) materials.add(path);
            else own(id, files.json(path), free);
        }
        for (PackItem i : free) own.computeIfAbsent(i.look.key(), k -> new ArrayDeque<>()).add(i);
        for (String path : materials) base(Ref.path(Ref.id(path, "items", ".json")), files.json(path), false, null);
        Set<String> old = new TreeSet<>();
        for (String path : files.effective.keySet()) {
            String id = Ref.id(path, "models/item", ".json");
            if (id == null || !Ref.space(id).equals("minecraft")) continue;
            String item = held(Ref.path(id));
            if (vanilla.item(item) && !files.has("assets/minecraft/items/" + item + ".json")) old.add(item);
        }
        for (String item : old) {
            JsonArray overrides = new JsonArray();
            for (String end : List.of(HAND, "")) overrides.addAll(Json.list(files.json("assets/minecraft/models/item/" + item + end + ".json"), "overrides"));
            Legacy legacy = new Legacy(item, overrides, files, vanilla);
            rare += legacy.rare;
            if (legacy.root != null) base(item, legacy.root, true, null);
        }
        for (PackItem i : free) if (looks.get(i.node) == i) items.add(i);
        Set<String> have = new HashSet<>();
        if (!files.covered.isEmpty()) for (PackItem i : items) have.add(i.look.key());
        for (var e : files.covered) {
            String id = Ref.id(e.getKey(), "items", ".json"), item = held(Ref.last(e.getKey()).replace(".json", ""));
            if (!vanilla.item(item)) continue;
            JsonObject root = id != null ? e.getValue() : new Legacy(item, Json.list(e.getValue(), "overrides"), files, vanilla).root;
            if (root != null) base(item, root, id == null, have);
        }
    }

    private static String held(String name) {
        return name.endsWith(HAND) ? name.substring(0, name.length() - HAND.length()) : name;
    }

    private static boolean sample(String id) {
        if (!Ref.space(id).equals("nexo")) return false;
        String path = Ref.path(id);
        int cut = path.indexOf('/');
        return SAMPLES.contains(Ref.last(path)) || cut > 0 && SAMPLE_FOLDERS.contains(path.substring(0, cut));
    }

    private boolean engine(Look look) {
        if (look.models.isEmpty()) return false;
        for (String m : look.models) if (!ENGINES.contains(Ref.space(m)) && !engineModels.contains(m)) return false;
        return true;
    }

    private static boolean internal(Look look) {
        for (String m : look.models) if (helper(m)) return true;
        return false;
    }

    static boolean helper(String id) {
        return Ref.space(id).equals(INTERNAL) && HELPER.matcher(Ref.path(id)).matches();
    }

    private void own(String id, JsonObject root, List<PackItem> free) {
        JsonObject model = Json.child(root, "model");
        if (model == null || helper(id) || files.itemsAdder && id.equals(OUTLINE)) return;
        if (ENGINES.contains(Ref.space(id))) {
            engineModels.addAll(new Look(model).models);
            return;
        }
        definitions.put(id, model);
        List<Choice.Leaf> leaves = choice.leaves(model);
        String rest = "";
        for (Choice.Leaf l : leaves) if (l.cmd().none()) rest = Json.norm(l.look());
        for (Choice.Leaf l : leaves) {
            Look look = new Look(l.look());
            if (look.empty() || internal(look) || !l.cmd().none() && look.norm.equals(rest) || copy(look)) continue;
            if (sample(id)) {
                sampleLooks.add(look.key());
                samples++;
                continue;
            }
            if (engine(look)) {
                bones++;
                continue;
            }
            PackItem i = new PackItem(look);
            i.definition = id;
            i.cmd = l.cmd();
            i.root = root;
            free.add(i);
            look(i, l);
        }
    }

    private void look(PackItem i, Choice.Leaf l) {
        i.node = l.node() == null ? l.look() : l.node();
        looks.put(i.node, i);
    }

    private boolean copy(Look look) {
        if (look.shape != Look.Shape.PLAIN || files.has(Ref.file(look.model, "models", ".json"))) return false;
        String path = Ref.path(look.model);
        return Ref.space(look.model).equals("minecraft") && (path.startsWith("item/") && vanilla.item(path.substring(5)) || path.startsWith("block/") && vanilla.item(path.substring(6)));
    }

    private void base(String item, JsonObject root, boolean legacy, Set<String> have) {
        boolean covered = have != null;
        Base b = new Base(item, root, legacy);
        List<Choice.Leaf> leaves = b.model == null ? List.of() : choice.leaves(b.model);
        if (leaves.stream().allMatch(l -> l.cmd().none())) return;
        if (!covered) bases.put(item, b);
        Set<String> plain = new HashSet<>(), whole = new HashSet<>();
        Map<Cmd, Integer> numbers = new HashMap<>();
        JsonObject idle = choice.pick(b.model, Cmd.NONE);
        JsonObject vanillaModel = Json.child(vanilla.definition(item), "model");
        Look normal = new Look(vanillaModel);
        plain.add(Json.norm(vanillaModel));
        for (Choice.Leaf l : leaves) {
            if (l.cmd().none() || l.node() == idle) {
                plain.add(Json.norm(l.look()));
                if (l.node() != idle) continue;
                Look usual = new Look(l.look());
                b.changed |= !same(item, usual, normal);
                if (usual.shape == Look.Shape.PLAIN) b.tints = usual.tints;
            } else {
                numbers.merge(l.cmd(), 1, Integer::sum);
                if (l.whole()) whole.add(new Look(l.look()).key());
            }
        }
        for (Choice.Leaf l : leaves) {
            if (l.cmd().none() || l.node() == idle) continue;
            Look look = new Look(l.look());
            Integer number = l.cmd().number();
            if (number != null) b.known.add(number);
            boolean usual = look.empty() || plain.contains(look.norm) || original(item, look, normal);
            if (usual || !l.whole() && (whole.contains(look.key()) || same(item, look, normal))) {
                b.resets.add(l.holder());
                Deque<PackItem> twins = usual ? own.remove(look.key()) : null;
                if (twins != null) for (PackItem t : twins) if (t.cmd.none()) looks.remove(t.node);
            } else if (engine(look) && !own.containsKey(look.key())) {
                b.bones = true;
                if (number != null) b.known.remove(number);
                if (!covered) bones++;
            } else if (internal(look)) {
                b.internal = true;
                if (number != null) b.known.remove(number);
            } else if (sampleLooks.contains(look.key()) && !own.containsKey(look.key())) {
                b.samples.add(l.holder());
            } else if (!covered || look.shape != Look.Shape.OTHER && have.add(look.key())) {
                PackItem i = new PackItem(look);
                i.root = root;
                Deque<PackItem> twins = own.get(look.key());
                PackItem twin = twins == null ? null : twins.poll();
                if (twin != null && twin.cmd.none()) {
                    i.definition = twin.definition;
                    i.root = twin.root;
                    looks.put(twin.node, i);
                }
                boolean clash = covered || numbers.get(l.cmd()) > 1 && (look.shape == Look.Shape.PLAIN || !i.definition.isEmpty());
                i.base = clash ? null : b;
                i.cmd = clash ? Cmd.NONE : l.cmd();
                i.holder = l.holder();
                i.material = clash && item.equals(HEAD) ? "paper" : item;
                look(i, l);
                b.items.add(i);
                items.add(i);
            }
        }
    }

    private boolean same(String item, Look look, Look normal) {
        if (look.norm.equals(normal.norm)) return true;
        if (look.dressed(normal) || !look.tints.equals(normal.tints)) return false;
        for (String m : look.models) {
            String path = Ref.path(m);
            boolean own = Ref.space(m).equals("minecraft") && (path.startsWith("item/" + item) || path.startsWith("block/" + item));
            if (!normal.models.contains(m) && (!own || vanilla.model(m) || files.has(Ref.file(m, "models", ".json")))) return false;
        }
        return !look.models.isEmpty();
    }

    private static boolean original(String item, Look look, Look normal) {
        for (String m : look.models) {
            if (!normal.models.contains(m) && !m.equals("minecraft:item/" + item) && !m.equals("minecraft:block/" + item)) return false;
        }
        return !look.models.isEmpty() && look.tints.equals(normal.tints) && !look.dressed(normal);
    }

    void seen(List<PackSeen.Item> list) {
        for (PackSeen.Item s : list) {
            Base b = Ref.space(s.model()).equals("minecraft") ? bases.get(Ref.path(s.model())) : null;
            JsonObject model = b != null ? b.model : definitions.get(s.model());
            PackItem i = model == null ? null : looks.get(choice.pick(model, new Cmd(s.floats(), s.flags(), s.strings())));
            if (i == null) continue;
            Integer number = i.cmd.number();
            if (number != null && (s.floats().isEmpty() || s.floats().getFirst() != number.floatValue())) continue;
            if (i.material.isEmpty()) i.material = Ref.path(s.material());
            if (i.seen == null) i.seen = s.name();
            if (!s.asset().isEmpty()) {
                i.asset = s.asset();
                i.slot = s.slot();
            }
        }
    }

    JsonObject idle(JsonObject root) {
        return choice.pick(Json.child(root, "model"), Cmd.NONE);
    }

    boolean usual(String item, JsonObject look) {
        return same(item, new Look(look), new Look(Json.child(vanilla.definition(item), "model")));
    }

    List<Choice.Leaf> leaves(Base b) {
        return choice.leaves(b.model);
    }

    boolean fits(PackItem i, String tints) throws IOException {
        return i.look.shape != Look.Shape.OTHER && !i.material.equals(HEAD) && fits(i.look, tints);
    }

    boolean fits(Look look, String tints) throws IOException {
        if (look.tints.equals(tints)) return true;
        for (String m : look.models) if (tinted(m)) return false;
        return true;
    }

    private boolean tinted(String id) throws IOException {
        Boolean known = tinted.get(id);
        if (known != null) return known;
        boolean out = false;
        String at = id;
        for (int depth = 0; depth < 32 && !at.isEmpty(); depth++) {
            if (Ref.path(at).startsWith("builtin/")) {
                out = Ref.path(at).equals("builtin/generated");
                break;
            }
            String path = Ref.file(at, "models", ".json");
            JsonObject o = files.has(path) ? files.json(path) : vanilla.json(path);
            if (o == null) break;
            JsonArray parts = Json.list(o, "elements");
            if (!parts.isEmpty()) {
                out = parts.toString().contains("\"tintindex\"") && index(parts);
                break;
            }
            at = Ref.full(Json.text(o, "parent"));
        }
        tinted.put(id, out);
        return out;
    }

    private static boolean index(JsonArray parts) {
        for (JsonElement e : parts) {
            JsonObject faces = e instanceof JsonObject o ? Json.child(o, "faces") : null;
            if (faces == null) continue;
            for (String side : faces.keySet()) if (Json.number(Json.child(faces, side), "tintindex", -1) >= 0) return true;
        }
        return false;
    }
}
