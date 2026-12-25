package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonObject;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;

final class Vanilla {
    private final Function<String, byte[]> source;
    private final Map<String, Optional<JsonObject>> known = new HashMap<>();

    Vanilla(Function<String, byte[]> source) {
        this.source = source;
    }

    JsonObject json(String path) {
        return known.computeIfAbsent(path, p -> Optional.ofNullable(Json.parse(source.apply(p)))).orElse(null);
    }

    JsonObject definition(String item) {
        return json("assets/minecraft/items/" + item + ".json");
    }

    boolean file(String path) {
        return source.apply(path) != null;
    }

    boolean item(String item) {
        return !item.equals("air") && definition(item) != null;
    }

    boolean simple(String item) {
        return Json.type(Json.child(definition(item), "model")).equals("model") || trimmed(item);
    }

    boolean flat(String item) {
        return simple(item) && new Look(Json.child(definition(item), "model")).models.contains("minecraft:item/" + item);
    }

    boolean trimmed(String item) {
        return Ref.bare(Json.text(Json.child(definition(item), "model"), "property")).equals("trim_material");
    }

    boolean model(String id) {
        return Ref.space(id).equals("minecraft") && json(Ref.file(id, "models", ".json")) != null;
    }

    String tints(String item) {
        JsonObject d = definition(item);
        return d == null ? "" : Look.tints(Json.child(d, "model"));
    }

    String worn(String item) {
        return trimmed(item) ? Look.tints(Json.child(Json.child(definition(item), "model"), "fallback")) : tints(item);
    }
}
