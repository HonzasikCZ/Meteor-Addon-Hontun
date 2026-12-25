package cz.honzasik.hontun.gui.widget;

import com.mojang.blaze3d.platform.InputConstants;
import cz.honzasik.hontun.gui.theme.style.terminal.TerminalPalette;
import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.components.AbstractTextAreaWidget;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.MultiLineTextWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import java.util.List;
import java.util.function.Consumer;

public class ScrollingTextArea extends AbstractTextAreaWidget {
    public interface Host {
        ScrollingTextArea hontun$scrollText();
    }

    private static final int LINE_HEIGHT = 9;
    private static final int JUMP_SIZE = 13;
    private static final int SIDE_MARGIN = 25;
    private static final int ROW_MARGIN = 10;
    private static final int MIN_HEIGHT = 24;
    private static final int MIN_COLUMN_TEXT_HEIGHT = 48;
    private static final int MIN_WIDTH = 60;
    private static final int BUTTON_GAP = 4;
    private static final int BUTTON_HEIGHT = 20;
    private static final int MAX_BUTTON_WIDTH = 200;
    private static final int MIN_BUTTON_WIDTH = 40;

    private final Font font;
    private final MultiLineTextWidget text;
    private final Consumer<Style> clickHandler;
    private final Button jump = Button.builder(Component.empty(), button -> {}).bounds(0, 0, JUMP_SIZE, JUMP_SIZE).build();

    public ScrollingTextArea(Component message, Font font, Consumer<Style> clickHandler) {
        super(0, 0, 0, 0, message, AbstractScrollArea.defaultSettings(LINE_HEIGHT));
        this.font = font;
        this.clickHandler = clickHandler;
        this.text = new MultiLineTextWidget(message, font).setCentered(true);
        if (clickHandler != null) this.text.setComponentClickHandler(clickHandler);
    }

    public static boolean useColumn(int buttons, int textTop, int reservedBelow, int lowest) {
        return lowest - buttonsHeight(buttons, true) - reservedBelow - textTop >= MIN_COLUMN_TEXT_HEIGHT;
    }

    public static int buttonsTop(int buttons, boolean column, int lowest) {
        return lowest - buttonsHeight(buttons, column);
    }

    private static int buttonsHeight(int count, boolean column) {
        if (count == 0) return 0;
        return column ? count * BUTTON_HEIGHT + (count - 1) * BUTTON_GAP : BUTTON_HEIGHT;
    }

    public static void placeButtons(List<? extends AbstractWidget> buttons, int screenWidth, int top, boolean column) {
        int count = buttons.size();
        if (count == 0) return;
        if (column) {
            int each = Math.min(MAX_BUTTON_WIDTH, screenWidth - ROW_MARGIN * 2);
            int y = top;
            for (AbstractWidget button : buttons) {
                button.setRectangle(each, BUTTON_HEIGHT, (screenWidth - each) / 2, y);
                y += BUTTON_HEIGHT + BUTTON_GAP;
            }
            return;
        }
        int available = screenWidth - ROW_MARGIN * 2 - BUTTON_GAP * (count - 1);
        int each = Math.max(MIN_BUTTON_WIDTH, Math.min(MAX_BUTTON_WIDTH, available / count));
        int total = each * count + BUTTON_GAP * (count - 1);
        int x = (screenWidth - total) / 2;
        for (AbstractWidget button : buttons) {
            button.setRectangle(each, BUTTON_HEIGHT, x, top);
            x += each + BUTTON_GAP;
        }
    }

    public void place(int top, int bottom, int screenWidth) {
        int width = Math.max(MIN_WIDTH, screenWidth - SIDE_MARGIN * 2 - scrollbarWidth());
        int height = Math.max(MIN_HEIGHT, bottom - top);
        setRectangle(width, height, (screenWidth - width - scrollbarWidth()) / 2, top);
        text.setMaxWidth(innerWidth());
        refreshScrollAmount();
    }

    public boolean navigate(KeyEvent event) {
        if (!visible || !scrollable()) return false;
        int key = event.key();
        double page = Math.max(LINE_HEIGHT, height - totalInnerPadding() - LINE_HEIGHT);
        if (key == InputConstants.KEY_PAGEUP) {
            setScrollAmount(scrollAmount() - page);
        } else if (key == InputConstants.KEY_PAGEDOWN) {
            setScrollAmount(scrollAmount() + page);
        } else if (key == InputConstants.KEY_HOME) {
            setScrollAmount(0);
        } else if (key == InputConstants.KEY_END) {
            setScrollAmount(maxScrollAmount());
        } else {
            return false;
        }
        return true;
    }

    private int innerWidth() {
        return Math.max(1, width - totalInnerPadding());
    }

    @Override
    protected int getInnerHeight() {
        return text.getHeight();
    }

    private void positionText() {
        text.setX(getInnerLeft() + (innerWidth() - text.getWidth()) / 2);
        text.setY(getInnerTop() - (int) Math.round(scrollAmount()));
    }

    private boolean overText(double mouseX, double mouseY) {
        return mouseX >= getX() + 1 && mouseX < getRight() - 1 && mouseY >= getY() + 1 && mouseY < getBottom() - 1
            && !(jumpVisible() && overJump(mouseX, mouseY));
    }

    private boolean jumpVisible() {
        return scrollable() && scrollAmount() < maxScrollAmount() - 0.5;
    }

    private int jumpX() {
        return getRight() - JUMP_SIZE - 3;
    }

    private int jumpY() {
        return getBottom() - JUMP_SIZE - 3;
    }

    private boolean overJump(double mouseX, double mouseY) {
        return mouseX >= jumpX() && mouseX < jumpX() + JUMP_SIZE && mouseY >= jumpY() && mouseY < jumpY() + JUMP_SIZE;
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        if (!visible) return;
        if (!HontunTextBox.themedBox(graphics, getX(), getY(), width, height, isFocused(), isMouseOver(mouseX, mouseY), active)) {
            extractBackground(graphics);
        }
        int left = getX() + 1;
        int top = getY() + 1;
        int right = getRight() - 1;
        int bottom = getBottom() - 1;
        if (jumpVisible()) {
            int notch = jumpY() - 1;
            extractClipped(graphics, left, top, right, notch, mouseX, mouseY, a);
            extractClipped(graphics, left, notch, jumpX() - 1, bottom, mouseX, mouseY, a);
        } else {
            extractClipped(graphics, left, top, right, bottom, mouseX, mouseY, a);
        }
        extractScrollbar(graphics, mouseX, mouseY);
        if (jumpVisible()) extractJump(graphics, mouseX, mouseY, a);
    }

    private void extractClipped(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, int mouseX, int mouseY, float a) {
        if (right <= left || bottom <= top) return;
        graphics.enableScissor(left, top, right, bottom);
        extractContents(graphics, mouseX, mouseY, a);
        graphics.disableScissor();
    }

    @Override
    protected void extractScrollbar(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (!scrollable()) return;
        if (HontunTheme.terminal()) {
            TerminalWidgets.scrollbar(graphics, scrollBarX(), getY(), getBottom(), scrollbarWidth(), scrollBarY(), scrollerHeight());
        } else if (HontunTheme.modern()) {
            HontunShapes.scrollbar(graphics, scrollBarX(), getY(), getBottom(), scrollbarWidth(), scrollBarY(), scrollerHeight());
        } else {
            super.extractScrollbar(graphics, mouseX, mouseY);
        }
    }

    @Override
    protected void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        positionText();
        boolean inside = overText(mouseX, mouseY);
        text.extractRenderState(graphics, inside ? mouseX : -1, inside ? mouseY : -1, a);
    }

    private void extractJump(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        jump.setPosition(jumpX(), jumpY());
        jump.extractRenderState(graphics, mouseX, mouseY, a);
        int color = arrowColor(jump.isHoveredOrFocused());
        int center = jumpX() + JUMP_SIZE / 2;
        int top = jumpY() + 3;
        HontunShapes.Batch b = new HontunShapes.Batch(graphics);
        for (int row = 0; row < 4; row++) {
            int half = 3 - row;
            b.fill(center - half, top + row, center + half + 1, top + row + 1, color);
        }
        b.fill(center - 3, top + 5, center + 4, top + 6, color);
        b.flush();
    }

    private static int arrowColor(boolean hovered) {
        if (HontunTheme.terminal()) return 0xFF000000 | (hovered ? TerminalPalette.acc : TerminalPalette.dim);
        if (HontunTheme.modern()) return HontunTheme.argb(0xFF, hovered ? HontunTheme.accentHi() : HontunTheme.subtext1());
        return 0xFFFFFFFF;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (!visible || !active) return false;
        if (isValidClickButton(event.buttonInfo()) && jumpVisible() && overJump(event.x(), event.y())) {
            setScrollAmount(maxScrollAmount());
            AbstractWidget.playButtonClickSound(Minecraft.getInstance().getSoundManager());
            return true;
        }
        if (updateScrolling(event)) return true;
        if (!isMouseOver(event.x(), event.y())) return false;
        if (clickHandler != null && isValidClickButton(event.buttonInfo()) && overText(event.x(), event.y())) {
            positionText();
            ActiveTextCollector.ClickableStyleFinder finder = new ActiveTextCollector.ClickableStyleFinder(font, (int) event.x(), (int) event.y());
            text.visitLines(finder);
            Style style = finder.result();
            if (style != null && style.getClickEvent() != null) clickHandler.accept(style);
        }
        return true;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput output) {
        output.add(NarratedElementType.TITLE, getMessage());
    }
}
