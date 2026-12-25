package cz.honzasik.hontun.bot.squad;

import cz.honzasik.hontun.bot.BotCompat;
import cz.honzasik.hontun.bot.BotDisconnect;
import cz.honzasik.hontun.bot.BotPasswords;
import cz.honzasik.hontun.bot.BotText;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;

final class SquadLog {
    static final SquadLog INSTANCE = new SquadLog();

    static final class Ear {
        private final Map<String, Long> shapes = new LinkedHashMap<>();
        private long burstAt;
        private int burst;
        private int skipped;
    }

    private record Heard(SquadBot bot, String label, Component text, String plain, boolean steady, boolean menu, long at) {
        boolean same(Heard o) {
            return label.equals(o.label) && plain.equals(o.plain);
        }
    }

    private record Mine(String plain, long at) {
    }

    private static final int LINES = 300;
    private static final int SHARED = 100;
    private static final int QUEUE = 512;
    private static final int MINE = 128;
    private static final int TEXT = 300;
    private static final int SHAPES = 8;
    private static final int BURST = 12;
    private static final long WAIT_MS = 1_200L;
    private static final long MATCH_MS = 3_000L;
    private static final long BURST_MS = 2_000L;
    private static final long STEADY_MS = 60_000L;
    private static final Optional<Boolean> STOP = Optional.of(Boolean.TRUE);

    private final List<Squad.Line> lines = new ArrayList<>();
    private final AtomicInteger version = new AtomicInteger();
    private final ConcurrentLinkedQueue<Heard> queue = new ConcurrentLinkedQueue<>();
    private final AtomicInteger queued = new AtomicInteger();
    private final List<Heard> waiting = new ArrayList<>();
    private final ArrayDeque<Mine> mine = new ArrayDeque<>();

    private SquadLog() {
    }

    void add(Squad.Mark mark, int bot, String text) {
        if (text == null) return;
        String t = text.replace('\n', ' ').replace('\r', ' ').strip();
        if (t.isEmpty()) return;
        int cap = mark == Squad.Mark.FAIL ? BotDisconnect.TEXT_CAP + 32 : TEXT;
        if (t.length() > cap) t = t.substring(0, cap) + "\u2026";
        put(new Squad.Line(System.currentTimeMillis(), mark, bot, t, null, bit(bot), false));
    }

    private void put(Squad.Line line) {
        synchronized (lines) {
            int at = lines.size();
            while (at > 0 && lines.get(at - 1).at() > line.at()) at--;
            lines.add(at, line);
            if (line.shared()) trimShared();
            while (lines.size() > LINES) lines.removeFirst();
        }
        version.incrementAndGet();
    }

    private void trimShared() {
        int n = 0;
        for (Squad.Line l : lines) if (l.shared()) n++;
        for (Iterator<Squad.Line> it = lines.iterator(); n > SHARED && it.hasNext(); ) {
            if (!it.next().shared()) continue;
            it.remove();
            n--;
        }
    }

    List<Squad.Line> lines() {
        synchronized (lines) {
            return new ArrayList<>(lines);
        }
    }

    int version() {
        return version.get();
    }

    void clear() {
        synchronized (lines) {
            lines.clear();
        }
        version.incrementAndGet();
    }

    void heard(SquadBot bot, BotText text) {
        switch (text.kind()) {
            case CHAT, SYSTEM -> hear(bot, "", text.component(), text.plain(), false, false, text.at());
            case ACTIONBAR -> hear(bot, "Action bar: ", text.component(), text.plain(), true, false, text.at());
            case TITLE -> hear(bot, "Title: ", text.component(), text.plain(), true, false, text.at());
            case SUBTITLE -> hear(bot, "Subtitle: ", text.component(), text.plain(), true, false, text.at());
            case BOSSBAR -> {
            }
        }
    }

    void menu(SquadBot bot, String label, Component title) {
        String plain = BotText.plain(title, BotText.PLAIN_CAP);
        hear(bot, label, Component.literal(plain), plain, false, true, System.currentTimeMillis());
    }

    private void hear(SquadBot bot, String label, Component text, String plain, boolean steady, boolean menu, long at) {
        if (bot.leaving || plain.isBlank() && !menu) return;
        if (queued.incrementAndGet() > QUEUE) {
            queued.decrementAndGet();
            return;
        }
        Component shown = clean(text);
        if (shown.getString().isBlank()) shown = Component.literal("(only pictures)");
        queue.add(new Heard(bot, label, shown, plain, steady, menu, at));
    }

    void mine(Packet<?> packet) {
        Component c = switch (packet) {
            case ClientboundSystemChatPacket p -> p.content();
            case ClientboundPlayerChatPacket p -> {
                Component content = BotCompat.unsignedContent(p);
                yield p.chatType().decorate(content == null ? Component.literal(p.body().content()) : content);
            }
            case ClientboundDisguisedChatPacket p -> p.chatType().decorate(p.message());
            case ClientboundSetTitleTextPacket p -> p.text();
            case ClientboundSetSubtitleTextPacket p -> p.text();
            case ClientboundSetActionBarTextPacket p -> p.text();
            default -> null;
        };
        if (c == null) return;
        String plain = BotText.plain(c, BotText.PLAIN_CAP);
        if (plain.isBlank()) return;
        synchronized (mine) {
            mine.addLast(new Mine(plain, System.currentTimeMillis()));
            while (mine.size() > MINE) mine.removeFirst();
        }
    }

    private boolean gotToo(Heard h) {
        synchronized (mine) {
            for (Mine m : mine) if (Math.abs(m.at() - h.at()) <= MATCH_MS && m.plain().equals(h.plain())) return true;
        }
        return false;
    }

    void tick(List<SquadBot> bots, long now, boolean all) {
        Heard next;
        while ((next = queue.poll()) != null) {
            queued.decrementAndGet();
            waiting.add(next);
        }
        while (!waiting.isEmpty() && (all || now - waiting.getFirst().at() >= WAIT_MS)) {
            Heard h = waiting.removeFirst();
            List<SquadBot> who = new ArrayList<>();
            who.add(h.bot());
            for (Iterator<Heard> it = waiting.iterator(); it.hasNext(); ) {
                Heard o = it.next();
                if (who.contains(o.bot()) || !o.same(h)) continue;
                who.add(o.bot());
                it.remove();
            }
            show(h, who, now);
        }
        for (SquadBot sb : bots) if (sb.ear.skipped > 0 && (all || now - sb.ear.burstAt > BURST_MS)) skipped(sb);
    }

    private void show(Heard h, List<SquadBot> who, long now) {
        boolean shared = !h.menu() && gotToo(h);
        if (h.steady()) who.removeIf(sb -> repeated(sb.ear, h, now));
        if (!shared) who.removeIf(sb -> flood(sb, now));
        if (who.isEmpty()) return;
        int bits = 0;
        Component text = h.text();
        String plain = h.plain();
        for (SquadBot sb : who) {
            bits |= bit(sb.id);
            String secret = BotPasswords.get().peek(sb.address, sb.name);
            if (secret == null || secret.isEmpty() || !plain.contains(secret) && !text.getString().contains(secret)) continue;
            plain = plain.replace(secret, "********");
            text = Component.literal(plain.length() > TEXT ? plain.substring(0, TEXT) : plain);
        }
        String head = (who.size() > 1 ? who.size() + " bots: " : "") + h.label();
        Component full = head.isEmpty() ? text : Component.empty().append(Component.literal(head)).append(text);
        put(new Squad.Line(h.at(), h.menu() ? Squad.Mark.MENU : Squad.Mark.GOT, who.size() == 1 ? who.getFirst().id : 0, full.getString(), full, bits, shared));
    }

    private static boolean repeated(Ear ear, Heard h, long now) {
        StringBuilder sb = new StringBuilder(h.label());
        for (int i = 0; i < h.plain().length(); i++) if (Character.isLetter(h.plain().charAt(i))) sb.append(h.plain().charAt(i));
        String shape = sb.toString();
        Long last = ear.shapes.remove(shape);
        boolean again = last != null && now - last < STEADY_MS;
        ear.shapes.put(shape, again ? last : now);
        if (ear.shapes.size() > SHAPES) ear.shapes.remove(ear.shapes.keySet().iterator().next());
        return again;
    }

    private boolean flood(SquadBot sb, long now) {
        Ear ear = sb.ear;
        if (now - ear.burstAt > BURST_MS) {
            if (ear.skipped > 0) skipped(sb);
            ear.burstAt = now;
            ear.burst = 0;
        }
        if (++ear.burst <= BURST) return false;
        ear.skipped++;
        return true;
    }

    private void skipped(SquadBot sb) {
        int n = sb.ear.skipped;
        sb.ear.skipped = 0;
        add(Squad.Mark.NOTE, sb.id, n == 1 ? "1 more message came too fast to show" : n + " more messages came too fast to show");
    }

    static int bit(int bot) {
        return bot > 0 && bot <= 32 ? 1 << bot - 1 : 0;
    }

    private static Component clean(Component text) {
        MutableComponent out = Component.empty();
        int[] left = {TEXT};
        try {
            text.visit((style, part) -> {
                StringBuilder sb = new StringBuilder(Math.min(part.length(), left[0]));
                for (int i = 0; i < part.length() && left[0] > 0; i++) {
                    char c = part.charAt(i);
                    if (c == '\n' || c == '\r' || c == '\t') c = ' ';
                    if (c < ' ' || c >= '\uE000' && c <= '\uF8FF' || Character.isSurrogate(c)) continue;
                    sb.append(c);
                    left[0]--;
                }
                if (!sb.isEmpty()) out.append(Component.literal(sb.toString()).withStyle(look(style)));
                return left[0] > 0 ? Optional.<Boolean>empty() : STOP;
            }, Style.EMPTY);
        } catch (RuntimeException e) {
            return Component.literal(BotText.plain(text, TEXT));
        }
        if (left[0] <= 0) out.append("\u2026");
        return out;
    }

    private static Style look(Style s) {
        Style out = Style.EMPTY.withColor(s.getColor());
        if (s.isBold()) out = out.withBold(true);
        if (s.isItalic()) out = out.withItalic(true);
        if (s.isUnderlined()) out = out.withUnderlined(true);
        if (s.isStrikethrough()) out = out.withStrikethrough(true);
        return out;
    }
}
