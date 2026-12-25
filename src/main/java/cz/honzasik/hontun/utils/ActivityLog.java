package cz.honzasik.hontun.utils;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

public final class ActivityLog {
    public enum Kind { BLOCKED, PACK, COOKIE, ASKED, MOVE, DIALOG }

    public enum Tone { NORMAL, GOOD, WARN, BAD }

    public record Entry(long at, long last, Kind kind, String title, String detail, String outcome, Tone tone, int count, int id) {
        private boolean same(Kind k, String t, String d, String o) {
            return kind == k && title.equals(t) && detail.equals(d) && outcome.equals(o);
        }
    }

    private static final int MAX = 200;
    private static final int MAX_TEXT = 200;
    private static final long MERGE_MS = 120_000L;
    private static final Pattern CODES = Pattern.compile("§.?|\\p{Cntrl}+");
    private static final List<Entry> LIST = new ArrayList<>();
    private static volatile int version;
    private static int ids;

    private ActivityLog() {}

    public static int add(Kind kind, String title, String detail, String outcome, Tone tone) {
        return add(kind, title, detail, outcome, tone, 1);
    }

    public static int add(Kind kind, String title, String detail, String outcome, Tone tone, int count) {
        String t = clip(title), d = clip(detail), o = clip(outcome);
        if (kind == null || t.isEmpty()) return 0;
        long now = System.currentTimeMillis();
        int n = Math.max(1, count);
        synchronized (LIST) {
            for (int i = 0; i < LIST.size(); i++) {
                Entry e = LIST.get(i);
                if (now - e.last() > MERGE_MS) break;
                if (!e.same(kind, t, d, o)) continue;
                LIST.remove(i);
                LIST.add(0, new Entry(e.at(), now, kind, t, d, o, e.tone(), (int) Math.min(Integer.MAX_VALUE, (long) e.count() + n), e.id()));
                version++;
                return e.id();
            }
            int id = ++ids;
            LIST.add(0, new Entry(now, now, kind, t, d, o, tone == null ? Tone.NORMAL : tone, n, id));
            while (LIST.size() > MAX) LIST.remove(LIST.size() - 1);
            version++;
            return id;
        }
    }

    public static boolean again(int id) {
        long now = System.currentTimeMillis();
        synchronized (LIST) {
            for (int i = 0; i < LIST.size(); i++) {
                Entry e = LIST.get(i);
                if (now - e.last() > MERGE_MS) return false;
                if (e.id() != id) continue;
                LIST.remove(i);
                LIST.add(0, new Entry(e.at(), now, e.kind(), e.title(), e.detail(), e.outcome(), e.tone(), e.count() + 1, id));
                version++;
                return true;
            }
        }
        return false;
    }

    public static void update(int id, String title, String detail, String outcome, Tone tone) {
        synchronized (LIST) {
            for (int i = 0; i < LIST.size(); i++) {
                Entry e = LIST.get(i);
                if (e.id() != id) continue;
                Entry next = new Entry(e.at(), e.last(), e.kind(), title == null ? e.title() : clip(title), detail == null ? e.detail() : clip(detail),
                        outcome == null ? e.outcome() : clip(outcome), tone == null ? e.tone() : tone, e.count(), id);
                if (next.equals(e)) return;
                LIST.set(i, next);
                version++;
                return;
            }
        }
    }

    public static int size() {
        synchronized (LIST) {
            return LIST.size();
        }
    }

    public static List<Entry> list() {
        synchronized (LIST) {
            return List.copyOf(LIST);
        }
    }

    public static int version() {
        return version;
    }

    public static void clear() {
        synchronized (LIST) {
            LIST.clear();
            version++;
        }
    }

    private static String clip(String s) {
        if (s == null) return "";
        String t = CODES.matcher(s.length() > 4 * MAX_TEXT ? s.substring(0, 4 * MAX_TEXT) : s).replaceAll(" ").strip();
        return t.length() <= MAX_TEXT ? t : t.substring(0, MAX_TEXT - 1) + "…";
    }
}
