package cz.honzasik.hontun.copy.format;

public final class Curves {
    public static final GradientFit.Curve MINI_MESSAGE = (from, to, n, i) -> {
        double position = (double) i * (n == 1 ? 0.0 : 1.0 / (double) (n - 1));
        int low = (int) Math.floor(position);
        if (low >= 1) return to;
        float t = Math.min(1.0f, Math.max(0.0f, (float) position - (float) low));
        return pack(round(red(from), red(to), t), round(green(from), green(to), t), round(blue(from), blue(to), t));
    };

    public static final GradientFit.Curve DECENT = (from, to, n, i) -> {
        int steps = Math.max(1, n - 1);
        return pack(step(red(from), red(to), steps, i), step(green(from), green(to), steps, i), step(blue(from), blue(to), steps, i));
    };

    public static final GradientFit.Curve CMI = (from, to, n, i) -> {
        double p = (double) i / (double) (n < 2 ? 2 : n - 1);
        double q = 1.0 - p;
        return pack((int) (red(to) * p + red(from) * q), (int) (green(to) * p + green(from) * q), (int) (blue(to) * p + blue(from) * q));
    };

    private Curves() {}

    private static int round(int a, int b, float t) {
        return Math.round((float) a + t * (float) (b - a));
    }

    private static int step(int a, int b, int steps, int i) {
        return a + Math.abs(a - b) / steps * i * (a < b ? 1 : -1);
    }

    private static int red(int c) {
        return (c >> 16) & 0xFF;
    }

    private static int green(int c) {
        return (c >> 8) & 0xFF;
    }

    private static int blue(int c) {
        return c & 0xFF;
    }

    private static int pack(int r, int g, int b) {
        return (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int clamp(int v) {
        return Math.max(0, Math.min(255, v));
    }
}
