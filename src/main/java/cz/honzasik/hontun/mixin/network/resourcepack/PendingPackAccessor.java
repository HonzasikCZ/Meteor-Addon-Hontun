package cz.honzasik.hontun.mixin.network.resourcepack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.net.URL;
import java.util.UUID;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl$PackConfirmScreen$PendingRequest")
public interface PendingPackAccessor {
    @Accessor("id")
    UUID hontun$id();

    @Accessor("url")
    URL hontun$url();

    @Accessor("hash")
    String hontun$hash();
}
