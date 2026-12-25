package cz.honzasik.hontun.utils;

import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PackMakers {
    public record Mark(String plugin, String where, boolean maker) {}

    private static final Map<String, String> MAKERS = new LinkedHashMap<>();
    private static final Map<String, String> PARTS = new LinkedHashMap<>();
    private static final Map<String, String> HOSTS = Map.of(
        "hermes.nexomc.com", "Nexo",
        "atlas.nexomc.com", "Nexo",
        "atlas.oraxen.com", "Oraxen");

    static {
        MAKERS.put("nexo", "Nexo");
        MAKERS.put("oraxen", "Oraxen");
        MAKERS.put("craftengine", "CraftEngine");
        MAKERS.put("itemsadder", "ItemsAdder");
        MAKERS.put("_iainternal", "ItemsAdder");
        PARTS.put("modelengine", "ModelEngine");
        PARTS.put("bettermodel", "BetterModel");
        PARTS.put("mythicmobs", "MythicMobs");
        PARTS.put("mythic", "MythicMobs");
        PARTS.put("znpcsplus", "ZNPCsPlus");
        PARTS.put("hmccosmetics", "HMCCosmetics");
        PARTS.put("betterhud", "BetterHud");
        PARTS.put("creativelibs", "CreativeLibs");
    }

    private PackMakers() {}

    static String names(Collection<String> namespaces) {
        Set<String> out = new LinkedHashSet<>();
        String maker = maker(namespaces);
        if (maker != null) out.add(MAKERS.get(maker));
        PARTS.forEach((ns, name) -> {
            if (namespaces.contains(ns)) out.add(name);
        });
        return String.join(", ", out);
    }

    static List<Mark> of(String url, PackScan.Result r) {
        List<String> spaces = r != null && r.state() == PackScan.State.DONE ? r.namespaces() : List.of();
        List<Mark> out = new ArrayList<>();
        String maker = maker(spaces), host = host(url);
        if (maker != null) out.add(new Mark(MAKERS.get(maker), "assets/" + maker + " in ", true));
        else if (HOSTS.containsKey(host)) out.add(new Mark(HOSTS.get(host), host + " hosts ", true));
        PARTS.forEach((ns, name) -> {
            if (spaces.contains(ns) && out.stream().noneMatch(m -> m.plugin().equals(name))) out.add(new Mark(name, "assets/" + ns + " in ", false));
        });
        return out;
    }

    static String model(String namespace) {
        return MAKERS.get(namespace);
    }

    private static String maker(Collection<String> namespaces) {
        for (String ns : MAKERS.keySet()) if (namespaces.contains(ns)) return ns;
        return null;
    }

    private static String host(String url) {
        try {
            String host = URI.create(url).getHost();
            return host == null ? "" : host.toLowerCase(Locale.ROOT);
        } catch (Throwable t) {
            return "";
        }
    }
}
