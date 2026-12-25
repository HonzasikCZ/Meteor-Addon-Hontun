package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.InputConstants;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.gui.render.MobRenderer;
import cz.honzasik.hontun.gui.render.PackModel;
import cz.honzasik.hontun.gui.widget.HontunCards;
import cz.honzasik.hontun.gui.widget.HontunRound;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.gui.widget.HontunTextBox;
import cz.honzasik.hontun.gui.widget.OwnIcon;
import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.utils.MobSeen;
import cz.honzasik.hontun.utils.PackGlyphs;
import cz.honzasik.hontun.utils.PackHistory;
import cz.honzasik.hontun.utils.PackIndex;
import cz.honzasik.hontun.utils.PackOrigin;
import cz.honzasik.hontun.utils.PackScan;
import cz.honzasik.hontun.utils.PackSeen;
import cz.honzasik.hontun.utils.PackSound;
import cz.honzasik.hontun.utils.PackWords;
import cz.honzasik.hontun.utils.ResourcePackInfo;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

import java.net.URI;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

final class PackBrowser {
    enum Tab {
        ITEMS("Items", "Name or id"), MOBS("Mobs", "Name"), GLYPHS("Glyphs", "Name, code or font"), FONTS("Fonts", "Name or file"),
        SOUNDS("Sounds", "Name or id"), MODELS("Models", "Name or id"), CHANGES("Changes", "");

        final String label, hint;

        Tab(String label, String hint) {
            this.label = label;
            this.hint = hint;
        }
    }

    private record Act(String label, int icon, boolean active, Runnable run) {}

    private static final class ActButton extends Button.Plain implements OwnIcon {
        private final int icon;

        ActButton(Act act, OnPress press) {
            super(0, 0, 60, buttonH(), Component.literal(act.label()), press, DEFAULT_NARRATION);
            icon = act.icon();
            active = act.active();
            visible = false;
        }

        @Override
        public void drawIcon(GuiGraphicsExtractor g, int x, int y, int color) {
            Paint.icon(g, icon, x, y, color);
        }
    }

    private record Fact(String key, Component value, Component full) {}

    private record Spot(int x, int y, int w, int h) {
        boolean over(double mx, double my) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }
    }

    static final class Box extends HontunTextBox {
        private final PackBrowser owner;
        private final int inner;

        Box(PackBrowser owner, int x, int y, int w, String hint) {
            super(Paint.font(), x, y, w, FIELD_H, Kind.SEARCH, Component.literal("Search the pack"));
            this.owner = owner;
            this.inner = getWidth();
            maxLength(MAX_QUERY);
            placeholder(hint);
        }

        @Override
        public void extractWidgetRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
            Component count = owner.count;
            int cw = count == null ? 0 : Paint.w(count);
            if (cw > boxW() / 2) count = null;
            int now = Math.max(8, inner - (count == null ? 0 : cw + 6));
            if (getWidth() != now) setWidth(now);
            super.extractWidgetRenderState(g, mouseX, mouseY, delta);
            if (count != null) Paint.text(g, count, boxX() + boxW() - 16 - cw, boxY() + (boxH() - 8) / 2, Paint.dim());
        }
    }

    private static final int FIELD_H = 18, TAB_H = 18, GAP = 14, MAX_QUERY = 64, MAX_CACHE = 2048;
    private static final int STEP = 6, PAD = 11, FACT_H = 14, LETTER_H = 14, BODY_H = 150, BODY_MIN = 60, PER_FRAME = 2;
    private static final long CHECK_MS = 1000L;
    private static final float TURN = (float) Math.PI + 0.6f, TILT = 0.22f;
    private static final String UNMET = "Only its parts are in the pack. Where they belong comes from the server, so it is put together once you meet one.";

    private final ServerInfoScreen screen;
    private final UUID id;
    private final Map<Tab, String> queries = new HashMap<>();
    private final Map<Tab, Object> chosen = new HashMap<>();
    private final Map<Tab, Double> scrolls = new HashMap<>();
    private final Map<PackIndex.Item, ItemStack> stacks = new HashMap<>();
    private final Set<Object> broken = new HashSet<>();
    private final Map<Object, Boolean> news = new HashMap<>();
    private final Map<PackGlyphs.Glyph, Component> drawn = new HashMap<>();
    private final Map<Integer, Component> names = new HashMap<>();
    private final Map<Integer, Component> notes = new HashMap<>();
    private final Map<String, Component> written = new HashMap<>();
    private final Map<String, MobSeen.Pose> poses = new HashMap<>(), faces = new HashMap<>();
    private final Map<String, MobRenderer.Body> bodies = new HashMap<>();
    private final Set<String> small = new HashSet<>();
    private final List<Button> buttons = new ArrayList<>();
    private List<Act> acts = List.of();
    private final Map<Tab, Spot> tabs = new HashMap<>();
    private final Map<Fact, Spot> factSpots = new HashMap<>();

    private Tab tab = Tab.ITEMS;
    private ResourcePackInfo.Pack pack;
    private PackScan.Result scan;
    private PackHistory.View view;
    private PackIndex index;
    private String indexPath = "";
    private Set<String> added = Set.of(), changed = Set.of();
    private List<?> found = List.of();
    private Object detailOf;
    private CompletableFuture<PackIndex.Detail> detail;
    private List<Fact> facts;
    private boolean factsFull;
    private Component count;
    private Box box;
    private Doc doc = new Doc();
    private boolean hold, holdFailed, dragging, gone;
    private String about = "", made = "", key = "";
    private int met, bodyStamp, budget;
    private float turn = TURN;
    private boolean turning, turned;
    private double turnX;
    private long turnAt;
    private Spot bodySpot;
    private Object viewed;
    private int viewedStamp;
    private MobRenderer.Body view3d;
    private ItemStack held;
    private double scroll, dragOffset;
    private SoundInstance playing;
    private PackIndex.Sound heard;
    private boolean wasPlaying;
    private long checkedAt;
    private PackIndex.State shown;
    private int x, y, w, bottom, top, gridW, gridBottom, dx, dy, dw, barX, mouseX, mouseY;

    PackBrowser(ServerInfoScreen screen, UUID id) {
        this.screen = screen;
        this.id = id;
        check();
    }

    private static int buttonH() {
        return HontunTheme.hvanilla() || Paint.vanilla() ? 20 : 18;
    }

    private boolean loaded() {
        return pack != null && !gone && pack.state() == ResourcePackInfo.State.LOADED && !pack.popped();
    }

    private boolean check() {
        checkedAt = Util.getMillis();
        ResourcePackInfo.Pack now = null;
        for (ResourcePackInfo.Pack p : ResourcePackInfo.packs()) if (p.id().equals(id)) now = p;
        boolean wasLoaded = loaded();
        PackIndex old = index;
        gone = now == null;
        if (now != null) {
            if (pack != null && (!pack.url().equals(now.url()) || !pack.hash().equals(now.hash()))) {
                scan = null;
                index = null;
                indexPath = "";
            }
            pack = now;
        }
        if (pack == null) return false;
        key = MobSeen.key(pack);
        int meets = MobSeen.met(key);
        if (meets != met) {
            met = meets;
            if (tab == Tab.MOBS && w > 0) filter();
        }
        PackScan.Result r = PackScan.get(pack.url(), pack.hash());
        if (r != null) scan = r;
        String path = scan == null || scan.localPath() == null ? "" : scan.localPath();
        PackIndex.State before = index == null ? null : index.state();
        if (!path.isEmpty() && (index == null || !path.equals(indexPath) || before == PackIndex.State.FAILED)) {
            PackIndex next = PackIndex.of(Path.of(path));
            if (index == null || !path.equals(indexPath) || next.state() != PackIndex.State.FAILED) index = next;
            indexPath = path;
        }
        PackHistory.View v = PackPages.view(pack);
        boolean other = v != view;
        if (other) {
            view = v;
            added = files(PackHistory.Kind.ADDED);
            changed = files(PackHistory.Kind.CHANGED);
        }
        if (wasLoaded != loaded()) broken.clear();
        made = scan == null ? "" : PackWords.madeFor(scan.info().formatMin(), scan.info().formatMax());
        List<String> parts = new ArrayList<>();
        String name = fileName();
        if (!name.isEmpty()) parts.add(name);
        if (scan != null && scan.size() > 0) parts.add(PackWords.size(scan.size()));
        if (!indexPath.isEmpty()) parts.add("saved");
        about = String.join(", ", parts);
        return other || old != index || wasLoaded != loaded();
    }

    private Set<String> files(PackHistory.Kind kind) {
        if (view == null || !view.compared()) return Set.of();
        Set<String> out = new HashSet<>();
        for (PackHistory.Group g : view.groups()) if (g.kind() == kind) for (PackHistory.File f : g.files()) out.add(f.path());
        return out;
    }

    Box place(int x, int y, int w, int bottom) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.bottom = bottom;
        buttons.clear();
        acts = List.of();
        tabs.clear();
        names.clear();
        notes.clear();
        boolean mobs = index != null && !index.mobs().isEmpty();
        if (tab == Tab.MOBS && !mobs) tab = Tab.ITEMS;
        int ty = y + 17, tx = x;
        for (Tab t : Tab.values()) {
            if (t == Tab.MOBS && !mobs) continue;
            int tw = tabW(t);
            if (tx > x && tx + tw > x + w) {
                tx = x;
                ty += TAB_H + STEP;
            }
            tabs.put(t, new Spot(tx, ty, tw, TAB_H));
            tx += tw + STEP;
        }
        int left = x + w - tx - 2;
        boolean beside = left >= 120;
        int bw = beside ? Math.min(200, left) : w, by = beside ? ty : ty + TAB_H + STEP;
        top = (tab == Tab.CHANGES ? ty : by) + TAB_H + 10;
        boolean stacked = w < 260;
        if (stacked) {
            dw = w;
            gridW = w - 10;
            gridBottom = top + Math.max(40, (bottom - top) * 45 / 100);
            dx = x;
            dy = gridBottom + 6;
        } else {
            dw = w >= 480 ? 180 : Math.max(112, w * 2 / 5);
            gridW = w - dw - GAP;
            gridBottom = bottom;
            dx = x + w - dw;
            dy = top;
        }
        if (tab == Tab.CHANGES) {
            box = null;
        } else {
            box = new Box(this, x + w - bw, by, bw, tab.hint);
            box.text(queries.getOrDefault(tab, ""));
            box.onChange(s -> {
                if (s.equals(queries.getOrDefault(tab, ""))) return;
                queries.put(tab, s);
                scroll = 0;
                filter();
                Object at = chosen.get(tab);
                if (at == null || !found.contains(at)) choose(found.isEmpty() ? null : found.getFirst());
                else sync();
            });
        }
        refresh();
        return box;
    }

    private int size(Tab t) {
        if (index == null || index.state() != PackIndex.State.READY && t != Tab.CHANGES) return -1;
        return switch (t) {
            case ITEMS -> index.items().size();
            case MOBS -> index.mobs().size();
            case GLYPHS -> index.glyphs().size();
            case FONTS -> index.fonts().size();
            case SOUNDS -> index.sounds().size();
            case MODELS -> index.models().size();
            case CHANGES -> view == null || !view.compared() ? -1 : view.added() > 0 ? view.added() : view.changed() > 0 ? view.changed() : view.removed();
        };
    }

    private Component number(Tab t) {
        int n = size(t);
        return n < 0 ? null : Paint.c(PackWords.count(n));
    }

    private int tabW(Tab t) {
        Component n = number(t);
        return Paint.w(Paint.c(t.label)) + (n == null ? 0 : 5 + Paint.w(n)) + inset() + (HontunTheme.modern2() ? 10 : 8);
    }

    private static int inset() {
        return HontunTheme.modern2() ? 13 : 8;
    }

    private static int side() {
        return HontunTheme.modern2() ? 9 : 4;
    }

    void again() {
        if (tab != Tab.CHANGES || w <= 0) return;
        compare();
        clamp();
    }

    private void compare() {
        doc = new Doc();
        if (tab == Tab.CHANGES) {
            int room = w - 10;
            if (view == null) doc.add(Doc.note(scan == null ? "The pack is not on this computer yet." : "There is no older version of this pack to compare with."));
            else if (view.state() == PackHistory.State.FIRST) doc.add(Doc.note("This is the first version of the pack you have seen here, so there is nothing to compare yet."));
            else if (view.state() == PackHistory.State.SAME || view.from() <= 0L) doc.add(Doc.note("Nothing has changed since you first saw this pack."));
            else {
                String from = PackWords.day(view.from()), to = PackWords.day(view.since());
                Doc.Line head = new Doc.Line(12).at(0);
                head.t(from.equals(to) ? "Changed " + PackWords.on(view.since()) : "Changed between " + from + " and " + to, Paint.sub(), room);
                doc.add(head);
                doc.add(new Doc.Gap(5));
                PackPages.changes(screen, doc, room, pack, true);
            }
            doc.layout(room, 16);
        }
    }

    private void refresh() {
        compare();
        news.clear();
        filter();
        int at = chosen.get(tab) == null ? -1 : found.indexOf(chosen.get(tab));
        chosen.put(tab, at >= 0 ? found.get(at) : found.isEmpty() ? null : found.getFirst());
        sync();
    }

    private void filter() {
        names.clear();
        notes.clear();
        List<?> all = index == null ? List.of() : switch (tab) {
            case ITEMS -> index.items();
            case MOBS -> metFirst();
            case GLYPHS -> index.glyphs();
            case FONTS -> index.fonts();
            case SOUNDS -> index.sounds();
            case MODELS -> index.models();
            case CHANGES -> List.of();
        };
        String raw = queries.getOrDefault(tab, "").strip(), q = raw.toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            found = all;
            count = tab == Tab.MOBS && met > 0 && !all.isEmpty() ? Paint.c(met + " met") : null;
        } else {
            int code = raw.codePointCount(0, raw.length()) == 1 ? raw.codePointAt(0) : -1;
            List<Object> out = new ArrayList<>();
            for (Object o : all) if (matches(o, q, code)) out.add(o);
            found = out;
            count = Paint.c(PackWords.count(out.size()) + " of " + PackWords.count(all.size()));
        }
        clamp();
    }

    private List<PackIndex.Mob> metFirst() {
        List<PackIndex.Mob> out = new ArrayList<>(), rest = new ArrayList<>();
        for (PackIndex.Mob m : index.mobs()) (MobSeen.pose(key, m.name()) != null ? out : rest).add(m);
        out.addAll(rest);
        return out;
    }

    private static boolean matches(Object o, String q, int code) {
        if (o instanceof PackIndex.Item i) return i.id().contains(q) || low(i.name()).contains(q) || i.model().contains(q) || i.data() != null && low(i.copy()).contains(q);
        if (o instanceof PackIndex.Sound s) return s.id().contains(q) || low(s.subtitle()).contains(q);
        if (o instanceof PackIndex.Model m) return m.id().contains(q);
        if (o instanceof PackIndex.Mob m) return m.name().contains(q);
        if (o instanceof PackIndex.Font f) return f.id().contains(q) || f.sources().stream().anyMatch(s -> s.contains(q)) || f.copies().stream().anyMatch(s -> s.contains(q));
        if (!(o instanceof PackGlyphs.Glyph g)) return false;
        if (g.code() == code || g.font().contains(q) || g.file().contains(q)) return true;
        return low(PackGlyphs.code(g.code())).contains(q) || low(PackGlyphs.escaped(g.code())).contains(q) || g.gap() && ("space " + PackGlyphs.number(g.advance())).contains(q);
    }

    private static String low(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    private void choose(Object o) {
        if (o != chosen.get(tab)) {
            holdFailed = false;
            turned = false;
            turn = TURN;
        }
        chosen.put(tab, o);
        sync();
    }

    private void sync() {
        Object o = tab == Tab.CHANGES ? null : chosen.get(tab);
        if (o != detailOf) {
            detailOf = o;
            detail = o == null || index == null || o instanceof PackGlyphs.Glyph || o instanceof PackIndex.Font ? null : index.detail(o);
        }
        facts = null;
        List<Act> now = o == null ? List.of() : acts(o);
        boolean same = now.size() == acts.size() && buttons.size() == now.size();
        for (int i = 0; same && i < now.size(); i++) same = now.get(i).label().equals(acts.get(i).label()) && now.get(i).active() == acts.get(i).active();
        acts = now;
        if (same) return;
        for (Button b : buttons) screen.drop(b);
        buttons.clear();
        for (int i = 0; i < now.size(); i++) {
            int at = i;
            buttons.add(screen.put(new ActButton(now.get(i), pressed -> {
                if (at < acts.size()) acts.get(at).run().run();
            })));
        }
    }

    private List<Act> acts(Object o) {
        if (o instanceof PackIndex.Item i) {
            return List.of(new Act("Copy id", Paint.COPY, true, () -> copy(i.copy())), holdIt());
        }
        if (o instanceof PackIndex.Sound s) {
            return List.of(new Act(sounding(s) ? "Stop" : "Play", Paint.PLAY, loaded(), () -> play(s)), new Act("Copy id", Paint.COPY, true, () -> copy(s.id())));
        }
        if (o instanceof PackIndex.Model m) return List.of(new Act("Copy id", Paint.COPY, true, () -> copy(m.id())), holdIt());
        if (o instanceof PackIndex.Mob m) return List.of(new Act("Copy name", Paint.COPY, true, () -> copy(m.name())));
        if (o instanceof PackIndex.Font f) {
            return List.of(new Act("Copy <font> tag", Paint.COPY, true, () -> copy("<font:" + f.id() + ">text</font>")), new Act("Copy id", Paint.COPY, true, () -> copy(f.id())));
        }
        if (!(o instanceof PackGlyphs.Glyph g)) return List.of();
        String glyph = Character.toString(g.code()), code = PackGlyphs.escaped(g.code());
        String inner = g.code() == '<' || g.code() == '\\' ? "\\" + glyph : glyph;
        return List.of(new Act(g.gap() ? "Copy space" : "Copy glyph", -1, true, () -> copy(glyph)),
            new Act(code.length() > 6 ? "Copy code" : "Copy " + code, -1, true, () -> copy(code)),
            new Act("Copy <font> tag", Paint.COPY, true, () -> copy("<font:" + g.font() + ">" + inner + "</font>")));
    }

    private Act holdIt() {
        return new Act(hold ? "Put away" : "Hold it", Paint.RIGHT, loaded() && Minecraft.getInstance().player != null, () -> {
            hold = !hold;
            holdFailed = false;
            sync();
        });
    }

    private boolean holding() {
        return hold && !holdFailed && Minecraft.getInstance().player != null;
    }

    private static boolean model(Object o) {
        return o instanceof PackIndex.Item || o instanceof PackIndex.Model;
    }

    private void copy(String s) {
        screen.copied(s, mouseX, mouseY);
    }

    private boolean sounding() {
        return playing != null && Minecraft.getInstance().getSoundManager().isActive(playing);
    }

    private boolean sounding(PackIndex.Sound s) {
        return s.equals(heard) && sounding();
    }

    private void play(PackIndex.Sound s) {
        boolean on = sounding(s);
        silence();
        if (!on && loaded()) {
            Identifier at = Identifier.tryParse(s.id());
            if (at == null) return;
            try {
                playing = s.event() ? SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(at), 1f, 1f) : new PackSound(at);
                Minecraft.getInstance().getSoundManager().play(playing);
                heard = s;
            } catch (Throwable t) {
                playing = null;
                Hontun.LOG.warn("[Hontun] Could not play {} of a pack: {}", s.id(), t.toString());
            }
        }
        wasPlaying = sounding();
        sync();
    }

    void close() {
        silence();
        MobRenderer.forget();
        small.clear();
    }

    private void silence() {
        if (playing != null) Minecraft.getInstance().getSoundManager().stop(playing);
        playing = null;
        heard = null;
    }

    boolean tick(long now) {
        boolean on = sounding();
        if (on != wasPlaying) {
            wasPlaying = on;
            sync();
        }
        if (detail != null && detail.isDone() && !factsFull) facts = null;
        boolean other = now - checkedAt >= CHECK_MS && check();
        return pending() || other;
    }

    private boolean pending() {
        PackIndex.State now = index == null ? null : index.state();
        if (now == shown) return false;
        shown = now;
        return true;
    }

    private int columns() {
        return switch (tab) {
            case ITEMS, MOBS -> Math.max(1, (gridW + STEP) / 100);
            case GLYPHS -> Math.max(1, (gridW + STEP) / 54);
            default -> 1;
        };
    }

    private int pitch() {
        return switch (tab) {
            case ITEMS, MOBS -> 58;
            case GLYPHS -> 42;
            case FONTS -> 40;
            default -> 22;
        };
    }

    private int cellH() {
        return switch (tab) {
            case ITEMS, MOBS -> 52;
            case GLYPHS, FONTS -> 36;
            default -> 18;
        };
    }

    private int viewH() {
        return Math.max(0, (tab == Tab.CHANGES ? bottom : gridBottom) - top);
    }

    private int contentH() {
        if (tab == Tab.CHANGES) return doc.height;
        int cols = columns(), rows = (found.size() + cols - 1) / cols;
        return rows == 0 ? 0 : rows * pitch() - (pitch() - cellH());
    }

    private void clamp() {
        scroll = Math.max(0, Math.min(scroll, Math.max(0, contentH() - viewH())));
    }

    private void show(Tab t) {
        if (t == tab) return;
        scrolls.put(tab, scroll);
        tab = t;
        scroll = scrolls.getOrDefault(t, 0.0);
        dragging = false;
        screen.rebuildBrowser();
    }

    void draw(GuiGraphicsExtractor g, int mx, int my) {
        mouseX = mx;
        mouseY = my;
        budget = PER_FRAME;
        header(g);
        for (Tab t : Tab.values()) tab(g, t, mx, my);
        int vh = viewH();
        if (vh <= 0) return;
        boolean inside = my >= top && my < top + vh;
        barX = tab == Tab.CHANGES ? x + w - Paint.scrollbarW() : x + gridW + (w < 260 ? 3 : (GAP - Paint.scrollbarW()) / 2);
        if (tab == Tab.CHANGES) {
            g.enableScissor(x - 4, top, x + w + 4, top + vh);
            int oy = top - (int) scroll;
            for (Doc.Item it : doc.all()) {
                if (oy + it.y + it.h < top || oy + it.y > top + vh) continue;
                it.draw(g, x, oy, inside ? mx : -1, inside ? my : -1);
            }
            g.disableScissor();
        } else {
            if (found.isEmpty()) {
                Paint.text(g, Paint.clip(Paint.c(empty()), Math.max(40, gridW)), x, top + 5, Paint.dim());
            } else {
                g.enableScissor(x - 4, top - 1, x + gridW + 3, top + vh + 1);
                int cols = columns(), cw = (gridW - (cols - 1) * STEP) / cols, first = (int) scroll / pitch() * cols;
                for (int i = first; i < found.size(); i++) {
                    int cy = top - (int) scroll + i / cols * pitch(), cx = x + i % cols * (cw + STEP);
                    if (cy > top + vh) break;
                    boolean hover = inside && mx >= cx && mx < cx + cw && my >= cy && my < cy + cellH();
                    cell(g, i, cx, cy, cw, hover);
                }
                g.disableScissor();
            }
            detail(g, mx, my);
        }
        int all = contentH();
        if (all > vh) Paint.scrollbar(g, barX, top, top + vh, thumbTop(), thumbH());
    }

    private int thumbH() {
        return Math.min(viewH(), Math.max(24, (int) ((long) viewH() * viewH() / Math.max(1, contentH()))));
    }

    private int thumbTop() {
        int range = contentH() - viewH();
        return range <= 0 ? top : top + (int) ((viewH() - thumbH()) * (scroll / range));
    }

    private String empty() {
        if (scan == null || indexPath.isEmpty()) return "The pack is not on this computer yet";
        if (index == null || index.state() == PackIndex.State.READING) return "Reading the pack";
        if (index.state() == PackIndex.State.FAILED) return "Could not read the pack, " + index.error();
        String q = queries.getOrDefault(tab, "").strip();
        return q.isEmpty() ? "No " + low(tab.label) + " in this pack" : "Nothing matches \"" + q + "\"";
    }

    private String fileName() {
        try {
            String path = URI.create(pack.url()).getPath();
            String name = PackScan.shown(path.substring(path.lastIndexOf('/') + 1));
            if (name.endsWith(".zip") && name.length() > 4) return name.length() > 48 ? name.substring(0, 44) + "….zip" : name;
        } catch (Throwable ignored) {
        }
        return "";
    }

    private void header(GuiGraphicsExtractor g) {
        Component title = Paint.c("Resource pack");
        Paint.text(g, title, x, y, Paint.text());
        int at = x + Paint.w(title) + 8, right = x + w;
        String side = !loaded() ? "not loaded, so there are no pictures" : made.isEmpty() ? "" : "made for " + made;
        if (!side.isEmpty()) {
            Component c = Paint.clip(Paint.c(side), right - at - 8);
            if (right - at > 60) {
                right -= Paint.w(c);
                Paint.text(g, c, right, y, loaded() ? Paint.dim() : Paint.yellow());
                right -= 12;
            }
        }
        if (!about.isEmpty() && right - at > 30) Paint.text(g, Paint.clip(Paint.c(about), right - at), at, y, Paint.dim());
    }

    private void tab(GuiGraphicsExtractor g, Tab t, int mx, int my) {
        Spot s = tabs.get(t);
        if (s == null) return;
        boolean on = t == tab, hover = s.over(mx, my);
        frame(g, s.x(), s.y(), s.w(), s.h(), on, hover);
        int tx = s.x() + inset(), ty = s.y() + (s.h() - 8) / 2;
        Component label = Paint.c(t.label), n = number(t);
        Paint.text(g, label, tx, ty, on ? Paint.acc() : hover ? Paint.text() : Paint.sub());
        if (n == null) return;
        int color = t != Tab.CHANGES || size(t) == 0 ? Paint.dim() : view.added() > 0 ? Paint.green() : view.changed() > 0 ? Paint.yellow() : Paint.red();
        int nx = tx + Paint.w(label) + 5;
        if (nx + Paint.w(n) <= s.x() + s.w()) Paint.text(g, n, nx, ty, color);
    }

    private static void frame(GuiGraphicsExtractor g, int x, int y, int w, int h, boolean on, boolean hover) {
        if (HontunTheme.modern2()) {
            HontunShapes.row(g, x, y, w, h, on, hover);
            return;
        }
        Paint.plate(g, x, y, w, h, on || hover);
        Paint.row(g, x, y, w, h, on, hover);
    }

    private void cell(GuiGraphicsExtractor g, int i, int cx, int cy, int cw, boolean hover) {
        Object o = found.get(i);
        boolean on = o == chosen.get(tab);
        frame(g, cx, cy, cw, cellH(), on, hover);
        int side = side();
        if (o instanceof PackIndex.Item || o instanceof PackIndex.Mob) {
            PackIndex.Mob mob = o instanceof PackIndex.Mob m ? m : null;
            PackIndex.Item item = mob == null ? (PackIndex.Item) o : mob.face();
            if (mob == null || !whole(g, mob, cx + (cw - 40) / 2, cy + 3, 40, 34)) item(g, item, cx + (cw - 32) / 2, cy + 4, 2f);
            Component name = names.computeIfAbsent(i, k -> Paint.clip(Paint.c(mob == null ? item.name() : mob.name()), cw - 2 * side));
            Paint.text(g, name, cx + (cw - Paint.w(name)) / 2, cy + 40, on ? Paint.acc() : mob == null || complete(mob) ? Paint.sub() : Paint.dim());
            if (fresh(o)) tag(g, cx + cw - 4, cy + 4);
        } else if (o instanceof PackGlyphs.Glyph glyph) {
            glyph(g, glyph, cx + side, cy + 4, cw - 2 * side, 18);
            Component code = names.computeIfAbsent(i, k -> Paint.c(PackGlyphs.code(glyph.code()).substring(2)));
            Paint.text(g, code, cx + (cw - Paint.w(code)) / 2, cy + 25, on ? Paint.acc() : Paint.dim());
        } else if (o instanceof PackIndex.Font font) {
            int tx = cx + inset(), room = cx + cw - 9;
            if (fresh(o)) room -= tag(g, cx + cw - 5, cy + 4) + 4;
            int width = room - tx;
            Component name = names.computeIfAbsent(i, k -> Paint.clip(Paint.c(font.name()), width));
            Paint.text(g, name, tx, cy + 6, on ? Paint.acc() : Paint.text());
            int nx = tx + Paint.w(name) + 8, left = room - nx;
            if (left >= 30) {
                Component note = notes.computeIfAbsent(i, k -> Paint.clip(Paint.c(font.space() + (font.count() > 0 ? ", " + PackWords.count(font.count()) + " letters" : "")), left));
                Paint.text(g, note, nx, cy + 6, Paint.dim());
            }
            if (loaded()) write(g, font, font.sample(), tx, cy + 18, cx + cw - 9 - tx, 14);
            else Paint.text(g, Paint.clip(Paint.c(font.sources().isEmpty() ? "" : last(font.sources().getFirst())), cx + cw - 9 - tx), tx, cy + 21, Paint.dim());
        } else {
            boolean sound = o instanceof PackIndex.Sound;
            int icon = sound ? Paint.PLAY : Paint.CUBE, iw = Paint.iconW(icon), tx = cx + inset() + (iw > 0 ? iw + 6 : 0), room = cx + cw - 8;
            boolean live = wasPlaying && o.equals(heard);
            Paint.icon(g, icon, cx + inset(), cy + 5, live ? Paint.green() : on ? Paint.acc() : Paint.dim());
            if (fresh(o)) room -= tag(g, cx + cw - 5, cy + 4) + 4;
            int width = room - tx;
            Component name = names.computeIfAbsent(i, k -> Paint.clip(Paint.c(o instanceof PackIndex.Sound s ? s.name() : ((PackIndex.Model) o).name()), width));
            Paint.text(g, name, tx, cy + 5, on ? Paint.acc() : Paint.text());
            int nx = tx + Paint.w(name) + 8, left = room - nx;
            if (left < 30) return;
            Component note = notes.computeIfAbsent(i, k -> Paint.clip(Paint.c(o instanceof PackIndex.Sound s
                ? s.event() ? s.id().substring(0, s.id().indexOf(':')) + (s.files().size() > 1 ? ", " + s.files().size() + " files" : "") : "file, no event plays it"
                : ((PackIndex.Model) o).id()), left));
            Paint.text(g, note, nx, cy + 5, Paint.dim());
        }
    }

    private boolean whole(GuiGraphicsExtractor g, PackIndex.Mob mob, int bx, int by, int bw, int bh) {
        if (!loaded() || !small.contains(mob.name()) && budget-- <= 0) return false;
        MobRenderer.Body body = body(mob);
        small.add(mob.name());
        if (body == null) return false;
        MobRenderer.draw(g, body, mob.name(), bx, by, bw, bh, TURN, TILT);
        return true;
    }

    private boolean complete(PackIndex.Mob mob) {
        return mob.parts().size() == 1 || MobSeen.pose(key, mob.name()) != null;
    }

    private MobRenderer.Body body(PackIndex.Mob mob) {
        MobSeen.Pose met = MobSeen.pose(key, mob.name()), pose = met != null ? met : faces.computeIfAbsent(mob.name(), k -> face(mob));
        int now = PackOrigin.stamp();
        if (now != bodyStamp) {
            bodyStamp = now;
            poses.clear();
            bodies.clear();
            small.clear();
        }
        if (poses.get(mob.name()) != pose) {
            MobRenderer.Body made = null;
            try {
                made = MobRenderer.body(pose, mob);
            } catch (Throwable t) {
                Hontun.LOG.debug("[Hontun] Could not put {} of a pack together: {}", mob.name(), t.toString());
            }
            poses.put(mob.name(), pose);
            bodies.put(mob.name(), made);
        }
        return bodies.get(mob.name());
    }

    private static MobSeen.Pose face(PackIndex.Mob mob) {
        for (Map.Entry<String, PackIndex.Item> e : mob.parts().entrySet()) if (e.getValue() == mob.face()) return MobSeen.part(e.getKey());
        return MobSeen.part("");
    }

    private void write(GuiGraphicsExtractor g, PackIndex.Font font, String text, int bx, int by, int bw, int bh) {
        if (written.size() > MAX_CACHE) written.clear();
        Component c = written.computeIfAbsent(font.id() + "|" + text, k -> {
            Identifier id = Identifier.tryParse(font.id());
            Component plain = Component.literal(text);
            return id == null ? plain : plain.copy().withStyle(s -> s.withFont(new FontDescription.Resource(id)));
        });
        float high = Math.max(1f, Math.min(4096f, font.tall())), scale = Math.min(1f, Math.min(bh / high, bw / (float) Math.max(1, Paint.w(c))));
        g.pose().pushMatrix();
        g.pose().translate(bx, by + (bh - high * scale) / 2f - Math.max(-8192f, Math.min(8192f, font.up())) * scale);
        g.pose().scale(scale, scale);
        g.text(Paint.font(), c, 0, 0, 0xFFFFFFFF, false);
        g.pose().popMatrix();
    }

    private boolean fresh(Object o) {
        if (added.isEmpty() || view == null || !view.fresh() || index == null) return false;
        return news.computeIfAbsent(o, k -> {
            for (String e : index.entries(k)) if (added.contains(e)) return true;
            return false;
        });
    }

    private static int tag(GuiGraphicsExtractor g, int right, int y) {
        Component c = Paint.term() ? Paint.c("[new]") : Paint.sm("new");
        int w = Paint.w(c) + (Paint.term() ? 0 : 7), x = right - w, green = Paint.green();
        if (HontunTheme.smog()) HontunRound.fill(g, x, y, w, 10, 3, Paint.fade(green, 0.18f));
        else if (HontunTheme.modern2()) HontunShapes.boxClipped(g, x, y, w, 11, 2, 2, Paint.fade(green, 0.14f), Paint.fade(green, 0.55f));
        else if (!Paint.term()) HontunCards.box(g, x, y, w, 11, Paint.fade(green, 0.16f), Paint.fade(green, 0.55f));
        Paint.text(g, c, x + (Paint.term() ? 0 : 4), y + (HontunTheme.smog() ? 1 : 2), green);
        return w;
    }

    private void item(GuiGraphicsExtractor g, PackIndex.Item item, int ix, int iy, float scale) {
        int side = Math.round(16 * scale);
        if (loaded() && !broken.contains(item)) {
            g.pose().pushMatrix();
            try {
                if (stacks.size() > MAX_CACHE) stacks.clear();
                ItemStack stack = stacks.computeIfAbsent(item, PackIndex.Item::stack);
                g.pose().translate(ix, iy);
                g.pose().scale(scale, scale);
                g.fakeItem(stack, 0, 0);
                return;
            } catch (Throwable t) {
                broken.add(item);
                Hontun.LOG.debug("[Hontun] Could not draw {} of a pack: {}", item.id(), t.toString());
            } finally {
                g.pose().popMatrix();
            }
        }
        blank(g, Paint.CUBE, ix, iy, side, side);
    }

    private static void blank(GuiGraphicsExtractor g, int icon, int bx, int by, int bw, int bh) {
        int iw = Paint.iconW(icon);
        if (iw > 0) Paint.icon(g, icon, bx + (bw - iw) / 2, by + (bh - 8) / 2, Paint.dim());
        else Paint.text(g, Paint.c("?"), bx + (bw - Paint.w(Paint.c("?"))) / 2, by + (bh - 8) / 2, Paint.dim());
    }

    private static Component styled(PackGlyphs.Glyph glyph) {
        Identifier font = Identifier.tryParse(glyph.font());
        Component c = Component.literal(Character.toString(glyph.code()));
        return font == null ? c : c.copy().withStyle(s -> s.withFont(new FontDescription.Resource(font)));
    }

    private void glyph(GuiGraphicsExtractor g, PackGlyphs.Glyph glyph, int bx, int by, int bw, int bh) {
        if (glyph.gap()) {
            Component c = Paint.clip(Paint.c(PackGlyphs.number(glyph.advance())), bw);
            Paint.text(g, c, bx + (bw - Paint.w(c)) / 2, by + (bh - 8) / 2, Paint.sub());
            return;
        }
        if (!loaded()) {
            blank(g, Paint.IMAGE, bx, by, bw, bh);
            return;
        }
        if (drawn.size() > MAX_CACHE) drawn.clear();
        Component c = styledOnce(glyph);
        if (glyph.height() <= 0) {
            Component n = Paint.clip(Paint.c(String.valueOf(Paint.w(c))), bw);
            Paint.text(g, n, bx + (bw - Paint.w(n)) / 2, by + (bh - 8) / 2, Paint.sub());
            return;
        }
        float wide = Math.max(1, Paint.w(c) - 1), high = Math.min(4096, glyph.height());
        int ascent = Math.max(-4096, Math.min(4096, glyph.ascent()));
        float scale = Math.min(1f, Math.min(bw / wide, bh / high));
        g.pose().pushMatrix();
        g.pose().translate(bx + (bw - wide * scale) / 2f, by + (bh - high * scale) / 2f - (7 - ascent) * scale);
        g.pose().scale(scale, scale);
        g.text(Paint.font(), c, 0, 0, 0xFFFFFFFF, false);
        g.pose().popMatrix();
    }

    private List<Fact> facts(Object o, int room) {
        PackIndex.Detail d = detail == null || !detail.isDone() || detail.isCompletedExceptionally() ? null : detail.getNow(null);
        factsFull = detail == null || detail.isDone();
        List<Fact> out = new ArrayList<>();
        if (o instanceof PackIndex.Item i) {
            if (d != null) fact(out, room, "Texture", d.width() > 0 ? d.width() + " x " + d.height() : d.texture().isEmpty() ? "none" : "not in the pack", d.texture());
            fact(out, room, "Model", last(i.model()) + ".json", i.model());
            String seen = PackSeen.where(i.key());
            fact(out, room, "Seen", seen == null ? "not here yet" : seen, "");
        } else if (o instanceof PackIndex.Sound s) {
            if (d != null && d.lengthMs() >= 0) fact(out, room, "Length", PackWords.seconds(d.lengthMs()), "");
            if (d != null && d.bytes() > 0) fact(out, room, "Size", PackWords.size(d.bytes()), "");
            if (s.files().isEmpty()) fact(out, room, "File", "none of its own", "");
            else fact(out, room, s.files().size() > 1 ? "Files" : "File", s.files().size() > 1 ? s.files().size() + ", one at random" : last(s.files().getFirst()) + ".ogg", String.join("\n", s.files().subList(0, Math.min(12, s.files().size()))));
            if (!s.subtitle().isEmpty()) fact(out, room, "Subtitle", s.subtitle(), "");
        } else if (o instanceof PackIndex.Model m) {
            if (d != null) {
                fact(out, room, "Texture", d.width() > 0 ? d.width() + " x " + d.height() : d.texture().isEmpty() ? "none" : "not in the pack", d.texture());
                if (d.elements() > 0) fact(out, room, "Cubes", PackWords.count(d.elements()), "");
                if (!d.parent().isEmpty()) fact(out, room, "Parent", last(d.parent()), d.parent());
            }
            PackIndex.Item used = index == null ? null : index.usedBy(m);
            fact(out, room, "Used by", used == null ? "no item directly" : used.name(), used == null ? "" : used.copy());
        } else if (o instanceof PackIndex.Mob m) {
            MobSeen.Pose pose = MobSeen.pose(key, m.name());
            fact(out, room, "Parts", String.valueOf(m.parts().size()), "");
            if (d != null && d.width() > 0) fact(out, room, "Texture", d.width() + " x " + d.height(), d.texture());
            fact(out, room, "Met", pose == null ? "not yet" : PackWords.day(pose.at()), "");
        } else if (o instanceof PackIndex.Font f) {
            if (f.count() > 0) fact(out, room, "Letters", PackWords.count(f.count()), "");
            fact(out, room, "Height", Math.round(f.tall()) + " px", "");
            if (!f.sources().isEmpty()) {
                fact(out, room, f.sources().size() > 1 ? "Files" : "File", f.sources().size() > 1 ? String.valueOf(f.sources().size()) : last(f.sources().getFirst()),
                    String.join("\n", f.sources().subList(0, Math.min(12, f.sources().size()))));
            }
            int copies = f.copies().size();
            if (copies > 0) fact(out, room, "Copies", PackWords.count(copies), String.join("\n", f.copies().subList(0, Math.min(12, copies))) + (copies > 12 ? "\nand " + PackWords.count(copies - 12) + " more" : ""));
        } else if (o instanceof PackGlyphs.Glyph g) {
            if (g.gap()) fact(out, room, "Moves", PackGlyphs.number(g.advance()) + " px", "");
            else fact(out, room, "Texture", g.image(), g.file());
            fact(out, room, "Font", g.font().startsWith("minecraft:") ? g.font().substring(10) : g.font(), g.font());
            if (!g.gap()) {
                fact(out, room, "Height", g.height() + " px", "");
                fact(out, room, "Ascent", String.valueOf(g.ascent()), "");
                if (loaded()) fact(out, room, "Width", (g.height() > 0 ? Math.max(0, Paint.w(styledOnce(g)) - 1) : Paint.w(styledOnce(g))) + " px", "");
            }
        }
        String since = since(o);
        if (!since.isEmpty() && !(o instanceof PackGlyphs.Glyph g && g.gap())) fact(out, room, since.startsWith("*") ? "Changed" : "Added", since.replace("*", ""), "");
        return out;
    }

    private String since(Object o) {
        if (view == null || index == null) return "";
        boolean same = view.state() == PackHistory.State.FIRST || view.state() == PackHistory.State.SAME;
        if (same) return view.since() <= 0L ? "" : before(PackWords.day(view.since()));
        if (!view.compared() || view.from() <= 0L) return "";
        String day = PackWords.day(view.from());
        boolean today = day.endsWith("today"), touched = false;
        for (String e : index.entries(o)) {
            if (added.contains(e)) return today ? "today" : "after " + day;
            touched |= changed.contains(e);
        }
        PackIndex.Detail d = detail == null || !detail.isDone() || detail.isCompletedExceptionally() ? null : detail.getNow(null);
        String texture = d == null ? "" : index.textureEntry(d.texture());
        touched |= !texture.isEmpty() && (added.contains(texture) || changed.contains(texture));
        if (touched) return "*" + (today ? "today" : "after " + day);
        return before(day);
    }

    private static String before(String day) {
        return day.endsWith("today") ? "before today" : "before " + day;
    }

    private static String last(String id) {
        return id.substring(Math.max(id.lastIndexOf('/'), id.indexOf(':')) + 1);
    }

    private static void fact(List<Fact> out, int room, String key, String value, String more) {
        Component all = Paint.c(value), cut = Paint.clip(all, room);
        out.add(new Fact(key, cut, !more.isEmpty() ? Paint.c(more) : Paint.w(all) > room ? all : null));
    }

    private void detail(GuiGraphicsExtractor g, int mx, int my) {
        factSpots.clear();
        bodySpot = null;
        Object o = detailOf;
        if (o == null) {
            for (Button b : buttons) b.visible = false;
            return;
        }
        boolean glyph = o instanceof PackGlyphs.Glyph;
        int vx = dw < 150 ? 50 : glyph ? 60 : 64, room = Math.max(20, dw - vx - PAD), bh = buttonH(), in = dw - 2 * PAD;
        if (facts == null) facts = facts(o, room);
        int half = (in - 6) / 2, firstW = model(o) ? half - 4 : half, need = 0;
        for (int i = 0; i < Math.min(2, acts.size()); i++) {
            need = Math.max(need, Paint.w(Paint.c(acts.get(i).label())) + (HontunTheme.modern2() && acts.get(i).icon() >= 0 ? 26 : 8));
        }
        boolean pair = acts.size() > 1 && need <= half;
        int rows = acts.isEmpty() ? 0 : pair ? acts.size() - 1 : acts.size(), buttonsH = rows == 0 ? 0 : rows * (bh + 4) - 4;
        int head = glyph ? 36 : 26, room2 = bottom - dy, shownFacts = facts.size();
        while (shownFacts > 0 && head + shownFacts * FACT_H + 6 + buttonsH + PAD > room2) shownFacts--;
        int h = head + shownFacts * FACT_H + (shownFacts > 0 ? 6 : 0) + buttonsH + PAD, extra = extra(o, in, room2 - h);
        for (int n = shownFacts - 1; extra == 0 && n > 0; n--) {
            int less = head + n * FACT_H + 6 + buttonsH + PAD;
            extra = extra(o, in, room2 - less);
            if (extra == 0) continue;
            shownFacts = n;
            h = less;
        }
        h += extra;
        if (h > room2) {
            for (Button b : buttons) b.visible = false;
            return;
        }
        Paint.panel(g, dx, dy, dw, h);
        if (glyph) {
            PackGlyphs.Glyph gl = (PackGlyphs.Glyph) o;
            Component code = Paint.c(PackGlyphs.code(gl.code()));
            int cw = Paint.w(code);
            Paint.text(g, code, dx + dw - PAD - cw, dy + 13, Paint.acc());
            if (gl.gap()) Paint.text(g, Paint.clip(Paint.c("Space"), in - 8 - cw), dx + PAD, dy + 13, Paint.text());
            else if (gl.height() <= 0) glyph(g, gl, dx + PAD, dy + 8, 30, 20);
            else glyphLeft(g, gl, dx + PAD, dy + 8, Math.max(8, in - 8 - cw), 20);
        } else {
            Component cut = Paint.clip(Paint.c(title(o)), in);
            Paint.text(g, cut, dx + PAD, dy + 10, Paint.acc());
            factSpots.put(new Fact("", cut, Paint.c(full(o))), new Spot(dx + PAD, dy + 8, in, 12));
        }
        int ry = dy + head;
        if (extra > 0) {
            extra(g, o, dx + PAD, ry, in, extra - STEP, mx, my);
            ry += extra;
        }
        for (int i = 0; i < shownFacts; i++, ry += FACT_H) {
            Fact f = facts.get(i);
            Paint.text(g, Paint.clip(Paint.c(f.key()), vx - PAD - 3), dx + PAD, ry, Paint.dim());
            Paint.text(g, f.value(), dx + vx, ry, Paint.sub());
            if (f.full() != null) factSpots.put(f, new Spot(dx + PAD, ry - 2, in, FACT_H));
        }
        if (shownFacts > 0) ry += 6;
        for (int i = 0; i < buttons.size(); i++) {
            Button b = buttons.get(i);
            boolean left = pair && i == 0, second = pair && i == 1;
            b.setX(second ? dx + PAD + firstW + 6 : dx + PAD);
            b.setY(ry);
            b.setWidth(left ? firstW : second ? in - 6 - firstW : in);
            b.visible = true;
            if (!left) ry += bh + 4;
        }
    }

    private static String title(Object o) {
        if (o instanceof PackIndex.Item i) return i.data() == null ? i.id() : i.name();
        if (o instanceof PackIndex.Sound s) return s.name();
        if (o instanceof PackIndex.Mob m) return m.name();
        return o instanceof PackIndex.Font f ? f.name() : ((PackIndex.Model) o).name();
    }

    private static String full(Object o) {
        if (o instanceof PackIndex.Item i) return i.copy();
        if (o instanceof PackIndex.Sound s) return s.id();
        if (o instanceof PackIndex.Mob m) return m.name();
        return o instanceof PackIndex.Font f ? f.id() : ((PackIndex.Model) o).id();
    }

    private int extra(Object o, int wide, int room) {
        if (!loaded()) return 0;
        if (o instanceof PackIndex.Mob mob) {
            boolean whole = complete(mob);
            if (whole && body(mob) == null) return 0;
            int h = whole ? Math.min(BODY_H, room - STEP) : Paint.font().split(Paint.c(UNMET), wide).size() * 10 + 2;
            return h < (whole ? BODY_MIN : 0) || h + STEP > room ? 0 : h + STEP;
        }
        if (model(o)) {
            MobRenderer.Body body = viewed(o);
            int h = (holding() ? held == null : body == null) ? 0 : Math.min(BODY_H, room - STEP);
            return h < BODY_MIN ? 0 : h + STEP;
        }
        int lines = o instanceof PackIndex.Font f ? Math.min(f.lines().size(), (room - STEP) / LETTER_H) : 0;
        return lines <= 0 ? 0 : lines * LETTER_H + STEP;
    }

    private void extra(GuiGraphicsExtractor g, Object o, int bx, int by, int bw, int bh, int mx, int my) {
        if (o instanceof PackIndex.Font f) {
            for (int i = 0; i < bh / LETTER_H; i++) write(g, f, f.lines().get(i), bx, by + i * LETTER_H, bw, LETTER_H - 2);
            return;
        }
        if (model(o) && holding()) {
            player(g, bx, by, bw, bh, mx, my);
            return;
        }
        MobRenderer.Body body = !(o instanceof PackIndex.Mob mob) ? viewed(o) : complete(mob) ? body(mob) : null;
        if (body == null) {
            for (FormattedCharSequence line : Paint.font().split(Paint.c(UNMET), bw)) {
                Paint.text(g, line, bx, by, Paint.dim());
                by += 10;
            }
            return;
        }
        bodySpot = new Spot(bx, by, bw, bh);
        long now = Util.getMillis();
        if (turning) {
            turn += (float) (mx - turnX) * 0.02f;
            turnX = mx;
        } else if (!turned && now - turnAt < 250L) {
            turn += (now - turnAt) / 1000f * 0.5f;
        }
        turnAt = now;
        MobRenderer.draw(g, body, "", bx, by, bw, bh, turn, TILT);
    }

    private MobRenderer.Body viewed(Object o) {
        int now = PackOrigin.stamp();
        if (o == viewed && now == viewedStamp) return view3d;
        viewed = o;
        viewedStamp = now;
        view3d = null;
        held = null;
        try {
            held = o instanceof PackIndex.Item i ? stacks.computeIfAbsent(i, PackIndex.Item::stack) : PackModel.stack(Identifier.parse(((PackIndex.Model) o).id()));
            view3d = MobRenderer.body(held);
        } catch (Throwable t) {
            Hontun.LOG.debug("[Hontun] Could not show {} of a pack: {}", full(o), t.toString());
        }
        return view3d;
    }

    private void glyphLeft(GuiGraphicsExtractor g, PackGlyphs.Glyph gl, int bx, int by, int bw, int bh) {
        if (!loaded()) {
            blank(g, Paint.IMAGE, bx, by, 10, bh);
            return;
        }
        float wide = Math.max(1, Paint.w(styledOnce(gl)) - 1), high = Math.max(1f, Math.min(4096f, gl.height()));
        glyph(g, gl, bx, by, Math.max(1, (int) Math.ceil(wide * Math.min(1f, Math.min(bw / wide, bh / high)))), bh);
    }

    private Component styledOnce(PackGlyphs.Glyph gl) {
        return drawn.computeIfAbsent(gl, PackBrowser::styled);
    }

    private void player(GuiGraphicsExtractor g, int px, int py, int pw, int ph, int mx, int my) {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        Inventory inv = player.getInventory();
        int slot = inv.getSelectedSlot();
        ItemStack real = inv.getItem(slot);
        try {
            inv.setItem(slot, held);
            InventoryScreen.extractEntityInInventoryFollowsMouse(g, px, py, px + pw, py + ph, Math.max(8, ph * 2 / 5), 0.0625f, mx, my, player);
        } catch (Throwable t) {
            holdFailed = true;
            Hontun.LOG.warn("[Hontun] Could not show {} in your hand: {}", full(viewed), t.toString());
        } finally {
            inv.setItem(slot, real);
        }
    }

    void overlay(GuiGraphicsExtractor g, int mx, int my, int left, int up, int right, int down) {
        if (Doc.flashKey != null && Util.getMillis() - Doc.flashAt < 900) return;
        Doc.Tip tip = tip(mx, my);
        if (tip != null) Paint.tooltip(g, tip, mx, my, left, up, right, down);
    }

    private Doc.Tip tip(int mx, int my) {
        if (tab == Tab.CHANGES) {
            if (mx < x || mx >= x + w || my < top || my >= top + viewH()) return null;
            Doc.Span sp = doc.spanAt(x, top - (int) scroll, mx, my);
            if (sp != null && sp.tooltip() != null) return sp.tooltip();
            Doc.Line l = doc.lineAt(x, top - (int) scroll, mx, my);
            return l == null ? null : l.tip;
        }
        for (Map.Entry<Fact, Spot> e : factSpots.entrySet()) {
            if (!e.getValue().over(mx, my)) continue;
            List<Component> lines = new ArrayList<>();
            for (String s : e.getKey().full().getString().split("\n")) lines.add(Paint.c(s));
            return Doc.Tip.of(lines);
        }
        for (int i = 0; i < Math.min(buttons.size(), acts.size()); i++) {
            Button b = buttons.get(i);
            if (!b.visible || !b.isMouseOver(mx, my) && !(new Spot(b.getX(), b.getY(), b.getWidth(), b.getHeight()).over(mx, my))) continue;
            if (!b.active) return Doc.Tip.of(List.of(Paint.c(acts.get(i).label()), Paint.c("The pack has to be loaded first")));
            if (acts.get(i).label().equals("Hold it")) return Doc.Tip.of(List.of(Paint.c("Hold it"), Paint.c("Shows it in your hand here, nothing is sent to the server")));
            return null;
        }
        int i = at(mx, my);
        if (i < 0) return null;
        Object o = found.get(i);
        List<Component> lines = new ArrayList<>();
        if (o instanceof PackIndex.Item it) {
            lines.add(Paint.c(it.name()));
            lines.add(Paint.c(it.copy()));
        } else if (o instanceof PackIndex.Sound s) {
            lines.add(Paint.c(s.id()));
            if (!s.subtitle().isEmpty()) lines.add(Paint.c(s.subtitle()));
        } else if (o instanceof PackIndex.Model m) {
            lines.add(Paint.c(m.id()));
        } else if (o instanceof PackIndex.Mob m) {
            MobSeen.Pose pose = MobSeen.pose(key, m.name());
            lines.add(Paint.c(m.name()));
            lines.add(Paint.c(m.parts().size() == 1 ? "1 part" : m.parts().size() + " parts"));
            lines.add(Paint.c(pose == null ? "Not met yet" : "Met " + PackWords.on(pose.at())));
        } else if (o instanceof PackIndex.Font f) {
            lines.add(Paint.c(f.id()));
        } else if (o instanceof PackGlyphs.Glyph gl) {
            lines.add(Paint.c(PackGlyphs.say(gl.code(), gl)));
            lines.add(Paint.c(gl.font()));
        }
        return Doc.Tip.of(lines);
    }

    private int at(double mx, double my) {
        if (tab == Tab.CHANGES || mx < x || mx >= x + gridW || my < top || my >= top + viewH()) return -1;
        int cols = columns(), cw = (gridW - (cols - 1) * STEP) / cols, px = (int) (mx - x), py = (int) (my - top + (int) scroll);
        int col = px / (cw + STEP), row = py / pitch();
        if (col >= cols || px % (cw + STEP) >= cw || py % pitch() >= cellH()) return -1;
        int i = row * cols + col;
        return i < found.size() ? i : -1;
    }

    boolean over(double mx, double my) {
        return mx >= x - 4 && mx < x + w + 8 && my >= y - 2 && my < bottom;
    }

    boolean click(double mx, double my) {
        for (Map.Entry<Tab, Spot> e : tabs.entrySet()) {
            if (!e.getValue().over(mx, my)) continue;
            screen.clicked();
            show(e.getKey());
            return true;
        }
        if (contentH() > viewH() && mx >= barX - 3 && mx < barX + Paint.scrollbarW() + 3 && my >= top && my < top + viewH()) {
            if (my < thumbTop() || my >= thumbTop() + thumbH()) thumb(my - thumbH() / 2.0);
            dragging = true;
            dragOffset = my - thumbTop();
            return true;
        }
        if (tab == Tab.CHANGES) {
            if (my < top || my >= top + viewH()) return over(mx, my);
            int oy = top - (int) scroll;
            Doc.Span sp = doc.spanAt(x, oy, (int) mx, (int) my);
            Doc.Line l = doc.lineAt(x, oy, (int) mx, (int) my);
            Runnable act = sp != null && sp.act != null ? sp.act : l != null ? l.act : null;
            if (act != null) act.run();
            return over(mx, my);
        }
        if (bodySpot != null && bodySpot.over(mx, my)) {
            turning = turned = true;
            turnX = mx;
            return true;
        }
        int i = at(mx, my);
        if (i >= 0) {
            Object o = found.get(i);
            screen.clicked();
            choose(o);
            if (o instanceof PackIndex.Sound s && loaded() && mx < x + inset() + Math.max(8, Paint.iconW(Paint.PLAY)) + 4) play(s);
        }
        return over(mx, my);
    }

    private void thumb(double tt) {
        int range = viewH() - thumbH();
        scroll = range <= 0 ? 0 : (tt - top) / range * (contentH() - viewH());
        clamp();
    }

    boolean drag(double my) {
        if (turning) return true;
        if (!dragging) return false;
        thumb(my - dragOffset);
        return true;
    }

    boolean release() {
        boolean was = dragging || turning;
        dragging = turning = false;
        return was;
    }

    void wheel(double by) {
        scroll -= by * (tab == Tab.ITEMS || tab == Tab.MOBS || tab == Tab.FONTS ? 28 : 20);
        clamp();
    }

    private void step(int by) {
        if (found.isEmpty()) return;
        int from = found.indexOf(chosen.get(tab)), i = Math.max(0, Math.min(found.size() - 1, from + by));
        choose(found.get(i));
        int cy = i / columns() * pitch();
        if (cy < scroll) scroll = cy;
        if (cy + cellH() > scroll + viewH()) scroll = cy + cellH() - viewH();
        clamp();
    }

    boolean key(KeyEvent e) {
        if (SearchKeys.find(e)) {
            if (box != null) screen.setFocused(box);
            return true;
        }
        boolean typing = box != null && box.isFocused(), empty = queries.getOrDefault(tab, "").isEmpty();
        int page = Math.max(1, viewH() / pitch()) * columns();
        if (tab == Tab.CHANGES) {
            switch (e.key()) {
                case InputConstants.KEY_UP -> wheel(1);
                case InputConstants.KEY_DOWN -> wheel(-1);
                case InputConstants.KEY_PAGEUP -> wheel(viewH() / 20.0);
                case InputConstants.KEY_PAGEDOWN -> wheel(-viewH() / 20.0);
                default -> {
                    return false;
                }
            }
            return true;
        }
        switch (e.key()) {
            case InputConstants.KEY_UP -> step(-columns());
            case InputConstants.KEY_DOWN -> step(columns());
            case InputConstants.KEY_PAGEUP -> step(-page);
            case InputConstants.KEY_PAGEDOWN -> step(page);
            case InputConstants.KEY_LEFT, InputConstants.KEY_RIGHT -> {
                if (typing && !empty || columns() == 1) return false;
                step(e.key() == InputConstants.KEY_LEFT ? -1 : 1);
            }
            case InputConstants.KEY_RETURN, InputConstants.KEY_NUMPADENTER -> {
                if (!typing || acts.isEmpty() || !acts.getFirst().active()) return false;
                acts.getFirst().run().run();
            }
            default -> {
                return false;
            }
        }
        return true;
    }

    void hide() {
        for (Button b : buttons) b.visible = false;
    }

    String text() {
        StringBuilder sb = new StringBuilder("Resource pack, ").append(tab.label.toLowerCase(Locale.ROOT)).append('\n');
        if (tab == Tab.CHANGES) return sb.append(doc.copy()).toString();
        if (found.isEmpty()) return sb.append(empty()).append('\n').toString();
        for (Object o : found) {
            if (o instanceof PackIndex.Item i) sb.append(i.copy());
            else if (o instanceof PackIndex.Sound s) sb.append(s.id());
            else if (o instanceof PackIndex.Model m) sb.append(m.id());
            else if (o instanceof PackIndex.Mob m) sb.append(m.name());
            else if (o instanceof PackIndex.Font f) sb.append(f.id());
            else if (o instanceof PackGlyphs.Glyph g) sb.append(PackGlyphs.say(g.code(), g)).append("  ").append(g.font());
            sb.append('\n');
        }
        return sb.toString();
    }
}
