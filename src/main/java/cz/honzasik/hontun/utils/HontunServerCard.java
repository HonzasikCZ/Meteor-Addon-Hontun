package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.gui.widget.HontunRound;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;

import java.util.List;
import java.util.Locale;

public final class HontunServerCard {
    private static final int CUT = 5;
    private static final int FLAG_W = HontunFlags.W;
    private static final int ROW_BOTTOM = 8;

    private HontunServerCard() {}

    public static void background(GuiGraphicsExtractor g, ServerSelectionList.OnlineServerEntry e, boolean hovered) {
        background(g, e, hovered, false);
    }

    public static void background(GuiGraphicsExtractor g, ServerSelectionList.OnlineServerEntry e,
                                  boolean hovered, boolean selected) {
        background(g, e.getX(), e.getY() + 1, e.getWidth(), e.getHeight() - 2, hovered, selected);
    }

    public static void background(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hovered, boolean selected) {
        if (HontunTheme.terminal()) {
            TerminalWidgets.row(g, x, y, w, h, selected, hovered);
            return;
        }

        if (HontunTheme.smog()) {
            int fill, border;
            if (selected) {
                fill = HontunTheme.argb(0xFF, HontunTheme.surface1());
                border = HontunTheme.argb(0xFF, HontunTheme.accent());
            } else if (hovered) {
                fill = HontunTheme.argb(0xFF, HontunTheme.surface2());
                border = HontunTheme.argb(0xFF, HontunTheme.accent());
            } else {
                fill = HontunTheme.argb(0xF0, HontunTheme.base());
                border = HontunTheme.argb(0x60, HontunTheme.overlay2());
            }
            HontunRound.card(g, x, y, w, h, 4, fill, border);
            return;
        }

        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (hovered) HontunShapes.glow(b, x, y, w, h, CUT, HontunTheme.accent(), 2, 0x50);
        HontunShapes.fillClipped(b, x, y, w, h, CUT, CUT,
                HontunTheme.argb(hovered ? 0xE8 : 0xC0, hovered ? HontunTheme.surface1() : HontunTheme.surface0()));
        HontunShapes.outlineClipped(b, x, y, w, h, CUT, CUT,
                HontunTheme.argb(hovered ? 0xE0 : 0x60, hovered ? HontunTheme.accentLo() : HontunTheme.overlay0()));
        b.flush();
    }

    public static void foreground(GuiGraphicsExtractor g, ServerSelectionList.OnlineServerEntry e,
                                  ServerData data, FaviconTexture icon, Identifier statusIcon,
                                  int index, int serverCount, boolean hovered, int mouseX, int mouseY) {
        foreground(g, e, data, icon, statusIcon, index, serverCount, hovered, false, mouseX, mouseY);
    }

    public static void foreground(GuiGraphicsExtractor g, ServerSelectionList.OnlineServerEntry e,
                                  ServerData data, FaviconTexture icon, Identifier statusIcon,
                                  int index, int serverCount, boolean hovered, boolean selected,
                                  int mouseX, int mouseY) {
        foreground(g, e, data, icon, statusIcon, index, serverCount, hovered, selected, mouseX, mouseY, 2);
    }

    public static void foreground(GuiGraphicsExtractor g, ServerSelectionList.OnlineServerEntry e,
                                  ServerData data, FaviconTexture icon, Identifier statusIcon,
                                  int index, int serverCount, boolean hovered, boolean selected,
                                  int mouseX, int mouseY, int motdLines) {
        int contentX = e.getContentX(), contentY = e.getContentY();
        if (HontunTheme.terminal()) terminalContent(g, data, icon.textureLocation(), statusIcon, contentX, contentY, e.getContentRight(), selected, motdLines);
        else content(g, data, icon.textureLocation(), statusIcon, contentX, contentY, e.getContentRight(), motdLines);
        if (hovered) {
            arrows(g, contentX, contentY, index, serverCount, mouseX, mouseY);
        }
    }

    public static void content(GuiGraphicsExtractor g, ServerData data, Identifier icon, Identifier statusIcon,
                               int contentX, int contentY, int contentRight) {
        content(g, data, icon, statusIcon, contentX, contentY, contentRight, 2);
    }

    private static void content(GuiGraphicsExtractor g, ServerData data, Identifier icon, Identifier statusIcon,
                                int contentX, int contentY, int contentRight, int motdLines) {
        Font f = Minecraft.getInstance().font;

        g.fill(contentX + 33, contentY, contentX + 34, contentY + 32,
                HontunTheme.argb(0x90, HontunTheme.overlay0()));

        g.blit(RenderPipelines.GUI_TEXTURED, icon, contentX, contentY, 0.0f, 0.0f,
                32, 32, 64, 64, 64, 64);

        int statusIconX = contentRight - 15;
        if (statusIcon != null) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, statusIcon, statusIconX, contentY, 10, 8);
        }

        boolean smog = HontunTheme.smog();

        Component status = data.state() == ServerData.State.INCOMPATIBLE
                ? data.version.copy().withStyle(ChatFormatting.RED)
                : data.status;
        int statusX = statusIconX;
        if (status != null) {
            Component statusText = smog ? HontunFont.apply(status) : status;
            statusX = statusIconX - f.width(statusText) - 5;
            g.text(f, statusText, statusX, contentY + 1, HontunTheme.argb(0xFF, HontunTheme.subtext1()), true);
        }

        int tx = contentX + 35;
        boolean bad = data.state() == ServerData.State.UNREACHABLE;
        int nameColor = HontunTheme.argb(0xFF, bad ? HontunTheme.red() : HontunTheme.textLight());
        if (smog) {
            g.text(f, HontunFont.text(data.name), tx, contentY + 1, nameColor, true);
        } else {
            g.text(f, data.name, tx, contentY + 1, nameColor, true);
        }

        if (data.motd != null) {
            int motdW = Math.max(40, contentRight - 12 - tx);
            List<FormattedCharSequence> lines = f.split(f.substrByWidth(data.motd, motdW * 3), motdW);
            int motdColor = HontunTheme.argb(0xFF, HontunTheme.textDim());
            for (int i = 0; i < Math.min(lines.size(), motdLines); i++) {
                g.text(f, lines.get(i), tx, contentY + 12 + f.lineHeight * i, motdColor, false);
            }
        }

        drawFlag(g, f, data, contentX, contentY, statusX, contentX + 35 + f.width(data.name));
    }

    public static void terminalContent(GuiGraphicsExtractor g, ServerData data, Identifier icon, Identifier statusIcon,
                                       int contentX, int contentY, int contentRight, boolean selected) {
        terminalContent(g, data, icon, statusIcon, contentX, contentY, contentRight, selected, 2);
    }

    private static void terminalContent(GuiGraphicsExtractor g, ServerData data, Identifier icon, Identifier statusIcon,
                                        int contentX, int contentY, int contentRight, boolean selected, int motdLines) {
        Font f = Minecraft.getInstance().font;

        g.blit(RenderPipelines.GUI_TEXTURED, icon, contentX, contentY, 0.0f, 0.0f,
                32, 32, 64, 64, 64, 64);

        int statusIconX = contentRight - 15;
        if (statusIcon != null) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, statusIcon, statusIconX, contentY, 10, 8);
        }

        Component status = data.state() == ServerData.State.INCOMPATIBLE
                ? data.version.copy().withColor(TerminalWidgets.red() & 0xFFFFFF)
                : data.status;
        int lineY = TerminalWidgets.lineY(contentY, 8);
        int statusX = statusIconX;
        if (status != null) {
            Component statusText = HontunFont.apply(status);
            statusX = statusIconX - f.width(statusText) - 5;
            g.text(f, statusText, statusX, lineY, TerminalWidgets.dim(), false);
        }

        int tx = contentX + 36;
        boolean bad = data.state() == ServerData.State.UNREACHABLE;
        int nameColor = bad ? TerminalWidgets.red() : selected ? TerminalWidgets.acc() : TerminalWidgets.fg();
        String name = TerminalWidgets.clipString(f, data.name, statusX - 4 - tx);
        TerminalWidgets.text(g, f, name, tx, lineY, nameColor);

        if (data.motd != null) {
            int motdW = Math.max(40, contentRight - 12 - tx);
            List<FormattedCharSequence> lines = f.split(f.substrByWidth(data.motd, motdW * 3), motdW);
            int motdColor = TerminalWidgets.dim();
            for (int i = 0; i < Math.min(lines.size(), motdLines); i++) {
                g.text(f, lines.get(i), tx, contentY + 12 + f.lineHeight * i, motdColor, false);
            }
        }

        drawFlag(g, f, data, contentX, contentY, statusX, tx + TerminalWidgets.width(f, name));
    }

    public static void selection(GuiGraphicsExtractor g, ServerSelectionList.OnlineServerEntry e, boolean selected) {
        if (!selected) return;
        if (HontunTheme.terminal()) return;
        int x = e.getX(), y = e.getY() + 1, w = e.getWidth(), h = e.getHeight() - 2;

        if (HontunTheme.smog()) return;

        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (HontunTheme.modern2()) {
            HontunShapes.glow(b, x, y, w, h, CUT, HontunTheme.accentHi(), 3, 0x90);
            HontunShapes.outlineClipped(b, x, y, w, h, CUT, CUT, HontunTheme.argb(0xFF, HontunTheme.accentHi()));
        } else if (HontunTheme.modern1()) {
            int c = HontunTheme.argb(0xFF, HontunTheme.accent());
            b.fill(x, y, x + w, y + 1, c);
            b.fill(x, y + h - 1, x + w, y + h, c);
            b.fill(x, y, x + 3, y + h, HontunTheme.argb(0xFF, HontunTheme.accentHi()));
        } else {
            int rgb = HontunTheme.vanilla() ? 0xFFFFFF : HontunTheme.accent();
            int c = HontunTheme.argb(0xFF, rgb);
            b.fill(x, y, x + w, y + 1, c);
            b.fill(x, y + h - 1, x + w, y + h, c);
            b.fill(x, y, x + 1, y + h, c);
            b.fill(x + w - 1, y, x + w, y + h, c);
        }
        b.flush();
    }

    public static void arrows(GuiGraphicsExtractor g, int contentX, int contentY, int index, int count,
                              int mouseX, int mouseY) {
        int relX = mouseX - contentX, relY = mouseY - contentY;
        boolean upZone = index > 0;
        boolean downZone = index >= 0 && index < count - 1;
        boolean joinH = relX >= 16 && relX < 32 && relY >= 0 && relY < 32;
        boolean upH = upZone && relX >= 0 && relX < 16 && relY >= 0 && relY < 16;
        boolean downH = downZone && relX >= 0 && relX < 16 && relY >= 16 && relY < 32;

        HontunShapes.Batch b = new HontunShapes.Batch(g);
        zone(g, b, contentX + 16, contentY, 16, 32, joinH);
        if (upZone) zone(g, b, contentX, contentY, 16, 16, upH);
        if (downZone) zone(g, b, contentX, contentY + 16, 16, 16, downH);

        if (HontunTheme.terminal()) {
            Font f = Minecraft.getInstance().font;
            terminalGlyph(g, f, contentX + 16, contentY, 16, 32, ">", joinH);
            if (upZone) terminalGlyph(g, f, contentX, contentY, 16, 16, "^", upH);
            if (downZone) terminalGlyph(g, f, contentX, contentY + 16, 16, 16, "v", downH);
            return;
        }
        if (HontunTheme.smog()) {
            smogChevron(g, contentX + 16, contentY, 16, 32, '>', joinH);
            if (upZone) smogChevron(g, contentX, contentY, 16, 16, '^', upH);
            if (downZone) smogChevron(g, contentX, contentY + 16, 16, 16, 'v', downH);
            return;
        }
        arrowRight(b, contentX + 19, contentY + 16, 6, HontunTheme.argb(0xFF, joinH ? HontunTheme.accentHi() : HontunTheme.accent()));
        if (upZone) arrowUp(b, contentX + 8, contentY + 5, 4, HontunTheme.argb(0xFF, upH ? HontunTheme.accentHi() : HontunTheme.accent()));
        if (downZone) arrowDown(b, contentX + 8, contentY + 24, 4, HontunTheme.argb(0xFF, downH ? HontunTheme.accentHi() : HontunTheme.accent()));
        b.flush();
    }

    private static void smogChevron(GuiGraphicsExtractor g, int zx, int zy, int zw, int zh,
                                    char dir, boolean hovered) {
        float cx = zx + zw / 2f, cy = zy + zh / 2f;
        float s = zh >= 24 ? 4.2f : 3.0f;
        float th = 0.85f;
        float ax, ay, mx, my, bx, by;
        switch (dir) {
            case '>' -> { mx = cx + s * 0.72f; my = cy;              ax = cx - s * 0.5f; ay = cy - s;        bx = cx - s * 0.5f; by = cy + s; }
            case '^' -> { mx = cx;              my = cy - s * 0.72f;  ax = cx - s;        ay = cy + s * 0.5f; bx = cx + s;        by = cy + s * 0.5f; }
            default  -> { mx = cx;              my = cy + s * 0.72f;  ax = cx - s;        ay = cy - s * 0.5f; bx = cx + s;        by = cy - s * 0.5f; }
        }
        int col = HontunTheme.argb(0xFF, hovered ? HontunTheme.textLight() : HontunTheme.subtext1());
        HontunRound.stroke(g, ax, ay, mx, my, th, col);
        HontunRound.stroke(g, mx, my, bx, by, th, col);
    }

    private static void terminalGlyph(GuiGraphicsExtractor g, Font f, int zx, int zy, int zw, int zh,
                                      String glyph, boolean hovered) {
        TerminalWidgets.glyph(g, f, glyph, zx + zw / 2f, zy + zh / 2f,
                hovered ? TerminalWidgets.head() : TerminalWidgets.acc());
    }

    private static void zone(GuiGraphicsExtractor g, HontunShapes.Fill b, int x, int y, int w, int h, boolean hovered) {
        if (HontunTheme.terminal()) {
            TerminalWidgets.Px p = new TerminalWidgets.Px();
            p.rect(x, y, w, h, TerminalWidgets.a(0xC8, TerminalWidgets.bg()));
            if (hovered) p.rect(x, y, w, h, TerminalWidgets.hl()).frame(x, y, w, h, TerminalWidgets.lineF());
            p.submit(g);
            return;
        }
        if (HontunTheme.smog()) {
            HontunRound.fill(g, x + 1, y + 1, w - 2, h - 2, 4, HontunTheme.argb(hovered ? 0xC0 : 0x7A, 0x000000));
            return;
        }
        if (HontunTheme.modern2()) {
            int cut = 2;
            HontunShapes.fillClipped(b, x, y, w, h, cut, cut,
                    HontunTheme.argb(hovered ? 0xE8 : 0xB8, hovered ? HontunTheme.surface1() : HontunTheme.crust()));
            if (hovered) HontunShapes.outlineClipped(b, x, y, w, h, cut, cut, HontunTheme.argb(0xFF, HontunTheme.accentHi()));
        } else if (HontunTheme.modern1()) {
            b.fill(x, y, x + w, y + h, HontunTheme.argb(hovered ? 0xE8 : 0xB8, hovered ? HontunTheme.surface1() : HontunTheme.crust()));
            if (hovered) b.fill(x, y + h - 1, x + w, y + h, HontunTheme.argb(0xFF, HontunTheme.accent()));
        } else {
            b.fill(x, y, x + w, y + h, HontunTheme.argb(hovered ? 0xCC : 0x99, hovered ? HontunTheme.surface1() : HontunTheme.crust()));
            if (hovered) {
                int c = HontunTheme.argb(0xFF, HontunTheme.accent());
                b.fill(x, y, x + w, y + 1, c);
                b.fill(x, y + h - 1, x + w, y + h, c);
                b.fill(x, y, x + 1, y + h, c);
                b.fill(x + w - 1, y, x + w, y + h, c);
            }
        }
    }

    private static void arrowRight(HontunShapes.Fill g, int cx, int cy, int size, int argb) {
        for (int i = 0; i < size; i++) {
            int half = size - 1 - i;
            g.fill(cx + i, cy - half, cx + i + 1, cy + half + 1, argb);
        }
    }

    private static void arrowUp(HontunShapes.Fill g, int cx, int cy, int size, int argb) {
        for (int i = 0; i < size; i++) {
            g.fill(cx - i, cy + i, cx + i + 1, cy + i + 1, argb);
        }
    }

    private static void arrowDown(HontunShapes.Fill g, int cx, int cy, int size, int argb) {
        for (int i = 0; i < size; i++) {
            int half = size - 1 - i;
            g.fill(cx - half, cy + i, cx + half + 1, cy + i + 1, argb);
        }
    }

    private static void drawFlag(GuiGraphicsExtractor g, Font f, ServerData data,
                                 int contentX, int contentY, int statusX, int nameEnd) {
        if (!HontunGeo.enabled() || data.type() != ServerData.Type.OTHER) return;

        ServerData.State st = data.state();
        if (st == ServerData.State.INITIAL || st == ServerData.State.PINGING) return;

        String cc = HontunGeo.country(data.ip);

        int right = statusX - 6;
        int y = contentY + ROW_BOTTOM - HontunFlags.H;
        if (right - FLAG_W < nameEnd + 4) return;

        if (cc == null) {
            HontunFlags.placeholder(g, right, y);
        } else if (!HontunFlags.drawRight(g, cc, right, y)) {
            String up = cc.toUpperCase(Locale.ROOT);
            g.text(f, Component.literal(up), right - f.width(up), y,
                    HontunTheme.argb(0xFF, HontunTheme.textDim()), false);
        }
    }
}
