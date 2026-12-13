package cz.honzasik.hontun.bot;

import io.netty.channel.Channel;
import io.netty.channel.EventLoop;
import io.netty.channel.EventLoopGroup;
import io.netty.channel.MultiThreadIoEventLoopGroup;
import io.netty.channel.nio.NioIoHandler;
import io.netty.channel.socket.nio.NioSocketChannel;
import io.netty.util.concurrent.DefaultThreadFactory;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

public final class BotThreads {
    public static final long TICK_MS = 50L;
    private static final int LOOPS = 1;
    private static final List<BotClient> BOTS = new CopyOnWriteArrayList<>();
    private static final Object LOCK = new Object();

    private static volatile EventLoopGroup group;
    private static volatile ExecutorService io;
    private static volatile ExecutorService registry;
    private static ScheduledExecutorService ticker;
    private static ScheduledFuture<?> tickTask;
    private static int automatic;

    private BotThreads() {
    }

    static EventLoop nextLoop() {
        EventLoopGroup g = group;
        if (g == null) {
            synchronized (LOCK) {
                g = group;
                if (g == null) {
                    g = new MultiThreadIoEventLoopGroup(LOOPS, new DefaultThreadFactory("Hontun-bot-netty", true), NioIoHandler.newFactory());
                    group = g;
                }
            }
        }
        return g.next();
    }

    static Class<? extends Channel> channelClass() {
        return NioSocketChannel.class;
    }

    static ExecutorService io() {
        ExecutorService e = io;
        if (e == null) {
            synchronized (LOCK) {
                e = io;
                if (e == null) {
                    ThreadPoolExecutor t = new ThreadPoolExecutor(2, 2, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(256), factory("Hontun-bot-io"));
                    t.allowCoreThreadTimeOut(true);
                    e = t;
                    io = e;
                }
            }
        }
        return e;
    }

    static ExecutorService registry() {
        ExecutorService e = registry;
        if (e == null) {
            synchronized (LOCK) {
                e = registry;
                if (e == null) {
                    ThreadPoolExecutor t = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(256), factory("Hontun-bot-registry"));
                    t.allowCoreThreadTimeOut(true);
                    e = t;
                    registry = e;
                }
            }
        }
        return e;
    }

    public static List<BotClient> running() {
        return List.copyOf(BOTS);
    }

    public static int count() {
        return BOTS.size();
    }

    public static void stopAll() {
        for (BotClient b : BOTS) b.stop();
    }

    static void schedule(Runnable task, long delay, TimeUnit unit) {
        synchronized (LOCK) {
            ticker().schedule(task, delay, unit);
        }
    }

    static void register(BotClient bot) {
        synchronized (LOCK) {
            if (BOTS.contains(bot)) return;
            BOTS.add(bot);
            if (bot.options().manualTicks()) return;
            automatic++;
            if (tickTask == null) tickTask = ticker().scheduleAtFixedRate(BotThreads::pulse, TICK_MS, TICK_MS, TimeUnit.MILLISECONDS);
        }
    }

    static void unregister(BotClient bot) {
        synchronized (LOCK) {
            if (!BOTS.remove(bot) || bot.options().manualTicks()) return;
            automatic--;
            if (automatic <= 0 && tickTask != null) {
                automatic = 0;
                tickTask.cancel(false);
                tickTask = null;
            }
        }
    }

    private static ScheduledExecutorService ticker() {
        if (ticker == null) {
            ScheduledThreadPoolExecutor s = new ScheduledThreadPoolExecutor(1, factory("Hontun-bot-tick"));
            s.setRemoveOnCancelPolicy(true);
            ticker = s;
        }
        return ticker;
    }

    private static void pulse() {
        for (BotClient b : BOTS) {
            try {
                b.pulse();
            } catch (Throwable ignored) {
            }
        }
    }

    private static ThreadFactory factory(String name) {
        AtomicInteger n = new AtomicInteger();
        return r -> {
            Thread t = new Thread(r, name + "-" + n.incrementAndGet());
            t.setDaemon(true);
            return t;
        };
    }
}
