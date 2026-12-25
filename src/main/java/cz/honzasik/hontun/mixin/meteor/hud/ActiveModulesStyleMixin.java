package cz.honzasik.hontun.mixin.meteor.hud;

import cz.honzasik.hontun.gui.hud.HudSkin;
import cz.honzasik.hontun.gui.hud.HudText;
import cz.honzasik.hontun.gui.hud.Restyle;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.utils.HontunTheme;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.hud.Alignment;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.systems.hud.elements.ActiveModulesHud;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.util.Util;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

@Mixin(value = ActiveModulesHud.class, remap = false)
public abstract class ActiveModulesStyleMixin extends HudElement {
    @Shadow @Final private Setting<Boolean> activeInfo;
    @Shadow @Final private Setting<Boolean> showKeybind;
    @Shadow @Final private Setting<Boolean> shadow;
    @Shadow @Final private Setting<Boolean> outlines;
    @Shadow @Final private Setting<Alignment> alignment;
    @Shadow @Final private Setting<ActiveModulesHud.ColorMode> colorMode;
    @Shadow @Final private Setting<SettingColor> flatColor;
    @Shadow @Final private Setting<Double> rainbowSpeed;
    @Shadow @Final private Setting<Double> rainbowSpread;
    @Shadow @Final private Setting<Double> rainbowSaturation;
    @Shadow @Final private Setting<Double> rainbowBrightness;
    @Shadow @Final private Setting<SettingColor> moduleInfoColor;
    @Shadow @Final private Setting<Boolean> background;
    @Shadow @Final private List<Module> modules;
    @Shadow private double rainbowHue1;

    @Unique private static final long HONTUN$FRESH_MS = 1_500L;
    @Unique private static final long HONTUN$IN_MS = 220L;
    @Unique private static final long HONTUN$OUT_MS = 400L;
    @Unique private Map<Module, Long> hontun$since;
    @Unique private final List<String> hontun$extras = new ArrayList<>();
    @Unique private boolean hontun$styled;

    private ActiveModulesStyleMixin(HudElementInfo<?> info) {
        super(info);
    }

    @Shadow
    private double getScale() {
        throw new AssertionError();
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void hontun$measure(HudRenderer renderer, CallbackInfo ci) {
        hontun$track();
        hontun$styled = HontunTheme.restyleEnabled() && !background.get() && !outlines.get() && !modules.isEmpty();
        if (!hontun$styled) return;
        double s = getScale();
        int u = Restyle.unit(2 * s);
        boolean sh = shadow.get();
        double width = 0;
        hontun$extras.clear();
        for (Module m : modules) {
            String extra = hontun$extra(m);
            hontun$extras.add(extra);
            width = Math.max(width, renderer.textWidth(m.title, sh, s) + (extra.isEmpty() ? 0 : 8 * u + renderer.textWidth(extra, sh, s)));
        }
        setSize(Restyle.up(width, u) + 16 * u, Restyle.up(modules.size() * hontun$row(renderer, s, u), u) + 9 * u);
    }

    @Unique
    private double hontun$row(HudRenderer r, double scale, int u) {
        return Math.round(r.textHeight(false, scale)) + 4 * u;
    }

    @Unique
    private String hontun$extra(Module m) {
        String key = showKeybind.get() && m.keybind.isSet() ? m.keybind.toString() : "";
        String info = activeInfo.get() ? m.getInfoString() : null;
        if (info == null || info.isEmpty()) return key;
        return key.isEmpty() ? info : key + "  " + info;
    }

    @Unique
    private void hontun$track() {
        boolean first = hontun$since == null;
        if (first) hontun$since = new IdentityHashMap<>();
        else hontun$since.keySet().removeIf(m -> !modules.contains(m));
        long now = Util.getMillis();
        for (Module m : modules) hontun$since.putIfAbsent(m, first ? now - HONTUN$FRESH_MS : now);
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void hontun$themedRender(HudRenderer r, CallbackInfo ci) {
        if (!hontun$styled || modules.isEmpty() || hontun$extras.size() != modules.size() || !HontunTheme.restyleEnabled()) return;
        ci.cancel();

        double s = getScale();
        int u = Restyle.unit(2 * s), w = getWidth(), h = getHeight();
        boolean sh = shadow.get();
        double row = hontun$row(r, s, u), side = box.alignX(2, 0, alignment.get());
        boolean right = side > 1.5, center = !right && side > 0.5;
        boolean custom = hontun$customColor();
        int info = Restyle.changed(moduleInfoColor) ? Restyle.rgba(moduleInfoColor.get()) : Paint.dim();
        HontunShapes.Fill g = HudSkin.fill(r);
        HudSkin.bar(g, x, y, w, h, u, HudSkin.NONE);

        rainbowHue1 = (rainbowHue1 + rainbowSpeed.get() * r.delta) % 1.0;
        double hue = rainbowHue1;
        long now = Util.getMillis();
        for (int i = 0; i < modules.size(); i++) {
            Module m = modules.get(i);
            String extra = hontun$extras.get(i);
            hue += rainbowSpread.get();
            long age = now - hontun$since.getOrDefault(m, 0L);
            boolean fresh = age < HONTUN$FRESH_MS;
            float in = fresh ? HudText.ease(age / (float) HONTUN$IN_MS) : 1f;
            float glow = fresh ? Math.min(1f, (HONTUN$FRESH_MS - age) / (float) HONTUN$OUT_MS) * in : 0f;
            int top = (int) Math.round(y + 3 * u + i * row), bottom = (int) Math.round(y + 3 * u + (i + 1) * row);
            if (glow > 0f) {
                int len = Math.round((w - 4 * u) * in), from = right ? x + w - 2 * u - len : x + 2 * u;
                g.fill(from, top, from + len, bottom, HontunTheme.argb(Math.round(0x60 * glow), HudSkin.fill()));
                int bar = right ? x + w - 4 * u : x + 2 * u;
                g.fill(bar, top, bar + 2 * u, bottom, HontunTheme.argb(Math.round(0xFF * glow), Restyle.bright()));
            }
            double tw = r.textWidth(m.title, sh, s), ew = extra.isEmpty() ? 0 : r.textWidth(extra, sh, s);
            double shift = (1f - in) * 12 * u, ty = top + 2 * u, tx, ex;
            if (right) {
                tx = x + w - 8 * u - tw + shift;
                ex = x + 8 * u;
            } else if (center) {
                tx = x + (w - tw - (ew > 0 ? ew + 8 * u : 0)) / 2.0;
                ex = tx + tw + 8 * u;
            } else {
                tx = x + 8 * u - shift;
                ex = x + w - 8 * u - ew;
            }
            int color = custom ? hontun$color(m, hue) : glow > 0.5f ? Restyle.bright() : Paint.text();
            Restyle.text(r, m.title, tx, ty, Restyle.fade(color, in), sh, s);
            if (ew > 0) Restyle.text(r, extra, ex, ty, Restyle.fade(info, in), sh, s);
        }
    }

    @Unique
    private boolean hontun$customColor() {
        return colorMode.wasChanged() || rainbowSpeed.wasChanged() || rainbowSpread.wasChanged()
                || rainbowSaturation.wasChanged() || rainbowBrightness.wasChanged();
    }

    @Unique
    private int hontun$color(Module m, double hue) {
        ActiveModulesHud.ColorMode mode = colorMode.get();
        if (mode == ActiveModulesHud.ColorMode.Flat) return Restyle.rgba(flatColor.get());
        if (mode == ActiveModulesHud.ColorMode.Random) return Restyle.rgba(m.color);
        return 0xFF000000 | java.awt.Color.HSBtoRGB((float) hue, rainbowSaturation.get().floatValue(), rainbowBrightness.get().floatValue());
    }
}
