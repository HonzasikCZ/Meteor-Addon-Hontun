package cz.honzasik.hontun.utils;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public record ReleaseNotes(String version, String url, List<Point> points, int more) {
    public record Point(String text, String detail, boolean fix) {}

    public record Seen(String version, String before) {}

    private static final int MAX_POINTS = 5;
    private static final int MAX_TEXT = 70;
    private static final int MAX_DETAIL = 60;
    private static final Pattern LEAD = Pattern.compile("^\\*\\*(.+?)\\*\\*");
    private static final Pattern LINK = Pattern.compile("\\[([^\\]]+)]\\([^)]*\\)");

    static ReleaseNotes of(JsonObject release) {
        if (!release.has("body") || release.get("body").isJsonNull()) return null;
        String url = release.has("html_url") && !release.get("html_url").isJsonNull() ? release.get("html_url").getAsString() : "";
        if (!url.startsWith("https://github.com/")) url = "";
        List<Point> leads = new ArrayList<>(), rest = new ArrayList<>();
        for (String raw : release.get("body").getAsString().split("\\R")) {
            if (!raw.startsWith("- ") && !raw.startsWith("* ")) continue;
            String line = raw.substring(2).strip();
            Matcher m = LEAD.matcher(line);
            if (m.find()) leads.add(new Point(plain(m.group(1), MAX_TEXT), plain(line.substring(m.end()), MAX_DETAIL), false));
            else if (!line.isEmpty()) rest.add(new Point(plain(line, MAX_TEXT), "", line.startsWith("Fixed ")));
        }
        int all = leads.size() + rest.size();
        if (all == 0) return null;
        List<Point> out = new ArrayList<>(leads.subList(0, Math.min(MAX_POINTS, leads.size())));
        for (int i = 0; i < rest.size() && out.size() < MAX_POINTS; i++) out.add(rest.get(i));
        String tag = release.has("tag_name") ? release.get("tag_name").getAsString() : "";
        return new ReleaseNotes(tag, url, List.copyOf(out), all - out.size());
    }

    private static String plain(String line, int max) {
        String s = LINK.matcher(line).replaceAll("$1").replace("**", "").replace("`", "").strip();
        int end = s.indexOf(". ");
        if (end > 0) s = s.substring(0, end);
        while (s.endsWith(".") || s.endsWith(":")) s = s.substring(0, s.length() - 1);
        if (s.length() <= max) return s;
        int cut = s.lastIndexOf(' ', max);
        s = s.substring(0, cut > 20 ? cut : max);
        while (s.endsWith(",")) s = s.substring(0, s.length() - 1);
        return s + "...";
    }

    private static Path folder() {
        return FabricLoader.getInstance().getGameDir().resolve("hontun");
    }

    private static Path file() {
        return folder().resolve(".state").resolve("version.json");
    }

    static boolean firstStart() {
        return !Files.exists(file()) && !Files.isDirectory(folder());
    }

    static Seen seen() {
        try {
            if (Files.isRegularFile(file())) {
                JsonObject json = JsonParser.parseString(Files.readString(file(), StandardCharsets.UTF_8)).getAsJsonObject();
                return new Seen(json.has("seen") ? json.get("seen").getAsString() : "", json.has("before") ? json.get("before").getAsString() : "");
            }
        } catch (Throwable ignored) {
        }
        return new Seen("", "");
    }

    static void save(String version, String before) {
        try {
            JsonObject json = new JsonObject();
            json.addProperty("seen", version);
            json.addProperty("before", before);
            Files.createDirectories(file().getParent());
            Files.writeString(file(), json.toString(), StandardCharsets.UTF_8);
        } catch (Throwable ignored) {
        }
    }
}
