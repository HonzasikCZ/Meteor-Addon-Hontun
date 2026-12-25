package cz.honzasik.hontun.mixin.client.copy;

import cz.honzasik.hontun.copy.item.MenuFreeze;
import net.minecraft.client.KeyboardHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(KeyboardHandler.class)
public abstract class FrozenCharTypedMixin {
    @Inject(method = "charTyped", at = @At("HEAD"), cancellable = true)
    private void hontun$frozenCharTyped(CallbackInfo ci) {
        if (MenuFreeze.INSTANCE.blocksInput()) ci.cancel();
    }
}
