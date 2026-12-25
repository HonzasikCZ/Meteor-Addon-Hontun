package cz.honzasik.hontun.gui.pack;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.gui.hud.HudSkin;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.mixin.client.multiplayer.ScreenInvoker;
import cz.honzasik.hontun.utils.PackHistory;
import cz.honzasik.hontun.utils.PackLoads;
import cz.honzasik.hontun.utils.PackScan;
import cz.honzasik.hontun.utils.PackWords;
import it.unimi.dsi.fastutil.booleans.BooleanConsumer;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class PackPrompt {
    public record Offer(UUID id, String url, String hash) {}

    private record Row(Component label, Component value, int color, List<String> tip) {}

    private record Part(Component text, int color) {}

    private static final int CARD_W = 300;
    private static final int PAD = 12;
    private static final int VALUE = 74;
    private static final int ROW = 13;
    private static final int ROWS = 5;
    private static final int HEAD = 46;
    private static final int FOOT = 67;
    private static final int CHECK_W = 62;
    private static final int PROMPT_LINES = 3;
    private static final int PROMPT_CAP = 512;
    private static final int TIP_LINES = 14;
    private static final long SWAP_MS = 700L, READY_MS = 1000L, FRAME_MS = 250L;

    private final Screen screen;
    private final List<Offer> offers;
    private final boolean required;
    private final Component prompt;
    private final PackLoads.Source source;
    private final BooleanConsumer answer;
    private final PackButton yes, no, check;
    private final Card card = new Card();
    private final List<Row> rows = new ArrayList<>();
    private final List<Part> line = new ArrayList<>();
    private final List<Part> asks = new ArrayList<>();
    private List<FormattedCharSequence> asked = List.of();
    private List<String> whole = List.of();
    private int icon = -1, iconColor;
    private float progress = -1f;
    private boolean danger, held;
    private long swappedAt = -SWAP_MS, drawnAt, drawn;
    private List<Object> seen = List.of();

    public PackPrompt(Screen screen, List<Offer> given, boolean required, Component prompt, BooleanConsumer answer) {
        this.screen = screen;
        this.required = required;
        this.answer = answer;
        this.prompt = prompt == null || prompt.getString().isBlank() ? null
            : prompt.getString().length() > PROMPT_CAP ? Component.literal(prompt.getString().substring(0, PROMPT_CAP) + "...") : prompt;
        Map<UUID, Offer> byId = new LinkedHashMap<>();
        PackLoads.Source from = null;
        for (Offer o : given) {
            PackLoads.Source s = PackLoads.source(o.id());
            if (s != null) from = s;
            byId.put(o.id(), s == null ? o : new Offer(o.id(), s.url(), s.hash()));
        }
        offers = List.copyOf(byId.values());
        source = from;
        yes = new PackButton("Yes", 134, 20, () -> {
            if (!ready()) return;
            for (Offer o : offers) PackScan.stopCheck(o.url(), o.hash());
            answer.accept(true);
        });
        no = new PackButton("No", 134, 20, () -> decline("No"));
        check = new PackButton("Check", CHECK_W, 18, this::check);
        for (Offer o : offers) PackScan.offered(o.id(), o.url(), o.hash());
    }

    public Button yes() { return yes; }

    public Button no() { return no; }

    private boolean ready() {
        return drawn >= READY_MS && Util.getMillis() - swappedAt >= SWAP_MS;
    }

    private void decline(String how) {
        if (!ready()) return;
        Hontun.LOG.info("[Hontun] The resource pack was declined with {}, {} s after the prompt appeared", how, Math.round(drawn / 100f) / 10f);
        answer.accept(false);
    }

    public void escape() {
        if (held) return;
        held = true;
        decline("Esc");
    }

    public void released() {
        held = false;
    }

    private void check() {
        for (Offer o : offers) PackScan.check(o.id(), o.url(), o.hash());
        tick();
    }

    public void init() {
        ScreenInvoker add = (ScreenInvoker) screen;
        add.hontun$addRenderableWidget(card);
        add.hontun$addRenderableWidget(yes);
        add.hontun$addRenderableWidget(no);
        add.hontun$addRenderableWidget(check);
        seen = List.of();
        tick();
        layout();
        swappedAt = -SWAP_MS;
        arm();
    }

    private void arm() {
        boolean on = ready();
        yes.active = on;
        no.active = on;
    }

    public void tick() {
        List<Object> now = new ArrayList<>();
        int percent = Math.round(PackScan.progress() * 100f);
        for (Offer o : offers) {
            PackScan.Result r = PackScan.get(o.url(), o.hash());
            now.add(r == null ? "" : r);
            if (r != null && r.state() == PackScan.State.DOWNLOADING) now.add(percent);
            PackHistory.View v = r == null ? null : view(r);
            now.add(v == null ? "" : v);
        }
        if (now.equals(seen)) return;
        seen = now;
        content();
        layout();
    }

    private PackHistory.View view(PackScan.Result r) {
        return source == null ? null : PackHistory.view(source.server(), r.info().sha1());
    }

    private void content() {
        List<PackScan.Result> done = new ArrayList<>();
        PackScan.Result failed = null;
        boolean busy = false, loading = false;
        for (Offer o : offers) {
            PackScan.Result r = PackScan.known(o.url(), o.hash()), any = r != null ? r : PackScan.get(o.url(), o.hash());
            if (r != null) {
                done.add(r);
            } else if (any != null) {
                busy |= any.state() == PackScan.State.QUEUED || any.state() == PackScan.State.DOWNLOADING;
                loading |= any.state() == PackScan.State.DOWNLOADING;
                if (any.state() == PackScan.State.FAILED) failed = any;
            }
        }
        boolean all = !offers.isEmpty() && done.size() == offers.size();
        PackScan.Result bad = null;
        for (PackScan.Result r : done) if (bad == null && r.warning()) bad = r;
        if (danger != (bad != null)) {
            danger = bad != null;
            swappedAt = Util.getMillis();
        }

        rows.clear();
        String none = busy ? "checking" : "not checked";
        if (all) {
            long bytes = 0L, ms = 0L;
            boolean timed = true;
            for (PackScan.Result r : done) {
                bytes += r.size();
                ms += r.info().downloadMs();
                timed &= r.info().downloadMs() > 0L;
            }
            row("Size", PackWords.size(bytes) + (offers.size() > 1 ? " in " + offers.size() + " packs" : "") + (timed && ms >= 500L ? ", about " + PackWords.about(ms) : ""), Paint.sub(), List.of());
        } else {
            row("Size", none, Paint.dim(), List.of());
        }
        from();
        row("Required", required ? "Yes, declining disconnects you" : "No, you can play without it", Paint.sub(), List.of());
        if (all) {
            Set<String> made = new LinkedHashSet<>();
            for (PackScan.Result r : done) if (r.plugin() != null && !r.plugin().isBlank()) made.add(r.plugin());
            row("Made by", made.isEmpty() ? "unknown" : String.join(", ", made), made.isEmpty() ? Paint.dim() : Paint.acc(), List.of());
        } else {
            row("Made by", none, Paint.dim(), List.of());
        }
        if (bad != null) row("Exploit", "Yes, " + PackWords.exploit(bad), Paint.red(), warnings(bad));
        else if (all) row("Exploit", "No", Paint.green(), List.of());
        else row("Exploit", none, Paint.dim(), List.of());

        line.clear();
        icon = -1;
        progress = -1f;
        check.visible = false;
        if (bad != null) {
            say(Paint.WARN, Paint.red(), "Do not accept this pack");
        } else if (busy) {
            float p = loading ? PackScan.progress() : -1f;
            progress = Math.max(0f, p);
            say(Paint.REFRESH, Paint.yellow(), p < 0f ? "Checking" : "Checking, " + Math.round(p * 100f) + "%");
        } else if (all) {
            outcome(done);
        } else {
            check.visible = true;
            if (failed != null) line.add(new Part(Paint.c("Not checked: " + PackScan.shown(failed.error())), Paint.yellow()));
            else line.add(new Part(Paint.c("Looks inside without loading it"), Paint.dim()));
        }

        asks.clear();
        String name = source == null || source.shown().isEmpty() ? "This server" : source.shown();
        asks.add(new Part(Paint.c(name), Paint.sub()));
        asks.add(new Part(Paint.c((required ? " wants you to use its " : " recommends its ") + (offers.size() > 1 ? "packs" : "pack")), Paint.dim()));

        yes.setMessage(Component.literal(danger ? "Yes, load it anyway" : "Yes"));
        yes.primary(!danger);
        no.primary(danger);
        yes.setTabOrderGroup(danger ? 1 : 0);
    }

    private void from() {
        Set<String> hosts = new LinkedHashSet<>();
        String other = null;
        List<String> tip = new ArrayList<>();
        for (Offer o : offers) {
            String h = PackWords.host(o.url());
            hosts.add(h.isEmpty() ? "unknown" : h);
            if (source != null && !source.shown().isEmpty() && other == null && !PackWords.sameSite(h, source.shown(), source.ip())) other = h;
            if (tip.size() < 6) tip.add(o.url().length() > 200 ? o.url().substring(0, 200) + "..." : o.url());
        }
        String first = other != null && !other.isEmpty() ? other : hosts.isEmpty() ? "unknown" : hosts.iterator().next();
        String more = hosts.size() > 1 ? " and " + (hosts.size() - 1) + " more" : "";
        row("From", first + (other != null && !other.isEmpty() ? ", not this server" : "") + more, other != null ? Paint.yellow() : Paint.sub(), tip);
    }

    private void outcome(Collection<PackScan.Result> done) {
        int added = 0, changed = 0, removed = 0, fresh = 0, same = 0, missing = 0;
        long from = Long.MAX_VALUE, before = 0L;
        PackHistory.State odd = null;
        for (PackScan.Result r : done) {
            if (r.wrongHash()) {
                say(Paint.WARN, Paint.yellow(), "Wrong hash, the game will not load it");
                return;
            }
            PackHistory.View v = view(r);
            if (v == null) {
                missing++;
            } else if (v.fresh() && v.state() != PackHistory.State.FIRST && v.from() > 0L) {
                fresh++;
                from = Math.min(from, v.from());
                added += v.added();
                changed += v.changed();
                removed += v.removed();
                if (!v.compared()) odd = v.state();
            } else if (v.seenBefore() > 0L) {
                same++;
                before = Math.max(before, v.seenBefore());
            }
        }
        if (fresh > 0) {
            say(Paint.REFRESH, Paint.yellow(), "Changed since " + PackWords.day(from) + (added + changed + removed > 0 || odd != null ? ", " : ""));
            if (added + changed + removed == 0 && odd != null) {
                line.add(new Part(Paint.c(odd == PackHistory.State.RENAMED ? "files were renamed" : odd == PackHistory.State.OTHER ? "a different pack" : "no old list to compare"), Paint.dim()));
                return;
            }
            if (added > 0) line.add(new Part(Paint.c("+" + PackWords.count(added) + (added == 1 ? " file" : " files")), Paint.green()));
            if (changed > 0) line.add(new Part(Paint.c((added > 0 ? ", " : "") + PackWords.count(changed) + " changed"), Paint.yellow()));
            if (removed > 0) line.add(new Part(Paint.c((added + changed > 0 ? ", " : "") + "-" + PackWords.count(removed)), Paint.red()));
        } else if (same > 0) {
            say(Paint.CHECK, Paint.dim(), "Same as " + PackWords.on(before));
        } else if (missing < done.size()) {
            say(Paint.INFO, Paint.dim(), "First time you see it here");
        }
    }

    private static List<String> warnings(PackScan.Result bad) {
        List<String> out = new ArrayList<>();
        out.add("This pack looks malicious");
        for (String s : bad.warnings()) out.add(s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1));
        return out;
    }

    private void say(int icon, int color, String text) {
        this.icon = icon;
        iconColor = color;
        line.add(new Part(Paint.c(text), color));
    }

    private void row(String label, String value, int color, List<String> tip) {
        rows.add(new Row(Paint.c(label), Paint.c(value), color, tip));
    }

    public void layout() {
        int w = Math.min(CARD_W, screen.width - 16), inner = w - PAD * 2;
        int base = HEAD + 7 + ROWS * ROW + 4 + FOOT;
        int room = Math.max(0, Math.min(PROMPT_LINES, (screen.height - 12 - base) / 10));
        if (prompt == null || room == 0) {
            asked = List.of();
            whole = List.of();
        } else {
            List<FormattedCharSequence> split = Paint.font().split(Paint.c(prompt), Math.max(40, inner));
            whole = split.size() > room ? whole() : List.of();
            asked = List.copyOf(split.subList(0, Math.min(room, split.size())));
        }
        int h = base + asked.size() * 10;
        card.setRectangle(w, h, (screen.width - w) / 2, Math.max(2, (screen.height - h) / 2));
        int x = card.getX() + PAD, y = card.getY() + h - 32, half = (inner - 8) / 2;
        yes.setRectangle(half, 20, danger ? x + inner - half : x, y);
        no.setRectangle(half, 20, danger ? x : x + inner - half, y);
        check.setRectangle(CHECK_W, 18, x, y - 32);
    }

    private List<String> whole() {
        List<String> out = new ArrayList<>();
        out.add("Message from the server");
        for (FormattedText l : Paint.font().getSplitter().splitLines(Paint.c(prompt), Math.max(60, Math.min(300, screen.width - 60)), Style.EMPTY)) {
            if (out.size() > TIP_LINES) break;
            out.add(l.getString());
        }
        return out;
    }

    public void overlay(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        long now = Util.getMillis();
        if (drawnAt > 0L) drawn += Math.min(FRAME_MS, now - drawnAt);
        drawnAt = now;
        arm();
        List<String> tip = card.tip;
        if (tip == null || tip.isEmpty()) return;
        Paint.hint(g, mouseX, mouseY, screen.width, screen.height, tip.getFirst(), tip.subList(1, tip.size()).toArray(String[]::new));
    }

    private final class Card extends AbstractWidget {
        private List<String> tip;

        private Card() {
            super(0, 0, 0, 0, Component.empty());
            active = false;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float delta) {
            int x = getX() + PAD, y = getY(), w = width - PAD * 2, right = x + w;
            tip = null;
            HudSkin.card(g, getX(), y, width, height);
            Component title = Paint.c("Server resource pack");
            if (Paint.bigWidth(title) <= w) Paint.big(g, title, x, y + 10, Paint.text());
            else Paint.text(g, title, x, y + 15, Paint.text());
            parts(g, asks, x, y + 32, right);
            int at = y + HEAD;
            for (FormattedCharSequence l : asked) {
                Paint.text(g, l, x, at - 2, Paint.sub());
                if (!whole.isEmpty() && over(mx, my, x, at - 3, w, 10)) tip = whole;
                at += 10;
            }
            Paint.sep(g, x, at, w);
            at += 7;
            for (Row r : rows) {
                Paint.text(g, r.label(), x, at, Paint.dim());
                int max = right - x - VALUE + PAD;
                Component shown = Paint.clip(r.value(), max);
                Paint.text(g, shown, x + VALUE - PAD, at, r.color());
                if (over(mx, my, x, at - 2, w, ROW)) {
                    if (!r.tip().isEmpty()) tip = r.tip();
                    else if (shown != r.value() && Paint.w(r.value()) > max) tip = List.of(r.value().getString());
                }
                at += ROW;
            }
            at += 4;
            Paint.sep(g, x, at, w);
            int ly = at + 7, lx = x;
            if (check.visible) {
                lx = x + CHECK_W + 8;
            } else if (icon >= 0) {
                Paint.icon(g, icon, x, ly + 1, iconColor);
                lx = x + PAD + 1;
            }
            if (parts(g, line, lx, ly, right) && over(mx, my, lx, ly - 3, right - lx, 14)) {
                StringBuilder sb = new StringBuilder();
                for (Part p : line) sb.append(p.text().getString());
                tip = List.of(sb.toString());
            }
            if (progress >= 0f) HudSkin.progress(g, x, ly + 13, w, 2, progress, HudSkin.fill());
        }

        private boolean over(int mx, int my, int x, int y, int w, int h) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        private boolean parts(GuiGraphicsExtractor g, List<Part> parts, int x, int y, int right) {
            for (Part p : parts) {
                int room = right - x, full = Paint.w(p.text());
                if (room < 8) return true;
                Paint.text(g, full > room ? Paint.clip(p.text(), room) : p.text(), x, y, p.color());
                if (full > room) return true;
                x += full;
            }
            return false;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput output) {}
    }
}
