package cz.honzasik.hontun.utils;

import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.advancements.DisplayInfo;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;

import java.util.Arrays;
import java.util.List;

public final class PacketParts {
    private PacketParts() {}

    public static List<AdvancementHolder> advancements(ClientboundUpdateAdvancementsPacket packet) {
        return packet.getAdded();
    }

    public static boolean toast(AdvancementHolder advancement) {
        return advancement.value().display().map(DisplayInfo::shouldShowToast).orElse(false);
    }

    public static boolean tab(AdvancementHolder advancement) {
        return advancement.value().display().flatMap(DisplayInfo::getBackground).isPresent();
    }

    public static Component unsigned(ClientboundPlayerChatPacket packet) {
        return packet.unsignedContent();
    }

    public static BlockPos editorPos(ClientboundOpenSignEditorPacket packet) {
        return packet.getPos();
    }

    public static BlockPos signPos(ServerboundSignUpdatePacket packet) {
        return packet.getPos();
    }

    public static List<String> signLines(ServerboundSignUpdatePacket packet) {
        return Arrays.asList(packet.getLines());
    }

    public static IntList removed(ClientboundRemoveEntitiesPacket packet) {
        return packet.getEntityIds();
    }
}
