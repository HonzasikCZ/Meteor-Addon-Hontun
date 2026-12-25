package cz.honzasik.hontun.gui.mixin;

import cz.honzasik.hontun.gui.render.MobRenderer;
import cz.honzasik.hontun.gui.render.text.FallbackTextLayer;
import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Mixin(GuiRenderer.class)
public abstract class McGuiRendererMixin {
    @Shadow
    @Final
    @Mutable
    private Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> pictureInPictureRenderers;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void hontun$capture(GuiRenderState renderState, FeatureRenderDispatcher features,
                                List<PictureInPictureRenderer<?>> pictureInPicture, CallbackInfo ci) {
        if (((Object) this).getClass() != GuiRenderer.class) return;
        FallbackTextLayer.capture(features, pictureInPicture);
        MobRenderer mobs = new MobRenderer();
        Map<Class<? extends PictureInPictureRenderState>, PictureInPictureRenderer<?>> all = new HashMap<>(pictureInPictureRenderers);
        all.put(mobs.getRenderStateClass(), mobs);
        pictureInPictureRenderers = all;
    }
}
