package cz.honzasik.hontun.mixin.client.multiplayer;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import cz.honzasik.hontun.gui.screen.server.ServerSearch;
import cz.honzasik.hontun.gui.screen.server.ServerSearchList;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerSelectionList.OnlineServerEntry.class)
public abstract class OnlineServerEntrySearchMixin {
    @Shadow @Final private JoinMultiplayerScreen screen;

    @WrapOperation(method = {"extractContent", "keyPressed", "mouseClicked"}, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ServerList;size()I"))
    private int hontun$visibleCount(ServerList servers, Operation<Integer> original) {
        if (ServerSearch.active(screen)
                && ((JoinMultiplayerScreenAccessor) (Object) screen).hontun$serverList() instanceof ServerSearchList results) {
            return results.hontun$visibleOnline();
        }
        return original.call(servers);
    }

    @Inject(method = "swap", at = @At("HEAD"), cancellable = true)
    private void hontun$swapVisible(int from, int to, CallbackInfo ci) {
        if (((JoinMultiplayerScreenAccessor) (Object) screen).hontun$serverList() instanceof ServerSearchList results) {
            ci.cancel();
            results.hontun$swapVisible(from, to);
        }
    }
}
