package cz.honzasik.hontun.bot;

import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ClientboundAnimatePacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.network.protocol.game.ServerboundSwingPacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import it.unimi.dsi.fastutil.ints.IntList;

import java.time.Instant;
import java.util.Map;
import java.util.function.Consumer;

public final class BotCompat {
    public static final boolean TELEPORT_CONFIRM_MOVES = true;

    private BotCompat() {
    }

    public static void acceptTeleport(Consumer<Packet<?>> out, int id, double x, double y, double z, float yRot, float xRot) {
        out.accept(new ServerboundAcceptTeleportationPacket(id));
        out.accept(new ServerboundMovePlayerPacket.PosRot(x, y, z, yRot, xRot, false, false));
    }

    public static Packet<?> chat(String message, Instant at, long salt, LastSeenMessages.Update update) {
        return new ServerboundChatPacket(message, at, salt, null, update);
    }

    public static MessageSignature signature(ClientboundPlayerChatPacket packet) {
        return packet.signature();
    }

    public static Component unsignedContent(ClientboundPlayerChatPacket packet) {
        return packet.unsignedContent();
    }

    public static Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> tags(ClientboundUpdateTagsPacket packet) {
        return packet.getTags();
    }

    public static int chunkX(ClientboundLevelChunkWithLightPacket packet) {
        return packet.getX();
    }

    public static int chunkZ(ClientboundLevelChunkWithLightPacket packet) {
        return packet.getZ();
    }

    public enum SwingType { MAIN_HAND, OFF_HAND }

    public static SwingType detectSwing(Packet<?> packet, int selfEntityId) {
        if (packet instanceof ClientboundAnimatePacket anim && anim.getId() == selfEntityId) {
            if (anim.getAction() == ClientboundAnimatePacket.SWING_MAIN_HAND) return SwingType.MAIN_HAND;
            if (anim.getAction() == ClientboundAnimatePacket.SWING_OFF_HAND) return SwingType.OFF_HAND;
        }
        return null;
    }

    public static Packet<?> swingEcho(SwingType type) {
        return new ServerboundSwingPacket(type == SwingType.OFF_HAND ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
    }

    public static IntList removedEntityIds(ClientboundRemoveEntitiesPacket packet) {
        return packet.getEntityIds();
    }

    public static Packet<?> moveVehicle(double x, double y, double z, float yRot, float xRot) {
        return new ServerboundMoveVehiclePacket(new Vec3(x, y, z), yRot, xRot, false);
    }
}
