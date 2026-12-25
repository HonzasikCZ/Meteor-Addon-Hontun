package cz.honzasik.hontun.mixin.client.multiplayer;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import cz.honzasik.hontun.gui.screen.server.ServerListPanel;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Renderable;
import net.minecraft.client.gui.screens.Screen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Screen.class)
public abstract class ScreenLayerMixin {
    @WrapOperation(method = "extractRenderState", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/components/Renderable;extractRenderState(Lnet/minecraft/client/gui/GuiGraphicsExtractor;IIF)V"))
    private void hontun$noHoverUnderLayer(Renderable widget, GuiGraphicsExtractor g, int mouseX, int mouseY, float delta, Operation<Void> original) {
        ServerListPanel layer = ServerListPanel.layer(this);
        if (layer == null || widget == layer) original.call(widget, g, mouseX, mouseY, delta);
        else original.call(widget, g, -1, -1, delta);
    }
}
