package cz.honzasik.hontun.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class PluginClues {
    public enum Source {
        CHANNEL("channel"), REGISTRY("registry"), ATTRIBUTE("attribute"), TAG("tag"), WORLD("world"), DATA_PACK("data pack"),
        COMMAND("command"), CLICK("click command"), INSPECT("inspect"), PING("pings"), TOAST("advancement"), COOKIE("cookie"),
        MODIFIER("your attributes"), ITEM("item"), PACK("resource pack"), BOSSBAR("boss bar"), CHAT("chat");

        public final String label;

        Source(String label) {
            this.label = label;
        }
    }

    public record Clue(String plugin, Source source, String why, boolean sure, boolean proxy, long at) {}

    private static final int MAX_PLUGINS = 512;
    private static final int MAX_CLUES = 12;
    private static final int MAX_NAME = 64;
    private static final int MAX_WHY = 160;
    private static final Map<String, List<Clue>> CLUES = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
    private static volatile int version;

    private PluginClues() {}

    public static void add(String plugin, Source source, String why, boolean sure) {
        add(plugin, source, why, sure, false);
    }

    public static void add(String plugin, Source source, String why, boolean sure, boolean proxy) {
        put(plugin, source, why, sure, proxy, false);
    }

    static void only(Source source, Map<String, String> why, Set<String> sure) {
        Set<String> kept = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String n : why.keySet()) kept.add(ChannelPlugins.canonical(n));
        synchronized (CLUES) {
            for (String n : List.copyOf(CLUES.keySet())) {
                if (kept.contains(n)) continue;
                List<Clue> old = CLUES.get(n), next = old.stream().filter(c -> c.source() != source || c.proxy()).toList();
                if (next.size() == old.size()) continue;
                if (next.isEmpty()) CLUES.remove(n);
                else CLUES.put(n, next);
                version++;
            }
        }
        why.forEach((plugin, text) -> put(plugin, source, text, sure.contains(plugin), false, true));
    }

    private static void put(String plugin, Source source, String why, boolean sure, boolean proxy, boolean lower) {
        String n = plugin == null ? "" : ChannelPlugins.canonical(plugin.strip());
        if (n == null || n.isBlank() || n.length() > MAX_NAME || source == null) return;
        String w = why == null ? "" : why.strip();
        if (w.length() > MAX_WHY) w = w.substring(0, MAX_WHY - 1) + "…";
        synchronized (CLUES) {
            List<Clue> old = CLUES.get(n);
            if (old == null && CLUES.size() >= MAX_PLUGINS) return;
            List<Clue> next = old == null ? new ArrayList<>() : new ArrayList<>(old);
            for (int i = 0; i < next.size(); i++) {
                Clue c = next.get(i);
                if (c.source() != source || c.proxy() != proxy) continue;
                if (c.sure() == sure && c.why().equals(w)) return;
                if (c.sure() && !sure && !lower) return;
                next.set(i, new Clue(n, source, w, sure, proxy, c.at()));
                CLUES.put(n, List.copyOf(next));
                version++;
                return;
            }
            if (next.size() >= MAX_CLUES) return;
            next.add(new Clue(n, source, w, sure, proxy, System.currentTimeMillis()));
            CLUES.put(n, List.copyOf(next));
            version++;
        }
    }

    public static List<String> plugins() {
        synchronized (CLUES) {
            return List.copyOf(CLUES.keySet());
        }
    }

    public static List<Clue> of(String plugin) {
        if (plugin == null) return List.of();
        synchronized (CLUES) {
            List<Clue> l = CLUES.get(plugin);
            return l == null ? List.of() : l;
        }
    }

    public static boolean sure(String plugin) {
        for (Clue c : of(plugin)) if (c.sure()) return true;
        return false;
    }

    public static int version() {
        return version;
    }

    static void switched() {
        synchronized (CLUES) {
            Map<String, List<Clue>> keep = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
            CLUES.forEach((n, l) -> {
                List<Clue> p = l.stream().filter(Clue::proxy).toList();
                if (!p.isEmpty()) keep.put(n, p);
            });
            CLUES.clear();
            CLUES.putAll(keep);
            version++;
        }
    }

    static void clear() {
        synchronized (CLUES) {
            CLUES.clear();
            version++;
        }
    }
}
