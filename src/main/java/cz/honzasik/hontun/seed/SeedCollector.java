package cz.honzasik.hontun.seed;

import cz.honzasik.hontun.Hontun;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.CommonPlayerSpawnInfo;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public final class SeedCollector {
    public static final SeedCollector INSTANCE = new SeedCollector();

    private final Set<Long> sampled = ConcurrentHashMap.newKeySet();
    private final Set<Long> sampledNether = ConcurrentHashMap.newKeySet();
    private volatile boolean paused;

    private SeedCollector() {}

    public boolean paused() { return paused; }

    public void setPaused(boolean p) { paused = p; }

    @EventHandler
    private void onPacketReceive(PacketEvent.Receive event) {
        if (paused) return;
        try {
            if (event.packet instanceof ClientboundLoginPacket p) {
                SeedInfo.feedHashed(p.commonPlayerSpawnInfo().seed(), world(p.commonPlayerSpawnInfo()), true);
            } else if (event.packet instanceof ClientboundRespawnPacket p) {
                SeedInfo.feedHashed(p.commonPlayerSpawnInfo().seed(), world(p.commonPlayerSpawnInfo()), false);
            }
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] seed probe failed on {}", event.packet.type(), t);
        }
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (paused) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        try {
            sample(mc.level, event.chunk());
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] seed bedrock sample failed", t);
        }
    }

    @EventHandler
    private void onGameLeft(GameLeftEvent event) {
        reset();
    }

    public void reset() {
        SeedSolver.INSTANCE.cancelAll();
        sampled.clear();
        sampledNether.clear();
        SeedInfo.clear();
        BedrockEvidence.clear();
    }

    private static String world(CommonPlayerSpawnInfo info) {
        return info.dimension().identifier().toString();
    }

    private void sample(ClientLevel level, LevelChunk chunk) {
        var dim = level.dimension();
        if (dim != Level.OVERWORLD && dim != Level.NETHER) return;
        if (!(dim == Level.NETHER ? sampledNether : sampled).add(chunk.getPos().pack())) return;
        if (dim == Level.OVERWORLD) {
            int b = level.getMinY();
            sampleBand(level, chunk, SeedInfo.OW_FLOOR, new int[]{b, b + 1, b + 2, b + 3, b + 4});
            SeedInfo.markChunk();
        } else {
            sampleBand(level, chunk, SeedInfo.NETHER_FLOOR, new int[]{0, 1, 2, 3, 4});
            sampleBand(level, chunk, SeedInfo.NETHER_ROOF, new int[]{127, 126, 125, 124, 123});
            SeedInfo.markChunk();
        }
    }

    private void sampleBand(ClientLevel level, LevelChunk chunk, int band, int[] ys) {
        LevelChunkSection[] secs = chunk.getSections();
        ChunkPos cp = chunk.getPos();
        int[] bed = new int[SeedInfo.LAYERS];
        for (int r = 0; r < ys.length; r++) {
            int y = ys[r];
            for (int i = 0; i < secs.length; i++) {
                int baseY = level.getSectionYFromSectionIndex(i) << 4;
                if (y < baseY || y >= baseY + 16) continue;
                LevelChunkSection sec = secs[i];
                if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(s -> s.is(Blocks.BEDROCK))) break;
                int ly = y - baseY, count = 0;
                boolean keepEvidence = isNonDeterministicLayer(band, y, level.getMinY())
                    && BedrockEvidence.count(band) < BedrockEvidence.MAX_POINTS;
                for (int x = 0; x < 16; x++) {
                    for (int z = 0; z < 16; z++) {
                        boolean isBed = sec.getBlockState(x, ly, z).is(Blocks.BEDROCK);
                        if (isBed) count++;
                        if (keepEvidence) BedrockEvidence.add(band, cp.getBlockX(x), y, cp.getBlockZ(z), isBed);
                    }
                }
                bed[r] = count;
                break;
            }
        }
        SeedInfo.feedBedrock(band, bed, 256);
    }

    private boolean isNonDeterministicLayer(int band, int y, int minY) {
        if (band == SeedInfo.OW_FLOOR) return y > minY;
        if (band == SeedInfo.NETHER_FLOOR) return y > 0 && y < 5;
        if (band == SeedInfo.NETHER_ROOF) return y >= 123 && y < 127;
        return false;
    }
}
