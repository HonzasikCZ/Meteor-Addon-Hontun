package cz.honzasik.hontun.copy.capture;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.serialization.Codec;
import com.mojang.serialization.JsonOps;
import cz.honzasik.hontun.copy.StyledText;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.component.TypedDataComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.component.CustomModelData;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.component.FireworkExplosion;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.item.component.TooltipDisplay;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public record MenuItemInfo(String id, int count, StyledText name, List<StyledText> lore, boolean glint, boolean defaultGlint,
                           List<Float> modelFloats, List<Boolean> modelFlags, List<String> modelStrings, List<Integer> modelColors,
                           String itemModel, String headTexture, String headName, Integer dyedColor, Integer potionColor,
                           boolean hideTooltip, List<String> hiddenComponents, String tooltipStyle, Explosion explosion,
                           StyledText hover, String components, Whole whole) {

    private static final List<String> MARKERS = List.of("deluxemenus:dm", "zmenu:zmenu-item");

    public record Explosion(String shape, List<Integer> colors, List<Integer> fades, boolean trail, boolean twinkle) {}

    public record Whole(int dataVersion, String id, int count, Map<String, String> components) {}

    public static MenuItemInfo of(ItemStack stack) {
        if (stack == null || stack.isEmpty()) return null;
        stack = withoutMarkers(stack);
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();

        StyledText name = null;
        if (stack.has(DataComponents.CUSTOM_NAME) || stack.hasNonDefault(DataComponents.ITEM_NAME)) name = StyledText.of(stack.getStyledHoverName());

        List<StyledText> lore = new ArrayList<>();
        ItemLore itemLore = stack.get(DataComponents.LORE);
        if (itemLore != null) for (Component line : itemLore.styledLines()) lore.add(StyledText.of(line));

        List<Float> floats = List.of();
        List<Boolean> flags = List.of();
        List<String> strings = List.of();
        List<Integer> colors = List.of();
        CustomModelData cmd = stack.hasNonDefault(DataComponents.CUSTOM_MODEL_DATA) ? stack.get(DataComponents.CUSTOM_MODEL_DATA) : null;
        if (cmd != null) {
            floats = List.copyOf(cmd.floats());
            flags = List.copyOf(cmd.flags());
            strings = List.copyOf(cmd.strings());
            List<Integer> rgb = new ArrayList<>();
            for (Integer c : cmd.colors()) rgb.add(c & 0xFFFFFF);
            colors = List.copyOf(rgb);
        }

        String itemModel = null;
        if (stack.hasNonDefault(DataComponents.ITEM_MODEL)) {
            Identifier model = stack.get(DataComponents.ITEM_MODEL);
            if (model != null) itemModel = model.toString();
        }

        String texture = null;
        String headName = null;
        ResolvableProfile profile = stack.get(DataComponents.PROFILE);
        if (profile != null) {
            GameProfile gp = profile.partialProfile();
            if (gp != null) {
                for (Property p : gp.properties().get("textures")) {
                    texture = p.value();
                    break;
                }
                if (gp.name() != null && !gp.name().isEmpty()) headName = gp.name();
            }
            if (headName == null) headName = profile.name().filter(n -> !n.isEmpty()).orElse(null);
        }

        Integer dyed = null;
        if (stack.hasNonDefault(DataComponents.DYED_COLOR)) {
            DyedItemColor color = stack.get(DataComponents.DYED_COLOR);
            if (color != null) dyed = color.rgb() & 0xFFFFFF;
        }

        Integer potionColor = null;
        if (stack.hasNonDefault(DataComponents.POTION_CONTENTS)) {
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents != null) potionColor = contents.getColor() & 0xFFFFFF;
        }

        boolean hide = false;
        List<String> hidden = List.of();
        TooltipDisplay display = stack.getOrDefault(DataComponents.TOOLTIP_DISPLAY, TooltipDisplay.DEFAULT);
        if (stack.hasNonDefault(DataComponents.TOOLTIP_DISPLAY)) {
            hide = display.hideTooltip();
            List<String> names = new ArrayList<>();
            for (DataComponentType<?> type : display.hiddenComponents()) {
                Identifier key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(type);
                if (key != null) names.add(key.toString());
            }
            hidden = List.copyOf(names);
        }

        String style = null;
        if (stack.hasNonDefault(DataComponents.TOOLTIP_STYLE)) {
            Identifier s = stack.get(DataComponents.TOOLTIP_STYLE);
            if (s != null) style = s.toString();
        }

        Explosion explosion = null;
        if (stack.hasNonDefault(DataComponents.FIREWORK_EXPLOSION)) {
            FireworkExplosion fe = stack.get(DataComponents.FIREWORK_EXPLOSION);
            if (fe != null) explosion = new Explosion(fe.shape().getSerializedName(), rgb(fe.colors()), rgb(fe.fadeColors()), fe.hasTrail(), fe.hasTwinkle());
        }

        boolean glint = stack.hasFoil();
        boolean defaultGlint = new ItemStack(stack.getItem()).hasFoil();
        return new MenuItemInfo(id, stack.getCount(), name, List.copyOf(lore), glint, defaultGlint, floats, flags, strings, colors,
            itemModel, texture, headName, dyed, potionColor, hide, hidden, style, explosion, StyledText.of(stack.getStyledHoverName()), patch(stack),
            whole(stack, id));
    }

    private static ItemStack withoutMarkers(ItemStack stack) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return stack;
        CompoundTag tag = data.copyTag();
        boolean changed = tag.remove("ZMENU-ITEM") != null;
        if (tag.get("PublicBukkitValues") instanceof CompoundTag values) {
            for (String marker : MARKERS) changed |= values.remove(marker) != null;
            if (values.isEmpty()) tag.remove("PublicBukkitValues");
        }
        if (!changed) return stack;
        ItemStack copy = stack.copy();
        if (tag.isEmpty()) copy.remove(DataComponents.CUSTOM_DATA);
        else copy.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return copy;
    }

    private static Whole whole(ItemStack stack, String id) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        try {
            RegistryOps<Tag> ops = mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE);
            if (!(ItemStack.CODEC.encodeStart(ops, stack).result().orElse(null) instanceof CompoundTag tag)) return null;
            Map<String, String> components = new LinkedHashMap<>();
            if (tag.get("components") instanceof CompoundTag c) c.forEach((key, value) -> components.put(key, value.toString()));
            int dataVersion = NbtUtils.getDataVersion(NbtUtils.addCurrentDataVersion(new CompoundTag()), 0);
            return new Whole(dataVersion, id, stack.getCount(), components);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String patch(ItemStack stack) {
        JsonObject out = new JsonObject();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return out.toString();
        RegistryOps<JsonElement> ops = mc.level.registryAccess().createSerializationContext(JsonOps.INSTANCE);
        DataComponentPatch.SplitResult split = stack.getComponentsPatch().split();
        for (TypedDataComponent<?> component : split.added()) {
            Identifier key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(component.type());
            if (key == null) continue;
            JsonElement value = encode(component.type(), component.value(), ops);
            if (value != null) out.add(key.toString(), value);
        }
        for (DataComponentType<?> removed : split.removed()) {
            Identifier key = BuiltInRegistries.DATA_COMPONENT_TYPE.getKey(removed);
            if (key != null) out.add("!" + key, new JsonObject());
        }
        return out.toString();
    }

    @SuppressWarnings("unchecked")
    private static <T> JsonElement encode(DataComponentType<T> type, Object value, RegistryOps<JsonElement> ops) {
        try {
            Codec<T> codec = type.codec();
            if (codec == null) return null;
            return codec.encodeStart(ops, (T) value).result().orElse(null);
        } catch (Throwable t) {
            return null;
        }
    }

    private static List<Integer> rgb(List<Integer> colors) {
        List<Integer> out = new ArrayList<>();
        for (Integer c : colors) out.add(c & 0xFFFFFF);
        return List.copyOf(out);
    }

    public String path() {
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    public String material() {
        return path().toUpperCase(Locale.ROOT);
    }

    public boolean isHead() {
        return "minecraft:player_head".equals(id);
    }

    public boolean hasModelData() {
        return !modelFloats.isEmpty() || !modelFlags.isEmpty() || !modelStrings.isEmpty() || !modelColors.isEmpty();
    }

    public Integer simpleModelData() {
        if (modelFloats.size() != 1 || !modelFlags.isEmpty() || !modelStrings.isEmpty() || !modelColors.isEmpty()) return null;
        float f = modelFloats.getFirst();
        if (f != Math.rint(f) || Math.abs(f) > 1.0e9f) return null;
        return (int) f;
    }
}
