package cz.honzasik.hontun.copy.capture;

import cz.honzasik.hontun.Hontun;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.resolver.ResolvedServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.multiplayer.resolver.ServerNameResolver;
import net.minecraft.network.Connection;
import net.minecraft.network.DisconnectionDetails;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.ResolutionContext;
import net.minecraft.network.chat.contents.objects.PlayerSprite;
import net.minecraft.network.protocol.ping.ClientboundPongResponsePacket;
import net.minecraft.network.protocol.status.ClientStatusPacketListener;
import net.minecraft.network.protocol.status.ClientboundStatusResponsePacket;
import net.minecraft.network.protocol.status.ServerboundStatusRequestPacket;
import net.minecraft.server.network.EventLoopGroupHolder;

import java.net.InetSocketAddress;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

public final class MotdPing {
    public static final long TIMEOUT_MS = 30_000L;
    private static final int REASON_CAP = 160;
    private static final AtomicBoolean RUNNING = new AtomicBoolean();

    public record Result(Component motd, String error) {}

    private static final class Failure extends RuntimeException {
        Failure(String message) {
            super(message, null, false, false);
        }
    }

    private MotdPing() {}

    public static boolean start(String ip, boolean nativeTransport, Consumer<Result> done) {
        if (!RUNNING.compareAndSet(false, true)) return false;
        Thread thread = new Thread(() -> run(ip, nativeTransport, done), "Hontun MOTD ping");
        thread.setDaemon(true);
        thread.start();
        return true;
    }

    private static void run(String ip, boolean nativeTransport, Consumer<Result> done) {
        Result result;
        try {
            result = ping(ip, nativeTransport);
        } catch (Throwable t) {
            result = new Result(null, reason(t));
        }
        RUNNING.set(false);
        if (result.error() != null) Hontun.LOG.info("[Hontun] Reading the MOTD of {} failed: {}", ip, result.error());
        Result r = result;
        Minecraft.getInstance().execute(() -> {
            try {
                done.accept(r);
            } catch (Throwable t) {
                Hontun.LOG.warn("[Hontun] MOTD copy failed", t);
            }
        });
    }

    private static Result ping(String ip, boolean nativeTransport) throws InterruptedException {
        ServerAddress address = ServerAddress.parseString(ip);
        InetSocketAddress target = ServerNameResolver.DEFAULT.resolveAddress(address).map(ResolvedServerAddress::asInetSocketAddress).orElse(null);
        if (target == null) return new Result(null, cap("unknown host " + address.getHost()));
        Connection connection;
        try {
            connection = Connection.connectToServer(target, EventLoopGroupHolder.remote(nativeTransport), null);
        } catch (Throwable t) {
            return new Result(null, reason(t));
        }
        CompletableFuture<Component> motd = new CompletableFuture<>();
        for (int i = 0; i < 200 && connection.isConnecting(); i++) Thread.sleep(5L);
        try {
            connection.initiateServerboundStatusConnection(address.getHost(), address.getPort(), new Listener(connection, motd));
            connection.send(ServerboundStatusRequestPacket.INSTANCE);
            long deadline = System.currentTimeMillis() + TIMEOUT_MS;
            while (!motd.isDone() && connection.isConnected() && System.currentTimeMillis() < deadline) Thread.sleep(50L);
            if (!motd.isDone()) {
                if (connection.isConnected()) return new Result(null, "the server did not answer within " + TIMEOUT_MS / 1000 + " seconds");
                DisconnectionDetails details = connection.getDisconnectionDetails();
                String why = details == null ? "" : details.reason().getString();
                return new Result(null, why.isBlank() ? "the server closed the connection" : cap(why));
            }
            try {
                return new Result(motd.join(), null);
            } catch (CompletionException e) {
                return new Result(null, reason(e.getCause() == null ? e : e.getCause()));
            }
        } finally {
            if (connection.isConnected()) connection.disconnect(Component.translatable("multiplayer.status.finished"));
        }
    }

    private static ResolutionContext sanitizer() {
        return ResolutionContext.builder()
            .withObjectInfoValidator(info -> !(info instanceof PlayerSprite))
            .setDepthLimit(16)
            .setDepthLimitBehavior(ResolutionContext.LimitBehavior.DISCARD_REMAINING)
            .build();
    }

    private static String reason(Throwable t) {
        if (t instanceof Failure) return t.getMessage();
        String message = t.getMessage();
        return cap(message == null || message.isBlank() ? t.getClass().getSimpleName() : message);
    }

    private static String cap(String s) {
        String one = s.replace('\n', ' ').replace('\r', ' ').strip();
        if (one.endsWith(".")) one = one.substring(0, one.length() - 1);
        return one.length() > REASON_CAP ? one.substring(0, REASON_CAP) + "..." : one;
    }

    private static final class Listener implements ClientStatusPacketListener {
        private final Connection connection;
        private final CompletableFuture<Component> motd;

        Listener(Connection connection, CompletableFuture<Component> motd) {
            this.connection = connection;
            this.motd = motd;
        }

        @Override
        public void handleStatusResponse(ClientboundStatusResponsePacket packet) {
            try {
                motd.complete(ComponentUtils.resolve(sanitizer(), packet.status().description()));
            } catch (Throwable t) {
                Hontun.LOG.warn("[Hontun] Could not read the MOTD from the status response", t);
                motd.completeExceptionally(new Failure("the MOTD in the server's answer could not be read"));
            }
            connection.disconnect(Component.translatable("multiplayer.status.finished"));
        }

        @Override
        public void handlePongResponse(ClientboundPongResponsePacket packet) {
        }

        @Override
        public void onDisconnect(DisconnectionDetails details) {
            motd.completeExceptionally(new Failure(cap(details.reason().getString())));
        }

        @Override
        public boolean isAcceptingMessages() {
            return connection.isConnected();
        }
    }
}
