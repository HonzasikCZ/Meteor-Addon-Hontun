package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.gui.render.RoundedGui;
import cz.honzasik.hontun.gui.widget.HontunCards;
import cz.honzasik.hontun.gui.widget.HontunRound;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.gui.widget.HontunSliders;
import cz.honzasik.hontun.gui.theme.style.terminal.TerminalPalette;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import cz.honzasik.hontun.utils.HontunFont;
import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.TooltipRenderUtil;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;

public final class Paint {
    private Paint() {}

    public static final int OVERVIEW = 0, SOFTWARE = 1, ANTICHEAT = 2, VERSION = 3, PLUGINS = 4, PLAYERS = 5, WORLD = 6,
            CONNECTION = 7, CHANNELS = 8, COOKIES = 9, COPY = 10, CLOSE = 11, INFO = 12, CHECK = 13, SHIELD = 14,
            BUILTIN = 15, CONFIG = 16, FILE = 17, PLUS = 18, MINUS = 19, DOT = 20, TILDE = 21, SEARCH = 22,
            REFRESH = 23, WARN = 24, EXPAND = 25, SAVE = 26, FOLDER = 27, CUBE = 28,
            STAR = 29, CLOCK = 30, RIGHT = 31, LEFT = 32, CHEVRON = 33, CHEVRON_DOWN = 34, LINK = 35, PLAY = 36,
            SOUND = 37, NOTE = 38, PIN = 39, SWAP = 40, UNDO = 41, EYE = 42, FILTER = 43, TRAFFIC = 44,
            ACTIVITY = 45, HEART = 46, BOT = 47, IMAGE = 48, BELL = 49, LOCK = 50, QUESTION = 51;

    private static final int ICON_COUNT = 52;

    private static final String[][] ICONS = {
        {"###.###", "#+#.#+#", "###.###", ".......", "###.###", "#+#.#+#", "###.###"},
        {"#######", "#+#+++#", "#######", ".......", "#######", "#+#+++#", "#######"},
        {"#######", "#+++++#", "#+++++#", "#+++++#", ".#+++#.", "..#+#..", "...#..."},
        {".......", "#####..", "#++++#.", "#+.+++#", "#++++#.", "#####..", "......."},
        {".#...#.", ".#...#.", "#######", "#+++++#", ".#+++#.", "..###..", "...#..."},
        {"+++++++", "+++++++", "+#####+", "#.###.#", "#######", "##+++##", "#######"},
        {"#######", "#######", "#+##+##", "++#++#+", "+++++++", "+++++++", "+++++++"},
        {"......#", "......#", "....#.#", "....#.#", "..#.#.#", "..#.#.#", "#.#.#.#"},
        {".......", "#######", "##+++##", "#+#+#+#", "#++#++#", "#######", "......."},
        {"..###..", ".###+#.", "#+#####", "###+###", "#####+#", ".#+###.", "..###.."},
        {"..#####", "..#...#", "#####.#", "#+++#.#", "#+++###", "#+++#..", "#####.."},
        {".......", ".#...#.", "..#.#..", "...#...", "..#.#..", ".#...#.", "......."},
        {"..###..", ".##.##.", "#######", "###.###", "###.###", ".##.##.", "..###.."},
        {".......", "......#", ".....##", "#...##.", "##.##..", ".###...", "..#...."},
        {"#######", "#+++++#", "#+++++#", "#+++++#", ".#+++#.", "..#+#..", "...#..."},
        {".......", "...#...", "..###..", ".#####.", "..###..", "...#...", "......."},
        {"..#.#..", ".#####.", "###.###", ".#...#.", "###.###", ".#####.", "..#.#.."},
        {"####..", "#++##.", "#++###", "#++++#", "#++++#", "#++++#", "######"},
        {".......", "...#...", "...#...", ".#####.", "...#...", "...#...", "......."},
        {".......", ".......", ".......", ".#####.", ".......", ".......", "......."},
        {".......", ".......", ".......", "...##..", "...##..", ".......", "......."},
        {".......", ".......", ".##....", "#..#..#", "....##.", ".......", "......."},
        {".###...", "#+++#..", "#+++#..", "#+++#..", ".####..", "....##.", ".....##"},
        {"..###.#", ".#...##", "#...###", "#......", "......#", "###...#", "##...#.", "#.###.."},
        {"...#...", "..###..", "..#.#..", ".##.##.", ".#####.", "###.###", "#######"},
        {"....###", ".....##", "....#.#", ".......", "#.#....", "##.....", "###...."},
        {"...#...", "...#...", ".#.#.#.", "..###..", "...#...", "#.....#", "#######"},
        {".......", "###....", "#######", "#+++++#", "#+++++#", "#######", "......."},
        {"..###..", "##+++##", "#.###.#", "#++#++#", "#++#++#", "##+#+##", "..###.."},
        {"...#...", "...#...", ".#####.", "..###..", "..#.#..", ".#...#.", "......."},
        {"..###..", ".#.#.#.", "#..#..#", "#..##.#", "#.....#", ".#...#.", "..###.."},
        {".......", "....#..", ".....#.", "#######", ".....#.", "....#..", "......."},
        {".......", "..#....", ".#.....", "#######", ".#.....", "..#....", "......."},
        {"..#....", "...#...", "....#..", ".....#.", "....#..", "...#...", "..#...."},
        {".......", "#.....#", ".#...#.", "..#.#..", "...#...", ".......", "......."},
        {".......", ".......", "###.###", "#.###.#", "###.###", ".......", "......."},
        {".#.....", ".##....", ".###...", ".####..", ".###...", ".##....", ".#....."},
        {"...#...", "..##.#.", "####..#", "####..#", "####..#", "..##.#.", "...#..."},
        {"#######", "#+++++#", "#+###+#", "#+++++#", "#+###+#", "#+++++#", "#######"},
        {"..###..", "..###..", "..###..", ".#####.", "...#...", "...#...", "...#..."},
        {".....#.", "#######", ".....#.", ".......", ".#.....", "#######", ".#....."},
        {"..#....", ".#.....", "######.", ".#....#", "..#...#", "......#", "..####."},
        {".......", "..###..", ".#+++#.", "#++#++#", ".#+++#.", "..###..", "......."},
        {"#######", ".#+++#.", "..#+#..", "...#...", "...#...", "...#...", "......."},
        {".#...#.", "###..#.", ".#...#.", ".#...#.", ".#...#.", ".#..###", ".#...#."},
        {"#.#####", ".......", "#.####.", ".......", "#.#####", ".......", "#.###.."},
        {".##.##.", "#######", "#######", ".#####.", "..###..", "...#...", "......."},
        {"...#...", "#######", "#.....#", "#.#.#.#", "#.....#", "#.###.#", "#######"},
        {"#######", "#+++++#", "#+++#+#", "#+#+++#", "####+##", "#######", "......."},
        {"...#...", "..###..", ".#+++#.", ".#+++#.", ".#+++#.", "#######", "...#..."},
        {"..###..", ".#...#.", ".#...#.", "#######", "###.###", "###.###", "#######"},
        {"..###..", ".#...#.", ".....#.", "...##..", "...#...", ".......", "...#..."}
    };

    private static final String[] TE_ICONS = {
        null, null, null, null, null, null, null, null, null, null,
        ":w", "x", "?", "✓", "#", "◆", "◇", null, "+", "-",
        "·", "~", "$", null, "!", null, null, null, "▣",
        "*", "◔", "→", "←", ">", "v", "@", "►", "◉", "≡", "▲", "↔", "↩", "⊙", "%", "↕", "▌", "+", "□", "■", "!", "#", "?"
    };

    private static final Identifier SMOG_ICONS = Identifier.fromNamespaceAndPath("hontun", "textures/gui/server/smog_icons.png");

    public static Font font() { return Minecraft.getInstance().font; }

    public static boolean term() { return HontunTheme.terminal(); }

    public static boolean vanilla() { return !HontunTheme.restyleEnabled(); }

    public static int text() {
        if (term()) return TerminalWidgets.fg();
        return vanilla() ? 0xFFFFFFFF : HontunTheme.argb(0xFF, HontunTheme.textLight());
    }

    public static int sub() {
        if (term()) return TerminalWidgets.fg();
        return vanilla() ? 0xFFE0E0E0 : HontunTheme.argb(0xFF, HontunTheme.subtext1());
    }

    public static int dim() {
        if (term()) return TerminalWidgets.dim();
        return vanilla() ? 0xFFA0A0A0 : HontunTheme.argb(0xFF, HontunTheme.textDim());
    }

    public static int acc() {
        if (term()) return TerminalWidgets.acc();
        return vanilla() ? 0xFFFFFF55 : HontunTheme.argb(0xFF, HontunTheme.accentHi());
    }

    public static int accLo() {
        if (term()) return TerminalWidgets.lineF();
        return vanilla() ? 0xFFAAAA00 : HontunTheme.argb(0xFF, HontunTheme.accentLo());
    }

    public static int green() {
        if (term()) {
            TerminalWidgets.ensure();
            return TerminalWidgets.o(TerminalPalette.green);
        }
        return vanilla() ? 0xFF55FF55 : HontunTheme.argb(0xFF, HontunTheme.green());
    }

    public static int yellow() {
        if (term()) {
            TerminalWidgets.ensure();
            return TerminalWidgets.o(TerminalPalette.yellow);
        }
        return vanilla() ? 0xFFFFFF55 : HontunTheme.argb(0xFF, HontunTheme.yellow());
    }

    public static int red() {
        if (term()) return TerminalWidgets.red();
        return vanilla() ? 0xFFFF5555 : HontunTheme.argb(0xFF, HontunTheme.red());
    }

    static int forDim() {
        if (term()) return mix(green(), TerminalWidgets.empty(), 0.5f);
        return vanilla() ? 0xFF00AA00 : mix(green(), HontunTheme.argb(0xFF, HontunTheme.surface1()), 0.5f);
    }

    static int agDim() {
        if (term()) return mix(red(), TerminalWidgets.empty(), 0.5f);
        return vanilla() ? 0xFFAA0000 : mix(red(), HontunTheme.argb(0xFF, HontunTheme.surface1()), 0.5f);
    }

    static int pad() {
        if (term()) return 12;
        if (HontunTheme.smog()) return 0;
        return vanilla() ? 16 : 14;
    }

    static int iwRef() {
        if (term()) return 782;
        if (HontunTheme.smog()) return 570;
        if (vanilla()) return 680;
        if (HontunTheme.hvanilla()) return 712;
        return HontunTheme.modern2() ? 590 : 570;
    }

    static int group() { return HontunTheme.modern2() ? acc() : dim(); }

    static int nav(boolean active) {
        if (active) return HontunTheme.modern2() ? acc() : term() ? TerminalWidgets.acc() : text();
        return vanilla() ? text() : sub();
    }

    public static Component c(String s) { return HontunFont.text(s == null ? "" : s); }

    public static Component c(Component comp) { return HontunFont.apply(comp); }

    public static int w(Component c) { return font().width(c); }

    public static void text(GuiGraphicsExtractor g, Component c, int x, int y, int color) {
        g.text(font(), c, x, y, color, !term());
    }

    public static void text(GuiGraphicsExtractor g, FormattedCharSequence c, int x, int y, int color) {
        g.text(font(), c, x, y, color, !term());
    }

    private static final FontDescription SMOG_BIG = new FontDescription.Resource(Identifier.fromNamespaceAndPath("hontun", "smog_big"));
    private static final FontDescription SMOG_SM = new FontDescription.Resource(Identifier.fromNamespaceAndPath("hontun", "smog_sm"));
    private static final FontDescription SMOG_LG = new FontDescription.Resource(Identifier.fromNamespaceAndPath("hontun", "smog_lg"));

    private static Component smogFont(Component comp, FontDescription f) {
        if (comp == null || !HontunTheme.smog()) return comp;
        return comp.copy().withStyle(st -> st.withFont(f));
    }

    public static Component sm(String s) { return smogFont(c(s), SMOG_SM); }

    public static Component sm(Component comp) { return smogFont(c(comp), SMOG_SM); }

    public static Component lg(String s) { return smogFont(c(s), SMOG_LG); }

    public static Component lg(Component comp) { return smogFont(c(comp), SMOG_LG); }

    static Component bigText(Component c) {
        return HontunTheme.smog() ? c.copy().withStyle(st -> st.withFont(SMOG_BIG)) : c;
    }

    public static int bigWidth(Component c) {
        if (HontunTheme.smog()) return w(bigText(c));
        return term() ? w(c) : w(c) * 2;
    }

    public static void big(GuiGraphicsExtractor g, Component c, int x, int y, int color) {
        if (HontunTheme.smog()) {
            Component b = bigText(c);
            g.text(font(), b, x + 2, y + 2, (color & 0xFF000000) | ((color >> 2) & 0x3F3F3F), false);
            g.text(font(), b, x, y, color, false);
            return;
        }
        if (term()) {
            text(g, c, x, y + 4, color);
            return;
        }
        g.pose().pushMatrix();
        g.pose().translate(x, y);
        g.pose().scale(2f, 2f);
        g.text(font(), c, 0, 0, color, !term());
        g.pose().popMatrix();
    }

    public static void icon(GuiGraphicsExtractor g, int id, int x, int y, int color) {
        icon(g, id, x, y, color, 8);
    }

    public static void icon(GuiGraphicsExtractor g, int id, int x, int y, int color, int size) {
        if (id < 0 || id >= ICON_COUNT) return;
        if (term()) {
            String gl = TE_ICONS[id];
            if (gl != null) text(g, c(gl), x, y, color);
            return;
        }
        if (HontunTheme.smog()) {
            int u = (id % 8) * 40, v = (id / 8) * 40, d = size == 6 ? 8 : 10;
            g.blit(RenderPipelines.GUI_TEXTURED, SMOG_ICONS, x - 1, y - 1, u, v, d, d, 40, 40, 320, 280, color);
            return;
        }
        boolean mc = vanilla();
        if (mc && (id == SEARCH || id == EXPAND)) return;
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (mc) shadow(b, ICONS[id], x, y, (color & 0xFF000000) | ((color >> 2) & 0x3F3F3F));
        else if (HontunTheme.hvanilla()) shadow(b, ICONS[id], x, y, 0x60000000);
        pix(b, ICONS[id], x, y, color);
        b.flush();
    }

    public static int iconW(int id) {
        if (id < 0 || id >= ICON_COUNT) return 0;
        if (term()) return TE_ICONS[id] != null ? w(c(TE_ICONS[id])) : 0;
        if (vanilla() && (id == SEARCH || id == EXPAND)) return 0;
        return 8;
    }

    public static int iconRoom(int id, int usual) {
        int iw = iconW(id);
        return iw == 0 ? 0 : Math.max(usual, iw + 5);
    }

    private static void pix(HontunShapes.Fill g, String[] rows, int x, int y, int color) {
        int half = ((color >>> 25) << 24) | (color & 0xFFFFFF);
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            int n = row.length(), c = 0;
            while (c < n) {
                char ch = row.charAt(c);
                if (ch == '.') {
                    c++;
                    continue;
                }
                int e = c;
                while (e < n && row.charAt(e) == ch) e++;
                g.fill(x + c, y + r, x + e, y + r + 1, ch == '#' ? color : half);
                c = e;
            }
        }
    }

    private static void shadow(HontunShapes.Fill g, String[] rows, int x, int y, int color) {
        for (int r = 0; r < rows.length; r++) {
            String row = rows[r];
            for (int c = 0; c < row.length(); c++) {
                if (row.charAt(c) == '.' || lit(rows, r + 1, c + 1)) continue;
                g.fill(x + c + 1, y + r + 1, x + c + 2, y + r + 2, color);
            }
        }
    }

    private static boolean lit(String[] rows, int r, int c) {
        return r < rows.length && c < rows[r].length() && rows[r].charAt(c) != '.';
    }

    private static void rects(HontunShapes.Fill g, int[][] rs, int x, int y, int color) {
        for (int[] r : rs) g.fill(x + r[0], y + r[1], x + r[0] + r[2], y + r[1] + r[3], color);
    }

    static void meter(GuiGraphicsExtractor g, int x, int ty, int level) {
        int on = meterOn(level);
        if (term()) {
            Font f = font();
            int d = dim(), off = TerminalWidgets.empty();
            TerminalWidgets.textAt(g, f, "[", x, ty, d);
            for (int i = 0; i < 3; i++) {
                int bx = x + 6 + i * 5;
                g.fill(bx, ty + 2, bx + 4, ty + 7, i < level ? on : off);
            }
            TerminalWidgets.textAt(g, f, "]", x + 21.5f, ty, d);
            return;
        }
        bars(g, x, ty + 3, 6, 3, 7, HontunTheme.smog() ? 1 : 0, level, on, meterOff());
    }

    static void meterL(GuiGraphicsExtractor g, int x, int ty, int level) {
        if (term()) {
            meter(g, x, ty, level);
            return;
        }
        boolean m1 = HontunTheme.modern1();
        bars(g, x, ty + (m1 ? 3 : 2), 12, m1 ? 3 : 4, 14, HontunTheme.smog() ? 2 : 0, level, meterOn(level), meterOff());
    }

    static void pingBars(GuiGraphicsExtractor g, int x, int y, int lit) {
        int on, off;
        boolean hv = false;
        if (term()) {
            on = TerminalWidgets.fg();
            off = TerminalWidgets.empty();
        } else if (HontunTheme.smog()) {
            on = sub();
            off = HontunTheme.argb(0xFF, HontunTheme.overlay1());
        } else if (HontunTheme.hvanilla()) {
            on = 0xFFC2C5CC;
            off = 0xFF44464E;
            hv = true;
        } else {
            on = sub();
            off = vanilla() ? 0xFF555555 : HontunTheme.argb(0xFF, HontunTheme.overlay0());
        }
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (hv) {
            for (int k = 0; k < 5; k++) {
                int bx = x + 2 * k, bh = k + 2;
                b.fill(bx + 1, y + 7 - bh, bx + 2, y + 7, 0x60000000);
            }
        }
        for (int k = 0; k < 5; k++) {
            int bx = x + 2 * k, bh = k + 2;
            b.fill(bx, y + 6 - bh, bx + 1, y + 6, k < lit ? on : off);
        }
        b.flush();
    }

    static int pingLit(int latency) {
        if (latency < 0) return 0;
        return latency < 150 ? 5 : latency < 300 ? 4 : latency < 600 ? 3 : latency < 1000 ? 2 : 1;
    }

    static int meterW() { return term() ? 27 : 20; }

    static int meterLW() { return term() ? 27 : 40; }

    static int meterGap() {
        if (term()) return 6;
        return HontunTheme.modern2() || HontunTheme.modern1() ? 3 : 4;
    }

    static int meterLGap() { return 6; }

    private static int meterOn(int level) {
        return level >= 3 ? green() : level == 2 ? yellow() : red();
    }

    private static int meterOff() {
        if (HontunTheme.smog()) return HontunTheme.argb(0xFF, HontunTheme.overlay1());
        return vanilla() ? 0xFF555555 : HontunTheme.argb(0xFF, HontunTheme.overlay0());
    }

    private static void bars(GuiGraphicsExtractor g, int x, int y, int bw, int bh, int pitch, int r, int level, int on, int off) {
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        for (int i = 0; i < 3; i++) {
            int bx = x + i * pitch, col = i < level ? on : off;
            if (r > 0) HontunRound.fill(g, bx, y, bw, bh, r, col);
            else b.fill(bx, y, bx + bw, y + bh, col);
        }
        b.flush();
    }

    public static Component clip(Component c, int maxW) {
        if (maxW <= 0 || w(c) <= maxW) return c;
        Style st = c.getStyle();
        String s = c.getString();
        int lo = 0, hi = Math.min(s.length(), 4 * maxW);
        while (lo < hi) {
            int mid = (lo + hi + 1) >>> 1;
            if (w(Component.literal(s.substring(0, mid) + "…").withStyle(st)) <= maxW) lo = mid;
            else hi = mid - 1;
        }
        if (lo > 0 && Character.isHighSurrogate(s.charAt(lo - 1))) lo--;
        return Component.literal(s.substring(0, lo).stripTrailing() + "…").withStyle(st);
    }

    static int ruleH() {
        return HontunTheme.hvanilla() || vanilla() ? 2 : 1;
    }

    public static void sep(GuiGraphicsExtractor g, int x, int y, int w) {
        if (w <= 0) return;
        if (term()) {
            new TerminalWidgets.Px().hline(x, x + w, y, TerminalWidgets.line()).submit(g);
        } else if (HontunTheme.smog()) {
            g.fill(x, y, x + w, y + 1, 0x12FFFFFF);
        } else if (HontunTheme.hvanilla()) {
            g.fill(x, y, x + w, y + 1, 0xFF050506);
            g.fill(x, y + 1, x + w, y + 2, 0xFF44464E);
        } else if (vanilla()) {
            g.fill(x, y, x + w, y + 1, 0x33FFFFFF);
            g.fill(x, y + 1, x + w, y + 2, 0xBF000000);
        } else {
            g.fill(x, y, x + w, y + 1, HontunTheme.argb(0x60, HontunTheme.overlay0()));
        }
    }

    static void sepF(GuiGraphicsExtractor g, int x, int y, int w) {
        if (!vanilla()) {
            sep(g, x, y, w);
            return;
        }
        if (w <= 0) return;
        g.fill(x, y, x + w, y + 1, 0xBF000000);
        g.fill(x, y + 1, x + w, y + 2, 0x33FFFFFF);
    }

    static void fadeSep(GuiGraphicsExtractor g, int x, int y, int w) {
        if (!HontunTheme.smog()) {
            sep(g, x, y, w);
            return;
        }
        int x0 = x + 6, x1 = x + w - 6;
        if (x1 <= x0) return;
        int ramp = Math.min(12, (x1 - x0) / 2);
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        for (int i = 0; i < ramp; i++) {
            int a = Math.round(0x12 * (i + 0.5f) / 12f);
            if (a <= 0) continue;
            int col = (a << 24) | 0xFFFFFF;
            b.fill(x0 + i, y, x0 + i + 1, y + 1, col);
            b.fill(x1 - i - 1, y, x1 - i, y + 1, col);
        }
        if (x1 - ramp > x0 + ramp) b.fill(x0 + ramp, y, x1 - ramp, y + 1, 0x12FFFFFF);
        b.flush();
    }

    static void divider(GuiGraphicsExtractor g, int x0, int x1, int y) {
        if (!HontunTheme.modern2()) {
            sep(g, x0, y, x1 - x0);
            return;
        }
        int head = Math.min(x1, x0 + 4);
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        b.fill(x0, y, head, y + 1, acc());
        int start = head + 1;
        int from = HontunTheme.argb(0xA0, HontunTheme.accentLo()), to = HontunTheme.argb(0x60, HontunTheme.overlay0());
        for (int x = start; x < x1; x += 3) {
            float t = (x - start) / (float) Math.max(1, x1 - start);
            b.fill(x, y, Math.min(x1, x + 3), y + 1, mix(from, to, t));
        }
        b.flush();
    }

    public static int mix(int a, int b, float t) {
        int r = 0;
        for (int sh = 0; sh <= 24; sh += 8) {
            int ca = (a >>> sh) & 0xFF, cb = (b >>> sh) & 0xFF;
            r |= Math.round(ca + (cb - ca) * t) << sh;
        }
        return r;
    }

    static void vsep(GuiGraphicsExtractor g, int x, int y, int h) {
        if (h <= 0) return;
        if (term()) {
            new TerminalWidgets.Px().vline(x, y, y + h, TerminalWidgets.line()).submit(g);
        } else if (HontunTheme.smog()) {
            g.fill(x, y, x + 1, y + h, 0x10FFFFFF);
        } else if (HontunTheme.hvanilla()) {
            HontunShapes.Batch b = new HontunShapes.Batch(g);
            for (int yy = y; yy < y + h; yy += 2) b.fill(x, yy, x + 1, yy + 1, 0xFF44464E);
            b.flush();
        } else if (vanilla()) {
            g.fill(x, y, x + 1, y + h, 0x33FFFFFF);
            g.fill(x + 1, y, x + 2, y + h, 0xBF000000);
        } else {
            g.fill(x, y, x + 1, y + h, HontunTheme.argb(0x50, HontunTheme.overlay0()));
        }
    }

    static void well(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (term()) {
            TerminalWidgets.well(g, x, y, w, h);
        } else if (HontunTheme.smog()) {
            HontunRound.card(g, x, y, w, h, 5, 0xB00A0A0C, 0xDE555558);
        } else if (HontunTheme.modern2()) {
            HontunShapes.boxClipped(g, x, y, w, h, 5, 5, HontunTheme.argb(0xA0, HontunTheme.crust()), HontunTheme.argb(0x70, HontunTheme.overlay0()));
        } else if (HontunTheme.modern1()) {
            HontunCards.box(g, x, y, w, h, HontunTheme.argb(0xC0, HontunTheme.mantle()), HontunTheme.argb(0x90, HontunTheme.overlay0()));
        } else {
            HontunCards.box(g, x, y, w, h, 0x70000000, HontunTheme.argb(0x80, HontunTheme.overlay0()));
        }
    }

    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0) return;
        if (term()) {
            TerminalWidgets.frame(g, x, y, w, h, true);
        } else if (HontunTheme.smog()) {
            HontunRound.card(g, x, y, w, h, 5, 0x66000000, 0x4A555558);
        } else if (HontunTheme.modern2()) {
            m2Card(g, x, y, w, h);
        } else if (HontunTheme.modern1()) {
            HontunCards.box(g, x, y, w, h, HontunTheme.argb(0xC0, HontunTheme.mantle()), HontunTheme.argb(0x90, HontunTheme.overlay0()));
        } else if (HontunTheme.hvanilla()) {
            HontunCards.bevelBox(g, x, y, w, h, 0x99101114, 0xFF050506, 0xFF5A5C66);
        } else {
            sep(g, x, y, w);
            sepF(g, x, y + h - 2, w);
        }
    }

    static void panel(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean top) {
        if (!top && vanilla()) {
            if (w > 0 && h > 0) sepF(g, x, y + h - 2, w);
            return;
        }
        panel(g, x, y, w, h);
    }

    static void strip(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0 || term() || !HontunTheme.hvanilla()) return;
        HontunCards.bevelBox(g, x, y, w, h, 0xFF26272D, 0xFF5A5C66, 0xFF050506);
    }

    static void band(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (w <= 0 || h <= 0 || term()) return;
        if (HontunTheme.smog()) {
            HontunRound.card(g, x, y, w, h, 5, 0xB00A0A0C, 0xDE555558);
        } else if (HontunTheme.modern2()) {
            m2Card(g, x, y, w, h);
        } else if (HontunTheme.modern1()) {
            HontunShapes.Batch b = new HontunShapes.Batch(g);
            b.gradient(x, y, x + w, y + h, 0xF41E2024, 0xF416181C);
            int e = HontunTheme.argb(0x80, HontunTheme.overlay0());
            b.fill(x + 1, y, x + w - 1, y + 1, e);
            b.fill(x, y + 1, x + 1, y + h - 1, e);
            b.fill(x + w - 1, y + 1, x + w, y + h - 1, e);
            if (h >= 2) {
                b.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, HontunTheme.argb(0xFF, HontunTheme.accent()));
                b.fill(x + 1, y + h - 1, x + w - 1, y + h, HontunTheme.argb(0xFF, HontunTheme.accentHi()));
            }
            b.flush();
        }
    }

    private static void m2Card(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        HontunShapes.boxClipped(g, x, y, w, h, 6, 6, HontunTheme.argb(0xC0, HontunTheme.surface0()), HontunTheme.argb(0x70, HontunTheme.overlay0()));
    }

    private static void notched(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int border) {
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        notched(b, x, y, w, h, fill, border);
        b.flush();
    }

    private static void notched(HontunShapes.Fill g, int x, int y, int w, int h, int fill, int border) {
        if (w <= 0 || h <= 0) return;
        if ((fill >>> 24) != 0) {
            g.fill(x + 1, y, x + w - 1, y + h, fill);
            g.fill(x, y + 1, x + 1, y + h - 1, fill);
            g.fill(x + w - 1, y + 1, x + w, y + h - 1, fill);
        }
        HontunCards.border(g, x, y, w, h, border);
    }

    private static void framed(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int line) {
        if (w <= 0 || h <= 0) return;
        HontunCards.framed(g, x, y, w, h, fill, line);
    }

    private static void ring(GuiGraphicsExtractor g, int x, int y, int w, int h, int r, int argb) {
        if (w <= 0 || h <= 0) return;
        if (RoundedGui.outline(g, (float) x, (float) y, (float) w, (float) h, (float) r, 1f, argb)) return;
        HontunCards.border(g, x, y, w, h, argb);
    }

    static void navRow(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean active, boolean hovered) {
        if (!active && !hovered) return;
        if (term()) {
            TerminalWidgets.row(g, x, y, w, h, active, hovered);
        } else if (HontunTheme.smog()) {
            if (active) {
                HontunRound.card(g, x, y, w, h, 4, HontunTheme.argb(0xFF, HontunTheme.surface1()), 0xDEE6E9EC);
                HontunRound.fill(g, x + 2, y + 4, 2, h - 8, 1, HontunTheme.argb(0xFF, HontunTheme.accent()));
            } else {
                HontunRound.fill(g, x, y, w, h, 4, HontunTheme.argb(0xC0, HontunTheme.surface0()));
            }
        } else if (HontunTheme.modern2()) {
            HontunShapes.row(g, x, y, w, h, active, hovered);
        } else if (HontunTheme.modern1()) {
            if (active) {
                HontunShapes.Batch b = new HontunShapes.Batch(g);
                notched(b, x, y, w, h, 0xFF23334B, HontunTheme.argb(0x40, HontunTheme.overlay0()));
                if (h > 4) b.gradient(x + 1, y + 2, x + 4, y + h - 2, HontunTheme.argb(0xFF, HontunTheme.accentHi()), HontunTheme.argb(0xFF, HontunTheme.accentLo()));
                b.flush();
            } else {
                g.fill(x, y, x + w, y + h, HontunTheme.argb(0x20, HontunTheme.accent()));
            }
        } else if (vanilla()) {
            if (active) {
                HontunCards.box(g, x, y, w, h, 0xFF000000, 0xFFFFFFFF);
            } else {
                g.fill(x, y, x + w, y + h, 0x1AFFFFFF);
            }
        } else {
            if (active) {
                HontunCards.box(g, x, y, w, h, HontunTheme.argb(0xCC, HontunTheme.accentLo()), HontunTheme.argb(0xFF, HontunTheme.accentHi()));
            } else {
                g.fill(x, y, x + w, y + h, HontunTheme.argb(0x1A, HontunTheme.textLight()));
            }
        }
    }

    public static void plate(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean strong) {
        if (w <= 0 || h <= 0) return;
        if (term()) {
            TerminalWidgets.frame(g, x, y, w, h, true);
        } else if (vanilla()) {
            HontunCards.box(g, x, y, w, h, 0x90000000, strong ? 0xFF8B8B8B : 0xFF555555);
        } else if (HontunTheme.hvanilla()) {
            HontunCards.vanillaStyledCell(g, x, y, w, h, false);
        } else {
            HontunCards.row(g, x, y, w, h, false, strong, HontunTheme.accent());
        }
    }

    public static Component lines(String head, String... rest) {
        MutableComponent out = Component.empty().append(c(head).copy().withStyle(st -> st.withColor(acc() & 0xFFFFFF)));
        for (String line : rest) out.append("\n").append(c(line).copy().withStyle(st -> st.withColor(dim() & 0xFFFFFF)));
        return out;
    }

    public static int accent() {
        return term() || vanilla() ? acc() : HontunTheme.argb(0xFF, HontunTheme.accent());
    }

    static void row(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean active, boolean hovered) {
        if (!active && !hovered) return;
        if (term()) {
            g.fill(x, y, x + w, y + h, active ? TerminalWidgets.sel() : TerminalWidgets.hl());
        } else if (HontunTheme.smog()) {
            if (active) HontunRound.fill(g, x, y, w, h, 3, HontunTheme.argb(0xFF, HontunTheme.surface1()));
            else HontunRound.card(g, x, y, w, h, 4, HontunTheme.argb(0xFF, HontunTheme.surface2()), 0xDEE6E9EC);
        } else if (HontunTheme.modern2()) {
            if (active) {
                HontunShapes.boxClipped(g, x, y, w, h, 3, 3, HontunTheme.argb(0xE0, HontunTheme.surface1()), HontunTheme.argb(0xC0, HontunTheme.accentLo()));
            } else {
                HontunShapes.row(g, x, y, w, h, false, true);
            }
        } else if (active) {
            g.fill(x, y, x + w, y + h, HontunTheme.argb(0x30, HontunTheme.textLight()));
        } else if (HontunTheme.modern1()) {
            notched(g, x, y, w, h, HontunTheme.argb(0xFF, HontunTheme.surface2()), HontunTheme.argb(0x40, HontunTheme.overlay0()));
        } else {
            g.fill(x, y, x + w, y + h, 0x1AE6E8EC);
        }
    }

    static int[] rowInset() {
        if (term()) return new int[]{1, 2};
        if (HontunTheme.smog() || HontunTheme.modern2()) return new int[]{3, 6};
        if (HontunTheme.modern1()) return new int[]{0, 0};
        return HontunTheme.hvanilla() ? new int[]{1, 2} : new int[]{2, 4};
    }

    static void listCard(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean hovered) {
        if (term() || !HontunTheme.modern1()) return;
        notched(g, x, y, w, h, HontunTheme.argb(0xFF, hovered ? HontunTheme.surface2() : HontunTheme.surface1()),
                HontunTheme.argb(0x40, HontunTheme.overlay0()));
    }

    static final int NORMAL = 0, ACC = 1, DIM = 2;

    static int pill(GuiGraphicsExtractor g, Component label, int x, int y, int color) {
        return pill(g, label, x, y, tone(color), -1);
    }

    static int pillWidth(Component label) {
        return pillWidth(label, NORMAL, -1);
    }

    private static int tone(int color) {
        if (color == acc()) return ACC;
        return color == dim() ? DIM : NORMAL;
    }

    private static int pillIconW(int icon) {
        if (icon < 0 || icon > CUBE || term()) return 0;
        if (HontunTheme.smog()) return 9;
        int iw = iconW(icon);
        return iw > 0 ? iw + 3 : 0;
    }

    static int pillWidth(Component label, int tone, int icon) {
        if (term()) return w(c("[" + label.getString() + "]"));
        if (HontunTheme.smog()) return 8 + pillIconW(icon) + w(sm(label));
        return (HontunTheme.modern2() ? 8 : 7) + pillIconW(icon) + w(label);
    }

    static int pill(GuiGraphicsExtractor g, Component label, int x, int y, int tone, int icon) {
        int bw = pillWidth(label, tone, icon);
        if (term()) {
            int d = dim();
            Component open = c("[");
            text(g, open, x, y, d);
            text(g, label, x + w(open), y, tone == ACC ? acc() : tone == DIM ? d : TerminalWidgets.fg());
            text(g, c("]"), x + w(c("[" + label.getString())), y, d);
            return bw;
        }
        boolean hasIcon = pillIconW(icon) > 0;
        int lx = x + 4 + pillIconW(icon);
        if (HontunTheme.smog()) {
            int top = y - 1;
            if (tone == ACC) HontunRound.card(g, x, top, bw, 10, 5, 0x16FFFFFF, 0x14FFFFFF);
            else if (tone == DIM) ring(g, x, top, bw, 10, 5, 0x14FFFFFF);
            else HontunRound.fill(g, x, top, bw, 10, 5, 0x0EFFFFFF);
            int col = tone == DIM ? dim() : text();
            if (hasIcon) icon(g, icon, x + 4, top + 2, col, 6);
            text(g, sm(label), lx, y, col);
            return bw;
        }
        int top = y - 2, col;
        if (HontunTheme.modern2()) {
            int base = tone == ACC ? HontunTheme.accent() : HontunTheme.textDim();
            HontunShapes.boxClipped(g, x, top, bw, 12, 2, 2, tone == DIM ? 0 : HontunTheme.argb(0x26, base),
                    HontunTheme.argb(tone == ACC ? 0x90 : tone == DIM ? 0x70 : 0xC0, base));
            col = tone == ACC ? acc() : tone == DIM ? dim() : sub();
        } else if (HontunTheme.modern1()) {
            int fill = tone == ACC ? 0xFF23334B : tone == DIM ? 0 : HontunTheme.argb(0xFF, HontunTheme.surface2());
            notched(g, x, top, bw, 11, fill, HontunTheme.argb(tone == DIM ? 0x60 : 0x40, HontunTheme.overlay0()));
            col = tone == ACC ? acc() : tone == DIM ? dim() : sub();
        } else if (HontunTheme.hvanilla()) {
            framed(g, x, top, bw, 12, tone == DIM ? 0 : tone == ACC ? 0x303E8CFF : 0xFF26272D, tone == ACC ? 0xFF3E8CFF : 0xFF44464E);
            col = tone == ACC ? 0xFF5AC8FF : tone == DIM ? dim() : sub();
        } else {
            if (tone == ACC) {
                framed(g, x, top, bw, 12, 0x29FFFF55, 0xFFAAAA00);
            } else if (tone == DIM) {
                framed(g, x, top, bw, 12, 0, 0xFF555555);
            } else {
                g.fill(x, top, x + bw, top + 12, 0xFF555555);
            }
            col = tone == ACC ? 0xFFFFFF55 : tone == DIM ? 0xFFA0A0A0 : 0xFFE0E0E0;
        }
        if (hasIcon) icon(g, icon, x + 4, y, col);
        text(g, label, lx, y, col);
        return bw;
    }

    private static int[] chipPad() {
        if (term()) return new int[]{6, 6, 6};
        if (HontunTheme.smog()) return new int[]{6, 4, 6};
        if (HontunTheme.modern2()) return new int[]{4, 4, 4};
        return new int[]{4, 4, 3};
    }

    static int chipWire() { return term() ? 12 : 10; }

    static int chipW(Component step, Component range, boolean joined) {
        int[] p = chipPad();
        int sw = step == null ? 0 : w(step);
        return (joined ? chipWire() : 0) + p[0] + (sw > 0 ? sw + p[1] : 0) + (range == null ? 0 : w(range)) + p[2];
    }

    private static Component chipRange(Doc.Span s) {
        return s.count != null && s.maxW > 0 ? clip(s.count, s.maxW) : s.count;
    }

    static int chipW(Doc.Span s) { return chipW(s.text, chipRange(s), s.joined); }

    static void chip(GuiGraphicsExtractor g, Doc.Span s, int x, int y) {
        int wl = s.joined ? chipWire() : 0, cx = x + wl, bw = chipW(s) - wl, top = y - 2;
        boolean last = s.last;
        int stepCol = dim(), rangeCol = last ? acc() : text();
        if (term()) {
            TerminalWidgets.Px px = new TerminalWidgets.Px();
            if (wl > 0) px.hline(x, cx, top + 6, TerminalWidgets.line());
            if (last) px.rect(cx, top, bw, 13, TerminalWidgets.sel());
            px.frame(cx, top, bw, 13, last ? TerminalWidgets.lineF() : TerminalWidgets.line()).submit(g);
            rangeCol = last ? acc() : TerminalWidgets.fg();
        } else if (HontunTheme.smog()) {
            if (wl > 0) g.fill(x, top + 5, cx, top + 6, HontunTheme.argb(0xFF, HontunTheme.overlay1()));
            if (last) HontunRound.card(g, cx, top, bw, 12, 6, 0x16FFFFFF, 0x14FFFFFF);
            else HontunRound.fill(g, cx, top, bw, 12, 6, 0x0EFFFFFF);
        } else if (HontunTheme.modern2()) {
            if (wl > 0) g.fill(x, top + 5, cx, top + 6, HontunTheme.argb(0xFF, HontunTheme.overlay1()));
            int base = last ? HontunTheme.accent() : HontunTheme.textDim();
            HontunShapes.boxClipped(g, cx, top, bw, 12, 2, 2, HontunTheme.argb(0x26, base), HontunTheme.argb(last ? 0x90 : 0xC0, base));
        } else if (HontunTheme.modern1()) {
            if (wl > 0) g.fill(x, top + 5, cx, top + 6, HontunTheme.argb(0xFF, HontunTheme.overlay1()));
            notched(g, cx, top, bw, 11, last ? 0xFF23334B : HontunTheme.argb(0xFF, HontunTheme.surface2()), HontunTheme.argb(0x40, HontunTheme.overlay0()));
            if (last) stepCol = acc();
        } else if (HontunTheme.hvanilla()) {
            if (wl > 0) g.fill(x, top + 5, cx, top + 6, 0xFF5A5C66);
            framed(g, cx, top, bw, 12, last ? 0x303E8CFF : 0xFF26272D, last ? 0xFF3E8CFF : 0xFF44464E);
            rangeCol = last ? 0xFF5AC8FF : text();
        } else {
            if (wl > 0) g.fill(x, top + 6, cx, top + 7, 0xFFA0A0A0);
            if (last) {
                framed(g, cx, top, bw, 12, 0x29FFFF55, 0xFFAAAA00);
            } else {
                g.fill(cx, top, cx + bw, top + 12, 0xFF555555);
            }
            rangeCol = last ? 0xFFFFFF55 : 0xFFFFFFFF;
        }
        int[] p = chipPad();
        int tx = cx + p[0];
        if (s.text != null && w(s.text) > 0) {
            text(g, s.text, tx, y, stepCol);
            tx += w(s.text) + p[1];
        }
        Component range = chipRange(s);
        if (range != null) text(g, range, tx, y, rangeCol);
    }

    private static final String[] DIAMOND = {"..##..", ".####.", "######", "######", ".####.", "..##.."};
    private static final int[][] VA_DOT = {{2, 0, 3, 1}, {1, 1, 5, 1}, {0, 2, 7, 3}, {1, 5, 5, 1}, {2, 6, 3, 1}};
    private static final int[] M1_OCT = {3, 5, 7, 7, 7, 5, 3};

    private static float hair() {
        double gs = Minecraft.getInstance().getWindow().getGuiScale();
        return gs > 0 ? 1f / (float) gs : 1f;
    }

    static int chainPad() { return ServerPages.t6(10, 10, 10, 12, 12, 12); }

    static int[] chainGeo() {
        return new int[]{ServerPages.t6(6, 6, 6, 6, 6, 4), ServerPages.t6(4, 3, 3, 3, 3, 3),
                ServerPages.t6(12, 12, 12, 13, 12, 13), ServerPages.t6(6, 5, 5, 6, 5, 5)};
    }

    static int chainStepDy() { return ServerPages.t6(6, 5, 6, 5, 6, 6); }

    static int[] chainInsets() {
        return new int[]{ServerPages.t6(0, 2, 0, 0, 0, 0), ServerPages.t6(3, 3, 3, 3, 4, 4),
                ServerPages.t6(3, 3, 3, 3, 3, 4), ServerPages.t6(0, 2, 0, 0, 0, 0)};
    }

    static void chainCell(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on) {
        if (w <= 0 || h <= 0) return;
        if (term()) {
            new TerminalWidgets.Px().rect(x, y, w, h, on ? TerminalWidgets.sel() : TerminalWidgets.bg())
                    .frame(x, y, w, h, on ? TerminalWidgets.lineF() : TerminalWidgets.line()).submit(g);
        } else if (HontunTheme.smog()) {
            if (on) HontunRound.card(g, x, y, w, h, 4, HontunTheme.argb(0xFF, HontunTheme.surface1()), 0xDEE6E9EC);
            else HontunRound.card(g, x, y, w, h, 4, 0xF00A0A0C, 0x54555558);
        } else if (HontunTheme.modern2()) {
            if (on) {
                HontunShapes.boxClipped(g, x, y, w, h, 2, 2, HontunTheme.argb(0x26, HontunTheme.accent()), HontunTheme.argb(0x90, HontunTheme.accent()));
            } else {
                HontunShapes.row(g, x, y, w, h, false, false);
            }
        } else if (HontunTheme.modern1()) {
            notched(g, x, y, w, h, on ? 0xFF23334B : HontunTheme.argb(0xFF, HontunTheme.surface1()),
                    on ? 0xB03E8CFF : HontunTheme.argb(0x40, HontunTheme.overlay0()));
        } else if (HontunTheme.hvanilla()) {
            framed(g, x, y, w, h, on ? 0x303E8CFF : 0xFF26272D, on ? 0xFF3E8CFF : 0xFF44464E);
        } else {
            framed(g, x, y, w, h, on ? 0x29FFFF55 : 0xFF555555, on ? 0xFFAAAA00 : 0xFF6F6F6F);
        }
    }

    static int chainText(boolean on) {
        if (term()) return on ? acc() : TerminalWidgets.fg();
        if (HontunTheme.smog()) return on ? text() : sub();
        if (HontunTheme.modern2() || HontunTheme.modern1()) return on ? acc() : sub();
        if (HontunTheme.hvanilla()) return on ? 0xFF5AC8FF : sub();
        return on ? 0xFFFFFF55 : 0xFFE0E0E0;
    }

    static int chainStep(boolean on) {
        if (!on) return dim();
        return HontunTheme.smog() ? text() : acc();
    }

    static int chainIndex(boolean on) {
        return on && HontunTheme.hvanilla() ? acc() : dim();
    }

    private static int chainLine(boolean on) {
        if (HontunTheme.modern1()) return on ? 0xB03E8CFF : HontunTheme.argb(0xFF, HontunTheme.overlay1());
        if (vanilla()) return on ? 0xFFAAAA00 : 0xFFA0A0A0;
        return HontunTheme.argb(0xFF, on ? HontunTheme.accent() : HontunTheme.overlay1());
    }

    static void chainWire(GuiGraphicsExtractor g, int x0, int x1, int y, boolean on) {
        if (x1 <= x0) return;
        if (term()) {
            new TerminalWidgets.Px().hline(x0, x1, y, on ? TerminalWidgets.lineF() : TerminalWidgets.line()).submit(g);
            return;
        }
        g.fill(x0, y, x1, y + 1, chainLine(on));
    }

    static void chainBracket(GuiGraphicsExtractor g, int x, int y, int w, boolean on) {
        if (w <= 1) return;
        if (term()) {
            float u = hair();
            int c = on ? TerminalWidgets.lineF() : TerminalWidgets.line();
            new TerminalWidgets.Px().vline(x, y, y + 4, c).vline(x + w - u, y, y + 4, c).hline(x, x + w, y + 4 - u, c).submit(g);
            return;
        }
        int c = chainLine(on), in = HontunTheme.smog() ? 1 : 0;
        g.fill(x, y, x + 1, y + 3, c);
        g.fill(x + w - 1, y, x + w, y + 3, c);
        g.fill(x + in, y + 3, x + w - in, y + 4, c);
    }

    static int routeDot() { return HontunTheme.hvanilla() && !term() ? 8 : 7; }

    static void routeMark(GuiGraphicsExtractor g, int x, int y, boolean first) {
        if (term()) {
            HontunRound.fill(g, x, y, 7, 7, 4, first ? acc() : dim());
            return;
        }
        int col = first ? acc() : sub();
        if (HontunTheme.smog()) {
            HontunRound.fill(g, x, y, 7, 7, 4, col);
            return;
        }
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (HontunTheme.modern2()) {
            b.fill(x, y, x + 7, y + 7, col);
        } else if (HontunTheme.modern1()) {
            for (int r = 0; r < M1_OCT.length; r++) {
                int o = (7 - M1_OCT[r]) / 2;
                b.fill(x + o, y + r, x + o + M1_OCT[r], y + r + 1, col);
            }
        } else if (HontunTheme.hvanilla()) {
            pix(b, DIAMOND, x + 2, y + 2, 0x60000000);
            pix(b, DIAMOND, x + 1, y + 1, col);
        } else {
            rects(b, VA_DOT, x + 1, y + 1, first ? 0xFF3F3F15 : 0xFF383838);
            rects(b, VA_DOT, x, y, first ? 0xFFFFFF55 : 0xFFE0E0E0);
        }
        b.flush();
    }

    static int routeGap() { return term() ? 6 : 5; }

    static void routeWire(GuiGraphicsExtractor g, int x0, int x1, int y) {
        if (x1 <= x0) return;
        if (term()) {
            new TerminalWidgets.Px().hline(x0, x1, y, TerminalWidgets.line()).submit(g);
        } else if (HontunTheme.hvanilla()) {
            g.fill(x0 + 1, y + 1, x1 + 1, y + 2, 0x60000000);
            g.fill(x0, y, x1, y + 1, 0xFF5A5C66);
        } else if (vanilla()) {
            g.fill(x0, y, x1, y + 1, 0xFFA0A0A0);
        } else {
            g.fill(x0, y, x1, y + 1, HontunTheme.argb(0xFF, HontunTheme.overlay1()));
        }
    }

    private static final Identifier TAB_SPR = Identifier.withDefaultNamespace("widget/tab");
    private static final Identifier TAB_SEL = Identifier.withDefaultNamespace("widget/tab_selected");
    private static final Identifier TAB_HI = Identifier.withDefaultNamespace("widget/tab_highlighted");
    private static final Identifier TAB_SEL_HI = Identifier.withDefaultNamespace("widget/tab_selected_highlighted");
    private static final Identifier BOX = Identifier.withDefaultNamespace("widget/checkbox");
    private static final Identifier BOX_SEL = Identifier.withDefaultNamespace("widget/checkbox_selected");
    private static final Identifier BOX_HI = Identifier.withDefaultNamespace("widget/checkbox_highlighted");
    private static final Identifier BOX_SEL_HI = Identifier.withDefaultNamespace("widget/checkbox_selected_highlighted");

    private static int tabGapIn() { return term() ? 6 : 4; }

    static int tabPad() { return ServerPages.t6(7, 5, 2, 5, 8, 6); }

    static int tabContentW(Component label, int icon, Component count) {
        int ig = tabGapIn(), iw = iconW(icon);
        return (iw > 0 ? iw + ig : 0) + w(label) + (count != null ? ig + w(count) : 0);
    }

    static int tabW(Doc.Span s) {
        if (s.sw > 0) return s.sw;
        return tabContentW(s.text, s.icon, s.count) + 2 * tabPad();
    }

    static int toggleW(Component label, int icon, Component count) {
        int c = tabContentW(label, icon, count);
        if (term()) return w(c("[x]")) + 6 + c;
        if (HontunTheme.smog()) return c + 16;
        if (HontunTheme.modern2()) return c + 13;
        if (HontunTheme.modern1()) return c + 16;
        if (HontunTheme.hvanilla()) return c + 10;
        return 24 + c;
    }

    static int toggleW(Doc.Span s) { return toggleW(s.text, s.icon, s.count); }

    static int pickW(Component label, Component count) {
        return vanilla() ? tabContentW(label, -1, count) + 12 : toggleW(label, -1, count);
    }

    static int pickH() {
        if (term()) return 13;
        return HontunTheme.modern2() ? 18 : 16;
    }

    static void pick(GuiGraphicsExtractor g, Doc.Span s, int x, int y, boolean hover) {
        if (!vanilla()) {
            toggle(g, s, x, y, hover);
            return;
        }
        int w = pickW(s.text, s.count);
        if (s.sel) HontunCards.box(g, x, y, w, 16, 0xFF000000, 0xFFFFFFFF);
        else g.blitSprite(RenderPipelines.GUI_TEXTURED, hover ? BTN_HI : BTN, x, y, w, 16);
        tabContent(g, s, x + 6, y + 4, 0, 0xFFFFFFFF, sub());
    }

    private static void tabContent(GuiGraphicsExtractor g, Doc.Span s, int x, int y, int iconCol, int col, int countCol) {
        int ig = tabGapIn(), iw = iconW(s.icon);
        if (iw > 0) {
            icon(g, s.icon, x, y, iconCol);
            x += iw + ig;
        }
        text(g, s.text, x, y, col);
        if (s.count != null) text(g, s.count, x + w(s.text) + ig, y, countCol);
    }

    private static void hgrad(GuiGraphicsExtractor g, int x, int y, int w, int from, int to) {
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        for (int i = 0; i < w; i++) b.fill(x + i, y, x + i + 1, y + 1, mix(from, to, w > 1 ? i / (float) (w - 1) : 0f));
        b.flush();
    }

    private static void m2Button(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean sel) {
        int cut = Math.min(5, Math.min(w, h) / 3);
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (sel) HontunShapes.glow(b, x, y, w, h, cut, HontunTheme.accent(), 2, 0x30);
        HontunShapes.fillClipped(b, x, y, w, h, cut, cut, HontunTheme.argb(sel ? 0xE8 : 0x60, sel ? HontunTheme.surface1() : HontunTheme.surface0()));
        HontunShapes.outlineClipped(b, x, y, w, h, cut, cut, HontunTheme.argb(sel ? 0xFF : 0x40, sel ? HontunTheme.accent() : HontunTheme.accentLo()));
        if (w > cut + 4) b.fill(x + 2, y + h - 2, x + w - cut - 1, y + h - 1, HontunTheme.argb(sel ? 0xFF : 0x30, HontunTheme.accent()));
        b.flush();
    }

    private static void m1Button(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean sel) {
        if (w <= 2 || h <= 4) return;
        int side = sel ? 0x4A1B3B6E : 0x3016181C;
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        b.fill(x, y + 1, x + 1, y + h - 1, side);
        b.fill(x + w - 1, y + 1, x + w, y + h - 1, side);
        b.gradient(x + 1, y, x + w - 1, y + h, sel ? HontunTheme.argb(0x6A, HontunTheme.accentLo()) : 0x301F2126, side);
        b.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, HontunTheme.argb(sel ? 0xC0 : 0x40, HontunTheme.accent()));
        b.fill(x + 1, y + h - 1, x + w - 1, y + h, HontunTheme.argb(sel ? 0xFF : 0x40, HontunTheme.accentHi()));
        if (sel) {
            b.gradient(x + 2, y + 3, x + 4, y + h - 4, HontunTheme.argb(0xFF, HontunTheme.accentHi()), HontunTheme.argb(0xFF, HontunTheme.accentLo()));
            int edge = HontunTheme.argb(0xB0, HontunTheme.accent());
            b.fill(x + 1, y, x + w - 1, y + 1, edge);
            b.fill(x, y + 1, x + 1, y + h - 1, edge);
            b.fill(x + w - 1, y + 1, x + w, y + h - 1, edge);
        } else {
            b.fill(x + 1, y, x + w - 1, y + 1, 0x2E646670);
        }
        b.flush();
    }

    static void tabGroup(GuiGraphicsExtractor g, int x, int y, int w, int right) {
        if (w <= 0 || term()) return;
        if (HontunTheme.smog()) {
            HontunRound.fill(g, x, y, w, 16, 8, 0xE00A0A0C);
        } else if (HontunTheme.modern2()) {
            HontunShapes.boxClipped(g, x, y, w, 18, 4, 4, HontunTheme.argb(0xF0, HontunTheme.crust()), HontunTheme.argb(0x70, HontunTheme.overlay0()));
        } else if (vanilla()) {
            sep(g, x + w, y + 22, right - x - w);
        }
    }

    static void tab(GuiGraphicsExtractor g, Doc.Span s, int x, int y, boolean hover) {
        int w = tabW(s), cx = x + tabPad(), ty, col, cc = dim();
        boolean on = s.sel;
        if (term()) {
            if (on) g.fill(x, y, x + w, y + 13, TerminalWidgets.fill());
            col = on ? TerminalWidgets.ink() : hover ? acc() : TerminalWidgets.fg();
            if (on) cc = TerminalWidgets.ink();
            ty = y + 2;
        } else if (HontunTheme.smog()) {
            if (on) HontunRound.card(g, x, y + 2, w, 12, 6, 0x16FFFFFF, 0x14FFFFFF);
            col = on ? text() : hover ? sub() : dim();
            ty = y + 4;
        } else if (HontunTheme.modern2()) {
            if (on) m2Button(g, x, y + 3, w, 12, true);
            col = on ? acc() : hover ? text() : sub();
            ty = y + 5;
        } else if (HontunTheme.modern1()) {
            if (on) hgrad(g, x + 1, y + 14, w - 2, accLo(), acc());
            col = on || hover ? text() : sub();
            ty = y + 4;
        } else if (HontunTheme.hvanilla()) {
            framed(g, x, y, w, 16, on ? 0xCC2E63B8 : 0x9926272D, on ? acc() : 0xAA3E8CFF);
            col = on || hover ? text() : sub();
            ty = y + 4;
        } else {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, on ? hover ? TAB_SEL_HI : TAB_SEL : hover ? TAB_HI : TAB_SPR, x, y, w, 24);
            int cw = tabContentW(s.text, s.icon, s.count);
            if (on) {
                g.fill(x + 2, y + 2, x + w - 2, y + 24, 0x40000000);
                int uw = Math.min(cw, w - 4), ux = x + (w - uw) / 2;
                g.fill(ux, y + 22, ux + uw, y + 23, 0xFFFFFFFF);
            }
            cx = x + (w - cw) / 2;
            col = text();
            ty = y + (on ? 8 : 10);
        }
        tabContent(g, s, cx, ty, s.color, col, cc);
    }

    static void toggle(GuiGraphicsExtractor g, Doc.Span s, int x, int y, boolean hover) {
        int w = toggleW(s), cx, ty, ic, col, cc = dim();
        boolean on = s.sel;
        if (term()) {
            int d = dim();
            Component open = c("[");
            text(g, open, x, y + 2, d);
            if (on) text(g, c("x"), x + w(open), y + 2, acc());
            text(g, c("]"), x + w(c("[x")), y + 2, d);
            cx = x + w(c("[x]")) + 6;
            ty = y + 2;
            ic = acc();
            col = hover ? acc() : TerminalWidgets.fg();
        } else if (HontunTheme.smog()) {
            if (on) HontunRound.card(g, x, y, w, 16, 8, 0x16FFFFFF, 0x14FFFFFF);
            else ring(g, x, y, w, 16, 8, 0x14FFFFFF);
            cx = x + 8;
            ty = y + 4;
            col = on ? text() : hover ? sub() : dim();
            ic = col;
        } else if (HontunTheme.modern2()) {
            m2Button(g, x, y + 1, w, 16, on);
            cx = x + 6;
            ty = y + 5;
            col = on ? acc() : hover ? text() : sub();
            ic = on ? acc() : dim();
        } else if (HontunTheme.modern1()) {
            m1Button(g, x, y, w, 16, on);
            cx = x + 8;
            ty = y + 4;
            col = on ? acc() : hover ? text() : 0xFFA0A0A0;
            ic = on ? acc() : dim();
            if (on) cc = acc();
        } else if (HontunTheme.hvanilla()) {
            framed(g, x, y, w, 16, on ? 0xA82E63B8 : 0x9926272D, on ? acc() : 0xAA3E8CFF);
            if (on) framed(g, x + 1, y + 1, w - 2, 14, 0, 0x903E8CFF);
            cx = x + 5;
            ty = y + 4;
            col = on || hover ? text() : sub();
            ic = on ? acc() : dim();
            if (on) cc = sub();
        } else {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, on ? hover ? BOX_SEL_HI : BOX_SEL : hover ? BOX_HI : BOX, x, y + 1, 20, 20);
            cx = x + 24;
            ty = y + 7;
            col = sub();
            ic = sub();
        }
        tabContent(g, s, cx, ty, ic, col, cc);
    }

    private static final Identifier BTN = Identifier.withDefaultNamespace("widget/button");
    private static final Identifier BTN_HI = Identifier.withDefaultNamespace("widget/button_highlighted");
    private static final Identifier BTN_OFF = Identifier.withDefaultNamespace("widget/button_disabled");
    private static final Identifier SLIDER = Identifier.withDefaultNamespace("widget/slider");
    private static final Identifier SLIDER_HI = Identifier.withDefaultNamespace("widget/slider_highlighted");
    private static final Identifier KNOB = Identifier.withDefaultNamespace("widget/slider_handle");
    private static final Identifier KNOB_HI = Identifier.withDefaultNamespace("widget/slider_handle_highlighted");
    private static final String[] TICK = {"......#", ".....##", "#...##.", "##.##..", ".###..."};
    private static final String[] RING = {"..###..", ".#...#.", "#.....#", "#.....#", "#.....#", ".#...#.", "..###.."};
    private static final String[] DIAMOND_O = {"..##..", ".#..#.", "#....#", "#....#", ".#..#.", "..##.."};

    private static int onAccent(int rgb) {
        int r = (rgb >> 16) & 0xFF, gg = (rgb >> 8) & 0xFF, b = rgb & 0xFF;
        return r * 299 + gg * 587 + b * 114 > 150_000 ? HontunTheme.argb(0xFF, HontunTheme.crust()) : 0xFFFFFFFF;
    }

    static int checkW() {
        if (term()) return w(c("[x]"));
        return ServerPages.t6(22, 12, 12, 12, 17, 0);
    }

    static int checkH() {
        if (term()) return 10;
        return ServerPages.t6(12, 12, 12, 12, 17, 10);
    }

    static void check(GuiGraphicsExtractor g, Doc.Span s, int x, int y, boolean hover, boolean press) {
        boolean on = s.sel, off = s.off;
        if (term()) {
            int w = checkW();
            if (!off && (press || hover)) g.fill(x - 2, y - 1, x + w + 2, y + 10, press ? TerminalWidgets.sel() : TerminalWidgets.hl());
            int br = off ? TerminalWidgets.faint() : TerminalWidgets.dim();
            Component open = c("[");
            text(g, open, x, y + 1, br);
            if (on) text(g, c("x"), x + w(open), y + 1, off ? TerminalWidgets.faint() : TerminalWidgets.acc());
            text(g, c("]"), x + w(c("[x")), y + 1, br);
            return;
        }
        if (vanilla()) {
            Identifier spr = on ? hover ? BOX_SEL_HI : BOX_SEL : hover ? BOX_HI : BOX;
            g.blitSprite(RenderPipelines.GUI_TEXTURED, spr, x, y, 17, 17, off ? 0x80FFFFFF : 0xFFFFFFFF);
            return;
        }
        if (HontunTheme.smog()) {
            int w = 22, h = 12;
            int track = off ? 0x0EFFFFFF : on ? HontunTheme.argb(0xFF, hover ? HontunTheme.accentHi() : HontunTheme.accent())
                    : hover ? 0x2EFFFFFF : 0x1CFFFFFF;
            HontunRound.fill(g, x, y, w, h, 6, track);
            if (!on) ring(g, x, y, w, h, 6, off ? 0x0AFFFFFF : 0x14FFFFFF);
            int kw = 8 + (press && !off ? 2 : 0);
            int kx = on ? x + w - 2 - kw : x + 2;
            int knob = off ? HontunTheme.argb(0x80, HontunTheme.overlay1()) : on ? HontunTheme.argb(0xFF, HontunTheme.base())
                    : HontunTheme.argb(0xFF, hover ? HontunTheme.textLight() : HontunTheme.subtext1());
            HontunRound.fill(g, kx, y + 2, kw, 8, 4, knob);
            return;
        }
        int sz = 12;
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (HontunTheme.modern2()) {
            if (hover && !press && !off) HontunShapes.glow(b, x, y, sz, sz, 3, HontunTheme.accent(), 1, 0x30);
            if (on) {
                int fill = off ? HontunTheme.overlay0() : press ? HontunTheme.accentLo() : hover ? HontunTheme.accentHi() : HontunTheme.accent();
                HontunShapes.fillClipped(b, x, y, sz, sz, 3, 3, HontunTheme.argb(off ? 0x90 : 0xFF, fill));
                HontunShapes.outlineClipped(b, x, y, sz, sz, 3, 3, HontunTheme.argb(off ? 0x60 : 0xFF, HontunTheme.accentHi()));
                pix(b, TICK, x + 3, y + 4, off ? HontunTheme.argb(0xFF, HontunTheme.textDim()) : onAccent(fill));
            } else {
                HontunShapes.fillClipped(b, x, y, sz, sz, 3, 3, HontunTheme.argb(off ? 0x60 : 0xF0, press ? HontunTheme.surface2() : HontunTheme.crust()));
                HontunShapes.outlineClipped(b, x, y, sz, sz, 3, 3, off ? HontunTheme.argb(0x50, HontunTheme.overlay0())
                        : hover ? HontunTheme.argb(0xFF, HontunTheme.accentLo()) : HontunTheme.argb(0x90, HontunTheme.overlay0()));
            }
            b.flush();
            return;
        }
        if (HontunTheme.modern1()) {
            if (on) {
                int top = off ? HontunTheme.overlay0() : press ? HontunTheme.accentLo() : hover ? HontunTheme.accentHi() : HontunTheme.accent();
                int bot = off ? HontunTheme.overlay0() : press ? HontunTheme.accentLo() : hover ? HontunTheme.accent()
                        : mix(0xFF000000 | HontunTheme.accent(), 0xFF000000 | HontunTheme.accentLo(), 0.35f);
                int a = off ? 0x90 : 0xFF;
                b.gradient(x + 1, y, x + sz - 1, y + sz, HontunTheme.argb(a, top), HontunTheme.argb(a, bot));
                b.gradient(x, y + 1, x + 1, y + sz - 1, HontunTheme.argb(a, top), HontunTheme.argb(a, bot));
                b.gradient(x + sz - 1, y + 1, x + sz, y + sz - 1, HontunTheme.argb(a, top), HontunTheme.argb(a, bot));
                pix(b, TICK, x + 3, y + 4, off ? HontunTheme.argb(0xFF, HontunTheme.textDim()) : onAccent(top));
            } else {
                int fill = off ? HontunTheme.surface0() : press ? HontunTheme.surface2() : hover ? HontunTheme.surface1() : HontunTheme.surface0();
                notched(b, x, y, sz, sz, HontunTheme.argb(off ? 0x80 : 0xFF, fill), off ? HontunTheme.argb(0x40, HontunTheme.overlay0())
                        : hover ? HontunTheme.argb(0xFF, HontunTheme.accentHi()) : HontunTheme.argb(0xB0, HontunTheme.overlay1()));
            }
            b.flush();
            return;
        }
        if (on) {
            int fill = off ? HontunTheme.overlay0() : hover ? HontunTheme.lighten(HontunTheme.accent(), 1.12f) : HontunTheme.accent();
            b.fill(x, y, x + sz, y + sz, HontunTheme.argb(0xFF, fill));
            int lt = HontunTheme.argb(0xFF, off ? HontunTheme.overlay1() : HontunTheme.accentHi());
            int dk = HontunTheme.argb(0xFF, HontunTheme.darken(off ? HontunTheme.overlay0() : HontunTheme.accent(), 0.55f));
            if (press) HontunCards.bevel(b, x, y, sz, sz, dk, lt);
            else HontunCards.bevel(b, x, y, sz, sz, lt, dk);
            int dy = press ? 1 : 0;
            if (!off) pix(b, TICK, x + 3, y + 4 + dy, 0x60000000);
            pix(b, TICK, x + 2, y + 3 + dy, off ? HontunTheme.argb(0xFF, HontunTheme.textDim()) : 0xFFFFFFFF);
        } else {
            b.fill(x, y, x + sz, y + sz, HontunTheme.argb(0xFF, off ? HontunTheme.surface0() : HontunTheme.crust()));
            b.fill(x + 1, y + 1, x + sz - 1, y + 2, 0xFF050506);
            b.fill(x + 1, y + 2, x + 2, y + sz - 1, 0xFF050506);
            HontunCards.frame(b, x, y, sz, sz, off ? HontunTheme.argb(0xFF, HontunTheme.overlay0())
                    : hover || press ? HontunTheme.argb(0xFF, HontunTheme.accentHi()) : HontunTheme.argb(0xFF, HontunTheme.overlay1()));
        }
        b.flush();
    }

    private static int choicePad() { return ServerPages.t6(8, 8, 8, 7, 8, 0); }

    private static int choiceGap() { return ServerPages.t6(0, 2, 4, 2, 2, 6); }

    private static int choiceInset() { return ServerPages.t6(2, 2, 0, 0, 0, 0); }

    static int choiceH() { return ServerPages.t6(16, 16, 16, 16, 20, 13); }

    static int choiceSegW(Component label) {
        if (term()) return w(c("[" + label.getString() + "]"));
        return w(label) + 2 * choicePad();
    }

    static int choiceW(Doc.Span s) {
        if (s.opts == null || s.opts.length == 0) return 0;
        int x = 0;
        for (int i = 0; i < s.opts.length; i++) {
            x += choiceSegW(s.opts[i]);
            if (i < s.opts.length - 1) x += choiceGap();
        }
        return x + 2 * choiceInset();
    }

    static int choiceAt(Doc.Span s, int mx) {
        if (s.opts == null) return -1;
        int x = s.ax + choiceInset();
        for (int i = 0; i < s.opts.length; i++) {
            int sw = choiceSegW(s.opts[i]);
            int gap = i < s.opts.length - 1 ? choiceGap() : 0;
            if (mx >= x - gap / 2 && mx < x + sw + (gap + 1) / 2) return i;
            x += sw + gap;
        }
        return -1;
    }

    static void choice(GuiGraphicsExtractor g, Doc.Span s, int x, int y, int mx, boolean press) {
        if (s.opts == null) return;
        int h = choiceH(), tw = choiceW(s), in = choiceInset(), hot = s.off || mx < 0 ? -1 : choiceAt(s, mx);
        if (HontunTheme.smog()) {
            HontunRound.fill(g, x, y, tw, h, 8, s.off ? 0x900A0A0C : 0xE00A0A0C);
        } else if (HontunTheme.modern2()) {
            HontunShapes.boxClipped(g, x, y, tw, h, 4, 4, HontunTheme.argb(s.off ? 0x80 : 0xF0, HontunTheme.crust()), HontunTheme.argb(s.off ? 0x40 : 0x70, HontunTheme.overlay0()));
        }
        int sx = x + in;
        for (int i = 0; i < s.opts.length; i++) {
            Component label = s.opts[i];
            int sw = choiceSegW(label);
            boolean sel = i == s.level, hov = i == hot, down = hov && press, mute = sel && s.off;
            int col;
            if (term()) {
                if (sel) g.fill(sx, y, sx + sw, y + h, s.off ? TerminalWidgets.dim() : TerminalWidgets.fill());
                else if (down) g.fill(sx, y, sx + sw, y + h, TerminalWidgets.sel());
                else if (hov) g.fill(sx, y, sx + sw, y + h, TerminalWidgets.hl());
                int br = sel ? TerminalWidgets.ink() : s.off ? TerminalWidgets.faint() : TerminalWidgets.dim();
                col = sel ? TerminalWidgets.ink() : s.off ? TerminalWidgets.faint() : hov ? TerminalWidgets.acc() : TerminalWidgets.fg();
                Component open = c("[");
                text(g, open, sx, y + 2, br);
                text(g, label, sx + w(open), y + 2, col);
                text(g, c("]"), sx + w(c("[" + label.getString())), y + 2, br);
                sx += sw + choiceGap();
                continue;
            }
            int ty;
            if (HontunTheme.smog()) {
                if (mute) HontunRound.fill(g, sx, y + 2, sw, h - 4, 6, 0x0EFFFFFF);
                else if (sel) HontunRound.card(g, sx, y + 2, sw, h - 4, 6, hov ? 0x22FFFFFF : 0x16FFFFFF, 0x14FFFFFF);
                else if (hov) HontunRound.fill(g, sx, y + 2, sw, h - 4, 6, down ? 0x16FFFFFF : 0x0CFFFFFF);
                col = s.off ? dim() : sel || hov ? text() : sub();
                ty = y + 4;
            } else if (HontunTheme.modern2()) {
                if (sel) m2Button(g, sx, y + 2, sw, h - 4, !mute);
                else if (down) m2Button(g, sx, y + 2, sw, h - 4, false);
                else if (hov) HontunShapes.row(g, sx, y + 2, sw, h - 4, false, true);
                col = s.off ? dim() : sel ? acc() : hov ? text() : sub();
                ty = y + 4;
            } else if (HontunTheme.modern1()) {
                m1Button(g, sx, y, sw, h, (sel && !mute) || down);
                if (hov && !sel && !down) g.fill(sx + 1, y + 1, sx + sw - 1, y + h - 2, 0x10FFFFFF);
                col = s.off ? dim() : sel ? acc() : hov ? text() : sub();
                ty = y + 4;
            } else if (HontunTheme.hvanilla()) {
                framed(g, sx, y, sw, h, mute ? 0x99303238 : s.off ? 0x6026272D : sel ? 0xCC2E63B8 : down ? 0xCC1F4F99 : hov ? 0xCC33353D : 0x9926272D,
                        mute ? 0xFF5A5C66 : s.off ? 0x60444650 : sel ? acc() : hov ? 0xFF5AC8FF : 0xAA3E8CFF);
                col = s.off ? dim() : sel || hov ? text() : sub();
                ty = y + 4;
            } else {
                if (sel) {
                    HontunCards.box(g, sx, y, sw, h, 0xFF000000, s.off ? 0xFF808080 : 0xFFFFFFFF);
                } else {
                    g.blitSprite(RenderPipelines.GUI_TEXTURED, s.off ? BTN_OFF : hov ? BTN_HI : BTN, sx, y, sw, h);
                }
                col = s.off ? 0xFFA0A0A0 : 0xFFFFFFFF;
                ty = y + (h - 8) / 2;
            }
            text(g, label, sx + (sw - w(label)) / 2, ty, col);
            sx += sw + choiceGap();
        }
    }

    static int sliderH() { return ServerPages.t6(16, 16, 16, 20, 20, 16); }

    static void slider(GuiGraphicsExtractor g, Doc.Span s, int x, int y, boolean hot, boolean press) {
        int w = s.sw, h = sliderH();
        if (w <= 8) return;
        boolean active = !s.off;
        int kx = x + (int) Math.round(s.frac * (w - 8));
        int col;
        if (vanilla()) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, hot ? SLIDER_HI : SLIDER, x, y, w, h, active ? 0xFFFFFFFF : 0x80FFFFFF);
            g.blitSprite(RenderPipelines.GUI_TEXTURED, hot ? KNOB_HI : KNOB, kx, y, 8, h, active ? 0xFFFFFFFF : 0x80FFFFFF);
            col = active ? 0xFFFFFFFF : 0xFFA0A0A0;
        } else {
            HontunSliders.track(g, x, y, w, h, kx + 4, active, hot, press, 0xFF);
            HontunSliders.knob(g, kx, y, 8, h, active, hot, 0xFF);
            col = term() ? !active ? TerminalWidgets.faint() : hot ? TerminalWidgets.acc() : TerminalWidgets.fg() : active ? text() : dim();
        }
        Component label = s.text;
        int ty = term() ? y + (h - 8) / 2 - 1 : y + (h - 8) / 2;
        text(g, label, x + (w - w(label)) / 2, ty, col);
    }

    static int radioW() {
        if (term()) return w(c("(*)"));
        return ServerPages.t6(7, 8, 8, 6, 7, 0);
    }

    static int radioH() {
        if (term()) return 9;
        return ServerPages.t6(7, 8, 8, 6, 7, 9);
    }

    static void radio(GuiGraphicsExtractor g, Doc.Span s, int x, int y, boolean hover) {
        boolean on = s.sel;
        if (term()) {
            int br = TerminalWidgets.dim();
            Component open = c("(");
            text(g, open, x, y, br);
            if (on) text(g, c("*"), x + w(open), y, TerminalWidgets.acc());
            text(g, c(")"), x + w(c("(*")), y, br);
            return;
        }
        if (HontunTheme.smog()) {
            float cx = x + 3.5f, cy = y + 3.5f;
            HontunRound.ring(g, cx, cy, 3.3f, 1f, on ? HontunTheme.argb(0xFF, HontunTheme.accent()) : hover ? 0x70FFFFFF : 0x40FFFFFF);
            if (on) HontunRound.dot(g, cx, cy, 1.6f, HontunTheme.argb(0xFF, HontunTheme.textLight()));
            return;
        }
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        if (HontunTheme.modern2()) {
            HontunShapes.fillClipped(b, x, y, 8, 8, 2, 2, HontunTheme.argb(0xF0, HontunTheme.crust()));
            HontunShapes.outlineClipped(b, x, y, 8, 8, 2, 2, on ? HontunTheme.argb(0xFF, HontunTheme.accent())
                    : hover ? HontunTheme.argb(0xFF, HontunTheme.accentLo()) : HontunTheme.argb(0x90, HontunTheme.overlay0()));
            if (on) b.fill(x + 2, y + 2, x + 6, y + 6, acc());
        } else if (HontunTheme.modern1()) {
            notched(b, x, y, 8, 8, HontunTheme.argb(0xFF, HontunTheme.surface0()), on ? HontunTheme.argb(0xFF, HontunTheme.accent())
                    : hover ? HontunTheme.argb(0xFF, HontunTheme.accentHi()) : HontunTheme.argb(0xB0, HontunTheme.overlay1()));
            if (on) b.fill(x + 2, y + 2, x + 6, y + 6, acc());
        } else if (HontunTheme.hvanilla()) {
            pix(b, on ? DIAMOND : DIAMOND_O, x + 1, y + 1, 0x60000000);
            pix(b, on ? DIAMOND : DIAMOND_O, x, y, on ? acc() : hover ? 0xFFC2C5CC : 0xFF7A7D86);
        } else {
            pix(b, RING, x + 1, y + 1, 0xFF3F3F3F);
            pix(b, RING, x, y, on ? 0xFFFFFFFF : hover ? 0xFFE0E0E0 : 0xFFA0A0A0);
            if (on) {
                b.fill(x + 3, y + 3, x + 6, y + 6, 0xFF3F3F3F);
                b.fill(x + 2, y + 2, x + 5, y + 5, 0xFFFFFFFF);
            }
        }
        b.flush();
    }

    static void swatch(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        if (HontunTheme.smog()) {
            HontunRound.fill(g, x, y, w, h, Math.min(w, h) / 2, color);
            return;
        }
        if (HontunTheme.hvanilla()) g.fill(x + 1, y + 1, x + w + 1, y + h + 1, 0x60000000);
        g.fill(x, y, x + w, y + h, color);
    }

    static void weightSeg(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
        if (w <= 0 || h <= 0) return;
        if (term()) {
            HontunShapes.Batch b = new HontunShapes.Batch(g);
            for (int cx = x; cx < x + w; cx += 6) b.fill(cx, y, Math.min(cx + 5, x + w), y + h, color);
            b.flush();
        } else if (HontunTheme.smog()) {
            HontunRound.fill(g, x, y, w, h, 2, color);
        } else {
            g.fill(x, y, x + w, y + h, color);
        }
    }

    private static final Identifier SCROLLER_BG = Identifier.withDefaultNamespace("widget/scroller_background");
    private static final Identifier SCROLLER = Identifier.withDefaultNamespace("widget/scroller");

    static int scrollbarW() {
        if (term()) return 2;
        return HontunTheme.smog() ? 3 : 6;
    }

    static void scrollbar(GuiGraphicsExtractor g, int x, int top, int bot, int thumbTop, int thumbH) {
        if (bot <= top) return;
        if (term()) {
            TerminalWidgets.scrollbar(g, x, top, bot, 2, thumbTop, thumbH);
        } else if (vanilla()) {
            g.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER_BG, x, top, 6, bot - top);
            if (thumbH > 0) g.blitSprite(RenderPipelines.GUI_TEXTURED, SCROLLER, x, thumbTop, 6, thumbH);
        } else if (HontunTheme.hvanilla()) {
            g.fill(x, top, x + 6, bot, 0xFF000000);
            if (thumbH > 0) {
                g.fill(x, thumbTop, x + 6, thumbTop + thumbH, 0xFF808080);
                g.fill(x, thumbTop, x + 5, thumbTop + thumbH - 1, 0xFFC0C0C0);
            }
        } else {
            HontunShapes.scrollbar(g, x, top, bot, scrollbarW(), thumbTop, thumbH);
        }
    }

    private static int[] tipSpec() {
        if (term()) return new int[]{6, 6, 6, 6, 2, 9, 11, 0, 330};
        if (HontunTheme.smog()) return new int[]{5, 7, 7, 6, 3, 8, 11, 0, 280};
        if (HontunTheme.modern2()) return new int[]{2, 4, 4, 2, 2, 10, 10, 0, 270};
        return new int[]{3, 4, 4, 3, 0, 10, 10, 2, 280};
    }

    static int tipRowH() { return tipSpec()[5]; }

    static int tipMax() {
        int[] s = tipSpec();
        return s[8] - s[1] - s[2];
    }

    public static int fade(int color, float a) {
        int al = Math.round(((color >>> 24) & 0xFF) * Math.max(0f, Math.min(1f, a)));
        return (al << 24) | (color & 0xFFFFFF);
    }

    static void toast(GuiGraphicsExtractor g, Component label, int cx, int y, float a) {
        if (a <= 0.04f) return;
        int tw = w(label), w = 8 + 4 + tw + 12, h = 14, x = cx - w / 2;
        int ok = green();
        if (term()) {
            TerminalWidgets.ensure();
            g.fill(x, y, x + w, y + h, fade(TerminalWidgets.o(TerminalPalette.bar), a));
            g.fill(x, y, x + 1, y + h, fade(ok, a));
        } else if (HontunTheme.smog()) {
            HontunRound.fill(g, x, y, w, h, 4, fade(0xFA0A0A0C, a));
        } else if (HontunTheme.modern2()) {
            HontunShapes.boxClipped(g, x, y, w, h, 2, 2, fade(HontunTheme.argb(0xF4, HontunTheme.crust()), a), fade(ok, a * 0.7f));
        } else {
            framed(g, x, y, w, h, fade(HontunTheme.argb(0xEC, HontunTheme.crust()), a), fade(ok, a * 0.6f));
        }
        int col = fade(ok, a);
        icon(g, CHECK, x + 6, y + 3, col);
        text(g, label, x + 18, y + 3, col);
    }

    public static void hint(GuiGraphicsExtractor g, int mx, int my, int right, int bottom, String head, String... rest) {
        int max = Math.max(60, Math.min(320, right - 40));
        Doc.Tip t = new Doc.Tip();
        t.line().text(0, head, acc(), max);
        for (String s : rest) t.line().text(0, s, dim(), max);
        tooltip(g, t, mx, my, 4, 4, right - 4, bottom - 4);
    }

    static void tooltip(GuiGraphicsExtractor g, Doc.Tip tip, int mx, int my, int left, int top, int right, int bottom) {
        if (tip == null || tip.rows.isEmpty()) return;
        int[] s = tipSpec();
        int padT = s[0], padL = s[1], padR = s[2], padB = s[3], gap = s[4], paraH = s[6], extra = s[7];
        int pads = padL + padR;
        int natural = 0, lineMax = 0;
        for (Doc.Item it : tip.rows) {
            if (it instanceof Doc.Line l) {
                int e = l.extent();
                lineMax = Math.max(lineMax, e);
                natural = Math.max(natural, e);
            } else if (it instanceof Doc.Para p) {
                natural = Math.max(natural, p.natural());
            }
        }
        int cw = tip.width > 0 ? Math.max(tip.width - pads, lineMax) : Math.max(Math.min(natural, s[8] - pads), lineMax);
        int cy = 0;
        for (int i = 0; i < tip.rows.size(); i++) {
            Doc.Item it = tip.rows.get(i);
            if (i > 0) cy += gap + (i == 1 ? extra : 0);
            if (it instanceof Doc.Para p) {
                p.lh = paraH;
                p.pad = 0;
                p.top = (paraH - 8) / 2;
            }
            it.x = 0;
            it.w = cw;
            it.measure(cw);
            it.y = cy;
            cy += it.h;
        }
        int w = cw + pads, h = cy + padT + padB;
        int x = mx + (HontunTheme.smog() ? 6 : 12), y = my + 12;
        if (x + w > right) x = right - w;
        if (x < left) x = left;
        if (y + h > bottom) y = my - (HontunTheme.modern2() ? 16 : 4) - h;
        if (y < top) y = top;
        tipFrame(g, x, y, w, h);
        for (Doc.Item it : tip.rows) it.draw(g, x + padL, y + padT, -1, -1);
    }

    public static void tipFrame(GuiGraphicsExtractor g, int x, int y, int w, int h) {
        if (term()) {
            TerminalWidgets.ensure();
            new TerminalWidgets.Px().rect(x, y, w, h, TerminalWidgets.o(TerminalPalette.bar)).frame(x, y, w, h, TerminalWidgets.line()).submit(g);
        } else if (HontunTheme.smog()) {
            HontunRound.fill(g, x, y, w, h, 5, 0xFA0A0A0C);
            int[] ys = {y, y + Math.round(h / 3f), y + Math.round(h * 2 / 3f), y + h};
            int[] cols = {0x20FFFFFF, 0x19FFFFFF, 0x12FFFFFF};
            for (int i = 0; i < 3; i++) {
                if (ys[i + 1] <= ys[i]) continue;
                g.enableScissor(x, ys[i], x + w, ys[i + 1]);
                ring(g, x, y, w, h, 5, cols[i]);
                g.disableScissor();
            }
        } else if (HontunTheme.modern2()) {
            HontunShapes.Batch b = new HontunShapes.Batch(g);
            HontunShapes.fillClipped(b, x, y, w, h, 2, 2, HontunTheme.argb(0xF4, HontunTheme.crust()));
            HontunShapes.outlineClipped(b, x, y, w, h, 2, 2, HontunTheme.argb(0xC0, HontunTheme.accentLo()));
            b.fill(x + 1, y + 2, x + 2, y + h - 2, HontunTheme.argb(0xFF, HontunTheme.accent()));
            HontunShapes.brackets(b, x, y, w, h, 2, HontunTheme.argb(0xFF, HontunTheme.accentHi()));
            b.flush();
        } else if (HontunTheme.hvanilla()) {
            int bg = 0xF0100010, hi = 0x505000FF, lo = 0x5028007F;
            HontunShapes.Batch b = new HontunShapes.Batch(g);
            b.fill(x + 1, y, x + w - 1, y + h, bg);
            b.fill(x, y + 1, x + 1, y + h - 1, bg);
            b.fill(x + w - 1, y + 1, x + w, y + h - 1, bg);
            b.fill(x + 2, y + 1, x + w - 2, y + 2, hi);
            b.fill(x + 2, y + h - 2, x + w - 2, y + h - 1, lo);
            b.gradient(x + 1, y + 2, x + 2, y + h - 2, hi, lo);
            b.gradient(x + w - 2, y + 2, x + w - 1, y + h - 2, hi, lo);
            b.flush();
        } else {
            TooltipRenderUtil.extractTooltipBackground(g, x + 4, y + 4, w - 8, h - 8, null);
        }
    }
}
