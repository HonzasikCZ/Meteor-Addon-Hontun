package cz.honzasik.hontun.copy.capture;

import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

public final class NpcWatch {
    private static final int CAP = 4096;
    private static final long SPAWN_WINDOW = 1_000_000_000L;
    private static final long STREAM = 1_000_000_000L;
    private static final float QUANTUM = 1.5f;
    private static final double STILL = 1.0e-4;

    public static final class Track {
        private final UUID uuid;
        private final long born;
        private Vec3 spawnPos;
        private float spawnYaw;
        private float spawnPitch;
        private boolean exactSpawn;
        private boolean hasExact;
        private float exactYaw;
        private float exactPitch;
        private long lastExact;
        private int turns;
        private boolean moved;

        private Track(UUID uuid, long born, Vec3 pos, float yaw, float pitch) {
            this.uuid = uuid;
            this.born = born;
            this.spawnPos = pos;
            this.spawnYaw = yaw;
            this.spawnPitch = pitch;
        }

        public float spawnYaw() {
            return spawnYaw;
        }

        public float spawnPitch() {
            return spawnPitch;
        }

        public boolean hasExact() {
            return hasExact;
        }

        public float exactYaw() {
            return exactYaw;
        }

        public float exactPitch() {
            return exactPitch;
        }

        public boolean turned() {
            return turns > 0;
        }

        public boolean moved() {
            return moved;
        }
    }

    private static final Map<Integer, Track> TRACKS = new LinkedHashMap<>(256, 0.75f, false) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, Track> eldest) {
            return size() > CAP;
        }
    };

    private NpcWatch() {}

    public static void added(int id, float yaw, float pitch) {
        Minecraft mc = Minecraft.getInstance();
        TRACKS.remove(id);
        if (mc.level == null) return;
        Entity e = mc.level.getEntity(id);
        if (!(e instanceof LivingEntity) || e == mc.player) return;
        TRACKS.put(id, new Track(e.getUUID(), System.nanoTime(), e.position(), yaw, pitch));
    }

    public static void moved(int id, boolean exact, boolean rotation) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || !TRACKS.containsKey(id)) return;
        moved(mc.level.getEntity(id), exact, rotation);
    }

    public static void moved(Entity e, boolean exact, boolean rotation) {
        if (e == null) return;
        Track t = TRACKS.get(e.getId());
        if (t == null || t.moved || !t.uuid.equals(e.getUUID())) return;
        PositionMoveRotation at = PositionMoveRotation.of(e);
        boolean early = System.nanoTime() - t.born <= SPAWN_WINDOW;
        if (exact) {
            t.hasExact = true;
            t.exactYaw = at.yRot();
            t.exactPitch = at.xRot();
            if (early && !t.exactSpawn && !differs(at.yRot(), t.spawnYaw, at.xRot(), t.spawnPitch, QUANTUM)) {
                t.exactSpawn = true;
                t.spawnPos = at.position();
                t.spawnYaw = at.yRot();
                t.spawnPitch = at.xRot();
                return;
            }
        }
        if (e.getVehicle() == null && at.position().distanceToSqr(t.spawnPos) > STILL) {
            t.moved = true;
            return;
        }
        if (!rotation) return;
        boolean changed = differs(at.yRot(), t.spawnYaw, at.xRot(), t.spawnPitch, QUANTUM);
        if (!exact) {
            if (changed || !early) t.turns++;
            return;
        }
        long now = System.nanoTime();
        boolean stream = !early && t.lastExact != 0 && now - t.lastExact <= STREAM;
        if (!early) t.lastExact = now;
        if (changed || stream) t.turns++;
    }

    public static Track get(Entity e) {
        Track t = TRACKS.get(e.getId());
        return t != null && t.uuid.equals(e.getUUID()) ? t : null;
    }

    public static boolean differs(float yawA, float yawB, float pitchA, float pitchB, float limit) {
        return Math.abs(Mth.wrapDegrees(yawA - yawB)) > limit || Math.abs(pitchA - pitchB) > limit;
    }
}
