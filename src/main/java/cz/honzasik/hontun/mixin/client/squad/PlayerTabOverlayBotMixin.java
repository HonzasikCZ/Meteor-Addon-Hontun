package cz.honzasik.hontun.mixin.client.squad;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import cz.honzasik.hontun.bot.squad.Squad;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import net.minecraft.client.multiplayer.PlayerInfo;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;

@Mixin(PlayerTabOverlay.class)
public abstract class PlayerTabOverlayBotMixin {
    @WrapOperation(
            method = "extractRenderState",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;fill(IIIII)V", ordinal = 2)
    )
    private void hontun$botRowBackground(GuiGraphicsExtractor graphics, int x1, int y1, int x2, int y2, int color,
                                         Operation<Void> original, @Local(index = 5) List<PlayerInfo> playerInfos, @Local(index = 22) int i) {
        if (i >= 0 && i < playerInfos.size()) {
            PlayerInfo info = playerInfos.get(i);
            if (info != null && info.getProfile() != null && Squad.isBot(info.getProfile().name())) {
                original.call(graphics, x1, y1, x2, y2, 0xC03366EE);
                return;
            }
        }
        original.call(graphics, x1, y1, x2, y2, color);
    }
}
