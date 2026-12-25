package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.gui.hud.HudText.Part;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.serverlog.Changes;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.serverlog.SnapshotCollector;
import cz.honzasik.hontun.utils.ServerFacts;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;

public final class JoinCard extends OverlayHud {
    private record Row(int icon, int color, List<Part> parts) {}

    private record Card(Component name, List<Part> where, List<Part> what, Component since, List<Row> rows, int height, long life) {}

    public static final HudElementInfo<JoinCard> INFO = new HudElementInfo<>(InfoBarHud.GROUP, "hontun-join-card", "Hontun Join Card",
            "Sums up the server and what changed since your last visit, for a few seconds after you join.", JoinCard::new);

    private static final int WIDTH = 236;
    private static final int MARGIN = 10;
    private static final long WAIT_MS = 10_000L;
    private static final long LIMIT_MS = 21_000L;
    private static final long DROP_MS = 60_000L;
    private static final long SETTLE_MS = 400L;
    private static final long LONG_MS = 8_000L;
    private static final long SHORT_MS = 5_000L;
    private static final long IN_MS = 260L;
    private static final long OUT_MS = 180L;

    private static HopTracker.Hop hop;
    private static boolean waiting;
    private static long sampledAt;
    private static Card card;
    private static long shown;
    private static long drawnAt;

    private Card drawn;
    private float part = 1f;
    private float left = 1f;

    private JoinCard() {
        super(INFO, XAnchor.Right, YAnchor.Top, MARGIN);
    }

    static boolean arriving(HopTracker.Hop h) {
        follow(h);
        return waiting && Overlays.on(INFO);
    }

    private static void follow(HopTracker.Hop now) {
        if (now == hop) return;
        waiting = now != null && (waiting || now.number() == 1);
        hop = now;
        card = null;
        sampledAt = 0L;
    }

    @Override
    protected boolean ready(Minecraft mc) {
        w = Math.min(WIDTH, sw - 2 * MARGIN);
        if (sample) {
            drawn = example(w);
        } else {
            follow(HopTracker.current());
            if (hop == null) return false;
            boolean visible = mc.gui.screen() == null || mc.gui.screen() instanceof ChatScreen;
            if (waiting) prepare(visible, w);
            if (card == null || !visible) {
                drawnAt = 0L;
                return false;
            }
            drawn = card;
        }
        h = drawn.height();
        return true;
    }

    @Override
    protected int top() {
        return Math.round(Overlays.column());
    }

    @Override
    protected boolean step() {
        float out = 0f;
        part = 1f;
        left = 1f;
        if (!sample) {
            long now = Util.getMillis();
            if (drawnAt > 0L) shown += Math.min(200L, Math.max(0L, now - drawnAt));
            drawnAt = now;
            out = Math.max(0f, (shown - drawn.life()) / (float) OUT_MS);
            if (out >= 1f) {
                card = null;
                return false;
            }
            part = HudText.ease(shown / (float) IN_MS) - out * out;
            left = 1f - shown / (float) drawn.life();
        }
        if (auto()) Overlays.reserve(h * (1f - out) - 6f * out);
        return true;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        enter(g, 0, h, part, x -> paint(g, drawn, x, 0, w, left));
    }

    private static void prepare(boolean visible, int w) {
        long now = System.currentTimeMillis(), age = now - hop.at();
        if (age > DROP_MS) {
            waiting = false;
            return;
        }
        if (age <= WAIT_MS) return;
        ServerFacts.Facts f = ServerFacts.now();
        if (f == null) {
            waiting = false;
            return;
        }
        if (sampledAt == 0L) {
            if ((!f.anticheatDone() || f.software().isEmpty()) && age < LIMIT_MS - SETTLE_MS) return;
            SnapshotCollector.sampleNow();
            sampledAt = now;
            return;
        }
        if (now - sampledAt < SETTLE_MS || !visible) return;
        waiting = false;
        shown = 0L;
        drawnAt = 0L;
        card = build(f, Changes.current(), w);
    }

    private static Card build(ServerFacts.Facts f, Changes.Since since, int w) {
        int text = Paint.text(), sub = Paint.sub(), dim = Paint.dim();
        List<Part> where = new ArrayList<>();
        String[] proxies = HudText.proxies(f);
        if (!f.serverLabel().isEmpty()) where.add(Part.of(f.serverLabel(), sub));
        if (proxies.length > 0) where.add(Part.of((where.isEmpty() ? "Behind " : "  behind ") + proxies[0], dim));
        if (where.isEmpty()) where.add(Part.of(f.address(), sub));

        List<Part> what = new ArrayList<>();
        String software = HudText.likelySoftware(f);
        what.add(Part.of(software.isEmpty() ? "Unknown software" : HudText.cap(software), software.isEmpty() ? sub : text));
        if (f.named()) {
            what.add(Part.of(HudText.sureAnticheat(f) ? "   Anticheat " : "   Probably ", dim));
            what.add(Part.of(f.anticheat(), text));
        } else {
            what.add(Part.of(f.anticheatDone() ? "   No anticheat found" : "   Anticheat unknown", dim));
        }

        List<Row> rows = since == null ? List.of() : rows(since.changes(), w - 32);
        Component head = rows.isEmpty() ? null : Paint.c("Since your last visit, " + HudText.ago(since.at()));
        int h = height(rows.size());
        return new Card(Paint.c(HudText.serverName(f)), where, what, head, rows, h, rows.isEmpty() ? SHORT_MS : LONG_MS);
    }

    private static int height(int rows) {
        return rows == 0 ? 74 : 90 + 13 * rows;
    }

    private static Card example(int w) {
        int text = Paint.text(), sub = Paint.sub(), dim = Paint.dim(), green = Paint.green(), yellow = Paint.yellow();
        List<Row> rows = new ArrayList<>();
        pack(rows, Paint.PLUS, green, List.of(one("LuckPerms", green), one("2 worlds", green)), w - 32, 2);
        pack(rows, Paint.REFRESH, yellow, List.of(turn("version ", "26.1", "26.2", yellow)), w - 32, 2);
        return new Card(Paint.c("Aurora Network"), List.of(Part.of("Server 3", sub), Part.of("  behind Velocity", dim)),
                List.of(Part.of("Paper 26.2", text), Part.of("   Anticheat ", dim), Part.of("Grim", text)),
                Paint.c("Since your last visit, 2 days ago"), rows, height(rows.size()), LONG_MS);
    }

    private static List<Row> rows(List<Changes.Change> changes, int max) {
        List<List<Part>> added = new ArrayList<>(), removed = new ArrayList<>(), other = new ArrayList<>();
        int green = Paint.green(), red = Paint.red(), yellow = Paint.yellow();
        for (Changes.Change c : changes) {
            switch (c.kind()) {
                case PLUGINS -> {
                    for (String s : c.added()) added.add(one(s, green));
                    for (String s : c.removed()) removed.add(one(s, red));
                }
                case ANTICHEAT -> {
                    if (c.before().isEmpty()) added.add(one("anticheat " + c.after(), green));
                    else if (c.after().isEmpty()) removed.add(one("anticheat " + c.before(), red));
                    else other.add(turn("", c, yellow));
                }
                case SOFTWARE, PROXY -> other.add(turn("", c, yellow));
                case VERSION -> other.add(turn("version ", c, yellow));
                case PACK -> {
                    if (!c.added().isEmpty()) added.add(one(c.added().size() == 1 ? "resource pack" : c.added().size() + " resource packs", green));
                    else if (c.before().isEmpty()) added.add(one("resource pack", green));
                    else other.add(one("resource pack changed", yellow));
                }
                case WORLDS -> {
                    if (!c.added().isEmpty()) added.add(one(count(c.added().size(), "world", "worlds"), green));
                    if (!c.removed().isEmpty()) removed.add(one(count(c.removed().size(), "world", "worlds"), red));
                }
                case CHANNELS -> added.add(one(count(c.added().size(), "channel", "channels"), green));
                case VIEW -> other.add(turn("view distance ", c, yellow));
                case SIMULATION -> other.add(turn("simulation distance ", c, yellow));
                case SLOTS -> other.add(turn("slots ", c, yellow));
                case SECURE_CHAT -> other.add(one("secure chat " + c.after(), yellow));
                case HARDCORE -> other.add(one("hardcore " + c.after(), yellow));
            }
        }
        List<Row> out = new ArrayList<>();
        pack(out, Paint.PLUS, green, added, max, 2);
        pack(out, Paint.MINUS, red, removed, max, 1);
        pack(out, Paint.REFRESH, yellow, other, max, 2);
        return out;
    }

    private static List<Part> one(String s, int color) {
        return List.of(Part.of(s, color));
    }

    private static List<Part> turn(String label, Changes.Change c, int color) {
        return turn(label, c.before(), c.after(), color);
    }

    private static List<Part> turn(String label, String before, String after, int color) {
        return List.of(Part.of(label + before + " ", color), Part.of("→", Paint.dim()), Part.of(" " + after, color));
    }

    private static String count(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    private static void pack(List<Row> out, int icon, int color, List<List<Part>> phrases, int max, int lines) {
        if (phrases.isEmpty()) return;
        Part sep = Part.of(", ", color);
        int sepW = Paint.w(sep.text()), moreW = Paint.w(Paint.c(" +99 more"));
        List<Part> line = new ArrayList<>();
        int used = 0, line0 = 1;
        for (int i = 0; i < phrases.size(); i++) {
            List<Part> p = phrases.get(i);
            int pw = HudText.width(p), room = line0 == lines && i < phrases.size() - 1 ? max - moreW : max;
            if (!line.isEmpty() && used + sepW + pw > room) {
                if (line0 == lines) {
                    line.add(Part.of(" +" + (phrases.size() - i) + " more", Paint.dim()));
                    break;
                }
                out.add(new Row(icon, color, line));
                line = new ArrayList<>();
                used = 0;
                line0++;
            }
            if (!line.isEmpty()) {
                line.add(sep);
                used += sepW;
            }
            line.addAll(p);
            used += pw;
        }
        out.add(new Row(icon, color, line));
    }

    private static void paint(GuiGraphicsExtractor g, Card c, int x, int y, int w, float left) {
        HudSkin.card(g, x, y, w, c.height());
        ServerIcon.draw(g, x + 10, y + 10, 32);
        int tx = x + 50, tw = w - 60;
        if (Paint.bigWidth(c.name()) <= tw) Paint.big(g, c.name(), tx, y + 9, Paint.text());
        else Paint.text(g, Paint.clip(c.name(), tw), tx, y + 15, Paint.text());
        HudText.draw(g, c.where(), tx, y + 31, tw);
        Paint.sep(g, x + 10, y + 49, w - 20);
        HudText.draw(g, c.what(), x + 10, y + 55, w - 20);
        if (c.since() != null) Paint.text(g, Paint.clip(c.since(), w - 20), x + 10, y + 70, Paint.dim());
        int ry = y + 83;
        for (Row r : c.rows()) {
            int iw = Paint.iconW(r.icon());
            if (iw > 0) Paint.icon(g, r.icon(), x + 10, ry + 1, r.color());
            HudText.draw(g, r.parts(), x + 22, ry, w - 32);
            ry += 13;
        }
        HudSkin.progress(g, x + 9, y + c.height() - 4, w - 18, 1, left, Paint.acc());
    }
}
