package cz.honzasik.hontun.copy.pack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

final class Guess {
    private static final Map<String, String> ENDS = Map.ofEntries(Map.entry("sword", "netherite_sword"), Map.entry("pickaxe", "netherite_pickaxe"),
        Map.entry("axe", "netherite_axe"), Map.entry("shovel", "netherite_shovel"), Map.entry("hoe", "netherite_hoe"), Map.entry("bow", "bow"),
        Map.entry("crossbow", "crossbow"), Map.entry("shield", "shield"), Map.entry("trident", "trident"), Map.entry("mace", "mace"),
        Map.entry("shears", "shears"), Map.entry("fishing_rod", "fishing_rod"), Map.entry("spear", "netherite_spear"));

    private Guess() {}

    static String material(PackItem i, Vanilla vanilla) {
        String special = Json.type(Json.child(i.look.json, "model"));
        if (Json.type(i.look.json).equals("special") && vanilla.item(special)) return special;
        switch (i.look.shape) {
            case BOW -> {
                return "bow";
            }
            case CROSSBOW -> {
                return "crossbow";
            }
            case CAST -> {
                return "fishing_rod";
            }
            default -> {}
        }
        List<String> names = new ArrayList<>();
        for (String source : List.of(i.definition, i.look.model)) {
            if (source.isEmpty()) continue;
            String[] parts = Ref.path(source).split("/");
            for (int n = parts.length - 1; n >= 0; n--) {
                if (!parts[n].equals("air") && vanilla.item(parts[n])) return parts[n];
                if (n == parts.length - 1) names.add(parts[n]);
            }
        }
        for (String name : names) {
            PackArmor.Part part = PackArmor.part(name);
            String found = part != null ? part.material() : null;
            for (Map.Entry<String, String> e : ENDS.entrySet()) if (found == null && (name.equals(e.getKey()) || name.endsWith("_" + e.getKey()))) found = e.getValue();
            if (found != null && vanilla.item(found)) return found;
        }
        if (i.look.shape == Look.Shape.USE) return "shield";
        if (i.look.tints.contains("'potion'")) return "potion";
        if (i.look.tints.contains("'dye'")) return "leather_horse_armor";
        return "paper";
    }
}
