package cz.honzasik.hontun.copy.export;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.mojang.serialization.JsonOps;
import cz.honzasik.hontun.copy.StyledText;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class ComponentJson {
    private ComponentJson() {}

    static JsonObject parse(String json) {
        if (json == null || json.isBlank()) return new JsonObject();
        try {
            JsonElement e = JsonParser.parseString(json);
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (Throwable t) {
            return new JsonObject();
        }
    }

    static RegistryOps<JsonElement> ops() {
        Minecraft mc = Minecraft.getInstance();
        return mc.level == null ? null : mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
    }

    static StyledText text(JsonElement json) {
        Component c = component(json);
        return c == null ? null : StyledText.of(c);
    }

    static Component component(JsonElement json) {
        RegistryOps<JsonElement> ops = ops();
        if (ops == null || json == null) return null;
        try {
            return ComponentSerialization.CODEC.parse(ops, json).result().orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    static ItemStack item(JsonElement json) {
        RegistryOps<JsonElement> ops = ops();
        if (ops == null || json == null) return null;
        try {
            return ItemStack.CODEC.parse(ops, json).result().orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    static PotionContents potion(JsonElement json) {
        RegistryOps<JsonElement> ops = ops();
        if (ops == null || json == null) return null;
        try {
            return PotionContents.CODEC.parse(ops, json).result().orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    static String key(String component) {
        String k = component.startsWith("minecraft:") ? component.substring("minecraft:".length()) : component;
        return k.replace('_', '-');
    }

    static Object yaml(JsonElement e, boolean renameKeys) {
        if (e == null || e.isJsonNull()) return null;
        if (e.isJsonPrimitive()) return primitive(e.getAsJsonPrimitive());
        if (e.isJsonArray()) {
            List<Object> out = new ArrayList<>();
            for (JsonElement x : e.getAsJsonArray()) out.add(yaml(x, renameKeys));
            return out;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> x : e.getAsJsonObject().entrySet()) {
            out.put(renameKeys ? kebab(x.getKey()) : x.getKey(), yaml(x.getValue(), renameKeys));
        }
        return out;
    }

    static String kebab(String key) {
        return key.matches("[a-z0-9_]+") ? key.replace('_', '-') : key;
    }

    static Object primitive(JsonPrimitive p) {
        if (p.isBoolean()) return p.getAsBoolean();
        if (p.isString()) return p.getAsString();
        String s = p.getAsString();
        if (s.indexOf('.') < 0 && s.indexOf('e') < 0 && s.indexOf('E') < 0) {
            try {
                long l = Long.parseLong(s);
                if (l == (int) l) return (int) l;
                return l;
            } catch (NumberFormatException ignored) {
            }
        }
        double d = p.getAsDouble();
        if (d == Math.rint(d) && !p.getAsString().contains(".") && Math.abs(d) <= Integer.MAX_VALUE) return (int) d;
        if (d == Math.rint(d) && !p.getAsString().contains(".") && Math.abs(d) <= Long.MAX_VALUE) return (long) d;
        return d;
    }

    static String string(JsonElement e) {
        return e != null && e.isJsonPrimitive() ? e.getAsString() : null;
    }

    static List<JsonElement> list(JsonElement e) {
        List<JsonElement> out = new ArrayList<>();
        if (e == null) return out;
        if (e.isJsonArray()) for (JsonElement x : e.getAsJsonArray()) out.add(x);
        else out.add(e);
        return out;
    }

    static JsonObject object(JsonElement e) {
        return e != null && e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
    }

    static int integer(JsonElement e, int fallback) {
        try {
            return e != null && e.isJsonPrimitive() ? e.getAsInt() : fallback;
        } catch (Throwable t) {
            return fallback;
        }
    }

    static String fireworkType(String shape) {
        return switch (shape == null ? "" : shape.toLowerCase(Locale.ROOT)) {
            case "large_ball" -> "BALL_LARGE";
            case "star" -> "STAR";
            case "creeper" -> "CREEPER";
            case "burst" -> "BURST";
            default -> "BALL";
        };
    }

    static List<Integer> ints(JsonElement e) {
        List<Integer> out = new ArrayList<>();
        if (e == null) return out;
        if (e.isJsonArray()) {
            JsonArray a = e.getAsJsonArray();
            for (JsonElement x : a) out.add(integer(x, 0));
        } else if (e.isJsonPrimitive()) {
            out.add(integer(e, 0));
        }
        return out;
    }
}
