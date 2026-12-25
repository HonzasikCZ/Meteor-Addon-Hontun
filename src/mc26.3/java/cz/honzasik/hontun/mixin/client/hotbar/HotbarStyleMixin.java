package cz.honzasik.hontun.mixin.client.hotbar;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(Hud.class)
public abstract class HotbarStyleMixin {
    private static final String BLIT = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIII)V";

    @Redirect(method = "extractItemHotbar", at = @At(value = "INVOKE", target = BLIT, ordinal = 0))
    private void hontun$hotbarFrame(GuiGraphicsExtractor g, RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h) {
        if (!HontunTheme.restyleEnabled()) { g.blitSprite(pipeline, sprite, x, y, w, h); return; }
        if (HontunTheme.terminal()) { cz.honzasik.hontun.gui.widget.TerminalWidgets.hotbarFrame(g, x, y, w, h); return; }

        int accent = HontunTheme.accent();
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (HontunTheme.modern()) {
            b.fill(x, y, x + w, y + h, HontunTheme.argb(0x66, HontunTheme.surface0()));
            b.fill(x, y + h - 1, x + w, y + h, HontunTheme.argb(0x99, accent));
        } else {
            int border = HontunTheme.argb(0xCC, accent);
            b.fill(x, y, x + w, y + h, HontunTheme.argb(0xB0, HontunTheme.base()));
            b.fill(x, y, x + w, y + 1, border);
            b.fill(x, y + h - 1, x + w, y + h, border);
            b.fill(x, y, x + 1, y + h, border);
            b.fill(x + w - 1, y, x + w, y + h, border);
        }
        b.flush();
    }

    @Redirect(method = "extractItemHotbar", at = @At(value = "INVOKE", target = BLIT, ordinal = 1))
    private void hontun$hotbarSelection(GuiGraphicsExtractor g, RenderPipeline pipeline, Identifier sprite, int x, int y, int w, int h) {
        if (!HontunTheme.restyleEnabled()) { g.blitSprite(pipeline, sprite, x, y, w, h); return; }
        if (HontunTheme.terminal()) { cz.honzasik.hontun.gui.widget.TerminalWidgets.hotbarSelection(g, x, y, w, h); return; }

        int c = HontunTheme.argb(0xFF, HontunTheme.accentHi());
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        b.fill(x, y, x + w, y + 1, c);
        b.fill(x, y + h - 1, x + w, y + h, c);
        b.fill(x, y, x + 1, y + h, c);
        b.fill(x + w - 1, y, x + w, y + h, c);
        b.flush();
    }
}
