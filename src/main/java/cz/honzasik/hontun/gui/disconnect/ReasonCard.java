package cz.honzasik.hontun.gui.disconnect;

import cz.honzasik.hontun.gui.screen.server.Paint;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.MultiLineLabel;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.function.Consumer;

final class ReasonCard extends AbstractWidget {
    private static final int STEP = 12;
    private static final int PAD_X = 20;
    private static final int PAD_Y = 9;

    private final Font font;
    private final Component text;
    private final Consumer<ClickEvent> click;
    private MultiLineLabel label = MultiLineLabel.EMPTY;
    private int wrap = -1;
    private String link;

    ReasonCard(Font font, Component text, Consumer<ClickEvent> click) {
        super(0, 0, 0, 0, text);
        this.font = font;
        this.text = text;
        this.click = click;
    }

    void measure(int maxWidth, int minWidth) {
        int inner = Math.max(40, maxWidth - PAD_X * 2);
        if (wrap != inner) {
            wrap = inner;
            label = MultiLineLabel.create(font, text, inner);
        }
        int lines = Math.max(1, label.getLineCount());
        setSize(Math.max(Math.min(minWidth, maxWidth), label.getWidth() + PAD_X * 2), PAD_Y * 2 - 4 + lines * STEP);
    }

    String link() { return visible ? link : null; }

    private void lines(ActiveTextCollector out) {
        label.visitLines(TextAlignment.CENTER, getX() + width / 2, getY() + PAD_Y, STEP, out);
    }

    private Style styleAt(double x, double y) {
        ActiveTextCollector.ClickableStyleFinder finder = new ActiveTextCollector.ClickableStyleFinder(font, (int) x, (int) y);
        lines(finder);
        return finder.result();
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
        if (!Paint.vanilla()) Paint.plate(g, getX(), getY(), width, height, false);
        boolean over = isHovered();
        lines(g.textRendererForWidget(this, over ? GuiGraphicsExtractor.HoveredTextEffects.TOOLTIP_AND_CURSOR : GuiGraphicsExtractor.HoveredTextEffects.NONE));
        link = null;
        if (!over) return;
        Style style = styleAt(mouseX, mouseY);
        if (style != null && style.getClickEvent() instanceof ClickEvent.OpenUrl url) link = url.uri().toString();
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!visible || !isValidClickButton(event.buttonInfo()) || !isMouseOver(event.x(), event.y())) return false;
        Style style = styleAt(event.x(), event.y());
        if (style == null || style.getClickEvent() == null) return false;
        click.accept(style.getClickEvent());
        return true;
    }

    @Override
    public void playDownSound(SoundManager sounds) {}

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {}
}
