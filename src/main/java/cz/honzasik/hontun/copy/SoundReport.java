package cz.honzasik.hontun.copy;

import cz.honzasik.hontun.copy.capture.MenuSnapshot;
import cz.honzasik.hontun.inspect.Out;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class SoundReport {
    private static final int MAX_ROWS = 6;
    private static final int MAX_AROUND = 3;
    private static final int MAX_KNOWN = 128;
    private static final int MAX_ID_W = 170;
    private static final int GAP = 10;
    private static final long JINGLE_MS = 400L;
    private static final List<String> COUNTS = List.of("", "one", "two", "three", "four", "five", "six");

    private record Group(List<SoundLog.Played> sounds, int times) {
        boolean jingle() {
            return sounds.size() > 1;
        }
    }

    private record Row(SoundLog.Played sound, int times) {}

    private static final Map<String, List<MenuSnapshot.Sound>> KNOWN = new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<String, List<MenuSnapshot.Sound>> eldest) {
            return size() > MAX_KNOWN;
        }
    };

    private SoundReport() {}

    public static Component build() {
        List<Group> groups = groups(SoundLog.you());
        List<Group> around = groups(SoundLog.around());
        if (groups.isEmpty() && around.isEmpty()) return Out.muted("The server has not played any sound yet.");
        List<Row> rows = new ArrayList<>();
        Group jingle = null;
        int from = 0;
        for (Group g : groups) {
            if (rows.size() >= MAX_ROWS) break;
            if (g.jingle() && jingle == null) {
                jingle = g;
                from = rows.size();
            }
            for (SoundLog.Played p : g.sounds()) if (rows.size() < MAX_ROWS) rows.add(new Row(p, g.times()));
        }
        List<Row> near = new ArrayList<>();
        if (rows.size() < MAX_ROWS - MAX_AROUND + 1) {
            for (Group g : around) for (SoundLog.Played p : g.sounds()) if (near.size() < MAX_AROUND) near.add(new Row(p, g.times()));
        }
        int[] cols = columns(rows, near);
        long now = System.currentTimeMillis();
        MutableComponent out = Out.header("Last sounds").append(Out.muted("  " + (rows.isEmpty() ? "around you, none was played at you" : "played at you")));
        for (Row r : rows) out.append(Component.literal("\n")).append(line(r, cols, now));
        if (!near.isEmpty()) {
            if (!rows.isEmpty()) out.append(Component.literal("\n")).append(Out.muted("Around you"));
            for (Row r : near) out.append(Component.literal("\n")).append(line(r, cols, now));
        }
        if (jingle != null) {
            int shown = Math.min(jingle.sounds().size(), MAX_ROWS - from);
            out.append(Component.literal("\n")).append(Out.text(jingle(jingle.sounds().size(), shown, from, rows.size()) + " ")).append(deluxe(jingle.sounds()));
        } else {
            Row first = rows.isEmpty() ? near.getFirst() : rows.getFirst();
            out.append(Component.literal("\n")).append(Out.text("The first one: ")).append(deluxe(List.of(first.sound())));
        }
        return out;
    }

    private static String jingle(int all, int shown, int from, int rows) {
        String which = shown == rows && all == shown && rows > 1 ? rows == 2 ? "Both are" : "All " + COUNTS.get(shown) + " are"
            : from == 0 ? "The first " + COUNTS.get(shown) + " are"
            : from + shown == rows ? "The last " + COUNTS.get(shown) + " are"
            : "Rows " + (from + 1) + " to " + (from + shown) + " are";
        return which + (all > shown ? " part of one jingle with " + all + " sounds." : " one jingle.");
    }

    private static List<Group> groups(List<SoundLog.Played> log) {
        List<Group> out = new ArrayList<>();
        List<SoundLog.Played> run = new ArrayList<>();
        for (SoundLog.Played p : log) {
            if (!run.isEmpty() && p.at() - run.getLast().at() > JINGLE_MS) {
                close(out, run);
                run = new ArrayList<>();
            }
            run.add(p);
        }
        close(out, run);
        return out.reversed();
    }

    private static void close(List<Group> out, List<SoundLog.Played> run) {
        if (run.isEmpty()) return;
        boolean mixed = false;
        for (SoundLog.Played p : run) if (!p.sameSound(run.getFirst())) mixed = true;
        if (mixed) {
            out.add(new Group(run, 1));
            return;
        }
        Group last = out.isEmpty() ? null : out.getLast();
        List<SoundLog.Played> one = List.of(run.getLast());
        if (last != null && !last.jingle() && last.sounds().getFirst().sameSound(one.getFirst())) {
            out.set(out.size() - 1, new Group(one, last.times() + run.size()));
        } else {
            out.add(new Group(one, run.size()));
        }
    }

    private static int[] columns(List<Row> rows, List<Row> near) {
        int[] cols = new int[3];
        for (List<Row> part : List.of(rows, near)) {
            for (Row r : part) {
                cols[0] = Math.max(cols[0], width(name(r)));
                cols[1] = Math.max(cols[1], width("pitch " + decimal(r.sound().pitch())));
                cols[2] = Math.max(cols[2], width("vol " + decimal(r.sound().volume())));
            }
        }
        return cols;
    }

    private static String decimal(float value) {
        String s = SoundLog.number(value);
        return s.indexOf('.') < 0 ? s + ".0" : s;
    }

    private static String name(Row r) {
        String times = r.times() > 1 ? " \u00D7" + r.times() : "";
        String id = r.sound().shown();
        if (width(id + times) <= MAX_ID_W) return id + times;
        int n = id.length();
        while (n > 1 && width(id.substring(0, n) + "\u2026" + times) > MAX_ID_W) n--;
        return id.substring(0, n) + "\u2026" + times;
    }

    private static MutableComponent line(Row r, int[] cols, long now) {
        SoundLog.Played p = r.sound();
        String copy = command(p);
        remember(copy, List.of(new MenuSnapshot.Sound(p.id(), p.source(), p.volume(), p.pitch(), 0)));
        MutableComponent hover = Out.value(copy).append(Component.literal("\n"))
            .append(Out.text(known(p.id()) ? "Click to copy, right click to play" : "Click to copy. None of your packs has this sound, so it can't be played"));
        if (!p.you()) hover.append(Component.literal("\n")).append(Out.muted(p.away() < 0 ? "Played by an entity" : Math.round(p.away()) + " blocks away"));
        String name = name(r), pitch = "pitch " + decimal(p.pitch()), volume = "vol " + decimal(p.volume());
        return Component.empty().append(Out.value(name)).append(pad(cols[0] - width(name) + GAP))
            .append(Out.text(pitch)).append(pad(cols[1] - width(pitch) + GAP))
            .append(Out.text(volume)).append(pad(cols[2] - width(volume) + GAP))
            .append(Out.muted(ago(now - p.at())))
            .withStyle(s -> s.withHoverEvent(new HoverEvent.ShowText(hover)).withClickEvent(new ClickEvent.CopyToClipboard(copy)));
    }

    private static MutableComponent deluxe(List<SoundLog.Played> sounds) {
        long first = sounds.getFirst().at();
        List<MenuSnapshot.Sound> list = new ArrayList<>();
        StringBuilder sb = new StringBuilder();
        for (SoundLog.Played p : sounds) {
            MenuSnapshot.Sound s = new MenuSnapshot.Sound(p.id(), p.source(), p.volume(), p.pitch(), Math.round((p.at() - first) / 50f));
            list.add(s);
            if (!sb.isEmpty()) sb.append('\n');
            sb.append("- '").append(SoundLog.deluxe(s)).append('\'');
        }
        String copy = sb.toString();
        remember(copy, list);
        MutableComponent hover = Out.value(copy).append(Component.literal("\n")).append(Out.text("Click to copy, right click to play"));
        return Out.value("Copy as DeluxeMenus").withStyle(s -> s.withUnderlined(true)
            .withHoverEvent(new HoverEvent.ShowText(hover)).withClickEvent(new ClickEvent.CopyToClipboard(copy)));
    }

    public static String command(SoundLog.Played p) {
        return "/playsound " + p.id() + " " + p.source() + " @s ~ ~ ~ " + SoundLog.number(p.volume()) + " " + SoundLog.number(p.pitch());
    }

    private static MutableComponent pad(int width) {
        int normal = width(" "), bold = Minecraft.getInstance().font.width(Component.literal(" ").setStyle(Style.EMPTY.withBold(true)));
        if (normal <= 0) return Component.literal("  ");
        if (bold > normal) {
            for (int b = 0; b * bold <= width && b < normal; b++) {
                if ((width - b * bold) % normal != 0) continue;
                MutableComponent out = Component.literal(" ".repeat((width - b * bold) / normal));
                if (b > 0) out.append(Component.literal(" ".repeat(b)).setStyle(Style.EMPTY.withBold(true)));
                return out;
            }
        }
        return Component.literal(" ".repeat(Math.max(1, Math.round(width / (float) normal))));
    }

    private static int width(String s) {
        return Minecraft.getInstance().font.width(s);
    }

    private static String ago(long ms) {
        long s = Math.max(0, ms / 1000);
        if (s < 1) return "now";
        if (s < 60) return s + " s";
        long m = s / 60;
        return m < 60 ? m + " min" : m / 60 + " h";
    }

    private static boolean known(String id) {
        Identifier sound = Identifier.tryParse(id);
        return sound != null && Minecraft.getInstance().getSoundManager().getSoundEvent(sound) != null;
    }

    private static void remember(String copy, List<MenuSnapshot.Sound> sounds) {
        KNOWN.remove(copy);
        KNOWN.put(copy, sounds);
    }

    public static boolean play(String copied) {
        List<MenuSnapshot.Sound> sounds = KNOWN.get(copied);
        if (sounds == null) return false;
        for (MenuSnapshot.Sound s : sounds) {
            Identifier id = Identifier.tryParse(s.id());
            if (id == null) continue;
            SimpleSoundInstance sound = SimpleSoundInstance.forUI(SoundEvent.createVariableRangeEvent(id), s.pitch(), s.volume());
            if (s.delay() > 0) Minecraft.getInstance().getSoundManager().playDelayed(sound, s.delay());
            else Minecraft.getInstance().getSoundManager().play(sound);
        }
        return true;
    }
}
