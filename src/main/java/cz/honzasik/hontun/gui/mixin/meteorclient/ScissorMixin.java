package cz.honzasik.hontun.gui.mixin.meteorclient;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import meteordevelopment.meteorclient.gui.renderer.Scissor;
import meteordevelopment.meteorclient.mixininterface.IGpuDevice;
import meteordevelopment.meteorclient.utils.Utils;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = Scissor.class, remap = false)
public abstract class ScissorMixin {
    @WrapOperation(method = "push", at = @At(value = "INVOKE", target = "Lmeteordevelopment/meteorclient/mixininterface/IGpuDevice;meteor$pushScissor(IIII)V"))
    private void hontun$keepOnScreen(IGpuDevice device, int x, int y, int width, int height, Operation<Void> original) {
        int left = Math.max(x, 0);
        int bottom = Math.max(y, 0);
        int right = Math.min(x + width, Utils.getWindowWidth());
        int top = Math.min(y + height, Utils.getWindowHeight());
        original.call(device, left, bottom, Math.max(right - left, 0), Math.max(top - bottom, 0));
    }
}
