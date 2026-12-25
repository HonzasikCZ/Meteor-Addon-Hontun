package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.mixin.client.hud.HudTimersAccessor;
import cz.honzasik.hontun.serverlog.HopTracker;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.Hud;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.util.Util;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

public final class LowWarnings extends OverlayHud {
    private record Chip(ItemStack item, Identifier sprite, Component text, boolean bad) {}

    private static final String[] PICTURES = {"diamond_boots", null, "totem_of_undying"};

    public static final HudElementInfo<LowWarnings> INFO = new HudElementInfo<>(InfoBarHud.GROUP, "hontun-warnings", "Hontun Warnings",
            "Warns you when armor, a tool or an effect is about to run out and when you are down to your last totem.", LowWarnings::new);

    private static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET,
            EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND};
    private static final Set<String> MATERIALS = Set.of("wooden", "stone", "iron", "golden", "diamond", "netherite", "copper", "leather",
            "chainmail", "turtle");
    private static final int HEIGHT = 22;
    private static final int GAP = 6;
    private static final int INVENTORY_TICKS = 20;
    private static final int RESTING = 55;
    private static final int LIFTED = 75;

    private static List<Chip> chips = List.of();
    private static LocalPlayer seen;
    private static HopTracker.Hop hop;
    private static int totems;
    private static boolean lastTotem;

    private final Glide glide = new Glide(50.0);
    private List<Chip> drawn = List.of();
    private int[] widths = {};

    private LowWarnings() {
        super(INFO, XAnchor.Center, YAnchor.Bottom, 0);
    }

    static void tick(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null || mc.level == null || mc.gameMode == null) {
            clear();
            return;
        }
        if (p != seen) {
            if (hop != HopTracker.current()) clear();
            chips = List.of();
            EffectWatch.clear();
            hop = HopTracker.current();
            seen = p;
        }
        EffectWatch.tick(p);
        if (p.tickCount > INVENTORY_TICKS) totem(p);
        if (!mc.gameMode.canHurtPlayer() || p.isDeadOrDying()) {
            chips = List.of();
            return;
        }
        List<Chip> out = new ArrayList<>();
        for (EquipmentSlot slot : SLOTS) {
            ItemStack s = p.getItemBySlot(slot);
            if (s.isEmpty() || !s.isDamageableItem() || s.getMaxDamage() <= 0) continue;
            int left = s.getMaxDamage() - s.getDamageValue();
            if (left * 10L >= s.getMaxDamage()) continue;
            int percent = Math.max(left > 0 ? 1 : 0, left * 100 / s.getMaxDamage());
            out.add(new Chip(s, null, Paint.c(name(slot, s) + " " + percent + "%"), true));
        }
        for (MobEffectInstance e : p.getActiveEffects()) {
            if (!e.showIcon() || e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL || !EffectWatch.runningOut(e)) continue;
            int s = Mth.positiveCeilDiv(Math.max(0, e.getDuration()), 20);
            out.add(new Chip(null, Hud.getMobEffectSprite(e.getEffect()),
                    Paint.c(e.getEffect().value().getDisplayName().getString(48) + " 0:" + (s < 10 ? "0" : "") + s), false));
        }
        if (lastTotem) out.add(new Chip(new ItemStack(Items.TOTEM_OF_UNDYING), null, Paint.c("Last totem"), false));
        chips = out;
    }

    private static void clear() {
        chips = List.of();
        seen = null;
        totems = 0;
        lastTotem = false;
        EffectWatch.clear();
    }

    private static void totem(LocalPlayer p) {
        int n = p.containerMenu.getCarried().is(Items.TOTEM_OF_UNDYING) ? p.containerMenu.getCarried().getCount() : 0;
        for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
            ItemStack s = p.getInventory().getItem(i);
            if (s.is(Items.TOTEM_OF_UNDYING)) n += s.getCount();
        }
        if (n != 1) lastTotem = false;
        else if (totems > 1 && p.containerMenu == p.inventoryMenu) lastTotem = true;
        totems = n;
    }

    private static String name(EquipmentSlot slot, ItemStack s) {
        String path = BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        if (s.is(Items.ELYTRA)) return "Elytra";
        switch (slot) {
            case HEAD: return "Helmet";
            case CHEST: return "Chestplate";
            case LEGS: return "Leggings";
            case FEET: return "Boots";
            default: break;
        }
        int cut = path.indexOf('_');
        if (cut > 0 && MATERIALS.contains(path.substring(0, cut))) path = path.substring(cut + 1);
        StringBuilder out = new StringBuilder();
        for (String word : path.split("_")) {
            if (word.isEmpty()) continue;
            if (!out.isEmpty()) out.append(' ');
            out.append(HudText.cap(word));
        }
        return out.toString();
    }

    @Override
    protected boolean ready(Minecraft mc) {
        if (!sample && mc.gui.screen() != null && !(mc.gui.screen() instanceof ChatScreen)) return false;
        List<Chip> list = sample ? examples() : chips;
        if (list.isEmpty()) return false;
        widths = new int[list.size()];
        int total = -GAP, n = 0;
        for (Chip c : list) {
            int width = Paint.w(c.text()) + 32;
            if (n > 0 && total + GAP + width > sw - 16) break;
            widths[n++] = width;
            total += GAP + width;
        }
        drawn = list.subList(0, n);
        w = total;
        h = HEIGHT;
        return true;
    }

    @Override
    protected int top() {
        return sh - Math.round(glide.to(bottom(Minecraft.getInstance()))) - HEIGHT;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        int x = 0;
        for (int i = 0; i < drawn.size(); i++) {
            Chip c = drawn.get(i);
            HudSkin.bar(g, x, 0, widths[i], HEIGHT, HudSkin.state(false, !c.bad(), c.bad()));
            if (c.sprite() != null) g.blitSprite(RenderPipelines.GUI_TEXTURED, c.sprite(), x + 6, 3, 16, 16);
            else if (sample) item(g, PICTURES[i], x + 6, 3);
            else g.fakeItem(c.item(), x + 6, 3);
            Paint.text(g, c.text(), x + 25, 6, c.bad() ? Paint.red() : Paint.yellow());
            x += widths[i] + GAP;
        }
    }

    private static List<Chip> examples() {
        return List.of(new Chip(null, null, Paint.c("Boots 8%"), true),
                new Chip(null, Hud.getMobEffectSprite(MobEffects.SPEED), Paint.c("Speed 0:09"), false),
                new Chip(null, null, Paint.c("Last totem"), false));
    }

    private static int bottom(Minecraft mc) {
        LocalPlayer p = mc.player;
        if (p == null) return RESTING;
        float health = Math.max((float) p.getAttributeValue(Attributes.MAX_HEALTH), p.getHealth());
        int rows = Mth.ceil((health + p.getAbsorptionAmount()) / 20f), step = Math.max(10 - (rows - 2), 3);
        int left = 39 + (rows - 1) * step + (p.getArmorValue() > 0 ? 10 : 0);
        int right = 49 + (p.getAirSupply() < p.getMaxAirSupply() ? 10 : 0);
        if (p.getVehicle() instanceof LivingEntity v && v.showVehicleHealth()) {
            right = 39 + 10 * Math.max(1, Mth.ceil(Math.min(60f, v.getMaxHealth()) / 20f)) + (p.getAirSupply() < p.getMaxAirSupply() ? 10 : 0);
        }
        HudTimersAccessor hud = (HudTimersAccessor) mc.gui.hud;
        boolean busy = hud.hontun$overlayMessageTime() > 0 || hud.hontun$toolHighlightTimer() > 0;
        return Math.max(busy ? LIFTED : RESTING, Math.max(left, right) + 4);
    }
}
