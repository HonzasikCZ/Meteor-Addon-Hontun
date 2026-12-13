package cz.honzasik.hontun.bot;

public enum BotPhase {
    IDLE,
    RESOLVING,
    CONNECTING,
    LOGIN,
    CONFIGURATION,
    PLAY,
    CLOSED;

    public boolean live() {
        return this != IDLE && this != CLOSED;
    }

    public boolean connected() {
        return this == LOGIN || this == CONFIGURATION || this == PLAY;
    }
}
