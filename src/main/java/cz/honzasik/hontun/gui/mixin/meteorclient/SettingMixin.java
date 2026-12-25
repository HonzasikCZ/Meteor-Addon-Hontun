package cz.honzasik.hontun.gui.mixin.meteorclient;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import cz.honzasik.hontun.gui.util.SettingWatcher;
import meteordevelopment.meteorclient.settings.Setting;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Setting.class)
public class SettingMixin {
    @ModifyReturnValue(method = "get", at = @At("RETURN"))
    private Object onGet(Object value) {
        SettingWatcher.touch((Setting<?>) (Object) this);
        return value;
    }
}
