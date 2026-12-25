package cz.honzasik.hontun.bot.squad;


import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.RootCommandNode;
import cz.honzasik.hontun.bot.AntibotVerifier;
import cz.honzasik.hontun.bot.AuthHost;
import cz.honzasik.hontun.bot.BotClient;
import cz.honzasik.hontun.bot.BotDisconnect;
import cz.honzasik.hontun.bot.BotEvent;
import cz.honzasik.hontun.bot.BotMovement;
import cz.honzasik.hontun.bot.BotObserver;
import cz.honzasik.hontun.bot.BotPhase;
import cz.honzasik.hontun.bot.BotSettings;
import cz.honzasik.hontun.bot.BotText;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundExplodePacket;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerAbilitiesPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveMobEffectPacket;
import net.minecraft.network.protocol.game.ClientboundRespawnPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.network.protocol.game.ClientboundSetHealthPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAttributesPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateMobEffectPacket;
import net.minecraft.network.protocol.game.CommonPlayerSpawnInfo;
import net.minecraft.network.protocol.game.ServerboundPlayerCommandPacket;
import net.minecraft.network.protocol.game.ServerboundPlayerInputPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicReferenceArray;

final class SquadBot implements BotObserver, BotMovement, AuthHost {
    record Teleport(int seq, double x, double y, double z, float yaw, float pitch) {
    }

    record Step(int seq, double x, double y, double z, float yaw, float pitch, boolean onGround, boolean horizontal, Packet<?>[] before) {
    }

    record Attrs(double speed, double jump, double step, double gravity, double sneak, double friction, double airDrag,
                 double water, double entityReach, double blockReach, double mining, double breakSpeed, double submerged, double attackSpeed) {
        static final Attrs DEFAULT = new Attrs(0.10000000149011612, 0.41999998688697815, 0.6, 0.08, 0.3, 1.0, 1.0, 0.0, 3.0, 4.5, 0.0, 1.0, 0.2, 4.0);
    }

    static final Packet<?>[] NONE = new Packet<?>[0];
    private static final String[] AUTH_ROOTS = {"register", "reg", "login", "l"};

    private static final ClientboundCommandsPacket.NodeBuilder<Object> NODES = new ClientboundCommandsPacket.NodeBuilder<>() {
        @Override
        public ArgumentBuilder<Object, ?> createLiteral(String name) {
            return LiteralArgumentBuilder.literal(name);
        }

        @Override
        public ArgumentBuilder<Object, ?> createArgument(String name, ArgumentType<?> type, Identifier suggestions) {
            return RequiredArgumentBuilder.argument(name, type);
        }

        @Override
        public ArgumentBuilder<Object, ?> configure(ArgumentBuilder<Object, ?> builder, boolean executable, boolean restricted) {
            if (executable) builder.executes(c -> 0);
            return builder;
        }
    };

    final int id;
    final int slot;
    final int tries;
    final String name;
    final String address;
    final BotClient bot;
    final AntibotVerifier verifier = new AntibotVerifier();
    final ConcurrentLinkedQueue<Step> steps = new ConcurrentLinkedQueue<>();
    final AtomicReferenceArray<ItemStack> hotbar = new AtomicReferenceArray<>(9);
    final AtomicReference<Vec3> motion = new AtomicReference<>();
    final AtomicReference<Vec3> push = new AtomicReference<>();
    final Pilot pilot;
    final SquadLog.Ear ear = new SquadLog.Ear();

    volatile String dimension;
    volatile long seed;
    volatile int gameMode = -1;
    volatile float health = 20.0f;
    volatile float maxHealth = 20.0f;
    volatile int food = 20;
    volatile boolean dead;
    volatile boolean flying;
    volatile int held;
    volatile Attrs attrs = Attrs.DEFAULT;
    volatile int jumpBoost = -1;
    volatile int levitation = -1;
    volatile int haste = -1;
    volatile int conduit = -1;
    volatile int fatigue = -1;
    volatile boolean slowFalling;
    volatile boolean waterBreathing;
    volatile Teleport teleport;
    volatile int seq;
    volatile int spawns;
    volatile CommandDispatcher<Object> commands;
    volatile String authText;
    volatile long authUntil;
    volatile boolean leaving;
    volatile boolean lean;
    volatile boolean keptData;
    private int menuId;
    private int menuBar = 36;

    boolean afk;
    boolean announced;
    boolean limbo;
    boolean checking;
    long loadedAt;
    long firstLoaded;
    String status = "Connecting";
    AbstractClientPlayer entity;

    private int stepIds;
    private final Map<String, Double> values = new HashMap<>();
    private final Map<String, Double> bases = new HashMap<>();
    private final ConcurrentLinkedQueue<Packet<?>> carry = new ConcurrentLinkedQueue<>();

    SquadBot(int id, int slot, int tries, String address, BotClient bot) {
        this.id = id;
        this.slot = slot;
        this.tries = tries;
        this.address = address;
        this.bot = bot;
        this.name = bot.name();
        this.pilot = new Pilot(this);
        for (int i = 0; i < 9; i++) hotbar.set(i, ItemStack.EMPTY);
    }

    boolean controlling() {
        return bot.movement() == this;
    }

    boolean leanReady() {
        return lean;
    }

    void offer(Step s) {
        steps.add(s);
    }

    int queued() {
        return steps.size();
    }

    boolean breathing() {
        return waterBreathing || conduit >= 0;
    }

    ItemStack heldItem() {
        return slotItem(held);
    }

    ItemStack slotItem(int i) {
        ItemStack s = i >= 0 && i < 9 ? hotbar.get(i) : null;
        return s == null ? ItemStack.EMPTY : s;
    }

    void drop() {
        Step s;
        while ((s = steps.poll()) != null) keep(s);
    }

    private void keep(Step s) {
        for (Packet<?> p : s.before) {
            if (p instanceof ServerboundPlayerInputPacket || p instanceof ServerboundPlayerCommandPacket || p instanceof ServerboundSetCarriedItemPacket) carry.add(p);
        }
    }

    private void flush(BotClient b) {
        Packet<?> p;
        while ((p = carry.poll()) != null) b.sendNow(p);
    }

    @Override
    public void tick(BotClient b, BotClient.Pose pose) {
        int current = seq;
        Step s;
        while ((s = steps.poll()) != null) {
            if (s.seq != current) {
                keep(s);
                continue;
            }
            flush(b);
            for (Packet<?> p : s.before) b.sendNow(p);
            pose.moveTo(s.x, s.y, s.z);
            pose.look(s.yaw, s.pitch);
            pose.onGround(s.onGround);
            pose.horizontalCollision(s.horizontal);
            return;
        }
        flush(b);
    }

    @Override
    public void teleported(BotClient b, BotClient.Pose pose) {
        int next = seq + 1;
        seq = next;
        drop();
        teleport = new Teleport(next, pose.x(), pose.y(), pose.z(), pose.yRot(), pose.xRot());
    }

    @Override
    public void onPacket(BotClient b, BotPhase phase, Packet<?> packet) {
        if (phase != BotPhase.PLAY) return;
        int self = b.entityId();
        switch (packet) {
            case ClientboundLoginPacket p -> spawned(p.commonPlayerSpawnInfo(), true, (byte) 0);
            case ClientboundRespawnPacket p -> spawned(p.commonPlayerSpawnInfo(), false, p.dataToKeep());
            case ClientboundGameEventPacket p -> {
                if (p.getEvent() == ClientboundGameEventPacket.CHANGE_GAME_MODE) gameMode = (int) p.getParam();
            }
            case ClientboundSetHealthPacket p -> {
                food = p.getFood();
                health = p.getHealth();
                dead = p.getHealth() <= 0.0f;
            }
            case ClientboundPlayerAbilitiesPacket p -> flying = p.isFlying();
            case ClientboundSetEntityMotionPacket p -> {
                if (p.id() == self) motion.set(p.movement());
            }
            case ClientboundExplodePacket p -> p.playerKnockback().ifPresent(v -> push.accumulateAndGet(v, (a, c) -> a == null ? c : a.add(c)));
            case ClientboundUpdateAttributesPacket p -> {
                if (p.getEntityId() == self) attributes(p.getValues());
            }
            case ClientboundUpdateMobEffectPacket p -> {
                if (p.getEntityId() == self) effect(p.getEffect(), p.getEffectAmplifier());
            }
            case ClientboundRemoveMobEffectPacket p -> {
                if (p.entityId() == self) effect(p.effect(), -1);
            }
            case ClientboundSetPlayerInventoryPacket p -> {
                if (p.slot() >= 0 && p.slot() < 9) hotbar.set(p.slot(), p.contents());
            }
            case ClientboundContainerSetContentPacket p -> {
                List<ItemStack> items = p.items();
                menuId = p.containerId();
                menuBar = menuId == 0 ? 36 : items.size() > 36 ? items.size() - 9 : -1;
                if (menuBar >= 0) for (int i = 0; i < 9 && menuBar + i < items.size(); i++) hotbar.set(i, items.get(menuBar + i));
            }
            case ClientboundContainerSetSlotPacket p -> {
                int s = p.getSlot(), first = p.getContainerId() == 0 ? 36 : p.getContainerId() == menuId ? menuBar : -1;
                if (first >= 0 && s >= first && s < first + 9) hotbar.set(s - first, p.getItem());
            }
            case ClientboundSetHeldSlotPacket p -> {
                if (p.slot() >= 0 && p.slot() < 9) held = p.slot();
            }
            case ClientboundCommandsPacket p -> commandTree(b, p);
            case ClientboundOpenScreenPacket p -> SquadLog.INSTANCE.menu(this, "Menu opened: ", p.getTitle());
            default -> {
            }
        }
    }

    private void spawned(CommonPlayerSpawnInfo info, boolean login, byte keep) {
        dimension = info.dimension().identifier().toString();
        seed = info.seed();
        gameMode = info.gameType().getId();
        dead = false;
        motion.set(null);
        push.set(null);
        jumpBoost = levitation = haste = conduit = fatigue = -1;
        slowFalling = false;
        waterBreathing = false;
        if (login) {
            values.clear();
            bases.clear();
            attrs = Attrs.DEFAULT;
            health = 20.0f;
            maxHealth = 20.0f;
            food = 20;
        } else if ((keep & ClientboundRespawnPacket.KEEP_ATTRIBUTE_MODIFIERS) == 0) {
            values.clear();
            values.putAll(bases);
            rebuild();
        }
        keptData = !login && (keep & ClientboundRespawnPacket.KEEP_ENTITY_DATA) != 0;
        spawns = spawns + 1;
    }

    private void attributes(List<ClientboundUpdateAttributesPacket.AttributeSnapshot> list) {
        for (ClientboundUpdateAttributesPacket.AttributeSnapshot s : list) {
            String key = s.attribute().unwrapKey().map(k -> k.identifier().getPath()).orElse(null);
            if (key == null) continue;
            double add = 0.0, mulBase = 0.0, total = 1.0;
            for (AttributeModifier m : s.modifiers()) {
                if (key.equals("movement_speed") && m.id().getPath().equals("sprinting")) continue;
                switch (m.operation()) {
                    case ADD_VALUE -> add += m.amount();
                    case ADD_MULTIPLIED_BASE -> mulBase += m.amount();
                    case ADD_MULTIPLIED_TOTAL -> total *= 1.0 + m.amount();
                }
            }
            double b0 = s.base() + add;
            values.put(key, (b0 + b0 * mulBase) * total);
            bases.put(key, s.base());
        }
        rebuild();
    }

    private void rebuild() {
        Attrs d = Attrs.DEFAULT;
        maxHealth = (float) value("max_health", 20.0);
        attrs = new Attrs(
            value("movement_speed", d.speed()),
            value("jump_strength", d.jump()),
            value("step_height", d.step()),
            value("gravity", d.gravity()),
            value("sneaking_speed", d.sneak()),
            value("friction_modifier", d.friction()),
            value("air_drag_modifier", d.airDrag()),
            value("water_movement_efficiency", d.water()),
            value("entity_interaction_range", d.entityReach()),
            value("block_interaction_range", d.blockReach()),
            value("mining_efficiency", d.mining()),
            value("block_break_speed", d.breakSpeed()),
            value("submerged_mining_speed", d.submerged()),
            value("attack_speed", d.attackSpeed()));
    }

    private double value(String key, double fallback) {
        Double v = values.get(key);
        return v == null || !Double.isFinite(v) ? fallback : v;
    }

    private void effect(Holder<?> effect, int amplifier) {
        String key = effect.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
        switch (key) {
            case "jump_boost" -> jumpBoost = amplifier;
            case "levitation" -> levitation = amplifier;
            case "haste" -> haste = amplifier;
            case "conduit_power" -> conduit = amplifier;
            case "mining_fatigue" -> fatigue = amplifier;
            case "slow_falling" -> slowFalling = amplifier >= 0;
            case "water_breathing" -> waterBreathing = amplifier >= 0;
            default -> {
            }
        }
    }

    private void commandTree(BotClient b, ClientboundCommandsPacket tree) {
        if (!settings().autoAuth.get()) return;
        RegistryAccess regs = b.registries();
        if (regs == null) return;
        try {
            RootCommandNode<Object> root = tree.getRoot(CommandBuildContext.simple(regs, FeatureFlags.REGISTRY.allFlags()), NODES);
            CommandDispatcher<Object> kept = new CommandDispatcher<>();
            for (String name : AUTH_ROOTS) {
                if (root.getChild(name) != null) kept.register(LiteralArgumentBuilder.literal(name));
            }
            commands = kept;
        } catch (Throwable ignored) {
        }
    }

    @Override
    public void onText(BotClient b, BotText text) {
        SquadLog.INSTANCE.heard(this, text);
    }

    @Override
    public void onEvent(BotClient b, BotEvent event, String detail) {
        if (event == BotEvent.DIED) {
            dead = true;
            SquadEngine.INSTANCE.log(Squad.Mark.WARN, id, detail == null || detail.isBlank() ? "Died" : "Died: " + detail);
        } else if (event == BotEvent.RESPAWNED) {
            dead = false;
        }
    }

    @Override
    public void onClosed(BotClient b, BotDisconnect reason) {
        steps.clear();
        carry.clear();
    }

    private void auth(String text) {
        if (text == null || text.isBlank()) return;
        authText = text;
        authUntil = System.currentTimeMillis() + 6_000L;
    }

    @Override
    public BotClient bot() {
        return bot;
    }

    @Override
    public BotSettings settings() {
        return BotSettings.get();
    }

    @Override
    public String address() {
        return address;
    }

    @Override
    public boolean finished() {
        return bot.closed() || leaving;
    }

    @Override
    public void touch() {
    }

    @Override
    public void hold(Object owner, String why) {
    }

    @Override
    public void release(Object owner) {
    }

    @Override
    public synchronized int step(String text) {
        auth(text);
        return ++stepIds;
    }

    @Override
    public void note(String text) {
        auth(text);
        if (text != null && !text.isBlank()) SquadEngine.INSTANCE.log(Squad.Mark.NOTE, id, text);
    }

    @Override
    public void done(int step, String text) {
        auth(text);
        if (text != null && !text.isBlank()) SquadEngine.INSTANCE.log(Squad.Mark.OK, id, text);
    }

    @Override
    public void failed(int step, String text) {
        auth(text);
        if (text != null && !text.isBlank()) SquadEngine.INSTANCE.log(Squad.Mark.FAIL, id, text);
    }

    @Override
    public void progress(int step, String text) {
        auth(text);
    }

    @Override
    public void fail(String reason) {
        auth(reason);
        bot.stop(reason == null ? "Stopped" : reason);
    }

    @Override
    public CommandDispatcher<?> commands() {
        return commands;
    }
}
