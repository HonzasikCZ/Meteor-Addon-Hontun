package cz.honzasik.hontun.copy.pack;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.BiPredicate;

final class Namer<T> {
    private static final int MAX = 64;
    private static final int LEVELS = 6;

    private record Open<T>(T thing, List<String> names) {
        String at(int level) {
            return level < names.size() ? names.get(level) : null;
        }
    }

    private final Set<String> used = new HashSet<>();
    private final BiPredicate<T, String> allowed;
    private final BiConsumer<T, String> set;

    Namer(BiPredicate<T, String> allowed, BiConsumer<T, String> set) {
        this.allowed = allowed;
        this.set = set;
    }

    void name(Map<T, List<String>> things) {
        List<Open<T>> open = new ArrayList<>();
        things.forEach((t, names) -> open.add(new Open<>(t, names)));
        for (int level = 0; level < LEVELS && !open.isEmpty(); level++) {
            Map<String, Integer> count = new HashMap<>();
            for (Open<T> o : open) if (o.at(level) != null) count.merge(o.at(level), 1, Integer::sum);
            int at = level;
            open.removeIf(o -> o.at(at) != null && count.get(o.at(at)) == 1 && take(o.thing(), o.at(at)));
        }
        Map<String, Integer> next = new HashMap<>();
        for (Open<T> o : open) {
            String first = o.names().getFirst(), name = first;
            int n = next.getOrDefault(first, 2);
            while (!take(o.thing(), name)) name = first + "_" + n++;
            next.put(first, n);
        }
    }

    private boolean take(T thing, String name) {
        if (used.contains(name) || !allowed.test(thing, name)) return false;
        used.add(name);
        set.accept(thing, name);
        return true;
    }

    static List<String> levels(String id, String end, String fallback) {
        String[] parts = Ref.path(id).split("/");
        String last = parts.length == 0 ? "" : parts[parts.length - 1];
        List<String> out = new ArrayList<>();
        boolean digits = !last.isEmpty() && last.chars().allMatch(c -> c >= '0' && c <= '9');
        if (last.isEmpty() || Ref.random(last) && (!digits || parts.length < 2)) {
            out.add(clean(fallback));
            return out;
        }
        String name = "";
        for (int n = parts.length - 1; n >= 0; n--) {
            name = name.isEmpty() ? parts[n] : parts[n] + "_" + name;
            if (n == parts.length - 1 && weak(last) && parts.length > 1) continue;
            String clean = clean(name + end);
            if (!clean.isEmpty() && !out.contains(clean)) out.add(clean);
        }
        String whole = clean(Ref.space(id) + "_" + name + end);
        if (!out.contains(whole)) out.add(whole);
        return out;
    }

    static boolean weak(String name) {
        return name.length() <= 2 || Ref.random(name);
    }

    static String clean(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toLowerCase(Locale.ROOT).toCharArray()) {
            boolean ok = c >= 'a' && c <= 'z' || c >= '0' && c <= '9';
            if (ok) sb.append(c);
            else if (!sb.isEmpty() && sb.charAt(sb.length() - 1) != '_') sb.append('_');
        }
        while (!sb.isEmpty() && sb.charAt(sb.length() - 1) == '_') sb.setLength(sb.length() - 1);
        String out = sb.length() > MAX ? sb.substring(sb.length() - MAX) : sb.toString();
        while (out.startsWith("_")) out = out.substring(1);
        return out.isEmpty() ? "item" : out;
    }

    static String title(String id) {
        StringBuilder sb = new StringBuilder();
        for (String word : clean(id).split("_")) {
            if (word.isEmpty()) continue;
            if (!sb.isEmpty()) sb.append(' ');
            sb.append(Character.toUpperCase(word.charAt(0))).append(word, 1, word.length());
        }
        return sb.toString();
    }
}
