package cz.honzasik.hontun.mixin.client.chat;

import cz.honzasik.hontun.gui.chat.MessageCard;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChatScreen.class)
public class ChatCardMixin {
    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void hontun$cardPressed(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (MessageCard.pressed((ChatScreen) (Object) this, event)) cir.setReturnValue(true);
    }

    @Inject(method = "mouseClicked", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/input/MouseButtonEvent;button()I", ordinal = 0), cancellable = true)
    private void hontun$askMessage(MouseButtonEvent event, boolean doubleClick, CallbackInfoReturnable<Boolean> cir) {
        if (MessageCard.ask((ChatScreen) (Object) this, event)) cir.setReturnValue(true);
    }

    @Inject(method = "mouseScrolled", at = @At("HEAD"), cancellable = true)
    private void hontun$cardScrolled(double x, double y, double scrollX, double scrollY, CallbackInfoReturnable<Boolean> cir) {
        if (MessageCard.scrolled((ChatScreen) (Object) this, x, y)) cir.setReturnValue(true);
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void hontun$cardClosed(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        if (event.isEscape() && MessageCard.escape((ChatScreen) (Object) this)) cir.setReturnValue(true);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void hontun$drawCard(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        MessageCard.draw((ChatScreen) (Object) this, graphics, mouseX, mouseY);
    }

    @Inject(method = "removed", at = @At("HEAD"))
    private void hontun$forgetCard(CallbackInfo ci) {
        MessageCard.close((ChatScreen) (Object) this);
    }
}
