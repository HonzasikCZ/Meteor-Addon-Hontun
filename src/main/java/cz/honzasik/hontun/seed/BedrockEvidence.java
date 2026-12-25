package cz.honzasik.hontun.seed;

import java.util.ArrayList;
import java.util.List;

public final class BedrockEvidence {
    public static final int MAX_POINTS = 4096;

    public static final int BAND_OW_FLOOR = 0;
    public static final int BAND_NETHER_FLOOR = 1;
    public static final int BAND_NETHER_ROOF = 2;

    public record Point(int x, int y, int z, boolean bedrock) {}

    public record Snapshot(List<Point> owFloor, List<Point> netherFloor, List<Point> netherRoof) {}

    private static final Object LOCK = new Object();
    private static final List<Point> ow = new ArrayList<>();
    private static final List<Point> nf = new ArrayList<>();
    private static final List<Point> nr = new ArrayList<>();

    private BedrockEvidence() {}

    public static void add(int band, int x, int y, int z, boolean bedrock) {
        synchronized (LOCK) {
            List<Point> bucket = bucket(band);
            if (bucket == null) return;
            if (bucket.size() >= MAX_POINTS) return;
            bucket.add(new Point(x, y, z, bedrock));
        }
    }

    public static int count(int band) {
        synchronized (LOCK) {
            List<Point> b = bucket(band);
            return b == null ? 0 : b.size();
        }
    }

    public static int bedrockCount(int band) {
        synchronized (LOCK) {
            List<Point> b = bucket(band);
            if (b == null) return 0;
            int n = 0;
            for (Point p : b) if (p.bedrock) n++;
            return n;
        }
    }

    public static Snapshot snapshot() {
        synchronized (LOCK) {
            return new Snapshot(List.copyOf(ow), List.copyOf(nf), List.copyOf(nr));
        }
    }

    public static void clear() {
        synchronized (LOCK) {
            ow.clear();
            nf.clear();
            nr.clear();
        }
    }

    private static List<Point> bucket(int band) {
        return switch (band) {
            case BAND_OW_FLOOR -> ow;
            case BAND_NETHER_FLOOR -> nf;
            case BAND_NETHER_ROOF -> nr;
            default -> null;
        };
    }
}
