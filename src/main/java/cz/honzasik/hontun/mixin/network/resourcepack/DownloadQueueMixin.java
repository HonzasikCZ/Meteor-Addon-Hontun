package cz.honzasik.hontun.mixin.network.resourcepack;

import cz.honzasik.hontun.utils.PackTracker;
import net.minecraft.server.packs.DownloadQueue;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

@Mixin(DownloadQueue.class)
public abstract class DownloadQueueMixin {
    @Inject(method = "downloadBatch", at = @At("HEAD"))
    private void hontun$order(DownloadQueue.BatchConfig config, Map<UUID, DownloadQueue.DownloadRequest> requests, CallbackInfoReturnable<CompletableFuture<DownloadQueue.BatchResult>> cir) {
        if (config.listener() instanceof PackTracker.Tracked tracked) tracked.order(requests.keySet());
    }
}
