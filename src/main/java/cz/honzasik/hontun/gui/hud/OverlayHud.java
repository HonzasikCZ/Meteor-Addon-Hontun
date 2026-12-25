package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.Hontun;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.HudRenderer;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;

import java.util.HashSet;
import java.util.Set;
import java.util.function.IntConsumer;

public abstract class OverlayHud extends HudElement {
    private static final String AUTO = "hontun-auto";
    private static final Set<String> FAILED = new HashSet<>();
    private static final long SEEN_MS = 250L;
    private static final int GLOW = 4;

    protected int w, h;
    protected int sw, sh;
    protected boolean sample;

    private final XAnchor homeX;
    private final YAnchor homeY;
    private final int margin;
    private int gs = 1;
    private boolean auto, placed, live;
    private int lastX, lastY;
    private long seenAt;

    protected OverlayHud(HudElementInfo<?> info, XAnchor homeX, YAnchor homeY, int margin) {
        super(info);
        this.homeX = homeX;
        this.homeY = homeY;
        this.margin = margin;
    }

    protected abstract boolean ready(Minecraft mc);

    protected abstract int top();

    protected boolean step() {
        return true;
    }

    protected abstract void draw(GuiGraphicsExtractor g);

    final void automatic() {
        auto = true;
        placed = false;
    }

    final boolean auto() {
        return auto;
    }

    final boolean showing() {
        return seenAt != 0L && Util.getMillis() - seenAt < SEEN_MS;
    }

    final int upper() {
        return y / gs;
    }

    final int lower() {
        return y / gs + h;
    }

    protected static void item(GuiGraphicsExtractor g, String name, int x, int y) {
        g.blit(RenderPipelines.GUI_TEXTURED, Identifier.withDefaultNamespace("textures/item/" + name + ".png"), x, y, 0f, 0f, 16, 16, 16, 16);
    }

    protected final boolean upwards() {
        return box.yAnchor == YAnchor.Bottom;
    }

    protected final int align(int width) {
        return switch (box.xAnchor) {
            case Left -> 0;
            case Center -> (w - width) / 2;
            case Right -> w - width;
        };
    }

    protected final void enter(GuiGraphicsExtractor g, int top, int height, float part, IntConsumer paint) {
        if (part >= 1f) {
            paint.accept(0);
            return;
        }
        float at = x / (float) gs;
        switch (box.xAnchor) {
            case Left -> paint.accept(-Math.round((at + w) * (1f - part)));
            case Right -> paint.accept(Math.round((sw - at) * (1f - part)));
            case Center -> {
                int seen = Math.round((height + 2 * GLOW) * part);
                if (seen <= 0) return;
                int from = upwards() ? top + height + GLOW - seen : top - GLOW;
                g.enableScissor(-GLOW, from, w + GLOW, from + seen);
                try {
                    paint.accept(0);
                } finally {
                    g.disableScissor();
                }
            }
        }
    }

    @Override
    public void move(int deltaX, int deltaY) {
        if (deltaX != 0 || deltaY != 0) super.move(deltaX, deltaY);
    }

    @Override
    public void updatePos() {
        live = false;
        if (!FAILED.contains(info.name)) {
            try {
                live = measure(Minecraft.getInstance());
            } catch (Throwable t) {
                fail(t);
            }
        }
        super.updatePos();
    }

    private boolean measure(Minecraft mc) {
        sample = isInEditor();
        if (!sample && !isActive()) return false;
        gs = Math.max(1, (int) mc.getWindow().getGuiScale());
        sw = mc.getWindow().getGuiScaledWidth();
        sh = mc.getWindow().getGuiScaledHeight();
        if (!ready(mc)) return false;
        setSize(w * gs, h * gs);
        if (auto && placed && (box.x != lastX || box.y != lastY || box.xAnchor != homeX || box.yAnchor != homeY)) auto = false;
        if (auto) home(mc.getWindow().getWidth(), mc.getWindow().getHeight());
        return true;
    }

    private void home(int width, int height) {
        int px = gs * switch (homeX) {
            case Left -> margin;
            case Center -> (sw - w) / 2;
            case Right -> sw - w - margin;
        };
        int py = gs * top();
        box.xAnchor = homeX;
        box.yAnchor = homeY;
        box.setPos(switch (homeX) {
            case Left -> px;
            case Center -> px - width / 2 + getWidth() / 2;
            case Right -> px - width + getWidth();
        }, switch (homeY) {
            case Top -> py;
            case Center -> py - height / 2 + getHeight() / 2;
            case Bottom -> py - height + getHeight();
        });
        lastX = box.x;
        lastY = box.y;
        placed = true;
    }

    @Override
    public void render(HudRenderer r) {
        if (!live) return;
        try {
            if (!step()) return;
        } catch (Throwable t) {
            fail(t);
            return;
        }
        seenAt = Util.getMillis();
        r.post(() -> paint(r.graphics));
    }

    private void paint(GuiGraphicsExtractor g) {
        g.pose().pushMatrix();
        try {
            g.pose().scale(gs, gs);
            g.pose().translate(x / (float) gs, y / (float) gs);
            draw(g);
        } catch (Throwable t) {
            fail(t);
        } finally {
            g.pose().popMatrix();
        }
    }

    private void fail(Throwable t) {
        if (FAILED.add(info.name)) Hontun.LOG.warn("[Hontun] {} failed and was turned off until restart", info.title, t);
    }

    @Override
    public CompoundTag toTag() {
        CompoundTag tag = super.toTag();
        tag.putBoolean(AUTO, auto);
        return tag;
    }

    @Override
    public HudElement fromTag(CompoundTag tag) {
        super.fromTag(tag);
        auto = tag.getBooleanOr(AUTO, false);
        placed = false;
        return this;
    }
}
