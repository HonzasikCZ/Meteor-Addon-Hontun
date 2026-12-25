package cz.honzasik.hontun.copy.export;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cz.honzasik.hontun.copy.Names;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.capture.MenuItemInfo;
import cz.honzasik.hontun.copy.capture.MenuSnapshot;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MenuGroups {
    record Group(String key, MenuItemInfo item, List<Integer> slots, Map<String, String> links) {}

    static final String DYED_COLOR = id(DataComponents.DYED_COLOR);
    static final String ATTRIBUTE_MODIFIERS = id(DataComponents.ATTRIBUTE_MODIFIERS);

    static final Map<String, String> FLAGS = Map.of(
        id(DataComponents.ATTRIBUTE_MODIFIERS), "HIDE_ATTRIBUTES",
        id(DataComponents.ENCHANTMENTS), "HIDE_ENCHANTS",
        id(DataComponents.STORED_ENCHANTMENTS), "HIDE_STORED_ENCHANTS",
        id(DataComponents.UNBREAKABLE), "HIDE_UNBREAKABLE",
        id(DataComponents.DYED_COLOR), "HIDE_DYE",
        id(DataComponents.TRIM), "HIDE_ARMOR_TRIM",
        id(DataComponents.CAN_PLACE_ON), "HIDE_PLACED_ON",
        id(DataComponents.CAN_BREAK), "HIDE_DESTROYS");

    static final Set<String> ADDITIONAL = Set.of(
        id(DataComponents.BANNER_PATTERNS), id(DataComponents.BEES), id(DataComponents.BLOCK_ENTITY_DATA), id(DataComponents.BLOCK_STATE),
        id(DataComponents.BUNDLE_CONTENTS), id(DataComponents.CHARGED_PROJECTILES), id(DataComponents.CONTAINER), id(DataComponents.CONTAINER_LOOT),
        id(DataComponents.FIREWORK_EXPLOSION), id(DataComponents.FIREWORKS), id(DataComponents.INSTRUMENT), id(DataComponents.JUKEBOX_PLAYABLE),
        id(DataComponents.MAP_ID), id(DataComponents.PAINTING_VARIANT), id(DataComponents.POT_DECORATIONS), id(DataComponents.POTION_CONTENTS),
        id(DataComponents.TROPICAL_FISH_PATTERN), id(DataComponents.WRITTEN_BOOK_CONTENT));

    private static final Pattern SAFE = Pattern.compile("[A-Za-z][A-Za-z0-9_]*(-[A-Za-z0-9_+/=]+)?");
    private static final Pattern MOJANG_TEXTURE = Pattern.compile("^https?://textures\\.minecraft\\.net/texture/([0-9a-fA-F]+)$");

    private MenuGroups() {}

    private static String id(DataComponentType<?> type) {
        return String.valueOf(BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type));
    }

    static List<Group> of(MenuSnapshot menu) {
        Map<MenuItemInfo, List<Integer>> slots = new LinkedHashMap<>();
        for (MenuSnapshot.Slot s : menu.slots()) slots.computeIfAbsent(s.item(), k -> new ArrayList<>()).add(s.index());
        Names names = new Names();
        List<Group> out = new ArrayList<>();
        for (Map.Entry<MenuItemInfo, List<Integer>> e : slots.entrySet()) {
            MenuItemInfo item = e.getKey();
            String raw = item.name() == null ? null : item.name().plain();
            for (Map.Entry<Map<String, String>, List<Integer>> part : linked(menu, e.getValue()).entrySet()) {
                out.add(new Group(names.next(raw, item.path()), item, List.copyOf(part.getValue()), part.getKey()));
            }
        }
        return out;
    }

    private static Map<Map<String, String>, List<Integer>> linked(MenuSnapshot menu, List<Integer> slots) {
        Map<String, String> all = new TreeMap<>();
        Map<Integer, Map<String, String>> each = new LinkedHashMap<>();
        boolean clash = false;
        for (int slot : slots) each.put(slot, new TreeMap<>());
        for (MenuSnapshot.Link l : menu.links()) {
            Map<String, String> own = each.get(l.slot());
            if (own == null) continue;
            own.put(l.click(), l.target());
            String old = all.put(l.click(), l.target());
            if (old != null && !old.equals(l.target())) clash = true;
        }
        if (!clash) return Map.of(all, slots);
        Map<Map<String, String>, List<Integer>> out = new LinkedHashMap<>();
        each.forEach((slot, links) -> out.computeIfAbsent(links, k -> new ArrayList<>()).add(slot));
        return out;
    }

    static Map<String, String> targets(Map<String, String> links, Map<String, String> names) {
        Map<String, String> out = new LinkedHashMap<>();
        links.forEach((click, target) -> {
            String name = names.get(target);
            if (name != null) out.put(click, name);
        });
        return out;
    }

    static Map<String, String> names(List<MenuSnapshot> menus, List<String> files) {
        Map<String, String> out = new LinkedHashMap<>();
        for (int i = 0; i < menus.size(); i++) if (!menus.get(i).id().isEmpty()) out.put(menus.get(i).id(), files.get(i));
        return out;
    }

    static boolean among(List<MenuSnapshot> focus, MenuSnapshot menu) {
        for (MenuSnapshot m : focus) if (m == menu) return true;
        return false;
    }

    static List<Object> slotList(List<Integer> slots) {
        List<Object> out = new ArrayList<>();
        int i = 0;
        while (i < slots.size()) {
            int start = slots.get(i);
            int end = start;
            while (i + 1 < slots.size() && slots.get(i + 1) == end + 1) {
                end++;
                i++;
            }
            if (end > start) out.add(start + "-" + end);
            else out.add(start);
            i++;
        }
        return out;
    }

    static String rgb(int color) {
        return ((color >> 16) & 0xFF) + "," + ((color >> 8) & 0xFF) + "," + (color & 0xFF);
    }

    static String hex(int color) {
        return String.format("#%06X", color & 0xFFFFFF);
    }

    static String skinUrl(String texture) {
        if (texture == null) return null;
        try {
            JsonElement root = JsonParser.parseString(new String(Base64.getDecoder().decode(texture.trim()), StandardCharsets.UTF_8));
            if (!root.isJsonObject()) return null;
            JsonObject textures = root.getAsJsonObject().getAsJsonObject("textures");
            if (textures == null) return null;
            JsonObject skin = textures.getAsJsonObject("SKIN");
            if (skin == null || !skin.has("url")) return null;
            return skin.get("url").getAsString();
        } catch (Throwable t) {
            return null;
        }
    }

    static String mojangHash(String url) {
        if (url == null) return null;
        Matcher m = MOJANG_TEXTURE.matcher(url);
        return m.matches() ? m.group(1) : null;
    }

    static boolean needsAttributeHide(MenuItemInfo it, JsonObject patch) {
        JsonElement v = patch.get("minecraft:attribute_modifiers");
        if (v == null || it.hideTooltip() || it.hiddenComponents().contains(ATTRIBUTE_MODIFIERS)) return false;
        JsonElement list = v.isJsonObject() && v.getAsJsonObject().has("modifiers") ? v.getAsJsonObject().get("modifiers") : v;
        return ComponentJson.list(list).isEmpty();
    }

    static boolean enchanted(JsonObject patch) {
        for (String key : new String[]{"minecraft:enchantments", "minecraft:stored_enchantments"}) {
            JsonElement e = patch.get(key);
            if (e == null || !e.isJsonObject()) continue;
            JsonObject o = e.getAsJsonObject();
            if (o.has("levels") && o.get("levels").isJsonObject()) o = o.getAsJsonObject("levels");
            if (!o.isEmpty()) return true;
        }
        return false;
    }

    static Object material(String value) {
        return SAFE.matcher(value).matches() ? new Yaml.Raw(value) : value;
    }

    static List<Object> raw(List<String> values) {
        List<Object> out = new ArrayList<>();
        for (String v : values) out.add(new Yaml.Raw(v));
        return out;
    }
}
