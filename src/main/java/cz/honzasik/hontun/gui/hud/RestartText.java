package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.gui.screen.server.ServerSearch;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class RestartText {
    static final int MAX_CHARS = 256;

    private static final Pattern WORD = Pattern.compile("(?<![a-z])(?:restart|reboot)(?!ed)[a-z]*");
    private static final Pattern PAST = Pattern.compile("(?<![a-z])(?:ago|every|last|pred|kazd[a-z]*)(?![a-z])");
    private static final Pattern UNIT = Pattern.compile(
            "(\\d{1,4})\\s{0,2}(hours?|hrs?|hodin[a-z]*|h|minutes?|minut[a-z]*|mins?|m|seconds?|sekund[a-z]*|vterin[a-z]*|secs?|sek|s)(?![a-z0-9])");
    private static final Pattern CLOCK = Pattern.compile("(?<![\\d:])(?:(\\d{1,2}):)?(\\d{1,2}):(\\d{2})(?![\\d:])");
    private static final Pattern AT = Pattern.compile("(?:\\bat|\\bv|\\bve|@)\\s{0,2}$");
    private static final int GLUE = 6;

    private RestartText() {}

    static String fold(String raw) {
        String s = raw == null ? "" : raw;
        return ServerSearch.fold(s.length() > MAX_CHARS ? s.substring(0, MAX_CHARS) : s);
    }

    static int word(String folded) {
        Matcher m = WORD.matcher(folded);
        return m.find() ? m.start() : -1;
    }

    static int seconds(String folded) {
        Matcher w = WORD.matcher(folded);
        if (!w.find() || PAST.matcher(folded).find()) return -1;
        int from = w.start(), to = w.end(), best = Integer.MAX_VALUE, seconds = -1, last = -1;
        Matcher u = UNIT.matcher(folded);
        while (u.find()) {
            int value = Integer.parseInt(u.group(1)) * unit(u.group(2));
            if (last >= 0 && u.start() - last <= GLUE) {
                seconds += value;
                last = u.end();
                continue;
            }
            int d = distance(u.start(), u.end(), from, to);
            if (d < best) {
                best = d;
                seconds = value;
                last = u.end();
            } else {
                last = -1;
            }
        }
        Matcher c = CLOCK.matcher(folded);
        while (c.find()) {
            int d = distance(c.start(), c.end(), from, to);
            if (d >= best || AT.matcher(folded.substring(0, c.start())).find()) continue;
            best = d;
            int hours = c.group(1) == null ? 0 : Integer.parseInt(c.group(1));
            seconds = hours * 3600 + Integer.parseInt(c.group(2)) * 60 + Integer.parseInt(c.group(3));
        }
        return seconds;
    }

    private static int distance(int start, int end, int from, int to) {
        return start >= to ? start - to : Math.max(0, from - end);
    }

    private static int unit(String u) {
        return u.startsWith("h") ? 3600 : u.startsWith("m") ? 60 : 1;
    }
}
