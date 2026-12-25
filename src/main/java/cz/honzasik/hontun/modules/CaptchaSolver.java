package cz.honzasik.hontun.modules;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.captcha.CaptchaMap;
import cz.honzasik.hontun.captcha.CaptchaModel;
import cz.honzasik.hontun.captcha.CaptchaNet;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.EnumSetting;
import meteordevelopment.meteorclient.settings.KeybindSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.misc.Keybind;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

import java.util.Optional;
import java.util.concurrent.CompletableFuture;

public class CaptchaSolver extends Module {
    public enum Mode { Send, Suggest }

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Mode> mode = sgGeneral.add(new EnumSetting.Builder<Mode>()
        .name("mode")
        .description("Send = type the solved code into chat automatically when confident. Suggest = only show the guess and you type it.")
        .defaultValue(Mode.Send)
        .build());

    private final Setting<Double> minConfidence = sgGeneral.add(new DoubleSetting.Builder()
        .name("min-confidence")
        .description("Only send automatically when the model is at least this sure of the whole code.")
        .defaultValue(0.8)
        .min(0).max(1)
        .sliderRange(0, 1)
        .visible(() -> mode.get() == Mode.Send)
        .build());

    private final Setting<Keybind> solveKey = sgGeneral.add(new KeybindSetting.Builder()
        .name("solve-key")
        .description("Read the last map on demand, ignoring every gate and the cooldown.")
        .defaultValue(Keybind.fromKey(-1))
        .build());

    private record Shot(byte[] colors, MapId id) {}

    private static final int WAIT_TICKS = 40;

    private volatile Shot lastMap;
    private volatile boolean dirty;
    private int waitTicks;
    private boolean prevPressed;
    private boolean reading;
    private String lastSent;
    private long lastSendAt;

    public CaptchaSolver() {
        super(Hontun.CATEGORY, "captcha-solver", "Reads the captcha off a map and types it for you.");
        runInMainMenu = true;
    }

    @Override
    public void onActivate() {
        lastMap = null;
        dirty = false;
        waitTicks = 0;
        lastSent = null;
        prevPressed = false;
        CaptchaModel.get();
    }

    @EventHandler
    private void onReceive(PacketEvent.Receive event) {
        if (!(event.packet instanceof ClientboundMapItemDataPacket p)) return;
        Optional<MapItemSavedData.MapPatch> cp = p.colorPatch();
        if (cp.isEmpty()) return;
        MapItemSavedData.MapPatch patch = cp.get();
        if (patch.startX() != 0 || patch.startY() != 0 || patch.width() != 128 || patch.height() != 128) return;
        byte[] colors = patch.mapColors();
        if (colors == null || colors.length != 128 * 128) return;
        lastMap = new Shot(colors.clone(), p.mapId());
        dirty = true;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        boolean pressed;
        try {
            pressed = solveKey.get().isSet() && solveKey.get().isPressed();
        } catch (ArrayIndexOutOfBoundsException e) {
            pressed = false;
        }
        boolean force = pressed && !prevPressed;
        prevPressed = pressed;

        if (dirty) {
            dirty = false;
            waitTicks = WAIT_TICKS;
        }
        Shot shot = lastMap;
        if (shot == null || waitTicks <= 0 && !force) return;
        if (waitTicks > 0) waitTicks--;

        CaptchaNet net = CaptchaModel.get();
        if (net == null) {
            if (force) warning("Captcha model is not loaded.");
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.connection == null) return;

        if (!force && !heldInHand(mc, shot.id()) || reading) return;
        waitTicks = 0;
        if (!force && !CaptchaMap.plausibleCaptcha(shot.colors())) return;

        reading = true;
        ClientPacketListener connection = mc.player.connection;
        CompletableFuture.supplyAsync(() -> net.recognizeGray(CaptchaMap.toGray(shot.colors(), net)))
            .whenComplete((r, failed) -> mc.execute(() -> {
                reading = false;
                if (failed != null) Hontun.LOG.warn("[Hontun] captcha could not be read", failed);
                else if (isActive() && mc.player != null && mc.player.connection == connection) solved(mc, r, force);
            }));
    }

    private void solved(Minecraft mc, CaptchaNet.Result r, boolean force) {
        if (r.text.isEmpty()) {
            if (force) warning("Could not read a code on the map.");
            return;
        }
        int pct = Math.round(r.confidence * 100);

        if (mode.get() == Mode.Send && (force || r.confidence >= minConfidence.get())) {
            long now = System.currentTimeMillis();
            if (!force && r.text.equals(lastSent) && now - lastSendAt < 5000) return;
            lastSent = r.text;
            lastSendAt = now;
            mc.player.connection.sendChat(r.text);
            Hontun.LOG.info("[Hontun] captcha solved: {} ({}%)", r.text, pct);
            info("Solved captcha: (highlight)%s(default) (%d%%).", r.text, pct);
        } else {
            info("Captcha guess: (highlight)%s(default) (%d%%) - type it if it is right.", r.text, pct);
        }
    }

    private static boolean heldInHand(Minecraft mc, MapId id) {
        if (id == null || mc.player == null) return false;
        return id.equals(mc.player.getMainHandItem().get(DataComponents.MAP_ID))
            || id.equals(mc.player.getOffhandItem().get(DataComponents.MAP_ID));
    }
}
