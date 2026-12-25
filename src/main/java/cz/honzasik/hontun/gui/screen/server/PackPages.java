package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.utils.PackHistory;
import cz.honzasik.hontun.utils.PackLoads;
import cz.honzasik.hontun.utils.PackScan;
import cz.honzasik.hontun.utils.PackWords;
import cz.honzasik.hontun.utils.ResourcePackInfo;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

final class PackPages {
    private static final int GROUPS = 12;
    private static final int FILES = 30;
    private static final Set<String> OPEN = new HashSet<>();

    private PackPages() {}

    static PackHistory.View view(ResourcePackInfo.Pack p) {
        if (p == null) return null;
        PackLoads.Source source = PackLoads.source(p.id());
        PackScan.Result r = source == null ? null : PackScan.get(p.url(), p.hash());
        return r == null || r.wrongHash() ? null : PackHistory.view(source.server(), r.info().sha1());
    }

    private static boolean changed(PackHistory.View v) {
        return v != null && v.from() > 0L && v.state() != PackHistory.State.FIRST && v.state() != PackHistory.State.SAME;
    }

    static String since(ResourcePackInfo.Pack p) {
        PackHistory.View v = view(p);
        if (!changed(v) || !v.fresh()) return "";
        String day = PackWords.day(v.from());
        return day.endsWith("today") ? "changed since " + day : "changed since your visit on " + day;
    }

    static boolean changes(ServerInfoScreen s, Doc d, int w, ResourcePackInfo.Pack p) {
        return changes(s, d, w, p, false);
    }

    static boolean changes(ServerInfoScreen s, Doc d, int w, ResourcePackInfo.Pack p, boolean always) {
        PackHistory.View v = view(p);
        if (!changed(v)) return false;
        String key = p.id() + "|" + v.since();
        if (!always && !v.fresh() && !OPEN.contains(key)) return false;
        if (!v.compared()) {
            Doc.Note n = Doc.note(switch (v.state()) {
                case RENAMED -> "Almost every file has a new name, so it can't be compared with the old version.";
                case OTHER -> "Almost no file is the same as before, so there is nothing to compare.";
                default -> "The file list of the old version was not kept, so what changed is not known.";
            });
            d.add(n);
            d.add(new Doc.Gap(10));
            return false;
        }
        boolean m1 = HontunTheme.modern1(), rules = HontunTheme.smog() || HontunTheme.modern2();
        int in = m1 ? 8 : 10, iw = Paint.iconW(Paint.PLUS), cx = in + iw + 5, countW = 26, placeW = 60;
        List<PackHistory.Group> groups = v.groups().subList(0, Math.min(GROUPS, v.groups().size()));
        for (PackHistory.Group g : groups) {
            countW = Math.max(countW, Paint.w(Paint.c(count(g))));
            placeW = Math.max(placeW, Paint.w(Paint.c(g.place())));
        }
        int px = cx + countW + 11, sx = Math.max(px + 40, Math.min(px + Math.max(placeW, 116), px + w * 3 / 10)) + 14;
        Doc.Well well = m1 ? null : new Doc.Well();
        if (well != null) {
            well.style = Doc.PANEL;
            if (Paint.vanilla()) well.inner.add(new Doc.Gap(3));
        }
        int rows = 0;
        for (PackHistory.Group g : groups) {
            String id = key + "|" + g.kind() + "|" + g.place();
            boolean open = OPEN.contains(id);
            int color = color(g.kind()), right = w - in - Math.max(8, Paint.iconW(Paint.CHEVRON));
            Doc.Line l = new Doc.Line(18);
            l.icon(in, icon(g.kind()), color);
            l.text(cx, count(g), color);
            l.text(px, g.place(), Paint.text(), sx - 8 - px);
            if (right - 8 - sx >= 20) l.text(sx, g.summary(), Paint.dim(), right - 8 - sx);
            l.icon(right, open ? Paint.CHEVRON_DOWN : Paint.CHEVRON, Paint.dim());
            l.row(() -> {
                if (!OPEN.remove(id)) OPEN.add(id);
                s.rebuild();
            });
            add(d, well, l, rows++ > 0 && rules);
            if (!open) continue;
            int n = Math.min(FILES, g.files().size());
            for (int i = 0; i < n; i++) {
                PackHistory.File f = g.files().get(i);
                Component size = Paint.c(PackWords.size(f.size()));
                int at = w - in - Paint.w(size);
                Doc.Line fl = new Doc.Line(12);
                fl.text(px, PackHistory.inside(f.path()), Paint.sub(), Math.max(20, at - 10 - px)).last().tip(List.of(Paint.c(f.path())));
                fl.comp(at, size, Paint.dim());
                add(d, well, fl, false);
            }
            if (g.files().size() > n) add(d, well, new Doc.Line(12).text(px, "and " + PackWords.count(g.files().size() - n) + " more", Paint.dim()), false);
            add(d, well, new Doc.Gap(4), false);
        }
        if (v.groups().size() > groups.size()) {
            add(d, well, new Doc.Line(16).text(cx, "and " + (v.groups().size() - groups.size()) + " more folders", Paint.dim()), rows++ > 0 && rules);
        }
        if (groups.isEmpty()) add(d, well, new Doc.Line(18).text(in, "The same files, packed again", Paint.dim()), rows++ > 0 && rules);
        Doc.Line time = time(p);
        if (time != null) {
            Doc.Line l = new Doc.Line(20);
            if (Paint.iconW(Paint.CLOCK) > 0) l.icon(in, Paint.CLOCK, Paint.dim());
            l.at(cx);
            for (Doc.Span sp : time.spans) l.add(new Doc.Span(cx + sp.x, sp.text, sp.color, sp.kind).max(Math.max(20, w - in - cx - sp.x)).tip(sp.tip));
            add(d, well, l, rules);
        }
        if (well != null) {
            if (Paint.vanilla()) well.inner.add(new Doc.Gap(3));
            d.add(well);
        }
        d.add(new Doc.Gap(10));
        return time != null;
    }

    private static void add(Doc d, Doc.Well well, Doc.Item it, boolean rule) {
        if (it instanceof Doc.Line l) {
            if (rule) {
                l.ruleTop = true;
                l.ruleX = 8;
            }
            if (well == null && l.act != null) {
                l.rowBg = false;
                l.card = true;
            }
        }
        if (well == null) d.add(it);
        else well.inner.add(it);
    }

    private static String count(PackHistory.Group g) {
        String n = PackWords.count(g.files().size());
        return switch (g.kind()) {
            case ADDED -> "+" + n;
            case CHANGED -> n;
            case REMOVED -> "-" + n;
        };
    }

    private static int icon(PackHistory.Kind k) {
        return switch (k) {
            case ADDED -> Paint.PLUS;
            case CHANGED -> Paint.REFRESH;
            case REMOVED -> Paint.MINUS;
        };
    }

    private static int color(PackHistory.Kind k) {
        return switch (k) {
            case ADDED -> Paint.green();
            case CHANGED -> Paint.yellow();
            case REMOVED -> Paint.red();
        };
    }

    private static Doc.Line time(ResourcePackInfo.Pack p) {
        PackLoads.Times t = p == null ? null : PackLoads.times(p.id());
        PackScan.Result r = p == null ? null : PackScan.get(p.url(), p.hash());
        String when = "";
        if (t != null && t.cached()) when = "Already downloaded";
        else if (t != null && t.download() >= 0L) when = "Download " + PackWords.seconds(t.download());
        if (t != null && t.apply() >= 0L) when += (when.isEmpty() ? "Apply " : ", apply ") + PackWords.seconds(t.apply());
        else if (t != null && t.applying()) when += when.isEmpty() ? "Applying" : ", applying";
        String why = "";
        if (r != null && r.info().textures() > 0L) {
            why = PackWords.size(r.info().textures()) + " of textures";
            if (r.info().large() > 0) why += ", " + PackWords.count(r.info().large()) + " of them 2048 px or larger";
        }
        if (when.isEmpty()) return null;
        Doc.Line l = new Doc.Line(20).at(0).t(when, Paint.sub());
        l.last().tip(List.of(Paint.c(when), Paint.c("Apply is the whole reload, with the game's own files and your other packs.")));
        if (!why.isEmpty()) {
            l.sp(12).t(why, Paint.dim());
            l.last().tip(List.of(Paint.c(why), Paint.c("How much memory they take once unpacked. The more, the longer the reload.")));
        }
        return l;
    }

    static void timeRow(Doc.Line row, int right, ResourcePackInfo.Pack p) {
        Doc.Line t = time(p);
        if (t == null) return;
        int kw = row.cur;
        for (Doc.Span sp : t.spans) {
            int room = right - kw - sp.x;
            if (room >= 20) row.add(new Doc.Span(kw + sp.x, sp.text, sp.color, sp.kind).max(room).tip(sp.tip));
        }
    }

    static boolean timed(ResourcePackInfo.Pack p) {
        return time(p) != null;
    }

    static boolean older(ResourcePackInfo.Pack p) {
        PackHistory.View v = view(p);
        return changed(v) && !v.fresh();
    }

    static void olderRow(ServerInfoScreen s, Doc.Line row, int right, ResourcePackInfo.Pack p) {
        PackHistory.View v = view(p);
        if (v == null) return;
        String key = p.id() + "|" + v.since();
        String from = PackWords.day(v.from()), to = PackWords.day(v.since());
        String text = (from.equals(to) ? cap(PackWords.on(v.since())) : "Between " + from + " and " + to)
            + (v.compared() ? ", +" + PackWords.count(v.added()) + ", " + PackWords.count(v.changed()) + " changed, -" + PackWords.count(v.removed()) : "");
        row.t(text, Paint.sub(), Math.max(20, right - row.cur));
        row.last().key("packolder" + key).on(() -> {
            if (!OPEN.remove(key)) OPEN.add(key);
            s.rebuild();
        }).tip(List.of(Paint.c(text), Paint.c(OPEN.contains(key) ? "Click to hide the files" : "Click to see the files")));
    }

    private static String cap(String s) {
        return ServerPages.cap(s);
    }

    static void parts(Doc.Line row, int right, PackScan.Result r) {
        List<PackScan.Part> parts = r.info().parts();
        List<Component> tip = new ArrayList<>();
        tip.add(Paint.c("What the pack is made of"));
        for (int i = 0; i < Math.min(20, parts.size()); i++) tip.add(Paint.c(parts.get(i).namespace() + "  " + weight(parts.get(i))));
        if (parts.size() > 20) tip.add(Paint.c("and " + (parts.size() - 20) + " more"));
        int shown = 0;
        for (PackScan.Part p : parts) {
            Component name = Paint.c(p.namespace()), weight = Paint.c(weight(p));
            int left = parts.size() - shown - 1, need = Paint.w(name) + 5 + Paint.w(weight), rest = left > 0 ? Paint.w(Paint.c("+" + left)) + 12 : 0;
            if (shown > 0 && row.cur + need + rest > right) break;
            row.t(p.namespace(), Paint.sub(), Math.max(20, Math.min(Paint.w(name), right - row.cur - rest))).last().tip(tip);
            row.sp(5);
            if (right - row.cur - rest >= 20) row.t(weight(p), Paint.dim(), right - row.cur - rest).last().tip(tip);
            row.sp(12);
            shown++;
        }
        if (shown < parts.size()) row.t("+" + (parts.size() - shown), Paint.dim()).last().tip(tip);
    }

    private static String weight(PackScan.Part p) {
        return PackWords.count(p.files()) + (p.files() == 1 ? " file, " : " files, ") + PackWords.size(p.bytes());
    }

    static void browseRow(ServerInfoScreen s, Doc.Line row, int right, ResourcePackInfo.Pack p) {
        String text = "Items, glyphs, fonts, sounds and models";
        int room = Math.max(20, right - row.cur);
        row.link(row.cur, text, () -> s.browse(p.id()));
        row.last().max(room).tip(List.of(Paint.c("Look inside the pack"), Paint.c("Search everything it adds, copy glyphs and play its sounds")));
    }

    static void checkRow(ServerInfoScreen s, Doc.Line row, int right, ResourcePackInfo.Pack p, String state, List<Component> tip) {
        Component label = Paint.c("Check");
        int lw = Paint.w(label);
        row.t(state, Paint.dim(), Math.max(20, right - row.cur - lw - 10));
        if (tip != null) row.last().tip(tip);
        if (p == null || PackWords.host(p.url()).isEmpty()) return;
        row.sp(8).link(row.cur, "Check", () -> {
            PackScan.check(p.id(), p.url(), p.hash());
            s.rebuild();
        });
        row.last().tip(List.of(Paint.c("Check"), Paint.c("Downloads the pack to look inside, without loading it")));
    }
}
