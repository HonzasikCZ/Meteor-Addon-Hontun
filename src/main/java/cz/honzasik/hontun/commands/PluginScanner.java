package cz.honzasik.hontun.commands;

import com.mojang.brigadier.suggestion.Suggestion;
import com.mojang.brigadier.tree.CommandNode;
import cz.honzasik.hontun.modules.ChannelFetcher;
import cz.honzasik.hontun.utils.ChannelPlugins;
import cz.honzasik.hontun.utils.CommandOwners;
import cz.honzasik.hontun.utils.HontunChat;
import cz.honzasik.hontun.utils.MCUtil;
import cz.honzasik.hontun.utils.OtherNamespaces;
import cz.honzasik.hontun.utils.Oversize;
import cz.honzasik.hontun.utils.PluginClues;
import cz.honzasik.hontun.utils.PluginFinds;
import cz.honzasik.hontun.utils.PluginNames;
import cz.honzasik.hontun.utils.ScanTarget;
import cz.honzasik.hontun.utils.ServerQuery;
import cz.honzasik.hontun.utils.ServerSoftware;
import net.fabricmc.loader.api.FabricLoader;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;

import java.net.InetSocketAddress;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

public class PluginScanner {
    public static final PluginScanner INSTANCE = new PluginScanner();

    public enum Method {
        NAMESPACE("namespace"), DEFAULT("default"), BYPASS("bypass"), QUERY("query"), CHANNELS("channels");
        public final String id;
        Method(String id) { this.id = id; }
    }

    public static final Set<String> EXCLUDE_NS = Set.of(
        "minecraft", "bukkit", "spigot", "paper", "velocity", "bungeecord", "waterfall",
        "fabric", "forge", "neoforge", "mojang", "brigadier");

    private static final Set<String> SOFTWARE = Set.of(
        "purpur", "leaf", "leaves", "folia", "pufferfish", "sponge", "spongeapi", "arclight", "mohist", "magma", "ketting",
        "youer", "banner", "cardboard", "canvas", "luminol", "divinemc", "gale", "petal", "plazma", "kaiiju", "airplane",
        "tuinity", "minestom", "nanolimbo", "picolimbo", "limbo", "golempaper");

    private static final List<String> VERSION_PROBES = List.of(
        "/version ", "/ver ", "/about ", "/icanhasbukkit ",
        "/bukkit:version ", "/bukkit:ver ", "/bukkit:about ", "/paper:version ",
        "/plugins ", "/pl ", "/bukkit:plugins ", "/bukkit:pl ");

    private static final String HELP = "/help ";
    private static final String EXECUTE = "/execute run ";
    private static final char SAMPLE = 's';
    private static final int CUT = 1000;

    private static final Set<String> ANTICHEAT = Set.of(
        "nocheatplus", "negativity", "warden", "horizon", "illegalstack", "coreprotect", "exploitsx",
        "vulcan", "abc", "spartan", "kauri", "anticheatreloaded", "anticheataddition", "witherac", "godseye", "matrix", "wraith",
        "antixrayheuristics", "grimac", "grim", "themis", "foxaddition", "guardianac", "ggintegrity",
        "lightanticheat", "anarchyexploitfixes", "polar", "intave", "mx", "sparky", "aac", "aac5",

        "antispoof", "lpx", "exploitfixer", "coffeeprotect", "pl-hide-pro", "plhidepro", "commandwhitelist",
        "antihealthindicator", "sonar", "foxgate", "foxgateplus",
        "polarloader", "fairplay", "cultac", "angleguard", "totemguard", "realac",
        "karhu", "karhuac", "karhuapi", "karhuloader", "verus", "verusapi", "grizzly", "kratos", "kratosbedrockcontrol", "baritoneremover",
        "pl-hide", "proantitab", "commandblocker", "noplugins", "advancedplhide", "easycommandblocker", "hideplugins",
        "tabcompletefilter", "commandhider", "commanddefender", "commandblockerpro", "sunshinecommandguard",
        "antipluginlookup",
        "orebfuscator", "raytraced-entity-culling", "raytraced-antixray", "raytraced-tile-culling", "nemesis",
        "nemesishideentity", "nemesishidestructures", "nemesisantifreecam");

    private static final int TIMEOUT_TICKS = 120;
    private static final int IDLE_TIMEOUT_TICKS = 40;
    private static final int MAX_FOUND = 512;
    private static final int MAX_NAME = 64;
    private static final int MAX_OTHER = 40;
    private static final int MAX_SKIPPED = 16384;
    public static final String OVERSIZE = "plugin scan, not listed";

    private static int nextId = 41000;

    private final Set<String> found = Collections.synchronizedSet(new TreeSet<>(String.CASE_INSENSITIVE_ORDER));
    private final Set<Integer> skipped = ConcurrentHashMap.newKeySet();
    private final OtherNamespaces others = new OtherNamespaces();
    private final Set<Integer> versionPending = ConcurrentHashMap.newKeySet();
    private final Map<Integer, String> enumPending = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> lists = new ConcurrentHashMap<>();
    private final Deque<String> queue = new ArrayDeque<>();

    private final Set<String> onlinePlayers = ConcurrentHashMap.newKeySet();
    private final Map<String, String> versions = new ConcurrentHashMap<>();
    private final Set<String> sources = ConcurrentHashMap.newKeySet();
    private final Map<String, ChannelPlugins.Hit> channelHits = new ConcurrentHashMap<>();
    private final Map<String, EnumSet<Method>> methodsByPlugin = new ConcurrentHashMap<>();
    private volatile boolean full;
    private volatile boolean queryPending = false;
    private volatile int asked;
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

    public boolean full() { return full; }

    public int asked() { return asked; }

    public int answered() {
        return Math.max(0, asked - versionPending.size() - enumPending.size() - queue.size() - (queryPending ? 1 : 0));
    }

    public String version(String name) {
        return name == null ? null : versions.get(name.toLowerCase(Locale.ROOT));
    }

    public ServerQuery.Result query() { return lastQuery; }

    public Set<String> sources() { return Set.copyOf(sources); }

    public ChannelPlugins.Hit channelHit(String name) {
        return name == null ? null : channelHits.get(name.toLowerCase(Locale.ROOT));
    }

    public Set<Method> methods(String name) {
        if (name == null) return Set.of();
        EnumSet<Method> s = methodsByPlugin.get(name.toLowerCase(Locale.ROOT));
        return s == null ? Set.of() : Set.copyOf(s);
    }

    private void tag(String name, Method m) {
        if (name == null) return;
        methodsByPlugin.compute(name.toLowerCase(Locale.ROOT), (k, v) -> {
            EnumSet<Method> s = v == null ? EnumSet.noneOf(Method.class) : v;
            s.add(m);
            return s;
        });
    }

    public static String methodList(Set<Method> ms) {
        List<String> ids = new ArrayList<>();
        for (Method m : Method.values()) if (ms.contains(m)) ids.add(m.id);
        return String.join(", ", ids);
    }

    public List<String> results() {
        List<String> list;
        synchronized (found) { list = new ArrayList<>(found); }
        list.sort(String.CASE_INSENSITIVE_ORDER);
        return list;
    }

    public static boolean flagged(String name) {
        String low = name.toLowerCase(Locale.ROOT);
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
        run(ScanTarget.MAIN, namespace, version, bypass, fallbackBypass, query, true);
    }

    public void runAll() {
        run(ScanTarget.MAIN, true, true, true, false, true, true);
    }

    public boolean runOnly(Method m) {
        return run(ScanTarget.MAIN,
            m == Method.NAMESPACE, m == Method.DEFAULT, m == Method.BYPASS, false, m == Method.QUERY, m == Method.CHANNELS);
    }

    public ScanTarget target() { return target; }

    public boolean run(ScanTarget t, boolean namespace, boolean version, boolean bypass, boolean fallbackBypass, boolean query) {
        return run(t, namespace, version, bypass, fallbackBypass, query, true);
    }

    public boolean run(ScanTarget t, boolean namespace, boolean version, boolean bypass, boolean fallbackBypass, boolean query, boolean channels) {
        if (t == null || !t.live()) { if (t == null || t.chat()) ChatUtils.error("Not connected to a server."); return false; }
        if (active) { if (t.chat()) ChatUtils.warning("A plugin scan is already running."); return false; }
        target = t;
        full = namespace && version && bypass && query && channels;

        found.clear();
        others.clear();
        skipped.clear();
        versionPending.clear();
        enumPending.clear();
        lists.clear();
        queue.clear();
        versions.clear();
        sources.clear();
        channelHits.clear();
        methodsByPlugin.clear();
        lastQuery = null;
        queryPending = false;
        this.fallbackBypass = fallbackBypass;

        onlinePlayers.clear();
        for (String n : t.players(false)) {
            if (n != null && !n.isBlank()) onlinePlayers.add(n.toLowerCase(Locale.ROOT));
        }
        String self = t.selfName();
        if (self != null && !self.isBlank()) onlinePlayers.add(self.toLowerCase(Locale.ROOT));

        if (namespace) {
            com.mojang.brigadier.CommandDispatcher<?> tree = t.commands();
            if (tree != null) for (CommandNode<?> node : tree.getRoot().getChildren()) addCommand(node.getName(), Method.NAMESPACE);
            if (!found.isEmpty()) sources.add("tree");
        }

        if (t == ScanTarget.MAIN && channels) {
            Set<String> chans = ChannelFetcher.names(), named = new HashSet<>();
            for (ChannelPlugins.Hit h : ChannelPlugins.resolve(ChannelPlugins.withoutProxyVoice(chans), results())) {
                for (String c : h.channels()) named.add(ChannelPlugins.unlisted(c));
                if (ChannelPlugins.clientMod(h.namespace())) continue;
                String kept = keep(h.plugin());
                if (kept != null) {
                    channelHits.put(kept.toLowerCase(Locale.ROOT), h);
                    sources.add("channels");
                    tag(kept, Method.CHANNELS);
                }
            }
            for (String c : chans) {
                String space = ChannelPlugins.unlisted(c);
                if (space != null && !named.contains(space) && !others.channel(space, c.trim())) skip(c);
            }
        }
        if (version) queue.addAll(VERSION_PROBES);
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

        asked = queue.size() + (queryPending ? 1 : 0);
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
        others.clear();
        skipped.clear();
        versionPending.clear();
        enumPending.clear();
        lists.clear();
        queue.clear();
        versions.clear();
        sources.clear();
        channelHits.clear();
        methodsByPlugin.clear();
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
                String cn = ChannelPlugins.canonical(p.name());
                if (found.contains(cn)) found.remove(cn);
                String kept = keep(p.name());
                if (kept != null) {
                    tag(kept, Method.QUERY);
                    if (!p.version().isEmpty()) versions.put(kept.toLowerCase(Locale.ROOT), p.version());
                }
            }
            if (!r.plugins().isEmpty()) sources.add("query");
        }
        queryPending = false;
        lastActivityTick = MCUtil.MC.clientTickCount;
    }

    private void queueBypassProbes() {
        queue.add(HELP);
        queue.add(HELP + SAMPLE);
        if (ServerSoftware.beforeFlattening()) return;
        queue.add(EXECUTE);
        queue.add(EXECUTE + SAMPLE);
        queue.add(EXECUTE + "bukkit:");
        queue.add("/execute as @s run ");
    }

    private boolean queueLetters() {
        if (more(HELP)) for (char c = 'A'; c <= 'Z'; c++) queue.add(HELP + c);
        if (more(EXECUTE)) for (char c = 'a'; c <= 'z'; c++) if (c != SAMPLE) queue.add(EXECUTE + c);
        lists.clear();
        asked += queue.size();
        return !queue.isEmpty();
    }

    private boolean more(String probe) {
        Set<String> all = lists.getOrDefault(probe, Set.of()), sample = lists.getOrDefault(probe + SAMPLE, Set.of());
        return all.size() >= CUT || !all.containsAll(sample);
    }

    public static boolean excluded(String ns) {
        if (EXCLUDE_NS.contains(ns) || SOFTWARE.contains(ns)) return true;
        try {
            return FabricLoader.getInstance().isModLoaded(ns);
        } catch (Throwable t) {
            return false;
        }
    }

    private void addCommand(String command, Method m) {
        String space = CommandOwners.space(command), name = PluginNames.namespace(space);
        if (space == null) return;
        if (name == null) {
            if (!others.command(space, "/" + command.substring(command.indexOf(':') + 1).split(" ", 2)[0])) skip(command);
            return;
        }
        String kept = keep(name);
        if (kept != null) tag(kept, m);
    }

    public List<OtherNamespaces.Space> others() {
        return others.list().stream().filter(s -> !found.contains(s.name())).toList();
    }

    private String keep(String name) {
        String n = ChannelPlugins.canonical(name);
        if (n.length() <= MAX_NAME && (found.size() < MAX_FOUND || found.contains(n))) {
            found.add(n);
            return n;
        }
        skip(name);
        return null;
    }

    private void skip(String name) {
        if (skipped.size() < MAX_SKIPPED) skipped.add(name.hashCode());
        Oversize.item(OVERSIZE, name);
    }

    public int skipped() { return skipped.size(); }

    private void addPluginCandidate(String t) {
        if (t == null) return;
        if (t.startsWith("/")) t = t.substring(1);
        t = t.trim();
        if (t.isEmpty()) return;
        if (onlinePlayers.contains(t.toLowerCase(Locale.ROOT))) return;
        if (t.indexOf(':') > 0) {
            addCommand(t, Method.BYPASS);
            return;
        }
        if (!t.contains(" ") && Character.isLetter(t.charAt(0)) && Character.isUpperCase(t.charAt(0)) && !t.equals("Aliases")
            && !excluded(t.toLowerCase(Locale.ROOT))) {
            String kept = keep(t);
            if (kept != null) tag(kept, Method.BYPASS);
        }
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
            String text = queue.poll();
            int id = nextId++;
            if (VERSION_PROBES.contains(text)) versionPending.add(id);
            else enumPending.put(id, text);
            t.send(new ServerboundCommandSuggestionPacket(id, text));
            lastActivityTick = now;
            return;
        }

        boolean settled = versionPending.isEmpty() && enumPending.isEmpty() || now - lastActivityTick > IDLE_TIMEOUT_TICKS;
        if (settled && queueLetters()) return;
        if ((settled && !queryPending) || now >= deadlineTick) finishOrFallback();
    }

    private void finishOrFallback() {
        if (found.isEmpty() && fallbackBypass) {
            fallbackBypass = false;
            if (!target.live()) { complete(); return; }
            versionPending.clear();
            enumPending.clear();
            lists.clear();
            queue.clear();
            queueBypassProbes();
            asked = queue.size();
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

        if (versionPending.contains(id)) {
            List<String> sugg = new ArrayList<>();
            boolean playerCompletion = false;
            for (Suggestion s : packet.toSuggestions().getList()) {
                String name = s.getText().trim();
                if (name.isBlank()) continue;
                if (onlinePlayers.contains(name.toLowerCase(Locale.ROOT))) { playerCompletion = true; break; }
                sugg.add(name);
            }
            if (!playerCompletion) {
                boolean any = false;
                for (String n : sugg) { found.remove(n); String kept = keep(n); if (kept != null) { tag(kept, Method.DEFAULT); any = true; } }
                if (any) sources.add("version");
            }
            lastActivityTick = MCUtil.MC.clientTickCount;
            versionPending.remove(id);
            return;
        }

        String text = enumPending.get(id);
        if (text != null) {
            int before = found.size();
            Set<String> list = new HashSet<>();
            for (Suggestion s : packet.toSuggestions().getList()) {
                list.add(s.getText());
                addPluginCandidate(s.getText());
            }
            lists.put(text, list);
            if (found.size() > before) sources.add("bypass");
            lastActivityTick = MCUtil.MC.clientTickCount;
            enumPending.remove(id);
        }
    }

    public static String queryLine(ServerQuery.Result q) {
        if (!q.open()) return "no answer, enable-query is off or the port is closed";
        String soft = q.software().isBlank() ? "open" : q.software();
        if (!q.plugins().isEmpty()) return soft + ", " + q.plugins().size() + (q.plugins().size() == 1 ? " plugin" : " plugins");
        return soft + (q.pluginsHidden() ? ", plugin list turned off" : ", no plugins listed");
    }

    private static String shortList(List<String> names) {
        if (names.size() <= 6) return String.join(", ", names);
        return String.join(", ", names.subList(0, 6)) + " +" + (names.size() - 6) + " more";
    }

    private void print() {
        scanned = true;
        if (!target.chat()) return;
        List<String> list;
        synchronized (found) { list = new ArrayList<>(found); }
        list.sort(String.CASE_INSENSITIVE_ORDER);
        List<OtherNamespaces.Space> other = others();
        int cut = skipped();
        String where = Oversize.where(OVERSIZE);
        ServerQuery.Result q = lastQuery;
        MCUtil.forceMainThread(() -> {
            if (cut > 0) ChatUtils.sendMsg(HontunChat.light(cut + " suggested names were not listed (too many or too long), see " + where));
            if (q != null) ChatUtils.sendMsg(HontunChat.light("Query: ").append(HontunChat.value(queryLine(q))));
            if (list.isEmpty()) {
                ChatUtils.warning("No plugins found.");
                printOther(other);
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
                String low = p.toLowerCase(Locale.ROOT);
                MutableComponent nameC = flagged(p) ? HontunChat.value(p) : HontunChat.light(p);
                Set<Method> ms = methods(low);
                String ver = versions.get(low);
                ChannelPlugins.Hit hit = channelHits.get(low);
                List<PluginClues.Clue> clues = PluginFinds.clues(p);
                if (!ms.isEmpty() || ver != null || hit != null || !clues.isEmpty()) {
                    MutableComponent hover = HontunChat.light(p);
                    if (!ms.isEmpty()) hover.append(Component.literal("\n"))
                        .append(HontunChat.dim("Found by: " + methodList(ms)));
                    if (ver != null) hover.append(Component.literal("\n"))
                        .append(HontunChat.dim("Version " + ver + ", from Query"));
                    if (hit != null) {
                        hover.append(Component.literal("\n"))
                            .append(HontunChat.dim("Channel " + hit.namespace() + " \u2014 " + shortList(hit.channels())));
                        if (!hit.possible().isEmpty()) hover.append(Component.literal("\n"))
                            .append(HontunChat.dim("Possible plugins: " + String.join(", ", hit.possible())));
                    }
                    for (PluginClues.Clue c : clues) {
                        if (c.source() == PluginClues.Source.CHANNEL && hit != null) continue;
                        String source = c.source().label;
                        hover.append(Component.literal("\n"))
                            .append(HontunChat.dim(Character.toUpperCase(source.charAt(0)) + source.substring(1) + ": " + (c.sure() ? "" : "probably, ") + c.why()));
                    }
                    nameC = nameC.withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(hover)));
                }
                msg.append(nameC);
            }
            ChatUtils.sendMsg(msg);
            printOther(other);
        });
    }

    private static void printOther(List<OtherNamespaces.Space> other) {
        if (other.isEmpty()) return;
        MutableComponent msg = HontunChat.light("Other namespaces ")
            .append(HontunChat.punct("("))
            .append(HontunChat.value(String.valueOf(other.size())))
            .append(HontunChat.punct("): "));
        for (int i = 0; i < Math.min(other.size(), MAX_OTHER); i++) {
            OtherNamespaces.Space s = other.get(i);
            MutableComponent hover = HontunChat.light(s.name());
            if (!s.commands().isEmpty()) hover.append(Component.literal("\n")).append(HontunChat.dim("Commands: " + shortList(s.commands())));
            if (!s.channels().isEmpty()) hover.append(Component.literal("\n")).append(HontunChat.dim("Channels: " + shortList(s.channels())));
            if (i > 0) msg.append(HontunChat.punct(", "));
            msg.append(HontunChat.light(s.name()).withStyle(st -> st.withHoverEvent(new HoverEvent.ShowText(hover))));
        }
        if (other.size() > MAX_OTHER) msg.append(HontunChat.punct(" +" + (other.size() - MAX_OTHER) + " more"));
        ChatUtils.sendMsg(msg);
    }
}
