package cz.honzasik.hontun.copy;

import cz.honzasik.hontun.copy.capture.MenuCapture;
import cz.honzasik.hontun.copy.capture.MenuSnapshot;
import cz.honzasik.hontun.inspect.Out;
import meteordevelopment.meteorclient.MeteorClient;
import meteordevelopment.meteorclient.events.game.GameLeftEvent;
import meteordevelopment.meteorclient.events.packets.PacketEvent;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.meteorclient.utils.player.ChatUtils;
import meteordevelopment.orbit.EventHandler;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ServerboundChatCommandPacket;
import net.minecraft.network.protocol.game.ServerboundChatCommandSignedPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClickPacket;
import net.minecraft.network.protocol.game.ServerboundContainerClosePacket;
import net.minecraft.network.protocol.game.ServerboundInteractPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemOnPacket;
import net.minecraft.network.protocol.game.ServerboundUseItemPacket;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

public final class MenuRecorder {
    public static final MenuRecorder INSTANCE = new MenuRecorder();

    private static final long LINK_MS = 3_000L;
    private static final long OPEN_MS = 250L;
    private static final long SETTLE_MS = 150L;
    private static final long FORCE_MS = 700L;
    private static final long SOUND_MS = 500L;
    private static final long SAME_VIEW_MS = 300L;
    private static final int MAX_NODES = 200;

    public record Row(int depth, String file, String title, String parent, int links, int page, boolean now, boolean fresh) {}

    private static final class Node {
        final String id;
        final Node parent;
        MenuSnapshot snap;
        List<MenuSnapshot.Sound> sounds = List.of();
        final List<MenuSnapshot.Link> links = new ArrayList<>();

        Node(MenuSnapshot snap, Node parent) {
            this.id = snap.id();
            this.snap = snap;
            this.parent = parent;
        }

        MenuSnapshot full() {
            return snap.with(id, sounds, links);
        }
    }

    private record Click(Node node, int slot, String kind, long at) {}

    private final class View {
        final int container;
        final int size;
        final Click from;
        final long openedAt;
        AbstractContainerScreen<?> screen;
        List<ItemStack> stacks = List.of();
        long changedAt;
        long shotAt;
        boolean ignored;
        boolean fresh;
        boolean touched;
        boolean heard;
        Node node;

        View(AbstractContainerScreen<?> screen, int size, Click from, long now) {
            this.screen = screen;
            this.container = screen.getMenu().containerId;
            this.size = size;
            this.from = from;
            this.openedAt = now;
        }

        boolean read() {
            boolean changed = stacks.size() != size;
            List<ItemStack> next = changed ? new ArrayList<>(size) : stacks;
            for (int i = 0; i < size; i++) {
                ItemStack now = screen.getMenu().slots.get(i).getItem();
                if (next.size() <= i) next.add(now.copy());
                else if (!ItemStack.matches(next.get(i), now)) {
                    next.set(i, now.copy());
                    changed = true;
                }
            }
            stacks = next;
            return changed;
        }

        void tick(long now) {
            if (read()) changedAt = now;
            boolean settled = now - openedAt >= OPEN_MS && now - changedAt >= SETTLE_MS;
            boolean late = now - Math.max(shotAt, openedAt) >= FORCE_MS;
            if ((node == null || changedAt > shotAt) && (settled || late)) shoot(now);
            if (!heard && now - openedAt >= SOUND_MS) hear();
        }

        void hear() {
            if (node == null) return;
            heard = true;
            if (fresh && node.sounds.isEmpty()) node.sounds = SoundLog.opening(container);
        }

        void shoot(long now) {
            shotAt = now;
            MenuSnapshot snap = MenuCapture.take(screen, stacks);
            if (snap == null) return;
            if (node == null) {
                enter(snap, from);
                return;
            }
            Click c = click;
            if (c != null && c.node() == node && now - c.at() <= LINK_MS && !node.snap.samePlace(snap) && !node.snap.onlySlotChanged(snap, c.slot())) {
                click = null;
                heard = true;
                touched = false;
                enter(snap, c);
                return;
            }
            if (touched || !fresh) return;
            Node known = find(snap, node);
            if (known != null) {
                nodes.remove(node);
                for (Node n : nodes) n.links.replaceAll(l -> l.target().equals(node.id) ? new MenuSnapshot.Link(l.slot(), l.click(), known.id) : l);
                node = known;
                fresh = false;
                changed();
            } else if (snap.slots().size() >= node.snap.slots().size()) {
                node.snap = snap;
                changed();
            }
        }

        private void enter(MenuSnapshot snap, Click by) {
            Node to = find(snap, null);
            fresh = to == null;
            if (to == null) {
                if (nodes.size() >= MAX_NODES) return;
                to = new Node(snap, by == null ? null : by.node());
                nodes.add(to);
            }
            if (by != null) {
                if (to == by.node()) click = by;
                else link(by, to);
            }
            node = to;
            changed();
        }
    }

    private final List<Node> nodes = new ArrayList<>();
    private List<MenuSnapshot> saved = List.of();
    private String key;
    private boolean subscribed;
    private boolean active;
    private boolean stored;
    private View view;
    private Click click;
    private List<Row> rows = List.of();
    private int links;
    private int version;

    private MenuRecorder() {}

    public boolean active() {
        return active;
    }

    public int version() {
        return version;
    }

    public List<Row> rows() {
        return rows;
    }

    public int size() {
        return nodes.size();
    }

    public String menus() {
        return nodes.size() == 1 ? "1 menu" : nodes.size() + " menus";
    }

    public boolean stored() {
        return stored;
    }

    public String count() {
        return menus() + ", " + (links == 1 ? "1 link" : links + " links");
    }

    public void start() {
        if (active) return;
        if (!subscribed) {
            MeteorClient.EVENT_BUS.subscribe(this);
            subscribed = true;
        }
        clear();
        stored = false;
        key = CopyStore.saveKey();
        saved = List.copyOf(CopyStore.load(key).menus());
        active = true;
        changed();
    }

    public void stop() {
        if (!active) return;
        if (view != null) view.hear();
        active = false;
        List<MenuSnapshot> found = new ArrayList<>();
        for (Node n : nodes) found.add(n.full());
        String what = count();
        String to = key;
        clear();
        if (found.isEmpty()) {
            say(Out.muted("No menu was recorded."));
            return;
        }
        Copier.Report report = Copier.menus(to, found);
        stored = report.error() == null && report.wrote();
        say(report.error() != null
            ? Component.literal(report.error()).withStyle(ChatFormatting.RED)
            : Copier.describe(report.wrote() ? what + " copied" : "Nothing was copied", report));
    }

    private static void say(Component message) {
        if (Minecraft.getInstance().level != null) ChatUtils.sendMsg(0, "Copy", ChatFormatting.LIGHT_PURPLE, message);
    }

    private void clear() {
        nodes.clear();
        saved = List.of();
        view = null;
        click = null;
        rows = List.of();
        links = 0;
        version++;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (!active) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.getConnection() == null) {
            stop();
            return;
        }
        long now = Util.getMillis();
        MenuCapture.Kind kind = mc.gui.screen() instanceof AbstractContainerScreen<?> s ? MenuCapture.kind(s.getMenu()) : null;
        if (kind == null) {
            if (view != null) {
                view = null;
                changed();
            }
            return;
        }
        AbstractContainerScreen<?> s = (AbstractContainerScreen<?>) mc.gui.screen();
        if (view == null || view.container != s.getMenu().containerId || view.size != kind.size()) open(s, kind, now);
        view.screen = s;
        if (!view.ignored) view.tick(now);
    }

    private void open(AbstractContainerScreen<?> s, MenuCapture.Kind kind, long now) {
        View old = view;
        if (old != null) old.hear();
        Click by = click != null && now - click.at() <= LINK_MS ? click : null;
        click = null;
        view = new View(s, kind.size(), by, now);
        view.ignored = by == null && vanilla(s.getTitle());
        if (by == null && !view.ignored && old != null && old.node != null && now - old.shotAt <= SAME_VIEW_MS && old.size == view.size) {
            view.read();
            view.changedAt = now;
            boolean same = true;
            for (int i = 0; i < view.size && same; i++) same = ItemStack.matches(old.stacks.get(i), view.stacks.get(i));
            if (same) {
                view.node = old.node;
                view.touched = true;
                view.heard = true;
                view.shotAt = now;
            }
        }
    }

    private static boolean vanilla(Component title) {
        return title.getContents() instanceof TranslatableContents t && (t.getKey().startsWith("container.") || t.getKey().startsWith("entity."));
    }

    @EventHandler
    private void onSend(PacketEvent.Send event) {
        if (!active) return;
        Packet<?> packet = event.packet;
        if (packet instanceof ServerboundContainerClickPacket p) {
            clicked(p);
        } else if (packet instanceof ServerboundContainerClosePacket || packet instanceof ServerboundInteractPacket
            || packet instanceof ServerboundUseItemPacket || packet instanceof ServerboundUseItemOnPacket
            || packet instanceof ServerboundChatCommandPacket || packet instanceof ServerboundChatCommandSignedPacket) {
            click = null;
        }
    }

    private void clicked(ServerboundContainerClickPacket p) {
        View v = view;
        int slot = p.slotNum();
        if (v == null || v.ignored || p.containerId() != v.container || slot < 0 || slot >= v.size || v.stacks.size() != v.size) return;
        String kind = switch (p.containerInput()) {
            case PICKUP -> p.buttonNum() == 1 ? "right" : "left";
            case QUICK_MOVE -> p.buttonNum() == 1 ? "shift_right" : "shift_left";
            case CLONE -> "middle";
            case SWAP, THROW -> "left";
            default -> null;
        };
        if (kind == null || v.stacks.get(slot).isEmpty()) return;
        long now = Util.getMillis();
        if (v.node == null || v.changedAt > v.shotAt && !v.touched) v.shoot(now);
        if (v.node == null) return;
        v.hear();
        v.touched = true;
        click = new Click(v.node, slot, kind, now);
    }

    @EventHandler
    private void onLeave(GameLeftEvent event) {
        stop();
    }

    private Node find(MenuSnapshot snap, Node except) {
        Node best = null;
        float least = Float.MAX_VALUE;
        for (Node n : nodes) {
            if (n == except || !n.snap.samePlace(snap)) continue;
            float d = n.snap.difference(snap);
            if (d < least) {
                least = d;
                best = n;
            }
        }
        return best;
    }

    private static void link(Click by, Node to) {
        for (MenuSnapshot.Link l : by.node().links) {
            if (!l.click().equals(by.kind()) || !l.target().equals(to.id)) continue;
            if (l.slot() == by.slot() || by.node().snap.sameItem(l.slot(), by.slot())) return;
        }
        by.node().links.removeIf(l -> l.slot() == by.slot() && l.click().equals(by.kind()));
        by.node().links.add(new MenuSnapshot.Link(by.slot(), by.kind(), to.id));
    }

    private void changed() {
        List<MenuSnapshot> found = new ArrayList<>();
        int all = 0;
        for (Node n : nodes) {
            found.add(n.full());
            all += n.links.size();
        }
        links = all;
        List<String> files = Copier.names(saved, found);
        List<Row> out = new ArrayList<>();
        Node now = view == null ? null : view.node;
        for (Node n : nodes) if (n.parent == null || !nodes.contains(n.parent)) add(out, n, null, 0, files, now);
        rows = List.copyOf(out);
        version++;
    }

    private void add(List<Row> out, Node n, Node parent, int depth, List<String> files, Node now) {
        int at = nodes.indexOf(n), page = 1;
        for (int i = 0; i < at; i++) if (nodes.get(i).snap.sameMenu(n.snap)) page++;
        out.add(new Row(depth, files.get(at), title(n), parent == null ? "" : title(parent), n.links.size(), page, n == now, n == now && view.fresh));
        for (int i = at + 1; i < nodes.size(); i++) if (nodes.get(i).parent == n) add(out, nodes.get(i), n, depth + 1, files, now);
    }

    private static String title(Node n) {
        String s = n.snap.title().plain().replaceAll("\\s+", " ").strip();
        return s.isEmpty() ? "no title" : s;
    }
}
