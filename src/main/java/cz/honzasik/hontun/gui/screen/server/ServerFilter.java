package cz.honzasik.hontun.gui.screen.server;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

record ServerFilter(Kind kind, String value, boolean negative) {
    enum Kind {
        PLUGIN(true, Paint.PLUGINS), AC(true, Paint.SHIELD), VERSION(true, Paint.VERSION), SOFTWARE(true, Paint.SOFTWARE),
        COUNTRY(false, Paint.WORLD), IP(false, Paint.CONNECTION), PROXY(true, Paint.CONNECTION);

        final boolean saved;
        final int icon;

        Kind(boolean saved, int icon) {
            this.saved = saved;
            this.icon = icon;
        }
    }

    private static final String NAMES = "-?(?:plugin|ac|version|software|country|ip|proxy):";
    private static final Pattern TOKEN = Pattern.compile("(" + NAMES + ")(.*)");
    private static final Pattern PREFIX = Pattern.compile("(?<!\\S)" + NAMES, Pattern.CASE_INSENSITIVE);

    static boolean prefixed(String token) {
        return TOKEN.matcher(token).matches();
    }

    static ServerFilter parse(String token) {
        Matcher m = TOKEN.matcher(token);
        if (!m.matches() || m.group(2).isEmpty()) return null;
        String name = m.group(1);
        boolean no = name.charAt(0) == '-';
        return new ServerFilter(Kind.valueOf(name.substring(no ? 1 : 0, name.length() - 1).toUpperCase(Locale.ROOT)), m.group(2), no);
    }

    static List<int[]> prefixes(String text) {
        List<int[]> out = new ArrayList<>();
        Matcher m = PREFIX.matcher(text);
        while (m.find()) out.add(new int[]{m.start(), m.end()});
        return out;
    }

    static boolean openPrefix(String token) {
        return PREFIX.matcher(token).matches();
    }
}
