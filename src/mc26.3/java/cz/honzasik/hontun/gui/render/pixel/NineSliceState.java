package cz.honzasik.hontun.gui.render.pixel;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.TextureSetup;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.state.gui.GuiElementRenderState;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.gui.GuiMetadataSection;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.data.AtlasIds;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import org.joml.Matrix3x2f;

public final class NineSliceState implements GuiElementRenderState {
    private final Matrix3x2f pose;
    private final TextureSetup textureSetup;
    private final TextureAtlasSprite sprite;
    private final GuiSpriteScaling.NineSlice slice;
    private final int width, height, color;
    private final ScreenRectangle scissor;
    private final ScreenRectangle bounds;

    private NineSliceState(Matrix3x2f pose, TextureSetup textureSetup, TextureAtlasSprite sprite, GuiSpriteScaling.NineSlice slice,
                           int width, int height, int color, ScreenRectangle scissor, ScreenRectangle bounds) {
        this.pose = pose;
        this.textureSetup = textureSetup;
        this.sprite = sprite;
        this.slice = slice;
        this.width = width;
        this.height = height;
        this.color = color;
        this.scissor = scissor;
        this.bounds = bounds;
    }

    public static void draw(GuiGraphicsExtractor g, Identifier id, int width, int height, int color) {
        Minecraft mc = Minecraft.getInstance();
        TextureAtlasSprite sprite = mc.getAtlasManager().getAtlasOrThrow(AtlasIds.GUI).getSprite(id);
        GuiSpriteScaling scaling = sprite.contents().getAdditionalMetadata(GuiMetadataSection.TYPE)
                .orElse(GuiMetadataSection.DEFAULT).scaling();
        if (!(scaling instanceof GuiSpriteScaling.NineSlice slice) || width == slice.width() && height == slice.height()) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, id, 0, 0, width, height, color);
            return;
        }

        Matrix3x2f pose = new Matrix3x2f(g.pose());
        ScreenRectangle scissor = g.scissorStack.peek();
        ScreenRectangle area = new ScreenRectangle(0, 0, width, height).transformMaxBounds(pose);
        ScreenRectangle bounds = scissor != null ? scissor.intersection(area) : area;
        if (bounds == null) return;

        AbstractTexture texture = mc.getTextureManager().getTexture(sprite.atlasLocation());
        g.guiRenderState.addGuiElement(new NineSliceState(pose, TextureSetup.singleTexture(texture.getTextureView(), texture.getSampler()),
                sprite, slice, width, height, color, scissor, bounds));
    }

    @Override
    public void buildVertices(VertexConsumer vc) {
        int sw = slice.width(), sh = slice.height();
        int left = Math.min(slice.border().left(), width / 2), right = Math.min(slice.border().right(), width / 2);
        int top = Math.min(slice.border().top(), height / 2), bottom = Math.min(slice.border().bottom(), height / 2);
        int iw = width - right - left, ih = height - bottom - top;
        int tw = sw - right - left, th = sh - bottom - top;

        if (height == sh) {
            stretch(vc, 0, 0, left, height, 0, 0, left, height);
            inner(vc, left, 0, iw, height, left, 0, tw, sh);
            stretch(vc, width - right, 0, right, height, sw - right, 0, right, height);
            return;
        }
        if (width == sw) {
            stretch(vc, 0, 0, width, top, 0, 0, width, top);
            inner(vc, 0, top, width, ih, 0, top, sw, th);
            stretch(vc, 0, height - bottom, width, bottom, 0, sh - bottom, width, bottom);
            return;
        }

        stretch(vc, 0, 0, left, top, 0, 0, left, top);
        inner(vc, left, 0, iw, top, left, 0, tw, top);
        stretch(vc, width - right, 0, right, top, sw - right, 0, right, top);
        stretch(vc, 0, height - bottom, left, bottom, 0, sh - bottom, left, bottom);
        inner(vc, left, height - bottom, iw, bottom, left, sh - bottom, tw, bottom);
        stretch(vc, width - right, height - bottom, right, bottom, sw - right, sh - bottom, right, bottom);
        inner(vc, 0, top, left, ih, 0, top, left, th);
        inner(vc, left, top, iw, ih, left, top, tw, th);
        inner(vc, width - right, top, right, ih, sw - right, top, right, th);
    }

    private void inner(VertexConsumer vc, int x, int y, int w, int h, int tx, int ty, int tw, int th) {
        if (w <= 0 || h <= 0) return;
        if (slice.stretchInner()) {
            stretch(vc, x, y, w, h, tx, ty, tw, th);
            return;
        }
        float u0 = u(tx), u1 = u(tx + tw), v0 = v(ty), v1 = v(ty + th);
        for (int ox = 0; ox < w; ox += tw) {
            int cw = Math.min(tw, w - ox);
            float cu = cw == tw ? u1 : Mth.lerp((float) cw / (float) tw, u0, u1);
            for (int oy = 0; oy < h; oy += th) {
                int ch = Math.min(th, h - oy);
                float cv = ch == th ? v1 : Mth.lerp((float) ch / (float) th, v0, v1);
                quad(vc, x + ox, y + oy, x + ox + cw, y + oy + ch, u0, v0, cu, cv);
            }
        }
    }

    private void stretch(VertexConsumer vc, int x, int y, int w, int h, int tx, int ty, int tw, int th) {
        if (w == 0 || h == 0) return;
        quad(vc, x, y, x + w, y + h, u(tx), v(ty), u(tx + tw), v(ty + th));
    }

    private void quad(VertexConsumer vc, int x0, int y0, int x1, int y1, float u0, float v0, float u1, float v1) {
        vc.addVertexWith2DPose(pose, x0, y0).setUv(u0, v0).setColor(color);
        vc.addVertexWith2DPose(pose, x0, y1).setUv(u0, v1).setColor(color);
        vc.addVertexWith2DPose(pose, x1, y1).setUv(u1, v1).setColor(color);
        vc.addVertexWith2DPose(pose, x1, y0).setUv(u1, v0).setColor(color);
    }

    private float u(int x) {
        return sprite.getU((float) x / (float) slice.width());
    }

    private float v(int y) {
        return sprite.getV((float) y / (float) slice.height());
    }

    @Override
    public RenderPipeline pipeline() {
        return RenderPipelines.GUI_TEXTURED;
    }

    @Override
    public TextureSetup textureSetup() {
        return textureSetup;
    }

    @Override
    public ScreenRectangle scissorArea() {
        return scissor;
    }

    @Override
    public ScreenRectangle bounds() {
        return bounds;
    }
}
