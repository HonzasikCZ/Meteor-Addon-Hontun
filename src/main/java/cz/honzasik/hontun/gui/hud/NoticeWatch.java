package cz.honzasik.hontun.gui.hud;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.utils.PackScan;
import cz.honzasik.hontun.utils.ResourcePackInfo;
import cz.honzasik.hontun.utils.ServerFacts;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.LerpingBossEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ArrayBlockingQueue;

public final class NoticeWatch {
    private enum Source {
        CHAT("chat"), TITLE("title"), SUBTITLE("title"), ACTION_BAR("action bar"), BOSS_BAR("boss bar");

        final String label;

        Source(String label) {
            this.label = label;
        }
    }

    private record Heard(Source source, Component text) {}

    private static final NoticeWatch INSTANCE = new NoticeWatch();
    private static final ArrayBlockingQueue<Heard> HEARD = new ArrayBlockingQueue<>(32);
    private static final long LIFE_MS = 7_000L;
    private static final long TREE_SETTLE_MS = 10_000L;
    private static final long COMMANDS_EVERY_MS = 30_000L;
    private static final long RESTART_EVERY_MS = 240_000L;
    private static final long RESTART_LAST_MS = 30_000L;
    private static final long TITLE_PAIR_MS = 3_000L;
    private static final long MOVE_MIN_MS = 2_000L;
    private static final long MOVE_MAX_MS = 8_000L;
    private static final int RESTART_WITHIN_S = 15 * 60;
    private static final int MAX_ROOTS = 8_192;
    private static final int MAX_BARS = 16;
    private static final int LOGIN_ROOTS = 15;

    private HopTracker.Hop hop;
    private int server;
    private int cameFrom;
    private boolean moved;
    private CommandDispatcher<?> tree;
    private final Set<String> roots = new HashSet<>();
    private final Set<String> fresh = new HashSet<>();
    private long commandsAt;
    private long restartAt;
    private int restartLeft;
    private String title = "", subtitle = "";
    private long titleAt, subtitleAt;
    private final Set<String> packs = new HashSet<>();
    private int ticks;
    private boolean failed;

    private NoticeWatch() {}

    static void init() {
        MeteorClient.EVENT_BUS.subscribe(INSTANCE);
    }

    public static void forget() {
        HEARD.clear();
    }

    @EventHandler
    private void onPacket(PacketEvent.Receive event) {
        if (HopTracker.current() == null) return;
        Heard h = switch (event.packet) {
            case ClientboundSystemChatPacket p -> new Heard(p.overlay() ? Source.ACTION_BAR : Source.CHAT, p.content());
            case ClientboundDisguisedChatPacket p -> new Heard(Source.CHAT, p.chatType().decorate(p.message()));
            case ClientboundSetTitleTextPacket p -> new Heard(Source.TITLE, p.text());
            case ClientboundSetSubtitleTextPacket p -> new Heard(Source.SUBTITLE, p.text());
            case ClientboundSetActionBarTextPacket p -> new Heard(Source.ACTION_BAR, p.text());
            default -> null;
        };
        if (h != null && h.text() != null) HEARD.offer(h);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (failed) return;
        try {
            tick();
        } catch (Throwable t) {
            failed = true;
            HEARD.clear();
            Hontun.LOG.warn("[Hontun] The notice watch failed and was turned off until restart", t);
        }
    }

    private void tick() {
        Minecraft mc = Minecraft.getInstance();
        HopTracker.Hop now = HopTracker.current();
        if (now != hop) changed(now);
        if (mc.level == null || mc.player == null || now == null) {
            HEARD.clear();
            return;
        }
        for (Heard h; (h = HEARD.poll()) != null; ) hear(mc, h);
        if (++ticks % 20 != 0) return;
        ServerFacts.Facts f = ServerFacts.now();
        if (f == null) return;
        if (moved) move(f, System.currentTimeMillis() - now.at());
        else if (f.server() > 0) server = f.server();
        commands(mc, now);
        bars(mc);
        packs(f);
    }

    private void changed(HopTracker.Hop now) {
        boolean switched = hop != null && now != null && now.number() > 1;
        if (now == null || !switched) {
            server = 0;
            cameFrom = 0;
            packs.clear();
        } else {
            if (!moved) cameFrom = server;
            server = 0;
        }
        moved = switched && !JoinCard.arriving(now);
        hop = now;
        tree = null;
        roots.clear();
        fresh.clear();
        commandsAt = 0L;
        restartAt = 0L;
        restartLeft = 0;
        title = "";
        subtitle = "";
    }

    private void move(ServerFacts.Facts f, long age) {
        if (age < MOVE_MIN_MS || age < MOVE_MAX_MS && (f.server() == 0 || f.software().isEmpty())) return;
        moved = false;
        server = f.server();
        if (server > 0 && server == cameFrom) return;
        String software = HudText.likelySoftware(f), anticheat = HudText.likelyAnticheat(f);
        String what = HudText.cap(software.isEmpty() ? anticheat : f.named() ? software + ", " + anticheat : software);
        Notices.show("move", Paint.SWAP, Notices.Tone.ACCENT, server > 0 ? "Now on Server " + server : "Moved to another server", LIFE_MS,
                Notices.text(what), Notices.side(cameFrom > 0 ? "was Server " + cameFrom : ""));
    }

    private void commands(Minecraft mc, HopTracker.Hop now) {
        ClientPacketListener c = mc.getConnection();
        CommandDispatcher<?> current = c == null ? null : c.getCommands();
        if (current == null) return;
        long time = System.currentTimeMillis();
        if (current != tree) {
            tree = current;
            boolean settled = time - now.at() > TREE_SETTLE_MS && !roots.isEmpty();
            int before = roots.size();
            List<String> added = new ArrayList<>();
            for (CommandNode<?> n : current.getRoot().getChildren()) {
                if (roots.size() >= MAX_ROOTS) break;
                String name = n.getName();
                if (name.length() <= 64 && roots.add(name) && name.indexOf(':') < 0) added.add(name);
            }
            boolean login = before < LOGIN_ROOTS && added.size() > before;
            if (settled && !login) fresh.addAll(added);
        }
        if (fresh.isEmpty() || time - commandsAt < COMMANDS_EVERY_MS) return;
        commandsAt = time;
        List<String> list = new ArrayList<>(fresh);
        fresh.clear();
        list.sort(String.CASE_INSENSITIVE_ORDER);
        int shown = Math.min(3, list.size());
        String names = "/" + String.join(", /", list.subList(0, shown)) + (list.size() > shown ? " +" + (list.size() - shown) : "");
        Notices.show("commands", Paint.STAR, Notices.Tone.GOOD, "New commands", LIFE_MS,
                Notices.part(names, Notices.Tone.GOOD), Notices.side("probably a new rank"));
    }

    private void bars(Minecraft mc) {
        int n = 0;
        for (LerpingBossEvent e : mc.gui.hud.getBossOverlay().events.values()) {
            if (++n > MAX_BARS) return;
            if (e.getName() != null) restart(mc, Source.BOSS_BAR, e.getName().getString(RestartText.MAX_CHARS));
        }
    }

    private void hear(Minecraft mc, Heard h) {
        String s = h.text().getString(RestartText.MAX_CHARS);
        long now = System.currentTimeMillis();
        if (h.source() == Source.TITLE) {
            title = s;
            titleAt = now;
        } else if (h.source() == Source.SUBTITLE) {
            subtitle = s;
            subtitleAt = now;
        } else {
            restart(mc, h.source(), s);
            return;
        }
        restart(mc, Source.TITLE, (now - titleAt < TITLE_PAIR_MS ? title : "") + " " + (now - subtitleAt < TITLE_PAIR_MS ? subtitle : ""));
    }

    private void restart(Minecraft mc, Source source, String raw) {
        if (raw.isBlank()) return;
        String s = RestartText.fold(raw);
        int at = RestartText.word(s);
        if (at < 0) return;
        int left = RestartText.seconds(s);
        if (left <= 0 || left > RESTART_WITHIN_S) return;
        long now = System.currentTimeMillis();
        boolean last = left <= 60 && restartLeft > 60 && now - restartAt > RESTART_LAST_MS;
        if (restartAt != 0L && now - restartAt < RESTART_EVERY_MS && !last) return;
        if (source == Source.CHAT && spoken(mc, s.substring(0, at))) return;
        restartAt = now;
        restartLeft = left;
        String time = left < 100 && left != 60 ? left + " s" : Math.round(left / 60f) + " min";
        Notices.show("restart", Paint.CLOCK, Notices.Tone.WARN, "Restart in " + time, LIFE_MS, Notices.side("Read from the " + source.label));
    }

    private static boolean spoken(Minecraft mc, String before) {
        ClientPacketListener c = mc.getConnection();
        if (c == null || before.isBlank()) return false;
        for (PlayerInfo p : c.getOnlinePlayers()) {
            String name = p.getProfile().name();
            if (name != null && name.length() > 2 && before.contains(name.toLowerCase(Locale.ROOT))) return true;
        }
        return false;
    }

    private void packs(ServerFacts.Facts f) {
        if (packs.size() >= 64) return;
        for (ResourcePackInfo.Pack p : ResourcePackInfo.packs(f.proxy())) {
            if (p.popped() || p.url() == null || p.url().isBlank() || packs.contains(p.url())) continue;
            PackScan.Result r = PackScan.get(p.url(), p.hash());
            if (r == null || r.state() != PackScan.State.DONE) continue;
            packs.add(p.url());
            if (!r.warning() || r.warnings().isEmpty()) continue;
            Notices.show("pack", Paint.WARN, Notices.Tone.BAD, "Suspicious resource pack", LIFE_MS + 3_000L, Notices.text(brief(r.warnings().getFirst())));
        }
    }

    private static String brief(String warning) {
        if (warning.startsWith("matches a known")) return "Matches a known exploit pack";
        if (warning.startsWith("holds a font")) return "Holds a font that can crash the game";
        if (warning.startsWith("an entry")) return "Holds a path outside the pack folder";
        if (warning.startsWith("holds a file")) return "Holds a file that does not belong there";
        if (warning.startsWith("expands")) return "Probably a zip bomb";
        return "Holds an unusual number of files";
    }
}
