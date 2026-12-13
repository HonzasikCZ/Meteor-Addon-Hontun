package cz.honzasik.hontun.gui.screen.server;

import net.minecraft.client.gui.GuiGraphicsExtractor;

public interface ServerSearchList {
    void hontun$refilter(boolean toTop);

    boolean hontun$searchDirty();

    int hontun$visibleServers();

    int hontun$visibleOnline();

    int hontun$totalServers();

    int hontun$pendingPings();

    void hontun$pingAll(GuiGraphicsExtractor g, float partialTick);

    boolean hontun$swapVisible(int from, int to);
}
