package cz.honzasik.hontun.commands;

import com.mojang.brigadier.suggestion.Suggestion;
import cz.honzasik.hontun.utils.HontunChat;
import cz.honzasik.hontun.utils.MCUtil;
import cz.honzasik.hontun.utils.Oversize;
import cz.honzasik.hontun.utils.ScanTarget;
import cz.honzasik.hontun.utils.ServerQuery;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;

import java.net.InetSocketAddress;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.regex.Pattern;

public class PlayerRoster {
    public static final PlayerRoster INSTANCE = new PlayerRoster();

    private static final String[] PROBES = {
        "/msg ", "/tell ", "/w ", "/whisper ", "/pm ", "/message ", "/dm ",
        "/tpa ", "/tpahere ", "/e ", "/reply "
    };

    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_]{1,16}");

    private static final Set<String> NOT_A_PLAYER = Set.of(
        "accept", "deny", "cancel", "toggle", "list", "help", "on", "off", "all",
        "here", "reload", "confirm", "true", "false", "yes", "no", "me");

    private static final int SENDS_PER_TICK = 3;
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
        tabLower.clear();
        tabNames.clear();
        skipped.set(0);
        queryPending = false;
        fromQuery = -1;
        selfName = "";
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

        int sent = 0;
        while (!queue.isEmpty() && sent < SENDS_PER_TICK) {
            String buf = queue.poll();
            int id = nextId++;
            pending.add(id);
            t.send(new ServerboundCommandSuggestionPacket(id, buf));
            sent++;
            lastActivityTick = now;
        }

        boolean drained = queue.isEmpty();
        boolean idle = now - lastActivityTick > IDLE_TIMEOUT_TICKS && !queryPending;

        if ((drained && pending.isEmpty() && !queryPending) || now >= deadlineTick || (drained && idle)) {
            active = false;
            print();
        }
    }

    private void onQuery(ServerQuery.Result r) {
        if (active && r != null && r.open()) {
            int added = 0;
            for (String n : r.names()) {
                if (!NAME.matcher(n).matches() || NOT_A_PLAYER.contains(n.toLowerCase(Locale.ROOT))) continue;
                if (roster.contains(n)) continue;
                if (roster.size() < MAX_ROSTER) {
                    roster.add(n);
                    added++;
                } else {
                    skipped.incrementAndGet();
                    Oversize.item(OVERSIZE, n);
                }
            }
            fromQuery = added;
        }
        queryPending = false;
        lastActivityTick = MCUtil.MC.clientTickCount;
    }

    public int fromQuery() { return fromQuery; }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundCommandSuggestionsPacket packet)) return;
        suggestions(ScanTarget.MAIN, packet);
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
            if (roster.size() < MAX_ROSTER || roster.contains(t)) {
                roster.add(t);
            } else {
                skipped.incrementAndGet();
                Oversize.item(OVERSIZE, t);
            }
        }
        lastActivityTick = MCUtil.MC.clientTickCount;
    }

    private void print() {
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
