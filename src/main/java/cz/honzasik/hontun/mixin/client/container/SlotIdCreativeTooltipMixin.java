package cz.honzasik.hontun.mixin.client.container;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import cz.honzasik.hontun.utils.SlotId;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(CreativeModeInventoryScreen.class)
public abstract class SlotIdCreativeTooltipMixin extends AbstractContainerScreen<CreativeModeInventoryScreen.ItemPickerMenu> {
    protected SlotIdCreativeTooltipMixin() {
        super(null, null, null);
    }

    @ModifyReturnValue(method = "getTooltipFromContainerItem", at = @At("RETURN"))
    private List<Component> hontun$appendCreativeSlotId(List<Component> original, ItemStack stack) {
        if (!SlotId.INSTANCE.enabled()) return original;
        if (hoveredSlot == null || stack.isEmpty() || original == null) return original;
        int slotId = getMenu().slots.indexOf(hoveredSlot);
        if (slotId < 0) slotId = hoveredSlot.index;
        return SlotId.INSTANCE.appendItem(original, slotId);
    }
}
