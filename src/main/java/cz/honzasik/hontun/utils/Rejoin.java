package cz.honzasik.hontun.utils;

import it.unimi.dsi.fastutil.Pair;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.misc.AutoReconnect;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

public final class Rejoin {
    private static final int DELAY_MS = 100;

    public record Target(ServerAddress address, ServerData server) {}

    private Rejoin() {}

    public static Target last() {
        try {
            AutoReconnect module = Modules.get().get(AutoReconnect.class);
            Pair<ServerAddress, ServerData> pair = module == null ? null : module.lastServerConnection;
            if (pair == null || pair.left() == null || pair.right() == null || pair.right().ip == null) return null;
            String ip = pair.right().ip;
            return new Target(ServerAddress.isValidAddress(ip) ? ServerAddress.parseString(ip) : pair.left(), pair.right());
        } catch (Throwable t) {
            return null;
        }
    }

    public static boolean autoReconnect() {
        try {
            AutoReconnect module = Modules.get().get(AutoReconnect.class);
            return module != null && module.isActive() && module.lastServerConnection != null;
        } catch (Throwable t) {
            return false;
        }
    }

    public static void now(ServerData server) {
        if (MCUtil.MC.level != null) MCUtil.MC.level.disconnect(ClientLevel.DEFAULT_QUIT_MESSAGE);
        MCUtil.MC.disconnect(new JoinMultiplayerScreen(new TitleScreen()), false);
        CompletableFuture.delayedExecutor(DELAY_MS, TimeUnit.MILLISECONDS).execute(() -> MCUtil.forceMainThread(() ->
                connect(new JoinMultiplayerScreen(new TitleScreen()), new Target(ServerAddress.parseString(server.ip), server))));
    }

    public static void connect(Screen parent, Target target) {
        ConnectScreen.startConnecting(parent == null ? new JoinMultiplayerScreen(new TitleScreen()) : parent, Minecraft.getInstance(),
                target.address(), target.server(), false, null);
    }
}
