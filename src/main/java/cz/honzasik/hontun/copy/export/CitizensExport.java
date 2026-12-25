package cz.honzasik.hontun.copy.export;

import cz.honzasik.hontun.copy.CopyStore;
import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.capture.Hologram;
import cz.honzasik.hontun.copy.capture.ItemInfo;
import cz.honzasik.hontun.copy.capture.Npc;
import cz.honzasik.hontun.copy.format.MiniMessageWriter;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.scores.TeamColor;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public final class CitizensExport {
    private static final Map<String, String> SLOTS = Map.of(
        "MAINHAND", "hand", "OFFHAND", "off_hand", "HEAD", "helmet", "CHEST", "chestplate",
        "LEGS", "leggings", "FEET", "boots", "BODY", "body", "SADDLE", "saddle");
    private static final List<String> SLOT_ORDER = List.of("MAINHAND", "OFFHAND", "HEAD", "CHEST", "LEGS", "FEET", "BODY", "SADDLE");
    private static final double LINE_HEIGHT = 0.4;
    private static final double TEXT_LIFT = 0.2;
    private static final double SAME_SPOT = 0.02;
    private static final double MARGIN = 0.001;

    private record Row(double anchor, String text) {}

    private record Extra(String type, double x, double y, double z, float yaw, float pitch, ItemInfo item, String block, Hologram.Props props, boolean mounted) {}

    private CitizensExport() {}

    public static String unsupported(Npc npc) {
        return "minecraft".equals(npc.namespace()) ? null : "it is a modded mob (" + npc.type() + ")";
    }

    public static Output export(List<Npc> npcs) {
        Output out = new Output(Target.CITIZENS);
        List<Object> list = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        boolean extra = false;
        for (Npc npc : npcs) {
            if (unsupported(npc) != null) continue;
            extra |= entries(npc, list, taken, out.notes);
        }
        Map<String, Object> root = Yaml.map();
        root.put("last-created-npc-id", list.size() - 1);
        root.put("npc", list);
        out.files.put("Citizens/saves.yml", Yaml.write(root));
        Notes notes = out.notes;
        notes.add("click actions, commands, permissions and view rules can't be seen from the client, they were left out");
        notes.add("World names are guessed from the dimension (world, world_nether, world_the_end), fix traits.location.world if your worlds are named differently");
        notes.add("Stop the server before replacing Citizens/saves.yml, Citizens saves over it while running");
        if (extra) notes.add("the items and blocks above the NPC are extra Citizens NPCs saved right after it");
        return out;
    }

    private static boolean entries(Npc npc, List<Object> list, Set<String> taken, Notes notes) {
        double top = npc.y() + npc.height();
        List<Row> rows = new ArrayList<>();
        for (int i = 0; i < npc.lines().size(); i++) {
            rows.add(new Row(npc.linePlates().get(i).y() - top - TEXT_LIFT, MiniMessageWriter.citizens(npc.lines().get(i), notes)));
        }
        List<Extra> extras = new ArrayList<>();
        for (Npc.Carried c : npc.carried()) carried(npc, c.hologram(), c.mounted(), top, rows, extras, notes);
        rows.sort(Comparator.comparingDouble(Row::anchor));
        list.add(entry(npc, list.size(), taken, rows, notes));
        String world = CopyStore.world(npc.dimension());
        for (int i = 0; i < extras.size(); i++) list.add(extra(extras.get(i), list.size(), npc.fileUuid(), i, world, notes));
        return !extras.isEmpty();
    }

    private static void carried(Npc npc, Hologram h, boolean mounted, double top, List<Row> rows, List<Extra> extras, Notes notes) {
        switch (h.kind()) {
            case ITEM_DISPLAY -> extras.add(new Extra("ITEM_DISPLAY", h.x(), h.y(), h.z(), h.yaw(), h.pitch(), h.item(), null, h.props(), mounted));
            case BLOCK_DISPLAY -> {
                Identifier id = Identifier.tryParse(h.block());
                if (id == null || !BuiltInRegistries.ITEM.containsKey(id)) {
                    notes.add("Citizens can only show a block that has an item, the " + path(h.block()) + " block above the NPC was left out");
                    return;
                }
                if (!h.blockDefault()) notes.add("Citizens only shows the default block state, block properties were left out");
                extras.add(new Extra("BLOCK_DISPLAY", h.x(), h.y(), h.z(), h.yaw(), h.pitch(), null, h.block(), h.props(), mounted));
            }
            default -> {
                for (Hologram.Line l : h.lines()) {
                    if (l.item() == null) continue;
                    double x = h.x() + l.dx();
                    double z = h.z() + l.dz();
                    if (l.type() != Hologram.Type.ICON) {
                        extras.add(new Extra("ITEM_DISPLAY", x, l.displayY(), z, l.yaw(), 0f, l.item(), null, l.display(), false));
                    } else if (l.item().components().isEmpty() && l.item().count() == 1
                        && Math.abs(x - npc.x()) < SAME_SPOT && Math.abs(z - npc.z()) < SAME_SPOT) {
                        rows.add(new Row(l.at() - top, "<item:" + l.item().path() + ">"));
                    } else {
                        extras.add(new Extra("ITEM", x, l.at(), z, 0f, 0f, l.item(), null, null, false));
                    }
                }
            }
        }
    }

    private static Map<String, Object> entry(Npc npc, int id, Set<String> taken, List<Row> rows, Notes notes) {
        npc.notes().forEach(notes::add);
        npc.lineNotes().forEach(notes::add);
        String world = CopyStore.world(npc.dimension());
        boolean named = !npc.name().isBlank();
        Map<String, Object> m = Yaml.map();
        String name = named ? MiniMessageWriter.citizens(npc.name(), notes) : "npc" + id;
        m.put("name", name);
        m.put("uuid", npc.fileUuid());

        Map<String, Object> meta = Yaml.map();
        Map<String, Object> traits = Yaml.map();
        List<String> names = new ArrayList<>(List.of("type", "location", "spawned", "scoreboardtrait"));

        traits.put("type", new Yaml.Raw(npc.bukkitType()));
        Map<String, Object> location = location(world, npc.x(), npc.y(), npc.z(), npc.yaw(), npc.pitch());
        location.put("bodyYaw", round(npc.yaw()));
        traits.put("location", location);
        traits.put("spawned", true);
        Map<String, Object> scoreboard = Yaml.map();
        if (npc.glowing()) {
            meta.put("glowing", true);
            scoreboard.put("color", new Yaml.Raw((npc.glowColor() == null ? "white" : npc.glowColor()).toUpperCase(Locale.ROOT)));
        }
        traits.put("scoreboardtrait", scoreboard);

        meta.put("collidable", npc.collidable());
        if (!named || npc.nameplate() == Npc.Nameplate.HIDDEN) meta.put("nameplate-visible", "false");
        else if (npc.nameplate() == Npc.Nameplate.HOVER) meta.put("nameplate-visible", "hover");
        if (npc.player() && !taken.add(name)) meta.put("always-use-name-hologram", true);
        if (npc.tab()) meta.put("removefromtablist", false);

        skin(npc, meta, traits, names, notes);
        equipment(npc, traits, names);

        if (Math.abs(npc.scale() - 1.0) > 1.0e-6) {
            Map<String, Object> attributes = Yaml.map();
            attributes.put("minecraft:scale", round(npc.scale()));
            Map<String, Object> trait = Yaml.map();
            trait.put("attributes", attributes);
            traits.put("attributetrait", trait);
            names.add("attributetrait");
        }
        if (!rows.isEmpty()) {
            traits.put("hologramtrait", hologram(rows, named && npc.nameplate() == Npc.Nameplate.SHOWN));
            names.add("hologramtrait");
        }
        Npc.Seat seat = npc.seat();
        if (seat != null) {
            Map<String, Object> trait = Yaml.map();
            trait.put("sittingAt", location(world, seat.x(), seat.mount(), seat.z(), npc.yaw(), npc.pitch()));
            traits.put("sittrait", trait);
            names.add("sittrait");
        } else if (npc.pose() != null && !"STANDING".equals(npc.pose())) {
            Map<String, Object> trait = Yaml.map();
            trait.put("pose", new Yaml.Raw(npc.pose()));
            traits.put("entitypose", trait);
            names.add("entitypose");
        }
        if (npc.baby()) {
            Map<String, Object> trait = Yaml.map();
            trait.put("age", -24000);
            trait.put("locked", true);
            traits.put("age", trait);
            names.add("age");
        }
        villager(npc, traits, names, notes);
        if (npc.look() == Npc.Look.YES) {
            Map<String, Object> trait = Yaml.map();
            trait.put("enabled", true);
            traits.put("lookclose", trait);
            names.add("lookclose");
        }
        if (npc.invisible()) notes.add("Citizens can't make an NPC invisible, the copy is visible");

        m.put("metadata", meta);
        m.put("traits", traits);
        m.put("traitnames", String.join(",", names));
        return m;
    }

    private static Map<String, Object> hologram(List<Row> rows, boolean nameShown) {
        double previous = nameShown ? 0.0 : -LINE_HEIGHT;
        boolean spaced = false;
        List<Object> lines = new ArrayList<>();
        for (Row r : rows) {
            Map<String, Object> l = Yaml.map();
            l.put("text", r.text());
            double bottom = round(r.anchor() - previous - LINE_HEIGHT);
            if (Math.abs(bottom) > MARGIN) {
                Map<String, Object> margin = Yaml.map();
                margin.put("bottom", bottom);
                l.put("margin", margin);
                spaced = true;
            } else {
                bottom = 0.0;
            }
            previous += bottom + LINE_HEIGHT;
            lines.add(l);
        }
        Map<String, Object> trait = Yaml.map();
        if (spaced) trait.put("lineHeight", LINE_HEIGHT);
        trait.put("lines", lines);
        return trait;
    }

    private static Map<String, Object> extra(Extra e, int id, String owner, int index, String world, Notes notes) {
        Map<String, Object> m = Yaml.map();
        m.put("name", "npc" + id);
        m.put("uuid", UUID.nameUUIDFromBytes((owner + "/" + index).getBytes(StandardCharsets.UTF_8)).toString());
        Map<String, Object> item = Yaml.map();
        item.put("type", e.item() == null ? path(e.block()) : e.item().path());
        item.put("amount", e.item() == null ? 1 : e.item().count());
        String itemMeta = e.item() == null ? null : BukkitStack.itemMeta(e.item());
        if (itemMeta != null) item.put("meta", itemMeta);
        m.put("itemprovider", item);

        Map<String, Object> meta = Yaml.map();
        meta.put("nameplate-visible", "false");
        Map<String, Object> traits = Yaml.map();
        List<String> names = new ArrayList<>(List.of("type", "location", "spawned"));
        traits.put("type", new Yaml.Raw(e.type()));
        traits.put("location", location(world, e.x(), e.y(), e.z(), e.yaw(), e.pitch()));
        traits.put("spawned", true);
        Hologram.Props p = e.props();
        if (p == null) {
            Map<String, Object> gravity = Yaml.map();
            gravity.put("enabled", true);
            traits.put("gravity", gravity);
            names.add("gravity");
        } else {
            traits.put("displaytrait", display(p));
            names.add("displaytrait");
            if (e.item() != null && p.context() != null) {
                Map<String, Object> trait = Yaml.map();
                trait.put("transform", new Yaml.Raw(p.context().toUpperCase(Locale.ROOT)));
                traits.put("itemdisplaytrait", trait);
                names.add("itemdisplaytrait");
            }
            if (p.glowing()) {
                meta.put("glowing", true);
                String color = p.glow() == -1 ? null : teamColor(p.glow());
                if (color != null) {
                    Map<String, Object> scoreboard = Yaml.map();
                    scoreboard.put("color", new Yaml.Raw(color));
                    traits.put("scoreboardtrait", scoreboard);
                    names.add("scoreboardtrait");
                } else if (p.glow() != -1) {
                    notes.add("Citizens can only make an NPC glow in one of the 16 team colours, the item above the NPC glows white");
                }
            }
        }
        if (e.mounted()) {
            Map<String, Object> mount = Yaml.map();
            mount.put("mountedon", owner);
            traits.put("mounttrait", mount);
            names.add("mounttrait");
        }
        m.put("metadata", meta);
        m.put("traits", traits);
        m.put("traitnames", String.join(",", names));
        return m;
    }

    private static Map<String, Object> display(Hologram.Props p) {
        Map<String, Object> m = Yaml.map();
        m.put("billboard", new Yaml.Raw(p.billboard().toUpperCase(Locale.ROOT)));
        if (p.brightness() != -1) {
            m.put("blockLight", (p.brightness() >> 4) & 0xF);
            m.put("skyLight", (p.brightness() >> 20) & 0xF);
        }
        m.put("scale", vector(p.sx(), p.sy(), p.sz()));
        m.put("offset", vector(p.tx(), p.ty(), p.tz()));
        if (turned(p.left())) m.put("leftRotation", quaternion(p.left()));
        if (turned(p.right())) m.put("rightRotation", quaternion(p.right()));
        if (p.shadowRadius() > 0) {
            m.put("shadowRadius", round(p.shadowRadius()));
            m.put("shadowStrength", round(p.shadowStrength()));
        }
        if (Math.abs(p.viewRange() - 1f) > 0.001f) m.put("viewRange", round(p.viewRange()));
        return m;
    }

    private static Map<String, Object> vector(float x, float y, float z) {
        Map<String, Object> m = Yaml.map();
        m.put("0", round(x));
        m.put("1", round(y));
        m.put("2", round(z));
        return m;
    }

    private static boolean turned(Hologram.Quat q) {
        return q != null && (Math.abs(q.x()) > 1.0e-6f || Math.abs(q.y()) > 1.0e-6f || Math.abs(q.z()) > 1.0e-6f || Math.abs(q.w() - 1f) > 1.0e-6f);
    }

    private static Map<String, Object> quaternion(Hologram.Quat q) {
        Map<String, Object> m = Yaml.map();
        m.put("x", (double) q.x());
        m.put("y", (double) q.y());
        m.put("z", (double) q.z());
        m.put("w", (double) q.w());
        return m;
    }

    private static String teamColor(int rgb) {
        for (TeamColor c : TeamColor.values()) {
            if ((c.rgb() & 0xFFFFFF) == (rgb & 0xFFFFFF)) return c.getSerializedName().toUpperCase(Locale.ROOT);
        }
        return null;
    }

    private static String path(String id) {
        int colon = id.indexOf(':');
        return colon < 0 ? id : id.substring(colon + 1);
    }

    private static void skin(Npc npc, Map<String, Object> meta, Map<String, Object> traits, List<String> names, Notes notes) {
        Npc.Skin skin = npc.skin();
        if (skin != null) {
            String id = skin.profileId() == null ? null : skin.profileId().replace("-", "");
            String skinName = "cit-" + (id == null || id.length() < 12 ? "skin" : id.substring(0, 12));
            Map<String, Object> trait = Yaml.map();
            trait.put("skinName", skinName);
            trait.put("textureRaw", skin.value());
            trait.put("signature", skin.signature());
            trait.put("updateSkins", false);
            trait.put("fetchDefaultSkin", false);
            trait.put("modelType", new Yaml.Raw(skin.slim() ? "SLIM" : "WIDE"));
            traits.put("skintrait", trait);
            meta.put("cached-skin-uuid-name", skinName);
            if (skin.profileId() != null) meta.put("cached-skin-uuid", skin.profileId());
            names.add("skintrait");
        } else if (npc.player()) {
            Map<String, Object> trait = Yaml.map();
            trait.put("fetchDefaultSkin", false);
            trait.put("updateSkins", false);
            traits.put("skintrait", trait);
            names.add("skintrait");
            notes.add("the NPC has no skin, Citizens shows a default skin that may differ");
        }
        Npc.Layers layers = npc.layers();
        if (layers != null) {
            Map<String, Object> trait = Yaml.map();
            trait.put("cape", layers.cape());
            trait.put("hat", layers.hat());
            trait.put("jacket", layers.jacket());
            trait.put("left-sleeve", layers.leftSleeve());
            trait.put("right-sleeve", layers.rightSleeve());
            trait.put("left-pants", layers.leftPants());
            trait.put("right-pants", layers.rightPants());
            traits.put("skinlayers", trait);
            names.add("skinlayers");
        }
    }

    private static void equipment(Npc npc, Map<String, Object> traits, List<String> names) {
        Map<String, Object> equipment = Yaml.map();
        for (String slot : SLOT_ORDER) {
            Npc.Item item = npc.equipment().get(slot);
            if (item != null && item.info() != null) equipment.put(SLOTS.get(slot), item(item));
        }
        if (equipment.isEmpty()) return;
        traits.put("equipment", equipment);
        names.add("equipment");
        Object hand = equipment.get("hand");
        if (hand == null) return;
        traits.put("inventory", List.of(hand));
        names.add("inventory");
    }

    private static Map<String, Object> item(Npc.Item item) {
        Map<String, Object> m = Yaml.map();
        m.put("type", item.info().path());
        m.put("amount", item.info().count());
        String meta = BukkitStack.itemMeta(item.patch());
        if (meta != null) m.put("meta", meta);
        return m;
    }

    private static void villager(Npc npc, Map<String, Object> traits, List<String> names, Notes notes) {
        if (npc.profession() == null) return;
        traits.put("profession", new Yaml.Raw(npc.profession().toUpperCase(Locale.ROOT)));
        names.add("profession");
        boolean villager = "minecraft:villager".equals(npc.type());
        boolean plains = npc.villagerType() == null || "plains".equals(npc.villagerType());
        if (villager && (!plains || npc.villagerLevel() > 1)) {
            Map<String, Object> trait = Yaml.map();
            trait.put("level", Math.max(1, npc.villagerLevel()));
            trait.put("type", "minecraft:" + (plains ? "plains" : npc.villagerType()));
            traits.put("villagertrait", trait);
            names.add("villagertrait");
        } else if (!villager && !plains) {
            notes.add("Citizens can only set the biome of villagers, it was left out");
        }
    }

    private static Map<String, Object> location(String world, double x, double y, double z, float yaw, float pitch) {
        Map<String, Object> l = Yaml.map();
        l.put("world", world);
        l.put("x", round(x));
        l.put("y", round(y));
        l.put("z", round(z));
        l.put("yaw", round(yaw));
        l.put("pitch", round(pitch));
        return l;
    }

    private static double round(double d) {
        return Math.round(d * 10000.0) / 10000.0;
    }
}
