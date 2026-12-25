package cz.honzasik.hontun.utils;

import meteordevelopment.meteorclient.systems.modules.Modules;
import meteordevelopment.meteorclient.systems.modules.movement.Step;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.attributes.DefaultAttributes;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

public final class SelfChanges {
    public record Row(String name, String before, String after, String plugin, String id, List<String> all) {
        private String key() {
            return name + "|" + id;
        }
    }

    private static final long EVERY_MS = 1_000L;
    private static final int MAX_ROWS = 24;
    private static final int MAX_MODIFIERS = 64;
    private static final int MAX_TEXT = 80;
    private static final double SMALL = 1.0E-4;
    private static final double JUMP = 0.42, FALL = 0.08;
    private static final Pattern UUID = Pattern.compile("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}");
    private static final Set<String> VANILLA = Set.of("sprinting", "powder_snow", "creative_mode_block_range", "creative_mode_entity_range",
            "waypoint_transmit_range_crouch", "base_attack_damage", "base_attack_speed");
    private static final Map<String, String> NAMES = Map.of("entity_interaction_range", "Reach", "block_interaction_range", "Block reach",
            "jump_strength", "Jump height", "scale", "Size", "movement_speed", "Speed");

    private static volatile List<Row> rows = List.of();
    private static Set<String> before = Set.of();
    private static long at;

    private SelfChanges() {}

    public static List<Row> list() {
        return rows;
    }

    static void clear() {
        rows = List.of();
    }

    static void tick(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (now - at < EVERY_MS && now >= at) return;
        at = now;
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || mc.getConnection() == null || mc.isLocalServer()) {
            rows = List.of();
            before = Set.of();
            return;
        }
        List<Row> read = read(player), steady = new ArrayList<>();
        Set<String> keys = new HashSet<>();
        for (Row r : read) {
            keys.add(r.key());
            if (before.contains(r.key())) steady.add(r);
        }
        before = keys;
        Set<String> told = new HashSet<>();
        for (Row r : steady) {
            if (r.plugin() == null || !told.add(r.plugin())) continue;
            PluginClues.add(r.plugin(), PluginClues.Source.MODIFIER, r.id() + " on your " + r.name().toLowerCase(Locale.ROOT), true);
        }
        rows = List.copyOf(steady);
    }

    private static List<Row> read(LocalPlayer player) {
        List<Row> out = new ArrayList<>();
        AttributeSupplier vanilla = DefaultAttributes.getSupplier(EntityTypes.PLAYER);
        Set<String> worn = new HashSet<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            player.getItemBySlot(slot).forEachModifier(slot, (a, m) -> worn.add(path(a) + "|" + m.id()));
        }
        for (AttributeInstance a : player.getAttributes().getSyncableAttributes()) {
            Holder<Attribute> of = a.getAttribute();
            if (!vanilla.hasAttribute(of) || out.size() >= MAX_ROWS) continue;
            if (of.is(Attributes.STEP_HEIGHT) && Modules.get().isActive(Step.class)) continue;
            Row r = row(player, a, vanilla.getBaseValue(of), worn);
            if (r != null) out.add(r);
        }
        return out;
    }

    private static Row row(LocalPlayer player, AttributeInstance a, double normal, Set<String> worn) {
        Holder<Attribute> of = a.getAttribute();
        String path = path(of);
        List<AttributeModifier> foreign = new ArrayList<>();
        for (AttributeModifier m : a.getModifiers()) {
            if (foreign.size() >= MAX_MODIFIERS) break;
            if (!vanilla(m.id()) && !worn.contains(path + "|" + m.id())) foreign.add(m);
        }
        double base = a.getBaseValue();
        boolean moved = Math.abs(base - normal) > SMALL;
        if (moved && translation(player, of, base)) {
            base = normal;
            moved = false;
        }
        double now = value(of, base, foreign);
        if (!Double.isFinite(now) || Math.abs(now - normal) <= SMALL) return null;
        String plugin = null, id = null;
        List<String> all = new ArrayList<>();
        for (AttributeModifier m : foreign) {
            String key = cut(m.id().toString()), name = plugin(m.id());
            if (all.size() < 12) all.add(key + ", " + cut(amount(m)));
            if (plugin == null && name != null) {
                plugin = name;
                id = key;
            } else if (id == null && !nameless(m.id())) id = key;
        }
        if (moved && all.size() < 12) all.add("base value changed, it does not say by whom");
        String from, to;
        if (of.is(Attributes.JUMP_STRENGTH)) {
            double fall = player.getAttributeValue(Attributes.GRAVITY);
            double high = height(now, fall > 0 ? fall : FALL);
            from = number(height(JUMP, FALL), false);
            to = high < 0 ? "very high" : number(high, false);
        } else if (of.is(Attributes.MOVEMENT_SPEED) || of.is(Attributes.GRAVITY)) {
            from = "100%";
            to = Math.round(now / normal * 100) + "%";
        } else {
            boolean whole = Math.rint(normal) == normal && Math.rint(now) == now;
            from = number(normal, whole);
            to = number(now, whole);
        }
        if (from.equals(to)) return null;
        return new Row(name(path), from, to, plugin, id == null ? "" : id, List.copyOf(all));
    }

    private static boolean translation(LocalPlayer player, Holder<Attribute> of, double base) {
        if (of.is(Attributes.BLOCK_INTERACTION_RANGE) || of.is(Attributes.ENTITY_INTERACTION_RANGE)) return player.isCreative() && Math.abs(base - 5.0) <= SMALL;
        return of.is(Attributes.ATTACK_SPEED) && base >= 100.0 && ServerSoftware.translated();
    }

    private static boolean vanilla(Identifier id) {
        if (!id.getNamespace().equals("minecraft")) return false;
        String p = id.getPath();
        return VANILLA.contains(p) || p.startsWith("effect.") || p.startsWith("armor.") || p.startsWith("enchantment.");
    }

    private static boolean nameless(Identifier id) {
        return id.getNamespace().equals("minecraft") && UUID.matcher(id.getPath()).matches();
    }

    private static String plugin(Identifier id) {
        String ns = id.getNamespace();
        return ns.equals("minecraft") ? null : ChannelPlugins.known(ns);
    }

    private static double value(Holder<Attribute> of, double base, List<AttributeModifier> modifiers) {
        double sum = base;
        for (AttributeModifier m : modifiers) if (m.operation() == AttributeModifier.Operation.ADD_VALUE) sum += m.amount();
        double out = sum;
        for (AttributeModifier m : modifiers) if (m.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_BASE) out += sum * m.amount();
        for (AttributeModifier m : modifiers) if (m.operation() == AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL) out *= 1.0 + m.amount();
        return of.value().sanitizeValue(out);
    }

    private static double height(double speed, double fall) {
        double h = 0, v = speed;
        for (int i = 0; i < 2_000 && v > 0; i++) {
            h += v;
            v = (v - fall) * 0.98;
        }
        return v > 0 ? -1 : h;
    }

    private static String amount(AttributeModifier m) {
        double v = m.operation() == AttributeModifier.Operation.ADD_VALUE ? m.amount() : m.amount() * 100;
        String s = (v > 0 ? "+" : "") + number(v, Math.rint(v) == v);
        return m.operation() == AttributeModifier.Operation.ADD_VALUE ? s : s + "%";
    }

    private static String number(double v, boolean whole) {
        if (whole) return String.format(Locale.ROOT, "%.0f", v);
        String s = String.format(Locale.ROOT, "%.2f", v);
        return s.endsWith("0") ? s.substring(0, s.length() - 1) : s;
    }

    private static String cut(String s) {
        return s.length() <= MAX_TEXT ? s : s.substring(0, MAX_TEXT - 1) + "…";
    }

    private static String path(Holder<Attribute> of) {
        return of.unwrapKey().map(k -> k.identifier().getPath()).orElse("");
    }

    private static String name(String path) {
        String known = NAMES.get(path);
        if (known != null) return known;
        if (path.isEmpty()) return "Attribute";
        String s = path.replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }
}
