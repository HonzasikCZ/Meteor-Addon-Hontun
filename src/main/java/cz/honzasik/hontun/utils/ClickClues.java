package cz.honzasik.hontun.utils;

import net.minecraft.core.Holder;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.DialogListDialog;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.NoticeDialog;
import net.minecraft.server.dialog.ServerLinksDialog;
import net.minecraft.server.dialog.action.Action;
import net.minecraft.server.dialog.action.CommandTemplate;
import net.minecraft.server.dialog.action.CustomAll;
import net.minecraft.server.dialog.action.StaticAction;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.ItemBody;
import net.minecraft.server.dialog.body.PlainMessage;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class ClickClues {
    public enum Kind { RUN, SUGGEST, URL, COPY, DIALOG, CUSTOM }

    public record Click(String label, Kind kind, String target, String plugin) {
        public boolean command() {
            return kind == Kind.RUN || kind == Kind.SUGGEST;
        }
    }

    private static final int MAX_CLICKS = 64;
    private static final int MAX_NODES = 4096;
    private static final int MAX_DEPTH = 32;
    private static final int MAX_LABEL = 64;
    private static final int MAX_TARGET = 1024;
    private static final Pattern NAMESPACED = Pattern.compile("^/?([A-Za-z0-9_-]{2,48}:[A-Za-z0-9_.-]+)(?:\\s.*)?$", Pattern.DOTALL);

    private ClickClues() {}

    public static List<Click> of(Component message) {
        Walk w = new Walk();
        w.text(message, 0);
        return List.copyOf(w.out);
    }

    public static List<Click> of(Dialog dialog) {
        Walk w = new Walk();
        w.dialog(dialog, 0);
        return List.copyOf(w.out);
    }

    public static String plugin(String command) {
        if (command == null || command.length() > MAX_TARGET) return null;
        Matcher m = NAMESPACED.matcher(command.strip());
        return m.matches() ? CommandOwners.plugin(m.group(1)) : null;
    }

    static String label(Component c) {
        String s = c.getString(MAX_LABEL * 4).replaceAll("§.", "").replaceAll("\\s+", " ").strip();
        return s.length() > MAX_LABEL ? s.substring(0, MAX_LABEL - 1) + "…" : s;
    }

    static void report(List<Click> clicks, String where) {
        for (Click c : clicks) {
            if (c.plugin() == null) continue;
            String on = c.label().isEmpty() ? "a click" : "a click on " + c.label();
            PluginClues.add(c.plugin(), PluginClues.Source.CLICK, on + " in " + where + (c.command() ? " runs " : " sends ") + c.target(), false);
        }
    }

    private static final class Walk {
        private final List<Click> out = new ArrayList<>();
        private int nodes;

        private void text(Component c, int depth) {
            if (c == null || depth > MAX_DEPTH || out.size() >= MAX_CLICKS || ++nodes > MAX_NODES) return;
            ClickEvent click = c.getStyle().getClickEvent();
            if (click != null) event(label(c), click, depth);
            HoverEvent hover = c.getStyle().getHoverEvent();
            if (hover instanceof HoverEvent.ShowText shown) text(shown.value(), depth + 1);
            if (c.getContents() instanceof TranslatableContents t) {
                for (Object arg : t.getArgs()) if (arg instanceof Component a) text(a, depth + 1);
            }
            for (Component child : c.getSiblings()) text(child, depth + 1);
        }

        private void event(String label, ClickEvent click, int depth) {
            switch (click) {
                case ClickEvent.RunCommand run -> add(label, Kind.RUN, run.command(), plugin(run.command()));
                case ClickEvent.SuggestCommand suggest -> add(label, Kind.SUGGEST, suggest.command(), suggest.command().startsWith("/") ? plugin(suggest.command()) : null);
                case ClickEvent.OpenUrl url -> add(label, Kind.URL, String.valueOf(url.uri()), null);
                case ClickEvent.CopyToClipboard copy -> add(label, Kind.COPY, copy.value(), null);
                case ClickEvent.Custom custom -> add(label, Kind.CUSTOM, custom.id().toString(), ChannelPlugins.known(custom.id().getNamespace()));
                case ClickEvent.ShowDialog show -> {
                    add(label, Kind.DIALOG, show.dialog().unwrapKey().map(k -> k.identifier().toString()).orElse("a dialog"), null);
                    if (show.dialog().isBound()) dialog(show.dialog().value(), depth + 1);
                }
                default -> {
                }
            }
        }

        private void dialog(Dialog dialog, int depth) {
            if (dialog == null || depth > MAX_DEPTH || ++nodes > MAX_NODES) return;
            text(dialog.common().title(), depth + 1);
            for (DialogBody body : dialog.common().body()) {
                if (body instanceof PlainMessage message) text(message.contents(), depth + 1);
                else if (body instanceof ItemBody item) item.description().ifPresent(d -> text(d.contents(), depth + 1));
            }
            switch (dialog) {
                case NoticeDialog notice -> button(notice.action(), depth);
                case ConfirmationDialog confirm -> {
                    button(confirm.yesButton(), depth);
                    button(confirm.noButton(), depth);
                }
                case MultiActionDialog multi -> {
                    for (ActionButton b : multi.actions()) button(b, depth);
                    multi.exitAction().ifPresent(b -> button(b, depth));
                }
                case DialogListDialog list -> {
                    for (Holder<Dialog> d : list.dialogs()) if (d.isBound()) dialog(d.value(), depth + 1);
                    list.exitAction().ifPresent(b -> button(b, depth));
                }
                case ServerLinksDialog links -> links.exitAction().ifPresent(b -> button(b, depth));
                default -> {
                }
            }
        }

        private void button(ActionButton button, int depth) {
            if (button == null || out.size() >= MAX_CLICKS || ++nodes > MAX_NODES) return;
            Component text = button.button().label();
            text(text, depth + 1);
            button.button().tooltip().ifPresent(t -> text(t, depth + 1));
            Optional<Action> action = button.action();
            if (action.isEmpty()) return;
            switch (action.get()) {
                case StaticAction fixed -> event(label(text), fixed.value(), depth);
                case CommandTemplate command -> {
                    String s = command.template().instantiate(Map.of());
                    add(label(text), Kind.RUN, s, plugin(s));
                }
                case CustomAll custom -> add(label(text), Kind.CUSTOM, custom.id().toString(), ChannelPlugins.known(custom.id().getNamespace()));
                default -> {
                }
            }
        }

        private void add(String label, Kind kind, String target, String plugin) {
            if (target == null || out.size() >= MAX_CLICKS) return;
            Click c = new Click(label, kind, target.length() > MAX_TARGET ? target.substring(0, MAX_TARGET - 1) + "…" : target, plugin);
            if (!out.contains(c)) out.add(c);
        }
    }
}
