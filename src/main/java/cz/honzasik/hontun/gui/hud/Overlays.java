package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.Hontun;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.render.Render2DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class Overlays {
    private static final String PLACED = "hontun-placed";
    private static final List<HudElementInfo<? extends OverlayHud>> ALL = List.of(JoinCard.INFO, Notices.INFO, LowWarnings.INFO,
            WorkRow.INFO, AimHint.INFO, BotCard.INFO);
    private static final Set<String> NAMES = new LinkedHashSet<>();
    private static final int TOP = 8;
    private static final int GAP = 6;
    private static final int EFFECT_ROW = 26;
    private static final int TOAST_ROW = 32;

    private static float columnY = TOP;
    private static boolean warningsFailed;
    private static boolean workFailed;

    private Overlays() {}

    public static void init() {
        for (HudElementInfo<?> info : ALL) Hud.get().register(info);
        MeteorClient.EVENT_BUS.subscribe(new Overlays());
        NoticeWatch.init();
    }

    public static void placeAll(Hud hud) {
        for (HudElementInfo<? extends OverlayHud> info : ALL) place(hud, info);
    }

    public static void write(CompoundTag tag) {
        tag.putString(PLACED, String.join(",", NAMES));
    }

    public static void read(Hud hud, CompoundTag tag) {
        NAMES.clear();
        for (String name : tag.getStringOr(PLACED, "").split(",")) if (!name.isBlank()) NAMES.add(name);
        for (HudElementInfo<? extends OverlayHud> info : ALL) if (!NAMES.contains(info.name)) place(hud, info);
    }

    private static <T extends OverlayHud> void place(Hud hud, HudElementInfo<T> info) {
        hud.add(info.new Preset(info, info.title, OverlayHud::automatic), 0, 0, XAnchor.Left, YAnchor.Top);
        NAMES.add(info.name);
    }

    static boolean on(HudElementInfo<?> info) {
        Hud hud = Hud.get();
        if (!hud.active) return false;
        for (HudElement e : hud) if (e.info == info && e.isActive()) return true;
        return false;
    }

    static OverlayHud placed(HudElementInfo<?> info) {
        for (HudElement e : Hud.get()) if (e.info == info && e instanceof OverlayHud o && o.auto() && o.showing()) return o;
        return null;
    }

    static float column() {
        return columnY;
    }

    static void reserve(float height) {
        columnY += height + GAP;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        if (!warningsFailed) {
            try {
                LowWarnings.tick(mc);
            } catch (Throwable t) {
                warningsFailed = true;
                Hontun.LOG.warn("[Hontun] The low warnings failed and were turned off until restart", t);
            }
        }
        if (!workFailed) {
            try {
                WorkRow.tick(mc);
            } catch (Throwable t) {
                workFailed = true;
                Hontun.LOG.warn("[Hontun] The work row failed and was turned off until restart", t);
            }
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onRender(Render2DEvent event) {
        Minecraft mc = Minecraft.getInstance();
        columnY = Math.max(TOP + effects(mc), toasts(mc));
    }

    private static int toasts(Minecraft mc) {
        int rows = mc.gui.toastManager().occupiedSlots.length();
        return rows == 0 ? 0 : rows * TOAST_ROW + GAP;
    }

    private static int effects(Minecraft mc) {
        if (mc.player == null) return 0;
        boolean good = false, bad = false;
        for (MobEffectInstance e : mc.player.getActiveEffects()) {
            if (!e.showIcon()) continue;
            if (e.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) bad = true;
            else good = true;
        }
        return bad ? 2 * EFFECT_ROW : good ? EFFECT_ROW : 0;
    }
}
