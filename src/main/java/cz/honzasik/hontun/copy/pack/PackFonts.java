package cz.honzasik.hontun.copy.pack;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

final class PackFonts {
    static final String DEFAULT = "minecraft:default";
    private static final String INTERNAL = "_iainternal", SHEETS = "font_atlas/", SHIFT = "nexo:shift", PLAIN = "minecraft:include/";
    private static final int[] SHIFTS = {0xE101, 0xE121};
    private static final int ANY = -1;
    private static final int LETTERS = 24;
    private static final int CELLS = 64;
    private static final int SIDE = 256;

    static final class Glyph {
        final String font, source;
        final int height, ascent;
        final List<String> rows;
        final byte[] image;
        String id = "", space = "", texture;

        Glyph(String font, String source, int height, int ascent, List<String> rows, byte[] image) {
            this.font = font;
            this.source = source;
            this.height = height;
            this.ascent = ascent;
            this.rows = rows;
            this.image = image;
            this.texture = source;
        }

        String code() {
            return String.format("%04x", (int) rows.getFirst().charAt(0));
        }
    }

    private record Sheet(String texture, int height, int ascent, List<int[]> rows, int count) {}

    final List<Glyph> nexo = new ArrayList<>(), itemsAdder = new ArrayList<>();
    final Map<String, JsonObject> nexoFonts = new TreeMap<>(), itemsAdderFonts = new TreeMap<>();
    int several, sheets;

    private final PackFiles files;
    private final Map<String, Set<Integer>> reached = new HashMap<>();
    private final Set<JsonObject> forNexo = Collections.newSetFromMap(new IdentityHashMap<>());
    private final Set<JsonObject> forItemsAdder = Collections.newSetFromMap(new IdentityHashMap<>());
    private Map<Object, String> originals;

    PackFonts(PackFiles files) throws IOException {
        this.files = files;
        for (String path : files.effective.keySet()) {
            String id = Ref.id(path, "font", ".json");
            if (id == null || Ref.space(id).equals(INTERNAL) || id.equals(SHIFT)) continue;
            JsonObject font = files.json(path);
            if (font == null) continue;
            boolean same = true;
            for (String layer : files.overlays) same &= !files.has(layer, path) || font.equals(files.json(layer, path));
            same &= !files.has(PackFiles.BASE, path) || font.equals(files.json(PackFiles.BASE, path));
            boolean uniform = id.equals("minecraft:uniform");
            if (!same && !uniform) several++;
            if (!uniform) font(id, font, same);
            JsonObject left = same ? strip(font, forNexo, true, false) : font;
            if (left != font) nexoFonts.put(path, left);
            left = uniform && files.uniform ? new JsonObject() : strip(font, forItemsAdder, false, files.itemsAdder);
            if (left != font) itemsAdderFonts.put(path, left);
        }
    }

    private void font(String id, JsonObject font, boolean same) throws IOException {
        List<JsonObject> providers = new ArrayList<>();
        Map<String, Integer> below = new HashMap<>();
        int full = -1;
        for (JsonElement e : Json.list(font, "providers")) {
            if (!(e instanceof JsonObject p)) continue;
            String type = Json.type(p);
            if (type.equals("ttf") || type.equals("unihex")) full = providers.size();
            if (type.equals("reference")) below.put(Ref.full(Json.text(p, "id")), providers.size());
            providers.add(p);
        }
        below.remove(SHIFT);
        Set<Integer> defined = new HashSet<>();
        for (int i = 0; i < providers.size(); i++) {
            JsonObject p = providers.get(i);
            Set<Integer> chars = chars(p);
            Sheet s = sheet(p, chars);
            if (s != null && i > full && Collections.disjoint(defined, chars) && !hidden(chars, i, below)) convert(id, p, s, same);
            defined.addAll(chars);
        }
    }

    private boolean hidden(Set<Integer> chars, int at, Map<String, Integer> below) throws IOException {
        for (var e : below.entrySet()) {
            if (e.getValue() < at) continue;
            Set<Integer> there = reach(e.getKey());
            for (int c : chars) if (there.contains(c) || there.contains(ANY) || !own(c)) return true;
        }
        return false;
    }

    private Set<Integer> reach(String root) throws IOException {
        Set<Integer> have = reached.get(root);
        if (have != null) return have;
        Set<Integer> out = new HashSet<>();
        Set<String> seen = new HashSet<>(Set.of(root));
        List<String> open = new ArrayList<>(seen);
        while (!open.isEmpty()) {
            String font = open.removeLast();
            if (!font.startsWith(PLAIN)) for (int c = SHIFTS[0]; c <= SHIFTS[1]; c++) out.add(c);
            for (JsonElement e : Json.list(files.json(Ref.file(font, "font", ".json")), "providers")) {
                if (!(e instanceof JsonObject p)) continue;
                String type = Json.type(p), id = Ref.full(Json.text(p, "id"));
                out.addAll(chars(p));
                if (type.equals("ttf") || type.equals("unihex")) out.add(ANY);
                if (type.equals("reference") && seen.add(id)) open.add(id);
            }
        }
        reached.put(root, out);
        return out;
    }

    private static boolean own(int c) {
        return c >= 0xE000 && c <= 0xF8FF;
    }

    private static boolean shared(String texture) {
        return Ref.space(texture).equals(INTERNAL) && Ref.path(texture).startsWith(SHEETS);
    }

    private Sheet sheet(JsonObject p, Set<Integer> chars) throws IOException {
        if (!Json.type(p).equals("bitmap") || p.has("filter") || chars.isEmpty()) return null;
        String file = Json.text(p, "file");
        int height = (int) Json.number(p, "height", 8), ascent = (int) Json.number(p, "ascent", 0);
        if (!file.endsWith(".png") || height <= 0 || ascent > height || !files.has("assets/" + Ref.space(file) + "/textures/" + Ref.path(file))) return null;
        String full = Ref.full(file);
        int letters = 0;
        for (int c : chars) {
            if (own(c) || shared(full)) continue;
            if (!rare(c)) return null;
            letters++;
        }
        if (letters > LETTERS) return null;
        List<int[]> rows = new ArrayList<>();
        for (JsonElement row : Json.list(p, "chars")) rows.add(row instanceof JsonPrimitive r ? r.getAsString().codePoints().toArray() : new int[0]);
        for (int[] row : rows) if (row.length == 0 || row.length != rows.getFirst().length) return null;
        byte[] image = files.bytes("assets/" + Ref.space(file) + "/textures/" + Ref.path(file));
        if (!Png.png(image) || Png.width(image) / rows.getFirst().length > SIDE || Png.height(image) / rows.size() > SIDE) return null;
        return new Sheet(full.substring(0, full.length() - 4), height, ascent, rows, chars.size());
    }

    private static boolean rare(int c) {
        return c >= 0x0590 && c <= 0x1CFF || c >= 0x3040 && c <= 0xD7FF && (c < 0xA720 || c > 0xA7FF) && (c < 0xAB30 || c > 0xAB6F);
    }

    private static Set<Integer> chars(JsonObject p) {
        Set<Integer> out = new HashSet<>();
        String type = Json.type(p);
        if (type.equals("bitmap")) {
            for (JsonElement row : Json.list(p, "chars")) if (row instanceof JsonPrimitive r) r.getAsString().codePoints().filter(c -> c != 0).forEach(out::add);
        } else if (type.equals("space")) {
            JsonObject advances = Json.child(p, "advances");
            if (advances != null) for (String c : advances.keySet()) if (!c.isEmpty()) out.add(c.codePointAt(0));
        }
        return out;
    }

    private void convert(String font, JsonObject provider, Sheet s, boolean same) throws IOException {
        boolean here = font.equals(DEFAULT), shared = shared(s.texture());
        if (Ref.space(s.texture()).equals(INTERNAL) && !shared) return;
        List<String> rows = s.rows().stream().map(r -> new String(r, 0, r.length)).toList();
        if (s.count() == 1 && s.rows().size() == 1 && s.rows().getFirst().length == 1) {
            Glyph g = new Glyph(font, s.texture(), s.height(), s.ascent(), rows, null);
            take(provider, same ? List.of(g) : List.of(), here ? List.of(g) : List.of());
            return;
        }
        List<Glyph> cells = shared || here && s.count() <= CELLS ? cells(font, s, shared) : null;
        if (cells == null) cells = List.of();
        if (here && cells.isEmpty()) sheets++;
        if (shared) take(provider, same ? cells : List.of(), here ? cells : List.of());
        else take(provider, same ? List.of(new Glyph(font, s.texture(), s.height(), s.ascent(), rows, null)) : List.of(), cells);
    }

    private void take(JsonObject provider, List<Glyph> forNexo, List<Glyph> forItemsAdder) {
        if (!forNexo.isEmpty()) this.forNexo.add(provider);
        if (!forItemsAdder.isEmpty()) this.forItemsAdder.add(provider);
        nexo.addAll(forNexo);
        for (Glyph g : forItemsAdder) if (!Ref.space(g.source).equals(INTERNAL)) itemsAdder.add(g);
    }

    private List<Glyph> cells(String font, Sheet s, boolean shared) throws IOException {
        Png.Picture image = Png.read(files.bytes(Ref.file(s.texture(), "textures", ".png")));
        int columns = s.rows().getFirst().length;
        if (image == null) return null;
        int w = image.width() / columns, h = image.height() / s.rows().size();
        if (w <= 0 || h <= 0 || w > SIDE || h > SIDE) return null;
        List<Glyph> out = new ArrayList<>();
        int n = 0;
        for (int y = 0; y < s.rows().size(); y++) {
            for (int x = 0; x < columns; x++) {
                int c = s.rows().get(y)[x];
                if (c == 0) continue;
                n++;
                Png.Picture cell = image.cut(x * w, y * h, w, h);
                String original = shared ? original(cell) : null;
                String source = original != null ? original : shared ? "" : s.texture() + "_" + n;
                boolean whole = original != null && size(original, w, h);
                out.add(new Glyph(font, source, s.height(), s.ascent(), List.of(Character.toString(c)), whole ? null : Png.write(cell)));
            }
        }
        return out;
    }

    private boolean size(String texture, int w, int h) throws IOException {
        byte[] b = files.bytes(Ref.file(texture, "textures", ".png"));
        return Png.width(b) == w && Png.height(b) == h;
    }

    private String original(Png.Picture cell) throws IOException {
        if (originals == null) {
            originals = new HashMap<>();
            for (String path : files.effective.keySet()) {
                String id = Ref.id(path, "textures", ".png");
                if (id == null || Ref.space(id).equals(INTERNAL) && Ref.path(id).startsWith(SHEETS)) continue;
                byte[] b = files.bytes(path);
                if (Png.width(b) > SIDE || Png.height(b) > SIDE) continue;
                Png.Picture p = Png.read(b);
                Object ink = p == null ? null : p.ink();
                if (ink == null) continue;
                String have = originals.get(ink);
                if (have == null || rank(id) < rank(have)) originals.put(ink, id);
            }
        }
        Object ink = cell.ink();
        return ink == null ? null : originals.get(ink);
    }

    private static int rank(String id) {
        String path = Ref.path(id);
        return (Ref.space(id).equals(INTERNAL) ? 4 : 0) + (path.contains("font") || path.contains("gui") || path.contains("emoji") ? 0 : 1);
    }

    private JsonObject strip(JsonObject font, Set<JsonObject> gone, boolean shift, boolean internal) {
        JsonArray providers = Json.list(font, "providers"), left = new JsonArray();
        Set<Integer> moved = new HashSet<>();
        boolean changed = false;
        for (JsonElement e : providers) {
            JsonObject p = e instanceof JsonObject o ? o : null;
            if (p != null && gone.contains(p)) {
                moved.addAll(chars(p));
                changed = true;
                continue;
            }
            if (p != null && (shift && Json.type(p).equals("reference") && Json.text(p, "id").equals(SHIFT)
                || internal && Json.type(p).equals("bitmap") && Ref.space(Json.text(p, "file")).equals(INTERNAL))) {
                changed = true;
                continue;
            }
            JsonObject rest = p == null || moved.isEmpty() ? p : without(p, moved);
            changed |= rest != p;
            if (rest != null) left.add(rest);
        }
        return changed ? Json.with(font, "providers", left) : font;
    }

    private static JsonObject without(JsonObject p, Set<Integer> moved) {
        Set<Integer> chars = chars(p);
        if (Collections.disjoint(moved, chars)) return p;
        if (moved.containsAll(chars)) return null;
        if (Json.type(p).equals("space")) {
            JsonObject advances = new JsonObject(), all = Json.child(p, "advances");
            for (String c : all.keySet()) if (!moved.contains(c.codePointAt(0))) advances.add(c, all.get(c));
            return Json.with(p, "advances", advances);
        }
        JsonArray rows = new JsonArray();
        for (JsonElement row : Json.list(p, "chars")) {
            if (!(row instanceof JsonPrimitive r)) continue;
            int[] codes = r.getAsString().codePoints().map(c -> moved.contains(c) ? 0 : c).toArray();
            rows.add(new String(codes, 0, codes.length));
        }
        return Json.with(p, "chars", rows);
    }

    static boolean empty(JsonObject font) {
        return Json.list(font, "providers").isEmpty();
    }
}
