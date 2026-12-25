package cz.honzasik.hontun.mixin.meteor.hud;

import cz.honzasik.hontun.gui.hud.HudSkin;
import cz.honzasik.hontun.gui.hud.Restyle;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.utils.HontunTheme;
import meteordevelopment.meteorclient.settings.Setting;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.systems.hud.elements.ArmorHud;
import meteordevelopment.meteorclient.utils.render.color.SettingColor;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = ArmorHud.class, remap = false)
public abstract class ArmorStyleMixin extends HudElement {
    @Shadow @Final private Setting<ArmorHud.Orientation> orientation;
    @Shadow @Final private Setting<Boolean> flipOrder;
    @Shadow @Final private Setting<ArmorHud.Durability> durability;
    @Shadow @Final private Setting<SettingColor> durabilityColor;
    @Shadow @Final private Setting<Boolean> durabilityShadow;
    @Shadow @Final private Setting<Boolean> background;

    @Unique private static final EquipmentSlot[] HONTUN$SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    @Unique private boolean hontun$sized;

    private ArmorStyleMixin(HudElementInfo<?> info) {
        super(info);
    }

    @Shadow
    private void calculateSize() {
        throw new AssertionError();
    }

    @Shadow
    private ItemStack getItem(EquipmentSlot slot) {
        throw new AssertionError();
    }

    @Shadow
    private float getScale() {
        throw new AssertionError();
    }

    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void hontun$themedRender(HudRenderer r, CallbackInfo ci) {
        if (!HontunTheme.restyleEnabled() || background.get()) {
            if (hontun$sized) calculateSize();
            hontun$sized = false;
            return;
        }
        ci.cancel();

        ArmorHud.Durability mode = durability.get();
        boolean vertical = orientation.get() == ArmorHud.Orientation.Vertical;
        int u = Restyle.unit(getScale());
        int cell = mode == ArmorHud.Durability.None ? 18 : mode == ArmorHud.Durability.Total ? 44 : 36;
        int w = (vertical ? 12 + cell : 10 + 4 * cell) * u, h = (vertical ? 82 : 27) * u;
        if (!hontun$sized || getWidth() != w || getHeight() != h) setSize(w, h);
        hontun$sized = true;

        ItemStack[] armor = new ItemStack[4];
        boolean any = false;
        for (int i = 0; i < 4; i++) {
            armor[i] = getItem(HONTUN$SLOTS[flipOrder.get() ? i : 3 - i]);
            any |= !armor[i].isEmpty();
        }
        if (!any) return;

        HudSkin.bar(HudSkin.fill(r), x, y, w, h, u, HudSkin.NONE);
        int left = x, top = y;
        double scale = u / 2.0;
        for (int i = 0; i < 4; i++) {
            ItemStack stack = armor[i];
            if (mode == ArmorHud.Durability.None || !stack.isDamageableItem() || stack.getMaxDamage() <= 0) continue;
            int max = stack.getMaxDamage(), rest = Math.max(0, max - stack.getDamageValue());
            float part = rest / (float) max;
            String text = Integer.toString(mode == ArmorHud.Durability.Total ? rest : Math.round(part * 100f));
            int color = Restyle.changed(durabilityColor) ? Restyle.rgba(durabilityColor.get())
                    : part < 0.1f ? Paint.red() : part < 0.5f ? Paint.yellow() : Paint.green();
            Restyle.text(r, text, hontun$x(left, i, cell, u, vertical) + 17 * u, hontun$y(top, i, u, vertical) + 4 * u, color, durabilityShadow.get(), scale);
        }
        r.post(() -> {
            for (int i = 0; i < 4; i++) {
                if (!armor[i].isEmpty()) r.item(armor[i], hontun$x(left, i, cell, u, vertical), hontun$y(top, i, u, vertical), u, false);
            }
        });
    }

    @Unique
    private static int hontun$x(int x, int i, int cell, int u, boolean vertical) {
        return x + (vertical ? 8 : 8 + i * cell) * u;
    }

    @Unique
    private static int hontun$y(int y, int i, int u, boolean vertical) {
        return y + (vertical ? 4 + i * 18 : 5) * u;
    }
}
