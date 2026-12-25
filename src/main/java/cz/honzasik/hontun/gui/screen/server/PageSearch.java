package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.gui.widget.HontunTextBox;
import cz.honzasik.hontun.utils.ActivityLog;
import cz.honzasik.hontun.utils.ChannelPayloads;
import cz.honzasik.hontun.utils.ChannelPlugins;
import cz.honzasik.hontun.utils.CookieObserver;
import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.utils.OtherNamespaces;
import cz.honzasik.hontun.utils.PluginClues;
import cz.honzasik.hontun.utils.PluginFinds;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

final class PageSearch {
    record Hit(ServerInfoScreen.Page page, String title, String context, String hidden, Doc.Subject subject, String copy) {}

    private record Found(Hit hit, int rank) {}

    private record Piece(Component text, int x, int w, int kind) {}

    static final class Box extends HontunTextBox {
        private final PageSearch owner;
        private final int inner;

        Box(PageSearch owner, int x, int y, int w) {
            super(Paint.font(), x, y, w, FIELD_H, Kind.SEARCH, Component.literal("Search all pages"));
            this.owner = owner;
            this.inner = getWidth();
            maxLength(MAX_QUERY);
            placeholder("Search all pages");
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

    private static final int FIELD_H = 20, TOP = 28, PITCH = 24, ROW_H = 20, PAGE_X = 28, TEXT_X = 110;
    private static final int MAX_QUERY = 64;
    private static final int MAX_HITS = 6_000;
    private static final int MAX_PAGE = 1_500;
    private static final int MAX_FOUND = 200;
    private static final int MAX_TITLE = 160;
    private static final int MAX_CONTEXT = 400;
    private static final int MAX_LABELS = 12;
    private static final int LEAD = 14;
    private static final long CHECK_MS = 1_000L;
    private static final Pattern CODES = Pattern.compile("§.?|\\p{Cntrl}+");

    private final ServerInfoScreen screen;
    private final List<Hit> index = new ArrayList<>();
    private List<Found> found = List.of();
    private final Map<Integer, List<Piece>> drawn = new HashMap<>();
    private Component count;
    private int signature;
    private long checkedAt;
    private String query = "";
    private List<String> words = List.of();
    private int selected, first, drawnW = -1;
    private int x, y, w, bottom;
    private boolean scanned;

    PageSearch(ServerInfoScreen screen, String query) {
        this.screen = screen;
        this.query = query == null ? "" : query;
    }

    Box place(int x, int y, int w, int bottom) {
        this.x = x;
        this.y = y;
        this.w = w;
        this.bottom = bottom;
        drawn.clear();
        if (index.isEmpty()) index();
        search();
        Box box = new Box(this, x, y, w);
        box.text(query);
        box.onChange(s -> {
            if (s.equals(this.query)) return;
            this.query = s;
            selected = 0;
            first = 0;
            search();
        });
        return box;
    }

    void tick(long now) {
        if (now - checkedAt < CHECK_MS) return;
        checkedAt = now;
        if (signature() == signature) return;
        Hit at = selected < found.size() ? found.get(selected).hit() : null;
        index();
        search();
        if (at == null) return;
        for (int i = 0; i < found.size(); i++) {
            Hit h = found.get(i).hit();
            if (h.page() != at.page() || !h.title().equals(at.title())) continue;
            selected = i;
            keep();
            return;
        }
    }

    private static int signature() {
        PluginScanner ps = PluginScanner.INSTANCE;
        int data = 0;
        for (String c : ServerPages.channelNames()) if (ChannelPayloads.has(c)) data++;
        return Objects.hash(PluginFinds.count(), ps.others().size(), ps.scanned(), ps.running(), ServerPages.channelNames().size(), data, CookieObserver.list().size(),
                ServerPages.tab().size(), ActivityLog.size());
    }

    private void index() {
        index.clear();
        signature = signature();
        scanned = PluginScanner.INSTANCE.scanned();
        ServerInfoScreen.Page page = screen.page;
        String q = screen.query, channel = screen.channel;
        int evTab = screen.evTab, actTab = screen.actTab;
        boolean builtin = screen.evBuiltin, config = screen.evConfig, since = screen.sinceOpen;
        try {
            screen.query = "";
            screen.channel = null;
            screen.evTab = 0;
            screen.actTab = 0;
            screen.sinceOpen = true;
            screen.evBuiltin = true;
            screen.evConfig = true;
            for (ServerInfoScreen.Page p : ServerInfoScreen.Page.values()) {
                List<Hit> out = new ArrayList<>();
                try {
                    if (p == ServerInfoScreen.Page.PLUGINS) plugins(out);
                    else if (p == ServerInfoScreen.Page.CHANNELS) channels(out);
                    else {
                        screen.page = p;
                        lines(p, ServerPages.build(screen, Math.max(300, screen.pageWidth())), out);
                    }
                } catch (Throwable t) {
                    out.clear();
                }
                Set<String> known = new HashSet<>();
                for (Hit h : out.subList(0, Math.min(out.size(), MAX_PAGE))) {
                    if (index.size() < MAX_HITS && known.add(h.title() + "\n" + h.context())) index.add(h);
                }
            }
        } finally {
            screen.page = page;
            screen.query = q;
            screen.channel = channel;
            screen.evTab = evTab;
            screen.actTab = actTab;
            screen.sinceOpen = since;
            screen.evBuiltin = builtin;
            screen.evConfig = config;
        }
    }

    private static void plugins(List<Hit> out) {
        for (String name : PluginFinds.plugins()) {
            List<String> ctx = new ArrayList<>();
            String kind = ServerPages.kind(name);
            if (!kind.isEmpty()) ctx.add(kind);
            Set<PluginScanner.Method> ways = PluginScanner.INSTANCE.methods(name);
            if (!ways.isEmpty()) ctx.add("found by " + PluginScanner.methodList(ways));
            PluginClues.Clue clue = ServerPages.best(PluginClues.of(name));
            if (clue != null) ctx.add(ServerPages.reason(clue));
            out.add(hit(ServerInfoScreen.Page.PLUGINS, name, String.join(", ", ctx), "", Doc.Subject.plugin(name), ""));
        }
        for (OtherNamespaces.Space s : PluginScanner.INSTANCE.others()) {
            List<String> ctx = new ArrayList<>(List.of("other namespace"));
            Stream.concat(s.commands().stream(), s.channels().stream()).limit(MAX_LABELS).forEach(ctx::add);
            out.add(hit(ServerInfoScreen.Page.PLUGINS, s.name(), String.join(", ", ctx), "", Doc.Subject.namespace(s.name()), ""));
        }
    }

    private static void channels(List<Hit> out) {
        List<String> names = ServerPages.channelNames();
        Map<String, String> plugins = new HashMap<>();
        for (ChannelPlugins.Hit h : ChannelPlugins.resolve(names, PluginScanner.INSTANCE.results())) for (String c : h.channels()) plugins.put(c, h.plugin());
        for (String name : names) {
            List<String> ctx = new ArrayList<>();
            String plugin = plugins.get(name);
            if (plugin != null && !name.toLowerCase(Locale.ROOT).contains(plugin.toLowerCase(Locale.ROOT))) ctx.add(plugin);
            ChannelPayloads.Payload p = ChannelPayloads.get(name);
            ctx.add(p == null ? "registered" : "seen " + (p.count() == 1 ? "once" : p.count() + " times"));
            out.add(hit(ServerInfoScreen.Page.CHANNELS, name, String.join(", ", ctx), plugin == null ? "" : plugin, Doc.Subject.channel(name), ""));
        }
    }

    private static void lines(ServerInfoScreen.Page page, Doc doc, List<Hit> out) {
        doc.walk((it, ix, iy) -> {
            if (out.size() >= MAX_PAGE) return;
            if (it instanceof Doc.Line l) {
                line(page, l, out);
                return;
            }
            String text = it instanceof Doc.Note || it instanceof Doc.Para ? it.copy() : "";
            if (!text.isBlank()) out.add(hit(page, text, "", "", null, text));
        });
    }

    private static void line(ServerInfoScreen.Page page, Doc.Line l, List<Hit> out) {
        List<Doc.Span> spans = new ArrayList<>();
        boolean links = true, several = false;
        for (Doc.Span s : l.spans) {
            if (s.kind == Doc.TAB || s.kind == Doc.TOGGLE) return;
            if (s.kind != Doc.TEXT && s.kind != Doc.RAW && s.kind != Doc.LINK && s.kind != Doc.PILL && s.kind != Doc.BIG || s.text.getString().isBlank()) continue;
            spans.add(s);
            links &= s.kind == Doc.LINK;
            several |= s.about != null;
        }
        if (spans.isEmpty() || links) return;
        if (l.about == null && several) {
            Set<String> names = new LinkedHashSet<>();
            for (Doc.Span s : spans) {
                if (s.about == null || !names.add(s.about.name())) continue;
                out.add(hit(page, s.about.name(), s.about.of() == Doc.Of.PLUGIN ? ServerPages.kind(s.about.name()) : "", "", s.about, ""));
            }
            if (spans.stream().allMatch(s -> s.about != null)) return;
        }
        spans.sort(Comparator.comparingInt(s -> s.x));
        StringBuilder ctx = new StringBuilder();
        String title = spans.getFirst().text.getString().strip(), name = l.about == null ? "" : l.about.name(), join = l.about == null ? "  " : ", ";
        for (int i = 1; i < spans.size() && ctx.length() < MAX_CONTEXT; i++) {
            String t = spans.get(i).text.getString().strip();
            if (!t.isEmpty()) ctx.append(ctx.isEmpty() ? "" : join).append(t);
        }
        String hidden = name + (l.about != null && l.about.id() != null ? " " + l.about.id() : "");
        out.add(hit(page, title, ctx.toString(), hidden, l.about, l.copy()));
    }

    private static Hit hit(ServerInfoScreen.Page page, String title, String context, String hidden, Doc.Subject subject, String copy) {
        return new Hit(page, cut(title, MAX_TITLE), cut(context, MAX_CONTEXT), hidden, subject, copy);
    }

    private static String cut(String s, int max) {
        String t = s.length() > max ? s.substring(0, max) + "…" : s;
        return CODES.matcher(t).replaceAll(" ").strip();
    }

    private void search() {
        drawn.clear();
        String q = query.strip().toLowerCase(Locale.ROOT);
        if (q.isEmpty()) {
            words = List.of();
            found = List.of();
            count = null;
            selected = 0;
            first = 0;
            return;
        }
        words = List.of(q.split("\\s+"));
        List<Found> out = new ArrayList<>();
        boolean elsewhere = false;
        for (Hit h : index) {
            String title = h.title().toLowerCase(Locale.ROOT), all = title + " " + h.context().toLowerCase(Locale.ROOT) + " " + h.hidden().toLowerCase(Locale.ROOT);
            boolean inAll = true, inTitle = true;
            for (String word : words) {
                inAll &= all.contains(word);
                inTitle &= title.contains(word);
            }
            if (!inAll) continue;
            elsewhere |= h.page() != ServerInfoScreen.Page.OVERVIEW;
            out.add(new Found(h, inTitle ? h.subject() != null ? 0 : 1 : 2));
        }
        if (elsewhere) out.removeIf(f -> f.hit().page() == ServerInfoScreen.Page.OVERVIEW);
        out.sort(Comparator.comparingInt(Found::rank));
        int total = out.size();
        EnumSet<ServerInfoScreen.Page> pages = EnumSet.noneOf(ServerInfoScreen.Page.class);
        for (Found f : out) pages.add(f.hit().page());
        found = List.copyOf(total > MAX_FOUND ? out.subList(0, MAX_FOUND) : out);
        count = Paint.c(ServerPages.plural(total, "result", "results") + (total == 0 ? "" : " on " + ServerPages.plural(pages.size(), "page", "pages")));
        selected = Math.max(0, Math.min(selected, found.size() - 1));
        keep();
    }

    private int rows() {
        return Math.max(1, (bottom - 4 - (scanned ? 16 : 30) - (y + TOP)) / PITCH);
    }

    private void keep() {
        int n = rows();
        first = Math.max(selected - n + 1, Math.min(first, selected));
        first = Math.max(0, Math.min(first, Math.max(0, found.size() - n)));
    }

    void step(int by) {
        if (found.isEmpty()) return;
        selected = Math.max(0, Math.min(found.size() - 1, selected + by));
        keep();
    }

    void page(int by) {
        step(by * rows());
    }

    void wheel(double by) {
        first = Math.max(0, Math.min(first - (int) Math.signum(by), Math.max(0, found.size() - rows())));
    }

    Hit chosen() {
        return selected < found.size() ? found.get(selected).hit() : null;
    }

    Hit at(double mx, double my) {
        int i = rowAt(mx, my);
        return i < 0 ? null : found.get(i).hit();
    }

    private int rowAt(double mx, double my) {
        if (mx < x || mx >= x + w || my < y + TOP) return -1;
        int i = (int) (my - y - TOP) / PITCH;
        if (i >= rows() || (my - y - TOP) - i * PITCH >= ROW_H) return -1;
        return first + i < found.size() ? first + i : -1;
    }

    void draw(GuiGraphicsExtractor g, int mx, int my) {
        if (drawnW != w) {
            drawn.clear();
            drawnW = w;
        }
        int n = Math.min(rows(), found.size() - first), hover = rowAt(mx, my), ry = y + TOP;
        for (int i = first; i < first + n; i++, ry += PITCH) row(g, i, ry, i == hover);
        if (found.isEmpty()) {
            String s = query.isBlank() ? "Type a plugin, a channel, a player or any word from these pages" : "Nothing on these pages matches \"" + query.strip() + "\"";
            Paint.text(g, Paint.clip(Paint.c(s), w), x, ry + 5, Paint.dim());
            ry += PITCH;
        }
        ry += 6;
        if (!found.isEmpty()) {
            int cx = x;
            String[] keys = {"Up/Down", " choose   ", "Enter", " go there   ", "Esc", " close"};
            for (int i = 0; i < keys.length; i++) {
                Component c = Paint.c(keys[i]);
                if (cx + Paint.w(c) > x + w) break;
                Paint.text(g, c, cx, ry, i % 2 == 0 ? Paint.acc() : Paint.dim());
                cx += Paint.w(c);
            }
            if (found.size() > n) {
                Component c = Paint.c((first + 1) + " to " + (first + n) + " of " + found.size());
                if (cx + 12 + Paint.w(c) < x + w) Paint.text(g, c, x + w - Paint.w(c), ry, Paint.dim());
            }
            ry += 14;
        }
        if (!scanned) {
            Component c = Paint.c(PluginScanner.INSTANCE.running() ? "The plugin scan is still running" : "The plugin scan has not run, so only plugins found without it are here");
            Paint.text(g, Paint.clip(c, w), x, ry, Paint.yellow());
        }
    }

    private void row(GuiGraphicsExtractor g, int i, int ry, boolean hover) {
        Hit h = found.get(i).hit();
        boolean on = i == selected;
        if (HontunTheme.modern2()) {
            HontunShapes.row(g, x, ry, w, ROW_H, on, hover);
        } else {
            Paint.listCard(g, x, ry, w, ROW_H, hover);
            Paint.row(g, x, ry, w, ROW_H, on, hover);
        }
        Paint.icon(g, h.page().icon, x + 14, ry + 6, on ? Paint.acc() : Paint.dim());
        int px = Paint.iconW(h.page().icon) > 0 ? PAGE_X : 10;
        Paint.text(g, Paint.c(h.page().label), x + px, ry + 6, on ? Paint.acc() : Paint.sub());
        List<Piece> pieces = drawn.get(i);
        if (pieces == null) {
            pieces = pieces(h, w - TEXT_X - 8);
            drawn.put(i, pieces);
        }
        for (Piece p : pieces) {
            if (p.kind() == 1) g.fill(x + TEXT_X + p.x() - 1, ry + 4, x + TEXT_X + p.x() + p.w() + 1, ry + 15, Paint.fade(Paint.accent(), 0.45f));
            Paint.text(g, p.text(), x + TEXT_X + p.x(), ry + 6, p.kind() == 2 ? Paint.dim() : Paint.text());
        }
    }

    private List<Piece> pieces(Hit h, int room) {
        List<Piece> out = new ArrayList<>();
        String title = h.title(), context = h.context();
        int at = next(title, 0)[0];
        if (at > 0 && Paint.w(Paint.c(title.substring(0, at))) > room / 2) title = "…" + title.substring(Math.max(0, at - LEAD));
        int cx = run(out, title, 0, room, 0);
        if (!context.isEmpty() && cx + 30 < room) {
            cx += 10;
            int in = next(context, 0)[0];
            if (in > LEAD && cx + Paint.w(Paint.c(context.substring(0, in))) + 40 > room) context = "…" + context.substring(in - LEAD);
            run(out, context, cx, room, 2);
        }
        return out;
    }

    private int[] next(String s, int from) {
        String low = s.toLowerCase(Locale.ROOT);
        int best = -1, len = 0;
        if (low.length() == s.length()) {
            for (String word : words) {
                int i = low.indexOf(word, from);
                if (i >= 0 && (best < 0 || i < best || i == best && word.length() > len)) {
                    best = i;
                    len = word.length();
                }
            }
        }
        return new int[]{best, len};
    }

    private int run(List<Piece> out, String s, int cx, int room, int kind) {
        int from = 0;
        while (from < s.length() && cx < room) {
            int[] n = next(s, from);
            int to = n[0] < 0 ? s.length() : n[0];
            if (to > from) cx = piece(out, s.substring(from, to), cx, room, kind);
            if (n[0] < 0 || cx >= room) break;
            cx = piece(out, s.substring(n[0], n[0] + n[1]), cx, room, 1);
            from = n[0] + n[1];
        }
        return cx;
    }

    private static int piece(List<Piece> out, String s, int cx, int room, int kind) {
        Component c = Paint.c(s);
        int cw = Paint.w(c);
        if (cx + cw > room) {
            c = Paint.clip(c, Math.max(1, room - cx));
            out.add(new Piece(c, cx, Paint.w(c), kind));
            return room;
        }
        out.add(new Piece(c, cx, cw, kind));
        return cx + cw;
    }
}
