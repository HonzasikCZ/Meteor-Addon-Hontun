package cz.honzasik.hontun.mixin.client.copy;

import cz.honzasik.hontun.copy.MenuButton;
import cz.honzasik.hontun.mixin.client.multiplayer.ScreenInvoker;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public abstract class MenuCopyButtonMixin {
    @Inject(method = "init", at = @At("TAIL"))
    private void hontun$menuCopyButton(CallbackInfo ci) {
        AbstractContainerScreen<?> self = (AbstractContainerScreen<?>) (Object) this;
        if (!MenuButton.INSTANCE.shows(self)) return;
        for (AbstractWidget widget : MenuButton.INSTANCE.widgets(self)) ((ScreenInvoker) self).hontun$addRenderableWidget(widget);
    }
}
