package cz.honzasik.hontun.copy.capture;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.mixin.client.copy.EntityFlagsInvoker;
import cz.honzasik.hontun.mixin.client.copy.TextDisplayInvoker;
import cz.honzasik.hontun.utils.Oversize;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.Avatar;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.npc.villager.VillagerData;
import net.minecraft.world.entity.npc.villager.VillagerDataHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;
import net.minecraft.world.scores.TeamColor;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public final class NpcScanner {
    public static final double RANGE = 64.0;
    private static final double LOOK_RANGE = 5.0;
    private static final float LOOK_TOLERANCE = 3.0f;
    private static final float HEAD_TOLERANCE = 3.0f;
    private static final float EXACT_TOLERANCE = 1.5f;
    private static final double COLUMN = 0.05;
    private static final double LINES_ABOVE = 8.0;
    private static final int NAME_CAP = 256;
    private static final int LINE_CAP = 256;
    private static final int MAX_LINES = 16;
    private static final int SKIN_CAP = 32768;
    private static final int ITEM_CAP = 65536;
    private static final List<DataComponentType<?>> VARIANTS = List.of(
        DataComponents.WOLF_VARIANT, DataComponents.WOLF_COLLAR, DataComponents.FOX_VARIANT, DataComponents.SALMON_SIZE,
        DataComponents.PARROT_VARIANT, DataComponents.TROPICAL_FISH_PATTERN, DataComponents.TROPICAL_FISH_BASE_COLOR,
        DataComponents.TROPICAL_FISH_PATTERN_COLOR, DataComponents.MOOSHROOM_VARIANT, DataComponents.RABBIT_VARIANT,
        DataComponents.PIG_VARIANT, DataComponents.COW_VARIANT, DataComponents.CHICKEN_VARIANT,
        DataComponents.ZOMBIE_NAUTILUS_VARIANT, DataComponents.FROG_VARIANT, DataComponents.HORSE_VARIANT,
        DataComponents.LLAMA_VARIANT, DataComponents.AXOLOTL_VARIANT, DataComponents.CAT_VARIANT, DataComponents.CAT_COLLAR,
        DataComponents.SHEEP_COLOR, DataComponents.SHULKER_COLOR);

    private record Label(StyledText text, Npc.Nameplate plate, Entity rider) {}

    private record Stack(double y, List<StyledText> rows) {}

    private NpcScanner() {}

    public static LivingEntity aimed(float tickDelta) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return null;
        Vec3 from = mc.player.getEyePosition(tickDelta);
        Vec3 view = mc.player.getViewVector(tickDelta);
        Vec3 to = from.add(view.scale(RANGE));
        double limit = RANGE * RANGE;
        HitResult wall = mc.level.clip(new ClipContext(from, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        if (wall != null && wall.getType() == HitResult.Type.BLOCK) limit = wall.getLocation().distanceToSqr(from);

        LivingEntity best = null;
        double bestDist = Double.MAX_VALUE;
        LivingEntity inside = null;
        double insideAngle = Double.MAX_VALUE;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof LivingEntity le) || !candidate(mc, le)) continue;
            AABB box = box(le, tickDelta);
            if (box.contains(from)) {
                Vec3 toCenter = box.getCenter().subtract(from);
                double len = toCenter.length();
                if (len < 1e-6) continue;
                double dot = view.dot(toCenter) / len;
                if (dot <= 0) continue;
                double angle = Math.acos(Math.min(1.0, dot));
                if (angle < insideAngle) {
                    insideAngle = angle;
                    inside = le;
                }
                continue;
            }
            Optional<Vec3> hit = box.clip(from, to);
            if (hit.isEmpty()) continue;
            double d = hit.get().distanceToSqr(from);
            if (d > limit + 1e-6 || d >= bestDist) continue;
            bestDist = d;
            best = le;
        }
        return best != null ? best : inside;
    }

    public static AABB box(LivingEntity e, float tickDelta) {
        Vec3 shift = e.getPosition(tickDelta).subtract(e.position());
        return e.getBoundingBox().move(shift).inflate(0.1);
    }

    private static boolean candidate(Minecraft mc, LivingEntity e) {
        if (e == mc.player || e.isRemoved() || !e.isAlive()) return false;
        return !(e instanceof ArmorStand stand) || (!stand.isMarker() && !stand.isInvisible());
    }

    public static Npc capture(LivingEntity e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return null;
        List<String> notes = new ArrayList<>();
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        String dimension = e.level().dimension().identifier().toString();
        PositionMoveRotation at = PositionMoveRotation.of(e);
        Vec3 pos = at.position();

        Npc.Seat seat = null;
        Entity vehicle = e.getVehicle();
        if (seat(vehicle)) {
            Vec3 v = PositionMoveRotation.of(vehicle).position();
            seat = new Npc.Seat(v.x, v.y, v.z);
        } else if (vehicle != null) {
            notes.add("the NPC rides a " + words(BuiltInRegistries.ENTITY_TYPE.getKey(vehicle.getType()).getPath()) + ", the ride was left out");
        }

        NpcWatch.Track track = NpcWatch.get(e);
        float yaw = Mth.wrapDegrees(at.yRot());
        float pitch = at.xRot();
        Npc.Look look = look(mc, e, pos, seat, track, yaw, pitch);
        if (look == Npc.Look.YES) {
            yaw = Mth.wrapDegrees(track.spawnYaw());
            pitch = track.spawnPitch();
        } else if (track != null && track.hasExact() && !NpcWatch.differs(yaw, track.exactYaw(), pitch, track.exactPitch(), EXACT_TOLERANCE)) {
            yaw = Mth.wrapDegrees(track.exactYaw());
            pitch = track.exactPitch();
        }
        if (look == Npc.Look.UNSURE) notes.add("look-at-player can only be seen from within " + (int) LOOK_RANGE + " blocks, it was copied as off");
        if (look != Npc.Look.YES && Math.abs(Mth.wrapDegrees(e.getYHeadRot() - at.yRot())) > HEAD_TOLERANCE) {
            notes.add("the head is turned away from the body, the copy turns it with the body");
        }

        PlayerTeam team = e.getTeam();
        EntityFlagsInvoker flags = (EntityFlagsInvoker) e;
        boolean glowing = flags.hontun$sharedFlag(6);
        boolean invisible = flags.hontun$sharedFlag(5);
        Label label = label(mc, e, team, glowing, notes);
        List<StyledText> lines = lines(mc, e, label.rider(), notes);

        Npc.Skin skin = null;
        Npc.Layers layers = null;
        if (e instanceof Avatar avatar) {
            if (!(e instanceof Player)) notes.add("the mannequin was copied as a player NPC");
            skin = skin(avatar, notes);
            layers = new Npc.Layers(avatar.isModelPartShown(PlayerModelPart.CAPE), avatar.isModelPartShown(PlayerModelPart.JACKET),
                avatar.isModelPartShown(PlayerModelPart.LEFT_SLEEVE), avatar.isModelPartShown(PlayerModelPart.RIGHT_SLEEVE),
                avatar.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG), avatar.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG),
                avatar.isModelPartShown(PlayerModelPart.HAT));
        }
        Map<String, Npc.Item> equipment = equipment(e, notes);

        String glowColor = team == null ? null : team.getColor().map(TeamColor::getSerializedName).orElse(null);
        boolean collidable = team == null || team.getCollisionRule() != Team.CollisionRule.NEVER;

        String profession = null;
        String villagerType = null;
        int villagerLevel = 0;
        if (e instanceof VillagerDataHolder holder) {
            VillagerData data = holder.getVillagerData();
            profession = path(data.profession().getRegisteredName());
            villagerType = path(data.type().getRegisteredName());
            villagerLevel = data.level();
        }
        for (DataComponentType<?> variant : VARIANTS) {
            if (e.get(variant) == null) continue;
            notes.add("mob variants (like the color or pattern) are not copied, the copy may look different");
            break;
        }
        boolean tab = e instanceof Player && listed(mc, e.getUUID());

        return new Npc(e.getUUID().toString(), type, dimension, pos.x, pos.y, pos.z, seat, yaw, pitch, look,
            label.text(), label.plate(), lines, skin, layers, equipment, e.getPose().name(), glowing, glowColor, invisible,
            e.getScale(), e.isBaby(), e instanceof AgeableMob, profession, villagerType, villagerLevel, tab, collidable,
            List.copyOf(notes));
    }

    private static boolean seat(Entity vehicle) {
        return vehicle instanceof Display.TextDisplay || vehicle instanceof ArmorStand stand && (stand.isInvisible() || stand.isMarker());
    }

    private static Npc.Look look(Minecraft mc, LivingEntity e, Vec3 pos, Npc.Seat seat, NpcWatch.Track track, float yaw, float pitch) {
        Vec3 eye = mc.player.getEyePosition(1.0f);
        double shown = e.getEyeHeight();
        double plain = e.getType().getDimensions().eyeHeight();
        if (track != null && track.turned() && !track.moved()) {
            if (aims(pos, shown, plain, eye, yaw, pitch)) return Npc.Look.YES;
            if (seat != null && aims(new Vec3(seat.x(), seat.y(), seat.z()), shown, plain, eye, yaw, pitch)) return Npc.Look.YES;
        }
        return pos.add(0, shown, 0).distanceTo(eye) > LOOK_RANGE ? Npc.Look.UNSURE : Npc.Look.NO;
    }

    private static boolean aims(Vec3 base, double shown, double plain, Vec3 to, float yaw, float pitch) {
        double dx = to.x - base.x;
        double dz = to.z - base.z;
        double flat = Math.sqrt(dx * dx + dz * dz);
        if (flat < 1.0e-3) return false;
        float wantYaw = (float) Math.toDegrees(Math.atan2(dz, dx)) - 90.0f;
        if (Math.abs(Mth.wrapDegrees(yaw - wantYaw)) > LOOK_TOLERANCE) return false;
        float a = (float) -Math.toDegrees(Math.atan2(to.y - (base.y + shown), flat));
        float b = (float) -Math.toDegrees(Math.atan2(to.y - (base.y + plain), flat));
        return pitch >= Math.min(a, b) - LOOK_TOLERANCE && pitch <= Math.max(a, b) + LOOK_TOLERANCE;
    }

    private static Label label(Minecraft mc, LivingEntity e, PlayerTeam team, boolean glowing, List<String> notes) {
        Entity rider = nameRider(e);
        if (rider != null) {
            StyledText text = trim(riderText(rider));
            if (!text.isBlank()) return new Label(cap(text, NAME_CAP, "NPC name", notes), Npc.Nameplate.SHOWN, rider);
        }
        boolean hidden = team != null && !nameShown(team, mc.player);
        Component base;
        Npc.Nameplate plate;
        if (e instanceof Player p) {
            String profile = p.getGameProfile().name();
            String shown = profile == null ? "" : StyledText.of(Component.literal(profile)).plain().strip();
            base = shown.isEmpty() || shown.toUpperCase(Locale.ROOT).startsWith("CIT-") ? null : Component.literal(profile);
            plate = hidden ? Npc.Nameplate.HIDDEN : Npc.Nameplate.SHOWN;
        } else {
            Component custom = e.getCustomName();
            if (custom == null || custom.getString().isEmpty()) return new Label(StyledText.EMPTY, Npc.Nameplate.HIDDEN, null);
            base = custom;
            plate = hidden ? Npc.Nameplate.HIDDEN : e.isCustomNameVisible() ? Npc.Nameplate.SHOWN : Npc.Nameplate.HOVER;
        }
        MutableComponent full = Component.empty();
        if (team != null && !hidden) full.append(team.getPlayerPrefix());
        if (base != null) full.append(base);
        if (team != null && !hidden) full.append(team.getPlayerSuffix());
        TeamColor tint = team == null || hidden || glowing ? null : team.getColor().orElse(null);
        if (tint != null && tint != TeamColor.WHITE) full.withStyle(s -> s.withColor(tint.textColor()));
        StyledText text = StyledText.of(full);
        if (text.isBlank()) return new Label(StyledText.EMPTY, Npc.Nameplate.HIDDEN, null);
        return new Label(cap(text, NAME_CAP, "NPC name", notes), plate, null);
    }

    private static boolean nameShown(PlayerTeam team, Player me) {
        Team.Visibility v = team.getNameTagVisibility();
        if (v == Team.Visibility.NEVER) return false;
        PlayerTeam mine = me.getTeam();
        if (mine == null) return true;
        if (v == Team.Visibility.HIDE_FOR_OTHER_TEAMS) return team.isAlliedTo(mine);
        if (v == Team.Visibility.HIDE_FOR_OWN_TEAM) return !team.isAlliedTo(mine);
        return true;
    }

    private static Entity nameRider(LivingEntity e) {
        for (Entity p : e.getPassengers()) {
            if (p instanceof Display.TextDisplay) return p;
            if (p instanceof ArmorStand stand && stand.isInvisible() && stand.isCustomNameVisible() && stand.getCustomName() != null) return p;
        }
        return null;
    }

    private static StyledText trim(StyledText text) {
        List<StyledText> rows = text.lines();
        int from = 0;
        int to = rows.size();
        while (from < to && rows.get(from).isBlank()) from++;
        while (to > from && rows.get(to - 1).isBlank()) to--;
        StyledText out = StyledText.EMPTY;
        for (int i = from; i < to; i++) {
            if (i > from) out = out.concat(StyledText.plain("\n"));
            out = out.concat(rows.get(i));
        }
        return out;
    }

    private static StyledText riderText(Entity rider) {
        if (rider instanceof Display.TextDisplay td) return StyledText.of(((TextDisplayInvoker) td).hontun$text());
        return StyledText.of(rider.getCustomName());
    }

    private static List<StyledText> lines(Minecraft mc, LivingEntity e, Entity rider, List<String> notes) {
        double x = e.getX();
        double y = e.getY();
        double z = e.getZ();
        double top = y + e.getBbHeight() + LINES_ABOVE;
        List<Stack> stacks = new ArrayList<>();
        for (Entity o : mc.level.entitiesForRendering()) {
            if (o == e || o == rider || o.isRemoved() || o.getVehicle() != null || o.isVehicle()) continue;
            if (Math.abs(o.getX() - x) > COLUMN || Math.abs(o.getZ() - z) > COLUMN || o.getY() <= y || o.getY() > top) continue;
            if (o instanceof Display.TextDisplay td) {
                List<StyledText> rows = new ArrayList<>(StyledText.of(((TextDisplayInvoker) td).hontun$text()).lines());
                Collections.reverse(rows);
                stacks.add(new Stack(o.getY(), rows));
            } else if (o instanceof ArmorStand stand && stand.isInvisible() && stand.isCustomNameVisible() && stand.getCustomName() != null) {
                stacks.add(new Stack(o.getY(), List.of(StyledText.of(stand.getCustomName()))));
            }
        }
        stacks.sort(Comparator.comparingDouble(Stack::y));
        List<StyledText> out = new ArrayList<>();
        int total = 0;
        for (Stack s : stacks) {
            for (StyledText row : s.rows()) {
                total++;
                if (out.size() < MAX_LINES) out.add(cap(row, LINE_CAP, "NPC hologram line", notes));
            }
        }
        if (total > MAX_LINES) notes.add("the NPC has " + total + " hologram lines, only the lowest " + MAX_LINES + " were copied");
        return List.copyOf(out);
    }

    private static StyledText cap(StyledText text, int max, String what, List<String> notes) {
        String plain = text.plain();
        if (plain.codePointCount(0, plain.length()) <= max) return text;
        notes.add("the " + what + " was cut to " + max + " characters " + Oversize.cut(what, plain).trim());
        return text.slice(0, plain.offsetByCodePoints(0, max));
    }

    private static Npc.Skin skin(Avatar avatar, List<String> notes) {
        GameProfile profile = avatar instanceof Player p ? p.getGameProfile() : avatar.getProfile().partialProfile();
        Property textures = null;
        if (profile != null) {
            for (Property p : profile.properties().get("textures")) {
                textures = p;
                break;
            }
        }
        if (textures == null || textures.value() == null || textures.value().isEmpty()) {
            if (!(avatar instanceof Player)) notes.add("the mannequin's skin could not be read, the copy shows a default skin");
            return null;
        }
        String value = textures.value();
        String signature = textures.signature() == null ? "" : textures.signature();
        if (value.length() > SKIN_CAP || signature.length() > SKIN_CAP) {
            notes.add("the skin data is too big (" + (value.length() + signature.length()) + " characters), the skin was left out "
                + Oversize.cut("NPC skin", value).trim());
            return null;
        }
        String url = null;
        String profileId = null;
        boolean slim = false;
        try {
            JsonObject root = JsonParser.parseString(new String(Base64.getMimeDecoder().decode(value), StandardCharsets.UTF_8)).getAsJsonObject();
            profileId = uuid(string(root, "profileId"));
            if (root.get("textures") instanceof JsonObject all && all.get("SKIN") instanceof JsonObject tex) {
                url = string(tex, "url");
                slim = tex.get("metadata") instanceof JsonObject meta && "slim".equals(string(meta, "model"));
            }
        } catch (RuntimeException ignored) {
        }
        return new Npc.Skin(value, signature, url, profileId, slim);
    }

    private static String string(JsonObject o, String key) {
        JsonElement v = o.get(key);
        return v != null && v.isJsonPrimitive() ? v.getAsString() : null;
    }

    private static String uuid(String hex) {
        if (hex == null) return null;
        String h = hex.replace("-", "");
        if (h.length() != 32) return null;
        try {
            return new UUID(Long.parseUnsignedLong(h.substring(0, 16), 16), Long.parseUnsignedLong(h.substring(16), 16)).toString();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static Map<String, Npc.Item> equipment(LivingEntity e, List<String> notes) {
        Map<String, Npc.Item> out = new LinkedHashMap<>();
        for (EquipmentSlot slot : EquipmentSlot.values()) {
            ItemStack stack = e.getItemBySlot(slot);
            if (stack.isEmpty()) continue;
            ItemInfo info = ItemInfo.of(stack);
            if (info == null) continue;
            int size = 0;
            for (String v : info.components().values()) size += v.length();
            if (size > ITEM_CAP) {
                String name = slot.getSerializedName();
                notes.add("the " + name + " item is too big to copy (" + size + " characters), it was left out "
                    + Oversize.cut("NPC " + name + " item", info.id() + " " + info.components()).trim());
                continue;
            }
            out.put(slot.name(), new Npc.Item(info, patch(stack)));
        }
        return out;
    }

    private static String patch(ItemStack stack) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return null;
        try {
            Tag encoded = ItemStack.CODEC.encodeStart(mc.level.registryAccess().createSerializationContext(NbtOps.INSTANCE), stack).result().orElse(null);
            if (!(encoded instanceof CompoundTag root) || !(root.get("components") instanceof CompoundTag comps)) return null;
            CompoundTag kept = new CompoundTag();
            for (String key : comps.keySet()) {
                Tag t = comps.get(key);
                if (t != null && !key.startsWith("!")) kept.put(key, t);
            }
            if (kept.isEmpty()) return null;
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            NbtIo.writeCompressed(kept, bytes);
            return Base64.getEncoder().encodeToString(bytes.toByteArray());
        } catch (Throwable t) {
            return null;
        }
    }

    private static boolean listed(Minecraft mc, UUID id) {
        ClientPacketListener conn = mc.getConnection();
        if (conn == null) return false;
        for (PlayerInfo info : conn.getListedOnlinePlayers()) {
            if (id.equals(info.getProfile().id())) return true;
        }
        return false;
    }

    private static String path(String id) {
        if (id == null) return null;
        int colon = id.indexOf(':');
        return colon >= 0 ? id.substring(colon + 1) : id;
    }

    private static String words(String path) {
        return path.replace('_', ' ');
    }
}
