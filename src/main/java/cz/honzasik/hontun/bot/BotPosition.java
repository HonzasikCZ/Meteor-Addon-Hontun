package cz.honzasik.hontun.bot;

public record BotPosition(double x, double y, double z, float yRot, float xRot, boolean onGround) {
    public static final BotPosition UNKNOWN = new BotPosition(0, 0, 0, 0, 0, false);

    @Override
    public String toString() {
        return String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f (%.1f %.1f)%s", x, y, z, yRot, xRot, onGround ? " ground" : "");
    }
}
