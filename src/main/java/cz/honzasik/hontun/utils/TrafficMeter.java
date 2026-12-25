package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.compat.ParticleAccess;
import cz.honzasik.hontun.mixin.network.custompayload.ClientListenerConnectionAccessor;
import cz.honzasik.hontun.mixin.network.custompayload.ConnectionChannelAccessor;
import cz.honzasik.hontun.mixin.network.software.EntityEventPacketAccessor;
import cz.honzasik.hontun.mixin.network.software.MoveEntityPacketAccessor;
import cz.honzasik.hontun.mixin.network.software.RotateHeadPacketAccessor;
import io.netty.channel.Channel;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntIterator;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityEventPacket;
import net.minecraft.network.protocol.game.ClientboundEntityPositionSyncPacket;
import net.minecraft.network.protocol.game.ClientboundHurtAnimationPacket;
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.network.protocol.game.ClientboundMoveEntityPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerInfoUpdatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundResetScorePacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundRotateHeadPacket;
import net.minecraft.network.protocol.game.ClientboundSetActionBarTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetDisplayObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetObjectivePacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerTeamPacket;
import net.minecraft.network.protocol.game.ClientboundSetScorePacket;
import net.minecraft.network.protocol.game.ClientboundSoundPacket;
import net.minecraft.network.protocol.game.ClientboundStartConfigurationPacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.network.protocol.game.ClientboundTeleportEntityPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

public final class TrafficMeter {
    public enum What { TAB, SCORE, BOSS, ACTION_BAR }

    public record Target(String name, double packets, double bytes) {}

    public record Row(String label, double packets, double bytes, long count, long size, List<Target> targets) {}

    public record Repeat(What what, String name, double packets, double same) {}

    public record View(double packets, double bytes, long[] minute, List<Row> rows, List<Repeat> repeats, long markedAt, double seconds, boolean detailed) {}

    private static final class Rate {
        final int size;
        final long[] sec, count, bytes;
        long totalCount, totalBytes;

        Rate(int size) {
            this.size = size;
            sec = new long[size];
            count = new long[size];
            bytes = new long[size];
        }

        void add(long now, long b) {
            int i = (int) Math.floorMod(now, (long) size);
            if (sec[i] != now) {
                sec[i] = now;
                count[i] = 0;
                bytes[i] = 0;
            }
            count[i]++;
            bytes[i] += b;
            totalCount++;
            totalBytes += b;
        }

        long at(long s, boolean packets) {
            int i = (int) Math.floorMod(s, (long) size);
            return sec[i] != s ? 0 : packets ? count[i] : bytes[i];
        }

        long sum(long from, long to, boolean packets) {
            long n = 0;
            for (long s = Math.max(from, to - size + 1); s < to; s++) n += at(s, packets);
            return n;
        }

        void zero() {
            java.util.Arrays.fill(sec, Long.MIN_VALUE);
            totalCount = 0;
            totalBytes = 0;
        }
    }

    private static final class Group {
        final String label;
        final Rate rate = new Rate(WINDOW + 2);
        final Map<String, Rate> targets = new HashMap<>();

        Group(String label) {
            this.label = label;
        }
    }

    private static final class Same {
        final What what;
        final String name;
        final Rate rate = new Rate(LONG + 2);
        final Map<Object, Integer> last = new HashMap<>();

        Same(What what, String name) {
            this.what = what;
            this.name = name;
        }
    }

    public static final TrafficMeter INSTANCE = new TrafficMeter();

    private static final int WINDOW = 10;
    private static final int LONG = 30;
    private static final int MINUTE = 60;
    private static final int MIN_SECONDS = 10;
    private static final int MAX_TARGETS = 256;
    private static final int MAX_NAME = 80;
    private static final int MAX_SAME = 64;
    private static final int MAX_LAST = 4096;
    private static final int MAX_ENTITIES = 65536;
    private static final int MAX_BOSS = 256;
    private static final long KEEP_NS = 120_000_000_000L;
    private static final String OTHER = "other";
    private static final Pattern CODES = Pattern.compile("§.?|\\p{Cntrl}+");

    private static final Object LOCK = new Object();
    private static final Map<PacketType<?>, Group> BY_TYPE = new IdentityHashMap<>();
    private static final Map<String, Group> GROUPS = new HashMap<>();
    private static final Rate TOTAL = new Rate(MINUTE + 2);
    private static final Map<String, Same> SAME = new HashMap<>();
    private static final Map<EntityType<?>, String> TYPE_NAMES = new IdentityHashMap<>();
    private static final Int2ObjectOpenHashMap<EntityType<?>> ENTITIES = new Int2ObjectOpenHashMap<>();
    private static final Map<UUID, String> BOSSES = new HashMap<>();

    private static volatile Channel channel;
    private static volatile long watched;
    private static volatile boolean detailed;
    private static long started = second();
    private static long detailedAt;
    private static long steadyAt;
    private static long markedAt;
    private static long liveFrom;
    private static long markedMs;
    private static int self = -1;

    private TrafficMeter() {}

    private static long second() {
        return System.nanoTime() / 1_000_000_000L;
    }

    public static void received(Channel from, Packet<?> packet, int bytes) {
        if (from == null || from != channel) return;
        PacketType<?> type = packet.type();
        if (type == null || type.flow() != PacketFlow.CLIENTBOUND) return;
        long now = second();
        synchronized (LOCK) {
            if (from != channel) return;
            Group g = BY_TYPE.get(type);
            if (g == null) {
                g = GROUPS.computeIfAbsent(label(type.id().getPath()), Group::new);
                BY_TYPE.put(type, g);
            }
            TOTAL.add(now, bytes);
            g.rate.add(now, bytes);
            if (!detailed) return;
            try {
                if (packet instanceof ClientboundRespawnPacket || packet instanceof ClientboundLoginPacket || packet instanceof ClientboundStartConfigurationPacket) unsettle(now);
                entities(packet);
                String name = target(packet, type);
                Rate t = g.targets.get(name);
                if (t == null) {
                    if (g.targets.size() >= MAX_TARGETS) name = OTHER;
                    t = g.targets.computeIfAbsent(name, k -> new Rate(WINDOW + 2));
                }
                t.add(now, bytes);
                repeats(packet, now);
            } catch (Throwable t) {
                Hontun.LOG.debug("[Hontun] Traffic could not read {}", type, t);
            }
        }
    }

    public static void clear() {
        synchronized (LOCK) {
            channel = null;
            reset();
        }
    }

    private static void reset() {
        BY_TYPE.clear();
        GROUPS.clear();
        TOTAL.zero();
        started = second();
        markedAt = 0;
        liveFrom = 0;
        markedMs = 0;
        self = -1;
        fresh();
    }

    private static void fresh() {
        for (Group g : GROUPS.values()) g.targets.clear();
        SAME.clear();
        ENTITIES.clear();
        BOSSES.clear();
        detailed = false;
    }

    public static void switched() {
        synchronized (LOCK) {
            unsettle(second());
            BOSSES.clear();
        }
    }

    private static void unsettle(long now) {
        SAME.clear();
        ENTITIES.clear();
        steadyAt = now + MIN_SECONDS;
    }

    public static void watch() {
        watched = System.nanoTime();
        if (watched == 0) watched = 1;
    }

    public static void mark() {
        synchronized (LOCK) {
            markedAt = second();
            markedMs = System.currentTimeMillis();
            for (Group g : GROUPS.values()) {
                g.rate.zero();
                for (Rate r : g.targets.values()) r.zero();
            }
            SAME.clear();
        }
    }

    public static void unmark() {
        synchronized (LOCK) {
            if (markedAt != 0) liveFrom = markedAt;
            markedAt = 0;
            markedMs = 0;
        }
    }

    public static boolean measuring() {
        return channel != null;
    }

    public static double bytesPerSecond() {
        long now = second();
        synchronized (LOCK) {
            long from = Math.max(started + 1, now - 3);
            return now <= from ? 0 : TOTAL.sum(from, now, false) / (double) (now - from);
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        try {
            Minecraft mc = Minecraft.getInstance();
            ClientPacketListener listener = mc.getConnection();
            Channel now = channel;
            if (listener != null) now = ((ConnectionChannelAccessor) ((ClientListenerConnectionAccessor) (Object) listener).hontun$getConnection()).hontun$getChannel();
            else if (now != null && !now.isOpen()) now = null;
            boolean want = markedAt != 0 || watched != 0 && System.nanoTime() - watched < KEEP_NS;
            if (now == channel && want == detailed) return;
            synchronized (LOCK) {
                if (now != channel) {
                    channel = now;
                    reset();
                }
                if (want == detailed || channel == null) return;
                fresh();
                if (!want) return;
                detailedAt = second();
                steadyAt = Math.max(steadyAt, detailedAt + 1);
                if (mc.player != null) self = mc.player.getId();
                if (mc.level != null) {
                    for (Entity e : mc.level.entitiesForRendering()) if (ENTITIES.size() < MAX_ENTITIES) ENTITIES.put(e.getId(), e.getType());
                }
                for (var b : mc.gui.hud.getBossOverlay().events.values()) if (BOSSES.size() < MAX_BOSS) BOSSES.put(b.getId(), text(b.getName()));
                detailed = true;
            }
        } catch (Throwable t) {
            Hontun.LOG.debug("[Hontun] Traffic tick failed", t);
        }
    }

    public static View view() {
        long now = second();
        synchronized (LOCK) {
            boolean marked = markedAt != 0;
            long from = marked ? markedAt : Math.max(Math.max(started + 1, liveFrom), now - WINDOW);
            double secs = Math.max(1, now - from);
            List<Row> rows = new ArrayList<>();
            long targetsFrom = marked ? Math.max(markedAt, detailedAt) : Math.max(from, detailedAt + 1);
            double targetSecs = Math.max(1, now - targetsFrom);
            for (Group g : GROUPS.values()) {
                long n = marked ? g.rate.totalCount : g.rate.sum(from, now, true), b = marked ? g.rate.totalBytes : g.rate.sum(from, now, false);
                if (n == 0) continue;
                List<Target> targets = new ArrayList<>();
                if (detailed) {
                    for (Map.Entry<String, Rate> e : g.targets.entrySet()) {
                        Rate r = e.getValue();
                        long tn = marked ? r.totalCount : r.sum(targetsFrom, now, true);
                        if (tn == 0) continue;
                        targets.add(new Target(e.getKey(), tn / targetSecs, (marked ? r.totalBytes : r.sum(targetsFrom, now, false)) / targetSecs));
                    }
                    targets.sort(Comparator.comparingDouble((Target t) -> -t.bytes()).thenComparing(Target::name));
                }
                rows.add(new Row(g.label, n / secs, b / secs, n, b, targets));
            }
            rows.sort(Comparator.comparingDouble((Row r) -> -r.bytes()).thenComparing(Row::label));
            long[] minute = new long[MINUTE];
            for (int i = 0; i < MINUTE; i++) minute[i] = TOTAL.at(now - MINUTE + i, false);
            long pf = Math.max(started + 1, now - 3);
            double ps = now <= pf ? 0 : TOTAL.sum(pf, now, true) / (double) (now - pf), bs = now <= pf ? 0 : TOTAL.sum(pf, now, false) / (double) (now - pf);
            return new View(ps, bs, minute, rows, repeated(now), markedMs, now - from, detailed);
        }
    }

    private static List<Repeat> repeated(long now) {
        List<Repeat> out = new ArrayList<>();
        long from = Math.max(Math.max(steadyAt, Math.max(markedAt, liveFrom) + 1), now - LONG);
        long secs = now - from;
        if (!detailed || secs < MIN_SECONDS) return out;
        for (Same s : SAME.values()) {
            long n = s.rate.sum(from, now, true), same = s.rate.sum(from, now, false);
            if (n > 0) out.add(new Repeat(s.what, s.name, n / (double) secs, same / (double) secs));
        }
        out.sort(Comparator.comparingDouble((Repeat r) -> -r.same()).thenComparing(Repeat::name));
        return out;
    }

    private static void entities(Packet<?> packet) {
        if (packet instanceof ClientboundAddEntityPacket add) {
            if (ENTITIES.size() < MAX_ENTITIES) ENTITIES.put(add.getId(), add.getType());
        } else if (packet instanceof ClientboundLoginPacket login) {
            self = login.playerId();
        }
    }

    private static String target(Packet<?> packet, PacketType<?> type) {
        return switch (packet) {
            case ClientboundSetEntityDataPacket p -> entity(p.id());
            case ClientboundMoveEntityPacket p -> entity(((MoveEntityPacketAccessor) p).hontun$entityId());
            case ClientboundRotateHeadPacket p -> entity(((RotateHeadPacketAccessor) p).hontun$entityId());
            case ClientboundTeleportEntityPacket p -> entity(p.id());
            case ClientboundEntityPositionSyncPacket p -> entity(p.id());
            case ClientboundSetEntityMotionPacket p -> entity(p.id());
            case ClientboundUpdateAttributesPacket p -> entity(p.getEntityId());
            case ClientboundSetEquipmentPacket p -> entity(p.getEntity());
            case ClientboundAnimatePacket p -> entity(p.getId());
            case ClientboundEntityEventPacket p -> entity(((EntityEventPacketAccessor) p).hontun$entityId());
            case ClientboundHurtAnimationPacket p -> entity(p.id());
            case ClientboundDamageEventPacket p -> entity(p.entityId());
            case ClientboundSetPassengersPacket p -> entity(p.getVehicle());
            case ClientboundAddEntityPacket p -> type(p.getType());
            case ClientboundRemoveEntitiesPacket p -> removed(p);
            case ClientboundSetScorePacket p -> name(p.objectiveName());
            case ClientboundResetScorePacket p -> name(p.objectiveName());
            case ClientboundSetObjectivePacket p -> name(p.getObjectiveName());
            case ClientboundSetDisplayObjectivePacket p -> name(p.getObjectiveName());
            case ClientboundSetPlayerTeamPacket p -> name(p.getName());
            case ClientboundBossEventPacket p -> boss(p);
            case ClientboundCustomPayloadPacket p -> name(p.payload().type().id().toString());
            case ClientboundLevelParticlesPacket p -> words(BuiltInRegistries.PARTICLE_TYPE.getKey(ParticleAccess.particle(p).getType()));
            case ClientboundSoundPacket p -> name(p.getSound().value().location().getPath());
            case ClientboundBlockEntityDataPacket p -> words(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(p.getType()));
            case ClientboundMapItemDataPacket p -> "map #" + p.mapId().id();
            case ClientboundTabListPacket p -> "header and footer";
            case ClientboundPlayerInfoUpdatePacket p -> players(p);
            default -> words(type.id());
        };
    }

    private static String players(ClientboundPlayerInfoUpdatePacket p) {
        if (p.actions().contains(ClientboundPlayerInfoUpdatePacket.Action.ADD_PLAYER)) return "new players";
        if (p.actions().size() != 1) return "player updates";
        return switch (p.actions().iterator().next()) {
            case UPDATE_LATENCY -> "ping";
            case UPDATE_DISPLAY_NAME -> "display names";
            case UPDATE_GAME_MODE -> "game modes";
            case UPDATE_LISTED -> "shown or hidden players";
            case UPDATE_LIST_ORDER -> "order";
            default -> "player updates";
        };
    }

    private static String removed(ClientboundRemoveEntitiesPacket p) {
        IntIterator it = PacketParts.removed(p).iterator();
        String name = null;
        while (it.hasNext()) {
            EntityType<?> t = ENTITIES.remove(it.nextInt());
            if (name == null && t != null) name = type(t);
        }
        return name == null ? "removed" : name;
    }

    private static String entity(int id) {
        if (id == self) return "you";
        EntityType<?> t = ENTITIES.get(id);
        return t == null ? "unknown entities" : type(t);
    }

    private static String type(EntityType<?> t) {
        String n = TYPE_NAMES.get(t);
        if (n == null) {
            n = plural(words(BuiltInRegistries.ENTITY_TYPE.getKey(t)));
            TYPE_NAMES.put(t, n);
        }
        return n;
    }

    private static String plural(String n) {
        if (n.endsWith("man")) return n.substring(0, n.length() - 2) + "en";
        if (n.endsWith("wolf")) return n.substring(0, n.length() - 1) + "ves";
        if (n.endsWith("fish") || n.endsWith("sheep") || n.endsWith("salmon") || n.endsWith("cod") || n.endsWith("tnt")) return n;
        if (n.endsWith("s") || n.endsWith("x") || n.endsWith("ch") || n.endsWith("sh")) return n + "es";
        if (n.endsWith("y") && !n.endsWith("ey") && !n.endsWith("ay")) return n.substring(0, n.length() - 1) + "ies";
        return n + "s";
    }

    private static String words(Identifier id) {
        if (id == null) return "unknown";
        String path = id.getPath().replace('_', ' ').replace('/', ' ');
        return name(id.getNamespace().equals("minecraft") ? path : id.getNamespace() + ":" + id.getPath());
    }

    private static String name(String s) {
        if (s == null || s.isBlank()) return "no name";
        String n = s.length() > MAX_NAME ? s.substring(0, MAX_NAME) + "…" : s;
        for (int i = 0; i < n.length(); i++) {
            char ch = n.charAt(i);
            if (ch != '§' && !Character.isISOControl(ch)) continue;
            n = CODES.matcher(n).replaceAll("").strip();
            return n.isEmpty() ? "no name" : n;
        }
        return n;
    }

    private static String text(Component c) {
        if (c == null) return "no name";
        String s = CODES.matcher(TextBudget.bound(c, 4096, 1024).getString(MAX_NAME)).replaceAll("").strip();
        return s.isEmpty() ? "no name" : s;
    }

    private static String boss(ClientboundBossEventPacket packet) {
        String[] out = {"unknown bar"};
        packet.dispatch(new ClientboundBossEventPacket.Handler() {
            @Override
            public void add(UUID id, Component name, float progress, net.minecraft.world.BossEvent.BossBarColor color,
                            net.minecraft.world.BossEvent.BossBarOverlay overlay, boolean dark, boolean music, boolean fog) {
                out[0] = text(name);
                if (BOSSES.size() < MAX_BOSS || BOSSES.containsKey(id)) BOSSES.put(id, out[0]);
            }

            @Override
            public void remove(UUID id) {
                known(id);
                BOSSES.remove(id);
            }

            @Override
            public void updateProgress(UUID id, float progress) { known(id); }

            @Override
            public void updateName(UUID id, Component name) {
                if (BOSSES.containsKey(id)) known(id);
                else {
                    out[0] = text(name);
                    if (BOSSES.size() < MAX_BOSS) BOSSES.put(id, out[0]);
                }
            }

            @Override
            public void updateStyle(UUID id, net.minecraft.world.BossEvent.BossBarColor color, net.minecraft.world.BossEvent.BossBarOverlay overlay) { known(id); }

            @Override
            public void updateProperties(UUID id, boolean dark, boolean music, boolean fog) { known(id); }

            private void known(UUID id) {
                String n = BOSSES.get(id);
                if (n != null) out[0] = n;
            }
        });
        return out[0];
    }

    private static void repeats(Packet<?> packet, long now) {
        switch (packet) {
            case ClientboundTabListPacket p -> {
                same(What.TAB, "", "tab", Objects.hash(p.header(), p.footer()), now);
            }
            case ClientboundSetActionBarTextPacket p -> same(What.ACTION_BAR, "", "bar", Objects.hashCode(p.text()), now);
            case ClientboundSetScorePacket p -> same(What.SCORE, name(p.objectiveName()), key(p.owner()), Objects.hash(p.score(), p.display(), p.numberFormat()), now);
            case ClientboundResetScorePacket p -> forget(p);
            case ClientboundSetObjectivePacket p -> {
                String n = name(p.getObjectiveName());
                if (p.getMethod() == ClientboundSetObjectivePacket.METHOD_CHANGE) {
                    same(What.SCORE, n, What.SCORE, Objects.hash(p.getDisplayName(), p.getRenderType(), p.getNumberFormat()), now);
                } else {
                    Same s = SAME.get(What.SCORE + n);
                    if (s != null) s.last.clear();
                }
            }
            case ClientboundBossEventPacket p -> bossRepeats(p, now);
            default -> {
            }
        }
    }

    private static void forget(ClientboundResetScorePacket p) {
        if (p.objectiveName() != null) {
            Same s = SAME.get(What.SCORE + name(p.objectiveName()));
            if (s != null) s.last.remove(key(p.owner()));
            return;
        }
        for (Same s : SAME.values()) if (s.what == What.SCORE) s.last.remove(key(p.owner()));
    }

    private static Object key(String s) {
        return s != null && s.length() > MAX_NAME ? (Object) s.hashCode() : s;
    }

    private static void bossRepeats(ClientboundBossEventPacket packet, long now) {
        packet.dispatch(new ClientboundBossEventPacket.Handler() {
            @Override
            public void updateProgress(UUID id, float progress) {
                same(What.BOSS, BOSSES.getOrDefault(id, "unknown bar"), id + "p", Float.floatToIntBits(progress), now);
            }

            @Override
            public void updateName(UUID id, Component name) {
                same(What.BOSS, BOSSES.getOrDefault(id, "unknown bar"), id + "n", Objects.hashCode(name), now);
            }
        });
    }

    private static void same(What what, String name, Object key, int value, long now) {
        Same s = SAME.get(what + name);
        if (s == null) {
            if (SAME.size() >= MAX_SAME) return;
            s = new Same(what, name);
            SAME.put(what + name, s);
        }
        Integer old = s.last.get(key);
        if (old == null && s.last.size() >= MAX_LAST) return;
        s.last.put(key, value);
        s.rate.add(now, old != null && old == value ? 1 : 0);
    }

    private static String label(String id) {
        return switch (id) {
            case "set_entity_data" -> "Entity metadata";
            case "move_entity_pos", "move_entity_pos_rot", "move_entity_rot", "teleport_entity", "entity_position_sync", "rotate_head", "move_minecart_along_track" -> "Entity movement";
            case "set_entity_motion" -> "Entity velocity";
            case "update_attributes" -> "Attributes";
            case "set_equipment" -> "Equipment";
            case "animate", "swing_animation", "entity_event", "hurt_animation", "damage_event" -> "Entity animations";
            case "add_entity", "remove_entities" -> "Entity spawns";
            case "set_passengers", "set_entity_link" -> "Passengers";
            case "tab_list", "player_info_update", "player_info_remove" -> "Tab list";
            case "level_particles" -> "Particles";
            case "level_event", "explode" -> "World effects";
            case "set_objective", "set_score", "reset_score", "set_display_objective" -> "Scoreboard";
            case "set_player_team" -> "Teams";
            case "boss_event" -> "Boss bars";
            case "set_action_bar_text" -> "Action bar";
            case "system_chat", "player_chat", "disguised_chat", "delete_chat" -> "Chat";
            case "set_title_text", "set_subtitle_text", "set_titles_animation", "clear_titles" -> "Titles";
            case "custom_payload" -> "Plugin channels";
            case "sound", "sound_entity", "stop_sound" -> "Sounds";
            case "level_chunk_with_light", "forget_level_chunk", "chunk_batch_start", "chunk_batch_finished", "chunks_biomes", "set_chunk_cache_center" -> "Chunks";
            case "light_update" -> "Light";
            case "block_update", "section_blocks_update", "block_event", "block_destruction", "block_changed_ack" -> "Block changes";
            case "block_entity_data" -> "Block entities";
            case "map_item_data" -> "Maps";
            case "container_close", "container_set_content", "container_set_data", "container_set_slot", "set_cursor_item", "set_player_inventory",
                 "set_held_slot", "open_screen", "merchant_offers", "cooldown" -> "Inventory";
            case "set_time" -> "Time";
            case "keep_alive", "ping", "pong_response" -> "Keep alive";
            case "update_mob_effect", "remove_mob_effect" -> "Effects";
            case "set_health", "set_experience", "player_abilities" -> "Health and XP";
            case "player_position", "player_rotation", "player_look_at", "move_vehicle" -> "Your position";
            case "commands", "command_suggestions" -> "Commands";
            case "waypoint" -> "Waypoints";
            case "registry_data", "update_tags", "update_enabled_features", "select_known_packs" -> "Registries";
            case "bundle_delimiter" -> "Bundles";
            default -> {
                String s = id.replace('_', ' ').replace('/', ' ');
                yield s.isEmpty() ? "Unknown" : Character.toUpperCase(s.charAt(0)) + s.substring(1);
            }
        };
    }
}
