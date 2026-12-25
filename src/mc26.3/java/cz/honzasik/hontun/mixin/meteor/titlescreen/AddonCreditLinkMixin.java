package cz.honzasik.hontun.mixin.meteor.titlescreen;

import com.mojang.blaze3d.Blaze3D;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.gui.screen.HontunInfoScreen;
import cz.honzasik.hontun.gui.widget.NewsDot;
import cz.honzasik.hontun.utils.HontunUpdate;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.gui.GuiThemes;
import meteordevelopment.meteorclient.utils.player.TitleScreenCredits;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.lang.reflect.Field;
import java.net.URI;
import java.util.List;

@Mixin(value = TitleScreenCredits.class, remap = false)
public abstract class AddonCreditLinkMixin {

    @Inject(method = "render", at = @At("TAIL"))
    private static void hontun$markNews(GuiGraphicsExtractor graphics, CallbackInfo ci) {
        if (!HontunUpdate.unseen()) return;
        try {
            int[] box = hontun$credit();
            if (box != null) NewsDot.draw(graphics, box[0] - 7, box[1] + 2);
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private static int[] hontun$credit() throws ReflectiveOperationException {
        if (MeteorClient.mc.gui.screen() == null) return null;
        Field creditsField = TitleScreenCredits.class.getDeclaredField("credits");
        creditsField.setAccessible(true);
        List<?> credits = (List<?>) creditsField.get(null);
        if (credits == null) return null;
        int step = MeteorClient.mc.font.lineHeight + 2, y = 3;
        for (Object credit : credits) {
            Field addonField = credit.getClass().getDeclaredField("addon");
            addonField.setAccessible(true);
            if (addonField.get(credit) == Hontun.ADDON) {
                Field textField = credit.getClass().getDeclaredField("text");
                textField.setAccessible(true);
                Component text = (Component) textField.get(credit);
                int width;
                synchronized (text) {
                    width = MeteorClient.mc.font.width(text);
                }
                return new int[]{MeteorClient.mc.gui.screen().width - 3 - width, y, width, step};
            }
            y += step;
        }
        return null;
    }

    @Inject(method = "onClicked", at = @At("HEAD"), cancellable = true)
    private static void hontun$openRepo(double mouseX, double mouseY, CallbackInfoReturnable<Boolean> cir) {
        try {
            int[] box = hontun$credit();
            if (box == null || mouseX < box[0] || mouseX > box[0] + box[2] || mouseY < box[1] || mouseY > box[1] + box[3]) return;
            MeteorClient.mc.gui.setScreen(new HontunInfoScreen(GuiThemes.get(), url -> Blaze3D.openUri(URI.create(url))));
            cir.setReturnValue(true);
        } catch (Throwable ignored) {
        }
    }
}
