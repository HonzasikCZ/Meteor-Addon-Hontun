package cz.honzasik.hontun.bot;

import net.minecraft.network.chat.Component;

import java.util.Optional;
import java.util.UUID;

public final class BotText {
    public static final int PLAIN_CAP = 4096;
    private static final Optional<Boolean> STOP = Optional.of(Boolean.TRUE);

    public enum Kind {
        CHAT,
        SYSTEM,
        ACTIONBAR,
        TITLE,
        SUBTITLE,
        BOSSBAR
    }

    private final Kind kind;
    private final Component component;
    private final UUID source;
    private final long at;
    private String plain;
    private boolean truncated;

    BotText(Kind kind, Component component, UUID source) {
        this.kind = kind;
        this.component = component;
        this.source = source;
        this.at = System.currentTimeMillis();
    }

    public Kind kind() {
        return kind;
    }

    public Component component() {
        return component;
    }

    public UUID source() {
        return source;
    }

    public long at() {
        return at;
    }

    public String plain() {
        String s = plain;
        if (s == null) {
            StringBuilder sb = new StringBuilder(64);
            truncated = flatten(component, sb, PLAIN_CAP);
            s = strip(sb);
            plain = s;
        }
        return s;
    }

    public boolean truncated() {
        plain();
        return truncated;
    }

    @Override
    public String toString() {
        return kind + ": " + plain();
    }

    public static String plain(Component component, int cap) {
        if (component == null) return "";
        StringBuilder sb = new StringBuilder(Math.min(cap, 64));
        flatten(component, sb, cap);
        return strip(sb);
    }

    static boolean flatten(Component component, StringBuilder sb, int cap) {
        if (component == null) return false;
        boolean[] cut = {false};
        try {
            component.visit(part -> {
                int room = cap - sb.length();
                if (part.length() >= room) {
                    sb.append(part, 0, Math.max(0, room));
                    cut[0] = part.length() > room;
                    return STOP;
                }
                sb.append(part);
                return Optional.<Boolean>empty();
            });
        } catch (RuntimeException e) {
            cut[0] = true;
        }
        return cut[0];
    }

    static String strip(CharSequence s) {
        int n = s.length();
        StringBuilder out = null;
        for (int i = 0; i < n; i++) {
            char c = s.charAt(i);
            if (c == '§') {
                if (out == null) {
                    out = new StringBuilder(n);
                    out.append(s, 0, i);
                }
                i++;
                continue;
            }
            if (out != null) out.append(c);
        }
        return out == null ? s.toString() : out.toString();
    }
}
