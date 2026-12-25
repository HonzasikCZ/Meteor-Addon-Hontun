package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;

import java.io.BufferedOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.Deflater;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

final class NexoExport {
    private static final long MAX = 2L << 30;
    private static final String DYE = "'dye'";
    private static final Map<String, String> WORN = new LinkedHashMap<>();

    static {
        WORN.put("humanoid", "layer1");
        WORN.put("humanoid_leggings", "layer2");
        WORN.put("humanoid_baby", "humanoid_baby");
        WORN.put("wings", "elytra");
        WORN.put("wolf_body", "wolf_armor");
        WORN.put("llama_body", "llama_armor");
        WORN.put("horse_body", "horse_armor");
        WORN.put("nautilus_body", "nautilus_armor");
        WORN.put("happy_ghast_body", "harness");
        for (String mob : List.of("camel", "donkey", "horse", "mule", "pig", "skeleton_horse", "strider", "zombie_horse", "nautilus", "camel_husk")) {
            WORN.put(mob + "_saddle", mob + "_saddle");
        }
    }

    private final PackExport.Pack pack;
    private final PackFiles files;
    private final Vanilla vanilla;
    private final Patches patches = new Patches();
    private final List<String> layers = new ArrayList<>();
    private final Map<String, String> sets = new TreeMap<>();
    private final Set<String> blocks = new HashSet<>();
    private final Map<String, String> tints = new HashMap<>();
    private int exact;

    private NexoExport(PackExport.Pack pack, Vanilla vanilla) {
        this.pack = pack;
        this.files = pack.files;
        this.vanilla = vanilla;
        layers.add(PackFiles.BASE);
        layers.addAll(files.overlays);
    }

    static Output write(PackExport.Pack p, Path dir, Vanilla vanilla) throws IOException {
        Output out = new Output(Target.NEXO);
        NexoExport e = new NexoExport(p, vanilla);
        e.suits();
        e.items(out, dir);
        e.glyphs(out, dir);
        e.blocks();
        e.sounds();
        e.zip(out, dir);
        if (p.guessed > 0) out.notes.add(PackExport.count(p.guessed, "item") + " had no known base item, so a fitting one or paper is set");
        if (e.exact > 0) out.notes.add(PackExport.count(e.exact, "item") + " got the look straight from the pack, Nexo has no setting for it");
        if (p.items.bones > 0) out.notes.add(PackExport.count(p.items.bones, "mob model part") + " stayed only in the pack, not in the configs");
        if (p.items.samples > 0) out.notes.add("Nexo's own sample items are left out");
        if (p.fonts.several > 0) out.notes.add("Glyphs of " + PackExport.count(p.fonts.several, "font") + " stayed only in the pack, they differ between game versions");
        PackExport.leftOut(p, out.notes);
        return out;
    }

    private void suits() throws IOException {
        Set<String> taken = new HashSet<>();
        Set<PackArmor.Suit> ours = new LinkedHashSet<>();
        for (PackArmor.Suit s : pack.armor.suits.values()) {
            if (s.used && s.whole() && WORN.keySet().containsAll(s.layers) && (s.layers.size() == 1 || !s.layers.contains("wings"))) ours.add(s);
        }
        for (boolean more = true; more; ) {
            Set<String> shared = new HashSet<>();
            for (PackArmor.Suit s : pack.armor.suits.values()) if (!ours.contains(s)) shared.addAll(s.textures);
            more = ours.removeIf(s -> !Collections.disjoint(s.textures, shared));
        }
        for (PackArmor.Suit s : ours) {
            String path = Ref.path(s.id), id = path;
            for (int n = 1; !free(s, id) || !taken.add(id); n++) id = Ref.space(s.id) + "_" + path + (n == 1 ? "" : "_" + n);
            sets.put(s.id, id);
            for (String texture : s.textures) {
                for (String ext : List.of(".png", ".png.mcmeta")) {
                    String file = Ref.file(texture, "textures", ext);
                    if (files.has(file) && !files.effective.get(file).equals(PackFiles.BASE)) patches.copy(PackFiles.BASE, file, files.effective.get(file));
                }
            }
            for (String layer : layers) {
                patches.drop(layer, s.path);
                patches.drop(layer, Ref.file(s.id, "models/equipment", ".json"));
            }
        }
    }

    private boolean free(PackArmor.Suit s, String id) {
        for (var e : s.plain.entrySet()) {
            String to = "nexo:entity/equipment/" + e.getKey() + "/" + id;
            if (!to.equals(e.getValue()) && files.has(Ref.file(to, "textures", ".png"))) return false;
        }
        return true;
    }

    private boolean own(PackItem i) throws IOException {
        if (!pack.items.fits(i, tints.getOrDefault(i.material, vanilla.tints(i.material)))) return false;
        return i.cmd.none() && i.definition.isEmpty() || i.base != null && able(i) && pack.items.fits(i, usual(i.base));
    }

    private String usual(PackItems.Base b) {
        String tints = vanilla.tints(b.item);
        return b.changed && !tints.contains(DYE) ? b.tints : tints;
    }

    private void tints() throws IOException {
        for (PackItems.Base b : pack.items.bases.values()) {
            String usual = usual(b);
            boolean stays = b.bones || b.internal;
            for (PackItem i : b.items) stays |= !able(i) || !pack.items.fits(i, usual);
            tints.put(b.item, stays && !usual.contains(DYE) ? "" : usual);
        }
    }

    private boolean able(PackItem i) {
        if (i.holder == null || i.cmd.number() == null) return false;
        return switch (i.look.shape) {
            case PLAIN, CAST, USE -> true;
            case BOW -> !i.material.equals("crossbow") && pull(i.look);
            case CROSSBOW -> i.material.equals("crossbow") && pull(i.look);
            case OTHER -> false;
        };
    }

    private static boolean pull(Look look) {
        int n = look.at.length;
        for (int i = 1; i < n; i++) if (Math.abs(look.at[i] - Math.min(Math.round((i + 1) * 100.0 / n) / 100.0, 0.9)) > 0.101) return false;
        return n > 0;
    }

    private void items(Output out, Path dir) throws IOException {
        Map<String, Map<String, Object>> groups = new TreeMap<>();
        Set<JsonObject> gone = Collections.newSetFromMap(new IdentityHashMap<>());
        tints();
        for (PackItem i : pack.items()) {
            boolean own = own(i);
            if ((own || i.base == null) && i.holder != null) gone.add(i.holder);
            if (!own && i.look.shape == Look.Shape.OTHER) exact++;
            PackExport.group(groups, i.space, i.id, item(i, own));
        }
        for (var g : groups.entrySet()) PackExport.config(out, dir, "Nexo/items/" + pack.name + "/" + g.getKey() + ".yml", g.getValue());
        for (PackItems.Base b : pack.items.bases.values()) base(b, gone);
        for (var e : files.effective.entrySet()) {
            String id = Ref.id(e.getKey(), "items", ".json");
            if (id == null || e.getValue().equals(PackFiles.BASE) || Ref.space(id).equals(PackItems.INTERNAL)) continue;
            if (Ref.space(id).equals("minecraft") && pack.items.bases.containsKey(Ref.path(id))) continue;
            patches.copy(PackFiles.BASE, e.getKey(), e.getValue());
            for (String m : new Look(Json.child(files.json(e.getKey()), "model")).models) keep(m, 0);
        }
    }

    private Map<String, Object> item(PackItem i, boolean own) throws IOException {
        Map<String, Object> out = Yaml.map(), components = Yaml.map();
        out.put("itemname", i.name);
        out.put("material", i.material.toUpperCase(Locale.ROOT));
        if (own) {
            Look l = i.look;
            Map<String, Object> p = Yaml.map();
            p.put("model", l.model);
            if (!l.pull.isEmpty()) p.put("pulling_models", l.pull);
            if (!l.arrow.isEmpty()) p.put("charged_model", l.arrow);
            if (!l.rocket.isEmpty()) p.put("firework_model", l.rocket);
            if (l.shape == Look.Shape.CAST) p.put("cast_model", l.active);
            if (l.shape == Look.Shape.USE) p.put(i.material.equals("trident") ? "throwing_model" : "blocking_model", l.active);
            if (!i.flag("hand_animation_on_swap", true)) p.put("hand_swap_animation", false);
            if (i.flag("oversized_in_gui", false)) p.put("oversized_in_gui", true);
            if (i.cmd.number() != null) p.put("custom_model_data", i.cmd.number());
            for (String m : l.models) keep(m, 0);
            out.put("Pack", p);
        } else {
            if (i.base == null) components.put("item_model", i.definition.isEmpty() ? definition(i) : i.definition);
            if (!i.cmd.none()) components.put("custom_model_data", i.cmd.yaml());
        }
        if (sets.containsKey(i.asset)) {
            Map<String, Object> armor = Yaml.map();
            armor.put("id", sets.get(i.asset));
            for (var w : WORN.entrySet()) {
                String texture = pack.armor.suits.get(i.asset).plain.get(w.getKey());
                if (texture != null) armor.put(w.getValue(), texture);
            }
            out.put("CustomArmor", armor);
        }
        if (!i.asset.isEmpty()) {
            Map<String, Object> worn = Yaml.map();
            worn.put("slot", i.slot);
            worn.put("asset_id", i.asset);
            components.put("equippable", worn);
        }
        if (!components.isEmpty()) out.put("Components", components);
        if (i.block != null) {
            Map<String, Object> block = Yaml.map(), mechanics = Yaml.map();
            block.put("type", i.block.kind.nexo);
            block.put("model", placed(i));
            if (!i.block.turned.isEmpty()) block.put("directional", Map.of("type", i.block.turned));
            if (!i.block.looks.isEmpty()) block.put("variants", i.block.looks.stream().map(PackBlocks.Turn::yaml).toList());
            for (PackBlocks.Turn t : i.block.looks) keep(t.model(), 0);
            keep(i.block.model, 0);
            mechanics.put("custom_block", block);
            out.put("Mechanics", mechanics);
        }
        return out;
    }

    private String definition(PackItem i) throws IOException {
        JsonObject root = new JsonObject();
        root.add("model", i.look.json);
        for (String key : List.of("hand_animation_on_swap", "oversized_in_gui")) if (i.root != null && i.root.has(key)) root.add(key, i.root.get(key));
        String id = pack.name + ":look/" + i.space + "/" + i.id;
        patches.put(PackFiles.BASE, Ref.file(id, "items", ".json"), Json.bytes(root));
        for (String m : i.look.models) keep(m, 0);
        return id;
    }

    private String placed(PackItem i) {
        String type = i.block.kind.nexo + "|";
        if (blocks.add(type + i.block.model)) return i.block.model;
        for (PackBlocks.Turn t : i.block.looks) if (blocks.add(type + t.model())) return t.model();
        JsonObject copy = new JsonObject();
        copy.addProperty("parent", i.block.model);
        String id = pack.name + ":block/" + i.id;
        patches.put(PackFiles.BASE, Ref.file(id, "models", ".json"), Json.bytes(copy));
        return id;
    }

    private void keep(String model, int depth) throws IOException {
        String path = Ref.file(model, "models", ".json");
        if (depth > 32 || files.has(PackFiles.BASE, path) || patches.has(PackFiles.BASE, path) || !files.has(path)) return;
        patches.copy(PackFiles.BASE, path, files.effective.get(path));
        String parent = Json.text(files.json(path), "parent");
        if (!parent.isEmpty()) keep(Ref.full(parent), depth + 1);
    }

    private void base(PackItems.Base b, Set<JsonObject> converted) throws IOException {
        Set<JsonObject> gone = Collections.newSetFromMap(new IdentityHashMap<>());
        gone.addAll(b.samples);
        boolean stays = b.bones || b.internal;
        for (PackItem i : b.items) {
            if (converted.contains(i.holder)) gone.add(i.holder);
            else stays = true;
        }
        if (!stays) gone.addAll(b.resets);
        String path = "assets/minecraft/items/" + b.item + ".json";
        for (String layer : layers) patches.drop(layer, path);
        if (stays || b.changed) patches.put(PackFiles.BASE, path, Json.bytes(Json.with(b.root, "model", Choice.prune(b.model, gone))));
        String old = "assets/minecraft/models/item/" + b.item + ".json";
        for (String layer : layers) {
            JsonObject have = files.json(layer, old);
            if (have == null) continue;
            JsonObject left = PackExport.legacy(have, b.known, vanilla.json(old), files);
            if (left == null) patches.drop(layer, old);
            else if (left != have) patches.put(layer, old, Json.bytes(left));
        }
    }

    private void glyphs(Output out, Path dir) throws IOException {
        Map<String, Map<String, Object>> groups = new TreeMap<>();
        for (PackFonts.Glyph g : pack.fonts.nexo) {
            Map<String, Object> m = Yaml.map();
            m.put("texture", g.texture);
            m.put("height", g.height);
            m.put("ascent", g.ascent);
            m.put("font", g.font);
            m.put("char", PackExport.chars(g.rows));
            if (g.image != null) patches.put(PackFiles.BASE, Ref.file(g.texture, "textures", ".png"), g.image);
            PackExport.group(groups, g.space, g.id, m);
        }
        for (var g : groups.entrySet()) PackExport.config(out, dir, "Nexo/glyphs/" + pack.name + "/" + g.getKey() + ".yml", g.getValue());
        for (var f : pack.fonts.nexoFonts.entrySet()) {
            for (String layer : layers) {
                if (!files.has(layer, f.getKey())) continue;
                if (PackFonts.empty(f.getValue())) patches.drop(layer, f.getKey());
                else patches.put(layer, f.getKey(), Json.bytes(f.getValue()));
            }
        }
    }

    private void blocks() throws IOException {
        for (PackBlocks.Kind kind : PackBlocks.Kind.values()) {
            for (String layer : layers) {
                JsonObject have = files.json(layer, kind.path);
                if (have == null) continue;
                JsonObject left = pack.blocks.strip(kind, have);
                if (left == null) patches.drop(layer, kind.path);
                else if (left != have) patches.put(layer, kind.path, Json.bytes(left));
            }
        }
    }

    private void sounds() throws IOException {
        String path = "assets/minecraft/sounds.json";
        for (String layer : layers) {
            JsonObject have = files.json(layer, path);
            if (have == null) continue;
            JsonObject left = PackExport.sounds(have);
            if (left.isEmpty()) patches.drop(layer, path);
            else if (left != have) patches.put(layer, path, Json.bytes(left));
        }
    }

    private void zip(Output out, Path dir) throws IOException {
        String name = "Nexo/pack/external_packs/" + pack.name + ".zip";
        Path file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        Set<String> used = new HashSet<>();
        long size = 0;
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(Files.newOutputStream(file), 1 << 16))) {
            for (String layer : layers) {
                for (String path : patches.paths(files, layer)) {
                    if (path.equals(PackFiles.META)) continue;
                    byte[] b = patches.bytes(files, layer, path);
                    if (b == null) continue;
                    if ((size += b.length) > MAX) throw new IOException("the pack is too big");
                    put(zip, layer.isEmpty() ? path : layer + "/" + path, b);
                    used.add(layer);
                }
            }
            put(zip, PackFiles.META, Json.bytes(meta(used)));
        }
        out.files.put(name, "");
    }

    private static void put(ZipOutputStream zip, String path, byte[] b) throws IOException {
        boolean text = path.endsWith(".json") || path.endsWith("mcmeta") || path.endsWith("sh");
        zip.setLevel(text ? Deflater.DEFAULT_COMPRESSION : Deflater.BEST_SPEED);
        zip.putNextEntry(new ZipEntry(path));
        zip.write(b);
        zip.closeEntry();
    }

    private JsonObject meta(Set<String> used) {
        JsonArray entries = new JsonArray();
        for (JsonElement e : Json.list(Json.child(files.meta, "overlays"), "entries")) {
            if (e instanceof JsonObject o && used.contains(Json.text(o, "directory")) && !Json.text(o, "directory").isEmpty()) entries.add(formats(o));
        }
        if (entries.isEmpty()) return Json.with(files.meta, "overlays", null);
        JsonObject overlays = new JsonObject();
        overlays.add("entries", entries);
        return Json.with(files.meta, "overlays", overlays);
    }

    private static JsonObject formats(JsonObject entry) {
        int low = format(entry.get("min_format")), high = format(entry.get("max_format"));
        if (low < 0 || high < low) return entry;
        JsonElement old = entry.get("formats");
        int from = format(old instanceof JsonObject o ? o.get("min_inclusive") : old), to = format(old instanceof JsonObject o ? o.get("max_inclusive") : old instanceof JsonArray a && a.size() > 1 ? a.get(1) : old);
        boolean near = from >= 0 && from <= high + 1 && to >= low - 1;
        JsonObject all = new JsonObject();
        all.addProperty("min_inclusive", near ? Math.min(low, from) : low);
        all.addProperty("max_inclusive", near ? Math.max(high, to) : high);
        return Json.with(entry, "formats", all);
    }

    private static int format(JsonElement e) {
        return (int) Json.number(e instanceof JsonArray a && !a.isEmpty() ? a.get(0) : e, -1);
    }
}
