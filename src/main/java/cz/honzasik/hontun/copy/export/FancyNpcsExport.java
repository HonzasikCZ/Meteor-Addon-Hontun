package cz.honzasik.hontun.copy.export;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import cz.honzasik.hontun.copy.CopyStore;
import cz.honzasik.hontun.copy.Names;
import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.capture.Hologram;
import cz.honzasik.hontun.copy.capture.Npc;
import cz.honzasik.hontun.copy.format.MiniMessageWriter;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class FancyNpcsExport {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final String CREATOR = "00000000-0000-0000-0000-000000000000";
    private static final Set<String> SLOTS = Set.of("MAINHAND", "OFFHAND", "FEET", "LEGS", "CHEST", "HEAD");
    private static final Set<String> PLAYER_POSES = Set.of("crouching", "sleeping", "swimming", "sitting");
    private static final Set<String> CAMELS = Set.of("minecraft:camel", "minecraft:camel_husk");

    private FancyNpcsExport() {}

    public static String unsupported(Npc npc) {
        return "minecraft".equals(npc.namespace()) ? null : "it is a modded mob (" + npc.type() + ")";
    }

    public static Output export(List<Npc> npcs, List<Hologram> holograms) {
        Output out = new Output(Target.FANCY_NPCS);
        Names names = new Names();
        Map<String, Object> all = Yaml.map();
        List<Npc> shown = new ArrayList<>();
        for (Npc npc : npcs) {
            if (unsupported(npc) != null) continue;
            all.put(npc.fileUuid(), entry(npc, names, out));
            shown.add(npc);
        }
        Map<String, Object> root = Yaml.map();
        root.put("npcs", all);
        out.files.put("FancyNpcs/npcs.yml", Yaml.write(root));
        Notes notes = out.notes;
        notes.add("click actions, permissions, cooldowns, view rules and mirrored skins can't be seen from the client, they were left out");
        notes.add("World names are guessed from the dimension (world, world_nether, world_the_end), fix location.world if your worlds are named differently");
        notes.add("Stop the server before replacing FancyNpcs/npcs.yml and copy the FancyNpcs/.data folder along with it, FancyNpcs saves over npcs.yml while running");
        boolean carries = shown.stream().anyMatch(npc -> !npc.carried().isEmpty());
        if (carries || !holograms.isEmpty()) out.files.put(FancyExport.FILE, FancyExport.file(holograms, shown, notes));
        if (carries) {
            notes.add("the lines and items above the NPC are FancyHolograms holograms, copy the FancyHolograms folder too");
            notes.add(FancyExport.STOP);
        }
        return out;
    }

    private static Map<String, Object> entry(Npc npc, Names names, Output out) {
        Notes notes = out.notes;
        npc.notes().forEach(notes::add);
        Map<String, Object> m = Yaml.map();
        m.put("name", names.next(npc.name().plain(), npc.player() ? "npc" : npc.typePath()));
        m.put("creator", CREATOR);
        m.put("displayName", displayName(npc, notes));
        m.put("type", new Yaml.Raw(npc.bukkitType()));
        Npc.Seat seat = npc.seat();
        String world = CopyStore.world(npc.dimension());
        if (seat != null && npc.player()) m.put("location", location(world, seat.x(), seat.mount(), seat.z(), npc.yaw(), npc.pitch()));
        else m.put("location", location(world, npc.x(), npc.y(), npc.z(), npc.yaw(), npc.pitch()));
        m.put("showInTab", npc.tab());
        m.put("spawnEntity", true);
        m.put("collidable", npc.collidable());
        m.put("glowing", npc.glowing());
        m.put("glowingColor", npc.glowColor() == null ? "white" : npc.glowColor());
        m.put("turnToPlayer", npc.look() == Npc.Look.YES);
        m.put("turnToPlayerDistance", -1);
        m.put("interactionCooldown", 0.0);
        m.put("scale", round(npc.scale()));
        m.put("visibility_distance", -1);
        m.put("visibility", new Yaml.Raw("ALL"));
        m.put("skin", skin(npc, out));
        Map<String, Object> equipment = equipment(npc, notes);
        if (!equipment.isEmpty()) m.put("equipment", equipment);
        Map<String, Object> attributes = attributes(npc, notes);
        if (!attributes.isEmpty()) m.put("attributes", attributes);
        if (npc.layers() != null && !npc.layers().all()) notes.add("FancyNpcs can't hide skin layers, all of them show");
        return m;
    }

    private static String displayName(Npc npc, Notes notes) {
        if (npc.name().isBlank()) return "<empty>";
        if (npc.nameplate() == Npc.Nameplate.HIDDEN) {
            notes.add("the name is hidden, so the FancyNpcs copy shows no name");
            return "<empty>";
        }
        if (npc.nameplate() == Npc.Nameplate.HOVER) notes.add("FancyNpcs can't show a name only on hover, it always shows");
        return MiniMessageWriter.write(npc.name(), notes);
    }

    private static Map<String, Object> skin(Npc npc, Output out) {
        Map<String, Object> m = Yaml.map();
        Npc.Skin skin = npc.skin();
        if (skin != null) {
            String id = skin.url() != null ? skin.url() : skin.profileId();
            if (id != null) {
                String variant = skin.slim() ? "SLIM" : "AUTO";
                m.put("identifier", id);
                m.put("variant", new Yaml.Raw(variant));
                String key = Base64.getEncoder().encodeToString(id.getBytes(StandardCharsets.UTF_8));
                out.files.put("FancyNpcs/.data/skins/" + key + ".json", cache(id, variant, skin));
            } else {
                out.notes.add("the skin has no texture link, FancyNpcs shows a default skin");
            }
        } else if (npc.player()) {
            out.notes.add("the NPC has no skin, FancyNpcs shows a default skin");
        }
        m.put("mirrorSkin", false);
        return m;
    }

    private static String cache(String id, String variant, Npc.Skin skin) {
        JsonObject data = new JsonObject();
        data.addProperty("identifier", id);
        data.addProperty("variant", variant);
        data.addProperty("textureValue", skin.value());
        data.addProperty("textureSignature", skin.signature());
        JsonObject root = new JsonObject();
        root.add("skinData", data);
        root.addProperty("lastUpdated", 0);
        root.addProperty("timeToLive", 0);
        return GSON.toJson(root);
    }

    private static Map<String, Object> equipment(Npc npc, Notes notes) {
        Map<String, Object> m = Yaml.map();
        for (Map.Entry<String, Npc.Item> e : npc.equipment().entrySet()) {
            if (!SLOTS.contains(e.getKey())) {
                notes.add("FancyNpcs has no " + e.getKey().toLowerCase(Locale.ROOT) + " slot, that item was left out");
                continue;
            }
            m.put(e.getKey(), FancyExport.itemStack(e.getValue().info()));
        }
        return m;
    }

    private static Map<String, Object> attributes(Npc npc, Notes notes) {
        Map<String, Object> m = Yaml.map();
        String pose = npc.sitting() ? "sitting" : npc.pose() == null ? "standing" : npc.pose().toLowerCase(Locale.ROOT);
        if (!"standing".equals(pose)) {
            String shown = pose.replace('_', ' ');
            String kind = npc.typePath().replace('_', ' ');
            if (npc.player()) {
                if (PLAYER_POSES.contains(pose)) m.put("pose", pose);
                else notes.add("FancyNpcs can't set the " + shown + " pose, it was left out");
            } else if ("sitting".equals(pose) && CAMELS.contains(npc.type())) {
                notes.add("FancyNpcs can't load a sitting " + kind + " from npcs.yml without losing its name, the sitting pose was left out");
            } else {
                notes.add("FancyNpcs can't set the " + shown + " pose of " + (kind.matches("[aeiou].*") ? "an " : "a ") + kind + ", it was left out");
            }
        }
        if (npc.baby()) {
            if (npc.ageable()) m.put("baby", "true");
            else notes.add("FancyNpcs can't make a baby " + npc.typePath().replace('_', ' ') + ", the copy is grown up");
        }
        if ("minecraft:villager".equals(npc.type())) {
            if (npc.profession() != null && !"none".equals(npc.profession())) m.put("profession", npc.profession());
            if (npc.villagerType() != null && !"plains".equals(npc.villagerType())) m.put("type", npc.villagerType());
            if (npc.villagerLevel() > 1) notes.add("FancyNpcs can't set the villager level, it was left out");
        } else if (npc.profession() != null && (!"none".equals(npc.profession()) || !"plains".equals(npc.villagerType()))) {
            notes.add("FancyNpcs can only set the profession and biome of villagers, they were left out");
        }
        if (npc.invisible()) m.put("invisible", "true");
        return m;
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
