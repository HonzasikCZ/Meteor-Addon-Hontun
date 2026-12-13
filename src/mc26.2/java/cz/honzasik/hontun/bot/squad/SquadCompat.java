package cz.honzasik.hontun.bot.squad;

import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.world.InteractionHand;

final class SquadCompat {
    static final Packet<?> SWING = new ServerboundSwingPacket(InteractionHand.MAIN_HAND);

    private SquadCompat() {
    }
}
