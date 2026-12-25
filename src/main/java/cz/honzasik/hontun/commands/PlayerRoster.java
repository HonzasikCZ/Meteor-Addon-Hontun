package cz.honzasik.hontun.commands;

import com.mojang.brigadier.suggestion.Suggestion;
import cz.honzasik.hontun.utils.HontunChat;
import cz.honzasik.hontun.utils.MCUtil;
import cz.honzasik.hontun.utils.Oversize;
import cz.honzasik.hontun.utils.ScanTarget;
import cz.honzasik.hontun.utils.ServerQuery;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;

import java.net.InetSocketAddress;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

public class PlayerRoster {
    public static final PlayerRoster INSTANCE = new PlayerRoster();

    public enum Source {
        SUGGESTION("suggestions"),
        QUERY("query"),
        VOICECHAT("voicechat"),
        TABLEAK("tab leak"),
        COMMAND("command");

        public final String label;

        Source(String label) {
            this.label = label;
        }
    }

    private static final String[] PROBES = {
        "/msg ", "/tell ", "/w ", "/whisper ", "/pm ", "/message ", "/dm ",
        "/tpa ", "/tpahere ", "/e ", "/reply "
    };

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private static final Set<String> NOT_A_PLAYER = Set.of(
        "accept", "deny", "cancel", "toggle", "list", "help", "on", "off", "all",
        "here", "reload", "confirm", "true", "false", "yes", "no", "me", "dump", "open");

    private static final int TIMEOUT_TICKS = 100;
    private static final int IDLE_TIMEOUT_TICKS = 30;
    private static final int MAX_ROSTER = 1000;
    public static final String OVERSIZE = "player roster, not listed";

    private static int nextId = 52000;

    private final Set<Integer> pending = ConcurrentHashMap.newKeySet();
    private volatile boolean queryPending = false;
    private volatile int fromQuery = -1;
    private final Deque<String> queue = new ArrayDeque<>();
    private final Set<String> roster = Collections.synchronizedSet(new TreeSet<>(String.CASE_INSENSITIVE_ORDER));
    private final Map<String, EnumSet<Source>> sources = new ConcurrentHashMap<>();

    private final Set<String> tabLower = ConcurrentHashMap.newKeySet();
    private final List<String> tabNames = Collections.synchronizedList(new ArrayList<>());
    private volatile String selfName = "";

    private volatile boolean active = false;
    private volatile ScanTarget target = ScanTarget.MAIN;
    private volatile long deadlineTick = 0;
    private volatile long lastActivityTick = 0;

    private volatile List<String> lastFound = List.of();
    private volatile List<String> lastHidden = List.of();
    private final AtomicInteger skipped = new AtomicInteger();
    private volatile boolean finished = false;

    private static final String[] LIST_COMMANDS = {"glist", "list", "who", "online", "players", "playerlist"};
    private static final Set<String> STOPWORDS = Set.of(
        "there", "are", "is", "of", "max", "players", "player", "online", "currently",
        "server", "servers", "lobby", "total", "out", "and", "the", "none", "count", "name");
    private static final long GHOST_WINDOW_NS = 2_500_000_000L;
    private static final int MAX_GHOSTS = 500;
    private static final int MAX_SEEN = 2000;

    private final Map<UUID, Long> seenAt = new ConcurrentHashMap<>();
    private final Map<UUID, String> seenName = new ConcurrentHashMap<>();
    private final Map<UUID, String> ghosts = new ConcurrentHashMap<>();

    private volatile String listCommand = null;
    private volatile boolean commandSent = false;
    private volatile boolean commandParsed = false;
    private volatile long commandDeadlineTick = 0;

    private PlayerRoster() {}

    public boolean running() { return active; }

    public boolean finished() { return finished; }

    public int skipped() { return skipped.get(); }

    public List<String> found() { return lastFound; }

    public List<String> hidden() { return lastHidden; }

    public void run() {
        run(ScanTarget.MAIN);
    }

    public ScanTarget target() { return target; }

    public boolean run(ScanTarget t) {
        if (t == null || !t.live()) { if (t == null || t.chat()) ChatUtils.error("Not connected to a server."); return false; }
        if (active) { if (t.chat()) ChatUtils.warning("A player scan is already running."); return false; }
        target = t;

        roster.clear();
        sources.clear();
        skipped.set(0);
        pending.clear();
        queue.clear();
        tabLower.clear();
        tabNames.clear();

        String self = t.selfName();
        selfName = self == null ? "" : self;

        for (String n : t.players(false)) {
            if (n != null && !n.isBlank()) {
                tabNames.add(n);
                tabLower.add(n.toLowerCase(Locale.ROOT));
            }
        }

        for (String probe : PROBES) queue.add(probe);

        queryPending = false;
        fromQuery = -1;
        InetSocketAddress at = ServerQuery.current(t);
        if (at != null) {
            queryPending = true;
            ServerQuery.fetch(at).whenComplete((r, err) -> MCUtil.MC.execute(() -> onQuery(r)));
        }

        listCommand = null;
        commandSent = false;
        commandParsed = false;
        commandDeadlineTick = 0;
        if (t == ScanTarget.MAIN) {
            for (String c : LIST_COMMANDS) {
                if (MCUtil.isCommandRegistered(c)) { listCommand = c; break; }
            }
        }

        active = true;
        long now = MCUtil.MC.clientTickCount;
        deadlineTick = now + TIMEOUT_TICKS;
        lastActivityTick = now;
        if (t.chat()) ChatUtils.info("Probing real player list via message-command suggestions ...");
        return true;
    }

    public void reset(ScanTarget t) {
        if (target != t) return;
        active = false;
        pending.clear();
        queue.clear();
        roster.clear();
        sources.clear();
        tabLower.clear();
        tabNames.clear();
        skipped.set(0);
        queryPending = false;
        fromQuery = -1;
        selfName = "";
        listCommand = null;
        commandSent = false;
        commandParsed = false;
        lastFound = List.of();
        lastHidden = List.of();
        finished = false;
        target = ScanTarget.MAIN;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!active) return;
        ScanTarget t = target;
        if (!t.live()) { active = false; return; }

        long now = MCUtil.MC.clientTickCount;

        if (!queue.isEmpty()) {
            deadlineTick = now + TIMEOUT_TICKS;
            if (!t.ready()) return;
            int id = nextId++;
            pending.add(id);
            t.send(new ServerboundCommandSuggestionPacket(id, queue.poll()));
            lastActivityTick = now;
            if (!queue.isEmpty()) return;
        }

        if (listCommand != null && !commandSent) {
            commandSent = true;
            commandDeadlineTick = now + 30;
            lastActivityTick = now;
            MCUtil.sendCommand(listCommand);
        }

        boolean cmdPending = listCommand != null && (!commandSent || now < commandDeadlineTick);
        boolean idle = now - lastActivityTick > IDLE_TIMEOUT_TICKS && !queryPending && !cmdPending;

        if ((pending.isEmpty() && !queryPending && !cmdPending) || now >= deadlineTick || idle) {
            active = false;
            print();
        }
    }

    private void onQuery(ServerQuery.Result r) {
        if (active && r != null && r.open()) {
            int added = 0;
            for (String n : r.names()) {
                if (!NAME.matcher(n).matches() || NOT_A_PLAYER.contains(n.toLowerCase(Locale.ROOT))) continue;
                boolean present = roster.contains(n);
                addName(n, Source.QUERY);
                if (!present && roster.contains(n)) added++;
            }
            fromQuery = added;
        }
        queryPending = false;
        lastActivityTick = MCUtil.MC.clientTickCount;
    }

    public int fromQuery() { return fromQuery; }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundPlayerInfoUpdatePacket upd) { onInfoUpdate(upd); return; }
        if (event.packet instanceof ClientboundPlayerInfoRemovePacket rem) { onInfoRemove(rem); return; }
        if (event.packet instanceof ClientboundSystemChatPacket chat) { onChat(chat); return; }
        if (event.packet instanceof ClientboundCommandSuggestionsPacket packet) suggestions(ScanTarget.MAIN, packet);
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        ghosts.clear();
        seenAt.clear();
        seenName.clear();
    }

    private void onInfoUpdate(ClientboundPlayerInfoUpdatePacket upd) {
        if (!upd.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) return;
        long now = System.nanoTime();
        for (ClientboundPlayerInfoUpdatePacket.Entry e : upd.newEntries()) {
            UUID id = e.profileId();
            if (id == null) continue;
            String name = e.profile() == null ? null : e.profile().name();
            if (name == null || name.isBlank()) continue;
            ghosts.remove(id);
            if (seenName.size() < MAX_SEEN || seenName.containsKey(id)) {
                seenAt.put(id, now);
                seenName.put(id, name);
            }
        }
    }

    private void onInfoRemove(ClientboundPlayerInfoRemovePacket rem) {
        long now = System.nanoTime();
        for (UUID id : rem.profileIds()) {
            Long at = seenAt.remove(id);
            String name = seenName.remove(id);
            if (at == null || name == null) continue;
            if (now - at > GHOST_WINDOW_NS) continue;
            if (!NAME.matcher(name).matches() || NOT_A_PLAYER.contains(name.toLowerCase(Locale.ROOT))) continue;
            if (ghosts.size() < MAX_GHOSTS) ghosts.put(id, name);
        }
    }

    private void onChat(ClientboundSystemChatPacket chat) {
        if (!active || !commandSent || commandParsed || target != ScanTarget.MAIN) return;
        if (chat.overlay()) return;
        if (MCUtil.MC.clientTickCount > commandDeadlineTick) return;
        String text = chat.content() == null ? "" : chat.content().getString();
        if (text.indexOf(':') < 0 && text.indexOf(',') < 0) return;
        commandParsed = true;
        int colon = text.lastIndexOf(':');
        String body = colon >= 0 && colon < text.length() - 1 ? text.substring(colon + 1) : text;
        for (String tok : body.split("[^A-Za-z0-9_]+")) {
            if (tok.isEmpty() || !NAME.matcher(tok).matches()) continue;
            String low = tok.toLowerCase(Locale.ROOT);
            if (NOT_A_PLAYER.contains(low) || STOPWORDS.contains(low)) continue;
            addName(tok, Source.COMMAND);
        }
        lastActivityTick = MCUtil.MC.clientTickCount;
    }

    public void suggestions(ScanTarget from, ClientboundCommandSuggestionsPacket packet) {
        if (from != target) return;
        if (!pending.remove(packet.id())) return;

        for (Suggestion s : packet.toSuggestions().getList()) {
            String t = s.getText();
            if (t == null) continue;
            if (t.startsWith("/")) t = t.substring(1);
            t = t.trim();
            if (!NAME.matcher(t).matches()) continue;
            if (NOT_A_PLAYER.contains(t.toLowerCase(Locale.ROOT))) continue;
            addName(t, Source.SUGGESTION);
        }
        lastActivityTick = MCUtil.MC.clientTickCount;
    }

    private void addName(String name, Source src) {
        String low = name.toLowerCase(Locale.ROOT);
        if (!roster.contains(name) && roster.size() >= MAX_ROSTER) {
            skipped.incrementAndGet();
            Oversize.item(OVERSIZE, name);
            return;
        }
        roster.add(name);
        sources.compute(low, (k, set) -> {
            EnumSet<Source> s = set == null ? EnumSet.noneOf(Source.class) : set;
            s.add(src);
            return s;
        });
    }

    public String sourceLabel(String name) {
        if (name == null) return "";
        EnumSet<Source> set = sources.get(name.toLowerCase(Locale.ROOT));
        if (set == null || set.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (Source s : set) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(s.label);
        }
        return sb.toString();
    }

    private void print() {
        for (String n : cz.honzasik.hontun.utils.VoiceRoster.names()) {
            if (n == null || !NAME.matcher(n).matches() || NOT_A_PLAYER.contains(n.toLowerCase(Locale.ROOT))) continue;
            addName(n, Source.VOICECHAT);
        }
        for (String n : ghosts.values()) {
            if (n == null || !NAME.matcher(n).matches() || NOT_A_PLAYER.contains(n.toLowerCase(Locale.ROOT))) continue;
            addName(n, Source.TABLEAK);
        }
        List<String> found = new ArrayList<>(roster);
        found.sort(String.CASE_INSENSITIVE_ORDER);

        Set<String> foundLower = new LinkedHashSet<>();
        for (String n : found) foundLower.add(n.toLowerCase(Locale.ROOT));

        List<String> hidden = new ArrayList<>();
        for (String n : found) {
            String low = n.toLowerCase(Locale.ROOT);
            if (tabLower.contains(low)) continue;
            if (!selfName.isEmpty() && low.equals(selfName.toLowerCase(Locale.ROOT))) continue;
            hidden.add(n);
        }

        List<String> tab = new ArrayList<>(tabNames);
        tab.sort(String.CASE_INSENSITIVE_ORDER);
        lastFound = List.copyOf(found);
        lastHidden = List.copyOf(hidden);
        finished = true;
        if (!target.chat()) return;

        int cut = skipped.get();
        String where = Oversize.where(OVERSIZE);
        MCUtil.forceMainThread(() -> {
            ChatUtils.sendMsg(HontunChat.light("Tab list ")
                .append(HontunChat.punct("(")).append(HontunChat.value(String.valueOf(tab.size()))).append(HontunChat.punct("), "))
                .append(HontunChat.light("suggestion roster "))
                .append(HontunChat.punct("(")).append(HontunChat.value(String.valueOf(found.size()))).append(HontunChat.punct(")")));

            if (cut > 0) ChatUtils.sendMsg(HontunChat.light(cut + " more suggested names were not checked (over " + MAX_ROSTER + "), see " + where));

            if (found.isEmpty()) {
                ChatUtils.warning("Server exposed no player-name suggestions (message commands may be disabled).");
                return;
            }

            if (hidden.isEmpty()) {
                ChatUtils.info("No hidden players: every suggested name is already in the tab list.");
            } else {
                MutableComponent msg = HontunChat.light("Hidden players ")
                    .append(HontunChat.punct("(")).append(HontunChat.value(String.valueOf(hidden.size())))
                    .append(HontunChat.punct("), not in tab list: "));
                boolean first = true;
                for (String n : hidden) {
                    if (!first) msg.append(HontunChat.punct(", "));
                    first = false;
                    msg.append(HontunChat.value(n));
                }
                ChatUtils.sendMsg(msg);
            }
        });
    }
}
