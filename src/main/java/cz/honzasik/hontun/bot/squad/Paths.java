package cz.honzasik.hontun.bot.squad;

import it.unimi.dsi.fastutil.longs.Long2DoubleOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;
import java.util.PriorityQueue;

final class Paths {
    static final class Route {
        final double[] x, y, z;
        final boolean[] wet;
        final double[] rest;
        final int size;
        final double gx, gz;
        int at;

        private Route(List<double[]> pts, double gx, double gz) {
            size = pts.size();
            x = new double[size];
            y = new double[size];
            z = new double[size];
            wet = new boolean[size];
            rest = new double[size + 1];
            for (int i = 0; i < size; i++) {
                double[] p = pts.get(i);
                x[i] = p[0];
                y[i] = p[1];
                z[i] = p[2];
                wet[i] = p[3] != 0.0;
            }
            for (int i = size - 2; i >= 0; i--) {
                double dx = x[i + 1] - x[i], dz = z[i + 1] - z[i];
                rest[i] = rest[i + 1] + Math.sqrt(dx * dx + dz * dz);
            }
            this.gx = gx;
            this.gz = gz;
        }

        boolean done() {
            return at >= size;
        }

        double left() {
            return at >= size ? 0.0 : rest[at];
        }
    }

    private static final class Node {
        final int x, y, z;
        final double fy;
        final boolean wet;
        Node parent;
        double g = Double.MAX_VALUE, h;
        boolean closed;

        Node(int x, int y, int z, double fy, boolean wet) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.fy = fy;
            this.wet = wet;
        }
    }

    private record Entry(Node node, double f) {
    }

    private static final double MISSING = Double.NEGATIVE_INFINITY;
    private static final double JUMP = 1.25;
    private static final double BELOW = 0.4;
    private static final double FEET = 0.6;
    private static final int DROP = 3;
    private static final int RANGE = 28;
    private static final int BUDGET = 900;
    private static final double LOOK = 20.0;
    private static final int[] DX = {1, -1, 0, 0, 1, 1, -1, -1};
    private static final int[] DZ = {0, 0, 1, -1, 1, -1, 1, -1};

    private final Long2DoubleOpenHashMap floors = new Long2DoubleOpenHashMap();
    private final LongOpenHashSet wets = new LongOpenHashSet();
    private final BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
    private Level level;
    private double step;
    private int chunkX, chunkZ;
    private boolean chunkKnown, chunkOk;

    private void begin(Level level, double step) {
        if (this.level != level) {
            this.level = level;
            fresh();
        }
        this.step = step;
        chunkKnown = false;
    }

    void fresh() {
        boolean big = floors.size() > 4096;
        floors.clear();
        wets.clear();
        if (big) {
            floors.trim(1024);
            wets.trim(256);
        }
    }

    void forget() {
        level = null;
        floors.clear();
        floors.trim(64);
        wets.clear();
        wets.trim(16);
    }

    boolean direct(Level level, double sx, double sy, double sz, double gx, double gz, double step) {
        begin(level, step);
        double dx = gx - sx, dz = gz - sz, len = Math.sqrt(dx * dx + dz * dz);
        if (len < 0.5) return true;
        double reach = Math.min(len, LOOK), ux = dx / len, uz = dz / len;
        int n = (int) Math.ceil(reach / 0.4);
        double fy = sy;
        for (int i = 1; i <= n; i++) {
            double t = Math.min(reach, i * 0.4);
            double px = sx + ux * t, pz = sz + uz * t;
            int cx = Mth.floor(px), cz = Mth.floor(pz), cy = Mth.floor(fy + 1.0E-4);
            double nf = Double.NaN;
            for (int d = 1; d >= -DROP; d--) {
                double v = floor(cx, cy + d, cz);
                if (Double.isNaN(v) || v - fy > JUMP + 1.0E-4) continue;
                nf = v;
                break;
            }
            if (Double.isNaN(nf)) return false;
            if (nf - fy > step + 1.0E-4 && !boxFree(px - 0.3, fy + 1.0E-3, pz - 0.3, px + 0.3, nf + 1.8, pz + 0.3)) return false;
            if (!boxFree(px - 0.3, Math.max(nf, fy) + 1.0E-3, pz - 0.3, px + 0.3, Math.max(nf, fy) + 1.8, pz + 0.3)) return false;
            fy = nf;
        }
        return true;
    }

    Route plan(Level level, double sx, double sy, double sz, double gx, double gy, double gz, boolean knownY, double arrive, double step) {
        begin(level, step);
        int bx = Mth.floor(sx), by = Mth.floor(sy + 1.0E-4), bz = Mth.floor(sz);
        Long2ObjectOpenHashMap<Node> nodes = new Long2ObjectOpenHashMap<>();
        PriorityQueue<Entry> open = new PriorityQueue<>((a, b) -> Double.compare(a.f, b.f));
        Node start = new Node(bx, by, bz, sy, false);
        start.g = 0.0;
        start.h = h(start, gx, gy, gz, knownY);
        nodes.put(BlockPos.asLong(bx, by, bz), start);
        open.add(new Entry(start, start.h));
        Node best = start, end = null;
        double reachSq = Math.max(arrive, 0.6) + 0.5;
        reachSq *= reachSq;
        int expanded = 0;
        while (!open.isEmpty() && expanded < BUDGET) {
            Entry e = open.poll();
            Node a = e.node;
            if (a.closed || e.f > a.g + a.h + 1.0E-9) continue;
            a.closed = true;
            expanded++;
            double ax = a.x + 0.5 - gx, az = a.z + 0.5 - gz;
            if (a != start && ax * ax + az * az <= reachSq && (!knownY || Math.abs(a.fy - gy) < 1.5)) {
                end = a;
                break;
            }
            if (a.h < best.h) best = a;
            for (int i = 0; i < 8; i++) {
                int nx = a.x + DX[i], nz = a.z + DZ[i];
                if (Math.abs(nx - bx) > RANGE || Math.abs(nz - bz) > RANGE) continue;
                boolean diag = DX[i] != 0 && DZ[i] != 0;
                for (int d = 1; d >= -DROP; d--) {
                    int ny = a.y + d;
                    double fb = floor(nx, ny, nz);
                    if (Double.isNaN(fb)) continue;
                    double rise = fb - a.fy;
                    if (rise > JUMP + 1.0E-4) continue;
                    double cost = diag ? 1.4142135 : 1.0;
                    if (rise > step + 1.0E-4) {
                        if (diag || !clear(a.x, a.z, a.fy, fb + 1.8)) break;
                        cost += 1.0;
                    } else if (rise < -FEET) {
                        if (diag || !clear(nx, nz, fb, a.fy + 1.8)) break;
                        cost -= rise * 0.4;
                    } else if (diag) {
                        double top = Math.max(a.fy, fb);
                        if (!clear(a.x + DX[i], a.z, top, top + 1.8) || !clear(a.x, a.z + DZ[i], top, top + 1.8)) break;
                    }
                    boolean wet = wets.contains(BlockPos.asLong(nx, ny, nz));
                    if (wet || a.wet) cost *= 2.0;
                    long k = BlockPos.asLong(nx, ny, nz);
                    Node b = nodes.get(k);
                    double g = a.g + cost;
                    if (b == null) {
                        b = new Node(nx, ny, nz, fb, wet);
                        b.h = h(b, gx, gy, gz, knownY);
                        nodes.put(k, b);
                    } else if (b.closed || g >= b.g) {
                        break;
                    }
                    b.g = g;
                    b.parent = a;
                    open.add(new Entry(b, g + b.h));
                    break;
                }
            }
        }
        if (end == null) {
            if (best == start || best.h > start.h - 1.0) return null;
            end = best;
        }
        List<double[]> pts = new ArrayList<>();
        for (Node n = end; n != null && n != start; n = n.parent) pts.add(0, new double[]{n.x + 0.5, n.fy, n.z + 0.5, n.wet ? 1.0 : 0.0});
        if (pts.isEmpty()) return null;
        return new Route(smooth(sx, sy, sz, pts), gx, gz);
    }

    private static double h(Node n, double gx, double gy, double gz, boolean knownY) {
        double dx = n.x + 0.5 - gx, dz = n.z + 0.5 - gz;
        double v = Math.sqrt(dx * dx + dz * dz);
        return knownY ? v + Math.abs(n.fy - gy) * 0.5 : v;
    }

    private List<double[]> smooth(double sx, double sy, double sz, List<double[]> pts) {
        List<double[]> out = new ArrayList<>();
        double cx = sx, cy = sy, cz = sz;
        boolean cw = false;
        int i = 0;
        while (i < pts.size()) {
            int j = Math.min(pts.size() - 1, i + 8);
            while (j > i && !straight(cx, cy, cz, cw, pts.get(j))) j--;
            double[] q = pts.get(j);
            out.add(q);
            cx = q[0];
            cy = q[1];
            cz = q[2];
            cw = q[3] != 0.0;
            i = j + 1;
        }
        return out;
    }

    private boolean straight(double ax, double ay, double az, boolean aw, double[] b) {
        boolean bw = b[3] != 0.0;
        if (aw != bw || Math.abs(b[1] - ay) > 0.05) return false;
        double dx = b[0] - ax, dz = b[2] - az, len = Math.sqrt(dx * dx + dz * dz);
        int n = (int) Math.ceil(len / 0.25);
        int fy = Mth.floor(ay + 1.0E-4);
        for (int i = 1; i < n; i++) {
            double t = (double) i / n;
            double px = ax + dx * t, pz = az + dz * t;
            int cx = Mth.floor(px), cz = Mth.floor(pz);
            double v = floor(cx, fy, cz);
            if (Double.isNaN(v) || Math.abs(v - ay) > 0.05 || wets.contains(BlockPos.asLong(cx, fy, cz)) != aw) return false;
            if (!boxFree(px - 0.36, ay + 1.0E-3, pz - 0.36, px + 0.36, ay + 1.8, pz + 0.36)) return false;
        }
        return true;
    }

    private double floor(int x, int y, int z) {
        long k = BlockPos.asLong(x, y, z);
        double c = floors.getOrDefault(k, MISSING);
        if (c != MISSING) return c;
        double v = compute(x, y, z, k);
        floors.put(k, v);
        return v;
    }

    private double compute(int x, int y, int z, long k) {
        if (!loaded(x, z)) return Double.NaN;
        BlockState at = level.getBlockState(p.set(x, y, z));
        if (bad(at)) return Double.NaN;
        double fy = Double.NaN;
        VoxelShape sa = at.getCollisionShape(level, p);
        if (!sa.isEmpty()) {
            double top = sa.max(Direction.Axis.Y);
            if (top > FEET + 1.0E-4) return Double.NaN;
            fy = y + top;
        }
        BlockState under = level.getBlockState(p.set(x, y - 1, z));
        if (bad(under)) return Double.NaN;
        VoxelShape su = under.getCollisionShape(level, p);
        if (!su.isEmpty()) {
            double top = y - 1 + su.max(Direction.Axis.Y);
            if (top >= y - BELOW - 1.0E-4 && top <= y + FEET + 1.0E-4 && (Double.isNaN(fy) || top > fy)) fy = top;
        }
        boolean wet = false;
        if (Double.isNaN(fy)) {
            if (!at.getFluidState().is(FluidTags.WATER) || level.getFluidState(p.set(x, y + 1, z)).is(FluidTags.WATER)) return Double.NaN;
            fy = y;
            wet = true;
        }
        if (!clear(x, z, fy, fy + 1.8)) return Double.NaN;
        if (wet) wets.add(k);
        return fy;
    }

    private boolean clear(int x, int z, double from, double to) {
        return boxFree(x + 0.2, from + 1.0E-7, z + 0.2, x + 0.8, to - 1.0E-7, z + 0.8);
    }

    private boolean boxFree(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        int x0 = Mth.floor(minX), x1 = Mth.floor(maxX - 1.0E-7);
        int y0 = Mth.floor(minY), y1 = Mth.floor(maxY - 1.0E-7);
        int z0 = Mth.floor(minZ), z1 = Mth.floor(maxZ - 1.0E-7);
        for (int bx = x0; bx <= x1; bx++) {
            for (int bz = z0; bz <= z1; bz++) {
                if (!loaded(bx, bz)) return false;
                for (int by = y0; by <= y1; by++) {
                    BlockState s = level.getBlockState(p.set(bx, by, bz));
                    if (s.isAir()) continue;
                    if (bad(s)) return false;
                    VoxelShape sh = s.getCollisionShape(level, p);
                    if (sh.isEmpty()) continue;
                    if (sh == Shapes.block()) return false;
                    for (AABB a : sh.toAabbs()) {
                        if (a.maxX + bx > minX && a.minX + bx < maxX && a.maxY + by > minY && a.minY + by < maxY && a.maxZ + bz > minZ && a.minZ + bz < maxZ) {
                            return false;
                        }
                    }
                }
            }
        }
        return true;
    }

    private boolean loaded(int x, int z) {
        int cx = SectionPos.blockToSectionCoord(x), cz = SectionPos.blockToSectionCoord(z);
        if (!chunkKnown || cx != chunkX || cz != chunkZ) {
            chunkKnown = true;
            chunkX = cx;
            chunkZ = cz;
            chunkOk = level.getChunkSource().hasChunk(cx, cz);
        }
        return chunkOk;
    }

    private static boolean bad(BlockState s) {
        return s.getFluidState().is(FluidTags.LAVA) || s.is(BlockTags.FIRE) || s.is(BlockTags.CAMPFIRES) || s.is(Blocks.MAGMA_BLOCK)
            || s.is(Blocks.CACTUS) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.WITHER_ROSE) || s.is(Blocks.POWDER_SNOW);
    }
}
