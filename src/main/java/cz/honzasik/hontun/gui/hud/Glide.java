package cz.honzasik.hontun.gui.hud;

import net.minecraft.util.Util;

final class Glide {
    private static final long REST_MS = 250L;

    private final double speed;
    private float value;
    private long at;

    Glide(double speed) {
        this.speed = speed;
    }

    float to(float target) {
        long now = Util.getMillis();
        if (at == 0L || now - at > REST_MS) value = target;
        else value += (target - value) * (1f - (float) Math.exp(-(now - at) / speed));
        if (Math.abs(target - value) < 0.5f) value = target;
        at = now;
        return value;
    }
}
