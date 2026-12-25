package cz.honzasik.hontun.bot;

import com.mojang.logging.LogUtils;
import io.netty.buffer.ByteBuf;
import io.netty.buffer.ByteBufUtil;
import io.netty.buffer.Unpooled;
import net.minecraft.network.CompressionDecoder;
import net.minecraft.network.ProtocolInfo;
import net.minecraft.network.protocol.PacketType;
import net.minecraft.network.protocol.game.GameProtocols;
import org.slf4j.Logger;

import java.util.Arrays;
import java.util.Set;
import java.util.zip.DataFormatException;
import java.util.zip.Inflater;

final class LeanFilter {
    private static final Logger LOG = LogUtils.getLogger();
    private static final byte PASS = 0;
    private static final byte DROP = 1;
    private static final byte OWN = 2;
    private static final byte CHUNK = 3;
    private static final byte STOP = 4;
    private static final long NONE = -1L;
    private static final int PEEK = 16;
    private static final String CHUNK_PACKET = "level_chunk_with_light";
    private static final String STOP_PACKET = "start_configuration";
    private static final Set<String> DROPPED = Set.of(
        "light_update", "forget_level_chunk", "block_update", "section_blocks_update", "block_entity_data", "block_event",
        "block_destruction", "chunks_biomes", "level_event", "level_particles", "sound", "sound_entity", "stop_sound",
        "add_entity", "remove_entities", "move_entity_pos", "move_entity_pos_rot", "move_entity_rot", "move_minecart_along_track",
        "entity_position_sync", "teleport_entity", "rotate_head", "set_entity_data", "set_entity_link", "set_equipment",
        "set_passengers", "animate", "swing_animation", "add_transient_block", "take_item_entity", "projectile_power", "hurt_animation", "entity_event", "damage_event",
        "set_chunk_cache_center", "set_chunk_cache_radius", "set_simulation_distance", "set_time", "set_default_spawn_position",
        "set_experience", "award_stats", "recipe_book_add", "recipe_book_remove", "recipe_book_settings", "update_recipes",
        "place_ghost_recipe", "update_advancements", "select_advancements_tab", "set_score", "reset_score", "set_objective",
        "set_display_objective", "set_player_team", "tab_list", "player_info_update", "player_info_remove",
        "custom_chat_completions", "delete_chat", "server_links", "game_test_highlight_pos", "test_instance_block_status",
        "initialize_border", "set_border_center", "set_border_lerp_size", "set_border_size", "set_border_warning_delay",
        "set_border_warning_distance", "container_set_data", "merchant_offers", "open_book", "tag_query", "player_look_at"
    );
    private static final Set<String> OWNED = Set.of("set_entity_motion", "update_attributes", "update_mob_effect", "remove_mob_effect");
    private static final byte[] ACTIONS = actions();
    private static final ThreadLocal<Peek> PEEKS = ThreadLocal.withInitial(Peek::new);

    private final BotClient bot;
    private final BotConnection connection;
    private volatile boolean armed;
    private volatile boolean compressed;
    private volatile int threshold;
    private volatile boolean validate;

    LeanFilter(BotClient bot, BotConnection connection) {
        this.bot = bot;
        this.connection = connection;
    }

    void arm(boolean on) {
        armed = on;
    }

    void compression(int threshold, boolean validate) {
        this.threshold = threshold;
        this.validate = validate;
        compressed = threshold >= 0;
    }

    boolean consumed(ByteBuf in, int at, int length) {
        if (!armed || connection.closing()) return false;
        int end = at + length;
        if (!compressed) return dropped(in, at, end);
        long size = varInt(in, at, end);
        if (size == NONE) return false;
        int body = at + (int) (size >>> 32);
        int declared = (int) size;
        if (declared == 0) return dropped(in, body, end);
        if (validate && (declared > CompressionDecoder.MAXIMUM_UNCOMPRESSED_LENGTH || declared < threshold)) return false;
        if (declared > 5 && !bot.leanActive()) return false;
        return packed(in, body, end, declared);
    }

    private boolean packed(ByteBuf in, int at, int end, int declared) {
        Peek p = PEEKS.get();
        int n;
        try {
            if (in.nioBufferCount() == 1) p.inflater.setInput(in.nioBuffer(at, end - at));
            else p.inflater.setInput(ByteBufUtil.getBytes(in, at, end - at, false));
            n = p.inflater.inflate(p.out, 0, Math.min(PEEK, declared));
        } catch (DataFormatException | RuntimeException e) {
            n = 0;
        } finally {
            p.inflater.reset();
        }
        return n > 0 && dropped(p.view, 0, n);
    }

    private boolean dropped(ByteBuf buf, int start, int end) {
        long head = varInt(buf, start, end);
        int id = (int) head;
        if (head == NONE || id < 0 || id >= ACTIONS.length) return false;
        byte action = ACTIONS[id];
        if (action == STOP) {
            armed = false;
            return false;
        }
        if (action == PASS || !bot.leanActive()) return false;
        int at = start + (int) (head >>> 32);
        if (action == CHUNK) {
            if (end - at < 8) return false;
            bot.leanChunk(buf.getInt(at), buf.getInt(at + 4));
            return true;
        }
        if (action == OWN) {
            long entity = varInt(buf, at, end);
            if (entity == NONE || (int) entity == bot.entityId()) return false;
        }
        return true;
    }

    private static long varInt(ByteBuf buf, int at, int end) {
        int value = 0;
        for (int i = 0; i < 5 && at + i < end; i++) {
            byte b = buf.getByte(at + i);
            value |= (b & 0x7F) << (7 * i);
            if (b >= 0) return ((long) (i + 1) << 32) | (value & 0xFFFFFFFFL);
        }
        return NONE;
    }

    private static byte[] actions() {
        try {
            var visitor = new ProtocolInfo.Details.PacketVisitor() {
                byte[] table = new byte[0];

                @Override
                public void accept(PacketType<?> type, int id) {
                    byte action = action(type.id().getPath());
                    if (action == PASS || id < 0) return;
                    if (id >= table.length) table = Arrays.copyOf(table, id + 1);
                    table[id] = action;
                }
            };
            GameProtocols.CLIENTBOUND_TEMPLATE.details().listPackets(visitor);
            return visitor.table;
        } catch (Throwable t) {
            LOG.warn("[Hontun] Lean bots decode every packet, the play packet table could not be read: {}", t.toString());
            return new byte[0];
        }
    }

    private static byte action(String path) {
        if (path.equals(CHUNK_PACKET)) return CHUNK;
        if (path.equals(STOP_PACKET)) return STOP;
        if (OWNED.contains(path)) return OWN;
        if (DROPPED.contains(path) || path.startsWith("debug_") || path.startsWith("debug/") || path.startsWith("waypoint")) return DROP;
        return PASS;
    }

    private static final class Peek {
        final Inflater inflater = new Inflater();
        final byte[] out = new byte[PEEK];
        final ByteBuf view = Unpooled.wrappedBuffer(out);
    }
}
