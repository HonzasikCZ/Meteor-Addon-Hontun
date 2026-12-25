package cz.honzasik.hontun.modules;

import com.mojang.serialization.DynamicOps;
import cz.honzasik.hontun.Hontun;
import cz.honzasik.hontun.compat.AltKey;
import cz.honzasik.hontun.utils.ChannelPlugins;
import cz.honzasik.hontun.utils.PackOrigin;
import meteordevelopment.meteorclient.systems.modules.Module;
import meteordevelopment.meteorclient.systems.modules.Modules;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Util;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.ItemLore;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class ItemData extends Module {
    private static final int WINDOW = 14;
    private static final int WRAP = 46;
    private static final int MAX_VALUE = 1500;
    private static final int MAX_ROWS = 2000;
    private static final int MAX_INDENT = 12;
    private static final long ON_SCREEN_MS = 500L;

    private static final Set<DataComponentType<?>> ORDINARY = Set.of(
        DataComponents.DAMAGE,
        DataComponents.REPAIR_COST,
        DataComponents.ENCHANTMENTS,
        DataComponents.STORED_ENCHANTMENTS,
        DataComponents.TRIM,
        DataComponents.DYED_COLOR,
        DataComponents.BASE_COLOR,
        DataComponents.BANNER_PATTERNS,
        DataComponents.POT_DECORATIONS,
        DataComponents.POTION_CONTENTS,
        DataComponents.SUSPICIOUS_STEW_EFFECTS,
        DataComponents.OMINOUS_BOTTLE_AMPLIFIER,
        DataComponents.FIREWORKS,
        DataComponents.FIREWORK_EXPLOSION,
        DataComponents.CHARGED_PROJECTILES,
        DataComponents.BUNDLE_CONTENTS,
        DataComponents.CONTAINER,
        DataComponents.BEES,
        DataComponents.BLOCK_STATE,
        DataComponents.BUCKET_ENTITY_DATA,
        DataComponents.AXOLOTL_VARIANT,
        DataComponents.SALMON_SIZE,
        DataComponents.TROPICAL_FISH_PATTERN,
        DataComponents.TROPICAL_FISH_BASE_COLOR,
        DataComponents.TROPICAL_FISH_PATTERN_COLOR,
        DataComponents.MAP_ID,
        DataComponents.MAP_DECORATIONS,
        DataComponents.MAP_POST_PROCESSING,
        DataComponents.LODESTONE_TRACKER,
        DataComponents.INSTRUMENT,
        DataComponents.WRITABLE_BOOK_CONTENT,
        DataComponents.WRITTEN_BOOK_CONTENT,
        DataComponents.RECIPES,
        DataComponents.DEBUG_STICK_STATE,
        DataComponents.CREATIVE_SLOT_LOCK
    );

    private static int scroll;
    private static long onScreen;
    private static Anchor anchor;
    private static DataComponentPatch loaded;
    private static boolean plugin;
    private static boolean notable;
    private static List<Component> head = List.of();
    private static List<Component> model = List.of();
    private static List<Row> rows = List.of();

    public ItemData() {
        super(Hontun.CATEGORY, "item-data", "Shows which plugin an item is from and its id. Hold Alt for the full NBT.");
    }

    public static List<Component> appendTo(List<Component> original, ItemStack stack) {
        ItemData module = Modules.get().get(ItemData.class);
        if (module == null || !module.isActive() || original == null || stack == null || stack.isEmpty()) return original;
        return build(original, stack);
    }

    public static boolean onScroll(double amount) {
        if (rows.size() <= WINDOW || Util.getMillis() - onScreen > ON_SCREEN_MS || !AltKey.down()) return false;
        scroll -= (int) Math.signum(amount);
        clamp(rows.size());
        return true;
    }

    private static void load(ItemStack stack) {
        DataComponentPatch patch = stack.getComponentsPatch();
        if (!patch.equals(loaded)) {
            DataComponentPatch.SplitResult parts = patch.split();
            CustomData data = parts.added().get(DataComponents.CUSTOM_DATA);
            CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
            List<Component> main = mainValues(tag);
            head = main.isEmpty() ? modelValues(parts.added()) : main;
            model = main.isEmpty() ? List.of() : modelValues(parts.added());
            plugin = !tag.isEmpty() || !head.isEmpty();
            notable = plugin || !parts.removed().isEmpty() || parts.added().stream()
                .anyMatch(part -> part.type() != DataComponents.CUSTOM_DATA && !ORDINARY.contains(part.type()));
            rows = flatten(tag);
            addComponents(parts, rows);
        }
        loaded = patch;
    }

    private static List<Component> build(List<Component> original, ItemStack stack) {
        load(stack);
        boolean open = AltKey.down();
        if (!open && !(original.isEmpty() ? plugin : notable)) return original;

        Anchor hovered = new Anchor(rows.size(), rows.isEmpty() ? "" : rows.getFirst().key(), stack.getItem());
        if (!hovered.equals(anchor)) {
            anchor = hovered;
            scroll = 0;
        }

        List<Component> out = new ArrayList<>(original);
        if (!original.isEmpty()) out.add(Component.empty());
        out.add(Component.literal("Item data").withStyle(ChatFormatting.LIGHT_PURPLE));
        out.addAll(head);
        out.addAll(model);
        PackOrigin.Model origin = PackOrigin.model(stack);
        if (origin != null) out.add(mainValue("From", origin.from()));

        if (rows.isEmpty()) {
            out.add(Component.literal("Nothing is stored on this item").withStyle(ChatFormatting.DARK_GRAY));
            return out;
        }
        if (!open) {
            out.add(Component.literal("Hold Alt for the full NBT (" + rows.size() + (rows.size() == 1 ? " line)" : " lines)"))
                .withStyle(ChatFormatting.DARK_GRAY));
            return out;
        }

        onScreen = Util.getMillis();
        clamp(rows.size());
        if (scroll > 0) out.add(Component.literal("\u25B2 " + scroll + " above").withStyle(ChatFormatting.DARK_GRAY));
        int end = Math.min(rows.size(), scroll + WINDOW);
        for (int i = scroll; i < end; i++) out.add(render(rows.get(i)));
        int below = rows.size() - end;
        if (below > 0) out.add(Component.literal("\u25BC " + below + " below").withStyle(ChatFormatting.DARK_GRAY));
        return out;
    }

    private static Component render(Row row) {
        String pad = "  ".repeat(Math.min(row.depth(), MAX_INDENT));
        if (row.key().isEmpty()) {
            return Component.literal(pad + row.value()).withStyle(ChatFormatting.DARK_GRAY);
        }
        if (row.header()) {
            return Component.literal(pad + row.key() + " ").withStyle(ChatFormatting.GRAY)
                .append(Component.literal(row.value()).withStyle(ChatFormatting.DARK_GRAY));
        }
        return Component.literal(pad + row.key() + " ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal("= " + row.value()).withStyle(ChatFormatting.DARK_GRAY));
    }

    private static List<Component> mainValues(CompoundTag tag) {
        Map<String, String> ids = new LinkedHashMap<>(rootValues(tag));
        CompoundTag pdc = pdc(tag);
        if (pdc != null) {
            Map<String, String> stored = new LinkedHashMap<>();
            for (Map.Entry<String, Tag> e : pdc.entrySet()) {
                int c = e.getKey().indexOf(':');
                String name = pretty(c > 0 ? e.getKey().substring(0, c) : e.getKey());
                String path = c > 0 ? e.getKey().substring(c + 1) : "";
                if (stored.containsKey(name) && !isId(path)) continue;
                stored.put(name, shorten(raw(e.getValue())));
            }
            stored.forEach(ids::putIfAbsent);
        }
        List<Component> out = new ArrayList<>();
        for (Map.Entry<String, String> e : ids.entrySet()) out.add(mainValue(e.getKey(), e.getValue()));
        return out;
    }

    private static Map<String, String> rootValues(CompoundTag tag) {
        Map<String, String> out = new LinkedHashMap<>();
        if (tag.get("itemsadder") instanceof CompoundTag ia) {
            String ns = string(ia, "namespace"), id = string(ia, "id");
            if (id != null) out.put("ItemsAdder", shorten(ns == null ? id : ns + ":" + id));
        }
        String mmoId = string(tag, "MMOITEMS_ITEM_ID"), mmoType = string(tag, "MMOITEMS_ITEM_TYPE");
        if (mmoId != null) out.put("MMOItems", shorten(mmoType == null ? mmoId : mmoType + ":" + mmoId));
        String mythic = string(tag, "MYTHIC_TYPE");
        if (mythic != null) out.put("MythicMobs", shorten(mythic));
        String craft = string(tag, "craftengine:id");
        if (craft != null) out.put("CraftEngine", shorten(craft));
        String executable = string(tag, "EI-ID");
        if (executable != null) out.put("ExecutableItems", shorten(executable));
        return out;
    }

    private static String string(CompoundTag tag, String key) {
        Tag value = tag.get(key);
        String s = value == null || value instanceof CompoundTag || value instanceof ListTag ? null : raw(value);
        return s == null || s.isBlank() ? null : s;
    }

    private static List<Component> modelValues(DataComponentMap added) {
        List<Component> out = new ArrayList<>();
        Identifier model = added.get(DataComponents.ITEM_MODEL);
        if (model != null) out.add(mainValue("Model", shorten(model.toString())));
        CustomModelData data = added.get(DataComponents.CUSTOM_MODEL_DATA);
        if (data == null) return out;
        List<String> values = new ArrayList<>(data.strings());
        for (float value : data.floats()) values.add(value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value));
        if (!values.isEmpty()) out.add(mainValue("Model data", shorten(String.join(", ", values))));
        return out;
    }

    private static Component mainValue(String name, String value) {
        return Component.literal(name + " ").withStyle(ChatFormatting.GRAY)
            .append(Component.literal(value).withStyle(ChatFormatting.WHITE));
    }

    private static void addComponents(DataComponentPatch.SplitResult parts, List<Row> out) {
        Minecraft mc = Minecraft.getInstance();
        DynamicOps<Tag> ops = mc.level == null ? NbtOps.INSTANCE : mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
        List<TypedDataComponent<?>> added = new ArrayList<>();
        for (TypedDataComponent<?> part : parts.added()) {
            if (part.type() != DataComponents.CUSTOM_DATA) added.add(part);
        }
        added.sort(Comparator.comparing((TypedDataComponent<?> part) -> part.value() instanceof Component || part.value() instanceof ItemLore)
            .thenComparing(part -> name(part.type())));
        for (TypedDataComponent<?> part : added) {
            if (out.size() >= MAX_ROWS) return;
            addComponent(part, ops, out);
        }
        for (String name : parts.removed().stream().map(ItemData::name).sorted().toList()) {
            if (out.size() >= MAX_ROWS) return;
            out.add(new Row(0, name, "removed", false));
        }
    }

    private static void addComponent(TypedDataComponent<?> part, DynamicOps<Tag> ops, List<Row> out) {
        String name = name(part.type());
        try {
            if (part.value() instanceof Component text) {
                addLeaf(name, limit(line(text)), 0, out);
            } else if (part.value() instanceof ItemLore lore) {
                out.add(new Row(0, name, "[" + lore.lines().size() + "]", true));
                for (int i = 0; i < lore.lines().size() && out.size() < MAX_ROWS; i++) {
                    addLeaf(String.valueOf(i), limit(line(lore.lines().get(i))), 1, out);
                }
            } else {
                Tag tag = part.encodeValue(ops).result().orElse(null);
                if (tag != null) walk(name, tag, 0, out);
                else addLeaf(name, limit(String.valueOf(part.value())), 0, out);
            }
        } catch (RuntimeException | StackOverflowError e) {
            out.add(new Row(0, name, "unreadable", false));
        }
    }

    private static String name(DataComponentType<?> type) {
        Identifier id = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
        return id == null ? type.toString() : id.toString();
    }

    private static String line(Component text) {
        return text.getString().replace("\n", "\\n");
    }

    private static List<Row> flatten(CompoundTag tag) {
        List<Row> out = new ArrayList<>();
        walkCompound(tag, 0, out);
        return out;
    }

    private static void walkCompound(CompoundTag tag, int depth, List<Row> out) {
        for (Map.Entry<String, Tag> e : tag.entrySet()) {
            if (out.size() >= MAX_ROWS) return;
            walk(e.getKey(), e.getValue(), depth, out);
        }
    }

    private static void walk(String key, Tag value, int depth, List<Row> out) {
        if (out.size() >= MAX_ROWS) return;
        if (value instanceof CompoundTag c) {
            out.add(new Row(depth, key, "{" + c.size() + "}", true));
            walkCompound(c, depth + 1, out);
        } else if (value instanceof ListTag list) {
            out.add(new Row(depth, key, "[" + list.size() + "]", true));
            for (int i = 0; i < list.size(); i++) {
                if (out.size() >= MAX_ROWS) return;
                walk(String.valueOf(i), list.get(i), depth + 1, out);
            }
        } else {
            addLeaf(key, limit(raw(value)), depth, out);
        }
    }

    private static void addLeaf(String key, String text, int depth, List<Row> out) {
        if (text.length() <= WRAP) {
            out.add(new Row(depth, key, text, false));
            return;
        }
        out.add(new Row(depth, key, text.substring(0, WRAP), false));
        for (int i = WRAP; i < text.length(); i += WRAP) {
            if (out.size() >= MAX_ROWS) return;
            out.add(new Row(depth + 1, "", text.substring(i, Math.min(text.length(), i + WRAP)), false));
        }
    }

    private static CompoundTag pdc(CompoundTag tag) {
        return tag.get("PublicBukkitValues") instanceof CompoundTag c ? c : null;
    }

    private static boolean isId(String path) {
        String p = path.toLowerCase(Locale.ROOT);
        return p.equals("id") || p.endsWith("_id") || p.endsWith("-id") || p.equals("type") || p.equals("item") || p.endsWith("_item");
    }

    private static String pretty(String ns) {
        if (ns.isEmpty()) return ns;
        String known = ChannelPlugins.known(ns);
        return known != null ? known : Character.toUpperCase(ns.charAt(0)) + ns.substring(1);
    }

    private static void clamp(int total) {
        int max = Math.max(0, total - WINDOW);
        if (scroll > max) scroll = max;
        if (scroll < 0) scroll = 0;
    }

    private static String raw(Tag value) {
        return value.asString().orElseGet(value::toString).replace("\n", "\\n");
    }

    private static String shorten(String text) {
        return text.length() > 60 ? text.substring(0, 59) + "\u2026" : text;
    }

    private static String limit(String text) {
        return text.length() > MAX_VALUE ? text.substring(0, MAX_VALUE) + "\u2026(+" + (text.length() - MAX_VALUE) + ")" : text;
    }

    private record Row(int depth, String key, String value, boolean header) {}

    private record Anchor(int rows, String first, Item item) {}
}
