package cz.honzasik.hontun.seed.math;

public final class OverworldBedrockResolver {
    public static final int TRUE_AT = -64;
    public static final int FALSE_AT = -59;
    public static final String FLOOR_NAME = "minecraft:bedrock_floor";
    public static final int GRADIENT_SPAN = FALSE_AT - TRUE_AT;

    public static final class Observation {
        public final int x;
        public final int y;
        public final int z;
        public final boolean bedrock;

        public Observation(int x, int y, int z, boolean bedrock) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.bedrock = bedrock;
        }
    }

    private OverworldBedrockResolver() {}

    public static double probAt(int y) {
        if (y <= TRUE_AT) return 1.0;
        if (y >= FALSE_AT) return 0.0;
        return (FALSE_AT - y) / (double) GRADIENT_SPAN;
    }

    public static Observation[] filterUsable(Observation[] obs) {
        int n = 0;
        for (Observation o : obs) if (o.y > TRUE_AT && o.y < FALSE_AT) n++;
        Observation[] out = new Observation[n];
        int i = 0;
        for (Observation o : obs) if (o.y > TRUE_AT && o.y < FALSE_AT) out[i++] = o;
        return out;
    }

    public static boolean matchesWorldSeed(long worldSeed, Observation[] obs, long[] nameHashCached) {
        Xoroshiro.XoroshiroRandom master = Xoroshiro.XoroshiroRandom.fromSeed(worldSeed);
        Xoroshiro.Factory f0 = master.forkPositional();
        long nameLo = nameHashCached[0], nameHi = nameHashCached[1];
        long nameRLo = nameLo ^ f0.seedLo;
        long nameRHi = nameHi ^ f0.seedHi;
        if ((nameRLo | nameRHi) == 0L) {
            nameRLo = Xoroshiro.GOLDEN_RATIO;
            nameRHi = Xoroshiro.SILVER_RATIO;
        }
        Xoroshiro.XoroshiroRandom nameRandom = new Xoroshiro.XoroshiroRandom(nameRLo, nameRHi);
        Xoroshiro.Factory f1 = nameRandom.forkPositional();
        for (Observation o : obs) {
            double p = (FALSE_AT - o.y) / (double) GRADIENT_SPAN;
            float v = f1.at(o.x, o.y, o.z).nextFloat();
            boolean bed = ((double) v) < p;
            if (bed != o.bedrock) return false;
        }
        return true;
    }

    public static long[] allUpper16Matches(long wsLow48, Observation[] obs, int limit) {
        if (obs.length == 0) return new long[0];
        long[] nameHash = Xoroshiro.seedFromHashOf(FLOOR_NAME);
        long low48 = wsLow48 & LcgMath.MASK;
        long[] tmp = new long[Math.max(1, limit <= 0 ? 8 : limit)];
        int n = 0;
        for (int u = 0; u < 65536; u++) {
            long ws = (((long) u) << 48) | low48;
            if (matchesWorldSeed(ws, obs, nameHash)) {
                if (n == tmp.length) {
                    long[] grown = new long[tmp.length * 2];
                    System.arraycopy(tmp, 0, grown, 0, n);
                    tmp = grown;
                }
                tmp[n++] = ws;
                if (limit > 0 && n >= limit) break;
            }
        }
        long[] res = new long[n];
        System.arraycopy(tmp, 0, res, 0, n);
        return res;
    }

    public static long resolveUnique(long wsLow48, Observation[] obs) {
        long[] all = allUpper16Matches(wsLow48, obs, 2);
        if (all.length == 1) return all[0];
        return Long.MIN_VALUE;
    }
}
