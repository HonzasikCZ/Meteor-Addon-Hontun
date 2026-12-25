package cz.honzasik.hontun.mixin.client.multiplayer;

import cz.honzasik.hontun.gui.screen.server.AddressPaste;
import cz.honzasik.hontun.gui.screen.server.DeletedUndo;
import cz.honzasik.hontun.gui.screen.server.FloatingWidget;
import cz.honzasik.hontun.gui.screen.server.PastedServer;
import cz.honzasik.hontun.gui.screen.server.SearchFilters;
import cz.honzasik.hontun.gui.screen.server.SearchKeys;
import cz.honzasik.hontun.gui.screen.server.ServerListPanel;
import cz.honzasik.hontun.gui.screen.server.ServerSearch;
import cz.honzasik.hontun.gui.screen.server.ServerSearchBox;
import cz.honzasik.hontun.gui.screen.server.ServerSearchHost;
import cz.honzasik.hontun.gui.screen.server.ServerSearchList;
import cz.honzasik.hontun.gui.screen.server.UndoBar;
import cz.honzasik.hontun.gui.screen.server.UndoIcons;
import cz.honzasik.hontun.serverlog.LogModel;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.ManageServerScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

@Mixin(JoinMultiplayerScreen.class)
public abstract class JoinMultiplayerSearchMixin extends Screen implements ServerSearchHost {
    @Shadow protected ServerSelectionList serverSelectionList;
    @Shadow private ServerList servers;
    @Shadow private ServerData editingServer;

    @Unique private static String hontun$carry;
    @Unique private final ServerSearch hontun$search = new ServerSearch();
    @Unique private ServerSearchBox hontun$box;
    @Unique private UndoBar hontun$undo;
    @Unique private SearchFilters hontun$filters;

    protected JoinMultiplayerSearchMixin(Component title) {
        super(title);
    }

    @Shadow
    private void addServerCallback(boolean result) {
    }

    @Override
    public ServerSearch hontun$search() {
        return hontun$search;
    }

    @Override
    public ServerListPanel hontun$layer() {
        for (GuiEventListener child : children()) {
            if (child instanceof ServerListPanel panel) return panel.layered() ? panel : null;
        }
        return null;
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void hontun$restoreQuery(CallbackInfo ci) {
        String carry = hontun$carry;
        hontun$carry = null;
        if (carry != null) hontun$search.set(carry);
        hontun$box = null;
        hontun$undo = null;
        hontun$filters = null;
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void hontun$initSearch(CallbackInfo ci) {
        hontun$layoutSearch();
        if (servers != null) hontun$search.open(servers);
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void hontun$repositionSearch(CallbackInfo ci) {
        hontun$layoutSearch();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void hontun$searchTick(CallbackInfo ci) {
        SearchFilters.tick(hontun$search);
        if (hontun$search.active() && serverSelectionList instanceof ServerSearchList results && results.hontun$searchDirty()) {
            results.hontun$refilter(false);
        }
    }

    @Inject(method = "refreshServerList", at = @At("HEAD"))
    private void hontun$keepQuery(CallbackInfo ci) {
        hontun$carry = hontun$search.active() ? hontun$search.query() : null;
    }

    @Inject(method = "addServerCallback", at = @At("HEAD"))
    private void hontun$clearOnAdd(boolean result, CallbackInfo ci) {
        if (!result) return;
        hontun$clearSearch();
    }

    @Inject(method = "deleteCallback", at = @At("HEAD"))
    private void hontun$rememberDeleted(boolean result, CallbackInfo ci) {
        if (!result || serverSelectionList == null
                || !(serverSelectionList.getSelected() instanceof ServerSelectionList.OnlineServerEntry entry)) return;
        ServerData data = entry.getServerData();
        for (int i = 0; i < servers.size(); i++) {
            if (servers.get(i) != data) continue;
            String name = data.name == null || data.name.isBlank() ? data.ip : data.name;
            DeletedUndo.removed(DeletedUndo.Kind.SERVER, name, data, i, false, UndoIcons.server(data));
            return;
        }
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void hontun$searchKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
        ServerListPanel layer = hontun$layer();
        if (layer != null) {
            if (event.isEscape()) layer.close();
            cir.setReturnValue(true);
            return;
        }
        if ((SearchKeys.undo(event) || event.isPaste()) && !hontun$typingElsewhere()) {
            if (event.isPaste() ? hontun$pasteServer() : hontun$undoDelete()) cir.setReturnValue(true);
            return;
        }
        ServerSearchBox box = hontun$box;
        if (box == null || !box.visible) return;
        if (SearchKeys.find(event)) {
            setFocused(box);
            box.moveCursorToEnd(false);
            box.setHighlightPos(0);
            cir.setReturnValue(true);
            return;
        }
        if (getFocused() != box) {
            int typed = SearchKeys.typed(event);
            if (typed >= 0 && !hontun$typingElsewhere()) {
                setFocused(box);
                box.moveCursorToEnd(false);
                box.insertText(Character.toString(typed));
                cir.setReturnValue(true);
            }
            return;
        }
        if (event.isEscape() && !box.getValue().isEmpty()) {
            box.setValue("");
            cir.setReturnValue(true);
        } else if (event.isConfirmation() && hontun$search.active()) {
            hontun$focusResults();
            cir.setReturnValue(true);
        }
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (hontun$layer() != null) return true;
        ServerSearchBox box = hontun$box;
        if (box != null && box.visible && getFocused() != box && !hontun$typingElsewhere()
                && Character.isLetterOrDigit(event.codepoint())) {
            setFocused(box);
            box.moveCursorToEnd(false);
            return box.charTyped(event);
        }
        return super.charTyped(event);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        for (GuiEventListener child : children()) {
            if (child instanceof ServerListPanel panel && panel.mouseDragged(event, dx, dy)) return true;
        }
        return super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        boolean dropped = false;
        for (GuiEventListener child : children()) {
            if (child instanceof ServerListPanel panel) dropped = panel.mouseReleased(event);
        }
        return super.mouseReleased(event) || dropped;
    }

    @Unique
    private void hontun$layoutSearch() {
        try {
            ServerSelectionList list = serverSelectionList;
            if (list == null) return;
            int top = ServerSearchBox.listTop();
            if (list.getY() < top) {
                int shift = top - list.getY();
                list.updateSizeAndPosition(list.getWidth(), Math.max(0, list.getHeight() - shift), list.getX(), top);
            }
            hontun$layoutBox(list);
            if (hontun$filters == null) {
                hontun$filters = new SearchFilters(list, hontun$search, () -> hontun$box);
                addRenderableWidget(hontun$filters);
                FloatingWidget.toFront(this, hontun$filters);
            }
            if (hontun$undo == null) {
                hontun$undo = new UndoBar(DeletedUndo.Kind.SERVER, this::hontun$undoArea, this::hontun$undoDelete);
                addRenderableWidget(hontun$undo);
                FloatingWidget.toFront(this, hontun$undo);
            }
            ServerListPanel layer = hontun$layer();
            if (layer != null) layer.raise();
        } catch (Throwable ignored) {
        }
    }

    @Unique
    private int[] hontun$undoArea() {
        ServerSelectionList list = serverSelectionList;
        return list == null ? null : new int[]{ServerSearchBox.left(list), list.getBottom() - 8, ServerSearchBox.width(list)};
    }

    @Unique
    private void hontun$layoutBox(ServerSelectionList list) {
        int x = ServerSearchBox.left(list), w = ServerSearchBox.width(list);
        ServerSearchBox box = hontun$box;
        if (box != null && box.boxW() == w) {
            box.place(x);
            return;
        }
        boolean focused = box != null && getFocused() == box;
        if (box != null) removeWidget(box);
        box = new ServerSearchBox(list, hontun$search, x, w);
        box.onChange(this::hontun$queryChanged);
        addRenderableWidget(box);
        hontun$box = box;
        hontun$tabOrder(box);
        if (focused) setFocused(box);
    }

    @Unique
    private void hontun$clearSearch() {
        if (hontun$box != null) hontun$box.setValue("");
        else hontun$search.set("");
    }

    @Unique
    private boolean hontun$undoDelete() {
        DeletedUndo.Entry deleted = DeletedUndo.take(DeletedUndo.Kind.SERVER);
        if (deleted == null || serverSelectionList == null || !(deleted.value() instanceof ServerData data)) return false;
        servers.add(data, false);
        int last = servers.size() - 1, at = Math.min(deleted.index(), last);
        for (int i = last; i > at; i--) servers.replace(i, servers.get(i - 1));
        servers.replace(at, data);
        servers.save();
        serverSelectionList.updateOnlineServers(servers);
        if (serverSelectionList instanceof ServerSearchList results) results.hontun$reveal(data);
        return true;
    }

    @Unique
    private boolean hontun$pasteServer() {
        AddressPaste.Found found = AddressPaste.find(minecraft.keyboardHandler.getClipboard());
        if (found == null) return false;
        editingServer = new ServerData("", found.address(), ServerData.Type.OTHER);
        ManageServerScreen form = new ManageServerScreen(this, Component.translatable("manageServer.add.title"), this::addServerCallback, editingServer);
        if ((Object) form instanceof PastedServer.Host host) {
            host.hontun$pasted(new PastedServer(found.line(), this::hontun$listed, this::hontun$showListed));
        }
        minecraft.gui.setScreen(form);
        return true;
    }

    @Unique
    private ServerData hontun$listed(String address) {
        String wanted = LogModel.normalise(address);
        for (int i = 0; i < servers.size(); i++) {
            ServerData data = servers.get(i);
            if (data.ip != null && !data.ip.isBlank() && LogModel.normalise(data.ip).equals(wanted)) return data;
        }
        return null;
    }

    @Unique
    private void hontun$showListed(ServerData data) {
        minecraft.gui.setScreen(this);
        if (!(serverSelectionList instanceof ServerSearchList results) || results.hontun$reveal(data)) return;
        hontun$clearSearch();
        results.hontun$reveal(data);
    }

    @Unique
    @SuppressWarnings("unchecked")
    private void hontun$tabOrder(ServerSearchBox box) {
        List<GuiEventListener> kids = (List<GuiEventListener>) children();
        kids.remove(box);
        int at = !kids.isEmpty() && kids.get(0) instanceof ServerListPanel ? 1 : 0;
        kids.add(at, box);
    }

    @Unique
    private void hontun$queryChanged(String text) {
        if (!hontun$search.set(text)) return;
        if (serverSelectionList instanceof ServerSearchList results) results.hontun$refilter(true);
    }

    @Unique
    private void hontun$focusResults() {
        ServerSelectionList list = serverSelectionList;
        if (list == null) return;
        ServerSelectionList.Entry pick = null;
        for (ServerSelectionList.Entry e : list.children()) {
            if (e instanceof ServerSelectionList.OnlineServerEntry || e instanceof ServerSelectionList.NetworkServerEntry) {
                pick = e;
                break;
            }
        }
        if (pick == null) return;
        setFocused(list);
        list.setFocused(pick);
    }

    @Unique
    private boolean hontun$typingElsewhere() {
        GuiEventListener f = getFocused();
        for (int depth = 0; f != null && depth < 8; depth++) {
            if (f instanceof EditBox) return true;
            f = f instanceof ContainerEventHandler c ? c.getFocused() : null;
        }
        return false;
    }
}
