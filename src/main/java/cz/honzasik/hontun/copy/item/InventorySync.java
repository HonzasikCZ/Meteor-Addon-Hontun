package cz.honzasik.hontun.copy.item;

import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.NonNullList;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.item.ItemStack;

import java.util.function.Consumer;

final class InventorySync {
    private static final int MAIN_SLOTS = 36;
    private static final int TRACKED_SLOTS = MAIN_SLOTS + 1;

    private final NonNullList<ItemStack> serverSide = NonNullList.withSize(TRACKED_SLOTS, ItemStack.EMPTY);

    InventorySync() {
        reset();
    }

    void reset() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        Inventory inventory = player.getInventory();
        for (int i = 0; i < TRACKED_SLOTS; i++) serverSide.set(i, inventory.getItem(inventoryIndex(i)).copy());
    }

    void push(Consumer<ItemStack> leftover) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) return;
        if (!player.hasInfiniteMaterials()) {
            reset();
            return;
        }
        Inventory inventory = player.getInventory();
        FeatureFlagSet features = player.level().enabledFeatures();
        for (int i = 0; i < TRACKED_SLOTS; i++) {
            int index = inventoryIndex(i);
            ItemStack current = inventory.getItem(index);
            if (ItemStack.matches(current, serverSide.get(i))) continue;
            if (!current.isEmpty() && !current.isItemEnabled(features)) {
                inventory.setItem(index, ItemStack.EMPTY);
                if (!serverSide.get(i).isEmpty()) mc.gameMode.handleCreativeModeItemAdd(ItemStack.EMPTY, menuSlot(i));
                serverSide.set(i, ItemStack.EMPTY);
                leftover.accept(current);
                continue;
            }
            if (current.getCount() > current.getMaxStackSize()) {
                leftover.accept(current.split(current.getCount() - current.getMaxStackSize()));
            }
            mc.gameMode.handleCreativeModeItemAdd(current.copy(), menuSlot(i));
            serverSide.set(i, current.copy());
        }
    }

    private static int inventoryIndex(int tracked) {
        return tracked < MAIN_SLOTS ? tracked : Inventory.SLOT_OFFHAND;
    }

    private static int menuSlot(int tracked) {
        if (tracked < 9) return InventoryMenu.USE_ROW_SLOT_START + tracked;
        return tracked < MAIN_SLOTS ? tracked : InventoryMenu.SHIELD_SLOT;
    }
}
