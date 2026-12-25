package cz.honzasik.hontun.mixin.network.traffic;

import com.llamalad7.mixinextras.sugar.Local;
import cz.honzasik.hontun.utils.TrafficMeter;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.PacketDecoder;
import net.minecraft.network.protocol.Packet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

@Mixin(PacketDecoder.class)
public abstract class PacketDecoderTrafficMixin {
    @Inject(method = "decode", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/profiling/jfr/JvmProfiler;onPacketReceived(Lnet/minecraft/network/ConnectionProtocol;Lnet/minecraft/network/protocol/PacketType;Ljava/net/SocketAddress;I)V"))
    private void hontun$countTraffic(ChannelHandlerContext ctx, ByteBuf input, List<Object> out, CallbackInfo ci, @Local Packet<?> packet, @Local int bytes) {
        TrafficMeter.received(ctx.channel(), packet, bytes);
    }
}
