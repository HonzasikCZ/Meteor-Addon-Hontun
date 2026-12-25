package cz.honzasik.hontun.copy.export;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import cz.honzasik.hontun.copy.Names;
import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.SoundLog;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.capture.MenuItemInfo;
import cz.honzasik.hontun.copy.capture.MenuSnapshot;
import cz.honzasik.hontun.copy.format.RawMiniMessage;
import cz.honzasik.hontun.copy.format.ZMenuWriter;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ZMenuExport {
    private static final Set<String> LEATHER_ARMOR = Set.of("LEATHER_HELMET", "LEATHER_CHESTPLATE", "LEATHER_LEGGINGS", "LEATHER_BOOTS", "LEATHER_HORSE_ARMOR");

    private ZMenuExport() {}

    public static Output export(List<MenuSnapshot> menus, List<MenuSnapshot> focus) {
        Output out = new Output(Target.ZMENU);
        List<String> files = Names.menus(menus);
        Map<String, String> names = MenuGroups.names(menus, files);
        for (int i = 0; i < menus.size(); i++) {
            MenuSnapshot m = menus.get(i);
            String name = files.get(i);
            Notes notes = MenuGroups.among(focus, m) ? out.notes : new Notes();
            out.files.put("zMenu/inventories/" + name + ".yml", Yaml.write(menu(m, names, notes)));
            if (m == focus.getFirst()) notes.add("Open it with /zm open " + name + ", or add a command for it in zMenu/commands");
        }
        return out;
    }

    private static Map<String, Object> menu(MenuSnapshot m, Map<String, String> names, Notes notes) {
        Map<String, Object> root = Yaml.map();
        root.put("name", ZMenuWriter.title(m.title(), notes));
        if (m.chest()) root.put("size", m.size());
        else root.put("type", new Yaml.Raw(m.type()));
        if (!m.sounds().isEmpty()) {
            List<Object> open = new ArrayList<>();
            for (MenuSnapshot.Sound s : m.sounds()) open.add(sound(s));
            root.put("open-actions", open);
            notes.add("The sound it opened with is in open-actions");
        }
        Map<String, Object> items = Yaml.map();
        for (MenuGroups.Group g : MenuGroups.of(m)) {
            Map<String, Object> button = button(g.item(), g.slots(), notes);
            links(button, MenuGroups.targets(g.links(), names));
            items.put(g.key(), button);
        }
        root.put("items", items);
        return root;
    }

    private static Map<String, Object> sound(MenuSnapshot.Sound s) {
        Map<String, Object> m = Yaml.map();
        String name = SoundLog.bukkit(s.id());
        m.put("type", "sound");
        m.put("sound", name == null ? s.id() : new Yaml.Raw(name));
        m.put("volume", new Yaml.Raw(SoundLog.number(s.volume())));
        m.put("pitch", new Yaml.Raw(SoundLog.number(s.pitch())));
        String category = switch (s.source()) {
            case "master", "ui" -> null;
            case "block", "player", "record" -> s.source() + "s";
            default -> s.source();
        };
        if (category != null) m.put("category", new Yaml.Raw(category.toUpperCase(Locale.ROOT)));
        return m;
    }

    private static void links(Map<String, Object> button, Map<String, String> targets) {
        if (targets.isEmpty()) return;
        if (new LinkedHashSet<>(targets.values()).size() == 1) {
            button.put("type", new Yaml.Raw("INVENTORY"));
            button.put("inventory", targets.values().iterator().next());
            return;
        }
        Map<String, Object> clicks = Yaml.map();
        targets.forEach((click, name) -> {
            Map<String, Object> open = Yaml.map();
            open.put("type", "inventory");
            open.put("inventory", name);
            Map<String, Object> one = Yaml.map();
            one.put("clicks", new ArrayList<Object>(List.of(new Yaml.Raw(click.toUpperCase(Locale.ROOT)))));
            one.put("success", new ArrayList<Object>(List.of(open)));
            clicks.put(click, one);
        });
        button.put("click-requirement", clicks);
    }

    private static Map<String, Object> button(MenuItemInfo it, List<Integer> slots, Notes notes) {
        Map<String, Object> b = Yaml.map();
        if (slots.size() == 1) b.put("slot", slots.getFirst());
        else b.put("slots", MenuGroups.slotList(slots));
        b.put("item", item(it, notes, 0));
        return b;
    }

    static Map<String, Object> item(MenuItemInfo it, Notes notes, int depth) {
        if (depth > 0) return yaml(it, notes, depth);
        Notes lost = new Notes();
        Map<String, Object> yaml = yaml(it, lost, depth);
        if (lost.isEmpty()) return yaml;
        String data = BukkitStack.base64(it.whole());
        if (data == null) {
            notes.addAll(lost);
            return yaml;
        }
        Map<String, Object> m = Yaml.map();
        m.put("material", "base64:" + data);
        if (it.count() != 1) m.put("amount", it.count());
        notes.add("Items with parts zMenu's YAML can't hold were saved whole as base64 (material: base64:...), so they stay exact");
        if (MenuGroups.needsAttributeHide(it, ComponentJson.parse(it.components()))) {
            m.put("flags", MenuGroups.raw(List.of(MenuGroups.FLAGS.get(MenuGroups.ATTRIBUTE_MODIFIERS))));
            notes.add("zMenu can't keep an empty attribute list, the default attribute lines were hidden instead");
        }
        return m;
    }

    private static Map<String, Object> yaml(MenuItemInfo it, Notes notes, int depth) {
        Map<String, Object> m = Yaml.map();
        Map<String, Object> components = Yaml.map();
        JsonObject patch = ComponentJson.parse(it.components());
        m.put("material", MenuGroups.material(it.material()));
        if (it.count() != 1) m.put("amount", it.count());
        Component customName = ComponentJson.component(patch.get("minecraft:custom_name"));
        if (customName != null) components.put("custom-name", RawMiniMessage.write(customName, notes));
        if (patch.has("minecraft:lore")) {
            List<Object> lore = new ArrayList<>();
            for (JsonElement line : ComponentJson.list(patch.get("minecraft:lore"))) {
                Component c = ComponentJson.component(line);
                lore.add(c == null ? "" : RawMiniMessage.write(c, notes));
            }
            components.put("lore", lore);
        }
        JsonElement glint = patch.get("minecraft:enchantment_glint_override");
        if (glint != null && glint.isJsonPrimitive()) m.put("enchantment-glint", glint.getAsBoolean());
        else if (it.glint() != (it.defaultGlint() || MenuGroups.enchanted(patch))) m.put("enchantment-glint", it.glint());
        Integer simple = it.simpleModelData();
        if (simple != null) m.put("modelID", simple);
        else if (it.hasModelData()) components.put("custom-model-data", modelData(it));
        if (it.itemModel() != null) m.put("item-model", it.itemModel());
        JsonElement profile = patch.get("minecraft:profile");
        if (profile != null) components.put("profile", ZMenuComponents.profile(profile));
        if (it.dyedColor() != null) {
            if (LEATHER_ARMOR.contains(it.material())) m.put("color", MenuGroups.rgb(it.dyedColor()));
            else components.put("dyed-color", MenuGroups.hex(it.dyedColor()));
        }
        JsonElement potion = patch.get("minecraft:potion_contents");
        if (potion != null) components.put("potion-contents", ZMenuComponents.potion(potion, notes));
        if (it.explosion() != null && "minecraft:firework_star".equals(it.id())) firework(it, m, notes);
        List<String> hiddenExtra = new ArrayList<>();
        if (ZMenuComponents.emptyAttributes(patch)) {
            hiddenExtra.add(MenuGroups.ATTRIBUTE_MODIFIERS);
            notes.add("zMenu can't set an empty attribute list, the default attribute lines were hidden instead");
        }
        tooltip(it, m, components, hiddenExtra);
        if (it.tooltipStyle() != null) m.put("tooltip-style", it.tooltipStyle());
        ZMenuComponents.write(it, patch, m, components, notes, depth);
        if (!components.isEmpty()) m.put("components", components);
        return m;
    }

    private static void firework(MenuItemInfo it, Map<String, Object> m, Notes notes) {
        MenuItemInfo.Explosion e = it.explosion();
        if (!"minecraft:firework_star".equals(it.id()) || e.colors().isEmpty()) {
            notes.add("zMenu sets firework explosions only on firework stars, one was left out");
            return;
        }
        Map<String, Object> f = Yaml.map();
        f.put("star", true);
        f.put("type", new Yaml.Raw(switch (e.shape()) {
            case "large_ball" -> "BALL_LARGE";
            case "star" -> "STAR";
            case "creeper" -> "CREEPER";
            case "burst" -> "BURST";
            default -> "BALL";
        }));
        List<Object> colors = new ArrayList<>();
        for (Integer c : e.colors()) colors.add(MenuGroups.rgb(c));
        f.put("colors", colors);
        if (!e.fades().isEmpty()) {
            List<Object> fades = new ArrayList<>();
            for (Integer c : e.fades()) fades.add(MenuGroups.rgb(c));
            f.put("fadeColors", fades);
        }
        if (e.twinkle()) f.put("flicker", true);
        if (e.trail()) f.put("trail", true);
        m.put("firework", f);
    }

    private static void tooltip(MenuItemInfo it, Map<String, Object> m, Map<String, Object> components, List<String> extra) {
        List<String> hidden = new ArrayList<>(it.hiddenComponents());
        for (String x : extra) if (!hidden.contains(x)) hidden.add(x);
        String dye = MenuGroups.DYED_COLOR;
        if (LEATHER_ARMOR.contains(it.material()) && it.dyedColor() == null && !hidden.contains(dye)) hidden.add(dye);
        if (hidden.isEmpty()) {
            if (it.hideTooltip()) m.put("hide-tooltip", true);
            return;
        }
        Set<String> flags = new LinkedHashSet<>();
        boolean exact = true;
        for (String component : hidden) {
            String flag = MenuGroups.FLAGS.get(component);
            if (flag == null) {
                exact = false;
                break;
            }
            flags.add(flag);
        }
        if (exact) {
            if (it.hideTooltip()) m.put("hide-tooltip", true);
            m.put("flags", MenuGroups.raw(new ArrayList<>(flags)));
            return;
        }
        Map<String, Object> display = Yaml.map();
        if (it.hideTooltip()) display.put("hide-tooltip", true);
        display.put("hidden-components", new ArrayList<Object>(hidden));
        components.put("tooltip-display", display);
    }

    private static Map<String, Object> modelData(MenuItemInfo it) {
        Map<String, Object> m = Yaml.map();
        if (!it.modelFloats().isEmpty()) {
            List<Object> floats = new ArrayList<>();
            for (Float f : it.modelFloats()) floats.add(new Yaml.Raw(Yaml.number(f)));
            m.put("floats", floats);
        }
        if (!it.modelFlags().isEmpty()) m.put("flags", new ArrayList<Object>(it.modelFlags()));
        if (!it.modelStrings().isEmpty()) m.put("strings", new ArrayList<Object>(it.modelStrings()));
        if (!it.modelColors().isEmpty()) {
            List<Object> colors = new ArrayList<>();
            for (Integer c : it.modelColors()) colors.add(MenuGroups.hex(c));
            m.put("colors", colors);
        }
        return m;
    }
}
