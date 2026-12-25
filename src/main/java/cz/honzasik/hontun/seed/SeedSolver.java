package cz.honzasik.hontun.seed;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.seed.math.BedrockLattice;
import cz.honzasik.hontun.seed.math.HashedSeedResolver;
import cz.honzasik.hontun.seed.math.OverworldBedrockResolver;
import cz.honzasik.hontun.seed.math.StructureSeed;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.serverlog.LogModel;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class SeedSolver {
    public static final SeedSolver INSTANCE = new SeedSolver();

    public static final int MIN_OBS_PER_BAND = 20;
    private static final long FULL_OUTER = 1L << 36;

    private final int workerThreads;
    private final ExecutorService exec;
    private final List<WorkerHandle> live = new ArrayList<>();
    private final Object lock = new Object();

    private SeedSolver() {
        this.workerThreads = Math.max(1, Runtime.getRuntime().availableProcessors() / 2);
        ThreadPoolExecutor t = new ThreadPoolExecutor(workerThreads, workerThreads, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<>(), r -> {
            Thread th = new Thread(r, "Hontun-seed-solver");
            th.setDaemon(true);
            th.setPriority(Thread.MIN_PRIORITY);
            return th;
        });
        t.allowCoreThreadTimeOut(true);
        this.exec = t;
    }

    public boolean running() {
        synchronized (lock) {
            return !live.isEmpty();
        }
    }

    public void cancelAll() {
        synchronized (lock) {
            for (WorkerHandle h : live) h.cancel.set(true);
            live.clear();
        }
    }

    public boolean start() {
        synchronized (lock) {
            if (!live.isEmpty()) return false;
        }
        int run = SeedInfo.run();
        BedrockEvidence.Snapshot snap = BedrockEvidence.snapshot();
        List<BedrockLattice.Obs> floorObs = buildObs(snap.netherFloor(), true);
        List<BedrockLattice.Obs> roofObs = buildObs(snap.netherRoof(), false);
        List<OverworldBedrockResolver.Observation> owObs = buildOwObs(snap.owFloor());
        if (floorObs.size() < MIN_OBS_PER_BAND && roofObs.size() < MIN_OBS_PER_BAND) {
            SeedInfo.setCrackState(SeedInfo.CrackState.IDLE, "Need at least " + MIN_OBS_PER_BAND + " Nether bedrock observations.");
            return false;
        }
        boolean hashed = SeedInfo.hashedPresent() && SeedInfo.hashedSeed() != 0L;
        if (!hashed && owObs.size() < 120) {
            SeedInfo.setCrackState(SeedInfo.CrackState.IDLE, "No hashed seed; need at least 120 Overworld bedrock observations (" + owObs.size() + " so far).");
            return false;
        }
        boolean useFloor = floorObs.size() >= MIN_OBS_PER_BAND;
        BedrockLattice.Obs[] primary = (useFloor ? floorObs : roofObs).toArray(new BedrockLattice.Obs[0]);
        Arrays.sort(primary, Comparator.comparingInt(o -> o.bedrock ? o.threshold : (1 << 24) - o.threshold));
        int nameHash = useFloor ? StructureSeed.FLOOR_NAME_HASH : StructureSeed.ROOF_NAME_HASH;
        BedrockLattice.Obs[] secondary = useFloor ? roofObs.toArray(new BedrockLattice.Obs[0]) : new BedrockLattice.Obs[0];
        int secondaryHash = StructureSeed.ROOF_NAME_HASH;
        boolean hashAvailable = hashed;
        long hashedValue = hashed ? SeedInfo.hashedSeed() : 0L;
        HopTracker.Hop hop = HopTracker.current();
        Target target = new Target(run, hop == null ? 0 : hop.number(), SeedInfo.hashedWorld(), hashedValue);
        OverworldBedrockResolver.Observation[] owArr = owObs.toArray(new OverworldBedrockResolver.Observation[0]);

        int n = workerThreads;
        SeedInfo.begin(hashedValue, "Searching 2^36 shards on " + n + " threads...");
        SeedInfo.setCrackProgress(0, FULL_OUTER);

        long chunk = (FULL_OUTER + n - 1) / n;
        AtomicBoolean cancel = new AtomicBoolean(false);
        AtomicInteger foundVerified = new AtomicInteger(0);
        List<Long> narrowed = Collections.synchronizedList(new ArrayList<>());
        List<BedrockLattice.Progress> progs = new ArrayList<>();
        List<Future<?>> futures = new ArrayList<>();
        WorkerHandle group = new WorkerHandle(cancel);
        synchronized (lock) {
            live.add(group);
        }
        for (int i = 0; i < n; i++) {
            long s = (long) i * chunk;
            long e = Math.min(FULL_OUTER, s + chunk);
            if (s >= e) break;
            BedrockLattice.Progress pr = new BedrockLattice.Progress();
            progs.add(pr);
            futures.add(exec.submit(() -> scanRange(s, e, primary, nameHash, secondary, secondaryHash,
                    hashAvailable, target, owArr, cancel, pr, narrowed, foundVerified)));
        }
        Thread coord = new Thread(() -> coordinate(group, run, futures, progs, narrowed, foundVerified, hashAvailable, owArr.length),
                "Hontun-seed-coord");
        coord.setDaemon(true);
        coord.setPriority(Thread.MIN_PRIORITY);
        coord.start();
        return true;
    }

    private void scanRange(long start, long end, BedrockLattice.Obs[] primary, int nameHash,
                           BedrockLattice.Obs[] secondary, int secondaryHash, boolean hashAvailable, Target target,
                           OverworldBedrockResolver.Observation[] owObs, AtomicBoolean cancel,
                           BedrockLattice.Progress progress, List<Long> narrowed, AtomicInteger foundVerified) {
        try {
            BedrockLattice.solve(primary, start, end, cancel, progress, 0,
                    ssf -> onCandidate(ssf, nameHash, secondary, secondaryHash, hashAvailable, target, owObs, narrowed, foundVerified, cancel));
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] seed solver crashed", t);
            SeedInfo.crackState(target.run(), SeedInfo.CrackState.FAILED, "Solver error: " + t.getClass().getSimpleName());
            cancel.set(true);
        }
    }

    private void onCandidate(long ssfLow48, int nameHash, BedrockLattice.Obs[] secondary, int secondaryHash,
                             boolean hashAvailable, Target target, OverworldBedrockResolver.Observation[] owObs,
                             List<Long> narrowed, AtomicInteger foundVerified, AtomicBoolean cancel) {
        if (cancel.get()) return;
        long[] wsLow48s = StructureSeed.surfaceLow48ToWorldSeedsLow48(ssfLow48, nameHash);
        for (long low48 : wsLow48s) {
            long ws;
            if (hashAvailable) {
                ws = HashedSeedResolver.resolveUpper16(low48, target.hash());
            } else {
                ws = OverworldBedrockResolver.resolveUnique(low48, owObs);
            }
            if (ws != Long.MIN_VALUE) {
                boolean secondaryOk = secondary.length == 0 || verifySecondary(ws, secondary, secondaryHash);
                long now = System.currentTimeMillis();
                if (!SeedInfo.cracked(target.run(), target.hash(), ws, secondaryOk, now)) return;
                if (target.hash() != 0L && target.hop() > 0) HopTracker.solved(target.hop(), new LogModel.Seed(target.world(), target.hash(), ws, secondaryOk, now));
                if (secondaryOk) {
                    foundVerified.incrementAndGet();
                    cancel.set(true);
                }
                return;
            }
            narrowed.add(low48);
        }
    }

    private void coordinate(WorkerHandle group, int run, List<Future<?>> futures, List<BedrockLattice.Progress> progs,
                            List<Long> narrowed, AtomicInteger foundVerified, boolean hashAvailable, int owObsLen) {
        try {
            while (true) {
                SeedInfo.crackProgress(run, sumProgress(progs), FULL_OUTER);
                if (group.cancel.get()) break;
                boolean allDone = true;
                for (Future<?> f : futures) {
                    if (!f.isDone()) {
                        allDone = false;
                        break;
                    }
                }
                if (allDone) break;
                Thread.sleep(400L);
            }
            for (Future<?> f : futures) {
                try {
                    f.get();
                } catch (Throwable ignored) {
                }
            }
            SeedInfo.crackProgress(run, sumProgress(progs), FULL_OUTER);
            boolean aborted = group.cancel.get() && foundVerified.get() == 0 && !SeedInfo.crackedSeedPresent();
            if (!aborted && !SeedInfo.crackedSeedPresent()) {
                int count;
                synchronized (narrowed) {
                    count = narrowed.size();
                }
                if (count > 0) {
                    SeedInfo.narrowed(run, count);
                    if (hashAvailable) {
                        SeedInfo.crackState(run, SeedInfo.CrackState.SPOOFED, "Lattice yielded " + count + " candidates but hashed seed matches none.");
                    } else if (owObsLen == 0) {
                        SeedInfo.crackState(run, SeedInfo.CrackState.NARROWED, "Lattice narrowed to " + count + " candidates. Collect overworld bedrock to resolve upper 16 bits.");
                    } else {
                        SeedInfo.crackState(run, SeedInfo.CrackState.NARROWED, "Lattice yielded " + count + " candidates but overworld bedrock didn't uniquely resolve upper 16 bits.");
                    }
                } else {
                    SeedInfo.crackState(run, SeedInfo.CrackState.FAILED, "No candidates found. Collect more bedrock samples.");
                }
            }
        } catch (InterruptedException ignored) {
        } finally {
            synchronized (lock) {
                live.remove(group);
            }
        }
    }

    private static long sumProgress(List<BedrockLattice.Progress> progs) {
        long sum = 0;
        for (BedrockLattice.Progress p : progs) sum += p.outerDone;
        return sum;
    }

    private boolean verifySecondary(long ws, BedrockLattice.Obs[] obs, int nameHash) {
        long secondarySsf = StructureSeed.forwardSurface(ws, nameHash) & cz.honzasik.hontun.seed.math.LcgMath.MASK;
        for (BedrockLattice.Obs o : obs) {
            long state0 = ((o.posHash ^ secondarySsf) ^ cz.honzasik.hontun.seed.math.LcgMath.MULT) & cz.honzasik.hontun.seed.math.LcgMath.MASK;
            long state1 = cz.honzasik.hontun.seed.math.LcgMath.advance(state0);
            long v24 = state1 >>> 24;
            boolean bed = v24 < o.threshold;
            if (bed != o.bedrock) return false;
        }
        return true;
    }

    private List<BedrockLattice.Obs> buildObs(List<BedrockEvidence.Point> points, boolean floor) {
        List<BedrockLattice.Obs> out = new ArrayList<>(points.size());
        for (BedrockEvidence.Point p : points) {
            boolean bed = floor ? p.bedrock() : !p.bedrock();
            int t = floor ? BedrockLattice.probFloor24(p.y()) : BedrockLattice.probRoof24(p.y());
            if (!BedrockLattice.usable(t, bed)) continue;
            out.add(new BedrockLattice.Obs(p.x(), p.y(), p.z(), t, bed));
        }
        return out;
    }

    private List<OverworldBedrockResolver.Observation> buildOwObs(List<BedrockEvidence.Point> points) {
        List<OverworldBedrockResolver.Observation> out = new ArrayList<>(points.size());
        for (BedrockEvidence.Point p : points) {
            if (p.y() <= OverworldBedrockResolver.TRUE_AT || p.y() >= OverworldBedrockResolver.FALSE_AT) continue;
            out.add(new OverworldBedrockResolver.Observation(p.x(), p.y(), p.z(), p.bedrock()));
        }
        return out;
    }

    public int usable() {
        BedrockEvidence.Snapshot snap = BedrockEvidence.snapshot();
        return Math.max(usable(snap.netherFloor(), true), usable(snap.netherRoof(), false));
    }

    private static int usable(List<BedrockEvidence.Point> points, boolean floor) {
        int n = 0;
        for (BedrockEvidence.Point p : points) {
            int t = floor ? BedrockLattice.probFloor24(p.y()) : BedrockLattice.probRoof24(p.y());
            if (BedrockLattice.usable(t, floor == p.bedrock())) n++;
        }
        return n;
    }

    private record Target(int run, int hop, String world, long hash) {}

    private static final class WorkerHandle {
        final AtomicBoolean cancel;

        WorkerHandle(AtomicBoolean cancel) {
            this.cancel = cancel;
        }
    }
}
