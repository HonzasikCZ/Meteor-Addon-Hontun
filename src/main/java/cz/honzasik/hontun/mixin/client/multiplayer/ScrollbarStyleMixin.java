package cz.honzasik.hontun.mixin.client.multiplayer;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import cz.honzasik.hontun.gui.widget.AccountCardList;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.gui.widget.ProxyCardList;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import cz.honzasik.hontun.gui.widget.VersionGridList;
import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractScrollArea.class)
public abstract class ScrollbarStyleMixin {
    @Shadow private boolean scrolling;

    @Shadow
    protected abstract boolean isOverScrollbar(double x, double y);

    @Inject(method = "extractScrollbar", at = @At("HEAD"), cancellable = true)
    private void hontun$themedScrollbar(GuiGraphicsExtractor g, int mouseX, int mouseY, CallbackInfo ci) {
        AbstractScrollArea area = (AbstractScrollArea) (Object) this;
        boolean term = HontunTheme.terminal();
        if (!term && !(HontunTheme.modern() && hontun$styled(area))) return;
        if (!area.scrollable()) return;
        int x = area.scrollBarX(), top = area.getY(), bottom = area.getBottom(), w = area.scrollbarWidth();
        int thumbY = area.scrollBarY(), thumbH = area.scrollerHeight();
        if (term) TerminalWidgets.scrollbar(g, x, top, bottom, w, thumbY, thumbH);
        else HontunShapes.scrollbar(g, x, top, bottom, w, thumbY, thumbH);
        if (isOverScrollbar(mouseX, mouseY)) g.requestCursor(scrolling ? CursorTypes.RESIZE_NS : CursorTypes.POINTING_HAND);
        ci.cancel();
    }

    @Unique
    private static boolean hontun$styled(AbstractScrollArea area) {
        return area instanceof ServerSelectionList || area instanceof AccountCardList
                || area instanceof ProxyCardList || area instanceof VersionGridList;
    }
}
