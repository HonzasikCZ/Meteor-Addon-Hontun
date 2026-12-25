package cz.honzasik.hontun.utils;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.math.Transformation;
import cz.honzasik.hontun.Hontun;
import meteordevelopment.meteorclient.events.world.TickEvent;
import meteordevelopment.orbit.EventHandler;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;

public final class MobSeen {
    public record Part(String bone, String use, Matrix4f at) {}

    public record Pose(long at, List<Part> parts) {}

    private record Group(String mob, Map<String, Display.ItemDisplay> parts) {}

    public static final MobSeen INSTANCE = new MobSeen();

    private static final String SPACE = "modelengine";
    private static final int EVERY = 10;
    private static final int MAX_PACKS = 12;
    private static final int MAX_MOBS = 600;
    private static final int MAX_PARTS = 400;
    private static final int MAX_BASES = 16;
    private static final int MAX_COUNTS = 4096;
    private static final int MAX_ITEM = 4 << 20;
    private static final long MAX_FILE = 24L << 20;
    private static final long SAVE_MS = 30_000L;
    private static final Map<String, Map<String, Pose>> SEEN = new LinkedHashMap<>(16, 0.75f, true);

    private static boolean loading;
    private static boolean dirty;
    private static long savedAt;

    private final Map<Integer, Integer> counts = new HashMap<>();
    private final Map<String, String> packs = new HashMap<>();
    private final Map<Identifier, NavigableMap<Float, String>> bases = new HashMap<>();
    private ClientLevel level;
    private int ticks, stamp;

    private MobSeen() {}

    public static String key(ResourcePackInfo.Pack pack) {
        return pack.hash() != null && !pack.hash().isBlank() ? pack.hash().toLowerCase(Locale.ROOT) : pack.url();
    }

    public static synchronized Pose pose(String pack, String mob) {
        load();
        Map<String, Pose> known = SEEN.get(pack);
        return known == null ? null : known.get(mob);
    }

    public static Pose part(String bone) {
        return new Pose(0L, List.of(new Part(bone, "fixed", new Matrix4f())));
    }

    public static synchronized int met(String pack) {
        load();
        Map<String, Pose> known = SEEN.get(pack);
        return known == null ? 0 : known.size();
    }

    private static synchronized void put(String pack, String mob, Pose pose) {
        Map<String, Pose> known = SEEN.computeIfAbsent(pack, k -> new TreeMap<>());
        if (known.size() >= MAX_MOBS && !known.containsKey(mob)) return;
        known.put(mob, pose);
        while (SEEN.size() > MAX_PACKS) SEEN.remove(SEEN.keySet().iterator().next());
        dirty = true;
    }

    @EventHandler
    private void onTick(TickEvent.Post event) {
        if (++ticks < EVERY) return;
        ticks = 0;
        ClientLevel now = Minecraft.getInstance().level;
        if (now != level) {
            level = now;
            counts.clear();
        }
        try {
            if (now != null) look(now);
        } catch (Throwable t) {
            Hontun.LOG.debug("[Hontun] Could not look at the mobs around: {}", t.toString());
        }
        save(now == null);
    }

    private void look(ClientLevel level) {
        ResourceManager manager = Minecraft.getInstance().getResourceManager();
        if (!manager.getNamespaces().contains(SPACE)) return;
        int now = PackOrigin.stamp();
        if (now != stamp) {
            stamp = now;
            counts.clear();
            packs.clear();
            bases.clear();
        }
        Map<String, Group> groups = null;
        for (Entity e : level.entitiesForRendering()) {
            if (!(e instanceof Display.ItemDisplay d)) continue;
            String bone = bone(d);
            if (bone.isEmpty()) continue;
            String mob = bone.substring(0, bone.indexOf('/')), at = d.getVehicle() != null ? "v" + d.getVehicle().getId() : place(d.position());
            if (groups == null) groups = new HashMap<>();
            Group g = groups.computeIfAbsent(at + "|" + mob, k -> new Group(mob, new LinkedHashMap<>()));
            if (g.parts().size() < MAX_PARTS) g.parts().putIfAbsent(bone, d);
        }
        if (groups == null) return;
        if (counts.size() > MAX_COUNTS) counts.clear();
        for (Group g : groups.values()) keep(g);
    }

    private static String place(Vec3 p) {
        return Math.round(p.x * 16) + "," + Math.round(p.y * 16) + "," + Math.round(p.z * 16);
    }

    private void keep(Group g) {
        Map.Entry<String, Display.ItemDisplay> first = g.parts().entrySet().iterator().next();
        String pack = packs.computeIfAbsent(g.mob(), k -> pack(first.getKey()));
        if (pack.isEmpty()) return;
        Pose old = pose(pack, g.mob());
        if (old != null && g.parts().size() * 4 < old.parts().size() * 5) return;
        List<Part> parts = parts(g, first.getValue());
        Integer before = counts.put(first.getValue().getId(), parts.size());
        if (parts.isEmpty() || before == null || before != parts.size() || old != null && parts.size() * 4 < old.parts().size() * 5) return;
        put(pack, g.mob(), new Pose(System.currentTimeMillis(), parts));
    }

    private static List<Part> parts(Group g, Display.ItemDisplay first) {
        List<Part> out = new ArrayList<>();
        Vec3 base = first.position();
        float turn = first.getYRot();
        for (Map.Entry<String, Display.ItemDisplay> e : g.parts().entrySet()) {
            Display.ItemDisplay d = e.getValue();
            Display.RenderState state = d.renderState();
            Display.ItemDisplay.ItemRenderState item = d.itemRenderState();
            if (state == null || item == null || item.itemStack().isEmpty()) continue;
            Transformation t = state.transformation().get(1f);
            if (Math.abs(t.scale().x()) < 0.01f && Math.abs(t.scale().y()) < 0.01f) continue;
            Matrix4f at = new Matrix4f().translate((float) (d.getX() - base.x), (float) (d.getY() - base.y), (float) (d.getZ() - base.z));
            if (state.billboardConstraints() == Display.BillboardConstraints.FIXED) {
                at.rotate(new Quaternionf().rotationYXZ((float) Math.toRadians(turn - d.getYRot()), (float) Math.toRadians(d.getXRot()), 0f));
            }
            at.mul(t.getMatrix());
            if (at.isFinite()) out.add(new Part(e.getKey(), item.itemTransform().getSerializedName(), at));
        }
        return out;
    }

    private String bone(Display.ItemDisplay d) {
        Display.ItemDisplay.ItemRenderState state = d.itemRenderState();
        if (state == null || state.itemStack().isEmpty()) return "";
        ItemStack stack = state.itemStack();
        Identifier model = stack.get(DataComponents.ITEM_MODEL);
        if (model == null) return "";
        if (model.getNamespace().equals(SPACE)) return model.getPath().indexOf('/') > 0 ? model.getPath() : "";
        CustomModelData data = stack.get(DataComponents.CUSTOM_MODEL_DATA);
        if (data == null || data.floats().isEmpty()) return "";
        NavigableMap<Float, String> known = bases.get(model);
        if (known == null) {
            if (!bases.containsKey(model) && bases.size() < MAX_BASES) read(model);
            return "";
        }
        Map.Entry<Float, String> e = known.floorEntry(data.floats().getFirst());
        return e == null ? "" : e.getValue();
    }

    private void read(Identifier base) {
        bases.put(base, null);
        int from = stamp;
        List<PackResources> all = Minecraft.getInstance().getResourceManager().listPacks().toList();
        PackIndex.pool().execute(() -> {
            NavigableMap<Float, String> found = new TreeMap<>();
            try {
                byte[] json = null;
                for (int i = all.size() - 1; i >= 0 && json == null; i--) {
                    json = PackOrigin.bytes(all.get(i), base.withPrefix("items/").withSuffix(".json"), MAX_ITEM);
                }
                if (json != null) found = PackIndex.bones(json);
            } catch (Throwable t) {
                Hontun.LOG.debug("[Hontun] Could not read the models of {}: {}", base, t.toString());
            }
            NavigableMap<Float, String> done = found;
            Minecraft.getInstance().execute(() -> {
                if (from == stamp) bases.put(base, done);
            });
        });
    }

    private static String pack(String bone) {
        Identifier item = Identifier.tryBuild(SPACE, "items/" + bone + ".json"), model = Identifier.tryBuild(SPACE, "models/" + bone + ".json");
        if (item == null || model == null) return "";
        List<PackResources> all = Minecraft.getInstance().getResourceManager().listPacks().toList();
        for (int i = all.size() - 1; i >= 0; i--) {
            PackResources p = all.get(i);
            if (!p.packId().startsWith("server/") || p.getResource(PackType.CLIENT_RESOURCES, item) == null && p.getResource(PackType.CLIENT_RESOURCES, model) == null) continue;
            try {
                UUID id = UUID.fromString(p.packId().substring(p.packId().lastIndexOf('/') + 1));
                for (ResourcePackInfo.Pack known : ResourcePackInfo.packs()) if (known.id().equals(id)) return key(known);
            } catch (IllegalArgumentException ignored) {
            }
        }
        return "";
    }

    private static Path file() {
        return FabricLoader.getInstance().getGameDir().resolve("hontun").resolve(".state").resolve("mobs.json");
    }

    private static void load() {
        if (loading) return;
        loading = true;
        PackIndex.pool().execute(() -> {
            try {
                Path file = file();
                if (!Files.isRegularFile(file) || Files.size(file) > MAX_FILE) return;
                Map<String, Map<String, Pose>> read = read(JsonParser.parseString(Files.readString(file)).getAsJsonObject());
                synchronized (MobSeen.class) {
                    read.forEach((pack, mobs) -> {
                        Map<String, Pose> known = SEEN.computeIfAbsent(pack, k -> new TreeMap<>());
                        mobs.forEach(known::putIfAbsent);
                    });
                }
            } catch (Throwable t) {
                Hontun.LOG.warn("[Hontun] Could not read the saved mobs: {}", t.toString());
            }
        });
    }

    private static synchronized void save(boolean now) {
        long at = System.currentTimeMillis();
        if (!dirty || !loading || !now && at - savedAt < SAVE_MS) return;
        dirty = false;
        savedAt = at;
        PackIndex.pool().execute(MobSeen::write);
    }

    private static void write() {
        Path file = file(), temp = file.resolveSibling("mobs.json.tmp");
        try {
            String json;
            synchronized (MobSeen.class) {
                json = json().toString();
            }
            Files.createDirectories(file.getParent());
            Files.write(temp, json.getBytes(StandardCharsets.UTF_8));
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
        } catch (Throwable t) {
            Hontun.LOG.warn("[Hontun] Could not save the mobs: {}", t.toString());
        }
    }

    private static JsonObject json() {
        JsonObject root = new JsonObject();
        SEEN.forEach((pack, mobs) -> {
            JsonObject in = new JsonObject();
            mobs.forEach((mob, pose) -> {
                JsonArray parts = new JsonArray();
                for (Part p : pose.parts()) {
                    JsonArray row = new JsonArray();
                    row.add(p.bone().substring(p.bone().indexOf('/') + 1));
                    row.add(p.use());
                    float[] all = p.at().get(new float[16]);
                    for (int i = 0; i < 16; i++) if (i % 4 != 3) row.add(Math.round(all[i] * 10_000f) / 10_000f);
                    parts.add(row);
                }
                JsonObject one = new JsonObject();
                one.addProperty("at", pose.at());
                one.add("parts", parts);
                in.add(mob, one);
            });
            root.add(pack, in);
        });
        return root;
    }

    private static Map<String, Map<String, Pose>> read(JsonObject root) {
        Map<String, Map<String, Pose>> out = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> pack : root.entrySet()) {
            Map<String, Pose> mobs = new TreeMap<>();
            for (Map.Entry<String, JsonElement> mob : pack.getValue().getAsJsonObject().entrySet()) {
                JsonObject one = mob.getValue().getAsJsonObject();
                List<Part> parts = new ArrayList<>();
                for (JsonElement e : one.getAsJsonArray("parts")) {
                    JsonArray row = e.getAsJsonArray();
                    float[] all = new float[16];
                    all[15] = 1f;
                    for (int i = 0, at = 2; i < 16; i++) if (i % 4 != 3) all[i] = row.get(at++).getAsFloat();
                    parts.add(new Part(mob.getKey() + "/" + row.get(0).getAsString(), row.get(1).getAsString(), new Matrix4f().set(all)));
                }
                if (!parts.isEmpty()) mobs.put(mob.getKey(), new Pose(one.get("at").getAsLong(), parts));
            }
            if (out.size() < MAX_PACKS) out.put(pack.getKey(), mobs);
        }
        return out;
    }
}
