package cz.honzasik.hontun.copy.pack;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

final class Json {
    private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().setPrettyPrinting().create();
    private static final Gson FLAT = new GsonBuilder().disableHtmlEscaping().create();
    private static final int DEPTH = 128, DEEP = 8;

    private Json() {}

    static JsonObject parse(byte[] b) {
        if (b == null) return null;
        int skip = b.length > 2 && (b[0] & 0xFF) == 0xEF && (b[1] & 0xFF) == 0xBB && (b[2] & 0xFF) == 0xBF ? 3 : 0;
        try {
            return JsonParser.parseString(new String(b, skip, b.length - skip, StandardCharsets.UTF_8)) instanceof JsonObject o ? o : null;
        } catch (RuntimeException | StackOverflowError e) {
            return null;
        }
    }

    static byte[] bytes(JsonElement e) {
        String flat = FLAT.toJson(e);
        return (indent(e, 1) > (long) DEEP * flat.length() ? flat : GSON.toJson(e)).getBytes(StandardCharsets.UTF_8);
    }

    private static long indent(JsonElement e, int depth) {
        long sum = 0;
        if (e instanceof JsonObject o) for (String k : o.keySet()) sum += depth + indent(o.get(k), depth + 1);
        else if (e instanceof JsonArray a) for (JsonElement x : a) sum += depth + indent(x, depth + 1);
        return sum;
    }

    static int size(byte[] b) {
        int n = 0;
        for (byte c : b) if (c == ',' || c == '{' || c == '[') n++;
        return n;
    }

    static JsonObject child(JsonObject o, String key) {
        return o != null && o.get(key) instanceof JsonObject c ? c : null;
    }

    static JsonArray list(JsonObject o, String key) {
        return o != null && o.get(key) instanceof JsonArray a ? a : new JsonArray();
    }

    static String text(JsonObject o, String key) {
        return o != null && o.get(key) instanceof JsonPrimitive p && p.isString() ? p.getAsString() : "";
    }

    static double number(JsonObject o, String key, double fallback) {
        return o == null ? fallback : number(o.get(key), fallback);
    }

    static double number(JsonElement e, double fallback) {
        try {
            return e instanceof JsonPrimitive p && !p.isBoolean() ? p.getAsDouble() : fallback;
        } catch (RuntimeException x) {
            return fallback;
        }
    }

    static boolean flag(JsonObject o, String key, boolean fallback) {
        return o != null && o.get(key) instanceof JsonPrimitive p && p.isBoolean() ? p.getAsBoolean() : fallback;
    }

    static String type(JsonObject o) {
        return Ref.bare(text(o, "type"));
    }

    static JsonObject with(JsonObject o, String key, JsonElement value) {
        JsonObject out = new JsonObject();
        for (String k : o.keySet()) if (!k.equals(key)) out.add(k, o.get(k));
        if (value != null) out.add(key, value);
        return out;
    }

    static JsonObject over(JsonObject low, JsonObject top) {
        JsonObject out = new JsonObject();
        for (JsonObject o : List.of(low, top)) for (String k : o.keySet()) out.add(k, o.get(k));
        return out;
    }

    static JsonArray sum(JsonArray first, JsonArray second) {
        Set<JsonElement> all = new LinkedHashSet<>(first.asList());
        all.addAll(second.asList());
        JsonArray out = new JsonArray();
        all.forEach(out::add);
        return out;
    }

    static JsonObject model(String id) {
        JsonObject o = new JsonObject();
        o.addProperty("type", "minecraft:model");
        o.addProperty("model", id);
        return o;
    }

    static String norm(JsonElement e) {
        StringBuilder sb = new StringBuilder();
        norm(e, sb, 0);
        return sb.toString();
    }

    private static void norm(JsonElement e, StringBuilder sb, int depth) {
        if (e == null || e.isJsonNull() || depth > DEPTH) {
            sb.append('~');
        } else if (e instanceof JsonObject o) {
            sb.append('{');
            for (String k : new TreeSet<>(o.keySet())) {
                JsonElement v = o.get(k);
                if (v.isJsonNull() || k.equals("index") && number(v, 1) == 0 || k.equals("scale") && number(v, 0) == 1) continue;
                sb.append(k).append('=');
                norm(v, sb, depth + 1);
                sb.append(';');
            }
            sb.append('}');
        } else if (e instanceof JsonArray a) {
            sb.append('[');
            for (JsonElement v : a) {
                norm(v, sb, depth + 1);
                sb.append(',');
            }
            sb.append(']');
        } else if (e instanceof JsonPrimitive p && p.isNumber()) {
            sb.append(number(p, 0) + 0.0);
        } else if (e instanceof JsonPrimitive p && p.isString()) {
            sb.append('\'').append(Ref.bare(p.getAsString())).append('\'');
        } else {
            sb.append(e.getAsString());
        }
    }
}
