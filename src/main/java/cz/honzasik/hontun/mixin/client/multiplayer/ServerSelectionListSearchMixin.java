package cz.honzasik.hontun.mixin.client.multiplayer;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import cz.honzasik.hontun.gui.screen.server.ServerSearch;
import cz.honzasik.hontun.gui.screen.server.ServerSearchList;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.ObjectSelectionList;
import net.minecraft.client.gui.screens.multiplayer.JoinMultiplayerScreen;
import net.minecraft.client.gui.screens.multiplayer.ServerSelectionList;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.ServerList;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

@Mixin(ServerSelectionList.class)
public abstract class ServerSelectionListSearchMixin extends ObjectSelectionList<ServerSelectionList.Entry> implements ServerSearchList {
    @Shadow @Final private JoinMultiplayerScreen screen;
    @Shadow @Final private List<ServerSelectionList.OnlineServerEntry> onlineServers;
    @Shadow @Final private List<ServerSelectionList.NetworkServerEntry> networkServers;

    @Unique private ServerSelectionList.Entry hontun$prev;
    @Unique private long hontun$sig;
    @Unique private int hontun$footer;

    protected ServerSelectionListSearchMixin(Minecraft minecraft, int width, int height, int y, int itemHeight) {
        super(minecraft, width, height, y, itemHeight);
    }

    @Shadow
    private void refreshEntries() {
    }

    @Inject(method = "refreshEntries", at = @At("HEAD"))
    private void hontun$rememberSelection(CallbackInfo ci) {
        hontun$prev = getSelected();
    }

    @ModifyArg(method = "refreshEntries", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/multiplayer/ServerSelectionList;replaceEntries(Ljava/util/Collection;)V"))
    private Collection<ServerSelectionList.Entry> hontun$filter(Collection<ServerSelectionList.Entry> entries) {
        ServerSearch search = ServerSearch.of(screen);
        if (search == null || !search.active()) return entries;
        search.restart();
        List<ServerSelectionList.Entry> out = new ArrayList<>(entries.size());
        for (ServerSelectionList.Entry e : entries) {
            if (e instanceof ServerSelectionList.OnlineServerEntry online) {
                if (search.matches(online.getServerData())) out.add(e);
            } else if (e instanceof ServerSelectionList.NetworkServerEntry lan) {
                if (search.matches(((NetworkServerEntryAccessor) lan).hontun$lan())) out.add(e);
            }
        }
        return out;
    }

    @Inject(method = "refreshEntries", at = @At("TAIL"))
    private void hontun$dropHiddenSelection(CallbackInfo ci) {
        ServerSelectionList.Entry prev = hontun$prev;
        hontun$prev = null;
        if (prev != null) {
            ServerSelectionList.Entry selected = getSelected();
            if (selected == null || !children().contains(selected)) setSelected(null);
        }
        ServerSelectionList.Entry focused = getFocused();
        if (focused != null && !children().contains(focused)) setFocused(getSelected());
    }

    @WrapOperation(method = "updateNetworkServers", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/multiplayer/ServerSelectionList;getRowTop(I)I"))
    private int hontun$safeRowTop(ServerSelectionList self, int row, Operation<Integer> original) {
        return row >= 0 && row < children().size() ? original.call(self, row) : Integer.MAX_VALUE;
    }

    @WrapOperation(method = "updateNetworkServers", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/screens/multiplayer/ServerSelectionList;getRowBottom(I)I"))
    private int hontun$safeRowBottom(ServerSelectionList self, int row, Operation<Integer> original) {
        return row >= 0 && row < children().size() ? original.call(self, row) : Integer.MIN_VALUE;
    }

    @Override
    public void hontun$refilter(boolean toTop) {
        double keep = scrollAmount();
        refreshEntries();
        setScrollAmount(toTop ? 0 : keep);
    }

    @Override
    public boolean hontun$searchDirty() {
        ServerSearch search = ServerSearch.of(screen);
        long h = 17L;
        for (ServerSelectionList.OnlineServerEntry online : onlineServers) {
            ServerData d = online.getServerData();
            h = h * 31L + System.identityHashCode(d.motd);
            h = h * 31L + d.state().ordinal();
            h = h * 31L + Objects.hashCode(d.name);
            if (search != null) h = h * 31L + search.signature(d);
        }
        for (ServerSelectionList.NetworkServerEntry lan : networkServers) {
            h = h * 31L + Objects.hashCode(((NetworkServerEntryAccessor) lan).hontun$lan().getMotd());
        }
        if (h == hontun$sig || isDragging()) return false;
        hontun$sig = h;
        return true;
    }

    @Override
    public int hontun$visibleServers() {
        int n = 0;
        for (ServerSelectionList.Entry e : children()) {
            if (e instanceof ServerSelectionList.OnlineServerEntry || e instanceof ServerSelectionList.NetworkServerEntry) n++;
        }
        return n;
    }

    @Override
    public int hontun$visibleOnline() {
        int n = 0;
        for (ServerSelectionList.Entry e : children()) {
            if (e instanceof ServerSelectionList.OnlineServerEntry) n++;
        }
        return n;
    }

    @Override
    public int hontun$totalServers() {
        return onlineServers.size() + networkServers.size();
    }

    @Override
    public int hontun$pendingPings() {
        int n = 0;
        for (ServerSelectionList.OnlineServerEntry online : onlineServers) {
            if (ServerSearch.pending(online.getServerData())) n++;
        }
        return n;
    }

    @Override
    public void hontun$pingAll(GuiGraphicsExtractor g, float partialTick) {
        for (ServerSelectionList.OnlineServerEntry online : List.copyOf(onlineServers)) {
            if (online.getServerData().state() != ServerData.State.INITIAL) continue;
            g.enableScissor(0, 0, 0, 0);
            ServerSearch.offscreen(true);
            try {
                online.extractContent(g, -1, -1, false, partialTick);
            } catch (Throwable ignored) {
            } finally {
                ServerSearch.offscreen(false);
                g.disableScissor();
            }
        }
    }

    @Override
    public boolean hontun$swapVisible(int from, int to) {
        List<ServerSelectionList.Entry> kids = children();
        if (from < 0 || to < 0 || from >= kids.size() || to >= kids.size()) return false;
        if (!(kids.get(from) instanceof ServerSelectionList.OnlineServerEntry a)
                || !(kids.get(to) instanceof ServerSelectionList.OnlineServerEntry b)) return false;
        ServerList servers = screen.getServers();
        int ia = hontun$indexOf(servers, a.getServerData()), ib = hontun$indexOf(servers, b.getServerData());
        if (ia < 0 || ib < 0) return false;
        servers.swap(ia, ib);
        int oa = onlineServers.indexOf(a), ob = onlineServers.indexOf(b);
        if (oa >= 0 && ob >= 0) Collections.swap(onlineServers, oa, ob);
        swap(from, to);
        return true;
    }

    @Override
    protected int contentHeight() {
        return super.contentHeight() + hontun$footer;
    }

    @Override
    public void hontun$footer(int height) {
        if (hontun$footer == height) return;
        hontun$footer = height;
        refreshScrollAmount();
    }

    @Override
    public int hontun$loadingData() {
        ServerSearch search = ServerSearch.of(screen);
        if (search == null) return 0;
        int n = 0;
        for (ServerSelectionList.OnlineServerEntry online : onlineServers) {
            if (search.loading(online.getServerData())) n++;
        }
        return n;
    }

    @Override
    public boolean hontun$reveal(ServerData data) {
        for (ServerSelectionList.Entry e : children()) {
            if (!(e instanceof ServerSelectionList.OnlineServerEntry online) || online.getServerData() != data) continue;
            ((ServerSelectionList) (Object) this).setSelected(e);
            scrollToEntry(e);
            return true;
        }
        return false;
    }

    @Unique
    private static int hontun$indexOf(ServerList servers, ServerData data) {
        for (int i = 0; i < servers.size(); i++) {
            if (servers.get(i) == data) return i;
        }
        return -1;
    }
}
