package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.modules.AnticheatDetect;
import cz.honzasik.hontun.seed.Defenses;
import cz.honzasik.hontun.seed.SeedCollector;
import cz.honzasik.hontun.seed.SeedInfo;
import cz.honzasik.hontun.seed.SeedMemory;
import cz.honzasik.hontun.seed.SeedSolver;
import cz.honzasik.hontun.serverlog.Changes;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.utils.ChatWatch;
import cz.honzasik.hontun.utils.PluginClues;
import cz.honzasik.hontun.utils.PluginFinds;
import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.utils.RealVersion;
import cz.honzasik.hontun.utils.SelfChanges;
import cz.honzasik.hontun.utils.ServerSoftware;
import cz.honzasik.hontun.utils.WorldInfo;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

final class OverviewExtras {
    private static final int MAX_NAMES = 60;
    private static final int KEEP_ALIVES = 2;
    private static final long VERSION_MS = 6_000L;
    private static final String NETHER = "minecraft:the_nether";
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ENGLISH);

    private record Open(int icon, String title, String state, String left, float part, String hint, ServerInfoScreen.Page page) {}

    private OverviewExtras() {}

    static String since(long at) {
        LocalDate day = LocalDate.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault());
        return day.equals(LocalDate.now()) ? "Since " + TIME.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault())) : "Since " + ServerPages.day(at);
    }

    static void since(ServerInfoScreen s, Doc d, int w) {
        Changes.Since since = Changes.current();
        if (since == null || since.changes().isEmpty()) return;
        boolean flat = ServerPages.t6(0, 0, 0, 1, 1, 1) == 1;
        if (flat) d.add(new Doc.Gap(4));
        Runnable toggle = () -> {
            s.sinceOpen = !s.sinceOpen;
            s.rebuild();
        };
        int h = 20, pad = 8, iw = Paint.iconW(Paint.REFRESH);
        Doc.Line l = new Doc.Line(h);
        int x = pad;
        if (iw > 0) {
            l.icon(x, Paint.REFRESH, Paint.acc());
            x += iw + 6;
        }
        l.at(x).t(since(since.at()), Paint.text());
        String all = s.sinceOpen ? "Show less" : "Show all " + since.count();
        int aw = Paint.w(Paint.c(all)), end = w - pad - aw;
        if (!s.sinceOpen) {
            boolean first = true;
            for (Changes.Change c : since.changes()) {
                for (ChangeText.Part p : ChangeText.brief(c)) {
                    int room = end - 10 - l.cur - 10;
                    if (room < Paint.w(Paint.c(p.text())) && !(first && room > 40)) continue;
                    l.sp(10).t(p.text(), p.color(), room);
                    first = false;
                }
            }
        }
        l.link(end, all, toggle);
        l.row(toggle);
        l.hx = 0;
        l.hw = 0;
        Doc.Box box = new Doc.Box(h);
        box.put(new ServerPages.Tile(h, false), 0, 0, w);
        box.put(l, 0, 0, w);
        d.add(box);
        if (s.sinceOpen) {
            d.add(new Doc.Gap(6));
            for (Changes.Change c : since.changes()) detail(s, d, w, c);
        }
        d.add(new Doc.Gap(flat ? 4 : 8));
    }

    private static void detail(ServerInfoScreen s, Doc d, int w, Changes.Change c) {
        int kx = Math.max(ServerPages.sx(96, w), Paint.w(Paint.c("Resource pack")) + 18);
        String label = ChangeText.label(c.kind());
        if (c.added().isEmpty() && c.removed().isEmpty()) {
            String text = switch (c.kind()) {
                case PACK -> "new resource pack";
                case ANTICHEAT -> c.before().isEmpty() ? c.after() + ", none found before" : c.after().isEmpty() ? c.before() + " gone" : ChangeText.turn(c);
                default -> ChangeText.turn(c);
            };
            Doc.Line l = new Doc.Line(13).text(8, label, Paint.dim()).at(kx).t(text, c.kind() == Changes.Kind.PACK ? Paint.green() : Paint.yellow(), w - kx - 8);
            ServerInfoScreen.Page page = ChangeText.page(c.kind());
            l.act = () -> s.setPage(page);
            d.add(l);
            return;
        }
        if (c.kind() == Changes.Kind.PACK) {
            d.add(new Doc.Line(13).text(8, label, Paint.dim()).at(kx).t(ChangeText.pack(c), Paint.green(), w - kx - 8));
            return;
        }
        List<Doc.Line> lines = new ArrayList<>();
        names(lines, c, c.added(), true, kx, w);
        names(lines, c, c.removed(), false, kx, w);
        if (!lines.isEmpty()) lines.getFirst().text(8, label, Paint.dim());
        for (Doc.Line l : lines) d.add(l);
    }

    private static void names(List<Doc.Line> into, Changes.Change c, List<String> names, boolean added, int kx, int w) {
        if (names.isEmpty()) return;
        int color = added ? Paint.green() : Paint.red(), icon = added ? Paint.PLUS : Paint.MINUS, iw = Paint.iconW(icon), max = w - 8;
        int tx = kx + (iw > 0 ? iw + 5 : 0), shown = Math.min(names.size(), MAX_NAMES);
        Doc.Line l = new Doc.Line(13);
        if (iw > 0) l.icon(kx, icon, color);
        l.at(tx);
        into.add(l);
        for (int i = 0; i < shown; i++) {
            String n = names.get(i), tail = i < names.size() - 1 ? ", " : "";
            Component text = added ? Paint.c(n) : Paint.c(gone(n));
            if (l.cur > tx && l.cur + Paint.w(text) + Paint.w(Paint.c(tail)) > max) {
                l = new Doc.Line(13).at(tx);
                into.add(l);
            }
            l.r(text, color, Math.max(20, max - l.cur));
            if (c.kind() == Changes.Kind.PLUGINS && added) l.last().about(Doc.Subject.plugin(n));
            if (!tail.isEmpty()) l.t(tail, Paint.dim());
        }
        if (names.size() > shown) into.add(new Doc.Line(13).text(tx, (names.size() - shown) + " more", Paint.dim()));
    }

    static Component gone(String name) {
        return Component.literal(name).withStyle(ChatFormatting.STRIKETHROUGH);
    }

    static boolean finished(AnticheatDetect.Verdict v) {
        return v.done() || System.currentTimeMillis() >= v.deadline();
    }

    static long watching(AnticheatDetect.Verdict v) {
        return v == null || finished(v) ? -1L : Math.max(0L, (v.deadline() - System.currentTimeMillis() + 999L) / 1000L);
    }

    static String versionHint(RealVersion.Report rep) {
        long wait = versionWait();
        if (wait > 0) return seconds(wait);
        RealVersion.Result r = rep == null ? null : rep.result();
        return r == null || r.range() == null || r.range().isBlank() || r.range().equalsIgnoreCase("unknown") ? "No clues yet" : "Only a rough range";
    }

    private static long versionWait() {
        HopTracker.Hop hop = HopTracker.current();
        if (hop == null) return 0L;
        long left = hop.at() + VERSION_MS - System.currentTimeMillis();
        return left <= 0L ? 0L : Math.min(VERSION_MS, left + 999L) / 1000L;
    }

    static String seconds(long n) {
        return n > 0 ? n + " s left" : "almost done";
    }

    private static boolean unknown(String s) {
        return s == null || s.isBlank() || s.equalsIgnoreCase("unknown");
    }

    private static List<Open> open(ServerSoftware.Result sw, AnticheatDetect.Verdict ac, RealVersion.Report ver) {
        List<Open> out = new ArrayList<>();
        anticheat(out, ac);
        version(out, ver);
        software(out, sw);
        seed(out);
        return out;
    }

    private static void anticheat(List<Open> out, AnticheatDetect.Verdict v) {
        if (v == null) return;
        boolean named = !unknown(v.name());
        long left = watching(v);
        if (left >= 0L) {
            long all = Math.max(1L, (v.deadline() - AnticheatDetect.COLLECTOR.since()) / 1000L);
            out.add(new Open(Paint.ANTICHEAT, "Anticheat", "Still watching", seconds(left), 1f - Math.min(1f, left / (float) all),
                    named ? "Nothing to do, just wait. The first answers point to " + v.name() + "." : "Nothing to do, just wait. More checks from the server add a few seconds.",
                    ServerInfoScreen.Page.ANTICHEAT));
        } else if ("Unknown".equals(v.name()) && !PluginScanner.INSTANCE.scanned() && !PluginScanner.INSTANCE.running()) {
            out.add(new Open(Paint.ANTICHEAT, "Anticheat", "Not recognised", "plugins not scanned", -1f,
                    "Scan plugins, the anticheat can be in the list.", ServerInfoScreen.Page.PLUGINS));
        }
    }

    private static void version(List<Open> out, RealVersion.Report rep) {
        RealVersion.Result r = rep == null ? null : rep.result();
        if (r != null && r.lo() == r.hi()) return;
        String range = r == null || unknown(r.range()) ? "" : r.range();
        long wait = versionWait();
        String known = range.isEmpty() ? "" : " " + ServerPages.cap(range) + " for now.";
        if (wait > 0) {
            out.add(new Open(Paint.VERSION, "Real version", "Reading the join", seconds(wait), 1f - wait * 1000f / VERSION_MS,
                    "Nothing to do, just wait." + known, ServerInfoScreen.Page.VERSION));
            return;
        }
        ServerData data = Minecraft.getInstance().getCurrentServer();
        boolean skipped = data != null && (data.state() == ServerData.State.INITIAL || data.state() == ServerData.State.PINGING);
        if (skipped && HopTracker.current() != null && HopTracker.current().number() == 1) {
            out.add(new Open(Paint.VERSION, "Real version", "Needs one more clue", "no ping", -1f,
                    "Let the server list ping this server before you join, its answer can name the version." + known, ServerInfoScreen.Page.VERSION));
        } else if (range.isEmpty()) {
            String why = rep == null || rep.missing() == null || rep.missing().isBlank() ? "The join did not give it away" : ServerPages.cap(rep.missing());
            out.add(new Open(Paint.VERSION, "Real version", "No clues", "", -1f, why + ".", ServerInfoScreen.Page.VERSION));
        }
    }

    private static void software(List<Open> out, ServerSoftware.Result r) {
        if (r == null) return;
        boolean none = unknown(r.software());
        if (!none && ServerPages.level(r.confidence()) != 1) return;
        int seen = Math.min(KEEP_ALIVES, ServerSoftware.keepAliveCount());
        String now = none ? "" : " " + r.software() + " for now.";
        if (seen < KEEP_ALIVES) {
            out.add(new Open(Paint.SOFTWARE, "Software", "Listening", seen + " of " + KEEP_ALIVES + " keep-alives", seen / (float) KEEP_ALIVES,
                    "Nothing to do. The time between them differs in Paper, Spigot and vanilla." + now, ServerInfoScreen.Page.SOFTWARE));
        } else {
            out.add(new Open(Paint.SOFTWARE, "Software", none ? "Not recognised" : "Weak signs", "", -1f,
                    "Mobs close to you add more signs, they move and spawn differently." + now, ServerInfoScreen.Page.SOFTWARE));
        }
    }

    private static void seed(List<Open> out) {
        if (SeedMemory.now() != null) return;
        if (SeedSolver.INSTANCE.running()) {
            float part = SeedInfo.crackTotal() <= 0L ? 0f : Math.min(1f, SeedInfo.crackProgress() / (float) SeedInfo.crackTotal());
            out.add(new Open(Paint.WORLD, "Seed", "Computing", (int) (part * 100f) + "%", part, "It runs in the background and is saved when done.", ServerInfoScreen.Page.SEED));
            return;
        }
        if (SeedCollector.INSTANCE.paused() || SeedInfo.stateHere() != SeedInfo.CrackState.IDLE || SeedInfo.hashedSeed() == 0L
                || Defenses.hashed().tone() != Defenses.Tone.GOOD || Defenses.protection().tone() == Defenses.Tone.BAD) return;
        boolean nether;
        synchronized (WorldInfo.levels) {
            nether = WorldInfo.levels.contains(NETHER);
        }
        int need = SeedSolver.MIN_OBS_PER_BAND, have = Math.min(need, SeedSolver.INSTANCE.usable());
        if (have >= need) {
            out.add(new Open(Paint.WORLD, "Seed", "Ready to compute", have + " of " + need + " blocks", 1f, "Press Compute on the Seed page.", ServerInfoScreen.Page.SEED));
        } else if (nether) {
            out.add(new Open(Paint.WORLD, "Seed", "Collecting bedrock", have + " of " + need + " blocks", have / (float) need,
                    "Visit the Nether, the seed can be computed from its bedrock.", ServerInfoScreen.Page.SEED));
        }
    }

    static void missing(ServerInfoScreen s, Doc d, int w, ServerSoftware.Result sw, AnticheatDetect.Verdict ac, RealVersion.Report ver) {
        List<Open> open = open(sw, ac, ver);
        if (open.isEmpty()) return;
        part(d);
        Doc.Line h = ServerPages.head("Still finding out");
        ServerPages.sum(h, open.size() == 1 ? "1 thing can be told better" : open.size() + " things can be told better", Paint.dim(), Math.max(20, w - h.cur));
        d.tail.add(h);
        d.tail.add(new Doc.Gap(8));
        int sx = 25;
        for (Open o : open) sx = Math.max(sx, 25 + Paint.w(Paint.c(o.title())) + 12);
        int state = Math.max(sx, ServerPages.sx(110, w));
        for (Open o : open) {
            Doc.Box box = new Doc.Box(50);
            box.put(new ServerPages.Tile(50, false), 0, 0, w);
            Doc.Line hit = new Doc.Line(50).row(() -> s.setPage(o.page()));
            hit.hx = 0;
            hit.hw = 0;
            box.put(hit, 0, 0, w);
            int iw = Paint.iconW(o.icon()), right = o.left().isEmpty() ? 0 : Math.min(w / 3, Paint.w(Paint.c(o.left())));
            Doc.Line top = new Doc.Line(12);
            if (iw > 0) top.icon(11, o.icon(), Paint.acc());
            top.text(25, o.title(), Paint.text());
            top.text(state, o.state(), Paint.yellow(), Math.max(20, w - 12 - right - 8 - state));
            if (right > 0) top.text(w - 12 - right, o.left(), Paint.sub(), right);
            box.put(top, 0, 7, w);
            box.put(new Doc.Line(12).text(25, o.hint(), Paint.sub(), Math.max(20, w - 37)), 0, o.part() < 0f ? 25 : 21, w);
            if (o.part() >= 0f) box.put(new Meter(o.part()), 25, 39, w - 37);
            d.tail.add(box);
            d.tail.add(new Doc.Gap(6));
        }
        List<String> done = done(sw, ac, ver, open);
        if (!done.isEmpty()) {
            Doc.Line l = new Doc.Line(12).at(0).t("Done: ", Paint.dim());
            d.tail.add(l.t(String.join(", ", done), Paint.sub(), Math.max(20, w - l.cur)));
        }
    }

    private static List<String> done(ServerSoftware.Result sw, AnticheatDetect.Verdict ac, RealVersion.Report ver, List<Open> open) {
        List<String> out = new ArrayList<>(), titles = open.stream().map(Open::title).toList();
        if (sw != null && !unknown(sw.software()) && !titles.contains("Software")) out.add("software");
        if (sw != null) out.add("proxy");
        if (ver != null && ver.result() != null && !titles.contains("Real version")) out.add("version");
        if (ac != null && ac.done() && !"Unknown".equals(ac.name()) && !titles.contains("Anticheat")) out.add("anticheat");
        if (PluginScanner.INSTANCE.scanned() && !PluginScanner.INSTANCE.running()) out.add("plugins");
        if (!ServerPages.tab().isEmpty()) out.add("players");
        if (ChatWatch.format() != ChatWatch.Format.UNKNOWN) out.add("chat");
        if (SeedMemory.now() != null) out.add("seed");
        return out;
    }

    static void you(ServerInfoScreen s, Doc d, int w) {
        List<SelfChanges.Row> rows = SelfChanges.list();
        if (rows.isEmpty()) return;
        part(d);
        Doc.Line h = ServerPages.head("You");
        ServerPages.sum(h, rows.size() == 1 ? "1 thing is different here" : rows.size() + " things are different here", Paint.dim(), Math.max(20, w - h.cur));
        d.tail.add(h);
        d.tail.add(new Doc.Gap(8));
        int rh = Paint.vanilla() ? 20 : 18, vx = ServerPages.sx(130, w), nw = 0;
        for (SelfChanges.Row r : rows) {
            vx = Math.max(vx, 8 + Paint.w(Paint.c(r.name())) + 10);
            nw = Math.max(nw, Paint.w(Paint.c(r.before() + "  to  " + r.after())));
        }
        vx = Math.min(vx, w / 3);
        int px = Math.max(ServerPages.sx(250, w), vx + nw + 10);
        List<String> added = new ArrayList<>();
        for (SelfChanges.Row r : rows) {
            Doc.Line l = new Doc.Line(rh).text(8, r.name(), Paint.text(), vx - 16).at(vx);
            l.t(r.before(), Paint.dim()).t("  to  ", Paint.dim()).t(r.after(), Paint.green());
            String id = r.id().isEmpty() ? "changed without a name" : r.id(), plugin = r.plugin() == null ? "unknown" : r.plugin();
            int pw = Paint.w(Paint.c(plugin)), room = Math.max(20, w - 10 - px - Math.min(pw, w / 5) - 8), iw = Math.min(room, Paint.w(Paint.c(id)));
            l.text(px, plugin, r.plugin() == null ? Paint.dim() : Paint.acc(), Math.max(20, w - 10 - iw - 8 - px));
            if (r.plugin() != null) l.last().about(Doc.Subject.plugin(plugin));
            l.text(w - 10 - iw, id, Paint.dim(), iw);
            List<Component> tip = new ArrayList<>(List.of(Paint.c(r.name() + " " + r.before() + " to " + r.after())));
            for (String m : r.all()) tip.add(Paint.c(m));
            tip.add(Paint.c("Armour, held items, effects and sprinting are not counted"));
            l.tip(tip);
            Doc.Box row = new Doc.Box(rh);
            row.put(new ServerPages.Tile(rh, false), 0, 0, w);
            row.put(l, 0, 0, w);
            if (r.plugin() != null) {
                l.row(() -> s.show(ServerInfoScreen.Page.PLUGINS, Doc.Subject.plugin(plugin)::same));
                l.hx = 0;
                l.hw = 0;
            }
            d.tail.add(row);
            d.tail.add(new Doc.Gap(4));
            if (r.plugin() != null && !added.contains(plugin) && fresh(plugin)) added.add(plugin);
        }
        if (added.isEmpty()) return;
        d.tail.add(new Doc.Gap(4));
        Doc.Line l = new Doc.Line(12).at(0).t(String.join(", ", added) + " ", Paint.acc(), Math.max(20, w / 2));
        String it = added.size() == 1 ? "it was" : "they were";
        l.t(PluginScanner.INSTANCE.scanned() ? "added to Plugins, " + it + " not in /pl" : "added to Plugins", Paint.sub(), Math.max(20, w - l.cur));
        d.tail.add(l);
    }

    private static boolean fresh(String plugin) {
        for (String n : PluginFinds.scanned()) if (n.equalsIgnoreCase(plugin)) return false;
        List<PluginClues.Clue> clues = PluginFinds.clues(plugin);
        if (clues.isEmpty()) return false;
        for (PluginClues.Clue c : clues) if (c.source() != PluginClues.Source.MODIFIER) return false;
        return true;
    }

    private static void part(Doc d) {
        d.tail.add(new Doc.Sep(ServerPages.t6(27, 25, 23, 28, 28, 26), ServerPages.t6(13, 12, 11, 14, 14, 13), HontunTheme.smog() ? Doc.FADE : Doc.RULE));
    }

    private static final class Meter extends Doc.Item {
        private final float part;

        Meter(float part) {
            this.part = Math.max(0f, Math.min(1f, part));
            h = 3;
        }

        @Override
        void draw(GuiGraphicsExtractor g, int ox, int oy, int mx, int my) {
            int bx = ox + x, by = oy + y;
            if (w <= 2) return;
            g.fill(bx, by, bx + w, by + h, PanelPaint.meterBack());
            int on = Math.round(w * part);
            if (on > 0) g.fill(bx, by, bx + on, by + h, PanelPaint.meterFill());
        }
    }
}
