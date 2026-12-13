package cz.honzasik.hontun.bot;

import io.netty.channel.Channel;
import io.netty.channel.ChannelFuture;
import io.netty.channel.ChannelFutureListener;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPipeline;
import io.netty.channel.ChannelPromise;
import io.netty.handler.flow.FlowControlHandler;
import io.netty.handler.proxy.ProxyConnectException;
import io.netty.handler.timeout.ReadTimeoutHandler;
import io.netty.handler.timeout.TimeoutException;
import net.minecraft.network.CipherDecoder;
import net.minecraft.network.CipherEncoder;
import net.minecraft.network.CompressionDecoder;
import net.minecraft.network.CompressionEncoder;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.PacketListener;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.server.RunningOnDifferentThreadException;
import net.minecraft.network.SkipPacketException;
import net.minecraft.network.UnconfiguredPipelineHandler;
import net.minecraft.network.Varint21LengthFieldPrepender;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.handshake.HandshakeProtocols;

import javax.crypto.Cipher;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.nio.channels.UnresolvedAddressException;

final class BotConnection extends Connection {
    static final String PROXY_HANDLER = "hontun_bot_proxy";

    final BotClient bot;
    final int generation;
    final String handshakeHost;
    final int handshakePort;
    final boolean transfer;
    final InetSocketAddress target;
    final String proxyLabel;
    final LeanFilter lean;

    private volatile Channel channel;
    private volatile boolean active;
    private volatile boolean closing;
    private volatile BotDisconnect reason;
    private volatile ChannelFuture connectFuture;
    private final ChannelFutureListener checkedListener;
    private boolean corked;
    private boolean dirty;

    BotConnection(BotClient bot, int generation, InetSocketAddress target, String handshakeHost, int handshakePort, boolean transfer, String proxyLabel) {
        super(PacketFlow.CLIENTBOUND);
        this.bot = bot;
        this.generation = generation;
        this.target = target;
        this.handshakeHost = handshakeHost;
        this.handshakePort = handshakePort;
        this.transfer = transfer;
        this.proxyLabel = proxyLabel;
        this.lean = new LeanFilter(bot, this);
        this.checkedListener = f -> {
            if (!f.isSuccess()) bot.sendFailed(this, f.cause());
        };
    }

    void configure(Channel ch, ChannelHandler proxy) {
        try {
            ch.config().setOption(io.netty.channel.ChannelOption.TCP_NODELAY, true);
        } catch (RuntimeException ignored) {
        }
        ChannelPipeline p = ch.pipeline();
        if (proxy != null) p.addLast(PROXY_HANDLER, proxy);
        p.addLast("timeout", new ReadTimeoutHandler(30));
        p.addLast("splitter", new BotFrameDecoder(lean));
        p.addLast(new FlowControlHandler());
        p.addLast("inbound_config", new UnconfiguredPipelineHandler.Inbound());
        p.addLast("prepender", new Varint21LengthFieldPrepender());
        p.addLast("encoder", new PacketEncoder<>(HandshakeProtocols.SERVERBOUND));
        p.addLast("packet_handler", this);
    }

    void connectFuture(ChannelFuture future) {
        this.connectFuture = future;
    }

    Channel channel() {
        return channel;
    }

    boolean active() {
        return active;
    }

    boolean open() {
        Channel ch = channel;
        return ch != null && ch.isOpen() && !closing;
    }

    boolean closing() {
        return closing;
    }

    BotDisconnect reason() {
        return reason;
    }

    void close(BotDisconnect why) {
        if (reason == null) reason = why;
        closing = true;
        Channel ch = channel;
        if (ch == null) {
            ChannelFuture f = connectFuture;
            if (f != null) {
                f.cancel(false);
                Channel c = f.channel();
                if (c != null) c.close();
            }
            return;
        }
        if (ch.eventLoop().inEventLoop()) {
            ch.flush();
            ch.close();
        } else {
            ch.eventLoop().execute(() -> {
                ch.flush();
                ch.close();
            });
        }
    }

    void cork() {
        corked = true;
    }

    void uncork() {
        corked = false;
        if (!dirty) return;
        dirty = false;
        Channel ch = channel;
        if (ch != null) ch.flush();
    }

    void sendChecked(Packet<?> packet) {
        Channel ch = channel;
        if (ch == null || !ch.isOpen() || closing) return;
        if (ch.eventLoop().inEventLoop()) {
            ChannelPromise promise = ch.newPromise();
            promise.addListener(checkedListener);
            if (corked) {
                ch.write(packet, promise);
                dirty = true;
            } else {
                ch.writeAndFlush(packet, promise);
            }
        } else {
            ch.eventLoop().execute(() -> sendChecked(packet));
        }
    }

    @Override
    public void channelActive(ChannelHandlerContext ctx) throws Exception {
        super.channelActive(ctx);
        channel = ctx.channel();
        active = true;
        bot.channelActive(this);
    }

    @Override
    public void channelInactive(ChannelHandlerContext ctx) {
        closing = true;
        bot.channelClosed(this);
    }

    @Override
    public void exceptionCaught(ChannelHandlerContext ctx, Throwable cause) {
        if (cause instanceof SkipPacketException) {
            bot.packetSkipped(this, cause);
            return;
        }
        if (reason == null) reason = classify(cause);
        closing = true;
        Channel ch = ctx.channel();
        if (ch.isOpen()) ch.close();
    }

    static BotDisconnect classify(Throwable cause) {
        Throwable root = cause;
        for (int i = 0; i < 8 && root != null; i++) {
            if (root instanceof ProxyConnectException) {
                return BotDisconnect.of(BotDisconnect.Kind.PROXY_FAILED, "Proxy failed: " + clean(root.getMessage()), cause);
            }
            if (root instanceof TimeoutException) {
                return BotDisconnect.of(BotDisconnect.Kind.TIMEOUT, Component.translatable("disconnect.timeout"), cause);
            }
            if (root instanceof ConnectException || root instanceof UnresolvedAddressException) {
                return BotDisconnect.of(BotDisconnect.Kind.CONNECT_FAILED, "Could not connect: " + clean(root.getMessage()), cause);
            }
            root = root.getCause();
        }
        return BotDisconnect.of(BotDisconnect.Kind.PROTOCOL_ERROR, "Internal exception: " + clean(String.valueOf(cause)), cause);
    }

    private static String clean(String s) {
        if (s == null) return "unknown";
        return s.length() > 300 ? s.substring(0, 300) : s;
    }

    @Override
    protected void channelRead0(ChannelHandlerContext ctx, Packet<?> packet) {
        Channel ch = channel;
        if (ch == null || !ch.isOpen() || closing) return;
        PacketListener listener = getPacketListener();
        if (listener == null) {
            bot.packetFailed(this, packet, new IllegalStateException("Received a packet before the packet listener was initialized"));
            return;
        }
        try {
            handle(packet, listener);
        } catch (RunningOnDifferentThreadException ignored) {
        } catch (Throwable t) {
            bot.packetFailed(this, packet, t);
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends PacketListener> void handle(Packet<T> packet, PacketListener listener) {
        packet.handle((T) listener);
    }

    @Override
    public void send(Packet<?> packet) {
        send(packet, null, true);
    }

    @Override
    public void send(Packet<?> packet, ChannelFutureListener listener) {
        send(packet, listener, true);
    }

    @Override
    public void send(Packet<?> packet, ChannelFutureListener listener, boolean flush) {
        Channel ch = channel;
        if (ch == null || !ch.isOpen() || closing) return;
        if (ch.eventLoop().inEventLoop()) {
            write(ch, packet, listener, flush);
        } else {
            ch.eventLoop().execute(() -> write(ch, packet, listener, flush));
        }
    }

    private void write(Channel ch, Packet<?> packet, ChannelFutureListener listener, boolean flush) {
        if (flush && corked) {
            flush = false;
            dirty = true;
        }
        if (listener != null) {
            ChannelFuture f = flush ? ch.writeAndFlush(packet) : ch.write(packet);
            f.addListener(listener);
        } else if (flush) {
            ch.writeAndFlush(packet, ch.voidPromise());
        } else {
            ch.write(packet, ch.voidPromise());
        }
    }

    @Override
    public void flushChannel() {
        Channel ch = channel;
        if (ch != null) ch.flush();
    }

    @Override
    public void disconnect(Component reason) {
        close(BotDisconnect.of(BotDisconnect.Kind.STOPPED, reason, null));
    }

    @Override
    public void disconnect(DisconnectionDetails details) {
        close(BotDisconnect.of(BotDisconnect.Kind.STOPPED, details == null ? null : details.reason(), null));
    }

    @Override
    public boolean isConnected() {
        Channel ch = channel;
        return ch != null && ch.isOpen();
    }

    @Override
    public boolean isConnecting() {
        return channel == null;
    }

    @Override
    public boolean isMemoryConnection() {
        return false;
    }

    @Override
    public <T extends PacketListener> void setupInboundProtocol(ProtocolInfo<T> protocol, T listener) {
        lean(protocol.id() == ConnectionProtocol.PLAY);
        super.setupInboundProtocol(protocol, listener);
    }

    private void lean(boolean play) {
        lean.arm(play && bot.options().lean());
    }

    @Override
    public void setEncryptionKey(Cipher decryptCipher, Cipher encryptCipher) {
        Channel ch = channel;
        if (ch == null) return;
        ch.pipeline().addBefore("splitter", "decrypt", new CipherDecoder(decryptCipher));
        ch.pipeline().addBefore("prepender", "encrypt", new CipherEncoder(encryptCipher));
    }

    @Override
    public void setupCompression(int threshold, boolean validateDecompressed) {
        Channel ch = channel;
        if (ch == null) return;
        lean.compression(threshold, validateDecompressed);
        ChannelPipeline p = ch.pipeline();
        if (threshold >= 0) {
            if (p.get("decompress") instanceof CompressionDecoder decoder) {
                decoder.setThreshold(threshold, validateDecompressed);
            } else {
                p.addAfter("splitter", "decompress", new CompressionDecoder(threshold, validateDecompressed));
            }
            if (p.get("compress") instanceof CompressionEncoder encoder) {
                encoder.setThreshold(threshold);
            } else {
                p.addAfter("prepender", "compress", new CompressionEncoder(threshold));
            }
        } else {
            if (p.get("decompress") instanceof CompressionDecoder) p.remove("decompress");
            if (p.get("compress") instanceof CompressionEncoder) p.remove("compress");
        }
    }

    @Override
    public void tick() {
    }

    @Override
    public void handleDisconnection() {
    }

    @Override
    public String toString() {
        return "HontunBotConnection[" + handshakeHost + ":" + handshakePort + "]";
    }
}
