package cz.honzasik.hontun.mixin.client.container;

import cz.honzasik.hontun.utils.SlotId;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractContainerScreen.class)
public abstract class SlotIdEmptyTooltipMixin {
    @Shadow protected Slot hoveredSlot;

    @Shadow public abstract AbstractContainerMenu getMenu();

    @Inject(method = "extractTooltip", at = @At("HEAD"))
    private void hontun$slotIdEmptyTooltip(GuiGraphicsExtractor extractor, int mouseX, int mouseY, CallbackInfo ci) {
        if (!SlotId.INSTANCE.enabled()) return;
        if (hoveredSlot == null || !hoveredSlot.getItem().isEmpty() || !getMenu().getCarried().isEmpty()) return;
        int slotId = getMenu().slots.indexOf(hoveredSlot);
        if (slotId < 0) return;
        extractor.setTooltipForNextFrame(SlotId.INSTANCE.emptySlot(slotId), mouseX, mouseY);
    }
}
