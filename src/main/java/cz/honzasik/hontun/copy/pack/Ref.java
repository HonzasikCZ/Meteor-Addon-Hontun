package cz.honzasik.hontun.copy.pack;

import java.util.regex.Pattern;

final class Ref {
    private static final Pattern RANDOM = Pattern.compile("[0-9a-f]{8}-?([0-9a-f]{4}-?){3}[0-9a-f]{12}|[0-9a-f]{16,}|[0-9]+");

    private Ref() {}

    static String full(String id) {
        if (id == null || id.isEmpty()) return "";
        int colon = id.indexOf(':');
        return colon < 0 ? "minecraft:" + id : colon == 0 ? "minecraft" + id : id;
    }

    static String bare(String id) {
        return id == null ? "" : id.startsWith("minecraft:") ? id.substring(10) : id;
    }

    static String space(String id) {
        String f = full(id);
        return f.isEmpty() ? "minecraft" : f.substring(0, f.indexOf(':'));
    }

    static String path(String id) {
        String f = full(id);
        return f.substring(f.indexOf(':') + 1);
    }

    static String last(String path) {
        return path.substring(path.lastIndexOf('/') + 1);
    }

    static String file(String id, String kind, String ext) {
        return "assets/" + space(id) + "/" + kind + "/" + path(id) + ext;
    }

    static String id(String file, String kind, String ext) {
        if (!file.startsWith("assets/") || !file.endsWith(ext)) return null;
        int cut = file.indexOf('/', 7);
        if (cut < 0 || !file.startsWith(kind + "/", cut + 1)) return null;
        int from = cut + kind.length() + 2, to = file.length() - ext.length();
        return from >= to ? null : file.substring(7, cut) + ":" + file.substring(from, to);
    }

    static boolean random(String name) {
        return RANDOM.matcher(name).matches();
    }
}
