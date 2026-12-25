package cz.honzasik.hontun.mixin.client.copy;

import cz.honzasik.hontun.copy.item.MenuFreeze;
import cz.honzasik.hontun.mixin.client.multiplayer.ScreenInvoker;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public abstract class MenuFreezeButtonMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void hontun$menuFreezeButton(CallbackInfo ci) {
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        if (!MenuFreeze.INSTANCE.shows(self)) return;
        ((ScreenInvoker) self).hontun$addRenderableWidget(MenuFreeze.INSTANCE.widget(self));
    }

    @Inject(method = "slotClicked(Lnet/minecraft/world/inventory/Slot;IILnet/minecraft/world/inventory/ContainerInput;)V", at = @At("HEAD"), cancellable = true)
    private void hontun$frozenSlotClick(CallbackInfo ci) {
        if (MenuFreeze.INSTANCE.isFrozen((AbstractContainerScreen<?>) (Object) this)) ci.cancel();
    }
}
