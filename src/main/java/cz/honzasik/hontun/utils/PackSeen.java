package cz.honzasik.hontun.utils;

import cz.honzasik.hontun.serverlog.LogModel;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.equipment.Equippable;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class PackSeen {
    public static final PackSeen INSTANCE = new PackSeen();

    public record Item(String model, List<Float> floats, List<Boolean> flags, List<String> strings, String material, Component name, String asset, String slot) {}

    private static final int EVERY = 10;
    private static final int MAX = 4096;
    private static final int MAX_SLOTS = 512;
    private static final int MAX_TITLE = 40;
    private static final int MAX_NAME = 200;
    private static final Map<String, String> SEEN = new LinkedHashMap<>();
    private static final Map<String, Item> ITEMS = new LinkedHashMap<>();

    private int ticks;

    private PackSeen() {}

    public static synchronized void clear() {
        SEEN.clear();
        ITEMS.clear();
    }

    public static synchronized List<Item> items() {
        return List.copyOf(ITEMS.values());
    }

    public static synchronized String where(String key) {
        return key == null ? null : SEEN.get(key);
    }

    private static synchronized void put(String key, String where) {
        SEEN.remove(key);
        if (SEEN.size() >= MAX) SEEN.remove(SEEN.keySet().iterator().next());
        SEEN.put(key, where);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (++ticks < EVERY) return;
        ticks = 0;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        try {
            if (!(mc.gui.screen() instanceof AbstractContainerScreen<?> screen)) {
                Inventory inventory = mc.player.getInventory();
                for (int i = 0; i < inventory.getContainerSize(); i++) saw(inventory.getItem(i), "in your inventory");
                return;
            }
            String title = title(screen.getTitle().getString());
            int n = 0;
            for (Slot slot : screen.getMenu().slots) {
                if (n++ >= MAX_SLOTS) break;
                saw(slot.getItem(), slot.container instanceof Inventory ? "in your inventory" : "in " + title + ", slot " + slot.getContainerSlot());
            }
        } catch (Throwable ignored) {
        }
    }

    private static void saw(ItemStack stack, String where) {
        if (stack.isEmpty() || stack.getComponentsPatch().isEmpty()) return;
        String key = PackOrigin.key(stack);
        if (key == null) return;
        put(key, where);
        keep(key, stack);
        int data = key.indexOf('|');
        if (data > 0 && !key.startsWith("minecraft:")) put(key.substring(0, data), where);
    }

    private static synchronized void keep(String key, ItemStack stack) {
        if (ITEMS.containsKey(key) || ITEMS.size() >= MAX) return;
        Identifier model = stack.get(DataComponents.ITEM_MODEL);
        if (model == null) return;
        DataComponentMap own = stack.getComponentsPatch().split().added();
        CustomModelData data = own.getOrDefault(DataComponents.CUSTOM_MODEL_DATA, CustomModelData.EMPTY);
        Component name = own.get(DataComponents.ITEM_NAME);
        if (name == null) name = own.get(DataComponents.CUSTOM_NAME);
        if (name != null && name.getString(MAX_NAME + 1).length() > MAX_NAME) name = null;
        Equippable worn = own.get(DataComponents.EQUIPPABLE);
        String asset = worn == null ? "" : worn.assetId().map(k -> k.identifier().toString()).orElse("");
        ITEMS.put(key, new Item(model.toString(), data.floats(), data.flags(), data.strings(), BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(),
            name, asset, asset.isEmpty() ? "" : worn.slot().getSerializedName().toUpperCase(Locale.ROOT)));
    }

    private static String title(String raw) {
        String s = LogModel.clip(raw.length() > 1024 ? raw.substring(0, 1024) : raw);
        StringBuilder sb = new StringBuilder();
        s.codePoints().filter(c -> !PackGlyphs.hidden(c) && !Character.isISOControl(c)).forEach(sb::appendCodePoint);
        String clean = sb.toString().replaceAll("§.?", "").replaceAll("\\s+", " ").strip();
        if (clean.isEmpty()) return "a menu";
        return clean.length() > MAX_TITLE ? clean.substring(0, MAX_TITLE).strip() + "…" : clean;
    }
}
