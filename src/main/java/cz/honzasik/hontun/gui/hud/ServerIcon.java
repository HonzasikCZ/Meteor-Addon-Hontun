package cz.honzasik.hontun.gui.hud;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

public final class ServerIcon {
    private static final Identifier UNKNOWN = Identifier.withDefaultNamespace("textures/misc/unknown_server.png");

    private static FaviconTexture texture;
    private static String address;
    private static byte[] loaded;

    private ServerIcon() {}

    public static void draw(GuiGraphicsExtractor g, int x, int y, int size) {
        g.blit(RenderPipelines.GUI_TEXTURED, location(), x, y, 0f, 0f, size, size, size, size);
    }

    private static Identifier location() {
        Minecraft mc = Minecraft.getInstance();
        ServerData s = mc.getCurrentServer();
        if (s == null || s.ip == null) return UNKNOWN;
        byte[] bytes = s.getIconBytes();
        if (!s.ip.equals(address) || bytes != loaded) load(mc, s.ip, bytes);
        return texture == null ? UNKNOWN : texture.textureLocation();
    }

    private static void load(Minecraft mc, String ip, byte[] bytes) {
        address = ip;
        loaded = bytes;
        FaviconTexture old = texture;
        texture = null;
        if (old != null) old.close();
        if (bytes == null) return;
        FaviconTexture next = null;
        try {
            next = FaviconTexture.forServer(mc.getTextureManager(), "hontun-hud/" + ip);
            next.upload(NativeImage.read(bytes));
            texture = next;
        } catch (Throwable t) {
            if (next != null) next.close();
        }
    }
}
