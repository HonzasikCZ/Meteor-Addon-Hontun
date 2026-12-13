package cz.honzasik.hontun.bot.squad;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.SplittableRandom;

final class Aim {
    private static final double DEG = 180.0 / Math.PI;

    private final float gcd;

    Aim(SplittableRandom rnd) {
        double sensitivity = 0.3 + rnd.nextDouble() * 0.4;
        double f = sensitivity * 0.6 + 0.2;
        gcd = (float) (f * f * f * 8.0 * 0.15);
    }

    static float yaw(double dx, double dz) {
        return (float) (Math.atan2(-dx, dz) * DEG);
    }

    static float pitch(double dx, double dy, double dz) {
        return (float) (-Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * DEG);
    }

    static boolean ray(double ex, double ey, double ez, float yaw, float pitch, AABB box, double reach) {
        if (box.contains(ex, ey, ez)) return true;
        Vec3 dir = Vec3.directionFromRotation(pitch, yaw);
        Vec3 from = new Vec3(ex, ey, ez);
        return box.clip(from, from.add(dir.x * reach, dir.y * reach, dir.z * reach)).isPresent();
    }

    static double distance(double x, double y, double z, AABB box) {
        double dx = Math.max(Math.max(box.minX - x, x - box.maxX), 0.0);
        double dy = Math.max(Math.max(box.minY - y, y - box.maxY), 0.0);
        double dz = Math.max(Math.max(box.minZ - z, z - box.maxZ), 0.0);
        return Math.sqrt(dx * dx + dy * dy + dz * dz);
    }

    void turn(Body b, float yaw, float pitch, float max, SplittableRandom rnd) {
        float k = 0.35f + (float) rnd.nextDouble() * 0.25f;
        b.yaw += step(Mth.wrapDegrees(yaw - b.yaw), k, max);
        float next = b.pitch + step(Mth.clamp(pitch, -90.0f, 90.0f) - b.pitch, k, max * 0.75f);
        if (next >= -90.0f && next <= 90.0f) b.pitch = next;
    }

    private float step(float d, float k, float max) {
        float a = Math.abs(d);
        if (a < gcd * 0.5f) return 0.0f;
        float s = a <= 2.0f ? a : Math.max(2.0f, a * k);
        if (s > max) s = max;
        int units = Math.max(1, Math.round(s / gcd));
        return Math.copySign(units * gcd, d);
    }
}
