package cz.honzasik.hontun.copy.export;

import cz.honzasik.hontun.copy.CopyStore;
import cz.honzasik.hontun.copy.Names;
import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.Yaml;
import cz.honzasik.hontun.copy.capture.Hologram;
import cz.honzasik.hontun.copy.capture.ItemInfo;
import cz.honzasik.hontun.copy.capture.ItemPose;
import cz.honzasik.hontun.copy.capture.Npc;
import cz.honzasik.hontun.copy.format.MiniMessageWriter;
import net.minecraft.util.Mth;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public final class FancyExport {
    static final String FILE = "FancyHolograms/holograms.yml";
    static final String STOP = "Stop the server before replacing FancyHolograms/holograms.yml, FancyHolograms overwrites it while running";
    private static final double NAME_TAG_GAP = 0.025;
    private static final double TEXT_ROW = 0.25;

    private FancyExport() {}

    public static Output export(List<Hologram> holograms) {
        return export(holograms, List.of());
    }

    public static Output export(List<Hologram> holograms, List<Npc> npcs) {
        Output out = new Output(Target.FANCY_HOLOGRAMS);
        Notes notes = out.notes;
        out.files.put(FILE, file(holograms, npcs, notes));
        notes.add("World names are guessed from the dimension (world, world_nether, world_the_end), fix location.world if your worlds are named differently");
        notes.add(STOP);
        return out;
    }

    static String file(List<Hologram> holograms, List<Npc> npcs, Notes notes) {
        Names names = new Names();
        Map<String, Object> all = Yaml.map();
        for (Hologram h : holograms) put(h, names.of(h), names, all, notes);
        for (Npc npc : npcs) {
            String owner = npc.name().plain().strip();
            for (Npc.Carried c : npc.carried()) {
                Hologram h = c.hologram();
                if (holograms.stream().anyMatch(h::sameSpot)) continue;
                String what = word(h);
                put(h, names.next(owner + "_" + what, "npc_" + what), names, all, notes);
            }
        }
        Map<String, Object> root = Yaml.map();
        root.put("version", 2);
        root.put("holograms", all);
        return Yaml.write(root);
    }

    private static void put(Hologram h, String name, Names names, Map<String, Object> all, Notes notes) {
        String world = CopyStore.world(h.dimension());
        switch (h.kind()) {
            case ARMOR_STANDS -> armorStands(h, name, world, names, all, notes);
            case TEXT_DISPLAY -> {
                all.put(name, text(h, world, notes));
                icons(h, name, world, names, all, notes);
            }
            case ITEM_DISPLAY -> all.put(name, item(h.item(), h.props(), world, h.x(), h.y(), h.z(), h.yaw(), h.pitch(), notes));
            case BLOCK_DISPLAY -> all.put(name, block(h, world, notes));
        }
    }

    private static String word(Hologram h) {
        return switch (h.kind()) {
            case ITEM_DISPLAY -> "item";
            case BLOCK_DISPLAY -> "block";
            case TEXT_DISPLAY -> "text";
            case ARMOR_STANDS -> h.lines().stream().anyMatch(l -> l.item() != null) ? "item" : "text";
        };
    }

    private static void armorStands(Hologram h, String name, String world, Names names, Map<String, Object> all, Notes notes) {
        List<List<Hologram.Line>> blocks = new ArrayList<>();
        boolean joined = false;
        for (Hologram.Line l : h.lines()) {
            boolean text = l.type() == Hologram.Type.TEXT;
            if (text && !joined) blocks.add(new ArrayList<>());
            if (text) blocks.getLast().add(l);
            joined = text;
        }
        if (blocks.size() > 1) blocks.removeIf(block -> block.stream().allMatch(l -> l.text() == null || l.text().isBlank()));
        int n = 1;
        for (List<Hologram.Line> block : blocks) {
            all.put(n == 1 ? name : names.next(name + "_text_" + n, name + "_text"), rows(h, block, world, notes));
            n++;
        }
        if (blocks.size() > 1) notes.add("FancyHolograms can't leave a gap in a text hologram, the text below it became a separate TEXT hologram");
        icons(h, name, world, names, all, notes);
        if (h.lines().stream().anyMatch(l -> l.type() == Hologram.Type.ENTITY)) {
            notes.add("FancyHolograms can't show mob lines, they were left out");
        }
    }

    private static Map<String, Object> rows(Hologram h, List<Hologram.Line> block, String world, Notes notes) {
        Hologram.Line first = block.getFirst();
        Map<String, Object> m = Yaml.map();
        m.put("type", new Yaml.Raw("TEXT"));
        m.put("location", location(world, h.x() + first.dx(), first.top() + NAME_TAG_GAP - block.size() * TEXT_ROW, h.z() + first.dz(), 0f, 0f));
        common(m, null);
        List<Object> lines = new ArrayList<>();
        for (Hologram.Line l : block) lines.add(MiniMessageWriter.write(l.text() == null ? StyledText.EMPTY : l.text(), notes));
        m.put("text", lines);
        m.put("text_shadow", false);
        m.put("see_through", false);
        m.put("text_alignment", new Yaml.Raw("center"));
        m.put("update_text_interval", -1);
        return m;
    }

    private static void icons(Hologram h, String name, String world, Names names, Map<String, Object> all, Notes notes) {
        int n = 1;
        for (Hologram.Line l : h.lines()) {
            if (l.item() == null) continue;
            all.put(names.next(name + "_item_" + n++, name + "_item"),
                item(l.item(), l.display(), world, h.x() + l.dx(), l.displayY(), h.z() + l.dz(), l.yaw(), 0f, notes));
        }
        if (n > 1) notes.add("FancyHolograms can't mix items into a text hologram, item and head lines became separate ITEM holograms");
    }

    private static Map<String, Object> text(Hologram h, String world, Notes notes) {
        Hologram.Props p = h.props();
        Map<String, Object> m = Yaml.map();
        m.put("type", new Yaml.Raw("TEXT"));
        m.put("location", location(world, h.x(), h.y(), h.z(), h.yaw(), h.pitch()));
        common(m, p);
        List<Object> lines = new ArrayList<>();
        for (Hologram.Line l : h.lines()) {
            if (l.type() == Hologram.Type.TEXT) lines.add(l.text() == null ? "" : MiniMessageWriter.write(l.text(), notes));
            else lines.add("");
        }
        m.put("text", lines);
        m.put("text_shadow", p.shadow());
        m.put("see_through", p.seeThrough());
        m.put("text_alignment", new Yaml.Raw(p.align()));
        m.put("update_text_interval", -1);
        if (!p.defaultBackground()) {
            int bg = p.background();
            if (((bg >>> 24) & 0xFF) == 0) m.put("background", new Yaml.Raw("transparent"));
            else if (bg != 0x40000000) m.put("background", String.format(Locale.ROOT, "#%08x", bg));
        }
        if (p.opacity() != 255) notes.add("FancyHolograms can't set text opacity, it was left out");
        notes(p, notes);
        return m;
    }

    private static Map<String, Object> item(ItemInfo item, Hologram.Props p, String world, double x, double y, double z, float yaw, float pitch, Notes notes) {
        ItemPose pose = p.pose();
        double cos = Math.cos(Math.toRadians(pose.turn()));
        double sin = Math.sin(Math.toRadians(pose.turn()));
        boolean half = Math.abs(sin) < 0.0001;
        boolean turn = "fixed".equals(p.billboard()) && (half || pitch == 0 && p.sx() == p.sz());
        int side = !turn && cos < 0 ? -1 : 1;
        double tx = p.tx() - p.sx() * pose.x();
        double tz = p.tz() - p.sz() * pose.z();
        Map<String, Object> m = Yaml.map();
        m.put("type", new Yaml.Raw("ITEM"));
        m.put("location", location(world, x, y, z, turn ? Mth.wrapDegrees(yaw - pose.turn()) : yaw, turn && cos < 0 ? -pitch : pitch));
        common(m, p);
        m.put("scale_x", round(side * p.sx() * pose.sx()));
        m.put("scale_y", round(p.sy() * pose.sy()));
        m.put("scale_z", round(side * p.sz() * pose.sz()));
        m.put("translation_x", round(turn ? cos * tx - sin * tz : tx));
        m.put("translation_y", round(p.ty() + p.sy() * pose.y()));
        m.put("translation_z", round(turn ? sin * tx + cos * tz : tz));
        m.put("item", itemStack(item));
        if (!pose.exact() || !turn && !half) notes.add("FancyHolograms can't set the item display mode (" + p.context() + "), it shows the default one");
        notes(p, notes);
        return m;
    }

    private static Map<String, Object> block(Hologram h, String world, Notes notes) {
        Hologram.Props p = h.props();
        Map<String, Object> m = Yaml.map();
        m.put("type", new Yaml.Raw("BLOCK"));
        m.put("location", location(world, h.x(), h.y(), h.z(), h.yaw(), h.pitch()));
        common(m, p);
        String path = h.block();
        int colon = path.indexOf(':');
        if (colon >= 0) path = path.substring(colon + 1);
        m.put("block", new Yaml.Raw(path.toUpperCase(Locale.ROOT)));
        if (!h.blockDefault()) notes.add("FancyHolograms only shows the default block state, block properties were left out");
        notes(p, notes);
        return m;
    }

    private static void notes(Hologram.Props p, Notes notes) {
        if (p.rotated()) notes.add("FancyHolograms can't rotate a hologram with a transformation, the rotation was left out");
        if (p.glow() != -1) notes.add("FancyHolograms can't set a glow color, it was left out");
    }

    private static void common(Map<String, Object> m, Hologram.Props p) {
        int distance = -1;
        if (p != null && p.viewRange() >= 2 && Math.abs(p.viewRange() - Math.round(p.viewRange())) < 0.001) distance = Math.round(p.viewRange());
        m.put("visibility_distance", distance);
        m.put("visibility", new Yaml.Raw("ALL"));
        m.put("persistent", true);
        m.put("scale_x", p == null ? 1.0 : (double) p.sx());
        m.put("scale_y", p == null ? 1.0 : (double) p.sy());
        m.put("scale_z", p == null ? 1.0 : (double) p.sz());
        m.put("translation_x", p == null ? 0.0 : (double) p.tx());
        m.put("translation_y", p == null ? 0.0 : (double) p.ty());
        m.put("translation_z", p == null ? 0.0 : (double) p.tz());
        m.put("shadow_radius", p == null ? 0.0 : (double) p.shadowRadius());
        m.put("shadow_strength", p == null ? 1.0 : (double) p.shadowStrength());
        if (p != null && !"center".equals(p.billboard())) m.put("billboard", new Yaml.Raw(p.billboard()));
        if (p != null && p.brightness() != -1) {
            m.put("block_brightness", (p.brightness() >> 4) & 0xF);
            m.put("sky_brightness", (p.brightness() >> 20) & 0xF);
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

    static Map<String, Object> itemStack(ItemInfo item) {
        Map<String, Object> m = Yaml.map();
        m.put("==", new Yaml.Raw("org.bukkit.inventory.ItemStack"));
        m.put("DataVersion", item.dataVersion());
        m.put("id", item.id());
        m.put("count", item.count());
        if (!item.components().isEmpty()) {
            Map<String, Object> components = Yaml.map();
            item.components().forEach(components::put);
            m.put("components", components);
        }
        m.put("schema_version", 1);
        return m;
    }

    private static double round(double d) {
        return Math.round(d * 10000.0) / 10000.0;
    }
}
