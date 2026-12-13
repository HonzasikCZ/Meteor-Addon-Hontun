package cz.honzasik.hontun.copy.export;

import cz.honzasik.hontun.copy.CopyStore;
import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.capture.Npc;
import cz.honzasik.hontun.copy.format.MiniMessageWriter;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class CitizensExport {
    private static final Map<String, String> SLOTS = Map.of(
        "MAINHAND", "hand", "OFFHAND", "off_hand", "HEAD", "helmet", "CHEST", "chestplate",
        "LEGS", "leggings", "FEET", "boots", "BODY", "body", "SADDLE", "saddle");
    private static final List<String> SLOT_ORDER = List.of("MAINHAND", "OFFHAND", "HEAD", "CHEST", "LEGS", "FEET", "BODY", "SADDLE");

    private CitizensExport() {}

    public static String unsupported(Npc npc) {
        return "minecraft".equals(npc.namespace()) ? null : "it is a modded mob (" + npc.type() + ")";
    }

    public static Output export(List<Npc> npcs) {
        Output out = new Output(Target.CITIZENS);
        List<Object> list = new ArrayList<>();
        Set<String> taken = new HashSet<>();
        for (Npc npc : npcs) {
            if (unsupported(npc) != null) continue;
            list.add(entry(npc, list.size(), taken, out.notes));
        }
        Map<String, Object> root = Yaml.map();
        root.put("last-created-npc-id", list.size() - 1);
        root.put("npc", list);
        out.files.put("Citizens/saves.yml", Yaml.write(root));
        Notes notes = out.notes;
        notes.add("click actions, commands, permissions and view rules can't be seen from the client, they were left out");
        notes.add("World names are guessed from the dimension (world, world_nether, world_the_end), fix traits.location.world if your worlds are named differently");
        notes.add("Stop the server before replacing Citizens/saves.yml, Citizens saves over it while running");
        return out;
    }

    private static Map<String, Object> entry(Npc npc, int id, Set<String> taken, Notes notes) {
        npc.notes().forEach(notes::add);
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
        if (!npc.lines().isEmpty()) {
            List<Object> lines = new ArrayList<>();
            for (StyledText line : npc.lines()) {
                Map<String, Object> l = Yaml.map();
                l.put("text", MiniMessageWriter.citizens(line, notes));
                lines.add(l);
            }
            Map<String, Object> trait = Yaml.map();
            trait.put("lines", lines);
            traits.put("hologramtrait", trait);
            names.add("hologramtrait");
        }
        Npc.Seat seat = npc.seat();
        if (seat != null) {
            Map<String, Object> trait = Yaml.map();
            trait.put("sittingAt", location(world, seat.x(), seat.y(), seat.z(), npc.yaw(), npc.pitch()));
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
