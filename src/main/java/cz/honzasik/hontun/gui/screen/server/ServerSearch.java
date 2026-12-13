package cz.honzasik.hontun.gui.screen.server;

import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.server.LanServer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

import java.text.Normalizer;
import java.util.Arrays;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.regex.Pattern;

public final class ServerSearch {
    public static final int MAX_LENGTH = 64;

    private static final Pattern LEGACY = Pattern.compile("§.?");
    private static final Pattern MARKS = Pattern.compile("\\p{M}+");
    private static final Pattern SPACE = Pattern.compile("\\s+");
    private static final String SMALL_FROM = "ᴀʙᴄᴅᴇꜰɢʜɪᴊᴋʟᴍɴᴏᴘǫʀꜱᴛᴜᴠᴡʏᴢғ";
    private static final String SMALL_TO = "abcdefghijklmnopqrstuvwyzf";
    private static final String[] NONE = new String[0];

    private static boolean offscreen;

    private final Map<Object, Hay> cache = new WeakHashMap<>();
    private String query = "";
    private String[] terms = NONE;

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
        return terms.length > 0;
    }

    public boolean set(String raw) {
        String q = raw == null ? "" : raw;
        String folded = fold(q);
        String[] next = folded.isEmpty() ? NONE : folded.split(" ");
        boolean changed = !Arrays.equals(next, terms);
        query = q;
        terms = next;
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
        return contains(hay.text);
    }

    public boolean matches(LanServer lan) {
        if (!active()) return true;
        return lan != null && contains(fold(lan.getMotd()));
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

    public static String fold(String s) {
        if (s == null || s.isEmpty()) return "";
        String t = Normalizer.normalize(LEGACY.matcher(s).replaceAll(""), Normalizer.Form.NFKC);
        StringBuilder small = new StringBuilder(t.length());
        t.codePoints().forEach(cp -> {
            int i = cp < 0x10000 ? SMALL_FROM.indexOf(cp) : -1;
            if (i >= 0) small.append(SMALL_TO.charAt(i));
            else small.appendCodePoint(cp);
        });
        t = MARKS.matcher(Normalizer.normalize(small, Normalizer.Form.NFD)).replaceAll("").toLowerCase(Locale.ROOT);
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
