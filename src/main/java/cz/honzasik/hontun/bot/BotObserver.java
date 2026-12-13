package cz.honzasik.hontun.bot;

import net.minecraft.network.protocol.Packet;

public interface BotObserver {
    default void onPhase(BotClient bot, BotPhase from, BotPhase to) {
    }

    default void onPacket(BotClient bot, BotPhase phase, Packet<?> packet) {
    }

    default void onText(BotClient bot, BotText text) {
    }

    default void onEvent(BotClient bot, BotEvent event, String detail) {
    }

    default void onTick(BotClient bot) {
    }

    default void onClosed(BotClient bot, BotDisconnect reason) {
    }
}
