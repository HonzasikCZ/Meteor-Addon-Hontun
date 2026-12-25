package cz.honzasik.hontun.copy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.capture.MenuCapture;
import cz.honzasik.hontun.copy.capture.MenuSnapshot;
import cz.honzasik.hontun.copy.item.MenuFreeze;
import cz.honzasik.hontun.gui.hud.HudSkin;
import cz.honzasik.hontun.gui.screen.server.FloatingWidget;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.mixin.client.container.ContainerScreenAccessor;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class MenuButton {
    public static final MenuButton INSTANCE = new MenuButton();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String COPY = "Copy menu";
    private static final String RECORD = "Record";
    private static final String STOP = "Stop";
    private static final int GAP = 4;
    private static final int HEIGHT = 20;
    private static final long FLASH_NANOS = 1_500_000_000L;

    private static final class Prefs {
        boolean button = true;
    }

    private Prefs prefs;

    private MenuButton() {}

    public boolean enabled() {
        return prefs().button;
    }

    public void setEnabled(boolean on) {
        prefs().button = on;
        save();
    }

    public boolean shows(AbstractContainerScreen<?> screen) {
        Minecraft mc = Minecraft.getInstance();
        return enabled() && mc.level != null && mc.getConnection() != null && MenuCapture.kind(screen.getMenu()) != null;
    }

    public List<AbstractWidget> widgets(AbstractContainerScreen<?> screen) {
        Font font = Minecraft.getInstance().font;
        int w = 16 + Math.max(font.width(COPY), Math.max(font.width("Copied"), font.width("Failed")));
        CopyButton copy = new CopyButton(w, screen);
        copy.place();
        RecordPanel panel = new RecordPanel(screen);
        RecordButton record = new RecordButton(16 + Math.max(font.width(RECORD), font.width(STOP)), screen, copy, panel);
        record.place();
        return List.of(copy, record, panel);
    }

    private void copy(AbstractContainerScreen<?> screen, CopyButton button) {
        MenuSnapshot snap = MenuCapture.take(screen);
        Copier.Report report = Copier.menu(snap);
        if (report.error() != null) {
            ChatUtils.sendMsg(0, "Copy", ChatFormatting.LIGHT_PURPLE, Component.literal(report.error()).withStyle(ChatFormatting.RED));
            button.flash(false);
            return;
        }
        String name = report.names().isEmpty() ? "" : " as " + report.names().getFirst() + ".yml";
        ChatUtils.sendMsg(0, "Copy", ChatFormatting.LIGHT_PURPLE, Copier.describe(report.wrote() ? "Menu copied" + name : "Nothing was copied", report));
        button.flash(report.wrote());
    }

    private Prefs prefs() {
        if (prefs != null) return prefs;
        Prefs loaded = null;
        Path file = file();
        if (Files.isRegularFile(file)) {
            try {
                loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Prefs.class);
            } catch (Throwable t) {
                Hontun.LOG.warn("[Hontun] Could not read {}: {}", file, t.toString());
            }
        }
        prefs = loaded == null ? new Prefs() : loaded;
        return prefs;
    }

    private void save() {
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(prefs()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Hontun.LOG.warn("[Hontun] Could not save {}: {}", file, e.toString());
        }
    }

    private static Path file() {
        return CopyStore.root().resolve(".state").resolve("menu-button.json");
    }

    private static final class CopyButton extends Button.Plain {
        private final AbstractContainerScreen<?> screen;
        private long flashUntil;

        CopyButton(int w, AbstractContainerScreen<?> screen) {
            super(0, 0, w, HEIGHT, Component.literal(COPY), b -> {
                ((ContainerScreenAccessor) screen).hontun$setSkipNextRelease(true);
                INSTANCE.copy(screen, (CopyButton) b);
            }, DEFAULT_NARRATION);
            this.screen = screen;
            setTooltip(Tooltip.create(Component.literal("Saves this menu as DeluxeMenus and zMenu configs")));
        }

        void place() {
            ContainerScreenAccessor a = (ContainerScreenAccessor) screen;
            int w = getWidth();
            int x = a.hontun$leftPos() + a.hontun$imageWidth() + GAP;
            int y = a.hontun$topPos();
            if (x + w > screen.width - GAP) {
                x = a.hontun$leftPos() - GAP - w;
                if (x < GAP) {
                    x = screen.width - GAP - w;
                    y = GAP;
                }
            }
            if (x != getX() || y != getY()) setPosition(x, y);
        }

        void flash(boolean ok) {
            setMessage(Component.literal(ok ? "Copied" : "Failed"));
            flashUntil = System.nanoTime() + FLASH_NANOS;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float pt) {
            place();
            if (flashUntil != 0 && System.nanoTime() - flashUntil > 0) {
                flashUntil = 0;
                setMessage(Component.literal(COPY));
            }
            super.extractContents(g, mouseX, mouseY, pt);
        }
    }

    private static final class RecordButton extends Button.Plain {
        private final AbstractContainerScreen<?> screen;
        private final CopyButton copy;
        private final RecordPanel panel;
        private boolean shown;

        RecordButton(int w, AbstractContainerScreen<?> screen, CopyButton copy, RecordPanel panel) {
            super(0, 0, w, HEIGHT, Component.literal(RECORD), b -> {
                ((ContainerScreenAccessor) screen).hontun$setSkipNextRelease(true);
                if (MenuRecorder.INSTANCE.active()) MenuRecorder.INSTANCE.stop();
                else MenuRecorder.INSTANCE.start();
            }, DEFAULT_NARRATION);
            this.screen = screen;
            this.copy = copy;
            this.panel = panel;
            this.shown = !MenuRecorder.INSTANCE.active();
            refresh();
        }

        void place() {
            ContainerScreenAccessor a = (ContainerScreenAccessor) screen;
            int w = getWidth(), y = copy.getY();
            boolean right = copy.getX() >= a.hontun$leftPos() + a.hontun$imageWidth();
            int x = right ? copy.getX() + copy.getWidth() + GAP : copy.getX() - GAP - w;
            if (x < GAP || x + w > screen.width - GAP) {
                x = right ? copy.getX() : copy.getX() + copy.getWidth() - w;
                y += (HEIGHT + GAP) * (MenuFreeze.INSTANCE.shows(screen) ? 2 : 1);
            }
            if (x != getX() || y != getY()) setPosition(x, y);
        }

        private void refresh() {
            boolean on = MenuRecorder.INSTANCE.active();
            if (on == shown) return;
            shown = on;
            setMessage(on ? Component.literal(STOP).withStyle(ChatFormatting.RED) : Component.literal(RECORD));
            setTooltip(Tooltip.create(Component.literal(on
                ? "Saves the recorded menus as DeluxeMenus and zMenu configs"
                : "Walk through the menus, each one is copied and the buttons you click are linked")));
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float pt) {
            place();
            refresh();
            panel.place(getY() + HEIGHT + GAP + (getY() == copy.getY() && MenuFreeze.INSTANCE.shows(screen) ? HEIGHT + GAP : 0));
            super.extractContents(g, mouseX, mouseY, pt);
        }
    }

    private static final class RecordPanel extends FloatingWidget {
        private record Line(int depth, boolean now, Component file, Component path, Component state, int tone) {}

        private static final int MAX_W = 330;
        private static final int MIN_W = 150;
        private static final int SIDE = 8;
        private static final int HEAD_H = 30;
        private static final int ROW_H = 20;
        private static final int INDENT = 18;
        private static final int MAX_ROWS = 12;

        private final AbstractContainerScreen<?> screen;
        private final Component head = Paint.c("Recording menus");
        private final Component stop = Paint.c(STOP);
        private List<Line> lines = List.of();
        private Component count = Component.empty();
        private int built = -1;
        private int scroll;
        private int rows;

        RecordPanel(AbstractContainerScreen<?> screen) {
            super("Recording menus");
            this.screen = screen;
            visible = false;
        }

        void place(int below) {
            MenuRecorder r = MenuRecorder.INSTANCE;
            visible = r.active();
            if (!visible) return;
            ContainerScreenAccessor a = (ContainerScreenAccessor) screen;
            int left = a.hontun$leftPos(), top = a.hontun$topPos();
            int w = Math.min(MAX_W, left - 2 * SIDE), x = left - SIDE - w;
            if (w < MIN_W) {
                x = left + a.hontun$imageWidth() + GAP;
                w = Math.min(MAX_W, screen.width - GAP - x);
                top = below;
            }
            if (w < MIN_W) {
                visible = false;
                return;
            }
            if (built != r.version()) build(r);
            int fit = Math.max(1, (screen.height - 2 * GAP - HEAD_H - 11 + 3) / ROW_H);
            rows = Math.min(lines.size(), Math.min(MAX_ROWS, fit));
            scroll = Math.max(0, Math.min(scroll, lines.size() - rows));
            int h = rows == 0 ? HEAD_H - 4 : HEAD_H + rows * ROW_H + 8;
            setSize(w, h);
            setPosition(x, Math.max(GAP, Math.min(top, screen.height - GAP - h)));
        }

        private void build(MenuRecorder r) {
            built = r.version();
            count = Paint.c(r.count());
            List<Line> out = new ArrayList<>();
            int at = -1;
            for (MenuRecorder.Row row : r.rows()) {
                if (row.now()) at = out.size();
                String path = row.parent().isEmpty() ? row.title() : row.parent() + " \u203A " + row.title();
                String state = row.now() ? row.fresh() ? "recorded now" : "open now"
                    : row.page() > 1 ? "same title, page " + row.page()
                    : row.links() == 0 ? "" : row.links() == 1 ? "1 link" : row.links() + " links";
                out.add(new Line(row.depth(), row.now(), Paint.c(row.file() + ".yml"), Paint.c(path), Paint.c(state), row.now() ? 2 : row.page() > 1 ? 1 : 0));
            }
            lines = out;
            if (at >= 0) {
                int seen = Math.max(1, rows);
                if (at < scroll) scroll = at;
                else if (at >= scroll + seen) scroll = at - seen + 1;
            }
        }

        @Override
        protected boolean covers(double mx, double my) {
            return mx >= getX() && mx < getX() + getWidth() && my >= getY() && my < getY() + getHeight();
        }

        private boolean overStop(double mx, double my) {
            int x = getX() + getWidth() - 12 - Paint.w(stop);
            return mx >= x - 4 && mx < getX() + getWidth() - 6 && my >= getY() + 4 && my < getY() + 22;
        }

        @Override
        protected void press(double mx, double my) {
            if (!overStop(mx, my)) return;
            click();
            MenuRecorder.INSTANCE.stop();
        }

        @Override
        public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
            boolean hit = super.mouseClicked(event, doubleClick);
            if (hit) ((ContainerScreenAccessor) screen).hontun$setSkipNextRelease(true);
            return hit;
        }

        @Override
        public boolean mouseScrolled(double mx, double my, double sx, double sy) {
            scroll = Math.max(0, Math.min(scroll - (int) Math.signum(sy), lines.size() - rows));
            return true;
        }

        @Override
        protected void extractWidgetRenderState(GuiGraphicsExtractor g, int mx, int my, float pt) {
            int x = getX(), y = getY(), w = getWidth();
            HudSkin.card(g, x, y, w, getHeight());
            g.fill(x + 13, y + 11, x + 19, y + 17, Paint.red());
            int stopX = x + w - 12 - Paint.w(stop), cx = x + 24;
            if (cx + Paint.w(head) + 12 + Paint.w(count) + 8 <= stopX) {
                Paint.text(g, head, cx, y + 9, Paint.text());
                cx += Paint.w(head) + 12;
            }
            Paint.text(g, Paint.clip(count, stopX - 6 - cx), cx, y + 9, Paint.green());
            Paint.text(g, stop, stopX, y + 9, overStop(mx, my) ? Paint.text() : Paint.acc());
            if (rows == 0) return;
            Paint.sep(g, x + 8, y + 23, w - 16);
            int deepest = Math.max(1, (w - 24 - 120) / INDENT);
            int[] last = new int[deepest + 1];
            Arrays.fill(last, -1);
            for (int i = 0; i < rows; i++) {
                Line l = lines.get(scroll + i);
                int depth = Math.min(deepest, l.depth());
                int ly = y + HEAD_H + i * ROW_H, lx = x + 12 + depth * INDENT, rw = w - 24 - depth * INDENT;
                if (depth > 0) {
                    int from = last[depth] >= 0 ? last[depth] + 9 : last[depth - 1] >= 0 ? last[depth - 1] + 17 : y + HEAD_H - 3;
                    int wire = Paint.fade(Paint.dim(), 0.7f);
                    g.fill(lx - 10, from, lx - 9, ly + 9, wire);
                    g.fill(lx - 9, ly + 8, lx - 3, ly + 9, wire);
                }
                last[depth] = ly;
                for (int d = depth + 1; d <= deepest; d++) last[d] = -1;
                Paint.plate(g, lx, ly, rw, 17, l.now());
                int tx = lx + (l.now() ? 13 : 9), end = lx + rw - 9;
                if (l.now()) g.fill(lx + 6, ly + 6, lx + 9, ly + 11, Paint.acc());
                int stateW = Paint.w(l.state());
                Component file = Paint.clip(l.file(), end - tx - (stateW == 0 ? 0 : stateW + 8));
                Paint.text(g, file, tx, ly + 4, l.now() ? Paint.acc() : Paint.text());
                int px = tx + Paint.w(file) + 12, room = end - (stateW == 0 ? 0 : stateW + 10) - px;
                if (room >= 24) Paint.text(g, Paint.clip(l.path(), room), px, ly + 4, Paint.dim());
                Paint.text(g, l.state(), end - stateW, ly + 4, l.tone() == 2 ? Paint.green() : l.tone() == 1 ? Paint.yellow() : Paint.sub());
            }
        }
    }
}
