package cz.honzasik.hontun.copy;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.capture.MenuCapture;
import cz.honzasik.hontun.copy.capture.MenuSnapshot;
import cz.honzasik.hontun.mixin.client.container.ContainerScreenAccessor;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class MenuButton {
    public static final MenuButton INSTANCE = new MenuButton();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final String COPY = "Copy menu";
    private static final int GAP = 4;
    private static final int HEIGHT = 20;
    private static final long FLASH_NANOS = 1_500_000_000L;

    private static final class Prefs {
        boolean button = true;
    }

    private Prefs prefs;

    private MenuButton() {}

    public boolean enabled() {
        return prefs().button;
    }

    public void setEnabled(boolean on) {
        prefs().button = on;
        save();
    }

    public boolean shows(AbstractContainerScreen<?> screen) {
        Minecraft mc = Minecraft.getInstance();
        return enabled() && mc.level != null && mc.getConnection() != null && MenuCapture.kind(screen.getMenu()) != null;
    }

    public Button widget(AbstractContainerScreen<?> screen) {
        Font font = Minecraft.getInstance().font;
        int w = 16 + Math.max(font.width(COPY), Math.max(font.width("Copied"), font.width("Failed")));
        CopyButton button = new CopyButton(w, screen);
        button.place();
        return button;
    }

    private void copy(AbstractContainerScreen<?> screen, CopyButton button) {
        MenuSnapshot snap = MenuCapture.take(screen);
        Copier.Report report = Copier.menu(snap);
        if (report.error() != null) {
            ChatUtils.sendMsg(0, "Copy", ChatFormatting.LIGHT_PURPLE, Component.literal(report.error()).withStyle(ChatFormatting.RED));
            button.flash(false);
            return;
        }
        ChatUtils.sendMsg(0, "Copy", ChatFormatting.LIGHT_PURPLE, Copier.describe(report.wrote() ? "Menu copied" : "Nothing was copied", report));
        button.flash(report.wrote());
    }

    private Prefs prefs() {
        if (prefs != null) return prefs;
        Prefs loaded = null;
        Path file = file();
        if (Files.isRegularFile(file)) {
            try {
                loaded = GSON.fromJson(Files.readString(file, StandardCharsets.UTF_8), Prefs.class);
            } catch (Throwable t) {
                Hontun.LOG.warn("[Hontun] Could not read {}: {}", file, t.toString());
            }
        }
        prefs = loaded == null ? new Prefs() : loaded;
        return prefs;
    }

    private void save() {
        Path file = file();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(prefs()), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Hontun.LOG.warn("[Hontun] Could not save {}: {}", file, e.toString());
        }
    }

    private static Path file() {
        return CopyStore.root().resolve(".state").resolve("menu-button.json");
    }

    private static final class CopyButton extends Button.Plain {
        private final AbstractContainerScreen<?> screen;
        private long flashUntil;

        CopyButton(int w, AbstractContainerScreen<?> screen) {
            super(0, 0, w, HEIGHT, Component.literal(COPY), b -> INSTANCE.copy(screen, (CopyButton) b), DEFAULT_NARRATION);
            this.screen = screen;
            setTooltip(Tooltip.create(Component.literal("Saves this menu as DeluxeMenus and zMenu configs")));
        }

        void place() {
            ContainerScreenAccessor a = (ContainerScreenAccessor) screen;
            int w = getWidth();
            int x = a.hontun$leftPos() + a.hontun$imageWidth() + GAP;
            int y = a.hontun$topPos();
            if (x + w > screen.width - GAP) {
                x = a.hontun$leftPos() - GAP - w;
                if (x < GAP) {
                    x = screen.width - GAP - w;
                    y = GAP;
                }
            }
            if (x != getX() || y != getY()) setPosition(x, y);
        }

        void flash(boolean ok) {
            setMessage(Component.literal(ok ? "Copied" : "Failed"));
            flashUntil = System.nanoTime() + FLASH_NANOS;
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float pt) {
            place();
            if (flashUntil != 0 && System.nanoTime() - flashUntil > 0) {
                flashUntil = 0;
                setMessage(Component.literal(COPY));
            }
            super.extractContents(g, mouseX, mouseY, pt);
        }
    }
}
