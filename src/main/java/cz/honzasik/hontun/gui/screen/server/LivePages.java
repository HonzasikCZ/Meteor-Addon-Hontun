package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.utils.ActivityLog;
import cz.honzasik.hontun.utils.ActivityWatch;
import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.utils.PluginFinds;
import cz.honzasik.hontun.utils.TrafficMeter;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.network.chat.Component;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

final class LivePages {
    private static final int MAX_ROWS = 40;
    private static final int MAX_TARGETS = 12;
    private static final int MAX_FIXES = 4;
    private static final int BAR_W = 96;
    private static final double SAME_SHARE = 0.5;
    private static final double SAME_RATE = 2.0;
    private static final Set<String> BY_TARGET = Set.of("Entity metadata", "Entity movement", "Entity velocity", "Attributes", "Equipment", "Entity animations",
            "Entity spawns", "Passengers", "Particles", "Sounds", "Scoreboard", "Teams", "Boss bars", "Plugin channels", "Block entities", "Maps", "Tab list");
    private static final String[] TABS = {"All", "Blocked", "Packs", "Cookies", "Asked about you"};

    private LivePages() {}

    static String speed(double bytes) {
        if (bytes >= 1024.0 * 1024.0) return String.format(Locale.ROOT, "%.1f MB/s", bytes / (1024.0 * 1024.0));
        if (bytes >= 1024.0) return Math.round(bytes / 1024.0) + " KB/s";
        return Math.round(bytes) + " B/s";
    }

    private static String rate(double n) {
        return (n >= 1.95 ? String.valueOf(Math.round(n)) : String.format(Locale.ROOT, "%.1f", n)) + "/s";
    }

    private static String times(double n) {
        long r = Math.max(1, Math.round(n));
        return r == 1 ? "once per second" : r + " times per second";
    }

    static void traffic(ServerInfoScreen s, Doc d, int w) {
        TrafficMeter.View v = TrafficMeter.view();
        Objective sidebar = sidebar();
        List<String> fixes = fixes(v, sidebar);
        int markW = Math.max(56, ServerPages.btnW("Mark")), copyW = Math.max(56, Math.max(ServerPages.btnW("Copy"), ServerPages.btnW("Copied"))), gap = 6;
        Doc.Line h = ServerPages.title(d, "Traffic");
        int right = w - markW - gap - copyW - 8;
        if (v.markedAt() > 0) {
            ServerPages.sum(h, "measured since " + ServerPages.clock(v.markedAt()), Paint.dim(), right - h.cur);
            int live = Paint.w(Paint.c("Back to live"));
            if (right - h.cur > live + 8) {
                h.link(h.cur + 8, "Back to live", () -> {
                    TrafficMeter.unmark();
                    s.rebuild();
                });
            }
        } else {
            ServerPages.sum(h, "what this server sends you", Paint.dim(), right - h.cur);
        }
        d.buttons.add(new Doc.Btn("Mark", h, copyW + gap, markW, () -> {
            TrafficMeter.mark();
            s.rebuild();
        }, Paint.PIN));
        d.buttons.add(new Doc.Btn("Copy", h, 0, copyW, v.rows().isEmpty() ? null : () -> s.copy(text(s, v, sidebar, fixes)), Paint.COPY));
        ServerPages.gapTo(d, ServerPages.blockTop());
        d.add(new Graph(v.minute(), speed(v.bytes()), Math.round(v.packets()) + " packets/s"));
        d.add(new Doc.Gap(6));
        if (v.rows().isEmpty()) {
            d.add(new Doc.Gap(4));
            d.add(Doc.note(v.markedAt() > 0 ? "Measuring from now, the first numbers come in a second." : "No packets measured yet, the first numbers come in a second."));
            return;
        }

        List<TrafficMeter.Row> rows = v.rows().subList(0, Math.min(MAX_ROWS, v.rows().size()));
        int nameW = 0, countW = 0, sizeW = 0;
        for (TrafficMeter.Row r : rows) {
            nameW = Math.max(nameW, Paint.w(Paint.c(r.label())));
            countW = Math.max(countW, Paint.w(Paint.c(rate(r.packets()))));
            sizeW = Math.max(sizeW, Paint.w(Paint.c(speed(r.bytes()))));
        }
        int countR = Math.max(144, 4 + nameW + 10 + countW), sizeR = Math.max(countR + 56, countR + 10 + sizeW);
        int barX = sizeR + 12, hintX = barX + BAR_W + 12;
        boolean bar = barX + BAR_W <= w, hint = hintX + 60 <= w;
        double max = Math.max(1, rows.getFirst().bytes());
        for (TrafficMeter.Row r : rows) {
            boolean open = s.trafficOpen.contains(r.label());
            Doc.Line l = new Doc.Line(17);
            l.text(4, r.label(), open ? Paint.acc() : Paint.text());
            right(l, countR, rate(r.packets()), Paint.sub());
            right(l, sizeR, speed(r.bytes()), Paint.acc());
            if (bar) bar(l, barX, r.bytes() / max);
            String more = hint(r, v, sidebar);
            if (hint && !more.isEmpty()) l.text(hintX, more, Paint.dim(), w - hintX - 4);
            l.row(() -> {
                if (!s.trafficOpen.remove(r.label())) s.trafficOpen.add(r.label());
                s.rebuild();
            });
            l.tip(List.of(Paint.c(r.label()), Paint.c(more.isEmpty() ? average(r) : more), Paint.c(open ? "Click to close" : "Click to see what it is about")));
            for (Doc.Span sp : l.spans) if (sp.clips()) sp.tip(l.tip);
            l.active = open;
            l.ruleBottom = ServerPages.rowRules();
            d.add(l);
            if (open) targets(d, r, v, sidebar, countR, sizeR, barX, bar);
        }
        if (v.rows().size() > rows.size()) d.add(new Doc.Line(15).text(4, (v.rows().size() - rows.size()) + " more kinds, use Copy", Paint.dim()));
        if (!fixes.isEmpty()) {
            d.add(new Doc.Gap(8));
            for (String f : fixes) {
                Component c = Paint.c("Worth fixing").copy().withColor(Paint.yellow() & 0xFFFFFF)
                        .append(Paint.c("  " + f).copy().withColor(Paint.sub() & 0xFFFFFF));
                d.add(new Doc.Note(Paint.WARN, Paint.yellow(), c, Paint.sub(), 0));
                d.add(new Doc.Gap(3));
            }
        }
        ServerPages.note(d, "Sizes are measured after unpacking, less than this goes over the wire.");
    }

    private static void targets(Doc d, TrafficMeter.Row r, TrafficMeter.View v, Objective sidebar, int countR, int sizeR, int barX, boolean bar) {
        if (r.targets().isEmpty()) {
            d.add(new Doc.Line(13).text(16, v.detailed() ? "Nothing to split it by yet" : "Reading, it takes a second", Paint.dim()));
            return;
        }
        int n = Math.min(MAX_TARGETS, r.targets().size());
        double max = Math.max(1, r.targets().getFirst().bytes());
        for (int i = 0; i < n; i++) {
            TrafficMeter.Target t = r.targets().get(i);
            String count = rate(t.packets());
            Doc.Line l = new Doc.Line(13);
            l.text(16, named(r, t.name(), sidebar), Paint.sub(), Math.max(20, countR - Paint.w(Paint.c(count)) - 8 - 16));
            right(l, countR, count, Paint.dim());
            right(l, sizeR, speed(t.bytes()), Paint.dim());
            if (bar) bar(l, barX, t.bytes() / max * 0.6);
            d.add(l);
        }
        if (r.targets().size() > n) d.add(new Doc.Line(13).text(16, (r.targets().size() - n) + " more, use Copy", Paint.dim()));
        d.add(new Doc.Gap(3));
    }

    private static void right(Doc.Line l, int right, String s, int color) {
        l.text(right - Paint.w(Paint.c(s)), s, color);
    }

    private static void bar(Doc.Line l, int x, double part) {
        l.box(x, BAR_W, 3, Paint.fade(Paint.dim(), 0.25f));
        int fill = (int) Math.round(BAR_W * Math.max(0, Math.min(1, part)));
        if (fill > 0) l.box(x, fill, 3, Paint.acc());
    }

    private static String average(TrafficMeter.Row r) {
        return Math.round(r.size() / (double) Math.max(1, r.count())) + " B each";
    }

    private static String hint(TrafficMeter.Row r, TrafficMeter.View v, Objective sidebar) {
        for (TrafficMeter.Repeat p : v.repeats()) {
            String same = switch (p.what()) {
                case TAB -> r.label().equals("Tab list") ? "the same header " : null;
                case ACTION_BAR -> r.label().equals("Action bar") ? "the same text " : null;
                case BOSS -> r.label().equals("Boss bars") ? "the same bar " : null;
                default -> null;
            };
            if (same == null || p.same() < 1.5 || p.same() / p.packets() < SAME_SHARE) continue;
            return same + Math.round(p.same()) + " times out of " + Math.round(p.packets());
        }
        if (r.targets().isEmpty()) return v.detailed() ? average(r) : "";
        if (r.label().equals("Scoreboard")) return named(r, r.targets().getFirst().name(), sidebar);
        if (!BY_TARGET.contains(r.label()) && r.targets().size() == 1) return average(r);
        List<TrafficMeter.Target> top = new ArrayList<>(r.targets());
        top.sort(Comparator.comparingDouble((TrafficMeter.Target t) -> -t.packets()));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Math.min(3, top.size()); i++) {
            TrafficMeter.Target t = top.get(i);
            sb.append(sb.isEmpty() ? "" : ", ").append(t.name());
            if (top.size() > 1) sb.append(' ').append(t.packets() >= 1 ? String.valueOf(Math.round(t.packets())) : String.format(Locale.ROOT, "%.1f", t.packets()));
        }
        return sb.toString();
    }

    private static String named(TrafficMeter.Row r, String name, Objective sidebar) {
        if (!r.label().equals("Scoreboard") || sidebar == null || !sidebar.getName().equals(name)) return name;
        try {
            return name + " sidebar, " + ServerPages.plural(sidebar.getScoreboard().listPlayerScores(sidebar).size(), "line", "lines");
        } catch (RuntimeException e) {
            return name + " sidebar";
        }
    }

    private static Objective sidebar() {
        var level = Minecraft.getInstance().level;
        if (level == null) return null;
        Scoreboard board = level.getScoreboard();
        return board.getDisplayObjective(DisplaySlot.SIDEBAR);
    }

    private static List<String> fixes(TrafficMeter.View v, Objective sidebar) {
        List<String> out = new ArrayList<>();
        for (TrafficMeter.Repeat p : v.repeats()) {
            if (out.size() >= MAX_FIXES) break;
            if (p.same() < SAME_RATE || p.same() / p.packets() < SAME_SHARE) continue;
            String much = p.packets() >= 18 && p.packets() <= 22 ? "every tick" : times(p.packets());
            double changed = p.packets() - p.same();
            String does = changed < 0.05 ? "its text did not change"
                    : changed < 0.66 ? "its text changes once per " + Math.round(1 / changed) + " seconds" : "its text changes " + times(changed);
            String none = p.same() / p.packets() > 0.995 ? "none of them changed anything" : Math.round(p.same()) + " of them change nothing";
            out.add(switch (p.what()) {
                case TAB -> "The tab header is sent " + much + ", but " + does + "." + by("TAB");
                case ACTION_BAR -> "The action bar is sent " + much + ", but " + does + ".";
                case BOSS -> "The boss bar \"" + p.name() + "\" is sent " + much + ", but " + none + ".";
                case SCORE -> "Lines of the scoreboard " + p.name() + " are sent " + times(p.packets()) + ", but " + none + "." + (p.name().toUpperCase(Locale.ROOT).startsWith("TAB") ? by("TAB") : "");
            });
        }
        return out;
    }

    private static String by(String plugin) {
        for (String n : PluginFinds.plugins()) if (n.equalsIgnoreCase(plugin)) return " It is probably the plugin " + n + ".";
        return "";
    }

    private static String text(ServerInfoScreen s, TrafficMeter.View v, Objective sidebar, List<String> fixes) {
        ServerData data = s.server();
        StringBuilder sb = new StringBuilder("Traffic").append(data != null ? " of " + data.ip : "");
        sb.append(v.markedAt() > 0 ? ", measured since " + ServerPages.clock(v.markedAt()) + " for " + Math.round(v.seconds()) + " s" : ", average of the last " + Math.round(v.seconds()) + " s");
        sb.append("\nSizes are after unpacking\n").append(speed(v.bytes())).append(", ").append(Math.round(v.packets())).append(" packets/s now\n");
        for (TrafficMeter.Row r : v.rows()) {
            sb.append('\n').append(r.label()).append("  ").append(rate(r.packets())).append("  ").append(speed(r.bytes()));
            if (v.markedAt() > 0) sb.append("  ").append(r.count()).append(" packets, ").append(r.size() / 1024).append(" KB in total");
            if (r.targets().size() < 2 && !BY_TARGET.contains(r.label())) continue;
            for (TrafficMeter.Target t : r.targets()) {
                sb.append("\n    ").append(named(r, t.name(), sidebar)).append("  ").append(rate(t.packets())).append("  ").append(speed(t.bytes()));
            }
        }
        if (!fixes.isEmpty()) sb.append("\n\nWorth fixing");
        for (String f : fixes) sb.append("\n- ").append(f);
        return sb.toString();
    }

    private static final class Graph extends Doc.Item {
        private final long[] values;
        private final String speed, packets;

        Graph(long[] values, String speed, String packets) {
            this.values = values;
            this.speed = speed;
            this.packets = packets;
            this.h = 34;
        }

        @Override
        void draw(GuiGraphicsExtractor g, int ox, int oy, int mx, int my) {
            int bx = ox + x, by = oy + y;
            if (w <= 2) return;
            if (HontunTheme.modern2()) HontunShapes.row(g, bx, by, w, h, false, false);
            else if (HontunTheme.modern1()) Paint.listCard(g, bx, by, w, h, false);
            else Paint.panel(g, bx, by, w, h);
            Component a = Paint.c(speed), b = Paint.c(packets);
            Paint.text(g, a, bx + w - 10 - Paint.w(a), by + 6, Paint.acc());
            Paint.text(g, b, bx + w - 10 - Paint.w(b), by + 18, Paint.dim());
            int gw = w - Math.max(100, Math.max(Paint.w(a), Paint.w(b)) + 28), gh = 23, n = values.length;
            if (gw < n) return;
            long max = 1;
            for (long v : values) max = Math.max(max, v);
            HontunShapes.Batch batch = new HontunShapes.Batch(g);
            for (int i = 0; i < n; i++) {
                int x0 = bx + 8 + i * gw / n, x1 = bx + 8 + (i + 1) * gw / n - (gw >= 2 * n ? 1 : 0);
                int bh = values[i] <= 0 ? 1 : Math.max(1, (int) Math.round(gh * (values[i] / (double) max)));
                batch.fill(x0, by + 6 + gh - bh, x1, by + 6 + gh, values[i] <= 0 ? Paint.fade(Paint.dim(), 0.4f) : Paint.acc());
            }
            batch.flush();
        }

        @Override
        String copy() { return speed + "  " + packets; }
    }

    private static boolean fits(ActivityLog.Entry e, int tab) {
        return switch (tab) {
            case 1 -> e.kind() == ActivityLog.Kind.BLOCKED || e.outcome().equals("blocked");
            case 2 -> e.kind() == ActivityLog.Kind.PACK;
            case 3 -> e.kind() == ActivityLog.Kind.COOKIE;
            case 4 -> e.kind() == ActivityLog.Kind.ASKED || e.title().equals(ActivityWatch.OWN_NETWORK);
            default -> true;
        };
    }

    private static int icon(ActivityLog.Entry e) {
        return switch (e.kind()) {
            case BLOCKED -> Paint.SHIELD;
            case PACK -> e.title().equals(ActivityWatch.OWN_NETWORK) ? Paint.LINK : Paint.FOLDER;
            case COOKIE -> Paint.COOKIES;
            case ASKED -> Paint.SEARCH;
            case MOVE -> Paint.SWAP;
            case DIALOG -> Paint.NOTE;
        };
    }

    private static int color(ActivityLog.Entry e) {
        return switch (e.tone()) {
            case BAD -> Paint.red();
            case WARN -> Paint.yellow();
            case GOOD -> Paint.green();
            case NORMAL -> Paint.acc();
        };
    }

    private static String heading(ActivityLog.Entry e) {
        if (e.kind() != ActivityLog.Kind.BLOCKED) return e.title();
        String words = e.title().replaceAll("(?<=[a-z])(?=[A-Z])", " ").toLowerCase(Locale.ROOT);
        return e.count() > 1 ? e.count() + "x " + words : ServerPages.cap(words);
    }

    private static String detail(ActivityLog.Entry e) {
        StringBuilder sb = new StringBuilder(e.detail());
        long s = (e.last() - e.at() + 500) / 1000;
        if (e.count() > 1 && e.kind() != ActivityLog.Kind.BLOCKED) sb.append(sb.isEmpty() ? "" : ", ").append(e.count()).append(" times");
        if (e.count() > 1 && s > 0) sb.append(sb.isEmpty() ? "" : ", ").append("over ").append(s < 120 ? s + " s" : s / 60 + " min");
        return sb.toString();
    }

    static void activity(ServerInfoScreen s, Doc d, int w) {
        List<ActivityLog.Entry> all = new ArrayList<>(ActivityLog.list());
        all.sort(Comparator.comparingLong(ActivityLog.Entry::at).thenComparingInt(ActivityLog.Entry::id));
        Doc.Line head = ServerPages.title(d, "Activity");
        ServerPages.sum(head, "What this server did to your client", Paint.dim(), w - head.cur);
        if (all.isEmpty()) {
            ServerPages.gapTo(d, ServerPages.emptyTop());
            d.add(Doc.note("Nothing yet. Cookies, resource packs, dialogs, blocked packets and moves to another server show up here."));
            return;
        }
        ServerPages.gapTo(d, ServerPages.blockTop() - 4);
        chips(s, d, w, all);
        d.add(new Doc.Gap(6));

        List<ActivityLog.Entry> shown = new ArrayList<>();
        for (ActivityLog.Entry e : all) if (fits(e, s.actTab)) shown.add(e);
        int timeW = Paint.w(Paint.c("00:00:00")), iw = Paint.iconW(Paint.SHIELD), titleW = 0;
        for (ActivityLog.Entry e : shown) {
            titleW = Math.max(titleW, Paint.w(Paint.c(heading(e))));
            iw = Math.max(iw, Paint.iconW(icon(e)));
        }
        int iconX = Math.max(54, timeW + 10), titleX = iw > 0 ? iconX + Math.max(14, iw + 6) : iconX;
        int detailX = Math.min(Math.max(ServerPages.sx(272, w), titleX + titleW + 12), Math.max(titleX + 60, w / 2 + 20));
        for (ActivityLog.Entry e : shown) {
            Doc.Line l = new Doc.Line(20);
            String title = heading(e), detail = detail(e);
            l.text(0, ServerPages.clock(e.at()), Paint.dim());
            if (Paint.iconW(icon(e)) > 0) l.icon(iconX, icon(e), color(e));
            int outW = e.outcome().isEmpty() ? 6 : Paint.w(Paint.c(e.outcome())) + 18;
            l.text(titleX, title, e.tone() == ActivityLog.Tone.BAD ? Paint.red() : Paint.text(), Math.max(20, detailX - 8 - titleX));
            int room = w - outW - detailX;
            if (room >= 30 && !detail.isEmpty()) l.text(detailX, detail, Paint.dim(), room);
            if (!e.outcome().isEmpty() && w - outW > titleX + 40) l.text(w - outW + 12, e.outcome(), e.outcome().equals("blocked") ? Paint.green() : Paint.sub());
            List<Component> tip = new ArrayList<>(List.of(Paint.c(title)));
            if (!detail.isEmpty()) tip.add(Paint.c(detail));
            if (!e.outcome().isEmpty()) tip.add(Paint.c(ServerPages.cap(e.outcome())));
            l.tip(tip);
            for (Doc.Span sp : l.spans) if (sp.clips()) sp.tip(l.tip);
            l.rowBg = true;
            l.ruleBottom = ServerPages.rowRules();
            d.add(l);
        }
        if (shown.isEmpty()) d.add(new Doc.Line(20).text(0, "Nothing of this kind yet", Paint.dim()));
        ServerPages.note(d, "Only this visit, the last 200 events. Repeated events are joined into one row.");
    }

    private static void chips(ServerInfoScreen s, Doc d, int w, List<ActivityLog.Entry> all) {
        int th = ServerPages.t6(16, 18, 16, 16, 24, 13), pad = ServerPages.t6(2, 3, 0, 0, 0, 0), gap = ServerPages.t6(0, 2, 12, 2, 0, 6);
        boolean grouped = HontunTheme.smog() || HontunTheme.modern2() || Paint.vanilla();
        Doc.Line l = new Doc.Line(th);
        int x = pad;
        for (int i = 0; i < TABS.length; i++) {
            int n = 0, k = i;
            for (ActivityLog.Entry e : all) if (fits(e, i)) n++;
            Component label = Paint.c(TABS[i]), count = Paint.c(String.valueOf(n));
            Doc.Span sp = new Doc.Span(x, label, 0, Doc.TAB);
            sp.count = count;
            sp.sel = s.actTab == i;
            if (Paint.vanilla()) sp.sw = Paint.tabContentW(label, -1, count) + 16;
            if (x > pad && x + sp.width() + pad > w) {
                if (grouped) l.groupW = x - gap + pad;
                d.add(l);
                d.add(new Doc.Gap(3));
                l = new Doc.Line(th);
                x = pad;
                Doc.Span again = new Doc.Span(x, label, 0, Doc.TAB);
                again.count = count;
                again.sel = sp.sel;
                again.sw = sp.sw;
                sp = again;
            }
            sp.on(() -> {
                s.actTab = k;
                s.rebuild();
            });
            l.add(sp);
            x += sp.width() + gap;
        }
        if (grouped) l.groupW = x - gap + pad;
        d.add(l);
    }
}
