package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.NativeImage;
import cz.honzasik.hontun.gui.screen.HontunScreen;
import cz.honzasik.hontun.gui.widget.HontunCards;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.gui.widget.HontunTextBox;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import cz.honzasik.hontun.utils.ChannelPayloads;
import cz.honzasik.hontun.utils.HontunServerCard;
import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.utils.OpenPath;
import cz.honzasik.hontun.utils.TrafficMeter;
import meteordevelopment.meteorclient.utils.Utils;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import com.mojang.blaze3d.platform.InputConstants;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

public final class ServerInfoScreen extends HontunScreen {
    public enum Page {
        OVERVIEW("Overview", Paint.OVERVIEW), SOFTWARE("Software", Paint.SOFTWARE), ANTICHEAT("Anticheat", Paint.ANTICHEAT),
        VERSION("Version", Paint.VERSION), PLUGINS("Plugins", Paint.PLUGINS), PLAYERS("Players", Paint.PLAYERS),
        WORLD("World", Paint.WORLD), SEED("Seed", Paint.CUBE),
        CONNECTION("Connection", Paint.CONNECTION), CHANNELS("Channels", Paint.CHANNELS), COOKIES("Cookies", Paint.COOKIES),
        TRAFFIC("Traffic", Paint.TRAFFIC), ACTIVITY("Activity", Paint.CLOCK);

        final String label;
        final int icon;

        Page(String label, int icon) {
            this.label = label;
            this.icon = icon;
        }
    }

    private static final Page[][] GROUPS = {
        {Page.OVERVIEW},
        {Page.SOFTWARE, Page.ANTICHEAT, Page.VERSION},
        {Page.PLUGINS, Page.PLAYERS, Page.WORLD, Page.SEED},
        {Page.CONNECTION, Page.TRAFFIC, Page.CHANNELS, Page.COOKIES, Page.ACTIVITY}
    };
    private static final String[] GROUP_NAMES = {null, "Detection", "Server", "Network"};
    private static final Identifier UNKNOWN_ICON = Identifier.withDefaultNamespace("textures/misc/unknown_server.png");
    private static final int CARD_W = 305, CARD_H = 36, LOGO = 32;
    private static final long MARK_MS = 1600L;

    static String perms = "unknown";

    Page page;
    String query = "";
    String channel;
    boolean hex, whole;
    int evTab = 0;
    boolean evBuiltin = true, evConfig = true;
    int actTab;
    boolean sinceOpen;
    final Set<String> trafficOpen = new HashSet<>();
    final Map<Page, String> counts = new EnumMap<>(Page.class);
    final Map<Page, ChangeText.Badge> changed = new EnumMap<>(Page.class);
    ServerPages.Shown shown;

    private boolean viewer;
    private int pathW;
    private Doc doc = new Doc();
    private double scroll;
    private static final int PEEK = 48;
    private int hold;
    private boolean draggingBar;
    private double dragOffset;
    private int ax, ay, aw, ah, sbW, hx, vx, vy, vw, vh, cardY, logoX, logoY;
    private int navTop, navBot, navMax, navScroll;
    private final List<int[]> nav = new ArrayList<>();
    private final List<Button> pageButtons = new ArrayList<>();
    private final List<Doc.Btn> pageSpecs = new ArrayList<>();
    private final List<int[]> pageSpots = new ArrayList<>();
    private HontunTextBox search;
    private Button copyButton, saveButton;
    private int addrX = -1, addrR, addrY;
    private long copiedAt, builtAt, doneAt, savedAt, viewerAt, closeAt;
    private int flashX, flashY;
    private String doneLabel;
    private FaviconTexture favicon;
    private boolean faviconTried;
    private boolean saveFailed;
    private String savedPath;
    private ServerMenu menu;
    private PageSearch finder;
    private PageSearch.Box finderBox;
    private PackBrowser browser;
    private PackBrowser.Box browserBox;
    private Predicate<Doc.Subject> markWant;
    private PageSearch.Hit markHit;
    private List<Doc.Spot> marks = List.of();
    private long markAt;

    public ServerInfoScreen(Page page) {
        super(Component.literal("Server"), null);
        this.page = page;
    }

    public static void open(Page page, String permsText) {
        if (permsText != null) perms = permsText;
        Utils.screenToOpen = new ServerInfoScreen(page);
    }

    ServerData server() {
        return minecraft.getCurrentServer();
    }

    void setPage(Page p) {
        page = p;
        scroll = 0;
        hold = 0;
        draggingBar = false;
        viewer = false;
        menu = null;
        finder = null;
        if (browser != null) browser.close();
        browser = null;
        unmark();
        rebuildWidgets();
    }

    void browse(UUID pack) {
        menu = null;
        finder = null;
        draggingBar = false;
        browser = new PackBrowser(this, pack);
        rebuildWidgets();
    }

    private void closeBrowser() {
        browser.close();
        browser = null;
        rebuildWidgets();
    }

    void rebuildBrowser() {
        rebuildWidgets();
    }

    Button put(Button b) {
        return addRenderableWidget(b);
    }

    void drop(Button b) {
        removeWidget(b);
    }

    void clicked() {
        click();
    }

    int pageWidth() {
        return vw;
    }

    void copied(String s, int mx, int my) {
        copy(s);
        Doc.flashKey = "menu";
        Doc.flashAt = Util.getMillis();
        flashX = mx;
        flashY = my;
    }

    void show(Page p, Predicate<Doc.Subject> want) {
        setPage(p);
        mark(want, null);
    }

    private void go(PageSearch.Hit hit) {
        click();
        setPage(hit.page());
        Doc.Subject s = hit.subject();
        if (hit.page() == Page.CHANNELS && s != null && ChannelPayloads.has(s.name())) {
            channel = s.name();
            whole = false;
            rebuild();
        }
        if (mark(s == null ? null : s::same, hit)) return;
        query = "";
        evTab = 0;
        evBuiltin = true;
        evConfig = true;
        actTab = 0;
        sinceOpen = true;
        if (search != null) search.setValue("");
        rebuild();
        mark(s == null ? null : s::same, hit);
    }

    private boolean mark(Predicate<Doc.Subject> want, PageSearch.Hit hit) {
        markWant = want;
        markHit = hit;
        markAt = Util.getMillis();
        findMarks();
        if (marks.isEmpty()) return false;
        int top = Integer.MAX_VALUE, h = 0;
        for (Doc.Spot m : marks) {
            if (m.y() >= top) continue;
            top = m.y();
            h = m.h();
        }
        if (top < scroll || top + h > scroll + vh) scroll = top - Math.max(0, (vh - h) / 3);
        clampScroll();
        return true;
    }

    void showChannel(String name) {
        double at = scroll;
        int before = channelY(name);
        String space = space(name);
        boolean open = channel != null && space(channel).equals(space);
        channel = name.equals(channel) ? null : name;
        whole = false;
        hold = 0;
        rebuild();
        int after = channelY(name);
        if (before >= 0 && after >= 0) at += after - before;
        if (doc.opened != null) {
            int top = doc.place(doc.opened)[1], part = open ? PEEK : vh * 3 / 5;
            int need = !open && picks(space) > 1 ? part : Math.min(doc.opened.h, part);
            if (top + need > at + vh) at = after < 0 ? top + need - vh : Math.min(top + need - vh, after - 4);
        }
        scroll = Math.max(0, at);
        hold = (int) Math.ceil(scroll) + vh;
        doc.height = Math.max(doc.height, hold);
        clampScroll();
    }

    private static String space(String channel) {
        return channel.substring(0, Math.max(0, channel.indexOf(':')));
    }

    private int picks(String space) {
        Set<String> names = new HashSet<>();
        doc.spots(s -> s.of() == Doc.Of.CHANNEL && space(s.name()).equals(space) && ChannelPayloads.has(s.name()) && names.add(s.name()));
        return names.size();
    }

    private int channelY(String name) {
        List<Doc.Spot> at = doc.spots(Doc.Subject.channel(name)::same);
        return at.isEmpty() ? -1 : at.getFirst().y();
    }

    private void release() {
        hold = Math.min(hold, (int) Math.ceil(scroll) + vh);
    }

    private void unmark() {
        markWant = null;
        markHit = null;
        marks = List.of();
    }

    private void findMarks() {
        if (markWant == null && markHit == null) return;
        marks = markWant != null ? doc.spots(markWant) : List.of();
        if (!marks.isEmpty() || markHit == null) return;
        PageSearch.Hit hit = markHit;
        String space = hit.page() == Page.CHANNELS && hit.title().contains(":") ? hit.title().substring(0, hit.title().indexOf(':')) : null;
        List<Doc.Spot> same = new ArrayList<>(), near = new ArrayList<>();
        doc.walk((it, x, y) -> {
            Doc.Spot spot = new Doc.Spot(x, y, it.w, it.h);
            if (!hit.copy().isEmpty() && it.copy().equals(hit.copy())) same.add(spot);
            if (!(it instanceof Doc.Line l) || l.spans.isEmpty()) return;
            String first = l.spans.getFirst().text.getString().strip();
            if (!first.isEmpty() && (first.equals(hit.title()) || first.equals(space))) near.add(spot);
        });
        List<Doc.Spot> found = same.isEmpty() ? near : same;
        marks = found.isEmpty() ? List.of() : List.of(found.getFirst());
    }

    private void drawMarks(GuiGraphicsExtractor g, int oy) {
        long t = Util.getMillis() - markAt;
        if (marks.isEmpty() || t >= MARK_MS) return;
        float a = t < MARK_MS / 2 ? 1f : 1f - (t - MARK_MS / 2) / (MARK_MS / 2f);
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        int fill = Paint.fade(Paint.accent(), 0.28f * a), edge = Paint.fade(Paint.accent(), 0.9f * a);
        for (Doc.Spot m : marks) {
            int x0 = vx + m.x(), y0 = oy + m.y(), x1 = x0 + m.w(), y1 = y0 + m.h();
            if (y1 < vy || y0 > vy + vh || x1 - x0 < 2 || y1 - y0 < 2) continue;
            b.fill(x0 + 1, y0 + 1, x1 - 1, y1 - 1, fill);
            b.fill(x0, y0, x1, y0 + 1, edge);
            b.fill(x0, y1 - 1, x1, y1, edge);
            b.fill(x0, y0 + 1, x0 + 1, y1 - 1, edge);
            b.fill(x1 - 1, y0 + 1, x1, y1 - 1, edge);
        }
        b.flush();
    }

    private void openFinder() {
        String start = search != null && search.isFocused() ? query : "";
        menu = null;
        draggingBar = false;
        finder = new PageSearch(this, start);
        rebuildWidgets();
    }

    private void closeFinder() {
        finder = null;
        rebuildWidgets();
    }

    @Override
    protected void setInitialFocus() {
        if (finderBox != null) setFocused(finderBox);
        else if (browserBox != null) setFocused(browserBox);
        else super.setInitialFocus();
    }

    private boolean covered() {
        return viewer || menu != null || finder != null || browser != null;
    }

    void copy(String s) {
        minecraft.keyboardHandler.setClipboard(s);
    }

    private void flash(String key, double mx, double my) {
        Doc.flashKey = key;
        Doc.flashAt = Util.getMillis();
        flashX = (int) mx;
        flashY = (int) my;
        click();
    }

    private void click() {
        AbstractWidget.playButtonClickSound(minecraft.getSoundManager());
    }

    private static String doneText(String label) {
        return switch (label) {
            case "Copy" -> "Copied";
            case "Save to file" -> "Saved";
            default -> null;
        };
    }

    private boolean done(Doc.Btn spec) {
        return spec.label().equals(doneLabel) && Util.getMillis() - doneAt < 1500;
    }

    private static float easeOut(float t) {
        float u = 1 - Math.max(0f, Math.min(1f, t));
        return 1 - u * u * u;
    }

    private float viewerProgress() {
        long now = Util.getMillis();
        if (viewer) return easeOut((now - viewerAt) / 220f);
        float t = (now - closeAt) / 150f;
        return t < 1 ? 1 - t * t : 0;
    }

    private void openViewer() {
        viewer = true;
        finder = null;
        viewerAt = Util.getMillis();
        click();
        rebuildWidgets();
    }

    private void closeViewer() {
        viewer = false;
        closeAt = Util.getMillis();
        rebuildWidgets();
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
        int groupStep = ServerPages.t6(20, 22, 22, 22, 20, 24), step = ServerPages.t6(22, 22, 22, 22, 20, 18);
        for (int gi = 0; gi < GROUPS.length; gi++) {
            if (GROUP_NAMES[gi] != null) y += groupStep;
            for (Page p : GROUPS[gi]) {
                nav.add(new int[]{p.ordinal(), y});
                y += step;
            }
        }

        int cbx = ax + ServerPages.t6(0, 0, 0, 8, 8, 8);
        int cby = ServerPages.t6(bot - 20, bot - 16, bot - 16, band - 34, band - 26, ay + ah - 22);
        int cbw = ServerPages.t6(sbW, 120, 150, 124, 132, 134), cbh = ServerPages.t6(20, 16, 16, 20, 20, 16);
        copyButton = addRenderableWidget(Button.builder(Component.literal("Copy as text"), b -> copyAll())
                .bounds(cbx, cby, cbw, cbh).build());
        placeNav(y - step + navH(), cby - 4);

        search = null;

        saveButton = null;
        if (viewer) {
            int[] r = viewerRect();
            saveButton = addRenderableWidget(Button.builder(Component.literal("Save PNG"), b -> saveIcon())
                    .bounds(r[0] + 10, r[1] + r[3] - 24, 70, 16).build());
        }

        pageButtons.clear();
        menu = null;
        rebuild();

        finderBox = finder == null ? null : addRenderableWidget(finder.place(vx, scrimTop() + 6, vw, ay + ah));
        if (finderBox != null) setFocused(finderBox);

        PackBrowser.Box field = browser == null ? null : browser.place(vx, vy + Math.min(10, vh / 24), vw, vy + vh);
        browserBox = field == null || viewer ? null : addRenderableWidget(field);
        if (browserBox != null) setFocused(browserBox);
    }

    private void placeNav(int end, int bottom) {
        navTop = nav.getFirst()[1] - 2;
        navBot = bottom;
        navMax = Math.max(0, end - bottom);
        for (int[] n : nav) {
            if (n[0] != page.ordinal()) continue;
            navScroll = Math.max(n[1] + navH() - navBot, Math.min(navScroll, n[1] - navTop));
        }
        navScroll = Math.max(0, Math.min(navScroll, navMax));
        for (int[] n : nav) n[1] -= navScroll;
    }

    void rebuild() {
        int focus = minecraft.getLastInputType().isKeyboard() ? pageButtons.indexOf(getFocused()) : -1;
        for (Button b : pageButtons) removeWidget(b);
        pageButtons.clear();
        pageSpecs.clear();
        pageSpots.clear();
        doc = buildDoc(vw);
        if (HontunTheme.smog() && doc.height > vh) doc = buildDoc(vw - 9);
        doc.height = Math.max(doc.height, hold);
        clampScroll();
        for (Doc.Btn spec : doc.buttons) {
            Button b = Button.builder(Component.literal(spec.label()), x -> {
                        if (spec.act() == null) return;
                        saveFailed = false;
                        spec.act().run();
                        if (!saveFailed && doneText(spec.label()) != null) {
                            doneLabel = spec.label();
                            doneAt = Util.getMillis();
                        }
                    })
                    .bounds(0, 0, spec.width(), btnH()).build();
            b.active = spec.act() != null;
            pageButtons.add(addRenderableWidget(b));
            pageSpecs.add(spec);
            pageSpots.add(doc.place(spec.anchor()));
        }
        if (focus >= 0 && focus < pageButtons.size()) setFocused(pageButtons.get(focus));
        syncSearch();
        findMarks();
        if (browser != null) browser.again();
        builtAt = Util.getMillis();
    }

    private Doc buildDoc(int w) {
        counts.clear();
        changed.clear();
        Doc d;
        try {
            d = ServerPages.build(this, w);
        } catch (Throwable t) {
            d = new Doc();
            d.add(new Doc.Para(Paint.c("Could not build this page: " + t), Paint.red(), 0));
        }
        d.layout(w, 16);
        return d;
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
        if (navMax > 0 && (my < navTop || my >= navBot)) return false;
        int x = navX();
        return mx >= x && mx < x + navW() && my >= y && my < y + navH();
    }

    private int scrimTop() {
        return HontunTheme.modern2() ? vy + 1 : vy;
    }

    private void syncSearch() {
        Doc.Item a = doc.searchAnchor;
        if (a == null || doc.searchW <= 0 || doc.searchH <= 0) {
            if (search != null) removeWidget(search);
            search = null;
            return;
        }
        if (search != null && search.boxW() == doc.searchW && search.boxH() == doc.searchH) return;
        boolean focused = search != null && search.isFocused();
        if (search != null) removeWidget(search);
        search = HontunTextBox.search(font, vx + doc.searchX, vy + a.y, doc.searchW, doc.searchH, "Search players");
        search.setHint(searchHint());
        search.setValue(query);
        search.setResponder(s -> {
            if (s.equals(query)) return;
            query = s;
            scroll = 0;
            rebuild();
        });
        addRenderableWidget(search);
        if (focused) setFocused(search);
    }

    private static Component searchHint() {
        Component c = Paint.c("Search players");
        if (Paint.vanilla() || HontunTheme.hvanilla()) return c.copy().withStyle(EditBox.SEARCH_HINT_STYLE);
        return c.copy().withColor(Paint.dim() & 0xFFFFFF);
    }

    void clearSearch() {
        query = "";
        scroll = 0;
        if (search != null) search.setValue("");
        rebuild();
    }

    private void placeSearch() {
        if (search == null) return;
        Doc.Item a = doc.searchAnchor;
        if (a == null) {
            search.visible = false;
            return;
        }
        int x = vx + doc.searchX, y = vy - (int) scroll + a.y;
        search.setX(x + search.getX() - search.boxX());
        search.setY(y + search.getY() - search.boxY());
        search.visible = !viewer && finder == null && browser == null && y >= vy && y + search.boxH() <= vy + vh;
    }

    private static int btnH() {
        return HontunTheme.hvanilla() || Paint.vanilla() ? 20 : 16;
    }

    private void clampScroll() {
        scroll = Math.max(0, Math.min(scroll, Math.max(0, doc.height - vh)));
    }

    private void copyAll() {
        ServerData s = server();
        String head = "Server: " + (s != null ? s.ip : "singleplayer") + "\n" + page.label + "\n";
        copy(head + (browser != null ? browser.text() : doc.copy()));
        copiedAt = Util.getMillis();
    }

    private int viewerIcon() {
        int room = Math.min(ay + ah - scrimTop() - 56, vw - 20);
        return room >= 256 ? 256 : room >= 192 ? 192 : room >= 128 ? 128 : room >= 64 ? 64 : room >= 48 ? 48 : 32;
    }

    private int[] viewerRect() {
        int w = Math.min(276, Math.max(200, vw)), h = viewerIcon() + 56, top = scrimTop();
        int cx = vx + vw / 2, cy = (top + ay + ah) / 2;
        return new int[]{cx - w / 2, Math.max(top, cy - h / 2), w, h};
    }

    private Path iconPath() {
        ServerData s = server();
        String name = (s != null ? s.ip : "server").replaceAll("[^A-Za-z0-9._-]", "_") + ".png";
        return FabricLoader.getInstance().getGameDir().resolve("hontun").resolve("icons").resolve(name);
    }

    private void saveIcon() {
        ServerData s = server();
        byte[] bytes = s != null ? s.getIconBytes() : null;
        if (bytes == null) return;
        try {
            Path p = iconPath();
            Files.createDirectories(p.getParent());
            Files.write(p, bytes);
            savedPath = p.toString();
            savedAt = Util.getMillis();
        } catch (Throwable ignored) {
        }
    }

    private void openIconFolder() {
        try {
            Path p = iconPath().getParent();
            Files.createDirectories(p);
            OpenPath.open(p);
        } catch (Throwable ignored) {
        }
    }

    void saveChannel(String channel, byte[] data, String ext) {
        if (channel == null || data == null) return;
        try {
            Path dir = FabricLoader.getInstance().getGameDir().resolve("hontun").resolve("channels");
            Files.createDirectories(dir);
            Files.write(dir.resolve(channel.replaceAll("[^A-Za-z0-9._-]", "_") + "." + ext), data);
        } catch (Throwable t) {
            saveFailed = true;
        }
    }

    void openFolder(Path p) {
        try {
            OpenPath.open(p);
        } catch (Throwable ignored) {
        }
    }

    private Identifier iconTexture() {
        ServerData s = server();
        if (!faviconTried && s != null) {
            faviconTried = true;
            byte[] bytes = s.getIconBytes();
            if (bytes != null) {
                try {
                    favicon = FaviconTexture.forServer(minecraft.getTextureManager(), s.ip);
                    favicon.upload(NativeImage.read(bytes));
                } catch (Throwable t) {
                    favicon = null;
                }
            }
        }
        return favicon != null ? favicon.textureLocation() : UNKNOWN_ICON;
    }

    private static Identifier pingIcon(ServerData s) {
        if (s == null || s.ping < 0) return Identifier.withDefaultNamespace("server_list/unreachable");
        long p = s.ping;
        int n = p < 150 ? 5 : p < 300 ? 4 : p < 600 ? 3 : p < 1000 ? 2 : 1;
        return Identifier.withDefaultNamespace("server_list/ping_" + n);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor g, int mx, int my, float delta) {
        super.extractBackground(g, mx, my, delta);
        if (menu != null) {
            mx = -1;
            my = -1;
        }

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
        drawHeader(g, mx, my);

        int cp = clipPad();
        if (browser != null) {
            browser.draw(g, viewer ? -1 : mx, viewer ? -1 : my);
        } else {
            g.enableScissor(vx - cp, vy, vx + vw + cp, vy + vh);
            int oy = vy - (int) scroll;
            for (Doc.Item it : doc.all()) {
                if (oy + it.y + it.h < vy || oy + it.y > vy + vh) continue;
                it.draw(g, vx, oy, covered() ? -1 : mx, covered() ? -1 : my);
            }
            drawMarks(g, oy);
            g.disableScissor();
        }

        if (finder == null && browser == null && vh > 0 && doc.height > vh) {
            int th = Math.min(vh, Math.max(32, vh * vh / doc.height));
            int tt = vy + (int) ((vh - th) * (scroll / (doc.height - vh)));
            int sx = HontunTheme.smog() ? vx + vw - 7 : vx + vw + (Paint.pad() - Paint.scrollbarW()) / 2;
            Paint.scrollbar(g, sx, vy, vy + vh, tt, th);
        }

        float vp = viewerProgress();
        if (vp > 0) {
            boolean live = viewer && vp >= 1;
            drawViewer(g, live ? mx : -1, live ? my : -1, vp);
        }
        if (finder != null) {
            g.fill(vx - cp, scrimTop(), vx + vw + cp, ay + ah, HontunTheme.argb(0xEE, HontunTheme.crust()));
            finder.draw(g, mx, my);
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
        int lx = logoX, ly = logoY;
        boolean lh = !viewer && mx >= lx - 4 && mx < lx + LOGO + 4 && my >= ly - 4 && my < ly + LOGO + 4;
        if (lh || viewer) Paint.row(g, lx - 4, ly - 4, LOGO + 8, LOGO + 8, viewer, lh);
        g.blit(RenderPipelines.GUI_TEXTURED, iconTexture(), lx, ly, 0f, 0f, LOGO, LOGO, 64, 64, 64, 64);

        boolean icons = !Paint.term() && !Paint.vanilla();
        boolean shift = HontunTheme.modern2() || HontunTheme.modern1();
        int nx = navX(), nw = navW(), nh = navH();
        int iconX = ax + ServerPages.t6(12, 10, 8, 14, 0, 0);
        int labelX = ax + ServerPages.t6(27, 24, 23, 28, 12, 18);
        int countR = ax + ServerPages.t6(sbW - 10, 112, 142, 126, 136, 132);
        int groupX = ax + ServerPages.t6(12, 10, 8, 16, 12, 18);
        int groupDy = ServerPages.t6(9, 13, 12, 11, 12, 13);
        int idx = 0;
        if (navMax > 0) g.enableScissor(ax - 4, navTop, ax + sbW + 4, navBot);
        for (int gi = 0; gi < GROUPS.length; gi++) {
            if (GROUP_NAMES[gi] != null) {
                String name = Paint.term() ? "# " + GROUP_NAMES[gi] : GROUP_NAMES[gi];
                Paint.text(g, Paint.sm(name), groupX, nav.get(idx)[1] - groupDy, Paint.group());
            }
            for (int k = 0; k < GROUPS[gi].length; k++, idx++) {
                Page p = GROUPS[gi][k];
                int y = nav.get(idx)[1];
                boolean active = p == page;
                boolean hover = !viewer && navHit(mx, my, y);
                Paint.navRow(g, nx, y, nw, nh, active, hover);
                int dx = active && shift ? 3 : 0;
                int ty = y + (nh - 8) / 2;
                if (icons) Paint.icon(g, p.icon, iconX + dx, ty, active ? Paint.acc() : Paint.dim());
                Paint.text(g, Paint.c(p.label), labelX + dx, ty, Paint.nav(active));
                String n = counts.get(p);
                ChangeText.Badge more = changed.get(p);
                int cx = countR, least = labelX + dx + Paint.w(Paint.c(p.label)) + 3;
                Component plus = more == null ? null : Paint.sm(more.text());
                if (n != null) {
                    Component c = Paint.sm(n);
                    int at = cx - Paint.w(c);
                    if (at >= least && (plus == null || at - 4 - Paint.w(plus) >= least)) {
                        Paint.text(g, c, at, ty, active && !Paint.vanilla() ? Paint.acc() : Paint.dim());
                        cx = at - 4;
                    }
                }
                if (plus != null && cx - Paint.w(plus) >= least) Paint.text(g, plus, cx - Paint.w(plus), ty, more.color());
            }
        }
        if (navMax > 0) g.disableScissor();
        if (copyButton != null) {
            copyButton.setMessage(Component.literal(Util.getMillis() - copiedAt < 1500 ? "Copied" : "Copy as text"));
        }
    }

    private void drawHeader(GuiGraphicsExtractor g, int mx, int my) {
        ServerData s = server();
        int cy = cardY, cw = Math.min(CARD_W, ax + aw - hx);
        if (s == null) {
            Paint.text(g, Paint.c("Singleplayer"), hx, cy + 4, Paint.text());
            return;
        }
        Identifier icon = iconTexture();
        if (HontunTheme.terminal()) {
            HontunServerCard.background(g, hx, cy + 1, cw, CARD_H - 2, false, false);
            HontunServerCard.terminalContent(g, s, icon, pingIcon(s), hx + 2, cy + 1, hx + cw - 2, false);
        } else if (HontunTheme.modern2() || HontunTheme.smog()) {
            HontunServerCard.background(g, hx, cy + 1, cw, CARD_H - 2, false, false);
            HontunServerCard.content(g, s, icon, pingIcon(s), hx + 2, cy + 1, hx + cw - 2);
        } else {
            vanillaCard(g, s, icon, hx + 2, cy + 1, hx + cw - 2);
        }

        var addr = Paint.c(s.ip);
        int aw2 = Paint.w(addr);
        int right = ax + aw - 10, ix = right - Paint.iconW(Paint.COPY), axr = ix - 5 - aw2, ty = cy + 14;
        addrX = -1;
        if (axr > hx + cw + 8) {
            addrX = axr;
            addrR = right;
            addrY = ty;
            boolean h = !viewer && mx >= axr && mx < right && my >= ty - 3 && my < ty + 11;
            float f = Doc.flash("ip:" + s.ip);
            int base = h ? Paint.acc() : Paint.sub();
            int col = f >= 0 ? Doc.flashColor(f, base) : base;
            Paint.text(g, addr, axr, ty, col);
            if (h) g.fill(axr, ty + 9, axr + aw2, ty + 10, col);
            Paint.icon(g, f >= 0 && f < 0.75f ? Paint.CHECK : Paint.COPY, ix, ty, col);
        }
    }

    private void vanillaCard(GuiGraphicsExtractor g, ServerData s, Identifier icon, int x, int y, int right) {
        g.blit(RenderPipelines.GUI_TEXTURED, icon, x, y, 0f, 0f, 32, 32, 64, 64, 64, 64);
        int statusX = right - 15;
        g.blitSprite(RenderPipelines.GUI_TEXTURED, pingIcon(s), statusX, y, 10, 8);
        if (s.status != null) {
            statusX -= font.width(s.status) + 5;
            g.text(font, s.status, statusX, y + 1, 0xFF808080, true);
        }
        g.text(font, s.name, x + 35, y + 1, 0xFFFFFFFF, true);
        if (s.motd != null) {
            var lines = font.split(font.substrByWidth(s.motd, (right - 12 - x - 35) * 3), right - 12 - x - 35);
            for (int i = 0; i < Math.min(2, lines.size()); i++) g.text(font, lines.get(i), x + 35, y + 12 + 9 * i, 0xFF808080, true);
        }
    }

    private void drawViewer(GuiGraphicsExtractor g, int mx, int my, float p) {
        int cp = clipPad();
        g.fill(vx - cp, scrimTop(), vx + vw + cp, ay + ah, HontunTheme.argb(Math.round(0x90 * p), HontunTheme.crust()));
        int[] r = viewerRect();
        int x = r[0], y = r[1], w = r[2], h = r[3];
        boolean anim = p < 1;
        if (anim) {
            float pcx = x + w / 2f, pcy = y + h / 2f, lcx = logoX + LOGO / 2f, lcy = logoY + LOGO / 2f;
            float s0 = LOGO / (float) viewerIcon(), sc = s0 + (1 - s0) * p;
            g.pose().pushMatrix();
            g.pose().translate(lcx + (pcx - lcx) * p, lcy + (pcy - lcy) * p);
            g.pose().scale(sc, sc);
            g.pose().translate(-pcx, -pcy);
        }
        drawViewerPanel(g, mx, my, x, y, w, h);
        if (anim) g.pose().popMatrix();
    }

    private void drawViewerPanel(GuiGraphicsExtractor g, int mx, int my, int x, int y, int w, int h) {
        Paint.well(g, x, y, w, h);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, HontunTheme.argb(0xF0, HontunTheme.base()));
        ServerData s = server();
        byte[] bytes = s != null ? s.getIconBytes() : null;
        String info = bytes != null ? "64 × 64 PNG, " + String.format(Locale.ROOT, "%.1f kB", bytes.length / 1024.0) : "No icon";
        Paint.text(g, Paint.c("Server icon"), x + 10, y + 8, Paint.text());
        Paint.text(g, Paint.c(info), x + 16 + Paint.w(Paint.c("Server icon")), y + 8, Paint.dim());
        int n = viewerIcon(), ix = x + (w - n) / 2, iy = y + 22;
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        for (int cy = 0; cy < n; cy += 16) {
            for (int cx = 0; cx < n; cx += 16) {
                boolean dark = ((cx + cy) / 16) % 2 == 0;
                b.fill(ix + cx, iy + cy, ix + cx + 16, iy + cy + 16, HontunTheme.argb(0xFF, dark ? HontunTheme.surface1() : HontunTheme.surface2()));
            }
        }
        b.flush();
        g.blit(RenderPipelines.GUI_TEXTURED, iconTexture(), ix, iy, 0f, 0f, n, n, 64, 64, 64, 64);
        String path = savedPath != null ? savedPath : iconPath().toString();
        int px0 = x + 88, py0 = y + h - 20;
        var pc = Paint.c(fitPath("hontun/icons/" + iconPath().getFileName(), x + w - 10 - px0));
        pathW = Paint.w(pc);
        boolean ph = mx >= px0 && mx < px0 + pathW && my >= py0 - 2 && my < py0 + 10;
        Paint.text(g, pc, px0, py0, Paint.acc());
        if (ph) {
            g.fill(px0, py0 + 9, px0 + Paint.w(pc), py0 + 10, Paint.acc());
            Paint.tooltip(g, Doc.Tip.of(List.of(Paint.c("Show in folder"), Paint.c(path))), mx, my, ax, ay, ax + aw, ay + ah);
        }
    }

    private static String fitPath(String s, int max) {
        if (Paint.w(Paint.c(s)) <= max) return s;
        String f = s.substring(s.lastIndexOf('/') + 1);
        if (Paint.w(Paint.c("…/" + f)) <= max) return "…/" + f;
        for (int cut = 1; cut < f.length(); cut++) {
            int a = (f.length() - cut) / 2;
            String t = f.substring(0, a) + "…" + f.substring(a + cut);
            if (Paint.w(Paint.c(t)) <= max) return t;
        }
        return "…";
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
        for (int i = 0; i < pageButtons.size(); i++) {
            Button b = pageButtons.get(i);
            Doc.Btn spec = pageSpecs.get(i);
            Doc.Item a = spec.anchor();
            int bh = b.getHeight();
            int[] at = pageSpots.get(i);
            int bx = vx + at[0] + a.w - spec.rightInset() - spec.width();
            int by = vy - (int) scroll + at[1] + (a.h - bh) / 2;
            b.setX(bx);
            b.setY(by);
            b.visible = !viewer && finder == null && browser == null && by >= vy - (HontunTheme.smog() ? 2 : 0) && by + bh <= vy + vh;
            String dt = doneText(spec.label());
            b.setMessage(Component.literal(dt != null && done(spec) ? dt : spec.label()));
        }
        if (saveButton != null) {
            saveButton.visible = viewer && viewerProgress() >= 1;
            saveButton.setMessage(Component.literal(Util.getMillis() - savedAt < 1500 ? "Saved" : "Save PNG"));
        }
        placeSearch();
        if (browser != null && viewer) browser.hide();
        super.extractRenderState(g, menu != null ? -1 : mx, menu != null ? -1 : my, delta);
        if (HontunTheme.modern2()) {
            buttonIcons(g);
            copyIcon(g);
        }
        if (!covered() && inDoc(mx, my)) {
            int oy = vy - (int) scroll;
            Doc.Span sp = doc.spanAt(vx, oy, mx, my);
            Doc.Tip tip = sp != null ? sp.tooltip() : null;
            if (tip == null) {
                Doc.Line l = doc.lineAt(vx, oy, mx, my);
                if (l != null) tip = l.tip;
            }
            boolean flashing = sp != null && Doc.flash(sp.key) >= 0 && Util.getMillis() - Doc.flashAt < 900;
            if (tip != null && !flashing) Paint.tooltip(g, tip, mx, my, ax, ay, ax + aw, ay + ah);
        }
        if (browser != null && !viewer) browser.overlay(g, mx, my, ax, ay, ax + aw, ay + ah);
        if (menu != null) menu.draw(g, mx, my);
        drawToast(g);
    }

    private void drawToast(GuiGraphicsExtractor g) {
        if (Doc.flashKey == null) return;
        long t = Util.getMillis() - Doc.flashAt;
        if (t < 0 || t >= 900) return;
        float f = t / 900f, rise = easeOut(Math.min(1f, t / 260f));
        float a = Math.min(1f, t / 90f) * (f < 0.6f ? 1f : 1f - (f - 0.6f) / 0.4f);
        g.nextStratum();
        Paint.toast(g, Paint.sm("Copied"), flashX, flashY - 20 - Math.round(6 * rise), a);
    }

    private void buttonIcons(GuiGraphicsExtractor g) {
        for (int i = 0; i < pageButtons.size(); i++) {
            Button b = pageButtons.get(i);
            Doc.Btn spec = pageSpecs.get(i);
            if (!b.visible || spec.icon() < 0) continue;
            int sub = Paint.sub();
            if (done(spec)) {
                Paint.icon(g, Paint.CHECK, b.getX() + 7, b.getY() + 4, Paint.green());
                continue;
            }
            int col = !b.active ? (sub & 0x00FFFFFF) | 0x60000000 : b.isHovered() ? Paint.acc() : sub;
            Paint.icon(g, spec.icon(), b.getX() + 7, b.getY() + 4, col);
        }
    }

    private void copyIcon(GuiGraphicsExtractor g) {
        if (copyButton == null || !copyButton.visible) return;
        int lx = copyButton.getX() + (copyButton.getWidth() - font.width(copyButton.getMessage())) / 2;
        boolean ok = Util.getMillis() - copiedAt < 1500;
        Paint.icon(g, ok ? Paint.CHECK : Paint.COPY, lx - 11, copyButton.getY() + 4, ok ? Paint.green() : Paint.sub());
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent e, boolean doubleClick) {
        double mx = e.x(), my = e.y();
        if (viewer) {
            int[] r = viewerRect();
            if (saveButton != null && saveButton.isMouseOver(mx, my)) return super.mouseClicked(e, doubleClick);
            if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) return true;
            int px0 = r[0] + 88, py0 = r[1] + r[3] - 20;
            if (mx >= px0 && mx < px0 + pathW && my >= py0 - 2 && my < py0 + 10) {
                openIconFolder();
                return true;
            }
            if (mx < r[0] || mx >= r[0] + r[2] || my < r[1] || my >= r[1] + r[3]) closeViewer();
            return true;
        }
        if (menu != null) {
            boolean over = menu.over(mx, my);
            if (e.button() == InputConstants.MOUSE_BUTTON_LEFT || over) {
                Runnable act = e.button() == InputConstants.MOUSE_BUTTON_LEFT ? menu.at(mx, my) : null;
                if (act == null && over) return true;
                menu = null;
                if (act == null) return true;
                click();
                act.run();
                return true;
            }
            menu = null;
        }
        if (super.mouseClicked(e, doubleClick)) return true;
        if (e.button() == InputConstants.MOUSE_BUTTON_RIGHT && finder == null && browser == null && inDoc(mx, my)) {
            Doc.Subject about = doc.subjectAt(vx, vy - (int) scroll, (int) mx, (int) my);
            if (about == null || about.name().isBlank()) return false;
            click();
            menu = new ServerMenu(this, about, (int) mx, (int) my);
            return true;
        }
        if (e.button() != InputConstants.MOUSE_BUTTON_LEFT) return false;
        if (finder != null && mx >= vx - clipPad() && mx < vx + vw + clipPad() && my >= scrimTop() && my < ay + ah) {
            PageSearch.Hit hit = finder.at(mx, my);
            if (hit != null) go(hit);
            return true;
        }

        if (browser != null && browser.over(mx, my)) return browser.click(mx, my);

        if (finder == null && browser == null && onScrollbar(mx, my)) {
            int th = thumbH();
            int tt = thumbTop();
            if (my < tt || my >= tt + th) setScrollFromThumb((int) my - th / 2, th);
            draggingBar = true;
            dragOffset = my - thumbTop();
            return true;
        }

        if (mx >= logoX - 4 && mx < logoX + LOGO + 4 && my >= logoY - 4 && my < logoY + LOGO + 4) {
            openViewer();
            return true;
        }
        for (int[] n : nav) {
            if (navHit(mx, my, n[1])) {
                setPage(Page.values()[n[0]]);
                return true;
            }
        }
        ServerData s = server();
        if (s != null && addrX >= 0 && mx >= addrX && mx < addrR && my >= addrY - 3 && my < addrY + 11) {
            copy(s.ip);
            flash("ip:" + s.ip, mx, addrY - 3);
            return true;
        }
        if (inDoc(mx, my)) {
            int oy = vy - (int) scroll, ix = (int) mx, iy = (int) my;
            Doc.Span sp = doc.spanAt(vx, oy, ix, iy);
            if (sp != null && sp.act != null) {
                sp.act.run();
                if (sp.key != null) flash(sp.key, mx, my);
                return true;
            }
            Doc.Line l = doc.lineAt(vx, oy, ix, iy);
            if (l != null && l.act != null) {
                l.act.run();
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double sx, double sy) {
        menu = null;
        if (finder != null && inDoc(mx, my)) {
            finder.wheel(sy);
            return true;
        }
        if (!viewer && browser != null && browser.over(mx, my)) {
            browser.wheel(sy);
            return true;
        }
        if (!viewer && inDoc(mx, my)) {
            scroll -= sy * 20;
            clampScroll();
            release();
            return true;
        }
        if (!viewer && navMax > 0 && mx >= navX() && mx < navX() + navW() && my >= navTop && my < navBot) {
            int to = Math.max(0, Math.min(navMax, navScroll - (int) Math.round(sy * 20)));
            for (int[] n : nav) n[1] += navScroll - to;
            navScroll = to;
            return true;
        }
        return super.mouseScrolled(mx, my, sx, sy);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent e, double dx, double dy) {
        if (browser != null && browser.drag(e.y())) return true;
        if (draggingBar) {
            setScrollFromThumb((int) (e.y() - dragOffset), thumbH());
            return true;
        }
        return super.mouseDragged(e, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent e) {
        if (browser != null && browser.release()) return true;
        if (draggingBar) {
            draggingBar = false;
            return true;
        }
        return super.mouseReleased(e);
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
        int th = thumbH();
        return vy + (int) ((vh - th) * (scroll / (doc.height - vh)));
    }

    private void setScrollFromThumb(int tt, int th) {
        int range = vh - th;
        if (range <= 0) {
            scroll = 0;
            return;
        }
        tt = Math.max(vy, Math.min(tt, vy + range));
        scroll = (tt - vy) / (double) range * (doc.height - vh);
        clampScroll();
        release();
    }

    @Override
    public boolean keyPressed(KeyEvent e) {
        if (viewer && e.key() == InputConstants.KEY_ESCAPE) {
            closeViewer();
            return true;
        }
        if (menu != null && e.key() == InputConstants.KEY_ESCAPE) {
            menu = null;
            return true;
        }
        if (finder != null) {
            if (SearchKeys.find(e)) {
                setFocused(finderBox);
                return true;
            }
            switch (e.key()) {
                case InputConstants.KEY_ESCAPE -> closeFinder();
                case InputConstants.KEY_UP -> finder.step(-1);
                case InputConstants.KEY_DOWN -> finder.step(1);
                case InputConstants.KEY_PAGEUP -> finder.page(-1);
                case InputConstants.KEY_PAGEDOWN -> finder.page(1);
                case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                    PageSearch.Hit hit = finder.chosen();
                    if (hit != null) go(hit);
                }
                case InputConstants.KEY_TAB -> { }
                default -> {
                    return super.keyPressed(e);
                }
            }
            return true;
        }
        if (browser != null && !viewer) {
            if (e.key() == InputConstants.KEY_ESCAPE) {
                closeBrowser();
                return true;
            }
            return browser.key(e) || super.keyPressed(e);
        }
        if (!viewer && SearchKeys.find(e)) {
            openFinder();
            return true;
        }
        return super.keyPressed(e);
    }

    @Override
    protected boolean opaqueBackdrop() {
        return minecraft.level == null;
    }

    @Override
    public void tick() {
        super.tick();
        if (page == Page.TRAFFIC) TrafficMeter.watch();
        if (Util.getMillis() - builtAt > 1000 && !viewer) rebuild();
        if (finder != null) finder.tick(Util.getMillis());
        if (browser != null && !viewer && browser.tick(Util.getMillis())) rebuildBrowser();
        if (!marks.isEmpty() && Util.getMillis() - markAt > MARK_MS) unmark();
    }

    @Override
    public void removed() {
        if (browser != null) browser.close();
        if (favicon != null) favicon.close();
        favicon = null;
        faviconTried = false;
        super.removed();
    }
}
