package cz.honzasik.hontun.bot;

import com.mojang.brigadier.CommandDispatcher;

public interface AuthHost {
    BotClient bot();

    BotSettings settings();

    String address();

    boolean finished();

    void touch();

    void hold(Object owner, String why);

    void release(Object owner);

    int step(String text);

    void note(String text);

    void done(int id, String text);

    void failed(int id, String text);

    void progress(int id, String text);

    void fail(String reason);

    CommandDispatcher<?> commands();
}
