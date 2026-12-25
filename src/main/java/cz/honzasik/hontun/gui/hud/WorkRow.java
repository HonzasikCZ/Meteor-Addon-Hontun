package cz.honzasik.hontun.gui.hud;

import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.copy.MenuRecorder;
import cz.honzasik.hontun.copy.Recorder;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.seed.SeedInfo;
import cz.honzasik.hontun.seed.SeedSolver;
import cz.honzasik.hontun.serverlog.HopTracker;
import cz.honzasik.hontun.utils.PackScan;
import cz.honzasik.hontun.utils.ScanTarget;
import cz.honzasik.hontun.utils.ServerFacts;
import meteordevelopment.meteorclient.systems.hud.Hud;
import meteordevelopment.meteorclient.systems.hud.HudElement;
import meteordevelopment.meteorclient.systems.hud.HudElementInfo;
import meteordevelopment.meteorclient.systems.hud.XAnchor;
import meteordevelopment.meteorclient.systems.hud.YAnchor;
import meteordevelopment.meteorclient.systems.hud.screens.HudEditorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import java.util.List;

public final class WorkRow extends OverlayHud {
    private enum Tone { BUSY, GOOD, WARN, BAD }

    private static final class Job {
        final int icon;
        boolean running;
        HopTracker.Hop hop;
        long startedAt;
        long endedAt;
        float value;
        Tone tone = Tone.BUSY;
        String label = "", side = "";
        Component labelText, sideText;
        int theme;

        Job(int icon) {
            this.icon = icon;
        }

        boolean step(boolean now) {
            if (now && !running) {
                running = true;
                startedAt = Util.getMillis();
                endedAt = 0L;
                hop = HopTracker.current();
                tone = Tone.BUSY;
                return false;
            }
            if (now || !running) return false;
            running = false;
            if (hop != HopTracker.current()) return false;
            return true;
        }

        void end(Tone tone, String label, String side) {
            endedAt = Util.getMillis();
            this.tone = tone;
            value = 1f;
            say(label, side);
        }

        void say(String label, String side) {
            int now = Paint.text() * 31 + Paint.dim();
            if (labelText != null && label.equals(this.label) && side.equals(this.side) && now == theme) return;
            this.label = label;
            this.side = side;
            theme = now;
            labelText = Paint.c(label);
            sideText = Paint.c(side);
        }

        boolean shown(long now) {
            return running || endedAt != 0L && now - endedAt < DONE_MS;
        }
    }

    public static final HudElementInfo<WorkRow> INFO = new HudElementInfo<>(InfoBarHud.GROUP, "hontun-progress", "Hontun Progress",
            "Shows what Hontun is working on, such as a plugin scan, a recording or a resource pack check.", WorkRow::new);

    private static final int WIDTH = 190;
    private static final int MIN_WIDTH = 150;
    private static final int RIGHT_COLUMN = 250;
    private static final int HEIGHT = 24;
    private static final int STEP = 32;
    private static final int LEFT = 8;
    private static final int TOP = 8;
    private static final long DONE_MS = 4_000L;
    private static final long IN_MS = 160L;
    private static final Job PLUGINS = new Job(Paint.PLUGINS);
    private static final Job SEED = new Job(Paint.WORLD);
    private static final Job RECORD = new Job(Paint.COPY);
    private static final Job PACK = new Job(Paint.FILE);
    private static final Job MENUS = new Job(Paint.COPY);
    private static final Job EXAMPLE = new Job(Paint.PLUGINS);
    private static final List<Job> JOBS = List.of(PLUGINS, SEED, RECORD, MENUS, PACK);
    private static int recorded;
    private static int place = TOP;

    private WorkRow() {
        super(INFO, XAnchor.Left, YAnchor.Top, LEFT);
    }

    static void tick(Minecraft mc) {
        if (mc.level == null) {
            for (Job j : JOBS) {
                j.running = false;
                j.endedAt = 0L;
            }
            if (HudEditorScreen.isOpen()) place = free(mc, STEP);
            return;
        }
        plugins();
        seed();
        record();
        menus();
        pack();
        long now = Util.getMillis();
        int n = 0;
        for (Job j : JOBS) if (j.shown(now)) n++;
        if (n > 0 || HudEditorScreen.isOpen()) place = free(mc, Math.max(1, n) * STEP);
    }

    private static void plugins() {
        PluginScanner s = PluginScanner.INSTANCE;
        boolean run = s.running() && s.target() == ScanTarget.MAIN;
        if (PLUGINS.step(run) && s.scanned()) {
            int n = s.results().size();
            ServerFacts.Facts f = ServerFacts.now();
            String ac = f != null && f.named() ? ", " + HudText.likelyAnticheat(f) : "";
            if (n == 0) PLUGINS.end(Tone.WARN, "No plugins found", "done");
            else PLUGINS.end(Tone.GOOD, n + (n == 1 ? " plugin" : " plugins") + ac, "done");
        }
        if (!run) return;
        int all = s.asked(), done = Math.min(all, s.answered());
        PLUGINS.value = all == 0 ? 0f : done / (float) all;
        PLUGINS.say("Scanning plugins", done + " of " + all);
    }

    private static void seed() {
        boolean run = SeedSolver.INSTANCE.running();
        if (SEED.step(run)) {
            switch (SeedInfo.crackState()) {
                case FULL, VERIFIED -> SEED.end(Tone.GOOD, SeedInfo.crackedSeedPresent() ? "Seed " + SeedInfo.crackedSeed() : "Seed found", "done");
                case UNVERIFIED -> SEED.end(Tone.WARN, SeedInfo.crackedSeedPresent() ? "Seed " + SeedInfo.crackedSeed() : "Seed found", "probably");
                case NARROWED -> {
                    int n = SeedInfo.narrowedCount();
                    SEED.end(Tone.WARN, n == 1 ? "1 possible seed" : n + " possible seeds", "done");
                }
                case SPOOFED -> SEED.end(Tone.BAD, "The server fakes the seed", "failed");
                case FAILED -> SEED.end(Tone.BAD, "Seed not found", "failed");
                default -> { }
            }
        }
        if (!run) return;
        long total = SeedInfo.crackTotal();
        SEED.value = total <= 0L ? 0f : Math.min(1f, SeedInfo.crackProgress() / (float) total);
        SEED.say("Seed", (int) (SEED.value * 100f) + "%");
    }

    private static void record() {
        Recorder r = Recorder.INSTANCE;
        boolean run = r.busy();
        if (RECORD.step(run)) {
            String what = r.kind() == Target.Kind.TAB ? "Tab list" : "Scoreboard";
            if (r.failed()) RECORD.end(Tone.BAD, what + " not recorded", "failed");
            else RECORD.end(Tone.GOOD, what + " recorded", "done");
        }
        if (!run) return;
        long ms = Math.max(0L, System.currentTimeMillis() - r.startedAt());
        RECORD.value = Math.min(1f, ms / (float) Recorder.MAX_MS);
        RECORD.say(r.kind() == Target.Kind.TAB ? "Recording the tab list" : "Recording the scoreboard", ms / 1000L + " s");
    }

    private static void menus() {
        MenuRecorder r = MenuRecorder.INSTANCE;
        boolean run = r.active();
        if (MENUS.step(run)) {
            if (recorded <= 0) MENUS.end(Tone.WARN, "No menu was recorded", "");
            else if (r.stored()) MENUS.end(Tone.GOOD, "Menus recorded", "saved");
            else MENUS.end(Tone.BAD, "Menus not saved", "failed");
        }
        if (!run) return;
        recorded = r.size();
        MENUS.say("Recording menus", r.menus());
    }

    private static void pack() {
        boolean run = PackScan.busy();
        if (PACK.step(run)) {
            PackScan.Result r = PackScan.latest();
            if (r != null && r.state() == PackScan.State.DONE) {
                if (r.warning()) PACK.end(Tone.BAD, "Suspicious resource pack", "warning");
                else PACK.end(Tone.GOOD, "Resource pack checked", "done");
            } else if (r != null) {
                PACK.end(Tone.WARN, "Resource pack not checked", "failed");
            }
        }
        if (!run) return;
        float v = PackScan.progress();
        PACK.value = Math.max(0f, v);
        PACK.say("Checking resource pack", v < 0f ? "" : (int) (v * 100f) + "%");
    }

    private static int width(int sw) {
        return Math.max(MIN_WIDTH, Math.min(WIDTH, sw - LEFT - RIGHT_COLUMN));
    }

    private static int free(Minecraft mc, int height) {
        Hud hud = Hud.get();
        if (hud == null) return TOP;
        double gs = Math.max(1, mc.getWindow().getGuiScale());
        int y = TOP, w = width(mc.getWindow().getGuiScaledWidth());
        boolean again = true;
        for (int i = 0; i < 24 && again; i++) {
            again = false;
            for (HudElement e : hud) {
                if (!e.isActive() || e.getWidth() <= 0 || e.getHeight() <= 0) continue;
                if (e instanceof OverlayHud o && (e instanceof WorkRow || !o.showing())) continue;
                double x1 = e.getX() / gs, y1 = e.getY() / gs, x2 = x1 + e.getWidth() / gs, y2 = y1 + e.getHeight() / gs;
                if (x2 <= LEFT || x1 >= LEFT + w || y2 <= y || y1 >= y + height) continue;
                y = (int) Math.ceil(y2) + 4;
                again = true;
            }
        }
        return y + height > mc.getWindow().getGuiScaledHeight() * 2 / 3 ? TOP : y;
    }

    @Override
    protected boolean ready(Minecraft mc) {
        w = width(sw);
        h = HEIGHT;
        if (sample) return true;
        if (mc.gui.screen() != null) return false;
        long now = Util.getMillis();
        for (Job j : JOBS) if (j.shown(now) && j.labelText != null) return true;
        return false;
    }

    @Override
    protected int top() {
        return place;
    }

    @Override
    protected void draw(GuiGraphicsExtractor g) {
        if (sample) {
            EXAMPLE.value = 0.35f;
            EXAMPLE.say("Scanning plugins", "42 of 120");
            paint(g, EXAMPLE, 0, 0, w);
            return;
        }
        long now = Util.getMillis();
        int row = 0;
        for (Job j : JOBS) {
            if (!j.shown(now) || j.labelText == null) continue;
            int y = upwards() ? -row : row;
            enter(g, y, HEIGHT, HudText.ease((now - j.startedAt) / (float) IN_MS), x -> paint(g, j, x, y, w));
            row += STEP;
        }
    }

    private static void paint(GuiGraphicsExtractor g, Job j, int x, int y, int w) {
        boolean busy = j.tone == Tone.BUSY;
        int state = busy ? HudSkin.NONE : HudSkin.state(j.tone == Tone.GOOD, j.tone == Tone.WARN, j.tone == Tone.BAD);
        int tone = switch (j.tone) {
            case BUSY -> Paint.acc();
            case GOOD -> Paint.green();
            case WARN -> Paint.yellow();
            case BAD -> Paint.red();
        };
        HudSkin.bar(g, x, y, w, HEIGHT, state);
        Paint.icon(g, j.icon, x + 10, y + 7, tone);
        int sw = Paint.w(j.sideText), end = x + w - 9, tx = x + 10 + Paint.iconRoom(j.icon, 13);
        Paint.text(g, Paint.clip(j.labelText, end - sw - 6 - tx), tx, y + 6, Paint.text());
        Paint.text(g, j.sideText, end - sw, y + 6, busy ? Paint.sub() : tone);
        if (busy) HudSkin.progress(g, tx, y + 18, end - tx, 2, j.value, HudSkin.fill());
    }
}
