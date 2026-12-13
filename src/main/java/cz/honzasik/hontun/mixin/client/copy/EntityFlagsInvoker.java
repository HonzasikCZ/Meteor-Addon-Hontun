package cz.honzasik.hontun.mixin.client.copy;

import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Entity.class)
public interface EntityFlagsInvoker {
    @Invoker("getSharedFlag")
    boolean hontun$sharedFlag(int flag);
}
