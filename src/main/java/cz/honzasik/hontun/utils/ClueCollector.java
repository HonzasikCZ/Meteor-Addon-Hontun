package cz.honzasik.hontun.utils;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.datafixers.util.Pair;
import cz.honzasik.hontun.commands.PluginScanner;
import cz.honzasik.hontun.inspect.ScoreboardInspector;
import cz.honzasik.hontun.inspect.TabInspector;
import cz.honzasik.hontun.mixin.network.software.CustomDataAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.LecternScreen;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.RegistrySynchronization;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.common.ClientboundShowDialogPacket;
import net.minecraft.network.protocol.configuration.ClientboundRegistryDataPacket;
import net.minecraft.network.protocol.configuration.ClientboundSelectKnownPacks;
import net.minecraft.network.protocol.game.ClientboundContainerSetContentPacket;
import net.minecraft.network.protocol.game.ClientboundContainerSetSlotPacket;
import net.minecraft.network.protocol.game.ClientboundDisguisedChatPacket;
import net.minecraft.network.protocol.game.ClientboundMerchantOffersPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerChatPacket;
import net.minecraft.network.protocol.game.ClientboundSetCursorItemPacket;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket;
import net.minecraft.network.protocol.game.ClientboundSetPlayerInventoryPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.ClientboundTabListPacket;
import net.minecraft.network.protocol.game.ClientboundUpdateAdvancementsPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.repository.KnownPack;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.Scoreboard;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class ClueCollector {
    private static final int MAX_NAMESPACES = 256;
    private static final int MAX_KINDS = 16;
    private static final int MAX_PAGES = 100;
    private static final int MAX_NAMESPACE = 64;
    private static final int UNKNOWN_ENCHANTS = 3;
    private static final long TAB_EVERY_MS = 2_000L;
    private static final long INSPECT_EVERY_MS = 10_000L;
    private static final String[] CLIENT_COMMANDS = {
        "net.fabricmc.fabric.api.client.command.v2.ClientCommands",
        "net.fabricmc.fabric.api.client.command.v2.ClientCommandManager"
    };

    private static final String BUKKIT_KEYS = "PublicBukkitValues";
    private static final Map<String, String> ITEM_KEYS = Map.of(
        "itemsadder", "ItemsAdder",
        "MMOITEMS_ITEM_ID", "MMOItems",
        "MYTHIC_TYPE", "MythicMobs",
        "EI-ID", "ExecutableItems");

    private static final class Space {
        final Map<String, Integer> kinds = new LinkedHashMap<>();
        int tags;
        int advancements;
        boolean toast;
        boolean root;
    }

    private static final Map<String, Space> SPACES = new HashMap<>();
    private static final Set<String> ITEM_SPACES = new HashSet<>();
    private static Set<String> vanillaEnchants;
    private static long tabAt;
    private static volatile List<String> pendingCommands;
    private static int channelsVersion = -1;
    private static long inspectAt;
    private static volatile int packsStamp = -1;
    private static Screen lastScreen;

    private ClueCollector() {}

    static void observe(Packet<?> packet) {
        switch (packet) {
            case ClientboundRegistryDataPacket registry -> registry(registry);
            case ClientboundSelectKnownPacks packs -> {
                for (KnownPack p : packs.knownPacks()) knownPack(p);
            }
            case ClientboundUpdateAdvancementsPacket advancements -> advancements(advancements);
            case ClientboundSystemChatPacket chat -> {
                if (!chat.overlay()) ClickClues.report(ClickClues.of(chat.content()), "chat");
            }
            case ClientboundPlayerChatPacket chat -> {
                ClickClues.report(ClickClues.of(PacketParts.unsigned(chat)), "chat");
                ClickClues.report(ClickClues.of(chat.chatType().name()), "chat");
            }
            case ClientboundDisguisedChatPacket chat -> {
                ClickClues.report(ClickClues.of(chat.message()), "chat");
                ClickClues.report(ClickClues.of(chat.chatType().name()), "chat");
            }
            case ClientboundTabListPacket tab -> {
                long now = System.currentTimeMillis();
                synchronized (SPACES) {
                    if (now - tabAt < TAB_EVERY_MS) return;
                    tabAt = now;
                }
                ClickClues.report(ClickClues.of(tab.header()), "the tab header");
                ClickClues.report(ClickClues.of(tab.footer()), "the tab footer");
            }
            case ClientboundShowDialogPacket dialog -> {
                if (dialog.dialog().isBound()) ClickClues.report(ClickClues.of(dialog.dialog().value()), "a dialog");
            }
            case ClientboundContainerSetSlotPacket slot -> {
                book(slot.getItem());
                item(slot.getItem());
            }
            case ClientboundSetPlayerInventoryPacket slot -> {
                book(slot.contents());
                item(slot.contents());
            }
            case ClientboundContainerSetContentPacket menu -> {
                for (ItemStack stack : menu.items()) item(stack);
                item(menu.carriedItem());
            }
            case ClientboundSetCursorItemPacket cursor -> item(cursor.contents());
            case ClientboundMerchantOffersPacket trades -> {
                for (MerchantOffer offer : trades.getOffers()) {
                    item(offer.getResult());
                    item(offer.getBaseCostA());
                    item(offer.getCostB());
                }
            }
            case ClientboundSetEquipmentPacket worn -> {
                for (Pair<EquipmentSlot, ItemStack> slot : worn.getSlots()) item(slot.getSecond());
            }
            case ClientboundSetEntityDataPacket data -> {
                for (SynchedEntityData.DataValue<?> value : data.packedItems()) if (value.value() instanceof ItemStack stack) item(stack);
            }
            default -> {
            }
        }
    }

    private static void book(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        WrittenBookContent book = stack.get(DataComponents.WRITTEN_BOOK_CONTENT);
        if (book == null) return;
        List<Component> pages = book.getPages(false);
        for (int i = 0; i < Math.min(pages.size(), MAX_PAGES); i++) ClickClues.report(ClickClues.of(pages.get(i)), "a book");
    }

    private static void item(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return;
        model(stack, stack.get(DataComponents.ITEM_MODEL));
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null || data.isEmpty()) return;
        CompoundTag tag = ((CustomDataAccessor) (Object) data).hontun$tag();
        for (String key : tag.keySet()) {
            if (key.equals(BUKKIT_KEYS) && tag.get(key) instanceof CompoundTag values) {
                for (String own : values.keySet()) itemKey(stack, own, null);
            } else {
                itemKey(stack, key, ITEM_KEYS.get(key));
            }
        }
    }

    private static void itemKey(ItemStack stack, String key, String plugin) {
        String space = plugin != null ? key : key.substring(0, Math.max(0, key.indexOf(':')));
        if (space.isEmpty() || space.length() > MAX_NAMESPACE || !fresh(space)) return;
        if (plugin == null && named(space)) plugin = ChannelPlugins.known(space);
        if (plugin != null) PluginClues.add(plugin, PluginClues.Source.ITEM, key + " on " + name(stack), true);
    }

    private static void model(ItemStack stack, Identifier model) {
        String plugin = model == null ? null : PackMakers.model(model.getNamespace());
        if (plugin != null && fresh("/" + model.getNamespace())) PluginClues.add(plugin, PluginClues.Source.ITEM, "the model " + model + " on " + name(stack), false);
    }

    private static boolean fresh(String space) {
        synchronized (SPACES) {
            return ITEM_SPACES.size() < MAX_NAMESPACES && ITEM_SPACES.add(space);
        }
    }

    private static String name(ItemStack stack) {
        String name = ClickClues.label(stack.getHoverName()).replaceAll("\\p{Co}", "").strip();
        return name.isEmpty() ? "an item" : name;
    }

    private static void registry(ClientboundRegistryDataPacket packet) {
        Map<String, Integer> counts = new HashMap<>();
        boolean enchants = packet.registry().identifier().equals(Registries.ENCHANTMENT.identifier());
        int unknown = 0;
        for (RegistrySynchronization.PackedRegistryEntry e : packet.entries()) {
            String ns = e.id().getNamespace();
            if (ns.equals("minecraft")) {
                if (enchants && !vanillaEnchants().contains(e.id().getPath())) unknown++;
                continue;
            }
            if (counts.size() < MAX_NAMESPACES || counts.containsKey(ns)) counts.merge(ns, 1, Integer::sum);
        }
        String path = packet.registry().identifier().getPath();
        String kind = path.substring(path.lastIndexOf('/') + 1).replace('_', ' ');
        counts.forEach((ns, n) -> {
            synchronized (SPACES) {
                Space s = space(ns);
                if (s == null || s.kinds.size() >= MAX_KINDS && !s.kinds.containsKey(kind)) return;
                s.kinds.put(kind, n);
                report(ns, s);
            }
        });
        if (unknown >= UNKNOWN_ENCHANTS && !ServerSoftware.translated()) {
            PluginClues.add("EcoEnchants", PluginClues.Source.REGISTRY, unknown + " enchantments the game does not know", false);
        }
    }

    static void onTags(Map<String, Integer> counts) {
        counts.forEach((ns, n) -> {
            synchronized (SPACES) {
                Space s = space(ns);
                if (s == null || s.tags >= n) return;
                s.tags = n;
                report(ns, s);
            }
        });
    }

    private static void knownPack(KnownPack pack) {
        String name = PluginNames.dataPack(pack.namespace());
        if (name == null) name = PluginNames.dataPack(pack.id());
        if (name != null) PluginClues.add(name, PluginClues.Source.DATA_PACK, "the server offered the pack " + pack.namespace() + ":" + pack.id(), true);
    }

    private static void advancements(ClientboundUpdateAdvancementsPacket packet) {
        Map<String, Integer> counts = new HashMap<>();
        Set<String> toasts = new HashSet<>(), roots = new HashSet<>();
        for (AdvancementHolder a : PacketParts.advancements(packet)) {
            String ns = a.id().getNamespace();
            if (ns.equals("minecraft") || counts.size() >= MAX_NAMESPACES && !counts.containsKey(ns)) continue;
            counts.merge(ns, 1, Integer::sum);
            if (!a.value().isRoot() || a.value().display().isEmpty()) continue;
            if (PacketParts.tab(a)) roots.add(ns);
            if (PacketParts.toast(a)) toasts.add(ns);
        }
        counts.forEach((ns, n) -> {
            synchronized (SPACES) {
                Space s = space(ns);
                if (s == null) return;
                s.advancements = Math.max(s.advancements, n);
                s.root |= roots.contains(ns) && n > 1;
                s.toast |= toasts.contains(ns) && n == 1;
                report(ns, s);
            }
        });
    }

    private static Space space(String ns) {
        Space s = SPACES.get(ns);
        if (s != null) return s;
        if (SPACES.size() >= MAX_NAMESPACES || PluginNames.dataPack(ns) == null && !named(ns)) return null;
        s = new Space();
        SPACES.put(ns, s);
        return s;
    }

    private static boolean named(String namespace) {
        return ChannelPlugins.pluginNamespace(namespace) && !ChannelPlugins.clientMod(namespace)
                && ChannelPlugins.known(namespace) != null && !PluginScanner.excluded(namespace.toLowerCase(Locale.ROOT));
    }

    private static void report(String ns, Space s) {
        String pack = PluginNames.dataPack(ns);
        String registry = kinds(ns, s), advancements = advancements(ns, s), tags = s.tags + (s.tags == 1 ? " tag in " : " tags in ") + ns + ":";
        if (pack != null) {
            PluginClues.add(pack, PluginClues.Source.DATA_PACK, registry != null ? registry : advancements != null ? advancements : tags, true);
            return;
        }
        String name = ChannelPlugins.known(ns);
        if (registry != null) PluginClues.add(name, PluginClues.Source.REGISTRY, registry, true);
        if (advancements != null) PluginClues.add(name, PluginClues.Source.TOAST, advancements, true);
        if (s.tags > 0) PluginClues.add(name, PluginClues.Source.TAG, tags, true);
    }

    private static String kinds(String ns, Space s) {
        if (s.kinds.isEmpty()) return null;
        if (s.kinds.size() == 1) {
            Map.Entry<String, Integer> e = s.kinds.entrySet().iterator().next();
            return e.getValue() + " " + (e.getValue() == 1 ? e.getKey() : many(e.getKey())) + " in " + ns + ":";
        }
        List<String> names = new ArrayList<>();
        for (String k : s.kinds.keySet()) if (names.size() < 3) names.add(many(k));
        int more = s.kinds.size() - names.size();
        String last = more > 0 ? more + " more" : names.removeLast();
        return String.join(", ", names) + " and " + last + " in " + ns + ":";
    }

    private static String many(String kind) {
        return kind.endsWith("s") ? kind : kind.endsWith("y") ? kind.substring(0, kind.length() - 1) + "ies" : kind + "s";
    }

    private static String advancements(String ns, Space s) {
        if (s.advancements == 0) return null;
        if (s.root) return "its own advancement tab, " + ns + ":";
        if (s.toast) return "a pop-up message sent as an advancement, " + ns + ":";
        return s.advancements + (s.advancements == 1 ? " advancement in " : " advancements in ") + ns + ":";
    }

    private static Set<String> vanillaEnchants() {
        Set<String> known = vanillaEnchants;
        if (known != null) return known;
        Set<String> out = new HashSet<>();
        for (Field f : Enchantments.class.getFields()) {
            try {
                if (f.get(null) instanceof ResourceKey<?> key) out.add(key.identifier().getPath());
            } catch (Throwable ignored) {
            }
        }
        vanillaEnchants = out;
        return out;
    }

    static void onCommands(List<String> roots) {
        pendingCommands = roots;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        List<String> commands = pendingCommands;
        if (commands != null) {
            pendingCommands = null;
            commands(commands);
        }
        int v = ChannelOrigin.version();
        if (v != channelsVersion) {
            channelsVersion = v;
            channels();
        }
        SelfChanges.tick(mc);
        Screen screen = mc.gui.screen();
        if (screen != lastScreen) {
            lastScreen = screen;
            if (screen instanceof LecternScreen lectern) {
                ItemStack book = lectern.getMenu().getBook();
                if (book.isEmpty()) lastScreen = null;
                else book(book);
            } else if (screen instanceof BookViewScreen && mc.player != null) for (InteractionHand hand : InteractionHand.values()) book(mc.player.getItemInHand(hand));
        }
        if (mc.level == null || mc.getConnection() == null || mc.isLocalServer()) return;
        int stamp = ResourcePackInfo.stamp() * 31 + PackScan.version();
        if (stamp != packsStamp) {
            packsStamp = stamp;
            packs();
        }
        long now = System.currentTimeMillis();
        if (now - inspectAt < INSPECT_EVERY_MS) return;
        inspectAt = now;
        packs();
        inspect(mc);
    }

    private static void packs() {
        Map<String, String> why = new LinkedHashMap<>();
        Set<String> sure = new HashSet<>();
        for (ResourcePackInfo.Here h : ResourcePackInfo.here()) {
            ResourcePackInfo.Pack p = h.pack();
            boolean own = !h.earlier() && p.origin() == ResourcePackInfo.Origin.BACKEND, proxy = p.origin() == ResourcePackInfo.Origin.PROXY;
            for (PackMakers.Mark m : PackMakers.of(p.url(), PackScan.get(p.url(), p.hash()))) {
                String text = m.where() + (proxy ? "the pack the proxy sends" : h.earlier() ? "the pack kept from an earlier server" : "the pack");
                if (own && m.maker() && sure.add(m.plugin())) why.put(m.plugin(), text);
                else why.putIfAbsent(m.plugin(), text);
            }
        }
        PluginClues.only(PluginClues.Source.PACK, why, sure);
    }

    private static void inspect(Minecraft mc) {
        try {
            Scoreboard board = mc.level.getScoreboard();
            int slots = 0;
            for (PlayerInfo p : mc.getConnection().getOnlinePlayers()) if (TabInspector.layoutSlot(p.getProfile().id())) slots++;
            String tab = TabInspector.plugin(slots, board);
            if (tab != null) {
                for (String name : tab.split(", ")) {
                    if (name.equals("TAB")) PluginClues.add("TAB", PluginClues.Source.INSPECT, slots > 0 ? slots + (slots == 1 ? " layout slot" : " layout slots") + " in the tab list" : "its objectives in the scoreboard", true);
                    else if (name.startsWith("CMI")) PluginClues.add("CMI", PluginClues.Source.INSPECT, "its name plate teams in the scoreboard", true);
                }
            }
            Objective side = board.getDisplayObjective(DisplaySlot.SIDEBAR);
            if (side != null && "TAB".equals(ScoreboardInspector.plugin(side, board))) {
                PluginClues.add("TAB", PluginClues.Source.INSPECT, "it draws the sidebar", true);
            }
        } catch (Throwable ignored) {
        }
    }

    private static void commands(List<String> roots) {
        Set<String> names = new HashSet<>();
        Set<String> own = clientCommands();
        for (String r : roots) {
            String n = r.toLowerCase(Locale.ROOT);
            if (!own.contains(n)) names.add(n);
        }
        ProxySigns.onCommands(names);
        for (String n : names) {
            String plugin = PluginNames.command(n);
            if (plugin != null && !FabricLoader.getInstance().isModLoaded(n)) PluginClues.add(plugin, PluginClues.Source.COMMAND, "/" + n, false);
        }
        if (names.contains("lpv") || names.contains("lpb")) {
            PluginClues.add("LuckPerms", PluginClues.Source.COMMAND, names.contains("lpv") ? "/lpv" : "/lpb", true, true);
        }
        if (names.contains("btab")) PluginClues.add("TAB", PluginClues.Source.COMMAND, "/btab", true, true);
    }

    static Set<String> clientCommands() {
        Set<String> out = new HashSet<>();
        for (String type : CLIENT_COMMANDS) {
            try {
                Object active = Class.forName(type).getMethod("getActiveDispatcher").invoke(null);
                if (!(active instanceof CommandDispatcher<?> dispatcher)) continue;
                for (CommandNode<?> node : dispatcher.getRoot().getChildren()) out.add(node.getName().toLowerCase(Locale.ROOT));
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private static void channels() {
        List<String> proxy = new ArrayList<>(), server = new ArrayList<>();
        for (ChannelOrigin.Channel c : ChannelOrigin.list()) {
            if (c.proxy()) proxy.add(c.name());
            if (c.server() || !c.proxy() && !c.config()) server.add(c.name());
        }
        channels(proxy, true);
        channels(ChannelPlugins.withoutProxyVoice(server), false);
    }

    private static void channels(Collection<String> names, boolean proxy) {
        for (ChannelPlugins.Hit h : ChannelPlugins.resolve(names, PluginScanner.INSTANCE.results())) {
            if (ChannelPlugins.clientMod(h.namespace())) continue;
            String main = h.channels().stream().filter(c -> PluginNames.channel(c).size() == 1).findFirst().orElse(h.channels().getFirst());
            int more = h.channels().size() - 1;
            String why = (!proxy ? "the channel " : h.namespace().equals(ChannelPlugins.BADLION) ? "the proxy sent " : "the proxy registered ") + main + (more > 0 ? " and " + more + " more" : "");
            PluginClues.add(h.plugin(), PluginClues.Source.CHANNEL, why, h.possible().isEmpty(), proxy);
        }
    }

    static void clear() {
        synchronized (SPACES) {
            SPACES.clear();
            ITEM_SPACES.clear();
            tabAt = 0;
        }
        pendingCommands = null;
        inspectAt = 0;
        packsStamp = -1;
    }
}
