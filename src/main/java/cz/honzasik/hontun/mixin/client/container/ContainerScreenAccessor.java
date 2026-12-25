package cz.honzasik.hontun.mixin.client.container;

import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AbstractContainerScreen.class)
public interface ContainerScreenAccessor {
    @Accessor("imageWidth")
    int hontun$imageWidth();

    @Accessor("imageHeight")
    int hontun$imageHeight();

    @Accessor("leftPos")
    int hontun$leftPos();

    @Accessor("topPos")
    int hontun$topPos();

    @Accessor("hoveredSlot")
    Slot hontun$hoveredSlot();

    @Accessor("skipNextRelease")
    void hontun$setSkipNextRelease(boolean skip);
}
