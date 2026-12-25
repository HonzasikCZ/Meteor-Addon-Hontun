package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.bot.squad.Squad;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.gui.widget.HontunShapes;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.utils.render.color.Color;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.ArrayList;
import java.util.List;

public final class BotsHud extends HudElement {
    private record Row(String id, String name, String health, int healthColor, String food, int foodColor, String where, String far, boolean ready) {}

    public static final HudElementInfo<BotsHud> INFO = new HudElementInfo<>(InfoBarHud.GROUP, "hontun-bots", "Hontun Bots",
            "Shows the health, food, world and distance of your bots.", BotsHud::new);

    private static final int ROWS = 8;
    private static final int PAD = 8;
    private static final int LINE = 13;
    private static final int GAP = 10;
    private static final int ICON = 12;

    private final Color color = new Color();
    private List<Row> rows = List.of();
    private int more;
    private int unit = 2;
    private double scale = 1.0;
    private double idW, nameW, healthW, foodW, whereW, farW;

    public BotsHud() {
        super(INFO);
    }

    public static void init() {
        Hud.get().register(INFO);
    }

    @Override
    public void tick(HudRenderer r) {
        scale = Hud.get().getTextScale();
        unit = Math.max(1, (int) Math.round(2 * scale));
        List<Squad.Card> cards = isInEditor() && Squad.size() == 0 ? List.of() : Squad.cards();
        List<Row> out = new ArrayList<>();
        for (Squad.Card c : cards) {
            if (out.size() == ROWS) break;
            String far = c.distance() < 0 ? "" : Math.round(c.distance()) + " m";
            out.add(new Row("#" + c.id(), c.name(), BotCard.amount(c.health()), BotCard.health(c.health(), c.maxHealth()), String.valueOf(c.food()), BotCard.food(c.food()),
                    c.ready() && !c.world().isEmpty() ? c.world() : c.status(), far, c.ready()));
        }
        more = cards.size() - out.size();
        if (out.isEmpty() && isInEditor()) {
            out.add(new Row("#1", "Bot_One", "20", Paint.green(), "18", Paint.text(), "Overworld", "12 m", true));
            out.add(new Row("#2", "Bot_Two", "9", Paint.yellow(), "20", Paint.text(), "Nether", "", true));
        }
        rows = out;
        if (rows.isEmpty()) return;
        idW = nameW = healthW = foodW = whereW = farW = 0;
        for (Row row : rows) {
            idW = Math.max(idW, width(r, row.id()));
            nameW = Math.max(nameW, width(r, row.name()));
            healthW = Math.max(healthW, width(r, row.health()));
            foodW = Math.max(foodW, width(r, row.food()));
            whereW = Math.max(whereW, width(r, row.where()));
            farW = Math.max(farW, width(r, row.far()));
        }
        double w = 2 * PAD * unit + idW + 5 * unit + nameW + 2 * (GAP + ICON) * unit + healthW + foodW + GAP * unit + whereW + (farW > 0 ? 6 * unit + farW : 0);
        int lines = rows.size() + (more > 0 ? 1 : 0);
        setSize(Math.ceil(w / unit) * unit, (lines * LINE + 7) * unit);
    }

    private double width(HudRenderer r, String s) {
        return s.isEmpty() ? 0 : r.textWidth(s, false, scale);
    }

    @Override
    public void render(HudRenderer r) {
        if (rows.isEmpty()) return;
        HontunShapes.Fill g = HudSkin.fill(r);
        int u = unit;
        HudSkin.bar(g, x, y, getWidth(), getHeight(), u, HudSkin.NONE);
        int ty = y + 4 * u;
        double off = (LINE * u - r.textHeight(false, scale)) / 2.0;
        for (Row row : rows) {
            double tx = x + PAD * u;
            text(r, row.id(), tx, ty + off, Paint.dim());
            tx += idW + 5 * u;
            text(r, row.name(), tx, ty + off, row.ready() ? Paint.text() : Paint.dim());
            tx += nameW + GAP * u;
            icon(r, BotCard.HEART_BACK, BotCard.HEART, tx, ty + 2 * u);
            text(r, row.health(), tx + ICON * u, ty + off, row.healthColor());
            tx += ICON * u + healthW + GAP * u;
            icon(r, BotCard.FOOD_BACK, BotCard.FOOD, tx, ty + 2 * u);
            text(r, row.food(), tx + ICON * u, ty + off, row.foodColor());
            tx += ICON * u + foodW + GAP * u;
            text(r, row.where(), tx, ty + off, row.ready() ? Paint.sub() : Paint.dim());
            if (!row.far().isEmpty()) text(r, row.far(), tx + whereW + 6 * u, ty + off, Paint.dim());
            ty += LINE * u;
        }
        if (more > 0) text(r, "and " + more + " more", x + PAD * u, ty + off, Paint.dim());
    }

    private void icon(HudRenderer r, Identifier back, Identifier icon, double ix, int iy) {
        int size = 9 * unit, px = (int) Math.round(ix);
        r.post(() -> {
            r.graphics.blitSprite(RenderPipelines.GUI_TEXTURED, back, px, iy, size, size);
            r.graphics.blitSprite(RenderPipelines.GUI_TEXTURED, icon, px, iy, size, size);
        });
    }

    private void text(HudRenderer r, String s, double tx, double ty, int argb) {
        r.text(s, tx, ty, HudSkin.argb(color, argb), !Paint.term(), scale);
    }
}
