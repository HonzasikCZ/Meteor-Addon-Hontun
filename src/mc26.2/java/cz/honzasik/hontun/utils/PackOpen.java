package cz.honzasik.hontun.utils;

import net.minecraft.util.Util;

import java.nio.file.Path;

public final class PackOpen {
    private PackOpen() {}

    public static void open(Path path) {
        Util.getPlatform().openPath(path);
    }
}
