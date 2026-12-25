package cz.honzasik.hontun.utils;

import java.util.concurrent.atomic.AtomicInteger;

public final class DisplayRenderGuard {
    public static final int MAX_PER_FRAME = 128;

    private static volatile boolean active;
    private static final AtomicInteger extractCount = new AtomicInteger();
    private static final AtomicInteger submitCount = new AtomicInteger();

    private DisplayRenderGuard() {
    }

    public static void setActive(boolean on) {
        active = on;
        extractCount.set(0);
        submitCount.set(0);
    }

    public static void beginFrame() {
        if (active) {
            extractCount.set(0);
            submitCount.set(0);
        }
    }

    public static boolean allowExtract() {
        if (!active) return true;
        return extractCount.incrementAndGet() <= MAX_PER_FRAME;
    }

    public static boolean allowSubmit() {
        if (!active) return true;
        return submitCount.incrementAndGet() <= MAX_PER_FRAME;
    }
}
