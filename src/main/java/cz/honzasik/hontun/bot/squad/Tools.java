package cz.honzasik.hontun.bot.squad;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

final class Tools {
    enum Kind { NONE, PICKAXE, AXE, SHOVEL, HOE, SWORD, SHEARS }

    static final int ANY = -2;

    private Tools() {
    }

    static Kind kind(ItemStack s) {
        if (s == null || s.isEmpty()) return Kind.NONE;
        if (s.is(ItemTags.PICKAXES)) return Kind.PICKAXE;
        if (s.is(ItemTags.AXES)) return Kind.AXE;
        if (s.is(ItemTags.SHOVELS)) return Kind.SHOVEL;
        if (s.is(ItemTags.HOES)) return Kind.HOE;
        if (s.is(ItemTags.SWORDS)) return Kind.SWORD;
        if (s.is(Items.SHEARS)) return Kind.SHEARS;
        return Kind.NONE;
    }

    static int tool(SquadBot sb, Kind kind, BlockState state) {
        if (kind == Kind.NONE) return ANY;
        int best = -1;
        float speed = 0.0f;
        for (int i = 0; i < 9; i++) {
            ItemStack s = sb.slotItem(i);
            if (s.isEmpty() || kind(s) != kind) continue;
            float v = s.getDestroySpeed(state);
            if (best < 0 || v > speed) {
                best = i;
                speed = v;
            }
        }
        return best;
    }

    static int weapon(SquadBot sb) {
        int held = sb.held;
        double current = damage(sb.slotItem(held));
        int best = -1;
        double top = current + 0.01;
        for (int i = 0; i < 9; i++) {
            if (i == held) continue;
            ItemStack s = sb.slotItem(i);
            if (s.isEmpty() || s.is(ItemTags.SPEARS)) continue;
            double d = damage(s);
            if (d > top) {
                best = i;
                top = d;
            }
        }
        return best;
    }

    static boolean pierce(ItemStack s) {
        return s != null && !s.isEmpty() && (s.has(DataComponents.PIERCING_WEAPON) || s.is(ItemTags.SPEARS));
    }

    static int plain(SquadBot sb) {
        int any = -1;
        for (int i = 0; i < 9; i++) {
            if (i == sb.held) continue;
            ItemStack s = sb.slotItem(i);
            if (s.isEmpty()) return i;
            if (any < 0 && !pierce(s)) any = i;
        }
        return any;
    }

    static double damage(ItemStack s) {
        if (s.isEmpty() || s.is(ItemTags.SPEARS)) return 1.0;
        return modifiers(s).compute(Attributes.ATTACK_DAMAGE, 1.0, EquipmentSlot.MAINHAND);
    }

    static double attackSpeed(ItemStack s) {
        return modifiers(s).compute(Attributes.ATTACK_SPEED, 4.0, EquipmentSlot.MAINHAND);
    }

    private static ItemAttributeModifiers modifiers(ItemStack s) {
        return s.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
    }

    static float progress(SquadBot sb, Body body, ItemStack tool, BlockState state, Level level, BlockPos pos) {
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0.0f) return 0.0f;
        SquadBot.Attrs a = sb.attrs;
        float speed = tool.getDestroySpeed(state);
        if (speed > 1.0f) speed += (float) a.mining();
        int dig = Math.max(sb.haste, sb.conduit);
        if (dig >= 0) speed *= 1.0f + (dig + 1) * 0.2f;
        int fatigue = sb.fatigue;
        if (fatigue >= 0) {
            speed *= switch (fatigue) {
                case 0 -> 0.3f;
                case 1 -> 0.09f;
                case 2 -> 0.0027f;
                default -> 8.1E-4f;
            };
        }
        speed *= (float) a.breakSpeed();
        if (body.eyeInWater) speed *= (float) a.submerged();
        if (!body.onGround) speed /= 5.0f;
        boolean correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        return speed / hardness / (correct ? 30.0f : 100.0f);
    }
}
