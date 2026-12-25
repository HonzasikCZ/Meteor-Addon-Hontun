package cz.honzasik.hontun.copy.item;

import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.copy.MenuButton;
import cz.honzasik.hontun.mixin.client.container.ContainerScreenAccessor;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.game.OpenScreenEvent;
import meteordevelopment.meteorclient.events.meteor.KeyInputEvent;
import meteordevelopment.meteorclient.events.meteor.MouseClickEvent;
import meteordevelopment.meteorclient.events.meteor.MouseScrollEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.misc.input.KeyAction;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import meteordevelopment.orbit.EventPriority;
import net.minecraft.ChatFormatting;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.PacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundClearDialogPacket;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.game.ClientboundContainerClosePacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetDataPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket;
import net.minecraft.network.protocol.game.ClientboundMountScreenOpenPacket;
import net.minecraft.network.protocol.game.ClientboundOpenBookPacket;
import net.minecraft.network.protocol.game.ClientboundOpenScreenPacket;
import net.minecraft.network.protocol.game.ClientboundOpenSignEditorPacket;
import net.minecraft.network.protocol.game.ClientboundPlaceGhostRecipePacket;
import net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ServerboundContainerButtonClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerSlotStateChangedPacket;
import net.minecraft.network.protocol.game.ServerboundPlaceRecipePacket;
import net.minecraft.network.protocol.game.ServerboundRenameItemPacket;
import net.minecraft.network.protocol.game.ServerboundSelectBundleItemPacket;
import net.minecraft.network.protocol.game.ServerboundSelectTradePacket;
import net.minecraft.network.protocol.game.ServerboundSetBeaconPacket;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class MenuFreeze {
    public static final MenuFreeze INSTANCE = new MenuFreeze();

    private static final int MAX = 4096;
    private static final int HARD_MAX = 65536;
    private static final int GAP = 4;
    private static final int HEIGHT = 20;

    private final Object lock = new Object();
    private final List<Packet<?>> held = new ArrayList<>();
    private volatile boolean frozen;
    private volatile Screen screen;
    private volatile AbstractContainerMenu menu;
    private int generation;
    private boolean overflowQueued;
    private boolean hardQueued;

    private MenuFreeze() {}

    public boolean shows(AbstractContainerScreen<?> s) {
        Minecraft mc = Minecraft.getInstance();
        if (!ItemCopy.INSTANCE.enabled() || mc.player == null || mc.level == null || mc.getConnection() == null) return false;
        if (s instanceof InventoryScreen || s instanceof CreativeModeInventoryScreen || ItemCopy.itemChest(s)) return false;
        AbstractContainerMenu menu = s.getMenu();
        return menu.containerId != 0 && mc.player.containerMenu == menu;
    }

    public Button widget(AbstractContainerScreen<?> s) {
        FreezeButton button = new FreezeButton(s, width(), MenuButton.INSTANCE.shows(s));
        button.place();
        return button;
    }

    public boolean isFrozen(Screen s) {
        return frozen && s != null && s == screen;
    }

    void unfreeze() {
        List<Packet<?>> replay;
        synchronized (lock) {
            if (!frozen) return;
            replay = take();
        }
        replay(replay);
    }

    private void toggle(AbstractContainerScreen<?> s) {
        if (isFrozen(s)) {
            unfreeze();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.player.containerMenu != s.getMenu()) return;
        unfreeze();
        synchronized (lock) {
            held.clear();
            overflowQueued = false;
            hardQueued = false;
            generation++;
            screen = s;
            menu = s.getMenu();
            frozen = true;
        }
    }

    private int heldCount() {
        synchronized (lock) {
            return held.size();
        }
    }

    private List<Packet<?>> take() {
        frozen = false;
        screen = null;
        menu = null;
        overflowQueued = false;
        hardQueued = false;
        List<Packet<?>> out = new ArrayList<>(held);
        held.clear();
        return out;
    }

    private void closed(boolean keepInventory) {
        List<Packet<?>> dropped;
        AbstractContainerMenu open;
        synchronized (lock) {
            if (!frozen) return;
            open = menu;
            if (keepInventory) queueScreens(held);
            dropped = take();
        }
        if (keepInventory) keepInventory(dropped, open);
    }

    private boolean stillOpen() {
        Minecraft mc = Minecraft.getInstance();
        AbstractContainerMenu open = menu;
        return mc.player != null && open != null && mc.player.containerMenu == open;
    }

    public boolean blocksInput() {
        Screen s = screen;
        return frozen && s != null && Minecraft.getInstance().gui.screen() == s;
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onReceive(PacketEvent.Receive event) {
        if (!frozen || !holds(event.packet)) return;
        int overflowGeneration = -1;
        int hardGeneration = -1;
        synchronized (lock) {
            if (!frozen) return;
            held.add(event.packet);
            if (held.size() >= MAX && !overflowQueued) {
                overflowQueued = true;
                overflowGeneration = generation;
            }
            if (held.size() >= HARD_MAX && !hardQueued) {
                hardQueued = true;
                hardGeneration = generation;
            }
        }
        event.cancel();
        if (overflowGeneration >= 0) {
            int expected = overflowGeneration;
            Minecraft.getInstance().execute(() -> overflowed(expected, false));
        }
        if (hardGeneration >= 0) {
            int expected = hardGeneration;
            Minecraft.getInstance().execute(() -> overflowed(expected, true));
        }
    }

    @EventHandler(priority = EventPriority.HIGHEST)
    private void onSend(PacketEvent.Send event) {
        if (frozen && blocked(event.packet)
            || event.packet instanceof ServerboundSelectBundleItemPacket && Minecraft.getInstance().gui.screen() instanceof ItemChestScreen) event.cancel();
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onMouse(MouseClickEvent event) {
        if (event.action != KeyAction.Press || !blocksInput()) return;
        if (overButton(Minecraft.getInstance().gui.screen(), event.click.x(), event.click.y())) return;
        event.cancel();
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onScroll(MouseScrollEvent event) {
        if (blocksInput()) event.cancel();
    }

    @EventHandler(priority = EventPriority.HIGH)
    private void onKey(KeyInputEvent event) {
        if (event.action == KeyAction.Release || !blocksInput() || event.input.isEscape() || globalKey(event.input)) return;
        Screen s = Minecraft.getInstance().gui.screen();
        if (ItemCopy.typing(s) || slotKey(event.input) || (event.input.isSelection() && !ours(s.getFocused()))) event.cancel();
    }

    @EventHandler(priority = EventPriority.LOWEST)
    private void onScreen(OpenScreenEvent event) {
        if (frozen && event.screen != screen && !stillOpen()) closed(true);
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!frozen) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.getConnection() == null) closed(false);
        else if (!stillOpen()) closed(true);
        else if (mc.gui.screen() == null) unfreeze();
        else if (mc.gui.screen() == screen) retryOverflow();
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        closed(false);
    }

    private void retryOverflow() {
        int expected;
        synchronized (lock) {
            if (!frozen || !overflowQueued) return;
            expected = generation;
        }
        overflowed(expected, false);
    }

    private void overflowed(int expected, boolean hard) {
        synchronized (lock) {
            if (!frozen || generation != expected) return;
        }
        Screen top = Minecraft.getInstance().gui.screen();
        boolean covered = top != null && top != screen;
        if (covered && !hard) return;
        if (covered) closed(true);
        else unfreeze();
        ChatUtils.sendMsg(0, "Copy", ChatFormatting.LIGHT_PURPLE,
                Component.literal("Too many updates while frozen, the menu was unfrozen.").withStyle(ChatFormatting.YELLOW));
    }

    private static void replay(List<Packet<?>> packets) {
        ClientPacketListener listener = Minecraft.getInstance().getConnection();
        if (listener == null) return;
        for (Packet<?> packet : packets) {
            try {
                handle(packet, listener);
            } catch (Throwable t) {
                Hontun.LOG.warn("[Hontun] Could not apply held {}: {}", packet.getClass().getSimpleName(), t.toString());
            }
        }
    }

    private static void keepInventory(List<Packet<?>> packets, AbstractContainerMenu frozenMenu) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener listener = mc.getConnection();
        if (listener == null || mc.player == null) return;
        AbstractContainerMenu open = frozenMenu;
        int mountId = -1;
        int mountSize = -1;
        for (Packet<?> packet : packets) {
            try {
                if (packet instanceof ClientboundOpenScreenPacket p) {
                    mountId = -1;
                    open = p.getType().create(p.getContainerId(), mc.player.getInventory());
                } else if (packet instanceof ClientboundMountScreenOpenPacket p) {
                    open = null;
                    mountId = p.getContainerId();
                    mountSize = -1;
                } else if (open != null && packet instanceof ClientboundContainerSetSlotPacket p && p.getContainerId() == open.containerId) {
                    open.setItem(p.getSlot(), p.getStateId(), p.getItem());
                } else if (open != null && packet instanceof ClientboundContainerSetContentPacket p && p.containerId() == open.containerId) {
                    open.initializeContents(p.stateId(), p.items(), p.carriedItem());
                } else if (mountId >= 0 && packet instanceof ClientboundContainerSetContentPacket p && p.containerId() == mountId) {
                    mountSize = p.items().size();
                    for (int slot = 0; slot < mountSize; slot++) mountSlot(mc, mountSize, slot, p.items().get(slot));
                } else if (mountSize >= 0 && packet instanceof ClientboundContainerSetSlotPacket p && p.getContainerId() == mountId) {
                    mountSlot(mc, mountSize, p.getSlot(), p.getItem());
                } else if (ownInventory(packet)) {
                    handle(packet, listener);
                }
            } catch (Throwable t) {
                Hontun.LOG.warn("[Hontun] Could not apply held {}: {}", packet.getClass().getSimpleName(), t.toString());
            }
        }
    }

    private static void mountSlot(Minecraft mc, int size, int slot, ItemStack stack) {
        int index = slot - (size - 36);
        if (index < 0 || index >= 36) return;
        mc.player.getInventory().setItem(index < 27 ? index + 9 : index - 27, stack.copy());
    }

    private static void queueScreens(List<Packet<?>> packets) {
        Minecraft mc = Minecraft.getInstance();
        ClientPacketListener listener = mc.getConnection();
        if (listener == null) return;
        for (Packet<?> packet : packets) {
            if (!ownScreen(packet)) continue;
            try {
                schedule(packet, listener, mc);
            } catch (RuntimeException e) {
                Hontun.LOG.warn("[Hontun] Could not queue held {}: {}", packet.getClass().getSimpleName(), e.toString());
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static void schedule(Packet<?> packet, PacketListener listener, Minecraft mc) {
        mc.packetProcessor().scheduleIfPossible(listener, (Packet<PacketListener>) packet);
    }

    private static boolean ownScreen(Packet<?> p) {
        return p instanceof ClientboundOpenBookPacket
                || p instanceof ClientboundOpenSignEditorPacket
                || p instanceof ClientboundShowDialogPacket
                || p instanceof ClientboundClearDialogPacket;
    }

    private static boolean globalKey(KeyEvent key) {
        Options options = Minecraft.getInstance().options;
        return options.keyScreenshot.matches(key) || options.keyFullscreen.matches(key);
    }

    private static boolean slotKey(KeyEvent key) {
        Options options = Minecraft.getInstance().options;
        if (options.keySwapOffhand.matches(key) || options.keyDrop.matches(key)) return true;
        for (KeyMapping hotbar : options.keyHotbarSlots) {
            if (hotbar.matches(key)) return true;
        }
        return false;
    }

    @SuppressWarnings("unchecked")
    private static void handle(Packet<?> packet, PacketListener listener) {
        ((Packet<PacketListener>) packet).handle(listener);
    }

    private static boolean ownInventory(Packet<?> p) {
        if (p instanceof ClientboundSetPlayerInventoryPacket) return true;
        if (p instanceof ClientboundContainerSetSlotPacket slot) return slot.getContainerId() == 0;
        if (p instanceof ClientboundContainerSetContentPacket content) return content.containerId() == 0;
        return false;
    }

    private static boolean holds(Packet<?> p) {
        return p instanceof ClientboundContainerClosePacket
                || p instanceof ClientboundOpenScreenPacket
                || p instanceof ClientboundContainerSetContentPacket
                || p instanceof ClientboundContainerSetSlotPacket
                || p instanceof ClientboundContainerSetDataPacket
                || p instanceof ClientboundSetCursorItemPacket
                || p instanceof ClientboundSetPlayerInventoryPacket
                || p instanceof ClientboundMountScreenOpenPacket
                || p instanceof ClientboundMerchantOffersPacket
                || p instanceof ClientboundPlaceGhostRecipePacket
                || p instanceof ClientboundOpenBookPacket
                || p instanceof ClientboundOpenSignEditorPacket
                || p instanceof ClientboundShowDialogPacket
                || p instanceof ClientboundClearDialogPacket;
    }

    private static boolean blocked(Packet<?> p) {
        return p instanceof ServerboundContainerClickPacket
                || p instanceof ServerboundContainerButtonClickPacket
                || p instanceof ServerboundContainerSlotStateChangedPacket
                || p instanceof ServerboundPlaceRecipePacket
                || p instanceof ServerboundRenameItemPacket
                || p instanceof ServerboundSelectTradePacket
                || p instanceof ServerboundSetBeaconPacket
                || p instanceof ServerboundSelectBundleItemPacket;
    }

    private static boolean overButton(Screen s, double x, double y) {
        if (s == null) return false;
        for (GuiEventListener child : s.children()) {
            if (ours(child) && child.isMouseOver(x, y)) return true;
        }
        return false;
    }

    private static boolean ours(GuiEventListener child) {
        return child instanceof FreezeButton || (child instanceof AbstractWidget && child.getClass().getEnclosingClass() == MenuButton.class);
    }

    private static int width() {
        Font font = Minecraft.getInstance().font;
        int copy = 16 + Math.max(font.width("Copy menu"), Math.max(font.width("Copied"), font.width("Failed")));
        return Math.max(copy, 16 + Math.max(font.width("Freeze"), font.width("Frozen")));
    }

    private static final class FreezeButton extends Button.Plain {
        private final AbstractContainerScreen<?> screen;
        private final boolean belowCopy;
        private boolean shownFrozen;
        private int shownHeld = -1;

        FreezeButton(AbstractContainerScreen<?> screen, int w, boolean belowCopy) {
            super(0, 0, w, HEIGHT, Component.literal("Freeze"), b -> {
                ((ContainerScreenAccessor) screen).hontun$setSkipNextRelease(true);
                INSTANCE.toggle(screen);
            }, DEFAULT_NARRATION);
            this.screen = screen;
            this.belowCopy = belowCopy;
            refresh();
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
            if (belowCopy) y += HEIGHT + GAP;
            if (x != getX() || y != getY()) setPosition(x, y);
        }

        private void refresh() {
            boolean frozen = INSTANCE.isFrozen(screen);
            int count = frozen ? INSTANCE.heldCount() : 0;
            if (frozen == shownFrozen && count == shownHeld) return;
            shownFrozen = frozen;
            shownHeld = count;
            setMessage(frozen ? Component.literal("Frozen").withStyle(ChatFormatting.AQUA) : Component.literal("Freeze"));
            setTooltip(Tooltip.create(Component.literal(frozen
                    ? "Frozen, " + count + (count == 1 ? " update" : " updates") + " held back. Click to unfreeze."
                    : "Stops this menu from changing. Clicks are not sent while it is frozen.")));
        }

        @Override
        protected void extractContents(GuiGraphicsExtractor g, int mouseX, int mouseY, float pt) {
            place();
            refresh();
            super.extractContents(g, mouseX, mouseY, pt);
        }
    }
}
