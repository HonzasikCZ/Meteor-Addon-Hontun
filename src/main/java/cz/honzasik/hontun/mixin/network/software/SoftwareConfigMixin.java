package cz.honzasik.hontun.mixin.network.software;

import cz.honzasik.hontun.commands.PlayerRoster;
import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.mixin.network.custompayload.ClientListenerConnectionAccessor;
import cz.honzasik.hontun.modules.ChannelFetcher;
import cz.honzasik.hontun.utils.ScanTarget;
import cz.honzasik.hontun.utils.ServerSoftware;
import cz.honzasik.hontun.utils.Session;
import cz.honzasik.hontun.utils.VersionKeeper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientConfigurationPacketListenerImpl;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.configuration.ClientboundFinishConfigurationPacket;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ClientConfigurationPacketListenerImpl.class)
public abstract class SoftwareConfigMixin {
    @Inject(method = "<init>", at = @At("TAIL"))
    private void hontun$reset(CallbackInfo ci) {
        ServerSoftware.resetConfig();
        Session.switched();
        VersionKeeper.clear();
        ChannelFetcher.switched();
        PluginScanner.INSTANCE.reset(ScanTarget.MAIN);
        PlayerRoster.INSTANCE.reset(ScanTarget.MAIN);
        ServerData data = Minecraft.getInstance().getCurrentServer();
        Connection conn = ((ClientListenerConnectionAccessor) (Object) this).hontun$getConnection();
        ChannelFetcher.onConfigStart(data == null ? null : data.ip, conn);
    }

    @Inject(method = "handleRegistryData", at = @At("HEAD"))
    private void hontun$registry(ClientboundRegistryDataPacket packet, CallbackInfo ci) {
        ServerSoftware.onRegistry(packet);
    }

    @Inject(method = "handleConfigurationFinished", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/Connection;send(Lnet/minecraft/network/protocol/Packet;)V"), require = 0)
    private void hontun$registerChannels(ClientboundFinishConfigurationPacket packet, CallbackInfo ci) {
        ChannelFetcher.onConfigEnd(((ClientListenerConnectionAccessor) (Object) this).hontun$getConnection());
    }
}
