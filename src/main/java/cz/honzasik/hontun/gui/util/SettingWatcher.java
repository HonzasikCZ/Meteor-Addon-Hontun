package cz.honzasik.hontun.gui.util;

import meteordevelopment.meteorclient.settings.Setting;

import java.util.HashSet;
import java.util.Set;

public class SettingWatcher {
    private static Thread watcher;
    private static final Set<Setting<?>> touched = new HashSet<>();

    public static void start() {
        touched.clear();
        watcher = Thread.currentThread();
    }

    public static Set<Setting<?>> stop() {
        watcher = null;
        return new HashSet<>(touched);
    }

    public static void touch(Setting<?> setting) {
        Thread thread = watcher;
        if (thread != null && thread == Thread.currentThread()) {
            touched.add(setting);
        }
    }
}
