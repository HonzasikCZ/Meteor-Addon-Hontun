package cz.honzasik.hontun.copy.capture;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.resources.model.cuboid.ItemTransform;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public record ItemPose(float x, float y, float z, float turn, float sx, float sy, float sz, boolean exact) {
    private static final ItemPose UNKNOWN = new ItemPose(0f, 0f, 0f, 0f, 1f, 1f, 1f, false);
    private static final double HALF_TURN = 0.9999;

    public static ItemPose of(ItemStack stack, ItemDisplayContext context) {
        Probe probe = probe(stack, context);
        ItemTransform t = probe.transform;
        if (t == null) return UNKNOWN;
        int hand = context.leftHand() ? -1 : 1;
        double tilt = cos(t.rotation().x());
        double roll = cos(t.rotation().z());
        float over = side(tilt);
        float round = side(roll);
        return new ItemPose(hand * t.translation().x(), t.translation().y(), t.translation().z(), over * hand * t.rotation().y(),
            t.scale().x() * round, t.scale().y() * over * round, t.scale().z() * over,
            Math.abs(tilt) > HALF_TURN && Math.abs(roll) > HALF_TURN && probe.plain(stack));
    }

    public static ItemPose dropped(ItemStack stack) {
        Probe ground = probe(stack, ItemDisplayContext.GROUND);
        ItemTransform t = ground.transform;
        if (t == null) return UNKNOWN;
        ItemTransform gui = probe(stack, ItemDisplayContext.GUI).transform;
        boolean back = gui != null && cos(gui.rotation().x()) * cos(gui.rotation().y()) < 0;
        return new ItemPose(0f, t.translation().y(), 0f, back ? 0f : 180f, t.scale().x(), t.scale().y(), t.scale().z(), ground.plain(stack));
    }

    private static Probe probe(ItemStack stack, ItemDisplayContext context) {
        Minecraft mc = Minecraft.getInstance();
        Probe probe = new Probe();
        try {
            mc.getItemModelResolver().updateForTopItem(probe, stack, context, mc.level, null, 0);
        } catch (RuntimeException e) {
            probe.transform = null;
        }
        return probe;
    }

    private static double cos(float degrees) {
        return Math.cos(Math.toRadians(degrees));
    }

    private static float side(double cos) {
        return cos < 0 ? -1f : 1f;
    }

    private static final class Probe extends ItemStackRenderState {
        private final List<Object> model = new ArrayList<>();
        private ItemTransform transform;

        private boolean plain(ItemStack stack) {
            return model.equals(probe(stack, ItemDisplayContext.NONE).model);
        }

        @Override
        public void appendModelIdentityElement(Object element) {
            model.add(element);
        }

        @Override
        public LayerRenderState newLayer() {
            return new LayerRenderState() {
                @Override
                public void setItemTransform(ItemTransform t) {
                    if (transform == null) transform = t;
                }
            };
        }
    }
}
