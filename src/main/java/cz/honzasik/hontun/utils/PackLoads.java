package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.serverlog.LogModel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.server.PackLoadFeedback;
import net.minecraft.client.resources.server.PackReloadConfig;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;

import java.net.InetSocketAddress;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PackLoads {
    public record Source(String url, String hash, String server, String shown, String ip, boolean local) {}

    public record Times(long download, boolean cached, long apply, boolean applying) {}

    private static final class Load {
        Source source;
        long downloadAt, download = -1L, applyAt, apply = -1L;
        boolean cached;
    }

    private static final int CAP = 64;
    private static final Map<UUID, Load> LOADS = new LinkedHashMap<>();

    private PackLoads() {}

    public static synchronized void clear() {
        LOADS.clear();
    }

    public static void pushed(ClientboundResourcePackPushPacket packet, ServerData data, Connection connection) {
        String address = data == null || data.ip == null ? "" : data.ip;
        String ip = "";
        boolean local = !address.isBlank() && PackWords.localName(address);
        boolean proxied = false;
        try {
            proxied = PackFetch.via() != null;
        } catch (Throwable t) {
            proxied = true;
        }
        if (!proxied && connection != null && connection.getRemoteAddress() instanceof InetSocketAddress at && at.getAddress() != null) {
            ip = at.getAddress().getHostAddress();
            local |= PackWords.local(at.getAddress());
        }
        Load l = new Load();
        l.source = new Source(packet.url() == null ? "" : packet.url(), packet.hash() == null ? "" : packet.hash(),
            address.isBlank() ? "" : LogModel.normalise(address), PackWords.site(address), ip, local);
        synchronized (PackLoads.class) {
            LOADS.remove(packet.id());
            if (LOADS.size() >= CAP) LOADS.remove(LOADS.keySet().iterator().next());
            LOADS.put(packet.id(), l);
        }
    }

    public static synchronized Source source(UUID id) {
        Load l = id == null ? null : LOADS.get(id);
        return l == null ? null : l.source;
    }

    static synchronized void requested(UUID id) {
        Load l = LOADS.get(id);
        if (l == null) return;
        l.downloadAt = System.currentTimeMillis();
        l.cached = true;
    }

    static synchronized void downloading(UUID id) {
        Load l = LOADS.get(id);
        if (l != null) l.cached = false;
    }

    static synchronized void downloaded(UUID id, boolean success) {
        Load l = LOADS.get(id);
        if (l == null || l.downloadAt == 0L) return;
        l.download = success ? System.currentTimeMillis() - l.downloadAt : -1L;
    }

    public static void reloading(List<PackReloadConfig.IdAndPath> packs) {
        long now = System.currentTimeMillis();
        for (PackReloadConfig.IdAndPath p : packs) {
            Source source;
            long download;
            synchronized (PackLoads.class) {
                Load l = LOADS.get(p.id());
                if (l == null) continue;
                if (l.apply < 0L) l.applyAt = now;
                source = l.source;
                download = l.cached ? -1L : l.download;
            }
            PackScan.loaded(p.id(), source, p.path(), download);
        }
    }

    static synchronized void result(UUID id, PackLoadFeedback.FinalResult result) {
        Load l = LOADS.get(id);
        if (l == null || l.applyAt == 0L || l.apply >= 0L) return;
        if (result == PackLoadFeedback.FinalResult.APPLIED) l.apply = System.currentTimeMillis() - l.applyAt;
        else l.applyAt = 0L;
    }

    public static synchronized Times times(UUID id) {
        Load l = id == null ? null : LOADS.get(id);
        if (l == null) return null;
        return new Times(l.download, l.cached && l.download >= 0L, l.apply, l.applyAt > 0L && l.apply < 0L);
    }
}
