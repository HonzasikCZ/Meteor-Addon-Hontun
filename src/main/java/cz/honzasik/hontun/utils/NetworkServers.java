package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.commands.PlayerRoster;
import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.serverlog.HopTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class NetworkServers {
    private static final String COMMAND = "server";
    private static final int MAX_SERVERS = 200;
    private static final int MAX_NAME = 64;
    private static final Pattern HERE = Pattern.compile("^You are currently connected to (\\S{1,65}?)\\.?$");

    private static final Map<Integer, String> NAMES = new HashMap<>();
    private static List<String> servers = List.of();
    private static int more;
    private static String said;
    private static volatile boolean wanted;
    private static boolean asked;
    private static int pending = -1;
    private static int nextId = 63000;

    private NetworkServers() {}

    public static void want() {
        wanted = true;
    }

    static void observe(Packet<?> packet) {
        if (packet instanceof ClientboundCommandSuggestionsPacket suggestions) suggestions(suggestions);
        else if (packet instanceof ClientboundSystemChatPacket chat && !chat.overlay()) said(chat.content().getString(160));
    }

    private static void suggestions(ClientboundCommandSuggestionsPacket packet) {
        synchronized (NAMES) {
            if (pending < 0 || packet.id() != pending) return;
            pending = -1;
            Set<String> out = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
            int cut = 0;
            for (ClientboundCommandSuggestionsPacket.Entry e : packet.suggestions()) {
                String name = e.text() == null ? "" : e.text().strip();
                if (name.isEmpty() || name.length() > MAX_NAME || name.startsWith("/") || name.chars().anyMatch(c -> Character.isWhitespace(c) || Character.isISOControl(c) || c == '§')) continue;
                if (out.size() < MAX_SERVERS) out.add(name);
                else if (!out.contains(name)) cut++;
            }
            servers = List.copyOf(out);
            more = cut;
        }
    }

    private static void said(String text) {
        Matcher m = HERE.matcher(text.replaceAll("§.", "").strip());
        if (!m.matches() || m.group(1).length() > MAX_NAME) return;
        synchronized (NAMES) {
            String name = m.group(1);
            if (!servers.isEmpty()) {
                name = null;
                for (String s : servers) if (s.equalsIgnoreCase(m.group(1))) name = s;
            }
            if (name != null) said = name;
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener net = mc.getConnection();
        if (net == null || mc.level == null || mc.isLocalServer()) return;
        HopTracker.Hop hop = HopTracker.current();
        String name = null;
        synchronized (NAMES) {
            if (said != null && hop != null) {
                name = said;
                said = null;
                if (NAMES.size() < 512) NAMES.put(hop.number(), name);
            }
        }
        if (name != null) HopTracker.named(hop.number(), name);
        if (!wanted) return;
        synchronized (NAMES) {
            if (asked) return;
        }
        if (PlayerRoster.INSTANCE.running() || PluginScanner.INSTANCE.running() || !MCUtil.isCommandRegistered(COMMAND) || !ScanTarget.MAIN.ready()) return;
        int id;
        synchronized (NAMES) {
            asked = true;
            id = nextId++;
            if (ClueCollector.clientCommands().contains(COMMAND)) return;
            pending = id;
        }
        net.send(new ServerboundCommandSuggestionPacket(id, "/" + COMMAND + " "));
    }

    public static List<String> servers() {
        synchronized (NAMES) {
            return servers;
        }
    }

    public static int more() {
        synchronized (NAMES) {
            return more;
        }
    }

    public static String name(int hop) {
        synchronized (NAMES) {
            return NAMES.get(hop);
        }
    }

    static void switched() {
        synchronized (NAMES) {
            said = null;
        }
    }

    static void clear() {
        synchronized (NAMES) {
            NAMES.clear();
            servers = List.of();
            more = 0;
            said = null;
            asked = false;
            pending = -1;
        }
        wanted = false;
    }
}
