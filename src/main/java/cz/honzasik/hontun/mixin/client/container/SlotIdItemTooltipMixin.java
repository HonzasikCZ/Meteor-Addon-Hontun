package cz.honzasik.hontun.mixin.client.container;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import cz.honzasik.hontun.utils.SlotId;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(AbstractContainerScreen.class)
public abstract class SlotIdItemTooltipMixin {
    @Shadow protected Slot hoveredSlot;

    @Shadow public abstract AbstractContainerMenu getMenu();

    @ModifyReturnValue(method = "getTooltipFromContainerItem", at = @At("RETURN"))
    private List<Component> hontun$appendSlotId(List<Component> original, ItemStack stack) {
        if (!SlotId.INSTANCE.enabled()) return original;
        if (hoveredSlot == null || stack.isEmpty() || original == null) return original;
        int slotId = getMenu().slots.indexOf(hoveredSlot);
        if (slotId < 0) return original;
        return SlotId.INSTANCE.appendItem(original, slotId);
    }
}
