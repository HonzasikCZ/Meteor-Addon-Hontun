package cz.honzasik.hontun.utils;


import com.mojang.brigadier.CommandDispatcher;
import cz.honzasik.hontun.mixin.network.custompayload.ClientListenerConnectionAccessor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.protocol.Packet;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

public abstract class ScanTarget {
    public static final ScanTarget MAIN = new Main();

    private static final AtomicReference<ScanTarget> SCOUT = new AtomicReference<>();

    private final SuggestPace pace = new SuggestPace();

    public final SuggestPace pace() {
        return pace;
    }

    public final boolean ready() {
        CommandDispatcher<?> tree = commands();
        return pace.ready(ServerSoftware.beforeFlattening() || tree == null || tree.getRoot().getChildren().isEmpty());
    }

    public abstract boolean live();

    public abstract boolean send(Packet<?> packet);

    public abstract CommandDispatcher<?> commands();

    public abstract List<String> players(boolean listedOnly);

    public abstract String selfName();

    public abstract InetSocketAddress remote();

    public abstract ServerData server();

    public abstract String brand();

    public abstract boolean chat();

    public boolean positioned() {
        return false;
    }

    public double x() {
        return 0.0;
    }

    public double z() {
        return 0.0;
    }

    public int viewDistance() {
        return -1;
    }

    public static ScanTarget scout() {
        return SCOUT.get();
    }

    public static void scout(ScanTarget target) {
        SCOUT.set(target);
    }

    public static void release(ScanTarget target) {
        SCOUT.compareAndSet(target, null);
    }

    public static ScanTarget detached() {
        ScanTarget s = SCOUT.get();
        return s != null && Minecraft.getInstance().getConnection() == null ? s : null;
    }

    public static ServerData currentServer() {
        ServerData d = Minecraft.getInstance().getCurrentServer();
        if (d != null) return d;
        ScanTarget s = detached();
        return s == null ? null : s.server();
    }

    public static String ownName() {
        ScanTarget s = detached();
        if (s != null) return s.selfName();
        User u = Minecraft.getInstance().getUser();
        return u == null ? null : u.getName();
    }

    public static String detachedBrand() {
        ScanTarget s = detached();
        return s == null ? null : s.brand();
    }

    public static CommandDispatcher<?> currentCommands() {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        if (c != null) return c.getCommands();
        ScanTarget s = detached();
        return s == null ? null : s.commands();
    }

    public static int renderDistance(int fallback) {
        ScanTarget s = detached();
        if (s != null && s.viewDistance() > 0) return s.viewDistance();
        Minecraft mc = Minecraft.getInstance();
        return mc.options == null ? fallback : mc.options.renderDistance().get();
    }

    private static final class Main extends ScanTarget {
        private static ClientPacketListener conn() {
            return Minecraft.getInstance().getConnection();
        }

        @Override
        public boolean live() {
            return conn() != null;
        }

        @Override
        public boolean send(Packet<?> packet) {
            ClientPacketListener c = conn();
            if (c == null) return false;
            c.send(packet);
            return true;
        }

        @Override
        public CommandDispatcher<?> commands() {
            ClientPacketListener c = conn();
            return c == null ? null : c.getCommands();
        }

        @Override
        public List<String> players(boolean listedOnly) {
            ClientPacketListener c = conn();
            if (c == null) return List.of();
            Collection<PlayerInfo> all = listedOnly ? c.getListedOnlinePlayers() : c.getOnlinePlayers();
            List<String> out = new ArrayList<>(all.size());
            for (PlayerInfo pi : all) out.add(pi.getProfile().name());
            return out;
        }

        @Override
        public String selfName() {
            Minecraft mc = Minecraft.getInstance();
            return mc.player != null ? mc.player.getName().getString() : "";
        }

        @Override
        public InetSocketAddress remote() {
            try {
                ClientPacketListener c = conn();
                if (c == null) return null;
                SocketAddress a = ((ClientListenerConnectionAccessor) (Object) c).hontun$getConnection().getRemoteAddress();
                return a instanceof InetSocketAddress isa && isa.getAddress() != null ? isa : null;
            } catch (Throwable t) {
                return null;
            }
        }

        @Override
        public ServerData server() {
            return Minecraft.getInstance().getCurrentServer();
        }

        @Override
        public String brand() {
            ClientPacketListener c = conn();
            return c == null ? null : c.serverBrand();
        }

        @Override
        public boolean chat() {
            return true;
        }
    }
}
