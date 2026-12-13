package cz.honzasik.hontun.bot;

import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.LastSeenMessages;
import net.minecraft.network.chat.MessageSignature;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundUpdateTagsPacket;
import net.minecraft.network.protocol.game.ClientboundLevelChunkWithLightPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSwingAnimationPacket;
import net.minecraft.network.protocol.game.ServerboundAcceptTeleportationPacket;
import net.minecraft.network.protocol.game.ServerboundChatPacket;
import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.core.PositionAndRotation;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.TagNetworkSerialization;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

import it.unimi.dsi.fastutil.ints.IntList;

import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

public final class BotCompat {
    public static final boolean TELEPORT_CONFIRM_MOVES = false;

    private BotCompat() {
    }

    public static void acceptTeleport(Consumer<Packet<?>> out, int id, double x, double y, double z, float yRot, float xRot) {
        out.accept(new ServerboundAcceptTeleportationPacket(id, x, y, z, yRot, xRot));
    }

    public static Packet<?> chat(String message, Instant at, long salt, LastSeenMessages.Update update) {
        return new ServerboundChatPacket(message, at, salt, Optional.empty(), update);
    }

    public static MessageSignature signature(ClientboundPlayerChatPacket packet) {
        return packet.signature().orElse(null);
    }

    public static Component unsignedContent(ClientboundPlayerChatPacket packet) {
        return packet.unsignedContent().orElse(null);
    }

    public static Map<ResourceKey<? extends Registry<?>>, TagNetworkSerialization.NetworkPayload> tags(ClientboundUpdateTagsPacket packet) {
        return packet.tags();
    }

    public static int chunkX(ClientboundLevelChunkWithLightPacket packet) {
        return packet.x();
    }

    public static int chunkZ(ClientboundLevelChunkWithLightPacket packet) {
        return packet.z();
    }

    public enum SwingType { MAIN_HAND, OFF_HAND }

    public static SwingType detectSwing(Packet<?> packet, int selfEntityId) {
        if (packet instanceof ClientboundSwingAnimationPacket swing && swing.entityId() == selfEntityId) {
            return swing.hand() == InteractionHand.OFF_HAND ? SwingType.OFF_HAND : SwingType.MAIN_HAND;
        }
        return null;
    }

    public static Packet<?> swingEcho(SwingType type) {
        return null;
    }

    public static IntList removedEntityIds(ClientboundRemoveEntitiesPacket packet) {
        return packet.entityIds();
    }

    public static Packet<?> moveVehicle(double x, double y, double z, float yRot, float xRot) {
        return new ServerboundMoveVehiclePacket(PositionAndRotation.of(new Vec3(x, y, z), yRot, xRot), false);
    }
}
