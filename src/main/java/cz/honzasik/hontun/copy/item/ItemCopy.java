package cz.honzasik.hontun.copy.item;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.CopyStore;
import cz.honzasik.hontun.inspect.Out;
import cz.honzasik.hontun.mixin.client.container.ContainerScreenAccessor;
import cz.honzasik.hontun.mixin.client.copy.RecipeBookComponentAccessor;
import cz.honzasik.hontun.mixin.client.copy.RecipeBookScreenAccessor;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.events.meteor.MouseClickEvent;
import meteordevelopment.meteorclient.events.render.Render3DEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.renderer.ShapeMode;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.meteorclient.utils.render.color.Color;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.AbstractRecipeBookScreen;
import net.minecraft.client.gui.screens.recipebook.RecipeBookComponent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public final class ItemCopy {
    public static final ItemCopy INSTANCE = new ItemCopy();

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final Color SIDE = new Color(80, 160, 255, 35);
    private static final Color LINE = new Color(80, 160, 255, 255);
    private static final String HOVER = "Hover over an item to copy it.";
    private static final int MAX_COUNT = 99;
    private static boolean initialized;

    private static final class Prefs {
        boolean enabled;
    }

    private Prefs prefs;
    private ItemEntity aimedItem;
    private LivingEntity aimedLiving;

    private ItemCopy() {}

    public static void init() {
        if (initialized) return;
        initialized = true;
        INSTANCE.prefs();
        MeteorClient.EVENT_BUS.subscribe(INSTANCE);
        MeteorClient.EVENT_BUS.subscribe(MenuFreeze.INSTANCE);
    }

    public boolean enabled() {
        return prefs().enabled;
    }

    public void setEnabled(boolean on) {
        Prefs p = prefs();
        if (p.enabled != on) {
            p.enabled = on;
            save();
        }
        if (!on) {
            aimedItem = null;
            aimedLiving = null;
            MenuFreeze.INSTANCE.unfreeze();
        }
        send(on ? onMessage() : Out.header("Item copy off"));
    }

    public void toggle() {
        setEnabled(!enabled());
    }

    public void copyHeld() {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        copy(held(player), "You are not holding an item.");
    }

    public void loadLast() {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.gameMode == null) return;
        if (!player.hasInfiniteMaterials()) {
            warn("Loading an item only works in creative mode.");
            return;
        }
        ItemStack last = ItemChest.get().last();
        if (last == null || last.isEmpty()) {
            warn("Nothing was copied yet.");
            return;
        }
        Inventory inventory = player.getInventory();
        int slot = freeSlot(inventory);
        if (slot < 0) {
            warn("Your inventory is full.");
            return;
        }
        ItemStack stack = last.copy();
        if (!stack.isItemEnabled(player.level().enabledFeatures())) {
            warn("This item is turned off on this server.");
            return;
        }
        int had = stack.getCount();
        if (had > stack.getMaxStackSize()) stack.setCount(stack.getMaxStackSize());
        inventory.setItem(slot, stack);
        mc.gameMode.handleCreativeModeItemAdd(stack.copy(), slot < Inventory.getSelectionSize() ? 36 + slot : slot);
        player.inventoryMenu.broadcastChanges();
        MutableComponent line = Out.header("Loaded ").append(stack.getDisplayName()).append(Out.value(" x" + stack.getCount()));
        if (had > stack.getCount()) line.append(Out.sep()).append(Out.text("cut from x" + had + " to the stack limit"));
        send(line);
    }

    void copy(ItemStack stack, String nothing) {
        if (stack == null || stack.isEmpty()) {
            warn(nothing);
            return;
        }
        ItemStack copy = stack.copy();
        int sent = copy.getCount();
        if (sent > MAX_COUNT) copy.setCount(MAX_COUNT);
        ItemChest.Stored at = ItemChest.get().add(copy);
        if (!at.ok()) {
            send(Component.literal(at.problem()).withStyle(ChatFormatting.RED));
            return;
        }
        MutableComponent line = Out.header("Copied ").append(copy.getDisplayName()).append(Out.value(" x" + copy.getCount()))
                .append(Out.sep()).append(Out.text("page " + at.page() + ", slot " + at.slot()));
        if (sent > MAX_COUNT) line.append(Out.sep()).append(Out.text("the server sent x" + sent + ", an item holds at most " + MAX_COUNT));
        send(line);
    }

    static boolean itemChest(Screen screen) {
        return screen != null && !(screen instanceof EquipmentScreen)
                && screen.getClass().getPackageName().equals(ItemCopy.class.getPackageName());
    }

    static boolean typing(Screen screen) {
        if (screen == null) return false;
        if (screen instanceof AbstractRecipeBookScreen<?> book) {
            RecipeBookComponent<?> recipes = ((RecipeBookScreenAccessor) book).hontun$recipeBook();
            EditBox search = recipes == null ? null : ((RecipeBookComponentAccessor) recipes).hontun$searchBox();
            if (recipes != null && recipes.isVisible() && search != null && search.canConsumeInput()) return true;
        }
        GuiEventListener focused = screen.getFocused();
        for (int depth = 0; focused != null && depth < 8; depth++) {
            if (focused instanceof EditBox box) return box.canConsumeInput();
            if (!(focused instanceof ContainerEventHandler parent)) break;
            focused = parent.getFocused();
        }
        for (GuiEventListener child : screen.children()) {
            if (child instanceof EditBox box && box.canConsumeInput()) return true;
        }
        return false;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getInstance();
        boolean copyKey = ItemKeys.drain(ItemKeys.COPY);
        boolean showKey = ItemKeys.drain(ItemKeys.SHOW);
        if (!enabled() || mc.player == null || mc.level == null || mc.gui.screen() != null) {
            aimedItem = null;
            aimedLiving = null;
            return;
        }
        aimedItem = ItemAim.item(1.0f);
        aimedLiving = ItemAim.living(1.0f);
        if (copyKey) {
            ItemStack stack = aimedItem != null ? aimedItem.getItem() : held(mc.player);
            copy(stack, "Nothing to copy. Look at a dropped item or hold one.");
        }
        if (showKey) {
            if (aimedLiving == null) warn("Look at a player or mob to see its equipment.");
            else mc.gui.setScreen(new EquipmentScreen(aimedLiving));
        }
    }

    @EventHandler
    private void onRender(Render3DEvent event) {
        if (!enabled() || Minecraft.getInstance().gui.screen() != null) return;
        if (ItemAim.valid(aimedItem)) event.renderer.box(ItemAim.box(aimedItem, event.tickDelta), SIDE, LINE, ShapeMode.Both, 0);
        if (ItemAim.valid(aimedLiving)) event.renderer.box(ItemAim.box(aimedLiving, event.tickDelta), SIDE, LINE, ShapeMode.Both, 0);
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onKey(KeyInputEvent event) {
        if (event.action != KeyAction.Press || !enabled() || !ItemKeys.COPY.matches(event.input)) return;
        if (copyInScreen()) event.cancel();
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onMouse(MouseClickEvent event) {
        if (event.action != KeyAction.Press || !enabled() || !ItemKeys.COPY.matchesMouse(event.click)) return;
        if (!copyInScreen()) return;
        if (Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen) {
            ((ContainerScreenAccessor) screen).hontun$setSkipNextRelease(true);
        }
        event.cancel();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        aimedItem = null;
        aimedLiving = null;
    }

    private boolean copyInScreen() {
        if (!(Minecraft.getInstance().gui.screen() instanceof AbstractContainerScreen<?> screen)) return false;
        if (itemChest(screen) || typing(screen)) return false;
        Slot slot = ((ContainerScreenAccessor) screen).hontun$hoveredSlot();
        copy(slot == null ? ItemStack.EMPTY : slot.getItem(), HOVER);
        return true;
    }

    private static ItemStack held(LocalPlayer player) {
        ItemStack stack = player.getMainHandItem();
        return stack.isEmpty() ? player.getOffhandItem() : stack;
    }

    private static int freeSlot(Inventory inventory) {
        int hotbar = Inventory.getSelectionSize();
        int selected = inventory.getSelectedSlot();
        if (selected >= 0 && selected < hotbar && inventory.getItem(selected).isEmpty()) return selected;
        for (int i = 0; i < hotbar; i++) {
            if (inventory.getItem(i).isEmpty()) return i;
        }
        for (int i = hotbar; i < Inventory.INVENTORY_SIZE; i++) {
            if (inventory.getItem(i).isEmpty()) return i;
        }
        return -1;
    }

    private static MutableComponent onMessage() {
        return Out.header("Item copy on").append(Out.sep())
                .append(Out.value(ItemKeys.COPY.getTranslatedKeyMessage().getString())).append(Out.text(" copies an item, "))
                .append(Out.value(ItemKeys.SHOW.getTranslatedKeyMessage().getString())).append(Out.text(" shows equipment"));
    }

    private static void warn(String text) {
        send(Component.literal(text).withStyle(ChatFormatting.YELLOW));
    }

    private static void send(Component message) {
        ChatUtils.sendMsg(0, "Copy", ChatFormatting.LIGHT_PURPLE, message);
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
        return CopyStore.root().resolve(".state").resolve("item-copy.json");
    }
}
