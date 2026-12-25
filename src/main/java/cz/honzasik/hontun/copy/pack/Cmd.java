package cz.honzasik.hontun.copy.pack;

import cz.honzasik.hontun.copy.Yaml;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

record Cmd(List<Float> floats, List<Boolean> flags, List<String> strings) {
    static final Cmd NONE = new Cmd(List.of(), List.of(), List.of());

    boolean none() {
        return floats.isEmpty() && flags.isEmpty() && strings.isEmpty();
    }

    Cmd number(int index, float value) {
        return new Cmd(put(floats, index, value, 0f), flags, strings);
    }

    Cmd flag(int index) {
        return new Cmd(floats, put(flags, index, true, false), strings);
    }

    Cmd string(int index, String value) {
        return new Cmd(floats, flags, put(strings, index, value, ""));
    }

    Integer number() {
        Integer whole = whole();
        return whole != null && Math.abs(whole) <= 1 << 24 ? whole : null;
    }

    Integer whole() {
        if (floats.size() != 1 || !flags.isEmpty() || !strings.isEmpty()) return null;
        float f = floats.getFirst();
        return f == Math.rint(f) && Math.abs(f) < Integer.MAX_VALUE ? (int) f : null;
    }

    String label() {
        Integer number = number();
        if (number != null) return number < 0 ? "minus_" + -number : String.valueOf(number);
        List<String> parts = new ArrayList<>();
        for (float f : floats) if (f != 0f) parts.add(String.valueOf(f).replace(".0", ""));
        for (String s : strings) if (!s.isEmpty()) parts.add(s);
        for (int i = 0; i < flags.size(); i++) if (flags.get(i)) parts.add("flag" + i);
        return String.join("_", parts);
    }

    Map<String, Object> yaml() {
        Map<String, Object> out = Yaml.map();
        if (!floats.isEmpty()) out.put("float", one(floats.stream().map(f -> f == Math.rint(f) && Math.abs(f) <= 1 << 24 ? (Object) (int) (float) f : f).toList()));
        if (!flags.isEmpty()) out.put("flag", one(flags));
        if (!strings.isEmpty()) out.put("string", one(strings));
        return out;
    }

    private static Object one(List<?> list) {
        return list.size() == 1 ? list.getFirst() : list;
    }

    private static <T> List<T> put(List<T> list, int index, T value, T empty) {
        List<T> out = new ArrayList<>(list);
        while (out.size() <= index) out.add(empty);
        out.set(index, value);
        return List.copyOf(out);
    }
}
