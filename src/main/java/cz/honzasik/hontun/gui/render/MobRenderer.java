package cz.honzasik.hontun.gui.render;

import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import cz.honzasik.hontun.utils.MobSeen;
import cz.honzasik.hontun.utils.PackIndex;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.feature.FeatureRenderDispatcher;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.gui.GuiRenderState;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class MobRenderer extends PictureInPictureRenderer<MobRenderer.Picture> {
    private record Part(ItemStackRenderState item, Matrix4f at) {}

    public record Body(List<Part> parts, float radius, float height) {}

    public record Picture(Body body, String slot, float turn, float tilt, int x0, int y0, int x1, int y1, float scale,
                          ScreenRectangle scissorArea, ScreenRectangle bounds) implements PictureInPictureRenderState {}

    private static final int KEEP = 96;
    private static final int FULL = 0xF000F0;
    private static final long STALE_MS = 1000L;
    private static MobRenderer current;

    private final Map<String, One> known = new LinkedHashMap<>();

    public MobRenderer() {
        current = this;
    }

    public static void forget() {
        if (current != null) current.clear();
    }

    private void clear() {
        for (One one : known.values()) one.close();
        known.clear();
    }

    public static Body body(MobSeen.Pose pose, PackIndex.Mob mob) {
        Minecraft mc = Minecraft.getInstance();
        List<Part> parts = new ArrayList<>();
        for (MobSeen.Part p : pose.parts()) {
            PackIndex.Item item = mob.parts().get(p.bone());
            if (item == null) continue;
            ItemStackRenderState state = new ItemStackRenderState();
            mc.getItemModelResolver().updateForTopItem(state, item.stack(), use(p.use()), mc.level, null, 0);
            if (!state.isEmpty()) parts.add(new Part(state, new Matrix4f(p.at()).rotateY((float) Math.PI)));
        }
        return centered(parts);
    }

    public static Body body(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        ItemStackRenderState state = new ItemStackRenderState();
        mc.getItemModelResolver().updateForTopItem(state, stack, ItemDisplayContext.NONE, mc.level, null, 0);
        return state.isEmpty() ? null : centered(List.of(new Part(state, new Matrix4f().rotateY((float) Math.PI))));
    }

    private static Body centered(List<Part> parts) {
        Vector3f low = new Vector3f(Float.MAX_VALUE), high = new Vector3f(-Float.MAX_VALUE);
        List<Vector3f> all = new ArrayList<>();
        for (Part p : parts) {
            p.item().visitExtents(v -> {
                Vector3f to = p.at().transformPosition(v, new Vector3f());
                if (!to.isFinite()) return;
                low.min(to);
                high.max(to);
                all.add(to);
            });
        }
        if (all.isEmpty()) return null;
        float cx = (low.x + high.x) / 2f, cy = (low.y + high.y) / 2f, cz = (low.z + high.z) / 2f, far = 0.05f;
        for (Vector3f v : all) far = Math.max(far, (float) Math.hypot(v.x - cx, v.z - cz));
        for (Part p : parts) p.at().translateLocal(-cx, -cy, -cz);
        return new Body(List.copyOf(parts), far, Math.max(0.05f, high.y - low.y));
    }

    private static ItemDisplayContext use(String name) {
        for (ItemDisplayContext c : ItemDisplayContext.values()) if (c.getSerializedName().equals(name)) return c;
        return ItemDisplayContext.NONE;
    }

    public static void draw(GuiGraphicsExtractor g, Body body, String slot, int x, int y, int w, int h, float turn, float tilt) {
        float wide = 2f * body.radius(), high = (float) (body.height() * Math.cos(tilt) + wide * Math.abs(Math.sin(tilt)));
        ScreenRectangle scissor = g.scissorStack.peek();
        g.guiRenderState.addPicturesInPictureState(new Picture(body, slot, turn, tilt, x, y, x + w, y + h, Math.min(w / wide, h / high),
            scissor, PictureInPictureRenderState.getBounds(x, y, x + w, y + h, scissor)));
    }

    @Override
    public void prepare(Picture picture, GuiRenderState state, FeatureRenderDispatcher features, int guiScale) {
        One one = known.remove(picture.slot());
        if (one == null) one = new One();
        known.put(picture.slot(), one);
        one.used = Util.getMillis();
        one.prepare(picture, state, features, guiScale);
        while (known.size() > KEEP) {
            Map.Entry<String, One> eldest = known.entrySet().iterator().next();
            if (one.used - eldest.getValue().used < STALE_MS) break;
            known.remove(eldest.getKey()).close();
        }
    }

    @Override
    public Class<Picture> getRenderStateClass() {
        return Picture.class;
    }

    @Override
    protected void renderToTexture(Picture picture, PoseStack pose, SubmitNodeCollector out) {}

    @Override
    protected String getTextureLabel() {
        return "hontun mobs";
    }

    @Override
    public void close() {
        clear();
        super.close();
    }

    private static final class One extends PictureInPictureRenderer<Picture> {
        private Picture last;
        private long used;

        @Override
        public Class<Picture> getRenderStateClass() {
            return Picture.class;
        }

        @Override
        protected boolean textureIsReadyToBlit(Picture p) {
            if (p.slot().isEmpty() && p.body().parts().stream().anyMatch(part -> part.item().isAnimated())) return false;
            return last != null && last.body() == p.body() && last.turn() == p.turn() && last.tilt() == p.tilt() && last.scale() == p.scale();
        }

        @Override
        protected void renderToTexture(Picture p, PoseStack pose, SubmitNodeCollector out) {
            last = p;
            Minecraft.getInstance().gameRenderer.lighting().setupFor(Lighting.Entry.ENTITY_IN_UI);
            pose.mulPose(new Matrix4f().rotateZ((float) Math.PI).rotateX(p.tilt()).rotateY(p.turn()));
            for (Part part : p.body().parts()) {
                pose.pushPose();
                pose.mulPose(part.at());
                part.item().submit(pose, out, FULL, OverlayTexture.NO_OVERLAY, 0);
                pose.popPose();
            }
        }

        @Override
        protected float getTranslateY(int height, int guiScale) {
            return height / 2f;
        }

        @Override
        protected String getTextureLabel() {
            return "hontun mob";
        }
    }
}
