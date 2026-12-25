package cz.honzasik.hontun.seed.math;

import java.util.ArrayList;
import java.util.List;

public final class StructureSeed {
    public static final String FLOOR_NAME = "minecraft:bedrock_floor";
    public static final String ROOF_NAME = "minecraft:bedrock_roof";
    public static final int FLOOR_NAME_HASH = FLOOR_NAME.hashCode();
    public static final int ROOF_NAME_HASH = ROOF_NAME.hashCode();

    private StructureSeed() {}

    public static long[] surfaceToWorldSeedsLow48(long surface, int nameHash) {
        return backwardChain(NextLongReverse.preimages(surface), nameHash);
    }

    public static long[] surfaceLow48ToWorldSeedsLow48(long surfaceLow48, int nameHash) {
        return backwardChain(NextLongReverse.preimagesLow48(surfaceLow48), nameHash);
    }

    private static long[] backwardChain(List<Long> r2state0s, int nameHash) {
        List<Long> out = new ArrayList<>();
        for (long r2state0 : r2state0s) {
            long r2seedLow48 = (r2state0 ^ LcgMath.MULT) & LcgMath.MASK;
            long nameLow48 = ((long) nameHash) & LcgMath.MASK;
            long f1seedLow48 = (r2seedLow48 ^ nameLow48) & LcgMath.MASK;
            for (long r1state0 : NextLongReverse.preimagesLow48(f1seedLow48)) {
                long wsLow48 = (r1state0 ^ LcgMath.MULT) & LcgMath.MASK;
                if (!out.contains(wsLow48)) out.add(wsLow48);
            }
        }
        long[] arr = new long[out.size()];
        for (int i = 0; i < arr.length; i++) arr[i] = out.get(i);
        return arr;
    }

    public static long forwardSurface(long worldSeed, int nameHash) {
        long[] r1 = {LcgMath.initialState(worldSeed)};
        long f1seed = legacyNextLong(r1);
        long[] r2 = {LcgMath.initialState(f1seed ^ (long) nameHash)};
        return legacyNextLong(r2);
    }

    public static long legacyNextLong(long[] stateRef) {
        long state1 = LcgMath.advance(stateRef[0]);
        long state2 = LcgMath.advance(state1);
        stateRef[0] = state2;
        return ((long) (int) (state1 >>> 16) << 32) + (long) (int) (state2 >>> 16);
    }
}
