package cz.honzasik.hontun.bot.squad;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class Body {
    static final double HALF = 0.3f;
    static final double HEIGHT = 1.8f;
    static final double CROUCH = 1.5f;
    static final double EYE = 1.62f;
    static final double CROUCH_EYE = 1.27f;
    static final double SWIM = 0.6f;
    static final double SWIM_EYE = 0.4f;
    static final int STAND = 0;
    static final int CROUCHED = 1;
    static final int SWIMMING = 2;
    static final int MAX_AIR = 300;

    double x, y, z;
    double vx, vy, vz;
    float yaw, pitch;
    boolean onGround;
    boolean horizontalCollision;
    boolean minorHorizontalCollision;
    boolean verticalCollision;
    boolean sprinting;
    boolean crouching;
    boolean jumping;
    boolean shift;
    int noJumpDelay;
    double fallDistance;
    boolean stuck;
    double stuckX, stuckY, stuckZ;
    BlockPos support;
    boolean supportNoBlocks;
    boolean inWater, inLava, eyeInWater;
    boolean wasEye;
    boolean swimming;
    int pose;
    int air = MAX_AIR;
    boolean breathing;
    boolean landWet;
    double waterHeight, lavaHeight;
    float xxa, zza;

    double speed = 0.10000000149011612;
    double jumpStrength = 0.41999998688697815;
    double stepHeight = 0.6;
    double gravity = 0.08;
    double sneakFactor = 0.3;
    double frictionMod = 1.0;
    double airDragMod = 1.0;
    double waterEfficiency = 0.0;
    int jumpBoost = -1;
    int levitation = -1;
    boolean slowFalling;
    boolean foodOk = true;

    void reset(double x, double y, double z, float yaw, float pitch) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.yaw = yaw;
        this.pitch = pitch;
        vx = vy = vz = 0;
        onGround = false;
        horizontalCollision = false;
        minorHorizontalCollision = false;
        verticalCollision = false;
        noJumpDelay = 0;
        fallDistance = 0;
        stuck = false;
        support = null;
        supportNoBlocks = false;
        jumping = false;
        landWet = false;
    }

    void respawned() {
        swimming = false;
        pose = STAND;
        air = MAX_AIR;
        wasEye = false;
        eyeInWater = false;
    }

    double height() {
        return size(pose);
    }

    private static double size(int p) {
        return p == SWIMMING ? SWIM : p == CROUCHED ? CROUCH : HEIGHT;
    }

    double eyeHeight() {
        return pose == SWIMMING ? SWIM_EYE : pose == CROUCHED ? CROUCH_EYE : EYE;
    }

    boolean underWater() {
        return wasEye && inWater;
    }

    AABB box() {
        return new AABB(x - HALF, y, z - HALF, x + HALF, y + height(), z + HALF);
    }

    Vec3 eye() {
        return new Vec3(x, y + eyeHeight(), z);
    }

    void tick(Level level, boolean fwd, boolean back, boolean left, boolean right, boolean jump, boolean sneak, boolean sprintKey) {
        wasEye = eyeInWater;
        fluids(level);
        if (swimming) swimming = sprinting && inWater;
        else swimming = sprinting && underWater() && level.getFluidState(blockPos()).is(FluidTags.WATER);
        breathe(level);
        crouching = !swimming && (fits(level, HEIGHT) ? shift : fits(level, CROUCH));
        shift = sneak;
        boolean forwardImpulse = fwd && !back;
        boolean slow = crouching || pose == SWIMMING && !inWater;
        if (!sprinting && sprintKey && forwardImpulse && sprintPossible(false) && !(slow && !underWater())) sprinting = true;
        if (sprinting) {
            if (swimming) {
                if (!sprintPossible(true) || !inWater || !forwardImpulse && !onGround && !shift) sprinting = false;
            } else if (!sprintPossible(false) || !forwardImpulse || horizontalCollision && !minorHorizontalCollision) {
                sprinting = false;
            }
        }
        if (inWater && shift) vy -= 0.04f;
        if (noJumpDelay > 0) noJumpDelay--;
        if (vx * vx + vz * vz < 9.0E-6) {
            vx = 0.0;
            vz = 0.0;
        }
        if (Math.abs(vy) < 0.003) vy = 0.0;
        input(fwd, back, left, right, slow);
        jumping = jump;
        if (jumping) {
            double threshold = eyeHeight() < 0.4 ? 0.0 : 0.4;
            boolean waterJump = inWater && waterHeight > 0.0;
            if (waterJump && (!onGround || waterHeight > threshold)) {
                vy += 0.04f;
            } else if (inLava && !(onGround && lavaHeight <= threshold)) {
                vy += 0.04f;
            } else if ((onGround || waterJump && waterHeight <= threshold) && noJumpDelay == 0) {
                jumpFromGround(level);
                noJumpDelay = 10;
            }
        } else {
            noJumpDelay = 0;
        }
        Vec3 in = new Vec3(xxa, 0.0, zza);
        if (swimming) {
            double look = -Mth.sin(pitch * ((float) Math.PI / 180));
            double pull = look < -0.2 ? 0.085 : 0.06;
            if (look <= 0.0 || jumping || !level.getFluidState(BlockPos.containing(x, y + 1.0 - 0.1, z)).isEmpty()) vy += (look - vy) * pull;
        }
        if (inWater) water(level, in);
        else if (inLava) lava(level, in);
        else air(level, in);
        blocksInside(level);
        pose(level);
    }

    private void breathe(Level level) {
        if (eyeInWater && !level.getBlockState(BlockPos.containing(x, y + eyeHeight(), z)).is(Blocks.BUBBLE_COLUMN)) {
            if (!breathing) air = Math.max(-20, air - 1);
        } else if (air < MAX_AIR) {
            air = Math.min(MAX_AIR, air + 4);
        }
    }

    private void pose(Level level) {
        int want = swimming ? SWIMMING : shift ? CROUCHED : STAND;
        if (fits(level, size(want))) {
            pose = want;
            return;
        }
        if (!fits(level, SWIM)) return;
        pose = want != CROUCHED && fits(level, CROUCH) ? CROUCHED : SWIMMING;
    }

    private boolean sprintPossible(boolean shallowOk) {
        return foodOk && (shallowOk || !(inWater && !underWater()));
    }

    private boolean fits(Level level, double h) {
        return level.noCollision(null, new AABB(x - HALF + 1.0E-7, y + 1.0E-7, z - HALF + 1.0E-7, x + HALF - 1.0E-7, y + h - 1.0E-7, z + HALF - 1.0E-7));
    }

    private void input(boolean fwd, boolean back, boolean left, boolean right, boolean slow) {
        float l = left == right ? 0.0f : left ? 1.0f : -1.0f;
        float f = fwd == back ? 0.0f : fwd ? 1.0f : -1.0f;
        float len = Mth.sqrt(l * l + f * f);
        if (len < 1.0E-4f) {
            xxa = 0.0f;
            zza = 0.0f;
            return;
        }
        float ix = l / len, iy = f / len;
        ix *= 0.98f;
        iy *= 0.98f;
        if (slow) {
            float s = (float) sneakFactor;
            ix *= s;
            iy *= s;
        }
        float length = Mth.sqrt(ix * ix + iy * iy);
        if (length <= 0.0f) {
            xxa = ix;
            zza = iy;
            return;
        }
        float dx = ix * (1.0f / length), dy = iy * (1.0f / length);
        float ax = Math.abs(dx), ay = Math.abs(dy);
        float tan = ay > ax ? ax / ay : ay / ax;
        float dist = Mth.sqrt(1.0f + tan * tan);
        float m = Math.min(length * dist, 1.0f);
        xxa = dx * m;
        zza = dy * m;
    }

    private float speedNow() {
        return (float) (sprinting ? speed * 1.3 : speed);
    }

    private double effectiveGravity() {
        return vy <= 0.0 && slowFalling ? Math.min(gravity, 0.01) : gravity;
    }

    private void jumpFromGround(Level level) {
        float power = (float) jumpStrength * 1.0f * jumpFactor(level) + (jumpBoost >= 0 ? 0.1f * (jumpBoost + 1.0f) : 0.0f);
        if (power <= 1.0E-5f) return;
        vy = Math.max(power, vy);
        if (sprinting) {
            float a = yaw * ((float) Math.PI / 180);
            vx += -Mth.sin(a) * 0.2;
            vz += Mth.cos(a) * 0.2;
        }
    }

    private void moveRelative(float s, Vec3 in) {
        double len = in.lengthSqr();
        if (len < 1.0E-7) return;
        Vec3 m = (len > 1.0 ? in.normalize() : in).scale(s);
        float sin = Mth.sin(yaw * ((float) Math.PI / 180));
        float cos = Mth.cos(yaw * ((float) Math.PI / 180));
        vx += m.x * cos - m.z * sin;
        vy += m.y;
        vz += m.z * cos + m.x * sin;
    }

    private static float modified(float friction, float modifier) {
        return Mth.clamp(1.0f - (1.0f - friction) * modifier, 0.0f, 1.0f);
    }

    private void air(Level level, Vec3 in) {
        BlockPos below = onPos(level, 0.500001f);
        float friction = onGround ? modified(level.getBlockState(below).getBlock().getFriction(), (float) frictionMod) : 1.0f;
        float s;
        if (onGround) s = (double) friction > 0.6 ? speedNow() * (0.21600002f / (friction * friction * friction)) : speedNow();
        else s = sprinting ? 0.025999999f : 0.02f;
        moveRelative(s, in);
        climbClamp(level);
        move(level);
        double mx = vx, my = vy, mz = vz;
        if ((horizontalCollision || jumping) && climbable(level)) my = 0.2;
        if (levitation >= 0) my += (0.05 * (levitation + 1) - my) * 0.2;
        else if (level.hasChunkAt(below)) my -= effectiveGravity();
        else my = y > level.getMinY() ? -0.1 : 0.0;
        float airDrag = modified(0.91f, (float) airDragMod);
        float f = friction * airDrag;
        float vf = modified(0.98f, (float) airDragMod);
        vx = mx * f;
        vy = my * vf;
        vz = mz * f;
    }

    private void water(Level level, Vec3 in) {
        boolean falling = vy <= 0.0;
        double oldY = y;
        double g = effectiveGravity();
        float slow = sprinting ? 0.9f : 0.8f;
        float s = 0.02f;
        float walker = (float) waterEfficiency;
        if (!onGround) walker *= 0.5f;
        if (walker > 0.0f) {
            slow += (0.54600006f - slow) * walker;
            s += (speedNow() - s) * walker;
        }
        moveRelative(s, in);
        move(level);
        if (horizontalCollision && climbable(level)) vy = 0.2;
        vx *= slow;
        vy *= 0.8f;
        vz *= slow;
        fluidFall(g, falling);
        jumpOut(level, oldY);
    }

    private void lava(Level level, Vec3 in) {
        boolean falling = vy <= 0.0;
        double oldY = y;
        double g = effectiveGravity();
        moveRelative(0.02f, in);
        move(level);
        double threshold = eyeHeight() < 0.4 ? 0.0 : 0.4;
        if (lavaHeight <= threshold) {
            vx *= 0.5;
            vy *= 0.8f;
            vz *= 0.5;
            fluidFall(g, falling);
        } else {
            vx *= 0.5;
            vy *= 0.5;
            vz *= 0.5;
        }
        if (g != 0.0) vy += -g / 4.0;
        jumpOut(level, oldY);
    }

    private void fluidFall(double g, boolean falling) {
        if (g != 0.0 && !sprinting) {
            vy = falling && Math.abs(vy - 0.005) >= 0.003 && Math.abs(vy - g / 16.0) < 0.003 ? -0.003 : vy - g / 16.0;
        }
    }

    private void jumpOut(Level level, double oldY) {
        if (!horizontalCollision) return;
        AABB b = box().move(vx, vy + 0.6f - y + oldY, vz);
        if (level.noCollision(null, b) && !level.containsAnyLiquid(b)) vy = 0.3f;
    }

    private void climbClamp(Level level) {
        if (!climbable(level)) return;
        fallDistance = 0;
        vx = Mth.clamp(vx, -0.15f, 0.15f);
        vz = Mth.clamp(vz, -0.15f, 0.15f);
        vy = Math.max(vy, -0.15f);
        if (vy < 0.0 && shift && !level.getBlockState(blockPos()).is(Blocks.SCAFFOLDING)) vy = 0.0;
    }

    private boolean climbable(Level level) {
        return level.getBlockState(blockPos()).is(BlockTags.CLIMBABLE);
    }

    private BlockPos blockPos() {
        return BlockPos.containing(x, y, z);
    }

    private void move(Level level) {
        double dx = vx, dy = vy, dz = vz;
        if (stuck) {
            dx *= stuckX;
            dy *= stuckY;
            dz *= stuckZ;
            stuck = false;
            vx = vy = vz = 0.0;
        }
        if (shift && dy <= 0.0 && aboveGround(level)) {
            double[] d = backOff(level, dx, dz);
            dx = d[0];
            dz = d[1];
        }
        Vec3 delta = new Vec3(dx, dy, dz);
        Vec3 m = collide(level, delta);
        double ml = m.lengthSqr();
        if (ml > 1.0E-7 || delta.lengthSqr() - ml < 1.0E-7) {
            x += m.x;
            y += m.y;
            z += m.z;
        }
        boolean xc = !Mth.equal(dx, m.x);
        boolean zc = !Mth.equal(dz, m.z);
        horizontalCollision = xc || zc;
        verticalCollision = dy != m.y;
        boolean below = verticalCollision && dy < 0.0;
        onGround = below;
        supportCheck(level, below, m);
        minorHorizontalCollision = horizontalCollision && minor(m);
        if (onGround) fallDistance = 0;
        else if (m.y < 0.0) fallDistance -= m.y;
        BlockState effect = level.getBlockState(onPos(level, 0.2f));
        if (dy != 0.0 && verticalCollision || horizontalCollision) {
            double cx = vx, cy = vy, cz = vz;
            if (xc) cx = 0.0;
            if (zc) cz = 0.0;
            if (verticalCollision) {
                double restitution = 0.0;
                if (below) {
                    restitution = -vy < effectiveGravity() || shift || effect.is(BlockTags.SUPPRESSES_BOUNCE) ? 0.0 : Math.max(0.0, effect.getBlock().getBounceRestitution());
                }
                if (restitution > 0.0) {
                    double portion = m.y / vy;
                    double comp = portion * effectiveGravity();
                    double drag = Mth.lerp(portion, 1.0, modified(0.98f, (float) airDragMod));
                    cy = (comp - vy) * drag * restitution;
                } else {
                    cy = 0.0;
                }
            }
            vx = cx;
            vy = cy;
            vz = cz;
        }
        float sf = speedFactor(level);
        vx *= sf;
        vz *= sf;
    }

    private boolean minor(Vec3 m) {
        float r = yaw * ((float) Math.PI / 180);
        double sin = Mth.sin(r), cos = Mth.cos(r);
        double gx = xxa * cos - zza * sin;
        double gz = zza * cos + xxa * sin;
        double a = gx * gx + gz * gz;
        double b = m.x * m.x + m.z * m.z;
        if (a < 1.0E-5f || b < 1.0E-5f) return false;
        double dot = gx * m.x + gz * m.z;
        return Math.acos(dot / Math.sqrt(a * b)) < 0.13962633907794952;
    }

    private boolean aboveGround(Level level) {
        double step = stepHeight;
        return onGround || fallDistance < step && !canFall(level, 0.0, 0.0, step - fallDistance);
    }

    private boolean canFall(Level level, double dx, double dz, double min) {
        AABB b = box();
        return level.noCollision(null, new AABB(b.minX + 1.0E-7 + dx, b.minY - min - 1.0E-7, b.minZ + 1.0E-7 + dz, b.maxX - 1.0E-7 + dx, b.minY, b.maxZ - 1.0E-7 + dz));
    }

    private double[] backOff(Level level, double dx, double dz) {
        double step = stepHeight;
        double sx = Math.signum(dx) * 0.05;
        double sz = Math.signum(dz) * 0.05;
        while (dx != 0.0 && canFall(level, dx, 0.0, step)) {
            if (Math.abs(dx) <= 0.05) {
                dx = 0.0;
                break;
            }
            dx -= sx;
        }
        while (dz != 0.0 && canFall(level, 0.0, dz, step)) {
            if (Math.abs(dz) <= 0.05) {
                dz = 0.0;
                break;
            }
            dz -= sz;
        }
        while (dx != 0.0 && dz != 0.0 && canFall(level, dx, dz, step)) {
            dx = Math.abs(dx) <= 0.05 ? 0.0 : dx - sx;
            if (Math.abs(dz) <= 0.05) {
                dz = 0.0;
                continue;
            }
            dz -= sz;
        }
        return new double[]{dx, dz};
    }

    private Vec3 collide(Level level, Vec3 movement) {
        AABB box = box();
        CollisionContext ctx = CollisionContext.empty();
        List<VoxelShape> entities = level.getEntityCollisions(null, box.expandTowards(movement));
        Vec3 step = movement.lengthSqr() == 0.0 ? movement : Entity.collideBoundingBox(ctx, movement, box, level, entities);
        boolean xc = movement.x != step.x;
        boolean yc = movement.y != step.y;
        boolean zc = movement.z != step.z;
        boolean groundAfter = yc && movement.y < 0.0;
        float maxUp = (float) stepHeight;
        if (maxUp > 0.0f && (groundAfter || onGround) && (xc || zc)) {
            AABB grounded = groundAfter ? box.move(0.0, step.y, 0.0) : box;
            AABB up = grounded.expandTowards(movement.x, maxUp, movement.z);
            if (!groundAfter) up = up.expandTowards(0.0, -1.0E-5f, 0.0);
            List<VoxelShape> colliders = new ArrayList<>(entities);
            for (VoxelShape s : level.getBlockCollisionsFromContext(ctx, up)) colliders.add(s);
            float skip = (float) step.y;
            for (float h : candidates(grounded, colliders, maxUp, skip)) {
                Vec3 from = withShapes(new Vec3(movement.x, h, movement.z), grounded, colliders);
                if (!(from.horizontalDistanceSqr() > step.horizontalDistanceSqr())) continue;
                double toGround = box.minY - grounded.minY;
                return from.subtract(0.0, toGround, 0.0);
            }
        }
        return step;
    }

    private static float[] candidates(AABB box, List<VoxelShape> colliders, float max, float skip) {
        float[] out = new float[8];
        int n = 0;
        outer:
        for (VoxelShape c : colliders) {
            for (double coord : c.getCoords(Direction.Axis.Y)) {
                float rel = (float) (coord - box.minY);
                if (rel < 0.0f || rel == skip) continue;
                if (rel > max) continue outer;
                boolean seen = false;
                for (int i = 0; i < n; i++) {
                    if (out[i] == rel) {
                        seen = true;
                        break;
                    }
                }
                if (seen) continue;
                if (n == out.length) out = Arrays.copyOf(out, n * 2);
                out[n++] = rel;
            }
        }
        float[] r = Arrays.copyOf(out, n);
        Arrays.sort(r);
        return r;
    }

    private static Vec3 withShapes(Vec3 movement, AABB box, List<VoxelShape> shapes) {
        if (shapes.isEmpty()) return movement;
        Vec3 resolved = Vec3.ZERO;
        for (Direction.Axis axis : Direction.axisStepOrder(movement)) {
            double a = movement.get(axis);
            if (a == 0.0) continue;
            double c = Shapes.collide(axis, box.move(resolved), shapes, a);
            resolved = resolved.with(axis, c);
        }
        return resolved;
    }

    private void supportCheck(Level level, boolean ground, Vec3 movement) {
        if (ground) {
            AABB b = box();
            AABB test = new AABB(b.minX, b.minY - 1.0E-6, b.minZ, b.maxX, b.minY, b.maxZ);
            BlockPos found = findSupport(level, test);
            if (found != null || supportNoBlocks) {
                support = found;
            } else {
                found = findSupport(level, test.move(-movement.x, 0.0, -movement.z));
                support = found;
            }
            supportNoBlocks = found == null;
        } else {
            supportNoBlocks = false;
            support = null;
        }
    }

    private BlockPos findSupport(Level level, AABB box) {
        int x0 = Mth.floor(box.minX - 1.0E-7) - 1, x1 = Mth.floor(box.maxX + 1.0E-7) + 1;
        int y0 = Mth.floor(box.minY - 1.0E-7) - 1, y1 = Mth.floor(box.maxY + 1.0E-7) + 1;
        int z0 = Mth.floor(box.minZ - 1.0E-7) - 1, z1 = Mth.floor(box.maxZ + 1.0E-7) + 1;
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int bx = x0; bx <= x1; bx++) {
            int edgeX = bx == x0 || bx == x1 ? 1 : 0;
            for (int by = y0; by <= y1; by++) {
                int edgeY = edgeX + (by == y0 || by == y1 ? 1 : 0);
                for (int bz = z0; bz <= z1; bz++) {
                    int edge = edgeY + (bz == z0 || bz == z1 ? 1 : 0);
                    if (edge == 3) continue;
                    p.set(bx, by, bz);
                    BlockState s = level.getBlockState(p);
                    if (s.isAir()) continue;
                    if (edge == 1 && !s.hasLargeCollisionShape() || edge == 2 && !s.is(Blocks.MOVING_PISTON)) continue;
                    VoxelShape shape = s.getCollisionShape(level, p, CollisionContext.empty());
                    if (shape == Shapes.block()) {
                        if (!box.intersects(bx, by, bz, bx + 1.0, by + 1.0, bz + 1.0)) continue;
                    } else {
                        if (shape.isEmpty()) continue;
                        boolean hit = false;
                        for (AABB a : shape.toAabbs()) {
                            if (a.move(bx, by, bz).intersects(box)) {
                                hit = true;
                                break;
                            }
                        }
                        if (!hit) continue;
                    }
                    double ex = bx + 0.5 - x, ey = by + 0.5 - y, ez = bz + 0.5 - z;
                    double d = ex * ex + ey * ey + ez * ez;
                    if (d < bestD || d == bestD && (best == null || best.compareTo(p) < 0)) {
                        best = p.immutable();
                        bestD = d;
                    }
                }
            }
        }
        return best;
    }

    private BlockPos onPos(Level level, float offset) {
        if (support != null) {
            if (offset > 1.0E-5f) {
                BlockState s = level.getBlockState(support);
                if ((double) offset <= 0.5 && s.is(BlockTags.FENCES) || s.is(BlockTags.WALLS) || s.getBlock() instanceof FenceGateBlock) return support;
                return support.atY(Mth.floor(y - (double) offset));
            }
            return support;
        }
        return new BlockPos(Mth.floor(x), Mth.floor(y - (double) offset), Mth.floor(z));
    }

    private float jumpFactor(Level level) {
        float here = level.getBlockState(blockPos()).getBlock().getJumpFactor();
        float below = level.getBlockState(onPos(level, 0.500001f)).getBlock().getJumpFactor();
        return (double) here == 1.0 ? below : here;
    }

    private float speedFactor(Level level) {
        BlockState s = level.getBlockState(blockPos());
        float here = s.getBlock().getSpeedFactor();
        if (s.is(Blocks.WATER) || s.is(Blocks.BUBBLE_COLUMN)) return here;
        return (double) here == 1.0 ? level.getBlockState(onPos(level, 0.500001f)).getBlock().getSpeedFactor() : here;
    }

    private void fluids(Level level) {
        AABB b = box().deflate(0.001);
        int x0 = Mth.floor(b.minX), x1 = Mth.ceil(b.maxX);
        int y0 = Mth.floor(b.minY), y1 = Mth.ceil(b.maxY);
        int z0 = Mth.floor(b.minZ), z1 = Mth.ceil(b.maxZ);
        int ex = Mth.floor(x), ez = Mth.floor(z);
        double eyeY = y + eyeHeight();
        double water = 0.0, lava = 0.0;
        boolean w = false, l = false, eye = false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int bx = x0; bx < x1; bx++) {
            for (int by = y0; by < y1; by++) {
                for (int bz = z0; bz < z1; bz++) {
                    p.set(bx, by, bz);
                    FluidState f = level.getFluidState(p);
                    if (f.isEmpty()) continue;
                    double top = by + f.getHeight(level, p);
                    if (top < b.minY) continue;
                    if (f.is(FluidTags.WATER)) {
                        w = true;
                        water = Math.max(water, top - y);
                        if (bx == ex && bz == ez && eyeY >= by && eyeY <= top) eye = true;
                    } else if (f.is(FluidTags.LAVA)) {
                        l = true;
                        lava = Math.max(lava, top - y);
                    }
                }
            }
        }
        inWater = w;
        inLava = l && !w;
        waterHeight = water;
        lavaHeight = lava;
        eyeInWater = eye;
        if (inWater) fallDistance = 0;
    }

    double surface(Level level) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), Mth.floor(y), Mth.floor(z));
        double top = Double.NaN;
        for (int i = 0; i < 40; i++) {
            FluidState f = level.getFluidState(p);
            if (!f.is(FluidTags.WATER)) break;
            top = p.getY() + f.getHeight(level, p);
            p.move(Direction.UP);
        }
        return top;
    }

    private void blocksInside(Level level) {
        AABB b = box().deflate(1.0E-5);
        int x0 = Mth.floor(b.minX), x1 = Mth.floor(b.maxX);
        int y0 = Mth.floor(b.minY), y1 = Mth.floor(b.maxY);
        int z0 = Mth.floor(b.minZ), z1 = Mth.floor(b.maxZ);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int bx = x0; bx <= x1; bx++) {
            for (int by = y0; by <= y1; by++) {
                for (int bz = z0; bz <= z1; bz++) {
                    p.set(bx, by, bz);
                    if (level.getBlockState(p).is(Blocks.COBWEB)) {
                        stuck = true;
                        stuckX = 0.25;
                        stuckY = 0.05f;
                        stuckZ = 0.25;
                        fallDistance = 0;
                        return;
                    }
                }
            }
        }
    }

    boolean standable(Level level, double px, double py, double pz) {
        AABB b = new AABB(px - HALF + 1.0E-7, py + 1.0E-7, pz - HALF + 1.0E-7, px + HALF - 1.0E-7, py + HEIGHT - 1.0E-7, pz + HALF - 1.0E-7);
        return level.noCollision(null, b);
    }

    double land(Level level, BlockPos.MutableBlockPos probe) {
        landWet = false;
        double px = x, py = y, pz = z, mx = vx, my = vy, mz = vz;
        float f = modified(0.91f, (float) airDragMod), vf = modified(0.98f, (float) airDragMod);
        double min = level.getMinY() - 64.0;
        for (int t = 0; t < 80; t++) {
            if (mx * mx + mz * mz < 9.0E-6) {
                mx = 0.0;
                mz = 0.0;
            }
            if (Math.abs(my) < 0.003) my = 0.0;
            double ny = py + my;
            if (my < 0.0) {
                double top = floorUnder(level, probe, px, pz, py, ny);
                if (!Double.isNaN(top)) return top;
            }
            px += mx;
            pz += mz;
            py = ny;
            if (py < min) return Double.NaN;
            double g = my <= 0.0 && slowFalling ? Math.min(gravity, 0.01) : gravity;
            mx *= f;
            mz *= f;
            my = (my - g) * vf;
        }
        return Double.NaN;
    }

    private double floorUnder(Level level, BlockPos.MutableBlockPos probe, double px, double pz, double top, double bottom) {
        double best = Double.NaN;
        boolean wet = false;
        int x0 = Mth.floor(px - HALF + 1.0E-7), x1 = Mth.floor(px + HALF - 1.0E-7);
        int z0 = Mth.floor(pz - HALF + 1.0E-7), z1 = Mth.floor(pz + HALF - 1.0E-7);
        int y1 = Mth.floor(top + 1.0E-7), y0 = Mth.floor(bottom) - 1;
        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                for (int by = y1; by >= y0; by--) {
                    BlockState s = level.getBlockState(probe.set(bx, by, bz));
                    if (s.isAir()) continue;
                    double h;
                    boolean fluid = false;
                    VoxelShape shape = s.getCollisionShape(level, probe);
                    if (!shape.isEmpty()) {
                        h = by + shape.max(Direction.Axis.Y);
                    } else {
                        FluidState fl = s.getFluidState();
                        if (fl.isEmpty()) continue;
                        h = by + fl.getHeight(level, probe);
                        fluid = true;
                    }
                    if (h <= top + 1.0E-7 && h >= bottom && (Double.isNaN(best) || h > best || h == best && wet && !fluid)) {
                        best = h;
                        wet = fluid;
                    }
                }
            }
        }
        if (!Double.isNaN(best)) landWet = wet;
        return best;
    }

    boolean coast(boolean known, double floor) {
        if (vx * vx + vz * vz < 9.0E-6) {
            vx = 0.0;
            vz = 0.0;
        }
        if (Math.abs(vy) < 0.003) vy = 0.0;
        double ny = y + vy;
        x += vx;
        z += vz;
        boolean landed = known && ny <= floor;
        if (landed && landWet) {
            y = floor - 0.1;
            vx = 0.0;
            vy = 0.0;
            vz = 0.0;
            fallDistance = 0;
            onGround = false;
            return true;
        }
        if (landed) {
            y = floor;
            vy = 0.0;
            fallDistance = 0;
        } else {
            y = ny;
        }
        onGround = landed;
        double my = vy;
        if (levitation >= 0) my += (0.05 * (levitation + 1) - my) * 0.2;
        else my -= effectiveGravity();
        float f = modified(0.91f, (float) airDragMod);
        vx *= f;
        vz *= f;
        vy = my * modified(0.98f, (float) airDragMod);
        return landed;
    }

    boolean slide() {
        if (vx * vx + vz * vz < 9.0E-6) {
            vx = 0.0;
            vz = 0.0;
            return false;
        }
        x += vx;
        z += vz;
        float f = modified(0.6f, (float) frictionMod) * modified(0.91f, (float) airDragMod);
        vx *= f;
        vz *= f;
        return true;
    }
}
