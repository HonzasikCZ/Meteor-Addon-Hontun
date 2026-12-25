package cz.honzasik.hontun.mixin.client.container;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import cz.honzasik.hontun.modules.ItemData;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.recipebook.GhostSlots;
import net.minecraft.client.gui.screens.recipebook.RecipeButton;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin({GuiGraphicsExtractor.class, GhostSlots.class, RecipeButton.class})
public abstract class ItemDataStackTooltipMixin {
    @WrapOperation(
            method = {
                    "setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V",
                    "extractTooltip(Lnet/minecraft/client/gui/GuiGraphicsExtractor;Lnet/minecraft/client/Minecraft;IILnet/minecraft/world/inventory/Slot;)V",
                    "getTooltipText(Lnet/minecraft/world/item/ItemStack;)Ljava/util/List;"
            },
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/Screen;getTooltipFromItem(Lnet/minecraft/client/Minecraft;Lnet/minecraft/world/item/ItemStack;)Ljava/util/List;")
    )
    private List<Component> hontun$appendStackData(Minecraft minecraft, ItemStack stack, Operation<List<Component>> original) {
        return ItemData.appendTo(original.call(minecraft, stack), stack);
    }
}
