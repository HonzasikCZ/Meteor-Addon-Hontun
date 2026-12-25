package cz.honzasik.hontun.copy;

import cz.honzasik.hontun.copy.capture.MenuSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundSoundEntityPacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

public final class SoundLog {
    public record Played(String id, String source, float volume, float pitch, long at, boolean you, double away) {
        public boolean vanilla() {
            return id.startsWith("minecraft:");
        }

        public String shown() {
            return vanilla() ? id.substring("minecraft:".length()) : id;
        }

        public boolean sameSound(Played o) {
            return o != null && you == o.you && volume == o.volume && pitch == o.pitch && id.equals(o.id) && source.equals(o.source);
        }
    }

    private static final int MAX_YOU = 96;
    private static final int MAX_AROUND = 24;
    private static final int MAX_OPENING = 8;
    private static final int MAX_ID = 256;
    private static final long BEFORE_MS = 250L;
    private static final long AFTER_MS = 450L;
    private static final double NEAR = 2.5;
    private static final Set<String> DIRECT = Set.of("master", "ui");
    private static final Pattern NOISE = Pattern.compile(
        "(?:.*\\.)?(?:step|swim|splash\\w*|\\w*fall|hit|hurt\\w*|death|attack|sweep|crit|knockback|nodamage|strong|weak|eat|drink|burp|ambient|breath|equip\\w*)(?:\\..*)?");

    private static final ArrayDeque<Played> YOU = new ArrayDeque<>();
    private static final ArrayDeque<Played> AROUND = new ArrayDeque<>();
    private static final List<Played> OPENING = new ArrayList<>();
    private static int menu = -1;
    private static long menuAt;

    private SoundLog() {}

    public static void observe(Packet<?> packet, Connection connection) {
        if (packet instanceof ClientboundSoundPacket p) {
            LocalPlayer me = own(connection);
            if (me == null) return;
            double away = Math.sqrt(me.distanceToSqr(p.getX(), p.getY(), p.getZ()));
            String id = p.getSound().value().location().toString(), source = p.getSource().getName().toLowerCase(Locale.ROOT);
            boolean near = away <= NEAR || Math.sqrt(me.distanceToSqr(p.getX(), p.getY() - me.getEyeHeight(), p.getZ())) <= NEAR;
            add(id, source, p.getVolume(), p.getPitch(), near && !noise(id, source), away);
        } else if (packet instanceof ClientboundSoundEntityPacket p) {
            LocalPlayer me = own(connection);
            if (me == null) return;
            String id = p.getSound().value().location().toString(), source = p.getSource().getName().toLowerCase(Locale.ROOT);
            boolean you = p.getId() == me.getId();
            add(id, source, p.getVolume(), p.getPitch(), you && !noise(id, source), you ? 0 : -1);
        } else if (packet instanceof ClientboundOpenScreenPacket p) {
            LocalPlayer me = own(connection);
            if (me != null) opened(p.getContainerId(), me.containerMenu.containerId == p.getContainerId());
        }
    }

    private static LocalPlayer own(Connection connection) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener listener = mc.getConnection();
        if (listener == null || connection != null && listener.getConnection() != connection) return null;
        return mc.player;
    }

    private static boolean noise(String id, String source) {
        return !DIRECT.contains(source) && id.startsWith("minecraft:") && NOISE.matcher(id.substring("minecraft:".length())).matches();
    }

    private static void add(String id, String source, float volume, float pitch, boolean you, double away) {
        if (id.length() > MAX_ID) return;
        Played p = new Played(id, source, volume, pitch, System.currentTimeMillis(), you, away);
        synchronized (YOU) {
            ArrayDeque<Played> log = you ? YOU : AROUND;
            log.addLast(p);
            if (log.size() > (you ? MAX_YOU : MAX_AROUND)) log.removeFirst();
            if (you && menu != -1 && p.at() - menuAt <= AFTER_MS && OPENING.size() < MAX_OPENING) OPENING.add(p);
        }
    }

    private static void opened(int container, boolean shown) {
        synchronized (YOU) {
            if (shown && container == menu) return;
            menu = container;
            menuAt = System.currentTimeMillis();
            OPENING.clear();
            for (Played p : YOU) if (menuAt - p.at() <= BEFORE_MS && OPENING.size() < MAX_OPENING) OPENING.add(p);
        }
    }

    public static List<MenuSnapshot.Sound> opening(int container) {
        synchronized (YOU) {
            if (container != menu || OPENING.isEmpty()) return List.of();
            long first = OPENING.getFirst().at();
            List<MenuSnapshot.Sound> out = new ArrayList<>();
            for (Played p : OPENING) out.add(new MenuSnapshot.Sound(p.id(), p.source(), p.volume(), p.pitch(), Math.round((p.at() - first) / 50f)));
            return List.copyOf(out);
        }
    }

    public static List<Played> you() {
        synchronized (YOU) {
            return new ArrayList<>(YOU);
        }
    }

    public static List<Played> around() {
        synchronized (YOU) {
            return new ArrayList<>(AROUND);
        }
    }

    public static void clear() {
        synchronized (YOU) {
            YOU.clear();
            AROUND.clear();
            OPENING.clear();
            menu = -1;
        }
    }

    public static String number(float value) {
        String s = String.format(Locale.ROOT, "%.4f", value);
        int end = s.length();
        while (s.charAt(end - 1) == '0') end--;
        if (s.charAt(end - 1) == '.') end--;
        return s.substring(0, end);
    }

    public static String bukkit(String id) {
        return id.startsWith("minecraft:") ? id.substring("minecraft:".length()).replace('.', '_').toUpperCase(Locale.ROOT) : null;
    }

    public static String deluxe(MenuSnapshot.Sound s) {
        String name = bukkit(s.id());
        return (name == null ? "[rawsound] " + s.id() : "[sound] " + name) + " " + number(s.volume()) + " " + number(s.pitch())
            + (s.delay() > 0 ? "<delay=" + s.delay() + ">" : "");
    }
}
