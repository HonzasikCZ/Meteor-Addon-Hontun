package cz.honzasik.hontun.bot;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.logging.LogUtils;
import cz.honzasik.hontun.captcha.CaptchaMap;
import cz.honzasik.hontun.captcha.CaptchaModel;
import cz.honzasik.hontun.captcha.CaptchaNet;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.common.ServerboundCustomClickActionPacket;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.network.protocol.game.ClientboundMapItemDataPacket;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import org.slf4j.Logger;

import java.util.Optional;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;

public final class AuthAutomator implements BotObserver {
    private static final Logger LOG = LogUtils.getLogger();
    private static final AtomicBoolean INSTALLED = new AtomicBoolean();
    private static final String WHY = "auth";
    private static final long PROBE_MS = 3_000L;
    private static final long PROBE_TREE_MS = 9_000L;
    private static final long LATE_MS = 60_000L;
    private static final long PROMPT_DELAY_MS = 1_200L;
    private static final long SWITCH_DELAY_MS = 900L;
    private static final long RESULT_MS = 7_000L;
    private static final long REPEAT_MS = 2_500L;
    private static final long QUEUED_MS = 15_000L;
    private static final long AFTER_MS = 4_000L;
    private static final long MOVE_MS = 20_000L;
    private static final long CAPTCHA_MS = 8_000L;
    private static final long WAIT_RETRY_MS = 3_000L;
    private static final long MAP_FRESH_MS = 30_000L;
    private static final int TRIES = 3;
    private static final int TOTAL = 8;
    private static final int CAPTCHAS = 2;
    private static final float MAP_CONFIDENCE = 0.8f;
    private static final String REGISTERING = "Registering on the server";
    private static final String LOGGING_IN = "Logging in on the server";

    private enum State { WATCH, PENDING, SENT, AFTER, MOVING, IDLE, DONE, GAVE_UP }

    private enum Action { REGISTER, LOGIN }

    private final AuthHost host;
    private final BotClient bot;

    private State state = State.IDLE;
    private Action action;
    private Action lastAction;
    private String registerLabel = "register";
    private String loginLabel = "login";
    private int registerArgs = 2;
    private int tries;
    private int total;
    private int step;
    private boolean authed;
    private boolean holding;
    private boolean authTree;
    private long joinedAt;
    private long until;
    private long sendAt;
    private long sentAt;
    private boolean sentSeen;
    private String sentLabel;
    private long succeededAt;
    private boolean captchaHint;
    private long captchaHintAt;
    private boolean captchaSent;
    private int captchaStep;
    private int captchas;
    private byte[] map;
    private long mapAt;
    private boolean mapBusy;
    private int maps;
    private int mapPct;
    private String lastBar, lastTitle, lastSub, lastBoss;
    private AuthDialog dialog;
    private BotPhase dialogPhase = BotPhase.PLAY;
    private boolean viaDialog;
    private boolean dialogNoted;

    private AuthAutomator(AuthHost host) {
        this.host = host;
        this.bot = host.bot();
    }

    public static void install() {
        if (INSTALLED.compareAndSet(false, true)) ScoutTask.hook(AuthAutomator::attach);
    }

    public static boolean authCommand(String command) {
        if (command == null) return false;
        String c = command.strip();
        if (c.startsWith("/")) c = c.substring(1).strip();
        int sp = c.indexOf(' ');
        String root = (sp < 0 ? c : c.substring(0, sp)).toLowerCase(java.util.Locale.ROOT);
        int colon = root.lastIndexOf(':');
        if (colon >= 0) root = root.substring(colon + 1);
        if (root.isEmpty()) return false;
        if (root.contains("password") || root.contains("passwd")) return true;
        return switch (root) {
            case "changepass", "changepw", "changepwd", "cp", "cpw", "cpwd", "passch", "unregister", "unreg", "logout",
                 "premium", "autologin", "verification", "authme", "librelogin", "nlogin", "openlogin", "ologin" -> true;
            default -> AuthText.label(root) != AuthText.Label.OTHER;
        };
    }

    public static void attach(AuthHost host) {
        if (host == null) return;
        BotClient b = host.bot();
        BotSettings settings = host.settings();
        if (b == null || settings == null || !settings.autoAuth.get()) return;
        AuthAutomator auth = new AuthAutomator(host);
        b.observe(auth);
        String key = host.address(), name = b.name();
        try {
            BotThreads.io().execute(() -> BotPasswords.get().known(key, name));
        } catch (RejectedExecutionException ignored) {
        }
    }

    @Override
    public void onEvent(BotClient b, BotEvent event, String detail) {
        if (host.finished()) return;
        switch (event) {
            case JOINED -> joined();
            case RECONFIGURATION -> moving(false);
            case TRANSFER -> moving(true);
            case COMMAND_SENT -> {
                if (state == State.SENT && !sentSeen && detail != null && detail.equals(sentLabel)) {
                    sentSeen = true;
                    sentAt = now();
                }
            }
            default -> {
            }
        }
    }

    @Override
    public void onPacket(BotClient b, BotPhase phase, Packet<?> packet) {
        if (host.finished()) return;
        if (packet instanceof ClientboundShowDialogPacket show) {
            if (phase == BotPhase.CONFIGURATION || phase == BotPhase.PLAY) showDialog(phase, show);
            return;
        }
        if (packet instanceof ClientboundClearDialogPacket) {
            if (state == State.PENDING && dialog != null && dialogPhase == phase) dropDialog();
            return;
        }
        if (phase != BotPhase.PLAY) return;
        if (packet instanceof ClientboundCommandsPacket) {
            authTree = treeHas(Action.REGISTER) || treeHas(Action.LOGIN);
            if (authTree && state == State.WATCH && !authed) until = Math.max(until, joinedAt + PROBE_TREE_MS);
        } else if (packet instanceof ClientboundMapItemDataPacket p) {
            mapPacket(p);
        }
    }

    @Override
    public void onText(BotClient b, BotText text) {
        if (host.finished() || text.kind() == BotText.Kind.CHAT || !listening()) return;
        String plain = text.plain();
        if (plain.isEmpty()) return;
        if (plain.length() > AuthText.CAP) plain = plain.substring(0, AuthText.CAP);
        if (repeated(text.kind(), plain)) return;
        AuthText.Read r = AuthText.read(plain);
        react(r);
    }

    @Override
    public void onTick(BotClient b) {
        if (host.finished()) {
            release();
            return;
        }
        long now = now();
        switch (state) {
            case WATCH -> {
                if (now >= until && !mapBusy && !captchaWaiting(now)) idle();
            }
            case PENDING -> {
                if (now >= sendAt) send();
            }
            case SENT -> {
                if (!sentSeen && now - sentAt > QUEUED_MS) giveUp("The bot could not send the command");
                else if (sentSeen && now - sentAt >= RESULT_MS) succeeded(false, true);
            }
            case AFTER -> {
                if (now >= until) {
                    state = State.DONE;
                    release();
                }
            }
            case MOVING -> {
                if (now >= until) idle();
            }
            default -> {
            }
        }
        if (captchaHint && !captchaSent && !mapBusy && captchaStep == 0 && map == null && now - captchaHintAt > CAPTCHA_MS && unauthed()) {
            captchaHint = false;
            giveUpCaptcha("The server wants a captcha the bot cannot read");
        }
    }

    @Override
    public void onClosed(BotClient b, BotDisconnect reason) {
        release();
        state = State.GAVE_UP;
    }

    private void joined() {
        long now = now();
        if (state == State.SENT) succeeded(!(viaDialog && dialogPhase == BotPhase.CONFIGURATION), false);
        if (state == State.PENDING && dialog != null && dialogPhase == BotPhase.CONFIGURATION) dropDialog();
        if (captchaStep != 0 && captchaSent) {
            host.done(captchaStep, captchaText("Captcha passed, the server let the bot on"));
            captchaStep = 0;
        }
        joinedAt = now;
        captchaHint = false;
        captchaSent = false;
        map = null;
        lastBar = lastTitle = lastSub = lastBoss = null;
        authTree = false;
        if (state == State.GAVE_UP) return;
        state = State.WATCH;
        until = now + PROBE_MS;
        hold();
    }

    private void moving(boolean transfer) {
        if (state == State.GAVE_UP && !transfer) return;
        if (state == State.SENT) succeeded(true, false);
        if (transfer) {
            authed = false;
            tries = 0;
            if (state == State.GAVE_UP) return;
        }
        state = State.MOVING;
        until = now() + MOVE_MS;
        hold();
    }

    private void dropDialog() {
        dialog = null;
        action = null;
        if (step != 0) host.failed(step, "The server closed the dialog before the bot answered");
        step = 0;
        idle();
    }

    private void idle() {
        state = State.IDLE;
        release();
    }

    private boolean listening() {
        return switch (state) {
            case WATCH, PENDING, SENT, AFTER -> true;
            case IDLE -> now() - joinedAt < LATE_MS;
            default -> false;
        };
    }

    private boolean unauthed() {
        return !authed && (state == State.WATCH || state == State.PENDING || state == State.SENT || state == State.IDLE && now() - joinedAt < LATE_MS);
    }

    private boolean captchaWaiting(long now) {
        return captchaHint && !captchaSent && now - captchaHintAt <= CAPTCHA_MS;
    }

    private boolean repeated(BotText.Kind kind, String plain) {
        switch (kind) {
            case ACTIONBAR -> {
                if (plain.equals(lastBar)) return true;
                lastBar = plain;
            }
            case TITLE -> {
                if (plain.equals(lastTitle)) return true;
                lastTitle = plain;
            }
            case SUBTITLE -> {
                if (plain.equals(lastSub)) return true;
                lastSub = plain;
            }
            case BOSSBAR -> {
                if (plain.equals(lastBoss)) return true;
                lastBoss = plain;
            }
            default -> {
            }
        }
        return false;
    }

    private void react(AuthText.Read r) {
        long now = now();
        if (r.twoFactor && (state == State.PENDING || state == State.SENT || state == State.AFTER && now - succeededAt < AFTER_MS)) {
            giveUp(LOGGING_IN, "The server wants a two-factor code, gave up");
            return;
        }
        if (r.captchaOk || r.verified) {
            if (captchaStep != 0) {
                host.done(captchaStep, captchaText("Captcha solved"));
                captchaStep = 0;
            }
            captchaHint = false;
            captchaSent = false;
        }
        if (r.captchaCode != null && unauthed()) {
            textCaptcha(r.captchaCode);
            return;
        }
        if (r.captchaWrong && captchaSent && unauthed()) {
            captchaSent = false;
            captchaHint = true;
            captchaHintAt = now;
            if (map != null && now - mapAt < MAP_FRESH_MS) solveMap();
        }
        if (state == State.WATCH && !authed && (r.success || r.alreadyLogged) && action == null && r.register == null && r.login == null) {
            authed = true;
            host.note("The server logged the bot in by itself");
            idle();
            return;
        }
        boolean context = state == State.WATCH || state == State.PENDING || state == State.SENT;
        if (r.captchaHint && context && !authed && !captchaSent) {
            if (!captchaHint) {
                captchaHint = true;
                captchaHintAt = now;
            }
            hold();
            if (state == State.WATCH) until = Math.max(until, now + CAPTCHA_MS);
            if (map != null && now - mapAt < MAP_FRESH_MS) solveMap();
        }
        if (state == State.SENT || state == State.AFTER && lastAction != null) {
            if (results(r, now)) return;
        }
        AuthText.Cmd reg = r.register, log = r.login;
        if (reg == null && log == null && state == State.WATCH && !r.result() && !r.captchaHint && !r.usage) {
            if (r.weakRegister && treeHas(Action.REGISTER)) reg = new AuthText.Cmd(AuthText.Label.REGISTER, registerLabel, 0, false, false);
            else if (r.weakLogin && treeHas(Action.LOGIN)) log = new AuthText.Cmd(AuthText.Label.LOGIN, loginLabel, 0, false, false);
        }
        if (reg == null && log == null) return;
        prompt(reg, log, r.usage, now);
    }

    private boolean results(AuthText.Read r, long now) {
        Action a = state == State.SENT ? action : lastAction;
        if (a == null) return false;
        if (state == State.AFTER && !r.maxAccounts && !r.wrongPassword && !r.notRegistered) return false;
        if (r.maxAccounts) {
            giveUp("Too many accounts from this IP on the server, gave up");
            return true;
        }
        if (r.disabled && a == Action.REGISTER) {
            giveUp("Registration is turned off on the server");
            return true;
        }
        if (r.email && a == Action.REGISTER && state == State.SENT) {
            giveUp("The server wants email registration, gave up");
            return true;
        }
        if (r.alreadyRegistered && a == Action.REGISTER) {
            markRegistered(true);
            switchTo(Action.LOGIN, now);
            return true;
        }
        if (r.notRegistered && a == Action.LOGIN) {
            markRegistered(false);
            switchTo(Action.REGISTER, now);
            return true;
        }
        if (r.rule && a == Action.REGISTER) {
            giveUp("The server did not accept the password rules, gave up");
            return true;
        }
        if (r.mismatch && a == Action.REGISTER) {
            if (registerArgs < 2) {
                registerArgs = 2;
                retry(now, PROMPT_DELAY_MS);
            } else {
                giveUp("The server said the passwords do not match, gave up");
            }
            return true;
        }
        if (r.wrongPassword) {
            giveUp(a == Action.LOGIN ? "The server refused the stored password" : "The server refused the password, gave up");
            return true;
        }
        if (r.wait && !r.success && !r.alreadyLogged) {
            retry(now, WAIT_RETRY_MS);
            return true;
        }
        if (state == State.SENT && (r.success || r.alreadyLogged)) {
            succeeded(false, false);
            return true;
        }
        if (state == State.SENT && r.usage && (r.register != null || r.login != null)) {
            if (a == Action.REGISTER && r.register != null) {
                registerLabel = r.register.label();
                registerArgs = r.register.passwordsOr(2);
            } else if (a == Action.LOGIN && r.login != null) {
                loginLabel = r.login.label();
            }
            retry(now, PROMPT_DELAY_MS);
            return true;
        }
        return false;
    }

    private void prompt(AuthText.Cmd reg, AuthText.Cmd log, boolean usage, long now) {
        Action want;
        if (reg != null && log != null) want = knownPassword() ? Action.LOGIN : Action.REGISTER;
        else want = reg != null ? Action.REGISTER : Action.LOGIN;
        AuthText.Cmd cmd = want == Action.REGISTER ? reg : log;
        if (want == Action.REGISTER && cmd.email()) {
            giveUp(REGISTERING, "The server wants email registration, gave up");
            return;
        }
        if (cmd.code()) {
            giveUp(want == Action.REGISTER ? REGISTERING : LOGGING_IN, want == Action.REGISTER ? "The register command needs a code the bot does not have, gave up" : "Logging in needs an extra code, gave up");
            return;
        }
        if (want == Action.REGISTER) {
            registerLabel = cmd.label();
            registerArgs = cmd.passwordsOr(2);
        } else {
            loginLabel = cmd.label();
        }
        switch (state) {
            case WATCH, IDLE -> schedule(want, now, PROMPT_DELAY_MS);
            case PENDING -> {
                if (want != action) schedule(want, now, Math.max(0L, sendAt - now));
            }
            case SENT -> {
                if (want != action) {
                    if (action == Action.REGISTER) {
                        succeeded(false, false);
                        schedule(Action.LOGIN, now, PROMPT_DELAY_MS);
                    } else {
                        markRegistered(false);
                        switchTo(Action.REGISTER, now);
                    }
                } else if (usage || sentSeen && now - sentAt >= REPEAT_MS) {
                    retry(now, PROMPT_DELAY_MS);
                }
            }
            case AFTER -> {
                if (want == Action.LOGIN && lastAction == Action.REGISTER) {
                    schedule(Action.LOGIN, now, PROMPT_DELAY_MS);
                } else if (now - succeededAt >= REPEAT_MS) {
                    schedule(want, now, PROMPT_DELAY_MS);
                }
            }
            default -> {
            }
        }
    }

    private void schedule(Action want, long now, long delay) {
        if (total >= TOTAL) {
            giveUp(want == Action.REGISTER ? REGISTERING : LOGGING_IN, "Too many tries, gave up");
            return;
        }
        if (want == Action.LOGIN && !knownPassword()) {
            giveUp(LOGGING_IN, "The name is already registered here and no password is stored for it");
            return;
        }
        if (action != want) tries = 0;
        action = want;
        String text = (want == Action.REGISTER ? REGISTERING : LOGGING_IN) + (dialog == null ? "" : dialogPhase == BotPhase.CONFIGURATION ? " in the join dialog" : " in a dialog");
        if (step == 0) step = host.step(text);
        else host.progress(step, text);
        state = State.PENDING;
        sendAt = now + delay;
        hold();
    }

    private void switchTo(Action want, long now) {
        schedule(want, now, SWITCH_DELAY_MS);
    }

    private void retry(long now, long delay) {
        if (tries >= TRIES) {
            giveUp("The server kept asking, gave up after " + tries + " tries");
            return;
        }
        Action a = action != null ? action : lastAction;
        if (a == null) return;
        schedule(a, now, delay);
    }

    private void send() {
        if (action == null) {
            idle();
            return;
        }
        if (dialog != null) {
            submitDialog();
            return;
        }
        String key = key(), name = bot.name();
        BotPasswords.Credentials c = BotPasswords.get().credentials(key, name);
        String pw = c.password();
        String label = action == Action.REGISTER ? registerLabel : loginLabel;
        String line = action == Action.REGISTER ? label + " " + pw + (registerArgs >= 2 ? " " + pw : "") : label + " " + pw;
        long now = now();
        if (!bot.command(line)) {
            sendAt = now + 1_000L;
            return;
        }
        tries++;
        total++;
        state = State.SENT;
        viaDialog = false;
        sentLabel = label;
        sentSeen = false;
        sentAt = now;
        lastBar = lastTitle = lastSub = lastBoss = null;
        if (tries > 1) host.progress(step, (action == Action.REGISTER ? REGISTERING : LOGGING_IN) + ", try " + tries);
        else host.touch();
    }

    private void succeeded(boolean moved, boolean assumed) {
        Action a = action;
        if (a == null) return;
        markRegistered(true);
        String text;
        if (a == Action.REGISTER) text = "Registered as " + bot.name();
        else text = "Logged in with the stored password";
        if (viaDialog) text += dialogPhase == BotPhase.CONFIGURATION ? " in the join dialog" : " in a dialog";
        if (moved) text += ", the server moved the bot on";
        else if (assumed && !viaDialog) text += ", the server stopped asking";
        if (step != 0) host.done(step, text);
        step = 0;
        authed = true;
        lastAction = a;
        action = null;
        succeededAt = now();
        state = State.AFTER;
        until = succeededAt + AFTER_MS;
        hold();
    }

    private void giveUp(String reason) {
        giveUp(action == Action.REGISTER ? REGISTERING : LOGGING_IN, reason);
    }

    private void giveUp(String stepText, String reason) {
        if (step == 0) step = host.step(stepText);
        host.failed(step, reason);
        step = 0;
        action = null;
        state = State.GAVE_UP;
        release();
        AuthDialog d = dialog;
        dialog = null;
        if (d != null) leaveDialog(d, reason);
    }

    private void leaveDialog(AuthDialog d, String reason) {
        Optional<ClickEvent> cancel = d.cancel();
        if (cancel.isPresent() && cancel.get() instanceof ClickEvent.Custom c && bot.send(new ServerboundCustomClickActionPacket(c.id(), c.payload()))) {
            host.note("Closed the dialog, the bot carries on without logging in");
            return;
        }
        if (dialogPhase == BotPhase.CONFIGURATION && bot.phase() == BotPhase.CONFIGURATION) host.fail(reason);
    }

    private void showDialog(BotPhase phase, ClientboundShowDialogPacket packet) {
        if (state == State.GAVE_UP) return;
        AuthDialog d = AuthDialog.of(packet);
        if (d == null) return;
        long now = now();
        if (!d.auth()) {
            if (phase == BotPhase.CONFIGURATION && !dialogNoted && !d.title.isBlank()) {
                dialogNoted = true;
                String t = d.title.strip();
                host.note("The server shows a dialog before the join: " + (t.length() > 60 ? t.substring(0, 60) + "\u2026" : t));
            }
            return;
        }
        hold();
        dialogPhase = phase;
        AuthText.Read r = d.read;
        if ((state == State.SENT || state == State.AFTER) && viaDialog && results(r, now)) return;
        if (d.passwords == 0 && (d.code || r.twoFactor)) {
            dialog = d;
            giveUp(LOGGING_IN, "The server wants a two-factor code, gave up");
            return;
        }
        if (d.passwords == 0 && d.email) {
            dialog = d;
            giveUp(REGISTERING, "The server wants email registration, gave up");
            return;
        }
        if (d.captcha) {
            dialog = d;
            giveUp(d.passwords >= 2 ? REGISTERING : LOGGING_IN, "The join dialog wants a captcha the bot cannot read");
            return;
        }
        if (d.passwords == 0) {
            if (state == State.IDLE || state == State.DONE) release();
            return;
        }
        Action want;
        if (d.passwords >= 2) want = Action.REGISTER;
        else {
            AuthDialog.Kind k = d.kind();
            if (k == AuthDialog.Kind.REGISTER) want = Action.REGISTER;
            else if (k == AuthDialog.Kind.LOGIN) want = Action.LOGIN;
            else if (r.register != null && r.login == null) want = Action.REGISTER;
            else if (r.login != null && r.register == null) want = Action.LOGIN;
            else want = knownPassword() ? Action.LOGIN : Action.REGISTER;
        }
        if (want == Action.REGISTER) registerArgs = Math.min(2, d.passwords);
        if (!d.submittable()) {
            dialog = d;
            giveUp(want == Action.REGISTER ? REGISTERING : LOGGING_IN, "The dialog has no button the bot can press");
            return;
        }
        dialog = d;
        switch (state) {
            case SENT, AFTER -> {
                Action last = state == State.SENT ? action : lastAction;
                if (state == State.SENT && last == Action.REGISTER && want == Action.LOGIN) {
                    succeeded(false, false);
                    schedule(Action.LOGIN, now, PROMPT_DELAY_MS);
                } else if (state == State.AFTER && lastAction == Action.REGISTER && want == Action.LOGIN) {
                    schedule(Action.LOGIN, now, PROMPT_DELAY_MS);
                } else if (last == want) {
                    if (state == State.AFTER) {
                        action = want;
                        state = State.SENT;
                    }
                    retry(now, PROMPT_DELAY_MS);
                } else {
                    if (want == Action.REGISTER) markRegistered(false);
                    switchTo(want, now);
                }
            }
            case PENDING -> {
                if (want != action) schedule(want, now, Math.max(0L, sendAt - now));
            }
            default -> schedule(want, now, PROMPT_DELAY_MS);
        }
    }

    private void submitDialog() {
        AuthDialog d = dialog;
        long now = now();
        if (bot.phase() != dialogPhase) {
            dialog = null;
            idle();
            return;
        }
        String pw = BotPasswords.get().credentials(key(), bot.name()).password();
        Optional<ClickEvent> ev = d.click(pw);
        if (ev.isEmpty()) {
            giveUp("The bot could not press the dialog button");
            return;
        }
        boolean ok;
        ClickEvent e = ev.get();
        if (e instanceof ClickEvent.Custom c) ok = bot.send(new ServerboundCustomClickActionPacket(c.id(), c.payload()));
        else if (e instanceof ClickEvent.RunCommand rc && bot.phase() == BotPhase.PLAY) ok = bot.command(rc.command());
        else {
            giveUp("The dialog button does something the bot cannot do");
            return;
        }
        if (!ok) {
            sendAt = now + 1_000L;
            return;
        }
        dialog = null;
        tries++;
        total++;
        state = State.SENT;
        viaDialog = true;
        sentLabel = null;
        sentSeen = true;
        sentAt = now;
        LOG.info("[Hontun] Bot answered a {} dialog ({})", action == Action.REGISTER ? "register" : "login", d.fieldSummary());
        String base = (action == Action.REGISTER ? REGISTERING : LOGGING_IN) + (dialogPhase == BotPhase.CONFIGURATION ? " in the join dialog" : " in a dialog");
        if (tries > 1) host.progress(step, base + ", try " + tries);
        else host.touch();
    }

    private void giveUpCaptcha(String reason) {
        int id = captchaStep != 0 ? captchaStep : host.step("Solving the captcha");
        captchaStep = 0;
        host.failed(id, reason);
        if (step == 0 && action == null) {
            state = State.GAVE_UP;
            release();
        }
    }

    private void textCaptcha(String code) {
        if (captchas >= CAPTCHAS) {
            giveUpCaptcha("The captcha was not accepted, gave up");
            return;
        }
        if (!bot.command("captcha " + code)) return;
        captchas++;
        captchaSent = true;
        captchaHint = false;
        if (captchaStep == 0) captchaStep = host.step("Solving the captcha");
        else host.progress(captchaStep, "Solving the captcha, try " + captchas);
        long now = now();
        if (action != null && state == State.SENT) {
            tries = Math.max(0, tries - 1);
            total = Math.max(0, total - 1);
            schedule(action, now, PROMPT_DELAY_MS + 1_200L);
        } else if (state != State.PENDING) {
            state = State.WATCH;
            until = Math.max(until, now + CAPTCHA_MS);
            hold();
        }
    }

    private void mapPacket(ClientboundMapItemDataPacket p) {
        if (!unauthed() || maps >= CAPTCHAS) return;
        Optional<MapItemSavedData.MapPatch> cp = p.colorPatch();
        if (cp.isEmpty()) return;
        MapItemSavedData.MapPatch patch = cp.get();
        if (patch.startX() != 0 || patch.startY() != 0 || patch.width() != 128 || patch.height() != 128) return;
        byte[] colors = patch.mapColors();
        if (colors == null || colors.length != 128 * 128) return;
        map = colors.clone();
        mapAt = now();
        if (captchaHint) solveMap();
    }

    private void solveMap() {
        byte[] colors = map;
        if (mapBusy || colors == null || maps >= CAPTCHAS) return;
        map = null;
        mapBusy = true;
        hold();
        if (captchaStep == 0) captchaStep = host.step("Reading the map captcha");
        try {
            BotThreads.io().execute(() -> {
                CaptchaNet.Result res = null;
                try {
                    CaptchaNet net = CaptchaModel.get();
                    if (net != null && CaptchaMap.plausibleCaptcha(colors)) res = net.recognizeGray(CaptchaMap.toGray(colors, net));
                } catch (Throwable t) {
                    LOG.warn("[Hontun] Bot captcha read failed: {}", t.toString());
                }
                CaptchaNet.Result out = res;
                bot.execute(() -> mapRead(out));
            });
        } catch (RejectedExecutionException e) {
            mapBusy = false;
        }
    }

    private void mapRead(CaptchaNet.Result res) {
        mapBusy = false;
        if (host.finished()) return;
        maps++;
        if (res == null || res.text.isEmpty() || res.confidence < MAP_CONFIDENCE) {
            giveUpCaptcha("Could not read the map captcha");
            return;
        }
        if (!bot.chat(res.text)) {
            giveUpCaptcha("Could not type the map captcha code");
            return;
        }
        captchaSent = true;
        captchaHint = false;
        int pct = Math.round(res.confidence * 100f);
        mapPct = pct;
        if (captchaStep != 0) host.progress(captchaStep, "Typed the map captcha code (" + pct + " %)");
        if (state == State.WATCH || state == State.IDLE) {
            state = State.WATCH;
            until = Math.max(until, now() + CAPTCHA_MS);
            hold();
        }
    }

    private String captchaText(String base) {
        return mapPct > 0 ? base.replace("Captcha", "Map captcha") + " (read at " + mapPct + " %)" : base;
    }

    private boolean treeHas(Action a) {
        CommandDispatcher<?> d;
        try {
            d = host.commands();
        } catch (Throwable t) {
            return false;
        }
        if (d == null) return false;
        var root = d.getRoot();
        if (a == Action.REGISTER) return root.getChild("register") != null || root.getChild("reg") != null;
        return root.getChild("login") != null || root.getChild("l") != null;
    }

    private boolean knownPassword() {
        return BotPasswords.get().known(key(), bot.name());
    }

    private void markRegistered(boolean registered) {
        String key = key(), name = bot.name();
        if (BotPasswords.get().known(key, name)) BotPasswords.get().markRegistered(key, name, registered);
    }

    private String key() {
        return bot.transfers() > 0 ? bot.address() : host.address();
    }

    private void hold() {
        if (!holding) {
            holding = true;
            host.hold(this, WHY);
        } else {
            host.touch();
        }
    }

    private void release() {
        if (!holding) return;
        holding = false;
        host.release(this);
    }

    private static long now() {
        return System.currentTimeMillis();
    }
}
