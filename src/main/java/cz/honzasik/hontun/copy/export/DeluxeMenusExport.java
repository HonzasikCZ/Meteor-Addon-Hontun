package cz.honzasik.hontun.copy.export;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import cz.honzasik.hontun.copy.Names;
import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.SoundLog;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.capture.MenuItemInfo;
import cz.honzasik.hontun.copy.capture.MenuSnapshot;
import cz.honzasik.hontun.copy.format.Dialects;
import cz.honzasik.hontun.copy.format.LegacyWriter;

import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.alchemy.PotionContents;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class DeluxeMenusExport {
    private DeluxeMenusExport() {}

    public static Output export(List<MenuSnapshot> menus, List<MenuSnapshot> focus) {
        Output out = new Output(Target.DELUXE_MENUS);
        List<String> files = Names.menus(menus);
        Map<String, String> names = MenuGroups.names(menus, files);
        Map<String, Object> registry = Yaml.map();
        boolean linked = false;
        for (int i = 0; i < menus.size(); i++) {
            MenuSnapshot m = menus.get(i);
            String name = files.get(i);
            boolean now = MenuGroups.among(focus, m);
            Notes notes = now ? out.notes : new Notes();
            out.files.put("DeluxeMenus/gui_menus/" + name + ".yml", Yaml.write(menu(m, names, notes)));
            Map<String, Object> entry = Yaml.map();
            entry.put("file", name + ".yml");
            registry.put(name, entry);
            if (m == focus.getFirst()) notes.add("Open it with /dm open " + name + ", or give it an open_command");
            if (now && !m.links().isEmpty()) linked = true;
        }
        Map<String, Object> config = Yaml.map();
        config.put("gui_menus", registry);
        out.files.put("DeluxeMenus/config.yml", Yaml.write(config));
        out.notes.add("DeluxeMenus/config.yml only lists the copied menus, add its gui_menus entries to your config.yml instead of replacing it");
        out.notes.add(linked
            ? "The buttons you clicked open the menu that followed, other commands, actions and requirements are never sent to the client"
            : "Only the look was copied, click commands, actions and requirements are never sent to the client");
        return out;
    }

    private static Map<String, Object> menu(MenuSnapshot m, Map<String, String> names, Notes notes) {
        Map<String, Object> root = Yaml.map();
        String title = LegacyWriter.write(m.title(), Dialects.DELUXE_MENUS_TITLE, notes);
        root.put("menu_title", title.isEmpty() ? "&r" : title);
        if (m.chest()) {
            root.put("size", m.size());
        } else if ("SHULKER_BOX".equals(m.type())) {
            root.put("size", m.size());
            notes.add("DeluxeMenus can't open shulker box menus, the copy opens as a chest with the same slots");
        } else {
            root.put("inventory_type", new Yaml.Raw(m.type()));
        }
        if (!m.sounds().isEmpty()) {
            List<Object> open = new ArrayList<>();
            for (MenuSnapshot.Sound s : m.sounds()) open.add(SoundLog.deluxe(s));
            root.put("open_commands", open);
            notes.add("The sound it opened with is in open_commands");
        }
        Map<String, Object> items = Yaml.map();
        for (MenuGroups.Group g : MenuGroups.of(m)) {
            Map<String, Object> item = item(g.item(), g.slots(), notes);
            links(item, MenuGroups.targets(g.links(), names));
            items.put(g.key(), item);
        }
        if (items.isEmpty()) notes.add("DeluxeMenus skips menus without items, this one was empty");
        root.put("items", items);
        return root;
    }

    private static void links(Map<String, Object> item, Map<String, String> targets) {
        if (targets.isEmpty()) return;
        if (new LinkedHashSet<>(targets.values()).size() == 1) {
            item.put("click_commands", new ArrayList<Object>(List.of("[openguimenu] " + targets.values().iterator().next())));
            return;
        }
        targets.forEach((click, name) -> item.put(click + "_click_commands", new ArrayList<Object>(List.of("[openguimenu] " + name))));
    }

    private static Map<String, Object> item(MenuItemInfo it, List<Integer> slots, Notes notes) {
        Notes lost = new Notes();
        Map<String, Object> yaml = yaml(it, slots, lost);
        if (lost.isEmpty()) return yaml;
        String data = BukkitStack.base64(it.whole(), false);
        if (data == null) {
            notes.addAll(lost);
            return yaml;
        }
        Map<String, Object> m = Yaml.map();
        m.put("material", "stack-" + data);
        if (slots.size() == 1) m.put("slot", slots.getFirst());
        else m.put("slots", MenuGroups.slotList(slots));
        notes.add("Items with parts DeluxeMenus' YAML can't hold were saved whole as stack-... (needs the DeluxeMenus 1.14.2 dev build or newer, 1.14.1 can't load them)");
        if (MenuGroups.needsAttributeHide(it, ComponentJson.parse(it.components()))) {
            m.put("item_flags", MenuGroups.raw(List.of(MenuGroups.FLAGS.get(MenuGroups.ATTRIBUTE_MODIFIERS))));
            notes.add("DeluxeMenus can't keep an empty attribute list, the default attribute lines were hidden instead");
        }
        return m;
    }

    private static Map<String, Object> yaml(MenuItemInfo it, List<Integer> slots, Notes notes) {
        Map<String, Object> m = Yaml.map();
        m.put("material", MenuGroups.material(material(it, notes)));
        if (slots.size() == 1) m.put("slot", slots.getFirst());
        else m.put("slots", MenuGroups.slotList(slots));
        if (it.count() != 1) {
            m.put("amount", Math.min(it.count(), 64));
            if (it.count() > 64) notes.add("DeluxeMenus can't put more than 64 items in a slot, bigger stacks were set to 64");
        }
        if (breaks(it)) notes.add("DeluxeMenus can't keep a line break inside a name or lore line, the text was cut or split there");
        StyledText shownName = it.name() != null ? it.name() : fixedName(it) ? it.hover() : null;
        if (shownName != null) {
            String name = LegacyWriter.write(shownName, Dialects.DELUXE_MENUS, notes);
            m.put("display_name", name.isEmpty() ? "&f" : name);
        }
        if (!it.lore().isEmpty()) {
            List<Object> lore = new ArrayList<>();
            for (StyledText line : it.lore()) lore.add(LegacyWriter.write(line, Dialects.DELUXE_MENUS, notes));
            m.put("lore", lore);
        }
        JsonObject patch = ComponentJson.parse(it.components());
        JsonElement glint = patch.get("minecraft:enchantment_glint_override");
        if (glint != null && glint.isJsonPrimitive()) m.put("enchantment_glint_override", glint.getAsBoolean());
        else if (it.glint() != (it.defaultGlint() || MenuGroups.enchanted(patch))) m.put("enchantment_glint_override", it.glint());
        Integer simple = it.simpleModelData();
        if (simple != null) m.put("model_data", simple);
        else if (it.hasModelData()) m.put("model_data_component", modelData(it));
        if (it.itemModel() != null) m.put("item_model", it.itemModel());
        if (it.dyedColor() != null) m.put("rgb", MenuGroups.rgb(it.dyedColor()));
        else if (customPotionColor(patch) != null) m.put("rgb", MenuGroups.rgb(customPotionColor(patch)));
        else if (it.explosion() != null && !it.explosion().colors().isEmpty()) {
            m.put("rgb", MenuGroups.rgb(it.explosion().colors().getFirst()));
            MenuItemInfo.Explosion e = it.explosion();
            if (!"small_ball".equals(e.shape()) || e.colors().size() > 1 || !e.fades().isEmpty() || e.trail() || e.twinkle()) {
                notes.add("DeluxeMenus gives a firework star only one color, its shape, other colors and effects were left out");
            }
        }
        if (it.hideTooltip()) m.put("hide_tooltip", true);
        List<String> flags = flags(it, notes);
        if (!flags.isEmpty()) m.put("item_flags", MenuGroups.raw(flags));
        if (it.tooltipStyle() != null) m.put("tooltip_style", it.tooltipStyle());
        components(it, patch, m, notes);
        return m;
    }

    private static void components(MenuItemInfo it, JsonObject patch, Map<String, Object> m, Notes notes) {
        List<String> left = new ArrayList<>();
        boolean book = "minecraft:enchanted_book".equals(it.id());
        List<Object> enchantments = new ArrayList<>();
        for (Map.Entry<String, JsonElement> e : patch.entrySet()) {
            String key = e.getKey();
            JsonElement v = e.getValue();
            switch (key) {
                case "minecraft:custom_name", "minecraft:item_name", "minecraft:lore", "minecraft:enchantment_glint_override",
                     "minecraft:custom_model_data", "minecraft:item_model", "minecraft:profile", "minecraft:dyed_color",
                     "minecraft:tooltip_display", "minecraft:tooltip_style", "minecraft:firework_explosion" -> {
                }
                case "minecraft:enchantments", "minecraft:stored_enchantments" -> {
                    if (book != key.equals("minecraft:stored_enchantments")) {
                        left.add(key);
                        continue;
                    }
                    JsonObject o = ComponentJson.object(v);
                    if (o.has("levels")) o = ComponentJson.object(o.get("levels"));
                    for (Map.Entry<String, JsonElement> x : o.entrySet()) enchantments.add(x.getKey() + ";" + ComponentJson.integer(x.getValue(), 1));
                }
                case "minecraft:damage" -> m.put("damage", ComponentJson.integer(v, 0));
                case "minecraft:unbreakable" -> m.put("unbreakable", true);
                case "minecraft:rarity" -> m.put("rarity", new Yaml.Raw(String.valueOf(ComponentJson.string(v)).toUpperCase(Locale.ROOT)));
                case "minecraft:trim" -> {
                    JsonObject o = ComponentJson.object(v);
                    String material = ComponentJson.string(o.get("material"));
                    String pattern = ComponentJson.string(o.get("pattern"));
                    if (material == null || pattern == null) {
                        left.add(key);
                    } else {
                        m.put("trim_material", material);
                        m.put("trim_pattern", pattern);
                    }
                }
                case "minecraft:banner_patterns" -> {
                    List<Object> patterns = new ArrayList<>();
                    for (JsonElement x : ComponentJson.list(v)) {
                        JsonObject o = ComponentJson.object(x);
                        String color = ComponentJson.string(o.get("color"));
                        String pattern = ComponentJson.string(o.get("pattern"));
                        if (color != null && pattern != null) patterns.add(color.toUpperCase(Locale.ROOT) + ";" + pattern);
                    }
                    if (patterns.isEmpty()) left.add(key);
                    else m.put("banner_meta", patterns);
                }
                case "minecraft:base_color" -> {
                    if ("minecraft:shield".equals(it.id())) m.put("base_color", new Yaml.Raw(String.valueOf(ComponentJson.string(v)).toUpperCase(Locale.ROOT)));
                    else left.add(key);
                }
                case "minecraft:potion_contents" -> {
                    if (!water(it)) potion(v, m, notes, patch.has("minecraft:custom_name"));
                }
                case "minecraft:block_state" -> {
                    JsonObject o = ComponentJson.object(v);
                    boolean dry = "false".equals(ComponentJson.string(o.get("waterlogged")));
                    if ("minecraft:light".equals(it.id()) && o.has("level") && (o.size() == 1 || (o.size() == 2 && dry))) {
                        m.put("light_level", ComponentJson.integer(o.get("level"), 15));
                        if (o.size() == 1) notes.add("DeluxeMenus always adds waterlogged=false to light blocks");
                    } else {
                        left.add(key);
                    }
                }
                case "minecraft:attribute_modifiers" -> {
                    boolean hidden = it.hiddenComponents().contains(key) || it.hideTooltip();
                    if (!(hidden && ComponentJson.list(v).isEmpty())) left.add(key);
                }
                default -> left.add(key);
            }
        }
        if (!enchantments.isEmpty()) m.put("enchantments", enchantments);
        if (!left.isEmpty()) notes.add("DeluxeMenus can't set " + String.join(", ", left) + ", they were left out");
    }

    private static void potion(JsonElement v, Map<String, Object> m, Notes notes, boolean named) {
        PotionContents contents = ComponentJson.potion(v);
        if (contents == null) return;
        List<Object> effects = new ArrayList<>();
        for (MobEffectInstance effect : contents.getAllEffects()) {
            String id = effect.getEffect().unwrapKey().map(k -> k.identifier().toString()).orElse(null);
            if (id != null) effects.add(id + ";" + effect.getDuration() + ";" + effect.getAmplifier());
        }
        if (!effects.isEmpty()) m.put("potion_effects", effects);
        for (MobEffectInstance effect : contents.customEffects()) {
            boolean instant = effect.getEffect().value().isInstantaneous();
            if (!effect.isAmbient() || !effect.isVisible() || !effect.showIcon() || (instant && effect.getDuration() != 1)) {
                notes.add("DeluxeMenus makes every potion effect ambient with particles and icon, other effect settings were changed");
                break;
            }
        }
        if (contents.potion().isPresent()) {
            notes.add(named
                ? "DeluxeMenus can't set a potion type, its effects and color were copied as custom ones"
                : "DeluxeMenus can't set a potion type, its effects and color were copied but the potion name falls back to a plain one");
        }
    }

    private static Integer customPotionColor(JsonObject patch) {
        JsonElement potion = patch.get("minecraft:potion_contents");
        if (potion == null || !potion.isJsonObject() || !potion.getAsJsonObject().has("custom_color")) return null;
        return ComponentJson.integer(potion.getAsJsonObject().get("custom_color"), 0) & 0xFFFFFF;
    }

    private static boolean water(MenuItemInfo it) {
        if (!"minecraft:potion".equals(it.id())) return false;
        JsonElement potion = ComponentJson.parse(it.components()).get("minecraft:potion_contents");
        if (potion == null) return false;
        if (potion.isJsonPrimitive()) return "minecraft:water".equals(potion.getAsString());
        JsonObject o = ComponentJson.object(potion);
        return o.size() == 1 && "minecraft:water".equals(ComponentJson.string(o.get("potion")));
    }

    private static boolean fixedName(MenuItemInfo it) {
        if (it.hover() == null || water(it)) return false;
        if (it.isHead() && it.headName() != null) return true;
        JsonElement potion = ComponentJson.parse(it.components()).get("minecraft:potion_contents");
        return potion != null && (potion.isJsonPrimitive() || ComponentJson.object(potion).has("potion"));
    }

    private static boolean breaks(MenuItemInfo it) {
        if (it.name() != null && it.name().plain().indexOf('\n') >= 0) return true;
        for (StyledText line : it.lore()) if (line.plain().indexOf('\n') >= 0) return true;
        return false;
    }

    private static String material(MenuItemInfo it, Notes notes) {
        if (water(it)) return "water_bottle";
        if (!it.isHead()) return it.material();
        if (it.headName() != null) notes.add("DeluxeMenus can't keep a head's player profile, only its skin and name were copied");
        else if (it.headTexture() == null && ComponentJson.parse(it.components()).has("minecraft:profile")) {
            notes.add("DeluxeMenus can't set a head by its profile id alone, it was copied as a plain head");
        }
        if (it.headTexture() != null) {
            String head = texture(it.headTexture());
            if (head != null) return head;
            notes.add("A head texture could not be read, it was copied as a plain head");
            return it.material();
        }
        if (it.headName() != null) return "head-" + it.headName();
        return it.material();
    }

    private static String texture(String value) {
        String v = value.trim();
        String url = MenuGroups.skinUrl(v);
        if (url == null) return null;
        String hash = MenuGroups.mojangHash(url);
        if (hash != null) {
            String own = "{textures:{SKIN:{url:\"https://textures.minecraft.net/texture/" + hash + "\"}}}";
            if (Base64.getEncoder().encodeToString(own.getBytes(StandardCharsets.UTF_8)).equals(v)) return "texture-" + hash;
        }
        return "basehead-" + v;
    }

    private static Map<String, Object> modelData(MenuItemInfo it) {
        Map<String, Object> m = Yaml.map();
        if (!it.modelFloats().isEmpty()) {
            List<Object> floats = new ArrayList<>();
            for (Float f : it.modelFloats()) floats.add(Yaml.number(f));
            m.put("floats", floats);
        }
        if (!it.modelFlags().isEmpty()) m.put("flags", new ArrayList<Object>(it.modelFlags()));
        if (!it.modelStrings().isEmpty()) m.put("strings", new ArrayList<Object>(it.modelStrings()));
        if (!it.modelColors().isEmpty()) {
            List<Object> colors = new ArrayList<>();
            for (Integer c : it.modelColors()) colors.add(MenuGroups.rgb(c));
            m.put("colors", colors);
        }
        return m;
    }

    private static List<String> flags(MenuItemInfo it, Notes notes) {
        Set<String> out = new LinkedHashSet<>();
        for (String component : it.hiddenComponents()) {
            String flag = MenuGroups.FLAGS.get(component);
            if (flag != null) out.add(flag);
            else if (MenuGroups.ADDITIONAL.contains(component)) out.add("HIDE_ADDITIONAL_TOOLTIP");
            else notes.add("DeluxeMenus can't hide " + component + " in tooltips, it is shown in the copy");
        }
        return new ArrayList<>(out);
    }
}
