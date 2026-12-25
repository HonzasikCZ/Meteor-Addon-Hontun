package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.bot.ScoutTask;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.util.Util;

import java.util.ArrayDeque;
import java.util.Collection;
import java.util.Deque;

final class BotScans {
    private static final long FORGET_MS = 60_000L;

    private static final Deque<ServerData> QUEUE = new ArrayDeque<>();
    private static ServerData now;
    private static int done, total;
    private static long tickedAt;

    private BotScans() {}

    static boolean active() {
        return now != null || !QUEUE.isEmpty();
    }

    static String name() {
        if (now == null) return "";
        return now.name == null || now.name.isBlank() ? now.ip : now.name;
    }

    static int number() {
        return Math.max(1, Math.min(done + (now == null ? 0 : 1), total));
    }

    static int total() {
        return total;
    }

    static void start(Collection<ServerData> servers) {
        clear();
        if (servers.isEmpty() || !free()) return;
        QUEUE.addAll(servers);
        total = QUEUE.size();
        tickedAt = Util.getMillis();
        tick();
    }

    static void stop() {
        boolean mine = now != null && ScoutTask.view(now.ip) != null;
        clear();
        if (mine) ScoutTask.stopCurrent();
    }

    static void tick() {
        if (!active()) return;
        long t = Util.getMillis();
        boolean forgotten = t - tickedAt > FORGET_MS;
        tickedAt = t;
        if (forgotten) {
            clear();
            return;
        }
        if (ScoutTask.running()) return;
        if (!free()) {
            clear();
            return;
        }
        if (now != null) {
            ScoutTask.View ended = ScoutTask.view(now.ip);
            if (ended != null && ended.state() == ScoutTask.State.STOPPED) {
                clear();
                return;
            }
            now = null;
            done++;
        }
        while (!QUEUE.isEmpty()) {
            ServerData next = QUEUE.poll();
            if (ScoutTask.start(next) == null) {
                now = next;
                return;
            }
            done++;
        }
        clear();
    }

    private static boolean free() {
        Minecraft mc = Minecraft.getInstance();
        return mc.getConnection() == null && mc.level == null && mc.getSingleplayerServer() == null;
    }

    static void clear() {
        QUEUE.clear();
        now = null;
        done = 0;
        total = 0;
    }
}
