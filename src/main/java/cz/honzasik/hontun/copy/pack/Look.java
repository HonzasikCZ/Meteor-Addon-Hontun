package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class Look {
    enum Shape { PLAIN, BOW, CROSSBOW, CAST, USE, OTHER }

    private static final int DEPTH = 48;
    private static final Set<String> SIMPLE = Set.of("type", "model", "tints");
    private static final List<String> SKIN = List.of("texture", "kind", "color", "wood_type", "pose");
    private static final String PLAYER = "kind='player'", MOVED = "transformation";

    final JsonObject json;
    final String norm;
    final Set<String> models = new LinkedHashSet<>(), skins = new LinkedHashSet<>();
    Shape shape = Shape.OTHER;
    String model = "", active = "", arrow = "", rocket = "", tints = "";
    List<String> pull = List.of();
    double[] at = {};

    private record Part(String model, String tints) {}

    private record Pull(List<String> models, double[] at, String tints) {}

    Look(JsonObject json) {
        this.json = json;
        this.norm = Json.norm(json);
        collect(json, 0);
        shape();
        if (model.isEmpty()) model = main(json, 0);
    }

    String key() {
        return shape == Shape.OTHER ? norm : String.join("|", shape.name(), model, active, arrow, rocket, tints, pull.toString(), Arrays.toString(at));
    }

    boolean empty() {
        return Json.type(json).equals("empty") || models.isEmpty() && shape == Shape.OTHER && Json.type(json).isEmpty();
    }

    boolean dressed(Look normal) {
        for (String s : skins) {
            if (normal.skins.contains(s) || s.equals(PLAYER)) continue;
            if (!normal.skins.isEmpty() || s.contains(":") || s.startsWith("kind=") || s.startsWith(MOVED)) return true;
        }
        return false;
    }

    private void collect(JsonElement e, int depth) {
        if (depth > DEPTH) return;
        if (e instanceof JsonArray a) {
            for (JsonElement x : a) collect(x, depth + 1);
        } else if (e instanceof JsonObject o) {
            JsonObject skin = Json.type(o).equals("special") ? Json.child(o, "model") : null;
            for (String key : SKIN) if (skin != null && skin.has(key)) skins.add(key + "=" + Json.norm(skin.get(key)));
            if (o.has(MOVED)) skins.add(MOVED + "=" + Json.norm(o.get(MOVED)));
            for (Map.Entry<String, JsonElement> x : o.entrySet()) {
                boolean id = x.getKey().equals("model") || x.getKey().equals("base");
                if (id && x.getValue() instanceof JsonPrimitive p && p.isString()) models.add(Ref.full(p.getAsString()));
                else collect(x.getValue(), depth + 1);
            }
        }
    }

    private void shape() {
        String type = Json.type(json), property = Ref.bare(Json.text(json, "property"));
        JsonObject off = Json.child(json, "on_false"), on = Json.child(json, "on_true");
        Part idle = part(json);
        if (idle != null) {
            is(Shape.PLAIN, idle);
        } else if (type.equals("condition") && property.equals("fishing_rod/cast")) {
            pair(Shape.CAST, part(off), part(on));
        } else if (type.equals("condition") && property.equals("using_item")) {
            Part a = part(off);
            if (part(on) != null) pair(Shape.USE, a, part(on));
            else if (a != null) pulled(Shape.BOW, a, pull(on, "use_duration", 0.05));
            else crossbow(off, part(Json.child(off, "fallback")), on);
        } else if (type.equals("select") && property.equals("charge_type")) {
            JsonObject rest = Json.child(json, "fallback");
            if (Json.type(rest).equals("condition") && Ref.bare(Json.text(rest, "property")).equals("using_item")) {
                crossbow(json, part(Json.child(rest, "on_false")), Json.child(rest, "on_true"));
            }
        }
    }

    private void is(Shape shape, Part idle) {
        this.shape = shape;
        this.model = idle.model();
        this.tints = idle.tints();
    }

    private void pair(Shape shape, Part a, Part b) {
        if (a == null || b == null || !a.tints().equals(b.tints())) return;
        is(shape, a);
        active = b.model();
    }

    private void pulled(Shape shape, Part idle, Pull p) {
        if (idle == null || p == null || !p.tints().equals(idle.tints())) return;
        is(shape, idle);
        pull = p.models();
        at = p.at();
    }

    private void crossbow(JsonObject charge, Part idle, JsonObject on) {
        if (idle == null || !Json.type(charge).equals("select") || !Ref.bare(Json.text(charge, "property")).equals("charge_type")) return;
        String arrow = "", rocket = "";
        for (JsonElement e : Json.list(charge, "cases")) {
            if (!(e instanceof JsonObject c)) return;
            Part look = part(Json.child(c, "model"));
            JsonElement when = c.get("when");
            JsonArray names = when instanceof JsonArray a ? a : new JsonArray();
            if (names.isEmpty() && when != null) names.add(when);
            if (look == null || !look.tints().equals(idle.tints())) return;
            for (JsonElement n : names) {
                if (n.equals(new JsonPrimitive("arrow"))) arrow = look.model();
                else if (n.equals(new JsonPrimitive("rocket"))) rocket = look.model();
                else return;
            }
        }
        pulled(Shape.CROSSBOW, idle, pull(on, "crossbow/pull", 1));
        if (shape != Shape.CROSSBOW) return;
        this.arrow = arrow;
        this.rocket = rocket;
    }

    private static Pull pull(JsonObject o, String property, double scale) {
        if (!Json.type(o).equals("range_dispatch") || !Ref.bare(Json.text(o, "property")).equals(property) || Json.flag(o, "remaining", false)) return null;
        if (Math.abs(Json.number(o, "scale", 1) - scale) > 1e-4) return null;
        TreeMap<Double, Part> steps = new TreeMap<>();
        for (JsonElement e : Json.list(o, "entries")) {
            Part p = e instanceof JsonObject x ? part(Json.child(x, "model")) : null;
            if (p == null) return null;
            steps.put(Json.number((JsonObject) e, "threshold", 0), p);
        }
        if (steps.isEmpty() || steps.firstKey() > 0) {
            Part first = part(Json.child(o, "fallback"));
            if (first == null) return null;
            steps.put(0.0, first);
        }
        List<String> models = new ArrayList<>();
        double[] at = new double[steps.size()];
        String tints = steps.firstEntry().getValue().tints();
        for (var e : steps.entrySet()) {
            if (!e.getValue().tints().equals(tints)) return null;
            at[models.size()] = e.getKey();
            models.add(e.getValue().model());
        }
        return new Pull(models, at, tints);
    }

    private static Part part(JsonObject o) {
        String model = Json.text(o, "model");
        if (!Json.type(o).equals("model") || model.isEmpty() || !SIMPLE.containsAll(o.keySet())) return null;
        return new Part(Ref.full(model), tints(o));
    }

    static String tints(JsonObject model) {
        if (!Json.type(model).equals("model")) return "";
        JsonArray tints = Json.list(model, "tints");
        boolean plain = true;
        for (JsonElement e : tints) plain &= e instanceof JsonObject t && white(t);
        return plain ? "" : Json.norm(tints);
    }

    private static boolean white(JsonObject tint) {
        String type = Json.type(tint);
        double color = type.equals("dye") ? Json.number(tint, "default", 0) : type.equals("constant") ? Json.number(tint, "value", 0) : 0;
        return color == -1 || color == 0xFFFFFF;
    }

    private static String main(JsonObject o, int depth) {
        if (o == null || depth > DEPTH) return "";
        String type = Json.type(o);
        if (type.equals("model")) return Ref.full(Json.text(o, "model"));
        if (type.equals("special")) return Ref.full(Json.text(o, "base"));
        for (String key : List.of("fallback", "on_false", "on_true")) {
            String found = main(Json.child(o, key), depth + 1);
            if (!found.isEmpty()) return found;
        }
        for (String key : List.of("models", "entries", "cases")) {
            for (JsonElement e : Json.list(o, key)) {
                JsonObject next = e instanceof JsonObject x ? Json.type(x).isEmpty() ? Json.child(x, "model") : x : null;
                String found = main(next, depth + 1);
                if (!found.isEmpty()) return found;
            }
        }
        return "";
    }
}
