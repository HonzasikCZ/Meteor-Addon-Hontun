package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.serverlog.Changes;
import cz.honzasik.hontun.serverlog.DnsLookup;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.serverlog.LogModel;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.protocol.common.ClientboundResourcePackPushPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundResourcePackPacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.network.protocol.status.ClientStatusPacketListener;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.ButtonListDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogListDialog;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.ServerLinksDialog;
import net.minecraft.server.dialog.SimpleDialog;
import net.minecraft.server.dialog.action.Action;
import net.minecraft.server.dialog.action.CommandTemplate;
import net.minecraft.server.dialog.action.StaticAction;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public final class ActivityWatch {
    public static final ActivityWatch INSTANCE = new ActivityWatch();
    public static final String OWN_NETWORK = "Pack address on your own network";
    public static final String TRANSFER = "Sent you to another address";

    private static final int MAX_PACKS = 32;
    private static final int MAX_SIGNS = 64;
    private static final int MAX_KEYS = 8;
    private static final int MAX_KEY = 128;
    private static final int MAX_NODES = 512;
    private static final int MAX_BUTTONS = 64;
    private static final long SIGN_MS = 10_000L;
    private static final long SERVER_MS = 60_000L;

    private static final class Pack {
        int entry;
        String url, hash, host;
        boolean own, scanned;
    }

    private record Asked(String key, String fallback, boolean keybind) {}

    private static final class Sign {
        List<Asked> keys;
        long at;
        int entry;
    }

    private static final Map<UUID, Pack> PACKS = new LinkedHashMap<>();
    private static final Map<BlockPos, Sign> SIGNS = new LinkedHashMap<>();

    private HopTracker.Hop hop;
    private int moveEntry;
    private boolean moveSame;
    private int ticks;

    private ActivityWatch() {}

    public static void clear() {
        synchronized (PACKS) {
            PACKS.clear();
        }
        synchronized (SIGNS) {
            SIGNS.clear();
        }
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (event.connection != null && event.connection.getPacketListener() instanceof ClientStatusPacketListener) return;
        try {
            if (event.packet instanceof ClientboundResourcePackPushPacket push) pack(push, event.connection);
            else if (event.packet instanceof ClientboundShowDialogPacket dialog) dialog(dialog);
            else if (event.packet instanceof ClientboundBlockEntityDataPacket data) sign(data);
            else if (event.packet instanceof ClientboundOpenSignEditorPacket open) editor(open);
        } catch (Throwable t) {
            Hontun.LOG.debug("[Hontun] Activity could not read {}", event.packet.type(), t);
        }
    }

    @EventHandler
    private void onSent(PacketEvent.Sent event) {
        try {
            if (event.packet instanceof ServerboundResourcePackPacket answer) answered(answer);
            else if (event.packet instanceof ServerboundSignUpdatePacket update) answered(update);
        } catch (Throwable t) {
            Hontun.LOG.debug("[Hontun] Activity could not read {}", event.packet.type(), t);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        try {
            move();
            if (++ticks % 20 == 0) scans();
        } catch (Throwable t) {
            Hontun.LOG.debug("[Hontun] Activity tick failed", t);
        }
    }

    private static void pack(ClientboundResourcePackPushPacket packet, Connection from) {
        String url = packet.url() == null ? "" : packet.url(), hash = packet.hash() == null ? "" : packet.hash();
        synchronized (PACKS) {
            Pack old = PACKS.get(packet.id());
            if (old != null && old.url.equals(url) && old.hash.equals(hash) && ActivityLog.again(old.entry)) return;
            Pack p = new Pack();
            p.url = url;
            p.hash = hash;
            p.host = host(url);
            p.own = ownNetwork(p.host) && !local(from);
            if (p.own) {
                p.scanned = true;
                p.entry = ActivityLog.add(ActivityLog.Kind.PACK, OWN_NETWORK, url, "", ActivityLog.Tone.WARN);
            } else {
                p.entry = ActivityLog.add(ActivityLog.Kind.PACK, packet.required() ? "Sent a required resource pack" : "Sent a resource pack",
                        p.host.isEmpty() ? "with a broken address" : "from " + p.host, "", ActivityLog.Tone.NORMAL);
            }
            PACKS.remove(packet.id());
            PACKS.put(packet.id(), p);
            while (PACKS.size() > MAX_PACKS) PACKS.remove(PACKS.keySet().iterator().next());
        }
    }

    private static void answered(ServerboundResourcePackPacket packet) {
        String outcome = switch (packet.action()) {
            case ACCEPTED -> "accepted";
            case DOWNLOADED -> "downloaded";
            case SUCCESSFULLY_LOADED -> "loaded";
            case DECLINED -> "declined";
            case FAILED_DOWNLOAD -> "download failed";
            case INVALID_URL -> "address refused";
            case FAILED_RELOAD -> "could not be loaded";
            case DISCARDED -> "discarded";
        };
        synchronized (PACKS) {
            Pack p = PACKS.get(packet.id());
            if (p != null) ActivityLog.update(p.entry, null, null, outcome, null);
        }
    }

    private static void scans() {
        synchronized (PACKS) {
            for (Pack p : PACKS.values()) {
                if (p.scanned) continue;
                PackScan.Result r = PackScan.get(p.url, p.hash);
                if (r == null || r.state() == PackScan.State.QUEUED || r.state() == PackScan.State.DOWNLOADING) continue;
                p.scanned = true;
                if (r.state() != PackScan.State.DONE) continue;
                String detail = (r.size() > 0 ? size(r.size()) + " " : "") + "from " + p.host + (r.warning() ? ", looks like an exploit" : ", no exploit");
                ActivityLog.update(p.entry, null, detail, null, r.warning() ? ActivityLog.Tone.BAD : null);
            }
        }
    }

    private static String size(long bytes) {
        if (bytes < 1024L) return bytes + " B";
        if (bytes < 1024L * 1024L) return bytes / 1024L + " KB";
        double mb = bytes / (1024.0 * 1024.0);
        return mb >= 10 ? Math.round(mb) + " MB" : String.format(Locale.ROOT, "%.1f MB", mb);
    }

    private static String host(String url) {
        try {
            String h = URI.create(url.strip()).getHost();
            return h == null ? "" : h;
        } catch (RuntimeException e) {
            return "";
        }
    }

    private static boolean ownNetwork(String host) {
        String h = host.toLowerCase(Locale.ROOT);
        while (h.endsWith(".")) h = h.substring(0, h.length() - 1);
        if (h.isEmpty()) return false;
        if (h.equals("localhost") || h.endsWith(".localhost") || h.endsWith(".local")) return true;
        if (!h.startsWith("[")) return DnsLookup.local(h);
        try {
            InetAddress a = InetAddress.getByName(h);
            byte[] b = a.getAddress();
            return privateAddress(a) || b.length == 16 && (b[0] & 0xFE) == 0xFC;
        } catch (Exception e) {
            return false;
        }
    }

    private static boolean local(Connection c) {
        if (c == null) return false;
        if (c.isMemoryConnection()) return true;
        SocketAddress a = c.getRemoteAddress();
        return a instanceof InetSocketAddress i && i.getAddress() != null && privateAddress(i.getAddress());
    }

    private static boolean privateAddress(InetAddress a) {
        return a.isLoopbackAddress() || a.isSiteLocalAddress() || a.isLinkLocalAddress() || a.isAnyLocalAddress();
    }

    private static void dialog(ClientboundShowDialogPacket packet) {
        Holder<Dialog> holder = packet.dialog();
        if (holder == null || !holder.isBound()) return;
        Dialog d = holder.value();
        String title = TextBudget.bound(d.common().title(), 4096, 1024).getString(80).strip();
        List<ActionButton> buttons = new ArrayList<>();
        if (d instanceof SimpleDialog s) buttons.addAll(s.mainActions());
        else if (d instanceof MultiActionDialog m) buttons.addAll(m.actions());
        if (d instanceof ButtonListDialog b) b.exitAction().ifPresent(buttons::add);
        List<String> commands = new ArrayList<>();
        String link = "";
        for (ActionButton b : buttons.subList(0, Math.min(buttons.size(), MAX_BUTTONS))) {
            Action a = b.action().orElse(null);
            String command = null;
            if (a instanceof StaticAction s) {
                if (s.value() instanceof ClickEvent.RunCommand run) command = run.command();
                else if (link.isEmpty() && s.value() instanceof ClickEvent.OpenUrl open) link = open.uri().toString();
            } else if (a instanceof CommandTemplate t) {
                command = template(t);
            }
            if (command == null || command.isBlank()) continue;
            String c = command.strip();
            if (c.length() > MAX_KEY) c = c.substring(0, MAX_KEY);
            commands.add(c.startsWith("/") ? c : "/" + c);
        }
        StringBuilder sb = new StringBuilder(title.isEmpty() ? "No title" : title);
        int lists = d instanceof DialogListDialog l && l.dialogs().isBound() ? l.dialogs().size() : 0;
        if (d instanceof DialogListDialog) sb.append(", leads to ").append(lists == 1 ? "1 more dialog" : lists + " more dialogs");
        else if (d instanceof ServerLinksDialog) sb.append(", list of the server links");
        if (!(d instanceof DialogListDialog || d instanceof ServerLinksDialog) || !buttons.isEmpty()) {
            sb.append(", ").append(buttons.isEmpty() ? "no buttons" : buttons.size() == 1 ? "1 button" : buttons.size() + " buttons");
        }
        if (commands.size() == 1) sb.append(buttons.size() == 1 ? ", it runs " : ", one runs ").append(commands.getFirst());
        else if (!commands.isEmpty()) sb.append(", ").append(commands.size()).append(" run commands like ").append(commands.getFirst());
        if (!link.isEmpty() && commands.isEmpty()) sb.append(", one opens ").append(link);
        ActivityLog.add(ActivityLog.Kind.DIALOG, "Opened a dialog", sb.toString(), "", ActivityLog.Tone.NORMAL);
    }

    private static String template(CommandTemplate t) {
        try {
            return t.template().instantiate(Map.of());
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static void sign(ClientboundBlockEntityDataPacket packet) {
        CompoundTag tag = packet.getTag();
        if (tag == null || !tag.contains("front_text") && !tag.contains("back_text")) return;
        List<Asked> keys = new ArrayList<>();
        int[] budget = {MAX_NODES};
        read(tag.get("front_text"), keys, budget, 0);
        read(tag.get("back_text"), keys, budget, 0);
        synchronized (SIGNS) {
            BlockPos pos = packet.getPos().immutable();
            Sign old = SIGNS.remove(pos);
            if (keys.isEmpty()) return;
            Sign s = new Sign();
            s.keys = List.copyOf(keys);
            s.at = System.currentTimeMillis();
            s.entry = old != null && old.keys.equals(s.keys) ? old.entry : 0;
            SIGNS.put(pos, s);
            while (SIGNS.size() > MAX_SIGNS) SIGNS.remove(SIGNS.keySet().iterator().next());
        }
    }

    private static void read(Tag tag, List<Asked> out, int[] budget, int depth) {
        if (tag == null || depth > 16 || budget[0]-- <= 0 || out.size() >= MAX_KEYS) return;
        if (tag instanceof CompoundTag c) {
            asked(c, "keybind", true, out);
            asked(c, "translate", false, out);
            for (String k : c.keySet()) {
                if (budget[0] <= 0) return;
                Tag inner = c.get(k);
                if (inner instanceof CompoundTag || inner instanceof ListTag) read(inner, out, budget, depth + 1);
            }
        } else if (tag instanceof ListTag l) {
            for (int i = 0; i < l.size() && budget[0] > 0; i++) read(l.get(i), out, budget, depth + 1);
        }
    }

    private static void asked(CompoundTag c, String field, boolean keybind, List<Asked> out) {
        String key = c.getStringOr(field, "");
        if (key.isBlank() || out.size() >= MAX_KEYS) return;
        String fallback = c.getStringOr("fallback", "");
        out.add(new Asked(key.length() > MAX_KEY ? key.substring(0, MAX_KEY) : key,
                fallback.length() > MAX_KEY ? fallback.substring(0, MAX_KEY) : fallback, keybind));
    }

    private static void editor(ClientboundOpenSignEditorPacket packet) {
        synchronized (SIGNS) {
            Sign s = SIGNS.get(PacketParts.editorPos(packet));
            if (s == null || System.currentTimeMillis() - s.at > SIGN_MS) return;
            if (s.entry != 0 && ActivityLog.again(s.entry)) return;
            boolean keybind = false, meteor = false;
            StringBuilder sb = new StringBuilder();
            int shown = 0;
            for (Asked a : s.keys) {
                keybind |= a.keybind();
                meteor |= a.key().toLowerCase(Locale.ROOT).contains("meteor");
                if (shown++ < 3) sb.append(sb.isEmpty() ? "" : ", ").append(a.key());
            }
            if (shown > 3) sb.append(" and ").append(shown - 3).append(" more");
            String title = keybind ? meteor ? "Asked for the key of a Meteor module" : "Asked for one of your keys"
                    : meteor ? "Asked for a translation from Meteor" : "Asked for one of your translations";
            s.entry = ActivityLog.add(ActivityLog.Kind.ASKED, title, sb.toString(), "", ActivityLog.Tone.WARN);
        }
    }

    private static void answered(ServerboundSignUpdatePacket packet) {
        synchronized (SIGNS) {
            Sign s = SIGNS.get(PacketParts.signPos(packet));
            if (s == null || s.entry == 0) return;
            StringBuilder sb = new StringBuilder();
            for (String line : PacketParts.signLines(packet)) if (line != null) sb.append(line).append('\n');
            String text = sb.toString();
            boolean plain = true;
            for (Asked a : s.keys) {
                boolean same = text.contains(a.key()) || !a.fallback().isEmpty() && text.contains(a.fallback());
                plain &= same;
            }
            ActivityLog.update(s.entry, null, null, text.isBlank() ? "answered with nothing" : plain ? "answered with default" : CookieObserver.blocking() ? "answered" : "answered with your value", null);
        }
    }

    private void move() {
        HopTracker.Hop now = HopTracker.current();
        if (now == null) {
            hop = null;
            moveEntry = 0;
            return;
        }
        if (now != hop) {
            boolean next = hop != null && now.number() == hop.number() + 1 && now.number() > 1;
            boolean transfer = now.number() == 1 && LogModel.TRANSFER.equals(now.how());
            moveSame = next && now.key().same(hop.key());
            moveEntry = 0;
            if (transfer) moveEntry = ActivityLog.add(ActivityLog.Kind.MOVE, TRANSFER, "new connection", "", ActivityLog.Tone.NORMAL);
            else if (now.number() > 1) {
                moveEntry = ActivityLog.add(ActivityLog.Kind.MOVE, moveSame ? "Loaded the world again" : "Moved you to another server", "same connection", "", ActivityLog.Tone.NORMAL);
            }
            hop = now;
            return;
        }
        if (moveEntry == 0 || ticks % 10 != 0) return;
        LogModel.ServerEntry e = Changes.entry();
        if (e == null) {
            if (System.currentTimeMillis() - now.at() > SERVER_MS) moveEntry = 0;
            return;
        }
        String how = now.number() == 1 ? "new connection" : "same connection";
        ActivityLog.update(moveEntry, null, (moveSame ? "looks like the same server, " : "") + e.label() + ", " + how, null, null);
        moveEntry = 0;
    }
}
