package cz.honzasik.hontun.copy.capture;

import cz.honzasik.hontun.copy.StyledText;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

public record Npc(String uuid, String type, String dimension, double x, double y, double z, Seat seat,
                  float yaw, float pitch, Look look, StyledText name, Nameplate nameplate, Plate namePlate, List<StyledText> lines, List<Plate> linePlates,
                  List<Carried> carried, Skin skin, Layers layers, Map<String, Item> equipment, String pose, boolean glowing, String glowColor,
                  boolean invisible, double scale, boolean baby, boolean ageable, String profession, String villagerType,
                  int villagerLevel, boolean tab, boolean collidable, double height, List<String> notes, List<String> lineNotes) {

    public static final String AS_PLAYER = "the mannequin was copied as a player NPC";

    public enum Look { YES, NO, UNSURE }

    public enum Nameplate { SHOWN, HIDDEN, HOVER }

    public record Seat(double x, double y, double z, double mount) {}

    public record Plate(double y, double scale, String billboard, float yaw, float pitch, int lineWidth, boolean shadow, int background,
                        boolean defaultBackground, boolean seeThrough, boolean joined) {}

    public record Skin(String value, String signature, String url, String profileId, boolean slim) {}

    public record Layers(boolean cape, boolean jacket, boolean leftSleeve, boolean rightSleeve, boolean leftPants,
                         boolean rightPants, boolean hat) {
        public boolean all() {
            return cape && jacket && leftSleeve && rightSleeve && leftPants && rightPants && hat;
        }
    }

    public record Item(ItemInfo info, String patch) {}

    public record Carried(Hologram hologram, boolean mounted) {}

    @Override
    public StyledText name() {
        return name == null ? StyledText.EMPTY : name;
    }

    @Override
    public List<StyledText> lines() {
        return lines == null ? List.of() : lines;
    }

    @Override
    public List<Carried> carried() {
        return carried == null ? List.of() : carried;
    }

    @Override
    public Map<String, Item> equipment() {
        return equipment == null ? Map.of() : equipment;
    }

    @Override
    public List<String> notes() {
        return notes == null ? List.of() : notes;
    }

    @Override
    public List<String> lineNotes() {
        return lineNotes == null ? List.of() : lineNotes;
    }

    public boolean sameNpc(Npc o) {
        if (uuid != null && uuid.equals(o.uuid)) return true;
        return type != null && type.equals(o.type) && dimension != null && dimension.equals(o.dimension)
            && Math.abs(x - o.x) < 0.05 && Math.abs(y - o.y) < 0.05 && Math.abs(z - o.z) < 0.05;
    }

    public String namespace() {
        int colon = type.indexOf(':');
        return colon >= 0 ? type.substring(0, colon) : "minecraft";
    }

    public String typePath() {
        int colon = type.indexOf(':');
        return colon >= 0 ? type.substring(colon + 1) : type;
    }

    public boolean player() {
        return "minecraft:player".equals(type) || "minecraft:mannequin".equals(type);
    }

    public String bukkitType() {
        return player() ? "PLAYER" : typePath().toUpperCase(Locale.ROOT);
    }

    public boolean sitting() {
        return seat != null;
    }

    public boolean nameDrawn() {
        return nameplate != Nameplate.HIDDEN && namePlate != null;
    }

    public String fileUuid() {
        try {
            UUID u = UUID.fromString(uuid);
            if (u.version() != 2) return u.toString();
            return new UUID((u.getMostSignificantBits() & ~0xF000L) | 0x4000L, u.getLeastSignificantBits()).toString();
        } catch (RuntimeException e) {
            return UUID.nameUUIDFromBytes(String.valueOf(uuid).getBytes(StandardCharsets.UTF_8)).toString();
        }
    }
}
