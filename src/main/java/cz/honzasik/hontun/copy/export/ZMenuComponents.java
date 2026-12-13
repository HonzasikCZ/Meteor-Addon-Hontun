package cz.honzasik.hontun.copy.export;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import cz.honzasik.hontun.copy.CopyStore;
import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.capture.MenuItemInfo;
import cz.honzasik.hontun.copy.format.Dialects;
import cz.honzasik.hontun.copy.format.LegacyWriter;
import cz.honzasik.hontun.copy.format.ZMenuWriter;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

final class ZMenuComponents {
    static final Set<String> HANDLED = Set.of(
        "minecraft:custom_name", "minecraft:lore", "minecraft:enchantment_glint_override", "minecraft:custom_model_data",
        "minecraft:item_model", "minecraft:profile", "minecraft:dyed_color", "minecraft:potion_contents",
        "minecraft:tooltip_display", "minecraft:tooltip_style");

    private static final Set<String> UNSUPPORTED = Set.of(
        "minecraft:additional_trade_cost", "minecraft:map_post_processing", "minecraft:debug_stick_state",
        "minecraft:entity_data", "minecraft:bucket_entity_data", "minecraft:block_entity_data", "minecraft:bees",
        "minecraft:lock", "minecraft:creative_slot_lock", "minecraft:container_loot", "minecraft:damage_resistant");

    private static final String[] GENERATIONS = {"ORIGINAL", "COPY_OF_ORIGINAL", "COPY_OF_COPY", "TATTERED"};
    private static final int MAX_DEPTH = 4;

    private ZMenuComponents() {}

    static void write(MenuItemInfo it, JsonObject patch, Map<String, Object> item, Map<String, Object> components, Notes notes, int depth) {
        List<String> left = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : patch.entrySet()) {
            String key = e.getKey();
            JsonElement v = e.getValue();
            if (key.startsWith("!")) {
                if (!key.equals("!minecraft:attribute_modifiers")) left.add(key);
                continue;
            }
            if (HANDLED.contains(key)) continue;
            if (UNSUPPORTED.contains(key)) {
                left.add(key);
                continue;
            }
            switch (key) {
                case "minecraft:enchantments" -> components.put("enchantments", levels(v));
                case "minecraft:stored_enchantments" -> components.put("stored-enchantments", levels(v));
                case "minecraft:attribute_modifiers" -> attributes(v, item, components, notes);
                case "minecraft:unbreakable" -> components.put("unbreakable", true);
                case "minecraft:glider" -> components.put("glider", true);
                case "minecraft:intangible_projectile" -> components.put("intangible-projectile", true);
                case "minecraft:can_break", "minecraft:can_place_on" -> predicates(key, v, components, notes, left);
                case "minecraft:fireworks" -> components.put("fireworks", fireworks(v, notes));
                case "minecraft:firework_explosion" -> {
                    if (!"minecraft:firework_star".equals(it.id())) components.put("firework-explosion", explosion(ComponentJson.object(v), notes));
                }
                case "minecraft:container" -> container(v, components, notes, depth, left, key);
                case "minecraft:bundle_contents", "minecraft:charged_projectiles" -> nestedList(key, v, components, notes, depth, left);
                case "minecraft:use_remainder", "minecraft:sulfur_cube_content" -> {
                    Map<String, Object> nested = nested(v, notes, depth);
                    if (nested != null) components.put(ComponentJson.key(key), nested);
                    else left.add(key);
                }
                case "minecraft:written_book_content" -> components.put("written-book-content", book(v, notes));
                case "minecraft:writable_book_content" -> components.put("writable-book-content", writable(v));
                case "minecraft:item_name" -> {
                    StyledText name = ComponentJson.text(v);
                    if (name != null) components.put("item-name", LegacyWriter.write(name, Dialects.SECTION, notes));
                    else left.add(key);
                }
                case "minecraft:instrument" -> components.put("instrument", instrument(v, notes));
                case "minecraft:consumable" -> consumable(v, components, notes, left);
                case "minecraft:death_protection" -> {
                    Map<String, Object> m = Yaml.map();
                    m.put("death-effects", effects(ComponentJson.object(v).get("death_effects"), notes));
                    components.put("death-protection", m);
                }
                case "minecraft:damage_type" -> {
                    Map<String, Object> m = Yaml.map();
                    m.put("types", ComponentJson.string(v));
                    components.put("damage-type", m);
                }
                case "minecraft:provides_banner_patterns" -> {
                    String tag = ComponentJson.string(v);
                    if (tag != null) components.put("provides-banner-patterns", tag.startsWith("#") ? tag.substring(1) : tag);
                }
                case "minecraft:custom_data" -> customData(v, components, notes);
                case "minecraft:repairable" -> {
                    JsonElement items = ComponentJson.object(v).get("items");
                    String tag = ComponentJson.string(items);
                    if (tag != null && tag.startsWith("#")) left.add(key);
                    else components.put("repairable", ComponentJson.yaml(v, true));
                }
                case "minecraft:lodestone_tracker" -> components.put("lodestone-tracker", lodestone(v));
                case "minecraft:block_state", "minecraft:map_decorations" -> components.put(ComponentJson.key(key), ComponentJson.yaml(v, false));
                default -> components.put(ComponentJson.key(key), ComponentJson.yaml(v, true));
            }
        }
        if (!left.isEmpty()) notes.add("zMenu can't set " + String.join(", ", left) + ", they were left out");
    }

    static Object profile(JsonElement v) {
        if (v.isJsonPrimitive()) return v.getAsString();
        JsonObject o = ComponentJson.object(v);
        Map<String, Object> m = Yaml.map();
        String name = ComponentJson.string(o.get("name"));
        if (name != null) m.put("name", name);
        UUID id = uuid(o.get("id"));
        if (id != null) m.put("id", id.toString());
        List<Object> properties = new ArrayList<>();
        for (JsonElement p : ComponentJson.list(o.get("properties"))) {
            JsonObject po = ComponentJson.object(p);
            Map<String, Object> pm = Yaml.map();
            pm.put("name", ComponentJson.string(po.get("name")));
            pm.put("value", ComponentJson.string(po.get("value")));
            String signature = ComponentJson.string(po.get("signature"));
            if (signature != null) pm.put("signature", signature);
            properties.add(pm);
        }
        if (!properties.isEmpty()) m.put("properties", properties);
        for (String k : new String[]{"texture", "cape", "elytra", "model"}) {
            String s = ComponentJson.string(o.get(k));
            if (s != null) m.put(k, s);
        }
        return m;
    }

    static Map<String, Object> potion(JsonElement v, Notes notes) {
        Map<String, Object> m = Yaml.map();
        if (v.isJsonPrimitive()) {
            m.put("potion", v.getAsString());
            return m;
        }
        JsonObject o = ComponentJson.object(v);
        String potion = ComponentJson.string(o.get("potion"));
        if (potion != null) m.put("potion", potion);
        if (o.has("custom_color")) m.put("custom-color", MenuGroups.hex(ComponentJson.integer(o.get("custom_color"), 0)));
        List<Object> custom = potionEffects(o.get("custom_effects"), notes);
        if (!custom.isEmpty()) m.put("custom-effects", custom);
        String name = ComponentJson.string(o.get("custom_name"));
        if (name != null) m.put("custom-name", name);
        return m;
    }

    private static Map<String, Object> levels(JsonElement v) {
        JsonObject o = ComponentJson.object(v);
        if (o.has("levels")) o = ComponentJson.object(o.get("levels"));
        Map<String, Object> m = Yaml.map();
        for (Map.Entry<String, JsonElement> e : o.entrySet()) m.put(e.getKey(), ComponentJson.integer(e.getValue(), 1));
        return m;
    }

    private static void attributes(JsonElement v, Map<String, Object> item, Map<String, Object> components, Notes notes) {
        JsonElement list = v.isJsonObject() && v.getAsJsonObject().has("modifiers") ? v.getAsJsonObject().get("modifiers") : v;
        List<Object> modifiers = new ArrayList<>();
        boolean display = false;
        for (JsonElement x : ComponentJson.list(list)) {
            JsonObject o = ComponentJson.object(x);
            Map<String, Object> m = Yaml.map();
            m.put("type", ComponentJson.string(o.get("type")));
            String id = ComponentJson.string(o.get("id"));
            if (id != null) m.put("name", id);
            m.put("amount", o.has("amount") ? o.get("amount").getAsDouble() : 0.0);
            m.put("operation", new Yaml.Raw(operation(ComponentJson.string(o.get("operation")))));
            String slot = ComponentJson.string(o.get("slot"));
            m.put("slot", slot == null ? "any" : slot);
            JsonObject d = ComponentJson.object(o.get("display"));
            if (d.has("type") && !"default".equals(ComponentJson.string(d.get("type")))) display = true;
            modifiers.add(m);
        }
        if (modifiers.isEmpty()) return;
        Map<String, Object> c = Yaml.map();
        c.put("attribute-merge-strategy", new Yaml.Raw("REPLACE"));
        c.put("modifiers", modifiers);
        components.put("attribute-modifiers", c);
        if (display) notes.add("zMenu can't change how attribute lines are shown, they use the default text");
    }

    static boolean emptyAttributes(JsonObject patch) {
        if (patch.has("!minecraft:attribute_modifiers")) return true;
        JsonElement v = patch.get("minecraft:attribute_modifiers");
        if (v == null) return false;
        JsonElement list = v.isJsonObject() && v.getAsJsonObject().has("modifiers") ? v.getAsJsonObject().get("modifiers") : v;
        return ComponentJson.list(list).isEmpty() || (list.isJsonArray() && list.getAsJsonArray().isEmpty());
    }

    private static Map<String, Object> lodestone(JsonElement v) {
        JsonObject o = ComponentJson.object(v);
        Map<String, Object> m = Yaml.map();
        if (o.has("tracked")) m.put("tracked", o.get("tracked").getAsBoolean());
        JsonObject target = ComponentJson.object(o.get("target"));
        if (target.has("pos")) {
            Map<String, Object> t = Yaml.map();
            String dimension = ComponentJson.string(target.get("dimension"));
            t.put("dimension", CopyStore.world(dimension == null ? "minecraft:overworld" : dimension));
            t.put("pos", ComponentJson.yaml(target.get("pos"), false));
            m.put("target", t);
        }
        return m;
    }

    private static String operation(String op) {
        if (op == null) return "ADD_NUMBER";
        return switch (op) {
            case "add_multiplied_base" -> "ADD_SCALAR";
            case "add_multiplied_total" -> "MULTIPLY_SCALAR_1";
            default -> "ADD_NUMBER";
        };
    }

    private static void predicates(String key, JsonElement v, Map<String, Object> components, Notes notes, List<String> left) {
        List<Object> blocks = new ArrayList<>();
        boolean extra = false;
        JsonElement list = v.isJsonObject() && v.getAsJsonObject().has("predicates") ? v.getAsJsonObject().get("predicates") : v;
        for (JsonElement p : ComponentJson.list(list)) {
            JsonObject o = ComponentJson.object(p);
            for (JsonElement b : ComponentJson.list(o.get("blocks"))) {
                String s = ComponentJson.string(b);
                if (s != null) blocks.add(s);
            }
            if (o.has("state") || o.has("nbt") || o.has("components") || o.has("predicates")) extra = true;
        }
        if (blocks.isEmpty()) {
            left.add(key);
            return;
        }
        Map<String, Object> m = Yaml.map();
        m.put("blocks", blocks);
        components.put(ComponentJson.key(key), m);
        if (extra) notes.add("zMenu can only list blocks for can_break and can_place_on, block states and data were left out");
    }

    private static Map<String, Object> fireworks(JsonElement v, Notes notes) {
        JsonObject o = ComponentJson.object(v);
        Map<String, Object> m = Yaml.map();
        m.put("flight-duration", ComponentJson.integer(o.get("flight_duration"), 0));
        List<Object> explosions = new ArrayList<>();
        for (JsonElement x : ComponentJson.list(o.get("explosions"))) explosions.add(explosion(ComponentJson.object(x), notes));
        if (!explosions.isEmpty()) m.put("explosions", explosions);
        return m;
    }

    private static Map<String, Object> explosion(JsonObject o, Notes notes) {
        Map<String, Object> m = Yaml.map();
        m.put("shape", new Yaml.Raw(ComponentJson.fireworkType(ComponentJson.string(o.get("shape")))));
        List<Integer> colors = ComponentJson.ints(o.get("colors"));
        List<Integer> fades = ComponentJson.ints(o.get("fade_colors"));
        if (!colors.isEmpty()) m.put("colors", MenuGroups.hex(colors.getFirst()));
        if (!fades.isEmpty()) m.put("fade-colors", MenuGroups.hex(fades.getFirst()));
        if (o.has("has_trail")) m.put("has-trail", o.get("has_trail").getAsBoolean());
        if (o.has("has_twinkle")) m.put("has-twinkle", o.get("has_twinkle").getAsBoolean());
        if (colors.size() > 1 || fades.size() > 1) notes.add("zMenu gives a firework explosion only one color and one fade color, the others were left out");
        return m;
    }

    private static void container(JsonElement v, Map<String, Object> components, Notes notes, int depth, List<String> left, String key) {
        List<Object> out = new ArrayList<>();
        for (JsonElement x : ComponentJson.list(v)) {
            JsonObject o = ComponentJson.object(x);
            Map<String, Object> nested = nested(o.get("item"), notes, depth);
            if (nested == null) continue;
            Map<String, Object> slotted = Yaml.map();
            slotted.put("slot", ComponentJson.integer(o.get("slot"), 0));
            slotted.putAll(nested);
            out.add(slotted);
        }
        if (out.isEmpty()) left.add(key);
        else components.put("container", out);
    }

    private static void nestedList(String key, JsonElement v, Map<String, Object> components, Notes notes, int depth, List<String> left) {
        List<Object> out = new ArrayList<>();
        for (JsonElement x : ComponentJson.list(v)) {
            Map<String, Object> nested = nested(x, notes, depth);
            if (nested != null) out.add(nested);
        }
        if (out.isEmpty()) left.add(key);
        else components.put(ComponentJson.key(key), out);
    }

    private static Map<String, Object> nested(JsonElement v, Notes notes, int depth) {
        if (depth >= MAX_DEPTH) {
            notes.add("Items nested deeper than " + MAX_DEPTH + " levels were left out");
            return null;
        }
        ItemStack stack = ComponentJson.item(v);
        if (stack == null || stack.isEmpty()) return null;
        MenuItemInfo info = MenuItemInfo.of(stack);
        return info == null ? null : ZMenuExport.item(info, notes, depth + 1);
    }

    private static Map<String, Object> book(JsonElement v, Notes notes) {
        JsonObject o = ComponentJson.object(v);
        Map<String, Object> m = Yaml.map();
        String title = filterable(o.get("title"));
        if (title != null) m.put("title", title);
        String author = ComponentJson.string(o.get("author"));
        if (author != null) m.put("author", author);
        int generation = Math.max(0, Math.min(3, ComponentJson.integer(o.get("generation"), 0)));
        m.put("generation", new Yaml.Raw(GENERATIONS[generation]));
        List<Object> pages = new ArrayList<>();
        for (JsonElement p : ComponentJson.list(o.get("pages"))) {
            JsonElement raw = p.isJsonObject() && p.getAsJsonObject().has("raw") ? p.getAsJsonObject().get("raw") : p;
            StyledText text = ComponentJson.text(raw);
            Map<String, Object> page = Yaml.map();
            page.put("raw", text == null ? "" : LegacyWriter.write(text, Dialects.SECTION, notes));
            pages.add(page);
        }
        if (!pages.isEmpty()) m.put("pages", pages);
        return m;
    }

    private static Map<String, Object> writable(JsonElement v) {
        JsonObject o = ComponentJson.object(v);
        Map<String, Object> m = Yaml.map();
        List<Object> pages = new ArrayList<>();
        for (JsonElement p : ComponentJson.list(o.get("pages"))) {
            String raw = filterable(p);
            Map<String, Object> page = Yaml.map();
            page.put("raw", raw == null ? "" : raw);
            pages.add(page);
        }
        m.put("pages", pages);
        return m;
    }

    private static String filterable(JsonElement e) {
        if (e == null) return null;
        if (e.isJsonObject() && e.getAsJsonObject().has("raw")) return ComponentJson.string(e.getAsJsonObject().get("raw"));
        return ComponentJson.string(e);
    }

    private static Object instrument(JsonElement v, Notes notes) {
        if (v.isJsonPrimitive()) return v.getAsString();
        JsonObject o = ComponentJson.object(v);
        Map<String, Object> m = Yaml.map();
        JsonElement sound = o.get("sound_event");
        String soundId = sound != null && sound.isJsonObject() ? ComponentJson.string(sound.getAsJsonObject().get("sound_id")) : ComponentJson.string(sound);
        if (soundId != null) m.put("sound-event", soundId);
        if (o.has("use_duration")) m.put("use-duration", o.get("use_duration").getAsDouble());
        if (o.has("range")) m.put("range", o.get("range").getAsDouble());
        StyledText description = ComponentJson.text(o.get("description"));
        if (description != null) m.put("description", ZMenuWriter.title(description, notes));
        return m;
    }

    private static void consumable(JsonElement v, Map<String, Object> components, Notes notes, List<String> left) {
        JsonObject o = ComponentJson.object(v);
        List<Object> effects = effects(o.get("on_consume_effects"), notes);
        if (effects.isEmpty()) {
            left.add("minecraft:consumable");
            return;
        }
        Map<String, Object> m = Yaml.map();
        if (o.has("consume_seconds")) m.put("consume-seconds", o.get("consume_seconds").getAsDouble());
        String animation = ComponentJson.string(o.get("animation"));
        if (animation != null) m.put("animation", animation);
        JsonElement sound = o.get("sound");
        String soundId = sound != null && sound.isJsonObject() ? ComponentJson.string(sound.getAsJsonObject().get("sound_id")) : ComponentJson.string(sound);
        if (soundId != null) m.put("consume-sound", soundId);
        if (o.has("has_consume_particles")) m.put("has-consume-particles", o.get("has_consume_particles").getAsBoolean());
        m.put("on-consume-effects", effects);
        components.put("consumable", m);
    }

    private static List<Object> effects(JsonElement v, Notes notes) {
        List<Object> out = new ArrayList<>();
        for (JsonElement x : ComponentJson.list(v)) {
            JsonObject o = ComponentJson.object(x);
            String type = ComponentJson.string(o.get("type"));
            if (type == null) continue;
            if (type.startsWith("minecraft:")) type = type.substring("minecraft:".length());
            Map<String, Object> m = Yaml.map();
            m.put("type", type);
            switch (type) {
                case "apply_effects" -> {
                    m.put("potion-effects", potionEffects(o.get("effects"), notes));
                    if (o.has("probability")) m.put("probability", o.get("probability").getAsDouble());
                }
                case "remove_effects" -> m.put("effects", ComponentJson.yaml(o.get("effects"), false));
                case "teleport_randomly" -> {
                    if (o.has("diameter")) m.put("diameter", o.get("diameter").getAsDouble());
                }
                case "play_sound" -> {
                    JsonElement sound = o.get("sound");
                    m.put("sound", sound != null && sound.isJsonObject() ? ComponentJson.string(sound.getAsJsonObject().get("sound_id")) : ComponentJson.string(sound));
                }
                default -> {
                }
            }
            out.add(m);
        }
        return out;
    }

    private static List<Object> potionEffects(JsonElement v, Notes notes) {
        List<Object> out = new ArrayList<>();
        for (JsonElement x : ComponentJson.list(v)) {
            JsonObject o = ComponentJson.object(x);
            String id = ComponentJson.string(o.get("id"));
            if (id == null) continue;
            int amplifier = ComponentJson.integer(o.get("amplifier"), 0);
            Map<String, Object> m = Yaml.map();
            m.put("id", id);
            m.put("duration", ComponentJson.integer(o.get("duration"), 0));
            if (amplifier > 0) m.put("amplified", true);
            if (o.has("ambient")) m.put("ambient", o.get("ambient").getAsBoolean());
            if (o.has("show_particles")) m.put("show-particles", o.get("show_particles").getAsBoolean());
            if (o.has("show_icon")) m.put("show-icon", o.get("show_icon").getAsBoolean());
            if (amplifier > 1) notes.add("zMenu stores effect levels only as I or II, higher levels were set to II");
            out.add(m);
        }
        return out;
    }

    private static void customData(JsonElement v, Map<String, Object> components, Notes notes) {
        JsonObject o = ComponentJson.object(v);
        Map<String, Object> m = Yaml.map();
        boolean other = false;
        for (Map.Entry<String, JsonElement> e : o.entrySet()) {
            if (!e.getKey().equals("PublicBukkitValues")) {
                other = true;
                continue;
            }
            for (Map.Entry<String, JsonElement> p : ComponentJson.object(e.getValue()).entrySet()) {
                if (p.getValue().isJsonPrimitive()) m.put(p.getKey(), ComponentJson.primitive(p.getValue().getAsJsonPrimitive()));
                else other = true;
            }
        }
        if (!m.isEmpty()) components.put("custom-data", m);
        if (other) notes.add("zMenu can only set plugin data (PersistentDataContainer values), other custom data was left out");
    }

    private static UUID uuid(JsonElement e) {
        if (e == null) return null;
        try {
            if (e.isJsonPrimitive()) return UUID.fromString(e.getAsString());
            List<Integer> a = ComponentJson.ints(e);
            if (a.size() != 4) return null;
            return new UUID(((long) a.get(0) << 32) | (a.get(1) & 0xFFFFFFFFL), ((long) a.get(2) << 32) | (a.get(3) & 0xFFFFFFFFL));
        } catch (Throwable t) {
            return null;
        }
    }
}
