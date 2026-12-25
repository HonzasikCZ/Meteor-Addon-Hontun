package cz.honzasik.hontun.utils;

import com.mojang.blaze3d.Blaze3D;

import java.nio.file.Path;

public final class PackOpen {
    private PackOpen() {}

    public static void open(Path path) {
        Blaze3D.openPath(path);
    }
}
