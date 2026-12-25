package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.cursor.CursorTypes;
import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.function.Supplier;

public final class SearchFilters extends FloatingWidget {
    private record Chip(String prefix, String value, Component label, int x, int y, int w) {
    }

    private static final int FRAME_H = 64, NOTE_Y = 10, FRAME_Y = 8, FRAME_AFTER_NOTE = 38, EDGE = 8, EMPTY_H = 36, MIN_LIST = 140;
    private static final String[][][] EXAMPLES = {
        {{"plugin:", "luckperms"}, {"ac:", "grim"}, {"country:", "cz"}},
        {{"version:", "26.2"}, {"software:", "folia"}, {"ip:", "play."}}
    };

    private final ServerSelectionList list;
    private final ServerSearch search;
    private final Supplier<ServerSearchBox> box;

    private List<Chip> chips = List.of();
    private Object[] chipKey, noteKey;
    private Component noteText, noteLink;
    private int noteW, linkW;
    private int linkX, linkY = Integer.MIN_VALUE;
    private int frameX, frameY, frameW;
    private boolean frame;

    public SearchFilters(ServerSelectionList list, ServerSearch search, Supplier<ServerSearchBox> box) {
        super("Search filters");
        this.list = list;
        this.search = search;
        this.box = box;
    }

    public static void tick(ServerSearch search) {
        if (BotScans.active() && !search.filtered()) BotScans.clear();
        BotScans.tick();
    }

    private boolean onLink(double mx, double my) {
        return linkY != Integer.MIN_VALUE && mx >= linkX && mx < linkX + linkW && my >= linkY - 2 && my < linkY + 11
                && my >= list.getY() && my < list.getBottom();
    }

    private boolean onFrame(double mx, double my) {
        return frame && mx >= frameX && mx < frameX + frameW && my >= frameY && my < frameY + FRAME_H;
    }

    private Chip chip(double mx, double my) {
        if (!onFrame(mx, my)) return null;
        for (Chip c : chips) {
            if (mx >= frameX + c.x() && mx < frameX + c.x() + c.w() && my >= frameY + c.y() - 3 && my < frameY + c.y() + 11) return c;
        }
        return null;
    }

    @Override
    protected boolean covers(double mx, double my) {
        return onFrame(mx, my) || onLink(mx, my);
    }

    @Override
    protected void press(double mx, double my) {
        Chip c = chip(mx, my);
        ServerSearchBox field = box.get();
        if (c != null) {
            if (field == null) return;
            click();
            field.example(c.prefix(), c.value());
            return;
        }
        if (onFrame(mx, my) || !onLink(mx, my)) return;
        click();
        if (BotScans.active()) BotScans.stop();
        else BotScans.start(scannable());
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        return list.mouseScrolled(mx, my, sx, sy);
    }

    private List<ServerData> scannable() {
        List<ServerData> out = new ArrayList<>();
        for (ServerData d : search.missing()) if (!PanelPages.down(d)) out.add(d);
        return out;
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        frame = false;
        linkY = Integer.MIN_VALUE;
        if (!(list instanceof ServerSearchList results)) return;
        ServerSearchBox field = box.get();
        boolean showFrame = field != null && field.visible && field.isFocused() && list.getHeight() >= MIN_LIST
                && (field.getValue().isBlank() || search.prefixed());
        boolean showNote = search.filtered() && (BotScans.active() || !search.missing().isEmpty());
        int gap = search.active() && results.hontun$visibleServers() == 0 ? EMPTY_H : 0;
        int frameAt = showNote ? FRAME_AFTER_NOTE : FRAME_Y;
        results.hontun$footer(showFrame ? gap + frameAt + FRAME_H + EDGE : showNote ? gap + NOTE_Y + 9 + EDGE : 0);
        if (!showFrame && !showNote) return;

        int x = ServerSearchBox.left(list), w = ServerSearchBox.width(list), top = list.getNextY() + gap;
        g.nextStratum();
        if (showFrame) {
            int lowest = list.getBottom() - EDGE - FRAME_H - (DeletedUndo.of(DeletedUndo.Kind.SERVER) == null ? 0 : UndoBar.H + 4);
            frameX = x;
            frameW = w;
            frameY = Math.max(list.getY(), Math.min(top + frameAt, lowest));
            frame = true;
        }
        if (showNote && (!showFrame || top + NOTE_Y + 11 <= frameY)) drawNote(g, x, top + NOTE_Y, w, mx, my);
        if (showFrame) drawFrame(g, mx, my);
    }

    private void drawNote(GuiGraphicsExtractor g, int x, int y, int w, int mx, int my) {
        if (y + 10 <= list.getY() || y >= list.getBottom()) return;
        boolean busy = BotScans.active();
        int missing = search.missing().size();
        String who = busy ? BotScans.name() : "";
        boolean link = busy || !scannable().isEmpty();
        Object[] now = {busy, who, busy ? BotScans.number() : missing, BotScans.total(), link, w, HontunTheme.mode(), HontunTheme.version()};
        if (!Arrays.equals(noteKey, now)) {
            noteKey = now;
            noteLink = link ? Paint.c(busy ? "Stop" : "Scan with bot") : null;
            linkW = link ? Paint.w(noteLink) : 0;
            String text = !busy ? missing == 1 ? "1 server has no saved data yet. " : missing + " servers have no saved data yet. "
                    : who.isEmpty() ? "Waiting for the bot to finish. "
                    : "Scanning " + BotScans.number() + " of " + BotScans.total() + ", " + who + ". ";
            noteText = Paint.clip(Paint.c(text), Math.max(40, w - linkW));
            noteW = Paint.w(noteText);
        }
        g.enableScissor(list.getX(), list.getY(), list.getRight(), list.getBottom());
        Paint.text(g, noteText, x, y, Paint.dim());
        if (noteLink != null) {
            linkX = x + noteW;
            linkY = y;
            boolean over = onLink(mx, my) && !onFrame(mx, my);
            Paint.text(g, noteLink, linkX, y, Paint.acc());
            if (over) {
                g.fill(linkX, y + 9, linkX + linkW, y + 10, Paint.acc());
                g.requestCursor(CursorTypes.POINTING_HAND);
            }
        }
        g.disableScissor();
    }

    private void drawFrame(GuiGraphicsExtractor g, int mx, int my) {
        Object[] now = {frameW, HontunTheme.mode(), HontunTheme.version()};
        if (!Arrays.equals(chipKey, now)) {
            chipKey = now;
            chips = chips(frameW);
        }
        UndoBar.back(g, frameX, frameY, frameW, FRAME_H);
        Paint.tipFrame(g, frameX, frameY, frameW, FRAME_H);
        Paint.text(g, Paint.c("Filters"), frameX + 8, frameY + 6, Paint.text());
        Chip over = chip(mx, my);
        for (Chip c : chips) {
            Paint.pill(g, c.label(), frameX + c.x(), frameY + c.y(), Objects.equals(c, over) ? Paint.NORMAL : Paint.ACC, -1);
        }
        if (over != null) g.requestCursor(CursorTypes.POINTING_HAND);
    }

    private static List<Chip> chips(int w) {
        List<Chip> out = new ArrayList<>();
        for (int row = 0; row < EXAMPLES.length; row++) {
            int x = 8;
            for (String[] e : EXAMPLES[row]) {
                Component label = Paint.c(e[0] + e[1]);
                int cw = Paint.pillWidth(label, Paint.ACC, -1);
                if (x + cw > w - 6) break;
                out.add(new Chip(e[0], e[1], label, x, 23 + row * 20, cw));
                x += cw + 6;
            }
        }
        return out;
    }
}
