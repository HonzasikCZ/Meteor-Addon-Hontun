package cz.honzasik.hontun.mixin.client.multiplayer;

import cz.honzasik.hontun.gui.screen.server.SearchKeys;
import cz.honzasik.hontun.gui.screen.server.ServerListPanel;
import cz.honzasik.hontun.gui.screen.server.ServerSearch;
import cz.honzasik.hontun.gui.screen.server.ServerSearchBox;
import cz.honzasik.hontun.gui.screen.server.ServerSearchHost;
import cz.honzasik.hontun.gui.screen.server.ServerSearchList;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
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

    @Unique private static String hontun$carry;
    @Unique private final ServerSearch hontun$search = new ServerSearch();
    @Unique private ServerSearchBox hontun$box;

    protected JoinMultiplayerSearchMixin(Component title) {
        super(title);
    }

    @Override
    public ServerSearch hontun$search() {
        return hontun$search;
    }

    @Inject(method = "init", at = @At("HEAD"))
    private void hontun$restoreQuery(CallbackInfo ci) {
        String carry = hontun$carry;
        hontun$carry = null;
        if (carry != null) hontun$search.set(carry);
        hontun$box = null;
    }

    @Inject(method = "init", at = @At("TAIL"))
    private void hontun$initSearch(CallbackInfo ci) {
        hontun$layoutSearch();
    }

    @Inject(method = "repositionElements", at = @At("TAIL"))
    private void hontun$repositionSearch(CallbackInfo ci) {
        hontun$layoutSearch();
    }

    @Inject(method = "tick", at = @At("TAIL"))
    private void hontun$searchTick(CallbackInfo ci) {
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
        if (hontun$box != null) hontun$box.setValue("");
        else hontun$search.set("");
    }

    @Inject(method = "keyPressed", at = @At("HEAD"), cancellable = true)
    private void hontun$searchKeys(KeyEvent event, CallbackInfoReturnable<Boolean> cir) {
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
        ServerSearchBox box = hontun$box;
        if (box != null && box.visible && getFocused() != box && !hontun$typingElsewhere()
                && Character.isLetterOrDigit(event.codepoint())) {
            setFocused(box);
            box.moveCursorToEnd(false);
            return box.charTyped(event);
        }
        return super.charTyped(event);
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
        } catch (Throwable ignored) {
        }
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
