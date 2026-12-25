package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ComponentPath;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.navigation.FocusNavigationEvent;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

public abstract class FloatingWidget extends AbstractWidget {
    protected FloatingWidget(String name) {
        super(0, 0, 0, 0, Component.literal(name));
    }

    protected abstract boolean covers(double mx, double my);

    protected abstract void press(double mx, double my);

    protected static void click() {
        playButtonClickSound(Minecraft.getInstance().getSoundManager());
    }

    @SuppressWarnings("unchecked")
    public static void toFront(Screen screen, GuiEventListener widget) {
        List<GuiEventListener> kids = (List<GuiEventListener>) screen.children();
        kids.remove(widget);
        kids.add(!kids.isEmpty() && kids.get(0) instanceof ServerListPanel ? 1 : 0, widget);
    }

    @Override
    public boolean isMouseOver(double mx, double my) {
        return visible && covers(mx, my);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!isMouseOver(event.x(), event.y())) return false;
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) press(event.x(), event.y());
        return true;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        return false;
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return false;
    }

    @Override
    public boolean shouldTakeFocusAfterInteraction() {
        return false;
    }

    @Override
    public ComponentPath nextFocusPath(FocusNavigationEvent event) {
        return null;
    }

    @Override
    public NarrationPriority narrationPriority() {
        return NarrationPriority.NONE;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
    }
}
