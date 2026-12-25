package cz.honzasik.hontun.mixin.client.container;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import cz.honzasik.hontun.modules.ItemData;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(CreativeModeInventoryScreen.class)
public abstract class ItemDataCreativeTooltipMixin extends AbstractContainerScreen<CreativeModeInventoryScreen.ItemPickerMenu> {
    protected ItemDataCreativeTooltipMixin() {
        super(null, null, null);
    }

    @ModifyReturnValue(method = "getTooltipFromContainerItem", at = @At("RETURN"))
    private List<Component> hontun$appendCreativeItemData(List<Component> original, ItemStack stack) {
        return ItemData.appendTo(original, stack);
    }
}
