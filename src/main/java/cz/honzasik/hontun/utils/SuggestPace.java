package cz.honzasik.hontun.utils;

import meteordevelopment.meteorclient.events.game.GameJoinedEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundCommandSuggestionsPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundCommandSuggestionPacket;

public final class SuggestPace {
    private static final int REQUEST = 10;
    private static final int MESSAGE = 20;
    private static final int CEILING = 100;
    private static final double DROP_PER_NANO = 20 / 1e9;
    private static final long GAP = 90_000_000L;
    private static final long ANSWER = 750_000_000L;

    private double load;
    private long measured = System.nanoTime();
    private long asked = measured - ANSWER;
    private boolean open;

    public synchronized boolean ready(boolean careful) {
        long now = System.nanoTime(), since = now - asked;
        if (since < GAP) return false;
        if (!careful) {
            load = 0;
            return true;
        }
        if (open && since < ANSWER) return false;
        drop(now);
        return load + REQUEST <= CEILING;
    }

    public synchronized void sent(Packet<?> packet) {
        boolean request = packet instanceof ServerboundCommandSuggestionPacket;
        boolean message = packet instanceof ServerboundChatPacket || packet instanceof ServerboundChatCommandPacket || packet instanceof ServerboundChatCommandSignedPacket;
        if (!request && !message) return;
        long now = System.nanoTime();
        drop(now);
        load += request ? REQUEST : MESSAGE;
        if (request) {
            asked = now;
            open = true;
        }
    }

    public synchronized void answered() {
        open = false;
    }

    private void drop(long now) {
        load = Math.max(0, load - (now - measured) * DROP_PER_NANO);
        measured = now;
    }

    @EventHandler
    private synchronized void onJoined(GameJoinedEvent event) {
        load = 0;
        open = false;
    }

    @EventHandler
    private void onSent(PacketEvent.Sent event) {
        if (main(event.connection)) sent(event.packet);
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (event.packet instanceof ClientboundCommandSuggestionsPacket && main(event.connection)) answered();
    }

    private static boolean main(Connection connection) {
        ClientPacketListener c = Minecraft.getInstance().getConnection();
        return c != null && connection != null && connection.getPacketListener() == c;
    }
}
