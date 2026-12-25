package cz.honzasik.hontun.bot.squad;

import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.meteor.MouseClickEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.function.IntConsumer;

final class SquadPicker {
    static final SquadPicker INSTANCE = new SquadPicker();

    private static final Color SIDE = new Color(80, 160, 255, 35);
    private static final Color LINE = new Color(80, 160, 255, 255);
    private static final int LEFT = 0;
    private static final int TIMEOUT = 600;

    private boolean subscribed;
    private IntConsumer action;
    private SquadBot aimed;
    private int ticks;

    private SquadPicker() {
    }

    boolean active() {
        return action != null;
    }

    boolean aiming() {
        return aimed != null;
    }

    int seconds() {
        return Math.max(0, (TIMEOUT - ticks + 19) / 20);
    }

    void start(IntConsumer action) {
        this.action = action;
        aimed = null;
        ticks = 0;
        if (!subscribed) {
            MeteorClient.EVENT_BUS.subscribe(this);
            subscribed = true;
        }
    }

    void stop() {
        action = null;
        aimed = null;
        if (subscribed) {
            MeteorClient.EVENT_BUS.unsubscribe(this);
            subscribed = false;
        }
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (action == null) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            stop();
            return;
        }
        if (++ticks > TIMEOUT) {
            stop();
            SquadEngine.say(Component.literal("Bot picking timed out"));
            return;
        }
        if ((ticks & 1) == 0) aimed = SquadEngine.INSTANCE.aimed();
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        SquadBot sb = aimed;
        if (action == null || sb == null) return;
        AbstractClientPlayer e = sb.entity;
        if (e == null || e.isRemoved()) return;
        Vec3 at = e.getPosition((float) event.tickDelta);
        AABB box = e.getBoundingBox().move(at.x - e.getX(), at.y - e.getY(), at.z - e.getZ()).inflate(0.05);
        event.renderer.box(box, SIDE, LINE, ShapeMode.Both, 0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onMouse(MouseClickEvent event) {
        if (action == null || event.action != KeyAction.Press || event.button() != LEFT) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.gui.screen() != null || mc.level == null || mc.player == null) return;
        SquadBot sb = SquadEngine.INSTANCE.aimed();
        if (sb == null) return;
        event.cancel();
        IntConsumer a = action;
        stop();
        a.accept(sb.id);
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        stop();
    }

    static Component hint() {
        return Component.literal("Pick a bot with a left-click.");
    }
}
