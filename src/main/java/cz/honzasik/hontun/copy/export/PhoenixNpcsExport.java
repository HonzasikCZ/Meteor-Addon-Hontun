package cz.honzasik.hontun.copy.export;

import cz.honzasik.hontun.copy.CopyStore;
import cz.honzasik.hontun.copy.Names;
import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.capture.Npc;
import cz.honzasik.hontun.copy.format.Dialects;
import cz.honzasik.hontun.copy.format.LegacyWriter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PhoenixNpcsExport {
    private static final int MAX_ID = 32;
    private static final double PLAYER_HEIGHT = 1.8;
    private static final double NAMEPLATE = 0.25;
    private static final float BODY_STRAIGHT = 5f;
    private static final Map<String, String> SLOTS = Map.of(
        "MAINHAND", "hand", "OFFHAND", "off_hand", "HEAD", "head", "CHEST", "chest", "LEGS", "legs", "FEET", "feet");
    private static final Set<String> SADDLED = Set.of("pig", "strider", "horse", "donkey", "mule", "skeleton_horse",
        "zombie_horse", "camel", "camel_husk");
    private static final Set<String> CAMELS = Set.of("camel", "camel_husk");

    private PhoenixNpcsExport() {}

    public static String unsupported(Npc npc) {
        return "minecraft".equals(npc.namespace()) ? null : "it is a modded mob (" + npc.type() + ")";
    }

    public static Output export(List<Npc> npcs) {
        Output out = new Output(Target.PHOENIX_NPCS);
        Notes notes = out.notes;
        Names names = new Names();
        for (Npc npc : npcs) {
            if (unsupported(npc) != null) continue;
            String id = names.next(npc.name().plain(), npc.player() ? "npc" : npc.typePath(), MAX_ID);
            entry(npc, id, out);
        }
        notes.add("click actions, permissions, cooldowns, view rules and mirrored skins can't be seen from the client, they were left out");
        notes.add("World names are guessed from the dimension (world, world_nether, world_the_end), fix location.world if your worlds are named differently");
        return out;
    }

    private static void entry(Npc npc, String id, Output out) {
        Notes notes = out.notes;
        for (String note : npc.notes()) if (!Npc.AS_PLAYER.equals(note)) notes.add(note);
        npc.lineNotes().forEach(notes::add);
        boolean mannequin = npc.player() && !npc.tab();
        if (mannequin) notes.add("player NPCs use the MANNEQUIN type, set entity-type to PLAYER on servers older than 1.21.9");
        else if (npc.player() && Math.abs(npc.yaw()) > BODY_STRAIGHT) notes.add("the NPC is in the tab list, so it stays a PLAYER, and PhoenixNPCs turns the body of those away from the head on 26.x servers");
        boolean camel = CAMELS.contains(npc.typePath());
        boolean seated = npc.seat() != null && !camel;
        double y = seated ? npc.seat().mount() : npc.y();

        Map<String, Object> m = Yaml.map();
        m.put("identifier", id);
        m.put("display-name", label(npc, id));
        m.put("enabled", true);
        m.put("location", PhoenixHologramsExport.location(CopyStore.world(npc.dimension()), npc.x(), y, npc.z(), npc.yaw(), npc.pitch()));
        m.put("entity-type", new Yaml.Raw(mannequin ? "MANNEQUIN" : npc.bukkitType()));
        Map<String, Object> skin = skin(npc, notes);
        if (!skin.isEmpty()) m.put("skin", skin);
        m.put("scale", PhoenixHologramsExport.round(npc.scale()));
        Map<String, Object> glow = Yaml.map();
        glow.put("enabled", npc.glowing());
        glow.put("color", PhoenixHologramsExport.raw(npc.glowColor() == null ? "white" : npc.glowColor()));
        m.put("glow", glow);
        m.put("look-at-player", npc.look() == Npc.Look.YES);
        m.put("show-in-tab", npc.tab());
        m.put("collidable", npc.collidable());
        String pose = seated ? "SITTING" : npc.pose() == null ? "STANDING" : npc.pose();
        if (camel && (npc.seat() != null || "SITTING".equals(pose))) {
            notes.add("PhoenixNPCs can't make a camel sit, the copy stands");
            pose = "STANDING";
        }
        m.put("pose", new Yaml.Raw(pose));
        Map<String, Object> equipment = equipment(npc, notes);
        if (!equipment.isEmpty()) m.put("equipment", equipment);
        if (npc.nameplate() == Npc.Nameplate.HOVER && npc.nameDrawn()) {
            Map<String, Object> hover = Yaml.map();
            hover.put("enabled", true);
            m.put("nameplate-hover", hover);
            if (!npc.lines().isEmpty() || !npc.carried().isEmpty()) notes.add("PhoenixNPCs shows the lines and items above the NPC only on hover, the same as its name");
        }
        Map<String, Object> properties = properties(npc, notes);
        if (!properties.isEmpty()) m.put("properties", properties);
        out.files.put("PhoenixNPCs/npcs/" + id + ".yml", Yaml.write(m));

        if (!npc.nameDrawn() && !npc.name().isBlank()) notes.add("the name is hidden, so the PhoenixNPCs copy shows no name");
        double base = (npc.player() ? npc.y() + PLAYER_HEIGHT * npc.scale() : y + npc.height()) + NAMEPLATE;
        Map<String, Object> nameplate = PhoenixHologramsExport.nameplate(npc, id, base, notes);
        if (nameplate == null) return;
        out.files.put(PhoenixHologramsExport.FOLDER + PhoenixHologramsExport.NPC_PREFIX + id + ".yml", Yaml.write(nameplate));
        notes.add("the name, lines and items above the NPC are a PhoenixHolograms hologram, copy the PhoenixHolograms folder too");
    }

    private static String label(Npc npc, String id) {
        for (StyledText row : npc.name().lines()) {
            if (!row.isBlank()) return LegacyWriter.write(row, Dialects.AMPERSAND_HEX, null);
        }
        return "&a" + id;
    }

    private static Map<String, Object> skin(Npc npc, Notes notes) {
        Map<String, Object> m = Yaml.map();
        Npc.Skin skin = npc.skin();
        if (skin != null) {
            m.put("value", skin.value());
            m.put("signature", skin.signature());
        } else if (npc.player()) {
            notes.add("the NPC has no skin, PhoenixNPCs shows a default skin");
        }
        Npc.Layers layers = npc.layers();
        if (layers != null && !layers.all()) {
            List<Object> hidden = new ArrayList<>();
            if (!layers.cape()) hidden.add("cape");
            if (!layers.jacket()) hidden.add("jacket");
            if (!layers.leftSleeve()) hidden.add("left-sleeve");
            if (!layers.rightSleeve()) hidden.add("right-sleeve");
            if (!layers.leftPants()) hidden.add("left-pants");
            if (!layers.rightPants()) hidden.add("right-pants");
            if (!layers.hat()) hidden.add("hat");
            m.put("hidden-layers", hidden);
        }
        return m;
    }

    private static Map<String, Object> equipment(Npc npc, Notes notes) {
        Map<String, Object> m = Yaml.map();
        for (Map.Entry<String, Npc.Item> e : npc.equipment().entrySet()) {
            String slot = SLOTS.get(e.getKey());
            if (slot != null) m.put(slot, FancyExport.itemStack(e.getValue().info()));
            else if (!saddle(npc, e.getKey())) notes.add("PhoenixNPCs has no " + e.getKey().toLowerCase(Locale.ROOT) + " slot, that item was left out");
        }
        return m;
    }

    private static boolean saddle(Npc npc, String slot) {
        return "SADDLE".equals(slot) && SADDLED.contains(npc.typePath());
    }

    private static Map<String, Object> properties(Npc npc, Notes notes) {
        Map<String, Object> m = Yaml.map();
        if (npc.invisible()) m.put("invisible", "true");
        if (npc.baby()) m.put("armor_stand".equals(npc.typePath()) ? "small" : "baby", "true");
        for (String slot : npc.equipment().keySet()) if (saddle(npc, slot)) m.put("saddle", "true");
        if (npc.profession() == null) return m;
        boolean zombie = "zombie_villager".equals(npc.typePath());
        String prefix = zombie ? "zombie-villager-" : "villager-";
        if (npc.villagerType() != null && !"plains".equals(npc.villagerType())) m.put(prefix + "type", npc.villagerType().toUpperCase(Locale.ROOT));
        if (!"none".equals(npc.profession())) m.put(prefix + "profession", npc.profession().toUpperCase(Locale.ROOT));
        if (npc.villagerLevel() > 1) {
            if (zombie) notes.add("PhoenixNPCs can't set the level of a zombie villager, it was left out");
            else m.put(prefix + "level", String.valueOf(npc.villagerLevel()));
        }
        return m;
    }
}
