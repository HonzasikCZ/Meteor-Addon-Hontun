package cz.honzasik.hontun.bot;

public interface BotMovement {
    void tick(BotClient bot, BotClient.Pose pose);

    default void teleported(BotClient bot, BotClient.Pose pose) {
    }
}
