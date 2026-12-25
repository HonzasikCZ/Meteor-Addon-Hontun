package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.inspect.Out;
import cz.honzasik.hontun.modules.ChannelSender;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.network.chat.MutableComponent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SenderReplies {
    private record Reply(String channel, int length, long afterMs) {}

    private static final long WINDOW_MS = 2_000L;
    private static final int MAX_CHANNELS = 128;
    private static final int SHOWN = 3;
    private static final int MAX_NAME = 80;

    private static final Map<String, Reply> REPLIES = new LinkedHashMap<>();
    private static volatile String sent;
    private static long sentAt;
    private static int more;
    private static boolean moved;

    private SenderReplies() {}

    public static void watch(String channel) {
        synchronized (REPLIES) {
            REPLIES.clear();
            more = 0;
            moved = false;
            sentAt = System.nanoTime();
            sent = channel;
        }
    }

    public static void onPayload(String channel, int length) {
        if (sent == null || channel == null || channel.equals("minecraft:brand") || channel.equals("minecraft:register") || channel.equals("minecraft:unregister")) return;
        synchronized (REPLIES) {
            if (sent == null || moved) return;
            long after = (System.nanoTime() - sentAt) / 1_000_000L;
            if (after > WINDOW_MS) return;
            if (REPLIES.size() >= MAX_CHANNELS || REPLIES.containsKey(channel)) more++;
            else REPLIES.put(channel, new Reply(channel, length, after));
        }
    }

    public static void tick() {
        if (sent == null) return;
        String to;
        List<Reply> all;
        int rest;
        boolean left;
        synchronized (REPLIES) {
            if (sent == null || (System.nanoTime() - sentAt) / 1_000_000L < WINDOW_MS) return;
            to = sent;
            all = new ArrayList<>(REPLIES.values());
            rest = more;
            left = moved;
            sent = null;
            REPLIES.clear();
        }
        ChannelSender module = Modules.get().get(ChannelSender.class);
        if (module == null) return;
        if (all.isEmpty()) {
            module.info(Out.text(left ? "no answer before the server changed" : "no answer in 2 s"));
            return;
        }
        String space = to.substring(0, to.indexOf(':') + 1);
        List<Reply> sorted = new ArrayList<>();
        for (Reply r : all) if (r.channel().startsWith(space)) sorted.add(r);
        for (Reply r : all) if (!r.channel().startsWith(space)) sorted.add(r);
        MutableComponent line = Out.text("");
        for (int i = 0; i < Math.min(SHOWN, sorted.size()); i++) {
            Reply r = sorted.get(i);
            String name = r.channel().length() > MAX_NAME ? r.channel().substring(0, MAX_NAME - 1) + "…" : r.channel();
            if (i > 0) line.append(Out.sep());
            line.append(Out.value(name)).append(Out.text(", " + r.length() + " B, after " + r.afterMs() + " ms"));
        }
        rest += sorted.size() - Math.min(SHOWN, sorted.size());
        if (rest > 0) line.append(Out.muted(" and " + rest + " more"));
        module.info(Out.kv(sorted.size() == 1 && rest == 0 ? "Answer" : "Answers", line));
    }

    static void switched() {
        synchronized (REPLIES) {
            moved = true;
        }
    }

    public static void clear() {
        synchronized (REPLIES) {
            sent = null;
            more = 0;
            REPLIES.clear();
        }
    }
}
