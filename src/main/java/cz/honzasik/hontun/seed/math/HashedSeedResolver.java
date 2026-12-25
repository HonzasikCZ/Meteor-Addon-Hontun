package cz.honzasik.hontun.seed.math;

import com.google.common.hash.Hashing;

public final class HashedSeedResolver {
    private HashedSeedResolver() {}

    public static long obfuscate(long worldSeed) {
        return Hashing.sha256().hashLong(worldSeed).asLong();
    }

    public static long resolveUpper16(long wsLow48, long hashedSeed) {
        long low48 = wsLow48 & LcgMath.MASK;
        for (int u = 0; u < 65536; u++) {
            long ws = (((long) u) << 48) | low48;
            if (obfuscate(ws) == hashedSeed) return ws;
        }
        return Long.MIN_VALUE;
    }

    public static long[] resolveAny(long[] wsLow48Candidates, long hashedSeed) {
        long[] out = new long[wsLow48Candidates.length];
        int n = 0;
        for (long low48 : wsLow48Candidates) {
            long full = resolveUpper16(low48, hashedSeed);
            if (full != Long.MIN_VALUE) out[n++] = full;
        }
        long[] res = new long[n];
        System.arraycopy(out, 0, res, 0, n);
        return res;
    }
}
