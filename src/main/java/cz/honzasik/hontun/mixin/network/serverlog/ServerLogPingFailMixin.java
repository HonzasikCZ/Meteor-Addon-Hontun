package cz.honzasik.hontun.mixin.network.serverlog;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import cz.honzasik.hontun.serverlog.PingRound;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerStatusPinger;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.EventLoopGroupHolder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerStatusPinger.class)
public abstract class ServerLogPingFailMixin {
    @WrapMethod(method = "pingServer")
    private void hontun$watchPing(ServerData data, Runnable onPersistentDataChange, Runnable onPongResponse, EventLoopGroupHolder eventLoopGroupHolder, Operation<Void> original) {
        PingRound.started(this, data);
        try {
            original.call(data, onPersistentDataChange, onPongResponse, eventLoopGroupHolder);
        } catch (Throwable t) {
            PingRound.failed(this, data);
            throw t;
        }
    }

    @Inject(method = "onPingFailed", at = @At("HEAD"))
    private void hontun$logFailure(Component reason, ServerData data, CallbackInfo ci) {
        PingRound.failed(this, data);
    }
}
