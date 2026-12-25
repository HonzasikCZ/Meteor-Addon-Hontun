package cz.honzasik.hontun.bot;

import com.mojang.authlib.GameProfile;
import com.mojang.authlib.exceptions.AuthenticationException;
import com.mojang.logging.LogUtils;
import cz.honzasik.hontun.serverlog.LogModel;
import cz.honzasik.hontun.utils.ProtocolGuard;
import io.netty.bootstrap.Bootstrap;
import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOption;
import io.netty.channel.EventLoop;
import net.minecraft.client.ClientBrandRetriever;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ChunkBatchSizeCalculator;
import net.minecraft.client.multiplayer.ClientRegistryLayer;
import net.minecraft.client.multiplayer.KnownPacksManager;
import net.minecraft.client.multiplayer.RegistryDataCollector;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.LastSeenMessagesTracker;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ClientboundDisconnectPacket;
import net.minecraft.network.protocol.common.ClientboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ClientboundPingPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPopPacket;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ClientboundStoreCookiePacket;
import net.minecraft.network.protocol.common.ClientboundTransferPacket;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.common.ServerboundClientInformationPacket;
import net.minecraft.network.protocol.common.ServerboundCustomPayloadPacket;
import net.minecraft.network.protocol.common.ServerboundKeepAlivePacket;
import net.minecraft.network.protocol.common.ServerboundPongPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.common.custom.BrandPayload;
import net.minecraft.network.protocol.configuration.ClientConfigurationPacketListener;
import net.minecraft.network.protocol.configuration.ClientboundCodeOfConductPacket;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.network.protocol.configuration.ClientboundSelectKnownPacks;
import net.minecraft.network.protocol.configuration.ConfigurationProtocols;
import net.minecraft.network.protocol.configuration.ServerboundAcceptCodeOfConductPacket;
import net.minecraft.network.protocol.configuration.ServerboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ServerboundSelectKnownPacks;
import net.minecraft.network.protocol.cookie.ClientboundCookieRequestPacket;
import net.minecraft.network.protocol.cookie.ServerboundCookieResponsePacket;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.network.protocol.game.ClientboundBundlePacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchFinishedPacket;
import net.minecraft.network.protocol.game.ClientboundChunkBatchStartPacket;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerPositionPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerRotationPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.network.protocol.game.ServerboundChatAckPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChunkBatchReceivedPacket;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.network.protocol.game.ServerboundClientTickEndPacket;
import net.minecraft.network.protocol.game.ServerboundConfigurationAcknowledgedPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.network.protocol.login.ClientLoginPacketListener;
import net.minecraft.network.protocol.login.ClientboundCustomQueryPacket;
import net.minecraft.network.protocol.login.ClientboundHelloPacket;
import net.minecraft.network.protocol.login.ClientboundLoginCompressionPacket;
import net.minecraft.network.protocol.login.ClientboundLoginDisconnectPacket;
import net.minecraft.network.protocol.login.ClientboundLoginFinishedPacket;
import net.minecraft.network.protocol.login.LoginProtocols;
import net.minecraft.network.protocol.login.ServerboundCustomQueryAnswerPacket;
import net.minecraft.network.protocol.login.ServerboundHelloPacket;
import net.minecraft.network.protocol.login.ServerboundKeyPacket;
import net.minecraft.network.protocol.login.ServerboundLoginAcknowledgedPacket;
import net.minecraft.network.protocol.login.custom.CustomQueryAnswerPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.util.Crypt;
import net.minecraft.world.BossEvent;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import java.math.BigInteger;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.security.PublicKey;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

public final class BotClient {
    private static final Logger LOG = LogUtils.getLogger();
    private static final AtomicInteger IDS = new AtomicInteger();
    private static final int COOKIE_CAP = 64;
    private static final int PACK_STEP_CAP = 64;
    private static final int LINE_CAP = 256;
    private static final int OBSERVER_ERRORS = 8;
    private static final long LOAD_WAIT = TimeUnit.SECONDS.toNanos(5);
    private static final long LOAD_DELAY = TimeUnit.MILLISECONDS.toNanos(500);
    private static final long RESPAWN_DELAY = TimeUnit.MILLISECONDS.toNanos(1000);
    private static final long RESPAWN_RETRY = TimeUnit.SECONDS.toNanos(3);
    private static final int LOAD_NONE = 0;
    private static final int LOAD_WAIT_SERVER = 1;
    private static final int LOAD_WAIT_CHUNK = 2;
    private static final int LOAD_READY = 3;
    private static final int LOAD_DONE = 4;
    private static final BotObserver[] NO_OBSERVERS = new BotObserver[0];
    private static final int NAME_CAP = 256;
    private static final Map<String, String> NAMES = new ConcurrentHashMap<>();
    private static final GameProtocols.Context PLAY_CONTEXT = new GameProtocols.Context() {
        public boolean hasInfiniteMaterials() {
            return true;
        }

        public boolean canUseCommandBlocks() {
            return true;
        }
    };

    private final int id = IDS.incrementAndGet();
    private final Options options;
    private final EventLoop loop;
    private final CompletableFuture<BotDisconnect> closedFuture = new CompletableFuture<>();
    private final AtomicBoolean started = new AtomicBoolean();
    private final AtomicBoolean tickQueued = new AtomicBoolean();
    private final AtomicBoolean drainQueued = new AtomicBoolean();
    private final Runnable tickTask = this::tick;
    private final Runnable drainTask = this::drainNow;
    private final ConcurrentLinkedQueue<Packet<?>> outbox = new ConcurrentLinkedQueue<>();
    private final AtomicInteger outboxSize = new AtomicInteger();
    private final ConcurrentLinkedQueue<Line> lines = new ConcurrentLinkedQueue<>();
    private final AtomicInteger linesSize = new AtomicInteger();
    private final ArrayDeque<PackStep> packSteps = new ArrayDeque<>();
    private final Pose pose = new Pose();
    private final Object observerLock = new Object();
    private final ClientboundBossEventPacket.Handler bossTexts = new ClientboundBossEventPacket.Handler() {
        @Override
        public void add(UUID id, Component name, float progress, BossEvent.BossBarColor color, BossEvent.BossBarOverlay overlay, boolean darken, boolean music, boolean fog) {
            text(BotText.Kind.BOSSBAR, name, id);
        }

        @Override
        public void updateName(UUID id, Component name) {
            text(BotText.Kind.BOSSBAR, name, id);
        }
    };

    private volatile BotObserver[] observers = NO_OBSERVERS;
    private volatile BotPhase phase = BotPhase.IDLE;
    private volatile boolean closed;
    private volatile BotDisconnect closeReason;
    private volatile BotConnection connection;
    private volatile String address;
    private volatile String host;
    private volatile int port;
    private volatile String serverBrand;
    private volatile int entityId = -1;
    private volatile GameProfile profile;
    private volatile BotPosition position = BotPosition.UNKNOWN;
    private volatile BotMovement movement;
    private volatile java.util.function.BooleanSupplier leanGate;
    private volatile RegistryAccess.Frozen playRegistries;
    private volatile Map<Identifier, byte[]> cookies = Map.of();
    private volatile Function<ClientboundCustomQueryPacket, CustomQueryAnswerPayload> queryResponder;
    private volatile int configurations;
    private volatile int joins;
    private volatile int transfers;
    private volatile boolean playerLoaded;
    private volatile long packetsReceived;
    private volatile long packetsSent;
    private volatile long startedAt;
    private volatile long joinedAt;

    private int generation;
    private long deadline;
    private long ticks;
    private RegistryDataCollector collector;
    private RegistryAccess.Frozen baseRegistries;
    private long registryElements;
    private KnownPacksManager knownPacks;
    private LastSeenMessagesTracker lastSeen = new LastSeenMessagesTracker(20);
    private ChunkBatchSizeCalculator chunkBatch = new ChunkBatchSizeCalculator();
    private boolean joined;
    private int loadStage;
    private boolean chunksSeen;
    private long loadAt;
    private boolean dead;
    private boolean immediateRespawn;
    private long respawnAt;
    private long nextLineAt;
    private double tokens;
    private long tokensAt;
    private int observerErrors;

    public BotClient(Options options) {
        this.options = Objects.requireNonNull(options, "options");
        this.loop = BotThreads.nextLoop();
        this.address = LogModel.normalise(options.address);
    }

    public static BotClient create(Options options) {
        return new BotClient(options);
    }

    public int id() {
        return id;
    }

    public Options options() {
        return options;
    }

    public BotClient observe(BotObserver observer) {
        if (observer == null) return this;
        synchronized (observerLock) {
            BotObserver[] cur = observers;
            for (BotObserver o : cur) if (o == observer) return this;
            BotObserver[] next = java.util.Arrays.copyOf(cur, cur.length + 1);
            next[cur.length] = observer;
            observers = next;
        }
        return this;
    }

    public void unobserve(BotObserver observer) {
        synchronized (observerLock) {
            BotObserver[] cur = observers;
            List<BotObserver> keep = new ArrayList<>(cur.length);
            for (BotObserver o : cur) if (o != observer) keep.add(o);
            observers = keep.isEmpty() ? NO_OBSERVERS : keep.toArray(NO_OBSERVERS);
        }
    }

    public BotClient queryResponder(Function<ClientboundCustomQueryPacket, CustomQueryAnswerPayload> responder) {
        this.queryResponder = responder;
        return this;
    }

    public BotClient movement(BotMovement movement) {
        this.movement = movement;
        return this;
    }

    public BotMovement movement() {
        return movement;
    }

    public BotClient start() {
        if (!started.compareAndSet(false, true)) return this;
        startedAt = System.currentTimeMillis();
        BotThreads.register(this);
        String raw = options.address == null ? "" : options.address.strip();
        ServerAddress parsed = ServerAddress.isValidAddress(raw) ? ServerAddress.parseString(raw) : null;
        execute(() -> {
            if (closed) return;
            if (parsed == null || parsed.getHost().isBlank()) {
                finish(BotDisconnect.of(BotDisconnect.Kind.RESOLVE_FAILED, "Invalid server address", null));
                return;
            }
            begin(parsed.getHost(), parsed.getPort(), false);
        });
        return this;
    }

    public void stop() {
        stop(Component.translatable("multiplayer.status.quitting"));
    }

    public void stop(String reason) {
        stop(Component.literal(reason == null ? "Stopped" : reason));
    }

    public void stop(Component reason) {
        BotDisconnect d = BotDisconnect.of(BotDisconnect.Kind.STOPPED, reason, null);
        if (started.compareAndSet(false, true)) {
            BotThreads.register(this);
            execute(() -> finish(d));
            return;
        }
        execute(() -> fail(d));
    }

    public boolean send(Packet<?> packet) {
        if (packet == null || closed) return false;
        if (outboxSize.incrementAndGet() > options.packetQueue) {
            outboxSize.decrementAndGet();
            return false;
        }
        outbox.add(packet);
        if (drainQueued.compareAndSet(false, true)) {
            try {
                loop.execute(drainTask);
            } catch (RejectedExecutionException e) {
                drainQueued.set(false);
            }
        }
        return true;
    }

    public boolean chat(String message) {
        return line(false, message);
    }

    public boolean command(String command) {
        if (command == null) return false;
        String s = command.strip();
        if (s.startsWith("/")) s = s.substring(1);
        return line(true, s);
    }

    public int pendingLines() {
        return linesSize.get();
    }

    public int pendingPackets() {
        return outboxSize.get();
    }

    public void clearPendingLines() {
        Line l;
        while ((l = lines.poll()) != null) linesSize.decrementAndGet();
    }

    public void execute(Runnable task) {
        try {
            loop.execute(task);
        } catch (RejectedExecutionException e) {
            LOG.warn("[Hontun] Bot {} could not schedule a task: {}", id, e.toString());
        }
    }

    public boolean inBotThread() {
        return loop.inEventLoop();
    }

    public BotPhase phase() {
        return phase;
    }

    public boolean started() {
        return started.get();
    }

    public boolean running() {
        return started.get() && !closed;
    }

    public boolean closed() {
        return closed;
    }

    public BotDisconnect closeReason() {
        return closeReason;
    }

    public CompletableFuture<BotDisconnect> closedFuture() {
        return closedFuture;
    }

    public String name() {
        return options.name;
    }

    public UUID uuid() {
        return options.uuid;
    }

    public boolean online() {
        return options.online;
    }

    public String address() {
        return address;
    }

    public String host() {
        return host;
    }

    public int port() {
        return port;
    }

    public BotProxy proxy() {
        return options.proxy;
    }

    public int entityId() {
        return entityId;
    }

    public GameProfile profile() {
        return profile;
    }

    public BotPosition position() {
        return position;
    }

    public String serverBrand() {
        return serverBrand;
    }

    public RegistryAccess registries() {
        return playRegistries;
    }

    public Map<Identifier, byte[]> cookies() {
        return cookies;
    }

    public int configurations() {
        return configurations;
    }

    public int joins() {
        return joins;
    }

    public int transfers() {
        return transfers;
    }

    public boolean playerLoaded() {
        return playerLoaded;
    }

    public long packetsReceived() {
        return packetsReceived;
    }

    public long packetsSent() {
        return packetsSent;
    }

    public long startedAt() {
        return startedAt;
    }

    public long joinedAt() {
        return joinedAt;
    }

    public Link link() {
        BotConnection c = connection;
        return c == null ? null : new Link(c);
    }

    @Override
    public String toString() {
        return "BotClient#" + id + "[" + options.name + " @ " + address + ", " + phase + "]";
    }

    public BotClient leanGate(java.util.function.BooleanSupplier gate) {
        this.leanGate = gate;
        return this;
    }

    public boolean leanActive() {
        if (!options.lean || closed || phase != BotPhase.PLAY || !joined) return false;
        java.util.function.BooleanSupplier g = leanGate;
        try {
            return g == null || g.getAsBoolean();
        } catch (Throwable t) {
            return false;
        }
    }

    public void tickNow() {
        if (closed) return;
        try {
            loop.execute(tickTask);
        } catch (RejectedExecutionException ignored) {
        }
    }

    public static void tickAll(List<BotClient> bots) {
        Map<EventLoop, List<BotClient>> loops = new IdentityHashMap<>(4);
        for (BotClient b : bots) {
            if (b != null && !b.closed) loops.computeIfAbsent(b.loop, l -> new ArrayList<>()).add(b);
        }
        for (Map.Entry<EventLoop, List<BotClient>> e : loops.entrySet()) {
            List<BotClient> group = e.getValue();
            try {
                e.getKey().execute(() -> {
                    for (BotClient b : group) {
                        try {
                            b.tick();
                        } catch (Throwable t) {
                            LOG.warn("[Hontun] Bot {} tick failed", b.id, t);
                        }
                    }
                });
            } catch (RejectedExecutionException ignored) {
            }
        }
    }

    public boolean sendNow(Packet<?> packet) {
        if (packet == null || closed) return false;
        if (!loop.inEventLoop()) return send(packet);
        BotConnection c = connection;
        if (c == null || !c.open() || !c.active() || phase != BotPhase.PLAY) return false;
        c.sendChecked(packet);
        packetsSent++;
        return true;
    }

    void pulse() {
        if (closed || options.manualTicks) return;
        if (tickQueued.compareAndSet(false, true)) {
            try {
                loop.execute(tickTask);
            } catch (RejectedExecutionException e) {
                tickQueued.set(false);
            }
        }
    }

    private boolean line(boolean command, String text) {
        if (closed || text == null) return false;
        String s = sanitize(text);
        if (s.isEmpty()) return false;
        if (linesSize.incrementAndGet() > options.chatQueue) {
            linesSize.decrementAndGet();
            return false;
        }
        lines.add(new Line(command, s));
        return true;
    }

    private static String sanitize(String text) {
        StringBuilder sb = new StringBuilder(Math.min(text.length(), LINE_CAP));
        for (int i = 0; i < text.length() && sb.length() < LINE_CAP; i++) {
            char c = text.charAt(i);
            if (c == '§' || c < ' ' || c == 127) continue;
            sb.append(c);
        }
        return sb.toString().strip();
    }

    private void begin(String host, int port, boolean transfer) {
        this.host = host;
        this.port = port;
        this.address = LogModel.normalise(hostPort(host, port));
        int gen = ++generation;
        deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.max(1000L, options.joinTimeoutMs));
        setPhase(BotPhase.RESOLVING);
        BotProxy proxy = options.proxy;
        try {
            BotThreads.io().execute(() -> resolve(gen, host, port, transfer, proxy));
        } catch (RejectedExecutionException e) {
            fail(BotDisconnect.of(BotDisconnect.Kind.RESOLVE_FAILED, "The bot resolver is busy", e));
        }
    }

    private void resolve(int gen, String host, int port, boolean transfer, BotProxy proxy) {
        InetSocketAddress target = null;
        InetSocketAddress proxyAddress = null;
        String handshakeHost = host;
        int handshakePort = port;
        BotDisconnect error = null;
        try {
            Optional<ResolvedServerAddress> r = ServerNameResolver.DEFAULT.resolveAddress(new ServerAddress(host, port));
            if (r.isPresent()) {
                target = r.get().asInetSocketAddress();
                handshakeHost = hostName(target);
                handshakePort = target.getPort();
            } else {
                error = BotDisconnect.of(BotDisconnect.Kind.RESOLVE_FAILED, "Unknown host " + host, null);
            }
        } catch (Throwable t) {
            error = BotDisconnect.of(BotDisconnect.Kind.RESOLVE_FAILED, "Could not resolve " + host + ": " + t.getMessage(), t);
        }
        if (error == null && proxy != null) {
            try {
                if (!proxy.valid()) {
                    error = BotDisconnect.of(BotDisconnect.Kind.PROXY_FAILED, "Invalid proxy " + proxy, null);
                } else {
                    proxyAddress = proxy.resolve();
                    if (proxyAddress.isUnresolved()) error = BotDisconnect.of(BotDisconnect.Kind.PROXY_FAILED, "Unknown proxy host " + proxy, null);
                }
            } catch (Throwable t) {
                error = BotDisconnect.of(BotDisconnect.Kind.PROXY_FAILED, "Invalid proxy " + proxy, t);
            }
        }
        InetSocketAddress t = target;
        InetSocketAddress p = proxyAddress;
        BotDisconnect e = error;
        String hh = handshakeHost;
        int hp = handshakePort;
        execute(() -> {
            if (gen != generation || closed) return;
            if (e != null) {
                fail(e);
                return;
            }
            event(BotEvent.RESOLVED, t.getAddress().getHostAddress() + ":" + t.getPort());
            connect(gen, t, p, hh, hp, transfer);
        });
    }

    private static String hostName(InetSocketAddress target) {
        String shown = target.getHostString();
        InetAddress address = target.getAddress();
        if (address == null || !shown.equals(address.getHostAddress())) return shown;
        if (NAMES.size() >= NAME_CAP) NAMES.clear();
        return NAMES.computeIfAbsent(shown, k -> target.getHostName());
    }

    private void connect(int gen, InetSocketAddress target, InetSocketAddress proxyAddress, String handshakeHost, int handshakePort, boolean transfer) {
        setPhase(BotPhase.CONNECTING);
        BotProxy proxy = options.proxy;
        BotConnection c = new BotConnection(this, gen, target, handshakeHost, handshakePort, transfer, proxy == null ? null : proxy.toString());
        connection = c;
        ChannelHandler proxyHandler = proxy == null ? null : proxy.handler(proxyAddress, options.connectTimeoutMs);
        ChannelFuture future;
        try {
            Bootstrap b = new Bootstrap()
                .group(loop)
                .channel(BotThreads.channelClass())
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, (int) Math.min(Integer.MAX_VALUE, Math.max(1000L, options.connectTimeoutMs)))
                .handler(new ChannelInitializer<Channel>() {
                    @Override
                    protected void initChannel(Channel ch) {
                        c.configure(ch, proxyHandler);
                    }
                });
            future = b.connect(target.getAddress(), target.getPort());
        } catch (Throwable t) {
            fail(BotDisconnect.of(BotDisconnect.Kind.CONNECT_FAILED, "Could not connect: " + t.getMessage(), t));
            return;
        }
        c.connectFuture(future);
        future.addListener((ChannelFutureListener) f -> {
            if (!f.isSuccess()) connectFailed(c, f.cause());
        });
    }

    private void connectFailed(BotConnection c, Throwable cause) {
        if (c != connection || closed) return;
        BotDisconnect d = c.reason();
        if (d == null) {
            d = BotConnection.classify(cause);
            if (d.kind() == BotDisconnect.Kind.PROTOCOL_ERROR) {
                d = BotDisconnect.of(BotDisconnect.Kind.CONNECT_FAILED, "Could not connect: " + (cause == null ? "unknown" : cause.getMessage()), cause);
            }
            if (options.proxy != null && d.kind() == BotDisconnect.Kind.CONNECT_FAILED) {
                d = BotDisconnect.of(BotDisconnect.Kind.PROXY_FAILED, "Could not reach the proxy " + options.proxy + ": " + (cause == null ? "unknown" : cause.getMessage()), cause);
            }
        }
        finish(d);
    }

    void channelActive(BotConnection c) {
        if (c != connection || closed) {
            c.close(BotDisconnect.of(BotDisconnect.Kind.STOPPED, "Stale connection", null));
            return;
        }
        setPhase(BotPhase.LOGIN);
        event(BotEvent.CONNECTED, c.proxyLabel == null ? c.handshakeHost + ":" + c.handshakePort : c.handshakeHost + ":" + c.handshakePort + " via " + c.proxyLabel);
        ClientLoginPacketListener listener = BotListener.login(this, c);
        c.initiateServerboundPlayConnection(c.handshakeHost, c.handshakePort, LoginProtocols.SERVERBOUND, LoginProtocols.CLIENTBOUND, listener, c.transfer);
        c.send(new ServerboundHelloPacket(options.name, options.uuid));
    }

    void channelClosed(BotConnection c) {
        if (c != connection || closed) return;
        BotDisconnect d = c.reason();
        if (d == null) d = BotDisconnect.of(BotDisconnect.Kind.LOST, Component.translatable("disconnect.endOfStream"), null);
        finish(d);
    }

    void packetFailed(BotConnection c, Packet<?> packet, Throwable t) {
        if (c != connection || closed) return;
        String what = packet == null ? "packet" : String.valueOf(packet.type());
        LOG.warn("[Hontun] Bot {} failed to handle {}: {}", id, what, t.toString());
        fail(BotDisconnect.of(BotDisconnect.Kind.PROTOCOL_ERROR, "Failed to handle " + what + ": " + t, t));
    }

    void packetSkipped(BotConnection c, Throwable cause) {
        if (c != connection || closed) return;
        event(BotEvent.SKIPPED_PACKET, String.valueOf(cause.getCause() == null ? cause : cause.getCause()));
    }

    void sendFailed(BotConnection c, Throwable cause) {
        if (c != connection || closed) return;
        event(BotEvent.SEND_FAILED, String.valueOf(cause));
    }

    void dispatch(BotListener listener, Packet<?> packet) {
        BotConnection c = listener.connection;
        if (c != connection || closed || c.closing()) return;
        packetsReceived++;
        if (packet instanceof ClientboundBundlePacket bundle) {
            deliver(listener.phase, packet);
            for (Packet<?> sub : bundle.subPackets()) {
                if (c != connection || closed || c.closing()) return;
                packetsReceived++;
                deliver(listener.phase, sub);
                handle(c, listener.phase, sub);
            }
            return;
        }
        deliver(listener.phase, packet);
        handle(c, listener.phase, packet);
    }

    private void handle(BotConnection c, BotPhase phase, Packet<?> packet) {
        switch (phase) {
            case LOGIN -> login(c, packet);
            case CONFIGURATION -> configuration(c, packet);
            case PLAY -> play(c, packet);
            default -> {
            }
        }
    }

    private void login(BotConnection c, Packet<?> packet) {
        if (packet instanceof ClientboundHelloPacket hello) {
            hello(c, hello);
        } else if (packet instanceof ClientboundLoginCompressionPacket compression) {
            c.setupCompression(compression.getCompressionThreshold(), false);
            event(BotEvent.COMPRESSION, String.valueOf(compression.getCompressionThreshold()));
        } else if (packet instanceof ClientboundCustomQueryPacket query) {
            customQuery(c, query);
        } else if (packet instanceof ClientboundCookieRequestPacket request) {
            cookieRequest(c, request);
        } else if (packet instanceof ClientboundLoginDisconnectPacket disconnect) {
            kicked(c, disconnect.reason());
        } else if (packet instanceof ClientboundLoginFinishedPacket finished) {
            loginFinished(c, finished);
        }
    }

    private void hello(BotConnection c, ClientboundHelloPacket hello) {
        boolean auth = hello.shouldAuthenticate();
        event(BotEvent.ENCRYPTION, auth ? "online mode" : "encryption only");
        Keys keys;
        try {
            SecretKey secret = Crypt.generateSecretKey();
            PublicKey publicKey = hello.getPublicKey();
            String digest = new BigInteger(Crypt.digestData(hello.getServerId(), publicKey, secret)).toString(16);
            Cipher decrypt = Crypt.getCipher(Cipher.DECRYPT_MODE, secret);
            Cipher encrypt = Crypt.getCipher(Cipher.ENCRYPT_MODE, secret);
            keys = new Keys(new ServerboundKeyPacket(secret, publicKey, hello.getChallenge()), decrypt, encrypt, digest);
        } catch (Exception e) {
            fail(BotDisconnect.of(BotDisconnect.Kind.PROTOCOL_ERROR, "Could not set up encryption: " + e.getMessage(), e));
            return;
        }
        if (!auth) {
            encrypt(c, keys);
            return;
        }
        if (!options.online) {
            fail(BotDisconnect.of(BotDisconnect.Kind.ONLINE_MODE, "The server is in online mode, so an offline name cannot join. Switch the bot to the current account.", null));
            return;
        }
        int gen = generation;
        try {
            BotThreads.io().execute(() -> {
                Component error = joinSession(keys.digest);
                execute(() -> {
                    if (gen != generation || c != connection || closed) return;
                    if (error != null) {
                        fail(BotDisconnect.of(BotDisconnect.Kind.AUTH_FAILED, error, null));
                        return;
                    }
                    event(BotEvent.SESSION_JOINED, null);
                    encrypt(c, keys);
                });
            });
        } catch (RejectedExecutionException e) {
            fail(BotDisconnect.of(BotDisconnect.Kind.AUTH_FAILED, "The bot session worker is busy", e));
        }
    }

    private static void encrypt(BotConnection c, Keys keys) {
        c.send(keys.packet, PacketSendListener.thenRun(() -> c.setEncryptionKey(keys.decrypt, keys.encrypt)), true);
    }

    private Component joinSession(String digest) {
        try {
            Minecraft mc = Minecraft.getInstance();
            User user = mc.getUser();
            if (options.uuid != null && !options.uuid.equals(user.getProfileId())) {
                return Component.literal("The game account changed after the bot was set up");
            }
            mc.services().sessionService().joinServer(user.getProfileId(), user.getAccessToken(), digest);
            return null;
        } catch (AuthenticationException e) {
            String n = e.getClass().getSimpleName();
            if (n.contains("Unavailable")) return failedInfo("disconnect.loginFailedInfo.serversUnavailable");
            if (n.contains("InvalidCredentials")) return failedInfo("disconnect.loginFailedInfo.invalidSession");
            if (n.contains("InsufficientPrivileges")) return failedInfo("disconnect.loginFailedInfo.insufficientPrivileges");
            if (n.contains("Banned") || n.contains("ForcedUsernameChange")) return failedInfo("disconnect.loginFailedInfo.userBanned");
            return Component.translatable("disconnect.loginFailedInfo", String.valueOf(e.getMessage()));
        } catch (Throwable t) {
            return Component.literal("Session join failed: " + t);
        }
    }

    private static Component failedInfo(String key) {
        return Component.translatable("disconnect.loginFailedInfo", Component.translatable(key));
    }

    private void customQuery(BotConnection c, ClientboundCustomQueryPacket query) {
        CustomQueryAnswerPayload answer = null;
        Function<ClientboundCustomQueryPacket, CustomQueryAnswerPayload> r = queryResponder;
        if (r != null) {
            try {
                answer = r.apply(query);
            } catch (Throwable t) {
                LOG.warn("[Hontun] Bot {} query responder failed: {}", id, t.toString());
            }
        }
        c.send(new ServerboundCustomQueryAnswerPacket(query.transactionId(), answer));
        event(BotEvent.CUSTOM_QUERY, String.valueOf(query.payload().id()));
    }

    private void cookieRequest(BotConnection c, ClientboundCookieRequestPacket request) {
        byte[] value = cookies.get(request.key());
        c.send(new ServerboundCookieResponsePacket(request.key(), value));
        event(BotEvent.COOKIE_REQUESTED, request.key() + (value == null ? " (none)" : " (" + value.length + " bytes)"));
    }

    private void storeCookie(ClientboundStoreCookiePacket store) {
        LinkedHashMap<Identifier, byte[]> next = new LinkedHashMap<>(cookies);
        next.remove(store.key());
        next.put(store.key(), store.payload());
        while (next.size() > COOKIE_CAP) {
            Iterator<Identifier> it = next.keySet().iterator();
            it.next();
            it.remove();
        }
        cookies = Collections.unmodifiableMap(next);
        event(BotEvent.COOKIE_STORED, store.key() + " (" + store.payload().length + " bytes)");
    }

    private void loginFinished(BotConnection c, ClientboundLoginFinishedPacket finished) {
        profile = finished.gameProfile();
        collector = new RegistryDataCollector();
        registryElements = 0;
        baseRegistries = ClientRegistryLayer.createRegistryAccess().compositeAccess();
        ClientConfigurationPacketListener listener = BotListener.configuration(this, c);
        c.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, listener);
        c.send(ServerboundLoginAcknowledgedPacket.INSTANCE);
        c.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
        c.send(new ServerboundCustomPayloadPacket(new BrandPayload(brand())));
        c.send(new ServerboundClientInformationPacket(information()));
        configurations++;
        GameProfile p = profile;
        event(BotEvent.LOGIN_FINISHED, p == null ? null : p.name() + " " + p.id());
        setPhase(BotPhase.CONFIGURATION);
    }

    private String brand() {
        String b = options.brand;
        if (b == null || b.isBlank()) {
            try {
                b = ClientBrandRetriever.getClientModName();
            } catch (Throwable t) {
                b = ClientBrandRetriever.VANILLA_NAME;
            }
        }
        return b;
    }

    private ClientInformation information() {
        ClientInformation base = options.information != null ? options.information : ClientInformation.createDefault();
        String language = options.language == null || options.language.isBlank() ? base.language() : options.language;
        int view = options.viewDistance > 0 ? options.viewDistance : base.viewDistance();
        return new ClientInformation(language, view, ChatVisiblity.FULL, base.chatColors(), base.modelCustomisation(), base.mainHand(),
            base.textFilteringEnabled(), base.allowsListing(), base.particleStatus());
    }

    private void configuration(BotConnection c, Packet<?> packet) {
        if (packet instanceof ClientboundRegistryDataPacket data) {
            registryData(c, data);
        } else if (packet instanceof ClientboundUpdateTagsPacket tags) {
            if (collector != null) collector.appendTags(BotCompat.tags(tags));
        } else if (packet instanceof ClientboundSelectKnownPacks select) {
            knownPacks(c, select);
        } else if (packet instanceof ClientboundCodeOfConductPacket conduct) {
            String text = conduct.codeOfConduct();
            event(BotEvent.CODE_OF_CONDUCT, text == null ? "" : text.length() > 512 ? text.substring(0, 512) : text);
            if (options.acceptCodeOfConduct) c.send(ServerboundAcceptCodeOfConductPacket.INSTANCE);
        } else if (packet instanceof ClientboundFinishConfigurationPacket) {
            finishConfiguration(c);
        } else {
            common(c, packet);
        }
    }

    private void registryData(BotConnection c, ClientboundRegistryDataPacket data) {
        RegistryDataCollector col = collector;
        if (col == null) return;
        registryElements += data.entries().size();
        if (registryElements > ProtocolGuard.MAX_REGISTRY_ELEMENTS) {
            collector = null;
            fail(BotDisconnect.of(BotDisconnect.Kind.PROTOCOL_ERROR, ProtocolGuard.registryFloodReason(), null));
            return;
        }
        col.appendContents(data.registry(), data.entries());
    }

    private void knownPacks(BotConnection c, ClientboundSelectKnownPacks select) {
        List<net.minecraft.server.packs.repository.KnownPack> offered = List.copyOf(select.knownPacks());
        int gen = generation;
        try {
            BotThreads.registry().execute(() -> {
                List<net.minecraft.server.packs.repository.KnownPack> chosen;
                Throwable error = null;
                try {
                    if (knownPacks == null) knownPacks = new KnownPacksManager();
                    chosen = knownPacks.trySelectingPacks(offered);
                } catch (Throwable t) {
                    chosen = List.of();
                    error = t;
                }
                List<net.minecraft.server.packs.repository.KnownPack> picked = chosen;
                Throwable err = error;
                execute(() -> {
                    if (gen != generation || c != connection || closed) return;
                    if (err != null) LOG.warn("[Hontun] Bot {} could not match known packs: {}", id, err.toString());
                    c.send(new ServerboundSelectKnownPacks(picked));
                    event(BotEvent.KNOWN_PACKS, picked.size() + "/" + offered.size());
                });
            });
        } catch (RejectedExecutionException e) {
            fail(BotDisconnect.of(BotDisconnect.Kind.PROTOCOL_ERROR, "The bot registry worker is busy", e));
        }
    }

    private void finishConfiguration(BotConnection c) {
        RegistryDataCollector col = collector;
        RegistryAccess.Frozen base = baseRegistries;
        boolean syncedOnly = !options.bindSharedRegistries;
        int gen = generation;
        collector = null;
        try {
            BotThreads.registry().execute(() -> {
                long t0 = System.nanoTime();
                RegistryAccess.Frozen result = null;
                Throwable error = null;
                try {
                    result = col == null ? base : collect(col, base, syncedOnly);
                } catch (Throwable t) {
                    error = t;
                }
                RegistryAccess.Frozen regs = result;
                Throwable err = error;
                long ms = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0);
                execute(() -> registriesReady(gen, c, regs, err, ms));
            });
        } catch (RejectedExecutionException e) {
            fail(BotDisconnect.of(BotDisconnect.Kind.PROTOCOL_ERROR, "The bot registry worker is busy", e));
        }
    }

    private RegistryAccess.Frozen collect(RegistryDataCollector col, RegistryAccess.Frozen base, boolean syncedOnly) {
        KnownPacksManager kp = knownPacks;
        try {
            if (kp == null) return col.collectGameRegistries(ResourceProvider.EMPTY, base, syncedOnly);
            try (CloseableResourceManager manager = kp.createResourceManager()) {
                return col.collectGameRegistries(manager, base, syncedOnly);
            }
        } catch (RuntimeException e) {
            if (!syncedOnly) throw e;
            LOG.warn("[Hontun] Bot {} needs the server's own tags: {}", id, e.toString());
            return collect(col, base, false);
        }
    }

    private void registriesReady(int gen, BotConnection c, RegistryAccess.Frozen regs, Throwable error, long ms) {
        if (gen != generation || c != connection || closed || !c.open()) return;
        if (error != null || regs == null) {
            LOG.warn("[Hontun] Bot {} could not load the server registries: {}", id, String.valueOf(error));
            fail(BotDisconnect.of(BotDisconnect.Kind.PROTOCOL_ERROR, "Could not load the server registries: " + error, error));
            return;
        }
        playRegistries = regs;
        baseRegistries = null;
        event(BotEvent.REGISTRIES_READY, ms + " ms");
        ClientGamePacketListener listener = BotListener.play(this, c);
        c.setupInboundProtocol(GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(regs)), listener);
        c.send(ServerboundFinishConfigurationPacket.INSTANCE);
        c.setupOutboundProtocol(GameProtocols.SERVERBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(regs), PLAY_CONTEXT));
        joined = false;
        loadStage = LOAD_NONE;
        playerLoaded = false;
        lastSeen = new LastSeenMessagesTracker(20);
        chunkBatch = new ChunkBatchSizeCalculator();
        setPhase(BotPhase.PLAY);
    }

    private boolean common(BotConnection c, Packet<?> packet) {
        if (packet instanceof ClientboundKeepAlivePacket keepAlive) {
            c.send(new ServerboundKeepAlivePacket(keepAlive.getId()));
        } else if (packet instanceof ClientboundPingPacket ping) {
            c.send(new ServerboundPongPacket(ping.getId()));
        } else if (packet instanceof ClientboundCustomPayloadPacket custom) {
            if (custom.payload() instanceof BrandPayload brand) {
                String b = brand.brand();
                serverBrand = b == null ? null : b.length() > 256 ? b.substring(0, 256) : b;
                event(BotEvent.BRAND, serverBrand);
            }
        } else if (packet instanceof ClientboundDisconnectPacket disconnect) {
            kicked(c, disconnect.reason());
        } else if (packet instanceof ClientboundResourcePackPushPacket push) {
            resourcePack(c, push);
        } else if (packet instanceof ClientboundResourcePackPopPacket pop) {
            popPack(c, pop);
        } else if (packet instanceof ClientboundStoreCookiePacket store) {
            storeCookie(store);
        } else if (packet instanceof ClientboundCookieRequestPacket request) {
            cookieRequest(c, request);
        } else if (packet instanceof ClientboundTransferPacket transfer) {
            transfer(c, transfer.host(), transfer.port());
        } else {
            return false;
        }
        return true;
    }

    private void play(BotConnection c, Packet<?> packet) {
        if (common(c, packet)) return;
        switch (packet) {
            case ClientboundLoginPacket login -> joinedWorld(login);
            case ClientboundRespawnPacket respawn -> respawned(respawn);
            case ClientboundPlayerPositionPacket position -> teleport(c, position);
            case ClientboundPlayerRotationPacket rotation -> rotate(c, rotation);
            case ClientboundChunkBatchStartPacket start -> chunkBatch.onBatchStart();
            case ClientboundChunkBatchFinishedPacket finished -> {
                chunkBatch.onBatchFinished(finished.batchSize());
                c.send(new ServerboundChunkBatchReceivedPacket(chunkBatch.getDesiredChunksPerTick()));
                if (loadStage == LOAD_WAIT_CHUNK) {
                    loadStage = LOAD_READY;
                    loadAt = System.nanoTime() + LOAD_DELAY;
                } else if (loadStage == LOAD_WAIT_SERVER) {
                    chunksSeen = true;
                }
            }
            case ClientboundLevelChunkWithLightPacket chunk -> chunkArrived(chunk);
            case ClientboundGameEventPacket game -> gameEvent(game);
            case ClientboundSetHealthPacket health -> {
                if (health.getHealth() <= 0.0f) died(null);
            }
            case ClientboundPlayerCombatKillPacket kill -> {
                if (kill.playerId() == entityId) died(kill.message());
            }
            case ClientboundStartConfigurationPacket start -> reconfigure(c);
            case ClientboundPlayerChatPacket chat -> playerChat(c, chat);
            case ClientboundDisguisedChatPacket chat -> text(BotText.Kind.CHAT, chat.chatType().decorate(chat.message()), null);
            case ClientboundSystemChatPacket chat -> text(chat.overlay() ? BotText.Kind.ACTIONBAR : BotText.Kind.SYSTEM, chat.content(), null);
            case ClientboundSetTitleTextPacket title -> text(BotText.Kind.TITLE, title.text(), null);
            case ClientboundSetSubtitleTextPacket subtitle -> text(BotText.Kind.SUBTITLE, subtitle.text(), null);
            case ClientboundSetActionBarTextPacket bar -> text(BotText.Kind.ACTIONBAR, bar.text(), null);
            case ClientboundBossEventPacket boss -> {
                if (observers.length > 0) boss.dispatch(bossTexts);
            }
            default -> {
            }
        }
    }

    private void joinedWorld(ClientboundLoginPacket login) {
        long now = System.nanoTime();
        entityId = login.playerId();
        joins++;
        joined = true;
        joinedAt = System.currentTimeMillis();
        deadline = 0L;
        dead = false;
        immediateRespawn = !login.showDeathScreen();
        loadStage = LOAD_WAIT_SERVER;
        loadAt = now + LOAD_WAIT;
        chunksSeen = false;
        playerLoaded = false;
        pose.reset();
        publishPosition();
        lastSeen = new LastSeenMessagesTracker(20);
        event(BotEvent.JOINED, login.commonPlayerSpawnInfo().dimension().identifier() + ", entity " + entityId);
    }

    private void respawned(ClientboundRespawnPacket respawn) {
        dead = false;
        loadStage = LOAD_WAIT_SERVER;
        loadAt = System.nanoTime() + LOAD_WAIT;
        chunksSeen = false;
        playerLoaded = false;
        event(BotEvent.RESPAWNED, String.valueOf(respawn.commonPlayerSpawnInfo().dimension().identifier()));
    }

    private void teleport(BotConnection c, ClientboundPlayerPositionPacket packet) {
        PositionMoveRotation current = new PositionMoveRotation(new Vec3(pose.x, pose.y, pose.z), Vec3.ZERO, pose.yRot, pose.xRot);
        PositionMoveRotation next = PositionMoveRotation.calculateAbsolute(current, packet.change(), packet.relatives());
        Vec3 at = next.position();
        pose.x = at.x;
        pose.y = at.y;
        pose.z = at.z;
        pose.yRot = next.yRot();
        pose.xRot = next.xRot();
        pose.onGround = true;
        pose.known = true;
        BotCompat.acceptTeleport(c::send, packet.id(), pose.x, pose.y, pose.z, pose.yRot, pose.xRot);
        publishPosition();
        event(BotEvent.TELEPORTED, position.toString());
        BotMovement m = movement;
        if (m != null) {
            try {
                m.teleported(this, pose);
            } catch (Throwable t) {
                observerFailed(m, t);
            }
        }
    }

    private void rotate(BotConnection c, ClientboundPlayerRotationPacket packet) {
        pose.yRot = packet.relativeY() ? pose.yRot + packet.yRot() : packet.yRot();
        pose.xRot = packet.relativeX() ? pose.xRot + packet.xRot() : packet.xRot();
        c.send(new ServerboundMovePlayerPacket.Rot(pose.yRot, pose.xRot, false, false));
        publishPosition();
    }

    private void chunkArrived(ClientboundLevelChunkWithLightPacket chunk) {
        chunkAt(BotCompat.chunkX(chunk), BotCompat.chunkZ(chunk));
    }

    void leanChunk(int x, int z) {
        if (closed || phase != BotPhase.PLAY || !loop.inEventLoop()) return;
        chunkAt(x, z);
    }

    private void chunkAt(int x, int z) {
        if (loadStage != LOAD_WAIT_SERVER && loadStage != LOAD_WAIT_CHUNK) return;
        if (pose.known && (x != ((int) Math.floor(pose.x) >> 4) || z != ((int) Math.floor(pose.z) >> 4))) return;
        if (loadStage == LOAD_WAIT_CHUNK) {
            loadStage = LOAD_READY;
            loadAt = System.nanoTime() + LOAD_DELAY;
        } else {
            chunksSeen = true;
        }
    }

    private void gameEvent(ClientboundGameEventPacket game) {
        ClientboundGameEventPacket.Type type = game.getEvent();
        if (type == ClientboundGameEventPacket.LEVEL_CHUNKS_LOAD_START) {
            if (loadStage == LOAD_WAIT_SERVER) {
                if (chunksSeen) {
                    loadStage = LOAD_READY;
                    loadAt = System.nanoTime() + LOAD_DELAY;
                } else {
                    loadStage = LOAD_WAIT_CHUNK;
                    loadAt = System.nanoTime() + LOAD_WAIT;
                }
            }
        } else if (type == ClientboundGameEventPacket.IMMEDIATE_RESPAWN) {
            immediateRespawn = game.getParam() == 1.0f;
        }
    }

    private void died(Component message) {
        if (dead) return;
        dead = true;
        respawnAt = System.nanoTime() + (immediateRespawn ? 0L : RESPAWN_DELAY);
        event(BotEvent.DIED, message == null ? null : BotText.plain(message, 512));
    }

    private void reconfigure(BotConnection c) {
        clearOutbox();
        int offset = lastSeen.getAndClearOffset();
        if (offset > 0) c.send(new ServerboundChatAckPacket(offset));
        RegistryAccess.Frozen previous = playRegistries;
        collector = new RegistryDataCollector();
        registryElements = 0;
        baseRegistries = previous != null ? previous : ClientRegistryLayer.createRegistryAccess().compositeAccess();
        ClientConfigurationPacketListener listener = BotListener.configuration(this, c);
        c.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND, listener);
        c.send(ServerboundConfigurationAcknowledgedPacket.INSTANCE);
        c.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
        configurations++;
        joined = false;
        loadStage = LOAD_NONE;
        playerLoaded = false;
        dead = false;
        pose.reset();
        publishPosition();
        deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.max(1000L, options.joinTimeoutMs));
        event(BotEvent.RECONFIGURATION, String.valueOf(configurations));
        setPhase(BotPhase.CONFIGURATION);
    }

    private void playerChat(BotConnection c, ClientboundPlayerChatPacket chat) {
        MessageSignature signature = BotCompat.signature(chat);
        if (signature != null && lastSeen.addPending(signature, true) && lastSeen.offset() > 64) {
            int offset = lastSeen.getAndClearOffset();
            if (offset > 0) c.send(new ServerboundChatAckPacket(offset));
        }
        if (observers.length == 0) return;
        Component content = BotCompat.unsignedContent(chat);
        if (content == null) content = Component.literal(chat.body().content());
        text(BotText.Kind.CHAT, chat.chatType().decorate(content), chat.sender());
    }

    private void resourcePack(BotConnection c, ClientboundResourcePackPushPacket push) {
        UUID packId = push.id();
        String url = push.url();
        event(BotEvent.RESOURCE_PACK, (push.required() ? "required " : "") + (url == null ? "" : url.length() > 512 ? url.substring(0, 512) : url));
        try {
            cz.honzasik.hontun.utils.PackScan.request(packId, url, push.hash());
        } catch (Throwable ignored) {
        }
        ServerboundResourcePackPacket.Action answer;
        if (!options.acceptPacks) {
            answer = validPackUrl(url) ? ServerboundResourcePackPacket.Action.DECLINED : ServerboundResourcePackPacket.Action.INVALID_URL;
        } else {
            answer = ServerboundResourcePackPacket.Action.ACCEPTED;
            if (packSteps.size() + 2 <= PACK_STEP_CAP) {
                long now = System.nanoTime();
                packSteps.addLast(new PackStep(packId, now + TimeUnit.MILLISECONDS.toNanos(options.packDownloadMs), ServerboundResourcePackPacket.Action.DOWNLOADED));
                packSteps.addLast(new PackStep(packId, now + TimeUnit.MILLISECONDS.toNanos(Math.max(options.packDownloadMs, options.packLoadMs)), ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED));
            }
        }
        c.send(new ServerboundResourcePackPacket(packId, answer));
        event(BotEvent.RESOURCE_PACK_ANSWER, answer.name() + " " + packId);
    }

    private static boolean validPackUrl(String url) {
        if (url == null || url.isEmpty()) return false;
        try {
            URI u = new URI(url);
            String scheme = u.getScheme();
            return scheme != null && (scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https")) && u.getHost() != null;
        } catch (Exception e) {
            return false;
        }
    }

    private void popPack(BotConnection c, ClientboundResourcePackPopPacket pop) {
        Optional<UUID> which = pop.id();
        event(BotEvent.RESOURCE_PACK_POP, which.map(UUID::toString).orElse("all"));
        if (packSteps.isEmpty()) return;
        List<UUID> discarded = new ArrayList<>(2);
        Iterator<PackStep> it = packSteps.iterator();
        while (it.hasNext()) {
            PackStep s = it.next();
            if (which.isEmpty() || which.get().equals(s.id)) {
                it.remove();
                if (!discarded.contains(s.id)) discarded.add(s.id);
            }
        }
        for (UUID u : discarded) {
            c.send(new ServerboundResourcePackPacket(u, ServerboundResourcePackPacket.Action.DISCARDED));
            event(BotEvent.RESOURCE_PACK_ANSWER, "DISCARDED " + u);
        }
    }

    private void transfer(BotConnection c, String toHost, int toPort) {
        if (toHost == null || toHost.isBlank() || toPort <= 0 || toPort > 65535) {
            fail(BotDisconnect.of(BotDisconnect.Kind.PROTOCOL_ERROR, "Invalid transfer target", null));
            return;
        }
        String h = toHost.length() > 255 ? toHost.substring(0, 255) : toHost.strip();
        String dest = hostPort(h, toPort);
        if (!options.followTransfers || transfers >= options.maxTransfers) {
            c.close(BotDisconnect.of(BotDisconnect.Kind.TRANSFERRED, "Transferred to " + dest + (options.followTransfers ? " (too many transfers)" : " (not followed)"), null));
            return;
        }
        transfers++;
        event(BotEvent.TRANSFER, dest);
        connection = null;
        c.close(BotDisconnect.of(BotDisconnect.Kind.TRANSFERRED, "Transferring to " + dest, null));
        resetSession();
        clearOutbox();
        clearPendingLines();
        begin(h, toPort, true);
    }

    private void kicked(BotConnection c, Component reason) {
        c.close(BotDisconnect.of(BotDisconnect.Kind.KICKED, reason, null));
    }

    private void tick() {
        tickQueued.set(false);
        if (closed) return;
        long now = System.nanoTime();
        if (deadline != 0L && now - deadline > 0L) {
            fail(BotDisconnect.of(BotDisconnect.Kind.JOIN_TIMEOUT, "The server did not let the bot in within " + (options.joinTimeoutMs / 1000L) + " s (" + phase.name().toLowerCase(Locale.ROOT) + ")", null));
            return;
        }
        BotConnection c = connection;
        if (c == null || !c.open() || !c.active()) return;
        ticks++;
        c.cork();
        try {
            BotPhase ph = phase;
            if (!packSteps.isEmpty() && (ph == BotPhase.CONFIGURATION || ph == BotPhase.PLAY)) packSteps(c, now);
            if (ph == BotPhase.PLAY && joined) playTick(c, now);
            if (ph == BotPhase.CONFIGURATION || ph == BotPhase.PLAY) drainOutbox(c, now);
            BotObserver[] obs = observers;
            for (BotObserver o : obs) {
                try {
                    o.onTick(this);
                } catch (Throwable t) {
                    observerFailed(o, t);
                }
            }
        } finally {
            c.uncork();
        }
    }

    private void playTick(BotConnection c, long now) {
        if ((loadStage == LOAD_WAIT_SERVER || loadStage == LOAD_WAIT_CHUNK) && now - loadAt > 0L) {
            loadStage = LOAD_READY;
            loadAt = now + LOAD_DELAY;
        }
        if (loadStage == LOAD_READY && now - loadAt >= 0L) {
            loadStage = LOAD_DONE;
            playerLoaded = true;
            c.send(new ServerboundPlayerLoadedPacket());
            event(BotEvent.PLAYER_LOADED, position.toString());
        }
        if (dead && options.autoRespawn && now - respawnAt >= 0L) {
            respawnAt = now + RESPAWN_RETRY;
            c.send(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
            event(BotEvent.RESPAWN_REQUESTED, null);
        }
        if (loadStage == LOAD_DONE && !dead && pose.known) {
            BotMovement m = movement;
            if (m != null) {
                try {
                    m.tick(this, pose);
                } catch (Throwable t) {
                    observerFailed(m, t);
                }
            }
            sendPosition(c);
        }
        drainLines(c, now);
        c.send(ServerboundClientTickEndPacket.INSTANCE);
    }

    private void sendPosition(BotConnection c) {
        Pose p = pose;
        double dx = p.x - p.lastX;
        double dy = p.y - p.lastY;
        double dz = p.z - p.lastZ;
        double dyRot = p.yRot - p.lastYRot;
        double dxRot = p.xRot - p.lastXRot;
        p.reminder++;
        boolean move = dx * dx + dy * dy + dz * dz > 4.0E-8 || p.reminder >= 20;
        boolean rot = dyRot != 0.0 || dxRot != 0.0;
        if (move && rot) {
            c.send(new ServerboundMovePlayerPacket.PosRot(p.x, p.y, p.z, p.yRot, p.xRot, p.onGround, p.horizontalCollision));
        } else if (move) {
            c.send(new ServerboundMovePlayerPacket.Pos(p.x, p.y, p.z, p.onGround, p.horizontalCollision));
        } else if (rot) {
            c.send(new ServerboundMovePlayerPacket.Rot(p.yRot, p.xRot, p.onGround, p.horizontalCollision));
        } else if (p.lastOnGround != p.onGround || p.lastHorizontal != p.horizontalCollision) {
            c.send(new ServerboundMovePlayerPacket.StatusOnly(p.onGround, p.horizontalCollision));
        }
        if (move) {
            p.lastX = p.x;
            p.lastY = p.y;
            p.lastZ = p.z;
            p.reminder = 0;
        }
        if (rot) {
            p.lastYRot = p.yRot;
            p.lastXRot = p.xRot;
        }
        p.lastOnGround = p.onGround;
        p.lastHorizontal = p.horizontalCollision;
        if (p.dirty) {
            p.dirty = false;
            publishPosition();
        }
    }

    private void drainLines(BotConnection c, long now) {
        if (now - nextLineAt < 0L) return;
        Line line = lines.poll();
        if (line == null) return;
        linesSize.decrementAndGet();
        nextLineAt = now + TimeUnit.MILLISECONDS.toNanos(Math.max(50L, options.chatIntervalMs));
        if (line.command) {
            c.sendChecked(new ServerboundChatCommandPacket(line.text));
            int space = line.text.indexOf(' ');
            event(BotEvent.COMMAND_SENT, space < 0 ? line.text : line.text.substring(0, space));
        } else {
            LastSeenMessagesTracker.Update update = lastSeen.generateAndApplyUpdate();
            c.sendChecked(BotCompat.chat(line.text, Instant.now(), Crypt.SaltSupplier.getLong(), update.update()));
            event(BotEvent.CHAT_SENT, line.text.length() + " chars");
        }
        packetsSent++;
    }

    private void drainNow() {
        drainQueued.set(false);
        if (closed) return;
        BotConnection c = connection;
        BotPhase ph = phase;
        if (c == null || !c.open() || !c.active() || ph != BotPhase.CONFIGURATION && ph != BotPhase.PLAY) return;
        c.cork();
        try {
            drainOutbox(c, System.nanoTime());
        } finally {
            c.uncork();
        }
    }

    private void drainOutbox(BotConnection c, long now) {
        if (outboxSize.get() == 0) return;
        double rate = Math.max(1, options.packetsPerSecond);
        double burst = rate * 2.0;
        if (tokensAt == 0L) {
            tokens = burst;
        } else {
            tokens = Math.min(burst, tokens + (now - tokensAt) * rate / 1.0e9);
        }
        tokensAt = now;
        Packet<?> p;
        while (tokens >= 1.0 && (p = outbox.poll()) != null) {
            outboxSize.decrementAndGet();
            tokens -= 1.0;
            c.sendChecked(p);
            packetsSent++;
        }
    }

    private void packSteps(BotConnection c, long now) {
        while (!packSteps.isEmpty()) {
            PackStep s = packSteps.peekFirst();
            if (now - s.at < 0L) break;
            packSteps.pollFirst();
            c.send(new ServerboundResourcePackPacket(s.id, s.action));
            event(BotEvent.RESOURCE_PACK_ANSWER, s.action.name() + " " + s.id);
        }
    }

    private void fail(BotDisconnect d) {
        if (closed) return;
        BotConnection c = connection;
        if (c != null && c.active() && c.open()) {
            c.close(d);
            return;
        }
        if (c != null) c.close(d);
        finish(d);
    }

    private void finish(BotDisconnect d) {
        if (closed) return;
        closed = true;
        closeReason = d;
        deadline = 0L;
        BotThreads.unregister(this);
        BotConnection c = connection;
        connection = null;
        if (c != null && c.open()) c.close(d);
        resetSession();
        clearOutbox();
        clearPendingLines();
        setPhase(BotPhase.CLOSED);
        BotObserver[] obs = observers;
        for (BotObserver o : obs) {
            try {
                o.onClosed(this, d);
            } catch (Throwable t) {
                observerFailed(o, t);
            }
        }
        closedFuture.complete(d);
        try {
            BotThreads.registry().execute(() -> knownPacks = null);
        } catch (RejectedExecutionException ignored) {
        }
    }

    private void clearOutbox() {
        while (outbox.poll() != null) outboxSize.decrementAndGet();
    }

    private void resetSession() {
        collector = null;
        baseRegistries = null;
        playRegistries = null;
        registryElements = 0;
        joined = false;
        entityId = -1;
        loadStage = LOAD_NONE;
        playerLoaded = false;
        dead = false;
        pose.reset();
        publishPosition();
        packSteps.clear();
        serverBrand = null;
        lastSeen = new LastSeenMessagesTracker(20);
    }

    private void publishPosition() {
        Pose p = pose;
        position = p.known ? new BotPosition(p.x, p.y, p.z, p.yRot, p.xRot, p.onGround) : BotPosition.UNKNOWN;
    }

    private void setPhase(BotPhase next) {
        BotPhase prev = phase;
        if (prev == next) return;
        phase = next;
        BotObserver[] obs = observers;
        for (BotObserver o : obs) {
            try {
                o.onPhase(this, prev, next);
            } catch (Throwable t) {
                observerFailed(o, t);
            }
        }
    }

    private void event(BotEvent event, String detail) {
        BotObserver[] obs = observers;
        for (BotObserver o : obs) {
            try {
                o.onEvent(this, event, detail);
            } catch (Throwable t) {
                observerFailed(o, t);
            }
        }
    }

    private void deliver(BotPhase phase, Packet<?> packet) {
        BotObserver[] obs = observers;
        for (BotObserver o : obs) {
            try {
                o.onPacket(this, phase, packet);
            } catch (Throwable t) {
                observerFailed(o, t);
            }
        }
    }

    private void text(BotText.Kind kind, Component component, UUID source) {
        BotObserver[] obs = observers;
        if (obs.length == 0 || component == null) return;
        BotText t = new BotText(kind, component, source);
        for (BotObserver o : obs) {
            try {
                o.onText(this, t);
            } catch (Throwable e) {
                observerFailed(o, e);
            }
        }
    }

    private void observerFailed(Object who, Throwable t) {
        if (observerErrors++ < OBSERVER_ERRORS) {
            LOG.warn("[Hontun] Bot {} observer {} failed", id, who.getClass().getName(), t);
        }
    }

    private static String hostPort(String host, int port) {
        return (host.indexOf(':') >= 0 && !host.startsWith("[") ? "[" + host + "]" : host) + ":" + port;
    }

    private record Line(boolean command, String text) {
    }

    private record PackStep(UUID id, long at, ServerboundResourcePackPacket.Action action) {
    }

    private record Keys(ServerboundKeyPacket packet, Cipher decrypt, Cipher encrypt, String digest) {
    }

    public static final class Link {
        private final BotConnection delegate;

        private Link(BotConnection delegate) {
            this.delegate = delegate;
        }

        public net.minecraft.network.Connection minecraft() {
            return delegate;
        }

        public Channel channel() {
            return delegate.channel();
        }

        public InetSocketAddress target() {
            return delegate.target;
        }

        public String handshakeHost() {
            return delegate.handshakeHost;
        }

        public int handshakePort() {
            return delegate.handshakePort;
        }

        public boolean transfer() {
            return delegate.transfer;
        }

        public String proxy() {
            return delegate.proxyLabel;
        }
    }

    public static final class Pose {
        private double x;
        private double y;
        private double z;
        private float yRot;
        private float xRot;
        private boolean onGround;
        private boolean horizontalCollision;
        private boolean known;
        private boolean dirty;
        private double lastX;
        private double lastY;
        private double lastZ;
        private float lastYRot;
        private float lastXRot;
        private boolean lastOnGround;
        private boolean lastHorizontal;
        private int reminder;

        private Pose() {
        }

        public double x() {
            return x;
        }

        public double y() {
            return y;
        }

        public double z() {
            return z;
        }

        public float yRot() {
            return yRot;
        }

        public float xRot() {
            return xRot;
        }

        public boolean onGround() {
            return onGround;
        }

        public boolean horizontalCollision() {
            return horizontalCollision;
        }

        public boolean known() {
            return known;
        }

        public void moveTo(double x, double y, double z) {
            if (!Double.isFinite(x) || !Double.isFinite(y) || !Double.isFinite(z)) return;
            this.x = x;
            this.y = y;
            this.z = z;
            dirty = true;
        }

        public void look(float yRot, float xRot) {
            if (!Float.isFinite(yRot) || !Float.isFinite(xRot)) return;
            this.yRot = yRot;
            this.xRot = Math.max(-90f, Math.min(90f, xRot));
            dirty = true;
        }

        public void onGround(boolean onGround) {
            this.onGround = onGround;
        }

        public void horizontalCollision(boolean horizontalCollision) {
            this.horizontalCollision = horizontalCollision;
        }

        private void reset() {
            known = false;
            dirty = false;
            reminder = 0;
            onGround = false;
            horizontalCollision = false;
            lastOnGround = false;
            lastHorizontal = false;
        }
    }

    public static final class Options {
        final String address;
        final String name;
        final UUID uuid;
        final boolean online;
        final BotProxy proxy;
        final boolean acceptPacks;
        final boolean followTransfers;
        final int maxTransfers;
        final long joinTimeoutMs;
        final long connectTimeoutMs;
        final long chatIntervalMs;
        final int chatQueue;
        final int packetsPerSecond;
        final int packetQueue;
        final String language;
        final int viewDistance;
        final ClientInformation information;
        final String brand;
        final boolean acceptCodeOfConduct;
        final boolean autoRespawn;
        final boolean bindSharedRegistries;
        final long packDownloadMs;
        final long packLoadMs;
        final boolean manualTicks;
        final boolean lean;

        private Options(Builder b) {
            this.address = b.address;
            this.name = b.name;
            this.uuid = b.uuid;
            this.online = b.online;
            this.proxy = b.proxy;
            this.acceptPacks = b.acceptPacks;
            this.followTransfers = b.followTransfers;
            this.maxTransfers = b.maxTransfers;
            this.joinTimeoutMs = b.joinTimeoutMs;
            this.connectTimeoutMs = b.connectTimeoutMs;
            this.chatIntervalMs = b.chatIntervalMs;
            this.chatQueue = b.chatQueue;
            this.packetsPerSecond = b.packetsPerSecond;
            this.packetQueue = b.packetQueue;
            this.language = b.language;
            this.viewDistance = b.viewDistance;
            this.information = b.information;
            this.brand = b.brand;
            this.acceptCodeOfConduct = b.acceptCodeOfConduct;
            this.autoRespawn = b.autoRespawn;
            this.bindSharedRegistries = b.bindSharedRegistries;
            this.packDownloadMs = b.packDownloadMs;
            this.packLoadMs = b.packLoadMs;
            this.manualTicks = b.manualTicks;
            this.lean = b.lean;
        }

        public static Builder builder(String address) {
            return new Builder(address);
        }

        public String address() {
            return address;
        }

        public String name() {
            return name;
        }

        public UUID uuid() {
            return uuid;
        }

        public boolean online() {
            return online;
        }

        public BotProxy proxy() {
            return proxy;
        }

        public boolean acceptPacks() {
            return acceptPacks;
        }

        public boolean followTransfers() {
            return followTransfers;
        }

        public boolean manualTicks() {
            return manualTicks;
        }

        public boolean lean() {
            return lean;
        }

        public long joinTimeoutMs() {
            return joinTimeoutMs;
        }

        public Builder toBuilder() {
            Builder b = new Builder(address);
            b.name = name;
            b.uuid = uuid;
            b.online = online;
            b.proxy = proxy;
            b.acceptPacks = acceptPacks;
            b.followTransfers = followTransfers;
            b.maxTransfers = maxTransfers;
            b.joinTimeoutMs = joinTimeoutMs;
            b.connectTimeoutMs = connectTimeoutMs;
            b.chatIntervalMs = chatIntervalMs;
            b.chatQueue = chatQueue;
            b.packetsPerSecond = packetsPerSecond;
            b.packetQueue = packetQueue;
            b.language = language;
            b.viewDistance = viewDistance;
            b.information = information;
            b.brand = brand;
            b.acceptCodeOfConduct = acceptCodeOfConduct;
            b.autoRespawn = autoRespawn;
            b.bindSharedRegistries = bindSharedRegistries;
            b.packDownloadMs = packDownloadMs;
            b.packLoadMs = packLoadMs;
            b.manualTicks = manualTicks;
            b.lean = lean;
            return b;
        }
    }

    public static final class Builder {
        private final String address;
        private String name;
        private UUID uuid;
        private boolean online;
        private BotProxy proxy;
        private boolean acceptPacks = true;
        private boolean followTransfers = true;
        private int maxTransfers = 4;
        private long joinTimeoutMs = 20_000L;
        private long connectTimeoutMs = 10_000L;
        private long chatIntervalMs = 1_100L;
        private int chatQueue = 16;
        private int packetsPerSecond = 60;
        private int packetQueue = 256;
        private String language;
        private int viewDistance = 2;
        private ClientInformation information;
        private String brand;
        private boolean acceptCodeOfConduct = true;
        private boolean autoRespawn = true;
        private boolean bindSharedRegistries = true;
        private long packDownloadMs = 250L;
        private long packLoadMs = 500L;
        private boolean manualTicks;
        private boolean lean;

        private Builder(String address) {
            this.address = address == null ? "" : address.strip();
        }

        public Builder offline(String name) {
            if (!BotNames.valid(name)) throw new IllegalArgumentException("Invalid offline name");
            this.name = name;
            this.uuid = UUIDUtil.createOfflinePlayerUUID(name);
            this.online = false;
            return this;
        }

        public Builder currentAccount() {
            User user = Minecraft.getInstance().getUser();
            this.name = user.getName();
            this.uuid = user.getProfileId();
            this.online = true;
            return this;
        }

        public Builder proxy(BotProxy proxy) {
            this.proxy = proxy;
            return this;
        }

        public Builder acceptPacks(boolean accept) {
            this.acceptPacks = accept;
            return this;
        }

        public Builder followTransfers(boolean follow) {
            this.followTransfers = follow;
            return this;
        }

        public Builder maxTransfers(int max) {
            this.maxTransfers = Math.max(0, Math.min(16, max));
            return this;
        }

        public Builder joinTimeout(long ms) {
            this.joinTimeoutMs = Math.max(1000L, ms);
            return this;
        }

        public Builder connectTimeout(long ms) {
            this.connectTimeoutMs = Math.max(1000L, ms);
            return this;
        }

        public Builder chatInterval(long ms) {
            this.chatIntervalMs = Math.max(50L, ms);
            return this;
        }

        public Builder chatQueue(int size) {
            this.chatQueue = Math.max(1, Math.min(256, size));
            return this;
        }

        public Builder packetRate(int perSecond, int queue) {
            this.packetsPerSecond = Math.max(1, Math.min(1000, perSecond));
            this.packetQueue = Math.max(1, Math.min(4096, queue));
            return this;
        }

        public Builder language(String language) {
            this.language = language;
            return this;
        }

        public Builder viewDistance(int chunks) {
            this.viewDistance = Math.max(2, Math.min(32, chunks));
            return this;
        }

        public Builder information(ClientInformation information) {
            this.information = information;
            return this;
        }

        public Builder brand(String brand) {
            this.brand = brand;
            return this;
        }

        public Builder acceptCodeOfConduct(boolean accept) {
            this.acceptCodeOfConduct = accept;
            return this;
        }

        public Builder autoRespawn(boolean respawn) {
            this.autoRespawn = respawn;
            return this;
        }

        public Builder bindSharedRegistries(boolean bind) {
            this.bindSharedRegistries = bind;
            return this;
        }

        public Builder manualTicks(boolean manual) {
            this.manualTicks = manual;
            return this;
        }

        public Builder lean(boolean lean) {
            this.lean = lean;
            return this;
        }

        public Builder packTimings(long downloadMs, long loadMs) {
            this.packDownloadMs = Math.max(0L, downloadMs);
            this.packLoadMs = Math.max(this.packDownloadMs, loadMs);
            return this;
        }

        public Options build() {
            if (name == null) throw new IllegalStateException("Set offline(name) or currentAccount()");
            if (information == null || language == null) {
                try {
                    Minecraft mc = Minecraft.getInstance();
                    if (mc != null && mc.options != null) {
                        if (information == null) information = mc.options.buildPlayerInformation();
                        if (language == null) language = mc.options.languageCode;
                    }
                } catch (Throwable ignored) {
                }
            }
            return new Options(this);
        }
    }
}
