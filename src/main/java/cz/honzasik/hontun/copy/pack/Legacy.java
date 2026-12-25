package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class Legacy {
    private static final String[] KNOWN = {"cast", "blocking", "throwing", "charged", "firework", "pulling", "pull"};

    private record Step(JsonObject when, String model) {
        double at(String key) {
            return Json.number(when, key, Json.number(when, "minecraft:" + key, 0));
        }

        boolean only(String... keys) {
            List<String> allowed = new ArrayList<>(List.of(keys));
            allowed.add("custom_model_data");
            for (String k : when.keySet()) if (!allowed.contains(Ref.bare(k)) && Json.number(when, k, 0) != 0) return false;
            return true;
        }
    }

    final JsonObject root;
    final int rare;

    private final PackFiles files;
    private final Vanilla vanilla;
    private final JsonObject special;
    private final JsonArray tints;

    Legacy(String item, JsonArray overrides, PackFiles files, Vanilla vanilla) throws IOException {
        this.files = files;
        this.vanilla = vanilla;
        JsonObject normal = Json.child(vanilla.definition(item), "model");
        special = special(normal, 0);
        tints = Json.list(normal, "tints");
        Map<Integer, List<Step>> numbers = new TreeMap<>();
        for (JsonElement e : overrides) {
            JsonObject o = e instanceof JsonObject x ? x : null, when = Json.child(o, "predicate");
            String model = Ref.full(Json.text(o, "model"));
            if (model.isEmpty()) continue;
            if (number(when) != 0) numbers.computeIfAbsent(number(when), k -> new ArrayList<>()).add(new Step(when, model));
            else if (always(when) && !model.equals("minecraft:item/" + item) && !model.equals("minecraft:block/" + item) && !entity(model)) normal = model(model);
        }
        JsonArray entries = new JsonArray();
        int odd = 0;
        for (var n : numbers.entrySet()) {
            JsonObject look = look(n.getValue());
            Set<String> kept = look == null ? Set.of() : new Look(look).models;
            for (Step s : n.getValue()) if ((look == null || !s.only(KNOWN)) && !kept.contains(s.model())) odd++;
            if (look == null) continue;
            JsonObject entry = new JsonObject();
            entry.addProperty("threshold", n.getKey());
            entry.add("model", look);
            entries.add(entry);
        }
        rare = odd;
        root = entries.isEmpty() ? null : new JsonObject();
        if (root == null) return;
        JsonObject model = new JsonObject();
        model.addProperty("type", "minecraft:range_dispatch");
        model.addProperty("property", "minecraft:custom_model_data");
        model.add("entries", entries);
        if (normal != null) model.add("fallback", normal);
        root.add("model", model);
    }

    static int number(JsonObject when) {
        if (when == null) return 0;
        double n = Math.ceil(Json.number(when, "custom_model_data", Json.number(when, "minecraft:custom_model_data", 0)));
        return Math.abs(n) <= Integer.MAX_VALUE ? (int) n : 0;
    }

    static boolean always(JsonObject when) {
        if (when == null || number(when) != 0) return false;
        for (String k : when.keySet()) if (!Ref.bare(k).equals("custom_model_data")) return false;
        return true;
    }

    private static JsonObject special(JsonObject o, int depth) {
        if (o == null || depth > 32) return null;
        if (Json.type(o).equals("special")) return o;
        JsonObject off = special(Json.child(o, "on_false"), depth + 1);
        return off != null ? off : special(Json.child(o, "fallback"), depth + 1);
    }

    private boolean entity(String id) throws IOException {
        if (special == null) return false;
        String at = id, base = Ref.full(Json.text(special, "base"));
        for (int depth = 0; depth < 32 && !at.isEmpty(); depth++) {
            if (at.equals("minecraft:builtin/entity") || at.equals(base)) return true;
            String path = Ref.file(at, "models", ".json");
            JsonObject o = files.has(path) ? files.json(path) : vanilla.json(path);
            if (!Json.list(o, "elements").isEmpty()) return false;
            at = Ref.full(Json.text(o, "parent"));
        }
        return false;
    }

    private JsonObject look(List<Step> steps) throws IOException {
        String idle = "", cast = "", use = "", arrow = "", rocket = "";
        TreeMap<Double, String> pull = new TreeMap<>();
        for (Step s : steps) {
            if (s.only()) idle = s.model();
            else if (s.at("cast") == 1 && s.only("cast")) cast = s.model();
            else if (s.at("blocking") == 1 && s.only("blocking") || s.at("throwing") == 1 && s.only("throwing")) use = s.model();
            else if (s.at("charged") == 1 && s.only("charged", "firework")) {
                if (s.at("firework") == 1) rocket = s.model();
                else arrow = s.model();
            } else if (s.at("pulling") == 1 && s.only("pulling", "pull")) pull.put(s.at("pull"), s.model());
        }
        if (idle.isEmpty()) return null;
        JsonObject normal = model(idle);
        if (!cast.isEmpty()) return condition("minecraft:fishing_rod/cast", normal, model(cast));
        if (!use.isEmpty()) return condition("minecraft:using_item", normal, model(use));
        boolean crossbow = !arrow.isEmpty() || !rocket.isEmpty();
        JsonObject look = normal;
        if (!pull.isEmpty()) {
            JsonObject range = new JsonObject();
            range.addProperty("type", "minecraft:range_dispatch");
            range.addProperty("property", crossbow ? "minecraft:crossbow/pull" : "minecraft:use_duration");
            if (!crossbow) range.addProperty("scale", 0.05);
            JsonArray entries = new JsonArray();
            for (var p : pull.entrySet()) {
                if (p.getKey() <= 0) continue;
                JsonObject entry = new JsonObject();
                entry.addProperty("threshold", p.getKey());
                entry.add("model", model(p.getValue()));
                entries.add(entry);
            }
            range.add("entries", entries);
            range.add("fallback", pull.firstKey() <= 0 ? model(pull.firstEntry().getValue()) : normal);
            look = condition("minecraft:using_item", normal, range);
        }
        if (!crossbow) return look;
        JsonObject select = new JsonObject();
        select.addProperty("type", "minecraft:select");
        select.addProperty("property", "minecraft:charge_type");
        JsonArray cases = new JsonArray();
        for (String[] c : new String[][]{{"arrow", arrow}, {"rocket", rocket}}) {
            if (c[1].isEmpty()) continue;
            JsonObject one = new JsonObject();
            one.add("when", new JsonPrimitive(c[0]));
            one.add("model", model(c[1]));
            cases.add(one);
        }
        select.add("cases", cases);
        select.add("fallback", look);
        return select;
    }

    private static JsonObject condition(String property, JsonObject off, JsonObject on) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "minecraft:condition");
        o.addProperty("property", property);
        o.add("on_false", off);
        o.add("on_true", on);
        return o;
    }

    private JsonObject model(String id) throws IOException {
        if (entity(id)) return Json.with(special, "base", new JsonPrimitive(id));
        JsonObject o = Json.model(id);
        if (!tints.isEmpty()) o.add("tints", tints);
        return o;
    }
}
