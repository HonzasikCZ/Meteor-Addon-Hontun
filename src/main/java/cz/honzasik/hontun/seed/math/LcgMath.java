package cz.honzasik.hontun.seed.math;

public final class LcgMath {
    public static final long MULT = 0x5DEECE66DL;
    public static final long ADDEND = 0xBL;
    public static final long MASK = (1L << 48) - 1;

    public static final long INV_MULT;
    public static final long INV_ADDEND_TERM;

    static {
        INV_MULT = modInverse(MULT, 1L << 48);
        INV_ADDEND_TERM = (INV_MULT * ADDEND) & MASK;
    }

    private LcgMath() {}

    public static long advance(long state) {
        return (state * MULT + ADDEND) & MASK;
    }

    public static long reverse(long state) {
        return ((state - ADDEND) * INV_MULT) & MASK;
    }

    public static long modInverse(long a, long mod) {
        long t = 0, newT = 1;
        long r = mod, newR = a % mod;
        if (newR < 0) newR += mod;
        while (newR != 0) {
            long q = r / newR;
            long tmpT = t - q * newT;
            long tmpR = r - q * newR;
            t = newT;
            newT = tmpT;
            r = newR;
            newR = tmpR;
        }
        if (r != 1) throw new ArithmeticException("not invertible");
        if (t < 0) t += mod;
        return t;
    }

    public static long mthGetSeed(int x, int y, int z) {
        long l = ((long) (x * 3129871)) ^ ((long) z * 116129781L) ^ (long) y;
        l = l * l * 42317861L + l * 11L;
        return l >> 16;
    }

    public static long initialState(long seed) {
        return (seed ^ MULT) & MASK;
    }
}
