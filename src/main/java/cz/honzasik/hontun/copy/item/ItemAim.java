package cz.honzasik.hontun.copy.item;

import cz.honzasik.hontun.copy.capture.NpcScanner;
import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;
import java.util.function.Predicate;

final class ItemAim {
    private ItemAim() {}

    static ItemEntity item(float tickDelta) {
        return aimed(ItemEntity.class, e -> !e.isRemoved() && !e.getItem().isEmpty(), tickDelta);
    }

    static LivingEntity living(float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        return aimed(LivingEntity.class, e -> candidate(mc, e), tickDelta);
    }

    static boolean valid(Entity e) {
        Minecraft mc = Minecraft.getInstance();
        if (e == null || mc.level == null || e.isRemoved() || e.level() != mc.level) return false;
        if (e instanceof ItemEntity item) return !item.getItem().isEmpty();
        return e instanceof LivingEntity living && candidate(mc, living);
    }

    static AABB box(Entity e, float tickDelta) {
        Vec3 pos = e.getPosition(tickDelta);
        if (e instanceof ArmorStand stand && stand.isMarker()) return standing(stand).makeBoundingBox(pos).inflate(0.1);
        return e.getBoundingBox().move(pos.subtract(e.position())).inflate(e instanceof ItemEntity ? 0.15 : 0.1);
    }

    static EntityDimensions standing(ArmorStand stand) {
        EntityDimensions d = stand.getType().getDimensions();
        return stand.isSmall() ? d.scale(0.5f) : d;
    }

    static boolean wearsAnything(LivingEntity e) {
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            if (!e.getItemBySlot(slot).isEmpty()) return true;
        }
        return false;
    }

    private static boolean candidate(Minecraft mc, LivingEntity e) {
        if (e == mc.player || e.isRemoved() || !e.isAlive() || e.isSpectator()) return false;
        boolean hidden = e.isInvisible() || (e instanceof ArmorStand stand && stand.isMarker());
        return !hidden || wearsAnything(e);
    }

    private static <T extends Entity> T aimed(Class<T> type, Predicate<T> ok, float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return null;
        Vec3 from = mc.player.getEyePosition(tickDelta);
        Vec3 view = mc.player.getViewVector(tickDelta);
        Vec3 to = from.add(view.scale(NpcScanner.RANGE));
        double limit = NpcScanner.RANGE * NpcScanner.RANGE;
        HitResult wall = mc.level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, mc.player));
        if (wall != null && wall.getType() == HitResult.Type.BLOCK) limit = wall.getLocation().distanceToSqr(from);

        T best = null;
        double bestDist = Double.MAX_VALUE;
        T inside = null;
        double insideAngle = Double.MAX_VALUE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!type.isInstance(e)) continue;
            T t = type.cast(e);
            if (!ok.test(t)) continue;
            AABB box = box(e, tickDelta);
            if (box.contains(from)) {
                Vec3 toCenter = box.getCenter().subtract(from);
                double len = toCenter.length();
                if (len < 1e-6) continue;
                double dot = view.dot(toCenter) / len;
                if (dot <= 0) continue;
                double angle = Math.acos(Math.min(1.0, dot));
                if (angle < insideAngle) {
                    insideAngle = angle;
                    inside = t;
                }
                continue;
            }
            Optional<Vec3> hit = box.clip(from, to);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(from);
            if (d > limit + 1e-6 || d >= bestDist) continue;
            bestDist = d;
            best = t;
        }
        return best != null ? best : inside;
    }
}
