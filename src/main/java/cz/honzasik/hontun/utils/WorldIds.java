package cz.honzasik.hontun.utils;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

public final class WorldIds {
    private static final int MAX_WORLDS = 64;

    private static final Map<String, String> XAERO = new LinkedHashMap<>();
    private static final Map<String, String> WORLD_INFO = new LinkedHashMap<>();
    private static String world;

    private WorldIds() {}

    static void observe(Packet<?> packet) {
        String next = packet instanceof ClientboundLoginPacket login ? login.commonPlayerSpawnInfo().dimension().identifier().toString()
                : packet instanceof ClientboundRespawnPacket respawn ? respawn.commonPlayerSpawnInfo().dimension().identifier().toString() : null;
        if (next == null) return;
        synchronized (XAERO) {
            world = next;
        }
    }

    public static void onPayload(String channel, byte[] data) {
        if (channel == null) return;
        boolean xaero = channel.startsWith("xaero");
        if (!xaero && !channel.startsWith("worldinfo:")) return;
        String id = ChannelReader.mapId(channel, data);
        if (id == null) return;
        synchronized (XAERO) {
            if (world == null) return;
            Map<String, String> ids = xaero ? XAERO : WORLD_INFO;
            String old = ids.get(world);
            if (old != null && !old.equals(id)) ids.put(world, "");
            else if (old == null && ids.size() < MAX_WORLDS) ids.put(world, id);
        }
    }

    public static String of(String dimension) {
        if (dimension == null) return null;
        synchronized (XAERO) {
            String id = XAERO.getOrDefault(dimension, "");
            if (id.isEmpty()) id = WORLD_INFO.getOrDefault(dimension, "");
            return id.isEmpty() ? null : id;
        }
    }

    public static Map<String, String> all() {
        synchronized (XAERO) {
            Map<String, String> out = new LinkedHashMap<>();
            Set<String> worlds = new LinkedHashSet<>(XAERO.keySet());
            worlds.addAll(WORLD_INFO.keySet());
            for (String w : worlds) {
                String id = of(w);
                if (id != null) out.put(w, id);
            }
            return out;
        }
    }

    static void clear() {
        synchronized (XAERO) {
            XAERO.clear();
            WORLD_INFO.clear();
            world = null;
        }
    }
}
