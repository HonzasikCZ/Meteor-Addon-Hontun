package cz.honzasik.hontun.copy.capture;

import cz.honzasik.hontun.copy.SoundLog;
import cz.honzasik.hontun.copy.StyledText;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public final class MenuCapture {
    public record Kind(String type, int size) {}

    private MenuCapture() {}

    public static Kind kind(AbstractContainerMenu menu) {
        if (menu == null || menu.containerId == 0) return null;
        MenuType<?> type;
        try {
            type = menu.getType();
        } catch (UnsupportedOperationException e) {
            return null;
        }
        Identifier id = BuiltInRegistries.MENU.getKey(type);
        if (id == null || !"minecraft".equals(id.getNamespace())) return null;
        Kind kind = switch (id.getPath()) {
            case "generic_9x1" -> new Kind("CHEST", 9);
            case "generic_9x2" -> new Kind("CHEST", 18);
            case "generic_9x3" -> new Kind("CHEST", 27);
            case "generic_9x4" -> new Kind("CHEST", 36);
            case "generic_9x5" -> new Kind("CHEST", 45);
            case "generic_9x6" -> new Kind("CHEST", 54);
            case "generic_3x3" -> new Kind("DISPENSER", 9);
            case "hopper" -> new Kind("HOPPER", 5);
            case "shulker_box" -> new Kind("SHULKER_BOX", 27);
            case "furnace" -> new Kind("FURNACE", 3);
            case "blast_furnace" -> new Kind("BLAST_FURNACE", 3);
            case "smoker" -> new Kind("SMOKER", 3);
            case "brewing_stand" -> new Kind("BREWING", 5);
            case "anvil" -> new Kind("ANVIL", 3);
            case "beacon" -> new Kind("BEACON", 1);
            case "cartography_table" -> new Kind("CARTOGRAPHY", 3);
            case "crafting" -> new Kind("WORKBENCH", 10);
            case "enchantment" -> new Kind("ENCHANTING", 2);
            case "grindstone" -> new Kind("GRINDSTONE", 3);
            case "loom" -> new Kind("LOOM", 4);
            case "smithing" -> new Kind("SMITHING", 4);
            case "stonecutter" -> new Kind("STONECUTTER", 2);
            default -> null;
        };
        return kind != null && menu.slots.size() >= kind.size() ? kind : null;
    }

    public static MenuSnapshot take(AbstractContainerScreen<?> screen) {
        Kind kind = kind(screen.getMenu());
        if (kind == null) return null;
        List<ItemStack> stacks = new ArrayList<>();
        for (int i = 0; i < kind.size(); i++) stacks.add(screen.getMenu().slots.get(i).getItem());
        return take(screen, stacks);
    }

    public static MenuSnapshot take(AbstractContainerScreen<?> screen, List<ItemStack> stacks) {
        Kind kind = kind(screen.getMenu());
        if (kind == null) return null;
        List<MenuSnapshot.Slot> slots = new ArrayList<>();
        for (int i = 0; i < kind.size() && i < stacks.size(); i++) {
            MenuItemInfo item = MenuItemInfo.of(stacks.get(i));
            if (item != null) slots.add(new MenuSnapshot.Slot(i, item));
        }
        String id = UUID.randomUUID().toString().substring(0, 13);
        return new MenuSnapshot(kind.type(), kind.size(), StyledText.of(screen.getTitle()), List.copyOf(slots), id,
            SoundLog.opening(screen.getMenu().containerId), List.of());
    }
}
