package cz.honzasik.hontun.utils;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.logging.LogUtils;
import meteordevelopment.meteorclient.utils.misc.Version;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

public final class HontunUpdate {
    public enum State { UNKNOWN, UP_TO_DATE, OUTDATED }

    private static final Logger LOG = LogUtils.getLogger();
    private static final String RELEASES = "https://api.github.com/repos/HonzasikCZ/Meteor-Addon-Hontun/releases/";
    private static final int MAX_BODY = 1 << 20;

    private static volatile State state = State.UNKNOWN;
    private static volatile String current = "";
    private static volatile String latest = "";
    private static volatile boolean started;
    private static volatile ReleaseNotes notes;
    private static volatile String before = "";
    private static volatile boolean unseen;

    private HontunUpdate() {}

    public static void start() {
        if (started) return;
        started = true;
        current = FabricLoader.getInstance().getModContainer("hontun")
                .map(c -> c.getMetadata().getVersion().getFriendlyString())
                .orElse("");
        boolean fresh = ReleaseNotes.firstStart();
        Thread thread = new Thread(() -> run(fresh), "Hontun-update");
        thread.setDaemon(true);
        thread.start();
    }

    private static void run(boolean fresh) {
        String mine = clean(current);
        ReleaseNotes.Seen seen = ReleaseNotes.seen();
        boolean news = !fresh && !mine.equals(seen.version()) && !mine.equals("0");
        if (fresh) ReleaseNotes.save(mine, "");
        before = news ? seen.version() : seen.before();
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(6)).build();
            JsonObject json = release(client, "latest");
            if (json == null || !json.has("tag_name")) return;
            String tag = json.get("tag_name").getAsString();
            if (tag == null || tag.isBlank()) return;
            latest = tag;
            Version latestVersion = new Version(clean(tag));
            Version currentVersion = new Version(clean(current));
            state = latestVersion.isHigherThan(currentVersion) ? State.OUTDATED : State.UP_TO_DATE;
            if (!clean(tag).equals(mine)) json = news ? release(client, "tags/" + mine) : null;
            ReleaseNotes found = json == null ? null : ReleaseNotes.of(json);
            if (found == null) return;
            notes = found;
            unseen = news;
        } catch (Throwable t) {
            LOG.warn("[Hontun] Version check failed: {}", t.toString());
        }
    }

    private static JsonObject release(HttpClient client, String which) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(RELEASES + which))
                .timeout(Duration.ofSeconds(8))
                .header("User-Agent", "Hontun-Addon")
                .header("Accept", "application/vnd.github+json")
                .GET()
                .build();
        HttpResponse<String> response = client.send(request, HttpResponse.BodyHandlers.ofString());
        if (response.statusCode() != 200 || response.body().length() > MAX_BODY) return null;
        return JsonParser.parseString(response.body()).getAsJsonObject();
    }

    public static ReleaseNotes notes() {
        return notes;
    }

    public static String before() {
        return before;
    }

    public static boolean unseen() {
        return unseen;
    }

    public static void markSeen() {
        if (!unseen) return;
        unseen = false;
        ReleaseNotes.save(clean(current), before);
    }

    private static String clean(String value) {
        if (value == null) return "0";
        StringBuilder sb = new StringBuilder();
        boolean seen = false;
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (Character.isDigit(c)) {
                sb.append(c);
                seen = true;
            } else if (c == '.' && seen) {
                sb.append(c);
            } else if (seen) {
                break;
            }
        }
        String out = sb.toString();
        return out.isEmpty() ? "0" : out;
    }

    public static State state() {
        return state;
    }

    public static String current() {
        return current;
    }

    public static String latest() {
        return latest;
    }
}
