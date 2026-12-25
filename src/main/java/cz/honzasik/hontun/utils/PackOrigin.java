package cz.honzasik.hontun.utils;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.util.Util;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomModelData;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class PackOrigin {
    public record Model(boolean missing, String from) {}

    private static final int MAX_MODELS = 2048;
    private static final long STAMP_MS = 250L;
    private static final int MAX_ITEM = 1 << 20;

    private static final Map<String, Model> MODELS = new HashMap<>();
    private static volatile int applied;
    private static int modelsStamp;
    private static int modelsApplied;
    private static int stamp;
    private static long stampAt;

    private PackOrigin() {}

    public static int stamp() {
        long now = Util.getMillis();
        if (stampAt != 0L && now - stampAt < STAMP_MS) return stamp;
        int h = 1;
        for (PackResources p : Minecraft.getInstance().getResourceManager().listPacks().toList()) h = 31 * h + System.identityHashCode(p);
        stamp = h;
        stampAt = now;
        return h;
    }

    static void applied() {
        applied++;
    }

    static boolean builtIn(String id) {
        return id != null && !id.startsWith("server/") && !id.startsWith("file/");
    }

    public static String pack(String id) {
        if (id == null || id.isEmpty()) return "";
        if (id.startsWith("server/")) {
            int n = number(id.substring(id.lastIndexOf('/') + 1));
            return n > 0 ? "server pack " + n : "server pack";
        }
        if (id.startsWith("file/")) {
            String name = id.substring(5);
            return "your pack " + (name.length() > 40 ? name.substring(0, 40) : name);
        }
        return id.equals("vanilla") || id.equals("programmer_art") || id.equals("high_contrast") ? "the game" : "a mod";
    }

    public static int number(String uuid) {
        try {
            UUID id = UUID.fromString(uuid);
            List<ResourcePackInfo.Pack> all = ResourcePackInfo.packs();
            int skip = -2, n = 0, at = 0;
            for (ResourcePackInfo.Pack p : all) if (p.popped()) skip++;
            for (ResourcePackInfo.Pack p : all) {
                if (p.popped() && skip > 0) {
                    skip--;
                    continue;
                }
                n++;
                if (p.id().equals(id)) at = n;
            }
            return n > 1 ? at : 0;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static String key(ItemStack stack) {
        DataComponentPatch patch = stack.getComponentsPatch();
        DataComponentPatch.SplitResult parts = patch.split();
        Identifier model = parts.added().get(DataComponents.ITEM_MODEL);
        CustomModelData data = choosing(parts.added().get(DataComponents.CUSTOM_MODEL_DATA));
        if (model == null && data == null) return null;
        Identifier base = stack.get(DataComponents.ITEM_MODEL);
        return base == null ? null : key(base.toString(), data);
    }

    private static CustomModelData choosing(CustomModelData d) {
        return d == null || d.floats().isEmpty() && d.flags().isEmpty() && d.strings().isEmpty() ? null : d;
    }

    static String key(String base, CustomModelData data) {
        return data == null ? base : base + "|" + data.floats() + data.flags() + data.strings();
    }

    public static Model model(ItemStack stack) {
        if (stack.getComponentsPatch().isEmpty()) return null;
        String key = key(stack);
        if (key == null) return null;
        int now = stamp(), loads = applied;
        if (now != modelsStamp || loads != modelsApplied || MODELS.size() >= MAX_MODELS) {
            MODELS.clear();
            modelsApplied = loads;
            modelsStamp = now;
        }
        Model known = MODELS.get(key);
        if (known == null) MODELS.put(key, known = look(stack));
        return known;
    }

    private static Model look(ItemStack stack) {
        Identifier id = stack.get(DataComponents.ITEM_MODEL);
        CustomModelData data = choosing(stack.get(DataComponents.CUSTOM_MODEL_DATA));
        if (id == null) return new Model(true, missing());
        try {
            Identifier file = id.withPrefix("items/").withSuffix(".json");
            byte[] json = null;
            String pack = "", space = id.getNamespace();
            List<PackResources> packs = Minecraft.getInstance().getResourceManager().listPacks().toList();
            for (int i = packs.size() - 1; i >= 0 && json == null; i--) {
                json = bytes(packs.get(i), file, MAX_ITEM);
                pack = packs.get(i).packId();
            }
            if (json == null) return new Model(true, missing());
            boolean own = data != null && id.equals(stack.getPrototype().get(DataComponents.ITEM_MODEL));
            String picked = builtIn(pack) ? null : picked(json, data == null ? CustomModelData.EMPTY : data, !own);
            if (own && picked == null || picked != null && !picked.isEmpty() && !has(packs, picked)) return new Model(true, missing());
            if (own) {
                int colon = picked.indexOf(':');
                space = colon > 0 ? picked.substring(0, colon) : "minecraft";
            }
            return new Model(false, pack(pack) + (space.equals("minecraft") || builtIn(pack) ? "" : ", " + space));
        } catch (Throwable t) {
            return new Model(false, "unknown");
        }
    }

    private static boolean has(List<PackResources> packs, String model) {
        Identifier id = Identifier.tryParse(model);
        if (id == null || id.getPath().startsWith("builtin/")) return true;
        Identifier file = id.withPrefix("models/").withSuffix(".json");
        for (PackResources p : packs) if (p.getResource(PackType.CLIENT_RESOURCES, file) != null) return true;
        return false;
    }

    private static String picked(byte[] json, CustomModelData data, boolean any) {
        return JsonParser.parseString(new String(json, StandardCharsets.UTF_8)) instanceof JsonObject o ? PackIndex.picked(o, data, any) : null;
    }

    static byte[] bytes(PackResources pack, Identifier file, int max) throws IOException {
        IoSupplier<InputStream> open = pack.getResource(PackType.CLIENT_RESOURCES, file);
        if (open == null) return null;
        try (InputStream in = open.get()) {
            byte[] data = in.readNBytes(max + 1);
            return data.length > max ? null : data;
        }
    }

    private static String missing() {
        for (ResourcePackInfo.Pack p : ResourcePackInfo.packs()) {
            if (p.state() == ResourcePackInfo.State.LOADED && !p.popped()) return "missing in the pack";
        }
        return "missing, no server pack is loaded";
    }
}
