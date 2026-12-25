package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import cz.honzasik.hontun.copy.Yaml;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class PackBlocks {
    private static final int MANY = 8;

    enum Kind {
        NOTE("note_block", "NOTEBLOCK", "REAL_NOTE", "note_block", 3),
        WIRE("tripwire", "STRINGBLOCK", "REAL_WIRE", "tripwire", 7),
        CHORUS("chorus_plant", "CHORUSBLOCK", "REAL_TRANSPARENT", "chorus", 6),
        BROWN("brown_mushroom_block", "NOTEBLOCK", "REAL", "mushroom", 6),
        RED("red_mushroom_block", "NOTEBLOCK", "REAL", "mushroom", 6),
        STEM("mushroom_stem", "NOTEBLOCK", "REAL", "mushroom", 6);

        final String path, nexo, itemsAdder, word;
        final int parts;

        Kind(String file, String nexo, String itemsAdder, String word, int parts) {
            this.path = "assets/minecraft/blockstates/" + file + ".json";
            this.nexo = nexo;
            this.itemsAdder = itemsAdder;
            this.word = word;
            this.parts = parts;
        }
    }

    record Turn(String model, int x, int y, boolean lock, int weight) {
        Map<String, Object> yaml() {
            Map<String, Object> m = Yaml.map();
            m.put("model", model);
            if (weight != 1) m.put("weight", weight);
            if (x != 0) m.put("x", x);
            if (y != 0) m.put("y", y);
            if (lock) m.put("uvlock", true);
            return m;
        }
    }

    static final class Block {
        final Kind kind;
        final String model, turned;
        final List<Turn> looks;

        Block(Kind kind, String model, String turned, List<Turn> looks) {
            this.kind = kind;
            this.model = model;
            this.turned = turned;
            this.looks = looks;
        }
    }

    private record State(String key, List<Turn> looks) {}

    final List<Block> blocks = new ArrayList<>();
    private final Map<Kind, Set<String>> keys = new HashMap<>(), models = new HashMap<>();
    private final Vanilla vanilla;

    PackBlocks(PackFiles files, Vanilla vanilla) throws IOException {
        this.vanilla = vanilla;
        Set<String> mushrooms = new HashSet<>();
        for (Kind kind : Kind.values()) {
            keys.put(kind, new HashSet<>());
            models.put(kind, kind.word.equals("mushroom") ? mushrooms : new HashSet<>());
            if (files.has(PackFiles.BASE, kind.path)) read(kind, files.json(PackFiles.BASE, kind.path));
            if (files.has(kind.path)) read(kind, files.json(kind.path));
        }
    }

    private void read(Kind kind, JsonObject root) {
        JsonObject own = Json.child(root, "variants"), variants = own == null ? new JsonObject() : Json.over(own, new JsonObject());
        for (JsonElement e : Json.list(root, "multipart")) {
            String state = state(kind, e);
            if (!state.isEmpty() && !variants.has(state)) variants.add(state, ((JsonObject) e).get("apply"));
        }
        Map<Object, List<State>> groups = new LinkedHashMap<>();
        for (String key : variants.keySet()) {
            List<Turn> looks = looks(variants.get(key));
            if (looks.isEmpty() || plain(kind, key, looks) || keys.get(kind).contains(key(key))) continue;
            groups.computeIfAbsent(looks.size() == 1 ? looks.getFirst().model() : looks, k -> new ArrayList<>()).add(new State(key(key), looks));
        }
        for (List<State> states : groups.values()) {
            if (states.size() > MANY || states.getFirst().key().isEmpty()) continue;
            for (State s : states) keys.get(kind).add(s.key());
            List<Turn> looks = states.getFirst().looks();
            Turn first = looks.getFirst();
            if (looks.size() == 1 && !models.get(kind).add(first.model())) continue;
            boolean turns = states.stream().map(State::looks).distinct().count() == states.size();
            String mode = !turns ? "" : switch (states.size()) {
                case 3 -> "LOG";
                case 4 -> "FURNACE";
                case 6 -> "DROPPER";
                default -> "";
            };
            boolean still = !mode.isEmpty() || looks.size() == 1 && first.x() == 0 && first.y() == 0;
            blocks.add(new Block(kind, first.model(), mode, still ? List.of() : looks));
        }
    }

    private static List<Turn> looks(JsonElement e) {
        List<Turn> out = new ArrayList<>();
        JsonArray all = e instanceof JsonArray a ? a : new JsonArray();
        if (e instanceof JsonObject) all.add(e);
        for (JsonElement x : all) {
            String model = x instanceof JsonObject o ? Ref.full(Json.text(o, "model")) : "";
            if (model.isEmpty()) continue;
            JsonObject o = (JsonObject) x;
            out.add(new Turn(model, (int) Json.number(o, "x", 0), (int) Json.number(o, "y", 0), Json.flag(o, "uvlock", false), (int) Json.number(o, "weight", 1)));
        }
        return out;
    }

    private boolean plain(Kind kind, String key, List<Turn> looks) {
        for (Turn t : looks) if (!plain(kind, key, t.model())) return false;
        return true;
    }

    private static String key(String key) {
        String[] parts = key.split(",");
        Arrays.sort(parts);
        return String.join(",", parts);
    }

    private static String state(Kind kind, JsonElement part) {
        JsonObject when = part instanceof JsonObject o ? Json.child(o, "when") : null;
        if (when == null || when.size() != kind.parts) return "";
        List<String> out = new ArrayList<>();
        for (String k : when.keySet()) {
            String value = when.get(k) instanceof JsonPrimitive p ? p.getAsString() : "";
            if (value.isEmpty() || value.contains("|") || value.startsWith("!")) return "";
            out.add(k + "=" + value);
        }
        return key(String.join(",", out));
    }

    private boolean plain(Kind kind, String key, String model) {
        if (kind.word.equals("mushroom") && !key.isEmpty() && !key.contains("=false")) return true;
        if (!Ref.space(model).equals("minecraft")) return false;
        String path = Ref.path(model);
        return path.startsWith("block/original/") || vanilla.model(model) && (path.equals("block/barrier") || path.startsWith("block/") && path.contains(kind.word));
    }

    JsonObject strip(Kind kind, JsonObject root) {
        JsonObject variants = Json.child(root, "variants"), left = new JsonObject(), out = Json.over(root, new JsonObject());
        JsonArray parts = Json.list(root, "multipart"), rest = new JsonArray();
        if (variants != null) for (String key : variants.keySet()) if (!used(kind, key, variants.get(key))) left.add(key, variants.get(key));
        for (JsonElement e : parts) {
            String state = state(kind, e);
            if (state.isEmpty() || !used(kind, state, ((JsonObject) e).get("apply"))) rest.add(e);
        }
        if (rest.size() == parts.size() && (variants == null || left.size() == variants.size())) return root;
        if (left.isEmpty()) out.remove("variants");
        else out.add("variants", left);
        if (rest.isEmpty()) out.remove("multipart");
        else out.add("multipart", rest);
        return left.isEmpty() && rest.isEmpty() ? null : out;
    }

    private boolean used(Kind kind, String key, JsonElement value) {
        List<Turn> looks = looks(value);
        return !looks.isEmpty() && (plain(kind, key, looks) || keys.get(kind).contains(key(key)) || looks.size() == 1 && models.get(kind).contains(looks.getFirst().model()));
    }
}
