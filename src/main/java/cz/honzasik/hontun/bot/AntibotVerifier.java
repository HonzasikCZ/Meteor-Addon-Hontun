package cz.honzasik.hontun.bot;

import com.mojang.logging.LogUtils;
import cz.honzasik.hontun.captcha.CaptchaMap;
import cz.honzasik.hontun.captcha.CaptchaModel;
import cz.honzasik.hontun.captcha.CaptchaNet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundLoginPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.network.protocol.game.ClientboundRemoveEntitiesPacket;
import net.minecraft.network.protocol.game.ClientboundSetHeldSlotPacket;
import net.minecraft.network.protocol.game.ClientboundSetPassengersPacket;
import net.minecraft.network.protocol.game.ServerboundPaddleBoatPacket;
import net.minecraft.network.protocol.game.ServerboundSetCarriedItemPacket;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.slf4j.Logger;

import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;

public final class AntibotVerifier implements BotObserver {
    private static final Logger LOG = LogUtils.getLogger();
    private static final double GRAVITY = 0.08;
    private static final double DRAG = 0.98;
    private static final double BOAT_GRAVITY = 0.03999999910593033;
    private static final int GRAVITY_TICKS = 60;
    private static final int VEHICLE_TICKS = 30;
    private static final long DETACH_DELAY_MS = 500L;
    private static final int TIMEOUT_TICKS = 600;
    private static final float MAP_CONFIDENCE = 0.75f;

    public enum Stage { IDLE, GRAVITY, PROTOCOL, VEHICLE, CAPTCHA, PASSED, FAILED }

    private volatile Stage stage = Stage.IDLE;
    private volatile boolean limboDetected;

    private BotClient bot;
    private BotMovement previousMovement;
    private double gravityDeltaY;
    private double startY;
    private int gravityTicks;
    private boolean gravityLanded;
    private int selfEntityId = -1;
    private int vehicleEntityId = -1;
    private boolean mounted;
    private double vehicleDeltaY;
    private double vehicleX;
    private double vehicleY;
    private double vehicleZ;
    private String vehicleType;
    private int vehicleTicks;
    private boolean mapSolving;
    private int tickCount;
    private long passedAt;
    private String detectedSystem;
    private String hinted;
    private String brandReceived;
    private boolean protocolDone;
    private boolean slotEchoed;
    private boolean swingEchoed;
    private boolean verified;
    private boolean offHandSwingEchoed;
    private int loginMaxPlayers = -1;
    private int loginChunkRadius = -1;
    private int loginSimDistance = -1;

    public AntibotVerifier() {
    }

    public void attach(BotClient bot) {
        if (bot == null) return;
        this.bot = bot;
        bot.observe(this);
    }

    public void detach() {
        BotClient b = bot;
        if (b == null) return;
        b.unobserve(this);
        restoreMovement();
        bot = null;
    }

    public boolean isActive() {
        Stage s = stage;
        return s != Stage.IDLE && s != Stage.PASSED && s != Stage.FAILED;
    }

    public boolean isPassed() {
        return stage == Stage.PASSED;
    }

    public boolean isLimbo() {
        return limboDetected;
    }

    public Stage stage() {
        return stage;
    }

    public String detectedSystem() {
        return detectedSystem;
    }

    public String limboLabel() {
        String sys = detectedSystem;
        return (sys != null ? sys : "AntiBot") + " Limbo";
    }

    public void hintSystem(String name) {
        if (name == null || name.isEmpty()) return;
        hinted = name;
        detectedSystem = name;
    }

    @Override
    public void onPhase(BotClient b, BotPhase from, BotPhase to) {
        if (b != bot) return;
        if (to == BotPhase.CONFIGURATION) {
            brandReceived = null;
            detectedSystem = hinted;
        } else if (to == BotPhase.PLAY) {
            restoreMovement();
            resetState();
        } else if (to == BotPhase.CLOSED) {
            resetAll();
        }
    }

    @Override
    public void onEvent(BotClient b, BotEvent event, String detail) {
        if (b != bot) return;
        switch (event) {
            case JOINED -> {
                if (verified) {
                    LOG.info("[Hontun] Antibot verifier skipped (already verified)");
                    break;
                }
                if (!looksLikeLimbo()) {
                    LOG.info("[Hontun] Antibot verifier skipped (not a limbo: maxP={}, view={}, sim={})",
                        loginMaxPlayers, loginChunkRadius, loginSimDistance);
                    break;
                }
                limboDetected = true;
                selfEntityId = b.entityId();
                stage = Stage.GRAVITY;
                gravityDeltaY = 0.0;
                gravityTicks = 0;
                gravityLanded = false;
                fall(b);
                LOG.info("[Hontun] Antibot verifier active, starting gravity check (maxP={}, view={}, sim={})",
                    loginMaxPlayers, loginChunkRadius, loginSimDistance);
            }
            case TELEPORTED -> {
                BotClient.Pose pose = poseOf(b);
                if (pose != null) startY = pose.y();
            }
            case BRAND -> {
                if (detail != null) brandReceived = detail.toLowerCase(java.util.Locale.ROOT);
                detectSystem();
            }
            case TRANSFER -> {
                detectSystem();
                stage = Stage.PASSED;
                verified = true;
                passedAt = System.currentTimeMillis();
                LOG.info("[Hontun] {} verification passed (transfer received)", limboLabel());
            }
            default -> {}
        }
    }

    @Override
    public void onPacket(BotClient b, BotPhase phase, Packet<?> packet) {
        if (b != bot || phase != BotPhase.PLAY) return;

        if (packet instanceof ClientboundLoginPacket login) {
            selfEntityId = login.playerId();
            loginMaxPlayers = login.maxPlayers();
            loginChunkRadius = login.chunkRadius();
            loginSimDistance = login.simulationDistance();
            return;
        }

        if (packet instanceof ClientboundSetHeldSlotPacket held) {
            if (isActive() || limboDetected || earlyProtocol()) {
                int slot = held.slot();
                if (slot >= 0 && slot <= 8) {
                    b.send(new ServerboundSetCarriedItemPacket(slot));
                    slotEchoed = true;
                    advanceProtocol();
                }
            }
            return;
        }

        BotCompat.SwingType swing = BotCompat.detectSwing(packet, selfEntityId);
        if (swing != null) {
            if (isActive() || limboDetected || earlyProtocol()) {
                Packet<?> echo = BotCompat.swingEcho(swing);
                if (echo != null) b.send(echo);
                if (swing == BotCompat.SwingType.OFF_HAND) {
                    offHandSwingEchoed = true;
                } else {
                    swingEchoed = true;
                }
                advanceProtocol();
            }
            return;
        }

        if (packet instanceof ClientboundAddEntityPacket add) {
            if (isActive()) {
                String typeKey = entityTypeKey(add.getType());
                if (isVehicleType(typeKey)) {
                    vehicleEntityId = add.getId();
                    vehicleType = typeKey;
                    vehicleX = add.getX();
                    vehicleY = add.getY();
                    vehicleZ = add.getZ();
                    vehicleDeltaY = 0.0;
                    vehicleTicks = 0;
                    if (stage == Stage.GRAVITY || stage == Stage.PROTOCOL) {
                        stage = Stage.VEHICLE;
                        detectSystem();
                    }
                }
            }
            return;
        }

        if (packet instanceof ClientboundSetPassengersPacket passengers) {
            if (isActive() && vehicleEntityId >= 0 && passengers.getVehicle() == vehicleEntityId) {
                for (int p : passengers.getPassengers()) {
                    if (p == selfEntityId) {
                        mounted = true;
                        return;
                    }
                }
                mounted = false;
            }
            return;
        }

        if (packet instanceof ClientboundRemoveEntitiesPacket remove) {
            if (vehicleEntityId >= 0) {
                for (int id : BotCompat.removedEntityIds(remove)) {
                    if (id == vehicleEntityId) {
                        vehicleEntityId = -1;
                        mounted = false;
                        vehicleTicks = 0;
                        break;
                    }
                }
            }
            return;
        }

        if (packet instanceof ClientboundMapItemDataPacket map) {
            if (isActive() || stage == Stage.GRAVITY || stage == Stage.PROTOCOL) {
                handleMap(map);
            }
        }
    }

    @Override
    public void onTick(BotClient b) {
        if (b != bot) return;
        tickCount++;
        if (tickCount > TIMEOUT_TICKS && isActive() && stage != Stage.CAPTCHA) {
            LOG.info("[Hontun] Antibot verifier gave up, nothing happened for {} s", TIMEOUT_TICKS / 20);
            restoreMovement();
            stage = Stage.IDLE;
            limboDetected = false;
            return;
        }

        Stage s = stage;

        if (s == Stage.GRAVITY) {
            gravityTicks++;
            if (gravityTicks >= GRAVITY_TICKS && !gravityLanded) {
                gravityLanded = true;
                if (protocolDone) {
                    advanceAfterGravity();
                } else {
                    stage = Stage.PROTOCOL;
                }
            }
        }

        if (s == Stage.VEHICLE && mounted && vehicleEntityId >= 0) {
            vehicleDeltaY = vehicleDeltaY - BOAT_GRAVITY;
            vehicleY += vehicleDeltaY;
            b.send(BotCompat.moveVehicle(vehicleX, vehicleY, vehicleZ, 0f, 0f));
            b.send(new ServerboundPaddleBoatPacket(false, false));
            vehicleTicks++;
            if (vehicleTicks >= VEHICLE_TICKS) {
                if (stage == Stage.VEHICLE) {
                    stage = Stage.PROTOCOL;
                }
            }
        }

        if (s == Stage.PASSED && passedAt > 0 && System.currentTimeMillis() - passedAt >= DETACH_DELAY_MS) {
            restoreMovement();
        }
    }

    private void advanceProtocol() {
        if (slotEchoed && (swingEchoed || !BotCompat.TELEPORT_CONFIRM_MOVES)) {
            protocolDone = true;
            if (stage == Stage.IDLE && !limboDetected && (swingEchoed || offHandSwingEchoed)) {
                lateActivate();
            }
            detectSystem();
            if (stage == Stage.PROTOCOL && gravityLanded) {
                advanceAfterGravity();
            }
        }
    }

    private void lateActivate() {
        BotClient b = bot;
        if (b == null || tickCount > TIMEOUT_TICKS) return;
        limboDetected = true;
        selfEntityId = b.entityId();
        gravityDeltaY = 0.0;
        gravityTicks = 0;
        gravityLanded = false;
        fall(b);
        stage = Stage.GRAVITY;
        LOG.info("[Hontun] Antibot verifier late-activated by protocol echo (maxP={}, view={}, sim={})",
            loginMaxPlayers, loginChunkRadius, loginSimDistance);
    }

    private void advanceAfterGravity() {
        if (vehicleEntityId >= 0) {
            stage = Stage.VEHICLE;
        } else {
            stage = Stage.PASSED;
            verified = true;
            passedAt = System.currentTimeMillis();
            LOG.info("[Hontun] Antibot gravity + protocol checks complete");
        }
    }

    private void handleMap(ClientboundMapItemDataPacket packet) {
        Optional<MapItemSavedData.MapPatch> cp = packet.colorPatch();
        if (cp.isEmpty()) return;
        MapItemSavedData.MapPatch patch = cp.get();
        if (patch.startX() != 0 || patch.startY() != 0 || patch.width() != 128 || patch.height() != 128) return;
        byte[] colors = patch.mapColors();
        if (colors == null || colors.length != 128 * 128) return;
        if (!CaptchaMap.plausibleCaptcha(colors)) return;
        if (mapSolving) return;
        mapSolving = true;
        byte[] snapshot = colors.clone();
        BotClient b = bot;
        if (b == null) {
            mapSolving = false;
            return;
        }
        stage = Stage.CAPTCHA;
        detectSystem();
        try {
            BotThreads.io().execute(() -> solveCaptcha(snapshot, b));
        } catch (RejectedExecutionException e) {
            mapSolving = false;
            LOG.warn("[Hontun] Antibot captcha solver rejected: {}", e.toString());
        }
    }

    private void solveCaptcha(byte[] colors, BotClient b) {
        CaptchaNet.Result result = null;
        try {
            CaptchaNet net = CaptchaModel.get();
            if (net != null) {
                byte[] gray = CaptchaMap.toGray(colors, net);
                result = net.recognizeGray(gray);
            }
        } catch (Throwable t) {
            LOG.warn("[Hontun] Antibot captcha recognition failed: {}", t.toString());
        }
        CaptchaNet.Result out = result;
        b.execute(() -> captchaResult(out));
    }

    private void captchaResult(CaptchaNet.Result result) {
        mapSolving = false;
        BotClient b = bot;
        if (b == null) return;
        if (result == null || result.text.isEmpty()) {
            LOG.warn("[Hontun] Antibot could not read captcha");
            return;
        }
        if (result.confidence < MAP_CONFIDENCE) {
            LOG.warn("[Hontun] Antibot captcha confidence too low: {}% for '{}'",
                Math.round(result.confidence * 100), result.text);
            return;
        }
        b.chat(result.text);
        LOG.info("[Hontun] Antibot captcha solved: '{}' ({}%)",
            result.text, Math.round(result.confidence * 100));
    }

    private boolean looksLikeLimbo() {
        return loginChunkRadius <= 2 && loginSimDistance <= 2;
    }

    private boolean earlyProtocol() {
        return stage == Stage.IDLE && selfEntityId >= 0 && loginMaxPlayers >= 0;
    }

    private void detectSystem() {
        if (detectedSystem != null) return;
        if (brandReceived != null && brandReceived.startsWith("veloflame")) {
            detectedSystem = "VeloFlame";
        } else if (offHandSwingEchoed) {
            detectedSystem = "NullCordX";
        } else if (slotEchoed || swingEchoed) {
            detectedSystem = "Sonar";
        } else if (mapSolving || stage == Stage.CAPTCHA) {
            detectedSystem = "FlameCord";
        }
    }

    private void resetState() {
        stage = Stage.IDLE;
        gravityDeltaY = 0.0;
        startY = 0.0;
        gravityTicks = 0;
        gravityLanded = false;
        vehicleEntityId = -1;
        mounted = false;
        vehicleDeltaY = 0.0;
        vehicleTicks = 0;
        mapSolving = false;
        tickCount = 0;
        passedAt = 0L;
        protocolDone = false;
        slotEchoed = false;
        swingEchoed = false;
        offHandSwingEchoed = false;
        vehicleType = null;
        loginMaxPlayers = -1;
        loginChunkRadius = -1;
        loginSimDistance = -1;
        limboDetected = false;
    }

    private void resetAll() {
        restoreMovement();
        resetState();
        brandReceived = null;
        detectedSystem = hinted;
        selfEntityId = -1;
        verified = false;
    }

    private void fall(BotClient b) {
        BotMovement current = b.movement();
        if (!(current instanceof GravityMovement)) previousMovement = current;
        b.movement(new GravityMovement());
    }

    private void restoreMovement() {
        BotClient b = bot;
        if (b == null) return;
        if (b.movement() instanceof GravityMovement) b.movement(previousMovement);
        previousMovement = null;
    }

    private static String entityTypeKey(EntityType<?> type) {
        try {
            return BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath();
        } catch (Throwable t) {
            return "";
        }
    }

    private static boolean isVehicleType(String key) {
        return key.endsWith("_boat") || key.endsWith("_raft")
            || key.equals("minecart") || key.endsWith("_minecart");
    }

    private BotClient.Pose poseOf(BotClient b) {
        try {
            BotMovement m = b.movement();
            if (m instanceof GravityMovement gm) return gm.lastPose;
        } catch (Throwable ignored) {
        }
        return null;
    }

    private final class GravityMovement implements BotMovement {
        private BotClient.Pose lastPose;
        private boolean falling;

        @Override
        public void teleported(BotClient bot, BotClient.Pose pose) {
            lastPose = pose;
            startY = pose.y();
            gravityDeltaY = 0.0;
            gravityTicks = 0;
            falling = true;
        }

        @Override
        public void tick(BotClient bot, BotClient.Pose pose) {
            lastPose = pose;
            if (!falling) return;

            gravityDeltaY = (gravityDeltaY - GRAVITY) * DRAG;
            double newY = pose.y() + gravityDeltaY;

            if (gravityTicks >= GRAVITY_TICKS) {
                pose.onGround(true);
                falling = false;
                gravityLanded = true;
                return;
            }

            if (newY < startY - 10 && Math.abs(gravityDeltaY) < 0.005) {
                pose.moveTo(pose.x(), newY, pose.z());
                pose.onGround(true);
                falling = false;
                gravityLanded = true;
                return;
            }

            pose.moveTo(pose.x(), newY, pose.z());
            pose.onGround(false);
        }
    }
}
