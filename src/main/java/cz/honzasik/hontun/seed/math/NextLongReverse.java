package cz.honzasik.hontun.seed.math;

import java.util.ArrayList;
import java.util.List;

public final class NextLongReverse {
    private NextLongReverse() {}

    public static List<Long> preimages(long out) {
        List<Long> result = new ArrayList<>(2);
        long loRaw = out & 0xFFFFFFFFL;
        for (int low16 = 0; low16 < 65536; low16++) {
            long state2 = (loRaw << 16) | low16;
            long state1 = LcgMath.reverse(state2);
            long out1 = ((long) (int) (state1 >>> 16) << 32) + (long) (int) (state2 >>> 16);
            if (out1 == out) {
                result.add(LcgMath.reverse(state1));
            }
        }
        return result;
    }

    public static List<Long> preimagesLow48(long low48) {
        List<Long> result = new ArrayList<>(2);
        long loRaw = low48 & 0xFFFFFFFFL;
        long want = low48 & LcgMath.MASK;
        for (int low16 = 0; low16 < 65536; low16++) {
            long state2 = (loRaw << 16) | low16;
            long state1 = LcgMath.reverse(state2);
            long out1 = (((long) (int) (state1 >>> 16) << 32) + (long) (int) (state2 >>> 16)) & LcgMath.MASK;
            if (out1 == want) {
                result.add(LcgMath.reverse(state1));
            }
        }
        return result;
    }
}
