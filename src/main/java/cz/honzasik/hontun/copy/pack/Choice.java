package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class Choice {
    private static final int DEPTH = 48;
    private static final int INDEX = 16;
    private static final int SHORT = 16;
    private static final int MAX = 100_000;

    record Leaf(Cmd cmd, JsonObject holder, JsonObject look, JsonObject node, boolean whole) {}

    private record Step(double at, JsonObject model) {}

    private record Range(List<JsonObject> sorted, float[] limits) {}

    private final Map<JsonObject, Range> ranges = new IdentityHashMap<>();
    private int spare = 4_000_000;

    List<Leaf> leaves(JsonObject model) {
        List<Leaf> out = new ArrayList<>();
        double[] limits = new double[INDEX];
        Arrays.fill(limits, Double.POSITIVE_INFINITY);
        walk(model, Cmd.NONE, 0, limits, null, true, out, 0);
        return out;
    }

    private void leaf(Cmd cmd, JsonObject holder, JsonObject node, boolean whole, List<Leaf> out) {
        List<JsonObject> inner = new ArrayList<>();
        int size = inner(node, inner, 0);
        if (inner.isEmpty()) {
            out.add(new Leaf(cmd, holder, node, node, whole));
            return;
        }
        Map<Cmd, Boolean> values = new LinkedHashMap<>();
        if (cmd.none()) for (JsonObject n : inner) for (Leaf l : leaves(n)) values.put(l.cmd(), l.whole());
        values.remove(Cmd.NONE);
        out.add(new Leaf(cmd, holder, (JsonObject) fixed(node, cmd, 0), node, whole));
        for (var v : values.entrySet()) {
            if (out.size() >= MAX || (spare -= size) < 0) return;
            out.add(new Leaf(v.getKey(), null, (JsonObject) fixed(node, v.getKey(), 0), null, v.getValue()));
        }
    }

    private static int inner(JsonElement e, List<JsonObject> out, int depth) {
        int size = 1;
        if (depth > DEPTH) return size;
        if (e instanceof JsonObject o) {
            if (data(o)) out.add(o);
            else for (String k : o.keySet()) size += inner(o.get(k), out, depth + 1);
        } else if (e instanceof JsonArray a) {
            for (JsonElement x : a) size += inner(x, out, depth + 1);
        }
        return size;
    }

    private JsonElement fixed(JsonElement e, Cmd cmd, int depth) {
        if (depth > DEPTH) return e;
        boolean same = true;
        if (e instanceof JsonObject o) {
            JsonObject picked = data(o) ? pick(o, cmd) : null;
            if (data(o)) return picked == null || picked == o ? o : fixed(picked, cmd, depth + 1);
            JsonObject out = new JsonObject();
            for (String k : o.keySet()) {
                JsonElement v = fixed(o.get(k), cmd, depth + 1);
                same &= v == o.get(k);
                out.add(k, v);
            }
            return same ? o : out;
        }
        if (!(e instanceof JsonArray a)) return e;
        JsonArray out = new JsonArray();
        for (JsonElement x : a) {
            JsonElement v = fixed(x, cmd, depth + 1);
            same &= v == x;
            out.add(v);
        }
        return same ? a : out;
    }

    private static boolean data(JsonObject node) {
        if (!Ref.bare(Json.text(node, "property")).equals("custom_model_data")) return false;
        double index = Json.number(node, "index", 0);
        return index >= 0 && index < INDEX;
    }

    static JsonObject flat(JsonObject model) {
        if (!ranged(model)) return model;
        List<Step> steps = new ArrayList<>();
        boolean nested = split(model, (int) Json.number(model, "index", 0), Double.NEGATIVE_INFINITY, Double.POSITIVE_INFINITY, steps, 0);
        if (!nested || steps.size() >= MAX) return model;
        JsonArray entries = new JsonArray();
        JsonObject fallback = null;
        for (Step s : steps) {
            if (s.at() == Double.NEGATIVE_INFINITY) {
                fallback = s.model();
                continue;
            }
            JsonObject entry = new JsonObject();
            entry.addProperty("threshold", s.at());
            entry.add("model", s.model());
            entries.add(entry);
        }
        return Json.with(Json.with(Json.with(model, "scale", null), "entries", entries), "fallback", fallback);
    }

    private static boolean ranged(JsonObject node) {
        return node != null && data(node) && Json.type(node).equals("range_dispatch");
    }

    private static boolean split(JsonObject node, int index, double low, double high, List<Step> out, int depth) {
        if (!ranged(node) || (int) Json.number(node, "index", 0) != index || depth > DEPTH || out.size() >= MAX) {
            if (node != null) out.add(new Step(low, node));
            return false;
        }
        TreeMap<Double, JsonObject> entries = entries(node);
        boolean nested = depth > 0;
        double first = entries.isEmpty() ? high : Math.min(high, entries.firstKey());
        if (low < first) nested |= split(Json.child(node, "fallback"), index, low, first, out, depth + 1);
        for (var e : entries.entrySet()) {
            Double next = entries.higherKey(e.getKey());
            double start = Math.max(low, e.getKey()), end = next == null ? high : Math.min(high, next);
            if (start < end) nested |= split(Json.child(e.getValue(), "model"), index, start, end, out, depth + 1);
        }
        return nested;
    }

    private void walk(JsonObject node, Cmd cmd, int used, double[] limits, JsonObject holder, boolean whole, List<Leaf> out, int depth) {
        if (node == null || depth > DEPTH || out.size() >= MAX) return;
        if (data(node)) {
            int index = (int) Json.number(node, "index", 0);
            switch (Json.type(node)) {
                case "range_dispatch" -> {
                    if ((used & 1 << index) != 0) break;
                    TreeMap<Double, JsonObject> entries = entries(node);
                    for (var e : entries.entrySet()) {
                        double value = e.getKey();
                        if (value >= limits[index]) break;
                        walk(Json.child(e.getValue(), "model"), cmd.number(index, (float) value), used | 1 << index, limits, e.getValue(),
                            whole && value == Math.rint(value), out, depth + 1);
                    }
                    double[] below = limits.clone();
                    if (!entries.isEmpty()) below[index] = Math.min(below[index], entries.firstKey());
                    walk(Json.child(node, "fallback"), cmd, used, below, holder, whole, out, depth + 1);
                    return;
                }
                case "select" -> {
                    for (JsonElement e : Json.list(node, "cases")) {
                        String when = e instanceof JsonObject c ? when(c.get("when")) : null;
                        if (when != null) walk(Json.child((JsonObject) e, "model"), cmd.string(index, when), used, limits, (JsonObject) e, whole, out, depth + 1);
                    }
                    walk(Json.child(node, "fallback"), cmd, used, limits, holder, whole, out, depth + 1);
                    return;
                }
                case "condition" -> {
                    walk(Json.child(node, "on_true"), cmd.flag(index), used, limits, node, whole, out, depth + 1);
                    walk(Json.child(node, "on_false"), cmd, used, limits, holder, whole, out, depth + 1);
                    return;
                }
                default -> {}
            }
        }
        leaf(cmd, holder, node, whole, out);
    }

    private static TreeMap<Double, JsonObject> entries(JsonObject node) {
        double scale = Json.number(node, "scale", 1);
        Range all = range(node);
        TreeMap<Double, JsonObject> out = new TreeMap<>();
        if (scale <= 0) return out;
        for (JsonObject o : all.sorted()) {
            JsonObject shown = all.sorted().get(last(all.limits(), (float) at(o)));
            out.put(at(o) / scale, at(shown) == at(o) ? shown : o);
        }
        return out;
    }

    private static double at(JsonObject entry) {
        return Json.number(entry, "threshold", Double.NaN);
    }

    private static Range range(JsonObject node) {
        List<JsonObject> sorted = new ArrayList<>();
        for (JsonElement e : Json.list(node, "entries")) if (e instanceof JsonObject o && !Double.isNaN(at(o))) sorted.add(o);
        sorted.sort(Comparator.comparingDouble(o -> (float) at(o)));
        float[] limits = new float[sorted.size()];
        for (int i = 0; i < limits.length; i++) limits[i] = (float) at(sorted.get(i));
        return new Range(sorted, limits);
    }

    private static int last(float[] limits, float value) {
        if (Float.isNaN(value)) return -1;
        if (limits.length >= SHORT) {
            int found = Arrays.binarySearch(limits, value);
            return found < 0 ? -found - 2 : found;
        }
        int n = 0;
        while (n < limits.length && limits[n] <= value) n++;
        return n - 1;
    }

    private static String when(JsonElement e) {
        if (e instanceof JsonArray a) e = a.isEmpty() ? null : a.get(0);
        return e instanceof JsonPrimitive p && p.isString() ? p.getAsString() : null;
    }

    private static boolean when(JsonElement e, String value) {
        if (!(e instanceof JsonArray a)) return value.equals(when(e));
        for (JsonElement x : a) if (value.equals(when(x))) return true;
        return false;
    }

    JsonObject pick(JsonObject node, Cmd cmd) {
        for (int depth = 0; node != null && depth < DEPTH && data(node); depth++) {
            int index = (int) Json.number(node, "index", 0);
            switch (Json.type(node)) {
                case "range_dispatch" -> {
                    float value = (index < cmd.floats().size() ? cmd.floats().get(index) : 0) * (float) Json.number(node, "scale", 1);
                    Range all = ranges.computeIfAbsent(node, Choice::range);
                    int n = last(all.limits(), value);
                    node = n < 0 ? Json.child(node, "fallback") : Json.child(all.sorted().get(n), "model");
                }
                case "select" -> {
                    JsonObject next = Json.child(node, "fallback");
                    if (index < cmd.strings().size()) {
                        for (JsonElement e : Json.list(node, "cases")) {
                            if (e instanceof JsonObject c && when(c.get("when"), cmd.strings().get(index))) {
                                next = Json.child(c, "model");
                                break;
                            }
                        }
                    }
                    node = next;
                }
                case "condition" -> node = Json.child(node, index < cmd.flags().size() && cmd.flags().get(index) ? "on_true" : "on_false");
                default -> {
                    return node;
                }
            }
        }
        return node;
    }

    static JsonObject prune(JsonObject node, Set<JsonObject> gone) {
        return prune(node, gone, 0);
    }

    private static JsonObject prune(JsonObject node, Set<JsonObject> gone, int depth) {
        if (node == null || depth > DEPTH || !data(node)) return node;
        return switch (Json.type(node)) {
            case "range_dispatch" -> list(node, "entries", gone, depth);
            case "select" -> list(node, "cases", gone, depth);
            case "condition" -> {
                JsonObject off = prune(Json.child(node, "on_false"), gone, depth + 1);
                if (gone.contains(node)) yield off;
                JsonObject out = Json.with(node, "on_true", prune(Json.child(node, "on_true"), gone, depth + 1));
                yield Json.with(out, "on_false", off);
            }
            default -> node;
        };
    }

    private static JsonObject list(JsonObject node, String key, Set<JsonObject> gone, int depth) {
        JsonArray kept = new JsonArray();
        for (JsonElement e : Json.list(node, key)) {
            if (!(e instanceof JsonObject o) || gone.contains(o)) continue;
            JsonObject model = prune(Json.child(o, "model"), gone, depth + 1);
            if (model != null) kept.add(Json.with(o, "model", model));
        }
        JsonObject fallback = prune(Json.child(node, "fallback"), gone, depth + 1);
        return kept.isEmpty() ? fallback : Json.with(Json.with(node, key, kept), "fallback", fallback);
    }
}
