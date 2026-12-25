package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.bot.squad.Squad;
import cz.honzasik.hontun.copy.HologramPicker;
import cz.honzasik.hontun.copy.NpcPicker;
import cz.honzasik.hontun.gui.hud.HudText.Part;
import cz.honzasik.hontun.gui.screen.server.Paint;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Util;

import java.util.ArrayList;
import java.util.List;

public final class AimHint extends OverlayHud {
    public static final HudElementInfo<AimHint> INFO = new HudElementInfo<>(InfoBarHud.GROUP, "hontun-aim-hint", "Hontun Aim Hint",
            "Tells you at the crosshair what a click copies or picks.", AimHint::new);

    private static final int BELOW = 30;
    private static final int NEAR = 12;
    private static final int HEIGHT = 20;
    private static final int STEP = 26;
    private static final long DONE_MS = 2_500L;

    private static String doneWord = "", doneRest = "";
    private static boolean doneGood;
    private static long doneAt;

    private List<Part> hint;
    private List<Part> done;

    private AimHint() {
        super(INFO, XAnchor.Center, YAnchor.Center, 0);
    }

    public static void done(String word, String rest) {
        result(word, rest, true);
    }

    public static void failed(String text) {
        result(text, "", false);
    }

    private static void result(String word, String rest, boolean good) {
        doneWord = word;
        doneRest = rest;
        doneGood = good;
        doneAt = Util.getMillis();
    }

    @Override
    protected boolean ready(Minecraft mc) {
        done = null;
        if (sample) {
            hint = line(true, "copy this hologram", "");
        } else {
            if (mc.gui.screen() != null) return false;
            if (doneAt != 0L && Util.getMillis() - doneAt > DONE_MS) doneAt = 0L;
            if (doneAt != 0L) done = List.of(Part.of(doneWord, doneGood ? Paint.green() : Paint.red()), Part.of(doneRest, Paint.sub()));
            hint = done != null && small() ? null : hint();
            if (hint == null && done == null) return false;
        }
        w = Math.max(hint == null ? 0 : width(hint), done == null ? 0 : HudText.width(done) + 22);
        h = HEIGHT;
        return true;
    }

    @Override
    protected int top() {
        return sh / 2 + Math.max(NEAR, Math.min(BELOW, sh / 2 - 120));
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        if (hint != null) {
            int bar = width(hint), x = align(bar), room = Paint.iconRoom(icon(), 13);
            HudSkin.bar(g, x, 0, bar, HEIGHT, HudSkin.NONE);
            Paint.icon(g, icon(), x + 10, 6, Paint.acc());
            HudText.draw(g, hint, x + 10 + room, 5, bar);
        }
        if (done == null) return;
        int bar = HudText.width(done) + 22, x = align(bar), y = small() ? 0 : upwards() ? -STEP : STEP;
        HudSkin.bar(g, x, y, bar, HEIGHT, HudSkin.state(doneGood, false, !doneGood));
        HudText.draw(g, done, x + 11, y + 5, bar);
    }

    private boolean small() {
        return sh < 300;
    }

    private static int icon() {
        return Squad.picking() ? Paint.BOT : Paint.COPY;
    }

    private static int width(List<Part> hint) {
        return HudText.width(hint) + 21 + Paint.iconRoom(icon(), 13);
    }

    private static List<Part> hint() {
        if (Squad.picking()) {
            List<Part> out = new ArrayList<>(line(Squad.pickAimed(), "pick this bot", "Aim at a bot to pick it"));
            out.add(Part.of("   " + Squad.pickSeconds() + " s", Paint.dim()));
            return out;
        }
        if (HologramPicker.INSTANCE.active()) return line(HologramPicker.INSTANCE.aiming(), "copy this hologram", "Aim at a hologram to copy it");
        if (NpcPicker.INSTANCE.active()) return line(NpcPicker.INSTANCE.aiming(), "copy this NPC", "Aim at an NPC to copy it");
        return null;
    }

    private static List<Part> line(boolean aimed, String click, String aim) {
        if (!aimed) return List.of(Part.of(aim, Paint.sub()));
        return List.of(Part.of("Left-click", Paint.acc()), Part.of(" to " + click, Paint.text()));
    }
}
