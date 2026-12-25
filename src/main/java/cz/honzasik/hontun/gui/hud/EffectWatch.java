package cz.honzasik.hontun.gui.hud;

import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

public final class EffectWatch {
    public static final int LOW_TICKS = 200;

    private static final class Track {
        int last;
        int full;
        int age;
        int renewedAt = -RENEW_TICKS;
        boolean longEnough;
        boolean seen;
    }

    private static final int RENEW_TICKS = 600;
    private static final int JUMP = 5;
    private static final Map<Holder<MobEffect>, Track> TRACKS = new HashMap<>();

    private EffectWatch() {}

    static void tick(LocalPlayer player) {
        for (Track t : TRACKS.values()) t.seen = false;
        for (MobEffectInstance e : player.getActiveEffects()) {
            int d = e.isInfiniteDuration() ? Integer.MAX_VALUE : e.getDuration();
            Track t = TRACKS.get(e.getEffect());
            if (t == null) {
                t = new Track();
                t.full = d;
                TRACKS.put(e.getEffect(), t);
            } else if (d > t.last + JUMP) {
                t.renewedAt = d > RENEW_TICKS ? -RENEW_TICKS : t.age;
                t.full = d;
            }
            t.age++;
            t.last = d;
            t.longEnough |= d > LOW_TICKS;
            t.seen = true;
        }
        for (Iterator<Track> it = TRACKS.values().iterator(); it.hasNext(); ) if (!it.next().seen) it.remove();
    }

    static void clear() {
        TRACKS.clear();
    }

    static boolean runningOut(MobEffectInstance e) {
        if (e.isInfiniteDuration() || e.isAmbient() || e.getDuration() >= LOW_TICKS) return false;
        Track t = TRACKS.get(e.getEffect());
        return t != null && t.longEnough && t.age - t.renewedAt >= RENEW_TICKS;
    }

    public static float left(MobEffectInstance e) {
        if (e.isInfiniteDuration()) return 1f;
        Track t = TRACKS.get(e.getEffect());
        int full = t == null ? e.getDuration() : Math.max(t.full, e.getDuration());
        return full <= 0 ? 0f : e.getDuration() / (float) full;
    }
}
