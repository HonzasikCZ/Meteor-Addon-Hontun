package cz.honzasik.hontun.copy.item;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;

import java.util.Arrays;
import java.util.Map;

record ItemChestPage(ItemStack[] items, Map<Integer, CompoundTag> unreadable, Status status) {
    static final int SIZE = 54;

    enum Status {
        UNLOADED,
        OK,
        FROM_NEWER_VERSION,
        NOT_READABLE
    }

    private static final ItemChestPage UNLOADED = new ItemChestPage(emptyItems(), Map.of(), Status.UNLOADED);

    ItemChestPage {
        if (items.length != SIZE) throw new IllegalArgumentException("A page holds exactly " + SIZE + " slots");
        for (int i = 0; i < items.length; i++) {
            if (items[i] == null) items[i] = ItemStack.EMPTY;
        }
        unreadable = Map.copyOf(unreadable);
    }

    static ItemStack[] emptyItems() {
        ItemStack[] items = new ItemStack[SIZE];
        Arrays.fill(items, ItemStack.EMPTY);
        return items;
    }

    static ItemChestPage empty() {
        return new ItemChestPage(emptyItems(), Map.of(), Status.OK);
    }

    static ItemChestPage unloaded() {
        return UNLOADED;
    }

    static ItemChestPage fromNewerVersion() {
        return new ItemChestPage(emptyItems(), Map.of(), Status.FROM_NEWER_VERSION);
    }

    static ItemChestPage notReadable() {
        return new ItemChestPage(emptyItems(), Map.of(), Status.NOT_READABLE);
    }

    boolean isLoaded() {
        return status != Status.UNLOADED;
    }

    boolean isWritable() {
        return status == Status.OK;
    }

    boolean isSlotLocked(int slot) {
        return unreadable.containsKey(slot);
    }

    int freeSlot() {
        for (int slot = 0; slot < SIZE; slot++) {
            if (items[slot].isEmpty() && !isSlotLocked(slot)) return slot;
        }
        return -1;
    }

    ItemStack[] copyItems() {
        ItemStack[] copy = new ItemStack[SIZE];
        for (int i = 0; i < SIZE; i++) copy[i] = items[i].copy();
        return copy;
    }
}
