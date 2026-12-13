package cz.honzasik.hontun.utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import cz.honzasik.hontun.Hontun;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

public final class SlotId {
    public static final SlotId INSTANCE = new SlotId();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

    private static final class Prefs {
        boolean enabled = true;
    }

    private Prefs prefs;

    private SlotId() {}

    public boolean enabled() {
        return prefs().enabled;
    }

    public void setEnabled(boolean on) {
        prefs().enabled = on;
        save();
    }

    public boolean toggle() {
        boolean next = !enabled();
        setEnabled(next);
        return next;
    }

    public List<Component> appendItem(List<Component> original, int slotId) {
        List<Component> out = new ArrayList<>(original);
        out.add(Component.empty());
        out.add(Component.literal("Slot ID: " + slotId).withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    public MutableComponent emptySlot(int slotId) {
        return Component.literal("Empty Slot").withStyle(ChatFormatting.GRAY)
            .append(Component.literal("\nSlot ID: " + slotId).withStyle(ChatFormatting.DARK_GRAY));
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
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not save {}: {}", file, t.toString());
        }
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve("hontun").resolve(".state").resolve("slotid.json");
    }
}
