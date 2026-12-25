package cz.honzasik.hontun.seed;

import cz.honzasik.hontun.serverlog.Changes;
import cz.honzasik.hontun.serverlog.LogModel;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public final class SeedMemory {
    public record Known(long seed, boolean verified, long at, boolean stored) {
        public String when() {
            LocalDate day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate(), now = LocalDate.now();
            if (day.equals(now)) return "computed today";
            return "computed " + DateTimeFormatter.ofPattern(day.getYear() == now.getYear() ? "d MMM" : "d MMM yyyy", Locale.ENGLISH).format(day);
        }
    }

    private SeedMemory() {}

    public static Known now() {
        if (SeedInfo.crackedHere()) {
            SeedInfo.CrackState state = SeedInfo.crackState();
            return new Known(SeedInfo.crackedSeed(), state == SeedInfo.CrackState.VERIFIED || state == SeedInfo.CrackState.FULL, SeedInfo.crackedAt(), false);
        }
        long hash = SeedInfo.hashedSeed();
        if (!SeedInfo.hashedPresent() || hash == 0L) return null;
        LogModel.ServerEntry e = Changes.entry();
        if (e == null) return null;
        for (LogModel.Seed s : e.seeds) {
            if (s.hash() == hash) return new Known(s.seed(), s.verified(), s.at(), true);
        }
        return null;
    }

    public static boolean ready() {
        return SeedInfo.hashedPresent() && SeedInfo.hashedSeed() != 0L && Defenses.hashed().tone() == Defenses.Tone.GOOD
                && SeedSolver.INSTANCE.usable() >= SeedSolver.MIN_OBS_PER_BAND && Defenses.protection().tone() != Defenses.Tone.BAD;
    }
}
