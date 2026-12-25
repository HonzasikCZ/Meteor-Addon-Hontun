package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class PackArmor {
    record Part(String end, String slot, String layer, String material) {}

    static final List<Part> PARTS = List.of(
        new Part("helmet", "HEAD", "humanoid", "netherite_helmet"),
        new Part("chestplate", "CHEST", "humanoid", "netherite_chestplate"),
        new Part("leggings", "LEGS", "humanoid_leggings", "netherite_leggings"),
        new Part("boots", "FEET", "humanoid", "netherite_boots"),
        new Part("elytra", "CHEST", "wings", "elytra"),
        new Part("wolf_armor", "BODY", "wolf_body", "wolf_armor"),
        new Part("horse_armor", "BODY", "horse_body", "leather_horse_armor"),
        new Part("llama_armor", "BODY", "llama_body", "white_carpet"),
        new Part("nautilus_armor", "BODY", "nautilus_body", "netherite_nautilus_armor"),
        new Part("harness", "BODY", "happy_ghast_body", "white_harness"));

    static final class Suit {
        final String id, path;
        final Set<String> layers;
        final Map<String, String> plain = new TreeMap<>();
        final Set<String> textures = new HashSet<>();
        boolean used;

        Suit(String id, String path, JsonObject layers, PackFiles files) {
            this.id = id;
            this.path = path;
            this.layers = layers.keySet();
            for (String layer : this.layers) {
                JsonArray all = Json.list(layers, layer);
                for (JsonElement e : all) {
                    String name = e instanceof JsonObject o ? Ref.full(Json.text(o, "texture")) : "";
                    if (name.isEmpty()) continue;
                    String texture = Ref.space(name) + ":entity/equipment/" + layer + "/" + Ref.path(name);
                    textures.add(texture);
                    if (all.size() == 1 && e.getAsJsonObject().size() == 1 && files.has(Ref.file(texture, "textures", ".png"))) plain.put(layer, texture);
                }
            }
        }

        boolean whole() {
            return !plain.isEmpty() && plain.size() == layers.size();
        }
    }

    final Map<String, Suit> suits = new TreeMap<>();

    PackArmor(PackFiles files, Vanilla vanilla) throws IOException {
        for (String path : files.effective.keySet()) {
            String id = Ref.id(path, "equipment", ".json");
            if (id == null || Ref.space(id).equals("minecraft") && vanilla.json(path) != null || Ref.space(id).equals("nexo") && Ref.path(id).startsWith("forest")) continue;
            JsonObject layers = Json.child(files.json(path), "layers");
            if (layers != null) suits.put(id, new Suit(id, path, layers, files));
        }
    }

    static Part part(String name) {
        for (Part p : PARTS) if (name.equals(p.end()) || name.endsWith("_" + p.end())) return p;
        return null;
    }

    private static String bare(String name) {
        String s = name.replace("_", "").replace("-", "").replace(".", "");
        for (boolean cut = true; cut; ) {
            cut = false;
            for (String end : List.of("armor", "armour", "set", "suit")) {
                if (s.length() <= end.length() || !s.endsWith(end)) continue;
                s = s.substring(0, s.length() - end.length());
                cut = true;
            }
        }
        return s;
    }

    void match(List<PackItem> items) {
        for (PackItem i : items) {
            if (!i.asset.isEmpty()) {
                Suit seen = suits.get(i.asset);
                if (seen != null) seen.used = true;
                else i.asset = "";
                if (!i.asset.isEmpty()) continue;
            }
            for (String source : List.of(i.definition, i.look.model)) {
                String name = Ref.last(Ref.path(source));
                Part p = part(name);
                if (source.isEmpty() || p == null || name.length() <= p.end().length() + 1) continue;
                Suit suit = find(Ref.space(source), name.substring(0, name.length() - p.end().length() - 1), name, p);
                if (suit == null) continue;
                i.asset = suit.id;
                i.slot = p.slot();
                suit.used = true;
                break;
            }
        }
    }

    private Suit find(String space, String set, String name, Part p) {
        String key = bare(set), whole = bare(name);
        List<Suit> near = new ArrayList<>(), far = new ArrayList<>();
        for (Suit s : suits.values()) {
            if (!s.layers.contains(p.layer())) continue;
            String have = bare(Ref.last(Ref.path(s.id)));
            if (have.equals(whole) && Ref.space(s.id).equals(space)) return s;
            if (have.equals(key)) (Ref.space(s.id).equals(space) ? near : far).add(s);
        }
        return near.size() == 1 ? near.getFirst() : near.isEmpty() && far.size() == 1 ? far.getFirst() : null;
    }
}
