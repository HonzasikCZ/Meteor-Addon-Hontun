package cz.honzasik.hontun.mixin.client.multiplayer;

import cz.honzasik.hontun.gui.screen.HontunVersionScreen;
import cz.honzasik.hontun.gui.screen.server.FloatingWidget;
import cz.honzasik.hontun.gui.screen.server.PastedServer;
import cz.honzasik.hontun.gui.widget.HontunServerForm;
import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.utils.VfpBridge;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ManageServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(ManageServerScreen.class)
public abstract class ServerVersionButtonMixin implements PastedServer.Host {
    @Shadow @Final private ServerData serverData;
    @Shadow private EditBox nameEdit;
    @Shadow private EditBox ipEdit;
    @Shadow private Button addButton;

    @Unique private String hontun$savedName;
    @Unique private String hontun$savedIp;
    @Unique private PastedServer hontun$pasted;
    @Unique private Button hontun$version;
    @Unique private int hontun$space;

    @Override
    public void hontun$pasted(PastedServer pasted) {
        hontun$pasted = pasted;
    }

    @Override
    public PastedServer hontun$pasted() {
        return hontun$pasted;
    }

    @Inject(method = "setInitialFocus", at = @At("HEAD"), cancellable = true)
    private void hontun$focusPasted(CallbackInfo ci) {
        if (hontun$pasted == null || ipEdit == null) return;
        ((Screen) (Object) this).setFocused(ipEdit);
        ci.cancel();
    }

    @Inject(method = "updateAddButtonStatus", at = @At("TAIL"))
    private void hontun$checkListed(CallbackInfo ci) {
        if (hontun$pasted == null || ipEdit == null) return;
        hontun$pasted.address(ipEdit.getValue());
        if (hontun$space != 0 && hontun$pasted.space() != hontun$space) hontun$layout((Screen) (Object) this, hontun$version);
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void hontun$replaceVersionButton(CallbackInfo ci) {
        Screen self = (Screen) (Object) this;

        if (hontun$savedName != null && nameEdit != null) { nameEdit.setValue(hontun$savedName); hontun$savedName = null; }
        if (hontun$savedIp != null && ipEdit != null) { ipEdit.setValue(hontun$savedIp); hontun$savedIp = null; }

        hontun$version = null;
        hontun$space = 0;
        if (hontun$pasted != null) {
            ((ScreenInvoker) self).hontun$addRenderableWidget(hontun$pasted);
            FloatingWidget.toFront(self, hontun$pasted);
        }
        if (!HontunTheme.restyleEnabled()) {
            if (hontun$pasted != null) hontun$layout(self, null);
            return;
        }
        Button version = null;
        if (VfpBridge.available() && serverData != null && VfpBridge.perServerAvailable(serverData)) {
            version = hontun$versionButton(self);
            ((ScreenInvoker) self).hontun$addRenderableWidget(version);
        }
        hontun$version = version;
        hontun$layout(self, version);
    }

    @Unique
    private void hontun$layout(Screen self, Button version) {
        if (nameEdit == null || ipEdit == null) return;
        List<AbstractWidget> options = new ArrayList<>();
        List<AbstractWidget> actions = new ArrayList<>();
        if (version != null) options.add(version);
        Button cancel = null;
        for (GuiEventListener child : self.children()) {
            if (child instanceof CycleButton<?> cycle) options.add(cycle);
            else if (child instanceof Button b && b != addButton && b != version
                    && CommonComponents.GUI_CANCEL.getString().equals(b.getMessage().getString())) cancel = b;
        }
        if (addButton != null) actions.add(addButton);
        if (cancel != null) actions.add(cancel);
        if (hontun$pasted == null) {
            HontunServerForm.layout(self.width, self.height, List.of(nameEdit, ipEdit), options, actions);
            return;
        }
        hontun$pasted.address(ipEdit.getValue());
        hontun$space = hontun$pasted.space();
        HontunServerForm.pasted(self.width, self.height, List.of(nameEdit, ipEdit), hontun$pasted, options, actions);
    }

    @Unique
    private Button hontun$versionButton(Screen self) {
        return Button.builder(Component.literal(hontun$label()), btn -> {
            if (nameEdit != null) hontun$savedName = nameEdit.getValue();
            if (ipEdit != null) hontun$savedIp = ipEdit.getValue();
            Minecraft.getInstance().gui.setScreen(new HontunVersionScreen(self,
                    serverData.name == null || serverData.name.isEmpty() ? "server" : serverData.name,
                    () -> VfpBridge.forcedVersion(serverData),
                    handle -> VfpBridge.setForcedVersion(serverData, handle)));
        }).bounds(self.width / 2 - 100, self.height / 4 + 24, 200, 20).build();
    }

    @Inject(method = "extractRenderState", at = @At("HEAD"))
    private void hontun$stripVfpButton(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta, CallbackInfo ci) {
        if (!HontunTheme.restyleEnabled()) return;
        Screen self = (Screen) (Object) this;
        for (GuiEventListener child : new ArrayList<>(self.children())) {
            if (!(child instanceof Button b)) continue;
            boolean vfpBySize = b.getWidth() == 98 && b.getHeight() == 20;
            boolean vfpByKey = b.getMessage() != null
                    && b.getMessage().getContents() instanceof TranslatableContents tc
                    && "base.viafabricplus.set_version".equals(tc.getKey());
            if (vfpBySize || vfpByKey) ((ScreenInvoker) self).hontun$removeWidget(b);
        }
    }

    @Unique
    private String hontun$label() {
        Object forced = VfpBridge.forcedVersion(serverData);
        return forced == null ? "Version: global" : "Version: " + VfpBridge.nameOf(forced);
    }
}
