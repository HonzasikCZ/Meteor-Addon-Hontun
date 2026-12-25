package cz.honzasik.hontun.gui.screen.server;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.properties.Property;
import cz.honzasik.hontun.commands.PlayerRoster;
import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.gui.widget.HontunCards;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import cz.honzasik.hontun.mixin.network.custompayload.ClientListenerConnectionAccessor;
import cz.honzasik.hontun.modules.AnticheatDetect;
import cz.honzasik.hontun.modules.ChannelFetcher;
import cz.honzasik.hontun.seed.Defenses;
import cz.honzasik.hontun.seed.SeedInfo;
import cz.honzasik.hontun.seed.SeedMemory;
import cz.honzasik.hontun.seed.SeedSolver;
import cz.honzasik.hontun.serverlog.Changes;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.serverlog.LogModel;
import cz.honzasik.hontun.utils.ActivityLog;
import cz.honzasik.hontun.utils.ChannelOrigin;
import cz.honzasik.hontun.utils.ChannelPayloads;
import cz.honzasik.hontun.utils.MCUtil;
import cz.honzasik.hontun.utils.ChannelPlugins;
import cz.honzasik.hontun.utils.ChannelReader;
import cz.honzasik.hontun.utils.ChatWatch;
import cz.honzasik.hontun.utils.CookieObserver;
import cz.honzasik.hontun.utils.HontunTheme;
import cz.honzasik.hontun.utils.NetworkServers;
import cz.honzasik.hontun.utils.OtherNamespaces;
import cz.honzasik.hontun.utils.Oversize;
import cz.honzasik.hontun.utils.PluginClues;
import cz.honzasik.hontun.utils.PluginFinds;
import cz.honzasik.hontun.utils.PluginNames;
import cz.honzasik.hontun.utils.ProxySigns;
import cz.honzasik.hontun.utils.RealVersion;
import cz.honzasik.hontun.utils.PackScan;
import cz.honzasik.hontun.utils.PackWords;
import cz.honzasik.hontun.utils.ResourcePackInfo;
import cz.honzasik.hontun.utils.ServerQuery;
import cz.honzasik.hontun.utils.ServerSoftware;
import cz.honzasik.hontun.utils.TrafficMeter;
import cz.honzasik.hontun.utils.VersionKeeper;
import cz.honzasik.hontun.utils.Coordspoof;
import cz.honzasik.hontun.utils.VoiceRoster;
import cz.honzasik.hontun.utils.WorldIds;
import cz.honzasik.hontun.utils.WorldInfo;
import cz.honzasik.hontun.utils.WorldNames;
import meteordevelopment.meteorclient.utils.world.TickRate;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;

import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ServerPages {
    private static final Set<String> ANTICHEAT = Set.of(
        "nocheatplus", "negativity", "warden", "horizon", "vulcan", "abc", "spartan", "kauri", "anticheatreloaded",
        "anticheataddition", "witherac", "godseye", "matrix", "wraith", "antixrayheuristics", "grimac", "grim", "themis", "foxaddition",
        "guardianac", "ggintegrity", "lightanticheat", "polar", "intave", "mx", "sparky", "polarloader", "fairplay", "cultac",
        "angleguard", "totemguard", "realac", "karhu", "karhuac", "karhuapi", "karhuloader", "verus", "verusapi", "grizzly", "kratos",
        "kratosbedrockcontrol", "baritoneremover", "aac", "aac5");
    private static final Set<String> ANTIEXPLOIT = Set.of(
        "illegalstack", "exploitsx", "anarchyexploitfixes", "exploitfixer", "coffeeprotect", "lpx", "antispoof",
        "antihealthindicator", "sonar", "foxgate", "foxgateplus");
    private static final Set<String> ANTIXRAY = Set.of(
        "orebfuscator", "raytraced-entity-culling", "raytraced-antixray", "raytraced-tile-culling", "nemesis",
        "nemesishideentity", "nemesishidestructures", "nemesisantifreecam");
    private static final Set<String> HIDERS = Set.of(
        "pl-hide-pro", "plhidepro", "commandwhitelist", "pl-hide", "proantitab", "commandblocker", "noplugins",
        "advancedplhide", "easycommandblocker", "hideplugins", "tabcompletefilter", "commandhider", "commanddefender",
        "commandblockerpro", "sunshinecommandguard", "antipluginlookup");
    private static final String[] CATEGORIES = {"Anticheat", "Anti-xray", "Anti-exploit", "Plugin hider", "Other"};
    private static final Pattern PACK = Pattern.compile("^(\\S+) \\((.+)\\)$");
    private static final Pattern PERM = Pattern.compile("^(\\S+) \\((.+)\\)$");
    private static final Pattern CMD = Pattern.compile("\\(([^\\s()]+) command\\)");
    private static final Pattern SURE = Pattern.compile("pings (\\d+)-");
    private static final Pattern PROXY_WORD = Pattern.compile("\\bproxy\\b");
    private static final int[][] BAND_CELLS = {{170, 126, 126, 148}, {184, 130, 136, 140}, {179, 120, 129, 0},
            {230, 170, 170, 170}, {204, 168, 170, 170}, {236, 180, 190, 200}};

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH);
    private static final DateTimeFormatter DAY_YEAR = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss", Locale.ENGLISH);

    private ServerPages() {}

    static String day(long at) {
        LocalDate d = LocalDate.ofInstant(Instant.ofEpochMilli(at), ZoneId.systemDefault()), now = LocalDate.now();
        if (d.equals(now)) return "today";
        return d.format(d.getYear() == now.getYear() ? DAY : DAY_YEAR);
    }

    static String clock(long at) {
        return CLOCK.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()));
    }

    static Doc build(ServerInfoScreen s, int w) {
        Doc d = new Doc();
        counts(s);
        switch (s.page) {
            case OVERVIEW -> overview(s, d, w);
            case SOFTWARE -> software(s, d, w);
            case ANTICHEAT -> anticheat(d, w);
            case VERSION -> version(d, w);
            case PLUGINS -> plugins(d, w);
            case PLAYERS -> players(s, d, w);
            case WORLD -> world(s, d, w);
            case SEED -> seed(s, d, w);
            case CONNECTION -> connection(s, d, w);
            case CHANNELS -> channels(s, d, w);
            case COOKIES -> cookies(s, d, w);
            case TRAFFIC -> LivePages.traffic(s, d, w);
            case ACTIVITY -> LivePages.activity(s, d, w);
        }
        return d;
    }

    private static Minecraft mc() { return Minecraft.getInstance(); }

    private static ServerSoftware.Result softwareResult() {
        try { return ServerSoftware.detect(); } catch (Throwable t) { return null; }
    }

    private static AnticheatDetect.Verdict verdict() {
        try { return AnticheatDetect.COLLECTOR.evaluate(AnticheatDetect.address()); } catch (Throwable t) { return null; }
    }

    private static RealVersion.Report report() {
        try { return RealVersion.explain(ServerSoftware.realVersionSnapshot()); } catch (Throwable t) { return null; }
    }

    static List<PlayerInfo> tab() {
        ClientPacketListener c = mc().getConnection();
        if (c == null) return List.of();
        List<PlayerInfo> list = new ArrayList<>(c.getListedOnlinePlayers());
        list.sort(Comparator.comparingInt((PlayerInfo p) -> -p.getTabListOrder())
                .thenComparing(p -> p.getTeam() != null ? p.getTeam().getName() : "")
                .thenComparing(p -> p.getProfile().name(), String.CASE_INSENSITIVE_ORDER));
        return list;
    }

    static List<String> channelNames() {
        List<String> list = new ArrayList<>(ChannelFetcher.names());
        list.sort(String::compareTo);
        return list;
    }

    private static void counts(ServerInfoScreen s) {
        ServerSoftware.Result r = softwareResult();
        if (r != null && r.evidence() != null) s.counts.put(ServerInfoScreen.Page.SOFTWARE, String.valueOf(r.evidence().size()));
        int found = PluginFinds.count();
        if (PluginScanner.INSTANCE.scanned() || found > 0) s.counts.put(ServerInfoScreen.Page.PLUGINS, String.valueOf(found));
        int ch = channelNames().size();
        if (ch > 0) s.counts.put(ServerInfoScreen.Page.CHANNELS, String.valueOf(ch));
        int ck = CookieObserver.list().size();
        if (ck > 0) s.counts.put(ServerInfoScreen.Page.COOKIES, String.valueOf(ck));
        if (TrafficMeter.measuring()) s.counts.put(ServerInfoScreen.Page.TRAFFIC, LivePages.speed(TrafficMeter.bytesPerSecond()));
        int events = ActivityLog.size();
        if (events > 0) s.counts.put(ServerInfoScreen.Page.ACTIVITY, String.valueOf(events));
        if (Defenses.protection().tone() == Defenses.Tone.BAD) s.counts.put(ServerInfoScreen.Page.SEED, "!");
        Changes.Since since = Changes.current();
        if (since != null) s.changed.putAll(ChangeText.pages(since.changes()));
    }

    static String kind(String name) {
        String c = category(name);
        return c.equals(CATEGORIES[4]) ? "" : c.toLowerCase(Locale.ROOT);
    }

    static String category(String name) {
        String low = name.toLowerCase(Locale.ROOT);
        if (HIDERS.contains(low) || low.contains("pluginhid") || low.startsWith("plhide")) return CATEGORIES[3];
        if (ANTIEXPLOIT.contains(low) || low.contains("exploit")) return CATEGORIES[2];
        if (ANTIXRAY.contains(low)) return CATEGORIES[1];
        if (ANTICHEAT.contains(low) || low.contains("anticheat")) return CATEGORIES[0];
        return CATEGORIES[4];
    }

    static int t6(int sm, int m2, int m1, int hv, int va, int te) {
        if (Paint.term()) return te;
        if (HontunTheme.smog()) return sm;
        if (Paint.vanilla()) return va;
        if (HontunTheme.hvanilla()) return hv;
        return HontunTheme.modern2() ? m2 : m1;
    }

    static int sx(int v, int w) {
        return Math.round(v * w / (float) Paint.iwRef());
    }

    static int titleTop() { return t6(3, 14, 14, 16, 16, 12); }

    static int blockTop() { return t6(24, 34, 32, 40, 40, 30); }

    static int emptyTop() { return t6(24, 34, 32, 36, 40, 30); }

    static Doc.Line head(String title) {
        Doc.Line l = new Doc.Line(10);
        int x = 0, color = Paint.text();
        Component c;
        if (Paint.term()) {
            c = Paint.c("[" + title.trim().toLowerCase(Locale.ROOT).replace(' ', '-') + "]");
            color = Paint.acc();
        } else if (HontunTheme.smog()) {
            c = Paint.lg(title);
        } else {
            c = Paint.c(title);
        }
        if (HontunTheme.modern1()) {
            l.tick = true;
            x = 5;
        }
        Doc.Span s = new Doc.Span(x, c, color, Doc.TEXT);
        l.add(s);
        return l.at(x + s.width() + 6);
    }

    static Doc.Line head(String title, String sub) {
        Doc.Line l = head(title);
        if (sub != null && !sub.isEmpty()) sum(l, sub, Paint.dim(), 0);
        return l;
    }

    static Doc.Line title(Doc d, String title) {
        d.add(new Doc.Gap(titleTop() - 1));
        Doc.Line l = head(title);
        d.add(l);
        return l;
    }

    static Doc.Line sum(Doc.Line l, String s, int color, int max) {
        Doc.Span sp = new Doc.Span(l.cur, HontunTheme.smog() ? Paint.sm(s) : Paint.c(s), color, Doc.TEXT);
        if (max != 0) sp.max(Math.max(20, max));
        l.add(sp);
        return l.sp(sp.width());
    }

    static void gapTo(Doc d, int y) {
        int at = 0;
        for (Doc.Item it : d.full) at += it.h;
        if (y > at) d.add(new Doc.Gap(y - at));
    }

    static int kvGap() { return Paint.term() ? 6 : 5; }

    static int kw(ServerInfoScreen.Page p) {
        return switch (p) {
            case WORLD -> t6(130, 140, 120, 124, 128, 132);
            case ANTICHEAT -> t6(120, 104, 96, 110, 112, 96);
            case CONNECTION -> t6(120, 110, 120, 96, 112, 96);
            case PLAYERS -> t6(120, 150, 120, 96, 128, 120);
            default -> t6(120, 110, 120, 96, 104, 120);
        };
    }

    static boolean rowRules() {
        return HontunTheme.smog() || HontunTheme.modern2() || HontunTheme.modern1();
    }

    static Doc.Line kvRow(String key, int kw, boolean ruleTop) {
        Doc.Line l = new Doc.Line(20).text(0, key, Paint.dim(), kw - 4);
        l.ruleTop = ruleTop && rowRules();
        return l.at(kw);
    }

    static void edge(Doc d, Doc.Line first, Doc.Line last) {
        if (first == null || last == null) return;
        if (rowRules()) {
            first.ruleTop = true;
            last.ruleBottom = true;
            return;
        }
        int a = d.full.indexOf(first), b = d.full.indexOf(last);
        if (a < 0 || b < a) return;
        int h = Paint.term() ? 1 : 2;
        d.full.add(b + 1, new Doc.Sep(h, 0, Paint.vanilla() ? Doc.RULE_F : Doc.RULE));
        d.full.add(a, new Doc.Sep(h, 0, Doc.RULE));
    }

    static Doc.Note note(Doc d, String text) {
        d.add(new Doc.Gap(HontunTheme.smog() ? 8 : 10));
        Doc.Note n = Doc.note(text);
        d.add(n);
        return n;
    }

    static int btnW(String label) {
        int w = Paint.w(Paint.c(label));
        if (Paint.term()) return w + 6 * TerminalWidgets.cw();
        return w + t6(20, 36, 20, 14, 16, 0);
    }

    static int btnGap() { return t6(8, 8, 6, 6, 4, 6); }

    private static Doc.Well panel() {
        Doc.Well w = new Doc.Well();
        w.style = Doc.PANEL;
        if (Paint.vanilla()) w.inner.add(new Doc.Gap(3));
        return w;
    }

    private static Doc.Well close(Doc.Well w) {
        if (Paint.vanilla()) w.inner.add(new Doc.Gap(3));
        return w;
    }

    static int level(String c) {
        if (c == null) return 0;
        String l = c.toLowerCase(Locale.ROOT);
        return l.contains("high") ? 3 : l.contains("medium") ? 2 : l.contains("low") ? 1 : 0;
    }

    static String conf(String c) {
        if (c == null || c.isBlank()) return "";
        String s = c.toLowerCase(Locale.ROOT).endsWith("confidence") ? c : c + " confidence";
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    static String or(String v, String fallback) {
        return v == null || v.isBlank() ? fallback : v;
    }

    static String cap(String s) {
        if (s == null || s.isBlank()) return "";
        String t = s.strip();
        return Character.toUpperCase(t.charAt(0)) + t.substring(1);
    }

    private static int heroPad() { return t6(12, 12, 11, 0, 0, 0); }

    private static int heroRowTop() { return t6(48, 49, 48, 55, 55, 42); }

    private static int heroBase() { return t6(52, 54, 58, 72, 72, 48); }

    private static String fitBig(String s, int max) {
        if (s.length() <= max && Paint.bigWidth(Paint.c(s)) <= max) return s;
        String t = s.length() > max ? s.substring(0, max) : s;
        while (t.length() > 1 && Paint.bigWidth(Paint.c(t + "…")) > max) t = t.substring(0, t.length() - 1);
        return t.stripTrailing() + "…";
    }

    static Doc.Box hero(Doc d, int w, int h, String label, String value, String suffix, String pill, int tone, int icon, String conf, String plain) {
        boolean term = Paint.term(), smog = HontunTheme.smog();
        int top = t6(0, 8, 12, 0, 0, 0), bp = heroPad(), right = w - bp;
        Doc.Box box = new Doc.Box(h);
        if (smog || HontunTheme.modern2() || HontunTheme.modern1()) {
            box.style = Doc.BAND;
        } else {
            box.bleed = true;
            box.ruleBottom = true;
        }
        Doc.Line l = new Doc.Line(Math.min(h, heroRowTop()));
        if (smog) l.small(bp, label, Paint.dim());
        else l.text(bp, label, Paint.dim());
        l.last().dy(t6(10, 9, 10, 16, 16, 12));
        int lv = level(conf);
        String ct = lv > 0 ? conf(conf) : conf != null && !conf.isBlank() ? cap(conf) : cap(plain);
        int left = right;
        if (!ct.isEmpty()) {
            left -= Paint.w(Paint.c(ct));
            l.text(left, ct, Paint.sub()).last().dy(t6(27, 28, 27, 34, 33, 26));
            if (lv > 0) {
                left -= Paint.meterLGap() + Paint.meterLW();
                l.meterL(left, lv).last().dy(t6(27, 29, 28, 35, 33, 26));
            }
        }
        int vy = t6(22, 25, 22, 31, 29, 26), gap = t6(8, 8, 8, 8, 8, 12);
        int pw = pill != null && !pill.isBlank() ? Paint.pillWidth(Paint.c(pill), tone, icon) : 0;
        int sw = suffix != null ? 4 + Paint.w(Paint.c(suffix)) : 0;
        String v = fitBig(value, Math.max(40, left - 12 - bp - sw - (pw > 0 ? gap + pw : 0)));
        if (term) l.text(bp, v, Paint.text());
        else l.big(bp, v, Paint.text());
        l.last().dy(vy);
        if (!v.equals(value)) l.last().tip(List.of(Paint.c(value + (suffix != null ? " " + suffix : ""))));
        int x = bp + Paint.bigWidth(Paint.c(v));
        if (suffix != null) {
            l.text(x + 4, suffix, Paint.sub()).last().dy(term ? vy : vy + 7);
            x += sw;
        }
        if (pw > 0) l.pill(x + gap, pill, tone, icon).last().dy(t6(27, 29, 27, 35, 33, 26));
        box.put(l, 0, 0, w);
        if (top > 0) d.add(new Doc.Gap(top));
        d.add(box);
        d.add(new Doc.Gap(t6(14, 14, 14, 16, 16, 14) - 1));
        return box;
    }

    static Doc.Line heroRow(Doc.Box box, int i, int w) {
        int bp = heroPad();
        Doc.Line l = new Doc.Line(8);
        box.put(l, bp, heroRowTop() + 16 * i, w - 2 * bp);
        return l.at(0);
    }

    private static String account(UUID id) {
        if (id == null) return "Unknown";
        if (id.getMostSignificantBits() == 0) return "Bedrock";
        return id.version() == 4 ? "Premium" : id.version() == 3 ? "Cracked" : "Unknown";
    }

    private static String shortUuid(UUID id) {
        String u = id.toString();
        return u.startsWith("00000000-0000-0000-") ? "…" + u.substring(u.length() - 8) : u.substring(0, 8) + "…";
    }

    private static int avgPing(List<PlayerInfo> list) {
        if (list.isEmpty()) return 0;
        long sum = 0;
        for (PlayerInfo p : list) sum += p.getLatency();
        return (int) (sum / list.size());
    }

    private static String fmtTps() {
        try { return String.format(Locale.ROOT, "%.2f TPS", TickRate.INSTANCE.getTickRate()); } catch (Throwable t) { return null; }
    }

    private static String connectedTo() {
        try {
            ClientPacketListener c = mc().getConnection();
            if (c == null) return null;
            SocketAddress a = ((ClientListenerConnectionAccessor) (Object) c).hontun$getConnection().getRemoteAddress();
            if (a instanceof InetSocketAddress isa) {
                String host = isa.getAddress() != null ? isa.getAddress().getHostAddress() : isa.getHostString();
                return host + ":" + isa.getPort();
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private record Why(String a, int ca, String b, int cb) {}

    private record Cell(String label, String value, String suffix, String conf, String q, boolean warn,
                        List<Why> why, String reason, String link, ServerInfoScreen.Page page) {}

    private static Doc.Line top(Doc.Line l) {
        for (Doc.Span sp : l.spans) if (sp.dy == Integer.MIN_VALUE) sp.dy = 0;
        return l;
    }

    private static Component sm(String s) {
        return HontunTheme.smog() ? Paint.sm(s) : Paint.c(s);
    }

    private static Doc.Line seg(Doc.Line l, String s, int color, int max) {
        Doc.Span sp = new Doc.Span(l.cur, sm(s), color, Doc.TEXT).max(Math.max(1, max - l.cur));
        l.add(sp);
        return l.sp(sp.width());
    }

    private static Doc.Line linkT(Doc.Line l, String s, Runnable a) {
        l.link(l.cur, s, a);
        return l.sp(l.last().width());
    }

    private static int height(List<Doc.Item> items) {
        int h = 0;
        for (Doc.Item it : items) h += it.h;
        return h;
    }

    static String plural(int n, String one, String many) {
        return n + " " + (n == 1 ? one : many);
    }

    private static List<String> wrap(String s, int max) {
        List<String> out = new ArrayList<>();
        String cur = "";
        for (String word : s.strip().split("\\s+")) {
            String t = cur.isEmpty() ? word : cur + " " + word;
            if (!cur.isEmpty() && Paint.w(Paint.c(t)) > max) {
                out.add(cur);
                cur = word;
            } else {
                cur = t;
            }
        }
        if (!cur.isEmpty()) out.add(cur);
        return out;
    }

    private static Component clipRaw(Component c, int max) {
        Font f = Paint.font();
        if (max <= 0 || f.width(c) <= max) return c;
        FormattedText cut = f.substrByWidth(c, Math.max(0, max - f.width("…")));
        MutableComponent out = Component.empty();
        Style[] last = {Style.EMPTY};
        cut.visit((st, str) -> {
            out.append(Component.literal(str).withStyle(st));
            last[0] = st;
            return Optional.empty();
        }, Style.EMPTY);
        return out.append(Component.literal("…").withStyle(last[0]));
    }

    private static boolean rewrites(ServerSoftware.Result r, String proxy) {
        if (r == null || r.evidence() == null) return false;
        for (ServerSoftware.Evidence e : r.evidence()) {
            String dt = e.detail();
            if ("brand".equals(e.signal()) && dt != null && dt.contains("rewrite") && dt.contains(proxy)) return true;
        }
        return false;
    }

    private static void overview(ServerInfoScreen s, Doc d, int w) {
        int by = t6(0, 8, 12, 0, 0, 0);
        if (by > 0) d.add(new Doc.Gap(by));
        OverviewExtras.since(s, d, w);
        d.add(band(s, w));
        d.add(new Doc.Gap(t6(14, 14, 14, 16, 16, 16) - 1));
        lower(s, d, w);
        OverviewExtras.missing(s, d, w, softwareResult(), verdict(), report());
        OverviewExtras.you(s, d, w);
    }

    private static Doc.Box band(ServerInfoScreen s, int w) {
        ServerSoftware.Result r = softwareResult();
        AnticheatDetect.Verdict v = verdict();
        RealVersion.Report rep = report();
        boolean smog = HontunTheme.smog(), boxed = smog || HontunTheme.modern2() || HontunTheme.modern1();
        int bh = t6(108, 114, 114, 126, 126, 122), in = t6(12, 12, 11, 14, 16, 12);
        int[] mock = BAND_CELLS[t6(0, 1, 2, 3, 4, 5)];
        int pad = boxed ? 0 : Paint.pad(), ref = Paint.iwRef() + 2 * pad, tot = w + 2 * pad;
        int[] b = new int[5];
        for (int i = 0, cum = 0; i < 4; cum += mock[i++]) b[i] = Math.round(cum * tot / (float) ref) - pad;
        b[4] = tot - pad;
        int ly = t6(12, 10, 10, 16, 16, 14), vy = t6(24, 26, 22, 31, 29, 30), qy = t6(48, 50, 46, 57, 55, 46);
        int wy = t6(63, 64, 60, 73, 71, 62), wp = t6(10, 12, 12, 12, 11, 12), ky = bh - t6(21, 22, 23, 26, 26, 24);

        List<Why> sw = new ArrayList<>();
        if (r != null && r.family() != null && r.family() != ServerSoftware.Family.UNKNOWN) {
            sw.add(new Why(cap(r.family().label) + " structure", Paint.dim(), null, 0));
        }
        String cmd = null;
        if (r != null && r.notes() != null) {
            for (ServerSoftware.Note n : r.notes()) {
                Matcher m = n.text() != null ? CMD.matcher(n.text()) : null;
                if (m != null && m.find()) {
                    cmd = m.group(1);
                    break;
                }
            }
        }
        if (cmd != null) sw.add(new Why("Confirmed by ", Paint.dim(), cmd, Paint.sub()));

        String proxy = r != null && r.proxy() != null && !r.proxy().isBlank() ? r.proxy().strip() : null;
        String[] hops = proxy != null ? proxy.split(" \\+ ") : new String[0];
        List<Why> pw = new ArrayList<>();
        if (hops.length > 1) pw.add(new Why("Then " + String.join(", ", List.of(hops).subList(1, hops.length)), Paint.dim(), null, 0));
        else if (hops.length == 1 && rewrites(r, hops[0])) pw.add(new Why("Rewrites the brand", Paint.dim(), null, 0));
        ProxySigns.Info behind = r != null ? r.proxyInfo() : null;
        boolean guessed = behind != null && hops.length > 0 && !behind.sure();
        if (behind != null && behind.kept()) pw.add(new Why("Known since ", Paint.dim(), behind.sinceLabel(), Paint.sub()));

        RealVersion.Result rr = rep != null ? rep.result() : null;
        String vv, vs = null, vq;
        boolean warn = false;
        List<Why> vw = new ArrayList<>();
        if (rr != null) {
            String range = or(rr.range(), "unknown").strip();
            if (range.endsWith(" or newer") && range.length() > 9) {
                vv = range.substring(0, range.length() - 9);
                vs = "or newer";
            } else {
                vv = cap(range);
            }
            boolean hidden = rr.text() != null && rr.text().contains("(hidden by ");
            vq = rr.method() != null && !rr.method().isBlank() ? "From the " + rr.method() : hidden ? "Hidden by the translation" : OverviewExtras.versionHint(rep);
            warn = rep.disagree() != null && !rep.disagree().isBlank();
            if (rep.through() != null && !rep.through().isBlank()) {
                vw.add(new Why("Joined through", Paint.dim(), null, 0));
                vw.add(new Why(rep.through(), Paint.dim(), null, 0));
            }
        } else {
            boolean known = VersionKeeper.version != null && !"unknown".equals(VersionKeeper.version);
            vv = known ? VersionKeeper.version : "Unknown";
            vq = known ? "From the core pack" : OverviewExtras.versionHint(rep);
        }

        String an = v == null ? "Unknown" : !OverviewExtras.finished(v) && (v.name() == null || v.name().isBlank()) ? "Checking…" : or(v.name(), "None found");
        boolean named = v != null && v.name() != null && !v.name().isBlank() && !"Unknown".equals(v.name());
        String reason = v != null && !named && v.reason() != null && !v.reason().isBlank() ? v.reason() : null;
        List<Why> aw = new ArrayList<>();
        if (v != null && reason == null) {
            if (v.source() != null && !v.source().isBlank()) aw.add(new Why("Detected via " + v.source(), Paint.dim(), null, 0));
            AnticheatDetect.Verdict al = v.also();
            if (al != null && al.name() != null && !al.name().isBlank()) aw.add(new Why("Also ", Paint.dim(), al.name(), Paint.sub()));
        }

        Cell[] cells = {
            new Cell("Software", r != null ? or(r.software(), "Unknown") : "Unknown", null, r != null ? r.confidence() : null, null, false,
                    sw, null, "Software details", ServerInfoScreen.Page.SOFTWARE),
            new Cell("Proxy", r == null ? "Unknown" : hops.length > 0 ? cap(hops[0]) : "None", null, null,
                    guessed ? "Probably, the brand is hidden" : hops.length > 0 ? "At least " + plural(hops.length, "hop", "hops") : "Not detected", false,
                    pw, null, "Connection details", ServerInfoScreen.Page.CONNECTION),
            new Cell("Real version", vv, vs, null, vq, warn, vw, null, "Version details", ServerInfoScreen.Page.VERSION),
            new Cell("Anticheat", an, null, reason == null && v != null ? v.confidence() : null,
                    OverviewExtras.watching(v) >= 0L ? OverviewExtras.seconds(OverviewExtras.watching(v)) : null, false,
                    aw, reason, "Anticheat details", ServerInfoScreen.Page.ANTICHEAT)
        };

        Doc.Box box = new Doc.Box(bh);
        if (boxed) {
            box.style = Doc.BAND;
        } else {
            box.bleed = true;
            box.ruleBottom = true;
        }
        box.vr = new int[]{b[1], b[2], b[3]};
        box.vrTop = t6(14, 10, 10, 16, 16, 14);
        box.vrH = t6(bh - 28, bh - 20, bh - 22, 94, 94, 94);
        for (int i = 0; i < 4; i++) {
            Cell c = cells[i];
            int tx = b[i] + in, cw = Math.max(20, b[i + 1] - b[i] - 2 * in);
            Doc.Line lab = new Doc.Line(10);
            if (smog) lab.small(0, c.label(), Paint.dim());
            else lab.text(0, c.label(), Paint.dim());
            if (i == 0 && r != null && r.nameOrigin() != null) origin(lab, r.nameOrigin(), cw);
            box.put(top(lab), tx, ly, cw);
            box.put(bandValue(c.value(), c.suffix(), cw), tx, vy, cw);
            if (c.reason() != null) {
                int rp = t6(11, 12, 12, 12, 11, 11), max = Math.max(1, (ky - qy - 1) / rp);
                String full = cap(c.reason());
                List<String> lines = wrap(full, cw);
                for (int j = 0; j < Math.min(max, lines.size()); j++) {
                    boolean end = j == max - 1 && lines.size() > max;
                    Doc.Line rl = new Doc.Line(rp).text(0, end ? String.join(" ", lines.subList(j, lines.size())) : lines.get(j), Paint.dim(), cw);
                    if (end) rl.last().tip(List.of(Paint.c(full)));
                    box.put(top(rl), tx, qy + j * rp, cw);
                }
            } else {
                Doc.Line q = quality(c, cw);
                if (q != null) box.put(q, tx, qy, cw);
            }
            for (int j = 0; j < Math.min(2, c.why().size()); j++) {
                Why y = c.why().get(j);
                Doc.Line wl = new Doc.Line(wp).at(0);
                seg(wl, y.a(), y.ca(), cw);
                if (y.b() != null && wl.cur < cw - 4) seg(wl, y.b(), y.cb(), cw);
                box.put(top(wl), tx, wy + j * wp, cw);
            }
            ServerInfoScreen.Page target = c.page();
            box.put(top(new Doc.Line(10).link(0, c.link(), () -> s.setPage(target))), tx, ky, cw);
        }
        return box;
    }

    private static void origin(Doc.Line l, ServerSoftware.Origin o, int right) {
        boolean cfg = o == ServerSoftware.Origin.CONFIG;
        int ic = cfg ? Paint.CONFIG : Paint.BUILTIN, iw = Paint.iconW(ic), gap = iw > 0 ? t6(3, 3, 3, 3, 4, 6) : 0;
        Component t = sm(cfg ? "config" : "built-in");
        int x = right - Paint.w(t) - gap - iw;
        if (iw > 0) l.icon(x, ic, Paint.dim());
        l.add(new Doc.Span(x + iw + gap, t, Paint.dim(), Doc.TEXT));
    }

    static Doc.Line bandValue(String value, String suffix, int cw) {
        boolean term = Paint.term();
        Component vc = Paint.c(value);
        int sg = term ? 6 : 4, sw = suffix != null ? sg + Paint.w(Paint.c(suffix)) : 0;
        Doc.Line l = new Doc.Line(term ? 10 : 18);
        if (!term && Paint.bigWidth(vc) + sw <= cw) {
            l.big(0, value, Paint.text()).last().dy(0);
            if (suffix != null) l.text(Paint.bigWidth(vc) + sg, suffix, Paint.sub()).last().dy(7);
            return l;
        }
        int ty = term ? 0 : 5;
        l.text(0, value, Paint.text(), Math.max(20, cw - sw)).last().dy(ty);
        if (suffix != null) l.text(l.last().width() + sg, suffix, Paint.sub()).last().dy(ty);
        return l;
    }

    private static Doc.Line quality(Cell c, int cw) {
        boolean hasConf = c.conf() != null && !c.conf().isBlank();
        int lv = level(c.conf());
        String text = hasConf ? lv > 0 ? conf(c.conf()) : cap(c.conf()) : c.q();
        if (text == null || text.isEmpty()) return null;
        Doc.Line q = new Doc.Line(10).at(0);
        if (lv > 0) q.m(lv).sp(Paint.meterGap());
        int wi = c.warn() ? Paint.iconW(Paint.WARN) : 0;
        q.t(text, Paint.sub(), Math.max(20, cw - q.cur - (wi > 0 ? wi + 4 : 0)));
        if (wi > 0) q.sp(4).i(Paint.WARN, Paint.yellow());
        return top(q);
    }

    private static void lower(ServerInfoScreen s, Doc d, int w) {
        boolean smog = HontunTheme.smog(), term = Paint.term();
        int col = sx(t6(290, 352, 320, 384, 392, 542) - Paint.pad(), w);
        int lw = col - t6(16, 16, 16, 16, 16, 12), rx = col + t6(14, 14, 14, 14, 16, 12);
        d.colRule = col;
        d.lw = lw;
        d.rx = rx;
        List<Doc.Item> left = d.left;

        PluginScanner ps = PluginScanner.INSTANCE;
        Doc.Line ph = head("Plugins");
        left.add(ph);
        int end;
        List<String> finds = PluginFinds.plugins();
        if (ps.running() || !ps.scanned() && finds.isEmpty()) {
            left.add(new Doc.Gap(t6(13, 11, 11, 11, 11, 9)));
            Doc.Line a = new Doc.Line(t6(16, 16, 16, 20, 20, 16));
            if (ps.running()) {
                a.text(0, "Scanning…", Paint.dim());
            } else {
                String scan = "Scan plugins";
                a.link(0, scan, () -> ps.runAll());
                a.text(Paint.w(Paint.c(scan)) + 8, "Not scanned yet", Paint.dim());
            }
            left.add(a);
            end = height(left);
        } else {
            List<String> names = new ArrayList<>(finds);
            names.sort(String.CASE_INSENSITIVE_ORDER);
            int flagged = 0, ac = 0;
            for (String p : names) {
                String cat = category(p);
                if (!cat.equals(CATEGORIES[4])) flagged++;
                if (cat.equals(CATEGORIES[0]) || cat.equals(CATEGORIES[1]) || cat.equals(CATEGORIES[2])) ac++;
            }
            String summary = !smog ? names.size() + " found, " + flagged + " anticheat, anti-exploit or hider"
                    : names.isEmpty() ? "None found" : names.size() + " found" + (ac > 0 ? ", " + ac + " anticheat or exploit" : "");
            if (!ps.scanned()) summary = names.size() + " found without a scan";
            String details = ps.scanned() ? "Scan details" : "Scan plugins";
            int dw = Paint.w(Paint.c(details));
            sum(ph, summary, Paint.dim(), lw - dw - 8 - ph.cur);
            ph.link(lw - dw, details, ps.scanned() ? () -> s.setPage(ServerInfoScreen.Page.PLUGINS) : () -> ps.runAll());
            end = names.isEmpty() ? height(left) : grid(left, names, lw, w) - t6(2, 2, 3, 2, 3, 3);
        }
        int hy = end + t6(14, 12, 12, 14, 13, 14), py = hy + t6(14, 12, 12, 16, 15, 14), now = height(left);
        left.add(new Doc.Sep(py - 1 - now, hy - now, smog ? Doc.FADE : Doc.RULE));

        List<PlayerInfo> tab = tab();
        Doc.Line th = head("Players");
        String all = "All players";
        int alw = Paint.w(Paint.c(all));
        sum(th, tab.isEmpty() ? "Nobody in the tab list" : tab.size() + " in the tab list", Paint.dim(), lw - alw - 8 - th.cur);
        th.link(lw - alw, all, () -> s.setPage(ServerInfoScreen.Page.PLAYERS));
        left.add(th);
        if (!tab.isEmpty()) {
            left.add(new Doc.Gap(t6(13, 11, 11, 12, 12, 13)));
            int pitch = t6(14, 14, 14, 14, 16, 16), lastH = t6(9, 10, 9, 10, 9, 9);
            int px = sx(t6(170, 142, 140, 230, 204, 236), w), nameMax = px - t6(6, 8, 6, 6, 6, 12) - 9;
            int n = Math.min(5, tab.size());
            boolean more = tab.size() > n;
            for (int i = 0; i < n; i++) {
                PlayerInfo p = tab.get(i);
                Doc.Line row = new Doc.Line(i == n - 1 && !more ? lastH : pitch).face(0, p.getSkin());
                Component full = name(p), shown = clipRaw(full, nameMax);
                Doc.Span ns = new Doc.Span(9, shown, Paint.text(), Doc.RAW);
                if (shown != full) ns.tip(List.of(full));
                row.add(ns);
                row.about(Doc.Subject.player(p.getProfile().name(), p.getProfile().id()));
                row.pill(px, account(p.getProfile().id()), Paint.sub());
                String gm = gamemode(p);
                if (!gm.isEmpty()) row.text(px + row.last().width() + t6(6, 6, 6, 6, 6, 12), gm, Paint.sub());
                left.add(top(row));
            }
            if (more) left.add(top(new Doc.Line(lastH).link(9, (tab.size() - n) + " more", () -> s.setPage(ServerInfoScreen.Page.PLAYERS))));
        }

        int kx = t6(56, 56, 52, 56, 56, 60), rp = term ? 14 : 12, vm = Math.max(20, w - rx - kx);
        List<Doc.Line> you = new ArrayList<>();
        Doc.Line yl = grow(you, "You", rp, kx);
        Matcher pm = PERM.matcher(ServerInfoScreen.perms == null ? "" : ServerInfoScreen.perms.strip());
        if (pm.matches()) {
            int lv = -1;
            try { lv = Integer.parseInt(pm.group(1)); } catch (NumberFormatException ignored) {}
            yl.t("Permission level " + pm.group(1), Paint.sub()).t(" (", Paint.sub());
            int close = Paint.w(Paint.c(")"));
            yl.t(pm.group(2), lv >= 2 ? Paint.acc() : Paint.sub(), Math.max(20, kx + vm - yl.cur - close)).t(")", Paint.sub());
        } else {
            yl.t("Unknown", Paint.sub());
        }

        List<Doc.Line> world = new ArrayList<>();
        var lvl = mc().level;
        String dim = or(WorldInfo.dimension, lvl != null ? lvl.dimension().identifier().toString() : null);
        if (dim != null) grow(world, "World", rp, kx).t(dim, Paint.sub(), vm);
        if (lvl != null) {
            grow(world, "World", rp, kx).t(lvl.getDifficulty().getDisplayName().getString() + ", day " + lvl.getOverworldClockTime() / 24000L, Paint.sub(), vm);
        }
        String tps = fmtTps();
        if (tps != null) grow(world, "World", rp, kx).t(tps, Paint.sub(), vm);

        List<Doc.Line> net = new ArrayList<>();
        String con = connectedTo();
        if (con != null) {
            Doc.Line cl = grow(net, "Network", rp, kx).t("Connected to ", Paint.dim());
            cl.t(con, Paint.sub(), Math.max(20, kx + vm - cl.cur));
        }
        Doc.Line nl = grow(net, "Network", rp, kx);
        int ch = channelNames().size(), ck = CookieObserver.list().size();
        if (ch > 0) linkT(nl, plural(ch, "channel", "channels"), () -> s.setPage(ServerInfoScreen.Page.CHANNELS));
        else nl.t("No plugin channels", Paint.sub());
        nl.t(", ", Paint.sub());
        if (ck > 0) linkT(nl, plural(ck, "cookie", "cookies"), () -> s.setPage(ServerInfoScreen.Page.COOKIES));
        else nl.t("no cookies", Paint.sub());
        grow(net, "Network", rp, kx).t(!ResourcePackInfo.present ? "No resource pack"
                : ResourcePackInfo.required ? "Required resource pack" : "Optional resource pack", Paint.sub(), vm);

        d.right.add(new Doc.Gap(smog ? 2 : 1));
        boolean first = true;
        for (List<Doc.Line> g : List.of(you, world, net)) {
            if (g.isEmpty()) continue;
            if (!first) d.right.add(new Doc.Sep(t6(19, 18, 15, 20, 19, 17), t6(9, 8, 4, 8, 7, 8), smog ? Doc.FADE : Doc.RULE));
            first = false;
            for (int j = 0; j < g.size(); j++) {
                Doc.Line l = g.get(j);
                if (term && j == g.size() - 1) l.h = 9;
                d.right.add(top(l));
            }
        }
    }

    private static Doc.Line grow(List<Doc.Line> rows, String label, int h, int kx) {
        Doc.Line l = new Doc.Line(h);
        if (rows.isEmpty()) l.text(0, label, Paint.dim());
        rows.add(l);
        return l.at(kx);
    }

    private static int grid(List<Doc.Item> into, List<String> names, int lw, int w) {
        int rp = Paint.term() ? 14 : 12;
        into.add(new Doc.Gap(t6(13, 11, 11, 11, 11, 13)));
        int cw = t6(sx(92, w), (lw + 8) / 3, sx(98, w), lw / 3, sx(120, w), sx(130, w));
        int shown = Math.min(names.size(), 21), rows = (shown + 2) / 3, iw = Paint.iconW(Paint.ANTICHEAT);
        int[] need = new int[3];
        for (int i = 0; i < shown; i++) {
            String n = names.get(i);
            int icon = iw > 0 && !category(n).equals(CATEGORIES[4]) ? iw + 4 : 0;
            need[i / rows] = Math.max(need[i / rows], Paint.w(Paint.c(n)) + icon);
        }
        Doc.Col[] cols = Doc.cols(need, cw, lw, 6);
        for (int r = 0; r < rows; r++) {
            Doc.Line l = new Doc.Line(rp);
            for (int c = 0; c < 3; c++) {
                int i = c * rows + r;
                if (i >= shown) continue;
                String n = names.get(i), cat = category(n);
                boolean flag = !cat.equals(CATEGORIES[4]);
                l.at(cols[c].x()).t(n, flag ? Paint.acc() : Paint.sub(), Math.max(20, cols[c].room() - (flag && iw > 0 ? iw + 4 : 0)));
                l.last().about(Doc.Subject.plugin(n)).tip(flag ? Doc.Tip.of(List.of(Paint.c(n), Paint.c(cat))) : null);
                if (flag && iw > 0) l.sp(4).i(Paint.ANTICHEAT, Paint.acc());
            }
            into.add(top(l));
        }
        if (names.size() > shown) into.add(top(new Doc.Line(rp).text(0, (names.size() - shown) + " more on the Plugins page", Paint.dim())));
        return height(into);
    }

    private static Component name(PlayerInfo p) {
        Component dn = p.getTabListDisplayName();
        return dn != null ? dn : Component.literal(p.getProfile().name());
    }

    private static String gamemode(PlayerInfo p) {
        try {
            String n = p.getGameMode().getName();
            return n.isEmpty() ? "" : Character.toUpperCase(n.charAt(0)) + n.substring(1);
        } catch (Throwable t) {
            return "";
        }
    }

    private static void software(ServerInfoScreen s, Doc d, int w) {
        ServerSoftware.Result r = softwareResult();
        if (r == null) {
            hero(d, w, heroBase(), "Software", "Unknown", null, null, Paint.NORMAL, -1, null, "Nothing detected yet");
            return;
        }
        boolean cfg = r.nameOrigin() == ServerSoftware.Origin.CONFIG;
        String origin = r.nameOrigin() == null ? null : cfg ? "config" : "built-in";
        boolean m1 = HontunTheme.modern1(), m2 = HontunTheme.modern2();

        List<ServerSoftware.Evidence> ev = r.evidence() == null ? List.of() : r.evidence();
        List<Ev> rows = new ArrayList<>();
        int[] n = new int[4];
        int nb = 0, nc = 0;
        Map<String, Integer> pro = new LinkedHashMap<>(), con = new LinkedHashMap<>();
        for (int i = 0; i < ev.size(); i++) {
            ServerSoftware.Evidence e = ev.get(i);
            if (e == null) continue;
            int c = evClass(r, e);
            rows.add(new Ev(e, c, i));
            n[0]++;
            n[c]++;
            if (e.origin() == ServerSoftware.Origin.CONFIG) nc++;
            else nb++;
            if (e.weight() > 0 && c != 3) (c == 1 ? pro : con).merge(famLabel(e), e.weight(), Integer::sum);
        }
        List<Seg> segs = new ArrayList<>();
        segs(segs, pro, true);
        segs(segs, con, false);

        int bp = heroPad(), br = w - bp - (m1 ? 2 : 0);
        int legTop = t6(74, 76, 76, 82, 84, 70), agTop = m2 ? 90 : legTop;
        int hh = t6(96, 110, 100, 108, 110, 90);
        Doc.Line lf = pro.isEmpty() ? null : legend(segs, true, total(pro));
        Doc.Line la = con.isEmpty() ? null : legend(segs, false, total(con));
        if (!m2 && lf != null && la != null && lf.cur + la.cur + 16 > br - bp) {
            agTop = legTop + 12;
            hh += 12;
        }
        if (segs.isEmpty()) hh = t6(68, 70, 72, 82, 82, 62);
        Doc.Box hb = hero(d, w, hh, "Software", or(r.software(), "Unknown"), null,
                origin, Paint.NORMAL, cfg ? Paint.CONFIG : Paint.BUILTIN, r.confidence(), null);
        boolean fam = r.family() != null && r.family() != ServerSoftware.Family.UNKNOWN;
        Doc.Line sr = heroRow(hb, 0, w).t("Structure", Paint.dim()).sp(4).t(fam ? r.family().label : "Unknown", Paint.sub());
        if (fam) sr.sp(4).t("(what the packet methods think)", Paint.dim());
        sr.sp(10).t("Brand", Paint.dim()).sp(4);
        sr.t(or(r.brand(), "Unknown"), Paint.sub(), Math.max(20, w - 2 * heroPad() - sr.cur));
        if (!segs.isEmpty()) {
            hb.put(bar(segs, bp, br, t6(5, 5, 4, 5, 5, 4)), 0, t6(63, 65, 64, 72, 71, 58), w);
            if (lf != null) hb.put(lf, bp, legTop, lf.cur);
            if (la != null) hb.put(la, w - bp - la.cur, agTop, la.cur);
        }

        if (!d.full.isEmpty() && d.full.getLast() instanceof Doc.Gap) d.full.removeLast();
        d.add(new Doc.Gap(t6(12, 12, 10, 14, 12, 12)));
        filters(s, d, w, n, nb, nc);
        evidence(s, d, w, rows, pluginSigns(r));
        notes(d, w, r.notes());
    }

    private static final String BUILT_IN_WHY = "Built into the server software: no config option, gamerule or server.properties value "
            + "changes it (plugins can). Settings that remove the input on every server, such as no rain or a disabled server list, only hide it.";

    private record Ev(ServerSoftware.Evidence e, int cls, int idx) {}

    private record Seg(boolean pro, String family, int weight, int color) {}

    private static boolean va() { return t6(0, 0, 0, 0, 1, 0) == 1; }

    private static int evClass(ServerSoftware.Result r, ServerSoftware.Evidence e) {
        boolean paperOnBukkit = r.family() == ServerSoftware.Family.PAPER && e.family() == ServerSoftware.Family.BUKKIT && !e.againstPaper();
        boolean supports = e.weight() > 0 && (e.family() == r.family() || paperOnBukkit);
        boolean against = (e.weight() > 0 && !supports) || (e.againstPaper() && r.family() == ServerSoftware.Family.PAPER);
        return supports ? 1 : against ? 2 : 3;
    }

    private static String famLabel(ServerSoftware.Evidence e) {
        return e.family() != null ? e.family().label : "Unknown";
    }

    private static int total(Map<String, Integer> m) {
        int t = 0;
        for (int v : m.values()) t += v;
        return t;
    }

    private static void segs(List<Seg> out, Map<String, Integer> sums, boolean pro) {
        List<Map.Entry<String, Integer>> es = new ArrayList<>(sums.entrySet());
        es.sort((a, b) -> Integer.compare(b.getValue(), a.getValue()));
        for (int i = 0; i < es.size(); i++) {
            int c = pro ? i == 0 ? Paint.green() : Paint.forDim() : i == 0 ? Paint.red() : Paint.agDim();
            out.add(new Seg(pro, es.get(i).getKey(), es.get(i).getValue(), c));
        }
    }

    private static Doc.Line legend(List<Seg> segs, boolean pro, int total) {
        int hg = t6(3, 3, 3, 4, 4, 6), ig = t6(4, 4, 4, 4, 4, 6), sg = t6(10, 10, 10, 10, 10, 12);
        int ss = Paint.term() ? 5 : 6, sy = t6(2, 2, 1, 2, 1, 2);
        Doc.Line l = new Doc.Line(10).at(0);
        l.t(pro ? "For" : "Against", Paint.dim()).sp(hg).t(String.valueOf(total), pro ? Paint.green() : Paint.red());
        for (Seg s : segs) {
            if (s.pro() != pro) continue;
            l.sp(sg);
            Doc.Span sw = new Doc.Span(l.cur, Component.empty(), s.color(), Doc.SWATCH);
            sw.sw = ss;
            sw.sh = ss;
            l.add(sw.dy(sy)).sp(ss);
            l.sp(ig).t(s.family(), Paint.sub()).sp(ig).t("+" + s.weight(), Paint.sub());
        }
        return top(l);
    }

    private static Doc.Bar bar(List<Seg> segs, int left, int right, int h) {
        Doc.Bar b = new Doc.Bar(h);
        int units = 0;
        for (Seg s : segs) units += s.weight();
        if (units <= 0) return b;
        boolean term = Paint.term();
        int inner = term ? 1 : 2, outer = term ? 3 : 8, gaps = 0;
        for (int i = 1; i < segs.size(); i++) gaps += segs.get(i).pro() != segs.get(i - 1).pro() ? outer : inner;
        int span = term ? (right - left + 1) / 6 : right - left, room = Math.max(segs.size(), span - gaps), at = 0;
        for (int i = 0; i < segs.size(); i++) {
            Seg s = segs.get(i);
            if (i > 0) at += s.pro() != segs.get(i - 1).pro() ? outer : inner;
            int k = i == segs.size() - 1 ? span - at : Math.round(s.weight() * room / (float) units);
            if (term) k = i == segs.size() - 1 ? k : Math.max(1, k);
            if (k > 0) b.segs.add(term ? new int[]{left + at * 6, k * 6 - 1, s.color()} : new int[]{left + at, k, s.color()});
            at += Math.max(0, k);
        }
        return b;
    }

    private static void filters(ServerInfoScreen s, Doc d, int w, int[] n, int nb, int nc) {
        boolean va = va();
        int th = t6(16, 18, 16, 16, 24, 13);
        Doc.Line tl = new Doc.Line(th);
        String[] names = {"All", "For", "Against", "Info"};
        int[] marks = {-1, Paint.PLUS, Paint.MINUS, Paint.DOT};
        int[] colors = {0, Paint.green(), Paint.red(), Paint.dim()};
        int vw = 0;
        if (va) {
            vw = 60;
            for (int i = 0; i < 4; i++) vw = Math.max(vw, Paint.tabContentW(Paint.c(names[i]), marks[i], Paint.c(String.valueOf(n[i]))) + 16);
        }
        int pad = t6(2, 3, 0, 0, 0, 0), gap = t6(0, 2, 12, 2, 0, 6), x = pad;
        for (int i = 0; i < 4; i++) {
            Doc.Span sp = new Doc.Span(x, Paint.c(names[i]), colors[i], Doc.TAB);
            sp.icon = marks[i];
            sp.count = Paint.c(String.valueOf(n[i]));
            sp.sel = s.evTab == i;
            sp.sw = vw;
            int k = i;
            sp.on(() -> {
                s.evTab = k;
                s.rebuild();
            });
            tl.add(sp);
            x += sp.width() + (i < 3 ? gap : 0);
        }
        if (HontunTheme.smog() || HontunTheme.modern2() || va) tl.groupW = x + pad;

        Component lb = Paint.c("Built-in"), lc = Paint.c("Config"), cb = Paint.c(String.valueOf(nb)), cc = Paint.c(String.valueOf(nc));
        int w0 = Paint.toggleW(lb, Paint.BUILTIN, cb), w1 = Paint.toggleW(lc, Paint.CONFIG, cc), tg = t6(6, 6, 6, 4, 12, 18);
        int tx = w - w0 - tg - w1;
        Doc.Line target = tx < x + 8 ? new Doc.Line(th) : tl;
        if (target != tl) tx = Math.max(0, tx);
        target.add(toggleSpan(tx, lb, Paint.BUILTIN, cb, s.evBuiltin, () -> {
            s.evBuiltin = !s.evBuiltin;
            s.rebuild();
        }));
        target.add(toggleSpan(tx + w0 + tg, lc, Paint.CONFIG, cc, s.evConfig, () -> {
            s.evConfig = !s.evConfig;
            s.rebuild();
        }));
        d.add(tl);
        if (target != tl) {
            d.add(new Doc.Gap(4));
            d.add(target);
        }
        int rest = t6(24, 26, 22, 26, 24, 21) - th;
        if (rest > 0) d.add(new Doc.Gap(rest));
    }

    private static Doc.Span toggleSpan(int x, Component label, int icon, Component count, boolean on, Runnable act) {
        Doc.Span sp = new Doc.Span(x, label, Paint.acc(), Doc.TOGGLE);
        sp.icon = icon;
        sp.count = count;
        sp.sel = on;
        return sp.on(act);
    }

    private static void evidence(ServerInfoScreen s, Doc d, int w, List<Ev> rows, Set<String> plugins) {
        int theme = t6(0, 1, 2, 3, 4, 5);
        boolean va = theme == 4, rules = rowRules();
        Doc.Well pw = new Doc.Well();
        pw.style = Doc.PANEL;
        if (va) {
            pw.openTop = true;
            pw.inner.add(new Doc.Gap(1));
        }
        List<Ev> shown = new ArrayList<>();
        for (Ev v : rows) {
            boolean co = v.e().origin() == ServerSoftware.Origin.CONFIG;
            if ((s.evTab == 0 || v.cls() == s.evTab) && (co ? s.evConfig : s.evBuiltin)) shown.add(v);
        }
        shown.sort(Comparator.comparingInt((Ev v) -> -v.e().weight())
                .thenComparingInt(v -> v.cls() == 2 ? 0 : v.cls() == 1 ? 1 : 2)
                .thenComparingInt(Ev::idx));

        int rh = t6(16, 14, 16, 16, 14, 14);
        int mx = t6(10, 9, 8, 9, 10, 8), px = t6(24, 22, 20, 22, 22, 20), dx = t6(86, 96, 86, 96, 92, 104);
        int wr = t6(30, 34, 38, 32, 34, 36), ox = w - t6(22, 26, 32, 22, 26, 22);
        int wc = t6(Paint.sub(), Paint.sub(), Paint.text(), Paint.text(), Paint.text(), Paint.text());
        int fmax = sx(150, w), fixX = sx(t6(0, 0, 432, 0, 0, 556), w), fixW = sx(t6(0, 0, 78, 0, 0, 150), w);
        int hfw = 0, hww = 0;
        for (Ev v : shown) {
            if (v.e().weight() <= 0) continue;
            hfw = Math.max(hfw, Math.min(fmax, Paint.w(famText(v.e()))));
            hww = Math.max(hww, Paint.w(Paint.c("+" + v.e().weight())));
        }
        int hfx = w - wr - hww - 12 - hfw;

        int i = 0;
        for (Ev v : shown) {
            ServerSoftware.Evidence e = v.e();
            boolean co = e.origin() == ServerSoftware.Origin.CONFIG;
            Doc.Line l = new Doc.Line(rh);
            l.icon(mx, v.cls() == 1 ? Paint.PLUS : v.cls() == 2 ? Paint.MINUS : Paint.DOT,
                    v.cls() == 1 ? Paint.green() : v.cls() == 2 ? Paint.red() : Paint.dim());
            l.pill(px, or(e.signal(), "?"), Paint.NORMAL, -1);
            int dmax;
            if (e.weight() > 0) {
                Component wt = Paint.c("+" + e.weight()), fc = famText(e);
                int wx = w - wr - Paint.w(wt), fw = Math.min(fmax, Paint.w(fc)), fx = fixX, fm = fixW;
                if (theme == 0) fx = w - 50 - fw;
                else if (theme == 1) fx = w - 54 - fw;
                else if (theme == 4) fx = wx - 6 - fw;
                else if (theme == 3) fx = hfx;
                if (theme == 0 || theme == 1 || theme == 4) fm = fmax;
                else if (theme == 3) fm = hfw;
                dmax = fx - (theme == 3 || theme == 5 ? 12 : 8) - dx;
                l.add(new Doc.Span(fx, fc, Paint.dim(), Doc.TEXT).max(Math.max(20, fm)));
                l.add(new Doc.Span(wx, wt, wc, Doc.TEXT));
            } else {
                dmax = switch (theme) {
                    case 0 -> w - 30 - dx;
                    case 2 -> fixX - 8 - dx;
                    case 3 -> ox - 12 - dx;
                    case 5 -> fixX - 12 - dx;
                    default -> ox - 8 - dx;
                };
            }
            l.text(dx, or(e.detail(), ""), Paint.sub(), Math.max(20, dmax));
            boolean plugin = plugins.contains(or(e.detail(), ""));
            l.icon(ox, plugin ? Paint.PLUGINS : co ? Paint.CONFIG : Paint.BUILTIN, Paint.dim());
            Doc.Tip tip = evTip(e, v.cls(), plugin);
            l.tip = tip;
            for (Doc.Span sp : l.spans) if (sp.clips()) sp.tip(tip);
            l.rowBg = true;
            if (rules && i > 0) {
                l.ruleTop = true;
                l.ruleX = 8;
                l.ruleW = w - t6(20, 22, 26, 0, 0, 0);
            }
            pw.inner.add(l);
            i++;
        }
        if (shown.isEmpty()) {
            pw.inner.add(new Doc.Line(rh).text(px, rows.isEmpty() ? "No signals yet" : "No signals match these filters", Paint.dim()));
        }
        if (va) pw.inner.add(new Doc.Gap(1));
        d.add(pw);
    }

    private static Component famText(ServerSoftware.Evidence e) {
        return HontunTheme.smog() ? Paint.sm(famLabel(e)) : Paint.c(famLabel(e));
    }

    private static Set<String> pluginSigns(ServerSoftware.Result r) {
        if (r == null || r.proxyInfo() == null) return Set.of();
        Set<String> out = new HashSet<>();
        for (ProxySigns.Sign s : r.proxyInfo().signs()) if (s.fromPlugin()) out.add(ServerSoftware.signDetail(s));
        return out;
    }

    private static Doc.Tip evTip(ServerSoftware.Evidence e, int cls, boolean plugin) {
        boolean co = e.origin() == ServerSoftware.Origin.CONFIG;
        Doc.Tip t = new Doc.Tip(t6(280, 270, 0, 0, 0, 330));
        t.line().at(0).p(or(e.signal(), "?"), Paint.NORMAL, -1).sp(5)
                .i(plugin ? Paint.PLUGINS : co ? Paint.CONFIG : Paint.BUILTIN, Paint.dim()).sp(5).t(plugin ? "plugin" : co ? "config" : "built-in", Paint.dim());
        String det = or(e.detail(), "");
        if (!det.isEmpty()) t.para(Paint.c(det), Paint.sub());
        if (e.weight() > 0) {
            t.line().at(0).t("+" + e.weight(), cls == 1 ? Paint.green() : Paint.red()).sp(5).t(famLabel(e), Paint.sub()).sp(5)
                    .t(cls == 1 ? "supports the verdict" : "speaks against the verdict", Paint.dim());
        }
        String why = plugin ? "Comes from a plugin, so it goes away when the plugin is removed."
                : co ? "Depends on server config: " + or(e.config(), "an option can turn this off.") : BUILT_IN_WHY;
        t.para(Paint.c(why), Paint.dim());
        return t;
    }

    private static void notes(Doc d, int w, List<ServerSoftware.Note> all) {
        List<ServerSoftware.Note> notes = new ArrayList<>();
        if (all != null) for (ServerSoftware.Note nt : all) if (nt != null && nt.text() != null && !nt.text().isBlank()) notes.add(nt);
        if (notes.isEmpty()) return;
        notes.sort(Comparator.comparingInt((ServerSoftware.Note nt) -> nt.origin() != null ? 0 : 1));
        boolean term = Paint.term();
        int pitch = t6(12, 14, 12, 14, 14, 12), cont = t6(10, 12, 10, 10, 10, 10);
        d.add(new Doc.Gap(t6(8, 10, 10, 10, 10, 12) - 1));
        for (ServerSoftware.Note nt : notes) {
            boolean og = nt.origin() != null, nco = nt.origin() == ServerSoftware.Origin.CONFIG;
            int tc = term && !og ? Paint.dim() : Paint.sub();
            Doc.Line l = new Doc.Line(pitch).at(0);
            if (term && !og) l.t("#", Paint.dim());
            else l.i(og ? Paint.CHECK : Paint.INFO, og ? Paint.green() : Paint.dim());
            l.sp(6);
            int in = l.cur, avail = Math.max(40, w - in);
            String pl = og ? nco ? "config" : "built-in" : null;
            int pi = nco ? Paint.CONFIG : Paint.BUILTIN;
            int pw = pl != null ? 6 + Paint.pillWidth(Paint.c(pl), Paint.NORMAL, pi) : 0;
            String text = nt.text().strip();
            List<String> parts = Paint.w(Paint.c(text)) + pw <= avail ? List.of(text) : wrap(text, avail);
            Doc.Line cur = l;
            for (int j = 0; j < parts.size(); j++) {
                if (j > 0) {
                    d.add(cur);
                    cur = new Doc.Line(cont).at(in);
                }
                cur.t(parts.get(j), tc, avail);
            }
            if (pl != null) {
                if (cur.cur + pw > w) {
                    d.add(cur);
                    cur = new Doc.Line(cont).at(in).p(pl, Paint.NORMAL, pi);
                } else {
                    cur.sp(6).p(pl, Paint.NORMAL, pi);
                }
            }
            d.add(cur);
        }
    }

    private static void anticheat(Doc d, int w) {
        AnticheatDetect.Verdict v = verdict();
        if (v == null) {
            hero(d, w, heroBase(), "Anticheat", "Unknown", null, null, Paint.NORMAL, -1, null, "Nothing collected yet");
            return;
        }
        String name = !OverviewExtras.finished(v) && (v.name() == null || v.name().isBlank()) ? "Checking…" : or(v.name(), "None found");
        AnticheatDetect.Verdict also = v.also() != null && v.also().name() != null && !v.also().name().isBlank() ? v.also() : null;
        boolean named = v.name() != null && !v.name().isBlank() && !v.name().equals("Unknown");
        String reason = also == null && !named && v.reason() != null && !v.reason().isBlank() ? v.reason() : null;
        long watching = also == null && reason == null ? OverviewExtras.watching(v) : -1L;
        boolean extra = also != null || reason != null || watching >= 0;
        Doc.Box hb = hero(d, w, extra ? t6(68, 69, 72, 82, 82, 62) : heroBase(), "Anticheat", name, null,
                v.source() != null && !v.source().isBlank() ? "from " + v.source() : null, Paint.NORMAL, -1, v.confidence(), null);
        if (also != null) {
            Doc.Line ar = heroRow(hb, 0, w).t("Also", Paint.dim()).sp(5).t(also.name(), Paint.text());
            int alv = level(also.confidence());
            boolean ac = also.confidence() != null && !also.confidence().isBlank();
            if (alv > 0 || ac) ar.sp(5);
            if (alv > 0) {
                ar.m(alv);
                if (ac) ar.sp(Paint.meterGap());
            }
            if (ac) ar.t(cap(also.confidence()), Paint.sub());
            if (also.source() != null && !also.source().isBlank()) ar.sp(5).t("from " + also.source(), Paint.dim());
        } else if (reason != null) {
            heroRow(hb, 0, w).t(cap(reason), Paint.sub(), w - 2 * heroPad());
        } else if (watching >= 0) {
            heroRow(hb, 0, w).t("Still watching, " + OverviewExtras.seconds(watching), Paint.sub(), w - 2 * heroPad());
        }
        d.add(head("How it was found"));
        d.add(new Doc.Gap(t6(22, 18, 20, 18, 18, 16) - 9));
        int kw = kw(ServerInfoScreen.Page.ANTICHEAT), vw = t6(76, 56, 56, 70, 64, 96), gap = kvGap();
        PluginScanner ps = PluginScanner.INSTANCE;
        List<Doc.Line> rows = new ArrayList<>();
        Doc.Line pl = next(rows, "Plugins", kw);
        if (v.plugins() == null) {
            if (ps.running()) {
                val(pl, "Scanning…", Paint.dim(), vw, null, w);
            } else {
                val(pl, "Not scanned yet", Paint.sub(), vw, null, w).sp(gap);
                linkT(pl, "Scan plugins", () -> ps.runAll());
            }
        } else {
            found(pl, v.plugins(), plural(ps.results().size(), "scanned plugin", "scanned plugins"), vw, w);
        }
        found(next(rows, "Commands", kw), v.commands(), "the command tree", vw, w);
        int chn = channelNames().size();
        found(next(rows, "Channels", kw), v.channels(), chn > 0 ? plural(chn, "plugin channel", "plugin channels") : "no plugin channels", vw, w);
        List<Integer> ids = v.pings() == null ? List.of() : v.pings();
        val(next(rows, "Pings", kw), ids.isEmpty() ? "none" : String.valueOf(ids.size()), Paint.sub(), vw, v.skipped(), w);
        for (Doc.Line r : rows) d.add(r);
        int acSkipped = AnticheatDetect.COLLECTOR.skippedChannels();
        if (acSkipped > 0) note(d, acSkipped + " more anticheat channels were not counted (limit 256), their names are in " + Oversize.where(AnticheatDetect.OVERSIZE_CHANNELS));
        String guess = v.guess() != null && !v.guess().isBlank() ? v.guess() : null;
        String check = v.check() != null && !v.check().isBlank() ? v.check() : null;
        if (!ids.isEmpty()) {
            int sure = ids.size();
            Matcher m = check != null ? SURE.matcher(check) : null;
            if (m != null && m.find()) {
                try { sure = Integer.parseInt(m.group(1)) - 1; } catch (NumberFormatException ignored) {}
            }
            Doc.PingChain chain = new Doc.PingChain(ids, sure);
            sure = chain.sure;
            d.add(chain);
            Doc.Line fl = kvRow("Fingerprint", kw, false);
            int at = sure < ids.size() ? chain.cx(sure, w) : kw + vw + gap;
            int cw = check != null ? Paint.iconW(Paint.CHECK) + gap + Paint.w(Paint.c(check)) + 10 : 0;
            fl.t(guess != null ? guess : "none", guess != null ? Paint.text() : Paint.sub(), Math.max(20, w - kw - Math.min(w / 2, cw)));
            if (check != null) {
                fl.at(Math.max(Math.min(at, w - cw + 10), fl.cur + 10)).i(Paint.CHECK, Paint.acc());
                if (Paint.iconW(Paint.CHECK) > 0) fl.sp(gap);
                fl.t(check, Paint.sub(), Math.max(20, w - fl.cur));
            }
            d.add(fl);
        } else {
            Doc.Line fl = kvRow("Fingerprint", kw, true);
            d.add(val(fl, guess != null ? guess : "none", Paint.sub(), vw, check, w));
        }
        if (!v.keepAlives().isEmpty()) {
            d.add(val(kvRow("Keep-alives", kw, true), String.valueOf(v.keepAlives().size()), Paint.sub(), vw,
                    String.join(", ", v.keepAlives().stream().map(String::valueOf).toList()), w));
        }
        int tp = v.teleports();
        d.add(val(kvRow("Setbacks", kw, true), or(v.setbacks(), "none"), Paint.sub(), vw,
                tp > 0 ? plural(tp, "normal teleport", "normal teleports") + " ignored" : null, w));
        if (v.conflict() != null && !v.conflict().isBlank()) d.add(kvRow("Conflict", kw, true).t(v.conflict(), Paint.sub(), w - kw));
        note(d, "Pings are the IDs of the server's first ping packets after you join. Each anticheat numbers them in its own pattern.");
    }

    private static Doc.Line val(Doc.Line l, String value, int color, int vw, String scope, int w) {
        int x0 = l.cur, g = kvGap(), sw = scope != null ? Paint.w(Paint.c(scope)) : 0;
        l.t(value, color, Math.max(20, w - x0 - (sw > 0 ? g + Math.min(sw, (w - x0) / 2) : 0)));
        l.at(Math.max(l.cur, x0 + vw));
        if (scope != null) {
            l.sp(g);
            l.t(scope, Paint.dim(), Math.max(20, w - l.cur));
        }
        return l;
    }

    private static Doc.Line found(Doc.Line l, List<String> list, String scope, int vw, int w) {
        boolean any = list != null && !list.isEmpty();
        return val(l, any ? String.join(", ", list) : "none", any ? Paint.text() : Paint.sub(), vw, scope, w);
    }

    private static void version(Doc d, int w) {
        RealVersion.Report rep = report();
        if (rep == null || rep.result() == null) {
            boolean none = VersionKeeper.version == null || "unknown".equals(VersionKeeper.version);
            hero(d, w, heroBase(), "Real version", none ? "Unknown" : VersionKeeper.version, null, null, Paint.NORMAL, -1, null,
                    none ? OverviewExtras.versionHint(rep) : "From the core pack");
            return;
        }
        RealVersion.Result r = rep.result();
        String value = or(r.range(), "Unknown"), suffix = null;
        if (value.endsWith(" or newer") && value.length() > 9) {
            value = value.substring(0, value.length() - 9);
            suffix = "or newer";
        }
        boolean hasMethod = r.method() != null && !r.method().isBlank();
        boolean dis = rep.disagree() != null && !rep.disagree().isBlank();
        List<RealVersion.Stage> stages = new ArrayList<>();
        if (rep.stages() != null) for (RealVersion.Stage st : rep.stages()) if (st != null && st.range() != null && !st.range().isBlank()) stages.add(st);
        int kw = Paint.w(Paint.c("Translated"));
        if (dis) kw = Math.max(kw, Paint.w(Paint.c("Disagreement")));
        if (!stages.isEmpty()) kw = Math.max(kw, Paint.w(Paint.c("Range")));
        kw += 12;
        int iw = w - 2 * heroPad();
        int[] chainRow = new int[stages.size()];
        int chainRows = stages.isEmpty() ? 0 : 1, run = 0;
        for (int i = 0; i < stages.size(); i++) {
            RealVersion.Stage st = stages.get(i);
            int cw = Paint.chipW(Paint.sm(or(st.step(), "")), Paint.c(st.range()), run > 0);
            if (run > 0 && kw + run + cw > iw) {
                chainRows++;
                run = 0;
                cw = Paint.chipW(Paint.sm(or(st.step(), "")), Paint.c(st.range()), false);
            }
            chainRow[i] = chainRows - 1;
            run += cw;
        }
        int rows = 1 + (dis ? 1 : 0) + chainRows;
        int hh = t6(68 + 16 * (rows - 1), 70 + 16 * (rows - 1), 48 + 16 * rows + 8, 82 + 16 * (rows - 1), 82 + 16 * (rows - 1), 62 + 16 * (rows - 1));
        Doc.Box hb = hero(d, w, hh, "Real version", value, suffix, hasMethod ? r.method() : "no method",
                hasMethod ? Paint.NORMAL : Paint.DIM, -1, rep.confidence(), rep.missing());
        String through = r.translated() ? rep.through() != null && !rep.through().isBlank() ? "Yes, through " + rep.through() : "Yes"
                : "No, the client speaks it natively";
        Doc.Line tr = heroRow(hb, 0, w).t("Translated", Paint.dim()).at(kw).t(through, Paint.sub()).sp(10).t("Client", Paint.dim()).sp(4);
        tr.t(SharedConstants.getCurrentVersion().name() + ", protocol " + ServerSoftware.nativeProtocol(), Paint.sub(), Math.max(20, iw - tr.cur));
        int ri = 1;
        if (dis) {
            Doc.Line dl = heroRow(hb, ri++, w).t("Disagreement", Paint.dim()).at(kw).i(Paint.WARN, Paint.yellow());
            if (Paint.iconW(Paint.WARN) > 0) dl.sp(4);
            dl.t(rep.disagree(), Paint.sub(), Math.max(20, iw - dl.cur));
        }
        Doc.Line cl = null;
        for (int i = 0; i < stages.size(); i++) {
            if (cl == null || chainRow[i] != chainRow[i - 1]) {
                cl = heroRow(hb, ri + chainRow[i], w);
                if (i == 0) cl.t("Range", Paint.dim());
                cl.at(kw);
            }
            RealVersion.Stage st = stages.get(i);
            cl.chip(or(st.step(), ""), st.range(), cl.cur > kw, i == stages.size() - 1);
            Doc.Span cs = cl.last();
            int over = cs.x + cs.width() - iw;
            if (over > 0 && cs.count != null) {
                cs.max(Math.max(12, Paint.w(cs.count) - over));
                cs.tip(List.of(Paint.c(or(st.step(), "") + " " + st.range())));
                cl.at(cs.x + cs.width());
            }
        }
        List<RealVersion.Evidence> ev = rep.evidence() == null ? List.of() : rep.evidence();
        Map<String, List<RealVersion.Evidence>> groups = new LinkedHashMap<>();
        for (RealVersion.Evidence e : ev) if (e != null) groups.computeIfAbsent(or(e.source(), ""), k -> new ArrayList<>()).add(e);
        Doc.Line hl = head("Evidence", groups.size() + (groups.size() == 1 ? " source" : " sources"));
        fateLegend(hl, ev, w);
        d.add(hl);
        d.add(new Doc.Gap(t6(22, 18, 20, 20, 20, 18) - 9));
        versionEvidence(d, w, groups);
    }

    private static final String[] FATE_LABELS = {"Decisive", "Hint", "Agrees", "Ignored", "Not used"};

    private static int fateKind(RealVersion.Evidence e) {
        RealVersion.Fate f = e.fate() == null ? RealVersion.Fate.NONE : e.fate();
        return switch (f) {
            case DECISIVE -> e.hint() ? 1 : 0;
            case AGREES -> 2;
            case IGNORED -> 3;
            case UNUSED -> 4;
            case NONE -> 5;
        };
    }

    private static int fateMark(int k) {
        return k == 0 ? Paint.PLUS : k == 1 ? Paint.TILDE : k == 3 || k == 4 ? Paint.MINUS : Paint.DOT;
    }

    private static int fateColor(int k) {
        return k == 0 ? Paint.acc() : k == 1 ? Paint.sub() : Paint.dim();
    }

    private static void fateLegend(Doc.Line l, List<RealVersion.Evidence> ev, int w) {
        boolean[] has = new boolean[6];
        for (RealVersion.Evidence e : ev) if (e != null) has[fateKind(e)] = true;
        int ig = t6(4, 4, 4, 4, 4, 6), sg = t6(10, 10, 10, 10, 12, 12), total = 0, n = 0;
        for (int k = 0; k < FATE_LABELS.length; k++) {
            if (!has[k]) continue;
            total += (n++ > 0 ? sg : 0) + Paint.iconW(fateMark(k)) + ig + Paint.w(Paint.c(FATE_LABELS[k]));
        }
        int x = w - total;
        if (n == 0 || x < l.cur + 12) return;
        l.at(x);
        boolean first = true;
        for (int k = 0; k < FATE_LABELS.length; k++) {
            if (!has[k]) continue;
            if (!first) l.sp(sg);
            first = false;
            l.i(fateMark(k), fateColor(k)).sp(ig).t(FATE_LABELS[k], Paint.dim());
        }
    }

    private static void versionEvidence(Doc d, int w, Map<String, List<RealVersion.Evidence>> groups) {
        int rh = t6(16, 14, 16, 16, 14, 14);
        int sc = t6(92, 86, 0, 92, 90, 106), cx = t6(106, 99, 0, 106, 102, 118);
        if (HontunTheme.modern1()) {
            int tw = 0;
            for (String s : groups.keySet()) tw = Math.max(tw, Paint.w(Paint.c(cap(s))));
            sc = tw + 18;
            cx = sc + 13;
        }
        int rx = w - 10;
        int ruleH = t6(4, 4, 4, 6, 6, 5), ruleAt = t6(1, 1, 1, 2, 2, 2), ruleW = w - t6(20, 22, 26, 26, 24, 20);
        Doc.Well pw = panel();
        if (groups.isEmpty()) pw.inner.add(new Doc.Line(rh).text(10, "Nothing collected yet", Paint.dim()));
        int gi = 0;
        for (Map.Entry<String, List<RealVersion.Evidence>> en : groups.entrySet()) {
            String title = cap(en.getKey());
            if (gi++ > 0) {
                Doc.Sep sep = new Doc.Sep(ruleH, ruleAt, Doc.RULE);
                sep.inset = 8;
                sep.len = ruleW;
                pw.inner.add(sep);
            }
            boolean first = true;
            for (RealVersion.Evidence e : en.getValue()) {
                int k = fateKind(e);
                boolean strong = k <= 1;
                Doc.Line l = new Doc.Line(rh);
                if (first && !title.isEmpty()) l.text(10, title, Paint.dim(), Math.max(20, sc - 14));
                first = false;
                l.icon(sc, fateMark(k), fateColor(k));
                String imp = e.implies() != null && !e.implies().isBlank() ? e.implies() : null;
                int tone = strong ? Paint.ACC : k == 2 ? Paint.NORMAL : Paint.DIM;
                int pr = imp != null ? 5 + Paint.pillWidth(Paint.c(imp), tone, -1) : 0;
                l.at(cx).t(or(e.signal(), ""), strong ? Paint.text() : Paint.sub(), Math.max(20, rx - cx - pr));
                if (imp != null) l.sp(5).p(imp, tone, -1);
                String why = or(e.reason(), "");
                if (!why.isEmpty()) {
                    l.sp(5);
                    int room = rx - l.cur;
                    if (room >= 20) l.t(why, Paint.dim(), room);
                }
                Doc.Tip tip = versionTip(e, title);
                l.tip = tip;
                if (tip != null) for (Doc.Span sp : l.spans) if (sp.clips()) sp.tip(tip);
                l.rowBg = true;
                pw.inner.add(l);
            }
        }
        d.add(close(pw));
    }

    private static Doc.Tip versionTip(RealVersion.Evidence e, String title) {
        List<String> det = new ArrayList<>();
        if (e.details() != null) for (String s : e.details()) if (s != null && !s.isBlank()) det.add(s);
        String sig = or(e.signal(), ""), why = or(e.reason(), "");
        if (det.isEmpty()) {
            List<Component> lines = new ArrayList<>();
            if (!sig.isEmpty()) lines.add(Paint.c(sig));
            if (!why.isEmpty()) lines.add(Paint.c(why));
            return Doc.Tip.of(lines);
        }
        Doc.Tip t = new Doc.Tip();
        Doc.Line hd = t.line().at(0);
        if (!title.isEmpty()) hd.p(title, Paint.NORMAL, -1).sp(5);
        hd.t(det.size() + (det.size() == 1 ? " signal" : " signals"), Paint.dim());
        for (String s : det) t.line().raw(0, Paint.c(s), Paint.sub());
        if (!why.isEmpty()) t.para(Paint.c(why), Paint.dim());
        return t;
    }

    private static void plugins(Doc d, int w) {
        PluginScanner ps = PluginScanner.INSTANCE;
        List<String> list = ps.results();
        boolean running = ps.running();
        String scan = running ? "Scanning…" : ps.scanned() ? "Scan again" : "Scan";
        int scanW = btnW(scan);
        Doc.Line h = title(d, "Plugins");
        List<String> all = PluginFinds.plugins(), extra = new ArrayList<>(PluginFinds.extra());
        extra.removeIf(n -> list.stream().anyMatch(n::equalsIgnoreCase));
        foundLine(h, ps, running, all, extra, w - scanW - 8);
        d.buttons.add(new Doc.Btn(scan, h, 0, scanW, running ? null : () -> ps.runAll(), Paint.REFRESH));
        gapTo(d, blockTop());
        Doc.Line mrow = new Doc.Line(14).text(0, "Run", Paint.sub());
        int mcur = Paint.w(Paint.c("Run")) + 8;
        if (running) mrow.text(mcur, "All", Paint.dim());
        else mrow.link(mcur, "All", () -> ps.runAll());
        mcur += Paint.w(Paint.c("All")) + 10;
        for (PluginScanner.Method m : PluginScanner.Method.values()) {
            if (running) mrow.text(mcur, m.id, Paint.dim());
            else mrow.link(mcur, m.id, () -> ps.runOnly(m));
            mcur += Paint.w(Paint.c(m.id)) + 10;
        }
        d.add(mrow);
        d.add(new Doc.Gap(6));
        if (ps.skipped() > 0) {
            note(d, ps.skipped() + " suggested names were not listed (too many or too long), see " + Oversize.where(PluginScanner.OVERSIZE));
            d.add(new Doc.Gap(8));
        }
        if (list.isEmpty() && (extra.isEmpty() || running || !ps.scanned())) {
            Doc.Well well = panel();
            Doc.Line l = new Doc.Line(Paint.vanilla() ? 40 : 46);
            int tx = 10;
            if (Paint.iconW(Paint.PLUGINS) > 0) {
                l.icon(10, Paint.PLUGINS, Paint.dim());
                tx = 24;
            }
            String msg = running ? "Waiting for the server's suggestions" : ps.scanned() ? "No plugins found"
                    : "The scan sends tab-complete requests, so it runs only when you start it";
            l.text(tx, msg, Paint.sub(), w - tx - 10);
            well.inner.add(l);
            d.add(close(well));
        } else if (!list.isEmpty()) {
            pluginGrid(d, list, w);
        }
        if (!extra.isEmpty()) {
            if (!list.isEmpty() || running || !ps.scanned()) d.add(new Doc.Gap(8));
            findRows(d, extra, w);
        }
        otherNamespaces(d, ps.others(), w);
        note(d, "The bypass enumerates /help and /execute run suggestions. Use it when the server hides its plugins.");
    }

    private static final int SHOWN_LABELS = 12;

    private static void otherNamespaces(Doc d, List<OtherNamespaces.Space> list, int w) {
        if (list.isEmpty()) return;
        d.add(new Doc.Gap(13));
        int y = height(d.full) + 1;
        Doc.Line h = head("Other namespaces");
        sum(h, list.size() + ", some of them may be plugins", Paint.dim(), w - h.cur);
        d.add(h);
        gapTo(d, y + t6(20, 20, 17, 20, 17, 18));
        columns(d, list, w, s -> false, ServerPages::spaceCell);
    }

    private static void spaceCell(Doc.Line l, int x, OtherNamespaces.Space s, int max) {
        Doc.Tip t = new Doc.Tip();
        t.line().text(0, s.name(), Paint.text());
        labels(t, "Commands", s.commands());
        labels(t, "Channels", s.channels());
        labels(t, "Possible", s.channels().stream().flatMap(c -> PluginNames.channel(c).stream()).distinct().toList());
        l.at(x).t(s.name(), Paint.sub(), max).last().tip(t).about(Doc.Subject.namespace(s.name()));
    }

    private static void labels(Doc.Tip t, String title, List<String> names) {
        if (names.isEmpty()) return;
        int more = names.size() - SHOWN_LABELS;
        Doc.Line l = t.line().t(title, Paint.dim()).sp(6);
        int at = l.cur, room = Math.max(80, Paint.tipMax() - at);
        List<String> parts = wrap(String.join(", ", more > 0 ? names.subList(0, SHOWN_LABELS) : names) + (more > 0 ? " and " + more + " more" : ""), room);
        l.t(parts.getFirst(), Paint.acc(), room);
        for (int i = 1; i < parts.size(); i++) t.line().text(at, parts.get(i), Paint.acc(), room);
    }

    private static void foundLine(Doc.Line h, PluginScanner ps, boolean running, List<String> all, List<String> extra, int right) {
        int n = all.size(), proxied = 0, packs = 0;
        for (String p : all) if (PluginFinds.proxy(p)) proxied++;
        for (String p : extra) if (PluginFinds.pack(p)) packs++;
        List<Part> parts = new ArrayList<>();
        if (running) {
            parts.add(new Part("scanning…", Paint.dim()));
        } else if (!ps.scanned()) {
            parts.add(new Part(n > 0 ? "not scanned, " : "not scanned", Paint.dim()));
            if (n > 0) parts.add(new Part(n + " found without a scan", Paint.green()));
        } else if (ps.results().isEmpty() && n > 0 && ps.others().isEmpty()) {
            parts.add(new Part("commands are hidden here, ", Paint.dim()));
            parts.add(new Part(n + " found without them", Paint.green()));
        } else {
            parts.add(new Part(n + " found" + (proxied == 0 ? foundBy(ps.sources()) : ""), Paint.dim()));
        }
        if (!running && proxied > 0) {
            parts.add(new Part(", ", Paint.dim()));
            parts.add(new Part(proxied + " of them on the proxy", Paint.acc()));
        }
        if (!running && packs > 0) parts.add(new Part(", " + plural(packs, "data pack", "data packs"), Paint.dim()));
        for (Part p : parts) {
            if (right - h.cur < 20) break;
            sum(h, p.text(), p.color(), right - h.cur);
        }
        String by = ps.scanned() && proxied > 0 ? foundBy(ps.sources()) : "";
        if (!by.isEmpty()) h.last().tip(List.of(Paint.c("The scan found " + ps.results().size() + by)));
    }

    private record Part(String text, int color) {}

    static String reason(PluginClues.Clue c) {
        if (c.source() == PluginClues.Source.COMMAND) return (c.sure() ? "by command " : "probably, by command ") + c.why();
        return c.sure() ? c.why() : "probably, " + c.why();
    }

    private static String also(List<PluginClues.Clue> clues, PluginClues.Clue shown) {
        if (shown.source() == PluginClues.Source.PACK) return "";
        for (PluginClues.Clue c : clues) if (c.source() == PluginClues.Source.PACK) return ", also in the resource pack";
        return "";
    }

    static PluginClues.Clue best(List<PluginClues.Clue> clues) {
        PluginClues.Clue out = null;
        for (PluginClues.Clue c : clues) {
            if (out == null || c.sure() && !out.sure() || c.sure() == out.sure() && c.source().ordinal() < out.source().ordinal()) out = c;
        }
        return out;
    }

    private static void findRows(Doc d, List<String> names, int w) {
        Set<String> packs = new java.util.HashSet<>();
        for (String n : names) if (PluginFinds.pack(n)) packs.add(n);
        names.sort(Comparator.comparing((String n) -> packs.contains(n)).thenComparing(String.CASE_INSENSITIVE_ORDER));
        boolean m1 = HontunTheme.modern1(), m2 = HontunTheme.modern2();
        int in = m1 ? 8 : m2 ? 9 : 10, nameW = 60, pillW = 40, pg = Paint.term() ? 12 : 6;
        for (String n : names) {
            PluginClues.Clue c = best(PluginClues.of(n));
            if (c == null) continue;
            nameW = Math.max(nameW, Paint.w(Paint.c(n)));
            pillW = Math.max(pillW, Paint.pillWidth(Paint.c(c.source().label), Paint.ACC, -1));
        }
        int px = in + Math.min(nameW, w * 3 / 10) + 10, rx = px + pillW + 10;
        Doc.Well well = m1 || m2 ? null : panel();
        int rows = 0;
        for (String n : names) {
            List<PluginClues.Clue> clues = PluginClues.of(n);
            PluginClues.Clue c = best(clues);
            if (c == null) continue;
            boolean pack = packs.contains(n);
            String cat = category(n), tag = cat.toLowerCase(Locale.ROOT), side = PluginFinds.side(n);
            boolean flag = !pack && !cat.equals(CATEGORIES[4]);
            Doc.Line l = new Doc.Line(m2 ? 15 : 20);
            l.text(in, n, pack ? Paint.sub() : flag ? Paint.acc() : Paint.text(), px - in - 8);
            l.pill(px, c.source().label, pack ? Paint.DIM : Paint.ACC, -1);
            int right = w - in, room = right - 8 - rx - 60;
            int flagW = flag ? Paint.pillWidth(Paint.c(tag), Paint.ACC, Paint.ANTICHEAT) + pg : 0;
            if (flag && flagW > room) flag = false;
            if (side != null && Paint.pillWidth(Paint.c(side), Paint.ACC, -1) > room - (flag ? flagW : 0)) side = null;
            if (flag) l.pill(right -= Paint.pillWidth(Paint.c(tag), Paint.ACC, Paint.ANTICHEAT), tag, Paint.ACC, Paint.ANTICHEAT);
            if (side != null) {
                if (flag) right -= pg;
                l.pill(right -= Paint.pillWidth(Paint.c(side), Paint.ACC, -1), side, Paint.ACC, -1);
            }
            if (right - 8 - rx >= 20) l.text(rx, reason(c) + also(clues, c), Paint.sub(), right - 8 - rx);
            Doc.Tip t = new Doc.Tip();
            tipName(t, n);
            if (!pack && !cat.equals(CATEGORIES[4])) t.line().text(0, cat, Paint.acc());
            clueLines(t, n, clues, false);
            l.tip = t;
            l.about(Doc.Subject.plugin(n));
            for (Doc.Span sp : l.spans) if (sp.clips()) sp.tip(t);
            if (m1) {
                l.card = true;
                d.add(l);
                continue;
            }
            l.rowBg = true;
            if (m2) {
                rowCard(d, l);
                continue;
            }
            if (rows++ > 0 && HontunTheme.smog()) {
                l.ruleTop = true;
                l.ruleX = 8;
            }
            well.inner.add(l);
        }
        if (well != null) d.add(close(well));
    }

    private static void rowCard(Doc d, Doc.Line l) {
        Doc.Well one = panel();
        one.inner.add(l);
        d.add(one);
        d.add(new Doc.Gap(3));
    }

    private static void tipName(Doc.Tip t, String name) {
        t.line().at(0).t(name, Paint.text(), Paint.tipMax());
    }

    private static void clueLines(Doc.Tip t, String name, List<PluginClues.Clue> clues, boolean listed) {
        List<PluginFinds.Way> ways = PluginFinds.ways(name);
        boolean sided = PluginFinds.proxy(name);
        if (sided) {
            int shown = Math.min(ways.size(), 8);
            for (PluginFinds.Way y : ways.subList(0, shown)) {
                t.line().t(y.channel(), Paint.sub()).sp(10).t(y.proxy() ? "the proxy" : "this server", Paint.acc());
            }
            if (ways.size() > shown) t.line().t((ways.size() - shown) + " more channels", Paint.dim());
        }
        for (PluginClues.Clue c : clues) {
            if (c.source() == PluginClues.Source.CHANNEL && (sided ? !ways.isEmpty() : listed)) continue;
            Doc.Line l = t.line().t(c.source().label, Paint.acc()).sp(6);
            int at = l.cur, room = Math.max(80, Paint.tipMax() - at - (c.proxy() ? Paint.w(Paint.c("the proxy")) + 6 : 0));
            List<String> parts = wrap(reason(c), room);
            if (!parts.isEmpty()) l.t(parts.getFirst(), Paint.sub(), room);
            if (c.proxy()) l.sp(6).t("the proxy", Paint.acc());
            for (int i = 1; i < parts.size(); i++) t.line().text(at, parts.get(i), Paint.sub(), room);
        }
    }

    private static String foundBy(Set<String> sources) {
        List<String> by = new ArrayList<>();
        if (sources.contains("tree")) by.add("the command tree");
        if (sources.contains("version")) by.add("/version suggestions");
        if (sources.contains("bypass")) by.add("the bypass");
        if (sources.contains("query")) by.add("Query");
        if (sources.contains("channels")) by.add("plugin channels");
        if (by.isEmpty()) return "";
        if (by.size() == 1) return " by " + by.getFirst();
        return " by " + String.join(", ", by.subList(0, by.size() - 1)) + " and " + by.getLast();
    }

    private interface ColumnCell<T> {
        void put(Doc.Line l, int x, T item, int max);
    }

    private static <T> void columns(Doc d, List<T> items, int w, Predicate<T> flagged, ColumnCell<T> cell) {
        int n = items.size(), rows = (n + 2) / 3;
        if (HontunTheme.modern1()) {
            int cw = (w - 12) / 3;
            for (int r = 0; r < rows; r++) {
                Doc.Box row = new Doc.Box(20);
                for (int c = 0; c < 3; c++) {
                    int i = c * rows + r;
                    if (i >= n) continue;
                    boolean flag = flagged.test(items.get(i));
                    int x = c * (cw + 6), tx = flag ? 10 : 7;
                    if (flag) row.put(new FlagCell(), x, 0, cw);
                    Doc.Line one = new Doc.Line(20);
                    one.card = !flag;
                    cell.put(one, tx, items.get(i), cw - tx - 4);
                    row.put(one, x, 0, cw);
                }
                d.add(row);
            }
            return;
        }
        int cw = (w - 20 - 32) / 3;
        boolean rules = rowRules();
        Doc.Well well = panel();
        for (int r = 0; r < rows; r++) {
            Doc.Line l = new Doc.Line(20);
            for (int c = 0; c < 3; c++) {
                int i = c * rows + r;
                if (i >= n) continue;
                int x = 10 + c * (cw + 16);
                if (r > 0 && rules) l.segs.add(new int[]{x, cw});
                cell.put(l, x, items.get(i), cw);
            }
            well.inner.add(l);
        }
        d.add(close(well));
    }

    private static void pluginGrid(Doc d, List<String> names, int w) {
        int pg = Paint.term() ? 12 : 6;
        columns(d, names, w, n -> !category(n).equals(CATEGORIES[4]), (l, x, name, max) -> {
            String cat = category(name);
            pluginCell(l, x, name, cat, !cat.equals(CATEGORIES[4]), max, pg);
        });
    }

    private static void pluginCell(Doc.Line l, int x, String name, String cat, boolean flag, int max, int pg) {
        String tag = cat.toLowerCase(Locale.ROOT);
        String side = PluginFinds.side(name);
        List<PluginClues.Clue> clues = PluginFinds.clues(name);
        int pw = flag ? Paint.pillWidth(Paint.c(tag), Paint.ACC, Paint.ANTICHEAT) + pg : 0;
        int sw = side != null ? Paint.pillWidth(Paint.c(side), Paint.ACC, -1) + pg : 0;
        if (max - pw - sw < 40) {
            side = null;
            sw = 0;
        }
        pw += sw;
        l.at(x).t(name, flag ? Paint.acc() : Paint.sub(), Math.max(20, max - pw));
        Doc.Subject about = Doc.Subject.plugin(name);
        l.last().about(about);
        String ver = PluginScanner.INSTANCE.version(name);
        ChannelPlugins.Hit hit = PluginScanner.INSTANCE.channelHit(name);
        Set<PluginScanner.Method> ms = PluginScanner.INSTANCE.methods(name);
        if (flag || ver != null || hit != null || !ms.isEmpty() || !clues.isEmpty()) {
            Doc.Tip t = new Doc.Tip();
            tipName(t, name);
            if (flag) t.line().text(0, cat, Paint.acc());
            if (!ms.isEmpty()) t.line().t("Found by ", Paint.dim()).t(PluginScanner.methodList(ms), Paint.acc());
            if (ver != null) t.line().t("Version ", Paint.dim()).t(ver, Paint.green()).t(" from Query", Paint.dim());
            clueLines(t, name, clues, hit != null);
            if (hit != null && !PluginFinds.proxy(name)) {
                t.line().t("Channel ", Paint.dim()).t(String.join(", ", hit.channels()), Paint.acc());
                if (!hit.possible().isEmpty()) t.line().t("Possible ", Paint.dim()).t(String.join(", ", hit.possible()), Paint.sub());
            }
            l.last().tip(t);
        }
        if (side != null) l.sp(pg).p(side, Paint.ACC, -1).last().about(about);
        if (flag) l.sp(pg).p(tag, Paint.ACC, Paint.ANTICHEAT).last().about(about);
    }

    static final class Tile extends Doc.Item {
        private final boolean on;

        Tile(int h, boolean on) {
            this.h = h;
            this.on = on;
        }

        @Override
        void draw(GuiGraphicsExtractor g, int ox, int oy, int mx, int my) {
            int bx = ox + x, by = oy + y;
            if (w <= 2) return;
            if (HontunTheme.modern2()) {
                HontunShapes.row(g, bx, by, w, h, on, false);
            } else if (HontunTheme.modern1()) {
                Paint.listCard(g, bx, by, w, h, on);
                if (on) g.fillGradient(bx, by + 1, bx + 3, by + h - 1, Paint.acc(), Paint.accLo());
            } else {
                int[] in = Paint.rowInset();
                Paint.panel(g, bx, by, w, h);
                if (on) Paint.row(g, bx + in[0], by + in[0], w - in[1], h - 2 * in[0], true, false);
            }
        }
    }

    private static final class FlagCell extends Doc.Item {
        FlagCell() { h = 20; }

        @Override
        void draw(GuiGraphicsExtractor g, int ox, int oy, int mx, int my) {
            int bx = ox + x, by = oy + y + 1, bh = h - 2;
            if (w <= 2) return;
            int fill = 0xFF23334B;
            g.fill(bx + 1, by, bx + w - 1, by + bh, fill);
            g.fill(bx, by + 1, bx + 1, by + bh - 1, fill);
            g.fill(bx + w - 1, by + 1, bx + w, by + bh - 1, fill);
            HontunCards.border(g, bx, by, w, bh, HontunTheme.argb(0x40, HontunTheme.overlay0()));
            g.fillGradient(bx, by + 1, bx + 3, by + 15, Paint.acc(), Paint.accLo());
        }
    }

    private static boolean matches(PlayerInfo p, String q) {
        String low = q.toLowerCase(Locale.ROOT);
        String n = p.getProfile().name().toLowerCase(Locale.ROOT);
        if (n.contains(low)) return true;
        if (name(p).getString().toLowerCase(Locale.ROOT).contains(low)) return true;
        String id = p.getProfile().id().toString();
        String nd = low.replace("-", "");
        return id.startsWith(low) || !nd.isEmpty() && id.replace("-", "").startsWith(nd);
    }

    private static boolean self(PlayerInfo p) {
        var me = mc().player;
        if (me == null) return false;
        UUID id = p.getProfile().id();
        if (id != null && id.equals(me.getUUID())) return true;
        String n = p.getProfile().name();
        return n != null && n.equalsIgnoreCase(me.getGameProfile().name());
    }

    private static Doc.Line playerRow(int i, int w) {
        Doc.Line l = new Doc.Line(20);
        if (HontunTheme.modern1()) {
            l.card = true;
            return l;
        }
        l.rowBg = true;
        if (Paint.vanilla()) {
            l.hx = 2;
            l.hw = -4;
        }
        if ((HontunTheme.smog() || HontunTheme.modern2()) && i > 0) {
            l.ruleTop = true;
            l.ruleX = 8;
            l.ruleW = w - 16;
        }
        return l;
    }

    private static void players(ServerInfoScreen s, Doc d, int w) {
        List<PlayerInfo> all = tab();
        String q = s.query == null ? "" : s.query.trim(), ql = q.toLowerCase(Locale.ROOT);
        List<PlayerInfo> shown = new ArrayList<>();
        for (PlayerInfo p : all) if (q.isEmpty() || matches(p, q)) shown.add(p);
        PlayerRoster roster = PlayerRoster.INSTANCE;
        boolean running = roster.running(), scanned = roster.finished() && !running;
        Set<String> inTab = new LinkedHashSet<>();
        for (PlayerInfo p : all) if (p.getProfile().name() != null) inTab.add(p.getProfile().name().toLowerCase(Locale.ROOT));
        List<String> hidAll = new ArrayList<>(), hidden = new ArrayList<>();
        if (scanned) for (String n : roster.hidden()) if (!inTab.contains(n.toLowerCase(Locale.ROOT))) hidAll.add(n);
        for (String n : hidAll) if (q.isEmpty() || n.toLowerCase(Locale.ROOT).contains(ql)) hidden.add(n);
        List<ChatWatch.Seen> chatAll = chatPlayers(all, inTab, hidAll), chatted = new ArrayList<>();
        for (ChatWatch.Seen c : chatAll) if (q.isEmpty() || c.name().toLowerCase(Locale.ROOT).contains(ql) || c.id().toString().startsWith(ql)) chatted.add(c);
        int total = all.size() + hidAll.size() + chatAll.size();

        boolean smog = HontunTheme.smog(), m2 = HontunTheme.modern2(), m1 = HontunTheme.modern1(), term = Paint.term(), va = Paint.vanilla();
        boolean hv = !term && HontunTheme.hvanilla(), rowBtn = m2 || m1 || smog;
        String label = running ? "Scanning" : scanned ? "Scan again" : "Find hidden players";
        int icon = running || roster.finished() ? Paint.REFRESH : Paint.PLAYERS, bwMax = 0;
        for (String l : new String[]{"Find hidden players", "Scan again", "Scanning"}) bwMax = Math.max(bwMax, btnW(l));
        int bw = m1 ? bwMax : btnW(label);
        Runnable act = running ? null : roster::run;

        Doc.Line h = title(d, "Players");
        int room = w - (rowBtn ? 0 : bw + 8);
        String base = all.isEmpty() ? "Nobody in the tab list" : all.size() + " in the tab list, avg ping " + avgPing(all) + " ms";
        if (q.isEmpty()) {
            sum(h, base, Paint.dim(), room - h.cur);
        } else {
            sum(h, base + ", ", Paint.dim(), room - h.cur);
            sum(h, (shown.size() + hidden.size() + chatted.size()) + " of " + total + " shown", Paint.sub(), room - h.cur);
        }
        if (!rowBtn) d.buttons.add(new Doc.Btn(label, h, 0, bw, act, icon));

        gapTo(d, blockTop());
        if (scanned && roster.skipped() > 0) note(d, roster.skipped() + " more suggested names were not checked (over 1000), see " + Oversize.where(PlayerRoster.OVERSIZE));
        int fh = m1 ? 16 : 18;
        Doc.Gap field = new Doc.Gap(fh);
        d.add(field);
        d.searchAnchor = field;
        d.searchX = 0;
        d.searchH = fh;
        d.searchW = rowBtn ? Math.max(40, w - bwMax - (m1 ? 6 : 8)) : w;
        if (rowBtn) d.buttons.add(new Doc.Btn(label, field, 0, bw, act, icon));
        d.add(new Doc.Gap(t6(8, 8, 8, 8, 10, 6)));

        int nameX = sx(t6(10, 12, 8, 10, 10, 10), w), accX = sx(t6(254, 300, 266, 300, 380, 340), w);
        int gmX = sx(t6(326, 362, 344, 380, 450, 450), w), pingX = sx(t6(404, 432, 412, 470, 528, 560), w);
        int uuidX = sx(t6(482, 504, 478, 570, 598, 670), w);
        Doc.Line hd = new Doc.Line(t6(18, 16, 13, 14, 18, 17));
        String[] heads = {"Player", "Account", "Gamemode", "Ping", "UUID"};
        int[] hx = {nameX, accX, gmX, pingX, uuidX};
        int hdy = t6(5, 3, 0, 2, 4, 3);
        for (int i = 0; i < heads.length; i++) hd.small(hx[i], heads[i], Paint.dim()).last().dy(hdy);
        if (smog) {
            hd.ruleBottom = true;
            hd.ruleX = 8;
            hd.ruleW = w - 16;
        } else if (term || va) {
            hd.ruleBottom = true;
        }
        hd.strip = hv;

        Doc.Well panel = null;
        if (smog || m2 || term || hv) {
            panel = new Doc.Well();
            panel.style = Doc.PANEL;
        }
        List<Doc.Item> into = panel != null ? panel.inner : d.full;
        if (hv) d.add(hd);
        else into.add(hd);
        if (m2) {
            Doc.Sep r = new Doc.Sep(0, 0, Doc.RULE);
            r.inset = 8;
            into.add(r);
        }

        int nameGap = t6(8, 8, 8, 8, 10, 12), youGap = t6(5, 6, 5, 5, 6, 12), hidGap = t6(6, 6, 6, 6, 6, 12);
        int pingGap = term ? 6 : 4, uuidGap = term ? 6 : 5;
        boolean bars = smog || hv || term;
        int n = 0;
        for (PlayerInfo p : shown) {
            Doc.Line l = playerRow(n++, w);
            UUID id = p.getProfile().id();
            boolean me = self(p);
            l.face(nameX, p.getSkin());
            int youW = me ? youGap + Paint.pillWidth(Paint.c("You"), Paint.ACC, -1) : 0;
            l.at(nameX + 9).r(clipRaw(name(p), Math.max(20, accX - nameGap - nameX - 9 - youW)), Paint.text());
            if (me) l.sp(youGap).p("You", Paint.ACC, -1);
            l.pill(accX, account(id), Paint.NORMAL, -1);
            String gm = gamemode(p);
            if (!gm.isEmpty()) l.text(gmX, gm, Paint.sub());
            int lat = p.getLatency(), lit = Paint.pingLit(lat);
            l.at(pingX);
            if (bars) l.bars(lit);
            else l.sprite(pingX, Identifier.withDefaultNamespace(lit == 0 ? "server_list/unreachable" : "server_list/ping_" + lit), 10, 8).sp(10);
            l.sp(pingGap);
            if (lat >= 0) l.t(lat + " ms", Paint.sub());
            else l.t("Unknown", Paint.dim());
            if (id != null) {
                String full = id.toString();
                Runnable copy = () -> s.copy(full);
                List<Component> ct = List.of(Paint.c(full), Paint.c("Click to copy"));
                l.at(uuidX).t(shortUuid(id), Paint.sub());
                l.last().on(copy).key(full).tip(ct);
                l.at(Math.max(l.cur, uuidX + 56)).sp(uuidGap).i(Paint.COPY, Paint.dim());
                l.last().on(copy).key(full).tip(ct);
            }
            l.tip = playerTip(p);
            l.about(Doc.Subject.player(p.getProfile().name(), id));
            into.add(l);
        }
        int box = term ? TerminalWidgets.empty() : HontunTheme.argb(0xFF, HontunTheme.surface2());
        int hidW = hidGap + Paint.pillWidth(Paint.c("Hidden"), Paint.DIM, -1);
        for (String name : hidden) {
            Doc.Line l = playerRow(n++, w);
            l.box(nameX, 8, 8, box);
            l.at(nameX + 9).t(name, Paint.sub(), Math.max(20, accX - nameGap - nameX - 9 - hidW));
            l.sp(hidGap).p("Hidden", Paint.DIM, -1);
            l.about(Doc.Subject.player(name, null));
            String src = roster.sourceLabel(name);
            l.at(accX).t(src.isEmpty() ? "Not in the tab list" : "Found by " + src, Paint.dim(), Math.max(20, w - accX));
            into.add(l);
        }
        int chatW = hidGap + Paint.pillWidth(Paint.c("Chat"), Paint.DIM, -1);
        for (ChatWatch.Seen c : chatted) {
            Doc.Line l = playerRow(n++, w);
            l.box(nameX, 8, 8, box);
            l.at(nameX + 9).t(c.name(), Paint.sub(), Math.max(20, accX - nameGap - nameX - 9 - chatW));
            l.sp(hidGap).p("Chat", Paint.DIM, -1);
            l.about(Doc.Subject.player(c.name(), c.id()));
            l.pill(accX, account(c.id()), Paint.NORMAL, -1);
            l.text(gmX, "Seen in chat", Paint.dim(), Math.max(20, uuidX - 8 - gmX));
            String full = c.id().toString();
            List<Component> ct = List.of(Paint.c(full), Paint.c("Click to copy"));
            l.at(uuidX).t(shortUuid(c.id()), Paint.sub());
            l.last().on(() -> s.copy(full)).key(full).tip(ct);
            l.at(Math.max(l.cur, uuidX + 56)).sp(uuidGap).i(Paint.COPY, Paint.dim());
            l.last().on(() -> s.copy(full)).key(full).tip(ct);
            l.tip = Doc.Tip.of(List.of(Paint.c(c.name()), Paint.c("A chat message named this player, but the tab list does not have them."), Paint.c("They can be hidden, on another server or offline.")));
            into.add(l);
        }
        if (n == 0) {
            Doc.Line l = new Doc.Line(20).at(nameX);
            if (q.isEmpty()) {
                l.t("Nobody in the tab list", Paint.dim());
            } else {
                l.t("No player matches \"", Paint.dim()).t(q, Paint.sub(), Math.max(20, w / 3)).t("\". ", Paint.dim());
                linkT(l, "Clear the search", s::clearSearch);
                l.t(" to see all " + total + ".", Paint.dim());
            }
            into.add(l);
        }
        if (panel != null) d.add(panel);
        if (va) d.add(new Doc.Sep(2, 0, Doc.RULE_F));

        d.add(new Doc.Gap(t6(7, 10, 10, 10, 8, 6)));
        int kw = kw(ServerInfoScreen.Page.PLAYERS), gap = kvGap();
        List<Doc.Line> facts = new ArrayList<>();
        Doc.Line yl = next(facts, "You", kw);
        Matcher pm = PERM.matcher(ServerInfoScreen.perms == null ? "" : ServerInfoScreen.perms.strip());
        if (pm.matches()) {
            int lv = -1;
            try { lv = Integer.parseInt(pm.group(1)); } catch (NumberFormatException ignored) {}
            yl.t("Permission level " + pm.group(1), Paint.sub()).t(" (", Paint.sub());
            int close = Paint.w(Paint.c(")"));
            yl.t(pm.group(2), lv >= 2 ? Paint.acc() : Paint.sub(), Math.max(20, w - yl.cur - close)).t(")", Paint.sub());
        } else {
            yl.t("Unknown", Paint.sub());
        }
        if (running) {
            next(facts, "Suggestion roster", kw).t("Asking /msg, /tell, /tpa and similar commands for names", Paint.dim(), w - kw);
        } else if (scanned) {
            Doc.Line rl = next(facts, "Suggestion roster", kw);
            int found = roster.found().size(), hn = hidAll.size();
            if (found == 0) {
                rl.t("None", Paint.sub()).sp(gap);
                rl.t("the server exposed no player-name suggestions", Paint.dim(), Math.max(20, w - rl.cur));
            } else {
                rl.t(String.valueOf(found), Paint.sub()).t(found == 1 ? " name, " : " names, ", Paint.dim());
                if (hn > 0) rl.t(String.valueOf(hn), Paint.sub()).t(" not in the tab list", Paint.dim());
                else rl.t("all in the tab list", Paint.dim());
            }
            int fq = roster.fromQuery();
            if (fq > 0) {
                Doc.Line fl = next(facts, "From Query", kw);
                fl.t(String.valueOf(fq), Paint.sub()).t(fq == 1 ? " name the suggestions did not give" : " names the suggestions did not give", Paint.dim(), Math.max(20, w - fl.cur));
            }
        }
        for (Doc.Line r : facts) d.add(r);
        d.add(new Doc.Gap(t6(8, 10, 10, 10, 10, 6)));
        d.add(new Doc.Note(Paint.INFO, Paint.dim(), Paint.sm("The hidden-player search asks message commands for names, so it can miss players."),
                Paint.dim(), m2 ? sx(300, w) : 0));
    }

    private static List<ChatWatch.Seen> chatPlayers(List<PlayerInfo> tab, Set<String> inTab, List<String> hidden) {
        List<ChatWatch.Seen> seen = ChatWatch.players();
        if (seen.isEmpty()) return seen;
        Set<UUID> ids = new java.util.HashSet<>();
        for (PlayerInfo p : tab) ids.add(p.getProfile().id());
        if (mc().player != null) ids.add(mc().player.getUUID());
        Set<String> names = new java.util.HashSet<>(inTab);
        for (String h : hidden) names.add(h.toLowerCase(Locale.ROOT));
        if (mc().player != null) names.add(mc().player.getGameProfile().name().toLowerCase(Locale.ROOT));
        List<ChatWatch.Seen> out = new ArrayList<>();
        for (ChatWatch.Seen c : seen) if (!ids.contains(c.id()) && names.add(c.name().toLowerCase(Locale.ROOT))) out.add(c);
        return out;
    }

    private record SkinInfo(String hash, boolean signed, String profileName, boolean premium) {}

    private static final Map<Property, SkinInfo> SKINS = new WeakHashMap<>();

    private static SkinInfo skinInfo(PlayerInfo p) {
        Property pr;
        try {
            var list = p.getProfile().properties().get("textures");
            if (list == null || list.isEmpty()) return null;
            pr = list.iterator().next();
        } catch (Throwable t) {
            return null;
        }
        return pr == null ? null : SKINS.computeIfAbsent(pr, ServerPages::readSkin);
    }

    private static SkinInfo readSkin(Property pr) {
        String hash = null, pname = null;
        boolean premium = false, signed = false;
        try {
            JsonObject o = JsonParser.parseString(new String(Base64.getDecoder().decode(pr.value()), StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject tx = o.has("textures") && o.get("textures").isJsonObject() ? o.getAsJsonObject("textures") : null;
            JsonObject sk = tx != null && tx.has("SKIN") && tx.get("SKIN").isJsonObject() ? tx.getAsJsonObject("SKIN") : null;
            if (sk != null && sk.has("url") && sk.get("url").isJsonPrimitive()) {
                String url = sk.get("url").getAsString();
                String seg = url.substring(url.lastIndexOf('/') + 1);
                if (!seg.isBlank()) hash = seg;
            }
            if (o.has("profileName") && o.get("profileName").isJsonPrimitive()) pname = o.get("profileName").getAsString();
            if (o.has("profileId") && o.get("profileId").isJsonPrimitive()) {
                String pid = o.get("profileId").getAsString().replace("-", "");
                premium = pid.length() > 12 && pid.charAt(12) == '4';
            }
        } catch (Throwable ignored) {
        }
        try { signed = pr.hasSignature(); } catch (Throwable ignored) {}
        return new SkinInfo(hash, signed, pname == null || pname.isBlank() ? null : pname, premium);
    }

    private static String skinModel(PlayerInfo p) {
        try { return cap(p.getSkin().model().getSerializedName()); } catch (Throwable t) { return ""; }
    }

    private static Doc.Tip playerTip(PlayerInfo p) {
        UUID id = p.getProfile().id();
        String name = p.getProfile().name(), acc = account(id), team = null;
        try { if (p.getTeam() != null) team = p.getTeam().getName(); } catch (Throwable ignored) {}
        SkinInfo sk = skinInfo(p);
        List<String> keys = new ArrayList<>(List.of("UUID", "Account", "List order", "Chat key", "Hat layer"));
        if (team != null) keys.add("Team");
        if (sk != null) keys.add("Skin");
        int kw = 54;
        if (!HontunTheme.smog()) {
            int m = 0;
            for (String k : keys) m = Math.max(m, Paint.w(Paint.c(k)));
            kw = m + 8;
        }
        Doc.Tip t = new Doc.Tip();
        t.keyRow("UUID", kw).t(id != null ? id.toString() : "Unknown", Paint.sub());
        Doc.Line al = t.keyRow("Account", kw).t(acc, Paint.sub());
        if ("Cracked".equals(acc) && name != null && id.equals(UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8)))) {
            al.t(", matches ", Paint.dim()).t("OfflinePlayer:" + name, Paint.sub());
        }
        if (team != null) t.keyRow("Team", kw).t(team, Paint.sub());
        t.keyRow("List order", kw).t(String.valueOf(p.getTabListOrder()), Paint.sub());
        t.keyRow("Chat key", kw).t(p.hasVerifiableChat() ? "Present" : "None", Paint.sub());
        if (sk != null) {
            List<String> parts = new ArrayList<>();
            String model = skinModel(p);
            if (!model.isEmpty()) parts.add(model);
            if (sk.hash() != null) parts.add(sk.hash().length() > 12 ? sk.hash().substring(0, 12) + "…" : sk.hash());
            parts.add(sk.signed() ? "signed" : "unsigned");
            t.keyRow("Skin", kw).t(String.join(", ", parts), Paint.sub());
            if (sk.profileName() != null) {
                t.keyRow("", kw).t("From the " + (sk.premium() ? "premium" : "offline") + " profile ", Paint.dim()).t(sk.profileName(), Paint.sub());
            }
        }
        t.keyRow("Hat layer", kw).t(p.showHat() ? "On" : "Off", Paint.sub());
        return t;
    }

    private static Doc.Line next(List<Doc.Line> rows, String key, int kw) {
        Doc.Line l = kvRow(key, kw, !rows.isEmpty());
        rows.add(l);
        return l;
    }

    private static String chatReportsValue() {
        return WorldInfo.chatUnsigned ? "Prevented, chat not signed"
                : WorldInfo.chatSigned ? "Possible, chat signed"
                : WorldInfo.secureChat ? "Secure chat on, no chat seen yet" : "No chat seen yet";
    }

    private static void coordspoof(List<Doc.Line> rows, int kw, int vw) {
        String src = Coordspoof.live(PluginScanner.INSTANCE.scanned() ? PluginScanner.INSTANCE.results() : null);
        if (src != null) {
            next(rows, "Coord spoof", kw).t("Yes", Paint.red(), vw);
        } else {
            next(rows, "Coord spoof", kw).t("No", Paint.sub(), vw);
        }
    }

    private static void world(ServerInfoScreen s, Doc d, int w) {
        var lvl = mc().level;
        String dim = or(WorldInfo.dimension, lvl != null ? lvl.dimension().identifier().toString() : null);
        List<String> levels;
        synchronized (WorldInfo.levels) { levels = new ArrayList<>(WorldInfo.levels); }
        String at = lvl != null ? lvl.dimension().identifier().toString() : dim;
        int kw = kw(ServerInfoScreen.Page.WORLD), gap = kvGap(), vw = w - kw;
        List<Doc.Line> rows = new ArrayList<>();
        if (levels.isEmpty()) {
            Doc.Line h = title(d, "World");
            if (dim != null) {
                sum(h, "You are in ", Paint.dim(), 0);
                sum(h, dim, Paint.sub(), w - h.cur);
            }
        } else {
            worlds(d, levels, at, w);
            if (at != null) next(rows, "You are in", kw).t(at, Paint.sub(), vw);
        }
        mapRow(rows, at, kw, gap, w);
        if (lvl != null) {
            next(rows, "Difficulty", kw).t(lvl.getDifficulty().getDisplayName().getString(), Paint.sub(), vw);
            next(rows, "Day", kw).t(String.valueOf(lvl.getOverworldClockTime() / 24000L), Paint.sub());
            coordspoof(rows, kw, vw);
        }
        String tps = fmtTps();
        if (tps != null) next(rows, "Tick rate", kw).t(tps, Paint.sub());
        if (WorldInfo.captured) {
            Doc.Line mp = next(rows, "Max players", kw).t(String.valueOf(WorldInfo.maxPlayers), Paint.sub());
            ServerData sd = mc().getCurrentServer();
            if (sd != null && sd.players != null && sd.players.max() != WorldInfo.maxPlayers) {
                mp.sp(gap).t("the server list says " + sd.players.max(), Paint.dim());
            }
            next(rows, "Render distance", kw).t(WorldInfo.chunkRadius + " chunks", Paint.sub());
            next(rows, "Simulation distance", kw).t(WorldInfo.simulationDistance + " chunks", Paint.sub());
            next(rows, "Hardcore", kw).t(WorldInfo.hardcore ? "On" : "Off", Paint.sub());
            next(rows, "Secure chat", kw).t(WorldInfo.secureChat ? "On" : "Off", Paint.sub());
            next(rows, "Chat reports", kw).t(chatReportsValue(), Paint.sub(), vw).last().tip(List.of(Paint.c("Chat reports"),
                    Paint.c(WorldInfo.chatUnsigned ? "Player chat arrives without signatures, so it cannot be reported (No Chat Reports / FreedomChat)."
                            : WorldInfo.chatSigned ? "Player chat arrives signed, so Mojang chat reporting works."
                            : "No player chat seen yet on this server."),
                    Paint.c(WorldInfo.secureChat ? "The server enforces secure chat." : "The server does not enforce secure chat.")));
            ChatWatch.Format format = ChatWatch.format();
            next(rows, "Chat format", kw).t(format == ChatWatch.Format.PLUGIN ? "Changed by a plugin" : format == ChatWatch.Format.VANILLA ? "Vanilla" : "Unknown, no player chat seen yet",
                    format == ChatWatch.Format.UNKNOWN ? Paint.dim() : Paint.sub(), vw).last().tip(List.of(Paint.c("Chat format"), Paint.c(switch (format) {
                case PLUGIN -> "Paper marked a player message as rewritten, so a chat plugin runs here. The mark does not say which one.";
                case VANILLA -> "Player messages arrive in the vanilla format.";
                default -> "It shows as soon as a player writes. Plugins that resend chat as server messages leave no mark.";
            })));
        }
        List<String> packs;
        synchronized (VersionKeeper.knownPacks) { packs = new ArrayList<>(VersionKeeper.knownPacks); }
        if (!packs.isEmpty()) {
            Doc.Line pl = next(rows, packs.size() > 1 ? "Data packs" : "Data pack", kw);
            int ell = Paint.w(Paint.c("…")) + 10;
            for (int i = 0; i < packs.size(); i++) {
                Matcher m = PACK.matcher(packs.get(i));
                boolean ok = m.matches();
                String id = ok ? m.group(1) : packs.get(i), ver = ok ? m.group(2) : null;
                int need = (i > 0 ? 10 : 0) + Paint.w(Paint.c(id)) + (ver != null ? gap + Paint.w(Paint.c(ver)) : 0);
                if (i > 0 && pl.cur + need > w - (i < packs.size() - 1 ? ell : 0)) {
                    pl.sp(10).t("…", Paint.dim());
                    List<Component> tip = new ArrayList<>();
                    tip.add(Paint.c(packs.size() + " data packs"));
                    for (String p : packs) tip.add(Paint.c(p));
                    pl.tip(tip);
                    break;
                }
                if (i > 0) pl.sp(10);
                pl.t(id, Paint.sub(), i == 0 ? Math.max(20, vw - (ver != null ? gap + Paint.w(Paint.c(ver)) : 0)) : 0);
                if (ver != null) pl.sp(gap).t(ver, Paint.dim());
            }
        }
        if (WorldInfo.captured) {
            String seed = String.valueOf(WorldInfo.hashedSeed);
            List<Component> tip = List.of(Paint.c(seed), Paint.c("Click to copy"));
            Doc.Line sl = next(rows, "Hashed seed", kw).t(seed, Paint.sub());
            sl.last().on(() -> s.copy(seed)).key(seed).tip(tip);
            sl.sp(gap).i(Paint.COPY, Paint.dim());
            sl.last().on(() -> s.copy(seed)).key(seed).tip(tip);
        }
        if (rows.isEmpty()) return;
        boolean va = Paint.vanilla();
        if (levels.isEmpty()) gapTo(d, va ? 38 : t6(24, 34, 32, 36, 40, 28));
        if (va) d.add(new Doc.Sep(2, 0, Doc.RULE));
        for (Doc.Line r : rows) d.add(r);
        if (va) d.add(new Doc.Sep(2, 0, Doc.RULE_F));
    }

    private static final int MAX_WORLD_ROWS = 40;

    private static void worlds(Doc d, List<String> levels, String at, int w) {
        List<WorldNames.World> worlds = new ArrayList<>(WorldNames.group(levels));
        Changes.Since since = Changes.current();
        Changes.Change changed = since == null ? null : since.of(Changes.Kind.WORLDS);
        Set<String> added = changed == null || since.before().levels().size() >= LogModel.MAX_LIST ? Set.of() : Set.copyOf(changed.added());
        worlds.sort(Comparator.comparing((WorldNames.World x) -> x.known() == null));
        Doc.Line h = title(d, "Worlds on this server");
        sum(h, levels.size() == 1 ? "1" : levels.size() + ", also the ones you cannot enter", Paint.dim(), Math.max(20, w - h.cur));
        gapTo(d, t6(22, 30, 28, 34, 36, 28));
        int iw = Paint.iconW(Paint.WORLD), rh = Paint.vanilla() ? 20 : 18, shown = Math.min(worlds.size(), MAX_WORLD_ROWS);
        int px = Math.max(110, sx(180, w));
        for (WorldNames.World x : worlds.subList(0, shown)) {
            boolean here = at != null && x.ids().contains(at), fresh = x.ids().stream().anyMatch(added::contains);
            int in = here ? 14 : 8, nx = in + (iw > 0 ? iw + 6 : 0);
            String with = x.with(), right = x.known() == null ? with : with.isEmpty() ? x.known().kind() : x.known().kind() + ", " + with;
            if (fresh) right = "new since " + day(since.at());
            int rw = right.isEmpty() ? 0 : Math.min(Paint.w(Paint.c(right)), w / 3), rx = w - 10 - rw;
            Doc.Line l = new Doc.Line(rh);
            if (iw > 0) l.icon(in, Paint.WORLD, here ? Paint.acc() : Paint.dim());
            l.text(nx, x.name(), here ? Paint.acc() : Paint.text(), Math.max(20, (x.known() == null ? rx : px) - 8 - nx));
            if (x.known() != null && rx - 8 - px > 60) {
                l.at(px).t("probably ", Paint.dim()).t(x.known().plugin(), Paint.text(), Math.max(20, rx - 8 - l.cur));
            }
            if (rw > 0) l.text(rx, right, fresh ? Paint.green() : x.known() != null ? Paint.sub() : Paint.dim(), rw);
            List<Component> tip = new ArrayList<>();
            for (String id : x.ids()) tip.add(Paint.c(id));
            if (here) tip.add(Paint.c("You are here"));
            if (x.known() != null) tip.add(Paint.c("Probably " + x.known().plugin() + ", its worlds are usually named like this"));
            if (fresh) tip.add(Paint.c("It was not here on your last visit"));
            l.tip(tip);
            Doc.Box row = new Doc.Box(rh);
            row.put(new Tile(rh, here), 0, 0, w);
            row.put(l, 0, 0, w);
            d.add(row);
            d.add(new Doc.Gap(4));
        }
        if (worlds.size() > shown) {
            List<Component> tip = new ArrayList<>();
            for (WorldNames.World x : worlds.subList(shown, Math.min(worlds.size(), shown + 30))) tip.add(Paint.c(x.name()));
            Doc.Line more = new Doc.Line(12).text(0, (worlds.size() - shown) + " more", Paint.dim());
            more.tip(tip);
            d.add(more);
        }
        d.add(new Doc.Sep(12, 5, HontunTheme.smog() ? Doc.FADE : Doc.RULE));
        generator(d, w);
        d.add(new Doc.Sep(12, 5, HontunTheme.smog() ? Doc.FADE : Doc.RULE));
    }

    private static Registry<?> biomesOf;
    private static Map<String, Integer> biomes = Map.of();

    private static Map<String, Integer> customBiomes() {
        var lvl = mc().level;
        if (lvl == null) return Map.of();
        try {
            Registry<?> registry = lvl.registryAccess().lookupOrThrow(Registries.BIOME);
            if (registry != biomesOf) {
                Map<String, Integer> out = new java.util.TreeMap<>();
                for (Identifier id : registry.keySet()) {
                    String ns = id.getNamespace();
                    if (!ns.equals("minecraft") && (out.size() < 256 || out.containsKey(ns))) out.merge(ns, 1, Integer::sum);
                }
                biomes = out;
                biomesOf = registry;
            }
            return biomes;
        } catch (Throwable t) {
            return Map.of();
        }
    }

    private static void generator(Doc d, int w) {
        Map<String, Integer> custom = customBiomes();
        int kx = Math.max(sx(92, w), Paint.w(Paint.c("Generator")) + 10), total = 0;
        List<String> named = new ArrayList<>(), spaces = new ArrayList<>();
        for (Map.Entry<String, Integer> e : custom.entrySet()) {
            total += e.getValue();
            String pack = PluginNames.dataPack(e.getKey());
            if (pack == null) spaces.add(e.getKey());
            else if (!named.contains(pack)) named.add(pack);
        }
        String biome = null;
        try {
            if (mc().level != null && mc().player != null) biome = mc().level.getBiome(mc().player.blockPosition()).unwrapKey().map(k -> k.identifier().getPath()).orElse(null);
        } catch (Throwable ignored) {
        }
        Doc.Line g = new Doc.Line(14).text(0, "Generator", Paint.dim()).at(kx);
        if (!named.isEmpty()) g.t(String.join(", ", named), Paint.acc(), Math.max(40, w / 3)).sp(10);
        else g.t(spaces.isEmpty() ? "Unknown" : "Custom biomes", spaces.isEmpty() ? Paint.sub() : Paint.acc()).sp(10);
        String text = total == 0 ? "all biomes are vanilla" : plural(total, "custom biome", "custom biomes") + (named.isEmpty() ? " from " + String.join(", ", spaces.subList(0, Math.min(3, spaces.size()))) : "");
        g.t(text + (biome == null ? "" : ", you are in "), Paint.sub(), Math.max(20, w - g.cur));
        if (biome != null && w - g.cur > 20) g.t(biome, Paint.text(), w - g.cur);
        if (total > 0) {
            List<Component> tip = new ArrayList<>(List.of(Paint.c("Biomes the server added")));
            int n = 0;
            for (Map.Entry<String, Integer> e : custom.entrySet()) if (n++ < 20) tip.add(Paint.c(e.getKey() + ": " + e.getValue()));
            g.tip(tip);
        }
        d.add(g);
        if (total == 0) return;
        d.add(new Doc.Line(14).text(0, "Seed map", Paint.dim()).text(kx, named.isEmpty() ? "Biomes are custom, the map from the seed may not match"
                : "Terrain is custom, structures from the seed may not match", Paint.yellow(), Math.max(20, w - kx)));
    }

    private static void mapRow(List<Doc.Line> rows, String world, int kw, int gap, int w) {
        String id = WorldIds.of(world);
        if (id == null) return;
        Changes.MapTale tale = Changes.map(world, id);
        Doc.Line l = next(rows, "Map ID", kw).t(id, Paint.sub(), Math.max(20, (w - kw) / 2));
        l.last().tip(List.of(Paint.c("Map ID"), Paint.c("The server sends it to map mods, so each world keeps its own map."), Paint.c("The same ID on two servers usually means the same world.")));
        if (tale.same() != null) {
            String name = tale.same().knownName();
            l.sp(gap + 4).t("Same map as " + (name.isEmpty() ? tale.same().label() : name), Paint.acc(), Math.max(20, w - l.cur - gap - 4));
        }
        if (tale.newSince() > 0L && w - l.cur > 40) l.sp(gap + 4).t("New map since " + day(tale.newSince()), Paint.green(), Math.max(20, w - l.cur - gap - 4));
    }

    private static int toneCol(Defenses.Tone t) {
        return switch (t) {
            case GOOD -> Paint.green();
            case WARN -> Paint.yellow();
            case BAD -> Paint.red();
            default -> Paint.sub();
        };
    }

    private static void seedWorldSeedRow(ServerInfoScreen s, List<Doc.Line> rows, int kw, int gap, int vw) {
        SeedInfo.CrackState cs = SeedInfo.stateHere();
        SeedMemory.Known known = SeedMemory.now();
        String label = switch (cs) {
            case VERIFIED, FULL -> "verified";
            case UNVERIFIED -> "unverified";
            case SPOOFED -> "spoofed";
            case RUNNING -> "computing, " + percent(SeedInfo.crackProgress(), SeedInfo.crackTotal());
            case NARROWED -> "narrowed " + SeedInfo.narrowedCount();
            case FAILED -> "failed";
            default -> SeedInfo.hashedPresent() ? "not cracked" : "waiting for seed";
        };
        int tone = switch (cs) {
            case VERIFIED, FULL -> toneCol(Defenses.Tone.GOOD);
            case SPOOFED, FAILED -> toneCol(Defenses.Tone.BAD);
            case UNVERIFIED, NARROWED -> toneCol(Defenses.Tone.WARN);
            default -> Paint.sub();
        };
        if (known != null) {
            String seed = String.valueOf(known.seed());
            label = (known.verified() ? "verified, " : "probably, ") + known.when();
            List<Component> tip = List.of(Paint.c("World seed"), Paint.c(seed), Paint.c(label), Paint.c("Click to copy"));
            Doc.Line sl = next(rows, "World seed", kw).t(seed, known.verified() ? Paint.green() : Paint.yellow());
            sl.last().on(() -> s.copy(seed)).key(seed).tip(tip);
            sl.sp(gap).i(Paint.COPY, Paint.dim());
            sl.last().on(() -> s.copy(seed)).key(seed).tip(tip);
            sl.sp(gap).t("(" + label + ")", Paint.dim());
        } else {
            Doc.Line l = next(rows, "World seed", kw).t(label, tone, vw);
            l.last().tip(List.of(Paint.c("World seed"), Paint.c(cs != SeedInfo.crackState() || SeedInfo.crackDetail().isEmpty() ? label : SeedInfo.crackDetail())));
            boolean run = SeedSolver.INSTANCE.running();
            if (!run && !SeedMemory.ready()) return;
            linkT(l.sp(gap + 4), run ? "Stop" : "Compute", () -> {
                if (run) {
                    SeedSolver.INSTANCE.cancelAll();
                    SeedInfo.setCrackState(SeedInfo.CrackState.IDLE, "");
                } else SeedSolver.INSTANCE.start();
                s.rebuild();
            });
            l.last().tip(List.of(Paint.c(run ? "Stop computing the seed" : "Compute the seed from bedrock"), Paint.c("It uses half of your processor and can take a long time."),
                    Paint.c("The result is saved for this server.")));
        }
    }

    private static String percent(long done, long total) {
        return total <= 0L ? "0%" : String.format(Locale.ROOT, "%.1f%%", 100d * Math.min(done, total) / total);
    }

    private static void seedBedrockRow(List<Doc.Line> rows, int band, int kw, int vw) {
        if (SeedInfo.cols(band) < 256) return;
        Defenses.Verdict v = Defenses.bedrock(band);
        next(rows, Defenses.label(band) + " bedrock", kw).t(v.label(), toneCol(v.tone()), vw)
                .last().tip(List.of(Paint.c(Defenses.label(band) + " bedrock"), Paint.c(v.detail())));
    }

    private static void seed(ServerInfoScreen s, Doc d, int w) {
        Defenses.Verdict prot = Defenses.protection();
        Doc.Line h = title(d, "Seed");
        sum(h, "Protection: ", Paint.dim(), 0);
        sum(h, prot.label(), toneCol(prot.tone()), w - h.cur);
        int kw = kw(ServerInfoScreen.Page.SEED), gap = kvGap(), vw = w - kw;
        List<Doc.Line> rows = new ArrayList<>();

        next(rows, "Protection", kw).t(prot.label(), toneCol(prot.tone()), vw)
                .last().tip(List.of(Paint.c("Seed protection"), Paint.c(prot.detail())));

        Defenses.Verdict hv = Defenses.hashed();
        if (SeedInfo.hashedPresent() && SeedInfo.hashedSeed() != 0L) {
            String seed = String.valueOf(SeedInfo.hashedSeed());
            List<Component> tip = List.of(Paint.c("Hashed seed"), Paint.c(seed), Paint.c(hv.detail()), Paint.c("Click to copy"));
            Doc.Line sl = next(rows, "Hashed seed", kw).t(seed, toneCol(hv.tone()));
            sl.last().on(() -> s.copy(seed)).key(seed).tip(tip);
            sl.sp(gap).i(Paint.COPY, Paint.dim());
            sl.last().on(() -> s.copy(seed)).key(seed).tip(tip);
            sl.sp(gap).t("(" + hv.label() + ")", Paint.dim());
        } else {
            next(rows, "Hashed seed", kw).t(hv.label(), toneCol(hv.tone()), vw)
                    .last().tip(List.of(Paint.c("Hashed seed"), Paint.c(hv.detail())));
        }

        seedBedrockRow(rows, SeedInfo.OW_FLOOR, kw, vw);
        seedBedrockRow(rows, SeedInfo.NETHER_FLOOR, kw, vw);
        seedBedrockRow(rows, SeedInfo.NETHER_ROOF, kw, vw);

        seedWorldSeedRow(s, rows, kw, gap, vw);

        if (SeedInfo.chunksSampled() > 0) next(rows, "Chunks sampled", kw).t(String.valueOf(SeedInfo.chunksSampled()), Paint.sub());

        boolean cp = cz.honzasik.hontun.seed.SeedCollector.INSTANCE.paused();
        next(rows, "Collector", kw).t(cp ? "paused" : "active", cp ? Paint.dim() : Paint.sub());

        boolean va = Paint.vanilla();
        gapTo(d, va ? 38 : t6(24, 34, 32, 36, 40, 28));
        if (va) d.add(new Doc.Sep(2, 0, Doc.RULE));
        for (Doc.Line r : rows) d.add(r);
        if (va) d.add(new Doc.Sep(2, 0, Doc.RULE_F));
    }

    private record Node(String role, String name, List<String> lines, List<String> plugins) {
        Node(String role, String name, List<String> lines) {
            this(role, name, lines, List.of());
        }
    }

    private static void connection(ServerInfoScreen s, Doc d, int w) {
        ServerData sd = mc().getCurrentServer();
        ServerSoftware.Result r = softwareResult();
        RealVersion.Report rep = report();
        RealVersion.Result rr = rep != null ? rep.result() : null;
        String proxy = r != null && r.proxy() != null && !r.proxy().isBlank() ? r.proxy().strip() : null;
        ProxySigns.Info behind = r != null ? r.proxyInfo() : null;
        boolean guessed = proxy != null && behind != null && !behind.sure();
        Doc.Line th = title(d, "Connection");
        sum(th, "How your client reaches the server", Paint.dim(), w - th.cur);

        List<Node> nodes = new ArrayList<>();
        String through = rep != null && rep.through() != null && !rep.through().isBlank() ? rep.through() : null;
        nodes.add(new Node("Client", "You", List.of(
                SharedConstants.getCurrentVersion().name() + (rr != null && rr.translated() && through != null ? " through " + through : " client"),
                "Speaks protocol " + ServerSoftware.nativeProtocol())));
        String[] hops = proxy != null ? proxy.split(" \\+ ") : new String[0];
        List<String> onProxy = new ArrayList<>();
        for (String p : PluginFinds.plugins()) if (PluginFinds.proxy(p)) onProxy.add(p);
        for (int i = 0; i < hops.length; i++) {
            nodes.add(new Node("Proxy", cap(hops[i]), i == 0 ? List.of(guessed ? "Probably" : "At least " + plural(hops.length, "hop", "hops")) : List.of(), i == 0 ? onProxy : List.of()));
        }
        List<String> bl = new ArrayList<>();
        String place = place(proxy != null);
        if (!place.isEmpty()) bl.add(place);
        if (rr != null && rr.method() != null && !rr.method().isBlank() && rr.range() != null && !rr.range().isBlank()) {
            bl.add("Real version " + rr.range().strip());
        }
        nodes.add(new Node("Backend", r != null ? or(r.software(), "Unknown") : "Unknown", bl));
        int ry = t6(24, 34, 32, 38, 40, 32);
        gapTo(d, ry);
        Doc.Box rb = route(nodes, w);
        d.add(rb);

        int kw = kw(ServerInfoScreen.Page.CONNECTION), gap = kvGap();
        List<Doc.Line> facts = new ArrayList<>();
        if (sd != null) {
            String typed = "as typed";
            Doc.Line al = next(facts, "Address", kw);
            al.t(sd.ip, Paint.sub(), Math.max(20, w - kw - gap - Paint.w(Paint.c(typed)))).sp(gap).t(typed, Paint.dim());
            try {
                int port = ServerAddress.parseString(sd.ip).getPort();
                next(facts, "Port", kw).t(String.valueOf(port), Paint.sub());
            } catch (Throwable ignored) {
            }
        }
        String con = connectedTo();
        if (con != null) next(facts, "Connected to", kw).t(con, Paint.sub(), w - kw);
        if (sd != null) {
            String ver = sd.version != null && !sd.version.getString().isBlank() ? sd.version.getString() : "unknown";
            String pn = String.valueOf(sd.protocol), pl = "Protocol";
            int ps = t6(10, 10, 10, 10, 12, 12), pw = ps + Paint.w(Paint.c(pl)) + gap + Paint.w(Paint.c(pn));
            next(facts, "Server list", kw).t(ver, Paint.sub(), Math.max(20, w - kw - pw)).sp(ps).t(pl, Paint.dim()).sp(gap).t(pn, Paint.sub());
        }
        int fy = Math.max(ry + rb.h + 6, t6(ry + 74, Math.max(102, ry + rb.h + 14), 104, 112, 110, 108));
        if (network(d, w, proxy)) d.add(new Doc.Gap(10));
        else gapTo(d, fy);
        for (Doc.Line l : facts) d.add(l);
        if (!facts.isEmpty()) edge(d, facts.getFirst(), facts.getLast());

        d.add(new Doc.Gap(13));
        int hy = height(d.full) + 1;
        Doc.Line ph = head("Proxy");
        List<ServerSoftware.Evidence> sig = new ArrayList<>();
        if (proxy != null && !guessed) sig.addAll(proxySignals(r, proxy));
        List<ProxySigns.Sign> signs = behind == null || proxy != null && !guessed ? List.of() : behind.signs();
        if (proxy == null) sum(ph, "None detected", Paint.sub(), 0);
        else if (guessed) sum(ph, plural(signs.size(), "sign", "signs"), Paint.dim(), 0);
        else if (!sig.isEmpty()) sum(ph, plural(sig.size(), "signal", "signals"), Paint.dim(), 0);
        d.add(ph);
        int y;
        if (!sig.isEmpty()) {
            gapTo(d, hy + t6(22, 18, 20, 20, 20, 18));
            proxyRows(d, r, sig, w);
            y = height(d.full) + 10;
        } else if (!signs.isEmpty()) {
            gapTo(d, hy + t6(20, 16, 18, 18, 18, 16));
            if (guessed) {
                d.add(bandValue(cap(proxy), null, w));
                d.add(new Doc.Gap(4));
                Doc.Line q = new Doc.Line(12).at(0).m(2).sp(Paint.meterGap()).t("Probably", Paint.yellow()).sp(8);
                q.t("the brand is hidden, these signs gave it away", Paint.dim(), Math.max(20, w - q.cur));
                d.add(q);
            } else {
                d.add(new Doc.Line(12).text(0, signs.size() == 1 ? "One sign points to a proxy, that is not enough to be sure" : "Some signs point to a proxy, they are not enough to be sure", Paint.dim(), w));
            }
            d.add(new Doc.Gap(5));
            signRows(d, signs, w);
            y = height(d.full) + 10;
        } else {
            y = hy + (proxy == null ? t6(22, 20, 20, 20, 20, 18) : t6(22, 18, 20, 20, 20, 18));
        }
        if (behind != null && behind.kept()) {
            gapTo(d, y);
            Doc.Line k = new Doc.Line(12).at(0).t("Known since ", Paint.dim()).t(behind.sinceLabel(), Paint.sub())
                    .t(", kept after the switch to ", Paint.dim());
            d.add(k.t(behind.nowLabel(), Paint.sub(), Math.max(20, w - k.cur)));
            y = height(d.full) + 6;
        }
        gapTo(d, y);
        Doc.Note pn = Doc.note(proxy != null
                ? "A transparent proxy or packet logger forwards unchanged and leaves no trace, so the real chain may be longer."
                : "A transparent relay or packet logger would be invisible.");
        pn.measure(w);
        d.add(pn);
        y += 10 * Math.max(1, pn.lines.size()) - t6(0, 0, 1, 0, 1, 1);
        gapTo(d, y + 12);
        d.add(new Doc.Sep(Paint.vanilla() ? 15 : 13, 0, HontunTheme.smog() ? Doc.FADE : Doc.RULE));

        packSection(s, d, w, kw, proxy);
        querySection(d, w, kw);
    }

    private static String place(boolean proxied) {
        HopTracker.Hop hop = HopTracker.current();
        String said = hop == null ? null : NetworkServers.name(hop.number());
        if (said != null) return said;
        LogModel.ServerEntry e = Changes.entry();
        if (e == null || e.index <= 0) return "";
        return proxied || hop != null && hop.number() > 1 ? e.label() : "";
    }

    private static String span(long ms) {
        long s = Math.max(0L, ms / 1000L);
        return s >= 3600 ? String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60);
    }

    private static boolean network(Doc d, int w, String proxy) {
        LogModel.View view = Changes.view();
        LogModel.Visit visit = view == null ? null : view.lastVisit();
        List<LogModel.Hop> hops = visit == null || !visit.open ? List.of() : visit.hops;
        NetworkServers.want();
        List<String> servers = NetworkServers.servers();
        if (hops.isEmpty() || hops.size() < 2 && proxy == null && servers.isEmpty()) return false;
        int kind = HontunTheme.smog() ? Doc.FADE : Doc.RULE;
        d.add(new Doc.Sep(12, 5, kind));
        visit(d, w, view, hops);
        if (servers.isEmpty()) {
            d.add(new Doc.Sep(12, 5, kind));
            return true;
        }
        d.add(new Doc.Sep(12, 5, kind));
        Doc.Line h = head(proxy == null ? "Servers in /server" : "Servers behind the proxy");
        int all = servers.size() + NetworkServers.more();
        sum(h, all + ", from the /server suggestions", Paint.dim(), Math.max(20, w - h.cur));
        d.add(h);
        d.add(new Doc.Gap(6));
        HopTracker.Hop at = HopTracker.current();
        String here = at == null ? null : NetworkServers.name(at.number());
        int cols = w >= 450 ? 3 : w >= 280 ? 2 : 1, cw = (w - 6 * (cols - 1)) / cols, ch = 31;
        int shown = Math.min(servers.size(), 60);
        for (int i = 0; i < shown; i += cols) {
            Doc.Box row = new Doc.Box(ch);
            for (int c = 0; c < cols && i + c < shown; c++) {
                String name = servers.get(i + c);
                boolean on = name.equalsIgnoreCase(here);
                LogModel.ServerEntry e = on ? Changes.entry() : null;
                for (LogModel.ServerEntry x : view.servers()) {
                    if (!on && name.equalsIgnoreCase(x.knownName()) && (e == null || x.lastSeen > e.lastSeen)) e = x;
                }
                String software = e == null || !LogModel.softwareKnown(e.software) ? "" : e.version.isEmpty() ? e.software : e.software + " " + e.version;
                int in = on ? 12 : 9, right = cw - 9, sw = software.isEmpty() ? 0 : Math.min(Paint.w(Paint.c(software)), cw / 2);
                Doc.Line l = new Doc.Line(ch);
                l.text(in, name, on ? Paint.acc() : e != null ? Paint.text() : Paint.dim(), Math.max(20, right - in - (sw > 0 ? sw + 8 : 0))).last().dy(5);
                if (sw > 0) l.text(right - sw, software, Paint.sub(), sw).last().dy(5);
                l.text(in, on ? "you are here" : e != null ? "visited " + day(e.lastSeen) : "no known visit", Paint.dim(), right - in).last().dy(17);
                List<Component> tip = new ArrayList<>(List.of(Paint.c(name)));
                if (e != null) tip.add(Paint.c(e.label() + " in your history"));
                else tip.add(Paint.c("The proxy named it. Hontun links a name to a visit only when the proxy says where you are, for example after /server."));
                l.tip(tip);
                int cx = c * (cw + 6);
                row.put(new Tile(ch, on), cx, 0, cw);
                row.put(l, cx, 0, cw);
            }
            d.add(row);
            d.add(new Doc.Gap(5));
        }
        if (all > shown) d.add(new Doc.Line(12).text(0, (all - shown) + " more", Paint.dim()));
        return true;
    }

    private static void visit(Doc d, int w, LogModel.View view, List<LogModel.Hop> hops) {
        Component label = Paint.c("This visit");
        int kx = Math.max(sx(100, w), Paint.w(label) + 12), arrow = Paint.iconW(Paint.RIGHT);
        int last = hops.size() - 1, from = last, room = w - kx - (last > 0 ? 40 : 0);
        String[] names = new String[hops.size()], times = new String[hops.size()];
        for (int i = last; i >= 0; i--) {
            LogModel.Hop hop = hops.get(i);
            LogModel.ServerEntry e = view.server(hop.server());
            String said = NetworkServers.name(i + 1);
            names[i] = said != null ? said : e == null ? "Unknown server" : e.label();
            if (names[i].length() > 24) names[i] = names[i].substring(0, 23) + "…";
            times[i] = i == last ? "now" : span(hops.get(i + 1).at() - hop.at());
            int need = Paint.pillWidth(Paint.c(names[i]), i == last ? Paint.ACC : Paint.NORMAL, -1) + 5 + Paint.w(Paint.c(times[i])) + (i < last ? 8 + arrow + 5 : 0);
            if (i < last && need > room) break;
            room -= need;
            from = i;
        }
        Doc.Line l = new Doc.Line(14).text(0, "This visit", Paint.text()).at(kx);
        if (from > 0) {
            List<Component> tip = new ArrayList<>(List.of(Paint.c("Earlier in this visit")));
            for (int i = Math.max(0, from - 20); i < from; i++) {
                LogModel.ServerEntry e = view.server(hops.get(i).server());
                String said = NetworkServers.name(i + 1);
                tip.add(Paint.c((said != null ? said : e == null ? "Unknown server" : e.label()) + ", " + span(hops.get(i + 1).at() - hops.get(i).at())));
            }
            l.t("+" + from, Paint.dim()).last().tip(tip);
            l.sp(8);
        }
        for (int i = from; i <= last; i++) {
            if (i > from || from > 0) {
                if (arrow > 0) l.i(Paint.RIGHT, Paint.dim()).sp(5);
                else l.t(">", Paint.dim()).sp(5);
            }
            l.p(names[i], i == last ? Paint.ACC : Paint.NORMAL, -1).sp(5).t(times[i], Paint.dim()).sp(8);
            if (i == last) l.last().tip(List.of(Paint.c("Here for " + span(System.currentTimeMillis() - hops.get(i).at()))));
        }
        d.add(l);
    }

    private static void packSection(ServerInfoScreen s, Doc d, int w, int kw, String proxy) {
        int rpy = height(d.full) + 1;
        List<ResourcePackInfo.Pack> packs = packs(proxy);
        Doc.Line rh = head("Resource pack");
        String since = packs.size() == 1 ? PackPages.since(packs.getFirst()) : "";
        sum(rh, packSummary(packs), Paint.sub(), 0);
        if (!since.isEmpty()) sum(rh.sp(8), since, Paint.dim(), w - rh.cur);
        d.add(rh);
        if (packs.isEmpty() && !ResourcePackInfo.present) return;
        gapTo(d, rpy + t6(20, 20, 17, 20, 17, 18));
        if (packs.isEmpty()) {
            packRows(s, d, w, kw, ResourcePackInfo.url, ResourcePackInfo.hash, ResourcePackInfo.prompt, null);
            return;
        }
        for (int i = 0; i < packs.size(); i++) {
            ResourcePackInfo.Pack p = packs.get(i);
            if (packs.size() > 1) {
                if (i > 0) d.add(new Doc.Gap(t6(14, 12, 12, 14, 12, 12)));
                String name = Paint.term() ? "pack " + (i + 1) : "Pack " + (i + 1);
                Doc.Line pl = new Doc.Line(10).text(0, name, Paint.text());
                pl.at(Paint.w(Paint.c(name)) + 6);
                sum(pl, (p.required() ? "Required" : "Optional") + (p.popped() ? ", removed" : ""), Paint.dim(), 0);
                String changed = PackPages.since(p);
                if (!changed.isEmpty()) sum(pl.sp(8), changed, Paint.dim(), w - pl.cur);
                d.add(pl);
                d.add(new Doc.Gap(t6(6, 6, 5, 6, 5, 4)));
            }
            packRows(s, d, w, kw, p.url(), p.hash(), p.prompt(), p);
        }
    }

    private static void querySection(Doc d, int w, int kw) {
        InetSocketAddress at = ServerQuery.current();
        if (at == null) return;
        String host = at.getAddress().getHostAddress();
        ServerQuery.View v = ServerQuery.get(host, at.getPort());
        ServerQuery.Result q = v.result();
        d.add(new Doc.Gap(13));
        d.add(new Doc.Sep(Paint.vanilla() ? 15 : 13, 0, HontunTheme.smog() ? Doc.FADE : Doc.RULE));
        int qy = height(d.full) + 1;
        Doc.Line qh = head("Query");
        String state = q == null ? v.loading() ? "Asking the server" : "Not asked yet"
                : q.open() ? "Open, " + q.latency() + " ms" : v.loading() ? "Asking the server" : "Not open";
        sum(qh, state, Paint.sub(), 0);
        d.add(qh);
        gapTo(d, qy + t6(20, 20, 17, 20, 17, 18));
        if (q == null || !q.open()) {
            Doc.Note n = Doc.note("GameSpy4 Query on UDP port " + at.getPort() + (q == null ? " is being asked." : " did not answer. Servers turn it on with enable-query, and DDoS protection usually blocks it."));
            n.measure(w);
            d.add(n);
            return;
        }
        List<Doc.Line> rows = new ArrayList<>();
        if (!q.software().isBlank()) next(rows, "Software", kw).t(q.software(), Paint.sub(), w - kw);
        if (!q.version().isBlank()) next(rows, "Version", kw).t(q.version(), Paint.sub(), w - kw);
        if (!q.map().isBlank()) next(rows, "World", kw).t(q.map(), Paint.sub(), w - kw);
        if (q.players() >= 0) {
            Doc.Line pl = next(rows, "Players", kw).t(q.players() + (q.maxPlayers() >= 0 ? " / " + q.maxPlayers() : ""), Paint.sub());
            if (!q.names().isEmpty()) {
                String names = q.names().size() + (q.names().size() == 1 ? " name listed" : " names listed");
                pl.sp(kvGap()).t(names, Paint.dim(), w - kw - pl.cur);
                List<Component> tip = new ArrayList<>();
                for (int i = 0; i < Math.min(30, q.names().size()); i++) tip.add(Paint.c(q.names().get(i)));
                if (q.names().size() > 30) tip.add(Paint.c("and " + (q.names().size() - 30) + " more"));
                pl.last().tip(tip);
            }
        }
        String plugins = !q.plugins().isEmpty() ? plural(q.plugins().size(), "plugin", "plugins") + " listed, see Plugins"
                : q.pluginsHidden() ? "The plugin list is turned off" : "None listed";
        next(rows, "Plugins", kw).t(plugins, Paint.sub(), w - kw);
        if (!q.hostIp().isBlank() && !"0.0.0.0".equals(q.hostIp())) {
            next(rows, "Listens on", kw).t(q.hostIp() + (q.hostPort() > 0 ? ":" + q.hostPort() : ""), Paint.sub(), w - kw);
        }
        for (Doc.Line l : rows) d.add(l);
        if (!rows.isEmpty()) edge(d, rows.getFirst(), rows.getLast());
    }

    private static List<ResourcePackInfo.Pack> packs(String proxy) {
        List<ResourcePackInfo.Pack> all;
        try { all = ResourcePackInfo.packs(proxy); } catch (Throwable t) { return List.of(); }
        int skip = -2;
        for (ResourcePackInfo.Pack p : all) if (p.popped()) skip++;
        if (skip <= 0) return all;
        List<ResourcePackInfo.Pack> out = new ArrayList<>(all.size() - skip);
        for (ResourcePackInfo.Pack p : all) {
            if (p.popped() && skip > 0) skip--;
            else out.add(p);
        }
        return out;
    }

    private static String packSummary(List<ResourcePackInfo.Pack> packs) {
        if (packs.isEmpty()) return !ResourcePackInfo.present ? "None pushed" : ResourcePackInfo.required ? "Required" : "Optional";
        if (packs.size() == 1) return (packs.getFirst().required() ? "Required" : "Optional") + (packs.getFirst().popped() ? ", removed" : "");
        int required = 0;
        for (ResourcePackInfo.Pack p : packs) if (p.required()) required++;
        return plural(packs.size(), "pack", "packs") + ", " + required + " required";
    }

    private static void packRows(ServerInfoScreen s, Doc d, int w, int kw, String packUrl, String hash, String prompt, ResourcePackInfo.Pack p) {
        int gap = kvGap();
        boolean timed = p != null && PackPages.changes(s, d, w, p);
        List<Doc.Line> rp = new ArrayList<>();
        String url = packUrl != null && !packUrl.isBlank() ? packUrl : null;
        Doc.Line ul = next(rp, "URL", kw);
        if (url == null) {
            ul.t("unknown", Paint.sub());
        } else {
            ul.link(kw, url, () -> s.copy(url));
            ul.last().max(w - kw).key(url).tip(List.of(Paint.c(url), Paint.c("Click to copy")));
        }
        if (hash != null && !hash.isBlank()) {
            List<Component> tip = List.of(Paint.c(hash), Paint.c("Click to copy"));
            int iw = Paint.iconW(Paint.COPY);
            Doc.Line hl = next(rp, "SHA-1", kw).t(hash, Paint.sub(), Math.max(20, w - kw - (iw > 0 ? gap + iw : 0)));
            hl.last().on(() -> s.copy(hash)).key(hash).tip(tip);
            if (iw > 0) {
                hl.sp(gap).i(Paint.COPY, Paint.dim());
                hl.last().on(() -> s.copy(hash)).key(hash).tip(tip);
            }
        }
        if (prompt != null && !prompt.isBlank()) next(rp, "Prompt", kw).t(prompt, Paint.sub(), w - kw);
        if (p != null) {
            String source = switch (p.origin()) {
                case PROXY -> "Proxy";
                case BACKEND -> "Backend";
                case UNKNOWN -> "Unknown";
            };
            next(rp, "Source", kw).t(source, Paint.sub(), w - kw).last().tip(List.of(Paint.c(source), Paint.c(cap(p.originWhy()))));
            String loaded = packLoaded(p);
            next(rp, "Loaded", kw).t(loaded, Paint.sub(), w - kw).last().tip(List.of(Paint.c(cap(loaded)), Paint.c(cap(packSent(p)))));
        }
        if (!timed && PackPages.timed(p)) PackPages.timeRow(next(rp, "Load time", kw), w, p);
        packScanRows(s, rp, w, kw, url, hash, p);
        for (Doc.Line l : rp) d.add(l);
        edge(d, rp.getFirst(), rp.getLast());
    }

    private static void packScanRows(ServerInfoScreen s, List<Doc.Line> rp, int w, int kw, String url, String hash, ResourcePackInfo.Pack p) {
        PackScan.Result sc = scan(url, hash);
        if (sc == null) {
            if (url != null && p != null) PackPages.checkRow(s, next(rp, "Inspect", kw), w, p, "not downloaded yet", null);
            return;
        }
        if (sc.state() == PackScan.State.QUEUED || sc.state() == PackScan.State.DOWNLOADING) {
            next(rp, "Inspect", kw).t("scanning the pack", Paint.dim(), w - kw);
            return;
        }
        if (sc.state() == PackScan.State.FAILED) {
            boolean read = sc.localPath() != null;
            PackPages.checkRow(s, next(rp, "Inspect", kw), w, p, read ? "could not read it" : "could not download",
                List.of(Paint.c(read ? "Hontun could not read the pack" : "Hontun could not download the pack to inspect it"), Paint.c(cap(PackScan.shown(sc.error())))));
            return;
        }
        String plugin = sc.plugin() == null || sc.plugin().isBlank() ? "Not a known pack plugin" : sc.plugin();
        Doc.Line pg = next(rp, "Plugin", kw).t(plugin, Paint.sub(), w - kw);
        if (!sc.namespaces().isEmpty()) {
            List<Component> tip = new ArrayList<>();
            tip.add(Paint.c("Namespaces in the pack"));
            for (int i = 0; i < Math.min(20, sc.namespaces().size()); i++) tip.add(Paint.c(sc.namespaces().get(i)));
            pg.last().tip(tip);
        }
        if (!sc.info().parts().isEmpty()) PackPages.parts(next(rp, "Contents", kw), w, sc);
        if (p != null && sc.localPath() != null && !sc.localPath().isBlank()) PackPages.browseRow(s, next(rp, "Browse", kw), w, p);
        if (!sc.info().description().isEmpty()) next(rp, "Description", kw).t(sc.info().description(), Paint.sub(), w - kw);
        String made = PackWords.madeFor(sc.info().formatMin(), sc.info().formatMax());
        if (!made.isEmpty()) {
            int min = sc.info().formatMin(), max = sc.info().formatMax();
            next(rp, "Made for", kw).t(made, Paint.sub(), w - kw).last()
                .tip(List.of(Paint.c(made), Paint.c(max > min ? "Pack formats " + min + " to " + max : "Pack format " + min)));
        }
        if (PackPages.older(p)) PackPages.olderRow(s, next(rp, "Last changed", kw), w, p);
        if (sc.wrongHash()) {
            next(rp, "Hash", kw).t("Does not match, the game will not load it", Paint.yellow(), w - kw).last()
                .tip(List.of(Paint.c("The file is not the one the server announced"), Paint.c("Its SHA-1 is " + sc.info().sha1())));
        }
        if (sc.warning()) {
            Doc.Line wl = next(rp, "Exploit", kw).t("Yes", Paint.red(), w - kw);
            List<Component> tip = new ArrayList<>();
            tip.add(Paint.c("This pack looks malicious"));
            for (String warn : sc.warnings()) tip.add(Paint.c("- " + cap(warn)));
            wl.last().tip(tip);
        } else {
            next(rp, "Exploit", kw).t("No", Paint.sub(), w - kw);
        }
        String path = sc.localPath();
        if (path != null && !path.isBlank()) {
            Doc.Line sv = next(rp, "Saved", kw).t(sc.size() > 0 ? bytes(sc.size()) : "yes", Paint.sub());
            List<Component> tip = List.of(Paint.c("Saved to " + path), Paint.c("Click to open the folder"));
            int iw = Paint.iconW(Paint.FOLDER);
            if (iw > 0) sv.sp(kvGap()).i(Paint.FOLDER, Paint.dim());
            sv.last().on(() -> PackScan.openFolder(Path.of(path))).key(path).tip(tip);
        }
    }

    private static PackScan.Result scan(String url, String hash) {
        try {
            return PackScan.get(url, hash);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String bytes(long n) {
        if (n < 1024L) return n + " B";
        if (n < 1024L * 1024L) return String.format(Locale.ROOT, "%.1f KB", n / 1024.0);
        if (n < 1024L * 1024L * 1024L) return String.format(Locale.ROOT, "%.1f MB", n / (1024.0 * 1024.0));
        return String.format(Locale.ROOT, "%.1f GB", n / (1024.0 * 1024.0 * 1024.0));
    }

    private static String packSeconds(long ms) {
        return ms < 60_000L ? String.format(Locale.ROOT, "%.1f s", ms / 1000.0)
                : ms / 60_000L + " min " + ms / 1000L % 60L + " s";
    }

    private static String packSent(ResourcePackInfo.Pack p) {
        String at = p.phase() == ResourcePackInfo.Phase.CONFIGURATION ? "sent before joining (configuration)"
                : p.preLogin() ? "sent while joining, before the server's join packet"
                : p.pushedAfterJoin() >= 0L ? "sent after joining, " + packSeconds(p.pushedAfterJoin()) + " in" : "sent after joining";
        return p.jumpsBefore() > 0 ? at + ", after a server jump" : at;
    }

    private static String packLoaded(ResourcePackInfo.Pack p) {
        String out = switch (p.state()) {
            case WAITING -> "not yet, " + packSent(p);
            case DECLINED -> "declined, " + packSent(p);
            case FAILED -> "failed, " + packSent(p);
            case LOADED -> {
                String at = p.loadedPhase() == ResourcePackInfo.Phase.CONFIGURATION ? "before joining (configuration)"
                        : p.loadedAfterJoin() < 0L ? "while joining, before the server's join packet"
                        : "after joining, " + packSeconds(p.loadedAfterJoin()) + " in";
                yield p.jumpsBefore() > 0 ? at + ", after a server jump" : at;
            }
        };
        return p.popped() ? out + ", removed since" : out;
    }

    private static Doc.Box route(List<Node> nodes, int w) {
        boolean smog = HontunTheme.smog();
        int n = nodes.size(), dot = Paint.routeDot(), gap = 12;
        int markY = smog ? 14 : 13, nameY = smog ? 27 : 26, subY = smog ? 43 : 40;
        int[] xs = new int[n], kind = new int[n];
        float[] an = new float[n];
        int maxL = 0;
        for (int i = 0; i < n; i++) {
            xs[i] = n > 1 ? Math.round(i * (w - dot) / (float) (n - 1)) : 0;
            kind[i] = i == 0 ? 0 : i == n - 1 ? 2 : 1;
            an[i] = kind[i] == 0 ? 0 : kind[i] == 2 ? w : xs[i] + dot / 2f;
            maxL = Math.max(maxL, nodes.get(i).lines().size() + (nodes.get(i).plugins().isEmpty() ? 0 : 1));
        }
        int levels = 2 + maxL;
        Component[][] tx = new Component[n][levels];
        int[][] cl = new int[n][levels], lw = new int[n][levels];
        for (int i = 0; i < n; i++) {
            Node nd = nodes.get(i);
            tx[i][0] = smog ? Paint.sm(nd.role()) : Paint.c(nd.role());
            cl[i][0] = Paint.dim();
            tx[i][1] = Paint.lg(nd.name());
            cl[i][1] = Paint.text();
            for (int j = 0; j < nd.lines().size(); j++) {
                tx[i][2 + j] = Paint.c(nd.lines().get(j));
                cl[i][2 + j] = Paint.sub();
            }
            if (!nd.plugins().isEmpty()) {
                int at = 2 + nd.lines().size();
                tx[i][at] = Paint.c(Component.empty().append(Component.literal("Plugins: ").withColor(Paint.dim() & 0xFFFFFF))
                        .append(Component.literal(String.join(", ", nd.plugins())).withColor(Paint.acc() & 0xFFFFFF)));
                cl[i][at] = Paint.acc();
            }
        }
        for (int lv = 0; lv < levels; lv++) {
            List<Integer> at = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                if (tx[i][lv] == null) continue;
                lw[i][lv] = Paint.w(tx[i][lv]);
                at.add(i);
            }
            for (int j = 1; j < at.size(); j++) {
                int p = at.get(j - 1), q = at.get(j);
                float rp = kind[p] == 0 ? lw[p][lv] : lw[p][lv] / 2f, lq = kind[q] == 2 ? lw[q][lv] : lw[q][lv] / 2f;
                float room = an[q] - an[p] - gap;
                if (rp + lq <= room) continue;
                float np = rp <= room / 2 ? rp : lq <= room / 2 ? room - lq : room / 2;
                lw[p][lv] = Math.max(0, (int) Math.floor(kind[p] == 0 ? np : 2 * np));
                lw[q][lv] = Math.max(0, Math.min(lw[q][lv], (int) Math.floor(kind[q] == 2 ? room - np : 2 * (room - np))));
            }
        }
        int bh = (maxL > 0 ? subY + 12 * (maxL - 1) : nameY) + 8;
        Doc.Box box = new Doc.Box(bh);
        box.put(new Doc.Route(xs, dot, markY), 0, 0, w);
        for (int i = 0; i < n; i++) {
            for (int lv = 0; lv < levels; lv++) {
                Component c = tx[i][lv];
                if (c == null) continue;
                int full = Paint.w(c), sw = Math.min(full, lw[i][lv]);
                if (sw <= 0) continue;
                int x = kind[i] == 0 ? 0 : kind[i] == 2 ? w - sw : Math.round(an[i] - sw / 2f);
                int ly = lv == 0 ? 0 : lv == 1 ? nameY : subY + 12 * (lv - 2);
                Doc.Span sp = new Doc.Span(0, c, cl[i][lv], Doc.TEXT).dy(0);
                if (sw < full) sp.max(sw);
                Doc.Line l = new Doc.Line(10).add(sp);
                List<String> plugins = nodes.get(i).plugins();
                if (!plugins.isEmpty() && lv == 2 + nodes.get(i).lines().size()) {
                    List<Component> tip = new ArrayList<>(List.of(Paint.c("Plugins on the proxy")));
                    for (String p : plugins.subList(0, Math.min(plugins.size(), 30))) tip.add(Paint.c(p));
                    sp.tip(tip);
                }
                box.put(l, x, ly, sw);
            }
        }
        return box;
    }

    private static List<ServerSoftware.Evidence> proxySignals(ServerSoftware.Result r, String proxy) {
        List<String> names = new ArrayList<>();
        for (String part : proxy.split(" \\+ ")) {
            for (String k : part.split(" or ")) {
                String t = k.strip();
                if (!t.isEmpty() && !t.equals("a proxy")) names.add(t);
            }
        }
        List<ServerSoftware.Evidence> out = new ArrayList<>();
        if (r == null || r.evidence() == null) return out;
        List<String> signs = new ArrayList<>();
        if (r.proxyInfo() != null) for (ProxySigns.Sign s : r.proxyInfo().signs()) signs.add(ServerSoftware.signDetail(s));
        for (ServerSoftware.Evidence e : r.evidence()) {
            if (e == null || "ping".equals(e.signal())) continue;
            String dt = e.detail() == null ? "" : e.detail();
            boolean hit = signs.contains(dt);
            if (names.isEmpty()) {
                hit |= PROXY_WORD.matcher(dt).find();
            } else {
                for (String nm : names) {
                    if (dt.contains(nm)) {
                        hit = true;
                        break;
                    }
                }
            }
            if (hit) out.add(e);
        }
        return out;
    }

    private static void signRows(Doc d, List<ProxySigns.Sign> signs, int w) {
        boolean m1 = HontunTheme.modern1(), m2 = HontunTheme.modern2();
        int in = m1 ? 8 : m2 ? 9 : 10, iw = Paint.iconW(Paint.CONNECTION), tx = iw > 0 ? in + iw + 6 : in;
        Doc.Well well = m1 || m2 ? null : panel();
        for (int i = 0; i < signs.size(); i++) {
            ProxySigns.Sign s = signs.get(i);
            Doc.Line l = new Doc.Line(m2 ? 15 : 18);
            int tw = Math.min(Paint.w(Paint.c(s.tag())), w / 3), rx = w - in - tw;
            if (iw > 0) l.icon(in, Paint.CONNECTION, Paint.acc());
            l.text(tx, s.shown(), Paint.text(), Math.max(20, rx - 8 - tx));
            l.text(rx, s.tag(), Paint.dim(), tw);
            if (m1) {
                l.card = true;
                d.add(l);
                continue;
            }
            l.rowBg = true;
            if (m2) {
                rowCard(d, l);
                continue;
            }
            if (i > 0 && HontunTheme.smog()) {
                l.ruleTop = true;
                l.ruleX = 8;
            }
            well.inner.add(l);
        }
        if (well != null) d.add(close(well));
    }

    private static void proxyRows(Doc d, ServerSoftware.Result r, List<ServerSoftware.Evidence> sig, int w) {
        Set<String> plugins = pluginSigns(r);
        boolean rules = rowRules();
        int rh = t6(16, 14, 16, 16, 16, 14), mx = t6(10, 9, 8, 9, 10, 8), px = t6(24, 22, 20, 22, 22, 20);
        int dx = t6(86, 96, 88, 96, 92, 104), right = w - t6(10, 12, 10, 10, 12, 10), og = t6(4, 4, 4, 4, 4, 6);
        Doc.Well pw = null;
        if (!va()) {
            pw = new Doc.Well();
            pw.style = Doc.PANEL;
        }
        for (int i = 0; i < sig.size(); i++) {
            ServerSoftware.Evidence e = sig.get(i);
            int cls = evClass(r, e);
            boolean co = e.origin() == ServerSoftware.Origin.CONFIG;
            Doc.Line l = new Doc.Line(rh);
            l.icon(mx, cls == 1 ? Paint.PLUS : cls == 2 ? Paint.MINUS : Paint.DOT, cls == 1 ? Paint.green() : cls == 2 ? Paint.red() : Paint.dim());
            l.pill(px, or(e.signal(), "?"), Paint.NORMAL, -1);
            boolean plugin = plugins.contains(or(e.detail(), ""));
            Component ot = sm(plugin ? "plugin" : co ? "config" : "built-in");
            int ic = plugin ? Paint.PLUGINS : co ? Paint.CONFIG : Paint.BUILTIN, iw = Paint.iconW(ic), tw = iw > 0 ? iw + og : 0;
            int ox = right - Paint.w(ot) - tw;
            l.text(dx, or(e.detail(), ""), Paint.sub(), Math.max(20, ox - 8 - dx));
            if (iw > 0) l.icon(ox, ic, Paint.dim());
            l.add(new Doc.Span(ox + tw, ot, Paint.dim(), Doc.TEXT));
            Doc.Tip tip = evTip(e, cls, plugin);
            l.tip = tip;
            for (Doc.Span sp : l.spans) if (sp.clips()) sp.tip(tip);
            l.rowBg = true;
            if (rules && i > 0) {
                l.ruleTop = true;
                l.ruleX = 8;
                l.ruleW = w - 16;
            }
            if (pw != null) pw.inner.add(l);
            else d.add(l);
        }
        if (pw != null) d.add(pw);
    }

    private static void channels(ServerInfoScreen s, Doc d, int w) {
        List<String> names = channelNames();
        Doc.Line head = title(d, "Plugin channels");
        if (names.isEmpty()) {
            sum(head, "None detected", Paint.dim(), 0);
            gapTo(d, emptyTop());
            d.add(Doc.note("The server registered no plugin channels."));
            return;
        }
        boolean canReg = MCUtil.getPlayNetHandler() != null && !ChannelFetcher.registerable().isEmpty();
        boolean done = ChannelFetcher.registeredAny();
        String regLabel = canReg ? "Register" : "Registered";
        boolean showBtn = canReg || done;
        int headW = showBtn ? w - btnW(regLabel) - btnGap() : w;
        int sent = 0;
        for (String n : names) if (ChannelPayloads.has(n)) sent++;
        List<String> fromProxy = new ArrayList<>(), fromServer = new ArrayList<>(), fromUnknown = new ArrayList<>();
        for (String n : names) {
            ChannelOrigin.Channel o = ChannelOrigin.of(n);
            if (o != null && o.proxy()) fromProxy.add(n);
            else if (o != null && o.server()) fromServer.add(n);
            else fromUnknown.add(n);
        }
        if (fromProxy.isEmpty()) {
            sum(head, names.size() + " channels, " + sent + " sent data", Paint.dim(), headW - head.cur);
            gapTo(d, blockTop());
            spaces(s, d, w, names, false);
        } else {
            splitChannels(s, d, w, headW, head, names.size(), fromProxy, fromServer, fromUnknown);
        }
        if (showBtn) d.buttons.add(new Doc.Btn(regLabel, head, 0, btnW(regLabel), canReg ? () -> {
            if (ChannelFetcher.registerServerChannels() > 0) s.rebuild();
        } : null, Paint.PLUS));
        if (canReg && !done) note(d, "Register tells the server you support these channels, so their plugins can send you data.");
        else if (done && ChannelFetcher.registersOnJoin()) note(d, "These channels are registered while you join, so their plugins can send you data.");
        else if (done) note(d, "You registered these channels. Plugins that only send data at join need register-on-join in Channel Fetcher, then rejoin.");
        if (ChannelPayloads.skipped() > 0) note(d, ChannelPayloads.skipped() + " payloads from channels over the " + ChannelPayloads.limit() + "-channel limit were not kept, their names are in " + Oversize.where(ChannelPayloads.OVERSIZE));
        if (s.channel == null || !ChannelPayloads.has(s.channel)) note(d, sent == 0 ? "No channel has sent data, they are only registered." : "Click a channel that sent data to see it.");
    }

    private static void splitChannels(ServerInfoScreen s, Doc d, int w, int headW, Doc.Line head, int total, List<String> proxy, List<String> server, List<String> unknown) {
        sum(head, plural(total, "channel", "channels") + ", ", Paint.dim(), headW - head.cur);
        sum(head, proxy.size() + " from the proxy", Paint.acc(), Math.max(20, headW - head.cur));
        if (headW - head.cur > 40) sum(head, ", " + server.size() + " from the server" + (unknown.isEmpty() ? "" : ", " + unknown.size() + " not clear"), Paint.dim(), headW - head.cur);
        gapTo(d, blockTop());
        channelBlock(s, d, w, "From the proxy", ProxySigns.channelsWhy(), proxy, Paint.CONNECTION, true);
        if (!server.isEmpty()) channelBlock(s, d, w, "From the server", "sent by the backend you are on", server, Paint.SOFTWARE, false);
        if (!unknown.isEmpty()) channelBlock(s, d, w, "Not clear", "the proxy or the server could have sent them", unknown, Paint.QUESTION, false);
    }

    private static void channelBlock(ServerInfoScreen s, Doc d, int w, String title, String sub, List<String> names, int icon, boolean proxy) {
        int color = proxy ? Paint.acc() : Paint.sub(), iw = Paint.iconW(icon);
        Doc.Line h = new Doc.Line(14).at(0);
        if (iw > 0) h.i(icon, color).sp(5);
        h.t(title, color).sp(8);
        if (w - h.cur > 40) h.t(sub, Paint.dim(), w - h.cur);
        d.add(h);
        spaces(s, d, w, names, proxy);
        d.add(new Doc.Gap(10));
    }

    private static final int MAX_QUIET = 80;

    private static void spaces(ServerInfoScreen s, Doc d, int w, List<String> names, boolean proxy) {
        Map<String, List<String>> spaces = new java.util.TreeMap<>();
        for (String n : names) spaces.computeIfAbsent(n.contains(":") ? n.substring(0, n.indexOf(':')) : n, k -> new ArrayList<>()).add(n);
        Map<String, String> plugins = new java.util.HashMap<>();
        for (ChannelPlugins.Hit hit : ChannelPlugins.resolve(names, PluginScanner.INSTANCE.results())) for (String c : hit.channels()) plugins.put(c, hit.plugin());
        int spaceW = 40;
        for (String k : spaces.keySet()) spaceW = Math.max(spaceW, Paint.w(Paint.c(k)));
        spaceW = Math.min(spaceW, w / 4);
        boolean m1 = HontunTheme.modern1(), rules = HontunTheme.smog() || HontunTheme.modern2();
        Doc.Well well = m1 ? null : panel();
        int rows = 0;
        for (Map.Entry<String, List<String>> e : spaces.entrySet()) {
            Set<String> of = new LinkedHashSet<>();
            for (String c : e.getValue()) if (plugins.get(c) != null) of.add(plugins.get(c));
            Doc.Box box = space(s, d, w, e.getKey(), e.getValue(), of, spaceW, proxy, rules && rows++ > 0);
            if (well == null) d.add(box);
            else well.inner.add(box);
        }
        if (well != null) d.add(close(well));
    }

    private static Doc.Box space(ServerInfoScreen s, Doc d, int w, String name, List<String> channels, Set<String> of, int spaceW, boolean proxy, boolean rule) {
        int in = HontunTheme.modern1() ? 8 : HontunTheme.modern2() ? 12 : 10, cx = in + spaceW + 24, px = cx + 12;
        List<String> sent = new ArrayList<>(), quiet = new ArrayList<>();
        for (String c : channels) (ChannelPayloads.has(c) ? sent : quiet).add(c);
        String plugin = String.join(", ", of);
        int pw = plugin.isEmpty() ? 0 : Paint.w(Paint.c(plugin)), right = w - in - pw - (pw > 0 ? 10 : 0);
        boolean under = right - px < Math.min(110, w / 3);
        if (under) pw = Math.min(pw, w - in - px);
        int from = under ? in : px, to = under ? w - in : right, ph = Paint.pickH();
        List<Doc.Line> lines = new ArrayList<>();
        Doc.Line first = new Doc.Line(sent.isEmpty() || under ? 16 : ph).text(in, name, Paint.text(), spaceW);
        String count = String.valueOf(channels.size());
        first.text(cx - Paint.w(Paint.c(count)), count, Paint.dim());
        if (pw > 0) {
            first.text(w - in - pw, plugin, proxy ? Paint.acc() : Paint.sub(), pw);
            if (of.size() == 1) first.last().about(Doc.Subject.plugin(of.iterator().next()));
        }
        lines.add(first);
        Doc.Line l = under ? null : first.at(from);
        for (String c : sent) {
            ChannelPayloads.Payload p = ChannelPayloads.get(c);
            if (p == null) continue;
            boolean on = c.equals(s.channel);
            Component label = Paint.c(path(c)), size = Paint.c(bytes(p.length())).copy().withColor((on ? Paint.text() : Paint.acc()) & 0xFFFFFF);
            int cw = Paint.pickW(label, size);
            if (cw > to - from) {
                label = Paint.clip(label, Math.max(20, to - from - cw + Paint.w(label)));
                cw = Paint.pickW(label, size);
            }
            if (l == null || l.cur > from && l.cur + cw > to) {
                l = new Doc.Line(ph).at(from);
                lines.add(l);
            }
            Doc.Span chip = new Doc.Span(l.cur, label, Paint.acc(), Doc.PICK);
            chip.count = size;
            chip.sel = on;
            if (!on) chip.tip(List.of(Paint.c(c), Paint.c("Sent " + p.length() + " B" + (p.count() > 1 ? ", " + p.count() + " times" : "") + ", last at " + clock(p.last())), Paint.c("Click to see it")));
            l.add(chip.on(() -> s.showChannel(c)).about(Doc.Subject.channel(c))).sp(cw + 4);
        }
        if (!sent.isEmpty()) l = null;
        for (int i = 0; i < Math.min(quiet.size(), MAX_QUIET); i++) {
            String c = quiet.get(i);
            Component text = Paint.c(path(c));
            if (l == null || l.cur > from && l.cur + Paint.w(text) > to) {
                l = new Doc.Line(12).at(from);
                lines.add(l);
            }
            l.t(path(c), Paint.dim(), to - l.cur).last().tip(List.of(Paint.c(c), Paint.c("Only registered, it sent no data"))).about(Doc.Subject.channel(c));
            l.sp(8);
        }
        if (quiet.size() > MAX_QUIET) {
            List<Component> tip = new ArrayList<>();
            List<String> rest = quiet.subList(MAX_QUIET, quiet.size());
            for (String c : rest.subList(0, Math.min(rest.size(), 20))) tip.add(Paint.c(c));
            if (rest.size() > 20) tip.add(Paint.c((rest.size() - 20) + " more"));
            l = new Doc.Line(12).at(from).t("+" + rest.size(), Paint.dim());
            l.last().tip(tip);
            lines.add(l);
        }
        Doc.Box box = new Doc.Box(0);
        if (HontunTheme.modern1()) box.style = Doc.CARD;
        if (rule) {
            Doc.Line top = new Doc.Line(1);
            top.ruleTop = true;
            top.ruleX = 8;
            box.put(top, 0, 0, w);
        }
        int pad = lines.size() == 1 && sent.isEmpty() ? 0 : 3, y = pad;
        for (Doc.Line line : lines) {
            box.put(line, 0, y, w);
            y += line.h + (line.h == ph && line != lines.getLast() ? 2 : 0);
        }
        box.h = y + pad;
        ChannelPayloads.Payload open = s.channel != null && sent.contains(s.channel) ? ChannelPayloads.get(s.channel) : null;
        if (open == null) return box;
        Doc.Box data = opened(s, d, open, w - 2 * in);
        box.put(data, in, box.h + 1, w - 2 * in);
        box.h += data.h + 1 + in / 2 + 2;
        d.opened = data;
        return box;
    }

    private static String path(String channel) {
        return channel.contains(":") ? channel.substring(channel.indexOf(':') + 1) : channel;
    }

    private static String bytes(int n) {
        return n < 10000 ? n + " B" : String.format(Locale.ROOT, "%.1f KB", n / 1024.0);
    }

    private static final int FEW_LINES = 16;

    private static Doc.Box opened(ServerInfoScreen s, Doc d, ChannelPayloads.Payload sel, int w) {
        if (s.shown == null || s.shown.data() != sel.data()) s.shown = Shown.of(sel.channel(), sel.data());
        ChannelReader.Reading read = s.shown.read();
        String json = s.shown.json(), dec = s.shown.dec(), all = s.shown.all(), channel = sel.channel();
        int copyW = Math.max(btnW("Copy"), btnW("Copied")), saveW = btnW("Save to file"), btns = copyW + 6 + saveW;
        String info = sel.length() + " B, " + clock(sel.last()) + (json != null ? ", JSON" : read != null ? "" : dec != null ? ", binary + text" : ", binary");
        int infoW = Paint.w(Paint.c(info)), tabs = read == null ? 0 : Paint.w(Paint.c("Fields")) + Paint.w(Paint.c("Hex")) + 24;
        int room = w - btns - 14 - infoW - tabs, lh = HontunTheme.hvanilla() || Paint.vanilla() ? 20 : 16;
        boolean two = room < Math.min(90, Paint.w(Paint.c(channel)));
        Doc.Line h = new Doc.Line(two ? 12 : lh).at(0).t(channel, Paint.text(), Math.max(40, two ? w - 6 - infoW : room));
        h.last().about(Doc.Subject.channel(channel));
        h.sp(6).t(info, Paint.dim());
        Doc.Line t = two ? new Doc.Line(lh).at(0) : h.at(Math.max(h.cur + 8, w - btns - tabs + 4));
        if (read != null) {
            t.t("Fields", s.hex ? Paint.dim() : Paint.acc()).last().on(() -> { s.hex = false; s.rebuild(); }).pad(3);
            t.sp(12).t("Hex", s.hex ? Paint.acc() : Paint.dim()).last().on(() -> { s.hex = true; s.rebuild(); }).pad(3);
        }
        d.buttons.add(new Doc.Btn("Copy", t, 0, copyW, () -> s.copy(all), Paint.COPY));
        d.buttons.add(new Doc.Btn("Save to file", t, copyW + 6, saveW,
                () -> s.saveChannel(channel, all.getBytes(StandardCharsets.UTF_8), json != null ? "json" : "txt"), Paint.SAVE));
        List<Doc.Item> items = new ArrayList<>();
        items.add(h);
        if (two) {
            items.add(new Doc.Gap(2));
            items.add(t);
        }
        items.add(new Doc.Gap(4));
        if (read != null && !s.hex) fields(items, channel, read, w);
        else items.add(raw(s, json, dec, s.shown.lines()));
        Doc.Box box = new Doc.Box(0);
        for (Doc.Item it : items) {
            it.w = w;
            it.measure(w);
            box.put(it, 0, box.h, w);
            box.h += it.h;
        }
        return box;
    }

    private static Doc.Well raw(ServerInfoScreen s, String json, String dec, List<String> lines) {
        Doc.Well well = new Doc.Well();
        List<Doc.Line> out = new ArrayList<>();
        if (dec != null) {
            String[] dls = dec.split("\n");
            int dmax = Math.min(dls.length, 60);
            for (int i = 0; i < dmax; i++) out.add(new Doc.Line(10).text(0, cutLine(dls[i]), Paint.text()));
            if (dls.length > dmax) out.add(new Doc.Line(10).text(0, (dls.length - dmax) + " more lines, use Copy", Paint.dim()));
            out.add(new Doc.Line(12).text(0, "— hex —", Paint.dim()));
        }
        int max = Math.min(lines.size(), 200);
        for (int i = 0; i < max; i++) out.add(new Doc.Line(10).text(0, cutLine(lines.get(i)), json != null ? Paint.text() : Paint.sub()));
        if (lines.size() > max) out.add(new Doc.Line(10).text(0, (lines.size() - max) + " more lines, use Copy", Paint.dim()));
        boolean few = !s.whole && out.size() > FEW_LINES + 4;
        well.inner.addAll(few ? out.subList(0, FEW_LINES) : out);
        if (few) well.inner.add(new Doc.Line(12).link(0, "Show " + (out.size() - FEW_LINES) + " more lines", () -> {
            s.whole = true;
            s.rebuild();
        }));
        return well;
    }

    private static void fields(List<Doc.Item> out, String channel, ChannelReader.Reading read, int w) {
        Doc.Well well = new Doc.Well();
        int iw = w - 12, kw = 40, cols = iw >= 360 ? 2 : 1, half = iw / cols;
        for (ChannelReader.Field f : read.fields()) kw = Math.max(kw, Paint.w(Paint.c(f.name())) + 12);
        kw = Math.min(kw, half / 2);
        well.inner.add(new Doc.Gap(2));
        Doc.Line l = null;
        int col = 0;
        for (ChannelReader.Field f : read.fields()) {
            String value = cutLine(f.value().replaceAll("[\\r\\n\\t]+", " "));
            Component text = Paint.c(value);
            int note = f.note().isEmpty() ? 0 : Paint.w(Paint.c(f.note())) + 8;
            boolean wide = cols > 1 && Paint.w(text) + note > half - kw - 8;
            if (l == null || col >= cols || wide && col > 0) {
                l = new Doc.Line(13);
                well.inner.add(l);
                col = 0;
            }
            int x = col * half, room = (wide ? iw : x + half - (cols > 1 ? 8 : 0)) - x - kw - note;
            l.text(x, f.name(), Paint.dim(), kw - 4);
            l.at(x + kw).t(value, f.secret() ? Paint.yellow() : Paint.sub(), Math.max(20, room));
            if (Paint.w(text) > room) {
                Doc.Tip tip = new Doc.Tip();
                tip.line().text(0, f.name(), Paint.text());
                tip.para(text, Paint.sub());
                l.last().tip(tip);
            }
            if (note > 0) l.sp(8).t(f.note(), Paint.dim());
            col = wide ? cols : col + 1;
        }
        well.inner.add(new Doc.Gap(2));
        if (channel.startsWith("voicechat:") && (VoiceRoster.players() > 0 || !VoiceRoster.groups().isEmpty())) voiceLine(well, iw);
        out.add(well);
        if (read.known()) return;
        out.add(new Doc.Gap(6));
        out.add(Doc.note("Hontun does not know this channel, so the split into texts and numbers is a guess."));
    }

    private static void voiceLine(Doc.Well well, int w) {
        well.inner.add(new Doc.Sep(9, 4, Doc.RULE));
        Doc.Line l = new Doc.Line(12).at(0);
        List<VoiceRoster.Group> groups = VoiceRoster.groups();
        int players = VoiceRoster.players(), muted = VoiceRoster.muted();
        String have = players == 0 ? "" : (players == 1 ? "1 player has the mod" : players + " players have the mod") + (muted > 0 ? ", " + muted + " muted" : "");
        int end = w - Paint.w(Paint.c(have)) - 40;
        if (!groups.isEmpty()) {
            l.t("Groups", Paint.dim()).sp(8);
            List<Component> tip = new ArrayList<>(List.of(Paint.c("Voice chat groups")));
            for (VoiceRoster.Group g : groups.subList(0, Math.min(groups.size(), 30))) tip.add(Paint.c(g.name() + (g.password() ? ", with password" : "")));
            int i = 0;
            for (; i < groups.size(); i++) {
                VoiceRoster.Group g = groups.get(i);
                int need = Paint.w(Paint.c(g.name())) + (g.password() ? Paint.w(Paint.c(" with password")) : 0);
                if (i > 0 && l.cur + need > end) break;
                l.t(g.name(), Paint.acc(), Math.max(30, end - l.cur)).last().tip(tip);
                if (g.password()) l.t(" with password", Paint.dim());
                l.sp(12);
            }
            if (i < groups.size()) {
                l.t("+" + (groups.size() - i), Paint.dim()).last().tip(tip);
                l.sp(12);
            }
            l.sp(8);
        }
        if (!have.isEmpty()) l.t(have, Paint.dim(), Math.max(20, w - l.cur));
        well.inner.add(l);
    }

    record Shown(byte[] data, String json, String dec, List<String> lines, String all, ChannelReader.Reading read) {
        static Shown of(String channel, byte[] data) {
            String json = ServerPages.json(data);
            String dec = json != null ? null : ChannelPayloads.decode(data);
            List<String> lines = json != null ? List.of(json.split("\n")) : hex(data);
            return new Shown(data, json, dec, lines, json != null ? json : (dec != null ? dec + "\n\n" : "") + String.join("\n", lines),
                    json != null ? null : ChannelReader.read(channel, data));
        }
    }

    private static String cutLine(String line) {
        return line.length() > 1024 ? line.substring(0, 1024) : line;
    }

    private static String json(byte[] data) {
        if (data == null) return null;
        String s = new String(data, StandardCharsets.UTF_8);
        int a = s.indexOf('{');
        int b = s.lastIndexOf('}');
        if (a < 0 || b <= a) return null;
        try {
            return new GsonBuilder().setPrettyPrinting().create().toJson(JsonParser.parseString(s.substring(a, b + 1)));
        } catch (Throwable t) {
            return null;
        }
    }

    private static List<String> hex(byte[] data) {
        List<String> out = new ArrayList<>();
        if (data == null) return out;
        for (int off = 0; off < data.length; off += 16) {
            StringBuilder h = new StringBuilder(String.format(Locale.ROOT, "%08x  ", off));
            StringBuilder a = new StringBuilder();
            for (int i = 0; i < 16; i++) {
                if (off + i < data.length) {
                    int b = data[off + i] & 0xFF;
                    h.append(String.format(Locale.ROOT, "%02x ", b));
                    a.append(b >= 32 && b < 127 ? (char) b : '.');
                } else {
                    h.append("   ");
                }
            }
            out.add(h + " |" + a + "|");
        }
        return out;
    }

    private static void cookieOwner(Doc.Line l, CookieObserver.View v, int in, int right) {
        int at = in + l.spans.getFirst().width() + 8;
        List<Component> tip = new ArrayList<>();
        if (v.login()) tip.add(Paint.c("Asked for during login, so it probably belongs to the proxy"));
        if (v.plugin() != null) tip.add(Paint.c("The name before the colon belongs to " + v.plugin()));
        if (tip.isEmpty()) return;
        if (v.login()) {
            int pw = Paint.pillWidth(Paint.c("proxy"), Paint.ACC, -1);
            if (at + pw > right) return;
            l.pill(at, "proxy", Paint.ACC, -1).last().tip(tip);
            at += pw + 8;
        }
        if (v.plugin() == null || right - at < 30) return;
        l.at(at).t(v.plugin(), Paint.text(), right - at).last().about(Doc.Subject.plugin(v.plugin())).tip(tip);
    }

    private static void cookies(ServerInfoScreen s, Doc d, int w) {
        List<CookieObserver.View> list = CookieObserver.list();
        Doc.Line head = title(d, "Cookies");
        if (list.isEmpty()) {
            sum(head, "None observed", Paint.dim(), 0);
            gapTo(d, emptyTop());
            d.add(Doc.note("The server has not tried to store or read any cookie on your client."));
            return;
        }
        int stored = 0, requested = 0;
        for (CookieObserver.View v : list) { if (v.stored()) stored++; if (v.requested()) requested++; }
        sum(head, stored + " stored, " + requested + " requested", Paint.dim(), w - head.cur);
        boolean m1 = HontunTheme.modern1(), rules = HontunTheme.smog() || HontunTheme.modern2();
        gapTo(d, emptyTop() - (Paint.vanilla() ? 2 : 0));
        int in = m1 ? 8 : HontunTheme.modern2() ? 12 : 10;
        Doc.Well well = m1 ? null : panel();
        for (int i = 0; i < list.size(); i++) {
            CookieObserver.View v = list.get(i);
            Doc.Line l = new Doc.Line(20);
            String st = v.size() + " B stored";
            int x = w - in, rx = -1, sx = -1;
            if (v.requested()) rx = x -= Paint.pillWidth(Paint.c("requested"), Paint.NORMAL, -1);
            if (v.stored()) sx = x -= (rx >= 0 ? 4 : 0) + Paint.pillWidth(Paint.c(st), Paint.NORMAL, -1);
            l.text(in, v.key(), Paint.sub(), Math.max(20, x - in - 8));
            if (sx >= 0) l.pill(sx, st, Paint.NORMAL, -1);
            cookieOwner(l, v, in, (sx >= 0 ? sx : rx) - 8);
            if (rx >= 0) l.pill(rx, "requested", Paint.NORMAL, -1);
            if (v.hex() != null) {
                List<Component> tip = new ArrayList<>();
                tip.add(Paint.c(v.key()));
                if (v.decoded() != null && !v.decoded().isEmpty()) {
                    String[] dls = v.decoded().split("\n");
                    int dmax = Math.min(dls.length, 8);
                    for (int j = 0; j < dmax; j++) tip.add(Paint.c(dls[j].length() > 96 ? dls[j].substring(0, 96) + "…" : dls[j]));
                    if (dls.length > dmax) tip.add(Paint.c((dls.length - dmax) + " more lines"));
                    tip.add(Paint.c("— hex —"));
                }
                tip.add(Paint.c(v.hex().length() > 96 ? v.hex().substring(0, 96) + "…" : v.hex()));
                l.tip = Doc.Tip.of(tip);
            }
            if (m1) {
                l.card = true;
                d.add(l);
                continue;
            }
            if (i > 0 && rules) {
                l.ruleTop = true;
                l.ruleX = 8;
            }
            l.rowBg = true;
            well.inner.add(l);
        }
        if (well != null) d.add(close(well));
        d.add(new Doc.Gap(6));
        if (CookieObserver.blocking()) {
            Doc.Line b = new Doc.Line(16).at(0).i(Paint.SHIELD, Paint.term() ? Paint.dim() : Paint.sub());
            if (Paint.iconW(Paint.SHIELD) > 0) b.sp(Paint.term() ? 6 : 5);
            d.add(b.t("Stores are blocked by HSpoofer", Paint.sub()));
        }
        Path f = CookieObserver.file();
        if (f != null) {
            Runnable openFile = () -> s.openFolder(f);
            Runnable openDir = () -> s.openFolder(f.getParent());
            Doc.Line l = new Doc.Line(16);
            int x = 0, fw = Paint.iconW(Paint.FILE), dw = Paint.iconW(Paint.FOLDER);
            if (fw > 0) {
                l.icon(x, Paint.FILE, Paint.acc()).last().on(openFile);
                x += fw + 5;
            }
            l.link(x, "Open file", openFile);
            x += Paint.w(Paint.c("Open file")) + t6(14, 14, 14, 14, 16, 18);
            if (dw > 0) {
                l.icon(x, Paint.FOLDER, Paint.acc()).last().on(openDir);
                x += dw + 4;
            }
            l.link(x, "hontun/cookies/" + f.getFileName(), openDir);
            l.last().tip(List.of(Paint.c("Show in folder"), Paint.c(f.toAbsolutePath().toString())));
            d.add(l);
        }
        d.add(new Doc.Gap(8));
        d.add(Doc.note("The server tried to store or read these cookies on your client."));
    }
}
