package cz.honzasik.hontun.copy.item;

import com.mojang.serialization.Dynamic;
import net.minecraft.SharedConstants;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.util.NullOps;
import net.minecraft.util.datafix.DataFixers;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.datafix.fixes.References;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.component.SulfurCubeContent;
import net.minecraft.world.item.component.UseRemainder;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

final class ItemNbt {
    static final int MAX_COUNT = 99;
    private static final int MAX_DEPTH = 16;

    private ItemNbt() {}

    static RegistryOps<Tag> ops(HolderLookup.Provider registries) {
        return registries.createSerializationContext(NbtOps.INSTANCE);
    }

    static CompoundTag save(ItemStack stack, RegistryOps<Tag> ops) {
        Tag tag = ItemStack.OPTIONAL_CODEC.encodeStart(ops, stack).getOrThrow(IllegalStateException::new);
        return tag instanceof CompoundTag compound ? compound : new CompoundTag();
    }

    static Optional<ItemStack> tryLoad(CompoundTag tag, RegistryOps<Tag> ops) {
        try {
            return ItemStack.OPTIONAL_CODEC.parse(ops, tag).result();
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    static CompoundTag update(CompoundTag itemTag, int from, int to) {
        Dynamic<Tag> updated = DataFixers.getDataFixer()
            .update(References.ITEM_STACK, new Dynamic<>(NbtOps.INSTANCE, itemTag), from, to);
        return updated.getValue() instanceof CompoundTag compound ? compound : itemTag;
    }

    static int dataVersion() {
        return SharedConstants.getCurrentVersion().dataVersion().version();
    }

    static boolean savable(ItemStack stack, HolderLookup.Provider registries) {
        if (stack.isEmpty()) return true;
        try {
            return ItemStack.CODEC.encodeStart(registries.createSerializationContext(NullOps.INSTANCE), stack.copyWithCount(1)).isSuccess();
        } catch (RuntimeException e) {
            return false;
        }
    }

    static String problem(ItemStack stack) {
        return tooManyInside(stack) ? "An item inside holds more than 99, so this item can't be saved." : "This item can't be saved.";
    }

    static boolean tooManyInside(ItemInstance item) {
        return tooManyInside(item, 0);
    }

    private static boolean tooManyInside(ItemInstance item, int depth) {
        if (depth > MAX_DEPTH) return false;
        List<ItemInstance> inside = new ArrayList<>();
        ItemContainerContents container = item.get(DataComponents.CONTAINER);
        if (container != null) container.nonEmptyItems().forEach(inside::add);
        BundleContents bundle = item.get(DataComponents.BUNDLE_CONTENTS);
        if (bundle != null) inside.addAll(bundle.items());
        ChargedProjectiles projectiles = item.get(DataComponents.CHARGED_PROJECTILES);
        if (projectiles != null) inside.addAll(projectiles.items());
        UseRemainder remainder = item.get(DataComponents.USE_REMAINDER);
        if (remainder != null) inside.add(remainder.convertInto());
        SulfurCubeContent cube = item.get(DataComponents.SULFUR_CUBE_CONTENT);
        if (cube != null) inside.add(cube.absorbedBlockItemStack());
        for (ItemInstance child : inside) {
            if (child.count() > MAX_COUNT || tooManyInside(child, depth + 1)) return true;
        }
        return false;
    }
}
