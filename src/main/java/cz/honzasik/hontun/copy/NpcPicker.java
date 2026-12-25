package cz.honzasik.hontun.copy;

import cz.honzasik.hontun.gui.hud.AimHint;
import com.mojang.blaze3d.platform.InputConstants;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.capture.Npc;
import cz.honzasik.hontun.copy.capture.NpcScanner;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.meteor.MouseClickEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

import java.util.List;

public final class NpcPicker {
    public static final NpcPicker INSTANCE = new NpcPicker();

    private static final Color SIDE = new Color(80, 160, 255, 35);
    private static final Color LINE = new Color(80, 160, 255, 255);

    private boolean subscribed;
    private boolean active;
    private List<Target> targets = List.of();
    private LivingEntity aimed;
    private int ticks;

    private NpcPicker() {}

    public boolean active() {
        return active;
    }

    public boolean aiming() {
        LivingEntity e = aimed;
        return e != null && !e.isRemoved();
    }

    public void start(List<Target> targets) {
        HologramPicker.INSTANCE.stop();
        if (!subscribed) {
            MeteorClient.EVENT_BUS.subscribe(this);
            subscribed = true;
        }
        this.targets = List.copyOf(targets);
        this.active = true;
        this.aimed = null;
    }

    public void stop() {
        active = false;
        aimed = null;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            stop();
            return;
        }
        if (ticks++ % 4 != 0) return;
        aimed = NpcScanner.aimed(1.0f);
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        LivingEntity e = aimed;
        if (!active || e == null || e.isRemoved()) return;
        event.renderer.box(NpcScanner.box(e, event.tickDelta), SIDE, LINE, ShapeMode.Both, 0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onMouse(MouseClickEvent event) {
        if (!active || event.action != KeyAction.Press || event.button() != InputConstants.MOUSE_BUTTON_LEFT) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || mc.level == null || mc.player == null) return;
        LivingEntity found = NpcScanner.aimed(1.0f);
        if (found == null) return;
        event.cancel();
        aimed = found;
        Npc npc;
        try {
            npc = NpcScanner.capture(found);
        } catch (RuntimeException e) {
            Hontun.LOG.warn("[Hontun] Could not read the NPC {}: {}", found.getUUID(), e.toString());
            npc = null;
        }
        Copier.Report report = Copier.npc(npc, targets);
        if (report.wrote()) AimHint.done("Copied", npc == null || npc.name() == null || npc.name().isBlank() ? "" : ", " + brief(npc.name().plain()));
        else AimHint.failed("Nothing was copied");
        if (report.error() != null) {
            ChatUtils.errorPrefix("Copy", report.error());
            return;
        }
        ChatUtils.sendMsg(0, "Copy", ChatFormatting.LIGHT_PURPLE, Copier.describe(report.wrote() ? "NPC copied" : "Nothing was copied", report));
    }

    private static String brief(String name) {
        String s = name.strip();
        return s.length() > 24 ? s.substring(0, 23) + "…" : s;
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        if (!active) return;
        stop();
    }

    public static Component hint() {
        return Component.literal("NPC copy mode is on, .copy npc off stops it.");
    }
}
