package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.SoundLog;
import cz.honzasik.hontun.gui.hud.NoticeWatch;
import cz.honzasik.hontun.gui.hud.Notices;
import cz.honzasik.hontun.seed.SeedCollector;
import net.minecraft.network.protocol.Packet;

public final class Session {
    private static volatile int switches;

    private Session() {}

    public static void connecting() {
        switches = 0;
        ActivityLog.clear();
        ActivityWatch.clear();
        TrafficMeter.clear();
        PluginClues.clear();
        ChannelOrigin.clear();
        ProxySigns.clear();
        ClueCollector.clear();
        fresh();
        SeedCollector.INSTANCE.reset();
        SenderReplies.clear();
        PackLoads.clear();
        PackScan.visit();
        PackHistory.visit();
        PackSeen.clear();
        NoticeWatch.forget();
        Notices.clear();
        SoundLog.clear();
    }

    public static void handshake() {
        PluginClues.clear();
        ChannelOrigin.clear();
        ProxySigns.clear();
        ClueCollector.clear();
        fresh();
    }

    private static void fresh() {
        SelfChanges.clear();
        WorldIds.clear();
        ChatWatch.clear();
        NetworkServers.clear();
    }

    public static void observe(Packet<?> packet) {
        try {
            ProxySigns.observe(packet);
            ChannelOrigin.observe(packet);
            ClueCollector.observe(packet);
            WorldIds.observe(packet);
            ChatWatch.observe(packet);
            NetworkServers.observe(packet);
        } catch (Throwable t) {
            Hontun.LOG.debug("[Hontun] Could not read clues from {}", packet.type(), t);
        }
    }

    public static void switched() {
        switches++;
        PluginClues.switched();
        ChannelOrigin.switched();
        ClueCollector.clear();
        WorldIds.clear();
        ChatWatch.clear();
        NetworkServers.switched();
        SenderReplies.switched();
        TrafficMeter.switched();
        SelfChanges.clear();
        SeedCollector.INSTANCE.reset();
        PackSeen.clear();
        NoticeWatch.forget();
        SoundLog.clear();
    }

    public static int hop() {
        return Math.max(1, switches);
    }

    public static int switches() {
        return switches;
    }
}
