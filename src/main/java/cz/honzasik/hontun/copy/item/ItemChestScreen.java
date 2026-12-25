package cz.honzasik.hontun.copy.item;

import com.mojang.blaze3d.platform.InputConstants;
import cz.honzasik.hontun.gui.widget.HontunContainers;
import cz.honzasik.hontun.gui.widget.TerminalWidgets;
import cz.honzasik.hontun.utils.HontunFont;
import cz.honzasik.hontun.utils.HontunTheme;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.Container;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class ItemChestScreen extends ContainerScreen {
    private static final Identifier BACKGROUND = Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int ROWS = ItemChestMenu.ROWS;
    private static final int PANEL_WIDTH = 87;
    private static final int ERROR_COLOR = 0xFFFF5555;
    private static final int LABEL_COLOR = 0xFF404040;
    private static final Component PAGE_NAME = Component.literal("Page name");
    private static final String LOCK_TOOLTIP = "While locked, items cannot move between the chest and your inventory. "
        + "Forced on outside creative mode, because the server cannot be told about the change.";

    private static int page;

    private final ItemChestMenu chestMenu;
    private final InventorySync inventorySync = new InventorySync();
    private ItemChestPage contents = ItemChestPage.unloaded();
    private boolean suppressSave = true;

    private EditBox nameField;
    private EditBox pageField;
    private Button previousButton;
    private Button nextButton;
    private Button previousJumpButton;
    private Button nextJumpButton;
    private Button lockButton;
    private int previousJumpTarget = -1;
    private int nextJumpTarget = -1;

    private ItemChestScreen(ItemChestMenu menu) {
        super(menu, Minecraft.getInstance().player.getInventory(), Component.literal("Item chest"));
        this.chestMenu = menu;
    }

    static void open() {
        open(page);
    }

    static void open(int target) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        page = clamp(target);
        if (mc.gui.screen() instanceof ItemChestScreen screen) {
            screen.loadPage();
        } else {
            mc.gui.setScreen(new ItemChestScreen(new ItemChestMenu(mc.player.getInventory())));
            store().warnIfCorrupt();
        }
    }

    static void refresh(int changedPage) {
        if (Minecraft.getInstance().gui.screen() instanceof ItemChestScreen screen) screen.onExternalChange(changedPage);
    }

    private static ItemChestStore store() {
        return ItemChest.get().store();
    }

    private static int clamp(int target) {
        return Math.max(0, Math.min(target, ItemChestStore.PAGES - 1));
    }

    private void onExternalChange(int changedPage) {
        if (changedPage != page || !contents.isLoaded()) return;
        ItemChestPage latest = store().cachedOrNull(page);
        if (latest == null || !latest.isLoaded()) return;
        contents = latest;
        applyContents();
    }

    private void loadPage() {
        int requested = page;
        suppressSave = true;
        contents = ItemChestPage.unloaded();
        applyContents();

        store().getPage(requested).thenAccept(loaded -> minecraft.execute(() -> {
            if (page != requested || minecraft.gui.screen() != this) return;
            ItemChestPage latest = store().cachedOrNull(requested);
            contents = latest != null && latest.isLoaded() ? latest : loaded;
            applyContents();
            suppressSave = false;
            if (contents.isLoaded() && !contents.isWritable()) {
                String problem = contents.status() == ItemChestPage.Status.NOT_READABLE
                    ? " could not be read right now. Click Reload page to try again."
                    : " was written by a newer Minecraft version and is read only.";
                ItemChest.say(Component.literal("Page " + (requested + 1) + problem).withStyle(ChatFormatting.RED));
            }
        }));

        if (nameField != null) {
            nameField.setValue(store().nameOf(page));
            nameField.setTextColor(EditBox.DEFAULT_TEXT_COLOR);
            pageField.setValue(String.valueOf(page + 1));
            updateNavigation();
        }
    }

    private void applyContents() {
        Container container = chestMenu.container();
        ItemStack[] items = contents.copyItems();
        for (int slot = 0; slot < ItemChestPage.SIZE; slot++) {
            container.setItem(slot, contents.isSlotLocked(slot) ? unreadablePlaceholder() : items[slot]);
        }
        chestMenu.setLockedSlots(this::isSlotLocked);
    }

    private static ItemStack unreadablePlaceholder() {
        ItemStack stack = new ItemStack(Items.BARRIER);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Unreadable item")
            .withStyle(ChatFormatting.RED)
            .withStyle(style -> style.withItalic(false)));
        stack.set(DataComponents.LORE, new ItemLore(List.of(Component.literal("This item needs data from another server. It is kept unchanged.")
            .withStyle(ChatFormatting.GRAY)
            .withStyle(style -> style.withItalic(false)))));
        return stack;
    }

    @Override
    protected void init() {
        super.init();
        clearWidgets();
        leftPos += PANEL_WIDTH / 2;

        int panelX = leftPos - PANEL_WIDTH;
        int panelY = topPos;

        nameField = new EditBox(font, panelX, panelY, 83, 16, PAGE_NAME) {
            @Override
            public void setFocused(boolean focused) {
                boolean wasFocused = isFocused();
                super.setFocused(focused);
                if (wasFocused && !focused) commitName();
            }
        };
        nameField.setMaxLength(ItemChestStore.MAX_PAGE_NAME_LENGTH);
        nameField.setHint(PAGE_NAME);
        nameField.setValue(store().nameOf(page));
        nameField.setResponder(value -> nameField.setTextColor(isNameRefused(value) ? ERROR_COLOR : EditBox.DEFAULT_TEXT_COLOR));
        addRenderableWidget(nameField);

        previousButton = addRenderableWidget(Button.builder(Component.literal("<"), button -> goTo(page - 1))
            .bounds(panelX, panelY + 20, 20, 20)
            .tooltip(Tooltip.create(Component.literal("Previous page (Page Down)")))
            .build());

        pageField = new EditBox(font, panelX + 24, panelY + 22, 35, 16, Component.literal("Page")) {
            @Override
            public void setFocused(boolean focused) {
                boolean wasFocused = isFocused();
                super.setFocused(focused);
                if (wasFocused && !focused) commitPageField();
            }
        };
        pageField.setMaxLength(String.valueOf(ItemChestStore.PAGES).length());
        pageField.setValue(String.valueOf(page + 1));
        addRenderableWidget(pageField);

        nextButton = addRenderableWidget(Button.builder(Component.literal(">"), button -> goTo(page + 1))
            .bounds(panelX + 63, panelY + 20, 20, 20)
            .tooltip(Tooltip.create(Component.literal("Next page (Page Up)")))
            .build());

        previousJumpButton = addRenderableWidget(Button.builder(Component.literal("<<"), button -> goTo(previousJumpTarget))
            .bounds(panelX, panelY + 44, 39, 20)
            .tooltip(Tooltip.create(Component.literal("Jump to the previous page with items or a name (Shift + Page Down)")))
            .build());

        nextJumpButton = addRenderableWidget(Button.builder(Component.literal(">>"), button -> goTo(nextJumpTarget))
            .bounds(panelX + 44, panelY + 44, 39, 20)
            .tooltip(Tooltip.create(Component.literal("Jump to the next page with items or a name (Shift + Page Up)")))
            .build());

        lockButton = addRenderableWidget(Button.builder(lockButtonLabel(), button -> {
                if (!canUnlock()) return;
                ItemChest.get().setLockSlots(!ItemChest.get().lockSlots());
                button.setMessage(lockButtonLabel());
            })
            .bounds(panelX, panelY + 68, 83, 20)
            .tooltip(Tooltip.create(Component.literal(LOCK_TOOLTIP)))
            .build());
        lockButton.active = canUnlock();

        addRenderableWidget(Button.builder(Component.literal("Reload page"), button ->
                store().reloadPage(page).thenRun(() -> minecraft.execute(this::loadPage)))
            .bounds(panelX, panelY + 92, 83, 20)
            .build());

        addRenderableWidget(Button.builder(Component.literal("Clear page"), button -> confirmClear())
            .bounds(panelX, panelY + 116, 83, 20)
            .build());

        loadPage();
    }

    private static Component lockButtonLabel() {
        return Component.literal(ItemChest.get().lockSlots() ? "Unlock slots" : "Lock slots");
    }

    private void updateNavigation() {
        int maxPage = ItemChestStore.PAGES - 1;
        int[] jumps = store().nearestPagesOfInterest(page);
        previousJumpTarget = jumps[0] == -1 ? (page == 0 ? -1 : 0) : jumps[0];
        nextJumpTarget = jumps[1] == -1 ? (page == maxPage ? -1 : maxPage) : jumps[1];

        previousButton.active = page > 0;
        nextButton.active = page < maxPage;
        previousJumpButton.active = previousJumpTarget != -1;
        nextJumpButton.active = nextJumpTarget != -1;
        lockButton.active = canUnlock();
    }

    private void goTo(int target) {
        if (target < 0 || target == page) return;
        commitName();
        open(target);
    }

    private void commitName() {
        if (nameField == null) return;
        String value = nameField.getValue().trim();
        if (!store().setName(page, value)) {
            ItemChest.say(ItemChestStore.isNumericName(value)
                ? Component.literal("A page name cannot be just a number.").withStyle(ChatFormatting.RED)
                : Component.literal("Another page is already called ").withStyle(ChatFormatting.RED)
                    .append(Component.literal(value).withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(".").withStyle(ChatFormatting.RED)));
            nameField.setValue(store().nameOf(page));
        }
        nameField.setTextColor(EditBox.DEFAULT_TEXT_COLOR);
    }

    private boolean isNameRefused(String value) {
        String name = value.trim();
        return !name.isEmpty() && (ItemChestStore.isNumericName(name) || store().isNameTakenByOther(name, page));
    }

    private void commitPageField() {
        try {
            int target = clamp(Integer.parseInt(pageField.getValue().trim()) - 1);
            if (target != page) {
                goTo(target);
                return;
            }
        } catch (NumberFormatException ignored) {
        }
        pageField.setValue(String.valueOf(page + 1));
    }

    private void confirmClear() {
        ItemStack parked = chestMenu.getCarried();
        chestMenu.setCarried(ItemStack.EMPTY);
        boolean[] answered = new boolean[1];
        minecraft.gui.setScreen(new ConfirmScreen(confirmed -> {
                answered[0] = true;
                if (confirmed) {
                    chestMenu.container().clearContent();
                    contents = ItemChestPage.empty();
                    save();
                }
                chestMenu.setCarried(parked);
                minecraft.gui.setScreen(this);
            },
            Component.literal("Are you sure?"),
            Component.literal("This permanently deletes every item on this page."),
            Component.literal("Delete items"),
            Component.literal("Cancel")) {
            @Override
            public void removed() {
                super.removed();
                if (answered[0]) return;
                chestMenu.setCarried(parked);
                returnCarriedStack();
            }
        });
    }

    private boolean isLockedMode() {
        return ItemChest.get().lockSlots() || !canUnlock();
    }

    private boolean canUnlock() {
        return minecraft.player != null && minecraft.player.hasInfiniteMaterials();
    }

    private boolean isSlotLocked(int containerSlot) {
        return contents.isSlotLocked(containerSlot) || !contents.isWritable();
    }

    private boolean allowClick(Slot slot, ContainerInput input) {
        if (!contents.isLoaded() || !contents.isWritable()) return false;
        if (input == ContainerInput.QUICK_CRAFT && slot == null) return true;
        if (!isLockedMode()) return true;
        if (!chestMenu.isContainerSlot(slot)) return false;
        return switch (input) {
            case PICKUP, PICKUP_ALL, QUICK_CRAFT, CLONE -> true;
            default -> false;
        };
    }

    @Override
    protected void slotClicked(Slot slot, int slotId, int button, ContainerInput input) {
        if (slot != null) slotId = slot.index;
        else if (input != ContainerInput.QUICK_CRAFT) return;
        if (input == ContainerInput.THROW || !allowClick(slot, input)) return;
        ItemStack stuck = unsavable(slot, button, input);
        if (!stuck.isEmpty()) {
            ItemChest.say(Component.literal(ItemNbt.problem(stuck)).withStyle(ChatFormatting.RED));
            return;
        }

        chestMenu.setGatherFromChestOnly(isLockedMode());
        chestMenu.clicked(slotId, button, input, minecraft.player);
        List<ItemStack> leftovers = new ArrayList<>();
        inventorySync.push(leftovers::add);
        settle(leftovers);
    }

    private ItemStack unsavable(Slot slot, int button, ContainerInput input) {
        if (slot != null && !chestMenu.isContainerSlot(slot) && !chestMenu.savable(slot.getItem())) return slot.getItem();
        if (input != ContainerInput.SWAP) return ItemStack.EMPTY;
        ItemStack swapped = minecraft.player.getInventory().getItem(button);
        return chestMenu.savable(swapped) ? ItemStack.EMPTY : swapped;
    }

    private void returnCarriedStack() {
        ItemStack carried = chestMenu.getCarried();
        if (carried.isEmpty()) return;
        chestMenu.setCarried(ItemStack.EMPTY);
        List<ItemStack> leftovers = new ArrayList<>();
        leftovers.add(carried);
        inventorySync.push(leftovers::add);
        settle(leftovers);
    }

    private void settle(List<ItemStack> leftovers) {
        List<ItemStack> pieces = new ArrayList<>();
        for (ItemStack stack : leftovers) {
            while (stack.getCount() > ItemNbt.MAX_COUNT) pieces.add(stack.split(ItemNbt.MAX_COUNT));
            if (!stack.isEmpty()) pieces.add(stack);
        }
        pieces.removeIf(this::putBack);
        save();
        for (ItemStack stack : pieces) {
            ItemChest.Stored kept = store().keep(stack);
            if (!kept.ok()) {
                ItemChest.say(Component.literal("The held item could not be put back. " + kept.problem()).withStyle(ChatFormatting.RED));
            }
        }
    }

    private boolean putBack(ItemStack stack) {
        if (!chestMenu.savable(stack)) return false;
        Container container = chestMenu.container();
        for (int slot = 0; slot < container.getContainerSize(); slot++) {
            if (container.getItem(slot).isEmpty() && !isSlotLocked(slot)) {
                container.setItem(slot, stack);
                return true;
            }
        }
        return false;
    }

    private void save() {
        if (suppressSave || !contents.isWritable()) return;
        Container container = chestMenu.container();
        ItemStack[] items = new ItemStack[ItemChestPage.SIZE];
        Map<Integer, CompoundTag> unreadable = new HashMap<>(contents.unreadable());
        for (int slot = 0; slot < ItemChestPage.SIZE; slot++) {
            items[slot] = unreadable.containsKey(slot) ? ItemStack.EMPTY : container.getItem(slot).copy();
        }
        contents = new ItemChestPage(items, unreadable, ItemChestPage.Status.OK);
        store().savePage(page, contents);
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        if (nameField.isFocused() || pageField.isFocused()) {
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) {
                setFocused(null);
                return true;
            }
            if (nameField.keyPressed(event) || pageField.keyPressed(event)) return true;
            if (event.key() != InputConstants.KEY_ESCAPE) return true;
        }

        if (event.key() == InputConstants.KEY_PAGEDOWN) {
            goTo(event.hasShiftDown() ? previousJumpTarget : page - 1);
            return true;
        }
        if (event.key() == InputConstants.KEY_PAGEUP) {
            goTo(event.hasShiftDown() ? nextJumpTarget : page + 1);
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public void removed() {
        commitName();
        returnCarriedStack();
        super.removed();
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        extractTransparentBackground(graphics);
        minecraft.gui.hud.extractDeferredSubtitles();
        if (HontunTheme.restyleEnabled()) {
            HontunContainers.draw(graphics, this, leftPos, topPos);
            return;
        }
        graphics.blit(RenderPipelines.GUI_TEXTURED, BACKGROUND, leftPos, topPos,
            0.0F, 0.0F, imageWidth, ROWS * 18 + 17, 256, 256);
        graphics.blit(RenderPipelines.GUI_TEXTURED, BACKGROUND, leftPos, topPos + ROWS * 18 + 17,
            0.0F, 126.0F, imageWidth, 96, 256, 256);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Component title = Component.empty().append(this.title).append(" (" + (page + 1) + ")");
        if (store().isBusy(page)) title = Component.empty().append(title).append("*");
        Component inventory = playerInventoryTitle;
        int titleColor = LABEL_COLOR;
        int inventoryColor = LABEL_COLOR;
        if (HontunTheme.restyleEnabled()) {
            title = HontunFont.apply(title);
            inventory = HontunFont.apply(inventory);
            titleColor = 0xFF000000 | (HontunTheme.terminal() ? TerminalWidgets.fg() : HontunTheme.textLight());
            inventoryColor = 0xFF000000 | (HontunTheme.terminal() ? TerminalWidgets.dim() : HontunTheme.subtext1());
        }
        graphics.text(font, title, titleLabelX, titleLabelY, titleColor, false);
        graphics.text(font, inventory, inventoryLabelX, inventoryLabelY, inventoryColor, false);
    }

    @Override
    protected void containerTick() {
        updateNavigation();
    }

    @Override
    public boolean isPauseScreen() {
        return true;
    }
}
