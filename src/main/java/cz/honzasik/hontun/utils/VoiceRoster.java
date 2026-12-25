package cz.honzasik.hontun.utils;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public final class VoiceRoster {

    private static final int MAX = 1000;
    private static final int MAX_GROUPS = 200;
    static final int MUTED = 0b11;
    static final int IN_GROUP = 1 << 5;

    public record Group(String name, boolean password) {}

    private static final Map<UUID, String> PLAYERS = new ConcurrentHashMap<>();
    private static final Map<UUID, Boolean> SILENT = new ConcurrentHashMap<>();
    private static final Map<UUID, Group> GROUPS = new ConcurrentHashMap<>();

    private VoiceRoster() {}

    public static void onPayload(String channel, byte[] data) {
        if (channel == null || data == null) return;
        switch (channel) {
            case "voicechat:states" -> states(data);
            case "voicechat:state" -> single(data);
            case "voicechat:remove_state" -> remove(data);
            case "voicechat:add_group" -> group(data);
            case "voicechat:remove_group" -> {
                UUID id = readUuid(data, new int[]{0});
                if (id != null) GROUPS.remove(id);
            }
            default -> {}
        }
    }

    public static List<String> names() {
        return new ArrayList<>(PLAYERS.values());
    }

    public static int players() {
        return PLAYERS.size();
    }

    public static int muted() {
        int n = 0;
        for (boolean silent : SILENT.values()) if (silent) n++;
        return n;
    }

    public static List<Group> groups() {
        List<Group> out = new ArrayList<>(GROUPS.values());
        out.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.name(), b.name()));
        return out;
    }

    static String groupName(UUID id) {
        Group g = id == null ? null : GROUPS.get(id);
        return g == null ? null : g.name();
    }

    public static void clear() {
        PLAYERS.clear();
        SILENT.clear();
        GROUPS.clear();
    }

    private static void states(byte[] d) {
        int[] p = {0};
        Integer count = readInt(d, p);
        if (count == null || count < 0 || count > MAX) return;
        Map<UUID, String> fresh = new ConcurrentHashMap<>();
        Map<UUID, Boolean> silent = new ConcurrentHashMap<>();
        for (int i = 0; i < count; i++) {
            if (!state(d, p, fresh, silent)) return;
        }
        PLAYERS.clear();
        PLAYERS.putAll(fresh);
        SILENT.clear();
        SILENT.putAll(silent);
    }

    private static void single(byte[] d) {
        int[] p = {0};
        state(d, p, PLAYERS, SILENT);
    }

    private static void group(byte[] d) {
        int[] p = {0};
        UUID id = readUuid(d, p);
        String name = id == null ? null : readUtf(d, p);
        if (name == null || name.isBlank() || p[0] >= d.length) return;
        if (GROUPS.size() < MAX_GROUPS || GROUPS.containsKey(id)) GROUPS.put(id, new Group(name.strip(), d[p[0]] == 1));
    }

    private static void remove(byte[] d) {
        int[] p = {0};
        UUID id = readUuid(d, p);
        if (id == null) return;
        PLAYERS.remove(id);
        SILENT.remove(id);
    }

    private static boolean state(byte[] d, int[] p, Map<UUID, String> out, Map<UUID, Boolean> silent) {
        if (p[0] >= d.length) return false;
        int flags = d[p[0]++] & 0xFF;
        UUID id = readUuid(d, p);
        if (id == null) return false;
        String name = readUtf(d, p);
        if (name == null) return false;
        if ((flags & IN_GROUP) != 0 && readUuid(d, p) == null) return false;
        if (!name.isEmpty() && (out.size() < MAX || out.containsKey(id))) {
            out.put(id, name);
            silent.put(id, (flags & MUTED) != 0);
        }
        return true;
    }

    private static Integer readInt(byte[] d, int[] p) {
        if (p[0] + 4 > d.length) return null;
        int v = ((d[p[0]] & 0xFF) << 24) | ((d[p[0] + 1] & 0xFF) << 16)
            | ((d[p[0] + 2] & 0xFF) << 8) | (d[p[0] + 3] & 0xFF);
        p[0] += 4;
        return v;
    }

    private static UUID readUuid(byte[] d, int[] p) {
        if (p[0] + 16 > d.length) return null;
        long hi = 0;
        long lo = 0;
        for (int i = 0; i < 8; i++) hi = (hi << 8) | (d[p[0] + i] & 0xFFL);
        for (int i = 8; i < 16; i++) lo = (lo << 8) | (d[p[0] + i] & 0xFFL);
        p[0] += 16;
        return new UUID(hi, lo);
    }

    private static String readUtf(byte[] d, int[] p) {
        Integer len = readVarInt(d, p);
        if (len == null || len < 0 || len > 768 || p[0] + len > d.length) return null;
        String s = new String(d, p[0], len, StandardCharsets.UTF_8);
        p[0] += len;
        return s;
    }

    private static Integer readVarInt(byte[] d, int[] p) {
        int v = 0;
        int pos = 0;
        while (true) {
            if (p[0] >= d.length) return null;
            int b = d[p[0]++] & 0xFF;
            v |= (b & 0x7F) << pos;
            if ((b & 0x80) == 0) break;
            pos += 7;
            if (pos >= 32) return null;
        }
        return v;
    }
}
