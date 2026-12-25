package cz.honzasik.hontun.modules;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.mixin.network.custompayload.ClientListenerConnectionAccessor;
import cz.honzasik.hontun.utils.HontunChat;
import cz.honzasik.hontun.utils.MCUtil;
import cz.honzasik.hontun.utils.PluginNames;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.settings.StringListSetting;

import java.util.List;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.Identifier;
import net.minecraft.network.Connection;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

import java.lang.ref.WeakReference;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Locale;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class ChannelFetcher extends Module {
    public static final Set<String> REGISTERED = Collections.synchronizedSet(new LinkedHashSet<>());

    public static final Set<String> SEEN = Collections.synchronizedSet(new LinkedHashSet<>());

    private static final Map<String, LinkedHashSet<String>> MEMORY = new LinkedHashMap<>();
    private static final int MAX_MEMORY_SERVERS = 200;
    private static final int MAX_MEMORY_CHANNELS = 256;
    private static volatile String server;

    private record Direction(Pattern from, String to, boolean serverbound) {}
    private static final List<Direction> DIRECTIONS = List.of(
        direction("serverbound", "clientbound", true),
        direction("c2s", "s2c", true),
        direction("to_server", "to_client", true),
        direction("to-server", "to-client", true),
        direction("toserver", "toclient", true),
        direction("request", "response", false),
        direction("response", "request", false)
    );
    private static final Set<String> SKIPPED = Set.of("minecraft", "fabric", "c", "neoforge", "forge", "fml", "wdl");
    private static final int MAX_WIRE = 96;
    private static final int MAX_TOTAL = 120;
    private static final int PROXY_RESERVE = 32;
    private static final int MAX_NAME = 64;
    private static final int REPEAT_TICKS = 30;
    private static final Set<String> WIRE = Collections.synchronizedSet(new LinkedHashSet<>());
    private static volatile WeakReference<Connection> wire = new WeakReference<>(null);
    private static volatile List<String> early = List.of();
    private static volatile boolean learned = true;
    private static volatile int playTicks;

    private record Pending(Component msg, long dueMs) {}
    private static final Queue<Pending> PENDING = new ConcurrentLinkedQueue<>();
    private static final int MAX_PENDING = 512;
    private static final int MAX_PRINTS_PER_TICK = 20;
    private static final int MAX_CHANNELS = 1024;
    private static final AtomicInteger PENDING_COUNT = new AtomicInteger();
    private static final AtomicInteger UNPRINTED = new AtomicInteger();
    private static final int CHAT_TEXT = 160;
    private static final int CHAT_BYTES = 24;
    private static final long LOG_BUDGET = 4L << 20;
    private static final AtomicLong LOGGED = new AtomicLong();
    private static final AtomicInteger UNDUMPED = new AtomicInteger();

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> printToChat = sgGeneral.add(new BoolSetting.Builder()
        .name("print-to-chat")
        .description("Print every channel that sends data to chat. Off prints nothing, .server still shows them.")
        .defaultValue(false)
        .build()
    );

    private final Setting<Integer> printDelay = sgGeneral.add(new IntSetting.Builder()
        .name("print-delay")
        .description("Delay (ticks) before a captured channel is printed to chat, so it doesn't get buried in the server's join messages. 0 = instant.")
        .defaultValue(0)
        .min(0)
        .sliderRange(0, 200)
        .visible(printToChat::get)
        .build()
    );

    private final Setting<Boolean> ignoreChannels = sgGeneral.add(new BoolSetting.Builder()
        .name("ignore-channels")
        .description("Don't print the channels from the list to chat.")
        .defaultValue(true)
        .visible(printToChat::get)
        .build()
    );

    private final Setting<List<String>> ignoredChannels = sgGeneral.add(new StringListSetting.Builder()
        .name("ignored-channels")
        .description("Channels that are never printed to chat. Use 'namespace:path' for one channel or just 'namespace' for all of it. .server still shows them.")
        .defaultValue(List.of("voicechat:state", "voicechat:remove_group", "voicechat:add_group", "voicechat:remove_state"))
        .visible(() -> printToChat.get() && ignoreChannels.get())
        .build()
    );

    private final Setting<Boolean> registerOnJoin = sgGeneral.add(new BoolSetting.Builder()
        .name("register-on-join")
        .description("Register the server's channels while you join, so plugins that only send data at join send it to you too.")
        .defaultValue(false)
        .build()
    );

    public ChannelFetcher() {
        super(Hontun.CATEGORY, "Channel Fetcher", "Records plugin channels the server sends (register + payloads).");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (registerOnJoin.get()) registerInPlay();
        if (!printToChat.get()) {
            dropPending();
            return;
        }
        if (PENDING.isEmpty()) {
            PENDING_COUNT.set(0);
            int unprinted = UNPRINTED.getAndSet(0);
            if (unprinted > 0) info(HontunChat.dim(unprinted + " more channel messages were not printed, see .server"));
            return;
        }
        long now = System.currentTimeMillis();
        int printed = 0;
        Pending p;
        while (printed < MAX_PRINTS_PER_TICK && (p = PENDING.peek()) != null && p.dueMs() <= now) {
            PENDING.poll();
            PENDING_COUNT.decrementAndGet();
            info(p.msg());
            printed++;
        }
    }

    @Override
    public void onDeactivate() {
        dropPending();
    }

    private static void dropPending() {
        PENDING.clear();
        PENDING_COUNT.set(0);
        UNPRINTED.set(0);
    }

    public static void onRawPayload(Identifier id, byte[] data, int length) {
        cz.honzasik.hontun.utils.ServerSoftware.onRawPayload(id, data);
        AnticheatDetect.onRawPayload(id, data);
        String channel = id.toString();
        cz.honzasik.hontun.utils.Coordspoof.onPayload(channel, data);
        cz.honzasik.hontun.utils.VoiceRoster.onPayload(channel, data);
        cz.honzasik.hontun.utils.ChannelOrigin.onPayload(channel, data);
        cz.honzasik.hontun.utils.WorldIds.onPayload(channel, data);
        cz.honzasik.hontun.utils.SenderReplies.onPayload(channel, length);

        if (channel.equals("minecraft:brand")) return;

        ChannelFetcher self = Modules.get().get(ChannelFetcher.class);
        if (self == null || !self.isActive()) return;

        if (channel.equals("minecraft:register")) {
            for (String ch : new String(data, StandardCharsets.UTF_8).split("\0")) {
                if (ch.isEmpty()) continue;
                if (REGISTERED.size() < MAX_CHANNELS && REGISTERED.add(ch)) learned = true;
                remember(ch);
            }
            return;
        }
        if (channel.equals("minecraft:unregister")) {
            for (String ch : new String(data, StandardCharsets.UTF_8).split("\0")) {
                if (!ch.isEmpty()) REGISTERED.remove(ch);
            }
            return;
        }

        boolean added = SEEN.size() < MAX_CHANNELS && SEEN.add(channel);
        boolean firstSight = added || !SEEN.contains(channel);
        if (added) learned = true;
        remember(channel);
        boolean ignored = self.isIgnored(channel);
        if (ignored && !firstSight) return;

        if (LOGGED.get() < LOG_BUDGET) {
            String full = fullData(data);
            if (LOGGED.addAndGet(full.length()) >= LOG_BUDGET) {
                Hontun.LOG.info("[Channel Fetcher] client log budget of 4 MB reached for this server, later payloads are counted but not dumped until you leave");
            }
            Hontun.LOG.info("[Channel Fetcher] {} ({} B):\n{}", channel, length, full);
        } else {
            UNDUMPED.incrementAndGet();
        }
        if (ignored || !self.printToChat.get()) return;

        MutableComponent msg = HontunChat.light("Channel").append(HontunChat.punct(":")).append(Component.literal(" "))
            .append(HontunChat.value(channel)).append(Component.literal(" "))
            .append(HontunChat.dim("|")).append(Component.literal(" "))
            .append(HontunChat.light("Data")).append(HontunChat.punct(":")).append(Component.literal(" "))
            .append(HontunChat.light(shortData(data)));
        if (truncated(data)) msg.append(HontunChat.dim(" (" + length + " B, full data in the client log)"));
        enqueue(msg);
    }

    private boolean isIgnored(String channel) {
        if (!ignoreChannels.get()) return false;
        for (String e : ignoredChannels.get()) {
            if (e == null || e.isBlank()) continue;
            e = e.trim();
            if (e.equals(channel)) return true;
            if (!e.contains(":") && channel.startsWith(e + ":")) return true;
        }
        return false;
    }

    private static void enqueue(MutableComponent msg) {
        ChannelFetcher self = Modules.get().get(ChannelFetcher.class);
        if (self == null || !self.isActive() || !self.printToChat.get()) return;
        if (PENDING_COUNT.get() >= MAX_PENDING) {
            UNPRINTED.incrementAndGet();
            return;
        }
        int delayTicks = self.printDelay.get();
        PENDING.add(new Pending(msg, System.currentTimeMillis() + delayTicks * 50L));
        PENDING_COUNT.incrementAndGet();
    }

    private static String text(byte[] data) {
        String s;
        try {
            s = StandardCharsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(data)).toString();
        } catch (CharacterCodingException e) {
            return null;
        }
        int printable = 0;
        int total = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            total++;
            if (c == '\t' || c == '\n' || c == '\r' || (c >= 0x20 && c != 0x7F && !(c >= 0x80 && c < 0xA0))) printable++;
        }
        return total > 0 && printable >= total * 0.9 ? s : null;
    }

    private static boolean truncated(byte[] data) {
        if (data == null || data.length == 0) return false;
        String s = text(data);
        return s != null ? s.length() > CHAT_TEXT : data.length > CHAT_BYTES;
    }

    private static String shortData(byte[] data) {
        if (data == null || data.length == 0) return "(empty)";
        String s = text(data);
        if (s != null) {
            StringBuilder sb = new StringBuilder(Math.min(s.length(), CHAT_TEXT) + 1);
            int end = Math.min(s.length(), CHAT_TEXT);
            for (int i = 0; i < end; i++) {
                char c = s.charAt(i);
                if (c == '\t' || c == '\n' || c == '\r') sb.append(' ');
                else if (c < 0x20 || c == 0x7F || (c >= 0x80 && c < 0xA0)) sb.append('·');
                else sb.append(c);
            }
            if (s.length() > CHAT_TEXT) sb.append('…');
            return sb.toString();
        }
        int max = Math.min(data.length, CHAT_BYTES);
        StringBuilder hex = new StringBuilder("(" + data.length + " B) ");
        for (int i = 0; i < max; i++) {
            if (i > 0) hex.append(' ');
            hex.append(String.format("%02X", data[i] & 0xFF));
        }
        if (data.length > max) hex.append(" …");
        return hex.toString();
    }

    private static String fullData(byte[] data) {
        if (data == null || data.length == 0) return "(empty)";
        String s = text(data);
        if (s != null) {
            StringBuilder sb = new StringBuilder(s.length() + 16);
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '\n' || c == '\t') sb.append(c);
                else if (c == '\r') continue;
                else if (c < 0x20 || c == 0x7F || (c >= 0x80 && c < 0xA0)) sb.append(String.format("\\x%02X", (int) c));
                else sb.append(c);
            }
            return sb.toString();
        }
        StringBuilder sb = new StringBuilder(data.length * 4 + 64);
        String decoded = cz.honzasik.hontun.utils.ChannelPayloads.decode(data);
        if (decoded != null) sb.append("decoded: ").append(decoded.replace('\n', '|')).append('\n');
        for (int off = 0; off < data.length; off += 16) {
            if (off > 0) sb.append('\n');
            sb.append(String.format("%08X  ", off));
            int end = Math.min(off + 16, data.length);
            for (int i = off; i < off + 16; i++) {
                if (i < end) sb.append(String.format("%02X ", data[i] & 0xFF));
                else sb.append("   ");
                if (i == off + 7) sb.append(' ');
            }
            sb.append(" |");
            for (int i = off; i < end; i++) {
                int u = data[i] & 0xFF;
                sb.append(u >= 0x20 && u <= 0x7E ? (char) u : '.');
            }
            sb.append('|');
        }
        return sb.toString();
    }

    static void remember(String channel) {
        String s = server;
        if (s == null) return;
        if (channel.toLowerCase(Locale.ROOT).startsWith("minecraft:")) return;
        synchronized (MEMORY) {
            LinkedHashSet<String> set = MEMORY.get(s);
            if (set == null) {
                if (MEMORY.size() >= MAX_MEMORY_SERVERS) {
                    java.util.Iterator<String> it = MEMORY.keySet().iterator();
                    if (it.hasNext()) { it.next(); it.remove(); }
                }
                set = new LinkedHashSet<>();
                MEMORY.put(s, set);
            }
            if (set.size() < MAX_MEMORY_CHANNELS) set.add(channel);
        }
    }

    private static Direction direction(String from, String to, boolean serverbound) {
        return new Direction(Pattern.compile("(?<![a-z0-9])" + from + "(?![a-z0-9])"), to, serverbound);
    }

    private static String counterpart(String channel) {
        int i = channel.indexOf(':') + 1;
        String path = channel.substring(i);
        for (Direction d : DIRECTIONS) {
            Matcher m = d.from().matcher(path);
            if (m.find()) return channel.substring(0, i) + m.replaceAll(d.to());
        }
        return null;
    }

    private static boolean serverbound(String channel) {
        String path = channel.substring(channel.indexOf(':') + 1);
        for (Direction d : DIRECTIONS) if (d.serverbound() && d.from().matcher(path).find()) return true;
        return false;
    }

    private static boolean usable(String channel) {
        int i = channel.indexOf(':');
        if (i <= 0 || channel.length() > MAX_NAME || Identifier.tryParse(channel) == null) return false;
        String space = channel.substring(0, i);
        return !SKIPPED.contains(space) && !space.startsWith("fabric-");
    }

    private static Set<String> modChannels() {
        Set<String> out = new HashSet<>();
        for (String phase : List.of("ClientPlayNetworking", "ClientConfigurationNetworking")) {
            try {
                Object ids = Class.forName("net.fabricmc.fabric.api.client.networking.v1." + phase).getMethod("getGlobalReceivers").invoke(null);
                if (ids instanceof Collection<?> all) for (Object id : all) out.add(String.valueOf(id));
            } catch (ReflectiveOperationException | LinkageError ignored) {
            }
        }
        return out;
    }

    private static List<String> wanted(boolean play) {
        Set<String> base = names();
        String s = server;
        if (s != null) {
            synchronized (MEMORY) {
                LinkedHashSet<String> set = MEMORY.get(s);
                if (set != null) base.addAll(set);
            }
        }
        Set<String> sent = new LinkedHashSet<>(), named = new LinkedHashSet<>(), known = new LinkedHashSet<>(), listening = new LinkedHashSet<>();
        Set<String> spaces = new LinkedHashSet<>();
        for (String c : base) {
            if (!usable(c)) continue;
            spaces.add(c.substring(0, c.indexOf(':')));
            String other = counterpart(c);
            if (SEEN.contains(c)) sent.add(c);
            else if (other == null) named.add(c);
            else listening.add(c);
            if (other != null && usable(other)) named.add(other);
        }
        for (String space : spaces) {
            for (String c : PluginNames.channelsOf(space)) if (usable(c) && !serverbound(c)) known.add(c);
        }
        Set<String> all = new LinkedHashSet<>(sent);
        all.addAll(named);
        all.addAll(known);
        all.addAll(listening);
        Set<String> taken = modChannels();
        all.removeAll(taken);
        for (cz.honzasik.hontun.utils.ChannelOrigin.Channel c : cz.honzasik.hontun.utils.ChannelOrigin.list()) if (c.proxy()) taken.add(c.name());
        if (!play) synchronized (WIRE) { taken.addAll(WIRE); }
        int total = play ? MAX_TOTAL : MAX_TOTAL - PROXY_RESERVE;
        List<String> out = new ArrayList<>();
        for (String c : all) {
            if (out.size() == MAX_WIRE) break;
            if (!taken.contains(c) && taken.size() >= total) continue;
            taken.add(c);
            out.add(c);
        }
        return out;
    }

    private static void send(Connection conn, String kind, Collection<String> channels) {
        if (channels.isEmpty()) return;
        MCUtil.sendCustomPayload(conn, Identifier.fromNamespaceAndPath("minecraft", kind), String.join("\0", channels).getBytes(StandardCharsets.UTF_8));
    }

    private static List<String> sync(Connection conn, boolean play) {
        List<String> add = wanted(play);
        synchronized (WIRE) {
            if (play) {
                List<String> stale = new ArrayList<>(WIRE);
                stale.removeAll(add);
                send(conn, "unregister", stale);
                stale.forEach(WIRE::remove);
                add.removeAll(WIRE);
            }
            send(conn, "register", add);
            WIRE.addAll(add);
        }
        return add;
    }

    private static Connection playConnection() {
        ClientPacketListener play = MCUtil.getPlayNetHandler();
        return play == null ? null : ((ClientListenerConnectionAccessor) play).hontun$getConnection();
    }

    private static void registerInPlay() {
        if (server == null) return;
        Connection conn = playConnection();
        if (conn == null) return;
        if (learned) {
            learned = false;
            int sent = sync(conn, true).size();
            if (sent > 0) Hontun.LOG.info("[Channel Fetcher] registered {} channel(s) after the join", sent);
        }
        if (++playTicks != REPEAT_TICKS) return;
        List<String> quiet = new ArrayList<>(early);
        early = List.of();
        quiet.removeIf(c -> SEEN.contains(c) || !WIRE.contains(c));
        send(conn, "unregister", quiet);
        send(conn, "register", quiet);
    }

    public static void onConfigStart(String address, Connection conn) {
        if (conn == null || conn != wire.get()) {
            WIRE.clear();
            wire = new WeakReference<>(conn);
        }
        if (conn == null || conn.isMemoryConnection()) server = null;
        else server = address != null && !address.isBlank() ? address : String.valueOf(conn.getRemoteAddress());
    }

    public static void onConfigEnd(Connection conn) {
        if (conn == null || server == null || !registersOnJoin()) return;
        try {
            early = List.copyOf(sync(conn, false));
            if (!early.isEmpty()) Hontun.LOG.info("[Channel Fetcher] registered {} remembered channel(s) before the join", early.size());
        } catch (Throwable t) {
            Hontun.LOG.warn("[Channel Fetcher] could not register the remembered channels", t);
        }
    }

    public static boolean registersOnJoin() {
        ChannelFetcher self = Modules.get() == null ? null : Modules.get().get(ChannelFetcher.class);
        return self != null && self.isActive() && self.registerOnJoin.get();
    }

    public static List<String> registerable() {
        List<String> out = wanted(true);
        out.removeAll(WIRE);
        return out;
    }

    public static boolean registeredAny() {
        return !Collections.disjoint(wanted(true), WIRE);
    }

    public static int registerServerChannels() {
        Connection conn = playConnection();
        return conn == null ? 0 : sync(conn, true).size();
    }

    public static Set<String> names() {
        Set<String> all = new LinkedHashSet<>();
        synchronized (REGISTERED) { all.addAll(REGISTERED); }
        synchronized (SEEN) { all.addAll(SEEN); }
        Set<String> known = new HashSet<>();
        for (String c : all) known.add(c.toLowerCase(Locale.ROOT));
        for (cz.honzasik.hontun.utils.ChannelOrigin.Channel c : cz.honzasik.hontun.utils.ChannelOrigin.list()) {
            if (known.add(c.name().toLowerCase(Locale.ROOT))) all.add(c.name());
        }
        return all;
    }

    public static void switched() {
        forget();
        ChannelFetcher self = Modules.get() == null ? null : Modules.get().get(ChannelFetcher.class);
        if (self == null || !self.isActive()) return;
        for (cz.honzasik.hontun.utils.ChannelOrigin.Channel c : cz.honzasik.hontun.utils.ChannelOrigin.list()) {
            if (c.proxy() && REGISTERED.size() < MAX_CHANNELS) REGISTERED.add(c.name());
        }
    }

    public static void forget() {
        learned = true;
        playTicks = 0;
        early = List.of();
        REGISTERED.clear();
        SEEN.clear();
        dropPending();
        LOGGED.set(0);
        int undumped = UNDUMPED.getAndSet(0);
        if (undumped > 0) Hontun.LOG.info("[Channel Fetcher] {} payloads were not dumped after the client log budget was used up", undumped);
        cz.honzasik.hontun.utils.ChannelPayloads.clear();
        cz.honzasik.hontun.utils.VersionKeeper.clear();
        cz.honzasik.hontun.utils.WorldInfo.clear();
        cz.honzasik.hontun.utils.Coordspoof.clear();
        cz.honzasik.hontun.utils.VoiceRoster.clear();
        cz.honzasik.hontun.utils.ResourcePackInfo.left();
    }

    @Override
    public CompoundTag toTag() {
        CompoundTag tag = super.toTag();
        ListTag servers = new ListTag();
        synchronized (MEMORY) {
            for (Map.Entry<String, LinkedHashSet<String>> e : MEMORY.entrySet()) {
                CompoundTag entry = new CompoundTag();
                entry.putString("server", e.getKey());
                entry.putString("channels", String.join("\0", e.getValue()));
                servers.add(entry);
            }
        }
        tag.put("remembered-channels", servers);
        return tag;
    }

    private static void renameIgnoreList(CompoundTag tag) {
        for (Tag g : tag.getCompoundOrEmpty("settings").getListOrEmpty("groups")) {
            if (!(g instanceof CompoundTag group)) continue;
            for (Tag t : group.getListOrEmpty("settings")) {
                if (t instanceof CompoundTag setting && setting.getStringOr("name", "").equals("ignore-channels") && setting.get("value") instanceof ListTag) {
                    setting.putString("name", "ignored-channels");
                }
            }
        }
    }

    @Override
    public Module fromTag(CompoundTag tag) {
        renameIgnoreList(tag);
        super.fromTag(tag);
        synchronized (MEMORY) {
            MEMORY.clear();
            for (Tag t : tag.getListOrEmpty("remembered-channels")) {
                if (!(t instanceof CompoundTag entry)) continue;
                String srv = entry.getStringOr("server", "");
                if (srv.isBlank()) continue;
                LinkedHashSet<String> set = new LinkedHashSet<>();
                for (String c : entry.getStringOr("channels", "").split("\0")) if (!c.isBlank()) set.add(c);
                if (!set.isEmpty()) MEMORY.put(srv, set);
            }
        }
        return this;
    }

    public static final class Cleaner {
        @EventHandler
        private void onGameLeft(GameLeftEvent event) {
            forget();
        }
    }
}
