package cz.honzasik.hontun.bot;

import net.minecraft.network.chat.Component;

public record BotDisconnect(Kind kind, Component reason, String text, Throwable cause) {
    public static final int TEXT_CAP = 1024;

    public enum Kind {
        STOPPED,
        KICKED,
        LOST,
        TIMEOUT,
        JOIN_TIMEOUT,
        RESOLVE_FAILED,
        CONNECT_FAILED,
        PROXY_FAILED,
        ONLINE_MODE,
        AUTH_FAILED,
        TRANSFERRED,
        PROTOCOL_ERROR
    }

    public static BotDisconnect of(Kind kind, Component reason, Throwable cause) {
        Component r = reason == null ? Component.literal(kind.name()) : reason;
        return new BotDisconnect(kind, r, BotText.plain(r, TEXT_CAP), cause);
    }

    public static BotDisconnect of(Kind kind, String reason, Throwable cause) {
        return of(kind, Component.literal(reason == null ? kind.name() : reason), cause);
    }

    public boolean byServer() {
        return kind == Kind.KICKED || kind == Kind.TRANSFERRED;
    }

    @Override
    public String toString() {
        return kind + ": " + text;
    }
}
