package cz.honzasik.hontun.mixin.client.hud;

import net.minecraft.client.gui.Hud;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Hud.class)
public interface HudTimersAccessor {
    @Accessor("overlayMessageTime")
    int hontun$overlayMessageTime();

    @Accessor("toolHighlightTimer")
    int hontun$toolHighlightTimer();
}
