package cz.honzasik.hontun.copy.item;

import net.minecraft.core.HolderLookup;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.util.function.IntPredicate;

final class ItemChestMenu extends ChestMenu {
    static final int ROWS = 6;
    private static final int FAKE_CONTAINER_ID = -2718;

    private final HolderLookup.Provider registries;
    private volatile IntPredicate lockedSlots = slot -> false;
    private boolean gatherFromChestOnly = true;

    ItemChestMenu(Inventory inventory) {
        super(MenuType.GENERIC_9x6, FAKE_CONTAINER_ID, inventory, new PageContainer(ROWS * 9), ROWS);
        registries = inventory.player.registryAccess();
        suppressRemoteUpdates();
        makeContainerSlotsLockable(ROWS * 9);
    }

    private void makeContainerSlotsLockable(int containerSlots) {
        Container container = getContainer();
        for (int i = 0; i < containerSlots; i++) {
            Slot original = slots.get(i);
            Slot replacement = new Slot(container, original.getContainerSlot(), original.x, original.y) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return !lockedSlots.test(getContainerSlot()) && savable(stack);
                }

                @Override
                public boolean mayPickup(Player player) {
                    return !lockedSlots.test(getContainerSlot());
                }

                @Override
                public int getMaxStackSize(ItemStack stack) {
                    return Math.max(super.getMaxStackSize(stack), Math.min(stack.getCount(), getMaxStackSize()));
                }
            };
            replacement.index = original.index;
            slots.set(i, replacement);
        }
    }

    boolean savable(ItemStack stack) {
        return ItemNbt.savable(stack, registries);
    }

    void setLockedSlots(IntPredicate lockedSlots) {
        this.lockedSlots = lockedSlots == null ? slot -> false : lockedSlots;
    }

    void setGatherFromChestOnly(boolean chestOnly) {
        this.gatherFromChestOnly = chestOnly;
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
        return super.canTakeItemForPickAll(carried, target) && (!gatherFromChestOnly || isContainerSlot(target));
    }

    Container container() {
        return getContainer();
    }

    boolean isContainerSlot(Slot slot) {
        return slot != null && slot.container == getContainer();
    }

    private static final class PageContainer extends SimpleContainer {
        PageContainer(int size) {
            super(size);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            getItems().set(slot, stack);
            stack.limitSize(getMaxStackSize());
            setChanged();
        }
    }
}
