package cz.honzasik.hontun.bot.squad;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundPunchPacket;

final class SquadCompat {
    static final Packet<?> SWING = ServerboundPunchPacket.INSTANCE;

    private SquadCompat() {
    }
}
