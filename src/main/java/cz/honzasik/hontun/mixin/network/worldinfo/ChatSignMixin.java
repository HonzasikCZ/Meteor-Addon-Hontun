package cz.honzasik.hontun.mixin.network.worldinfo;

import cz.honzasik.hontun.utils.WorldInfo;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientPacketListener.class)
public abstract class ChatSignMixin {
    @Inject(method = "handlePlayerChat", at = @At("HEAD"))
    private void hontun$chatSigned(ClientboundPlayerChatPacket packet, CallbackInfo ci) {
        try {
            WorldInfo.chat(packet.signature() != null);
        } catch (Throwable ignored) {
        }
    }
}
