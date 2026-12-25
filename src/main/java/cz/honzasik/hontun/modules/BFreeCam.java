package cz.honzasik.hontun.modules;

import cz.honzasik.hontun.Hontun;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.settings.BoolSetting;
import meteordevelopment.meteorclient.settings.DoubleSetting;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.settings.SettingGroup;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.render.Freecam;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;

import java.lang.reflect.Field;

public class BFreeCam extends Module {
    private static final Field FLY_SPEED = flySpeedField();

    private final SettingGroup sgGeneral = settings.getDefaultGroup();

    private final Setting<Boolean> overrideSpeed = sgGeneral.add(new BoolSetting.Builder()
        .name("override-speed")
        .description("Use Hontun's fly speed below instead of Meteor Freecam's own speed while BFreeCam is on.")
        .defaultValue(false)
        .build());

    private final Setting<Double> speed = sgGeneral.add(new DoubleSetting.Builder()
        .name("speed")
        .description("Fly speed while BFreeCam is on. Only used when Override speed is on.")
        .defaultValue(1.0)
        .min(0.1).max(10.0)
        .sliderRange(0.1, 5.0)
        .visible(overrideSpeed::get)
        .build());

    private final Setting<Double> sprintSpeed = sgGeneral.add(new DoubleSetting.Builder()
        .name("sprint-speed")
        .description("Extra fly-speed multiplier while holding the sprint key.")
        .defaultValue(2.0)
        .min(1.0).max(10.0)
        .sliderRange(1.0, 5.0)
        .visible(overrideSpeed::get)
        .build());

    private Double appliedSpeed;
    private Float savedYaw;
    private Float savedPitch;

    public BFreeCam() {
        super(Hontun.CATEGORY, "BFreeCam", "Freecam for servers with anti-freecam. Your real player turns with the camera.");
    }

    @Override
    public void onActivate() {
        appliedSpeed = null;
        savedYaw = null;
        savedPitch = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null) {
            savedYaw = mc.player.getYRot();
            savedPitch = mc.player.getXRot();
        }
        Freecam fc = freecam();
        if (fc != null && !fc.isActive()) fc.toggle();
    }

    @Override
    public void onDeactivate() {
        Freecam fc = freecam();
        if (fc != null && fc.isActive()) fc.toggle();
        appliedSpeed = null;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player != null && savedYaw != null) {
            mc.player.setYRot(savedYaw);
            mc.player.setXRot(savedPitch);
            mc.player.setYHeadRot(savedYaw);
        }
        savedYaw = null;
        savedPitch = null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        Freecam fc = freecam();
        if (fc == null) return;
        if (!fc.isActive()) {
            toggle();
            return;
        }
        syncSpeed(fc);
    }

    @EventHandler
    private void onLookSync(TickEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        Freecam fc = freecam();
        if (fc == null || !fc.isActive()) return;
        mc.player.setYRot(fc.yaw);
        mc.player.setXRot(fc.pitch);
        mc.player.setYHeadRot(fc.yaw);
    }

    private static Freecam freecam() {
        Modules modules = Modules.get();
        return modules == null ? null : (Freecam) modules.get(Freecam.class);
    }

    private void syncSpeed(Freecam fc) {
        if (!overrideSpeed.get()) {
            if (appliedSpeed == null) return;
            appliedSpeed = null;
            Setting<?> own = fc.settings.get("speed");
            if (own != null && own.get() instanceof Number value) applySpeed(fc, value.doubleValue());
            return;
        }
        double wanted = Minecraft.getInstance().options.keySprint.isDown() ? speed.get() * sprintSpeed.get() : speed.get();
        if (appliedSpeed != null && appliedSpeed == wanted) return;
        appliedSpeed = wanted;
        applySpeed(fc, wanted);
    }

    private static void applySpeed(Freecam fc, double value) {
        if (FLY_SPEED == null) return;
        try {
            FLY_SPEED.setDouble(fc, value);
        } catch (IllegalAccessException e) {
            Hontun.LOG.warn("[Hontun] could not change the freecam speed: {}", e.toString());
        }
    }

    private static Field flySpeedField() {
        try {
            Field field = Freecam.class.getDeclaredField("speedValue");
            field.setAccessible(true);
            return field;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Hontun.LOG.warn("[Hontun] freecam speed override is unavailable: {}", e.toString());
            return null;
        }
    }
}
