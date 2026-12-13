package cz.honzasik.hontun.bot;

import net.minecraft.core.Holder;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.server.dialog.ActionButton;
import net.minecraft.server.dialog.ButtonListDialog;
import net.minecraft.server.dialog.CommonDialogData;
import net.minecraft.server.dialog.ConfirmationDialog;
import net.minecraft.server.dialog.Dialog;
import net.minecraft.server.dialog.Input;
import net.minecraft.server.dialog.MultiActionDialog;
import net.minecraft.server.dialog.SimpleDialog;
import net.minecraft.server.dialog.action.Action;
import net.minecraft.server.dialog.body.DialogBody;
import net.minecraft.server.dialog.body.PlainMessage;
import net.minecraft.server.dialog.input.BooleanInput;
import net.minecraft.server.dialog.input.InputControl;
import net.minecraft.server.dialog.input.NumberRangeInput;
import net.minecraft.server.dialog.input.SingleOptionInput;
import net.minecraft.server.dialog.input.TextInput;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

final class AuthDialog {
    enum Field { PASSWORD, CONFIRM, EMAIL, CODE, CAPTCHA, OTHER }

    enum Kind { REGISTER, LOGIN, UNKNOWN }

    private static final int INPUT_CAP = 32;
    private static final int BUTTON_CAP = 32;
    private static final String[] SUBMIT = {"register", "registr", "login", "log in", "prihlas", "submit", "confirm", "potvrd", "continue", "pokrac",
        "enter", "vstoupit", "vstup", "join", "play", "hrat", "odeslat", "odoslat", "send", "done", "hotovo", "sign", "authenticate", "autoriz", "ok"};
    private static final String[] CANCEL = {"cancel", "zrusit", "zrus", "back", "zpet", "spat", "exit", "quit", "odejit", "odist", "disconnect",
        "odpojit", "forgot", "zapomn", "zabudl", "recover", "obnov", "help", "napoveda", "pomoc", "close", "zavrit", "zavriet", "leave"};

    final String title;
    final String text;
    final AuthText.Read read;
    final int passwords;
    final boolean email, code, captcha;
    private final List<Input> inputs;
    private final List<Field> fields;
    private final ActionButton submit;
    private final List<ActionButton> buttons;
    private final Dialog source;

    private AuthDialog(Dialog source, String title, String text, List<Input> inputs, List<Field> fields, List<ActionButton> buttons, ActionButton submit) {
        this.source = source;
        this.buttons = buttons;
        this.title = title;
        this.text = text;
        this.read = AuthText.read(text);
        this.inputs = inputs;
        this.fields = fields;
        this.submit = submit;
        int p = 0;
        boolean e = false, c = false, k = false;
        for (Field f : fields) {
            switch (f) {
                case PASSWORD, CONFIRM -> p++;
                case EMAIL -> e = true;
                case CODE -> c = true;
                case CAPTCHA -> k = true;
                default -> {
                }
            }
        }
        this.passwords = p;
        this.email = e;
        this.code = c;
        this.captcha = k;
    }

    static AuthDialog of(ClientboundShowDialogPacket packet) {
        Dialog d;
        try {
            Holder<Dialog> h = packet.dialog();
            if (h == null || !h.isBound()) return null;
            d = h.value();
        } catch (Throwable t) {
            return null;
        }
        if (d == null) return null;
        CommonDialogData c = d.common();
        StringBuilder sb = new StringBuilder(128);
        String title = BotText.plain(c.title(), 120);
        append(sb, title);
        for (DialogBody b : c.body()) {
            if (b instanceof PlainMessage m) append(sb, BotText.plain(m.contents(), AuthText.CAP));
            if (sb.length() >= AuthText.CAP) break;
        }
        List<Input> inputs = c.inputs().size() > INPUT_CAP ? c.inputs().subList(0, INPUT_CAP) : c.inputs();
        List<Field> fields = new ArrayList<>(inputs.size());
        for (Input in : inputs) {
            String label = in.control() instanceof TextInput t ? BotText.plain(t.label(), 80) : "";
            append(sb, label);
            fields.add(in.control() instanceof TextInput ? field(in.key(), label) : Field.OTHER);
        }
        List<ActionButton> buttons = buttons(d);
        for (ActionButton b : buttons) append(sb, BotText.plain(b.button().label(), 60));
        ActionButton pick = d instanceof ConfirmationDialog cd ? cd.yesButton() : pick(buttons);
        return new AuthDialog(d, title, sb.length() > AuthText.CAP ? sb.substring(0, AuthText.CAP) : sb.toString(), inputs, fields, buttons, pick);
    }

    boolean auth() {
        return passwords > 0 || email || code || captcha || read.register != null || read.login != null || read.twoFactor || read.result();
    }

    boolean submittable() {
        return submit != null && submit.action().isPresent();
    }

    Optional<ClickEvent> click(String password) {
        if (!submittable()) return Optional.empty();
        Map<String, Action.ValueGetter> values = new HashMap<>();
        for (int i = 0; i < inputs.size(); i++) {
            Input in = inputs.get(i);
            Field f = fields.get(i);
            values.put(in.key(), value(in.control(), f == Field.PASSWORD || f == Field.CONFIRM ? password : null));
        }
        try {
            return submit.action().get().createAction(values);
        } catch (Throwable t) {
            return Optional.empty();
        }
    }

    Optional<ClickEvent> cancel() {
        Map<String, Action.ValueGetter> values = new HashMap<>();
        for (Input in : inputs) values.put(in.key(), value(in.control(), null));
        try {
            for (ActionButton b : buttons) {
                if (b.action().isEmpty()) continue;
                String l = AuthText.fold(BotText.plain(b.button().label(), 60));
                if (AuthText.has(l, "forgot", "zapomn", "zabudl", "recover", "obnov")) continue;
                if (AuthText.has(l, "cancel", "zrusit", "zrus", "close", "zavrit", "zavriet", "exit", "back", "zpet", "later", "skip", "pozdeji", "preskoc", "neskor")) {
                    return b.action().get().createAction(values);
                }
            }
            if (source != null) {
                Optional<Action> a = source.onCancel();
                if (a.isPresent()) return a.get().createAction(values);
            }
        } catch (Throwable ignored) {
        }
        return Optional.empty();
    }

    Kind kind() {
        String t = AuthText.fold(title);
        if (AuthText.has(t, "regist", "registr", "sign up", "signup")) return Kind.REGISTER;
        if (AuthText.has(t, "log", "prihl", "sign in", "signin", "autoriz", "authent")) return Kind.LOGIN;
        return Kind.UNKNOWN;
    }

    String fieldSummary() {
        StringBuilder sb = new StringBuilder();
        for (Field f : fields) {
            if (sb.length() > 0) sb.append(',');
            sb.append(f.name().toLowerCase(java.util.Locale.ROOT));
        }
        return sb.toString();
    }

    private static Action.ValueGetter value(InputControl control, String password) {
        if (control instanceof TextInput t) return Action.ValueGetter.of(password != null ? password : t.initial());
        if (control instanceof BooleanInput b) {
            boolean on = b.initial();
            return new Action.ValueGetter() {
                @Override
                public String asTemplateSubstitution() {
                    return on ? b.onTrue() : b.onFalse();
                }

                @Override
                public Tag asTag() {
                    return ByteTag.valueOf(on);
                }
            };
        }
        if (control instanceof SingleOptionInput s) {
            String id = s.initial().map(SingleOptionInput.Entry::id).orElseGet(() -> s.entries().isEmpty() ? "" : s.entries().getFirst().id());
            return Action.ValueGetter.of(id);
        }
        if (control instanceof NumberRangeInput n) {
            NumberRangeInput.RangeInfo r = n.rangeInfo();
            float v = r.computeScaledValue(r.initialSliderValue());
            String s = v == Math.rint(v) ? String.valueOf((int) v) : String.valueOf(v);
            return new Action.ValueGetter() {
                @Override
                public String asTemplateSubstitution() {
                    return s;
                }

                @Override
                public Tag asTag() {
                    return FloatTag.valueOf(v);
                }
            };
        }
        return Action.ValueGetter.of("");
    }

    private static Field field(String key, String label) {
        String s = AuthText.fold((key == null ? "" : key) + " " + label);
        if (AuthText.has(s, "mail")) return Field.EMAIL;
        if (AuthText.has(s, "captcha", "kapcha")) return Field.CAPTCHA;
        if (AuthText.has(s, "2fa", "totp", "otp", "token", "code", "kod", "authenticator", "pin")) return Field.CODE;
        boolean pass = AuthText.has(s, "pass", "heslo", "hesla", "hesl", "pwd", "pw");
        if (pass && AuthText.has(s, "confirm", "repeat", "again", "znovu", "zopakuj", "potvrd", "verify", "retype", "2")) return Field.CONFIRM;
        if (pass) return Field.PASSWORD;
        if (AuthText.has(s, "confirm", "repeat", "znovu", "zopakuj", "potvrd")) return Field.CONFIRM;
        return Field.OTHER;
    }

    private static List<ActionButton> buttons(Dialog d) {
        List<ActionButton> out = new ArrayList<>();
        try {
            if (d instanceof SimpleDialog s) out.addAll(s.mainActions());
            else if (d instanceof MultiActionDialog m) out.addAll(m.actions());
            else if (d instanceof ButtonListDialog b) b.exitAction().ifPresent(out::add);
        } catch (Throwable ignored) {
        }
        return out.size() > BUTTON_CAP ? out.subList(0, BUTTON_CAP) : out;
    }

    private static ActionButton pick(List<ActionButton> buttons) {
        ActionButton best = null, fallback = null;
        int bestScore = 0;
        for (ActionButton b : buttons) {
            if (b.action().isEmpty()) continue;
            String l = AuthText.fold(BotText.plain(b.button().label(), 60));
            int score = 0;
            for (String w : SUBMIT) if (w.equals("ok") ? AuthText.word(l, "ok") : l.contains(w)) score += 2;
            for (String w : CANCEL) if (l.contains(w)) score -= 5;
            if (score > bestScore) {
                bestScore = score;
                best = b;
            }
            if (fallback == null && score >= 0) fallback = b;
        }
        return best != null ? best : fallback;
    }

    private static void append(StringBuilder sb, String s) {
        if (s == null || s.isEmpty() || sb.length() >= AuthText.CAP) return;
        if (sb.length() > 0) sb.append(" | ");
        sb.append(s);
    }
}
