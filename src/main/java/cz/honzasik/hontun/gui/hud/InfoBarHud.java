package cz.honzasik.hontun.gui.hud;

import com.mojang.blaze3d.platform.InputConstants;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.gui.screen.server.ServerInfoScreen;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.utils.ServerFacts;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.meteor.MouseClickEvent;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudGroup;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.world.TickRate;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class InfoBarHud extends HudElement {
    private enum Slot {
        NAME("", ServerInfoScreen.Page.OVERVIEW), SERVER("Server", ServerInfoScreen.Page.OVERVIEW),
        SOFTWARE("Software", ServerInfoScreen.Page.SOFTWARE), VERSION("Real version", ServerInfoScreen.Page.VERSION),
        ANTICHEAT("Anticheat", ServerInfoScreen.Page.ANTICHEAT), PROXY("Proxy", ServerInfoScreen.Page.CONNECTION),
        TPS("", ServerInfoScreen.Page.OVERVIEW), PING("", ServerInfoScreen.Page.CONNECTION);

        final String label;
        final ServerInfoScreen.Page page;

        Slot(String label, ServerInfoScreen.Page page) {
            this.label = label;
            this.page = page;
        }
    }

    private record Bit(Slot slot, String text, int color, double width) {}

    private record Seg(List<Bit> bits, int level, double width) {}

    private record Known(String value, int hop) {}

    private record Change(Slot slot, String before, String after, String why, boolean moved, long at) {}

    private static final class Clicks {
        @EventHandler(priority = EventPriority.HIGH)
        private void onMouse(MouseClickEvent event) {
            if (event.action != KeyAction.Press || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return;
            Minecraft mc = Minecraft.getInstance();
            if (!(mc.gui.screen() instanceof ChatScreen) || !Hud.get().active || ServerFacts.now() == null) return;
            double x = mouseX(mc), y = mouseY(mc);
            for (HudElement e : Hud.get()) {
                if (!(e instanceof InfoBarHud bar) || !bar.isActive() || Util.getMillis() - bar.drawnAt > SEEN_MS) continue;
                Slot s = bar.at(x, y);
                if (s == null) continue;
                event.cancel();
                mc.gui.setScreen(new ServerInfoScreen(s.page));
                return;
            }
        }
    }

    public static final HudGroup GROUP = new HudGroup("Hontun");
    public static final HudElementInfo<InfoBarHud> INFO = new HudElementInfo<>(GROUP, "hontun-info-bar", "Hontun Info Bar",
            "Shows what the server is, its anticheat, proxy, TPS and your ping.", InfoBarHud::new);

    private static final long FRESH_MS = 5_000L;
    private static final long FADE_MS = 500L;
    private static final long SEEN_MS = 250L;
    private static final int HEIGHT = 20;
    private static final int ICON = 30;
    private static final int PAD = 9;
    private static final int METER = 11;
    private static final int NAME_MAX = 120;
    private static final List<Slot> SPARE = List.of(Slot.PROXY, Slot.TPS, Slot.PING, Slot.SOFTWARE);
    private static final Map<Slot, Known> KNOWN = new EnumMap<>(Slot.class);
    private static final Map<Slot, Change> CHANGES = new EnumMap<>(Slot.class);
    private static String address = "";

    private final Color color = new Color();
    private List<Seg> segs = List.of();
    private int unit = 2;
    private double scale = 1.0;
    private long drawnAt;

    public InfoBarHud() {
        super(INFO);
    }

    public static void init() {
        Hud.get().register(INFO);
        MeteorClient.EVENT_BUS.subscribe(new Clicks());
    }

    @Override
    public void tick(HudRenderer r) {
        ServerFacts.Facts f = ServerFacts.now();
        track(f);
        scale = Hud.get().getTextScale();
        unit = Math.max(1, (int) Math.round(2 * scale));
        if (f == null) {
            if (!isInEditor()) {
                segs = List.of();
                return;
            }
            f = sample();
        }
        segs = build(r, f);
        double w = ICON * unit;
        for (Seg s : segs) w += s.width();
        double room = Minecraft.getInstance().getWindow().getWidth() - 2 * Hud.get().border.get();
        for (Slot spare : SPARE) {
            if (w <= room) break;
            for (int i = 1; i < segs.size(); i++) {
                if (segs.get(i).bits().getFirst().slot() != spare) continue;
                w -= segs.remove(i).width();
                break;
            }
        }
        setSize(Math.ceil(w / unit) * unit, HEIGHT * unit);
    }

    private static ServerFacts.Facts sample() {
        return new ServerFacts.Facts("Aurora Network", "play.example.com", 3, 3, System.currentTimeMillis() - 720_000L, "Paper", "26.2",
                "Velocity + BungeeCord", "Grim", "medium confidence", "channels", true, 42, true, "high confidence", "");
    }

    private static void track(ServerFacts.Facts f) {
        if (f == null && HopTracker.current() != null) return;
        if (f == null || !f.address().equals(address)) {
            KNOWN.clear();
            CHANGES.clear();
            address = f == null ? "" : f.address();
            if (f == null) return;
        }
        put(f, Slot.SERVER, f.server() > 0 ? "Server " + f.server() : "", "Moved without disconnecting");
        put(f, Slot.SOFTWARE, f.software(), confidence(f.softwareConfidence(), ""));
        put(f, Slot.VERSION, f.version(), f.versionSource().isEmpty() ? "" : "From the " + f.versionSource());
        put(f, Slot.ANTICHEAT, f.anticheat(), confidence(f.confidence(), f.source()));
        put(f, Slot.PROXY, HudText.cap(String.join(", ", HudText.proxies(f))), "");
        long now = System.currentTimeMillis();
        CHANGES.values().removeIf(c -> now - c.at() > FRESH_MS);
    }

    private static void put(ServerFacts.Facts f, Slot slot, String value, String why) {
        if (value.isEmpty()) return;
        Known old = KNOWN.put(slot, new Known(value, f.hop()));
        if (old == null || old.value().equalsIgnoreCase(value)) return;
        CHANGES.put(slot, new Change(slot, old.value(), value, why, old.hop() != f.hop(), System.currentTimeMillis()));
    }

    private static String confidence(String confidence, String source) {
        String c = confidence.equals("guess") ? "a guess" : confidence.endsWith("confidence") || HudText.level(confidence) == 0 ? confidence : confidence + " confidence";
        String s = source.isBlank() ? "" : "via " + source;
        return HudText.cap(c.isEmpty() || s.isEmpty() ? c + s : c + ", " + s);
    }

    private List<Seg> build(HudRenderer r, ServerFacts.Facts f) {
        int text = Paint.text(), sub = Paint.sub(), dim = Paint.dim();
        List<Seg> out = new ArrayList<>();

        List<Bit> name = new ArrayList<>();
        name.add(bit(r, Slot.NAME, clip(r, HudText.serverName(f), NAME_MAX * unit), text));
        boolean numbered = !f.serverLabel().isEmpty();
        if (numbered) {
            name.add(bit(r, Slot.NAME, glyph(" › ", " > "), dim));
            name.add(bit(r, Slot.SERVER, f.serverLabel(), CHANGES.containsKey(Slot.SERVER) ? Paint.yellow() : Paint.acc()));
        }
        name.add(bit(r, numbered ? Slot.SERVER : Slot.NAME, "  " + HudText.span(System.currentTimeMillis() - f.since()), dim));
        out.add(seg(name, 0));

        List<Bit> software = new ArrayList<>();
        software.add(value(r, Slot.SOFTWARE, f.software().isEmpty() ? "Unknown software" : f.software(), f.software().isEmpty() ? sub : text));
        if (!f.version().isEmpty()) software.add(value(r, Slot.VERSION, " " + f.version(), sub));
        out.add(seg(software, 0));

        String anticheat = f.named() ? f.anticheat() : f.anticheatDone() ? "No anticheat found" : "Checking anticheat";
        out.add(seg(List.of(value(r, Slot.ANTICHEAT, anticheat, f.named() ? text : sub)), f.named() ? Math.max(1, HudText.level(f.confidence())) : 0));

        String[] proxies = HudText.proxies(f);
        if (proxies.length > 0) {
            out.add(seg(List.of(value(r, Slot.PROXY, HudText.cap(proxies[0]), text),
                    bit(r, Slot.PROXY, "  " + proxies.length + (proxies.length == 1 ? " hop" : " hops"), dim)), 0));
        }

        float tps = isInEditor() ? 19.9f : TickRate.INSTANCE.getTickRate();
        out.add(seg(List.of(bit(r, Slot.TPS, String.format(Locale.ROOT, "%.1f", tps), tps >= 18f ? Paint.green() : tps >= 14f ? Paint.yellow() : Paint.red()),
                bit(r, Slot.TPS, " TPS", dim)), 0));

        int ping = ping();
        if (ping >= 0) {
            out.add(seg(List.of(bit(r, Slot.PING, String.valueOf(ping), ping < 150 ? Paint.green() : ping < 300 ? Paint.yellow() : Paint.red()),
                    bit(r, Slot.PING, " ms", dim)), 0));
        }
        return out;
    }

    private static int ping() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.player == null) return 43;
        PlayerInfo p = mc.getConnection().getPlayerInfo(mc.player.getUUID());
        return p == null ? -1 : Math.max(0, p.getLatency());
    }

    private Bit value(HudRenderer r, Slot slot, String s, int normal) {
        return bit(r, slot, s, CHANGES.containsKey(slot) ? Paint.yellow() : normal);
    }

    private Bit bit(HudRenderer r, Slot slot, String s, int argb) {
        return new Bit(slot, s, argb, r.textWidth(s, false, scale));
    }

    private Seg seg(List<Bit> bits, int level) {
        double w = 2 * PAD * unit + (level > 0 ? METER * unit : 0);
        for (Bit b : bits) w += b.width();
        return new Seg(bits, level, w);
    }

    private String clip(HudRenderer r, String s, double max) {
        if (s.length() > 64) s = s.substring(0, 64);
        if (r.textWidth(s, false, scale) <= max) return s;
        int n = s.length();
        String cut = glyph("…", "...");
        while (n > 1 && r.textWidth(s.substring(0, n) + cut, false, scale) > max) n--;
        return s.substring(0, n).stripTrailing() + cut;
    }

    private static String glyph(String vanilla, String custom) {
        return Hud.get().hasCustomFont() ? custom : vanilla;
    }

    private static double mouseX(Minecraft mc) {
        return mc.mouseHandler.getScaledXPos(mc.getWindow()) * mc.getWindow().getGuiScale();
    }

    private static double mouseY(Minecraft mc) {
        return mc.mouseHandler.getScaledYPos(mc.getWindow()) * mc.getWindow().getGuiScale();
    }

    private Slot at(double mx, double my) {
        if (segs.isEmpty() || my < y || my >= y + getHeight() || mx < x || mx >= x + getWidth()) return null;
        double cx = x + ICON * unit;
        if (mx < cx) return Slot.NAME;
        for (Seg s : segs) {
            double end = cx + s.width();
            if (mx < end) {
                double bx = cx + (PAD + (s.level() > 0 ? METER : 0)) * unit;
                Slot last = s.bits().getFirst().slot();
                for (Bit b : s.bits()) {
                    if (mx >= bx) last = b.slot();
                    bx += b.width();
                }
                return last;
            }
            cx = end;
        }
        return null;
    }

    @Override
    public void render(HudRenderer r) {
        if (segs.isEmpty()) return;
        drawnAt = Util.getMillis();
        HontunShapes.Fill g = HudSkin.fill(r);
        int u = unit, w = getWidth(), h = getHeight();
        HudSkin.bar(g, x, y, w, h, u, HudSkin.NONE);
        r.post(() -> ServerIcon.draw(r.graphics, x + 9 * u, y + 2 * u, 16 * u));

        Minecraft mc = Minecraft.getInstance();
        Slot hover = mc.gui.screen() instanceof ChatScreen && ServerFacts.now() != null ? at(mouseX(mc), mouseY(mc)) : null;
        double ty = y + (h - r.textHeight(false, scale)) / 2.0 + (Hud.get().hasCustomFont() ? 0 : u / 2.0);
        double cx = x + ICON * u;
        Change newest = null;
        double newestX = 0;
        for (int i = 0; i < segs.size(); i++) {
            Seg s = segs.get(i);
            int left = (int) Math.round(cx);
            if (i > 0) g.fill(left, y + 5 * u, left + u, y + 15 * u, line());
            double bx = cx + PAD * u;
            if (s.level() > 0) {
                meter(g, (int) Math.round(bx), y, u, s.level());
                bx += METER * u;
            }
            for (int k = 0; k < s.bits().size(); ) {
                Slot slot = s.bits().get(k).slot();
                double start = bx, width = 0;
                int e = k;
                while (e < s.bits().size() && s.bits().get(e).slot() == slot) width += s.bits().get(e++).width();
                Change c = CHANGES.get(slot);
                if (c != null) {
                    g.fill((int) start - 2 * u, y + 3 * u, (int) Math.ceil(start + width) + 2 * u, y + h - 3 * u, tint(0x50, strength(c)));
                    if (newest == null || c.at() > newest.at()) {
                        newest = c;
                        newestX = start + width / 2;
                    }
                }
                if (slot == hover) g.fill((int) start, y + h - 4 * u, (int) Math.ceil(start + width), y + h - 3 * u, Paint.acc());
                for (; k < e; k++) {
                    Bit b = s.bits().get(k);
                    text(r, b.text(), bx, ty, b.color());
                    bx += b.width();
                }
            }
            cx += s.width();
        }
        if (newest != null) bubble(r, g, newest, newestX);
    }

    private void bubble(HudRenderer r, HontunShapes.Fill g, Change c, double center) {
        int u = unit;
        String head = c.slot().label + (c.moved() ? " changed " : " updated ") + HudText.span(System.currentTimeMillis() - c.at()) + " ago";
        String before = c.before() + " ", after = " " + c.after(), arrow = glyph("→", "->");
        double wb = r.textWidth(before, false, scale), wa = r.textWidth(arrow, false, scale), wc = r.textWidth(after, false, scale);
        double text = Math.max(r.textWidth(head, false, scale), Math.max(wb + wa + wc, r.textWidth(c.why(), false, scale)));
        int w = (int) Math.ceil(text / u) * u + 14 * u, h = (c.why().isEmpty() ? 29 : 40) * u;
        int screen = Minecraft.getInstance().getWindow().getWidth(), tall = Minecraft.getInstance().getWindow().getHeight();
        int bx = Math.max(4 * u, Math.min(screen - w - 4 * u, (int) center - w / 2));
        int by = y + getHeight() + 6 * u + h > tall ? y - 6 * u - h : y + getHeight() + 6 * u;
        HudSkin.card(g, bx, by, w, h, u, 3);
        int tx = bx + 7 * u, ty = by + 5 * u;
        text(r, head, tx, ty, Paint.text());
        text(r, before, tx, ty + 11 * u, Paint.yellow());
        text(r, arrow, tx + wb, ty + 11 * u, Paint.dim());
        text(r, after, tx + wb + wa, ty + 11 * u, Paint.yellow());
        if (!c.why().isEmpty()) text(r, c.why(), tx, ty + 22 * u, Paint.dim());
    }

    private void text(HudRenderer r, String s, double tx, double ty, int argb) {
        r.text(s, tx, ty, HudSkin.argb(color, argb), !Paint.term(), scale);
    }

    private static float strength(Change c) {
        return Math.max(0f, Math.min(1f, (FRESH_MS - (System.currentTimeMillis() - c.at())) / (float) FADE_MS));
    }

    private static int tint(int alpha, float strength) {
        return HontunTheme.argb(Math.round(alpha * strength), HudSkin.fill());
    }

    private static int line() {
        return Paint.vanilla() ? 0x60FFFFFF : Paint.term() ? HudSkin.off() : HontunTheme.argb(0x90, HontunTheme.overlay1());
    }

    private static void meter(HontunShapes.Fill g, int x, int y, int u, int level) {
        int on = level > 1 ? Paint.green() : Paint.yellow(), off = HudSkin.off();
        for (int i = 0; i < 3; i++) {
            int bx = x + 3 * i * u;
            g.fill(bx, y + (8 - i) * u, bx + 2 * u, y + 12 * u, i < level ? on : off);
        }
    }
}
