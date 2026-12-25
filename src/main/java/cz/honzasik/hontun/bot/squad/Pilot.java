package cz.honzasik.hontun.bot.squad;

import cz.honzasik.hontun.bot.BotClient;
import cz.honzasik.hontun.bot.BotPhase;
import cz.honzasik.hontun.bot.BotPosition;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundAttackPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.SplittableRandom;

final class Pilot {
    enum State {
        WAIT("Waiting"),
        OTHER("Other world"),
        FAR("Out of range"),
        IDLE("Idle"),
        FOLLOW("Following"),
        LOST("Waiting for the player"),
        FIGHT("Fighting"),
        MINE("Mining"),
        AFK("AFK");

        final String label;

        State(String label) {
            this.label = label;
        }
    }

    private static final Input[] INPUTS = new Input[128];
    private static final int[] CLICKS = {1, 2, 2, 2, 2, 3};

    static {
        for (int i = 0; i < 128; i++) {
            INPUTS[i] = new Input((i & 1) != 0, (i & 2) != 0, (i & 4) != 0, (i & 8) != 0, (i & 16) != 0, (i & 32) != 0, (i & 64) != 0);
        }
    }

    final SquadBot sb;
    final Body body = new Body();
    private final SplittableRandom rnd;
    private final Aim aim;
    private final ArrayList<Packet<?>> out = new ArrayList<>(6);
    private final BlockPos.MutableBlockPos probe = new BlockPos.MutableBlockPos();

    State state = State.WAIT;
    boolean ready;
    private int teleportSeq = -1;
    private int spawnSeen = -1;
    private int bodySeq;
    private boolean control;
    private int sentInput;
    private boolean sentSprint;
    private int sprintFor = Integer.MIN_VALUE;
    private Packet<?> sprintOn;
    private Packet<?> sprintOff;

    private boolean kF, kB, kL, kR, kJump, kSneak, kSprint;
    private boolean goal;
    private double gx, gy, gz, arrive;
    private boolean gyKnown;
    private boolean look;
    private float lookYaw, lookPitch, turn;

    private int lastSwing = -1000;
    private int lastHit = -1000;
    private int lastSwitch = -1000;
    private int hitDone = -1;
    private int nextClick;
    private int strafeSide = 1;
    private int strafeFlip;
    private int wtap = -1000;
    private int flipLock;
    private int jitter;
    private boolean srvSprint;

    private Paths.Route route;
    private int routeTick = -1000;
    private int misses;
    private double missX, missZ;
    private int directTick = -1000;
    private boolean directOk = true;
    private double wpx, wpy, wpz;
    private boolean faceMove;

    private boolean swim;
    private boolean dive;
    private boolean hover;
    private boolean deep;
    private boolean surfacing;

    private BlockPos dig;
    private Direction digFace;
    private float digProgress;
    private int digDelay;
    private int predict;

    private boolean afkOn;
    private double ax, az;
    private int afkNext, afkUntil, afkMode;
    private double agx, agz;
    private boolean afkWalk;
    private float afkYaw, afkPitch;

    private double best = Double.MAX_VALUE;
    private double lgx, lgz;
    private int stuck, blocked, orbit;
    private int strafeUntil;
    private boolean strafeLeft;
    private boolean parked;
    private double parkX, parkZ;

    private boolean away;
    private boolean simulated;
    private int settle;
    private boolean landKnown;
    private double landY;
    private double floorMin = -64.0;
    private int lapse;

    Pilot(SquadBot sb) {
        this.sb = sb;
        this.rnd = new SplittableRandom(System.nanoTime() ^ ((long) sb.id << 40));
        this.aim = new Aim(rnd);
    }

    void tick(SquadEngine.Frame f, int slot) {
        BotClient b = sb.bot;
        int spawns = sb.spawns;
        if (spawns != spawnSeen) {
            spawnSeen = spawns;
            if (!sb.keptData) {
                sentInput = 0;
                sentSprint = false;
                srvSprint = false;
                body.sprinting = false;
                body.shift = false;
                body.crouching = false;
            }
            body.respawned();
            dig = null;
            afkOn = false;
            settle = 0;
            landKnown = false;
            route = null;
            surfacing = false;
        }
        SquadBot.Teleport t = sb.teleport;
        if (t != null && t.seq() != teleportSeq) {
            teleportSeq = t.seq();
            if (afkOn && (Math.abs(t.x() - ax) > 3.0 || Math.abs(t.z() - az) > 3.0)) afkOn = false;
            body.reset(t.x(), t.y(), t.z(), t.yaw(), t.pitch());
            simulated = false;
            bodySeq = t.seq();
            ready = true;
            dig = null;
            landKnown = false;
            settle = settle == 1 || settle == 3 ? 2 : 0;
            unpark();
        }
        if (!ready || b.phase() != BotPhase.PLAY || !b.playerLoaded() || sb.dead || !sb.controlling()
            || sb.verifier.isActive() || sb.gameMode == 3 || sb.flying) {
            reclaim(b);
            control = false;
            state = State.WAIT;
            return;
        }
        lapse = 0;
        if (!control || sb.queued() > 3) {
            control = true;
            resync();
        }
        Level level = f.level;
        boolean gone = level == null || !f.sameWorld(sb);
        if (gone || !level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(Mth.floor(body.x)), SectionPos.blockToSectionCoord(Mth.floor(body.z)))) {
            state = gone ? State.OTHER : State.FAR;
            away(f);
            return;
        }
        if (away) {
            away = false;
            settle = 0;
        }
        floorMin = level.getMinY();
        attributes();
        Vec3 m = sb.motion.getAndSet(null);
        if (m != null) {
            body.vx = m.x;
            body.vy = m.y;
            body.vz = m.z;
        }
        Vec3 p = sb.push.getAndSet(null);
        if (p != null) {
            body.vx += p.x;
            body.vy += p.y;
            body.vz += p.z;
        }
        kF = kB = kL = kR = kJump = kSneak = kSprint = false;
        goal = false;
        gyKnown = false;
        look = false;
        faceMove = false;
        out.clear();
        decide(f, level, slot);
        water(level);
        boolean path = goal && !dive && !hover && navigate(f, level);
        if (path && (faceMove || swim)) lookYaw = Aim.yaw(wpx - body.x, wpz - body.z);
        if (look) aim.turn(body, lookYaw, lookPitch, turn, rnd);
        if (goal) steer(f, path);
        waterKeys();
        if (f.tick < wtap && state == State.FIGHT && !body.swimming) {
            kF = false;
            kSprint = false;
        }
        if (kF || kB || kL || kR) guard(level, f);
        if (!kF || kB) kSprint = false;
        int bits = (kF ? 1 : 0) | (kB ? 2 : 0) | (kL ? 4 : 0) | (kR ? 8 : 0) | (kJump ? 16 : 0) | (kSneak ? 32 : 0) | (kSprint ? 64 : 0);
        if (bits != sentInput) {
            out.add(new ServerboundPlayerInputPacket(INPUTS[bits]));
            sentInput = bits;
        }
        physics(level);
        simulated = true;
        if (!body.onGround && !body.inWater && !body.inLava && body.levitation < 0) {
            landY = body.land(level, probe);
            landKnown = !Double.isNaN(landY);
        } else {
            landKnown = false;
        }
        if (body.sprinting != sentSprint) {
            Packet<?> s = sprint(b.entityId(), body.sprinting);
            if (s != null) out.add(s);
            sentSprint = body.sprinting;
            srvSprint = body.sprinting;
        }
        sb.offer(new SquadBot.Step(bodySeq, body.x, body.y, body.z, body.yaw, body.pitch, body.onGround, body.horizontalCollision,
            out.isEmpty() ? SquadBot.NONE : out.toArray(SquadBot.NONE)));
    }

    private void resync() {
        int seq = sb.seq;
        BotPosition p = sb.bot.position();
        if (p != null) {
            body.reset(p.x(), p.y(), p.z(), p.yRot(), p.xRot());
            simulated = false;
        }
        bodySeq = seq;
        sb.drop();
        unpark();
    }

    private void reclaim(BotClient b) {
        if (sb.controlling() || sb.leaving || sb.verifier.isActive() || b.phase() != BotPhase.PLAY || !b.playerLoaded()) {
            lapse = 0;
            return;
        }
        if (++lapse < 60) return;
        lapse = 0;
        b.execute(() -> {
            if (!sb.leaving && !sb.verifier.isActive() && b.movement() != sb) b.movement(sb);
        });
    }

    private void away(SquadEngine.Frame f) {
        out.clear();
        sb.motion.set(null);
        sb.push.set(null);
        if (!away) {
            away = true;
            unpark();
            if (dig != null) {
                out.add(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, dig, Direction.DOWN));
                dig = null;
                digProgress = 0.0f;
            }
            settle = simulated && !body.onGround && !body.inWater && !body.inLava ? 1 : 0;
            release();
        }
        boolean moved = false;
        if (settle != 0) moved = coast();
        else if (sb.afk) moved = afkAway(f);
        if (moved || !out.isEmpty()) {
            sb.offer(new SquadBot.Step(bodySeq, body.x, body.y, body.z, body.yaw, body.pitch, body.onGround, false,
                out.isEmpty() ? SquadBot.NONE : out.toArray(SquadBot.NONE)));
        }
    }

    private void release() {
        if (sentInput != 0) {
            out.add(new ServerboundPlayerInputPacket(INPUTS[0]));
            sentInput = 0;
        }
        body.sprinting = false;
        body.shift = false;
        if (sentSprint) {
            Packet<?> s = sprint(sb.bot.entityId(), false);
            if (s != null) out.add(s);
            sentSprint = false;
        }
        srvSprint = false;
    }

    private boolean coast() {
        switch (settle) {
            case 1 -> {
                if (body.coast(landKnown, landY)) settle = 3;
                else if (body.y < floorMin - 64.0) settle = 0;
            }
            case 2 -> {
                if (body.y - 0.1 < floorMin) {
                    settle = 0;
                    return false;
                }
                body.y -= 0.1;
                body.vx = 0.0;
                body.vz = 0.0;
                body.vy = -0.1;
                body.onGround = false;
            }
            default -> {
                if (!body.slide()) {
                    settle = 0;
                    return false;
                }
            }
        }
        return true;
    }

    private boolean afkAway(SquadEngine.Frame f) {
        if (!afkOn) {
            afkOn = true;
            ax = body.x;
            az = body.z;
            afkNext = f.tick + 20 + rnd.nextInt(60);
            afkUntil = 0;
            afkMode = -1;
            afkWalk = false;
        }
        if (f.tick >= afkNext) {
            afkMode = rnd.nextInt(5);
            switch (afkMode) {
                case 0, 1 -> {
                    afkYaw = body.yaw + (float) (rnd.nextDouble() * 160.0 - 80.0);
                    afkPitch = (float) (rnd.nextDouble() * 55.0 - 20.0);
                    afkUntil = f.tick + 40;
                }
                case 2 -> afkUntil = f.tick + 10 + rnd.nextInt(30);
                default -> swing(f.tick);
            }
            afkNext = f.tick + 60 + rnd.nextInt(260);
        }
        boolean turned = false;
        if ((afkMode == 0 || afkMode == 1) && f.tick < afkUntil) {
            float y0 = body.yaw, p0 = body.pitch;
            aim.turn(body, afkYaw, afkPitch, 4.0f + rnd.nextInt(8), rnd);
            turned = body.yaw != y0 || body.pitch != p0;
        }
        int bits = afkMode == 2 && f.tick < afkUntil ? 32 : 0;
        if (bits != sentInput) {
            out.add(new ServerboundPlayerInputPacket(INPUTS[bits]));
            sentInput = bits;
        }
        return turned;
    }

    private void decide(SquadEngine.Frame f, Level level, int slot) {
        if (sb.afk) {
            abortDig(level);
            afk(f);
            state = State.AFK;
            return;
        }
        afkOn = false;
        Entity enemy = f.fight;
        if (enemy != null) {
            abortDig(level);
            fight(f, level, enemy);
            state = State.FIGHT;
            return;
        }
        if (f.copy) {
            Entity hit = f.hit;
            if (hit != null && hitDone != f.hitSerial) {
                if (f.tick - f.hitTick > 60 || !hit.isAlive()) {
                    hitDone = f.hitSerial;
                } else {
                    abortDig(level);
                    if (fight(f, level, hit)) hitDone = f.hitSerial;
                    state = State.FIGHT;
                    return;
                }
            }
            if (f.mine != null && mine(f, level)) {
                state = State.MINE;
                return;
            }
        }
        abortDig(level);
        if (f.following) {
            if (f.leader != null && slot >= 0 && f.slot(slot)) {
                follow(f);
                state = State.FOLLOW;
            } else {
                state = State.LOST;
            }
            return;
        }
        state = State.IDLE;
    }

    private boolean fight(SquadEngine.Frame f, Level level, Entity e) {
        AABB box = e.getBoundingBox();
        double ex = body.x, ey = body.y + body.eyeHeight(), ez = body.z;
        double d = Aim.distance(ex, ey, ez, box);
        double reach = Math.min(sb.attrs.entityReach(), 3.0) - 0.1;
        gy = box.minY;
        gyKnown = true;
        boolean switched = false;
        if (d <= reach + 1.5) {
            int w = Tools.weapon(sb);
            if (w < 0 && Tools.pierce(sb.heldItem())) w = Tools.plain(sb);
            if (w >= 0) {
                select(w, f);
                switched = true;
            }
        }
        boolean can = !switched && d <= reach && Aim.ray(ex, ey, ez, body.yaw, body.pitch, box, reach) && visible(level, ex, ey, ez, box);
        boolean attacked = f.legacy ? legacy(f, e, d, reach, can) : modern(f, level, e, d, reach, can);
        double px = Mth.clamp(ex, box.minX + 0.1, box.maxX - 0.1);
        double py = Mth.clamp(ey, box.minY + 0.2, box.maxY - 0.2);
        double pz = Mth.clamp(ez, box.minZ + 0.1, box.maxZ - 0.1);
        lookAt(px - ex, py - ey, pz - ez, f.legacy ? 45.0f : 38.0f);
        boolean far = d > reach + 0.4;
        if (far) {
            moveTo((box.minX + box.maxX) * 0.5, box.minY, (box.minZ + box.maxZ) * 0.5, 1.6, true);
            kSprint = f.legacy || d > 3.5;
            if (f.legacy && d > 4.5 && d < 10.0 && body.onGround && !body.inWater && rnd.nextInt(10) == 0) kJump = true;
        } else {
            strafe(f, d, f.legacy);
        }
        if (kSprint && body.sprinting && !srvSprint && body.onGround && (f.legacy || far) && f.tick >= wtap + 10) wtap = f.tick + 1;
        return attacked;
    }

    private boolean legacy(SquadEngine.Frame f, Entity e, double d, double reach, boolean can) {
        if (f.tick < nextClick || d > reach + 1.2) return false;
        nextClick = f.tick + CLICKS[rnd.nextInt(CLICKS.length)];
        if (!can) {
            swing(f.tick);
            return false;
        }
        boolean sprinted = body.sprinting;
        attack(f, e);
        if (sprinted && f.tick >= wtap + 10) wtap = f.tick + 1 + rnd.nextInt(2);
        return true;
    }

    private boolean modern(SquadEngine.Frame f, Level level, Entity e, double d, double reach, boolean can) {
        int charge = Math.max(lastSwing, lastSwitch) + delay() + jitter - f.tick;
        boolean air = !body.onGround && !body.inWater && !body.inLava;
        boolean falling = air && body.fallDistance > 0.0 && body.vy < 0.0;
        boolean jumpable = e instanceof LivingEntity && body.onGround && !body.inWater && !body.inLava && body.levitation < 0
            && body.jumpStrength > 0.0 && headroom(level);
        boolean opener = srvSprint && f.tick - lastHit > 40;
        if (can && charge <= 0) {
            boolean go = falling || (air ? charge < -10 : opener || !jumpable || charge < -8);
            if (go) {
                attack(f, e);
                return true;
            }
        }
        if (jumpable && !opener && d <= reach + 0.8 && charge <= 10) {
            if (srvSprint) {
                if (f.tick >= wtap) wtap = f.tick + 1;
            } else {
                kJump = true;
            }
        }
        return false;
    }

    private void attack(SquadEngine.Frame f, Entity e) {
        boolean full = f.tick - Math.max(lastSwing, lastSwitch) >= delay();
        out.add(new ServerboundAttackPacket(e.getId()));
        if (srvSprint && full) srvSprint = false;
        lastHit = f.tick;
        jitter = rnd.nextInt(3);
        swing(f.tick);
    }

    private void swing(int tick) {
        out.add(SquadCompat.SWING);
        lastSwing = tick;
    }

    private void strafe(SquadEngine.Frame f, double d, boolean legacy) {
        if (f.tick >= strafeFlip) {
            strafeSide = rnd.nextBoolean() ? 1 : -1;
            strafeFlip = f.tick + 15 + rnd.nextInt(30);
        } else if (body.horizontalCollision && !body.minorHorizontalCollision && f.tick >= flipLock) {
            strafeSide = -strafeSide;
            flipLock = f.tick + 10;
        }
        if (strafeSide > 0) kL = true;
        else kR = true;
        if (d > (legacy ? 1.6 : 2.2)) kF = true;
        else if (d < (legacy ? 0.9 : 1.3)) kB = true;
        kSprint = legacy && kF;
    }

    private boolean headroom(Level level) {
        return level.noCollision(null, new AABB(body.x - 0.3, body.y + 1.8, body.z - 0.3, body.x + 0.3, body.y + 2.55, body.z + 0.3));
    }

    private int delay() {
        double speed = Math.min(Tools.attackSpeed(sb.heldItem()), sb.attrs.attackSpeed());
        return Mth.ceil(20.0 / Math.max(0.1, speed));
    }

    private void select(int slot, SquadEngine.Frame f) {
        if (slot == sb.held) return;
        out.add(new ServerboundSetCarriedItemPacket(slot));
        sb.held = slot;
        lastSwitch = f.tick;
    }

    private boolean visible(Level level, double ex, double ey, double ez, AABB box) {
        Vec3 from = new Vec3(ex, ey, ez);
        return level.clip(new ClipContext(from, box.getCenter(), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
    }

    private boolean mine(SquadEngine.Frame f, Level level) {
        BlockPos pos = f.mine;
        BlockState st = level.getBlockState(pos);
        if (st.isAir() || st.getDestroySpeed(level, pos) < 0.0f) {
            dig = null;
            return false;
        }
        int slot = Tools.tool(sb, f.mineKind, st);
        if (slot == Tools.ANY && Tools.pierce(sb.heldItem())) slot = Tools.plain(sb);
        if (slot == -1) {
            abortDig(level);
            return false;
        }
        double ex = body.x, ey = body.y + body.eyeHeight(), ez = body.z;
        AABB cube = new AABB(pos);
        double reach = Math.min(sb.attrs.blockReach(), 4.5) - 0.3;
        double d = Aim.distance(ex, ey, ez, cube);
        Direction face = face(ex, ey, ez, pos);
        double fx = pos.getX() + 0.5 + face.getStepX() * 0.5;
        double fy = pos.getY() + 0.5 + face.getStepY() * 0.5;
        double fz = pos.getZ() + 0.5 + face.getStepZ() * 0.5;
        lookAt(fx - ex, fy - ey, fz - ez, 30.0f);
        if (d > reach) {
            abortDig(level);
            moveTo(pos.getX() + 0.5, pos.getZ() + 0.5, Math.max(1.0, reach - 1.5));
            kSprint = d > 6.0;
            return true;
        }
        if (digDelay > 0) {
            digDelay--;
            swing(f.tick);
            return true;
        }
        if (!Aim.ray(ex, ey, ez, body.yaw, body.pitch, cube, reach + 0.3)) return true;
        if (slot >= 0) select(slot, f);
        ItemStack tool = sb.heldItem();
        float speed = Tools.progress(sb, body, tool, st, level, pos);
        if (dig == null || !dig.equals(pos)) {
            abortDig(level);
            out.add(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.START_DESTROY_BLOCK, pos, face, ++predict));
            swing(f.tick);
            if (speed >= 1.0f) return true;
            dig = pos.immutable();
            digFace = face;
            digProgress = 0.0f;
        } else {
            digProgress += speed;
            swing(f.tick);
        }
        if (digProgress >= 1.0f) {
            out.add(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.STOP_DESTROY_BLOCK, dig, digFace, ++predict));
            dig = null;
            digProgress = 0.0f;
            digDelay = 5;
        }
        return true;
    }

    private void abortDig(Level level) {
        if (dig == null) return;
        if (!level.getBlockState(dig).isAir()) {
            out.add(new ServerboundPlayerActionPacket(ServerboundPlayerActionPacket.Action.ABORT_DESTROY_BLOCK, dig, Direction.DOWN));
        }
        dig = null;
        digProgress = 0.0f;
    }

    private static Direction face(double ex, double ey, double ez, BlockPos pos) {
        double dx = ex - (pos.getX() + 0.5), dy = ey - (pos.getY() + 0.5), dz = ez - (pos.getZ() + 0.5);
        double ax = Math.abs(dx), ay = Math.abs(dy), az = Math.abs(dz);
        if (ay >= ax && ay >= az) return dy > 0.0 ? Direction.UP : Direction.DOWN;
        if (ax >= az) return dx > 0.0 ? Direction.EAST : Direction.WEST;
        return dz > 0.0 ? Direction.SOUTH : Direction.NORTH;
    }

    private void follow(SquadEngine.Frame f) {
        double dx = f.slotX - body.x, dz = f.slotZ - body.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        double tx = f.slotX, tz = f.slotZ;
        double bx = body.x - f.lx, bz = body.z - f.lz, sx = f.slotX - f.lx, sz = f.slotZ - f.lz;
        double rb = Math.sqrt(bx * bx + bz * bz), rs = Math.sqrt(sx * sx + sz * sz);
        double ab = Math.atan2(bz, bx);
        double dt = Mth.wrapDegrees(Math.toDegrees(Math.atan2(sz, sx) - ab));
        if (rb < rs + 2.5 && (Math.abs(dt) > 25.0 || rb < 1.2)) {
            if (orbit == 0 || Math.abs(dt) < 150.0) orbit = dt >= 0.0 ? 1 : -1;
            double a = ab + Math.toRadians(orbit * Math.min(Math.abs(dt), 45.0));
            double r = Math.max(1.5, rs + (rb - rs) * 0.5);
            tx = f.lx + Math.cos(a) * r;
            tz = f.lz + Math.sin(a) * r;
        } else {
            orbit = 0;
        }
        moveTo(tx, f.ly, tz, 0.35, true);
        kSprint = dist > 3.0 || f.leaderSprint && dist > 1.0;
        if (dist < 3.0) {
            if (f.leaderSneak) kSneak = true;
            if (f.leaderJump) kJump = true;
        }
        if (dist > 2.0) {
            look = true;
            faceMove = true;
            lookYaw = Aim.yaw(tx - body.x, tz - body.z);
            lookPitch = 8.0f;
            turn = 22.0f;
        } else {
            lookAt(f.lx - body.x, f.leaderEye - (body.y + body.eyeHeight()), f.lz - body.z, 10.0f);
        }
    }

    private void afk(SquadEngine.Frame f) {
        if (!afkOn) {
            afkOn = true;
            ax = body.x;
            az = body.z;
            afkNext = f.tick + 20 + rnd.nextInt(60);
            afkUntil = 0;
            afkMode = -1;
            afkWalk = false;
        }
        if (f.tick >= afkNext) {
            afkMode = rnd.nextInt(6);
            switch (afkMode) {
                case 0, 1 -> {
                    afkYaw = body.yaw + (float) (rnd.nextDouble() * 160.0 - 80.0);
                    afkPitch = (float) (rnd.nextDouble() * 55.0 - 20.0);
                    afkUntil = f.tick + 40;
                }
                case 2 -> {
                    double a = rnd.nextDouble() * Math.PI * 2.0, r = 0.6 + rnd.nextDouble() * 0.9;
                    agx = ax + Math.cos(a) * r;
                    agz = az + Math.sin(a) * r;
                    afkWalk = true;
                    afkUntil = f.tick + 30;
                }
                case 3 -> kJump = true;
                case 4 -> afkUntil = f.tick + 10 + rnd.nextInt(30);
                default -> swing(f.tick);
            }
            afkNext = f.tick + 60 + rnd.nextInt(260);
        }
        if ((afkMode == 0 || afkMode == 1) && f.tick < afkUntil) {
            look = true;
            lookYaw = afkYaw;
            lookPitch = afkPitch;
            turn = 4.0f + rnd.nextInt(8);
        }
        if (afkMode == 4 && f.tick < afkUntil) kSneak = true;
        if (afkWalk) {
            if (f.tick < afkUntil) {
                moveTo(agx, agz, 0.25);
                return;
            }
            afkWalk = false;
        }
        double hx = ax - body.x, hz = az - body.z;
        if (hx * hx + hz * hz > 0.36) moveTo(ax, az, 0.3);
    }

    private void lookAt(double dx, double dy, double dz, float speed) {
        look = true;
        lookYaw = Aim.yaw(dx, dz);
        lookPitch = Aim.pitch(dx, dy, dz);
        turn = speed;
    }

    private void moveTo(double x, double z, double radius) {
        goal = true;
        gx = x;
        gz = z;
        arrive = radius;
    }

    private void moveTo(double x, double y, double z, double radius, boolean knownY) {
        moveTo(x, z, radius);
        gy = y;
        gyKnown = knownY;
    }

    private boolean navigate(SquadEngine.Frame f, Level level) {
        if (parked || body.inLava) return false;
        double dx = gx - body.x, dz = gz - body.z;
        double near = Math.max(arrive, 1.0);
        if (dx * dx + dz * dz <= near * near + 1.0) {
            route = null;
            return false;
        }
        if (f.tick - directTick >= 5) {
            directTick = f.tick;
            directOk = f.paths.direct(level, body.x, body.y, body.z, gx, gz, body.stepHeight);
        }
        if (directOk) {
            route = null;
            return false;
        }
        boolean stale = route == null || route.done();
        if (!stale) {
            double mx = route.gx - gx, mz = route.gz - gz;
            stale = mx * mx + mz * mz > 4.0;
        }
        if (stale && f.tick - routeTick >= replan(f) && f.plans > 0) {
            f.plans--;
            routeTick = f.tick;
            route = f.paths.plan(level, body.x, body.y, body.z, gx, gy, gz, gyKnown, arrive, body.stepHeight);
            misses = route == null ? Math.min(misses + 1, 3) : 0;
            missX = gx;
            missZ = gz;
            best = Double.MAX_VALUE;
            stuck = 0;
        }
        if (route == null) return false;
        while (!route.done()) {
            int i = route.at;
            double wx = route.x[i] - body.x, wz = route.z[i] - body.z;
            double w2 = wx * wx + wz * wz;
            boolean last = i == route.size - 1;
            boolean flat = body.inWater || Math.abs(route.y[i] - body.y) < 0.75;
            double tol = last ? 0.3 : 0.55;
            if (flat && w2 <= tol * tol) {
                route.at++;
                continue;
            }
            if (!last && flat && w2 < 1.0) {
                double sx = route.x[i + 1] - route.x[i], sz = route.z[i + 1] - route.z[i];
                if (sx * wx + sz * wz < 0.0) {
                    route.at++;
                    continue;
                }
            }
            break;
        }
        if (route.done()) {
            route = null;
            return false;
        }
        wpx = route.x[route.at];
        wpy = route.y[route.at];
        wpz = route.z[route.at];
        return true;
    }

    private int replan(SquadEngine.Frame f) {
        int wait = Math.max(10, (f.bots + 1) / 2);
        if (misses < 2) return wait;
        double dx = missX - gx, dz = missZ - gz;
        return dx * dx + dz * dz > 4.0 ? wait : Math.max(wait, misses == 2 ? 20 : 40);
    }

    private void water(Level level) {
        swim = false;
        dive = false;
        hover = false;
        deep = false;
        if (body.inLava || body.breathing || body.air >= Body.MAX_AIR - 6) surfacing = false;
        if (!body.inWater || body.inLava) return;
        double surf = body.surface(level);
        if (Double.isNaN(surf)) return;
        double eye = body.y + body.eyeHeight();
        int need = 60 + (int) Math.max(0.0, (surf - eye) / 0.3);
        if (!body.breathing && body.air < need) surfacing = true;
        deep = surf - bottom(level) > 1.5;
        if (!deep) return;
        double hx = gx - body.x, hz = gz - body.z;
        if (surfacing) {
            if (eye < surf - 1.5) {
                swim = true;
                look = true;
                lookYaw = goal ? Aim.yaw(hx, hz) : body.yaw;
                lookPitch = -55.0f;
                turn = 16.0f;
            }
            return;
        }
        if (!goal || parked) {
            hover = gyKnown && gy + 1.0 < body.y;
            return;
        }
        double hd = Math.sqrt(hx * hx + hz * hz);
        if (gyKnown && gy + 1.6 < surf - 0.4 && hd < 24.0) {
            double ty = gy + 0.9;
            if (hd < arrive + 0.5 && Math.abs(ty - eye) < 1.0) {
                hover = true;
                return;
            }
            dive = true;
            swim = true;
            lookAt(hx, ty - eye, hz, 16.0f);
            return;
        }
        if (hd > 3.0 && !body.horizontalCollision) {
            swim = true;
            look = true;
            lookYaw = Aim.yaw(hx, hz);
            lookPitch = (float) Mth.clamp((eye - (surf - 0.35)) * 40.0, -20.0, 20.0);
            turn = 16.0f;
        }
    }

    private double bottom(Level level) {
        probe.set(Mth.floor(body.x), Mth.floor(body.y), Mth.floor(body.z));
        for (int i = 0; i < 8; i++) {
            if (!level.getFluidState(probe).is(FluidTags.WATER)) break;
            probe.move(Direction.DOWN);
        }
        return probe.getY() + 1.0;
    }

    private void waterKeys() {
        if (!body.inWater || body.inLava) return;
        if (swim) {
            kF = true;
            kB = false;
            kL = false;
            kR = false;
            kSneak = false;
            if (body.swimming) {
                kSprint = true;
                kJump = dive ? body.horizontalCollision : surfacing;
            } else if (body.eyeInWater) {
                kSprint = true;
                kJump = false;
            } else {
                kSprint = false;
                kSneak = true;
                kJump = false;
            }
            return;
        }
        kSprint = false;
        if (body.swimming && !body.onGround) kF = false;
        if (hover) {
            kF = kB = kL = kR = false;
            kJump = false;
            return;
        }
        if (deep || surfacing || body.eyeInWater || goal && body.waterHeight > 0.4) kJump = true;
    }

    private void steer(SquadEngine.Frame f, boolean path) {
        double dx = gx - body.x, dz = gz - body.z;
        double d2 = dx * dx + dz * dz;
        if (parked) {
            double px = gx - parkX, pz = gz - parkZ;
            if (px * px + pz * pz < 2.25) return;
            unpark();
        }
        if (swim || hover || d2 <= arrive * arrive) {
            best = Double.MAX_VALUE;
            stuck = 0;
            blocked = 0;
            return;
        }
        double d = Math.sqrt(d2);
        double tx = path ? wpx : gx, tz = path ? wpz : gz;
        double tdx = tx - body.x, tdz = tz - body.z;
        double td2 = tdx * tdx + tdz * tdz;
        double progress = path ? Math.sqrt(td2) + route.left() : d;
        double mx = gx - lgx, mz = gz - lgz;
        lgx = gx;
        lgz = gz;
        if (mx * mx + mz * mz > 0.0025 || progress < best - 0.05) {
            best = progress;
            stuck = 0;
        } else {
            stuck++;
        }
        if (body.horizontalCollision && !body.minorHorizontalCollision) blocked++;
        else blocked = 0;
        float move = Aim.yaw(tdx, tdz);
        if (!path && f.tick < strafeUntil) move += strafeLeft ? -70.0f : 70.0f;
        switch (Math.round(Mth.wrapDegrees(move - body.yaw) / 45.0f)) {
            case 0 -> kF = true;
            case 1 -> {
                kF = true;
                kR = true;
            }
            case 2 -> kR = true;
            case 3 -> {
                kB = true;
                kR = true;
            }
            case -1 -> {
                kF = true;
                kL = true;
            }
            case -2 -> kL = true;
            case -3 -> {
                kB = true;
                kL = true;
            }
            default -> kB = true;
        }
        if (body.horizontalCollision && !body.minorHorizontalCollision && body.onGround) kJump = true;
        if (path && body.onGround && wpy - body.y > body.stepHeight + 0.01 && td2 < 1.6) kJump = true;
        if (stuck > 40 && d <= 3.0) {
            park();
        } else if ((stuck > 40 || blocked > 30) && f.tick >= strafeUntil) {
            if (route != null) {
                route = null;
                routeTick = f.tick;
                directTick = f.tick;
                directOk = false;
            }
            strafeLeft = rnd.nextBoolean();
            strafeUntil = f.tick + 15;
            stuck = Math.min(stuck, 20);
            blocked = 0;
        }
    }

    private void park() {
        parked = true;
        parkX = gx;
        parkZ = gz;
        kF = kB = kL = kR = kJump = false;
        stuck = 0;
        best = Double.MAX_VALUE;
    }

    private void unpark() {
        parked = false;
        stuck = 0;
        blocked = 0;
        best = Double.MAX_VALUE;
        strafeUntil = 0;
    }

    private void guard(Level level, SquadEngine.Frame f) {
        if (!body.onGround || body.inWater || body.inLava) return;
        float fw = (kF ? 1.0f : 0.0f) - (kB ? 1.0f : 0.0f), st = (kL ? 1.0f : 0.0f) - (kR ? 1.0f : 0.0f);
        double r = body.yaw * (Math.PI / 180.0);
        double sin = Math.sin(r), cos = Math.cos(r);
        double mx = st * cos - fw * sin, mz = fw * cos + st * sin;
        double len = Math.sqrt(mx * mx + mz * mz);
        if (len < 1.0E-4) return;
        int bx = Mth.floor(body.x + mx / len * 0.7), bz = Mth.floor(body.z + mz / len * 0.7), by = Mth.floor(body.y + 0.01);
        if (danger(level, bx, by, bz) || danger(level, bx, by - 1, bz)) {
            halt();
            return;
        }
        if (solid(level, bx, by, bz) || solid(level, bx, by - 1, bz)) return;
        int drop = 3;
        if (f.leader != null) drop += (int) Mth.clamp(body.y - f.ly, 0.0, 9.0);
        for (int i = 2; i <= drop + 1; i++) {
            if (danger(level, bx, by - i, bz)) break;
            if (solid(level, bx, by - i, bz) || water(level, bx, by - i, bz)) return;
        }
        halt();
    }

    private void halt() {
        kF = kB = kL = kR = kSprint = false;
        if (!body.inWater) kJump = false;
    }

    private boolean danger(Level level, int x, int y, int z) {
        BlockState s = level.getBlockState(probe.set(x, y, z));
        return s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.MAGMA_BLOCK)
            || s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POWDER_SNOW);
    }

    private boolean solid(Level level, int x, int y, int z) {
        probe.set(x, y, z);
        return !level.getBlockState(probe).getCollisionShape(level, probe).isEmpty();
    }

    private boolean water(Level level, int x, int y, int z) {
        return level.getFluidState(probe.set(x, y, z)).is(FluidTags.WATER);
    }

    private void physics(Level level) {
        BlockPos support = body.support;
        if (!kF && !kB && !kL && !kR && !kJump && !kSneak && !body.shift && !body.crouching && !body.sprinting
            && body.onGround && body.vx == 0.0 && body.vz == 0.0 && body.vy <= 0.0 && body.levitation < 0
            && !body.inWater && !body.inLava && !body.stuck && body.pose == Body.STAND
            && support != null && solid(level, support.getX(), support.getY(), support.getZ())) {
            return;
        }
        body.tick(level, kF, kB, kL, kR, kJump, kSneak, kSprint);
    }

    private void attributes() {
        SquadBot.Attrs a = sb.attrs;
        body.speed = a.speed();
        body.jumpStrength = a.jump();
        body.stepHeight = a.step();
        body.gravity = a.gravity();
        body.sneakFactor = a.sneak();
        body.frictionMod = a.friction();
        body.airDragMod = a.airDrag();
        body.waterEfficiency = a.water();
        body.jumpBoost = sb.jumpBoost;
        body.levitation = sb.levitation;
        body.slowFalling = sb.slowFalling;
        body.foodOk = sb.food > 6 || sb.gameMode == 1;
        body.breathing = sb.breathing() || sb.gameMode == 1;
    }

    private Packet<?> sprint(int id, boolean on) {
        if (id != sprintFor) {
            sprintOn = command(id, ServerboundPlayerCommandPacket.Action.START_SPRINTING);
            sprintOff = command(id, ServerboundPlayerCommandPacket.Action.STOP_SPRINTING);
            sprintFor = id;
        }
        return on ? sprintOn : sprintOff;
    }

    private static Packet<?> command(int id, ServerboundPlayerCommandPacket.Action action) {
        FriendlyByteBuf buf = new FriendlyByteBuf(Unpooled.buffer(8));
        try {
            buf.writeVarInt(id);
            buf.writeEnum(action);
            buf.writeVarInt(0);
            return ServerboundPlayerCommandPacket.STREAM_CODEC.decode(buf);
        } catch (Throwable t) {
            return null;
        } finally {
            buf.release();
        }
    }
}
