package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.bot.ScoutReason;
import cz.honzasik.hontun.bot.ScoutTask;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.serverlog.AddressInfo;
import cz.honzasik.hontun.serverlog.Changes;
import cz.honzasik.hontun.serverlog.DnsLookup;
import cz.honzasik.hontun.serverlog.LogModel;
import cz.honzasik.hontun.utils.ChannelPlugins;
import cz.honzasik.hontun.utils.ServerQuery;
import cz.honzasik.hontun.utils.HontunFlags;
import cz.honzasik.hontun.utils.HontunGeo;
import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.utils.PackScan;
import cz.honzasik.hontun.utils.Coordspoof;
import cz.honzasik.hontun.utils.ServerSoftware;
import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

final class PanelPages {
    static final int OVERVIEW = 0, NETWORK = 1, SERVERS = 2, HISTORY = 3;
    static final String[] TABS = {"Overview", "Network", "Servers", "History"};

    private static final DateTimeFormatter HM = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final int ROW = 18;
    private static final int MAX_CHANGES = 6;
    private static final int MAX_STEPS = 9;
    private static final int STEP_H = 12;
    private static final int WRAP_MAX = 12;

    private PanelPages() {}

    record Seg(String text, int color) {}

    private record Cell(String label, String value, String suffix, int level, String quality, String why, String origin) {}

    private record Node(String label, String value, int kind) {}

    static Doc build(ServerListPanel p, int tab, int w) {
        Doc d = new Doc();
        switch (tab) {
            case NETWORK -> network(p, d, w);
            case SERVERS -> servers(p, d, w);
            case HISTORY -> history(p, d, w);
            default -> overview(p, d, w);
        }
        d.layout(w, 10);
        return d;
    }

    private static ZonedDateTime time(long ms) {
        return Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault());
    }

    static String day(long ms) {
        ZonedDateTime t = time(ms);
        return t.format(t.getYear() == LocalDate.now().getYear() ? DAY : DAY_YEAR);
    }

    static String ago(long ms) {
        long s = Math.max(0L, (System.currentTimeMillis() - ms) / 1000L);
        if (s < 60) return "just now";
        if (s < 3600) return s / 60 + " min ago";
        return s < 86400 ? s / 3600 + " h ago" : day(ms);
    }

    static String duration(long ms) {
        long s = Math.max(0L, ms / 1000L);
        if (s < 60) return s + " s";
        if (s < 3600) return s / 60 + " min";
        long m = s % 3600 / 60;
        return s / 3600 + " h" + (m > 0 ? " " + m + " min" : "");
    }

    private static String number(int n) {
        return String.format(Locale.ROOT, "%,d", n).replace(',', ' ');
    }

    private static String plain(Component c) {
        if (c == null) return "";
        String s = ChatFormatting.stripFormatting(c.getString());
        return s == null ? "" : s.strip();
    }

    static String country(String cc) {
        if (cc == null || cc.isBlank()) return "";
        String n = Locale.of("", cc.toUpperCase(Locale.ROOT)).getDisplayCountry(Locale.ENGLISH);
        return n.isBlank() ? cc.toUpperCase(Locale.ROOT) : n;
    }

    static boolean online(ServerData s) {
        return s != null && (s.state() == ServerData.State.SUCCESSFUL || s.state() == ServerData.State.INCOMPATIBLE);
    }

    static boolean down(ServerData s) {
        if (s == null || online(s)) return false;
        return s.state() == ServerData.State.UNREACHABLE || s.motd != null && s.motd.getContents() instanceof TranslatableContents t
                && t.getKey().startsWith("multiplayer.status.cannot_");
    }

    private static int width(String s) { return Paint.w(Paint.c(s)); }

    private static int filled(Doc d) {
        int h = 0;
        for (Doc.Item it : d.full) h += it.h;
        return h;
    }

    private static Doc.Line sec(Doc d, int w, String title, String sub) {
        Doc.Line l = ServerPages.head(title);
        if (sub != null && !sub.isEmpty()) ServerPages.sum(l, sub, Paint.dim(), w - l.cur);
        d.add(l);
        d.add(new Doc.Gap(4));
        return l;
    }

    private static void counted(Doc d, int w, String title, int n, String sub) {
        if (Paint.term()) sec(d, w, title, sub == null || sub.isBlank() ? String.valueOf(n) : n + ", " + sub);
        else sec(d, w, title + " " + n, sub);
    }

    private static void gap(Doc d) { d.add(new Doc.Gap(10)); }

    private static Doc.Box card(int h) {
        Doc.Box b = new Doc.Box(h);
        b.style = Doc.PANEL;
        return b;
    }

    private static Doc.Line fixed(Doc.Line l) {
        for (Doc.Span s : l.spans) if (s.dy == Integer.MIN_VALUE) s.dy = 0;
        return l;
    }

    private static Doc.Line kv(Doc.Box box, int y, int w, String key, int kw) {
        Doc.Line l = new Doc.Line(ROW).text(0, key, Paint.dim(), kw - 4);
        box.put(l, 10, y, w - 20);
        return l.at(kw);
    }

    private static void kv(Doc.Box box, int y, int w, String key, int kw, String value, String extra) {
        int in = w - 20, gap = ServerPages.kvGap();
        Doc.Line l = kv(box, y, w, key, kw);
        boolean more = extra != null && !extra.isEmpty();
        int keep = more ? Math.min(width(extra), (in - kw) / 2) + gap : 0;
        l.t(value, Paint.sub(), Math.max(20, in - kw - keep));
        if (more && in - l.cur - gap > 16) l.sp(gap).t(extra, Paint.dim(), in - l.cur);
    }

    private static void right(Doc.Line l, int edge, String s, int color) {
        l.text(edge - width(s), s, color);
    }

    private static void copy(Doc.Line l, ServerListPanel p, String value, int max) {
        int iw = Paint.iconW(Paint.COPY), g = iw > 0 ? 4 : 0;
        List<Component> tip = List.of(Paint.c(value), Paint.c("Click to copy"));
        String key = "panel:" + value;
        l.t(value, Paint.sub(), Math.max(20, max - iw - g));
        l.last().on(() -> p.copy(value)).key(key).tip(tip);
        if (iw > 0) {
            l.sp(g).i(Paint.COPY, Paint.dim());
            l.last().on(() -> p.copy(value)).key(key).tip(tip);
        }
    }

    private static final class Flag extends Doc.Item {
        private final String cc;

        Flag(String cc) {
            this.cc = cc;
            this.h = HontunFlags.H;
        }

        @Override
        void draw(GuiGraphicsExtractor g, int ox, int oy, int mx, int my) {
            HontunFlags.draw(g, cc, ox + x, oy + y);
        }
    }

    private static void overview(ServerListPanel p, Doc d, int w) {
        botRow(p, d, w);
        if (p.log.visited()) lastVisit(p, d, w);
        else if (p.log.loaded()) notVisited(d, w);
        int kw = ServerPages.t6(72, 72, 72, 72, 72, 78), ch = 14 + 5 * ROW + 8;
        if (p.wide) {
            int cw = (w - 10) / 2;
            Doc.Box row = new Doc.Box(ch);
            row.put(pingCard(p, cw, ch, kw), 0, 0, cw);
            row.put(addressCard(p, w - cw - 10, ch, kw), cw + 10, 0, w - cw - 10);
            d.add(row);
        } else {
            d.add(pingCard(p, w, ch, kw));
            d.add(new Doc.Gap(8));
            d.add(addressCard(p, w, ch, kw));
        }
        gap(d);
        ServerQuery.View qv = query(p);
        ServerQuery.Result q = qv == null ? null : qv.result();
        if (q != null && q.open()) {
            String soft = q.software().isBlank() ? "open" : q.software();
            if (!q.plugins().isEmpty()) {
                counted(d, w, "Query plugins", q.plugins().size(), soft);
                queryGrid(d, w, q, p.wide ? 3 : 2, 10);
            } else {
                sec(d, w, "Query", soft + (q.pluginsHidden() ? ", plugin list turned off" : ", no plugins listed"));
            }
            gap(d);
        }
        int hh = p.wide ? Math.max(90, p.viewH - filled(d)) : 90;
        d.add(new PingBars(p, hh));
    }

    private static void botRow(ServerListPanel p, Doc d, int w) {
        ScoutTask.View v = ScoutTask.view(p.data.ip), other = v == null ? ScoutTask.any() : null;
        boolean running = v != null && v.running(), busy = other != null && other.running();
        int bh = ServerListPanel.btnH(), gap = ServerPages.btnGap(), in = w - 20, top = 6;
        String label = running ? "Stop" : p.log.visited() ? "Scan again with bot" : "Scan with bot";
        int bw = ServerPages.btnW(label);
        Doc.Line head = ServerPages.head("Bot scan");
        int room = in - bw - gap - bh - 8 - head.cur;
        if (room < 48 && !running) {
            label = p.log.visited() ? "Scan again" : "Scan";
            bw = ServerPages.btnW(label);
            room = in - bw - gap - bh - 8 - head.cur;
        }
        String sub = botStatus(p, v, other, busy);
        if (room >= 24 && !sub.isEmpty()) ServerPages.sum(head, sub, Paint.dim(), room);
        List<ScoutTask.Step> steps = v == null ? List.of() : v.steps();
        int skip = Math.max(0, steps.size() - MAX_STEPS);
        List<Doc.Line> lines = new ArrayList<>();
        for (int i = skip; i < steps.size(); i++) stepLines(p, v, steps.get(i), in, lines);
        int rows = lines.size() + (skip > 0 ? 1 : 0);
        int body = top + bh + (rows > 0 ? 6 : 0), end = body + rows * STEP_H + (rows > 0 ? 6 : top);
        boolean mine = v != null && !running && v.why() == ScoutReason.Kind.ONLINE;
        Doc.Box card = card(end + (mine ? bh + 6 : 0));
        card.put(head, 10, top + (bh - head.h) / 2, in);
        int y = body;
        if (skip > 0) {
            card.put(new Doc.Line(STEP_H).text(0, skip + (skip == 1 ? " earlier step" : " earlier steps"), Paint.dim(), in), 10, y, in);
            y += STEP_H;
        }
        for (Doc.Line l : lines) {
            card.put(l, 10, y, in);
            y += STEP_H;
        }
        d.add(card);
        String blocked = running ? null : ScoutTask.blocked();
        Runnable act = running ? p::stopBot : blocked == null ? p::scanWithBot : null;
        d.buttons.add(new Doc.Btn(label, card, 10 + bh + gap, bw, act, running ? Paint.CLOSE : Paint.REFRESH, top));
        d.buttons.add(new Doc.Btn("", card, 10, bh, p::botSettings, Paint.CUBE, top));
        if (mine) {
            String use = "Use my account";
            int uw = ServerPages.btnW(use);
            card.put(new Doc.Line(STEP_H).text(0, "Scan this once with your own account", Paint.dim(), Math.max(20, in - uw - 8)), 10, end + (bh - STEP_H) / 2, in);
            d.buttons.add(new Doc.Btn(use, card, 10, uw, blocked == null ? p::scanAsMe : null, Paint.PLAYERS, end));
        }
        gap(d);
    }

    private static String botStatus(ServerListPanel p, ScoutTask.View v, ScoutTask.View other, boolean busy) {
        long now = System.currentTimeMillis();
        if (v != null) {
            return switch (v.state()) {
                case RUNNING -> "running, " + Math.max(0L, (now - v.startedAt()) / 1000L) + " s";
                case DONE -> "done " + ago(v.endedAt());
                case FAILED -> "failed " + ago(v.endedAt());
                case STOPPED -> "stopped " + ago(v.endedAt());
            };
        }
        if (busy) return "busy with " + other.address();
        for (LogModel.Visit visit : p.log.visits()) if (visit.bot) return "last scan " + ago(visit.end);
        return p.log.loaded() ? "not scanned yet" : "";
    }

    private static void stepLines(ServerListPanel p, ScoutTask.View v, ScoutTask.Step s, int in, List<Doc.Line> out) {
        int icon, color, text = Paint.sub();
        switch (s.kind()) {
            case DONE -> {
                icon = Paint.CHECK;
                color = Paint.green();
            }
            case FAILED -> {
                icon = Paint.CLOSE;
                color = Paint.red();
                text = Paint.red();
            }
            case ACTIVE -> {
                icon = Paint.iconW(Paint.REFRESH) > 0 ? Paint.REFRESH : Paint.TILDE;
                color = Paint.acc();
                text = Paint.text();
            }
            default -> {
                icon = Paint.DOT;
                color = Paint.dim();
                text = Paint.dim();
            }
        }
        Doc.Line l = new Doc.Line(STEP_H).at(0);
        int iw = Paint.iconW(icon);
        if (iw > 0) l.i(icon, color).sp(Paint.term() ? 6 : 5);
        String at = stepTime(s.at() - v.startedAt());
        int lead = l.cur, room = Math.max(20, in - lead - width(at) - 8);
        String full = s.text(hopLabel(p, s));
        boolean kick = s.kind() == ScoutTask.Kind.FAILED || full.startsWith("Kicked");
        List<String> rows = kick ? wrapText(full, room) : List.of(full.replace('\n', ' '));
        int n = Math.min(rows.size(), WRAP_MAX);
        List<Component> tip = rows.size() > n ? List.of(Component.literal(full.strip())) : null;
        for (int i = 0; i < n; i++) {
            Doc.Line row = i == 0 ? l : new Doc.Line(STEP_H).at(lead);
            String r = rows.get(i);
            if (i == n - 1 && rows.size() > n) r += " …";
            row.t(r, text, room);
            if (i == 0) right(row, in, at, Paint.dim());
            if (tip != null) row.tip(tip);
            out.add(row);
        }
    }

    private static List<String> wrapText(String s, int max) {
        List<String> out = new ArrayList<>();
        for (String par : s.split("\\R")) {
            String t = par.strip();
            if (t.isEmpty()) continue;
            for (FormattedCharSequence seq : Paint.font().split(Paint.c(t), max)) {
                StringBuilder b = new StringBuilder();
                seq.accept((idx, st, cp) -> {
                    b.appendCodePoint(cp);
                    return true;
                });
                String r = b.toString().strip();
                if (!r.isEmpty()) out.add(r);
            }
        }
        if (out.isEmpty()) out.add("");
        return out;
    }

    private static String stepTime(long ms) {
        long t = Math.max(0L, ms);
        if (t < 10_000L) return String.format(Locale.ROOT, "%.1f s", t / 1000.0);
        return t / 1000L + " s";
    }

    private static String hopLabel(ServerListPanel p, ScoutTask.Step s) {
        if (s.hop() <= 0) return "";
        for (LogModel.Visit visit : p.log.visits()) {
            if (visit.start != s.visit()) continue;
            if (s.hop() <= visit.hops.size()) {
                int server = visit.hops.get(s.hop() - 1).server();
                if (server > 0) return "Server " + server;
            }
            break;
        }
        return s.hop() <= 1 ? "a server" : "the next server";
    }

    private static ServerQuery.View query(ServerListPanel p) {
        AddressInfo.View a = p.addr;
        if (a == null || a.ip().isEmpty() || a.port() <= 0) return null;
        return ServerQuery.get(a.ip(), a.port());
    }

    private static void queryGrid(Doc d, int w, ServerQuery.Result q, int cols, int rows) {
        List<String> names = new ArrayList<>();
        for (ServerQuery.Plugin pl : q.plugins()) names.add(pl.name());
        names.sort(String.CASE_INSENSITIVE_ORDER);
        int cap = cols * rows;
        if (names.size() > cap) {
            int more = names.size() - (cap - 1);
            names = new ArrayList<>(names.subList(0, cap - 1));
            names.add("+" + more + " more");
        }
        grid(d, w, names, cols, true);
    }

    private static void querySection(ServerListPanel p, Doc d, int w) {
        ServerQuery.View qv = query(p);
        if (qv == null) return;
        ServerQuery.Result q = qv.result();
        gap(d);
        String state = q == null ? "asking the server" : q.open() ? "open, " + q.latency() + " ms" : qv.loading() ? "asking the server" : "not open";
        sec(d, w, "Query", state);
        if (q == null || !q.open()) {
            Doc.Para text = new Doc.Para(Paint.c(q == null ? "GameSpy4 Query on UDP port " + p.addr.port() + " is being asked."
                    : "UDP port " + p.addr.port() + " did not answer. Servers turn Query on with enable-query, and DDoS protection usually blocks it."), Paint.sub(), 0);
            text.measure(w - 24);
            Doc.Box box = card(text.h + 16);
            box.put(text, 12, 8, w - 24);
            d.add(box);
            return;
        }
        int kw = ServerPages.t6(84, 84, 84, 84, 84, 90), vm = w - 20 - kw, y = 4;
        Doc.Box c = card(0);
        if (!q.software().isBlank()) kv(c, y, w, "Software", kw).t(q.software(), Paint.sub(), vm);
        else y -= ROW;
        if (!q.version().isBlank()) kv(c, y += ROW, w, "Version", kw).t(q.version(), Paint.sub(), vm);
        if (!q.map().isBlank()) kv(c, y += ROW, w, "World", kw).t(q.map(), Paint.sub(), vm);
        if (q.players() >= 0) {
            String names = q.names().isEmpty() ? null : q.names().size() + (q.names().size() == 1 ? " name listed" : " names listed");
            kv(c, y += ROW, w, "Players", kw, q.players() + (q.maxPlayers() >= 0 ? " / " + q.maxPlayers() : ""), names);
        }
        String plugins = !q.plugins().isEmpty() ? q.plugins().size() + (q.plugins().size() == 1 ? " plugin listed" : " plugins listed")
                : q.pluginsHidden() ? "plugin list turned off" : "none listed";
        kv(c, y += ROW, w, "Plugins", kw).t(plugins, Paint.sub(), vm);
        if (!q.hostIp().isBlank() && !"0.0.0.0".equals(q.hostIp())) {
            kv(c, y += ROW, w, "Listens on", kw).t(q.hostIp() + (q.hostPort() > 0 ? ":" + q.hostPort() : ""), Paint.sub(), vm);
        }
        c.h = y + ROW + 4;
        d.add(c);
        if (!q.plugins().isEmpty()) {
            d.add(new Doc.Gap(8));
            queryGrid(d, w, q, p.wide ? 3 : 2, 40);
        }
        if (!q.names().isEmpty()) {
            d.add(new Doc.Gap(8));
            List<String> names = new ArrayList<>(q.names());
            names.sort(String.CASE_INSENSITIVE_ORDER);
            int cols = p.wide ? 4 : 3, cap = cols * 10;
            if (names.size() > cap) {
                int more = names.size() - (cap - 1);
                names = new ArrayList<>(names.subList(0, cap - 1));
                names.add("+" + more + " more");
            }
            grid(d, w, names, cols, false);
        }
    }

    private static void notVisited(Doc d, int w) {
        Doc.Para text = new Doc.Para(Paint.c("Join once and Hontun logs what it finds here: software, real version, anticheat, plugins, and every server you jump to."),
                Paint.sub(), 0);
        text.measure(w - 24);
        Doc.Box box = card(34 + text.h + 8);
        Doc.Line big = new Doc.Line(18);
        String t = "Not visited yet";
        if (!Paint.term() && Paint.bigWidth(Paint.c(t)) <= w - 24) big.big(0, t, Paint.text());
        else big.text(0, t, Paint.text());
        box.put(big, 12, 9, w - 24);
        box.put(text, 12, 33, w - 24);
        d.add(box);
        gap(d);
    }

    private static void lastVisit(ServerListPanel p, Doc d, int w) {
        LogModel.Visit v = p.log.lastVisit();
        LogModel.ServerEntry e = p.log.lastServer();
        ZonedDateTime end = time(v.end);
        String when = p.wide ? end.format(DAY_YEAR) + " " + end.format(HM) : day(v.end);
        sec(d, w, "Last visit", when + (e != null ? ", " + e.label() : "") + ", " + duration(v.duration()) + (v.bot ? ", bot" : ""));
        int bh = 152, cw = w / 2;
        Doc.Box band = card(bh);
        Cell[] cells = cells(e);
        for (int i = 0; i < 4; i++) cell(band, cells[i], i % 2 * cw, i / 2 * 76, cw);
        band.vr = new int[]{cw};
        band.vrTop = 8;
        band.put(new Doc.Sep(2, 0, Doc.RULE), 8, 76, w - 16);
        d.add(band);
        gap(d);
    }

    private static Cell[] cells(LogModel.ServerEntry e) {
        if (e == null) {
            String none = "Not enough signals";
            return new Cell[]{new Cell("Software", "Unknown", null, 0, none, "", ""), new Cell("Proxy", "Unknown", null, 0, none, "", ""),
                    new Cell("Real version", "Unknown", null, 0, none, "", ""), new Cell("Anticheat", "Unknown", null, 0, none, "", "")};
        }
        boolean soft = LogModel.softwareKnown(e.software);
        Cell software = new Cell("Software", soft ? e.software : "Unknown", null, soft ? LogModel.rank(e.confidence) : 0,
                soft && !e.confidence.isBlank() ? ServerPages.conf(e.confidence) : "Not enough signals",
                e.family.isBlank() ? "" : ServerPages.cap(e.family) + " structure", e.nameOrigin);

        String[] hops = e.proxy.isBlank() ? new String[0] : e.proxy.split(" \\+ ");
        Cell proxy;
        if (hops.length > 0) {
            String why = hops.length > 1 ? "Then " + String.join(", ", List.of(hops).subList(1, hops.length)) : e.rewritesBrand ? "Rewrites the brand" : "";
            proxy = new Cell("Proxy", ServerPages.cap(hops[0]), null, 3, "At least " + ServerPages.plural(hops.length, "hop", "hops"), why, "");
        } else {
            proxy = new Cell("Proxy", e.proxyKnown ? "None" : "Unknown", null, 0, e.proxyKnown ? "Not detected" : "Not known yet", "", "");
        }

        String range = e.version.strip(), suffix = null;
        boolean known = !range.isEmpty() && !"unknown".equalsIgnoreCase(range);
        if (range.endsWith(" or newer") && range.length() > 9) {
            range = range.substring(0, range.length() - 9);
            suffix = "or newer";
        }
        Cell version = new Cell("Real version", known ? ServerPages.cap(range) : "Unknown", known ? suffix : null, known ? e.versionExact ? 3 : 2 : 0,
                known && !e.versionWhy.isBlank() ? ServerPages.cap(e.versionWhy) : "Not enough signals",
                known ? e.versionExact ? "Exact version" : "A range, not exact" : "", "");

        boolean named = LogModel.named(e.anticheat), none = LogModel.NONE_FOUND.equals(e.anticheat);
        String ac = named && !e.anticheatConfidence.isBlank() ? ServerPages.cap(e.anticheatConfidence) : named ? "Detected" : none ? "No signs of one" : "Not enough signals";
        Cell anticheat = new Cell("Anticheat", named ? e.anticheat : none ? LogModel.NONE_FOUND : "Unknown", null,
                named ? LogModel.rank(e.anticheatConfidence) : 0, ac, named && !e.anticheatSource.isBlank() ? "Detected via " + e.anticheatSource : "", "");
        return new Cell[]{software, proxy, version, anticheat};
    }

    private static void cell(Doc.Box band, Cell c, int x, int y, int cw) {
        int tx = x + 12, in = Math.max(20, cw - 16);
        boolean term = Paint.term();
        Doc.Line lab = new Doc.Line(10);
        if (HontunTheme.smog()) lab.small(0, c.label, Paint.dim());
        else lab.text(0, c.label, Paint.dim());
        fixed(lab);
        if (!c.origin.isBlank()) {
            boolean cfg = "config".equals(c.origin);
            int icon = cfg ? Paint.CONFIG : Paint.BUILTIN, pw = Paint.pillWidth(Paint.c(c.origin), Paint.NORMAL, icon), pr = cw - 22;
            if (lab.extent() + 6 + pw <= pr) lab.pill(pr - pw, c.origin, Paint.NORMAL, icon);
        }
        band.put(lab, tx, y + 8, in);
        band.put(ServerPages.bandValue(c.value, c.suffix, in), tx, y + (term ? 22 : 20), in);
        Doc.Line q = new Doc.Line(10).at(0);
        if (c.level > 0) q.m(c.level).sp(Paint.meterGap());
        String text = c.quality;
        int cut = text.toLowerCase(Locale.ROOT).lastIndexOf(" confidence");
        if (cut > 0 && q.cur + width(text) > in) text = text.substring(0, cut);
        q.t(text, Paint.sub(), Math.max(20, in - q.cur));
        band.put(fixed(q), tx, y + 42, in);
        if (!c.why.isEmpty()) band.put(fixed(new Doc.Line(10).text(0, c.why, Paint.dim(), in)), tx, y + 56, in);
    }

    private static Doc.Box pingCard(ServerListPanel p, int w, int h, int kw) {
        ServerData s = p.data;
        LogModel.Ping last = p.log.lastPing();
        boolean on = online(s);
        int vm = w - 20 - kw;
        Doc.Box c = card(h);
        Doc.Line head = ServerPages.head("Ping");
        if (!on) ServerPages.sum(head, last != null ? "last answer " + ago(last.at()) : down(s) ? "no answer yet" : "waiting for an answer",
                Paint.dim(), w - 20 - head.cur);
        c.put(head, 10, 8, w - 20);

        int online = -1, max = -1;
        if (on) {
            if (s.players != null) {
                online = s.players.online();
                max = s.players.max();
            }
        } else if (last != null) {
            online = last.online();
            max = last.max();
        }
        boolean any = on || last != null;
        String unknown = "unknown";
        Doc.Line pl = kv(c, 20, w, "Players", kw);
        pl.t(online >= 0 ? number(online) + " / " + number(max) : any ? "hidden" : unknown, Paint.sub(), vm);
        if (online >= 0 && max > 0 && w >= 260 && w - 20 - pl.cur > 74) {
            int x = w - 20 - 62, fill = Math.round(62 * Math.min(1f, online / (float) max));
            pl.box(x, 62, 4, PanelPaint.meterBack());
            if (fill > 0) pl.box(x, fill, 4, PanelPaint.meterFill());
        }

        String version = on ? LogModel.clip(plain(s.version)) : last != null ? last.version() : "";
        kv(c, 20 + ROW, w, "Versions", kw).t(version.isBlank() ? unknown : version, Paint.sub(), vm);

        int proto = on ? s.protocol : last != null ? last.protocol() : -1, mine = ServerSoftware.nativeProtocol();
        kv(c, 20 + 2 * ROW, w, "Protocol", kw).t(!any ? unknown : proto == mine ? proto + ", same as yours" : proto + ", yours is " + mine, Paint.sub(), vm);

        int ms = on && s.ping >= 0 ? (int) Math.min(s.ping, Integer.MAX_VALUE) : last != null ? last.ms() : -1;
        int lo = p.log.pingMin(), hi = p.log.pingMax();
        Doc.Line ll = kv(c, 20 + 3 * ROW, w, "Latency", kw);
        if (ms < 0) {
            ll.t(unknown, Paint.sub(), vm);
        } else {
            ll.t(ms + " ms", Paint.sub(), vm);
            if (lo >= 0) ll.sp(ServerPages.kvGap()).t("min " + Math.min(lo, ms) + ", max " + Math.max(hi, ms), Paint.dim(), Math.max(20, w - 20 - ll.cur));
        }
        kv(c, 20 + 4 * ROW, w, "Secure chat", kw).t(last == null ? unknown : last.secureChat() ? "Enforced" : "Not enforced", Paint.sub(), vm);
        return c;
    }

    private static Doc.Box addressCard(ServerListPanel p, int w, int h, int kw) {
        AddressInfo.View a = p.addr;
        int in = w - 20, vm = in - kw;
        Doc.Box c = card(h);
        Doc.Line head = ServerPages.head("Address");
        if (a.loading()) ServerPages.sum(head, "looking up", Paint.dim(), in - head.cur);
        else if (a.failed()) ServerPages.sum(head, "did not resolve", Paint.dim(), in - head.cur);
        c.put(head, 10, 8, in);
        String wait = a.loading() ? "…" : "unknown";
        Doc.Line ip = kv(c, 20, w, "IP", kw);
        if (a.ip().isEmpty()) ip.t(wait, Paint.sub(), vm);
        else copy(ip, p, a.ip(), vm);
        countryRow(c, 20 + ROW, w, kw, a, wait);
        kv(c, 20 + 2 * ROW, w, "Host", kw).t(a.org().isEmpty() ? geoOff(wait) : a.org(), Paint.sub(), vm);
        protection(kv(c, 20 + 3 * ROW, w, "Protection", kw), a);
        String srv = a.loading() ? "…" : a.srv() != null ? a.srv() : a.literal() ? "none, IP address" : a.port() == 25565 ? "none, default port" : "none, port " + a.port();
        kv(c, 20 + 4 * ROW, w, "SRV record", kw).t(srv, Paint.sub(), vm);
        return c;
    }

    private static String geoOff(String wait) {
        return !HontunGeo.enabled() ? "flags are off" : Paint.vanilla() ? "not looked up" : wait;
    }

    private static void countryRow(Doc.Box c, int y, int w, int kw, AddressInfo.View a, String wait) {
        Doc.Line l = kv(c, y, w, "Country", kw);
        if (a.country().isEmpty()) {
            l.t(geoOff(wait), Paint.sub(), w - 20 - kw);
            return;
        }
        if (HontunFlags.has(a.country())) {
            c.put(new Flag(a.country()), 10 + kw, y + 5, HontunFlags.W);
            l.sp(HontunFlags.W + 5);
        }
        l.t(country(a.country()), Paint.sub(), Math.max(20, w - 20 - l.cur));
    }

    private static void protection(Doc.Line l, AddressInfo.View a) {
        AddressInfo.Protection p = a.protection();
        if (p.shield()) l.p(p.label(), Paint.ACC, Paint.SHIELD);
        else if (p == AddressInfo.Protection.NONE) l.p("None detected", Paint.DIM, Paint.SHIELD);
        else l.t(a.loading() ? "…" : "unknown", Paint.sub());
    }

    private static final class PingBars extends Doc.Item {
        private final List<LogModel.Ping> pings;
        private final boolean players;
        private final int peak, avg, now, lost;
        private final Doc.Span[] tabs = new Doc.Span[2];
        private final int[] tabX = new int[2], tabW = new int[2];
        private final Doc.Line head = new Doc.Line(10), foot = new Doc.Line(10);

        PingBars(ServerListPanel p, int h) {
            pings = p.log.pings();
            players = p.players;
            this.h = h;
            long sum = 0;
            int top = 0, n = 0, last = -1, miss = 0;
            for (LogModel.Ping q : pings) {
                if (q.failed()) {
                    miss++;
                    continue;
                }
                int v = value(q);
                if (v < 0) continue;
                sum += v;
                n++;
                last = v;
                top = Math.max(top, v);
            }
            peak = top;
            now = last;
            lost = miss;
            avg = n == 0 ? 0 : (int) Math.round(sum / (double) n);
            String[] names = {"Ping", "Players"};
            int[] least = {44, 56};
            int at = 9, sides = HontunTheme.modern2() ? 24 : 16;
            for (int i = 0; i < 2; i++) {
                boolean on = i == 1;
                tabX[i] = at;
                tabW[i] = Math.max(least[i], width(names[i]) + sides);
                at += tabW[i] + 4;
                tabs[i] = new Doc.Span(0, Paint.c(names[i]), 0, Doc.BOX).on(() -> p.showPlayers(on));
            }
            foot.at(0);
            if (pings.isEmpty()) {
                foot.t("No answers logged yet", Paint.dim());
                return;
            }
            foot.t(pings.size() == 1 ? "last refresh" : "last " + pings.size() + " refreshes", Paint.dim());
            if (lost > 0) foot.sp(12).box(foot.cur, 5, 5, Paint.red()).sp(8).t(lost == 1 ? "no answer once" : "no answer " + lost + " times", Paint.dim());
        }

        private int value(LogModel.Ping q) {
            return players ? q.online() : q.ms();
        }

        @Override
        void measure(int width) {
            head.x = 10;
            head.y = 9;
            head.w = width - 20;
            foot.x = 10;
            foot.y = h - 16;
            foot.w = width - 20;
            if (!head.spans.isEmpty() || now < 0) return;
            boolean stale = !pings.isEmpty() && pings.getLast().failed();
            String a = players ? (stale ? "last " : "now ") + number(now) : "avg " + avg + " ms", b = "peak " + number(peak);
            int bw = width(b), aw = width(a), bx = width - 20 - bw, ax = bx - 8 - aw, from = tabX[1] + tabW[1] - 2;
            if (ax > from) {
                head.text(ax, a, players ? Paint.text() : Paint.sub());
                head.text(bx, b, Paint.dim());
            } else if (width - 20 - aw > from) head.text(width - 20 - aw, a, players ? Paint.text() : Paint.sub());
        }

        private int max() { return players ? Math.max(10, Math.round(peak * 1.06f)) : Math.max(60, Math.round(peak * 1.15f)); }

        private int slot() {
            return Math.min(11, Math.max(2, (w - 20) / Math.max(1, pings.size()) - 2)) + 2;
        }

        private int left(int i) {
            int s = slot(), n = pings.size();
            return x + w - 10 - n * s + 2 + i * s;
        }

        private boolean onTab(int i, int ox, int oy, int mx, int my) {
            int tx = ox + x + tabX[i], ty = oy + y + 6;
            return mx >= tx && mx < tx + tabW[i] && my >= ty && my < ty + 16;
        }

        @Override
        void draw(GuiGraphicsExtractor g, int ox, int oy, int mx, int my) {
            int bx = ox + x, by = oy + y;
            Paint.panel(g, bx, by, w, h);
            for (int i = 0; i < 2; i++) {
                boolean on = players == (i == 1);
                PanelPaint.row(g, bx + tabX[i], by + 6, tabW[i], 16, on, onTab(i, ox, oy, mx, my));
                Component c = tabs[i].text;
                Paint.text(g, c, bx + tabX[i] + (tabW[i] - Paint.w(c)) / 2, by + 10, on ? Paint.acc() : Paint.dim());
            }
            head.draw(g, bx, by, -1, -1);
            foot.draw(g, bx, by, -1, -1);
            int base = by + h - 22, span = h - 54, bw = slot() - 2, max = max();
            if (span <= 4) return;
            HontunShapes.Batch b = new HontunShapes.Batch(g);
            for (int i = 0; i < 3; i++) {
                int gy = base - Math.round(span * i / 2f);
                b.fill(bx + 10, gy, bx + w - 10, gy + 1, PanelPaint.barGrid());
            }
            int red = Paint.red(), now = newest();
            for (int i = 0; i < pings.size(); i++) {
                LogModel.Ping q = pings.get(i);
                int lx = ox + left(i);
                boolean over = over(i, ox, oy, mx, my);
                if (q.failed()) {
                    b.fill(lx, base - span + 4, lx + bw, base, (over ? 0x48000000 : 0x26000000) | red & 0xFFFFFF);
                    b.fill(lx, base - 3, lx + bw, base, red);
                    continue;
                }
                int v = value(q);
                if (v < 0) {
                    b.fill(lx, base - 1, lx + bw, base, Paint.dim());
                    continue;
                }
                int bh = Math.max(players ? 1 : 3, Math.round(span * Math.min(1f, v / (float) max)));
                int col = PanelPaint.bar(i == now, players || v > avg * 1.25f);
                if (over) col = Paint.mix(col, 0xFFFFFFFF, 0.25f);
                b.fill(lx, base - bh, lx + bw, base, col);
            }
            b.flush();
        }

        private int newest() {
            for (int i = pings.size() - 1; i >= 0; i--) if (!pings.get(i).failed()) return i;
            return -1;
        }

        private boolean over(int i, int ox, int oy, int mx, int my) {
            int lx = ox + left(i), base = oy + y + h - 22;
            return mx >= lx - 1 && mx < lx + slot() - 1 && my >= base - (h - 54) && my < base;
        }

        @Override
        Doc.Span spanAt(int ox, int oy, int mx, int my) {
            for (int i = 0; i < 2; i++) if (onTab(i, ox, oy, mx, my)) return tabs[i];
            for (int i = 0; i < pings.size(); i++) {
                if (over(i, ox, oy, mx, my)) return new Doc.Span(0, Component.empty(), 0, Doc.BOX).tip(tip(i));
            }
            return null;
        }

        private Doc.Tip tip(int i) {
            LogModel.Ping q = pings.get(i);
            Doc.Tip t = new Doc.Tip();
            if (!q.failed()) {
                t.line().text(0, moment(q.at()), Paint.text());
                t.line().text(0, q.ms() + " ms", players ? Paint.dim() : Paint.sub());
                t.line().text(0, q.online() < 0 ? "Player count hidden" : ServerPages.plural(q.online(), "player", "players") + (q.max() > 0 ? " of " + q.max() : ""),
                        players ? Paint.sub() : Paint.dim());
                return t;
            }
            int from = i, to = i;
            while (from > 0 && pings.get(from - 1).failed()) from--;
            while (to < pings.size() - 1 && pings.get(to + 1).failed()) to++;
            t.line().text(0, moment(pings.get(from).at()), Paint.text());
            int n = to - from + 1;
            t.line().text(0, n == 1 ? "No answer" : "No answer for " + n + " refreshes", Paint.red());
            t.line().text(0, to == pings.size() - 1 ? "No answer since then" : "Back after about " + duration(pings.get(to + 1).at() - pings.get(from).at()), Paint.dim());
            return t;
        }

        private static String moment(long at) {
            return day(at) + ", " + time(at).format(HM);
        }

        @Override
        String copy() {
            if (now < 0) return "";
            String s = players ? "Players " + now + ", peak " + peak : "Ping history avg " + avg + " ms, peak " + peak + " ms";
            return lost > 0 ? s + ", no answer " + lost + "x" : s;
        }
    }

    private static final class RouteDots extends Doc.Item {
        private final List<Node> nodes;

        RouteDots(List<Node> nodes) {
            this.nodes = nodes;
            this.h = nodes.size() * 26;
        }

        @Override
        void draw(GuiGraphicsExtractor g, int ox, int oy, int mx, int my) {
            int bx = ox + x, by = oy + y;
            for (int i = 0; i < nodes.size(); i++) {
                int ny = by + i * 26;
                if (i < nodes.size() - 1) g.fill(bx + 3, ny + 14, bx + 4, ny + 31, nodes.get(i + 1).kind == 0 ? PanelPaint.wire() : Paint.accLo());
                if (nodes.get(i).kind == 0) PanelPaint.hollow(g, bx, ny + 6);
                else Paint.routeMark(g, bx, ny + 6, true);
            }
        }
    }

    private static boolean shieldName(String s) {
        return DnsLookup.shieldName(s) != null;
    }

    private static void network(ServerListPanel p, Doc d, int w) {
        AddressInfo.View a = p.addr;
        boolean shield = a.protection().shield();
        sec(d, w, "Route", a.loading() ? "looking up" : a.failed() ? "the name did not resolve" : null);
        List<Node> nodes = new ArrayList<>();
        nodes.add(new Node("Your address", a.hostname(), 1));
        if (a.srv() != null) nodes.add(new Node("SRV record", a.srv(), shieldName(a.srv().replaceAll(":\\d+$", "")) ? 2 : 1));
        for (String c : a.cnames()) nodes.add(new Node("DNS alias", c, shieldName(c) ? 2 : 1));
        if (!a.ip().isEmpty() && !(a.literal() && !shield)) {
            String more = a.ips().size() > 1 ? ", +" + (a.ips().size() - 1) + " more" : "";
            nodes.add(shield ? new Node("Edge", a.ip() + ", " + a.protection().label() + more, 2) : new Node("Server", a.ip() + (a.org().isEmpty() ? "" : ", " + a.org()) + more, 1));
        }
        if (shield) nodes.add(new Node("Origin", "hidden", 0));
        else if (a.loading()) nodes.add(new Node("Server", "…", 0));
        int lx = 18, vx = 92;
        for (Node n : nodes) vx = Math.max(vx, lx + width(n.label) + 8);
        Doc.Box route = new Doc.Box(nodes.size() * 26 - 6);
        route.put(new RouteDots(nodes), 0, 0, 8);
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            Doc.Line l = new Doc.Line(10).text(0, n.label, Paint.dim());
            l.text(vx - lx, n.value, n.kind == 0 ? Paint.dim() : n.kind == 2 ? Paint.acc() : Paint.text(), Math.max(20, w - vx));
            route.put(fixed(l), lx, i * 26 + 5, w - lx);
        }
        d.add(route);
        gap(d);

        int sup = 0, pw = 0;
        for (AddressInfo.Evidence e : a.evidence()) {
            if (e.supports()) sup++;
            pw = Math.max(pw, Paint.pillWidth(Paint.c(e.source()), Paint.NORMAL, -1));
        }
        if (!a.evidence().isEmpty()) {
            String label = a.protection().shield() ? a.protection().label() : "protection";
            sec(d, w, "How it was found", sup > 0 ? ServerPages.plural(sup, "signal", "signals") + " for " + label : "no protection found");
            int rw = 0;
            if (p.wide) {
                rw = width("info");
                for (AddressInfo.Evidence e : a.evidence()) if (e.supports()) rw = Math.max(rw, width(e.provider().label()));
                rw += 4;
            }
            int dx = 14 + pw + 8;
            for (AddressInfo.Evidence e : a.evidence()) {
                Doc.Line l = new Doc.Line(ROW);
                l.icon(2, e.supports() ? Paint.PLUS : Paint.DOT, e.supports() ? Paint.green() : Paint.dim());
                l.pill(14, e.source(), Paint.NORMAL, -1);
                l.text(dx, e.text(), Paint.sub(), Math.max(20, w - dx - (rw > 0 ? rw + 8 : 4)));
                if (rw > 0) right(l, w - 4, e.supports() ? e.provider().label() : "info", Paint.dim());
                l.ruleBottom = ServerPages.rowRules();
                d.add(l);
            }
            gap(d);
        }

        sec(d, w, "Address", null);
        int kw = ServerPages.t6(84, 84, 84, 84, 84, 90), vm = w - 20 - kw, y = 4;
        Doc.Box c = card(0);
        String wait = a.loading() ? "…" : "unknown";
        kv(c, y, w, "Hostname", kw).t(a.literal() ? "none, IP address" : a.hostname(), Paint.sub(), vm);
        Doc.Line ipl = kv(c, y += ROW, w, "IP and port", kw);
        if (a.ip().isEmpty()) ipl.t(wait, Paint.sub(), vm);
        else copy(ipl, p, (a.ip().indexOf(':') >= 0 ? "[" + a.ip() + "]" : a.ip()) + ":" + a.port(), vm);
        if (a.ips().size() > 1) {
            String rest = String.join(", ", a.ips().subList(1, a.ips().size()));
            kv(c, y += ROW, w, "Also", kw).t(rest, Paint.sub(), vm);
        }
        kv(c, y += ROW, w, "Reverse DNS", kw).t(a.ptr() != null ? a.ptr() : a.loading() ? "…" : "none", Paint.sub(), vm);
        countryRow(c, y += ROW, w, kw, a, wait);
        if (!a.org().isEmpty()) kv(c, y += ROW, w, "Host", kw, a.org(), a.asn() > 0 ? "AS" + a.asn() : null);
        protection(kv(c, y += ROW, w, "Protection", kw), a);
        c.h = y + ROW + 4;
        d.add(c);
        querySection(p, d, w);
        addressHistory(p, d, w);
    }

    private static void addressHistory(ServerListPanel p, Doc d, int w) {
        List<LogModel.Address> all = p.log.addresses();
        if (all.isEmpty()) return;
        gap(d);
        sec(d, w, "Address history", p.wide ? "what the name pointed to" : null);
        int n = all.size(), dw = 0, iw = 0;
        String[] dates = new String[n];
        for (int i = 0; i < n; i++) {
            LogModel.Address a = all.get(i);
            String from = day(a.from()), to = i == 0 ? "now" : day(i > 0 ? all.get(i - 1).from() : a.to());
            dates[i] = from.equals(to) ? from : from + " to " + to;
            dw = Math.max(dw, width(dates[i]));
            iw = Math.max(iw, Math.min(width(a.ip()), p.wide ? 110 : 92));
        }
        int in = w - 20, ix = dw + 10, px = ix + iw + 10;
        Doc.Box c = card(8 + n * 20 + 4);
        for (int i = 0; i < n; i++) {
            LogModel.Address a = all.get(i);
            AddressInfo.Protection own = AddressInfo.Protection.of(a.protection());
            AddressInfo.Protection after = i > 0 ? AddressInfo.Protection.of(all.get(i - 1).protection()) : AddressInfo.Protection.UNKNOWN;
            boolean shield = own.shield(), next = after.shield();
            Doc.Line l = new Doc.Line(10).text(0, dates[i], Paint.dim());
            l.text(ix, a.ip(), Paint.sub(), Math.min(iw, Math.max(20, in - ix)));
            if (a.ips().size() > 1) l.last().tip(a.ips().stream().map(s -> (Component) Paint.c(s)).toList());
            boolean moved = i > 0 && own != after && (shield || next);
            String note = i == 0 ? "current" : next && own != after ? "then moved to " + after.label() : !next && shield ? "then left " + own.label() : "then changed";
            int nc = moved ? Paint.yellow() : Paint.dim(), room = in - px, nw = p.wide ? width(note) + 8 : 0;
            String prot = shield ? own.label() + " edge" : own == AddressInfo.Protection.NONE ? "direct" : "unknown";
            if (nw > 0 && room - nw < width(prot)) {
                nw = 0;
            }
            if (room > 24) l.text(px, prot, shield ? Paint.acc() : Paint.dim(), room - nw);
            if (nw > 0) right(l, in, note, nc);
            c.put(fixed(l), 10, 8 + i * 20, in);
        }
        d.add(c);
    }

    private static final class RowBg extends Doc.Item {
        private final boolean active;

        RowBg(boolean active) {
            this.active = active;
            this.h = 22;
        }

        @Override
        void draw(GuiGraphicsExtractor g, int ox, int oy, int mx, int my) {
            PanelPaint.row(g, ox + x, oy + y, w, h, active, hit(ox, oy, mx, my));
        }
    }

    private static final class Wire extends Doc.Item {
        private final int top, bottom, arm;

        Wire(int top, int bottom, int arm) {
            this.top = top;
            this.bottom = bottom;
            this.arm = arm;
            this.h = 26;
        }

        @Override
        void draw(GuiGraphicsExtractor g, int ox, int oy, int mx, int my) {
            int bx = ox + x + 9, by = oy + y, c = PanelPaint.wire();
            g.fill(bx, by + top, bx + 1, by + bottom, c);
            if (arm > 0) g.fill(bx + 1, by + 10, ox + x + arm, by + 11, c);
        }
    }

    private static Set<Integer> roots(LogModel.View log) {
        Set<Integer> out = new HashSet<>();
        for (LogModel.Visit v : log.visits()) {
            List<Integer> path = v.path();
            if (!path.isEmpty() && path.getFirst() > 0) out.add(path.getFirst());
        }
        for (LogModel.ServerEntry e : log.servers()) {
            if (LogModel.JOIN.equals(e.how) || LogModel.TRANSFER.equals(e.how)) out.add(e.index);
        }
        return out;
    }

    static int selected(ServerListPanel p) {
        if (p.log.server(p.selServer) != null) return p.selServer;
        LogModel.ServerEntry e = p.log.lastServer();
        if (e != null) return e.index;
        return p.log.servers().isEmpty() ? 0 : p.log.servers().getFirst().index;
    }

    private static String about(LogModel.ServerEntry e) {
        String soft = LogModel.softwareKnown(e.software) ? e.software : "software not known";
        return e.version.isBlank() || "unknown".equalsIgnoreCase(e.version) ? soft : soft + " " + e.version;
    }

    private static String proxyOf(LogModel.View log) {
        LogModel.ServerEntry last = log.lastServer();
        if (last != null && !last.proxy.isBlank()) return last.proxy;
        for (LogModel.ServerEntry e : log.servers()) if (!e.proxy.isBlank()) return e.proxy;
        return "";
    }

    private static void servers(ServerListPanel p, Doc d, int w) {
        List<LogModel.ServerEntry> all = p.log.servers();
        sec(d, w, "Servers", "by how you got there");
        String proxy = proxyOf(p.log);
        boolean known = false;
        for (LogModel.ServerEntry e : all) known |= e.proxyKnown;
        Doc.Box pb = card(20);
        Doc.Line pl = new Doc.Line(20).at(0);
        if (Paint.iconW(Paint.CONNECTION) > 0) pl.i(Paint.CONNECTION, Paint.acc()).sp(7);
        if (!proxy.isBlank()) {
            String[] hops = proxy.split(" \\+ ");
            String name = ServerPages.cap(hops[0]);
            String low = name.toLowerCase(Locale.ROOT);
            pl.t(low.endsWith("proxy") ? name : name + " proxy", Paint.text()).sp(7);
            pl.t("at least " + ServerPages.plural(hops.length, "hop", "hops"), Paint.dim(), Math.max(20, w - 16 - pl.cur));
        } else {
            pl.t(known ? "No proxy detected" : "Proxy not known yet", Paint.text(), w - 16 - pl.cur);
        }
        pb.put(pl, 8, 0, w - 16);
        d.add(pb);
        d.add(new Doc.Gap(6));

        Set<Integer> roots = roots(p.log);
        List<LogModel.ServerEntry> order = new ArrayList<>();
        for (LogModel.ServerEntry e : all) if (roots.contains(e.index)) order.add(e);
        int first = order.size();
        for (LogModel.ServerEntry e : all) if (!roots.contains(e.index)) order.add(e);
        int sel = selected(p), lw = 0;
        for (LogModel.ServerEntry e : order) lw = Math.max(lw, width(e.label()));
        for (int i = 0; i < order.size(); i++) {
            LogModel.ServerEntry e = order.get(i);
            boolean child = first > 0 && i >= first, on = e.index == sel, more = i < order.size() - 1;
            int ind = child ? 16 : 0, rw = w - ind;
            Doc.Box box = new Doc.Box(more ? 26 : 22);
            if (child) box.put(new Wire(i == first ? -4 : 0, more ? 26 : 11, ind), 0, 0, ind);
            box.put(new RowBg(on), ind, 0, rw);
            Doc.Line l = new Doc.Line(22);
            String seen = ago(e.lastSeen);
            int tx = 10 + lw + 10, sx = rw - 8 - width(seen);
            l.text(10, e.label(), on ? Paint.text() : Paint.sub());
            l.text(tx, about(e), Paint.dim(), Math.max(20, sx - 8 - tx));
            l.text(sx, seen, Paint.dim());
            l.act = () -> p.selectServer(e.index);
            box.put(l, ind, 0, rw);
            d.add(box);
        }
        LogModel.ServerEntry e = p.log.server(sel);
        if (e != null) detail(p, d, w, e);
    }

    private static List<Integer> way(LogModel.View log, int index) {
        for (LogModel.Visit v : log.visits()) {
            List<Integer> path = v.path();
            int at = path.indexOf(index);
            if (at >= 0) return path.subList(0, at + 1);
        }
        return List.of(index);
    }

    private static final String[] SUB = {"Overview", "Software", "Anticheat", "Version", "Plugins", "Players", "World", "Connection", "Channels", "Cookies"};

    private static void detail(ServerListPanel p, Doc d, int w, LogModel.ServerEntry e) {
        int shots = e.shotCount();
        int idx = Math.max(0, Math.min(p.shotIndex, shots - 1));
        LogModel.Shot s = e.shotAt(idx);

        d.add(new Doc.Gap(8));
        Doc.Line t = new Doc.Line(20);
        int tw;
        if (Paint.term()) {
            t.text(0, e.label(), Paint.text());
            tw = width(e.label());
        } else {
            t.big(0, e.label(), Paint.text());
            tw = Paint.bigWidth(Paint.c(e.label()));
        }
        boolean soft = LogModel.softwareKnown(s.software());
        if (soft && tw + 8 + Paint.pillWidth(Paint.c(s.software()), Paint.NORMAL, -1) <= w) t.pill(tw + 8, s.software(), Paint.NORMAL, -1);
        d.add(t);
        d.add(new Doc.Gap(2));

        hostPath(p, d, w, e);
        d.add(new Doc.Gap(4));
        datePicker(p, d, w, idx, shots, s);
        LogModel.Shot older = idx < shots - 1 ? e.shotAt(idx + 1) : null;
        List<Changes.Change> diff = older == null ? List.of() : Changes.between(older, s, false);
        if (!diff.isEmpty()) changedCard(d, w, older, diff);
        subTabs(p, d, w, diff);

        switch (p.subPage) {
            case 1 -> sSoftware(d, w, s);
            case 2 -> sAnticheat(d, w, s);
            case 3 -> sVersion(d, w, s);
            case 4 -> sPlugins(p, d, w, s, diff);
            case 5 -> sPlayers(p, d, w, s);
            case 6 -> sWorld(p, d, w, e, s, idx == 0);
            case 7 -> sConnection(p, d, w, e, s);
            case 8 -> sChannels(p, d, w, s);
            case 9 -> sCookies(p, d, w, s);
            default -> sOverview(p, d, w, e, s, diff);
        }
    }

    private static void hostPath(ServerListPanel p, Doc d, int w, LogModel.ServerEntry e) {
        List<Integer> way = way(p.log, e.index);
        Doc.Line b = new Doc.Line(12).at(0);
        int tail = 0;
        for (int i : way) tail += width(" > ") + width(i > 0 ? "Server " + i : "?");
        boolean all = tail + 40 <= w;
        if (!all) tail = width(" > ") + width(e.label());
        b.t(p.addr.hostname(), Paint.dim(), Math.max(40, w - tail));
        List<Integer> show = all ? way : List.of(e.index);
        for (int i = 0; i < show.size(); i++) {
            b.t(" > ", Paint.dim());
            b.t(show.get(i) > 0 ? "Server " + show.get(i) : "?", i == show.size() - 1 ? Paint.acc() : Paint.dim());
        }
        d.add(b);
    }

    private static void datePicker(ServerListPanel p, Doc d, int w, int idx, int shots, LogModel.Shot s) {
        Doc.Box box = card(20);
        Doc.Line l = new Doc.Line(20).at(0);
        boolean newer = idx > 0, older = idx < shots - 1;
        int ay = 0;
        l.text(10, "<", older ? Paint.acc() : Paint.dim(), 10).last().on(older ? () -> p.setShot(idx + 1) : null).pad(6);
        String tag = idx == 0 ? "Latest" : "Snapshot " + (shots - idx) + " of " + shots;
        String when = day(s.at());
        if (s.firstAt() > 0 && s.firstAt() < s.at() - 86_400_000L) when = day(s.firstAt()) + " to " + when;
        String mid = tag + " · " + when + (s.bot() ? " · bot" : "");
        int rx = w - 16 - width(">");
        l.text(24, mid, Paint.sub(), Math.max(20, rx - 8 - 24));
        l.text(rx, ">", newer ? Paint.acc() : Paint.dim()).last().on(newer ? () -> p.setShot(idx - 1) : null).pad(6);
        box.put(l, 8, ay, w - 16);
        d.add(box);
        d.add(new Doc.Gap(6));
    }

    private static Changes.Change of(List<Changes.Change> diff, Changes.Kind kind) {
        for (Changes.Change c : diff) if (c.kind() == kind) return c;
        return null;
    }

    private static String fit(List<String> names, int max) {
        String out = "";
        for (int i = 0; i < names.size(); i++) {
            String next = i == 0 ? names.get(i) : out + ", " + names.get(i);
            int left = names.size() - i - 1;
            if (i > 0 && width(left > 0 ? next + " +" + left : next) > max) return out + " +" + (left + 1);
            out = next;
        }
        return out;
    }

    private static int side(Doc.Line l, int icon, int color, List<String> names, int max) {
        if (names.isEmpty()) return 0;
        int iw = Paint.iconW(icon);
        if (iw > 0) l.i(icon, color).sp(4);
        else l.t(icon == Paint.PLUS ? "+ " : "- ", color);
        int room = Math.max(20, max - iw - 4);
        l.t(fit(names, room), color, room);
        l.last().tip(List.of(Paint.c(icon == Paint.PLUS ? "New plugins" : "Plugins that are gone"), Paint.c(String.join(", ", names.subList(0, Math.min(60, names.size()))))));
        return 1;
    }

    private static void changedCard(Doc d, int w, LogModel.Shot older, List<Changes.Change> diff) {
        int in = w - 18, n = 0;
        List<String> other = new ArrayList<>();
        for (Changes.Change c : diff) {
            n += c.count();
            if (c.kind() != Changes.Kind.PLUGINS) for (ChangeText.Part part : ChangeText.brief(c)) other.add(part.text());
        }
        Changes.Change plugins = of(diff, Changes.Kind.PLUGINS);
        int rows = (plugins == null ? 0 : 1) + (other.isEmpty() ? 0 : 1);
        Doc.Box box = card(22 + 13 * rows);
        String many = ServerPages.plural(n, "change", "changes");
        Doc.Line top = new Doc.Line(10).text(0, "Changed s" + OverviewExtras.since(older.at()).substring(1), Paint.text(), Math.max(20, in - width(many) - 8));
        right(top, in, many, Paint.dim());
        box.put(top, 9, 5, in);
        int y = 18;
        if (plugins != null) {
            Doc.Line l = new Doc.Line(10).at(0);
            boolean both = !plugins.added().isEmpty() && !plugins.removed().isEmpty();
            int gone = both ? Math.min(in / 2 - 8, 14 + width(String.join(", ", plugins.removed().subList(0, Math.min(20, plugins.removed().size()))))) : 0;
            side(l, Paint.PLUS, Paint.green(), plugins.added(), in - gone - (both ? 10 : 0));
            if (both) l.sp(10);
            side(l, Paint.MINUS, Paint.red(), plugins.removed(), in - l.cur);
            box.put(l, 9, y, in);
            y += 13;
        }
        if (!other.isEmpty()) {
            Doc.Line l = new Doc.Line(10).at(0);
            if (Paint.iconW(Paint.REFRESH) > 0) l.i(Paint.REFRESH, Paint.yellow()).sp(4);
            l.t(fit(other, in - l.cur), Paint.yellow(), in - l.cur);
            List<Component> tip = new ArrayList<>(List.of(Paint.c("Other changes")));
            for (String s : other) tip.add(Paint.c(ServerPages.cap(s)));
            l.last().tip(tip);
            box.put(l, 9, y, in);
        }
        d.add(box);
        d.add(new Doc.Gap(7));
    }

    private static ChangeText.Badge changes(Map<ServerInfoScreen.Page, ChangeText.Badge> pages, int sub) {
        ServerInfoScreen.Page page = switch (sub) {
            case 1 -> ServerInfoScreen.Page.SOFTWARE;
            case 2 -> ServerInfoScreen.Page.ANTICHEAT;
            case 3 -> ServerInfoScreen.Page.VERSION;
            case 4 -> ServerInfoScreen.Page.PLUGINS;
            case 6 -> ServerInfoScreen.Page.WORLD;
            case 7 -> ServerInfoScreen.Page.CONNECTION;
            case 8 -> ServerInfoScreen.Page.CHANNELS;
            default -> null;
        };
        return page == null ? null : pages.get(page);
    }

    private static void subTabs(ServerListPanel p, Doc d, int w, List<Changes.Change> diff) {
        Map<ServerInfoScreen.Page, ChangeText.Badge> pages = ChangeText.pages(diff);
        int gap = Paint.term() ? 8 : 10, x = 0;
        Doc.Line line = new Doc.Line(13).at(0);
        for (int i = 0; i < SUB.length; i++) {
            ChangeText.Badge moved = changes(pages, i);
            String count = i == 4 && moved != null ? " " + (moved.added() + moved.removed()) : "";
            int lw = width(SUB[i]), tw = lw + (count.isEmpty() ? 0 : width(count));
            if (x > 0 && x + tw > w) {
                d.add(line);
                line = new Doc.Line(13).at(0);
                x = 0;
            }
            boolean on = i == p.subPage;
            int page = i;
            line.text(x, SUB[i], on ? Paint.acc() : moved != null ? Paint.yellow() : Paint.dim()).last().on(() -> p.setSubPage(page));
            if (!count.isEmpty()) line.text(x + lw, count, moved.color()).last().on(() -> p.setSubPage(page));
            x += tw + gap;
        }
        d.add(line);
        d.add(new Doc.Gap(6));
    }

    private static Doc.Box kvCard() {
        return card(0);
    }

    private static void endCard(Doc d, Doc.Box c, int rows) {
        c.h = 4 + rows * ROW + 4;
        d.add(c);
    }

    private static String conf(String confidence) {
        return confidence == null || confidence.isBlank() ? null : confidence.toLowerCase(Locale.ROOT).replace(" confidence", "");
    }

    private static void sOverview(ServerListPanel p, Doc d, int w, LogModel.ServerEntry e, LogModel.Shot s, List<Changes.Change> diff) {
        boolean soft = LogModel.softwareKnown(s.software());
        int kw = ServerPages.t6(88, 88, 88, 88, 88, 90), y = 4, rows = 0;
        Doc.Box c = kvCard();
        kv(c, y, w, "Software", kw, soft ? s.software() : "unknown", soft ? conf(s.confidence()) : null);
        rows++;
        boolean ver = !s.version().isBlank() && !"unknown".equalsIgnoreCase(s.version());
        String why = s.versionWhy().strip();
        if (why.toLowerCase(Locale.ROOT).startsWith("from the ")) why = why.substring(9);
        kv(c, y += ROW, w, "Real version", kw, ver ? s.version() : "unknown", ver ? why : null);
        rows++;
        boolean named = LogModel.named(s.anticheat());
        kv(c, y += ROW, w, "Anticheat", kw, named ? s.anticheat() : LogModel.NONE_FOUND.equals(s.anticheat()) ? "none found" : "unknown",
                named ? conf(s.anticheatConfidence()) : null);
        rows++;
        kv(c, y += ROW, w, "World", kw, s.world().isBlank() ? "unknown" : s.world(), null);
        rows++;
        String how = LogModel.howText(e.how);
        kv(c, y += ROW, w, "Jump seen by", kw, how.isEmpty() ? "unknown" : how, null);
        rows++;
        for (LogModel.Pack pack : s.packs()) {
            Doc.Line l = kv(c, y += ROW, w, "Resource pack", kw);
            String origin = "PROXY".equals(pack.origin()) ? "Proxy" : "BACKEND".equals(pack.origin()) ? "Backend" : "Unknown";
            Doc.Tip tip = Doc.Tip.of(List.of(Paint.c(origin), Paint.c(ServerPages.cap(ServerPages.or(pack.why(), "no reason logged"))),
                    Paint.c(ServerPages.cap(ServerPages.or(pack.loaded(), "")))));
            l.t(origin, Paint.sub()).last().tip(tip);
            if (!pack.loaded().isBlank()) l.sp(ServerPages.kvGap()).t(pack.loaded(), Paint.dim(), Math.max(20, w - 20 - l.cur)).last().tip(tip);
            rows++;
        }
        kv(c, y += ROW, w, "Visits", kw, String.valueOf(e.visits), e.firstSeen > 0 ? "first " + day(e.firstSeen) : null);
        rows++;
        endCard(d, c, rows);

        gap(d);
        pluginSummary(p, d, w, s, diff);
        if (!s.players().isEmpty()) {
            gap(d);
            counted(d, w, "Players seen", s.players().size(), "latest first");
            grid(d, w, s.players(), p.wide ? 3 : 2, false);
        }
    }

    private static void pluginSummary(ServerListPanel p, Doc d, int w, LogModel.Shot s, List<Changes.Change> diff) {
        if (s.pluginsAt() <= 0) {
            sec(d, w, "Plugins", "not scanned on this join");
            return;
        }
        List<String> names = new ArrayList<>(s.plugins());
        Changes.Change plugins = of(diff, Changes.Kind.PLUGINS);
        Set<String> added = new TreeSet<>(String.CASE_INSENSITIVE_ORDER), gone = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        if (plugins != null) {
            added.addAll(plugins.added());
            gone.addAll(plugins.removed());
        }
        int now = names.size();
        names.addAll(gone);
        names.sort(String.CASE_INSENSITIVE_ORDER);
        if (names.isEmpty()) {
            sec(d, w, "Plugins", "none found");
            return;
        }
        counted(d, w, "Plugins", now, "from " + day(s.pluginsAt()));
        grid(d, w, names, p.wide ? 3 : 2, true, added, gone);
    }

    private static void sSoftware(Doc d, int w, LogModel.Shot s) {
        boolean soft = LogModel.softwareKnown(s.software());
        int kw = ServerPages.t6(104, 104, 100, 104, 104, 104), y = 4, rows = 0;
        Doc.Box c = kvCard();
        kv(c, y, w, "Software", kw, soft ? s.software() : "unknown", soft ? conf(s.confidence()) : null);
        rows++;
        kv(c, y += ROW, w, "Structure", kw, s.family().isBlank() ? "unknown" : ServerPages.cap(s.family()), null);
        rows++;
        kv(c, y += ROW, w, "Name seen in", kw, s.nameOrigin().isBlank() ? "unknown" : "CONFIG".equalsIgnoreCase(s.nameOrigin()) ? "server config" : "built-in", null);
        rows++;
        kv(c, y += ROW, w, "Brand", kw, s.brand().isBlank() ? "not seen" : s.brand(), null);
        rows++;
        String proxy = s.proxy().isBlank() ? (s.proxyKnown() ? "none detected" : "not known yet") : ServerPages.cap(s.proxy().split(" \\+ ")[0]);
        kv(c, y += ROW, w, "Proxy", kw, proxy, s.rewritesBrand() ? "rewrites brand" : null);
        rows++;
        endCard(d, c, rows);
    }

    private static void sAnticheat(Doc d, int w, LogModel.Shot s) {
        boolean named = LogModel.named(s.anticheat());
        boolean none = LogModel.NONE_FOUND.equals(s.anticheat());
        int kw = ServerPages.t6(104, 104, 100, 104, 104, 104), y = 4, rows = 0;
        Doc.Box c = kvCard();
        kv(c, y, w, "Anticheat", kw, named ? s.anticheat() : none ? "none found" : "unknown", named ? conf(s.anticheatConfidence()) : null);
        rows++;
        kv(c, y += ROW, w, "Confidence", kw, named && !s.anticheatConfidence().isBlank() ? ServerPages.cap(s.anticheatConfidence()) : "—", null);
        rows++;
        kv(c, y += ROW, w, "Detected via", kw, named && !s.anticheatSource().isBlank() ? s.anticheatSource() : "—", null);
        rows++;
        endCard(d, c, rows);
        if (none) {
            gap(d);
            d.add(Doc.note("No anticheat plugin or packet was seen on this join. That is not proof there is none."));
        }
    }

    private static void sVersion(Doc d, int w, LogModel.Shot s) {
        boolean ver = !s.version().isBlank() && !"unknown".equalsIgnoreCase(s.version());
        int kw = ServerPages.t6(104, 104, 100, 104, 104, 104), y = 4, rows = 0;
        Doc.Box c = kvCard();
        kv(c, y, w, "Real version", kw, ver ? ServerPages.cap(s.version()) : "unknown", null);
        rows++;
        kv(c, y += ROW, w, "How we know", kw, ver && !s.versionWhy().isBlank() ? ServerPages.cap(s.versionWhy()) : "not enough signals", null);
        rows++;
        kv(c, y += ROW, w, "Exact", kw, !ver ? "—" : s.versionExact() ? "yes, a single version" : "a range, not exact", null);
        rows++;
        endCard(d, c, rows);
    }

    private static void sPlugins(ServerListPanel p, Doc d, int w, LogModel.Shot s, List<Changes.Change> diff) {
        pluginSummary(p, d, w, s, diff);
    }

    private static void sPlayers(ServerListPanel p, Doc d, int w, LogModel.Shot s) {
        if (s.players().isEmpty()) {
            sec(d, w, "Players", "none seen on this join");
            return;
        }
        counted(d, w, "Players seen", s.players().size(), "latest first");
        grid(d, w, s.players(), p.wide ? 3 : 2, false);
    }

    private static void sWorld(ServerListPanel p, Doc d, int w, LogModel.ServerEntry e, LogModel.Shot s, boolean latest) {
        int kw = ServerPages.t6(120, 120, 116, 120, 120, 120), y = 4, rows = 0;
        Doc.Box c = kvCard();
        kv(c, y, w, "Dimension", kw, s.world().isBlank() ? "unknown" : s.world(), null);
        rows++;
        kv(c, y += ROW, w, "Max players", kw, s.maxPlayers() >= 0 ? String.valueOf(s.maxPlayers()) : "unknown", null);
        rows++;
        kv(c, y += ROW, w, "View distance", kw, s.viewDistance() >= 0 ? s.viewDistance() + " chunks" : "unknown", null);
        rows++;
        kv(c, y += ROW, w, "Simulation", kw, s.simulationDistance() >= 0 ? s.simulationDistance() + " chunks" : "unknown", null);
        rows++;
        kv(c, y += ROW, w, "Secure chat", kw, s.secureChat() < 0 ? "unknown" : s.secureChat() == 1 ? "enforced" : "not enforced", null);
        rows++;
        kv(c, y += ROW, w, "Hardcore", kw, s.hardcore() < 0 ? "unknown" : s.hardcore() == 1 ? "yes" : "no", null);
        rows++;
        String veil = Coordspoof.fromSnapshot(s.plugins(), s.channelNames());
        if (veil != null) {
            kv(c, y += ROW, w, "Coord spoof", kw).t("Yes", Paint.red(), Math.max(20, w - 20 - kw));
            rows++;
        }
        endCard(d, c, rows);
        if (!s.levels().isEmpty()) {
            gap(d);
            counted(d, w, "Dimensions", s.levels().size(), "sent at login");
            grid(d, w, s.levels(), p.wide ? 2 : 1, false);
        }
        mapIds(p, d, w, e, latest ? Long.MAX_VALUE : s.at());
    }

    private static void mapIds(ServerListPanel p, Doc d, int w, LogModel.ServerEntry e, long until) {
        List<LogModel.MapId> maps = new ArrayList<>();
        for (LogModel.MapId m : e.maps) if (m.firstAt() <= until) maps.add(m);
        if (maps.isEmpty()) return;
        maps.sort(Comparator.comparing(LogModel.MapId::world).thenComparing(Comparator.comparingLong(LogModel.MapId::lastAt).reversed()));
        gap(d);
        counted(d, w, "Map IDs", maps.size(), "sent to map mods");
        int kw = 60, y = 4 - ROW, rows = 0;
        for (LogModel.MapId m : maps) kw = Math.max(kw, width(shortWorld(m.world())) + 12);
        kw = Math.min(kw, (w - 20) / 2);
        Doc.Box c = kvCard();
        String world = "";
        Set<String> current = new HashSet<>();
        for (LogModel.MapId m : maps) {
            boolean same = m.world().equals(world), old = !current.add(m.world() + Changes.number(m.id()));
            world = m.world();
            Doc.Line l = kv(c, y += ROW, w, same ? "" : shortWorld(world), kw);
            String when = old ? "until " + day(m.lastAt()) : "since " + day(m.firstAt());
            int room = w - 20 - kw, tail = width(when) + ServerPages.kvGap();
            copy(l, p, m.id(), Math.max(20, room - (tail < room / 2 ? tail : 0)));
            if (tail < room / 2) l.sp(ServerPages.kvGap()).t(when, Paint.dim(), Math.max(20, w - 20 - l.cur));
            rows++;
        }
        endCard(d, c, rows);
    }

    private static String shortWorld(String world) {
        return world.startsWith("minecraft:") ? world.substring(10) : world;
    }

    private static void sConnection(ServerListPanel p, Doc d, int w, LogModel.ServerEntry e, LogModel.Shot s) {
        int kw = ServerPages.t6(104, 104, 100, 104, 104, 104), y = 4, rows = 0;
        Doc.Box c = kvCard();
        String[] hops = s.proxy().isBlank() ? new String[0] : s.proxy().split(" \\+ ");
        if (hops.length > 0) {
            kv(c, y, w, "Proxy", kw, ServerPages.cap(hops[0]), "at least " + ServerPages.plural(hops.length, "hop", "hops"));
        } else {
            kv(c, y, w, "Proxy", kw, s.proxyKnown() ? "none detected" : "not known yet", null);
        }
        rows++;
        String how = LogModel.howText(e.how);
        kv(c, y += ROW, w, "Jump seen by", kw, how.isEmpty() ? "unknown" : how, null);
        rows++;
        endCard(d, c, rows);

        gap(d);
        if (s.packs().isEmpty()) {
            sec(d, w, "Resource pack", "none offered on this join");
            return;
        }
        counted(d, w, "Resource packs", s.packs().size(), null);
        int pkw = ServerPages.t6(104, 104, 100, 104, 104, 104);
        for (LogModel.Pack pack : s.packs()) {
            int y2 = 4, r2 = 0;
            Doc.Box pc = kvCard();
            String origin = "PROXY".equals(pack.origin()) ? "Proxy" : "BACKEND".equals(pack.origin()) ? "Backend" : "Unknown";
            kv(pc, y2, w, "From", pkw, origin, pack.required() ? "required" : "optional");
            r2++;
            kv(pc, y2 += ROW, w, "State", pkw, pack.loaded().isBlank() ? ServerPages.cap(ServerPages.or(pack.state(), "unknown")) : pack.loaded(), null);
            r2++;
            if (!pack.why().isBlank()) {
                kv(pc, y2 += ROW, w, "How we know", pkw, ServerPages.cap(pack.why()), null);
                r2++;
            }
            PackScan.Result sc = packScan(pack.url());
            if (sc != null && sc.state() == PackScan.State.DONE) {
                kv(pc, y2 += ROW, w, "Plugin", pkw, sc.plugin() == null || sc.plugin().isBlank() ? "not a known pack plugin" : sc.plugin(), null);
                r2++;
                if (sc.warning()) {
                    List<Component> tip = new ArrayList<>();
                    tip.add(Paint.c("This pack looks malicious"));
                    for (String warn : sc.warnings()) tip.add(Paint.c("- " + ServerPages.cap(warn)));
                    kv(pc, y2 += ROW, w, "Exploit", pkw).t("Yes", Paint.red(), Math.max(20, w - 20 - pkw)).last().tip(tip);
                    r2++;
                }
            }
            endCard(d, pc, r2);
            d.add(new Doc.Gap(4));
        }
    }

    private static PackScan.Result packScan(String url) {
        try {
            return PackScan.get(url, null);
        } catch (Throwable t) {
            return null;
        }
    }

    private static void sChannels(ServerListPanel p, Doc d, int w, LogModel.Shot s) {
        if (!s.channelNames().isEmpty()) {
            counted(d, w, "Plugin channels", s.channelNames().size(), "registered or seen");
            grid(d, w, s.channelNames(), p.wide ? 2 : 1, false);
        } else if (s.channels() > 0) {
            sec(d, w, "Plugin channels", s.channels() + " seen, names not logged");
        } else {
            sec(d, w, "Plugin channels", "none seen on this join");
        }
    }

    private static void sCookies(ServerListPanel p, Doc d, int w, LogModel.Shot s) {
        if (!s.cookieNames().isEmpty()) {
            counted(d, w, "Cookies", s.cookieNames().size(), "stored or read");
            grid(d, w, s.cookieNames(), p.wide ? 2 : 1, false);
        } else if (s.cookies() > 0) {
            sec(d, w, "Cookies", s.cookies() + " seen, names not logged");
        } else {
            sec(d, w, "Cookies", "none seen on this join");
        }
    }

    private static void grid(Doc d, int w, List<String> names, int cols, boolean flags) {
        grid(d, w, names, cols, flags, Set.of(), Set.of());
    }

    private static void grid(Doc d, int w, List<String> names, int cols, boolean flags, Set<String> added, Set<String> gone) {
        int n = names.size(), per = (n + cols - 1) / cols, colw = (w - 16) / cols, iw = Paint.iconW(Paint.ANTICHEAT);
        int[] need = new int[cols];
        for (int i = 0; flags && i < n; i++) {
            String s = names.get(i);
            int own = gone.contains(s) ? Paint.w(Paint.c(OverviewExtras.gone(s))) + width(" gone")
                    : width(s) + (iw > 0 && !"Other".equals(ServerPages.category(s)) ? iw + 4 : 0);
            need[i / per] = Math.max(need[i / per], own);
        }
        Doc.Col[] at = Doc.cols(need, colw, w - 24, 8);
        Doc.Box box = card(per * 12 + 14);
        for (int r = 0; r < per; r++) {
            Doc.Line l = new Doc.Line(12);
            for (int c = 0; c < cols; c++) {
                int i = c * per + r;
                if (i >= n) continue;
                String s = names.get(i), cat = flags ? ServerPages.category(s) : "Other";
                boolean hot = !"Other".equals(cat);
                if (!gone.isEmpty() && gone.contains(s)) {
                    l.at(10 + at[c].x()).r(Paint.c(OverviewExtras.gone(s)), Paint.red(), Math.max(20, at[c].room() - width(" gone")));
                    l.t(" gone", Paint.dim());
                    continue;
                }
                boolean fresh = !added.isEmpty() && added.contains(ChannelPlugins.canonical(s));
                Doc.Tip tip = hot ? Doc.Tip.of(List.of(Paint.c(s), Paint.c(cat))) : null;
                l.at(10 + at[c].x()).t(s, fresh ? Paint.green() : hot ? Paint.acc() : Paint.sub(), Math.max(20, at[c].room() - (hot && iw > 0 ? iw + 4 : 0))).last().tip(tip);
                if (hot && iw > 0) {
                    l.sp(4).i(Paint.ANTICHEAT, Paint.acc());
                    l.last().tip(tip);
                }
            }
            box.put(l, 0, 7 + r * 12, w);
        }
        d.add(box);
    }

    private static void history(ServerListPanel p, Doc d, int w) {
        List<LogModel.Visit> all = p.log.visits();
        int changed = 0;
        for (LogModel.Visit v : all) if (v.changed()) changed++;
        filters(p, d, w, all.size(), changed);

        ZoneId zone = ZoneId.systemDefault();
        LocalDate today = LocalDate.now(zone), current = null;
        boolean none = true;
        for (LogModel.Visit v : all) {
            if (p.changesOnly && !v.changed()) continue;
            LocalDate date = time(v.start).toLocalDate();
            if (!date.equals(current)) {
                if (current != null) d.add(new Doc.Gap(4));
                current = date;
                String near = date.equals(today) ? "Today" : date.equals(today.minusDays(1)) ? "Yesterday" : "", when = day(v.start);
                if (near.isEmpty()) sec(d, w, when, null);
                else if (Paint.term()) sec(d, w, near, when);
                else sec(d, w, near + ", " + when, null);
            }
            visit(p, d, w, v);
            d.add(new Doc.Gap(4));
            none = false;
        }
        if (none) d.add(Doc.note(p.changesOnly ? "No visit changed anything yet." : "No visits yet."));
    }

    private static void filters(ServerListPanel p, Doc d, int w, int all, int changed) {
        boolean va = Paint.vanilla();
        int th = ServerPages.t6(16, 18, 16, 16, 24, 13), pad = ServerPages.t6(2, 3, 0, 0, 0, 0), g = ServerPages.t6(0, 2, 12, 2, 0, 6), x = pad;
        String[] names = {"All", "Changes"};
        int[] n = {all, changed};
        Doc.Line l = new Doc.Line(Math.max(th, va || HontunTheme.hvanilla() ? 20 : 16));
        int vw = 0;
        if (va) for (int i = 0; i < 2; i++) vw = Math.max(vw, Paint.tabContentW(Paint.c(names[i]), -1, Paint.c(String.valueOf(n[i]))) + 16);
        for (int i = 0; i < 2; i++) {
            Doc.Span sp = new Doc.Span(x, Paint.c(names[i]), Paint.sub(), Doc.TAB);
            sp.count = Paint.c(String.valueOf(n[i]));
            sp.sel = p.changesOnly == (i == 1);
            sp.sw = vw;
            boolean only = i == 1;
            sp.on(() -> p.showChanges(only));
            l.add(sp);
            x += sp.width() + (i == 0 ? g : 0);
        }
        if (HontunTheme.smog() || HontunTheme.modern2()) l.groupW = x + pad;
        d.add(l);
        String label = p.wide ? "Open log folder" : "Logs";
        int bw = ServerPages.btnW(label);
        if (w - bw < x + 8) {
            label = "Logs";
            bw = ServerPages.btnW(label);
        }
        d.buttons.add(new Doc.Btn(label, l, 0, bw, p::openLogFolder, Paint.FOLDER));
        gap(d);
    }

    private static String label(int server, boolean brief) {
        return server <= 0 ? "?" : brief ? String.valueOf(server) : "Server " + server;
    }

    private static void path(ServerListPanel p, Doc.Line l, List<Integer> path, int max) {
        if (path.isEmpty()) {
            l.t("no server reached", Paint.dim(), max);
            return;
        }
        int aw = width(">") + 8, total = 0;
        for (int i = 0; i < path.size(); i++) total += (i > 0 ? aw : 0) + Paint.pillWidth(Paint.c(label(path.get(i), false)), Paint.NORMAL, -1);
        boolean brief = total > max;
        int end = l.cur + max;
        for (int i = 0; i < path.size(); i++) {
            int left = path.size() - i;
            String s = label(path.get(i), brief);
            int need = (i > 0 ? aw : 0) + Paint.pillWidth(Paint.c(s), Paint.NORMAL, -1);
            int rest = left > 1 ? 8 + width("+" + (left - 1)) : 0;
            if (i > 0 && l.cur + need + rest > end) {
                l.sp(8).t("+" + left, Paint.dim());
                List<Component> tip = new ArrayList<>();
                tip.add(Paint.c(left + " more"));
                StringBuilder b = new StringBuilder();
                for (int k = i; k < path.size(); k++) b.append(b.isEmpty() ? "" : " > ").append(label(path.get(k), false));
                tip.add(Paint.c(b.toString()));
                l.last().tip(tip);
                return;
            }
            if (i > 0) l.sp(4).t(">", Paint.dim()).sp(4);
            l.p(s, Paint.NORMAL, -1);
            LogModel.ServerEntry e = p.log.server(path.get(i));
            l.last().tip(e == null ? List.of(Paint.c(path.get(i) > 0 ? "Server " + path.get(i) : "Could not be told apart"))
                    : List.of(Paint.c(e.label()), Paint.c(about(e))));
        }
    }

    private static void visit(ServerListPanel p, Doc d, int w, LogModel.Visit v) {
        List<String> changes = v.changes();
        int shown = changes.size() > MAX_CHANGES ? MAX_CHANGES - 1 : changes.size(), extra = changes.size() - shown;
        int lines = shown + (extra > 0 ? 1 : 0) + (v.note.isBlank() ? 0 : 1), in = w - 20;
        int head = p.wide ? 24 : 38;
        Doc.Box c = card(head + lines * 14);
        ZonedDateTime a = time(v.start), b = time(v.end);
        Doc.Line t = new Doc.Line(10).at(0);
        String dur = (v.bot ? "bot, " : "") + (v.open ? v.bot ? "scanning" : "playing" : duration(v.duration()));
        int dw = width(dur);
        t.t(a.format(HM) + " – " + (v.open ? "now" : b.format(HM)), Paint.dim());
        int px = Math.max(78, width("00:00 – 00:00") + 10);
        if (p.wide) path(p, t.at(px), v.path(), in - px - dw - 10);
        right(t, in, dur, Paint.sub());
        c.put(fixed(t), 10, 7, in);
        if (!p.wide) {
            Doc.Line l = new Doc.Line(10).at(0);
            path(p, l, v.path(), in);
            c.put(fixed(l), 10, 22, in);
        }
        int y = head;
        if (!v.note.isBlank()) {
            c.put(fixed(new Doc.Line(10).text(0, v.note, Paint.dim(), in)), 10, y, in);
            y += 14;
        }
        for (int i = 0; i < shown; i++) {
            c.put(fixed(new Doc.Line(10).text(0, changes.get(i), Paint.acc(), in)), 10, y, in);
            y += 14;
        }
        if (extra > 0) {
            Doc.Line l = new Doc.Line(10).text(0, extra + " more changes", Paint.dim());
            l.last().tip(changes.subList(shown, changes.size()).stream().map(s -> (Component) Paint.c(s)).toList());
            c.put(fixed(l), 10, y, in);
        }
        d.add(c);
    }
}
