package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.commands.PluginScanner;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

public final class PluginFinds {
    public record Way(String channel, boolean proxy) {}

    private static Map<String, List<Way>> ways = Map.of();
    private static int waysVersion = -1;

    private PluginFinds() {}

    public static List<String> scanned() {
        PluginScanner ps = PluginScanner.INSTANCE;
        return ps.scanned() ? ps.results() : List.of();
    }

    public static List<String> extra() {
        Set<String> seen = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String n : scanned()) {
            seen.add(n);
            seen.add(ChannelPlugins.canonical(n));
        }
        List<String> out = new ArrayList<>();
        for (String n : PluginClues.plugins()) if (seen.add(n)) out.add(n);
        return out;
    }

    public static List<String> plugins() {
        List<String> out = new ArrayList<>(scanned());
        for (String n : extra()) if (!pack(n)) out.add(n);
        return out;
    }

    public static int count() {
        return plugins().size();
    }

    public static boolean pack(String name) {
        List<PluginClues.Clue> clues = PluginClues.of(name);
        if (clues.isEmpty()) return false;
        for (PluginClues.Clue c : clues) if (c.source() != PluginClues.Source.DATA_PACK) return false;
        return true;
    }

    public static List<PluginClues.Clue> clues(String name) {
        List<PluginClues.Clue> l = PluginClues.of(name);
        return l.isEmpty() ? PluginClues.of(ChannelPlugins.canonical(name)) : l;
    }

    public static boolean proxy(String name) {
        for (PluginClues.Clue c : clues(name)) if (c.proxy()) return true;
        return false;
    }

    public static String side(String name) {
        if (!proxy(name)) return null;
        return server(name) ? "proxy + server" : "proxy";
    }

    private static boolean server(String name) {
        for (Way w : ways(name)) if (!w.proxy()) return true;
        for (PluginClues.Clue c : clues(name)) {
            if (c.proxy()) continue;
            switch (c.source()) {
                case REGISTRY, TAG, ITEM, PACK -> { if (c.sure()) return true; }
                case COMMAND -> { if (c.why().equals("/luckperms")) return true; }
                default -> {
                }
            }
        }
        for (PluginScanner.Method m : PluginScanner.INSTANCE.methods(name)) if (m != PluginScanner.Method.CHANNELS) return true;
        return false;
    }

    public static List<Way> ways(String name) {
        int v = ChannelOrigin.version();
        if (v != waysVersion) {
            waysVersion = v;
            Map<String, List<Way>> next = new HashMap<>();
            List<String> proxy = new ArrayList<>(), server = new ArrayList<>();
            for (ChannelOrigin.Channel c : ChannelOrigin.list()) {
                if (c.proxy()) proxy.add(c.name());
                if (c.server() || ChannelPlugins.voice(c.name())) server.add(c.name());
            }
            collect(next, proxy, true);
            collect(next, ChannelPlugins.withoutProxyVoice(server), false);
            ways = next;
        }
        return ways.getOrDefault(ChannelPlugins.canonical(name).toLowerCase(Locale.ROOT), List.of());
    }

    private static void collect(Map<String, List<Way>> into, Collection<String> channels, boolean proxy) {
        for (ChannelPlugins.Hit h : ChannelPlugins.resolve(channels, PluginScanner.INSTANCE.results())) {
            List<Way> l = into.computeIfAbsent(ChannelPlugins.canonical(h.plugin()).toLowerCase(Locale.ROOT), k -> new ArrayList<>());
            for (String c : h.channels()) l.add(new Way(c, proxy));
        }
    }
}
