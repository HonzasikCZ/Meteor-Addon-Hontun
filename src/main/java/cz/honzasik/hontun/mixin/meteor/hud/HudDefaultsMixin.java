package cz.honzasik.hontun.mixin.meteor.hud;

import cz.honzasik.hontun.gui.hud.Overlays;
import meteordevelopment.meteorclient.systems.hud.Hud;
import net.minecraft.nbt.CompoundTag;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(value = Hud.class, remap = false)
public abstract class HudDefaultsMixin {
    @Inject(method = "resetToDefaultElementsImpl()V", at = @At("TAIL"))
    private void hontun$placeOverlays(CallbackInfo ci) {
        Overlays.placeAll((Hud) (Object) this);
    }

    @Inject(method = "toTag()Lnet/minecraft/nbt/CompoundTag;", at = @At("RETURN"))
    private void hontun$rememberOverlays(CallbackInfoReturnable<CompoundTag> cir) {
        Overlays.write(cir.getReturnValue());
    }

    @Inject(method = "fromTag(Lnet/minecraft/nbt/CompoundTag;)Lmeteordevelopment/meteorclient/systems/hud/Hud;", at = @At("RETURN"))
    private void hontun$placeNewOverlays(CompoundTag tag, CallbackInfoReturnable<Hud> cir) {
        if (tag.contains("__version__")) Overlays.read((Hud) (Object) this, tag);
    }
}
