package cz.honzasik.hontun.seed.math;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.LongConsumer;

public final class BedrockLattice {
    public static final class Obs {
        public final long posHash;
        public final int threshold;
        public final boolean bedrock;

        public Obs(int x, int y, int z, int threshold24, boolean bedrock) {
            this.posHash = LcgMath.mthGetSeed(x, y, z);
            this.threshold = threshold24;
            this.bedrock = bedrock;
        }
    }

    public static final class Progress {
        public volatile long outerDone;
        public volatile long outerTotal;
        public volatile long leafChecks;
        public volatile int found;
    }

    private BedrockLattice() {}

    public static int probFloor24(int y) {
        if (y <= 0) return 1 << 24;
        if (y >= 5) return 0;
        return thresholdForDouble((5 - y) / 5.0);
    }

    public static int probRoof24(int y) {
        if (y <= 122) return 1 << 24;
        if (y >= 127) return 0;
        return thresholdForDouble((127 - y) / 5.0);
    }

    private static int thresholdForDouble(double d) {
        int lo = 0, hi = 1 << 24;
        while (lo < hi) {
            int m = (lo + hi) >>> 1;
            float f = m / (float) (1 << 24);
            if ((double) f < d) lo = m + 1;
            else hi = m;
        }
        return lo;
    }

    public static boolean usable(int threshold24, boolean bedrock) {
        return threshold24 > 0 && threshold24 < (1 << 24);
    }

    public static List<Long> solve(Obs[] obs, long outerStart, long outerEnd,
                                   AtomicBoolean cancel, Progress progress, int limit, LongConsumer sink) {
        List<Long> hits = new ArrayList<>();
        if (obs.length == 0) return hits;
        long[] prehashXor = new long[obs.length];
        long[] windowLo = new long[obs.length];
        long[] windowHi = new long[obs.length];
        boolean[] bedrock = new boolean[obs.length];
        for (int i = 0; i < obs.length; i++) {
            prehashXor[i] = (obs[i].posHash ^ LcgMath.MULT) & LcgMath.MASK;
            bedrock[i] = obs[i].bedrock;
            long tShifted = ((long) obs[i].threshold) << 24;
            if (obs[i].bedrock) {
                windowLo[i] = 0L;
                windowHi[i] = tShifted;
            } else {
                windowLo[i] = tShifted;
                windowHi[i] = 1L << 48;
            }
        }
        if (progress != null) progress.outerTotal = outerEnd - outerStart;
        long leaves = 0;
        for (long upper36 = outerStart; upper36 < outerEnd; upper36++) {
            if (cancel != null && cancel.get()) break;
            long ssfBase = upper36 << 12;
            leaves += descend(ssfBase, 12, prehashXor, bedrock, windowLo, windowHi, hits, cancel, limit, sink);
            if (progress != null) {
                progress.outerDone = upper36 - outerStart + 1;
                progress.leafChecks = leaves;
                progress.found = hits.size();
            }
            if (limit > 0 && hits.size() >= limit) break;
        }
        return hits;
    }

    private static long descend(long ssfBase, int freeBits, long[] prehashXor, boolean[] bedrock,
                                long[] windowLo, long[] windowHi, List<Long> hits,
                                AtomicBoolean cancel, int limit, LongConsumer sink) {
        long count = freeBits <= 0 ? 1L : (1L << freeBits);
        long jiggle = freeBits <= 0 ? 0L : (count - 1L) * LcgMath.MULT;
        long freeMask = freeBits <= 0 ? 0L : (count - 1L);
        long topMask = (~freeMask) & LcgMath.MASK;
        for (int i = 0; i < prehashXor.length; i++) {
            long state0Base = (ssfBase ^ prehashXor[i]) & topMask;
            long state1Base = (state0Base * LcgMath.MULT + LcgMath.ADDEND) & LcgMath.MASK;
            if (!intervalIntersectsWindow(state1Base, jiggle, windowLo[i], windowHi[i])) return 0L;
        }
        if (freeBits == 0) {
            long ssf = ssfBase;
            if (verifyExact(ssf, prehashXor, bedrock, windowLo, windowHi)) {
                synchronized (hits) {
                    hits.add(ssf);
                    if (sink != null) sink.accept(ssf);
                }
            }
            return 1L;
        }
        int newFreeBits = freeBits - 1;
        long bit = 1L << newFreeBits;
        long leaves = descend(ssfBase, newFreeBits, prehashXor, bedrock, windowLo, windowHi, hits, cancel, limit, sink);
        if (cancel != null && cancel.get()) return leaves;
        if (limit > 0 && hits.size() >= limit) return leaves;
        leaves += descend(ssfBase | bit, newFreeBits, prehashXor, bedrock, windowLo, windowHi, hits, cancel, limit, sink);
        return leaves;
    }

    private static boolean verifyExact(long ssf, long[] prehashXor, boolean[] bedrock,
                                       long[] windowLo, long[] windowHi) {
        for (int i = 0; i < prehashXor.length; i++) {
            long state0 = (ssf ^ prehashXor[i]) & LcgMath.MASK;
            long state1 = LcgMath.advance(state0);
            boolean ok = state1 >= windowLo[i] && state1 < windowHi[i];
            if (!ok) return false;
        }
        return true;
    }

    private static boolean intervalIntersectsWindow(long base, long width, long wLo, long wHi) {
        long mod = 1L << 48;
        long hi = base + width + 1L;
        if (hi <= mod) {
            long iLo = Math.max(base, wLo);
            long iHi = Math.min(hi, wHi);
            return iLo < iHi;
        }
        long wrapHi = hi - mod;
        long iLoA = Math.max(base, wLo);
        long iHiA = Math.min(mod, wHi);
        if (iLoA < iHiA) return true;
        long iLoB = Math.max(0L, wLo);
        long iHiB = Math.min(wrapHi, wHi);
        return iLoB < iHiB;
    }
}
