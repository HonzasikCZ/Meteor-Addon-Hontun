package cz.honzasik.hontun.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cz.honzasik.hontun.Hontun;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.Unit;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class PackGlyphs {
    public record Glyph(String font, int code, String file, int height, int ascent, int cells, float advance, String pack) {
        public boolean gap() {
            return file.isEmpty();
        }

        public String image() {
            return file.substring(Math.max(file.lastIndexOf('/'), file.indexOf(':')) + 1);
        }

        public String owner() {
            return PackOrigin.pack(pack);
        }

        public boolean fromGame() {
            return PackOrigin.builtIn(pack);
        }
    }

    interface Sink {
        void glyph(Glyph g);

        void font(String id);
    }

    record Drawn(String file, boolean hex, float size, float down, String skip) {}

    record Sheet(int rows, int columns, List<int[]> letters) {}

    private record Index(int stamp, Map<String, List<Object>> fonts) {}

    static final int MAX_FONT = 8 << 20;
    private static final int MAX_GLYPHS = 200_000;
    private static final int MAX_DEPTH = 8;
    private static final int MAX_TEXT = 20_000;
    private static final int MAX_NAMES = 64;
    private static final Set<String> LETTERS = Set.of("minecraft:font/ascii.png", "minecraft:font/accented.png", "minecraft:font/nonlatin_european.png",
        "minecraft:font/ascii_sga.png", "minecraft:font/asciillager.png");

    private static volatile Index index;
    private static volatile CompletableFuture<Index> building;
    private static volatile int buildingStamp;

    private PackGlyphs() {}

    public static void refresh() {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(PackGlyphs::refresh);
            return;
        }
        int now = PackOrigin.stamp();
        Index have = index;
        if (have != null && have.stamp() == now || building != null && buildingStamp == now) return;
        ResourceManager manager = mc.getResourceManager();
        buildingStamp = now;
        building = CompletableFuture.supplyAsync(() -> {
            Index built = new Index(now, read(manager));
            if (buildingStamp == now) {
                index = built;
                building = null;
            }
            return built;
        }, PackIndex.pool());
    }

    public static boolean ready(long waitMs) {
        refresh();
        CompletableFuture<Index> wait = building;
        if (wait == null) return index != null;
        try {
            wait.get(waitMs, TimeUnit.MILLISECONDS);
        } catch (Throwable t) {
            return false;
        }
        return index != null;
    }

    public static boolean known() {
        Index now = index;
        return now != null && now.stamp() == PackOrigin.stamp();
    }

    public static Glyph find(Identifier font, int code) {
        Index now = index;
        return now == null || font == null ? null : find(now, font.toString(), code, 0);
    }

    public static Glyph find(Style style, int code) {
        return style != null && style.getFont() instanceof FontDescription.Resource r ? find(r.id(), code) : null;
    }

    private static Glyph find(Index in, String font, int code, int depth) {
        List<Object> parts = in.fonts().get(font);
        if (parts == null || depth > MAX_DEPTH) return null;
        for (Object part : parts) {
            Glyph g = part instanceof Map<?, ?> m ? (Glyph) m.get(code) : find(in, (String) part, code, depth + 1);
            if (g != null) return g;
        }
        return null;
    }

    public static boolean hidden(int code) {
        return code >= 0xE000 && code <= 0xF8FF || code >= 0xF0000;
    }

    public static boolean named(int code, Glyph g) {
        if (hidden(code)) return true;
        if (g == null || g.fromGame() || code == ' ' || code == 0x200C) return false;
        return g.gap() || g.cells() == 1;
    }

    public static String code(int code) {
        return String.format(Locale.ROOT, "U+%04X", code);
    }

    public static String escaped(int code) {
        StringBuilder sb = new StringBuilder();
        for (char c : Character.toChars(code)) sb.append(String.format(Locale.ROOT, "\\u%04X", (int) c));
        return sb.toString();
    }

    public static String number(float n) {
        return n == Math.rint(n) ? String.valueOf((long) n) : String.valueOf(n);
    }

    public static String say(int code, Glyph g) {
        if (g == null) return code(code) + " = unknown";
        return g.gap() ? "space " + number(g.advance()) : code(code) + " = " + g.image();
    }

    public static List<String> names(Component text) {
        if (text == null) return List.of();
        Set<String> out = new LinkedHashSet<>();
        int[] left = {MAX_TEXT};
        text.visit((style, part) -> {
            for (int i = 0; i < part.length() && left[0]-- > 0; ) {
                int code = part.codePointAt(i);
                i += Character.charCount(code);
                if (code < 0x20 || !(style.getFont() instanceof FontDescription.Resource)) continue;
                Glyph g = find(style, code);
                if (named(code, g) && out.size() < MAX_NAMES) out.add(say(code, g));
            }
            return left[0] > 0 ? Optional.empty() : Optional.of(Unit.INSTANCE);
        }, Style.EMPTY);
        return List.copyOf(out);
    }

    public static String readable(String s) {
        if (s == null) return "";
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); ) {
            int code = s.codePointAt(i);
            i += Character.charCount(code);
            if (hidden(code)) sb.append(escaped(code));
            else sb.appendCodePoint(code);
        }
        return sb.toString();
    }

    private static Map<String, List<Object>> read(ResourceManager manager) {
        Map<String, List<Object>> fonts = new HashMap<>();
        int[] left = {MAX_GLYPHS};
        try {
            FileToIdConverter files = FileToIdConverter.json("font");
            List<PackResources> packs = manager.listPacks().toList();
            for (Identifier file : files.listMatchingResourceStacks(manager).keySet()) {
                String font = files.fileToId(file).toString();
                List<Object> parts = new ArrayList<>();
                for (int i = packs.size() - 1; i >= 0; i--) {
                    PackResources pack = packs.get(i);
                    try {
                        byte[] data = PackOrigin.bytes(pack, file, MAX_FONT);
                        if (data != null) parse(new String(data, StandardCharsets.UTF_8), font, pack.packId(), collector(parts, left));
                    } catch (Throwable t) {
                        Hontun.LOG.debug("[Hontun] Could not read font {} of {}: {}", font, pack.packId(), t.toString());
                    }
                }
                fonts.put(font, parts);
            }
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not read the fonts of the loaded packs: {}", t.toString());
        }
        return fonts;
    }

    private static Sink collector(List<Object> parts, int[] left) {
        return new Sink() {
            private Map<Integer, Glyph> open;

            @Override
            public void glyph(Glyph g) {
                if (left[0] <= 0) return;
                if (open == null) parts.add(open = new HashMap<>());
                if (open.putIfAbsent(g.code(), g) == null) left[0]--;
            }

            @Override
            public void font(String id) {
                open = null;
                parts.add(id);
            }
        };
    }

    static boolean letters(String file) {
        return LETTERS.contains(file);
    }

    static void parse(String json, String font, String pack, Sink out) {
        JsonElement root = JsonParser.parseString(json.startsWith("\uFEFF") ? json.substring(1) : json);
        if (!root.isJsonObject() || !(root.getAsJsonObject().get("providers") instanceof JsonArray providers)) return;
        for (JsonElement e : providers) {
            if (!(e instanceof JsonObject p) || filtered(p)) continue;
            switch (bare(text(p, "type"))) {
                case "bitmap" -> bitmap(p, font, pack, out);
                case "space" -> {
                    if (!(p.get("advances") instanceof JsonObject advances)) continue;
                    for (Map.Entry<String, JsonElement> a : advances.entrySet()) {
                        if (a.getKey().isEmpty() || !number(a.getValue())) continue;
                        out.glyph(new Glyph(font, a.getKey().codePointAt(0), "", 0, 0, 0, a.getValue().getAsFloat(), pack));
                    }
                }
                case "reference" -> {
                    Identifier id = Identifier.tryParse(text(p, "id"));
                    if (id != null) out.font(id.toString());
                }
                default -> { }
            }
        }
    }

    static List<Drawn> drawn(String json) {
        List<Drawn> out = new ArrayList<>();
        JsonElement root = JsonParser.parseString(json.startsWith("\uFEFF") ? json.substring(1) : json);
        if (!root.isJsonObject() || !(root.getAsJsonObject().get("providers") instanceof JsonArray providers)) return out;
        for (JsonElement e : providers) {
            if (!(e instanceof JsonObject p) || filtered(p) || out.size() >= 32) continue;
            String type = bare(text(p, "type"));
            boolean hex = type.equals("unihex");
            Identifier file = hex || type.equals("ttf") ? Identifier.tryParse(text(p, hex ? "hex_file" : "file")) : null;
            if (file == null || hex && file.toString().equals("minecraft:font/unifont.zip")) continue;
            float down = p.get("shift") instanceof JsonArray a && a.size() > 1 && number(a.get(1)) ? a.get(1).getAsFloat() : 0f;
            StringBuilder skip = new StringBuilder(text(p, "skip"));
            if (p.get("skip") instanceof JsonArray a) for (JsonElement s : a) if (s.isJsonPrimitive()) skip.append(s.getAsString());
            out.add(new Drawn(file.toString(), hex, hex ? 8f : number(p.get("size")) ? p.get("size").getAsFloat() : 11f, down, skip.toString()));
        }
        return out;
    }

    private static void bitmap(JsonObject p, String font, String pack, Sink out) {
        Identifier file = Identifier.tryParse(text(p, "file"));
        if (file == null || !(p.get("chars") instanceof JsonArray rows)) return;
        int height = number(p.get("height")) ? p.get("height").getAsInt() : 8;
        int ascent = number(p.get("ascent")) ? p.get("ascent").getAsInt() : 0;
        int cells = 0;
        List<int[]> grid = new ArrayList<>();
        for (JsonElement row : rows) {
            if (!row.isJsonPrimitive()) continue;
            int[] codes = row.getAsString().codePoints().toArray();
            grid.add(codes);
            for (int code : codes) if (code != 0) cells++;
        }
        String path = file.toString();
        for (int[] codes : grid) {
            for (int code : codes) if (code != 0) out.glyph(new Glyph(font, code, path, height, ascent, cells, 0f, pack));
        }
    }

    static Sheet sheet(String json, String file) {
        JsonElement root = JsonParser.parseString(json.startsWith("\uFEFF") ? json.substring(1) : json);
        if (!root.isJsonObject() || !(root.getAsJsonObject().get("providers") instanceof JsonArray providers)) return null;
        for (JsonElement e : providers) {
            if (!(e instanceof JsonObject p) || filtered(p) || !(p.get("chars") instanceof JsonArray rows)) continue;
            Identifier id = Identifier.tryParse(text(p, "file"));
            if (id == null || !id.toString().equals(file)) continue;
            int columns = 0;
            List<int[]> letters = new ArrayList<>();
            for (int y = 0; y < rows.size(); y++) {
                int[] codes = rows.get(y).isJsonPrimitive() ? rows.get(y).getAsString().codePoints().toArray() : new int[0];
                columns = Math.max(columns, codes.length);
                for (int x = 0; x < codes.length && letters.size() < MAX_TEXT; x++) if (codes[x] < 128 && Character.isLetterOrDigit(codes[x])) letters.add(new int[]{x, y, codes[x]});
            }
            if (!letters.isEmpty()) return new Sheet(rows.size(), columns, letters);
        }
        return null;
    }

    private static boolean filtered(JsonObject provider) {
        return provider.get("filter") instanceof JsonObject f && (yes(f.get("uniform")) || yes(f.get("jp")));
    }

    private static boolean yes(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isBoolean() && e.getAsBoolean();
    }

    static boolean number(JsonElement e) {
        return e != null && e.isJsonPrimitive() && e.getAsJsonPrimitive().isNumber();
    }

    static String text(JsonObject o, String key) {
        JsonElement e = o.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : "";
    }

    static String bare(String type) {
        return type.startsWith("minecraft:") ? type.substring(10) : type;
    }
}
