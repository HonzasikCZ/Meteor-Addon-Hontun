package cz.honzasik.hontun.gui.chat;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.serialization.JsonOps;
import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.copy.SoundReport;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.copy.format.RichMiniMessage;
import cz.honzasik.hontun.gui.screen.server.Paint;
import cz.honzasik.hontun.utils.ChannelPlugins;
import cz.honzasik.hontun.utils.ClickClues;
import cz.honzasik.hontun.utils.PluginFinds;
import meteordevelopment.meteorclient.mixin.ChatComponentAccessor;
import meteordevelopment.meteorclient.mixininterface.IGuiMessage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.ActiveTextCollector;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.TextAlignment;
import net.minecraft.client.gui.components.ChatComponent;
import net.minecraft.client.gui.screens.ChatScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.chat.GuiMessage;
import net.minecraft.client.multiplayer.chat.GuiMessageSource;
import net.minecraft.client.multiplayer.chat.GuiMessageTag;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.chat.Style;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Util;
import org.joml.Matrix3x2f;
import org.joml.Vector2f;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class MessageCard {
    private static final int MIN_W = 226;
    private static final int MAX_W = 340;
    private static final int PAD = 8;
    private static final int LINE_Y = 25;
    private static final int LINE_H = 12;
    private static final int ROW_H = 14;
    private static final int LABEL = 60;
    private static final int MAX_LABEL = 110;
    private static final int MAX_CLICKS = 4;
    private static final long COPIED_MS = 1_200L;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");

    private record Line(Component label, Component value, int color, Component side, String full) {}

    private record Action(int icon, Component label, Supplier<String> text) {}

    private record Place(FormattedCharSequence text, float x0, float y0, float x1, float y1) {
        boolean has(double x, double y) {
            return x >= x0 && x < x1 && y >= y0 && y < y1;
        }
    }

    private static final class Places implements ActiveTextCollector {
        private final List<Place> list = new ArrayList<>();
        private final int width, top, bottom;
        private Parameters parameters = new Parameters(new Matrix3x2f());

        Places() {
            Minecraft mc = Minecraft.getInstance();
            double spacing = mc.options.chatLineSpacing().get(), scale = Math.max(0.01, mc.options.chatScale().get());
            int height = (int) (9.0 * (spacing + 1.0));
            bottom = (int) Math.round(8.0 * (spacing + 1.0) - 4.0 * spacing);
            top = bottom - height;
            width = (int) Math.ceil(ChatComponent.getWidth(mc.options.chatWidth().get()) / scale);
            mc.gui.hud.getChat().captureClickableText(this, mc.getWindow().getGuiScaledHeight(), mc.gui.hud.getGuiTicks(), ChatComponent.DisplayMode.FOREGROUND);
        }

        @Override
        public Parameters defaultParameters() {
            return parameters;
        }

        @Override
        public void defaultParameters(Parameters next) {
            parameters = next;
        }

        @Override
        public void accept(TextAlignment alignment, int x, int y, Parameters p, FormattedCharSequence text) {
            Vector2f a = p.pose().transformPosition(x - 4, y + top, new Vector2f());
            Vector2f b = p.pose().transformPosition(x + width + 8, y + bottom, new Vector2f());
            list.add(new Place(text, a.x, a.y, b.x, b.y));
        }

        @Override
        public void acceptScrolling(Component text, int center, int left, int right, int top, int bottom, Parameters p) {
        }
    }

    private static MessageCard open;

    private final ChatScreen screen;
    private final Component title;
    private final Component time;
    private final List<Line> lines = new ArrayList<>();
    private final List<Action> actions = new ArrayList<>();
    private final List<FormattedCharSequence> marked = new ArrayList<>();
    private final Component copied = Paint.c("Copied");
    private final int col, x, y, w, h;
    private int done = -1;
    private long doneAt;

    private MessageCard(ChatScreen screen, GuiMessage message, int mx, float top) {
        this.screen = screen;
        Component content = message.content();
        title = Paint.c(switch (message.source()) {
            case PLAYER -> "Player message";
            case SYSTEM_SERVER -> "System message";
            case SYSTEM_CLIENT -> "Message from your client";
        });
        long ago = Math.max(0, Minecraft.getInstance().gui.hud.getGuiTicks() - message.addedTime()) * 50L;
        time = Paint.c(TIME.format(Instant.ofEpochMilli(System.currentTimeMillis() - ago).atZone(ZoneId.systemDefault())));
        if (message.source() == GuiMessageSource.PLAYER) player(message);
        clicks(ClickClues.of(content));

        actions.add(new Action(Paint.COPY, Paint.c("Copy text"), () -> StyledText.of(content).withoutObjects().plain()));
        actions.add(new Action(Paint.COPY, Paint.c("Copy as MiniMessage"), () -> RichMiniMessage.write(content)));
        actions.add(new Action(Paint.SOFTWARE, Paint.c("Copy as JSON"), () -> json(content)));

        int labels = 0, values = 0;
        for (Line l : lines) labels = Math.max(labels, Paint.w(l.label()));
        col = Math.max(LABEL, Math.min(MAX_LABEL, PAD + labels + 10));
        for (Line l : lines) values = Math.max(values, Paint.w(l.value()) + (l.side() == null ? 0 : PAD + Paint.w(l.side())));
        w = Math.min(screen.width - 8, Math.max(MIN_W, Math.min(MAX_W, col + values + PAD)));
        h = actionY(0) + actions.size() * ROW_H + 6;
        x = Math.max(4, Math.min(mx, screen.width - 4 - w));
        y = Math.max(4, Math.min((int) top - 2 - h, screen.height - 4 - h));
        for (GuiMessage.Line l : all()) if (l.parent() == message) marked.add(l.content());
    }

    private void player(GuiMessage message) {
        String from = (Object) message instanceof IGuiMessage m && m.meteor$getSender() != null ? m.meteor$getSender().name() : null;
        lines.add(new Line(Paint.c("From"), Paint.c(from == null ? "unknown" : from), from == null ? Paint.dim() : Paint.acc(), null, from));
        boolean signed = message.signature() != null;
        GuiMessageTag tag = message.tag();
        boolean changed = tag != null && "Modified".equalsIgnoreCase(tag.logTag());
        lines.add(new Line(Paint.c("Signed"), Paint.c(signed ? "yes" : "no"), signed ? Paint.green() : Paint.yellow(),
            changed ? Paint.c("changed by the server") : null, null));
    }

    private void clicks(List<ClickClues.Click> clicks) {
        int shown = clicks.size() > MAX_CLICKS ? MAX_CLICKS - 1 : clicks.size();
        String plugin = null;
        StringBuilder rest = new StringBuilder();
        for (int i = 0; i < clicks.size(); i++) {
            ClickClues.Click c = clicks.get(i);
            if (plugin == null) plugin = c.plugin();
            String label = label(c.label()), target = target(c);
            if (i < shown) lines.add(new Line(Paint.c(label), Paint.c(target), Paint.acc(), null, target));
            else rest.append(rest.isEmpty() ? "" : "\n").append(label).append("  ").append(target);
        }
        if (clicks.size() > shown) {
            int more = clicks.size() - shown;
            lines.add(new Line(Paint.c("More"), Paint.c(more + (more == 1 ? " other click" : " other clicks")), Paint.sub(), null, rest.toString()));
        }
        if (plugin == null) return;
        plugin = ChannelPlugins.canonical(plugin);
        boolean missing = PluginScanner.INSTANCE.scanned();
        for (String s : PluginFinds.scanned()) if (ChannelPlugins.canonical(s).equalsIgnoreCase(plugin)) missing = false;
        lines.add(new Line(Paint.c("Plugin"), Paint.c(plugin), Paint.green(), missing ? Paint.c("not in the scan") : null, null));
    }

    private static String label(String raw) {
        String s = raw.replaceAll("\\s+", " ").strip();
        while (s.length() > 2 && "[(<{".indexOf(s.charAt(0)) >= 0 && "])>}".indexOf(s.charAt(s.length() - 1)) >= 0) s = s.substring(1, s.length() - 1).strip();
        return s.isEmpty() ? "Click" : s;
    }

    private static String target(ClickClues.Click c) {
        String t = c.target().replace('\n', ' ');
        return switch (c.kind()) {
            case RUN -> t.startsWith("/") ? t : "/" + t;
            case SUGGEST -> "types " + t;
            case URL -> t;
            case COPY -> "copies " + t;
            case DIALOG -> "opens " + t;
            case CUSTOM -> "sends " + t;
        };
    }

    private static String json(Component c) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return c.getString();
        try {
            return ComponentSerialization.CODEC.encodeStart(mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE), c)
                .result().map(Object::toString).orElseGet(c::getString);
        } catch (RuntimeException | StackOverflowError e) {
            return c.getString();
        }
    }

    private static List<GuiMessage.Line> all() {
        return ((ChatComponentAccessor) Minecraft.getInstance().gui.hud.getChat()).meteor$getTrimmedMessages();
    }

    private static GuiMessage message(FormattedCharSequence text) {
        List<GuiMessage.Line> all = all();
        for (GuiMessage.Line l : all) if (l.content() == text) return l.parent();
        String plain = StyledText.of(text).plain();
        for (GuiMessage.Line l : all) if (StyledText.of(l.content()).plain().equals(plain)) return l.parent();
        return null;
    }

    public static boolean pressed(ChatScreen screen, MouseButtonEvent event) {
        MessageCard card = open;
        if (card == null || card.screen != screen) return false;
        if (card.over(event.x(), event.y())) {
            if (event.button() == InputConstants.MOUSE_BUTTON_LEFT) card.press(event.x(), event.y());
            return true;
        }
        open = null;
        return event.button() != InputConstants.MOUSE_BUTTON_RIGHT;
    }

    public static boolean ask(ChatScreen screen, MouseButtonEvent event) {
        if (event.button() != InputConstants.MOUSE_BUTTON_RIGHT) return false;
        Minecraft mc = Minecraft.getInstance();
        Font font = mc.font;
        ActiveTextCollector.ClickableStyleFinder finder = new ActiveTextCollector.ClickableStyleFinder(font, (int) event.x(), (int) event.y());
        mc.gui.hud.getChat().captureClickableText(finder, mc.getWindow().getGuiScaledHeight(), mc.gui.hud.getGuiTicks(), ChatComponent.DisplayMode.FOREGROUND);
        Style style = finder.result();
        if (style != null && style.getClickEvent() instanceof ClickEvent.CopyToClipboard copy && SoundReport.play(copy.value())) return true;
        Places places = new Places();
        for (Place p : places.list) {
            if (!p.has(event.x(), event.y())) continue;
            GuiMessage message = message(p.text());
            if (message == null) return false;
            float top = p.y0();
            for (GuiMessage.Line l : all()) {
                if (l.parent() != message) continue;
                for (Place other : places.list) if (other.text() == l.content()) top = Math.min(top, other.y0());
            }
            open = new MessageCard(screen, message, (int) event.x(), top);
            click();
            return true;
        }
        return false;
    }

    public static boolean scrolled(ChatScreen screen, double mx, double my) {
        MessageCard card = open;
        if (card == null || card.screen != screen) return false;
        if (card.over(mx, my)) return true;
        open = null;
        return false;
    }

    public static boolean escape(ChatScreen screen) {
        if (open == null || open.screen != screen) return false;
        open = null;
        return true;
    }

    public static void close(ChatScreen screen) {
        if (open != null && open.screen == screen) open = null;
    }

    public static void draw(ChatScreen screen, GuiGraphicsExtractor g, int mx, int my) {
        if (open == null || open.screen != screen) return;
        g.hoveredTextStyle = null;
        g.clickableTextStyle = null;
        open.draw(g, mx, my);
    }

    private static void click() {
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0f));
    }

    private boolean over(double mx, double my) {
        return mx >= x && mx < x + w && my >= y && my < y + h;
    }

    private int actionY(int i) {
        return (lines.isEmpty() ? LINE_Y - 1 : LINE_Y + lines.size() * LINE_H + 7) + i * ROW_H;
    }

    private int actionAt(double mx, double my) {
        if (!over(mx, my)) return -1;
        for (int i = 0; i < actions.size(); i++) if (my >= y + actionY(i) - 1 && my < y + actionY(i) + ROW_H - 1) return i;
        return -1;
    }

    private void press(double mx, double my) {
        int i = actionAt(mx, my);
        if (i < 0) return;
        click();
        Minecraft.getInstance().keyboardHandler.setClipboard(actions.get(i).text().get());
        done = i;
        doneAt = Util.getMillis();
    }

    private void draw(GuiGraphicsExtractor g, int mx, int my) {
        int tint = Paint.fade(Paint.acc(), 0.22f);
        for (Place p : new Places().list) {
            for (FormattedCharSequence c : marked) if (c == p.text()) g.fill((int) p.x0(), Math.round(p.y0()), (int) p.x1(), Math.round(p.y1()), tint);
        }
        g.nextStratum();
        Paint.tipFrame(g, x, y, w, h);
        Paint.text(g, title, x + PAD, y + 6, Paint.text());
        Paint.text(g, time, x + w - PAD - Paint.w(time), y + 6, Paint.dim());
        Paint.sep(g, x + PAD, y + 19, w - 2 * PAD);
        String hint = null;
        for (int i = 0; i < lines.size(); i++) {
            Line l = lines.get(i);
            int ly = y + LINE_Y + i * LINE_H, vx = x + col, end = x + w - PAD;
            int sideW = l.side() == null ? 0 : Paint.w(l.side()) + PAD;
            Component label = Paint.clip(l.label(), col - PAD - 6), value = Paint.clip(l.value(), end - vx - sideW);
            Paint.text(g, label, x + PAD, ly, Paint.dim());
            Paint.text(g, value, vx, ly, l.color());
            if (l.side() != null) Paint.text(g, l.side(), vx + Paint.w(value) + PAD, ly, Paint.dim());
            boolean cut = value != l.value() || label != l.label() || l.full() != null && l.full().indexOf('\n') >= 0;
            if (cut && over(mx, my) && my >= ly - 2 && my < ly + LINE_H - 2) hint = l.full() == null ? l.value().getString() : l.full();
        }
        if (!lines.isEmpty()) Paint.sep(g, x + PAD, y + LINE_Y + lines.size() * LINE_H + 2, w - 2 * PAD);
        int hover = actionAt(mx, my);
        boolean fresh = done >= 0 && Util.getMillis() - doneAt < COPIED_MS;
        int room = 0;
        for (Action a : actions) room = Math.max(room, Paint.iconRoom(a.icon(), 12));
        for (int i = 0; i < actions.size(); i++) {
            Action a = actions.get(i);
            int ry = y + actionY(i);
            boolean ok = fresh && i == done, on = i == hover;
            if (on) g.fill(x + 3, ry - 1, x + w - 2, ry + ROW_H - 2, Paint.fade(Paint.acc(), 0.31f));
            Paint.icon(g, ok ? Paint.CHECK : a.icon(), x + 9, ry + 1, ok ? Paint.green() : on ? Paint.acc() : Paint.dim());
            Paint.text(g, ok ? copied : a.label(), x + 9 + room, ry + 1, ok ? Paint.green() : on ? Paint.acc() : Paint.sub());
        }
        if (hint != null) {
            g.nextStratum();
            String[] rows = hint.split("\n");
            String[] more = new String[Math.min(12, rows.length) - 1];
            System.arraycopy(rows, 1, more, 0, more.length);
            Paint.hint(g, mx, my, screen.width, screen.height, rows[0], more);
        }
    }
}
