package cz.honzasik.hontun.seed.math;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

public final class Xoroshiro {
    public static final long GOLDEN_RATIO = 0x9E3779B97F4A7C15L;
    public static final long SILVER_RATIO = 0x6A09E667F3BCC909L;

    private static final long STAFFORD_A = 0xBF58476D1CE4E5B9L;
    private static final long STAFFORD_B = 0x94D049BB133111EBL;

    private static final float INV_2_24 = 5.9604645E-8f;

    private Xoroshiro() {}

    public static long mixStafford13(long z) {
        z = (z ^ (z >>> 30)) * STAFFORD_A;
        z = (z ^ (z >>> 27)) * STAFFORD_B;
        return z ^ (z >>> 31);
    }

    public static long[] upgradeSeedTo128bit(long seed) {
        long lo = seed ^ SILVER_RATIO;
        long hi = lo + GOLDEN_RATIO;
        return new long[]{mixStafford13(lo), mixStafford13(hi)};
    }

    public static long[] seedFromHashOf(String name) {
        byte[] bytes = md5(name.getBytes(StandardCharsets.UTF_8));
        long lo = 0, hi = 0;
        for (int i = 0; i < 8; i++) {
            lo = (lo << 8) | (bytes[i] & 0xFFL);
            hi = (hi << 8) | (bytes[i + 8] & 0xFFL);
        }
        return new long[]{lo, hi};
    }

    private static byte[] md5(byte[] in) {
        try {
            return MessageDigest.getInstance("MD5").digest(in);
        } catch (NoSuchAlgorithmException e) {
            throw new RuntimeException(e);
        }
    }

    public static final class XoroshiroRandom {
        public long lo;
        public long hi;

        public XoroshiroRandom(long lo, long hi) {
            if ((lo | hi) == 0L) {
                lo = GOLDEN_RATIO;
                hi = SILVER_RATIO;
            }
            this.lo = lo;
            this.hi = hi;
        }

        public static XoroshiroRandom fromSeed(long seed) {
            long[] s = upgradeSeedTo128bit(seed);
            return new XoroshiroRandom(s[0], s[1]);
        }

        public long nextLong() {
            long out = Long.rotateLeft(lo + hi, 17) + lo;
            long hi2 = hi ^ lo;
            this.lo = Long.rotateLeft(lo, 49) ^ hi2 ^ (hi2 << 21);
            this.hi = Long.rotateLeft(hi2, 28);
            return out;
        }

        public int nextBits(int bits) {
            return (int) (nextLong() >>> (64 - bits));
        }

        public float nextFloat() {
            return ((int) (nextLong() >>> 40)) * INV_2_24;
        }

        public Factory forkPositional() {
            long a = nextLong();
            long b = nextLong();
            return new Factory(a, b);
        }
    }

    public static final class Factory {
        public final long seedLo;
        public final long seedHi;

        public Factory(long seedLo, long seedHi) {
            this.seedLo = seedLo;
            this.seedHi = seedHi;
        }

        public XoroshiroRandom at(int x, int y, int z) {
            long m = LcgMath.mthGetSeed(x, y, z);
            return new XoroshiroRandom(m ^ seedLo, seedHi);
        }

        public XoroshiroRandom fromHashOf(String name) {
            long[] h = seedFromHashOf(name);
            return new XoroshiroRandom(h[0] ^ seedLo, h[1] ^ seedHi);
        }
    }
}
