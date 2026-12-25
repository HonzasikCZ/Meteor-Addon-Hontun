package cz.honzasik.hontun.mixin.network.resourcepack;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.gui.pack.PackPrompt;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(targets = "net.minecraft.client.multiplayer.ClientCommonPacketListenerImpl$PackConfirmScreen")
public abstract class PackConfirmScreenMixin extends ConfirmScreen {
    @Unique private PackPrompt hontun$prompt;

    private PackConfirmScreenMixin(BooleanConsumer callback, Component title, Component message) {
        super(callback, title, message);
    }

    @Inject(method = "<init>", at = @At("TAIL"))
    private void hontun$offers(ClientCommonPacketListenerImpl listener, Minecraft minecraft, Screen parent, List<?> requests, boolean required, Component prompt, CallbackInfo ci) {
        try {
            List<PackPrompt.Offer> offers = new ArrayList<>();
            for (Object o : requests) {
                PendingPackAccessor p = (PendingPackAccessor) o;
                offers.add(new PackPrompt.Offer(p.hontun$id(), p.hontun$url().toString(), p.hontun$hash()));
            }
            hontun$prompt = new PackPrompt(this, offers, required, prompt, callback);
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not read the resource pack prompt", t);
        }
    }

    @Override
    protected void init() {
        if (hontun$prompt == null) {
            super.init();
            return;
        }
        try {
            hontun$prompt.init();
            yesButton = hontun$prompt.yes();
            noButton = hontun$prompt.no();
        } catch (Throwable t) {
            hontun$drop(t);
            super.init();
        }
    }

    @Unique
    private void hontun$drop(Throwable t) {
        Hontun.LOG.warn("[Hontun] Could not show the resource pack details", t);
        hontun$prompt = null;
        clearWidgets();
    }

    @Override
    protected void repositionElements() {
        if (hontun$prompt == null) super.repositionElements();
        else hontun$prompt.layout();
    }

    @Override
    public void tick() {
        super.tick();
        if (hontun$prompt == null) return;
        try {
            hontun$prompt.tick();
        } catch (Throwable t) {
            hontun$drop(t);
            super.init();
        }
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (hontun$prompt == null || !event.isEscape()) return super.keyPressed(event);
        hontun$prompt.escape();
        return true;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (hontun$prompt != null && event.isEscape()) hontun$prompt.released();
        return super.keyReleased(event);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractRenderState(g, mouseX, mouseY, delta);
        if (hontun$prompt != null) hontun$prompt.overlay(g, mouseX, mouseY);
    }
}
