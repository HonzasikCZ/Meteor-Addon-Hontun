package cz.honzasik.hontun.utils;

import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

public final class ChannelReader {
    public record Field(String name, String value, String note, boolean secret) {}

    public record Reading(List<Field> fields, boolean known) {}

    private static final String HIDDEN = "hidden, never saved";
    private static final int KEY = 16;
    private static final int MAX_FIELDS = 64;
    private static final int MAX_NAMES = 200;
    private static final int MAX_LISTED = 40;
    private static final int MAX_SCAN = 16384;
    private static final int MAX_RAW = 24;
    private static final String[] CODECS = {"VOIP", "AUDIO", "RESTRICTED_LOWDELAY"};
    private static final String[] PLASMO = {"", "connection", "player info request", "config", "player config", "", "language", "player list",
            "player update", "player left", "", "", "", "", "distance preview", "", "source info", "your source info", "source ended",
            "activation added", "activation removed", "source line added", "source line removed", "player added to a line",
            "player removed from a line", "players of a line", "action bar"};

    private ChannelReader() {}

    public static void redact(String channel, byte[] data, int length) {
        if (channel == null || data == null || data.length == 0) return;
        String c = channel.toLowerCase(Locale.ROOT);
        switch (c) {
            case "voicechat:secret", "vc:secret" -> {
                int keys = data.length < length ? 0 : voiceKeys(data);
                Arrays.fill(data, 0, keys > 0 ? keys : data.length, (byte) 0);
            }
            case "plasmo:voice/v2" -> {
                if (data[0] != 1) return;
                Arrays.fill(data, 1, data.length >= length && plasmoConnection(data) != null ? 1 + KEY : data.length, (byte) 0);
            }
            default -> {
                if (c.startsWith("plasmo:voice")) Arrays.fill(data, (byte) 0);
            }
        }
    }

    public static Reading read(String channel, byte[] data) {
        if (channel == null || data == null || data.length == 0) return null;
        List<Field> known = null;
        try {
            known = switch (channel) {
                case "voicechat:secret", "vc:secret" -> voiceSecret(data);
                case "voicechat:states" -> voiceStates(data);
                case "voicechat:state" -> voiceState(data);
                case "voicechat:remove_state" -> voiceId(data, "Player UUID");
                case "voicechat:add_group" -> voiceGroup(data);
                case "voicechat:remove_group" -> voiceId(data, "Group ID");
                case "axiom:enable" -> axiomEnable(data);
                case "axiom:restrictions" -> axiomRestrictions(data);
                case "xaerominimap:main", "xaeroworldmap:main", "worldinfo:world_id" -> worldId(channel, data);
                case "plasmo:voice/v2" -> plasmo(data);
                default -> channel.startsWith("plasmo:voice") ? List.of(new Field("Data", "hidden, it can hold a secret key", "", true)) : null;
            };
        } catch (RuntimeException ignored) {
        }
        if (known != null) return new Reading(List.copyOf(known), true);
        List<Field> split = split(data);
        return split == null ? null : new Reading(List.copyOf(split), false);
    }

    public static String mapId(String channel, byte[] data) {
        if (data == null) return null;
        try {
            return switch (channel) {
                case "xaerominimap:main", "xaeroworldmap:main" -> {
                    if (data.length != 5 || data[0] != 0) yield null;
                    In in = new In(data);
                    in.skip(1);
                    int id = in.int32();
                    yield id == 0 ? null : String.valueOf(id);
                }
                case "worldinfo:world_id" -> {
                    In in = new In(data);
                    int first = in.u8();
                    while (first == 0) first = in.u8();
                    int len = first == 42 ? in.u8() : first;
                    if (len == 0 || len != in.left()) yield null;
                    String id = in.text(len);
                    if (id == null || id.isBlank() || id.length() > 64 || id.equals("0")) yield null;
                    yield id.strip();
                }
                default -> null;
            };
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static List<Field> worldId(String channel, byte[] data) {
        String id = mapId(channel, data);
        return id == null ? null : List.of(field("World ID", id));
    }

    private static int voiceKeys(byte[] data) {
        if (voiceSettings(data, 2 * KEY) != null) return 2 * KEY;
        return voiceSettings(data, KEY) != null ? KEY : 0;
    }

    private static List<Field> voiceSecret(byte[] data) {
        int keys = voiceKeys(data);
        List<Field> out = keys > 0 ? voiceSettings(data, keys) : new ArrayList<>();
        out.add(new Field("Secret", HIDDEN, "", true));
        return out;
    }

    private static List<Field> voiceSettings(byte[] data, int keys) {
        try {
            In in = new In(data);
            in.skip(keys);
            int port = in.int32();
            in.skip(16);
            int codec = in.u8(), mtu = in.int32();
            double range = in.float64();
            int alive = in.int32();
            boolean groups = in.flag();
            String host = in.utf(32767);
            boolean recording = in.flag();
            if (in.left() != 0 || port < -1 || port > 65535 || codec >= CODECS.length || mtu <= 0 || mtu > 65535) return null;
            if (!(range >= 0) || range > 1_000_000 || alive < 0) return null;
            List<Field> out = new ArrayList<>();
            out.add(field("Voice host", host.isBlank() ? "same as the server" : host));
            out.add(field("UDP port", port <= 0 ? "same as the server" : String.valueOf(port)));
            out.add(field("Range", number(range) + " blocks"));
            out.add(field("Groups", groups ? "allowed" : "off"));
            out.add(field("Recording", recording ? "allowed" : "off"));
            out.add(field("Codec", CODECS[codec]));
            out.add(field("Keep alive", alive % 1000 == 0 ? alive / 1000 + " s" : alive + " ms"));
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static String number(double v) {
        return v == Math.rint(v) ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.1f", v);
    }

    private record State(int flags, UUID id, String name, UUID group) {}

    private static State state(In in) {
        int flags = in.u8();
        UUID id = in.uuid();
        String name = in.utf(256);
        return new State(flags, id, name, (flags & VoiceRoster.IN_GROUP) != 0 ? in.uuid() : null);
    }

    private static List<Field> voiceStates(byte[] data) {
        In in = new In(data);
        int count = in.int32(), muted = 0, grouped = 0;
        if (count < 0 || count > data.length) return null;
        List<String> names = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            State s = state(in);
            if (names.size() < MAX_LISTED) names.add(s.name());
            if ((s.flags() & VoiceRoster.MUTED) != 0) muted++;
            if (s.group() != null) grouped++;
        }
        if (in.left() != 0) return null;
        List<Field> out = new ArrayList<>();
        out.add(field("Have the mod", String.valueOf(count)));
        out.add(field("Muted", String.valueOf(muted)));
        out.add(field("In a group", String.valueOf(grouped)));
        if (!names.isEmpty()) out.add(field("Names", String.join(", ", names) + (count > names.size() ? " and " + (count - names.size()) + " more" : "")));
        return out;
    }

    private static List<Field> voiceState(byte[] data) {
        In in = new In(data);
        State s = state(in);
        if (in.left() != 0) return null;
        List<Field> out = new ArrayList<>();
        out.add(field("Player", s.name()));
        out.add(field("Muted", (s.flags() & VoiceRoster.MUTED) != 0 ? "yes" : "no"));
        out.add(field("Voice chat", (s.flags() & 16) != 0 ? "not connected" : (s.flags() & 12) != 0 ? "turned off" : "on"));
        String group = s.group() == null ? "none" : VoiceRoster.groupName(s.group());
        out.add(field("Group", group == null ? s.group().toString() : group));
        out.add(field("Player UUID", s.id().toString()));
        return out;
    }

    private static List<Field> voiceId(byte[] data, String name) {
        return data.length == 16 ? List.of(field(name, new In(data).uuid().toString())) : null;
    }

    private static List<Field> voiceGroup(byte[] data) {
        In in = new In(data);
        UUID id = in.uuid();
        String name = in.utf(512);
        boolean password = in.flag();
        List<Field> out = new ArrayList<>();
        out.add(field("Group", name));
        out.add(field("Password", password ? "yes" : "no"));
        if (in.left() == 4) {
            out.add(field("Permanent", in.flag() ? "yes" : "no"));
            out.add(field("Hidden", in.flag() ? "yes" : "no"));
        }
        out.add(field("Group ID", id.toString()));
        return out;
    }

    private static List<Field> axiomEnable(byte[] data) {
        if (data[0] != 0 && data[0] != 1) return null;
        List<Field> out = new ArrayList<>();
        out.add(field("Axiom", data[0] == 1 ? "allowed" : "not allowed"));
        try {
            In in = new In(data);
            in.skip(2);
            int blueprints = in.varInt(), split = in.int32(), max = in.int32();
            if (in.varInt() != 0 || in.varInt() != 0) return out;
            int count = in.varInt();
            if (count < 0 || count > data.length) return out;
            List<String> actions = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                String s = in.utf(256);
                if (actions.size() < MAX_LISTED) actions.add(s.startsWith("axiom:") ? s.substring(6) : s);
            }
            if (in.left() != 0) return out;
            out.add(field("Blueprint version", String.valueOf(blueprints)));
            out.add(field("Packet split", split + " B"));
            out.add(field("Largest packet", max + " B"));
            out.add(field("Server accepts", count == 0 ? "nothing" : String.join(", ", actions) + (count > actions.size() ? " and " + (count - actions.size()) + " more" : "")));
        } catch (RuntimeException ignored) {
        }
        return out;
    }

    private static List<Field> axiomRestrictions(byte[] data) {
        In in = new In(data);
        String allowed = names(in), denied = names(in);
        int reach = in.int32(), bounds = in.varInt();
        if (bounds < 0 || in.left() != bounds * 16L) return null;
        List<Field> out = new ArrayList<>();
        out.add(field("Allowed", allowed));
        out.add(field("Denied", denied));
        out.add(field("Reach limit", reach < 0 ? "none" : String.valueOf(reach)));
        out.add(field("Build areas", bounds == 0 ? "anywhere" : String.valueOf(bounds)));
        return out;
    }

    private static String names(In in) {
        int count = in.varInt();
        if (count < 0 || count > MAX_NAMES) throw new IllegalArgumentException();
        List<String> out = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            String s = in.utf(256);
            if (out.size() < MAX_LISTED) out.add(s);
        }
        return out.isEmpty() ? "nothing" : String.join(", ", out) + (count > out.size() ? " and " + (count - out.size()) + " more" : "");
    }

    private static List<Field> plasmoConnection(byte[] data) {
        try {
            In in = new In(data);
            in.skip(1 + KEY);
            String host = in.text(in.u8() << 8 | in.u8());
            int port = in.int32();
            if (host == null || in.left() != 0 || port < 0 || port > 65535) return null;
            List<Field> out = new ArrayList<>();
            out.add(field("Voice host", host.isBlank() || host.equals("0.0.0.0") ? "same as the server" : host));
            out.add(field("UDP port", port == 0 ? "same as the server" : String.valueOf(port)));
            return out;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static List<Field> plasmo(byte[] data) {
        int type = data[0];
        if (type < 1 || type >= PLASMO.length || PLASMO[type].isEmpty()) return null;
        List<Field> out = new ArrayList<>();
        out.add(field("Message", PLASMO[type]));
        if (type == 1) {
            List<Field> at = plasmoConnection(data);
            if (at != null) out.addAll(at);
            out.add(new Field("Secret", HIDDEN, "", true));
        } else if (type == 3 && data.length >= 25) {
            In in = new In(data);
            in.skip(17);
            int rate = in.int32(), mtu = in.int32();
            if (rate > 0 && rate <= 192_000 && mtu > 0 && mtu <= 65535) {
                out.add(field("Sample rate", rate + " Hz"));
                out.add(field("Packet size", mtu + " B"));
            }
        }
        return out;
    }

    private static List<Field> split(byte[] data) {
        if (data.length > MAX_SCAN) return null;
        String whole = text(data, 0, data.length);
        if (whole != null && data.length >= 2) return List.of(field("Text", whole));
        List<Field> out = new ArrayList<>();
        int texts = 0, from = 0, at = 0;
        while (at < data.length && out.size() < MAX_FIELDS) {
            int head = 1, len = data[at] & 0xFF;
            if (len >= 128 && at + 1 < data.length && (data[at + 1] & 0x80) == 0) {
                len = len & 0x7F | data[at + 1] << 7;
                head = 2;
            } else if (len == 0 && at + 1 < data.length) {
                len = data[at + 1] & 0xFF;
                head = 2;
            }
            String s = len >= 3 && len < 32768 && at + head + len <= data.length ? text(data, at + head, len) : null;
            if (s == null) {
                at++;
                continue;
            }
            raw(out, data, from, at);
            out.add(field("Text", s));
            texts++;
            at += head + len;
            from = at;
        }
        raw(out, data, from, data.length);
        if (texts > 0) return out;
        int n = data.length;
        return n == 1 || n == 2 || n == 4 || n == 8 || n == 16 ? out : null;
    }

    private static void raw(List<Field> out, byte[] data, int from, int to) {
        int n = to - from;
        if (n <= 0) return;
        In in = new In(data);
        in.skip(from);
        switch (n) {
            case 1 -> out.add(new Field("Number", String.valueOf(data[from] & 0xFF), "1 byte", false));
            case 2 -> out.add(new Field("Number", String.valueOf((short) (in.u8() << 8 | in.u8())), "2 bytes", false));
            case 4 -> out.add(new Field("Number", String.valueOf(in.int32()), "4 bytes", false));
            case 8 -> out.add(new Field("Number", String.valueOf(in.int64()), "8 bytes", false));
            case 16 -> out.add(new Field("UUID", in.uuid().toString(), "", false));
            default -> {
                StringBuilder hex = new StringBuilder();
                for (int i = from; i < Math.min(to, from + MAX_RAW); i++) hex.append(hex.isEmpty() ? "" : " ").append(String.format(Locale.ROOT, "%02x", data[i] & 0xFF));
                out.add(new Field("Bytes", n > MAX_RAW ? hex + " …" : hex.toString(), n + " bytes", false));
            }
        }
    }

    private static Field field(String name, String value) {
        return new Field(name, value, "", false);
    }

    private static String text(byte[] d, int from, int len) {
        try {
            String s = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(d, from, len)).toString();
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (Character.isISOControl(c) && c != '\n' && c != '\r' && c != '\t') return null;
            }
            return s;
        } catch (CharacterCodingException e) {
            return null;
        }
    }

    static final class In {
        private final byte[] d;
        private int at;

        In(byte[] d) {
            this.d = d;
        }

        int left() {
            return d.length - at;
        }

        void skip(int n) {
            if (n < 0 || n > left()) throw new IndexOutOfBoundsException();
            at += n;
        }

        int u8() {
            if (left() < 1) throw new IndexOutOfBoundsException();
            return d[at++] & 0xFF;
        }

        boolean flag() {
            int v = u8();
            if (v > 1) throw new IllegalArgumentException();
            return v == 1;
        }

        int int32() {
            return u8() << 24 | u8() << 16 | u8() << 8 | u8();
        }

        long int64() {
            return (long) int32() << 32 | int32() & 0xFFFFFFFFL;
        }

        double float64() {
            return Double.longBitsToDouble(int64());
        }

        UUID uuid() {
            return new UUID(int64(), int64());
        }

        int varInt() {
            int v = 0;
            for (int shift = 0; shift < 35; shift += 7) {
                int b = u8();
                v |= (b & 0x7F) << shift;
                if ((b & 0x80) == 0) return v;
            }
            throw new IllegalArgumentException();
        }

        String text(int len) {
            if (len < 0 || len > left()) throw new IndexOutOfBoundsException();
            String s = ChannelReader.text(d, at, len);
            at += len;
            return s;
        }

        String utf(int max) {
            int len = varInt();
            if (len < 0 || len > max * 4L) throw new IllegalArgumentException();
            String s = text(len);
            if (s == null) throw new IllegalArgumentException();
            return s;
        }
    }
}
