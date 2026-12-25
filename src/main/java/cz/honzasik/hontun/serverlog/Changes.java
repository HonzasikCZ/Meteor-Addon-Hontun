package cz.honzasik.hontun.serverlog;

import cz.honzasik.hontun.utils.ChannelPlugins;
import cz.honzasik.hontun.utils.ProxySigns;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

public final class Changes {
    public enum Kind { PLUGINS, ANTICHEAT, SOFTWARE, VERSION, PROXY, PACK, WORLDS, CHANNELS, VIEW, SIMULATION, SLOTS, SECURE_CHAT, HARDCORE }

    public record Change(Kind kind, String before, String after, List<String> added, List<String> removed) {
        static Change value(Kind kind, String before, String after) {
            return new Change(kind, before, after, List.of(), List.of());
        }

        static Change lists(Kind kind, List<String> added, List<String> removed) {
            return new Change(kind, "", "", List.copyOf(added), List.copyOf(removed));
        }

        public int count() {
            return added.isEmpty() && removed.isEmpty() ? 1 : added.size() + removed.size();
        }
    }

    public record Since(long at, int server, LogModel.Shot before, LogModel.Shot now, List<Change> changes) {
        public int count() {
            int n = 0;
            for (Change c : changes) n += c.count();
            return n;
        }

        public Change of(Kind kind) {
            for (Change c : changes) if (c.kind() == kind) return c;
            return null;
        }
    }

    private static final long NEW_MAP_MS = 30L * 86_400_000L;

    private static LogModel.View seen;
    private static int seenHop;
    private static Since cached;

    private Changes() {}

    public static synchronized Since current() {
        HopTracker.Hop hop = HopTracker.current();
        ServerLog log = HopTracker.log();
        if (hop == null || log == null) return null;
        LogModel.View view = log.view();
        if (view == seen && hop.number() == seenHop) return cached;
        seen = view;
        seenHop = hop.number();
        cached = read(view, hop.number());
        return cached;
    }

    public static LogModel.ServerEntry entry() {
        HopTracker.Hop hop = HopTracker.current();
        ServerLog log = HopTracker.log();
        return hop == null || log == null ? null : entry(log.view(), hop.number());
    }

    public static LogModel.View view() {
        ServerLog log = HopTracker.log();
        return HopTracker.current() == null || log == null ? null : log.view();
    }

    public record MapTale(LogModel.ServerEntry same, long newSince) {}

    public static MapTale map(String world, String id) {
        MapTale none = new MapTale(null, 0L);
        LogModel.View view = view();
        LogModel.ServerEntry here = entry();
        if (view == null || here == null || world == null || id == null) return none;
        LogModel.MapId now = null, before = null;
        for (LogModel.MapId m : here.maps) {
            if (m.id().equals(id) && !m.world().equals(world)) return none;
            if (!m.world().equals(world)) continue;
            if (m.id().equals(id)) now = m;
            else if (number(m.id()) == number(id) && (before == null || m.lastAt() > before.lastAt())) before = m;
        }
        if (now == null) return none;
        LogModel.ServerEntry same = null;
        int copies = 0;
        for (LogModel.ServerEntry e : view.servers()) {
            if (e.index == here.index || e.maps.stream().noneMatch(m -> m.id().equals(id))) continue;
            copies++;
            if (same == null || e.lastSeen > same.lastSeen) same = e;
        }
        boolean fresh = before != null && before.lastAt() < now.firstAt() && before.joins() > 1 && System.currentTimeMillis() - now.firstAt() < NEW_MAP_MS;
        return new MapTale(copies > 2 ? null : same, fresh ? before.lastAt() : 0L);
    }

    public static boolean number(String id) {
        for (int i = id.startsWith("-") ? 1 : 0; i < id.length(); i++) if (id.charAt(i) < '0' || id.charAt(i) > '9') return false;
        return true;
    }

    private static LogModel.ServerEntry entry(LogModel.View view, int hop) {
        LogModel.Visit v = view.lastVisit();
        if (v == null || !v.open || hop < 1 || hop > v.hops.size()) return null;
        return view.server(v.hops.get(hop - 1).server());
    }

    private static Since read(LogModel.View view, int hop) {
        LogModel.ServerEntry e = entry(view, hop);
        if (e == null || e.history.isEmpty()) return null;
        LogModel.Shot before = e.history.get(0), now = e.now();
        return new Since(before.at(), e.index, before, now, between(before, now, true));
    }

    public static List<Change> between(LogModel.Shot before, LogModel.Shot now, boolean channels) {
        List<Change> out = new ArrayList<>();
        if (before == null || now == null) return out;
        if (before.pluginsAt() > 0L && now.pluginsAt() > before.pluginsAt()) {
            List<String> old = plugins(before), fresh = plugins(now);
            List<String> added = before.pluginsPart() ? List.of() : minus(fresh, old), removed = now.pluginsPart() ? List.of() : minus(old, fresh);
            if (!added.isEmpty() || !removed.isEmpty()) out.add(Change.lists(Kind.PLUGINS, added, removed));
        }
        anticheat(out, before, now);
        if (LogModel.softwareKnown(before.software()) && LogModel.softwareKnown(now.software()) && LogModel.rank(before.confidence()) >= 2
                && LogModel.rank(now.confidence()) >= 2 && !before.software().equalsIgnoreCase(now.software())) {
            out.add(Change.value(Kind.SOFTWARE, before.software(), now.software()));
        }
        if (before.versionExact() && now.versionExact() && differ(before.version(), now.version())) {
            out.add(Change.value(Kind.VERSION, before.version(), now.version()));
        }
        if (before.proxyKnown() && now.proxyKnown() && differ(proxy(before), proxy(now))) {
            out.add(Change.value(Kind.PROXY, before.proxy(), now.proxy()));
        }
        packs(out, before.packs(), now.packs());
        if (!before.levels().isEmpty() && !now.levels().isEmpty()) lists(out, Kind.WORLDS, before.levels(), now.levels());
        if (channels && before.channelsAll() && now.channelsAll() && !before.channelNames().isEmpty() && !now.channelNames().isEmpty()
                && before.channelNames().size() < LogModel.MAX_LIST && now.channelNames().size() < LogModel.MAX_LIST) {
            List<String> added = minus(now.channelNames(), before.channelNames());
            if (!added.isEmpty()) out.add(Change.lists(Kind.CHANNELS, added, List.of()));
        }
        number(out, Kind.VIEW, before.viewDistance(), now.viewDistance());
        number(out, Kind.SIMULATION, before.simulationDistance(), now.simulationDistance());
        number(out, Kind.SLOTS, before.maxPlayers(), now.maxPlayers());
        flag(out, Kind.SECURE_CHAT, before.secureChat(), now.secureChat());
        flag(out, Kind.HARDCORE, before.hardcore(), now.hardcore());
        return out;
    }

    private static String proxy(LogModel.Shot shot) {
        String p = shot.proxy() == null ? "" : shot.proxy();
        return p.startsWith(ProxySigns.PROBABLY) ? p.substring(ProxySigns.PROBABLY.length()) : p;
    }

    private static List<String> plugins(LogModel.Shot shot) {
        return shot.plugins().stream().map(ChannelPlugins::canonical).distinct().toList();
    }

    private static void anticheat(List<Change> out, LogModel.Shot before, LogModel.Shot now) {
        boolean had = LogModel.named(before.anticheat()) && LogModel.rank(before.anticheatConfidence()) >= 2;
        boolean has = LogModel.named(now.anticheat()) && LogModel.rank(now.anticheatConfidence()) >= 2;
        boolean none = LogModel.NONE_FOUND.equals(before.anticheat()), gone = LogModel.NONE_FOUND.equals(now.anticheat());
        if (has && had && !before.anticheat().equalsIgnoreCase(now.anticheat())) out.add(Change.value(Kind.ANTICHEAT, before.anticheat(), now.anticheat()));
        else if (has && none) out.add(Change.value(Kind.ANTICHEAT, "", now.anticheat()));
        else if (had && gone) out.add(Change.value(Kind.ANTICHEAT, before.anticheat(), ""));
    }

    private static void packs(List<Change> out, List<LogModel.Pack> before, List<LogModel.Pack> now) {
        List<String> a = urls(before), b = urls(now);
        if (a.isEmpty() && b.isEmpty()) return;
        List<String> added = minus(b, a), removed = minus(a, b);
        if (!added.isEmpty() && !removed.isEmpty()) out.add(Change.value(Kind.PACK, removed.get(0), added.get(0)));
        else if (!added.isEmpty() && a.isEmpty()) out.add(Change.value(Kind.PACK, "", added.get(0)));
        else if (!added.isEmpty()) out.add(Change.lists(Kind.PACK, added, List.of()));
    }

    private static List<String> urls(List<LogModel.Pack> packs) {
        List<String> out = new ArrayList<>();
        for (LogModel.Pack p : packs) {
            String u = p.url();
            int q = u.indexOf('?'), h = u.indexOf('#');
            int cut = q < 0 ? h : h < 0 ? q : Math.min(q, h);
            if (cut >= 0) u = u.substring(0, cut);
            if (!u.isBlank()) out.add(u);
        }
        return out;
    }

    private static void lists(List<Change> out, Kind kind, List<String> before, List<String> now) {
        List<String> added = minus(now, before), removed = minus(before, now);
        if (!added.isEmpty() || !removed.isEmpty()) out.add(Change.lists(kind, added, removed));
    }

    private static void number(List<Change> out, Kind kind, int before, int now) {
        if (before > 0 && now > 0 && before != now) out.add(Change.value(kind, String.valueOf(before), String.valueOf(now)));
    }

    private static void flag(List<Change> out, Kind kind, int before, int now) {
        if (before >= 0 && now >= 0 && before != now) out.add(Change.value(kind, before == 1 ? "on" : "off", now == 1 ? "on" : "off"));
    }

    private static boolean differ(String a, String b) {
        return a != null && b != null && !a.isBlank() && !b.isBlank() && !a.equalsIgnoreCase(b);
    }

    private static List<String> minus(List<String> a, List<String> b) {
        Set<String> skip = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        skip.addAll(b);
        List<String> out = new ArrayList<>();
        for (String s : a) if (!skip.contains(s)) out.add(s);
        return out;
    }
}
