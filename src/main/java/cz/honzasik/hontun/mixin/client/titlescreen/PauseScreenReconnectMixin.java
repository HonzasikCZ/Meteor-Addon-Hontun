package cz.honzasik.hontun.mixin.client.titlescreen;

import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.gui.widget.HontunIconButton;
import cz.honzasik.hontun.utils.Rejoin;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PauseScreen.class)
public abstract class PauseScreenReconnectMixin extends Screen {
    @Unique private static final int HONTUN$SIZE = 22;
    @Unique private static final int HONTUN$GAP = 2;

    @Shadow private Button disconnectButton;

    protected PauseScreenReconnectMixin(Component title) {
        super(title);
    }

    @Inject(method = "createPauseMenu", at = @At("TAIL"))
    private void hontun$addReconnect(CallbackInfo ci) {
        Button leave = disconnectButton;
        ServerData server = minecraft.getCurrentServer();
        if (leave == null || server == null || server.ip == null || minecraft.hasSingleplayerServer()) return;
        int right = leave.getX() + leave.getWidth();
        leave.setWidth(leave.getWidth() - HONTUN$SIZE - HONTUN$GAP);
        HontunIconButton again = new HontunIconButton(right - HONTUN$SIZE, leave.getY(), HONTUN$SIZE, leave.getHeight(), Paint.REFRESH,
                Component.literal("Reconnect"), button -> {
            button.active = false;
            minecraft.getReportingContext().draftReportHandled(minecraft, this, () -> Rejoin.now(server), true);
        });
        again.setTooltip(Tooltip.create(Paint.lines("Reconnect", "to " + (server.name == null || server.name.isBlank() ? server.ip : server.name))));
        addRenderableWidget(again);
    }
}
