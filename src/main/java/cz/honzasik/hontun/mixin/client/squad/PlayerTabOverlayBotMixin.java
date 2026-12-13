package cz.honzasik.hontun.mixin.client.squad;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import cz.honzasik.hontun.bot.squad.Squad;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayBotMixin {
    @WrapOperation(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/network/chat/Component;III)V")
    )
    private void hontun$botNameBackground(GuiGraphicsExtractor graphics, Font font, Component name, int x, int y, int color,
                                          Operation<Void> original, @Local PlayerInfo info) {
        if (info != null && info.getProfile() != null && Squad.isBot(info.getProfile().name())) {
            graphics.fill(x - 1, y, x + font.width(name) + 1, y + 8, 0xC03366EE);
        }
        original.call(graphics, font, name, x, y, color);
    }
}
