package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.InputConstants;
import cz.honzasik.hontun.bot.BotNames;
import cz.honzasik.hontun.bot.BotProxy;
import cz.honzasik.hontun.bot.BotProxyFile;
import cz.honzasik.hontun.bot.BotSettings;
import cz.honzasik.hontun.bot.squad.Squad;
import cz.honzasik.hontun.gui.hud.BotCard;
import cz.honzasik.hontun.gui.screen.HontunScreen;
import cz.honzasik.hontun.gui.widget.HontunCards;
import cz.honzasik.hontun.gui.widget.HontunIcons;
import cz.honzasik.hontun.gui.widget.HontunTextBox;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import cz.honzasik.hontun.utils.HontunTheme;
import meteordevelopment.meteorclient.settings.Setting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntFunction;
import java.util.function.IntPredicate;
import java.util.function.Supplier;

public final class BotSettingsScreen extends HontunScreen {
    public enum Section {
        ACCOUNT("Account", "How the bot logs in", Paint.PLAYERS),
        CONNECTION("Connection", "How the bot reaches the server", Paint.CONNECTION),
        SERVER("On the server", "What the bot does once it is in", Paint.WORLD),
        SCANS("Active scans", "Extra checks after the bot reaches the final world", Paint.SEARCH),
        BOTS("Bots", "Extra bots on the server you are on", Paint.CUBE);

        final String label, sub;
        final int icon;

        Section(String label, String sub, int icon) {
            this.label = label;
            this.sub = sub;
            this.icon = icon;
        }
    }

    private record FieldSpec(Supplier<String> get, Consumer<String> set, IntPredicate filter, int max, boolean masked,
                             boolean off, String hint, int glyph, boolean bare, boolean live) {
        FieldSpec(Supplier<String> get, Consumer<String> set, IntPredicate filter, int max, boolean masked,
                  boolean off, String hint, int glyph, boolean bare) {
            this(get, set, filter, max, masked, off, hint, glyph, bare, false);
        }
    }

    private static Section last = Section.ACCOUNT;
    private static final int CARD_H = 36, LOGO = 32, JOIN_ERROR_MS = 8000;
    private static final IntPredicate NAME_CHAR = cp -> cp < 0x10000 && BotNames.isAllowedChar((char) cp);
    private static final IntPredicate PLAYER_CHAR = cp -> cp < 0x10000 && Squad.playerNameChar(cp);
    private static final IntPredicate CHAT_CHAR = cp -> cp >= 32 && cp != 127 && cp != 167;
    private static final int STEP_H = 12, WIDE = 620, COL_GAP = 16, KICK_ROWS = 6;
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ROOT);

    Section section;
    private Doc doc = new Doc();
    private double scroll;
    private int ax, ay, aw, ah, sbW, hx, vx, vy, vw, vh, cardY, logoX, logoY;
    private final List<int[]> nav = new ArrayList<>();
    private final Map<String, HontunTextBox> boxes = new HashMap<>();
    private final Map<String, FieldSpec> specs = new HashMap<>();
    private String dragKey;
    private int dragX, dragW;
    private DoubleConsumer dragSlide;
    private boolean draggingBar;
    private double dragOffset;
    private String portText;
    private long builtAt;
    private int squadVersion;
    private String joinError;
    private long joinErrorAt;
    private String targetError;
    private long targetErrorAt;
    private HontunTextBox liveBox;
    private FieldSpec liveSpec;
    private final Set<Integer> picked = new TreeSet<>();
    private String draft = "";
    private String sendNote;
    private boolean sendBad;
    private long sendNoteAt;
    private int consoleSeen;
    private boolean consoleAll;
    private int consoleBot;
    private final Map<Doc.Line, int[]> botRows = new IdentityHashMap<>();

    public BotSettingsScreen(Screen parent) {
        super(Component.literal("Bot settings"), parent);
        this.section = last;
    }

    public BotSettingsScreen(Screen parent, Section section) {
        this(parent);
        if (section != null) {
            this.section = section;
            last = section;
        }
    }

    private static BotSettings bs() {
        return BotSettings.get();
    }

    void setSection(Section s) {
        if (s == section) return;
        section = s;
        last = s;
        scroll = 0;
        joinError = null;
        click();
        setFocused(null);
        rebuild();
    }

    private void click() {
        AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
    }

    @Override
    protected void init() {
        super.init();
        if (!Paint.vanilla()) return;
        for (var c : children()) {
            if (c instanceof Button b && "Back".equals(b.getMessage().getString())) b.setMessage(CommonComponents.GUI_DONE);
        }
    }

    @Override
    protected void buildContent() {
        int t = contentTop(), bot = contentBottom(), band = bandBottom();
        if (Paint.term()) {
            aw = Math.min(width - 40, 960);
            ax = (width - aw) / 2;
            ay = t;
            ah = bot - t;
        } else if (Paint.vanilla()) {
            aw = Math.min(width - 40, 862);
            ax = (width - aw) / 2;
            ay = t;
            ah = band - t;
        } else if (HontunTheme.hvanilla()) {
            aw = Math.min(width - 40, 880);
            ax = (width - aw) / 2;
            ay = t + 4;
            ah = bot - ay;
        } else {
            ax = contentLeft();
            aw = contentWidth();
            ay = t + 4;
            ah = bot - ay;
        }
        sbW = ServerPages.t6(aw >= 600 ? 150 : 100, 128, 156, 140, 150, 150);
        hx = ax + ServerPages.t6(sbW + 12, 142, 162, 154, 166, 160);
        vx = Paint.term() ? ax + 166 : hx;
        vw = ServerPages.t6(ax + aw - vx, ax + aw - vx, ax + aw - vx, aw - 168, aw - 182, aw - 178);
        vy = ServerPages.t6(t + 52, t + 44, t + 47, t + 50, t + 50, ay + 48);
        vh = Math.max(0, ServerPages.t6(bot, bot - 8, bot - 14, band - 14, band - 16, ay + ah - 12) - vy);
        cardY = ServerPages.t6(ay, ay, ay, t + 7, t + 7, ay + 4);
        logoX = ax + ServerPages.t6((sbW - LOGO) / 2, 48, 59, 54, 58, 59);
        logoY = ServerPages.t6(ay, ay, ay, t + 8, t + 8, ay + 6);

        nav.clear();
        int y = ServerPages.t6(t + 52, t + 52, t + 54, t + 58, t + 58, ay + 52);
        int step = ServerPages.t6(22, 22, 22, 22, 20, 18);
        for (Section s : Section.values()) {
            nav.add(new int[]{s.ordinal(), y});
            y += step;
        }
        boxes.clear();
        offState.clear();
        rebuild();
    }

    void rebuild() {
        specs.clear();
        botRows.clear();
        Doc d = build(vw);
        if (HontunTheme.smog() && d.height > vh) d = build(vw - 9);
        doc = d;
        clampScroll();
        syncFields();
        builtAt = Util.getMillis();
    }

    private Doc build(int w) {
        specs.clear();
        Doc d = new Doc();
        try {
            switch (section) {
                case ACCOUNT -> account(d, w);
                case CONNECTION -> connection(d, w);
                case SERVER -> server(d, w);
                case SCANS -> scans(d, w);
                case BOTS -> bots(d, w);
            }
        } catch (Throwable t) {
            d = new Doc();
            d.add(new Doc.Para(Paint.c("Could not build this section: " + t), Paint.red(), 0));
        }
        d.layout(w, 16);
        return d;
    }

    private static int rowH() { return ServerPages.t6(28, 28, 28, 30, 30, 26); }

    private static int labelDy() { return ServerPages.t6(5, 5, 5, 6, 6, 4); }

    private static int descDy() { return labelDy() + ServerPages.t6(10, 11, 11, 11, 11, 11); }

    private static int fieldH() { return HontunTheme.modern1() ? 16 : 18; }

    private static Doc.Line row(String label, String desc, int ctrlW, int w) {
        int lw = Math.max(40, w - ctrlW - 14);
        Doc.Line l = new Doc.Line(rowH());
        l.add(new Doc.Span(0, Paint.c(label), Paint.text(), Doc.TEXT).max(lw).dy(labelDy()));
        if (desc != null && !desc.isEmpty()) l.add(new Doc.Span(0, Paint.sm(desc), Paint.dim(), Doc.TEXT).max(lw).dy(descDy()));
        l.ruleTop = ServerPages.rowRules();
        return l;
    }

    private static Doc.Line offRow(Doc.Line l) {
        List<Doc.Span> copy = new ArrayList<>(l.spans);
        l.spans.clear();
        for (Doc.Span s : copy) {
            if (s.kind == Doc.TEXT && s.color == Paint.text()) {
                Doc.Span n = new Doc.Span(s.x, s.text, Paint.dim(), Doc.TEXT).max(s.maxW).dy(s.dy);
                l.spans.add(n);
            } else {
                l.spans.add(s);
            }
        }
        return l;
    }

    private static Component[] opts(String... labels) {
        Component[] out = new Component[labels.length];
        for (int i = 0; i < labels.length; i++) out[i] = Paint.c(labels[i]);
        return out;
    }

    private static int choiceW(Component[] opts) {
        Doc.Span s = new Doc.Span(0, Component.empty(), 0, Doc.CHOICE);
        s.opts = opts;
        return Paint.choiceW(s);
    }

    private static int sliderW(int w) {
        return Math.min(ServerPages.t6(150, 150, 150, 160, 160, 160), Math.max(80, w / 3));
    }

    private void head(Doc d, int w) {
        Doc.Line th = ServerPages.title(d, section.label);
        ServerPages.sum(th, section.sub, Paint.dim(), w - th.cur);
        ServerPages.gapTo(d, ServerPages.blockTop());
    }

    private <E extends Enum<E>> Doc.Line choiceRow(Doc d, int w, String label, String desc, Setting<E> setting, E[] values, String[] labels, boolean off) {
        Component[] o = opts(labels);
        int cw = choiceW(o);
        Doc.Line l = row(label, desc, cw, w);
        E cur = setting.get();
        int idx = 0;
        for (int i = 0; i < values.length; i++) if (values[i] == cur) idx = i;
        l.choice(w - cw, "choice:" + setting.name, o, idx, off, i -> {
            if (i < 0 || i >= values.length || setting.get() == values[i]) return;
            setting.set(values[i]);
            click();
            rebuild();
        });
        if (off) offRow(l);
        d.add(l);
        return l;
    }

    private Doc.Line checkRow(Doc d, int w, String label, String desc, Setting<Boolean> setting, boolean off) {
        int cw = Paint.checkW();
        Doc.Line l = row(label, desc, cw, w);
        Runnable toggle = () -> {
            setting.set(!setting.get());
            click();
            rebuild();
        };
        l.check(w - cw - ServerPages.t6(0, 0, 0, 0, 0, 2), "check:" + setting.name, setting.get(), off, toggle);
        if (!off) l.act = toggle;
        else offRow(l);
        d.add(l);
        return l;
    }

    private Doc.Line sliderRow(Doc d, int w, String label, String desc, Setting<Integer> setting, int min, int max, int stepBy, String unit) {
        return sliderRow(d, w, label, desc, setting, min, max, stepBy, unit, unit);
    }

    private Doc.Line sliderRow(Doc d, int w, String label, String desc, Setting<Integer> setting, int min, int max, int stepBy, String one, String many) {
        return sliderRow(d, w, label, desc, setting, min, max, stepBy, v -> v + " " + (v == 1 ? one : many));
    }

    private Doc.Line sliderRow(Doc d, int w, String label, String desc, Setting<Integer> setting, int min, int max, int stepBy, IntFunction<String> text) {
        int sw = sliderW(w);
        Doc.Line l = row(label, desc, sw, w);
        slider(l, w - sw, sw, setting, min, max, stepBy, text);
        d.add(l);
        return l;
    }

    private void slider(Doc.Line l, int x, int sw, Setting<Integer> setting, int min, int max, int stepBy, String one, String many) {
        slider(l, x, sw, setting, min, max, stepBy, v -> v + " " + (v == 1 ? one : many));
    }

    private void slider(Doc.Line l, int x, int sw, Setting<Integer> setting, int min, int max, int stepBy, IntFunction<String> text) {
        int v = setting.get();
        double frac = (v - min) / (double) (max - min);
        l.slider(x, sw, "slider:" + setting.name, Paint.c(text.apply(v)), frac, false, f -> {
            int nv = min + (int) Math.round(f * (max - min) / stepBy) * stepBy;
            nv = Math.max(min, Math.min(max, nv));
            if (nv != setting.get()) {
                setting.set(nv);
                rebuild();
            }
        });
    }

    private Doc.Line fieldRow(Doc d, int w, String label, String desc, String id, int fw, FieldSpec spec) {
        return fieldRow(d, w, label, desc, id, fw, 0, spec);
    }

    private Doc.Line fieldRow(Doc d, int w, String label, String desc, String id, int fw, int right, FieldSpec spec) {
        Doc.Line l = row(label, desc, fw + right, w);
        if (spec.off()) offRow(l);
        d.add(l);
        d.fields.add(new Doc.Field(id, l, w - right - fw, fw, fieldH()));
        specs.put(id, spec);
        return l;
    }

    private static void warn(Doc d, String text) {
        d.add(new Doc.Gap(HontunTheme.smog() ? 8 : 10));
        d.add(new Doc.Note(Paint.WARN, Paint.yellow(), Paint.sm(text), Paint.sub(), 0));
    }

    private static void info(Doc d, String text) {
        ServerPages.note(d, text);
    }

    private void account(Doc d, int w) {
        head(d, w);
        BotSettings s = bs();
        boolean offline = s.account.get() == BotSettings.AccountMode.OFFLINE;
        Doc.Line first = choiceRow(d, w, "Log in as", "Offline name or your Minecraft account",
                s.account, BotSettings.AccountMode.values(), new String[]{"Offline name", "Current account"}, false);
        Doc.Line lastRow = choiceRow(d, w, "Name", offline ? "A real-looking random name is kept per server" : "Not used with your account",
                s.nameMode, BotSettings.NameMode.values(), new String[]{"Random", "Custom"}, !offline);
        boolean custom = offline && s.nameMode.get() == BotSettings.NameMode.CUSTOM;
        String cn = s.customName.get() == null ? "" : s.customName.get().strip();
        if (custom) {
            lastRow = fieldRow(d, w, "Custom name", "3 to 16 letters, digits or underscores", "name", Math.min(150, w / 3),
                    new FieldSpec(() -> s.customName.get(), v -> s.customName.set(v), cp -> cp < 0x10000 && BotNames.isAllowedChar((char) cp),
                            16, false, false, "Bot name", HontunIcons.PERSON, false));
        }
        if (!offline) {
            String user = minecraft.getUser() != null ? minecraft.getUser().getName() : "unknown";
            Doc.Line ul = row("Signed in as", "The bot joins with your session, the same as the game", Paint.w(Paint.c(user)), w);
            ul.add(new Doc.Span(w - Paint.w(Paint.c(user)), Paint.c(user), Paint.acc(), Doc.TEXT).dy(labelDy()));
            d.add(ul);
            lastRow = ul;
        }
        ServerPages.edge(d, first, lastRow);
        if (custom && !BotNames.valid(cn)) {
            warn(d, cn.isEmpty() ? "Type a name, until then the bot uses a random one." : "The name needs 3 to 16 letters, digits or underscores, until then the bot uses a random one.");
        } else if (offline) {
            info(d, "Offline names only work on servers in offline mode. Passwords for /register and /login are random and kept per server.");
        } else {
            info(d, "Use this for online-mode servers. The bot cannot join while you are connected yourself.");
        }
    }

    private String proxyDetail(BotProxy p) {
        if (p == null) return "Not set up";
        return (p.type() == BotProxy.Type.SOCKS4 ? "SOCKS4 " : "SOCKS5 ") + p.where() + (p.auth() ? ", with login" : "");
    }

    private Doc.Line proxyRow(String label, String detail, int detailColor, boolean sel, String pill, int pillTone, Runnable act, int w) {
        int h = ServerPages.t6(20, 20, 20, 20, 22, 18);
        Doc.Line l = new Doc.Line(h);
        int rx = ServerPages.t6(8, 8, 6, 6, 8, 8);
        l.radio(rx, sel);
        int lx = rx + Paint.radioW() + ServerPages.t6(8, 8, 8, 7, 8, 6);
        int dx = Math.max(lx + 120, Math.min(lx + 190, w / 2));
        l.text(lx, label, sel ? Paint.acc() : Paint.text(), dx - lx - 8);
        int pw = pill != null ? Paint.pillWidth(Paint.c(pill), pillTone, -1) + 8 : 0;
        l.text(dx, detail, detailColor, Math.max(20, w - dx - pw - 10));
        if (pill != null) l.pill(w - pw - 2, pill, pillTone, -1);
        l.row(act);
        l.active = sel;
        return l;
    }

    private void connection(Doc d, int w) {
        head(d, w);
        BotSettings s = bs();
        BotSettings.ProxyMode mode = s.proxyMode.get();
        List<BotProxy.Entry> list = BotProxy.meteorList();
        Doc.Line ph = ServerPages.head("Proxy");
        BotProxy now = s.peekProxy();
        ServerPages.sum(ph, mode == BotSettings.ProxyMode.NONE ? "Direct connection" : now != null ? now.toString() : "Not available", now == null && mode != BotSettings.ProxyMode.NONE ? Paint.yellow() : Paint.sub(), w - ph.cur);
        d.add(ph);
        d.add(new Doc.Gap(ServerPages.t6(8, 8, 7, 8, 7, 6)));

        Doc.Well panel = new Doc.Well();
        panel.style = Doc.PANEL;
        if (Paint.vanilla()) panel.inner.add(new Doc.Gap(3));
        panel.inner.add(proxyRow("None", "Direct connection", Paint.sub(), mode == BotSettings.ProxyMode.NONE, null, 0,
                () -> pickProxy(BotSettings.ProxyMode.NONE, null), w));
        BotProxy.Entry active = null;
        for (BotProxy.Entry e : list) if (e.enabled()) active = e;
        panel.inner.add(proxyRow("Meteor's active proxy", active != null ? active.label() + ", " + proxyDetail(active.proxy()) : "No proxy is active in Meteor",
                active != null ? Paint.sub() : Paint.dim(), mode == BotSettings.ProxyMode.METEOR, null, 0,
                () -> pickProxy(BotSettings.ProxyMode.METEOR, null), w));
        String saved = s.proxyName.get() == null ? "" : s.proxyName.get().strip();
        boolean found = false, marked = false;
        for (BotProxy.Entry e : list) {
            boolean sel = mode == BotSettings.ProxyMode.NAMED && !marked && e.label().equalsIgnoreCase(saved);
            if (sel) marked = true;
            if (e.label().equalsIgnoreCase(saved)) found = true;
            String label = e.label();
            panel.inner.add(proxyRow(label, proxyDetail(e.proxy()), Paint.sub(), sel, e.enabled() ? "Active in Meteor" : null, Paint.ACC,
                    () -> pickProxy(BotSettings.ProxyMode.NAMED, label), w));
        }
        if (mode == BotSettings.ProxyMode.NAMED && !found && !saved.isEmpty()) {
            panel.inner.add(proxyRow(saved, "Not in Meteor's Proxies list", Paint.yellow(), true, "Missing", Paint.DIM,
                    () -> {}, w));
        }
        panel.inner.add(proxyRow("Custom", proxyDetail(s.customProxy()), s.customProxy() != null ? Paint.sub() : Paint.dim(),
                mode == BotSettings.ProxyMode.CUSTOM, null, 0, () -> pickProxy(BotSettings.ProxyMode.CUSTOM, null), w));
        BotProxyFile.Loaded loaded = s.proxyFileLoaded();
        boolean fileGood = loaded.ok() && !loaded.proxies().isEmpty();
        int fileColor = fileGood ? Paint.sub() : loaded.ok() ? Paint.dim() : Paint.yellow();
        String fileDetail = s.proxyFile.get() == null || s.proxyFile.get().isBlank() ? "Many proxies from a text file" : BotProxyFile.status(loaded);
        panel.inner.add(proxyRow("Proxy list file", fileDetail, fileColor, mode == BotSettings.ProxyMode.FILE,
                fileGood ? loaded.proxies().size() + (loaded.proxies().size() == 1 ? " proxy" : " proxies") : null, Paint.ACC,
                () -> pickProxy(BotSettings.ProxyMode.FILE, null), w));
        if (Paint.vanilla()) panel.inner.add(new Doc.Gap(3));
        d.add(panel);
        if (list.isEmpty()) info(d, "Proxies added in Meteor's Proxies screen show up here by name.");

        if (mode == BotSettings.ProxyMode.CUSTOM) custom(d, w);
        if (mode == BotSettings.ProxyMode.FILE) fileSection(d, w);

        d.add(new Doc.Gap(ServerPages.t6(14, 16, 14, 16, 14, 12)));
        Doc.Line oh = ServerPages.head("Joining");
        d.add(oh);
        d.add(new Doc.Gap(ServerPages.t6(6, 6, 5, 6, 5, 4)));
        Doc.Line first = sliderRow(d, w, "Join timeout", "Seconds the server may take to let the bot in", s.joinTimeout, 5, 120, 1, "s");
        Doc.Line lastRow = checkRow(d, w, "Follow transfers", "Follow transfer packets to another server", s.followTransfers, false);
        ServerPages.edge(d, first, lastRow);
    }

    private void fileSection(Doc d, int w) {
        BotSettings s = bs();
        d.add(new Doc.Gap(ServerPages.t6(14, 16, 14, 16, 14, 12)));
        Doc.Line ch = ServerPages.head("Proxy list file");
        d.add(ch);
        d.add(new Doc.Gap(ServerPages.t6(6, 6, 5, 6, 5, 4)));
        Doc.Line first = choiceRow(d, w, "Type", "For file lines without socks4:// or socks5://", s.proxyFileType, BotProxy.Type.values(), new String[]{"SOCKS4", "SOCKS5"}, false);
        choiceRow(d, w, "Pick", "A random proxy per join, or go through the list in order", s.proxyPick, BotSettings.PickMode.values(), new String[]{"Random", "In order"}, false);
        int hw = Math.min(260, Math.max(140, w * 2 / 3));
        Doc.Line lastRow = fieldRow(d, w, "File", "One proxy per line: host:port, host:port:user:pass or socks5://user:pass@host:port", "proxy-file", hw,
                new FieldSpec(() -> s.proxyFile.get(), v -> s.proxyFile.set(v.strip()), cp -> cp >= ' ', 512, false, false, "hontun/bot/proxies.txt", HontunIcons.GLOBE, false));
        ServerPages.edge(d, first, lastRow);
        BotProxyFile.Loaded loaded = s.proxyFileLoaded();
        String path = s.proxyFile.get() == null ? "" : s.proxyFile.get().strip();
        if (path.isEmpty()) {
            info(d, "Paste the path to a text file of proxies, one per line. The bot picks one for each join.");
        } else if (!loaded.ok()) {
            warn(d, "Cannot use the file: " + loaded.error() + ".");
        } else if (loaded.proxies().isEmpty()) {
            warn(d, "The file has no readable proxies" + (loaded.bad() > 0 ? " (" + loaded.bad() + " lines skipped)." : "."));
        } else {
            info(d, BotProxyFile.status(loaded) + ", passwords stay in the file.");
        }
    }

    private void custom(Doc d, int w) {
        BotSettings s = bs();
        d.add(new Doc.Gap(ServerPages.t6(14, 16, 14, 16, 14, 12)));
        Doc.Line ch = ServerPages.head("Custom proxy");
        d.add(ch);
        d.add(new Doc.Gap(ServerPages.t6(6, 6, 5, 6, 5, 4)));
        boolean socks4 = s.customType.get() == BotProxy.Type.SOCKS4;
        Doc.Line first = choiceRow(d, w, "Type", "SOCKS5 can use a username and a password", s.customType, BotProxy.Type.values(), new String[]{"SOCKS4", "SOCKS5"}, false);
        int hw = Math.min(170, Math.max(90, w / 3));
        fieldRow(d, w, "Host", "Address or name of the proxy", "host", hw,
                new FieldSpec(() -> s.customHost.get(), v -> s.customHost.set(v.strip()), cp -> cp > ' ' && cp != '/', 253, false, false, "127.0.0.1", HontunIcons.GLOBE, false));
        if (portText == null) portText = String.valueOf(s.customPort.get());
        fieldRow(d, w, "Port", "1 to 65535", "port", Math.min(70, hw),
                new FieldSpec(() -> portText, v -> {
                    portText = v;
                    try {
                        int p = Integer.parseInt(v);
                        if (p >= 1 && p <= 65535) s.customPort.set(p);
                    } catch (NumberFormatException ignored) {
                    }
                }, cp -> cp >= '0' && cp <= '9', 5, false, false, "1080", -1, true));
        fieldRow(d, w, socks4 ? "User ID" : "Username", "Leave empty when the proxy has no login", "user", hw,
                new FieldSpec(() -> s.customUser.get(), v -> s.customUser.set(v), cp -> cp >= ' ', 255, false, false, "Optional", HontunIcons.PERSON, false));
        Doc.Line lastRow = fieldRow(d, w, "Password", socks4 ? "SOCKS4 has no password" : "Kept in hontun/bot/settings.json, never logged", "password", hw,
                new FieldSpec(() -> s.customPassword.get(), v -> s.customPassword.set(v), cp -> cp >= ' ', 255, true, socks4, socks4 ? "Not used" : "Optional", HontunIcons.KEY, false));
        ServerPages.edge(d, first, lastRow);
        int port = -1;
        try {
            port = Integer.parseInt(portText);
        } catch (NumberFormatException ignored) {
        }
        String host = s.customHost.get() == null ? "" : s.customHost.get().strip();
        if (host.isEmpty() || port < 1 || port > 65535) {
            warn(d, host.isEmpty() ? "Enter the host of the proxy, the bot cannot start without it." : "The port must be a number from 1 to 65535.");
        }
    }

    private void pickProxy(BotSettings.ProxyMode mode, String name) {
        BotSettings s = bs();
        boolean same = s.proxyMode.get() == mode && (name == null || name.equalsIgnoreCase(s.proxyName.get()));
        if (name != null) s.proxyName.set(name);
        if (s.proxyMode.get() != mode) s.proxyMode.set(mode);
        if (!same) click();
        rebuild();
    }

    private void server(Doc d, int w) {
        head(d, w);
        BotSettings s = bs();
        Doc.Line first = checkRow(d, w, "Auto auth", "Registers and logs in with a random password per server", s.autoAuth, false);
        boolean bypass = s.resourcePack.get() != BotSettings.PackMode.DECLINE;
        choiceRow(d, w, "Resource pack", bypass ? "Says accepted, downloaded and loaded, downloads nothing" : "Declines, servers that require a pack kick the bot",
                s.resourcePack, BotSettings.PackMode.values(), new String[]{"Bypass", "Decline"}, false);
        Doc.Line lastRow = sliderRow(d, w, "Max time", "Seconds the bot stays after the last useful event", s.maxTime, 10, 300, 5, "s");
        ServerPages.edge(d, first, lastRow);
        info(d, "The panel still shows the pack the server pushed, with its address and hash.");
    }

    private void scans(Doc d, int w) {
        head(d, w);
        BotSettings s = bs();
        Doc.Line first = checkRow(d, w, "Plugins", "Find plugins with tab-complete and /version", s.scanPlugins, false);
        checkRow(d, w, "Plugin hider bypass", "Try to get around plugin hiders", s.scanBypass, false);
        checkRow(d, w, "Player roster", "Collect the players the server knows about", s.scanRoster, false);
        Doc.Line lastRow = checkRow(d, w, "Query", "Ask the server over GameSpy4 Query", s.scanQuery, false);
        ServerPages.edge(d, first, lastRow);
        int on = (s.scanPlugins.get() ? 1 : 0) + (s.scanBypass.get() ? 1 : 0) + (s.scanRoster.get() ? 1 : 0) + (s.scanQuery.get() ? 1 : 0);
        info(d, on == 0 ? "With every scan off the bot only records what the server sends on its own." : "Scans run one after another, after login and any lobby.");
    }

    private void bots(Doc d, int w) {
        squadVersion = Squad.version();
        consoleSeen = Squad.consoleVersion();
        head(d, w);
        List<Squad.View> list = Squad.members();
        Set<Integer> ids = new HashSet<>();
        for (Squad.View v : list) ids.add(v.id());
        picked.retainAll(ids);
        if (w < WIDE) {
            squad(d, w, list);
            compose(d, w, list);
            console(d, w, 8);
            behavior(d, w);
            return;
        }
        int lcw = Math.max(360, (w - COL_GAP) * 11 / 20), rx = lcw + COL_GAP;
        Doc l = new Doc(), r = new Doc();
        squad(l, lcw, list);
        compose(l, lcw, list);
        behavior(l, lcw);
        l.layout(lcw, COL_GAP);
        console(r, w - rx, Math.max(10, Math.min(30, (l.height - consoleChrome()) / STEP_H)));
        d.left.addAll(l.full);
        d.right.addAll(r.full);
        d.fields.addAll(l.fields);
        d.lw = lcw;
        d.rx = rx;
    }

    private void squad(Doc d, int w, List<Squad.View> list) {
        BotSettings s = bs();
        Doc.Line join = joinRow(d, w, s.joinCount, Squad.blocked());
        Doc.Line delay = sliderRow(d, w, "Join delay", s.joinDelay.get() <= 4000 ? "At 4 s or less, many servers throttle bots" : "Pause before the next bot joins",
                s.joinDelay, 0, 30000, 200, BotSettings::delayText);
        ServerPages.edge(d, join, delay);
        if (joinError != null && Util.getMillis() - joinErrorAt < JOIN_ERROR_MS) warn(d, joinError);

        int pending = Squad.pending();
        d.add(new Doc.Gap(ServerPages.t6(14, 16, 14, 16, 14, 12)));
        Doc.Line h = ServerPages.head("Squad");
        int lx = w, linkGap = ServerPages.t6(10, 12, 12, 12, 12, 16);
        if (!list.isEmpty() || pending > 0) {
            lx -= Paint.w(Paint.c("Leave all"));
            h.link(lx, "Leave all", this::leaveAllBots);
        }
        if (!list.isEmpty()) {
            boolean every = picked.size() >= list.size();
            String sel = every ? "Select none" : "Select all";
            lx -= linkGap + Paint.w(Paint.c(sel));
            h.link(lx, sel, () -> pickAll(!every, list));
            ServerPages.sum(h, squadSum(list.size(), pending), Paint.sub(), lx - h.cur - 10);
        }
        d.add(h);
        if (list.isEmpty()) {
            info(d, pending > 0 ? ServerPages.plural(pending, "bot is", "bots are") + " starting." : "No bots yet.");
            return;
        }
        d.add(new Doc.Gap(ServerPages.t6(6, 6, 5, 6, 5, 4)));
        Doc.Line top = null, bottom = null;
        for (Squad.View v : list) {
            bottom = memberRow(d, w, v);
            if (top == null) top = bottom;
        }
        ServerPages.edge(d, top, bottom);
    }

    private void compose(Doc d, int w, List<Squad.View> list) {
        String sum = !picked.isEmpty() ? "from " + ServerPages.plural(picked.size(), "selected bot", "selected bots")
            : list.isEmpty() ? null : list.size() == 1 ? "from your bot" : "from all " + list.size() + " bots";
        subHead(d, "Message", sum, w);
        d.add(new Doc.Gap(ServerPages.t6(6, 6, 5, 6, 5, 4)));
        Component[] so = opts("Send as selected"), ao = opts("Send as all");
        int sw = choiceW(so), aw2 = choiceW(ao), gap = ServerPages.t6(8, 8, 8, 6, 6, 12);
        int fw = w - sw - aw2 - 2 * gap;
        boolean none = list.isEmpty(), stack = fw < 100;
        Doc.Line l = new Doc.Line(rowH());
        d.add(l);
        Doc.Line b = l;
        if (stack) {
            fw = w;
            b = new Doc.Line(rowH());
            d.add(b);
        }
        b.choice(w - aw2 - gap - sw, "send:picked", so, -1, none || picked.isEmpty(), i -> sendDraft(true, true));
        b.choice(w - aw2, "send:all", ao, -1, none, i -> sendDraft(false, true));
        d.fields.add(new Doc.Field("compose", l, 0, fw, fieldH()));
        specs.put("compose", new FieldSpec(() -> draft, v -> draft = v, CHAT_CHAR, 256, false, false, "Message or /command", HontunIcons.PENCIL, false));
        ServerPages.edge(d, l, b);
        if (sendNote != null && Util.getMillis() - sendNoteAt < JOIN_ERROR_MS) {
            if (sendBad) warn(d, sendNote);
            else info(d, sendNote);
        }
    }

    private void behavior(Doc d, int w) {
        BotSettings s = bs();
        subHead(d, "Behavior", null, w);
        d.add(new Doc.Gap(ServerPages.t6(6, 6, 5, 6, 5, 4)));
        BotSettings.FollowMode mode = s.copyMove.get();
        Doc.Line first = choiceRow(d, w, "Copy movement", "Follow you or a player in range and copy the movement",
                s.copyMove, BotSettings.FollowMode.values(), new String[]{"Off", "Me", "Player"}, false);
        if (mode == BotSettings.FollowMode.PLAYER) {
            fieldRow(d, w, "Player", "Name of the player the bots follow", "copy-player", nameW(),
                    new FieldSpec(() -> s.copyPlayer.get(), v -> s.copyPlayer.set(v), PLAYER_CHAR, 16, false, false, "Player name", HontunIcons.PERSON, false));
        }
        sliderRow(d, w, "Space", "Gap the bots keep from the player they follow", s.space, 1, 16, 1, "block", "blocks");
        checkRow(d, w, "Copy actions", "Hit and mine like the player, works while the bots copy movement", s.copyActions,
                mode == BotSettings.FollowMode.OFF);
        checkRow(d, w, "Hostile", "Go after whoever the player hits and whatever hurts them", s.hostile, false);
        choiceRow(d, w, "PvP", "1.8 clicks fast and strafes, 1.9 waits for the cooldown and jumps for crits", s.pvp, BotSettings.PvpMode.values(), new String[]{"1.8", "1.9"}, false);
        checkRow(d, w, "Copy chat", "Send every chat message you send", s.copyChat, false);
        checkRow(d, w, "Copy commands", "Run every command you run, except login commands", s.copyCommands, false);
        Doc.Line lastRow = targetRow(d, w);
        ServerPages.edge(d, first, lastRow);
        if (targetError != null && Util.getMillis() - targetErrorAt < JOIN_ERROR_MS) warn(d, targetError);
    }

    private static int consoleChrome() {
        return 8 + 10 + 6 + 6;
    }

    private void console(Doc d, int w, int rows) {
        List<Squad.Line> all = Squad.console();
        int scope = consoleBot;
        List<Squad.Line> lines = new ArrayList<>();
        for (Squad.Line e : all) if (scope > 0 ? e.about(scope) : !e.shared()) lines.add(e);
        boolean wrap = scope > 0;
        int in = w - 20, top = 8, body = top + 10 + 6;
        boolean paged = !wrap && consoleAll && lines.size() > rows;
        if (!wrap && !paged) consoleAll = false;
        int show = wrap || paged ? lines.size() : Math.min(lines.size(), rows);
        int hidden = lines.size() - show;

        Doc.Line head = ServerPages.head(wrap ? botTitle(scope) : "Console");
        int gap = ServerPages.t6(10, 12, 12, 12, 12, 16), rx = in;
        if (!all.isEmpty()) {
            rx -= Paint.w(Paint.c("Clear"));
            head.link(rx, "Clear", this::clearConsole);
            rx -= gap;
        }
        if (wrap) {
            rx -= Paint.w(Paint.c("All bots"));
            head.link(rx, "All bots", this::showAllBots);
        } else if (paged) {
            rx -= Paint.w(Paint.c("Show fewer"));
            head.link(rx, "Show fewer", () -> showConsole(false));
        } else if (hidden > 0) {
            String more = "Show " + hidden + " earlier";
            rx -= Paint.w(Paint.c(more));
            head.link(rx, more, () -> showConsole(true));
        }

        int iconCol = 0, idCol = 0;
        for (int i = hidden; i < lines.size(); i++) {
            Squad.Line e = lines.get(i);
            iconCol = Math.max(iconCol, Paint.iconW(markIcon(e.mark())));
            if (!wrap && e.bot() > 0) idCol = Paint.w(Paint.c("#" + Squad.CAP)) + 6;
        }
        if (iconCol > 0) iconCol += Paint.term() ? 6 : 5;

        List<Doc.Line> rowsOut = new ArrayList<>();
        if (!wrap) for (int i = hidden; i < lines.size(); i++) consoleLines(lines.get(i), in, iconCol, idCol, rowsOut);
        int h;
        if (lines.isEmpty()) {
            h = body + STEP_H + 6;
        } else if (wrap) {
            h = body + 2;
            for (Squad.Line e : lines) h += logH(e, in, iconCol);
        } else {
            h = body + Math.max(rowsOut.size(), paged ? rowsOut.size() : rows) * STEP_H + 6;
        }
        Doc.Box card = new Doc.Box(h);
        card.style = Doc.PANEL;
        card.put(head, 10, top, in);

        int y = body;
        if (lines.isEmpty()) {
            card.put(new Doc.Line(STEP_H).text(0, wrap ? "No messages from this bot yet." : "Joins, kicks and messages show up here.", Paint.dim(), in), 10, y, in);
        } else if (wrap) {
            for (Squad.Line e : lines) {
                int[] col = lineColors(e.mark());
                int icon = markIcon(e.mark());
                Doc.Line hdr = new Doc.Line(STEP_H);
                if (Paint.iconW(icon) > 0) hdr.icon(0, icon, col[0]);
                if (e.shared()) hdr.text(iconCol, "You got this too", Paint.dim());
                String at = clock(e);
                int tw = Paint.w(Paint.c(at));
                hdr.text(in - tw, at, Paint.dim());
                card.put(hdr, 10, y, in);
                Doc.Para said = new Doc.Para(shown(e), col[1], iconCol);
                said.top = e.shared() ? 1 : 2;
                card.put(said, 10, e.shared() ? y + STEP_H : y, e.shared() ? in : in - tw - 8);
                y += logH(e, in, iconCol);
            }
        } else {
            for (Doc.Line l : rowsOut) {
                card.put(l, 10, y, in);
                y += STEP_H;
            }
        }
        d.add(card);
    }

    private static Component shown(Squad.Line e) {
        return e.rich() == null ? Paint.c(e.text()) : Paint.c(e.rich());
    }

    private static String clock(Squad.Line e) {
        return CLOCK.format(Instant.ofEpochMilli(e.at()).atZone(ZoneId.systemDefault()));
    }

    private static int logH(Squad.Line e, int in, int iconCol) {
        int width = in - iconCol;
        return e.shared() ? STEP_H + wrapH(shown(e), width) + 4 : wrapH(shown(e), width - Paint.w(Paint.c(clock(e))) - 8) + 5;
    }

    private static int wrapH(Component text, int width) {
        return Math.max(10, Paint.font().split(text, Math.max(40, width)).size() * 10 + 2);
    }

    private void showConsole(boolean all) {
        consoleAll = all;
        click();
        rebuild();
    }

    private void openBotLog(int id) {
        consoleBot = consoleBot == id ? 0 : id;
        consoleAll = false;
        click();
        rebuild();
    }

    private void showAllBots() {
        consoleBot = 0;
        consoleAll = false;
        click();
        rebuild();
    }

    private void clearConsole() {
        Squad.clearConsole();
        click();
        rebuild();
    }

    private static String botTitle(int id) {
        String n = botName(id);
        return n != null ? "Bot #" + id + "  " + n : "Bot #" + id;
    }

    private static String botName(int id) {
        for (Squad.View v : Squad.members()) if (v.id() == id) return v.name();
        return null;
    }

    private static int markIcon(Squad.Mark m) {
        int icon = switch (m) {
            case OK -> Paint.CHECK;
            case FAIL -> Paint.CLOSE;
            case WAIT -> Paint.iconW(Paint.REFRESH) > 0 ? Paint.REFRESH : Paint.TILDE;
            case NOTE -> Paint.INFO;
            case CHAT -> Paint.CHANNELS;
            case WARN -> Paint.WARN;
            case LEFT -> Paint.MINUS;
            case GOT -> Paint.BELL;
            case MENU -> Paint.EXPAND;
        };
        return Paint.iconW(icon) > 0 ? icon : Paint.DOT;
    }

    private static int[] lineColors(Squad.Mark m) {
        return switch (m) {
            case OK -> new int[]{Paint.green(), Paint.sub()};
            case FAIL -> new int[]{Paint.red(), Paint.red()};
            case WAIT, CHAT -> new int[]{Paint.acc(), Paint.text()};
            case WARN -> new int[]{Paint.yellow(), Paint.sub()};
            case LEFT -> new int[]{Paint.dim(), Paint.dim()};
            case GOT -> new int[]{Paint.sub(), Paint.text()};
            case MENU -> new int[]{Paint.acc(), Paint.text()};
            default -> new int[]{Paint.sub(), Paint.sub()};
        };
    }

    private static void consoleLines(Squad.Line e, int in, int iconCol, int idCol, List<Doc.Line> out) {
        int[] c = lineColors(e.mark());
        int color = c[0], text = c[1];
        Doc.Line l = new Doc.Line(STEP_H);
        int icon = markIcon(e.mark());
        if (Paint.iconW(icon) > 0) l.icon(0, icon, color);
        if (e.bot() > 0) l.text(iconCol, "#" + e.bot(), Paint.dim());
        String at = CLOCK.format(Instant.ofEpochMilli(e.at()).atZone(ZoneId.systemDefault()));
        int tw = Paint.w(Paint.c(at)), x = iconCol + idCol, room = Math.max(20, in - x - tw - 8);
        l.text(in - tw, at, Paint.dim());
        List<FormattedCharSequence> parts = e.mark() == Squad.Mark.FAIL ? Paint.font().split(Paint.c(e.text()), room) : List.of();
        if (parts.size() <= 1) {
            l.add(new Doc.Span(x, shown(e), text, Doc.TEXT).max(room));
            out.add(l);
            return;
        }
        int n = Math.min(parts.size(), KICK_ROWS);
        List<Component> tip = parts.size() > n ? List.of(Component.literal(e.text())) : null;
        for (int i = 0; i < n; i++) {
            Doc.Line row = i == 0 ? l : new Doc.Line(STEP_H);
            String part = plain(parts.get(i));
            if (i == n - 1 && parts.size() > n) part += " \u2026";
            row.add(new Doc.Span(x, Paint.c(part), text, Doc.TEXT).max(room));
            if (tip != null) row.tip(tip);
            out.add(row);
        }
    }

    private static String plain(FormattedCharSequence seq) {
        StringBuilder b = new StringBuilder();
        seq.accept((idx, st, cp) -> {
            b.appendCodePoint(cp);
            return true;
        });
        return b.toString().strip();
    }

    private void sendDraft(boolean onlyPicked, boolean button) {
        if (button) click();
        Squad.Sent r = Squad.send(onlyPicked ? new ArrayList<>(picked) : null, draft);
        sendNoteAt = Util.getMillis();
        if (r.error() != null) {
            sendNote = sentence(r.error());
            sendBad = true;
        } else {
            draft = "";
            HontunTextBox b = boxes.get("compose");
            if (b != null) b.text("");
            sendBad = r.skipped() > 0;
            sendNote = sendBad ? ServerPages.plural(r.skipped(), "bot", "bots") + " could not send it, the console shows why." : null;
        }
        rebuild();
    }

    private void togglePick(int id) {
        if (!picked.remove(id)) picked.add(id);
        click();
        rebuild();
    }

    private void pickAll(boolean on, List<Squad.View> list) {
        picked.clear();
        if (on) for (Squad.View v : list) picked.add(v.id());
        click();
        rebuild();
    }

    private void setTarget(String v) {
        String err = Squad.target(v);
        targetError = err == null ? null : sentence(err);
        targetErrorAt = Util.getMillis();
    }

    private int nameW() {
        return Math.min(150, vw / 3);
    }

    private static void subHead(Doc d, String title, String sum, int w) {
        d.add(new Doc.Gap(ServerPages.t6(14, 16, 14, 16, 14, 12)));
        Doc.Line h = ServerPages.head(title);
        if (sum != null) ServerPages.sum(h, sum, Paint.sub(), w - h.cur);
        d.add(h);
    }

    private static String squadSum(int n, int pending) {
        String s = ServerPages.plural(n, "bot", "bots");
        return pending > 0 ? s + ", " + pending + " starting" : s;
    }

    private Doc.Line joinRow(Doc d, int w, Setting<Integer> count, String blocked) {
        Component[] o = opts("Join");
        int bw = choiceW(o), sw = sliderW(w), gap = ServerPages.t6(8, 8, 8, 6, 6, 12);
        boolean off = blocked != null;
        Doc.Line l = row("Join bots", off ? ServerPages.or(blocked, "Bots cannot join right now") : "How many join at a time", sw + gap + bw, w);
        slider(l, w - bw - gap - sw, sw, count, 1, 32, 1, "bot", "bots");
        l.choice(w - bw, "join", o, -1, off, i -> joinBots());
        d.add(l);
        return l;
    }

    private Doc.Line memberRow(Doc d, int w, Squad.View v) {
        Component afkLabel = Paint.c("AFK"), logLabel = Paint.c("Log");
        int cw = Paint.checkW(), lgap = ServerPages.t6(6, 5, 5, 5, 5, 6), rgap = ServerPages.t6(12, 12, 12, 12, 12, 18);
        int lx = w - Paint.w(Paint.c("Leave")), cx = lx - rgap - cw, ax = cx - lgap - Paint.w(afkLabel);
        int gx = ax - lgap - Paint.w(logLabel);
        int sx = cw + ServerPages.t6(8, 8, 8, 8, 8, 10);
        int lw = Math.max(40, gx - 14 - sx);
        int bot = v.id();
        boolean afk = v.afk();
        Doc.Line l = new Doc.Line(rowH());
        l.check(0, "pick:" + bot, picked.contains(bot), false, () -> togglePick(bot));
        Doc.Span id = new Doc.Span(sx, Paint.c("#" + bot), Paint.dim(), Doc.TEXT).dy(labelDy());
        l.add(id);
        int nx = sx + id.width() + 4;
        l.add(new Doc.Span(nx, Paint.c(v.name()), v.ready() ? Paint.text() : Paint.dim(), Doc.TEXT).max(Math.max(20, gx - 14 - nx)).dy(labelDy()));
        String status = v.status();
        if (status != null && !status.isBlank()) l.add(new Doc.Span(sx, Paint.sm(status), Paint.dim(), Doc.TEXT).max(lw).dy(descDy()));
        l.ruleTop = ServerPages.rowRules();
        l.add(new Doc.Span(gx, logLabel, consoleBot == bot ? Paint.acc() : Paint.sub(), Doc.TEXT).on(() -> openBotLog(bot)));
        l.add(new Doc.Span(ax, afkLabel, Paint.sub(), Doc.TEXT).on(() -> toggleAfk(bot, !afk)));
        l.check(cx, "afk:" + bot, afk, false, () -> toggleAfk(bot, !afk));
        l.link(lx, "Leave", () -> leaveBot(bot));
        l.act = () -> togglePick(bot);
        botRows.put(l, new int[]{bot, gx - 7});
        d.add(l);
        return l;
    }

    private Doc.Line targetRow(Doc d, int w) {
        String t = Squad.target();
        Component clear = Paint.c("Clear");
        int cw = Paint.w(clear), gap = ServerPages.t6(10, 10, 10, 10, 10, 12);
        Doc.Line l = fieldRow(d, w, "Target", "Player the bots go after, empty for none", "target", nameW(), gap + cw,
                new FieldSpec(() -> Squad.target(), this::setTarget, PLAYER_CHAR, 16, false, false, "Player name", HontunIcons.PERSON, false, true));
        if (t != null && !t.isBlank()) l.link(w - cw, "Clear", this::clearTarget);
        else l.add(new Doc.Span(w - cw, clear, Paint.dim(), Doc.TEXT));
        return l;
    }

    private static String sentence(String s) {
        String t = s.strip();
        if (t.isEmpty()) return "The bots could not join.";
        return Character.isLetterOrDigit(t.charAt(t.length() - 1)) ? t + "." : t;
    }

    private void joinBots() {
        click();
        String err = Squad.join(bs().joinCount.get());
        joinError = err == null ? null : sentence(err);
        joinErrorAt = Util.getMillis();
        rebuild();
    }

    private void leaveBot(int id) {
        Squad.leave(id);
        click();
        rebuild();
    }

    private void leaveAllBots() {
        Squad.leaveAll();
        click();
        rebuild();
    }

    private void toggleAfk(int id, boolean on) {
        Squad.afk(id, on);
        click();
        rebuild();
    }

    private void clearTarget() {
        dropLive();
        targetError = null;
        Squad.target(null);
        click();
        rebuild();
    }

    private void commitLive(boolean force) {
        HontunTextBox b = liveBox;
        if (b != null && (force || getFocused() != b)) {
            FieldSpec spec = liveSpec;
            liveBox = null;
            liveSpec = null;
            if (!b.getValue().equals(value(spec))) {
                spec.set().accept(b.getValue());
                rebuildSoon = true;
            }
        }
        if (liveBox == null && getFocused() instanceof HontunTextBox f) {
            for (Map.Entry<String, HontunTextBox> e : boxes.entrySet()) {
                if (e.getValue() != f) continue;
                FieldSpec spec = specs.get(e.getKey());
                if (spec != null && spec.live()) {
                    liveBox = f;
                    liveSpec = spec;
                }
                break;
            }
        }
    }

    private void dropLive() {
        if (liveBox != null && getFocused() == liveBox) setFocused(null);
        liveBox = null;
        liveSpec = null;
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        HontunTextBox compose = boxes.get("compose");
        if (compose != null && getFocused() == compose && e.isConfirmation()) {
            sendDraft(!picked.isEmpty(), false);
            return true;
        }
        if (liveBox != null && getFocused() == liveBox && e.isConfirmation()) {
            setFocused(null);
            commitLive(true);
            rebuild();
            return true;
        }
        return super.keyPressed(e);
    }

    private void syncFields() {
        commitLive(false);
        Map<String, Doc.Field> want = new HashMap<>();
        for (Doc.Field f : doc.fields) want.put(f.id(), f);
        String refocus = null;
        int caret = 0;
        for (Iterator<Map.Entry<String, HontunTextBox>> it = boxes.entrySet().iterator(); it.hasNext(); ) {
            Map.Entry<String, HontunTextBox> e = it.next();
            Doc.Field f = want.get(e.getKey());
            HontunTextBox b = e.getValue();
            if (f == null || b.boxW() != f.w() || b.boxH() != f.h()) {
                if (getFocused() == b) {
                    if (f != null) {
                        refocus = e.getKey();
                        caret = b.getCursorPosition();
                    }
                    setFocused(null);
                }
                if (b == liveBox) commitLive(true);
                removeWidget(b);
                it.remove();
                offState.remove(e.getKey());
            }
        }
        for (Doc.Field f : doc.fields) {
            FieldSpec spec = specs.get(f.id());
            if (spec == null) continue;
            HontunTextBox b = boxes.get(f.id());
            if (b == null) {
                b = spec.bare() ? HontunTextBox.field(font, 0, 0, f.w(), f.h(), f.id()) : HontunTextBox.plain(font, 0, 0, f.w(), f.h(), f.id());
                if (spec.glyph() >= 0) b.glyph(spec.glyph());
                b.maxLength(spec.max());
                b.filter(spec.filter());
                if (spec.masked()) b.masked();
                b.placeholder(spec.hint());
                boxes.put(f.id(), b);
                addRenderableWidget(b);
                offState.remove(f.id());
            }
            boolean off = spec.off();
            Boolean was = offState.get(f.id());
            if (was == null || was != off) {
                offState.put(f.id(), off);
                bind(b, spec, off);
            } else if (spec.live() && !off && getFocused() != b && !b.getValue().equals(value(spec))) {
                bind(b, spec, false);
            }
            b.active = !off;
            b.setEditable(!off);
            if (off && getFocused() == b) {
                setFocused(null);
            } else if (!off && f.id().equals(refocus)) {
                setFocused(b);
                b.moveCursorTo(caret, false);
            }
        }
    }

    private static String value(FieldSpec spec) {
        String v = spec.get().get();
        return v == null ? "" : v;
    }

    private void bind(HontunTextBox b, FieldSpec spec, boolean off) {
        b.onChange(v2 -> {});
        b.text(off ? "" : value(spec));
        if (!off && !spec.live()) {
            b.onChange(v2 -> {
                spec.set().accept(v2);
                rebuildSoon = true;
            });
        }
    }

    private boolean rebuildSoon;
    private final Map<String, Boolean> offState = new HashMap<>();

    private void placeFields() {
        Map<String, Doc.Field> by = new HashMap<>();
        for (Doc.Field f : doc.fields) by.put(f.id(), f);
        for (Map.Entry<String, HontunTextBox> e : boxes.entrySet()) {
            Doc.Field f = by.get(e.getKey());
            HontunTextBox b = e.getValue();
            if (f == null) {
                b.visible = false;
                continue;
            }
            Doc.Item a = f.anchor();
            int x = vx + f.x(), y = vy - (int) scroll + a.y + (a.h - f.h()) / 2;
            b.setX(x + b.getX() - b.boxX());
            b.setY(y + b.getY() - b.boxY());
            b.visible = y >= vy && y + b.boxH() <= vy + vh;
        }
    }

    private int clipPad() {
        return HontunTheme.smog() ? 4 : Paint.pad();
    }

    private boolean inDoc(double mx, double my) {
        int cp = clipPad();
        return mx >= vx - cp && mx < vx + vw + cp && my >= vy && my < vy + vh;
    }

    private int navX() {
        return ax + ServerPages.t6(0, 0, 0, 8, 6, 14);
    }

    private int navW() {
        return ServerPages.t6(sbW, 120, 150, 124, 136, 122);
    }

    private static int navH() {
        return Paint.term() ? 18 : 20;
    }

    private boolean navHit(double mx, double my, int y) {
        int x = navX();
        return mx >= x && mx < x + navW() && my >= y && my < y + navH();
    }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(scroll, Math.max(0, doc.height - vh)));
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractBackground(g, mx, my, delta);
        if (Paint.vanilla()) {
            HontunCards.vanillaListBackground(g, 0, contentTop(), width, bandBottom() - contentTop(), 0);
            HontunCards.vanillaSeparators(g, 0, contentTop(), bandBottom(), width);
            g.text(font, getTitle(), width / 2 - font.width(getTitle()) / 2, 12, 0xFFFFFFFF, true);
        }
        if (Paint.term()) {
            TerminalWidgets.panel(g, ax, ay, 150, ah);
            TerminalWidgets.panel(g, ax + 154, ay, aw - 154, 44);
            TerminalWidgets.panel(g, ax + 154, ay + 48, aw - 154, ah - 48);
            new TerminalWidgets.Px().hline(ax, ax + 150, ay + 43, TerminalWidgets.line()).submit(g);
        }
        drawSidebar(g, mx, my);
        drawRules(g);
        drawHeader(g);

        int cp = clipPad();
        g.enableScissor(vx - cp, vy, vx + vw + cp, vy + vh);
        int oy = vy - (int) scroll;
        for (Doc.Item it : doc.all()) {
            if (oy + it.y + it.h < vy || oy + it.y > vy + vh) continue;
            it.draw(g, vx, oy, mx, my);
        }
        g.disableScissor();

        if (vh > 0 && doc.height > vh) {
            int th = Math.min(vh, Math.max(32, vh * vh / doc.height));
            int tt = vy + (int) ((vh - th) * (scroll / (doc.height - vh)));
            int sx = HontunTheme.smog() ? vx + vw - 7 : vx + vw + (Paint.pad() - Paint.scrollbarW()) / 2;
            Paint.scrollbar(g, sx, vy, vy + vh, tt, th);
        }
    }

    private void drawRules(GuiGraphicsExtractor g) {
        int t = contentTop();
        if (Paint.term()) return;
        if (HontunTheme.smog()) {
            Paint.sep(g, ax, ay + CARD_H + 4, aw);
        } else if (HontunTheme.modern2()) {
            int top = ay + CARD_H + 5;
            Paint.vsep(g, ax + sbW, top, ay + ah - top);
            Paint.divider(g, ax, ax + aw - 10, ay + CARD_H + 4);
        } else if (HontunTheme.modern1()) {
            g.fill(ax, t + 46, ax + aw, t + 47, HontunTheme.argb(0x70, HontunTheme.overlay0()));
            Paint.vsep(g, ax + 156, t + 47, contentBottom() - (t + 47));
        } else if (Paint.vanilla()) {
            Paint.sep(g, ax, t + 48, aw);
            Paint.vsep(g, ax + 148, t, 48);
            Paint.vsep(g, ax + 148, t + 50, ah - 50);
        } else {
            Paint.sep(g, ax, t + 48, aw);
        }
    }

    private void drawSidebar(GuiGraphicsExtractor g, int mx, int my) {
        int sc = 4, gw = Paint.iconW(Paint.CUBE);
        if (gw > 0) {
            g.pose().pushMatrix();
            int ix = logoX + (LOGO - (Paint.term() ? gw * 3 : 28)) / 2, iy = logoY + 2;
            g.pose().translate(ix, iy);
            float k = Paint.term() ? 3f : sc - 0.5f;
            g.pose().scale(k, k);
            Paint.icon(g, Paint.CUBE, 0, 0, Paint.acc());
            g.pose().popMatrix();
        }
        boolean icons = !Paint.term() && !Paint.vanilla();
        boolean shift = HontunTheme.modern2() || HontunTheme.modern1();
        int nx = navX(), nw = navW(), nh = navH();
        int iconX = ax + ServerPages.t6(12, 10, 8, 14, 0, 0);
        int labelX = ax + ServerPages.t6(27, 24, 23, 28, 12, 18);
        for (int[] n : nav) {
            Section s = Section.values()[n[0]];
            int y = n[1];
            boolean active = s == section;
            boolean hover = navHit(mx, my, y);
            Paint.navRow(g, nx, y, nw, nh, active, hover);
            int dx = active && shift ? 3 : 0;
            int ty = y + (nh - 8) / 2;
            if (icons) Paint.icon(g, s.icon, iconX + dx, ty, active ? Paint.acc() : Paint.dim());
            Paint.text(g, Paint.c(s.label), labelX + dx, ty, Paint.nav(active));
        }
    }

    private String accountPill() {
        BotSettings s = bs();
        if (s.account.get() == BotSettings.AccountMode.CURRENT) return "Your account";
        if (s.nameMode.get() == BotSettings.NameMode.CUSTOM) {
            String n = s.customName.get() == null ? "" : s.customName.get().strip();
            return BotNames.valid(n) ? n : "Random name";
        }
        return "Random name";
    }

    private String proxyPill() {
        BotSettings s = bs();
        BotProxy p = s.peekProxy();
        return switch (s.proxyMode.get()) {
            case NONE -> "Direct";
            case METEOR -> p != null ? "Meteor proxy" : "No Meteor proxy";
            case NAMED -> p != null && p.name() != null ? p.name() : p != null ? p.where() : "Proxy missing";
            case CUSTOM -> p != null ? "Custom " + (p.type() == BotProxy.Type.SOCKS4 ? "SOCKS4" : "SOCKS5") : "Custom not set";
            case FILE -> p != null ? "Proxy file" : "No proxies in file";
        };
    }

    private void drawHeader(GuiGraphicsExtractor g) {
        BotSettings s = bs();
        int x = hx, y = cardY + ServerPages.t6(4, 4, 4, 2, 2, 4);
        boolean squad = section == Section.BOTS;
        String head = squad ? "Squad bots" : "Scout bot";
        Component title = HontunTheme.smog() ? Paint.lg(head) : Paint.c(head);
        Paint.text(g, title, x, y, Paint.text());
        Component sub = Paint.sm(squad ? "Join with these settings" : "Used on the next scan");
        Paint.text(g, sub, x + Paint.w(title) + 8, y + (HontunTheme.smog() ? 1 : 0), Paint.dim());
        int py = y + ServerPages.t6(16, 17, 17, 18, 18, 16);
        int right = ax + aw - 10;
        String packs = s.resourcePack.get() == BotSettings.PackMode.DECLINE ? "Decline packs" : "Bypass packs";
        String[] pills = squad ? new String[]{proxyPill(), packs} : new String[]{accountPill(), proxyPill(), packs, scansPill()};
        int proxyAt = squad ? 0 : 1;
        boolean missing = s.proxyMissing();
        for (int i = 0; i < pills.length; i++) {
            Component c = Paint.c(pills[i]);
            int tone = i == proxyAt && missing ? Paint.DIM : i == 0 ? Paint.ACC : Paint.NORMAL;
            int pw = Paint.pillWidth(c, tone, -1);
            if (x + pw > right) break;
            Paint.pill(g, c, x, py, tone, -1);
            x += pw + 6;
        }
    }

    private String scansPill() {
        BotSettings s = bs();
        int on = (s.scanPlugins.get() ? 1 : 0) + (s.scanBypass.get() ? 1 : 0) + (s.scanRoster.get() ? 1 : 0) + (s.scanQuery.get() ? 1 : 0);
        return on == 0 ? "No scans" : on == 4 ? "All scans" : on + " of 4 scans";
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        if (rebuildSoon) {
            rebuildSoon = false;
            rebuild();
        }
        placeFields();
        super.extractRenderState(g, mx, my, delta);
        if (inDoc(mx, my) && dragKey == null) {
            Doc.Line l = doc.lineAt(vx, vy - (int) scroll, mx, my);
            Doc.Tip tip = null;
            int[] bot = l == null ? null : botRows.get(l);
            if (bot != null && mx < vx + l.x + bot[1]) {
                BotCard.hover(g, bot[0], mx, my, width - 4, height - 4);
            } else if (l != null) {
                for (Doc.Span s : l.spans) {
                    if (Doc.control(s.kind)) continue;
                    Doc.Tip t = s.tooltip();
                    if (t != null && mx >= s.ax && mx < s.ax + s.width() && my >= s.ay - 1 && my < s.ay + 10) {
                        tip = t;
                        break;
                    }
                }
                if (tip == null) tip = l.tip;
            }
            if (tip != null) Paint.tooltip(g, tip, mx, my, ax, ay, ax + aw, ay + ah);
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        double mx = e.x(), my = e.y();
        if (super.mouseClicked(e, doubleClick)) return true;
        if (getFocused() instanceof HontunTextBox) setFocused(null);
        if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        for (int[] n : nav) {
            if (navHit(mx, my, n[1])) {
                setSection(Section.values()[n[0]]);
                return true;
            }
        }
        if (onScrollbar(mx, my)) {
            int th = thumbH(), tt = thumbTop();
            if (my < tt || my >= tt + th) setScrollFromThumb((int) my - th / 2, th);
            draggingBar = true;
            dragOffset = my - thumbTop();
            return true;
        }
        if (!inDoc(mx, my)) return false;
        int oy = vy - (int) scroll, ix = (int) mx, iy = (int) my;
        Doc.Span sp = doc.spanAt(vx, oy, ix, iy);
        if (sp != null && sp.kind == Doc.CHOICE) {
            if (sp.pick == null) return true;
            int idx = Paint.choiceAt(sp, ix);
            if (idx >= 0) {
                Doc.pressKey = sp.key;
                sp.pick.accept(idx);
            }
            return true;
        }
        if (sp != null && sp.kind == Doc.SLIDER) {
            if (sp.slide == null) return true;
            dragKey = sp.key;
            dragX = sp.ax;
            dragW = sp.sw;
            dragSlide = sp.slide;
            Doc.pressKey = sp.key;
            slide(mx);
            return true;
        }
        if (sp != null && sp.act != null) {
            Doc.pressKey = sp.key;
            sp.act.run();
            return true;
        }
        Doc.Line l = doc.lineAt(vx, oy, ix, iy);
        if (l != null && l.act != null) {
            for (Doc.Span s : l.spans) {
                if (s.kind != Doc.CHECK) continue;
                Doc.pressKey = s.key;
                break;
            }
            l.act.run();
            return true;
        }
        return false;
    }

    private void slide(double mx) {
        if (dragSlide == null || dragW <= 8) return;
        double f = (mx - dragX - 4) / (dragW - 8);
        dragSlide.accept(Math.max(0, Math.min(1, f)));
    }

    private boolean onScrollbar(double mx, double my) {
        if (vh <= 0 || doc.height <= vh) return false;
        int sx = HontunTheme.smog() ? vx + vw - 7 : vx + vw + (Paint.pad() - Paint.scrollbarW()) / 2;
        return mx >= sx - 3 && mx < sx + Paint.scrollbarW() + 3 && my >= vy && my < vy + vh;
    }

    private int thumbH() {
        if (doc.height <= 0) return vh;
        return Math.min(vh, Math.max(32, vh * vh / doc.height));
    }

    private int thumbTop() {
        if (doc.height <= vh) return vy;
        return vy + (int) ((vh - thumbH()) * (scroll / (doc.height - vh)));
    }

    private void setScrollFromThumb(int tt, int th) {
        int range = vh - th;
        scroll = range <= 0 ? 0 : (Math.max(vy, Math.min(tt, vy + range)) - vy) / (double) range * (doc.height - vh);
        clampScroll();
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (draggingBar) {
            setScrollFromThumb((int) (e.y() - dragOffset), thumbH());
            return true;
        }
        if (dragKey != null) {
            slide(e.x());
            return true;
        }
        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        Doc.pressKey = null;
        if (draggingBar) {
            draggingBar = false;
            return true;
        }
        if (dragKey != null) {
            dragKey = null;
            dragSlide = null;
            click();
            return true;
        }
        return super.mouseReleased(e);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        if (inDoc(mx, my)) {
            scroll -= sy * 20;
            clampScroll();
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    protected boolean opaqueBackdrop() {
        return minecraft.level == null;
    }

    @Override
    public void tick() {
        super.tick();
        commitLive(false);
        if (dragKey != null) return;
        if (section == Section.BOTS && (Squad.version() != squadVersion || Squad.consoleVersion() != consoleSeen)) rebuild();
        else if (Util.getMillis() - builtAt > 1000) rebuild();
    }

    @Override
    public void removed() {
        commitLive(true);
        Doc.pressKey = null;
        bs().save();
        super.removed();
    }
}
