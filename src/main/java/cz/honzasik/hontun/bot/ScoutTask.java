package cz.honzasik.hontun.bot;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.RootCommandNode;
import com.mojang.logging.LogUtils;
import cz.honzasik.hontun.commands.PlayerRoster;
import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.modules.AnticheatDetect;
import cz.honzasik.hontun.modules.ChannelFetcher;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.serverlog.LogModel;
import cz.honzasik.hontun.serverlog.SnapshotCollector;
import cz.honzasik.hontun.utils.CookieObserver;
import cz.honzasik.hontun.utils.Oversize;
import cz.honzasik.hontun.utils.ResourcePackInfo;
import cz.honzasik.hontun.utils.ScanTarget;
import cz.honzasik.hontun.utils.ServerQuery;
import cz.honzasik.hontun.utils.ServerSoftware;
import cz.honzasik.hontun.utils.Session;
import cz.honzasik.hontun.utils.VersionKeeper;
import cz.honzasik.hontun.utils.WorldInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.resources.server.PackLoadFeedback;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.network.protocol.configuration.ClientboundSelectKnownPacks;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchStartPacket;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.network.protocol.login.ClientboundLoginFinishedPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.flag.FeatureFlags;
import org.slf4j.Logger;

import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

public final class ScoutTask implements BotObserver, AuthHost {
    public enum State { RUNNING, DONE, FAILED, STOPPED }

    public enum Kind { ACTIVE, DONE, FAILED, NOTE }

    public record Step(int id, Kind kind, String text, long visit, int hop, long at) {
        public String text(String server) {
            return hop > 0 ? text.replace(SERVER, server) : text;
        }
    }

    public record View(String address, String name, State state, long startedAt, long endedAt, List<Step> steps, String result, ScoutReason.Kind why) {
        public boolean running() {
            return state == State.RUNNING;
        }
    }

    public static final String SERVER = "{server}";
    public static final String OVERSIZE_TAB = "bot tab list, not tracked";

    private static final Logger LOG = LogUtils.getLogger();
    private static final AtomicInteger VERSION = new AtomicInteger();
    private static final List<Consumer<ScoutTask>> HOOKS = new CopyOnWriteArrayList<>();
    private static final int STEP_CAP = 24;
    private static final int TAB_CAP = 2048;
    private static final int RESCANS = 3;
    private static final long SETTLE_MS = 3_000L;
    private static final long MIN_STAY_MS = 18_000L;
    private static final long AFTER_SCAN_MS = 2_500L;
    private static final long SCAN_GAP_MS = 1_000L;
    private static final long SCAN_LIMIT_MS = 30_000L;
    private static final long HARD_MS = 300_000L;
    private static final long WAIT_MS = 1_500L;
    private static final int MAX_RECONNECTS = 3;
    private static final long RECONNECT_DELAY_MS = 4_500L;
    private static final ClientboundCommandsPacket.NodeBuilder<Object> NODES = new ClientboundCommandsPacket.NodeBuilder<>() {
        @Override
        public ArgumentBuilder<Object, ?> createLiteral(String name) {
            return LiteralArgumentBuilder.literal(name);
        }

        @Override
        public ArgumentBuilder<Object, ?> createArgument(String name, ArgumentType<?> type, Identifier suggestions) {
            return RequiredArgumentBuilder.argument(name, type);
        }

        @Override
        public ArgumentBuilder<Object, ?> configure(ArgumentBuilder<Object, ?> builder, boolean executable, boolean restricted) {
            if (executable) builder.executes(c -> 0);
            return builder;
        }
    };

    private static volatile ScoutTask current;

    private final ServerData data;
    private final String address;
    private BotClient bot;
    private final Target target = new Target();
    private final BotSettings settings;
    private final boolean scanPlugins, scanBypass, scanRoster, scanQuery;
    private final long maxTimeMs;
    private final int viewDistance;
    private final boolean mine;
    private final long startedAt = System.currentTimeMillis();
    private final List<Step> steps = new ArrayList<>();
    private final Map<Object, String> holds = new IdentityHashMap<>();
    private final Map<UUID, Tab> tab = new HashMap<>();

    private volatile boolean feeding = true;
    private volatile boolean finished;
    private volatile boolean finishing;
    private volatile View view;
    private volatile Connection conn;
    private volatile CommandDispatcher<Object> commands = new CommandDispatcher<>();
    private volatile List<String> allNames = List.of();
    private volatile List<String> listedNames = List.of();
    private volatile long lastUsefulAt = System.currentTimeMillis();
    private volatile long lastJoinAt;
    private volatile int joins;

    private AntibotVerifier antibotVerifier;
    private int reconnectAttempts;

    private boolean beforeLogin;
    private int connectionJoins;
    private int nextStep = 1;
    private volatile int connectStep, loginStep, joinStep, scanStep, rosterStep, watchStep;
    private volatile boolean stageStarted;
    private int scanStage;
    private int scanRounds;
    private long stageAt;
    private long scansDoneAt;
    private int scanJoin;
    private long visitAt;
    private boolean visitStarted;
    private Connection visitConn;
    private State state = State.RUNNING;
    private String result = "";
    private ScoutReason.Kind why = ScoutReason.Kind.NONE;
    private long endedAt;

    private ScoutTask(ServerData data, BotClient bot, BotSettings settings, int viewDistance, boolean mine) {
        this.data = data;
        this.address = LogModel.normalise(data.ip);
        this.bot = bot;
        this.settings = settings;
        this.scanPlugins = settings.scanPlugins.get();
        this.scanBypass = settings.scanBypass.get();
        this.scanRoster = settings.scanRoster.get();
        this.scanQuery = settings.scanQuery.get();
        this.maxTimeMs = settings.maxTimeMs();
        this.viewDistance = viewDistance;
        this.mine = mine;
    }

    private static BotClient client(BotSettings settings, String ip, int view, boolean mine) {
        BotClient.Builder b = settings.options(ip);
        if (mine) b.currentAccount();
        return new BotClient(b.viewDistance(view).brand("quilt").build());
    }

    public static void hook(Consumer<ScoutTask> hook) {
        if (hook != null) HOOKS.add(hook);
    }

    public static int version() {
        return VERSION.get();
    }

    public static ScoutTask current() {
        return current;
    }

    public static boolean running() {
        ScoutTask t = current;
        return t != null && !t.finished;
    }

    public static View view(String ip) {
        ScoutTask t = current;
        if (t == null || ip == null) return null;
        View v = t.view;
        return v != null && t.address.equals(LogModel.normalise(ip)) ? v : null;
    }

    public static View any() {
        ScoutTask t = current;
        return t == null ? null : t.view;
    }

    public static String blocked() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null || mc.level != null || mc.getSingleplayerServer() != null) return "Leave the server first";
        if (mc.gui.screen() instanceof ConnectScreen) return "A connection is in progress";
        if (running()) return "The bot is already scanning";
        return null;
    }

    public static String start(ServerData data) {
        return start(data, false);
    }

    public static String start(ServerData data, boolean mine) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) return "Not on the client thread";
        if (data == null || data.ip == null || data.ip.isBlank()) return "No server selected";
        String no = blocked();
        if (no != null) return no;
        BotSettings settings = BotSettings.get();
        int view = Math.max(4, Math.min(8, mc.options.renderDistance().get()));
        BotClient bot;
        try {
            bot = client(settings, data.ip, view, mine);
        } catch (Throwable t) {
            ScoutTask failed = new ScoutTask(data, null, settings, view, mine);
            failed.finished = true;
            failed.state = State.FAILED;
            failed.endedAt = System.currentTimeMillis();
            failed.result = t.getMessage() == null ? t.toString() : t.getMessage();
            failed.add(Kind.FAILED, "Could not start: " + failed.result, 0);
            current = failed;
            return failed.result;
        }
        ScoutTask task = new ScoutTask(data, bot, settings, view, mine);
        current = task;
        ScanTarget.scout(task.target);
        task.resetBefore();
        task.connectStep = task.add(Kind.ACTIVE, "Connecting to " + data.ip + (bot.proxy() != null ? " through " + bot.proxy() : ""), 0);
        bot.observe(task);
        AntibotVerifier verifier = new AntibotVerifier();
        task.antibotVerifier = verifier;
        verifier.attach(bot);
        task.hooks();
        bot.start();
        return null;
    }

    private void hooks() {
        for (Consumer<ScoutTask> h : HOOKS) {
            try {
                h.accept(this);
            } catch (Throwable t) {
                LOG.warn("[Hontun] Scout hook failed", t);
            }
        }
    }

    public static void stopCurrent() {
        ScoutTask t = current;
        if (t == null || t.finished) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isSameThread()) t.finish(State.STOPPED, "Stopped");
        else t.later(() -> t.finish(State.STOPPED, "Stopped"));
    }

    public static void mainConnecting() {
        ScoutTask t = current;
        if (t == null || t.finished) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isSameThread()) {
            t.finish(State.STOPPED, "Stopped: you joined a server");
            return;
        }
        t.feeding = false;
        ScanTarget.release(t.target);
        mc.execute(() -> t.finish(State.STOPPED, "Stopped: you joined a server", false));
    }

    public BotClient bot() {
        return bot;
    }

    public BotSettings settings() {
        return settings;
    }

    public ServerData data() {
        return data;
    }

    public String address() {
        return address;
    }

    public ScanTarget target() {
        return target;
    }

    public boolean finished() {
        return finished;
    }

    public boolean limboDetected() {
        AntibotVerifier v = antibotVerifier;
        return v != null && v.isLimbo();
    }

    public long startedAt() {
        return startedAt;
    }

    public void touch() {
        lastUsefulAt = System.currentTimeMillis();
    }

    public void hold(Object owner, String why) {
        if (owner == null) return;
        synchronized (this) {
            holds.put(owner, why == null ? "" : why);
        }
        touch();
    }

    public void release(Object owner) {
        synchronized (this) {
            holds.remove(owner);
        }
        touch();
    }

    public boolean held() {
        synchronized (this) {
            return !holds.isEmpty();
        }
    }

    public int step(String text) {
        touch();
        return add(Kind.ACTIVE, text, 0);
    }

    public void note(String text) {
        add(Kind.NOTE, text, 0);
    }

    public void done(int id, String text) {
        touch();
        update(id, Kind.DONE, text);
    }

    public void failed(int id, String text) {
        update(id, Kind.FAILED, text);
    }

    public void progress(int id, String text) {
        touch();
        update(id, Kind.ACTIVE, text);
    }

    public void fail(String reason) {
        later(() -> finish(State.FAILED, reason == null ? "Failed" : reason));
    }

    @Override
    public CommandDispatcher<?> commands() {
        try {
            return target().commands();
        } catch (Throwable t) {
            return null;
        }
    }

    @Override
    public void onPhase(BotClient b, BotPhase from, BotPhase to) {
        if (!feeding) return;
        touch();
        BotClient.Link link = b.link();
        if (link != null) conn = link.minecraft();
        switch (to) {
            case LOGIN -> {
                connectionJoins = 0;
                ServerSoftware.resetAll();
                done(connectStep, "Connected" + (link != null && link.proxy() != null ? " through " + link.proxy() : ""));
                loginStep = add(Kind.ACTIVE, "Logging in as " + b.name(), 0);
            }
            case CONFIGURATION -> {
                if (from == BotPhase.LOGIN) {
                    done(loginStep, "Logged in as " + b.name());
                    joinStep = add(Kind.ACTIVE, "Joining the world", 0);
                }
            }
            case PLAY -> {
                ResourcePackInfo.playing(conn);
                beforeLogin = true;
                commands = new CommandDispatcher<>();
                synchronized (tab) {
                    tab.clear();
                }
                allNames = List.of();
                listedNames = List.of();
            }
            default -> {
            }
        }
    }

    @Override
    public void onPacket(BotClient b, BotPhase phase, Packet<?> packet) {
        if (!feeding || packet instanceof ClientboundBundlePacket) return;
        Connection c = conn;
        try {
            AnticheatDetect.COLLECTOR.observe(packet);
            Session.observe(packet);
            ServerSoftware.observe(packet);
            CookieObserver.observe(packet, c);
        } catch (Throwable t) {
            LOG.warn("[Hontun] Scout detector failed on {}", packet.type(), t);
        }
        try {
            switch (phase) {
                case LOGIN -> login(packet, c);
                case CONFIGURATION -> configuration(packet, c);
                case PLAY -> play(b, packet, c);
                default -> {
                }
            }
        } catch (Throwable t) {
            LOG.warn("[Hontun] Scout failed to feed {}", packet.type(), t);
        }
    }

    private void login(Packet<?> packet, Connection c) {
        if (packet instanceof ClientboundLoginFinishedPacket) {
            ServerSoftware.resetConfig();
            Session.switched();
            VersionKeeper.clear();
            ResourcePackInfo.configuring(c);
        }
    }

    private void configuration(Packet<?> packet, Connection c) {
        if (common(packet, c, ResourcePackInfo.Phase.CONFIGURATION)) return;
        if (packet instanceof ClientboundRegistryDataPacket registry) {
            ServerSoftware.onRegistry(registry);
        } else if (packet instanceof ClientboundSelectKnownPacks known) {
            VersionKeeper.gotPacket(known);
        }
    }

    private boolean common(Packet<?> packet, Connection c, ResourcePackInfo.Phase phase) {
        if (packet instanceof ClientboundKeepAlivePacket keepAlive) {
            ServerSoftware.onKeepAlive(keepAlive.getId());
        } else if (packet instanceof ClientboundResourcePackPushPacket push) {
            ResourcePackInfo.got(push);
            ResourcePackInfo.arrived(push);
            touch();
            later(() -> ResourcePackInfo.pushed(push, phase, c));
        } else if (packet instanceof ClientboundResourcePackPopPacket pop) {
            Optional<UUID> id = pop.id();
            later(() -> ResourcePackInfo.popped(id, c));
        } else if (packet instanceof ClientboundTransferPacket transfer) {
            String host = transfer.host();
            int port = transfer.port();
            waitMain(() -> HopTracker.transfer(host, port, data));
        } else {
            return false;
        }
        return true;
    }

    private void play(BotClient b, Packet<?> packet, Connection c) {
        if (common(packet, c, ResourcePackInfo.Phase.PLAY)) return;
        switch (packet) {
            case ClientboundLoginPacket login -> joined(login, c);
            case ClientboundRespawnPacket respawn -> later(ServerSoftware::onPositionApplied);
            case ClientboundPlayerPositionPacket position -> later(ServerSoftware::onPositionApplied);
            case ClientboundCommandsPacket tree -> commands(b, tree);
            case ClientboundChunkBatchStartPacket start -> ServerSoftware.onChunkBatch();
            case ClientboundLevelChunkWithLightPacket chunk -> ServerSoftware.onChunk();
            case ClientboundTabListPacket list -> {
                ResourcePackInfo.tabArrived(list);
                if (beforeLogin) later(() -> ResourcePackInfo.tabList(c, list));
            }
            case ClientboundStartConfigurationPacket start -> {
                joinStep = add(Kind.ACTIVE, "Moving to another server", 0);
                waitMain(() -> HopTracker.configurationStart(c));
                ServerSoftware.resetConfig();
                Session.switched();
                VersionKeeper.clear();
                ResourcePackInfo.configuring(c);
            }
            case ClientboundPlayerInfoUpdatePacket info -> playerInfo(info);
            case ClientboundPlayerInfoRemovePacket remove -> playerRemove(remove);
            case ClientboundCommandSuggestionsPacket suggestions -> {
                target.pace().answered();
                PluginScanner.INSTANCE.suggestions(target, suggestions);
                PlayerRoster.INSTANCE.suggestions(target, suggestions);
            }
            default -> {
            }
        }
    }

    private void joined(ClientboundLoginPacket login, Connection c) {
        WorldInfo.gotLogin(login);
        beforeLogin = false;
        connectionJoins++;
        joins++;
        lastJoinAt = System.currentTimeMillis();
        touch();
        boolean transferred = connectionJoins == 1 && bot.transfers() > 0;
        int js = joinStep;
        joinStep = 0;
        later(() -> {
            HopTracker.login(login, c, data, true);
            ResourcePackInfo.joined(c);
            ServerSoftware.onPositionApplied();
            visitStarted = true;
            visitConn = c;
            HopTracker.Hop hop = HopTracker.current();
            int n = hop == null ? 0 : hop.number();
            if (n == 1) visitAt = hop.at();
            String text = n <= 1 ? (transferred ? "Joined " + SERVER + " after the transfer" : "Joined " + SERVER) : "Moved to " + SERVER;
            if (js != 0) updateHop(js, text, visitAt, Math.max(1, n));
            else add(Kind.DONE, text, visitAt, Math.max(1, n));
            AntibotVerifier av = antibotVerifier;
            if (av != null && av.isLimbo()) add(Kind.NOTE, av.limboLabel() + " detected", 0);
        });
    }

    private void commands(BotClient b, ClientboundCommandsPacket tree) {
        RegistryAccess regs = b.registries();
        if (regs == null) return;
        try {
            RootCommandNode<Object> root = tree.getRoot(CommandBuildContext.simple(regs, FeatureFlags.REGISTRY.allFlags()), NODES);
            CommandDispatcher<Object> dispatcher = new CommandDispatcher<>(root);
            commands = dispatcher;
            later(() -> ServerSoftware.onCommands(dispatcher));
        } catch (Throwable t) {
            LOG.warn("[Hontun] Scout could not read the command tree: {}", t.toString());
        }
    }

    private void playerInfo(ClientboundPlayerInfoUpdatePacket info) {
        boolean listed = info.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.UPDATE_LISTED);
        if (info.newEntries().isEmpty() && !listed) return;
        boolean changed = false;
        synchronized (tab) {
            for (ClientboundPlayerInfoUpdatePacket.Entry e : info.newEntries()) {
                if (tab.containsKey(e.profileId())) continue;
                String name = e.profile() == null ? null : e.profile().name();
                if (tab.size() >= TAB_CAP) {
                    Oversize.item(OVERSIZE_TAB, name == null ? String.valueOf(e.profileId()) : name);
                    continue;
                }
                tab.put(e.profileId(), new Tab(name));
                changed = true;
            }
            if (listed) {
                for (ClientboundPlayerInfoUpdatePacket.Entry e : info.entries()) {
                    Tab t = tab.get(e.profileId());
                    if (t != null && t.listed != e.listed()) {
                        t.listed = e.listed();
                        changed = true;
                    }
                }
            }
            if (changed) names();
        }
    }

    private void playerRemove(ClientboundPlayerInfoRemovePacket remove) {
        synchronized (tab) {
            boolean changed = false;
            for (UUID id : remove.profileIds()) changed |= tab.remove(id) != null;
            if (changed) names();
        }
    }

    private void names() {
        List<String> all = new ArrayList<>(tab.size()), shown = new ArrayList<>();
        for (Tab t : tab.values()) {
            if (t.name == null) continue;
            all.add(t.name);
            if (t.listed) shown.add(t.name);
        }
        allNames = List.copyOf(all);
        listedNames = List.copyOf(shown);
    }

    @Override
    public void onEvent(BotClient b, BotEvent event, String detail) {
        if (!feeding) return;
        switch (event) {
            case RESOURCE_PACK_ANSWER -> packAnswer(detail);
            case TRANSFER -> {
                touch();
                CookieObserver.connecting(data.ip);
                add(Kind.NOTE, "Transferred to " + detail, 0);
                connectStep = add(Kind.ACTIVE, "Connecting to " + detail, 0);
                AntibotVerifier av = antibotVerifier;
                if (av != null && av.isLimbo()) {
                    hintFromSoftwareDetection(av);
                    add(Kind.NOTE, av.limboLabel() + " verification passed", 0);
                }
            }
            case RECONFIGURATION, JOINED, PLAYER_LOADED, RESPAWNED -> touch();
            default -> {
            }
        }
    }

    private void hintFromSoftwareDetection(AntibotVerifier av) {
        if (av.detectedSystem() != null) return;
        try {
            ServerSoftware.Result r = ServerSoftware.detect();
            if (r != null && r.software() != null) {
                String sw = r.software().toLowerCase(java.util.Locale.ROOT);
                if (sw.contains("veloflame")) av.hintSystem("VeloFlame");
                else if (sw.contains("nullcordx")) av.hintSystem("NullCordX");
                else if (sw.contains("sonar")) av.hintSystem("Sonar");
            }
        } catch (Throwable ignored) {
        }
    }

    private void packAnswer(String detail) {
        if (detail == null) return;
        int sp = detail.indexOf(' ');
        if (sp <= 0) return;
        String action = detail.substring(0, sp);
        UUID id;
        try {
            id = UUID.fromString(detail.substring(sp + 1).strip());
        } catch (IllegalArgumentException e) {
            return;
        }
        PackLoadFeedback.FinalResult r = switch (action) {
            case "SUCCESSFULLY_LOADED" -> PackLoadFeedback.FinalResult.APPLIED;
            case "DECLINED" -> PackLoadFeedback.FinalResult.DECLINED;
            case "DISCARDED" -> PackLoadFeedback.FinalResult.DISCARDED;
            default -> null;
        };
        if (r != null) later(() -> ResourcePackInfo.result(id, r));
    }

    @Override
    public void onTick(BotClient b) {
        if (!feeding || finishing) return;
        long now = System.currentTimeMillis();
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() != null || mc.getSingleplayerServer() != null) {
            request(State.STOPPED, "Stopped: the client joined a world");
            return;
        }
        if (now - startedAt > HARD_MS) {
            request(State.DONE, "Stopped after " + HARD_MS / 60_000L + " min, the time limit");
            return;
        }
        if (now - lastUsefulAt > maxTimeMs && !scanning()) {
            request(joins > 0 ? State.DONE : State.FAILED, joins > 0 ? "Done, nothing new for " + maxTimeMs / 1000L + " s" : "Nothing happened for " + maxTimeMs / 1000L + " s");
            return;
        }
        if (b.phase() != BotPhase.PLAY || !b.playerLoaded() || joins == 0 || held()) return;
        long sinceJoin = now - lastJoinAt;
        if (scanStage == 4 && scanJoin != joins && scanRounds < RESCANS && sinceJoin >= SETTLE_MS) {
            scanStage = 0;
            int w = watchStep;
            watchStep = 0;
            if (w != 0) update(w, Kind.DONE, "Watched the server");
        }
        switch (scanStage) {
            case 0 -> {
                if (sinceJoin < SETTLE_MS) return;
                scanStage = 1;
                scanJoin = joins;
                scanRounds++;
                stageAt = now;
                stageStarted = false;
                if (scanPlugins || scanBypass || scanQuery) later(this::startPlugins);
                else stageStarted = true;
            }
            case 1 -> {
                if (!stageStarted && now - stageAt < SCAN_LIMIT_MS) return;
                if (PluginScanner.INSTANCE.running() && now - stageAt < SCAN_LIMIT_MS) return;
                if (now - stageAt < SCAN_GAP_MS) return;
                if (scanPlugins || scanBypass || scanQuery) later(this::pluginsDone);
                scanStage = 2;
                stageAt = now;
            }
            case 2 -> {
                if (now - stageAt < SCAN_GAP_MS) return;
                scanStage = 3;
                stageAt = now;
                stageStarted = false;
                if (scanRoster) later(this::startRoster);
                else stageStarted = true;
            }
            case 3 -> {
                if (!stageStarted && now - stageAt < SCAN_LIMIT_MS) return;
                if (PlayerRoster.INSTANCE.running() && now - stageAt < SCAN_LIMIT_MS) return;
                if (now - stageAt < SCAN_GAP_MS) return;
                if (scanRoster) later(this::rosterDone);
                scanStage = 4;
                scansDoneAt = now;
                watchStep = add(Kind.ACTIVE, "Watching for the anticheat and changes", 0);
            }
            case 4 -> {
                if (sinceJoin < MIN_STAY_MS || now - scansDoneAt < AFTER_SCAN_MS) return;
                scanStage = 5;
                request(State.DONE, null);
            }
            default -> {
            }
        }
    }

    private boolean scanning() {
        return scanStage == 1 || scanStage == 3;
    }

    private void startPlugins() {
        if (finished) return;
        boolean plugins = scanPlugins;
        scanStep = add(Kind.ACTIVE, plugins ? "Scanning plugins" + (scanBypass ? " and the plugin hider bypass" : "") : scanBypass ? "Trying the plugin hider bypass" : "Asking the server over Query", 0);
        boolean started = PluginScanner.INSTANCE.run(target, plugins, plugins, scanBypass, false, scanQuery);
        stageStarted = true;
        if (!started) failed(scanStep, "The plugin scan could not start");
    }

    private void pluginsDone() {
        if (finished || scanStep == 0) return;
        PluginScanner ps = PluginScanner.INSTANCE;
        if (ps.target() != target) {
            failed(scanStep, "The plugin scan was interrupted");
            return;
        }
        List<String> found = ps.results();
        String by = ps.sources().isEmpty() ? "" : " (" + String.join(", ", new java.util.TreeSet<>(ps.sources())) + ")";
        if (scanPlugins || scanBypass) done(scanStep, found.isEmpty() ? "No plugins found" : "Plugins: " + found.size() + " found" + by);
        else done(scanStep, "Query asked");
        ServerQuery.Result q = ps.query();
        if (scanQuery && q != null) note("Query: " + PluginScanner.queryLine(q));
        hintFromPlugins(found);
    }

    private void hintFromPlugins(List<String> plugins) {
        AntibotVerifier av = antibotVerifier;
        if (av == null || !av.isLimbo() || av.detectedSystem() != null) return;
        for (String p : plugins) {
            String lower = p.toLowerCase(java.util.Locale.ROOT);
            if (lower.contains("nantibot") || lower.contains("n-antibot") || lower.contains("nanti")) {
                av.hintSystem("nAntiBot");
                return;
            }
            if (lower.contains("botsentry")) {
                av.hintSystem("BotSentry");
                return;
            }
        }
    }

    private void startRoster() {
        if (finished) return;
        rosterStep = add(Kind.ACTIVE, "Probing the player roster", 0);
        boolean started = PlayerRoster.INSTANCE.run(target);
        stageStarted = true;
        if (!started) failed(rosterStep, "The roster probe could not start");
    }

    private void rosterDone() {
        if (finished || rosterStep == 0) return;
        PlayerRoster r = PlayerRoster.INSTANCE;
        if (r.target() != target || !r.finished()) {
            failed(rosterStep, "The roster probe was interrupted");
            return;
        }
        int all = r.found().size(), hidden = r.hidden().size();
        done(rosterStep, all == 0 ? "Roster: no names suggested" : "Roster: " + all + (all == 1 ? " name" : " names") + (hidden > 0 ? ", " + hidden + " not in the tab list" : ", all in the tab list"));
    }

    @Override
    public void onClosed(BotClient b, BotDisconnect reason) {
        if (finished || b != bot) return;
        later(() -> closed(reason));
    }

    private void closed(BotDisconnect d) {
        if (finished) return;
        if (finishing && d.kind() == BotDisconnect.Kind.STOPPED) return;
        ScoutReason reason = ScoutReason.of(d, data);
        if (reason.clear()) {
            why = reason.kind();
            String said = d.text() == null ? "" : d.text().strip();
            failActive();
            if (d.kind() == BotDisconnect.Kind.KICKED && !said.isEmpty()) add(Kind.NOTE, "Kicked: " + said, 0);
            finish(State.FAILED, reason.text());
            return;
        }
        if (d.kind() == BotDisconnect.Kind.KICKED && reconnectAttempts < MAX_RECONNECTS && !isBanKick(d)) {
            reconnectAttempts++;
            String msg = d.text() == null ? "" : d.text().strip();
            failActive();
            add(Kind.NOTE, "Kicked, reconnecting (" + reconnectAttempts + "/" + MAX_RECONNECTS + ")" + (msg.isEmpty() ? "" : ": " + msg), 0);
            if (msg.length() > 100) msg = msg.substring(0, 100) + "…";
            LOG.info("[Hontun] Kicked: {}, reconnect {}/{}", msg, reconnectAttempts, MAX_RECONNECTS);
            hintSystemFromKick(d);
            scheduleReconnect();
            return;
        }
        String why = describe(d);
        State s = joins > 0 && d.kind() == BotDisconnect.Kind.STOPPED ? State.STOPPED : State.FAILED;
        finish(s, why);
    }

    private String describe(BotDisconnect d) {
        String text = d.text() == null ? "" : d.text().strip();
        return switch (d.kind()) {
            case STOPPED -> "Stopped";
            case KICKED -> "Kicked: " + text;
            case LOST -> prefixed("Connection lost", text);
            case TIMEOUT -> "Timed out";
            case JOIN_TIMEOUT -> "The server did not let the bot in within " + settings.joinTimeout.get() + " s";
            case RESOLVE_FAILED -> "Could not resolve the address";
            case CONNECT_FAILED -> prefixed("Could not connect", text);
            case PROXY_FAILED -> prefixed("The proxy failed", text);
            case ONLINE_MODE -> "Online mode, only real accounts can join";
            case AUTH_FAILED -> prefixed("Session login failed", text);
            case TRANSFERRED -> text.isEmpty() ? "Transferred, not followed" : text;
            case PROTOCOL_ERROR -> "Protocol error" + (text.isEmpty() ? "" : ": " + text);
        };
    }

    private static String prefixed(String head, String text) {
        if (text.isEmpty()) return head;
        return text.regionMatches(true, 0, head, 0, head.length()) ? text : head + ": " + text;
    }

    private static boolean isBanKick(BotDisconnect d) {
        String t = d.text();
        if (t == null || t.isBlank()) return false;
        String lower = t.toLowerCase(Locale.ROOT);
        return lower.contains("banned") || lower.contains("blacklisted") || lower.contains("permanent");
    }

    private void hintSystemFromKick(BotDisconnect d) {
        AntibotVerifier av = antibotVerifier;
        if (av == null || av.detectedSystem() != null) return;
        String t = d.text();
        if (t == null) return;
        String lower = t.toLowerCase(Locale.ROOT);
        if (lower.contains("botsentry")) av.hintSystem("BotSentry");
    }

    private void closeVisit() {
        if (!visitStarted || !HopTracker.visiting(visitConn)) return;
        SnapshotCollector.sampleNow();
        HopTracker.disconnect();
    }

    private void scheduleReconnect() {
        closeVisit();
        BotClient old = bot;
        if (old != null) {
            old.unobserve(this);
            old.stop();
        }
        AntibotVerifier av = antibotVerifier;
        if (av != null) av.detach();
        BotThreads.schedule(() -> later(this::reconnect), RECONNECT_DELAY_MS, TimeUnit.MILLISECONDS);
    }

    private void reconnect() {
        if (finished || finishing) return;
        BotClient newBot;
        try {
            newBot = client(settings, data.ip, viewDistance, mine);
        } catch (Throwable t) {
            finish(State.FAILED, "Reconnect failed: " + (t.getMessage() == null ? t.toString() : t.getMessage()));
            return;
        }
        bot = newBot;
        HopTracker.connecting();
        CookieObserver.connecting(data.ip);
        connectStep = add(Kind.ACTIVE, "Reconnecting to " + data.ip, 0);
        newBot.observe(this);
        AntibotVerifier av = antibotVerifier;
        if (av != null) av.attach(newBot);
        hooks();
        newBot.start();
    }

    private void request(State s, String why) {
        if (finishing) return;
        finishing = true;
        later(() -> finish(s, why));
    }

    void finish(State s, String why) {
        finish(s, why, true);
    }

    private void finish(State s, String why, boolean clean) {
        if (finished) return;
        finishing = true;
        feeding = false;
        finished = true;
        CookieObserver.transferEnded();
        try {
            if (clean) closeVisit();
        } catch (Throwable t) {
            LOG.warn("[Hontun] Scout could not close the visit", t);
        }
        AntibotVerifier av = antibotVerifier;
        if (av != null) av.detach();
        if (bot != null) bot.stop();
        if (clean) resetAfter();
        else ScanTarget.release(target);
        long now = System.currentTimeMillis();
        synchronized (this) {
            for (int i = 0; i < steps.size(); i++) {
                Step st = steps.get(i);
                if (st.kind() == Kind.ACTIVE) {
                    boolean watch = st.id() == watchStep && s == State.DONE;
                    Kind k = watch ? Kind.DONE : s == State.FAILED ? Kind.FAILED : Kind.NOTE;
                    String t = watch ? "Watched the server" : s == State.FAILED ? st.text() : st.text() + ", not finished";
                    steps.set(i, new Step(st.id(), k, t, st.visit(), st.hop(), watch ? now : st.at()));
                }
            }
            state = s;
            endedAt = now;
            String took = Math.max(1L, (now - startedAt + 500L) / 1000L) + " s";
            result = switch (s) {
                case DONE -> why == null ? "Done in " + took : why;
                case FAILED -> "Failed: " + (why == null ? "unknown reason" : why);
                case STOPPED -> why == null ? "Stopped" : why;
                case RUNNING -> "";
            };
            addLocked(s == State.FAILED ? Kind.FAILED : s == State.DONE ? Kind.DONE : Kind.NOTE, result, 0, 0);
        }
    }

    private void resetBefore() {
        HopTracker.connecting();
        ChannelFetcher.forget();
        ResourcePackInfo.clear();
        AnticheatDetect.COLLECTOR.reset();
        ServerSoftware.resetAll();
        CookieObserver.connecting(data.ip);
        PluginScanner.INSTANCE.reset(target);
        PlayerRoster.INSTANCE.reset(target);
    }

    private void resetAfter() {
        try {
            ServerSoftware.resetAll();
            ChannelFetcher.forget();
            ResourcePackInfo.clear();
            AnticheatDetect.COLLECTOR.reset();
            PluginScanner.INSTANCE.reset(target);
            PlayerRoster.INSTANCE.reset(target);
        } catch (Throwable t) {
            LOG.warn("[Hontun] Scout could not reset the detectors", t);
        } finally {
            ScanTarget.release(target);
        }
    }

    private void later(Runnable r) {
        Minecraft.getInstance().execute(() -> {
            if (finished) return;
            try {
                r.run();
            } catch (Throwable t) {
                LOG.warn("[Hontun] Scout task failed", t);
            }
        });
    }

    private void waitMain(Runnable r) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.isSameThread()) {
            if (!finished) r.run();
            return;
        }
        CompletableFuture<Void> done = new CompletableFuture<>();
        mc.execute(() -> {
            try {
                if (!finished) r.run();
            } catch (Throwable t) {
                LOG.warn("[Hontun] Scout task failed", t);
            } finally {
                done.complete(null);
            }
        });
        try {
            done.get(WAIT_MS, TimeUnit.MILLISECONDS);
        } catch (Exception ignored) {
        }
    }

    private int add(Kind kind, String text, int hop) {
        return add(kind, text, 0L, hop);
    }

    private int add(Kind kind, String text, long visit, int hop) {
        synchronized (this) {
            return addLocked(kind, text, visit, hop);
        }
    }

    private int addLocked(Kind kind, String text, long visit, int hop) {
        int id = nextStep++;
        if (steps.size() >= STEP_CAP) {
            int drop = 0;
            for (int i = 0; i < steps.size(); i++) {
                if (steps.get(i).kind() != Kind.ACTIVE) {
                    drop = i;
                    break;
                }
            }
            steps.remove(drop);
        }
        steps.add(new Step(id, kind, text, visit, hop, System.currentTimeMillis()));
        publish();
        return id;
    }

    private void update(int id, Kind kind, String text) {
        if (id == 0) return;
        synchronized (this) {
            for (int i = 0; i < steps.size(); i++) {
                Step st = steps.get(i);
                if (st.id() != id) continue;
                long at = st.kind() == Kind.ACTIVE && kind != Kind.ACTIVE ? System.currentTimeMillis() : st.at();
                steps.set(i, new Step(id, kind, text == null ? st.text() : text, st.visit(), st.hop(), at));
                publish();
                return;
            }
        }
    }

    private void failActive() {
        synchronized (this) {
            boolean changed = false;
            for (int i = 0; i < steps.size(); i++) {
                Step st = steps.get(i);
                if (st.kind() != Kind.ACTIVE || st.id() == watchStep) continue;
                steps.set(i, new Step(st.id(), Kind.FAILED, st.text(), st.visit(), st.hop(), System.currentTimeMillis()));
                changed = true;
            }
            if (changed) publish();
        }
    }

    private void updateHop(int id, String text, long visit, int hop) {
        synchronized (this) {
            for (int i = 0; i < steps.size(); i++) {
                Step st = steps.get(i);
                if (st.id() != id) continue;
                steps.set(i, new Step(id, Kind.DONE, text, visit, hop, System.currentTimeMillis()));
                publish();
                return;
            }
        }
    }

    private void publish() {
        String name = bot == null ? "" : bot.name();
        view = new View(address, name == null ? "" : name, state, startedAt, endedAt, List.copyOf(steps), result, why);
        VERSION.incrementAndGet();
    }

    private static final class Tab {
        final String name;
        boolean listed;

        Tab(String name) {
            this.name = name;
        }
    }

    private final class Target extends ScanTarget {
        @Override
        public boolean live() {
            return !finished && bot != null && bot.phase() == BotPhase.PLAY;
        }

        @Override
        public boolean send(Packet<?> packet) {
            if (!live() || !bot.send(packet)) return false;
            pace().sent(packet);
            return true;
        }

        @Override
        public CommandDispatcher<?> commands() {
            return commands;
        }

        @Override
        public List<String> players(boolean listedOnly) {
            return listedOnly ? listedNames : allNames;
        }

        @Override
        public String selfName() {
            return bot == null ? "" : bot.name();
        }

        @Override
        public InetSocketAddress remote() {
            BotClient.Link l = bot == null ? null : bot.link();
            InetSocketAddress a = l == null ? null : l.target();
            return a != null && a.getAddress() != null ? a : null;
        }

        @Override
        public ServerData server() {
            return data;
        }

        @Override
        public String brand() {
            return bot == null ? null : bot.serverBrand();
        }

        @Override
        public boolean chat() {
            return false;
        }

        @Override
        public boolean positioned() {
            return bot != null && bot.position() != BotPosition.UNKNOWN;
        }

        @Override
        public double x() {
            return bot == null ? 0.0 : bot.position().x();
        }

        @Override
        public double z() {
            return bot == null ? 0.0 : bot.position().z();
        }

        @Override
        public int viewDistance() {
            return viewDistance;
        }

        @Override
        public String toString() {
            return "Scout[" + address.toLowerCase(Locale.ROOT) + "]";
        }
    }
}
