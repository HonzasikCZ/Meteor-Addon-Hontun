package cz.honzasik.hontun.gui.screen.server;

import cz.honzasik.hontun.serverlog.LogModel;
import cz.honzasik.hontun.serverlog.ServerLog;
import cz.honzasik.hontun.utils.HontunGeo;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

final class SavedServers {
    enum Result { YES, NO, UNKNOWN, NO_DATA }

    record Hit(String value, String source, long at, int icon) {
        String origin() {
            if (at <= 0L) return source;
            long days = (System.currentTimeMillis() - at) / 86_400_000L;
            return source + ", " + (days < 1 || days > 6 ? PanelPages.ago(at) : days == 1 ? "1 day ago" : days + " days ago");
        }
    }

    record Answer(Result result, Hit hit) {
        static final Answer NO = new Answer(Result.NO, null);
        static final Answer UNKNOWN = new Answer(Result.UNKNOWN, null);
        static final Answer NO_DATA = new Answer(Result.NO_DATA, null);

        static Answer yes(String value, String source, long at, int icon) {
            return new Answer(Result.YES, new Hit(value, source, at, icon));
        }
    }

    private record Known(LogModel.ServerEntry entry, long at, String from, long pluginsAt, String pluginsFrom, List<String> plugins,
                         String anticheat, String software, String family, String version, String proxy) {
    }

    private record Saved(LogModel.View view, List<Known> servers) {
    }

    private static final long VISIT_SLACK_MS = 10_000L;

    private final Map<String, Saved> cache = new HashMap<>();

    void open(ServerList servers) {
        for (int i = 0; i < servers.size(); i++) {
            String ip = servers.get(i).ip;
            if (ip != null && !ip.isBlank()) ServerLog.forAddress(ip);
        }
    }

    static int signature(ServerData data, boolean country) {
        if (data.ip == null || data.ip.isBlank()) return 0;
        int h = System.identityHashCode(ServerLog.forAddress(data.ip).view());
        if (!country) return h;
        String cc = liveCountry(data);
        return h * 31 + (cc == null ? 0 : cc.hashCode());
    }

    boolean loading(ServerData data) {
        return data.ip != null && !data.ip.isBlank() && !ServerLog.forAddress(data.ip).view().loaded();
    }

    boolean noData(ServerData data) {
        if (data.ip == null || data.ip.isBlank()) return false;
        LogModel.View v = ServerLog.forAddress(data.ip).view();
        return v.loaded() && v.servers().isEmpty();
    }

    private Saved saved(ServerData data) {
        LogModel.View view = ServerLog.forAddress(data.ip).view();
        Saved s = cache.get(data.ip);
        if (s != null && s.view() == view) return s;
        if (s != null && !view.loaded()) return s;
        List<Known> out = new ArrayList<>();
        for (LogModel.ServerEntry e : view.servers()) {
            long at = e.lastSeen > 0L ? e.lastSeen : e.firstSeen;
            long pluginsAt = e.pluginsAt > 0L ? e.pluginsAt : at;
            List<String> plugins = new ArrayList<>(e.plugins.size());
            for (String p : e.plugins) plugins.add(ServerSearch.fold(p));
            out.add(new Known(e, at, from(view, e, at), pluginsAt, from(view, e, pluginsAt), plugins,
                    LogModel.named(e.anticheat) ? ServerSearch.fold(e.anticheat) : "",
                    LogModel.softwareKnown(e.software) ? ServerSearch.fold(e.software) : "", ServerSearch.fold(e.family),
                    version(e.version), ServerSearch.fold(e.proxy)));
        }
        out.sort((a, b) -> Long.compare(b.at(), a.at()));
        s = new Saved(view, out);
        cache.put(data.ip, s);
        return s;
    }

    private static String version(String v) {
        return v == null || v.isBlank() || "unknown".equalsIgnoreCase(v.strip()) ? "" : ServerSearch.fold(v);
    }

    private static String from(LogModel.View view, LogModel.ServerEntry e, long at) {
        for (LogModel.Visit v : view.visits()) {
            long end = v.open ? Long.MAX_VALUE : v.end + VISIT_SLACK_MS;
            if (at >= v.start - VISIT_SLACK_MS && at <= end) return v.bot ? "bot scan" : e.label();
        }
        return e.shotAt(0).bot() ? "bot scan" : e.label();
    }

    Answer ask(ServerFilter f, ServerData data) {
        if (data.ip == null || data.ip.isBlank()) return Answer.UNKNOWN;
        Saved s = saved(data);
        if (f.kind() == ServerFilter.Kind.IP) return ip(f, data, s.view());
        if (f.kind() == ServerFilter.Kind.COUNTRY) return country(f, data, s.view());
        boolean known = false;
        for (Known k : s.servers()) {
            Answer a = one(f, k);
            if (a.result() == Result.YES) return a;
            known |= a.result() == Result.NO;
        }
        if (f.kind() == ServerFilter.Kind.VERSION && !known) {
            LogModel.Ping p = s.view().lastPing();
            String v = p == null ? "" : version(p.version());
            if (!v.isEmpty()) return versionMatches(v, f.value()) ? Answer.yes(p.version(), "ping", p.at(), f.kind().icon) : Answer.NO;
        }
        if (known) return Answer.NO;
        return s.servers().isEmpty() ? Answer.NO_DATA : Answer.UNKNOWN;
    }

    private static String likely(String name, String confidence) {
        return LogModel.rank(confidence) == 1 ? "probably " + name : name;
    }

    private static Answer one(ServerFilter f, Known k) {
        LogModel.ServerEntry e = k.entry();
        String want = f.value();
        int icon = f.kind().icon;
        switch (f.kind()) {
            case AC -> {
                if (!k.anticheat().isEmpty()) return k.anticheat().contains(want) ? Answer.yes(likely(e.anticheat, e.anticheatConfidence), k.from(), k.at(), icon) : Answer.NO;
                if (!LogModel.NONE_FOUND.equals(e.anticheat)) return Answer.UNKNOWN;
                return "none".equals(want) ? Answer.yes("No anticheat found", k.from(), k.at(), icon) : Answer.NO;
            }
            case PLUGIN -> {
                if (!k.anticheat().isEmpty() && k.anticheat().contains(want)) return Answer.yes(likely(e.anticheat, e.anticheatConfidence), k.from(), k.at(), Paint.SHIELD);
                for (int i = 0; i < k.plugins().size(); i++) {
                    if (k.plugins().get(i).contains(want)) return Answer.yes(e.plugins.get(i), k.pluginsFrom(), k.pluginsAt(), icon);
                }
                return k.plugins().isEmpty() && e.pluginsAt <= 0L ? Answer.UNKNOWN : Answer.NO;
            }
            case SOFTWARE -> {
                if (k.software().isEmpty()) return Answer.UNKNOWN;
                return k.software().contains(want) || k.family().contains(want) ? Answer.yes(likely(e.software, e.confidence), k.from(), k.at(), icon) : Answer.NO;
            }
            case VERSION -> {
                if (k.version().isEmpty()) return Answer.UNKNOWN;
                return versionMatches(k.version(), want) ? Answer.yes(e.version, k.from(), k.at(), icon) : Answer.NO;
            }
            case PROXY -> {
                if (!k.proxy().isEmpty()) return k.proxy().contains(want) ? Answer.yes(ServerPages.cap(e.proxy), k.from(), k.at(), icon) : Answer.NO;
                if (!e.proxyKnown) return Answer.UNKNOWN;
                return "none".equals(want) ? Answer.yes("No proxy detected", k.from(), k.at(), icon) : Answer.NO;
            }
            default -> {
                return Answer.UNKNOWN;
            }
        }
    }

    static boolean versionMatches(String version, String want) {
        for (int i = version.indexOf(want); i >= 0; i = version.indexOf(want, i + 1)) {
            char before = i == 0 ? ' ' : version.charAt(i - 1);
            char after = i + want.length() >= version.length() ? ' ' : version.charAt(i + want.length());
            boolean startsNumber = Character.isDigit(want.charAt(0)) && (Character.isDigit(before) || before == '.');
            boolean cutsNumber = Character.isDigit(want.charAt(want.length() - 1)) && Character.isDigit(after);
            if (!startsNumber && !cutsNumber) return true;
        }
        return false;
    }

    private static Answer ip(ServerFilter f, ServerData data, LogModel.View view) {
        if (ServerSearch.fold(data.ip).contains(f.value())) return Answer.yes(data.ip, "server address", 0L, f.kind().icon);
        for (LogModel.Address a : view.addresses()) {
            if (a.ip().contains(f.value())) return Answer.yes(a.ip(), "resolved", a.to(), f.kind().icon);
            for (String ip : a.ips()) if (ip.contains(f.value())) return Answer.yes(ip, "resolved", a.to(), f.kind().icon);
        }
        return Answer.NO;
    }

    private static String liveCountry(ServerData data) {
        return data.type() == ServerData.Type.OTHER && !ServerSearch.pending(data) ? HontunGeo.country(data.ip) : null;
    }

    private static Answer country(ServerFilter f, ServerData data, LogModel.View view) {
        String cc = liveCountry(data), source = "address lookup";
        long at = 0L;
        if (cc == null || cc.isBlank()) {
            cc = null;
            for (LogModel.Address a : view.addresses()) {
                if (a.country().isBlank() || cc != null && a.to() <= at) continue;
                cc = a.country();
                at = a.to();
            }
        }
        if (cc == null) return Answer.UNKNOWN;
        String name = PanelPages.country(cc);
        return countryMatches(cc.toLowerCase(Locale.ROOT), ServerSearch.fold(name), f.value())
                ? Answer.yes(name, source, at, f.kind().icon) : Answer.NO;
    }

    private static boolean countryMatches(String cc, String name, String want) {
        String w = switch (want) {
            case "uk" -> "gb";
            case "usa" -> "us";
            default -> want;
        };
        return w.length() <= 2 ? cc.startsWith(w) : name.contains(w);
    }
}
