package cz.honzasik.hontun.mixin.meteor.undo;

import meteordevelopment.meteorclient.systems.proxies.Proxy;
import meteordevelopment.meteorclient.systems.proxies.Proxies;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(value = Proxies.class, remap = false)
public interface ProxiesAccessor {
    @Accessor("proxies")
    List<Proxy> hontun$proxies();
}
