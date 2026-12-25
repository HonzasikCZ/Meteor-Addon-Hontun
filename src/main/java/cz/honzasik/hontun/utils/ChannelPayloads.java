package cz.honzasik.hontun.utils;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public final class ChannelPayloads {
    public record Payload(String channel, byte[] data, int length, int count, long last) {}

    private static final Map<String, Payload> LAST = new ConcurrentHashMap<>();
    private static final int MAX_CHANNELS = 256;
    public static final String OVERSIZE = "payload not kept (over " + MAX_CHANNELS + " channels)";
    private static final AtomicInteger SKIPPED = new AtomicInteger();

    private ChannelPayloads() {}

    public static void record(String channel, byte[] data, int length) {
        if (LAST.size() >= MAX_CHANNELS && !LAST.containsKey(channel)) {
            SKIPPED.incrementAndGet();
            Oversize.item(OVERSIZE, channel + " (" + length + " B)");
            return;
        }
        long now = System.currentTimeMillis();
        LAST.merge(channel, new Payload(channel, data, length, 1, now),
                (old, cur) -> new Payload(channel, cur.data, cur.length, old.count + 1, now));
    }

    public static Payload get(String channel) {
        return LAST.get(channel);
    }

    public static boolean has(String channel) {
        return LAST.containsKey(channel);
    }

    public static int skipped() {
        return SKIPPED.get();
    }

    public static int limit() {
        return MAX_CHANNELS;
    }

    public static void clear() {
        SKIPPED.set(0);
        LAST.clear();
    }

    private static final int MIN_RUN = 4;

    public static String strings(byte[] data) {
        if (data == null || data.length == 0) return null;
        StringBuilder out = new StringBuilder();
        StringBuilder run = new StringBuilder();
        for (byte value : data) {
            int b = value & 0xFF;
            if (b >= 0x20 && b < 0x7F) {
                run.append((char) b);
            } else {
                if (run.length() >= MIN_RUN) {
                    if (out.length() > 0) out.append('\n');
                    out.append(run);
                }
                run.setLength(0);
            }
        }
        if (run.length() >= MIN_RUN) {
            if (out.length() > 0) out.append('\n');
            out.append(run);
        }
        return out.length() == 0 ? null : out.toString();
    }

    public static String decode(byte[] data) {
        String s = strings(data);
        if (s != null) return s;
        if (data != null && data.length == 16) return "UUID " + uuid(data);
        return null;
    }

    private static String uuid(byte[] d) {
        long hi = 0;
        long lo = 0;
        for (int i = 0; i < 8; i++) hi = (hi << 8) | (d[i] & 0xFFL);
        for (int i = 8; i < 16; i++) lo = (lo << 8) | (d[i] & 0xFFL);
        return new java.util.UUID(hi, lo).toString();
    }
}
