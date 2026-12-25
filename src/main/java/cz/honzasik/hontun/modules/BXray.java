package cz.honzasik.hontun.modules;

import cz.honzasik.hontun.Hontun;
import it.unimi.dsi.fastutil.longs.Long2LongMap;
import it.unimi.dsi.fastutil.longs.Long2LongMaps;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import it.unimi.dsi.fastutil.objects.ReferenceOpenHashSet;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.BlockUpdateEvent;
import meteordevelopment.meteorclient.events.world.ChunkDataEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.settings.BlockListSetting;
import meteordevelopment.meteorclient.settings.ColorSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.IntSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import org.joml.FrustumIntersection;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

public class BXray extends Module {
    private static final int MAX_RENDER = 5000;
    private static final int PURGE_TICKS = 40;
    private static final int REFRESH_TICKS = 10;
    private static final double REFRESH_MOVE_SQ = 4.0;
    private static final long SCAN_BUDGET_NANOS = 3_000_000L;
    private static final long LIVE = 0L;
    private static final Comparator<Group> NEAREST = Comparator.comparingDouble(Group::gap);

    private record Group(double gap, int from, int to, BoundingBox bounds) {}

    private final SettingGroup sgGeneral = settings.getDefaultGroup();
    private final SettingGroup sgRender = settings.createGroup("Render");

    private final Setting<List<Block>> blocks = sgGeneral.add(new BlockListSetting.Builder()
        .name("blocks")
        .description("Which blocks to reveal through walls.")
        .defaultValue(
            Blocks.DIAMOND_ORE, Blocks.DEEPSLATE_DIAMOND_ORE,
            Blocks.ANCIENT_DEBRIS,
            Blocks.EMERALD_ORE, Blocks.DEEPSLATE_EMERALD_ORE,
            Blocks.GOLD_ORE, Blocks.DEEPSLATE_GOLD_ORE, Blocks.NETHER_GOLD_ORE,
            Blocks.IRON_ORE, Blocks.DEEPSLATE_IRON_ORE,
            Blocks.LAPIS_ORE, Blocks.DEEPSLATE_LAPIS_ORE,
            Blocks.REDSTONE_ORE, Blocks.DEEPSLATE_REDSTONE_ORE,
            Blocks.COPPER_ORE, Blocks.DEEPSLATE_COPPER_ORE,
            Blocks.COAL_ORE, Blocks.DEEPSLATE_COAL_ORE,
            Blocks.NETHER_QUARTZ_ORE)
        .onChanged(list -> rescan())
        .build());

    private final Setting<Integer> range = sgGeneral.add(new IntSetting.Builder()
        .name("range")
        .description("Only draw blocks within this many blocks of you.")
        .defaultValue(128)
        .min(0).max(512)
        .sliderRange(16, 256)
        .onChanged(value -> queueSweep())
        .build());

    private final Setting<Double> persist = sgGeneral.add(new DoubleSetting.Builder()
        .name("persist-seconds")
        .description("Keep an ore drawn this long after the server re-hides it. Gaze/LOS anti-xray (Nemesis, Raytraced AntiXray) only reveals an ore while you can see it and then hides it again; holding it turns those momentary reveals into a map that stays as you walk. 0 = drop the instant the server hides it (pure passive).")
        .defaultValue(12.0)
        .min(0).max(600)
        .sliderRange(0, 120)
        .build());

    private final Setting<ShapeMode> shapeMode = sgRender.add(new EnumSetting.Builder<ShapeMode>()
        .name("shape-mode")
        .description("How the boxes are drawn.")
        .defaultValue(ShapeMode.Both)
        .build());

    private final Setting<SettingColor> sideColor = sgRender.add(new ColorSetting.Builder()
        .name("side-color")
        .description("Box fill colour.")
        .defaultValue(new SettingColor(0, 200, 255, 50))
        .build());

    private final Setting<SettingColor> lineColor = sgRender.add(new ColorSetting.Builder()
        .name("line-color")
        .description("Box outline colour.")
        .defaultValue(new SettingColor(0, 200, 255, 220))
        .build());

    private final Long2ObjectOpenHashMap<Long2LongOpenHashMap> found = new Long2ObjectOpenHashMap<>();
    private final Set<Block> targets = new ReferenceOpenHashSet<>();
    private final Predicate<BlockState> isTarget = state -> targets.contains(state.getBlock());
    private final LongArrayFIFOQueue pending = new LongArrayFIFOQueue();
    private ClientLevel level;
    private final List<Group> groups = new ArrayList<>();
    private long[] visible = new long[0];
    private boolean dirty;
    private double seenX, seenY, seenZ;
    private int refreshTick;
    private int purgeTick;

    public BXray() {
        super(Hontun.CATEGORY, "BXray", "Shows ores through walls, even after anti-xray hides them again.");
    }

    @Override
    public void onActivate() {
        rescan();
    }

    @Override
    public void onDeactivate() {
        clear();
        level = null;
        visible = new long[0];
    }

    private void clear() {
        found.clear();
        pending.clear();
        groups.clear();
        dirty = false;
        purgeTick = 0;
    }

    private void rescan() {
        if (!isActive()) return;
        targets.clear();
        targets.addAll(blocks.get());
        clear();
        queueSweep();
    }

    private boolean inLevel() {
        ClientLevel current = Minecraft.getInstance().level;
        if (current != level) {
            clear();
            level = current;
        }
        return current != null;
    }

    private long persistMillis() {
        return (long) (persist.get() * 1000.0);
    }

    @EventHandler
    private void onChunkData(ChunkDataEvent event) {
        if (inLevel()) scanChunk(event.chunk());
    }

    @EventHandler
    private void onBlockUpdate(BlockUpdateEvent event) {
        if (targets.isEmpty() || !inLevel()) return;
        boolean nowTarget = targets.contains(event.newState.getBlock());
        boolean wasTarget = targets.contains(event.oldState.getBlock());
        if (nowTarget == wasTarget) return;
        long key = ChunkPos.pack(event.pos);
        long pos = event.pos.asLong();
        if (nowTarget) {
            found.computeIfAbsent(key, k -> new Long2LongOpenHashMap()).put(pos, LIVE);
        } else {
            Long2LongOpenHashMap set = found.get(key);
            if (set == null || !set.containsKey(pos)) return;
            if (persist.get() > 0 && !event.newState.isAir()) {
                set.put(pos, System.currentTimeMillis());
            } else {
                set.remove(pos);
                if (set.isEmpty()) found.remove(key);
            }
        }
        dirty = true;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!inLevel() || mc.player == null) return;
        scanPending();
        if (++purgeTick >= PURGE_TICKS) purge();
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        double dx = px - seenX, dy = py - seenY, dz = pz - seenZ;
        if (dirty || ++refreshTick >= REFRESH_TICKS || dx * dx + dy * dy + dz * dz >= REFRESH_MOVE_SQ) refresh(px, py, pz);
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        Minecraft mc = Minecraft.getInstance();
        if (groups.isEmpty() || mc.level == null || mc.level != level || mc.player == null) return;
        Color side = sideColor.get();
        Color line = lineColor.get();
        ShapeMode sm = shapeMode.get();
        Frustum frustum = mc.gameRenderer.mainCamera().getCullFrustum();
        double px = mc.player.getX(), py = mc.player.getY(), pz = mc.player.getZ();
        double maxSq = (double) range.get() * (double) range.get();
        BoundingBox cube = new BoundingBox(BlockPos.ZERO);
        int room = MAX_RENDER;
        for (Group group : groups) {
            int seen = frustum.cubeInFrustum(group.bounds());
            if (seen >= 0) continue;
            for (int i = group.from(); i < group.to(); i++) {
                long pos = visible[i];
                int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
                double dx = x + 0.5 - px, dy = y + 0.5 - py, dz = z + 0.5 - pz;
                if (dx * dx + dy * dy + dz * dz > maxSq) continue;
                if (seen != FrustumIntersection.INSIDE && frustum.cubeInFrustum(cube.move(x - cube.minX(), y - cube.minY(), z - cube.minZ())) >= 0) continue;
                event.renderer.box(x, y, z, x + 1, y + 1, z + 1, side, line, sm, 0);
                if (--room == 0) return;
            }
        }
    }

    private void purge() {
        purgeTick = 0;
        long persistMs = persistMillis();
        long now = System.currentTimeMillis();
        ObjectIterator<Long2ObjectMap.Entry<Long2LongOpenHashMap>> it = found.long2ObjectEntrySet().fastIterator();
        while (it.hasNext()) {
            Long2ObjectMap.Entry<Long2LongOpenHashMap> entry = it.next();
            long key = entry.getLongKey();
            Long2LongOpenHashMap set = entry.getValue();
            if (level.getChunkSource().hasChunk(ChunkPos.getX(key), ChunkPos.getZ(key))) {
                set.values().removeIf(since -> since != LIVE && now - since > persistMs);
                if (!set.isEmpty()) continue;
            }
            it.remove();
            dirty = true;
        }
    }

    private void refresh(double px, double py, double pz) {
        dirty = false;
        refreshTick = 0;
        seenX = px;
        seenY = py;
        seenZ = pz;
        int reach = range.get() + 2;
        double maxSq = (double) reach * reach;
        long persistMs = persistMillis();
        long now = System.currentTimeMillis();
        int count = 0;
        groups.clear();
        for (Long2ObjectMap.Entry<Long2LongOpenHashMap> chunk : Long2ObjectMaps.fastIterable(found)) {
            int minX = ChunkPos.getX(chunk.getLongKey()) << 4, minZ = ChunkPos.getZ(chunk.getLongKey()) << 4;
            double gapX = Math.max(0.0, Math.max(minX - px, px - minX - 16));
            double gapZ = Math.max(0.0, Math.max(minZ - pz, pz - minZ - 16));
            double gap = gapX * gapX + gapZ * gapZ;
            if (gap > maxSq) continue;
            Long2LongOpenHashMap set = chunk.getValue();
            if (visible.length < count + set.size()) visible = Arrays.copyOf(visible, Math.max(1024, (count + set.size()) * 2));
            int from = count, bottom = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
            for (Long2LongMap.Entry entry : Long2LongMaps.fastIterable(set)) {
                long since = entry.getLongValue();
                if (since != LIVE && now - since > persistMs) continue;
                long pos = entry.getLongKey();
                int y = BlockPos.getY(pos);
                double dx = BlockPos.getX(pos) + 0.5 - px, dy = y + 0.5 - py, dz = BlockPos.getZ(pos) + 0.5 - pz;
                if (dx * dx + dy * dy + dz * dz > maxSq) continue;
                bottom = Math.min(bottom, y);
                top = Math.max(top, y);
                visible[count++] = pos;
            }
            if (count > from) groups.add(new Group(gap, from, count, new BoundingBox(minX, bottom, minZ, minX + 15, top, minZ + 15)));
        }
        groups.sort(NEAREST);
    }

    private void queueSweep() {
        if (!isActive()) return;
        Minecraft mc = Minecraft.getInstance();
        boolean ready = inLevel();
        pending.clear();
        dirty = true;
        if (!ready || mc.player == null || targets.isEmpty()) return;
        BlockPos p = mc.player.blockPosition();
        int pcx = p.getX() >> 4, pcz = p.getZ() >> 4;
        int r = Math.max(1, (range.get() >> 4) + 1);
        pending.enqueue(ChunkPos.pack(pcx, pcz));
        for (int ring = 1; ring <= r; ring++) {
            for (int i = -ring; i < ring; i++) {
                pending.enqueue(ChunkPos.pack(pcx + i, pcz - ring));
                pending.enqueue(ChunkPos.pack(pcx + ring, pcz + i));
                pending.enqueue(ChunkPos.pack(pcx - i, pcz + ring));
                pending.enqueue(ChunkPos.pack(pcx - ring, pcz - i));
            }
        }
    }

    private void scanPending() {
        if (pending.isEmpty()) return;
        long until = System.nanoTime() + SCAN_BUDGET_NANOS;
        do {
            long key = pending.dequeueLong();
            int cx = ChunkPos.getX(key), cz = ChunkPos.getZ(key);
            if (level.getChunkSource().hasChunk(cx, cz)) scanChunk(level.getChunk(cx, cz));
        } while (!pending.isEmpty() && System.nanoTime() < until);
    }

    private void scanChunk(LevelChunk chunk) {
        if (targets.isEmpty()) return;
        LevelChunkSection[] sections = chunk.getSections();
        ChunkPos cp = chunk.getPos();
        int minX = cp.getMinBlockX(), minZ = cp.getMinBlockZ();
        Long2LongOpenHashMap set = new Long2LongOpenHashMap();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection sec = sections[i];
            if (sec == null || sec.hasOnlyAir() || !sec.maybeHas(isTarget)) continue;
            int baseY = level.getSectionYFromSectionIndex(i) << 4;
            BlockState last = null;
            boolean hit = false;
            for (int y = 0; y < 16; y++) {
                for (int z = 0; z < 16; z++) {
                    for (int x = 0; x < 16; x++) {
                        BlockState state = sec.getBlockState(x, y, z);
                        if (state != last) {
                            last = state;
                            hit = targets.contains(state.getBlock());
                        }
                        if (hit) set.put(BlockPos.asLong(minX + x, baseY + y, minZ + z), LIVE);
                    }
                }
            }
        }
        long key = cp.pack();
        Long2LongOpenHashMap prev = found.get(key);
        if (prev != null && persist.get() > 0) {
            long now = System.currentTimeMillis();
            long persistMs = persistMillis();
            for (Long2LongMap.Entry entry : Long2LongMaps.fastIterable(prev)) {
                long pos = entry.getLongKey();
                if (set.containsKey(pos)) continue;
                long since = entry.getLongValue() == LIVE ? now : entry.getLongValue();
                if (now - since <= persistMs) set.put(pos, since);
            }
        }
        if (set.isEmpty()) {
            if (prev == null) return;
            found.remove(key);
        } else {
            found.put(key, set);
        }
        dirty = true;
    }
}
