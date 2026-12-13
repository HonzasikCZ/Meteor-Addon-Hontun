package cz.honzasik.hontun.commands;

import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.tree.CommandNode;
import cz.honzasik.hontun.utils.HontunChat;
import cz.honzasik.hontun.utils.MCUtil;
import cz.honzasik.hontun.utils.Oversize;
import cz.honzasik.hontun.utils.ScanTarget;
import cz.honzasik.hontun.utils.ServerQuery;
import net.fabricmc.loader.api.FabricLoader;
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
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public class PluginScanner {
    public static final PluginScanner INSTANCE = new PluginScanner();

    public static final Set<String> EXCLUDE_NS = Set.of(
        "minecraft", "bukkit", "spigot", "paper", "velocity", "bungeecord", "waterfall",
        "fabric", "forge", "neoforge", "mojang", "brigadier");

    private static final String[] VERSION_PROBES = {
        "/version ", "/ver ", "/about ", "/icanhasbukkit ",
        "/bukkit:version ", "/bukkit:ver ", "/bukkit:about ", "/paper:version ",
        "/plugins ", "/pl ", "/bukkit:plugins ", "/bukkit:pl "
    };

    private static final Set<String> ANTICHEAT = Set.of(
        "nocheatplus", "negativity", "warden", "horizon", "illegalstack", "coreprotect", "exploitsx",
        "vulcan", "abc", "spartan", "kauri", "anticheatreloaded", "witherac", "godseye", "matrix", "wraith",
        "antixrayheuristics", "grimac", "grim", "themis", "foxaddition", "guardianac", "ggintegrity",
        "lightanticheat", "anarchyexploitfixes", "polar", "intave",

        "antispoof", "lpx", "exploitfixer", "coffeeprotect", "pl-hide-pro", "plhidepro", "commandwhitelist",
        "antihealthindicator", "sonar", "foxgate", "foxgateplus",
        "polarloader", "fairplay", "cultac", "angleguard", "totemguard", "realac",
        "karhu", "karhuac", "verus", "grizzly", "kratos", "kratosbedrockcontrol", "baritoneremover",
        "pl-hide", "proantitab", "commandblocker", "noplugins", "advancedplhide", "easycommandblocker", "hideplugins",
        "tabcompletefilter", "commandhider", "commanddefender", "commandblockerpro", "sunshinecommandguard",
        "antipluginlookup",
        "orebfuscator", "raytraced-entity-culling", "raytraced-antixray", "raytraced-tile-culling", "nemesis",
        "nemesishideentity", "nemesishidestructures", "nemesisantifreecam");

    private static final int SENDS_PER_TICK = 3;
    private static final int TIMEOUT_TICKS = 120;
    private static final int IDLE_TIMEOUT_TICKS = 40;
    private static final int MAX_FOUND = 512;
    private static final int MAX_NAME = 64;
    public static final String OVERSIZE = "plugin scan, not listed";

    private static int nextId = 41000;

    private final Set<String> found = Collections.synchronizedSet(new TreeSet<>(String.CASE_INSENSITIVE_ORDER));
    private final AtomicInteger skipped = new AtomicInteger();
    private final Set<Integer> versionPending = ConcurrentHashMap.newKeySet();
    private final Set<Integer> enumPending = ConcurrentHashMap.newKeySet();
    private final Deque<String> enumQueue = new ArrayDeque<>();

    private final Set<String> onlinePlayers = ConcurrentHashMap.newKeySet();
    private final Map<String, String> versions = new ConcurrentHashMap<>();
    private final Set<String> sources = ConcurrentHashMap.newKeySet();
    private volatile boolean queryPending = false;
    private volatile ServerQuery.Result lastQuery;

    private final List<Consumer<List<String>>> finishListeners = new CopyOnWriteArrayList<>();

    private volatile boolean active = false;
    private volatile ScanTarget target = ScanTarget.MAIN;
    private volatile boolean fallbackBypass = false;
    private volatile long deadlineTick = 0;
    private volatile long lastActivityTick = 0;

    private volatile boolean scanned = false;

    private PluginScanner() {}

    public boolean running() { return active; }

    public boolean scanned() { return scanned; }

    public String version(String name) {
        return name == null ? null : versions.get(name.toLowerCase(Locale.ROOT));
    }

    public ServerQuery.Result query() { return lastQuery; }

    public Set<String> sources() { return Set.copyOf(sources); }

    public List<String> results() {
        List<String> list = new ArrayList<>(found);
        list.sort(String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    public static boolean flagged(String name) {
        String low = name.toLowerCase();
        return ANTICHEAT.contains(low) || low.contains("anticheat") || low.contains("exploit");
    }

    public void onFinish(Consumer<List<String>> listener) {
        finishListeners.add(listener);
    }

    public List<String> anticheats() {
        List<String> out = new ArrayList<>();
        synchronized (found) {
            for (String p : found) {
                if (ANTICHEAT.contains(p.toLowerCase(Locale.ROOT))) out.add(p);
            }
        }
        return out;
    }

    private void complete() {
        active = false;
        print();
        List<String> anticheats = anticheats();
        for (Consumer<List<String>> listener : finishListeners) listener.accept(anticheats);
    }

    public void run(boolean namespace, boolean version, boolean bypass, boolean fallbackBypass) {
        run(namespace, version, bypass, fallbackBypass, namespace && version);
    }

    public void run(boolean namespace, boolean version, boolean bypass, boolean fallbackBypass, boolean query) {
        run(ScanTarget.MAIN, namespace, version, bypass, fallbackBypass, query);
    }

    public ScanTarget target() { return target; }

    public boolean run(ScanTarget t, boolean namespace, boolean version, boolean bypass, boolean fallbackBypass, boolean query) {
        if (t == null || !t.live()) { if (t == null || t.chat()) ChatUtils.error("Not connected to a server."); return false; }
        if (active) { if (t.chat()) ChatUtils.warning("A plugin scan is already running."); return false; }
        target = t;

        found.clear();
        skipped.set(0);
        versionPending.clear();
        enumPending.clear();
        enumQueue.clear();
        versions.clear();
        sources.clear();
        lastQuery = null;
        queryPending = false;
        this.fallbackBypass = fallbackBypass;

        onlinePlayers.clear();
        for (String n : t.players(false)) {
            if (n != null && !n.isBlank()) onlinePlayers.add(n.toLowerCase());
        }

        if (namespace) {
            com.mojang.brigadier.CommandDispatcher<?> tree = t.commands();
            if (tree != null) for (CommandNode<?> node : tree.getRoot().getChildren()) addNamespace(node.getName());
            if (!found.isEmpty()) sources.add("tree");
        }
        if (version) {
            for (String probe : VERSION_PROBES) {
                int id = nextId++;
                versionPending.add(id);
                t.send(new ServerboundCommandSuggestionPacket(id, probe));
            }
        }
        if (bypass) queueBypassProbes();
        if (query) {
            InetSocketAddress at = ServerQuery.current(t);
            if (at != null) {
                queryPending = true;
                ServerQuery.fetch(at).whenComplete((r, err) -> MCUtil.MC.execute(() -> onQuery(r)));
            }
        }

        boolean async = version || bypass || queryPending;
        if (!async) {
            finishOrFallback();
            return true;
        }

        active = true;
        long now = MCUtil.MC.clientTickCount;
        deadlineTick = now + TIMEOUT_TICKS;
        lastActivityTick = now;
        if (t.chat()) ChatUtils.info("Scanning plugins%s%s%s%s ...",
            namespace ? " [tree]" : "", version ? " [version]" : "", bypass ? " [bypass]" : "", queryPending ? " [query]" : "");
        return true;
    }

    public void reset(ScanTarget t) {
        if (target != t) return;
        active = false;
        found.clear();
        skipped.set(0);
        versionPending.clear();
        enumPending.clear();
        enumQueue.clear();
        versions.clear();
        sources.clear();
        onlinePlayers.clear();
        lastQuery = null;
        queryPending = false;
        fallbackBypass = false;
        scanned = false;
        target = ScanTarget.MAIN;
    }

    private void onQuery(ServerQuery.Result r) {
        lastQuery = r;
        if (active && r != null && r.open()) {
            for (ServerQuery.Plugin p : r.plugins()) {
                if (found.contains(p.name())) found.remove(p.name());
                if (keep(p.name()) && !p.version().isEmpty()) versions.put(p.name().toLowerCase(Locale.ROOT), p.version());
            }
            if (!r.plugins().isEmpty()) sources.add("query");
        }
        queryPending = false;
        lastActivityTick = MCUtil.MC.clientTickCount;
    }

    private void queueBypassProbes() {
        enumQueue.add("/help ");
        for (char c = 'a'; c <= 'z'; c++) enumQueue.add("/help " + c);
        for (char c = '0'; c <= '9'; c++) enumQueue.add("/help " + c);
        enumQueue.add("/help _");
        enumQueue.add("/execute run ");
        enumQueue.add("/execute run bukkit:");
        for (char c = 'a'; c <= 'z'; c++) enumQueue.add("/execute run " + c);
        enumQueue.add("/execute as @s run ");
    }

    private static boolean excludedNs(String ns) {
        if (EXCLUDE_NS.contains(ns)) return true;
        try {
            return FabricLoader.getInstance().isModLoaded(ns);
        } catch (Throwable t) {
            return false;
        }
    }

    private void addNamespace(String name) {
        int i = name.indexOf(':');
        if (i > 0) {
            String ns = name.substring(0, i).toLowerCase();
            if (!excludedNs(ns)) keep(ns);
        }
    }

    private boolean keep(String name) {
        if (name.length() <= MAX_NAME && (found.size() < MAX_FOUND || found.contains(name))) {
            found.add(name);
            return true;
        }
        skipped.incrementAndGet();
        Oversize.item(OVERSIZE, name);
        return false;
    }

    public int skipped() { return skipped.get(); }

    private void addPluginCandidate(String t) {
        if (t == null) return;
        if (t.startsWith("/")) t = t.substring(1);
        t = t.trim();
        if (t.isEmpty()) return;
        if (onlinePlayers.contains(t.toLowerCase())) return;
        int c = t.indexOf(':');
        if (c > 0) {
            String ns = t.substring(0, c).toLowerCase();
            if (!excludedNs(ns)) keep(ns);
            return;
        }
        if (!t.contains(" ") && Character.isLetter(t.charAt(0)) && Character.isUpperCase(t.charAt(0))
            && !excludedNs(t.toLowerCase())) {
            keep(t);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!active) return;
        ScanTarget t = target;
        if (!t.live()) { active = false; return; }

        long now = MCUtil.MC.clientTickCount;

        int sent = 0;
        while (!enumQueue.isEmpty() && sent < SENDS_PER_TICK) {
            String buf = enumQueue.poll();
            int id = nextId++;
            enumPending.add(id);
            t.send(new ServerboundCommandSuggestionPacket(id, buf));
            sent++;
            lastActivityTick = now;
        }

        boolean drained = enumQueue.isEmpty();
        boolean noPending = versionPending.isEmpty() && enumPending.isEmpty() && !queryPending;
        boolean idle = now - lastActivityTick > IDLE_TIMEOUT_TICKS && !queryPending;

        if ((drained && noPending) || now >= deadlineTick || (drained && idle)) {
            finishOrFallback();
        }
    }

    private void finishOrFallback() {
        if (found.isEmpty() && fallbackBypass) {
            fallbackBypass = false;
            if (!target.live()) { complete(); return; }
            versionPending.clear();
            enumPending.clear();
            enumQueue.clear();
            queueBypassProbes();
            active = true;
            long now = MCUtil.MC.clientTickCount;
            deadlineTick = now + TIMEOUT_TICKS;
            lastActivityTick = now;
            if (target.chat()) ChatUtils.warning("Default scan found nothing — trying the plugin hider bypass...");
            return;
        }
        complete();
    }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundCommandSuggestionsPacket packet)) return;
        suggestions(ScanTarget.MAIN, packet);
    }

    public void suggestions(ScanTarget from, ClientboundCommandSuggestionsPacket packet) {
        if (from != target) return;
        int id = packet.id();

        if (versionPending.remove(id)) {
            List<String> sugg = new ArrayList<>();
            boolean playerCompletion = false;
            for (Suggestion s : packet.toSuggestions().getList()) {
                String name = s.getText().trim();
                if (name.isBlank()) continue;
                if (onlinePlayers.contains(name.toLowerCase())) { playerCompletion = true; break; }
                sugg.add(name);
            }
            if (!playerCompletion) {
                int before = found.size();
                for (String n : sugg) keep(n);
                if (found.size() > before) sources.add("version");
            }
            lastActivityTick = MCUtil.MC.clientTickCount;
            return;
        }

        if (enumPending.remove(id)) {
            int before = found.size();
            for (Suggestion s : packet.toSuggestions().getList()) {
                addPluginCandidate(s.getText());
            }
            if (found.size() > before) sources.add("bypass");
            lastActivityTick = MCUtil.MC.clientTickCount;
        }
    }

    public static String queryLine(ServerQuery.Result q) {
        if (!q.open()) return "no answer, enable-query is off or the port is closed";
        String soft = q.software().isBlank() ? "open" : q.software();
        if (!q.plugins().isEmpty()) return soft + ", " + q.plugins().size() + (q.plugins().size() == 1 ? " plugin" : " plugins");
        return soft + (q.pluginsHidden() ? ", plugin list turned off" : ", no plugins listed");
    }

    private void print() {
        scanned = true;
        if (!target.chat()) return;
        List<String> list = new ArrayList<>(found);
        list.sort(String.CASE_INSENSITIVE_ORDER);
        int cut = skipped.get();
        String where = Oversize.where(OVERSIZE);
        ServerQuery.Result q = lastQuery;
        MCUtil.forceMainThread(() -> {
            if (cut > 0) ChatUtils.sendMsg(HontunChat.light(cut + " suggested names were not listed (over " + MAX_FOUND + " names or longer than " + MAX_NAME + " chars), see " + where));
            if (q != null) ChatUtils.sendMsg(HontunChat.light("Query: ").append(HontunChat.value(queryLine(q))));
            if (list.isEmpty()) {
                ChatUtils.warning("No plugins found.");
                return;
            }

            MutableComponent msg = HontunChat.light("Plugins ")
                .append(HontunChat.punct("("))
                .append(HontunChat.value(String.valueOf(list.size())))
                .append(HontunChat.punct("): "));
            boolean first = true;
            for (String p : list) {
                if (!first) msg.append(HontunChat.punct(", "));
                first = false;
                String low = p.toLowerCase();
                boolean ac = ANTICHEAT.contains(low) || low.contains("anticheat") || low.contains("exploit");
                msg.append(ac ? HontunChat.value(p) : HontunChat.light(p));
            }
            ChatUtils.sendMsg(msg);
        });
    }
}
