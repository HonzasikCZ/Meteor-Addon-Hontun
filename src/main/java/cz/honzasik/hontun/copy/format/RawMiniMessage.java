package cz.honzasik.hontun.copy.format;

import cz.honzasik.hontun.copy.Notes;
import cz.honzasik.hontun.copy.StyledText;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FontDescription;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.TextColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

public final class RawMiniMessage {
    private record Attr(boolean bold, Boolean italic, boolean underlined, boolean strikethrough, boolean obfuscated, String font, Integer shadow) {
        static final Attr EMPTY = new Attr(false, null, false, false, false, null, null);
    }

    private record Seg(String text, Integer color, Attr attr) {}

    private RawMiniMessage() {}

    public static String write(Component component, Notes notes) {
        List<Seg> segs = segments(component, notes);
        StringBuilder sb = new StringBuilder();
        Attr cur = Attr.EMPTY;
        Integer[] color = {null};
        int i = 0;
        while (i < segs.size()) {
            Attr attr = segs.get(i).attr();
            int j = i + 1;
            while (j < segs.size() && segs.get(j).attr().equals(attr)) j++;
            if (needsReset(cur, attr)) {
                sb.append("<reset>");
                cur = Attr.EMPTY;
                color[0] = null;
            }
            apply(sb, cur, attr);
            cur = attr;
            List<StyledText.Run> runs = new ArrayList<>();
            for (Seg s : segs.subList(i, j)) runs.add(new StyledText.Run(s.text(), look(s.color())));
            for (GradientFit.Piece piece : GradientFit.split(new StyledText(runs), Curves.MINI_MESSAGE)) {
                if (piece.gradient()) {
                    sb.append("<gradient:#").append(LegacyWriter.hex6(piece.from())).append(":#").append(LegacyWriter.hex6(piece.to())).append('>');
                    sb.append(ZMenuWriter.escape(piece.text())).append("</gradient>");
                    continue;
                }
                for (StyledText.Run run : piece.runs()) {
                    Integer want = run.look().hasColor() ? run.look().color() : null;
                    if (want == null && color[0] != null) {
                        sb.append("<reset>");
                        color[0] = null;
                        apply(sb, Attr.EMPTY, attr);
                    } else if (want != null && !want.equals(color[0])) {
                        sb.append(ZMenuWriter.color(want));
                        color[0] = want;
                    }
                    sb.append(ZMenuWriter.escape(run.text()));
                }
            }
            i = j;
        }
        return sb.toString();
    }

    private static StyledText.Look look(Integer color) {
        return new StyledText.Look(color == null ? -1 : color, null, false, false, false, false, false, null, 0, false);
    }

    private static boolean needsReset(Attr cur, Attr want) {
        if (cur.italic() != null && want.italic() == null) return true;
        if (cur.font() != null && want.font() == null) return true;
        return cur.shadow() != null && want.shadow() == null;
    }

    private static void apply(StringBuilder sb, Attr have, Attr want) {
        if (want.bold() != have.bold()) sb.append(want.bold() ? "<b>" : "<!b>");
        if (want.italic() != null && !want.italic().equals(have.italic())) sb.append(want.italic() ? "<i>" : "<!i>");
        if (want.underlined() != have.underlined()) sb.append(want.underlined() ? "<u>" : "<!u>");
        if (want.strikethrough() != have.strikethrough()) sb.append(want.strikethrough() ? "<st>" : "<!st>");
        if (want.obfuscated() != have.obfuscated()) sb.append(want.obfuscated() ? "<obf>" : "<!obf>");
        if (want.font() != null && !want.font().equals(have.font())) sb.append("<font:").append(want.font()).append('>');
        if (want.shadow() != null && !want.shadow().equals(have.shadow())) {
            int argb = want.shadow();
            sb.append("<shadow:#").append(LegacyWriter.hex6(argb)).append(String.format("%02X", (argb >>> 24) & 0xFF)).append('>');
        }
    }

    private static List<Seg> segments(Component component, Notes notes) {
        List<Seg> out = new ArrayList<>();
        boolean[] objects = {false};
        component.visit((style, text) -> {
            if (text.isEmpty()) return Optional.empty();
            FontDescription fd = style.getFont();
            String font = null;
            if (fd instanceof FontDescription.Resource res) {
                if (!"minecraft:default".equals(res.id().toString())) font = res.id().toString();
            } else if (fd != null) {
                objects[0] = true;
                return Optional.empty();
            }
            TextColor tc = style.getColor();
            Integer color = tc == null ? null : tc.getValue() & 0xFFFFFF;
            Attr attr = new Attr(style.isBold(), italic(style), style.isUnderlined(), style.isStrikethrough(), style.isObfuscated(), font, style.getShadowColor());
            if (!out.isEmpty()) {
                Seg last = out.getLast();
                if (Objects.equals(last.color(), color) && last.attr().equals(attr)) {
                    out.set(out.size() - 1, new Seg(last.text() + text, color, attr));
                    return Optional.empty();
                }
            }
            out.add(new Seg(text, color, attr));
            return Optional.empty();
        }, Style.EMPTY);
        if (objects[0] && notes != null) notes.add("sprite and head text objects could not be copied, they were left out");
        return out;
    }

    private static Boolean italic(Style style) {
        if (style.isItalic()) return Boolean.TRUE;
        return style.equals(style.withItalic(null)) ? null : Boolean.FALSE;
    }
}
