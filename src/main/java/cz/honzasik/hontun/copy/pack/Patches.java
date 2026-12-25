package cz.honzasik.hontun.copy.pack;

import java.io.IOException;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

final class Patches {
    private record Change(byte[] data, String from) {}

    private final Map<String, Map<String, Change>> files = new HashMap<>();
    private final Map<String, Set<String>> gone = new HashMap<>();

    void put(String layer, String path, byte[] data) {
        change(layer, path, new Change(data, null));
    }

    void copy(String layer, String path, String from) {
        change(layer, path, new Change(null, from));
    }

    private void change(String layer, String path, Change change) {
        files.computeIfAbsent(layer, k -> new HashMap<>()).put(path, change);
        gone.getOrDefault(layer, new HashSet<>()).remove(path);
    }

    void drop(String layer, String path) {
        gone.computeIfAbsent(layer, k -> new HashSet<>()).add(path);
        files.getOrDefault(layer, new HashMap<>()).remove(path);
    }

    boolean has(String layer, String path) {
        return files.getOrDefault(layer, Map.of()).containsKey(path);
    }

    byte[] bytes(PackFiles pack, String layer, String path) throws IOException {
        Change c = files.getOrDefault(layer, Map.of()).get(path);
        return c == null ? pack.bytes(layer, path) : c.from() == null ? c.data() : pack.bytes(c.from(), path);
    }

    Set<String> paths(PackFiles pack, String layer) {
        Set<String> out = new TreeSet<>(pack.paths(layer));
        out.addAll(files.getOrDefault(layer, Map.of()).keySet());
        out.removeAll(gone.getOrDefault(layer, Set.of()));
        return out;
    }
}
