package cz.honzasik.hontun.serverlog;

import net.minecraft.client.multiplayer.ServerData;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class PingRound {
    private static final long JUDGE_MS = 5_000L;
    private static final int MAX = 512;
    private static final Map<Object, PingRound> ROUNDS = new WeakHashMap<>();

    private final Map<String, Long> started = new HashMap<>();
    private final Set<String> answered = new HashSet<>();
    private final Set<String> failed = new HashSet<>();

    private PingRound() {}

    public static void started(Object pinger, ServerData data) {
        String key = key(data);
        if (key == null) return;
        PingRound r = of(pinger);
        synchronized (r) {
            if (r.started.size() < MAX) r.started.putIfAbsent(key, System.currentTimeMillis());
        }
    }

    public static void answered(Object pinger, ServerData data) {
        String key = key(data);
        if (key == null) return;
        PingRound r = of(pinger);
        synchronized (r) {
            if (r.answered.size() < MAX) r.answered.add(key);
        }
    }

    public static void failed(Object pinger, ServerData data) {
        String key = key(data);
        if (key == null) return;
        PingRound r = of(pinger);
        long at;
        synchronized (r) {
            if (r.failed.size() >= MAX || !r.failed.add(key)) return;
            at = r.started.getOrDefault(key, System.currentTimeMillis());
        }
        String ip = data.ip;
        CompletableFuture.delayedExecutor(JUDGE_MS, TimeUnit.MILLISECONDS).execute(() -> r.judge(key, ip, data, at));
    }

    private void judge(String key, String ip, ServerData data, long at) {
        ServerData.State state = data.state();
        if (state == ServerData.State.SUCCESSFUL || state == ServerData.State.INCOMPATIBLE) return;
        synchronized (this) {
            if (answered.contains(key)) return;
            boolean online = false, near = local(key);
            for (String other : answered) online |= near || !local(other);
            if (!online) return;
        }
        ServerLog.forAddress(ip).ping(LogModel.Ping.failed(at));
    }

    private static PingRound of(Object pinger) {
        synchronized (ROUNDS) {
            return ROUNDS.computeIfAbsent(pinger, k -> new PingRound());
        }
    }

    private static String key(ServerData data) {
        if (data == null || data.ip == null || data.ip.isBlank() || data.isLan() || data.isRealm()) return null;
        return LogModel.normalise(data.ip);
    }

    private static boolean local(String address) {
        return address.startsWith("localhost") || address.startsWith("127.") || address.startsWith("10.") || address.startsWith("192.168.")
                || address.startsWith("[") || address.matches("172\\.(1[6-9]|2\\d|3[01])\\..*");
    }
}
