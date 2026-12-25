package cz.honzasik.hontun.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

public final class OtherNamespaces {
    private static final int MAX_SPACES = 512;
    private static final int MAX_NAME = 64;
    private static final int MAX_LABELS = 8192;
    private static final int MAX_LABEL = 128;

    public record Space(String name, List<String> commands, List<String> channels) {}

    private record Labels(Set<String> commands, Set<String> channels) {}

    private final Map<String, Labels> spaces = new TreeMap<>();
    private List<Space> list = List.of();
    private int labels;

    public synchronized boolean command(String space, String command) {
        Labels l = labels(space);
        return l != null && add(l.commands(), command);
    }

    public synchronized boolean channel(String space, String channel) {
        Labels l = labels(space);
        return l != null && add(l.channels(), channel);
    }

    public synchronized List<Space> list() {
        if (list == null) {
            List<Space> out = new ArrayList<>();
            spaces.forEach((name, l) -> out.add(new Space(name, List.copyOf(l.commands()), List.copyOf(l.channels()))));
            list = List.copyOf(out);
        }
        return list;
    }

    public synchronized void clear() {
        spaces.clear();
        labels = 0;
        list = List.of();
    }

    private Labels labels(String space) {
        Labels l = spaces.get(space);
        if (l != null || space.length() > MAX_NAME || spaces.size() >= MAX_SPACES) return l;
        l = new Labels(new TreeSet<>(), new TreeSet<>());
        spaces.put(space, l);
        list = null;
        return l;
    }

    private boolean add(Set<String> into, String label) {
        if (into.contains(label)) return true;
        if (labels >= MAX_LABELS || label.length() > MAX_LABEL) return false;
        labels++;
        list = null;
        return into.add(label);
    }
}
