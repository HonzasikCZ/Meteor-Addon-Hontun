package cz.honzasik.hontun.gui.screen.server;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.client.server.LanServer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

public final class ServerSearch {
    public static final int MAX_LENGTH = 128;

    private static final Pattern LEGACY = Pattern.compile("§.?");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACE = Pattern.compile("\\s+");
    private static final String SMALL_FROM = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢғ";
    private static final String SMALL_TO = "abcdefghijklmnopqrstuvwyzf";
    private static final String[] NONE = new String[0];
    private static final ServerFilter[] NO_FILTERS = new ServerFilter[0];

    private static boolean offscreen;

    private final Map<Object, Hay> cache = new WeakHashMap<>();
    private String query = "";
    private String[] terms = NONE;
    private ServerFilter[] filters = NO_FILTERS;
    private boolean prefixed, byCountry;
    private final SavedServers saved = new SavedServers();
    private final Map<ServerData, MatchLine> reasons = new WeakHashMap<>();
    private final Set<ServerData> missing = new LinkedHashSet<>();

    public static ServerSearch of(Object screen) {
        return screen instanceof ServerSearchHost h ? h.hontun$search() : null;
    }

    public static boolean active(Object screen) {
        ServerSearch s = of(screen);
        return s != null && s.active();
    }

    public static boolean offscreen() {
        return offscreen;
    }

    public static void offscreen(boolean on) {
        offscreen = on;
    }

    public String query() {
        return query;
    }

    public boolean active() {
        return terms.length > 0 || filters.length > 0;
    }

    public boolean filtered() {
        return filters.length > 0;
    }

    public boolean prefixed() {
        return prefixed;
    }

    public Set<ServerData> missing() {
        return missing;
    }

    public MatchLine reason(ServerData data) {
        return filters.length == 0 ? null : reasons.get(data);
    }

    public void open(ServerList servers) {
        saved.open(servers);
    }

    public void restart() {
        reasons.clear();
        missing.clear();
    }

    public int signature(ServerData data) {
        return filters.length == 0 ? 0 : SavedServers.signature(data, byCountry);
    }

    public boolean loading(ServerData data) {
        return filters.length > 0 && saved.loading(data);
    }

    public boolean set(String raw) {
        String q = raw == null ? "" : raw;
        String folded = fold(q);
        List<String> words = new ArrayList<>();
        List<ServerFilter> wanted = new ArrayList<>();
        prefixed = byCountry = false;
        for (String t : folded.isEmpty() ? NONE : folded.split(" ")) {
            if (!ServerFilter.prefixed(t)) {
                words.add(t);
                continue;
            }
            prefixed = true;
            ServerFilter f = ServerFilter.parse(t);
            if (f == null || wanted.contains(f)) continue;
            wanted.add(f);
            byCountry |= f.kind() == ServerFilter.Kind.COUNTRY;
        }
        String[] next = words.toArray(NONE);
        ServerFilter[] nextFilters = wanted.toArray(NO_FILTERS);
        boolean changed = !Arrays.equals(next, terms) || !Arrays.equals(nextFilters, filters);
        query = q;
        terms = next;
        filters = nextFilters;
        if (changed) restart();
        return changed;
    }

    public boolean matches(ServerData data) {
        if (!active()) return true;
        if (data == null) return false;
        ServerData.State state = data.state();
        Component motd = state == ServerData.State.SUCCESSFUL || state == ServerData.State.INCOMPATIBLE ? data.motd : null;
        Hay hay = cache.get(data);
        if (hay == null || hay.motd != motd || !Objects.equals(hay.name, data.name)) {
            hay = new Hay(data.name, motd, fold((data.name == null ? "" : data.name) + " " + (motd == null ? "" : motd.getString())));
            cache.put(data, hay);
        }
        return filter(data, contains(hay.text));
    }

    private boolean filter(ServerData data, boolean ok) {
        if (filters.length == 0) return ok;
        List<SavedServers.Hit> hits = new ArrayList<>();
        boolean unsaved = false;
        for (ServerFilter f : filters) {
            SavedServers.Answer a = saved.ask(f, data);
            if (a.result() == SavedServers.Result.NO_DATA) unsaved = true;
            else if ((a.result() == SavedServers.Result.YES) == f.negative()) ok = false;
            else if (!f.negative() && !hits.contains(a.hit())) hits.add(a.hit());
        }
        if (ok && unsaved && saved.noData(data)) missing.add(data);
        else missing.remove(data);
        if (!ok || unsaved) return false;
        if (hits.isEmpty()) reasons.remove(data);
        else reasons.put(data, new MatchLine(hits));
        return true;
    }

    public boolean matches(LanServer lan) {
        if (!active()) return true;
        return lan != null && filters.length == 0 && contains(fold(lan.getMotd()));
    }

    public static boolean pending(ServerData data) {
        ServerData.State state = data.state();
        if (state == ServerData.State.INITIAL) return true;
        if (state != ServerData.State.PINGING) return false;
        return !(data.motd != null && data.motd.getContents() instanceof TranslatableContents t
                && t.getKey().startsWith("multiplayer.status.cannot_"));
    }

    private boolean contains(String text) {
        for (String t : terms) {
            if (!text.contains(t)) return false;
        }
        return true;
    }

    static String plainLetters(String s) {
        StringBuilder out = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> {
            int i = cp < 0x10000 ? SMALL_FROM.indexOf(cp) : -1;
            if (i >= 0) out.append(SMALL_TO.charAt(i));
            else out.appendCodePoint(cp);
        });
        return out.toString();
    }

    public static String fold(String s) {
        if (s == null || s.isEmpty()) return "";
        String t = Normalizer.normalize(LEGACY.matcher(s).replaceAll(""), Normalizer.Form.NFKC);
        t = MARKS.matcher(Normalizer.normalize(plainLetters(t), Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
        StringBuilder out = new StringBuilder(t.length());
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            switch (c) {
                case 'ł' -> out.append('l');
                case 'đ' -> out.append('d');
                case 'ø' -> out.append('o');
                case 'ı' -> out.append('i');
                case 'ħ' -> out.append('h');
                case 'ŧ' -> out.append('t');
                case 'ß' -> out.append("ss");
                case 'æ' -> out.append("ae");
                case 'œ' -> out.append("oe");
                case 'þ' -> out.append("th");
                default -> out.append(c);
            }
        }
        return SPACE.matcher(out).replaceAll(" ").strip();
    }

    private record Hay(String name, Component motd, String text) {
    }
}
