package cz.honzasik.hontun.gui.widget;

import cz.honzasik.hontun.utils.HontunFont;
import cz.honzasik.hontun.utils.HontunSkins;
import cz.honzasik.hontun.utils.HontunTheme;
import meteordevelopment.meteorclient.systems.proxies.Proxies;
import meteordevelopment.meteorclient.systems.proxies.Proxy;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;

import java.util.UUID;

public class HontunSessionHeader extends AbstractWidget {
    private static final int BOX = 20;
    private static final int HEAD = 16;
    private static final int TEXT_X = 26;

    public HontunSessionHeader() {
        super(8, 6, 160, BOX, Component.empty());
        this.active = false;
    }

    @Override
    protected void updateWidgetNarration(NarrationElementOutput out) {
    }

    @Override
    protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float pt) {
        if (!visible) return;

        Minecraft mc = Minecraft.getInstance();
        Font f = mc.font;
        User u = mc.getUser();
        String name = u != null ? u.getName() : "-";
        UUID id = u != null ? u.getProfileId() : null;

        int x = getX(), y = getY();
        hontun$frame(g, x, y);
        PlayerFaceExtractor.extractRenderState(g, HontunSkins.skin(name, id), x + 2, y + 2, HEAD);

        int tx = x + TEXT_X;
        int maxW = Math.max(0, getWidth() - TEXT_X);

        boolean term = HontunTheme.terminal();
        String l1 = "Logged in as " + name;
        g.text(f, HontunFont.text(clip(f, l1, maxW)), tx, y,
                term ? TerminalWidgets.fg() : HontunTheme.argb(0xFF, HontunTheme.textLight()), !term);

        String l2 = "Not using a proxy";
        int l2rgb = HontunTheme.smog() ? HontunTheme.subtext1() : HontunTheme.textDim();
        try {
            Proxy p = Proxies.get() != null ? Proxies.get().getEnabled() : null;
            if (p != null) {
                String pn = String.valueOf(p.name.get());
                String addr = p.address.get() + ":" + p.port.get();
                boolean noName = pn.isBlank() || "null".equals(pn);
                l2 = (noName ? addr : pn) + "  [" + p.type.get() + "]";
                l2rgb = term ? TerminalWidgets.acc() & 0xFFFFFF : HontunTheme.green();
            }
        } catch (Throwable ignored) {
        }
        if (term && "Not using a proxy".equals(l2)) l2rgb = TerminalWidgets.dim() & 0xFFFFFF;
        g.text(f, HontunFont.text(clip(f, l2, maxW)), tx, y + f.lineHeight + 2,
                HontunTheme.argb(0xFF, l2rgb), !term);
    }

    private void hontun$frame(GuiGraphicsExtractor g, int x, int y) {
        if (HontunTheme.terminal()) {
            TerminalWidgets.avatarFrame(g, x, y, BOX, BOX);
            return;
        }
        if (HontunTheme.smog()) {
            HontunRound.card(g, x, y, BOX, BOX, 4,
                    HontunTheme.argb(0xFF, HontunTheme.base()),
                    HontunTheme.argb(0xFF, HontunTheme.overlay2()));
            return;
        }
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (HontunTheme.modern2()) {
            HontunShapes.fillClipped(b, x, y, BOX, BOX, 4, 4, HontunTheme.argb(0xF0, HontunTheme.crust()));
            HontunShapes.glow(b, x, y, BOX, BOX, 4, HontunTheme.accent(), 1, 0x50);
            HontunShapes.outlineClipped(b, x, y, BOX, BOX, 4, 4,
                    HontunTheme.argb(0xE0, HontunTheme.accent()));
            HontunShapes.brackets(b, x, y, BOX, BOX, 5, HontunTheme.argb(0xFF, HontunTheme.accentHi()));
        } else if (HontunTheme.modern()) {
            int fill = HontunTheme.argb(0xF0, HontunTheme.surface0());
            b.fill(x + 1, y, x + BOX - 1, y + BOX, fill);
            b.fill(x, y + 1, x + BOX, y + BOX - 1, fill);
            int edge = HontunTheme.argb(0x90, HontunTheme.overlay0());
            b.fill(x + 1, y, x + BOX - 1, y + 1, edge);
            b.fill(x, y + 1, x + 1, y + BOX - 1, edge);
            b.fill(x + BOX - 1, y + 1, x + BOX, y + BOX - 1, edge);
            b.gradient(x + 1, y + BOX - 2, x + BOX - 1, y + BOX,
                    HontunTheme.argb(0xFF, HontunTheme.accentLo()),
                    HontunTheme.argb(0xFF, HontunTheme.accentHi()));
        } else {
            b.fill(x, y, x + BOX, y + BOX, HontunTheme.argb(0xC0, HontunTheme.crust()));
            HontunCards.bevel(b, x, y, BOX, BOX,
                    HontunTheme.argb(0x90, HontunTheme.overlay2()), HontunTheme.argb(0xB0, HontunTheme.crust()));
        }
        b.flush();
    }

    private static String clip(Font f, String s, int maxW) {
        if (maxW > 0 && HontunTheme.terminal()) return TerminalWidgets.clipString(f, s, maxW);
        if (maxW <= 0 || f.width(s) <= maxW) return s;
        int room = Math.max(0, maxW - f.width("…"));
        return f.plainSubstrByWidth(s, room) + "…";
    }
}
