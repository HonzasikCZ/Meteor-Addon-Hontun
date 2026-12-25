package cz.honzasik.hontun.gui.disconnect;

import cz.honzasik.hontun.gui.screen.HontunAccountsScreen;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.gui.widget.ScrollingTextArea;
import cz.honzasik.hontun.mixin.client.multiplayer.ScreenInvoker;
import cz.honzasik.hontun.utils.Rejoin;
import cz.honzasik.hontun.utils.VfpBridge;
import meteordevelopment.meteorclient.systems.accounts.Account;
import meteordevelopment.meteorclient.systems.accounts.Accounts;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.User;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.StringWidget;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

public final class DisconnectView {
    public interface Host extends ScrollingTextArea.Host {
        void hontun$tick();

        void hontun$overlay(GuiGraphicsExtractor g, int mouseX, int mouseY);
    }

    private enum Mode { NONE, VERSION, SESSION, SWITCHED, PACK, OFFER, GAVE_UP, WAITING }

    private static final int ROW_W = 320;
    private static final int CARD_W = 300;
    private static final int BUTTON_H = 20;
    private static final int BUTTON_GAP = 4;
    private static final int BUTTONS_TOP = 12;
    private static final int TITLE_GAP = 11;
    private static final int ROW_GAP = 8;
    private static final int EDGE = 8;
    private static final int SIDE = 20;
    private static final int MIN_TEXT = 48;

    private final Screen screen;
    private final Screen parent;
    private final Font font;
    private final Component reason;
    private final StringWidget title;
    private final DisconnectReason.Info info;
    private final Rejoin.Target target;
    private final Object version;
    private final String versionName;
    private final User user;
    private final long at = System.currentTimeMillis();
    private final ReasonCard card;
    private final CopyReason copy;
    private final RowPlate row = new RowPlate();
    private final List<Button> buttons = new ArrayList<>();
    private final Button back;
    private final int backWidth;
    private final Consumer<ClickEvent> click;
    private ScrollingTextArea scroll;
    private Component linked;
    private Button action;
    private Mode mode = Mode.NONE;

    public DisconnectView(Screen screen, Screen parent, Component reason, StringWidget title, List<Button> buttons, Component backText, Consumer<ClickEvent> click) {
        this.screen = screen;
        this.parent = parent;
        this.reason = reason;
        this.title = title;
        this.click = click;
        this.buttons.addAll(buttons);
        Minecraft mc = Minecraft.getInstance();
        font = mc.font;
        user = mc.getUser();
        info = DisconnectReason.of(reason);
        target = Rejoin.last();
        version = version();
        versionName = version == null ? "" : info.version().matches("\\d+(\\.\\d+){1,2}") ? info.version() : VfpBridge.nameOf(version);
        back = back(backText);
        backWidth = back == null ? 0 : back.getWidth();
        ComeBack.returned(parent, info);

        linked = ReasonLinks.apply(reason);
        card = new ReasonCard(font, Paint.c(linked), click);
        copy = new CopyReason(reason);
        row.visible = false;
        add(row);
        add(card);
        add(copy);
        mode = mode();
        content();
    }

    public ScrollingTextArea scroll() { return scroll != null && scroll.visible ? scroll : null; }

    public void tick() {
        Mode next = mode();
        if (next == mode) return;
        mode = next;
        content();
        layout();
    }

    private Mode mode() {
        if (target == null) return Mode.NONE;
        return switch (info.kind()) {
            case VERSION -> version == null ? Mode.NONE : Mode.VERSION;
            case SESSION -> Minecraft.getInstance().getUser() == user ? Mode.SESSION : Mode.SWITCHED;
            case PACK -> Mode.PACK;
            case DOWN, OTHER -> {
                if (ComeBack.active()) yield Mode.WAITING;
                if (ComeBack.gaveUp()) yield Mode.GAVE_UP;
                yield info.kind() == DisconnectReason.Kind.DOWN && !Rejoin.autoReconnect() ? Mode.OFFER : Mode.NONE;
            }
            default -> Mode.NONE;
        };
    }

    private void content() {
        if (action != null) {
            ((ScreenInvoker) screen).hontun$removeWidget(action);
            action = null;
        }
        row.visible = mode != Mode.NONE;
        switch (mode) {
            case VERSION -> fix(Paint.REFRESH, "Wrong version", "you: " + own() + ", server: " + versionName, "Join as " + versionName, this::joinAs);
            case SESSION -> fix(Paint.REFRESH, signedIn() ? "Your login has expired" : "This account is not signed in", others(), "Switch account",
                    () -> Minecraft.getInstance().gui.setScreen(new HontunAccountsScreen(screen)));
            case SWITCHED -> fix(Paint.CHECK, "Playing as " + Minecraft.getInstance().getUser().getName(), "ready to join again", "Join again", this::join);
            case PACK -> fix(Paint.REFRESH, "You declined the pack", "it changes only this server", "Accept and rejoin", this::acceptPack);
            case OFFER -> fix(Paint.CLOCK, info.restart() ? "The server is restarting" : "The server is not answering", "pings it every 10 s", "Join when it is back",
                    () -> waitFor(at));
            case GAVE_UP -> fix(Paint.WARN, "It answers but lets nobody in", "stopped after 3 tries", "Keep trying", () -> waitFor(ComeBack.downAt()));
            case WAITING -> {
                row.waiting();
                action = add(Button.builder(Component.literal("Stop waiting"), b -> {
                    ComeBack.stop();
                    tick();
                }).build());
            }
            default -> {
            }
        }
        boolean waiting = mode == Mode.WAITING;
        for (Button b : buttons) b.visible = !waiting || b == back || !rejoins(b);
    }

    private void fix(int icon, String text, String detail, String label, Runnable run) {
        int w = Math.max(112, Paint.w(Paint.c(label)) + 16);
        action = add(Button.builder(Component.literal(label), b -> run.run()).width(w).build());
        row.fix(icon, text, detail, w + 8);
    }

    private void waitFor(long since) {
        ComeBack.start(target, parent, since);
        tick();
    }

    private boolean rejoins(Button b) {
        String s = b.getMessage().getString();
        return s.startsWith("Reconnect") || s.equals("Toggle Auto Reconnect");
    }

    private Button back(Component backText) {
        String a = backText == null ? "" : backText.getString();
        for (Button b : buttons) {
            String s = b.getMessage().getString();
            if (s.equals(a) || s.equals(Component.translatable("gui.toTitle").getString())) return b;
        }
        return null;
    }

    private <T extends AbstractWidget> T add(T widget) {
        ((ScreenInvoker) screen).hontun$addRenderableWidget(widget);
        return widget;
    }

    private Object version() {
        if (info.kind() != DisconnectReason.Kind.VERSION || target == null || !VfpBridge.perServerAvailable(target.server())) return null;
        Object found = VfpBridge.find(info.version(), target.server().protocol);
        if (found == null) return null;
        Object used = VfpBridge.forcedVersion(target.server());
        if (used == null) used = VfpBridge.current();
        return found.equals(used) ? null : found;
    }

    private String own() {
        Object used = VfpBridge.forcedVersion(target.server());
        if (used == null) used = VfpBridge.current();
        return used == null || VfpBridge.idOf(used) < 0 ? SharedConstants.getCurrentVersion().name() : VfpBridge.nameOf(used);
    }

    private boolean signedIn() {
        String token = user == null ? "" : user.getAccessToken();
        return token != null && token.length() > 16;
    }

    private String others() {
        int n = 0;
        try {
            String own = user == null ? "" : user.getName();
            for (Account<?> a : Accounts.get()) {
                if (!own.equals(a.getUsername())) n++;
            }
        } catch (Throwable ignored) {
        }
        return n == 0 ? "no other account saved" : n == 1 ? "1 other account saved" : n + " other accounts saved";
    }

    private void joinAs() {
        ServerData server = target.server();
        if (!VfpBridge.setForcedVersion(server, version)) return;
        ServerList.saveSingleServer(server);
        join();
    }

    private void acceptPack() {
        ServerData server = target.server();
        server.setResourcePackStatus(ServerData.ServerPackStatus.ENABLED);
        ServerList.saveSingleServer(server);
        join();
    }

    private void join() {
        Rejoin.connect(parent, target);
    }

    public void layout() {
        int w = screen.width, h = screen.height;
        int rowW = Math.min(ROW_W, w - SIDE);
        int rowH = mode == Mode.NONE ? 0 : mode == Mode.WAITING ? RowPlate.WAIT_H : RowPlate.FIX_H;
        List<AbstractWidget> stack = new ArrayList<>();
        for (Button b : buttons) {
            if (b.visible && !(mode == Mode.WAITING && b == back)) stack.add(b);
        }
        int below = rowH == 0 ? 0 : ROW_GAP + rowH;
        int foot = stackHeight(stack);
        if (mode == Mode.WAITING) foot += BUTTON_H + (stack.isEmpty() ? 0 : BUTTON_GAP);
        card.measure(w - SIDE, rowH == 0 ? Math.min(CARD_W, w - SIDE) : rowW);
        int total = font.lineHeight + TITLE_GAP + card.getHeight() + below + BUTTONS_TOP + foot;
        boolean fits = total <= h - EDGE * 2;
        card.visible = fits;
        if (scroll != null) scroll.visible = !fits;
        int y;
        if (fits) {
            y = (h - total) / 2;
            title.setPosition((w - title.getWidth()) / 2, y);
            y += font.lineHeight + TITLE_GAP;
            card.setPosition((w - card.getWidth()) / 2, y);
            copy.setPosition(card.getRight() - CopyReason.SIZE - 6, y + 5);
            y += card.getHeight();
        } else {
            if (scroll == null) {
                scroll = new ScrollingTextArea(linked, font, style -> {
                    if (style.getClickEvent() != null) click.accept(style.getClickEvent());
                });
                ((ScreenInvoker) screen).hontun$removeWidget(copy);
                add(scroll);
                add(copy);
            }
            title.setPosition((w - title.getWidth()) / 2, EDGE);
            int top = EDGE + font.lineHeight + TITLE_GAP;
            boolean column = h - EDGE - foot - BUTTONS_TOP - below - top >= MIN_TEXT;
            if (!column && mode != Mode.WAITING) foot = stack.isEmpty() ? 0 : BUTTON_H;
            scroll.place(top, h - EDGE - foot - BUTTONS_TOP - below, w);
            copy.setPosition(scroll.getRight() - CopyReason.SIZE - 10, top + 3);
            y = scroll.getBottom();
            if (!column && mode != Mode.WAITING) {
                placeRow(w, rowW, rowH, y);
                ScrollingTextArea.placeButtons(stack, w, y + below + BUTTONS_TOP, false);
                return;
            }
        }
        placeRow(w, rowW, rowH, y);
        y += below + BUTTONS_TOP;
        if (mode == Mode.WAITING) {
            int x = (w - rowW) / 2, half = (rowW - 8) / 2;
            action.setRectangle(half, BUTTON_H, x, y);
            if (back != null) back.setRectangle(half, BUTTON_H, x + rowW - half, y);
            y += BUTTON_H + BUTTON_GAP;
        } else if (back != null) {
            back.setWidth(backWidth);
        }
        for (AbstractWidget b : stack) {
            b.setPosition((w - b.getWidth()) / 2, y);
            y += b.getHeight() + BUTTON_GAP;
        }
    }

    private void placeRow(int w, int rowW, int rowH, int y) {
        if (rowH == 0) return;
        int x = (w - rowW) / 2;
        row.setRectangle(rowW, rowH, x, y + ROW_GAP);
        if (mode != Mode.WAITING && action != null) action.setPosition(x + rowW - 8 - action.getWidth(), y + ROW_GAP + 7);
    }

    private static int stackHeight(List<AbstractWidget> stack) {
        int n = 0;
        for (AbstractWidget b : stack) n += b.getHeight() + BUTTON_GAP;
        return Math.max(0, n - BUTTON_GAP);
    }

    public void overlay(GuiGraphicsExtractor g, int mouseX, int mouseY) {
        String link = card.link();
        if (link != null) {
            boolean asks = Minecraft.getInstance().options.chatLinksPrompt().get();
            Paint.hint(g, mouseX, mouseY, screen.width, screen.height, link, asks ? "Asks before opening" : "Opens in your browser");
        } else if (copy.isHovered()) {
            Paint.hint(g, mouseX, mouseY, screen.width, screen.height, copy.copied() ? "Copied" : "Copy the reason");
        }
    }
}
