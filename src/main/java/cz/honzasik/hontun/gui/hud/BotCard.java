package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.bot.squad.Squad;
import cz.honzasik.hontun.gui.hud.HudText.Part;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import cz.honzasik.hontun.utils.HontunTheme;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

import java.util.List;

public final class BotCard extends OverlayHud {
    public static final HudElementInfo<BotCard> INFO = new HudElementInfo<>(InfoBarHud.GROUP, "hontun-bot-card", "Hontun Bot Card",
            "Shows the health, food and hotbar of the bot you look at.", BotCard::new);

    static final Identifier HEART = Identifier.withDefaultNamespace("hud/heart/full");
    static final Identifier HEART_BACK = Identifier.withDefaultNamespace("hud/heart/container");
    static final Identifier FOOD = Identifier.withDefaultNamespace("hud/food_full");
    static final Identifier FOOD_BACK = Identifier.withDefaultNamespace("hud/food_empty");

    private static final String[] PICTURES = {"diamond_sword", "cooked_beef", "ender_pearl"};
    private static final int SLOT = 18;
    private static final int PAD = 10;
    private static final int WIDTH = 9 * SLOT + 2 * PAD;
    private static final int HEIGHT = 66;
    private static final int BELOW = 34;
    private static final int NEAR = 10;
    private static final int HOTBAR = 58;
    private static final int HINT = 26;
    private static final long REST_MS = 180L;
    private static final long KEEP_MS = 250L;

    private static int aimed;
    private static long since;
    private static long seen;

    private Squad.Card card;

    private BotCard() {
        super(INFO, XAnchor.Center, YAnchor.Center, 0);
    }

    @Override
    protected boolean ready(Minecraft mc) {
        w = WIDTH;
        h = HEIGHT;
        card = sample ? example() : looked(mc);
        return card != null;
    }

    private static Squad.Card looked(Minecraft mc) {
        if (mc.gui.screen() != null) {
            aimed = 0;
            return null;
        }
        int id = Squad.aimed();
        long now = Util.getMillis();
        if (id > 0) {
            if (id != aimed && (aimed == 0 || now - since < REST_MS)) since = now;
            aimed = id;
            seen = now;
        } else if (now - seen > KEEP_MS) {
            aimed = 0;
        }
        if (aimed == 0 || now - since < REST_MS) return null;
        Squad.Card c = Squad.card(aimed);
        if (c == null) aimed = 0;
        return c;
    }

    private static Squad.Card example() {
        return new Squad.Card(1, "Bot_One", "", true, false, 16f, 20f, 18, "Overworld", 12.0, List.of(), 0);
    }

    @Override
    protected int top() {
        OverlayHud hint = Overlays.placed(AimHint.INFO), low = Overlays.placed(LowWarnings.INFO);
        int from = hint == null ? sh / 2 + NEAR : hint.lower() + 4;
        int to = (low == null ? sh - HOTBAR : low.upper() - 4) - HEIGHT;
        if (from > to) return Math.max(4, sh / 2 - NEAR - HEIGHT);
        return Math.max(from, Math.min(sh / 2 + BELOW + (hint == null ? 0 : HINT), to));
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        paint(g, card, 0, 0);
        if (!sample) return;
        for (int i = 0; i < PICTURES.length; i++) item(g, PICTURES[i], PAD + i * SLOT + 1, HEIGHT - PAD - SLOT + 3);
    }

    public static void hover(GuiGraphicsExtractor g, int id, int mx, int my, int right, int bottom) {
        Squad.Card c = Squad.card(id);
        if (c == null) return;
        int x = mx + 12, y = my + 12;
        if (x + WIDTH > right) x = right - WIDTH;
        if (y + HEIGHT > bottom) y = my - 8 - HEIGHT;
        x = Math.max(4, x);
        y = Math.max(4, y);
        g.nextStratum();
        int solid = Paint.vanilla() ? 0xE0100010 : HontunTheme.argb(0xE8, HontunTheme.crust());
        g.fill(x + 7, y + 1, x + WIDTH - 7, y + HEIGHT - 1, solid);
        g.fill(x + 1, y + 7, x + 7, y + HEIGHT - 7, solid);
        g.fill(x + WIDTH - 7, y + 7, x + WIDTH - 1, y + HEIGHT - 7, solid);
        paint(g, c, x, y);
    }

    private static void paint(GuiGraphicsExtractor g, Squad.Card c, int x, int y) {
        HudSkin.card(g, x, y, WIDTH, HEIGHT);
        int in = WIDTH - 2 * PAD, tx = x + PAD;
        Component world = Paint.clip(Paint.c(c.world()), in / 2);
        int ww = Paint.w(world);
        Paint.text(g, world, x + WIDTH - PAD - ww, y + 8, Paint.sub());
        HudText.draw(g, List.of(Part.of("#" + c.id() + " ", Paint.dim()), Part.of(c.name(), Paint.text())), tx, y + 8, in - ww - 8);

        int cx = tx, cy = y + 22;
        cx = stat(g, HEART_BACK, HEART, amount(c.health()) + "/" + amount(c.maxHealth()), health(c.health(), c.maxHealth()), cx, cy);
        cx = stat(g, FOOD_BACK, FOOD, String.valueOf(c.food()), food(c.food()), cx, cy);
        boolean here = c.ready() && !c.dead();
        Component far = Paint.clip(Paint.c(here ? distance(c) : c.status()), x + WIDTH - PAD - cx);
        Paint.text(g, far, x + WIDTH - PAD - Paint.w(far), cy + 1, c.dead() ? Paint.red() : here ? Paint.dim() : Paint.sub());

        int sy = y + HEIGHT - PAD - SLOT + 2;
        HontunShapes.Batch b = new HontunShapes.Batch(g);
        int back = Paint.vanilla() ? 0x60000000 : HontunTheme.argb(0x70, HontunTheme.crust());
        for (int i = 0; i < 9; i++) {
            int bx = tx + i * SLOT;
            b.fill(bx, sy, bx + SLOT - 1, sy + SLOT - 1, back);
            if (i == c.held()) frame(b, bx, sy, SLOT - 1, SLOT - 1, HudSkin.fill() | 0xFF000000);
        }
        b.flush();
        List<ItemStack> bar = c.hotbar();
        for (int i = 0; i < bar.size() && i < 9; i++) {
            ItemStack s = bar.get(i);
            if (s.isEmpty()) continue;
            int bx = tx + i * SLOT;
            g.fakeItem(s, bx + 1, sy + 1);
            g.itemDecorations(Paint.font(), s, bx + 1, sy + 1);
        }
    }

    private static int stat(GuiGraphicsExtractor g, Identifier back, Identifier icon, String text, int color, int x, int y) {
        g.blitSprite(RenderPipelines.GUI_TEXTURED, back, x, y, 9, 9);
        g.blitSprite(RenderPipelines.GUI_TEXTURED, icon, x, y, 9, 9);
        Component c = Paint.c(text);
        Paint.text(g, c, x + 12, y + 1, color);
        return x + 12 + Paint.w(c) + 10;
    }

    private static void frame(HontunShapes.Fill g, int x, int y, int w, int h, int argb) {
        g.fill(x, y, x + w, y + 1, argb);
        g.fill(x, y + h - 1, x + w, y + h, argb);
        g.fill(x, y + 1, x + 1, y + h - 1, argb);
        g.fill(x + w - 1, y + 1, x + w, y + h - 1, argb);
    }

    static String amount(float v) {
        return String.valueOf(v > 0f && v < 1f ? 1 : Math.round(v));
    }

    static int health(float v, float max) {
        float part = max <= 0f ? 1f : v / max;
        return part <= 0.3f ? Paint.red() : part <= 0.6f ? Paint.yellow() : Paint.green();
    }

    static int food(int v) {
        return v <= 6 ? Paint.red() : v <= 12 ? Paint.yellow() : Paint.text();
    }

    static String distance(Squad.Card c) {
        if (c.distance() < 0) return "other world";
        long d = Math.round(c.distance());
        return d + (d == 1 ? " block" : " blocks");
    }
}
