package cz.honzasik.hontun.copy.format;

import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.StyledText;
import net.minecraft.ChatFormatting;

import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class MiniMessageWriter {
    private enum Mode { STANDARD, CITIZENS, PHOENIX }

    private static final String CODES = "0123456789abcdefABCDEFklmnorKLMNORxX#";
    private static final List<String> PHOENIX_TOKENS = List.of("anim:", "countdown:", "date:", "online:", "max:", "motd:", "status:", "lang:", "/anim");
    private static final Pattern PLACEHOLDER = Pattern.compile("[A-Za-z0-9]+[_%]");

    private MiniMessageWriter() {}

    public static String write(StyledText text, Notes notes) {
        return write(text, notes, Mode.STANDARD);
    }

    public static String citizens(StyledText text, Notes notes) {
        return write(text, notes, Mode.CITIZENS);
    }

    public static String phoenix(List<StyledText> rows, Notes notes) {
        StringBuilder tagged = new StringBuilder();
        StringBuilder plain = new StringBuilder();
        for (int i = 0; i < rows.size(); i++) {
            if (i > 0) {
                tagged.append('\n');
                plain.append('\n');
            }
            tagged.append(write(rows.get(i), notes, Mode.PHOENIX));
            plain.append(rows.get(i).withoutObjects().plain());
        }
        if (tagged.indexOf("<") < 0) return plain.toString();
        String out = guardTags(tagged);
        return out.contains("<i>") ? "<b></b>" + out : out;
    }

    private static String write(StyledText text, Notes notes, Mode mode) {
        if (text.hasObjects() && notes != null) notes.add("sprite and head text objects could not be copied, they were left out");
        text = text.withoutObjects();
        StringBuilder sb = new StringBuilder();
        StyledText.Look cur = StyledText.Look.PLAIN;
        for (GradientFit.Piece piece : GradientFit.split(text, Curves.MINI_MESSAGE)) {
            if (piece.gradient()) {
                StyledText.Look look = piece.look();
                if (!cur.equals(StyledText.Look.PLAIN)) sb.append("<reset>");
                decorations(sb, StyledText.Look.PLAIN, look, mode);
                if (look.font() != null) sb.append("<font:").append(look.font()).append('>');
                if (look.hasShadow()) sb.append("<shadow:#").append(rgba(look.shadow())).append('>');
                sb.append("<gradient:#").append(LegacyWriter.hex6(piece.from())).append(":#").append(LegacyWriter.hex6(piece.to())).append('>');
                sb.append(escape(piece.text(), mode)).append("</gradient>");
                cur = uncolored(look);
                continue;
            }
            for (StyledText.Run run : piece.runs()) {
                if (run.text().isEmpty()) continue;
                StyledText.Look want = run.look();
                if (run.text().isBlank() && !want.visibleOnSpace() && sameFrame(cur, want)) {
                    sb.append(escape(run.text(), mode));
                    continue;
                }
                if (needsReset(cur, want)) {
                    sb.append("<reset>");
                    cur = StyledText.Look.PLAIN;
                }
                if (want.hasColor() && want.color() != cur.color()) sb.append(color(want.color(), mode));
                decorations(sb, cur, want, mode);
                if (want.font() != null && !want.font().equals(cur.font())) sb.append("<font:").append(want.font()).append('>');
                if (want.hasShadow() && (!cur.hasShadow() || cur.shadow() != want.shadow())) sb.append("<shadow:#").append(rgba(want.shadow())).append('>');
                cur = want;
                sb.append(escape(run.text(), mode));
            }
        }
        if (!cur.equals(StyledText.Look.PLAIN)) sb.append("<reset>");
        return sb.toString();
    }

    private static StyledText.Look uncolored(StyledText.Look look) {
        return new StyledText.Look(-1, null, look.bold(), look.italic(), look.underlined(), look.strikethrough(), look.obfuscated(), look.font(), look.shadow(), look.hasShadow());
    }

    private static boolean sameFrame(StyledText.Look cur, StyledText.Look want) {
        return cur.sameDecorations(want) && Objects.equals(cur.font(), want.font()) && cur.hasShadow() == want.hasShadow() && cur.shadow() == want.shadow();
    }

    private static boolean needsReset(StyledText.Look cur, StyledText.Look want) {
        if (cur.hasColor() && !want.hasColor()) return true;
        if (cur.bold() && !want.bold()) return true;
        if (cur.italic() && !want.italic()) return true;
        if (cur.underlined() && !want.underlined()) return true;
        if (cur.strikethrough() && !want.strikethrough()) return true;
        if (cur.obfuscated() && !want.obfuscated()) return true;
        if (cur.font() != null && !cur.font().equals(want.font())) return true;
        return cur.hasShadow() && !want.hasShadow();
    }

    private static void decorations(StringBuilder sb, StyledText.Look have, StyledText.Look want, Mode mode) {
        boolean citizens = mode == Mode.CITIZENS;
        if (want.bold() && !have.bold()) sb.append(citizens ? "<bold>" : "<b>");
        if (want.italic() && !have.italic()) sb.append(citizens ? "<italic>" : "<i>");
        if (want.underlined() && !have.underlined()) sb.append(citizens ? "<underlined>" : "<u>");
        if (want.strikethrough() && !have.strikethrough()) sb.append(citizens ? "<strikethrough>" : "<st>");
        if (want.obfuscated() && !have.obfuscated()) sb.append(citizens ? "<obfuscated>" : "<obf>");
    }

    private static String color(int rgb, Mode mode) {
        ChatFormatting named = LegacyWriter.named(rgb);
        String name = named == null ? null : LegacyWriter.colorName(named);
        String value = name != null ? name : "#" + LegacyWriter.hex6(rgb);
        if (mode == Mode.CITIZENS) return "<color:" + value + ">";
        return "<" + value + ">";
    }

    private static String rgba(int argb) {
        return LegacyWriter.hex6(argb) + String.format("%02X", (argb >>> 24) & 0xFF);
    }

    public static String escape(String s) {
        return escape(s, Mode.STANDARD);
    }

    private static String escape(String s, Mode mode) {
        if (mode == Mode.PHOENIX) return escapePhoenix(s);
        boolean citizens = mode == Mode.CITIZENS;
        StringBuilder sb = new StringBuilder(s.length() + 4);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            char next = i + 1 < s.length() ? s.charAt(i + 1) : 0;
            if (c == '\\') {
                sb.append("\\\\");
                continue;
            }
            if (c == '<') {
                sb.append("\\<");
                if (citizens) sb.append("<bold></bold>");
                continue;
            }
            sb.append(c);
            if (c != '&' || next == 0) continue;
            if (citizens) {
                if (CODES.indexOf(next) >= 0) sb.append("<bold></bold>");
            } else if ("0123456789abcdefklmnor#".indexOf(next) >= 0 || next == 'x') {
                sb.append("<b></b>");
            }
        }
        return sb.toString();
    }

    private static String escapePhoenix(String s) {
        StringBuilder sb = new StringBuilder(s.length() + 8);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            sb.append(c);
            if (c == '\\') sb.append('\\');
            else if (splits(s, i, c)) sb.append("<b></b>");
        }
        return sb.toString();
    }

    private static boolean splits(String s, int at, char c) {
        if (c == '<') return true;
        if (c == '&' || c == '§') return at + 1 < s.length() && CODES.indexOf(s.charAt(at + 1)) >= 0;
        if (c == '{') {
            for (String token : PHOENIX_TOKENS) if (s.startsWith(token, at + 1)) return true;
            return false;
        }
        if (c != '%') return false;
        Matcher m = PLACEHOLDER.matcher(s);
        return m.region(at + 1, s.length()).lookingAt();
    }

    private static String guardTags(CharSequence s) {
        StringBuilder sb = new StringBuilder(s.length() + 4);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '<' && i > 0 && s.charAt(i - 1) == '\\' && i + 1 < s.length() && tagStart(s.charAt(i + 1))) sb.append('\\');
            sb.append(c);
        }
        return sb.toString();
    }

    private static boolean tagStart(char c) {
        return Character.isLetter(c) || c == '/' || c == '!' || c == '#';
    }
}
