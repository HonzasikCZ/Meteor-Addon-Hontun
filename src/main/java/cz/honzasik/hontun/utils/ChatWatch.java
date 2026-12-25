package cz.honzasik.hontun.utils;

import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoRemovePacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.world.entity.EntityTypes;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

public final class ChatWatch {
    public enum Format { UNKNOWN, VANILLA, PLUGIN }

    public record Seen(String name, UUID id) {}

    private static final int MAX_SEEN = 200;
    private static final int MAX_TAB = 4000;
    private static final int MAX_NODES = 2048;
    private static final int MAX_DEPTH = 32;
    private static final long LEFT_MS = 3_000L;
    private static final Pattern NAME = Pattern.compile("[A-Za-z0-9_.*]{1,17}");

    private static final Map<UUID, Seen> SEEN = new LinkedHashMap<>();
    private static final Map<UUID, Long> TAB = new HashMap<>();
    private static volatile Format format = Format.UNKNOWN;

    private ChatWatch() {}

    static void observe(Packet<?> packet) {
        switch (packet) {
            case ClientboundSystemChatPacket chat -> {
                if (!chat.overlay()) read(chat.content());
            }
            case ClientboundPlayerChatPacket chat -> {
                format(chat.chatType());
                read(chat.chatType().name());
                read(PacketParts.unsigned(chat));
            }
            case ClientboundDisguisedChatPacket chat -> {
                format(chat.chatType());
                read(chat.chatType().name());
                read(chat.message());
            }
            case ClientboundPlayerInfoUpdatePacket update -> {
                if (!update.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) return;
                synchronized (SEEN) {
                    for (ClientboundPlayerInfoUpdatePacket.Entry e : update.newEntries()) {
                        if (e.profileId() == null) continue;
                        SEEN.remove(e.profileId());
                        if (TAB.size() < MAX_TAB || TAB.containsKey(e.profileId())) TAB.put(e.profileId(), 0L);
                    }
                }
            }
            case ClientboundPlayerInfoRemovePacket remove -> {
                long now = System.currentTimeMillis();
                synchronized (SEEN) {
                    for (UUID id : remove.profileIds()) if (TAB.containsKey(id)) TAB.put(id, now);
                }
            }
            default -> {
            }
        }
    }

    private static void format(ChatType.Bound type) {
        String id = type.chatType().unwrapKey().map(k -> k.identifier().toString()).orElse("");
        if (id.equals("paper:raw")) format = Format.PLUGIN;
        else if (id.equals("minecraft:chat") && format == Format.UNKNOWN) format = Format.VANILLA;
    }

    private static void read(Component message) {
        if (message != null) walk(message, 0, new int[1]);
    }

    private static void walk(Component c, int depth, int[] nodes) {
        if (c == null || depth > MAX_DEPTH || ++nodes[0] > MAX_NODES) return;
        HoverEvent hover = c.getStyle().getHoverEvent();
        if (hover instanceof HoverEvent.ShowEntity shown) add(shown.entity());
        else if (hover instanceof HoverEvent.ShowText text) walk(text.value(), depth + 1, nodes);
        if (c.getContents() instanceof TranslatableContents t) {
            for (Object arg : t.getArgs()) if (arg instanceof Component a) walk(a, depth + 1, nodes);
        }
        for (Component child : c.getSiblings()) walk(child, depth + 1, nodes);
    }

    private static void add(HoverEvent.EntityTooltipInfo entity) {
        if (entity == null || entity.type != EntityTypes.PLAYER || entity.uuid == null || entity.name.isEmpty()) return;
        String name = entity.name.get().getString(64).strip();
        if (!NAME.matcher(name).matches()) return;
        synchronized (SEEN) {
            Long left = TAB.get(entity.uuid);
            if (left != null && (left == 0L || System.currentTimeMillis() - left < LEFT_MS)) return;
            if (SEEN.size() < MAX_SEEN || SEEN.containsKey(entity.uuid)) SEEN.put(entity.uuid, new Seen(name, entity.uuid));
        }
    }

    public static Format format() {
        return format;
    }

    public static List<Seen> players() {
        synchronized (SEEN) {
            List<Seen> out = new ArrayList<>(SEEN.values());
            out.sort((a, b) -> String.CASE_INSENSITIVE_ORDER.compare(a.name(), b.name()));
            return out;
        }
    }

    static void clear() {
        synchronized (SEEN) {
            SEEN.clear();
            TAB.clear();
        }
        format = Format.UNKNOWN;
    }
}
