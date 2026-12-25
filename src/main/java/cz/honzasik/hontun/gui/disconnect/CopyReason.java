package cz.honzasik.hontun.gui.disconnect;

import cz.honzasik.hontun.gui.screen.server.Paint;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

final class CopyReason extends AbstractWidget {
    static final int SIZE = 12;
    private static final long SHOWN_MS = 1_200L;

    private final Component reason;
    private long copiedAt;

    CopyReason(Component reason) {
        super(0, 0, SIZE, SIZE, Component.literal("Copy the reason"));
        this.reason = reason;
    }

    boolean copied() { return System.currentTimeMillis() - copiedAt < SHOWN_MS; }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        boolean done = copied();
        int color = done ? Paint.green() : isHoveredOrFocused() ? Paint.acc() : Paint.dim();
        Paint.icon(g, done ? Paint.CHECK : Paint.COPY, getX() + 2, getY() + 2, color);
        handleCursor(g);
    }

    @Override
    public void onClick(MouseButtonEvent event, boolean doubleClick) {
        Minecraft.getInstance().keyboardHandler.setClipboard(ReasonLinks.plain(reason));
        copiedAt = System.currentTimeMillis();
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
