package cz.honzasik.hontun.seed;

import cz.honzasik.hontun.utils.Session;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class SeedInfo {
    public static final int BANDS = 3;
    public static final int OW_FLOOR = 0, NETHER_FLOOR = 1, NETHER_ROOF = 2;
    public static final int LAYERS = 5;

    private static final Object LOCK = new Object();
    private static final int MAX_SEEN = 64;

    private static final List<Long> hashedSeen = new ArrayList<>();
    private static final Map<String, Long> seedByWorld = new HashMap<>();
    private static volatile boolean rotating = false;
    private static volatile long hashedSeed = 0L;
    private static volatile boolean hashedPresent = false;
    private static volatile String hashedWorld = "";
    private static volatile int run = 0;
    private static volatile int logins = 0;
    private static volatile int respawns = 0;

    private static final long[][] bedBed = new long[BANDS][LAYERS];
    private static final long[] bedCols = new long[BANDS];
    private static volatile int chunksSampled = 0;

    public enum CrackState { IDLE, RUNNING, NARROWED, FULL, VERIFIED, SPOOFED, UNVERIFIED, FAILED }

    private static volatile CrackState crackState = CrackState.IDLE;
    private static volatile String crackDetail = "";
    private static volatile long crackedSeed = 0L;
    private static volatile boolean crackedSeedPresent = false;
    private static volatile int crackSwitches = 0;
    private static volatile long crackHash = 0L;
    private static volatile long crackedAt = 0L;
    private static volatile int narrowedCount = 0;
    private static volatile long crackProgress = 0L;
    private static volatile long crackTotal = 0L;

    private SeedInfo() {}

    public static void feedHashed(long seed, String world, boolean login) {
        synchronized (LOCK) {
            hashedSeed = seed;
            hashedPresent = true;
            hashedWorld = world;
            if (login) logins++;
            else respawns++;
            if (hashedSeen.isEmpty() || hashedSeen.get(hashedSeen.size() - 1) != seed) {
                if (hashedSeen.size() < MAX_SEEN) hashedSeen.add(seed);
            }
            if (seed != 0L && (seedByWorld.size() < MAX_SEEN || seedByWorld.containsKey(world))) {
                Long before = seedByWorld.put(world, seed);
                if (before != null && before != seed) rotating = true;
            }
        }
    }

    public static void feedBedrock(int band, int[] bedPerLayer, int columns) {
        synchronized (LOCK) {
            for (int r = 0; r < LAYERS; r++) bedBed[band][r] += bedPerLayer[r];
            bedCols[band] += columns;
        }
    }

    public static void markChunk() {
        chunksSampled++;
    }

    public static boolean captured() {
        return hashedPresent || chunksSampled > 0;
    }

    public static long hashedSeed() {
        return hashedSeed;
    }

    public static String hashedWorld() {
        return hashedWorld;
    }

    public static boolean hashedPresent() {
        return hashedPresent;
    }

    public static boolean rotating() {
        return rotating;
    }

    public static int logins() {
        return logins;
    }

    public static int respawns() {
        return respawns;
    }

    public static int chunksSampled() {
        return chunksSampled;
    }

    public static List<Long> hashedSeen() {
        synchronized (LOCK) {
            return new ArrayList<>(hashedSeen);
        }
    }

    public static long cols(int band) {
        synchronized (LOCK) {
            return bedCols[band];
        }
    }

    public static double[] fractions(int band) {
        synchronized (LOCK) {
            double[] f = new double[LAYERS];
            long c = bedCols[band];
            if (c <= 0) return f;
            for (int r = 0; r < LAYERS; r++) f[r] = bedBed[band][r] / (double) c;
            return f;
        }
    }

    public static void clear() {
        synchronized (LOCK) {
            hashedSeen.clear();
            seedByWorld.clear();
            rotating = false;
            hashedSeed = 0L;
            hashedPresent = false;
            hashedWorld = "";
            run++;
            logins = 0;
            respawns = 0;
            for (int b = 0; b < BANDS; b++) {
                bedCols[b] = 0;
                for (int r = 0; r < LAYERS; r++) bedBed[b][r] = 0;
            }
            chunksSampled = 0;
            crackState = CrackState.IDLE;
            crackDetail = "";
            crackedSeed = 0L;
            crackedSeedPresent = false;
            crackHash = 0L;
            crackedAt = 0L;
            narrowedCount = 0;
            crackProgress = 0L;
            crackTotal = 0L;
        }
    }

    public static CrackState crackState() { return crackState; }
    public static String crackDetail() { return crackDetail; }
    public static long crackedSeed() { return crackedSeed; }
    public static boolean crackedSeedPresent() { return crackedSeedPresent; }
    public static boolean crackedHere() {
        return crackedSeedPresent && here();
    }

    public static CrackState stateHere() {
        CrackState state = crackState;
        return state == CrackState.RUNNING || here() ? state : CrackState.IDLE;
    }

    private static boolean here() {
        long made = crackHash, now = hashedSeed;
        return crackSwitches == Session.switches() && (made == 0L || now == 0L || made == now);
    }

    static void begin(long hash, String detail) {
        synchronized (LOCK) {
            crackHash = hash;
            crackedSeedPresent = false;
            setCrackState(CrackState.RUNNING, detail);
        }
    }

    public static long crackedAt() { return crackedAt; }
    public static int run() { return run; }

    public static int narrowedCount() { return narrowedCount; }
    public static long crackProgress() { return crackProgress; }
    public static long crackTotal() { return crackTotal; }

    static void crackState(int of, CrackState state, String detail) {
        synchronized (LOCK) {
            if (of == run) setCrackState(state, detail);
        }
    }

    static void narrowed(int of, int count) {
        synchronized (LOCK) {
            if (of == run) setNarrowed(count);
        }
    }

    static void crackProgress(int of, long done, long total) {
        synchronized (LOCK) {
            if (of == run) setCrackProgress(done, total);
        }
    }

    static boolean cracked(int of, long hash, long seed, boolean verified, long at) {
        synchronized (LOCK) {
            if (of != run) return false;
            crackHash = hash;
            crackedAt = at;
            setCrackedSeed(seed, verified);
            return true;
        }
    }

    public static void setCrackState(CrackState state, String detail) {
        if (state == CrackState.RUNNING) crackSwitches = Session.switches();
        crackState = state;
        crackDetail = detail == null ? "" : detail;
    }

    public static void setCrackedSeed(long seed, boolean verified) {
        crackedSeed = seed;
        crackedSeedPresent = true;
        crackState = verified ? CrackState.VERIFIED : CrackState.UNVERIFIED;
    }

    public static void setNarrowed(int count) {
        narrowedCount = count;
        if (crackState == CrackState.RUNNING || crackState == CrackState.IDLE) crackState = CrackState.NARROWED;
    }

    public static void setCrackProgress(long done, long total) {
        crackProgress = done;
        crackTotal = total;
    }
}
