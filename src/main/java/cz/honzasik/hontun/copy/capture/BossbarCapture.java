package cz.honzasik.hontun.copy.capture;

import cz.honzasik.hontun.copy.StyledText;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.LerpingBossEvent;

import java.util.ArrayList;
import java.util.List;

public final class BossbarCapture {
    public record Bar(StyledText name, float progress, String color, String style, boolean darken, boolean music, boolean fog) {}

    public record Snapshot(List<Bar> bars) {}

    private BossbarCapture() {}

    public static Snapshot take() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        List<Bar> bars = new ArrayList<>();
        for (LerpingBossEvent e : mc.gui.hud.getBossOverlay().events.values()) {
            bars.add(new Bar(StyledText.of(e.getName()), e.targetPercent, e.getColor().name(), e.getOverlay().name(),
                e.shouldDarkenScreen(), e.shouldPlayBossMusic(), e.shouldCreateWorldFog()));
        }
        return new Snapshot(List.copyOf(bars));
    }
}
