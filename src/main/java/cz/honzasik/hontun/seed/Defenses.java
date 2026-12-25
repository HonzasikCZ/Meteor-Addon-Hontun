package cz.honzasik.hontun.seed;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

public final class Defenses {
    public enum Tone { GOOD, WARN, BAD, NEUTRAL }

    public record Verdict(String label, String detail, Tone tone) {}

    private static final String[] DIM = {"Overworld", "Nether floor", "Nether roof"};

    private Defenses() {}

    public static Verdict hashed() {
        if (!SeedInfo.hashedPresent()) {
            return new Verdict("Not seen", "No login or respawn seen yet on this server.", Tone.NEUTRAL);
        }
        List<Long> seen = SeedInfo.hashedSeen();
        long last = SeedInfo.hashedSeed();
        int reads = SeedInfo.logins() + SeedInfo.respawns();
        Set<Long> nz = new HashSet<>();
        for (long v : seen) if (v != 0L) nz.add(v);
        if (last == 0L && nz.isEmpty()) {
            return new Verdict("Not sent",
                "Hashed seed is 0 across " + reads + " read(s) - normal on 26.4+ (removed from the protocol) or ViaVersion; the seed must be recovered from world data instead.",
                Tone.NEUTRAL);
        }
        if (SeedInfo.rotating()) {
            return new Verdict("Rotating",
                nz.size() + " different hashed seeds across " + reads + " read(s) - the server randomises it per join, so it is spoofed and cannot be trusted.",
                Tone.BAD);
        }
        return new Verdict("Exposed",
            (nz.size() > 1 ? "One constant hashed seed per world across " : "One constant hashed seed across ") + reads
                + " read(s) - vanilla behaviour; it narrows the real seed to the lower 48 bits.",
            Tone.GOOD);
    }

    public static Verdict bedrock(int band) {
        long cols = SeedInfo.cols(band);
        if (cols < 256) {
            return new Verdict("No data", "No bedrock sampled yet in this dimension.", Tone.NEUTRAL);
        }
        double[] f = SeedInfo.fractions(band);
        double edge = f[0];
        boolean gradient = false;
        for (int r = 1; r < SeedInfo.LAYERS - 1; r++) if (f[r] > 0.08 && f[r] < 0.92) gradient = true;
        boolean innerZero = true;
        for (int r = 1; r < SeedInfo.LAYERS; r++) if (f[r] > 0.05) innerZero = false;
        boolean allSolid = true;
        for (int r = 0; r < SeedInfo.LAYERS; r++) if (f[r] < 0.95) allSolid = false;
        boolean monotonic = true;
        for (int r = 1; r < SeedInfo.LAYERS; r++) if (f[r] > f[r - 1] + 0.1) monotonic = false;
        String pct = pct(f);
        if (edge >= 0.9 && gradient && monotonic) {
            return new Verdict("Exposed", "Vanilla bedrock gradient (" + pct + ") - the pattern encodes the seed and can be cracked.", Tone.GOOD);
        }
        if (edge >= 0.9 && innerZero) {
            return new Verdict("Flattened", "Only the edge layer is bedrock, no gradient (" + pct + ") - the server flattened bedrock, removing the seed signal.", Tone.BAD);
        }
        if (allSolid) {
            return new Verdict("Solid", "Every layer is full bedrock (" + pct + ") - a solid slab, no seed signal.", Tone.BAD);
        }
        return new Verdict("Modified", "Bedrock does not match the vanilla gradient (" + pct + ") - randomised or obfuscated, seed signal unreliable.", Tone.WARN);
    }

    public static Verdict protection() {
        Verdict hv = hashed();
        List<String> def = new ArrayList<>();
        if (hv.tone() == Tone.BAD) def.add("hashed seed " + hv.label().toLowerCase(Locale.ROOT));
        for (int b = 0; b < SeedInfo.BANDS; b++) {
            if (SeedInfo.cols(b) < 256) continue;
            Verdict v = bedrock(b);
            if (v.tone() == Tone.BAD || v.tone() == Tone.WARN) {
                def.add(DIM[b].toLowerCase(Locale.ROOT) + " bedrock " + v.label().toLowerCase(Locale.ROOT));
            }
        }
        if (!def.isEmpty()) {
            return new Verdict("Protected", String.join("; ", def), Tone.BAD);
        }
        boolean any = SeedInfo.hashedPresent() || SeedInfo.chunksSampled() > 0;
        if (!any) return new Verdict("No data yet", "Nothing sampled yet - join a world and walk around.", Tone.NEUTRAL);
        return new Verdict("None detected", "No seed defences seen - the seed is exposed through the hashed seed or bedrock and can be recovered.", Tone.GOOD);
    }

    public static String label(int band) {
        return DIM[band];
    }

    private static String pct(double[] f) {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < f.length; r++) {
            if (r > 0) sb.append('/');
            sb.append(Math.round(f[r] * 100));
        }
        return sb.append('%').toString();
    }
}
