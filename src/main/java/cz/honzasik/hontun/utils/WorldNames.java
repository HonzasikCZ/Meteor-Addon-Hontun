package cz.honzasik.hontun.utils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class WorldNames {
    public record Known(String plugin, String kind) {}

    public record World(String name, List<String> ids, boolean nether, boolean end, Known known) {
        public String with() {
            return nether && end ? "with nether and end" : nether ? "with nether" : end ? "with end" : "";
        }
    }

    private static final String VANILLA = "minecraft:";
    private static final String[] NETHER = {"_nether"};
    private static final String[] END = {"_the_end", "_end"};

    private static final Map<String, Known> KNOWN = Map.ofEntries(
            Map.entry("bskyblock_world", new Known("BSkyBlock", "islands")),
            Map.entry("acidisland_world", new Known("AcidIsland", "islands")),
            Map.entry("caveblock-world", new Known("CaveBlock", "caves")),
            Map.entry("caveblock_world", new Known("CaveBlock", "caves")),
            Map.entry("skygrid-world", new Known("SkyGrid", "sky grid")),
            Map.entry("oneblock_world", new Known("AOneBlock", "one block islands")),
            Map.entry("boxed_world", new Known("Boxed", "boxes")),
            Map.entry("parkour_world", new Known("BentoBox Parkour", "parkour")),
            Map.entry("superiorworld", new Known("SuperiorSkyblock2", "islands")),
            Map.entry("iridiumskyblock", new Known("IridiumSkyblock", "islands")),
            Map.entry("askyblock", new Known("ASkyBlock", "islands")),
            Map.entry("skyworld", new Known("uSkyBlock", "islands")),
            Map.entry("plotworld", new Known("PlotSquared", "plots")),
            Map.entry("plots", new Known("PlotSquared", "plots")));

    private WorldNames() {}

    public static List<World> group(Collection<String> levels) {
        Set<String> all = new HashSet<>(levels), done = new HashSet<>();
        Map<String, World> out = new LinkedHashMap<>();
        for (String id : levels) {
            if (id == null || !base(id, all)) continue;
            List<String> ids = new ArrayList<>(List.of(id));
            boolean main = id.equals("minecraft:overworld");
            String nether = main && all.contains("minecraft:the_nether") ? "minecraft:the_nether" : first(id, NETHER, all);
            String end = main && all.contains("minecraft:the_end") ? "minecraft:the_end" : first(id, END, all);
            if (nether != null) ids.add(nether);
            if (end != null) ids.add(end);
            done.addAll(ids);
            out.put(id, new World(name(id), List.copyOf(ids), nether != null, end != null, known(id)));
        }
        for (String id : levels) if (id != null && done.add(id)) out.put(id, new World(name(id), List.of(id), false, false, known(id)));
        return List.copyOf(out.values());
    }

    private static boolean base(String id, Set<String> all) {
        if (id.equals("minecraft:the_nether") || id.equals("minecraft:the_end")) return !all.contains("minecraft:overworld");
        for (String[] suffixes : new String[][]{NETHER, END}) {
            for (String s : suffixes) if (id.endsWith(s) && all.contains(id.substring(0, id.length() - s.length()))) return false;
        }
        return true;
    }

    private static String first(String id, String[] suffixes, Set<String> all) {
        for (String s : suffixes) if (all.contains(id + s)) return id + s;
        return null;
    }

    private static String name(String id) {
        return id.startsWith(VANILLA) ? id.substring(VANILLA.length()) : id;
    }

    private static Known known(String id) {
        String n = id.substring(id.indexOf(':') + 1).toLowerCase(Locale.ROOT);
        return KNOWN.get(n);
    }

    public static void onLevels(Collection<String> levels) {
        for (World w : group(levels)) {
            if (w.known() != null) PluginClues.add(w.known().plugin(), PluginClues.Source.WORLD, "the world is named " + w.name(), false);
        }
    }
}
