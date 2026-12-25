package cz.honzasik.hontun.gui.widget;

import cz.honzasik.hontun.gui.screen.server.Paint;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public class HontunIconButton extends Button.Plain {
    private final int icon;

    public HontunIconButton(int x, int y, int w, int h, int icon, Component name, OnPress onPress) {
        super(x, y, w, h, Component.empty(), onPress, text -> wrapDefaultNarrationMessage(name));
        this.icon = icon;
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        super.extractContents(g, mouseX, mouseY, delta);
        int color = !active ? Paint.dim() : isHoveredOrFocused() ? Paint.acc() : Paint.sub();
        int iw = Math.min(7, Paint.iconW(icon));
        Paint.icon(g, icon, getX() + (getWidth() - iw) / 2, getY() + (getHeight() - 7) / 2, color);
    }
}
