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
import cz.honzasik.hontun.copy.capture.Npc;
import cz.honzasik.hontun.copy.format.MiniMessageWriter;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public final class PhoenixHologramsExport {
    static final String FOLDER = "PhoenixHolograms/holograms/";
    static final String NPC_PREFIX = "npc_";
    private static final double NAME_TAG = 0.225;
    private static final double DEFAULT_GAP = 0.3;
    private static final double BLANK_ROW = 0.13;
    private static final double ITEM_HEIGHT = 0.6;
    private static final double BLOCK_HEIGHT = 1.05;
    private static final double THIN = 0.01;
    private static final double STEP = 0.001;
    private static final double MAX_OFFSET = 16.0;
    private static final float SAME_ANGLE = 1.5f;
    private static final int NAME_TAG_RANGE = 48;
    private static final int MIN_WIDTH = 10;
    private static final int MAX_WIDTH = 2000;
    private static final Set<String> TRANSFORMS = Set.of("none", "thirdperson_lefthand", "thirdperson_righthand",
        "firstperson_lefthand", "firstperson_righthand", "head", "gui", "ground", "fixed");

    private record Slot(Map<String, Object> line, double y, double natural, boolean based) {
        double bottom() {
            return based ? y : y - natural / 2;
        }
    }

    private record Tag(List<StyledText> rows, Npc.Plate plate) {}

    private PhoenixHologramsExport() {}

    public static String unsupported(Hologram h) {
        if (h.displays()) return null;
        boolean mobs = false;
        for (Hologram.Line l : h.lines()) {
            if (l.type() == Hologram.Type.ENTITY) mobs = true;
            else if (l.type() != Hologram.Type.TEXT || l.text() != null && !l.text().isBlank()) return null;
        }
        return mobs ? "it can't show mob lines" : null;
    }

    public static Output export(List<Hologram> holograms) {
        Output out = new Output(Target.PHOENIX_HOLOGRAMS);
        Notes notes = out.notes;
        Names names = new Names(NPC_PREFIX);
        for (Hologram h : holograms) {
            if (unsupported(h) != null) continue;
            String name = names.of(h);
            out.files.put(FOLDER + name + ".yml", Yaml.write(switch (h.kind()) {
                case ARMOR_STANDS -> armorStands(h, name, notes);
                case TEXT_DISPLAY -> text(h, name, notes);
                case ITEM_DISPLAY -> item(h, name, notes);
                case BLOCK_DISPLAY -> block(h, name, notes);
            }));
        }
        notes.add("World names are guessed from the dimension (world, world_nether, world_the_end), fix location.world if your worlds are named differently");
        return out;
    }

    static Map<String, Object> nameplate(Npc npc, String id, double base, Notes notes) {
        List<Tag> tags = tags(npc);
        List<Double> gaps = new ArrayList<>();
        for (int i = 1; i < tags.size(); i++) {
            Tag t = tags.get(i);
            gaps.add((tags.get(i - 1).plate().y() - t.plate().y()) / (t.rows().size() * t.plate().scale()));
        }
        double gap = common(gaps);
        List<Slot> slots = new ArrayList<>();
        for (Tag t : tags) {
            Npc.Plate p = t.plate();
            Map<String, Object> line = line("TEXT");
            String text = MiniMessageWriter.phoenix(t.rows(), notes);
            line.put("text", text);
            if (Math.abs(p.scale() - 1.0) > STEP) line.put("scale", round(p.scale()));
            if (p.shadow()) line.put("text-shadow", true);
            if (p.seeThrough()) line.put("see-through", true);
            if (!p.defaultBackground()) line.put("background", background(p.background()));
            int width = Mth.clamp(p.lineWidth(), MIN_WIDTH, MAX_WIDTH);
            if (width != MAX_WIDTH) line.put("line-width", width);
            if (!"center".equals(p.billboard())) line.put("billboard", raw(p.billboard()));
            if ("fixed".equals(p.billboard())) face(line, p.yaw(), p.pitch(), npc.yaw(), npc.pitch(), SAME_ANGLE);
            slots.add(new Slot(line, p.y(), (text.isEmpty() ? BLANK_ROW : gap * t.rows().size()) * p.scale(), true));
        }
        for (Npc.Carried c : npc.carried()) carried(c.hologram(), npc, slots, notes);
        if (slots.isEmpty()) return null;
        slots.sort(Comparator.comparingDouble(Slot::bottom).reversed());
        List<Object> lines = new ArrayList<>();
        double floor = stack(slots, lines);
        Map<String, Object> m = root(NPC_PREFIX + id, location(CopyStore.world(npc.dimension()), npc.x(), floor, npc.z(), 0f, 0f));
        m.put("linked-npc", id);
        double link = Math.round((floor - base) * 1000.0) / 1000.0;
        double kept = Mth.clamp(link, -MAX_OFFSET, MAX_OFFSET);
        if (kept != link) lift(lines, link - kept, notes);
        m.put("link-offset-y", kept);
        m.put("appearance", nameTag(gap));
        m.put("pages", pages(lines));
        return m;
    }

    private static void face(Map<String, Object> line, float yaw, float pitch, float parentYaw, float parentPitch, float same) {
        if (Math.abs(Mth.wrapDegrees(yaw - parentYaw)) < same && Math.abs(pitch - parentPitch) < same) return;
        boolean zero = Math.abs(yaw) < THIN && Math.abs(pitch) < THIN;
        line.put("yaw", zero ? THIN : round(yaw));
        if (!zero && pitch != 0f) line.put("pitch", round(pitch));
    }

    private static void carried(Hologram h, Npc npc, List<Slot> slots, Notes notes) {
        switch (h.kind()) {
            case ITEM_DISPLAY -> slots.add(itemSlot(h, npc, notes));
            case BLOCK_DISPLAY -> slots.add(blockSlot(h, npc, notes));
            default -> {
                for (Hologram.Line l : h.lines()) {
                    if (l.type() == Hologram.Type.TEXT || l.item() == null) continue;
                    Slot s = icon(l, 1.0, npc.yaw(), npc.pitch(), notes);
                    offset(s.line(), "offset-x", h.x() + l.dx() - npc.x());
                    offset(s.line(), "offset-z", h.z() + l.dz() - npc.z());
                    slots.add(s);
                }
            }
        }
    }

    private static Slot itemSlot(Hologram h, Npc npc, Notes notes) {
        Hologram.Props p = h.props();
        double scale = scale(p, true, notes);
        double[] at = base(h, p.tx(), p.ty(), p.tz(), notes);
        Map<String, Object> line = itemLine(h.item());
        line.put("transform", raw(transform(p.context(), notes)));
        if (Math.abs(scale - 1.0) > STEP) line.put("scale", scale);
        placed(line, h, npc, at, notes);
        return new Slot(line, at[1], ITEM_HEIGHT * scale, false);
    }

    private static Slot blockSlot(Hologram h, Npc npc, Notes notes) {
        Hologram.Props p = h.props();
        double scale = scale(p, true, notes);
        double[] at = base(h, p.tx() + p.sx() / 2, p.ty(), p.tz() + p.sz() / 2, notes);
        Map<String, Object> line = blockLine(h);
        if (Math.abs(scale - 1.0) > STEP) line.put("scale", scale);
        placed(line, h, npc, at, notes);
        return new Slot(line, at[1], BLOCK_HEIGHT * scale, true);
    }

    private static void placed(Map<String, Object> line, Hologram h, Npc npc, double[] at, Notes notes) {
        Hologram.Props p = h.props();
        line.put("billboard", raw(p.billboard()));
        if ("fixed".equals(p.billboard())) face(line, h.yaw(), h.pitch(), npc.yaw(), npc.pitch(), SAME_ANGLE);
        effects(line, p);
        offset(line, "offset-x", at[0] - npc.x());
        offset(line, "offset-z", at[2] - npc.z());
        if (p.rotated()) notes.add("PhoenixHolograms can't rotate a hologram with a transformation, the rotation was left out");
        if (p.brightness() != -1) notes.add("PhoenixHolograms can't light one line of a hologram on its own, the brightness of the item above the NPC was left out");
        if (Math.abs(p.viewRange() - 1f) > 0.01f) notes.add("PhoenixHolograms can't give one line of a hologram its own view range, the view range of the item above the NPC was left out");
    }

    private static List<Tag> tags(Npc npc) {
        List<Tag> tags = new ArrayList<>();
        if (npc.nameDrawn() && !npc.name().isBlank()) {
            tags.add(new Tag(npc.name().lines(), npc.namePlate()));
        }
        for (int i = 0; i < npc.lines().size(); i++) {
            Npc.Plate plate = npc.linePlates().get(i);
            StyledText row = npc.lines().get(i);
            if (plate.joined()) tags.getLast().rows().addFirst(row);
            else tags.add(new Tag(new ArrayList<>(List.of(row)), plate));
        }
        tags.removeIf(t -> t.rows().stream().allMatch(StyledText::isBlank));
        tags.sort(Comparator.comparingDouble((Tag t) -> t.plate().y()).reversed());
        return tags;
    }

    private static Map<String, Object> armorStands(Hologram h, String name, Notes notes) {
        List<Double> gaps = new ArrayList<>();
        Hologram.Line above = null;
        for (Hologram.Line l : h.lines()) {
            boolean text = l.type() == Hologram.Type.TEXT;
            if (text && above != null) gaps.add(above.top() - l.top());
            above = text ? l : null;
        }
        double gap = common(gaps);
        List<Slot> slots = new ArrayList<>();
        for (Hologram.Line l : h.lines()) {
            Slot slot = null;
            if (l.type() == Hologram.Type.ENTITY) {
                notes.add("PhoenixHolograms can't show mob lines, they were left out");
            } else if (l.type() == Hologram.Type.TEXT) {
                Map<String, Object> line = line("TEXT");
                String text = l.text() == null ? "" : MiniMessageWriter.phoenix(List.of(l.text()), notes);
                line.put("text", text);
                slot = new Slot(line, l.top() - NAME_TAG, text.isEmpty() ? BLANK_ROW : gap, true);
            } else if (l.item() != null) {
                slot = icon(l, 1.0, 0f, 0f, notes);
            }
            if (slot == null) continue;
            offset(slot.line(), "offset-x", l.dx());
            offset(slot.line(), "offset-z", l.dz());
            slots.add(slot);
        }
        List<Object> lines = new ArrayList<>();
        double floor = stack(slots, lines);
        Map<String, Object> m = root(name, location(CopyStore.world(h.dimension()), h.x(), floor, h.z(), 0f, 0f));
        m.put("appearance", nameTag(gap));
        m.put("visibility", visibility(NAME_TAG_RANGE));
        m.put("pages", pages(lines));
        return m;
    }

    private static Map<String, Object> text(Hologram h, String name, Notes notes) {
        Hologram.Props p = h.props();
        double scale = scale(p, false, notes);
        double[] at = base(h, p.tx(), p.ty(), p.tz(), notes);
        List<StyledText> rows = new ArrayList<>();
        List<Hologram.Line> icons = new ArrayList<>();
        for (Hologram.Line l : h.lines()) {
            boolean text = l.type() == Hologram.Type.TEXT;
            rows.add(text && l.text() != null ? l.text() : StyledText.EMPTY);
            if (!text && l.item() != null) icons.add(l);
        }
        Map<String, Object> line = line("TEXT");
        line.put("text", MiniMessageWriter.phoenix(rows, notes));
        List<Object> lines = new ArrayList<>(List.of(line));
        if (!icons.isEmpty()) {
            line.put("height", THIN);
            double floor = THIN;
            for (Hologram.Line l : icons.reversed()) {
                Slot icon = icon(l, scale, h.yaw(), h.pitch(), notes);
                icon.line().put("height", THIN);
                offset(icon.line(), "offset-x", h.x() + l.dx() - at[0]);
                offset(icon.line(), "offset-y", icon.y() - at[1] - floor - THIN / 2);
                offset(icon.line(), "offset-z", h.z() + l.dz() - at[2]);
                lines.addFirst(icon.line());
                floor += THIN;
            }
        }
        Map<String, Object> look = look(p, scale, notes);
        look.put("line-gap", 0.25);
        look.put("shadow", p.shadow());
        look.put("see-through", p.seeThrough());
        look.put("background", p.defaultBackground() ? "default" : background(p.background()));
        look.put("text-opacity", p.opacity());
        look.put("alignment", raw(p.align()));
        look.put("line-width", Mth.clamp(p.lineWidth(), MIN_WIDTH, MAX_WIDTH));
        if (p.shadowRadius() > 0) notes.add("PhoenixHolograms can't put a ground shadow under a text, it was left out");
        return display(h, name, at, look, lines);
    }

    private static Map<String, Object> item(Hologram h, String name, Notes notes) {
        Hologram.Props p = h.props();
        double scale = scale(p, true, notes);
        double[] at = base(h, p.tx(), p.ty(), p.tz(), notes);
        at[1] -= ITEM_HEIGHT * scale / 2;
        Map<String, Object> line = itemLine(h.item());
        line.put("transform", raw(transform(p.context(), notes)));
        effects(line, p);
        return display(h, name, at, look(p, scale, notes), List.of(line));
    }

    private static Map<String, Object> block(Hologram h, String name, Notes notes) {
        Hologram.Props p = h.props();
        double scale = scale(p, true, notes);
        double[] at = base(h, p.tx() + p.sx() / 2, p.ty(), p.tz() + p.sz() / 2, notes);
        Map<String, Object> line = blockLine(h);
        effects(line, p);
        return display(h, name, at, look(p, scale, notes), List.of(line));
    }

    private static Map<String, Object> blockLine(Hologram h) {
        Map<String, Object> line = line("BLOCK");
        int colon = h.block().indexOf(':');
        line.put("block", h.blockDefault() || h.blockState() == null ? raw(h.block().substring(colon + 1)) : h.blockState());
        return line;
    }

    private static Map<String, Object> display(Hologram h, String name, double[] at, Map<String, Object> look, List<?> lines) {
        Map<String, Object> m = root(name, location(CopyStore.world(h.dimension()), at[0], at[1], at[2], h.yaw(), h.pitch()));
        m.put("appearance", look);
        m.put("visibility", visibility(Mth.clamp(Math.round(h.props().viewRange() * 64), 4, 256)));
        m.put("pages", pages(lines));
        return m;
    }

    private static Slot icon(Hologram.Line l, double parentScale, float parentYaw, float parentPitch, Notes notes) {
        Map<String, Object> m = itemLine(l.item());
        Hologram.Props p = l.display();
        double scale = Math.abs(p.sy());
        m.put("transform", raw(transform(p.context(), notes)));
        m.put("scale", round(scale / (parentScale == 0 ? 1.0 : parentScale)));
        double natural = ITEM_HEIGHT * scale;
        if (l.type() == Hologram.Type.ICON) {
            m.put("spin", 57.3);
            m.put("bob", 0.1);
            m.put("bob-period", 63);
            natural += 0.1;
        } else {
            m.put("billboard", raw(p.billboard()));
            if ("fixed".equals(p.billboard())) face(m, Mth.wrapDegrees(l.yaw()), 0f, parentYaw, parentPitch, 0.01f);
        }
        return new Slot(m, l.displayY() + p.ty(), natural, false);
    }

    private static double stack(List<Slot> slots, List<Object> lines) {
        double floor = round(slots.getLast().bottom());
        double at = floor;
        for (int i = slots.size() - 1; i >= 0; i--) {
            Slot s = slots.get(i);
            double height = s.natural();
            if (i > 0 && slots.get(i - 1).based()) {
                double wanted = Math.max(THIN, round(slots.get(i - 1).y() - at));
                if (Math.abs(wanted - height) > STEP) {
                    height = wanted;
                    s.line().put("height", height);
                }
            }
            offset(s.line(), "offset-y", s.y() - (s.based() ? at : at + height / 2));
            lines.addFirst(s.line());
            at += height;
        }
        return floor;
    }

    @SuppressWarnings("unchecked")
    private static void lift(List<Object> lines, double by, Notes notes) {
        boolean far = false;
        for (Object o : lines) {
            Map<String, Object> line = (Map<String, Object>) o;
            double y = (line.get("offset-y") instanceof Double d ? d : 0.0) + by;
            far |= Math.abs(y) > MAX_OFFSET;
            line.put("offset-y", round(Mth.clamp(y, -MAX_OFFSET, MAX_OFFSET)));
        }
        if (far) notes.add("PhoenixHolograms can't move a hologram more than 32 blocks from the NPC's name, the lines and items of the NPC are closer to it than in the source");
    }

    private static double common(List<Double> gaps) {
        Map<Long, Integer> counts = new LinkedHashMap<>();
        for (double gap : gaps) if (gap > 0.05 && gap < 1.5) counts.merge(Math.round(gap * 1000.0), 1, Integer::sum);
        long best = 0;
        int most = 0;
        for (Map.Entry<Long, Integer> e : counts.entrySet()) {
            if (e.getValue() <= most) continue;
            most = e.getValue();
            best = e.getKey();
        }
        return most == 0 ? DEFAULT_GAP : best / 1000.0;
    }

    private static Map<String, Object> itemLine(ItemInfo item) {
        if (item.isHead() && item.headTexture() != null) {
            Map<String, Object> m = line("HEAD");
            m.put("head", item.headTexture());
            return m;
        }
        Map<String, Object> m = line("ITEM");
        if (item.components().isEmpty()) {
            m.put("item", raw(item.material()));
        } else {
            m.put("item", "");
            m.put("item-stack", FancyExport.itemStack(item));
        }
        return m;
    }

    private static void effects(Map<String, Object> line, Hologram.Props p) {
        if (p.shadowRadius() > 0) {
            line.put("shadow-radius", round(p.shadowRadius()));
            line.put("shadow-strength", round(Mth.clamp(p.shadowStrength(), 0f, 1f)));
        }
        if (!p.glowing()) return;
        line.put("glow", true);
        if (p.glow() != -1) line.put("glow-color", String.format(Locale.ROOT, "#%06X", p.glow() & 0xFFFFFF));
    }

    private static Map<String, Object> nameTag(double gap) {
        Map<String, Object> m = Yaml.map();
        m.put("billboard", raw("center"));
        m.put("scale", 1.0);
        m.put("line-gap", gap);
        m.put("shadow", false);
        m.put("see-through", false);
        m.put("background", "default");
        m.put("line-width", MAX_WIDTH);
        return m;
    }

    private static Map<String, Object> look(Hologram.Props p, double scale, Notes notes) {
        if (p.rotated()) notes.add("PhoenixHolograms can't rotate a hologram with a transformation, the rotation was left out");
        Map<String, Object> m = Yaml.map();
        m.put("billboard", raw(p.billboard()));
        m.put("scale", scale);
        if (p.brightness() != -1) {
            Map<String, Object> brightness = Yaml.map();
            brightness.put("block", (p.brightness() >> 4) & 0xF);
            brightness.put("sky", (p.brightness() >> 20) & 0xF);
            m.put("brightness", brightness);
        }
        return m;
    }

    private static double scale(Hologram.Props p, boolean depth, Notes notes) {
        double scale = Math.abs(p.sy());
        if (Math.abs(Math.abs(p.sx()) - scale) > STEP || depth && Math.abs(Math.abs(p.sz()) - scale) > STEP) {
            notes.add("PhoenixHolograms can't stretch a hologram, the copy uses its height as the scale");
        }
        return round(scale);
    }

    private static double[] base(Hologram h, double dx, double dy, double dz, Notes notes) {
        if ("fixed".equals(h.props().billboard())) {
            Vector3f v = new Quaternionf().rotationYXZ((float) Math.toRadians(-h.yaw()), (float) Math.toRadians(h.pitch()), 0f)
                .transform(new Vector3f((float) dx, (float) dy, (float) dz));
            return new double[]{h.x() + v.x, h.y() + v.y, h.z() + v.z};
        }
        if (Math.abs(dx) > 0.02 || Math.abs(dz) > 0.02) {
            notes.add("PhoenixHolograms can't shift a hologram sideways while it turns to the player, the shift was left out");
        }
        return new double[]{h.x(), h.y() + dy, h.z()};
    }

    private static String transform(String context, Notes notes) {
        if (context != null && TRANSFORMS.contains(context)) return context;
        notes.add("PhoenixHolograms can't use the item display mode " + context + ", it shows the fixed one");
        return "fixed";
    }

    private static String background(int argb) {
        return argb >>> 24 == 0 ? "transparent" : String.format(Locale.ROOT, "#%08X", argb);
    }

    private static Map<String, Object> root(String name, Map<String, Object> location) {
        Map<String, Object> m = Yaml.map();
        m.put("display-name", "&a" + name);
        m.put("enabled", true);
        m.put("location", location);
        return m;
    }

    private static Map<String, Object> visibility(int distance) {
        Map<String, Object> m = Yaml.map();
        m.put("mode", raw("all"));
        m.put("distance", distance);
        return m;
    }

    private static List<Object> pages(List<?> lines) {
        Map<String, Object> page = Yaml.map();
        page.put("lines", lines);
        return List.of(page);
    }

    private static Map<String, Object> line(String type) {
        Map<String, Object> m = Yaml.map();
        m.put("type", raw(type));
        return m;
    }

    private static void offset(Map<String, Object> line, String key, double value) {
        if (Math.abs(value) > STEP) line.put(key, round(value));
    }

    static Map<String, Object> location(String world, double x, double y, double z, float yaw, float pitch) {
        Map<String, Object> l = Yaml.map();
        l.put("world", world);
        l.put("x", round(x));
        l.put("y", round(y));
        l.put("z", round(z));
        l.put("yaw", round(yaw));
        l.put("pitch", round(pitch));
        return l;
    }

    static Yaml.Raw raw(String s) {
        return new Yaml.Raw(s.toUpperCase(Locale.ROOT));
    }

    static double round(double d) {
        return Math.round(d * 10000.0) / 10000.0;
    }
}
