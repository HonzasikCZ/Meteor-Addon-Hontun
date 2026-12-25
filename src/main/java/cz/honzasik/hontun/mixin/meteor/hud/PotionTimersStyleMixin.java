package cz.honzasik.hontun.mixin.meteor.hud;

import cz.honzasik.hontun.gui.hud.EffectWatch;
import cz.honzasik.hontun.gui.hud.HudSkin;
import cz.honzasik.hontun.gui.hud.Restyle;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.utils.HontunTheme;
import it.unimi.dsi.fastutil.Pair;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.systems.hud.elements.PotionTimersHud;
import meteordevelopment.meteorclient.utils.misc.Names;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffectUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.List;

@Mixin(value = PotionTimersHud.class, remap = false)
public abstract class PotionTimersStyleMixin extends HudElement {
    @Shadow @Final private Setting<PotionTimersHud.ColorMode> colorMode;
    @Shadow @Final private Setting<SettingColor> flatColor;
    @Shadow @Final private Setting<Double> rainbowSpeed;
    @Shadow @Final private Setting<Double> rainbowSpread;
    @Shadow @Final private Setting<Double> rainbowSaturation;
    @Shadow @Final private Setting<Double> rainbowBrightness;
    @Shadow @Final private Setting<Boolean> shadow;
    @Shadow @Final private Setting<Integer> border;
    @Shadow @Final private Setting<Boolean> background;
    @Shadow @Final private List<Pair<MobEffectInstance, String>> texts;
    @Shadow private double rainbowHue;

    @Unique private final List<MobEffectInstance> hontun$effects = new ArrayList<>();
    @Unique private final List<String> hontun$names = new ArrayList<>();
    @Unique private final List<String> hontun$times = new ArrayList<>();
    @Unique private boolean hontun$styled;

    private PotionTimersStyleMixin(HudElementInfo<?> info) {
        super(info);
    }

    @Shadow
    private double getScale() {
        throw new AssertionError();
    }

    @Shadow
    private boolean hasNoVisibleEffects() {
        throw new AssertionError();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void hontun$measure(HudRenderer renderer, CallbackInfo ci) {
        hontun$effects.clear();
        hontun$names.clear();
        hontun$times.clear();
        hontun$styled = HontunTheme.restyleEnabled() && !background.get() && MeteorClient.mc.player != null && MeteorClient.mc.level != null
                && !hasNoVisibleEffects();
        if (!hontun$styled) return;
        double s = getScale();
        int u = Restyle.unit(2 * s);
        boolean sh = shadow.get();
        double width = 126 * u;
        float rate = MeteorClient.mc.level.tickRateManager().tickrate();
        for (Pair<MobEffectInstance, String> p : texts) {
            MobEffectInstance e = p.left();
            String name = Names.get(e.getEffect().value()) + Restyle.level(e.getAmplifier());
            String time = MobEffectUtil.formatDuration(e, 1f, rate).getString();
            hontun$effects.add(e);
            hontun$names.add(name);
            hontun$times.add(time);
            width = Math.max(width, renderer.textWidth(name, sh, s) + 10 * u + renderer.textWidth(time, sh, s));
        }
        setSize(Restyle.up(width, u) + 20 * u, (25 * hontun$effects.size() - 5) * u);
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void hontun$themedRender(HudRenderer r, CallbackInfo ci) {
        if (!hontun$styled || hontun$effects.isEmpty() || !HontunTheme.restyleEnabled()) return;
        ci.cancel();

        double s = getScale();
        int u = Restyle.unit(2 * s), edge = border.get(), px = x + edge, w = getWidth() - 2 * edge;
        boolean sh = shadow.get(), custom = hontun$customColor();
        boolean lit = Util.getMillis() / 400L % 2L == 0L;
        HontunShapes.Fill g = HudSkin.fill(r);
        rainbowHue = (rainbowHue + rainbowSpeed.get() * r.delta) % 1.0;
        double hue = rainbowHue;
        for (int i = 0; i < hontun$effects.size(); i++) {
            MobEffectInstance e = hontun$effects.get(i);
            int py = y + edge + 25 * i * u;
            boolean low = !e.isInfiniteDuration() && e.getDuration() < EffectWatch.LOW_TICKS;
            hue += rainbowSpread.get();
            HudSkin.bar(g, px, py, w, 20 * u, u, HudSkin.state(false, low, false));
            Restyle.text(r, hontun$names.get(i), px + 10 * u, py + 4 * u, custom ? hontun$color(hue) : Paint.text(), sh, s);
            String time = hontun$times.get(i);
            int tone = low ? Restyle.fade(Paint.yellow(), lit ? 1f : 0.35f) : Restyle.bright();
            Restyle.text(r, time, px + w - 10 * u - r.textWidth(time, sh, s), py + 4 * u, tone, sh, s);
            Restyle.progress(g, px + 10 * u, py + 15 * u, w - 20 * u, u, EffectWatch.left(e), low ? Paint.yellow() : Restyle.bright());
        }
    }

    @Unique
    private boolean hontun$customColor() {
        return colorMode.wasChanged();
    }

    @Unique
    private int hontun$color(double hue) {
        if (colorMode.get() == PotionTimersHud.ColorMode.Flat) return Restyle.rgba(flatColor.get());
        return 0xFF000000 | java.awt.Color.HSBtoRGB((float) hue, rainbowSaturation.get().floatValue(), rainbowBrightness.get().floatValue());
    }
}
