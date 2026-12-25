package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.gui.widget.HontunTextBox;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import cz.honzasik.hontun.utils.HontunFont;
import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractScrollArea;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;

public final class ServerSearchBox extends HontunTextBox {
    public static final int Y = 30;
    public static final int H = 20;
    private static final int LIST_GAP = 8;
    private static final int CLEAR_W = 14;

    private final ServerSelectionList list;
    private final ServerSearch search;
    private final int innerBase;
    private String prefixText = "";
    private List<int[]> prefixes = List.of();

    public ServerSearchBox(ServerSelectionList list, ServerSearch search, int x, int w) {
        super(Paint.font(), x, Y, w, H, Kind.SEARCH, Component.literal("Search servers"));
        this.list = list;
        this.search = search;
        this.innerBase = getWidth();
        maxLength(ServerSearch.MAX_LENGTH);
        placeholder("Search by MOTD or name");
        text(search.query());
    }

    public static int listTop() {
        return Y + H + LIST_GAP;
    }

    public static int left(ServerSelectionList list) {
        return column(list)[0];
    }

    public static int width(ServerSelectionList list) {
        return column(list)[1];
    }

    private static int[] column(ServerSelectionList list) {
        int left = list.getRowLeft(), right = list.getRowRight();
        if (HontunTheme.terminal()) {
            AbstractScrollArea area = list;
            int pad = Math.max(TerminalWidgets.markerSpace() + 3, area.scrollBarX() + area.scrollbarWidth() + 2 - right);
            left = Math.max(list.getX(), left - pad);
            right = Math.min(list.getRight(), right + pad);
        }
        return new int[]{left, Math.max(40, right - left)};
    }

    void example(String prefix, String value) {
        String text = getValue();
        int cut = text.length();
        while (cut > 0 && !Character.isWhitespace(text.charAt(cut - 1))) cut--;
        String last = text.substring(cut);
        String head = last.isEmpty() || ServerFilter.openPrefix(last) ? text.substring(0, cut) : text + " ";
        String next = head + prefix + value;
        if (next.length() > ServerSearch.MAX_LENGTH) return;
        setValue(next);
        moveCursorToEnd(false);
        setHighlightPos(head.length() + prefix.length());
    }

    @Override
    protected FormattedCharSequence format(String part, int offset) {
        String value = getValue();
        if (!value.equals(prefixText)) {
            prefixText = value;
            prefixes = ServerFilter.prefixes(value);
        }
        int end = offset + part.length(), at = offset;
        MutableComponent out = null;
        for (int[] p : prefixes) {
            int from = Math.max(p[0], at), to = Math.min(p[1], end);
            if (from >= to) continue;
            if (out == null) out = Component.empty();
            if (from > at) out.append(HontunFont.text(part.substring(at - offset, from - offset)));
            out.append(HontunFont.text(part.substring(from - offset, to - offset)).withColor(Paint.acc() & 0xFFFFFF));
            at = to;
        }
        if (out == null) return null;
        if (at < end) out.append(HontunFont.text(part.substring(at - offset)));
        return out.getVisualOrderText();
    }

    public void place(int x) {
        setX(x + (getX() - boxX()));
    }

    @Override
    public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float partialTick) {
        if (!isVisible()) return;
        ServerSearchList results = list instanceof ServerSearchList l ? l : null;
        boolean on = results != null && search.active();
        Component count = on ? Paint.c(results.hontun$visibleServers() + " of " + results.hontun$totalServers()) : null;
        int inner = Math.max(8, innerBase - (count == null ? 0 : Paint.w(count) + 6));
        if (getWidth() != inner) setWidth(inner);
        super.extractWidgetRenderState(g, mouseX, mouseY, partialTick);
        if (count != null) {
            int right = boxX() + boxW() - CLEAR_W - 2;
            Paint.text(g, count, right - Paint.w(count), boxY() + (boxH() - 8) / 2, Paint.dim());
        }
        if (on) {
            results.hontun$pingAll(g, partialTick);
            if (results.hontun$visibleServers() == 0) empty(g, results);
        }
    }

    private void empty(GuiGraphicsExtractor g, ServerSearchList results) {
        int width = list.getRowWidth() - 16;
        int cx = list.getRowLeft() + list.getRowWidth() / 2;
        int y = list.getY() + 14;
        String q = search.query().strip();
        Component head = Paint.c("No servers match \"" + q + "\"");
        while (Paint.w(head) > width && q.length() > 1) {
            q = q.substring(0, q.length() - 1);
            head = Paint.c("No servers match \"" + q.strip() + "...\"");
        }
        int pending = results.hontun$pendingPings();
        int loading = pending > 0 ? 0 : results.hontun$loadingData();
        Component sub = Paint.c(loading > 0 ? "Reading saved server data" : pending == 0 && search.filtered()
                ? "Filters only know servers you have visited or scanned" : pending > 0
                ? "Still waiting for " + pending + (pending == 1 ? " server" : " servers") + " to answer"
                : "Try a word from a server name or MOTD");
        Paint.text(g, head, cx - Paint.w(head) / 2, y, Paint.text());
        Paint.text(g, sub, cx - Paint.w(sub) / 2, y + 13, Paint.dim());
    }
}
