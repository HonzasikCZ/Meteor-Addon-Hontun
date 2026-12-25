package cz.honzasik.hontun.bot;

import cz.honzasik.hontun.gui.disconnect.DisconnectReason;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.status.ServerStatus;

import java.util.Set;
import java.util.regex.Pattern;

public record ScoutReason(Kind kind, String text) {
    public enum Kind { NONE, WHITELIST, FULL, BANNED, ONLINE, VERSION, MAINTENANCE, VPN }

    private static final ScoutReason NONE = new ScoutReason(Kind.NONE, "");

    private static final Set<String> BANNED = Set.of("multiplayer.disconnect.banned", "multiplayer.disconnect.banned.reason",
            "multiplayer.disconnect.banned_ip.reason", "multiplayer.disconnect.ip_banned");
    private static final Set<String> ONLINE = Set.of("multiplayer.disconnect.unverified_username", "velocity.error.online-mode-only");

    private static final Pattern PASSED = Pattern.compile("(?i)verif|passed|success|anti-?bot|re-?connect|re-?join|join again");
    private static final Pattern WHITELIST = Pattern.compile("(?i)white-?list|allow-?list");
    private static final Pattern FULL = Pattern.compile("(?i)\\b(?:server|network|proxy|lobby|lobbies) (?:is |are )?(?:currently |already )?full\\b|\\bis full\\b");
    private static final Pattern MAINTENANCE = Pattern.compile("(?i)\\bmaintenance\\b");
    private static final Pattern VPN = Pattern.compile("(?i)\\bVPNs?\\b");

    static ScoutReason of(BotDisconnect d, ServerData data) {
        if (d.kind() == BotDisconnect.Kind.ONLINE_MODE) return online();
        if (d.kind() != BotDisconnect.Kind.KICKED) return NONE;
        Component reason = d.reason();
        Set<String> keys = DisconnectReason.keys(reason);
        if (keys.contains("multiplayer.disconnect.not_whitelisted")) return new ScoutReason(Kind.WHITELIST, "Whitelist is on");
        if (keys.contains("multiplayer.disconnect.server_full")) return full(data);
        for (String k : keys) {
            if (BANNED.contains(k)) return new ScoutReason(Kind.BANNED, "The bot is banned");
            if (ONLINE.contains(k)) return online();
        }
        DisconnectReason.Info info = DisconnectReason.of(reason);
        if (info.kind() == DisconnectReason.Kind.VERSION) {
            return new ScoutReason(Kind.VERSION, info.version().isEmpty() ? "The server does not take this version" : "The server wants Minecraft " + info.version());
        }
        String text = d.text() == null ? "" : d.text();
        if (FULL.matcher(text).find()) return full(data);
        if (PASSED.matcher(text).find()) return NONE;
        if (WHITELIST.matcher(text).find()) return new ScoutReason(Kind.WHITELIST, "Whitelist is on");
        if (MAINTENANCE.matcher(text).find()) return new ScoutReason(Kind.MAINTENANCE, "The server is in maintenance");
        if (VPN.matcher(text).find()) return new ScoutReason(Kind.VPN, "The server does not let VPNs or proxies in");
        return NONE;
    }

    private static ScoutReason online() {
        return new ScoutReason(Kind.ONLINE, "Online mode, only real accounts can join");
    }

    private static ScoutReason full(ServerData data) {
        ServerStatus.Players p = data == null ? null : data.players;
        return new ScoutReason(Kind.FULL, p == null || p.max() <= 0 ? "Server full" : "Server full, " + p.online() + " of " + p.max());
    }

    public boolean clear() {
        return kind != Kind.NONE;
    }
}
