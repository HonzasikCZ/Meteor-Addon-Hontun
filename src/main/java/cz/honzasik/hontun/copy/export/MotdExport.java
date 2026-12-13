package cz.honzasik.hontun.copy.export;

import cz.honzasik.hontun.copy.Output;
import cz.honzasik.hontun.copy.StyledText;
import cz.honzasik.hontun.copy.Target;
import cz.honzasik.hontun.copy.format.Dialects;
import cz.honzasik.hontun.copy.format.LegacyWriter;
import cz.honzasik.hontun.copy.format.MiniMessageWriter;
import cz.honzasik.hontun.utils.Oversize;

import java.util.ArrayList;
import java.util.List;

public final class MotdExport {
    public static final int SHOWN_LINES = 2;
    public static final int LINE_CAP = 512;

    private MotdExport() {}

    public static List<StyledText> lines(StyledText motd, List<String> notes) {
        List<StyledText> all = motd.lines();
        List<StyledText> kept = new ArrayList<>(all.subList(0, Math.min(SHOWN_LINES, all.size())));
        boolean blank = true;
        for (StyledText line : kept) if (!line.isBlank()) blank = false;
        if (blank) return List.of();
        for (int i = 0; i < kept.size(); i++) {
            String plain = kept.get(i).plain();
            if (plain.codePointCount(0, plain.length()) <= LINE_CAP) continue;
            kept.set(i, kept.get(i).slice(0, plain.offsetByCodePoints(0, LINE_CAP)));
            notes.add("line " + (i + 1) + " of the MOTD was cut to " + LINE_CAP + " characters " + Oversize.cut("MOTD line " + (i + 1), plain).trim());
        }
        for (int i = SHOWN_LINES; i < all.size(); i++) {
            if (all.get(i).isBlank()) continue;
            notes.add("the MOTD has more than " + SHOWN_LINES + " lines, the server list shows only the first " + SHOWN_LINES + ", the rest was left out");
            break;
        }
        return List.copyOf(kept);
    }

    public static List<Output> export(List<StyledText> lines, List<String> notes) {
        StyledText first = lines.isEmpty() ? StyledText.EMPTY : lines.getFirst();
        StyledText second = lines.size() > 1 ? lines.get(1) : null;
        return List.of(serverProperties(first, second, notes), miniMotd(first, second, notes), velocity(first, second, notes), custom(first, second, notes));
    }

    private static Output output(Target target, List<String> notes) {
        Output out = new Output(target);
        notes.forEach(out.notes::add);
        return out;
    }

    private static Output serverProperties(StyledText first, StyledText second, List<String> notes) {
        Output out = output(Target.SERVER_PROPERTIES, notes);
        String value = LegacyWriter.write(first, Dialects.PROPERTIES, out.notes);
        if (second != null) value += "\n" + LegacyWriter.write(second, Dialects.PROPERTIES, out.notes);
        if (value.contains("§x")) out.notes.add("vanilla servers can't show hex colors, Paper and its forks can");
        out.notes.add("server.properties holds only the motd line, paste it into your server.properties instead of replacing the file");
        out.files.put("server.properties", "motd=" + escapeProperties(value) + "\n");
        return out;
    }

    private static Output miniMotd(StyledText first, StyledText second, List<String> notes) {
        Output out = output(Target.MINIMOTD, notes);
        String line1 = MiniMessageWriter.write(first, out.notes);
        String line2 = second == null ? "" : MiniMessageWriter.write(second, out.notes);
        out.files.put("MiniMOTD/main.conf", "motds=[\n    {\n        line1=" + quoted(line1) + "\n        line2=" + quoted(line2) + "\n    }\n]\n");
        return out;
    }

    private static Output velocity(StyledText first, StyledText second, List<String> notes) {
        Output out = output(Target.VELOCITY, notes);
        String motd = MiniMessageWriter.write(first, out.notes);
        if (second != null) motd += "<newline>" + MiniMessageWriter.write(second, out.notes);
        out.notes.add("Velocity/velocity.toml holds only the motd line, paste it into your velocity.toml instead of replacing the file");
        out.files.put("Velocity/velocity.toml", "motd = " + quoted(motd) + "\n");
        return out;
    }

    private static Output custom(StyledText first, StyledText second, List<String> notes) {
        Output out = output(Target.CUSTOM, notes);
        String mini = MiniMessageWriter.write(first, out.notes);
        String hex = LegacyWriter.write(first, Dialects.AMPERSAND_HEX, out.notes);
        if (second != null) {
            mini += "\n" + MiniMessageWriter.write(second, out.notes);
            hex += "\n" + LegacyWriter.write(second, Dialects.AMPERSAND_HEX, out.notes);
        }
        out.files.put("Custom/motd-minimessage.txt", mini + "\n");
        out.files.put("Custom/motd-hex.txt", hex + "\n");
        return out;
    }

    static String escapeProperties(String value) {
        StringBuilder sb = new StringBuilder(value.length() + 16);
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c == ' ' && i == 0) sb.append("\\ ");
                    else if (c < 0x20 || c > 0x7E) sb.append(String.format("\\u%04X", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.toString();
    }

    static String quoted(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8).append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '"' -> sb.append("\\\"");
                case '\\' -> sb.append("\\\\");
                case '\n' -> sb.append("\\n");
                case '\r' -> sb.append("\\r");
                case '\t' -> sb.append("\\t");
                case '\b' -> sb.append("\\b");
                case '\f' -> sb.append("\\f");
                default -> {
                    if (c < 0x20 || c == 0x7F) sb.append(String.format("\\u%04X", (int) c));
                    else sb.append(c);
                }
            }
        }
        return sb.append('"').toString();
    }
}
