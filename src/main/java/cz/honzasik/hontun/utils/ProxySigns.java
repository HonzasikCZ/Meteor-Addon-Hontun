package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.serverlog.Changes;
import cz.honzasik.hontun.serverlog.LogModel;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.login.ClientboundHelloPacket;
import net.minecraft.network.protocol.login.ClientboundLoginFinishedPacket;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class ProxySigns {
    public static final String PROBABLY = "probably ";

    private static final String HERE = "{here}";
    private static final int MAX_SIGNS = 24;
    private static final int MAX_TAG = 64;

    public record Sign(String text, String tag, String signal, String name, boolean strong, int hop) {
        public String shown() {
            return text.replace(HERE, hop == Session.hop() ? "this server" : place(hop));
        }

        public boolean fromPlugin() {
            return signal.equals("commands") || tag.indexOf(':') > 0;
        }
    }

    public record Info(String proxy, boolean sure, List<Sign> signs, int since, int now) {
        public String label() {
            return proxy == null ? "" : sure ? proxy : PROBABLY + proxy;
        }

        public boolean kept() {
            return since >= 0 && since != now && !place(since).equals(place(now));
        }

        public String sinceLabel() {
            return place(since);
        }

        public String nowLabel() {
            return place(now);
        }
    }

    private static final Map<String, Sign> SIGNS = new LinkedHashMap<>();
    private static final Map<Integer, String> PLACES = new HashMap<>();
    private static boolean asked;
    private static boolean verified;
    private static boolean playing;
    private static int offlineHop = -1;
    private static int since = -1;

    private ProxySigns() {}

    public static void observe(Packet<?> packet) {
        synchronized (SIGNS) {
            if (packet instanceof ClientboundHelloPacket hello) {
                asked = hello.shouldAuthenticate();
            } else if (packet instanceof ClientboundLoginFinishedPacket) {
                verified = asked;
            } else if (packet instanceof ClientboundLoginPacket login) {
                playing = true;
                offlineHop = login.onlineMode() ? -1 : Session.hop();
            } else if (packet instanceof ClientboundStartConfigurationPacket) {
                if (playing) add("switch", "The server sent you back to the loading phase without a disconnect, as a proxy does", "switch", "join", null, false);
                playing = false;
            }
        }
    }

    static void registeredEarly(int count) {
        add("early", "Plugin channels came before the login packet, only a proxy can do that", count + (count == 1 ? " channel" : " channels"), "channels", null, true);
    }

    static void registeredLikeBungee(int count) {
        add("bungee", "Plugin channels came right after the login packet, the way BungeeCord sends them", count + (count == 1 ? " channel" : " channels"), "channels", "BungeeCord", true);
    }

    static void onChannel(String channel, ChannelOrigin.Channel from) {
        int colon = channel.indexOf(':');
        if (colon <= 0) return;
        switch (channel.substring(0, colon)) {
            case "vc" -> add("vc", "Simple Voice Chat runs on the proxy", channel, "channels", null, true);
            case "velocitab" -> add("velocitab", "Velocitab runs on Velocity", channel, "channels", "Velocity", true);
            case "legacy" -> add("legacy", "A proxy plugin uses an old channel name", channel, "channels", null, false);
            case "papiproxybridge" -> add("papiproxybridge", "PAPIProxyBridge links " + HERE + " to a proxy", channel, "channels", null, false);
            default -> {
                switch (channel) {
                    case "fastlogin:succ" -> add("fastlogin", "FastLogin runs on the proxy", channel, "channels", null, true);
                    case "fastlogin:force" -> add("fastlogin-force", "FastLogin on " + HERE + " turned on its proxy mode", channel, "channels", null, false);
                    case "ajqueue:toproxy" -> add("ajqueue", "ajQueue runs on the proxy", channel, "channels", null, true);
                    case "limboauth:backend_api" -> add("limboauth", "LimboAuth runs on Velocity", channel, "channels", "Velocity", true);
                    case "signedvelocity:main" -> {
                        if (from.proxy()) add("signedvelocity", "SignedVelocity runs on Velocity", channel, "channels", "Velocity", true);
                        else add("signedvelocity", "SignedVelocity is installed on " + HERE, channel, "channels", "Velocity", false);
                    }
                    case "authmevelocity:main" -> add("authmevelocity", "AuthMeVelocity is installed on " + HERE, channel, "channels", "Velocity", false);
                    case "btlp:bridge" -> add("btlp", "BungeeTabListPlus links " + HERE + " to a proxy", channel, "channels", null, false);
                    case "sr:messagechannel" -> add("skinsrestorer", "SkinsRestorer links " + HERE + " to a proxy", channel, "channels", null, false);
                    default -> {
                        if (channel.startsWith("tab:bridge-")) add("tab", "TAB links " + HERE + " to a proxy", channel, "channels", null, false);
                    }
                }
            }
        }
    }

    static void onCommands(Set<String> roots) {
        if (roots.contains("lpv")) add("lpv", "LuckPerms runs on Velocity", "/lpv", "commands", "Velocity", false);
        if (roots.contains("lpb")) add("lpb", "LuckPerms runs on BungeeCord", "/lpb", "commands", "BungeeCord", false);
        if (roots.contains("btab")) add("btab", "TAB runs on the proxy", "/btab", "commands", null, false);
    }

    static void loginCookie(String key) {
        add("cookie", "A cookie was asked for before you were logged in", key, "login", null, false);
    }

    private static void add(String id, String text, String tag, String signal, String name, boolean strong) {
        String t = tag.length() > MAX_TAG ? tag.substring(0, MAX_TAG - 1) + "…" : tag;
        synchronized (SIGNS) {
            Sign old = SIGNS.get(id);
            if (old != null && (old.strong() || !strong)) return;
            if (old == null && SIGNS.size() >= MAX_SIGNS) return;
            SIGNS.put(id, new Sign(text, t, signal, name, strong, old == null ? Session.hop() : old.hop()));
        }
    }

    public static String channelsWhy() {
        synchronized (SIGNS) {
            if (SIGNS.containsKey("early")) return "sent before the login packet, so the backend could not send them";
            if (SIGNS.containsKey("bungee")) return "sent right after the login packet, the way BungeeCord sends them";
            return "only the proxy part of these plugins uses them";
        }
    }

    public static Info judge(String found, boolean translated) {
        List<Sign> signs;
        synchronized (SIGNS) {
            if (verified && offlineHop >= 0 && !translated) {
                offlineHop = -1;
                add("login", "Mojang verified you, but " + HERE + " says online mode is off", "login", "login", null, false);
            }
            signs = new ArrayList<>(SIGNS.values());
            signs.sort((a, b) -> Boolean.compare(b.strong(), a.strong()));
        }
        String proxy = found == null || found.isBlank() ? null : found;
        boolean sure = proxy != null, vague = proxy == null || proxy.equals("a proxy");
        String named = null;
        boolean namedSure = false, clash = false;
        int weak = 0;
        for (Sign s : signs) {
            if (s.strong()) sure = true;
            else weak++;
            if (s.name() == null) continue;
            if (named != null && !named.equals(s.name())) clash = true;
            named = s.name();
            namedSure |= s.strong();
        }
        if (clash) named = null;
        if (vague && (sure || weak >= 2)) {
            proxy = named != null ? named : "a proxy";
            if (named != null) sure &= namedSure;
        }
        int now = Session.hop();
        synchronized (SIGNS) {
            if (proxy != null && since < 0) {
                since = now;
                int first = -1;
                for (Sign s : signs) {
                    if (s.strong()) since = Math.min(since, s.hop());
                    else if (first >= 0) since = Math.min(since, Math.max(first, s.hop()));
                    else first = s.hop();
                }
            }
            return new Info(proxy, proxy != null && sure, List.copyOf(signs), proxy == null ? -1 : since, now);
        }
    }

    public static void tick() {
        LogModel.ServerEntry e = Changes.entry();
        if (e == null || e.index <= 0) return;
        synchronized (PLACES) {
            if (PLACES.size() < 4096) PLACES.put(Session.hop(), "Server " + e.index);
        }
    }

    private static String place(int hop) {
        synchronized (PLACES) {
            String p = PLACES.get(hop);
            if (p != null) return p;
        }
        return hop == Session.hop() ? "this server" : "an earlier server";
    }

    static void clear() {
        synchronized (SIGNS) {
            SIGNS.clear();
            asked = false;
            verified = false;
            playing = false;
            offlineHop = -1;
            since = -1;
        }
        synchronized (PLACES) {
            PLACES.clear();
        }
    }
}
