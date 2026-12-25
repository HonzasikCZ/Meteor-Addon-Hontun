package cz.honzasik.hontun.gui.theme.widgets.container;

import cz.honzasik.hontun.gui.render.route.Routers;
import cz.honzasik.hontun.gui.theme.HontunWidget;
import cz.honzasik.hontun.gui.theme.style.ClickStyle;
import meteordevelopment.meteorclient.gui.renderer.GuiRenderer;
import meteordevelopment.meteorclient.gui.widgets.containers.WView;
import meteordevelopment.meteorclient.utils.Utils;

public class WHontunView extends WView implements HontunWidget {
    private final double[] thumb = new double[4];

    @Override
    public void init() {
        maxHeight = Utils.getWindowHeight() - theme.scale(metrics().viewMaxHeightInset);
    }

    @Override
    protected void onRender(GuiRenderer renderer, double mouseX, double mouseY, double delta) {
        ClickStyle style = style();
        Routers.of(style.pipeline()).afterViewUpdate(this);
        style.paintViewUnderlay(this, renderer, mouseX, mouseY);
        style.paintScrollbar(this, renderer, mouseX, mouseY);
    }

    @Override
    protected double handleWidth() {
        return style().scrollbarWidth(theme());
    }

    @Override
    public void onMouseMoved(double mouseX, double mouseY, double lastMouseX, double lastMouseY) {
        super.onMouseMoved(mouseX, mouseY, lastMouseX, lastMouseY);
        if (handleMouseOver || !canScroll || !hasScrollBar) return;
        style().scrollbarThumb(this, thumb);
        handleMouseOver = mouseX >= thumb[0] && mouseX <= thumb[0] + thumb[2] && mouseY >= thumb[1] && mouseY <= thumb[1] + thumb[3];
    }

    public boolean scrollable() {
        return canScroll;
    }

    public boolean barHovered() {
        return handleMouseOver;
    }

    public double barX() {
        return handleX();
    }

    public double barY() {
        return handleY();
    }

    public double barWidth() {
        return handleWidth();
    }

    public double barHeight() {
        return handleHeight();
    }
}
