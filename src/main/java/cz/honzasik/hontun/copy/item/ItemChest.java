package cz.honzasik.hontun.copy.item;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.CopyStore;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ItemChest {
    private static final ItemChest INSTANCE = new ItemChest();
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static boolean initialized;

    public record Stored(int page, int slot, String problem) {
        static Stored at(int page, int slot) {
            return new Stored(page, slot, null);
        }

        static Stored failed(String problem) {
            return new Stored(0, 0, problem);
        }

        public boolean ok() {
            return problem == null;
        }
    }

    private static final class Prefs {
        boolean lockSlots = true;
    }

    private final ItemChestStore store = new ItemChestStore(CopyStore.root().resolve("items"));
    private Prefs prefs;

    private ItemChest() {}

    public static ItemChest get() {
        return INSTANCE;
    }

    public Stored add(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return Stored.failed("There is no item to copy.");
        return store.add(stack);
    }

    public ItemStack last() {
        return store.last();
    }

    public void open() {
        Minecraft mc = Minecraft.getInstance();
        mc.schedule(() -> {
            if (mc.player != null) ItemChestScreen.open();
        });
    }

    public static void init() {
        if (initialized) return;
        initialized = true;
        MeteorClient.EVENT_BUS.subscribe(INSTANCE);
        Runtime.getRuntime().addShutdownHook(new Thread(INSTANCE.store::shutdown, "Hontun-ItemChest-save"));
    }

    ItemChestStore store() {
        return store;
    }

    boolean lockSlots() {
        return prefs().lockSlots;
    }

    void setLockSlots(boolean lockSlots) {
        Prefs current = prefs();
        if (current.lockSlots == lockSlots) return;
        current.lockSlots = lockSlots;
        Path file = prefsFile();
        try {
            Files.createDirectories(file.getParent());
            Files.writeString(file, GSON.toJson(current), StandardCharsets.UTF_8);
        } catch (IOException e) {
            Hontun.LOG.warn("[Hontun] Could not save {}: {}", file, e.toString());
        }
    }

    private Prefs prefs() {
        if (prefs != null) return prefs;
        Prefs loaded = null;
        Path file = prefsFile();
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

    private Path prefsFile() {
        return store.folder().resolve("lock_slots.json");
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        store.session();
    }

    static void say(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (!mc.isSameThread()) {
            mc.execute(() -> say(message));
            return;
        }
        ChatUtils.sendMsg(0, "Copy", ChatFormatting.LIGHT_PURPLE, message);
    }
}
