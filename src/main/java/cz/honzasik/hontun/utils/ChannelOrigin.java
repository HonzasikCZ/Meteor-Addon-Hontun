package cz.honzasik.hontun.utils;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.login.ClientboundLoginFinishedPacket;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ChannelOrigin {
    public enum Phase { LOGIN, CONFIGURATION, BEFORE_LOGIN_PACKET, PLAY }

    public enum Origin { PROXY, SERVER, CONFIG, UNKNOWN }

    public record Channel(String name, boolean proxy, boolean server, boolean config, boolean sent, long at, int hop) {
        public Origin origin() {
            return proxy ? Origin.PROXY : server ? Origin.SERVER : config ? Origin.CONFIG : Origin.UNKNOWN;
        }
    }

    private static final int MAX_CHANNELS = 1024;
    private static final int MAX_NAME = 256;
    private static final int CAPTURED = 65536;
    private static final String REGISTER = "minecraft:register";
    private static final String UNREGISTER = "minecraft:unregister";
    private static final String BRAND = "minecraft:brand";
    private static final String BADLION = "badlion:";
    private static final Set<String> PROXY_ONLY = Set.of("fastlogin:succ", "ajqueue:toproxy", "limboauth:backend_api", "cmib:fromserver");
    private static final Set<String> PROXY_SPACES = Set.of("vc", "legacy", "velocitab");

    private static final Map<String, Channel> CHANNELS = new LinkedHashMap<>();
    private static Phase phase = Phase.LOGIN;
    private static int afterLogin;
    private static boolean joined;
    private static List<String> pending;
    private static volatile int version;

    private ChannelOrigin() {}

    public static void observe(Packet<?> packet) {
        synchronized (CHANNELS) {
            if (packet instanceof ClientboundLoginFinishedPacket || packet instanceof ClientboundStartConfigurationPacket) {
                phase = Phase.CONFIGURATION;
                return;
            }
            if (packet instanceof ClientboundFinishConfigurationPacket) {
                phase = Phase.BEFORE_LOGIN_PACKET;
                return;
            }
            if (packet instanceof ClientboundLoginPacket) {
                phase = Phase.PLAY;
                afterLogin = 0;
                joined = false;
                pending = null;
                return;
            }
            if (phase != Phase.PLAY) return;
            if (afterLogin < 2) afterLogin++;
            if (packet instanceof ClientboundPlayerAbilitiesPacket) joined = true;
            if (pending == null) return;
            if (packet instanceof ClientboundCustomPayloadPacket custom && custom.payload().type().id().toString().equals(REGISTER)) return;
            settle(false);
        }
    }

    public static void onPayload(String channel, byte[] data) {
        if (channel == null) return;
        synchronized (CHANNELS) {
            switch (channel) {
                case REGISTER -> register(data);
                case UNREGISTER -> {
                    for (String c : names(data)) if (CHANNELS.remove(c.toLowerCase(Locale.ROOT)) != null) version++;
                }
                case BRAND -> settle(true);
                default -> {
                    settle(false);
                    if (channel.startsWith("minecraft:")) return;
                    boolean badlion = channel.toLowerCase(Locale.ROOT).startsWith(BADLION);
                    boolean proxy = phase == Phase.BEFORE_LOGIN_PACKET || badlion && !(phase == Phase.PLAY && joined);
                    mark(channel, proxy, badlion && !proxy, !badlion && (phase == Phase.CONFIGURATION || phase == Phase.LOGIN), true);
                }
            }
        }
    }

    private static void register(byte[] data) {
        List<String> names = names(data);
        if (names.isEmpty()) return;
        switch (phase) {
            case BEFORE_LOGIN_PACKET -> {
                for (String n : names) mark(n, true, false, false, false);
                ProxySigns.registeredEarly(names.size());
            }
            case PLAY -> {
                settle(false);
                boolean whole = data.length < CAPTURED && data[data.length - 1] != 0;
                if (afterLogin > 0 || !whole) {
                    for (String n : names) mark(n, false, true, false, false);
                } else if (names.contains("bungeecord:main")) {
                    pending = names;
                    settle(true);
                } else {
                    pending = names;
                }
            }
            default -> {
                for (String n : names) mark(n, false, false, true, false);
            }
        }
    }

    private static void settle(boolean brand) {
        List<String> names = pending;
        if (names == null) return;
        pending = null;
        for (String n : names) mark(n, brand, !brand, false, false);
        if (brand) ProxySigns.registeredLikeBungee(names.size());
    }

    private static void mark(String name, boolean proxy, boolean server, boolean config, boolean sent) {
        if (name.length() > MAX_NAME) return;
        String key = name.toLowerCase(Locale.ROOT);
        if (proxyOnly(key)) {
            proxy = true;
            server = false;
        } else if (ChannelPlugins.voice(key)) {
            proxy = false;
        }
        Channel old = CHANNELS.get(key);
        if (old == null && CHANNELS.size() >= MAX_CHANNELS) return;
        Channel next = old == null ? new Channel(name, proxy, server, config, sent, System.currentTimeMillis(), Session.hop())
                : new Channel(old.name(), old.proxy() || proxy, old.server() || server, old.config() || config, old.sent() || sent, old.at(), old.hop());
        if (next.equals(old)) return;
        CHANNELS.put(key, next);
        version++;
        ProxySigns.onChannel(key, next);
    }

    private static List<String> names(byte[] data) {
        if (data == null || data.length == 0) return List.of();
        List<String> out = new ArrayList<>();
        for (String c : new String(data, StandardCharsets.UTF_8).split("\0")) {
            if (c.isEmpty()) continue;
            if (out.size() >= MAX_CHANNELS) break;
            out.add(c);
        }
        return out;
    }

    public static boolean proxyOnly(String channel) {
        String c = channel.toLowerCase(Locale.ROOT);
        int colon = c.indexOf(':');
        return PROXY_ONLY.contains(c) || colon > 0 && PROXY_SPACES.contains(c.substring(0, colon));
    }

    public static Phase phase() {
        synchronized (CHANNELS) {
            return phase;
        }
    }

    public static List<Channel> list() {
        synchronized (CHANNELS) {
            return List.copyOf(CHANNELS.values());
        }
    }

    public static Channel of(String channel) {
        if (channel == null) return null;
        synchronized (CHANNELS) {
            return CHANNELS.get(channel.toLowerCase(Locale.ROOT));
        }
    }

    public static boolean sent(String channel) {
        Channel c = of(channel);
        return c != null && c.sent();
    }

    public static boolean fromProxy(String channel) {
        Channel c = of(channel);
        return c != null && c.proxy();
    }

    public static int version() {
        return version;
    }

    static void switched() {
        synchronized (CHANNELS) {
            pending = null;
            CHANNELS.replaceAll((k, c) -> new Channel(c.name(), c.proxy(), false, false, c.sent(), c.at(), c.hop()));
            CHANNELS.values().removeIf(c -> !c.proxy());
            version++;
        }
    }

    static void clear() {
        synchronized (CHANNELS) {
            CHANNELS.clear();
            phase = Phase.LOGIN;
            afterLogin = 0;
            joined = false;
            pending = null;
            version++;
        }
    }
}
