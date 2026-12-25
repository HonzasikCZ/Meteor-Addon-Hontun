package cz.honzasik.hontun.gui.disconnect;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import cz.honzasik.hontun.utils.Rejoin;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.network.MeteorExecutor;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConfirmLinkScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.network.EventLoopGroupHolder;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class ComeBack {
    private static final long EVERY_MS = 10_000L;
    private static final long TIMEOUT_MS = 8_000L;
    private static final long ANSWER_MS = 3_000L;
    private static final long[] AFTER_JOIN_MS = {10_000L, 30_000L, 60_000L};
    private static final int MAX_JOINS = 3;
    private static final int SAMPLES = 5;
    private static final int SERVERS = 200;
    private static final long MAX_OUTAGE_S = 3 * 3600L;

    private static Rejoin.Target target;
    private static Screen parent;
    private static boolean active;
    private static boolean joining;
    private static boolean gaveUp;
    private static long downAt;
    private static long lastPing;
    private static long nextAt;
    private static int joins;
    private static long sentAt;
    private static ServerStatusPinger pinger;
    private static ServerData probe;
    private static volatile int answered;
    private static volatile int failed;
    private static int round;
    private static int[] usual = new int[0];

    private ComeBack() {}

    public static void init() {
        MeteorClient.EVENT_BUS.subscribe(new Listener());
    }

    public static final class Listener {
        @EventHandler
        private void onTick(TickEvent.Post event) {
            Minecraft mc = Minecraft.getInstance();
            Screen screen = mc.gui.screen();
            if (active) tick(mc, screen);
            if (screen instanceof DisconnectView.Host host) host.hontun$tick();
        }

        @EventHandler
        private void onJoined(GameJoinedEvent event) {
            if (!active) return;
            remember(target.server().ip, (System.currentTimeMillis() - downAt) / 1000L);
            stop();
        }
    }

    public static void start(Rejoin.Target server, Screen parentScreen, long since) {
        stop();
        target = server;
        parent = parentScreen;
        downAt = since;
        active = true;
        usual = usual(server.server().ip);
        nextAt = 0L;
    }

    public static void stop() {
        active = false;
        joining = false;
        gaveUp = false;
        joins = 0;
        lastPing = 0L;
        endPing();
    }

    public static boolean active() { return active; }

    public static boolean gaveUp() { return gaveUp; }

    public static long downAt() { return downAt; }

    public static long lastPing() { return lastPing; }

    public static long every() { return EVERY_MS; }

    public static int[] usual() { return usual; }

    public static void returned(Screen parentScreen, DisconnectReason.Info info) {
        if (!active || !joining) {
            if (!active) gaveUp = false;
            return;
        }
        joining = false;
        parent = parentScreen;
        DisconnectReason.Kind kind = info.kind();
        if (kind != DisconnectReason.Kind.DOWN && kind != DisconnectReason.Kind.OTHER) {
            stop();
            return;
        }
        if (joins >= MAX_JOINS) {
            long since = downAt;
            stop();
            downAt = since;
            gaveUp = true;
            return;
        }
        lastPing = System.currentTimeMillis();
        nextAt = lastPing + AFTER_JOIN_MS[Math.min(joins, AFTER_JOIN_MS.length - 1)];
    }

    private static void tick(Minecraft mc, Screen screen) {
        if (joining) {
            if (screen != null && screen == parent) stop();
            return;
        }
        if (!(screen instanceof DisconnectedScreen) && !(screen instanceof ConfirmLinkScreen)) {
            stop();
            return;
        }
        long now = System.currentTimeMillis();
        if (pinger != null) {
            pinger.tick();
            String ping = pingState();
            boolean refused = ping.equals("multiplayer.status.cannot_connect");
            boolean open = !refused && !ping.equals("multiplayer.status.pinging");
            if (answered == round || open && now - sentAt > ANSWER_MS) {
                lastPing = now;
                endPing();
                join();
            } else if (failed == round || refused || now - sentAt > TIMEOUT_MS) {
                lastPing = now;
                nextAt = Math.max(now + 1_000L, sentAt + EVERY_MS);
                endPing();
            }
        } else if (now >= nextAt && screen instanceof DisconnectedScreen) {
            ping(mc, now);
        }
    }

    private static String pingState() {
        ServerData p = probe;
        if (p == null || p.motd == null) return "multiplayer.status.pinging";
        return p.motd.getContents() instanceof TranslatableContents t ? t.getKey() : "";
    }

    private static void ping(Minecraft mc, long now) {
        sentAt = now;
        int id = ++round;
        ServerStatusPinger p = new ServerStatusPinger();
        ServerData data = new ServerData(target.server().name, target.server().ip, ServerData.Type.OTHER);
        pinger = p;
        probe = data;
        boolean natives = mc.options.useNativeTransport();
        MeteorExecutor.execute(() -> {
            try {
                p.pingServer(data, () -> {}, () -> answered = id, EventLoopGroupHolder.remote(natives));
            } catch (Throwable t) {
                failed = id;
            }
        });
    }

    private static void endPing() {
        ServerStatusPinger p = pinger;
        pinger = null;
        probe = null;
        if (p == null) return;
        try {
            p.removeAll();
        } catch (Throwable ignored) {
        }
    }

    private static void join() {
        joins++;
        joining = true;
        Rejoin.connect(parent, target);
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve("hontun").resolve(".state").resolve("comeback.json");
    }

    private static String key(String ip) {
        return ip == null ? "" : ip.strip().toLowerCase(Locale.ROOT);
    }

    private static JsonObject read() {
        try {
            Path f = file();
            if (!Files.isRegularFile(f) || Files.size(f) > 1 << 20) return new JsonObject();
            JsonElement e = JsonParser.parseString(Files.readString(f, StandardCharsets.UTF_8));
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (Throwable t) {
            return new JsonObject();
        }
    }

    private static int[] usual(String ip) {
        try {
            JsonElement e = read().get(key(ip));
            if (e == null || !e.isJsonArray() || e.getAsJsonArray().size() < 2) return new int[0];
            int min = Integer.MAX_VALUE, max = 0;
            for (JsonElement v : e.getAsJsonArray()) {
                int s = v.getAsInt();
                min = Math.min(min, s);
                max = Math.max(max, s);
            }
            return max <= 0 ? new int[0] : new int[]{min, max};
        } catch (Throwable t) {
            return new int[0];
        }
    }

    private static void remember(String ip, long seconds) {
        String key = key(ip);
        if (key.isEmpty() || seconds <= 0 || seconds > MAX_OUTAGE_S) return;
        MeteorExecutor.execute(() -> {
            synchronized (ComeBack.class) {
                try {
                    JsonObject all = read();
                    JsonArray old = all.has(key) && all.get(key).isJsonArray() ? all.getAsJsonArray(key) : new JsonArray();
                    JsonArray next = new JsonArray();
                    for (int i = Math.max(0, old.size() - SAMPLES + 1); i < old.size(); i++) next.add(old.get(i));
                    next.add(seconds);
                    all.remove(key);
                    while (all.size() >= SERVERS) all.remove(all.keySet().iterator().next());
                    all.add(key, next);
                    Files.createDirectories(file().getParent());
                    Files.writeString(file(), all.toString(), StandardCharsets.UTF_8);
                } catch (Throwable ignored) {
                }
            }
        });
    }
}
