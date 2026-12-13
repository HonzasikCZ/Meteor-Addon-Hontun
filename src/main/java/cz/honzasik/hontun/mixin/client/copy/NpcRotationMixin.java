package cz.honzasik.hontun.mixin.client.copy;

import cz.honzasik.hontun.copy.capture.NpcWatch;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class NpcRotationMixin {
    @Inject(method = "handleAddEntity", at = @At("TAIL"))
    private void hontun$npcAdded(ClientboundAddEntityPacket packet, CallbackInfo ci) {
        NpcWatch.added(packet.getId(), packet.getYRot(), packet.getXRot());
    }

    @Inject(method = "handleEntityPositionSync", at = @At("TAIL"))
    private void hontun$npcSynced(ClientboundEntityPositionSyncPacket packet, CallbackInfo ci) {
        NpcWatch.moved(packet.id(), true, true);
    }

    @Inject(method = "handleTeleportEntity", at = @At("TAIL"))
    private void hontun$npcTeleported(ClientboundTeleportEntityPacket packet, CallbackInfo ci) {
        NpcWatch.moved(packet.id(), true, true);
    }

    @Inject(method = "handleMoveEntity", at = @At("TAIL"))
    private void hontun$npcMoved(ClientboundMoveEntityPacket packet, CallbackInfo ci) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null) NpcWatch.moved(packet.getEntity(mc.level), false, packet.hasRotation());
    }
}
