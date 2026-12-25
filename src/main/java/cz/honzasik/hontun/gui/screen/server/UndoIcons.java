package cz.honzasik.hontun.gui.screen.server;

import com.mojang.blaze3d.platform.NativeImage;
import cz.honzasik.hontun.utils.HontunSkins;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.PlayerFaceExtractor;
import net.minecraft.client.gui.screens.FaviconTexture;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

import java.util.UUID;

public final class UndoIcons {
    private static final Identifier UNKNOWN = Identifier.withDefaultNamespace("textures/misc/unknown_server.png");

    private static FaviconTexture texture;

    private UndoIcons() {}

    public static DeletedUndo.Icon server(ServerData data) {
        FaviconTexture old = texture;
        texture = null;
        if (old != null) old.close();
        byte[] bytes = data.getIconBytes();
        if (bytes != null) {
            FaviconTexture next = null;
            try {
                next = FaviconTexture.forServer(Minecraft.getInstance().getTextureManager(), "hontun-undo/" + data.ip);
                next.upload(NativeImage.read(bytes));
                texture = next;
            } catch (Throwable t) {
                if (next != null) next.close();
            }
        }
        return (g, x, y, size) -> {
            Identifier id = texture == null ? UNKNOWN : texture.textureLocation();
            g.blit(RenderPipelines.GUI_TEXTURED, id, x, y, 0f, 0f, size, size, size, size);
        };
    }

    public static DeletedUndo.Icon player(String name, String uuid) {
        UUID id = HontunSkins.parse(uuid);
        return (g, x, y, size) -> PlayerFaceExtractor.extractRenderState(g, HontunSkins.skin(name, id), x, y, size);
    }

    public static void link(GuiGraphicsExtractor g, int x, int y, int size) {
        Paint.icon(g, Paint.LINK, x + (size - Paint.iconW(Paint.LINK)) / 2, y + (size - 8) / 2, Paint.sub());
    }
}
